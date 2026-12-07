package com.tamerslab.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.toArgb
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.gltfio.FilamentAsset
import com.tamerslab.ui.theme.AppTheme
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ThreadFactory
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * TEMPORARY DEBUG-ONLY CONTENT - Cyber Sleuth DigiFarm placeholder (owner round 4).
 *
 * The five placeholder islands under `digifarm/cs_islands/` must recolor with the app theme exactly
 * like the shipped Links island does, but they are authored as emissive-only baked materials with
 * their original Cyber Sleuth atlases. Recoloring them at runtime keeps the original art (no new
 * authored per-theme textures): every `cs_island_*` material's `emissiveMap` is replaced by a
 * hue-shifted copy of the same embedded PNG that keeps the authored saturation/value detail, and
 * only `emissiveFactor` is adjusted.
 *
 * Everything here is asset-driven and fail-safe: if the GLB layout, the embedded PNGs, the material
 * parameters or the GPU upload cannot be handled, the original authored materials are kept and the
 * error is logged; the farm keeps rendering. It never runs for the shipped island
 * (`digifarm/3d/digi_farm_3d.glb`), never persists anything, and is removed together with the
 * placeholder island option (see analysis/cs-isle/REMOVAL.md once the Lead writes it).
 *
 * Design follows [EnvironmentThemeController]: decode/recolor on a single worker thread, upload and
 * bind Filament objects only on the main thread, cancel/replace in-flight work on rapid theme
 * switches, and recycle every owned GPU texture on clear/release.
 */

/**
 * Palette role driving the placeholder recolor: the theme energy colour, of which only the hue is
 * used (the authored texture's saturation/value shading is kept, see [recolorIslandPixels]).
 */
internal data class CsIslandPalette(
    /** Theme energy colour; app palette `primary` (identical in hue to the Links `energy` role). */
    val primary: Int,
) {
    companion object {
        fun of(theme: AppTheme): CsIslandPalette = CsIslandPalette(theme.palette.primary.toArgb())
    }
}

/**
 * True for the placeholder island's bottom-fade overlay primitives (`cs_island_NN_*_fade`).
 *
 * These overlays are NOT part of the hue-recolored turf: their emissive texture is the authored white
 * vertical-gradient tint mask, and at runtime they are tinted with the theme background through
 * `emissiveFactor` so the island bottom blends into the app backdrop in every theme.
 */
internal fun isFadeMaterial(materialName: String): Boolean = materialName.endsWith(FADE_MATERIAL_SUFFIX)

/**
 * Emissive tint of the fade overlay: the app background colour as 0..1 floats, so the island bottom
 * fades into the same backdrop the 3D scene uses (no hue recolor, no emissiveMap replacement).
 */
internal fun backgroundEmissiveFactor(theme: AppTheme): FloatArray {
    val background = theme.palette.backgroundAlt
    // Filament material factors are linear; the farm backdrop is built with Colors.toLinear(SRGB),
    // so linearize here too or the bottom fade would be visibly lighter than the void.
    return floatArrayOf(
        srgbToLinear(background.red),
        srgbToLinear(background.green),
        srgbToLinear(background.blue),
    )
}

private fun srgbToLinear(channel: Float): Float {
    val value = channel.coerceIn(0f, 1f)
    return if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
}

/**
 * Pure recolor core: shifts the authored texture's DOMINANT hue family (grass/turf) onto the theme
 * hue while leaving authored decorations (flowers, fences, paths/rails, water, white/grey stone) in
 * their original colours. The texture's own saturation/value shading is kept, so the island reads as
 * themed turf with real coloured detail instead of a pastel monochrome wash.
 *
 * Recipe v5 (owner round 4, final):
 *  1. decode each ARGB pixel to HSV (sRGB 0..1);
 *  2. per image, compute the dominant hue as a saturation*value-weighted circular mean over pixels
 *     with `alpha > 16` and `saturation > 0.15` (`atan2` of the angle sums; hue 0 when no pixel
 *     qualifies);
 *  3. hue-band weight: `d = |shortestTurnDelta(hue, dominant)|`, `w = clamp((0.22 - d) / 0.14)`, so
 *     hues within 0.08 turn of the dominant family shift fully, fading to no shift at 0.22 turn;
 *  4. `shiftedHue = themeHue + shortestTurnDelta(hue, dominant) * 0.25` (deviations compressed so
 *     the turf keeps a little variety), `newHue = mix(hue, shiftedHue, w)` - outside the band the
 *     authored hue wins, which is what keeps actual decoration colours;
 *  5. keep the authored detail: `S' = clamp(S * 0.97)` and `V' = clamp(V * 0.97)` (whites/greys stay
 *     white/grey because their saturation is ~0);
 *  6. convert HSV back to RGB and copy the source alpha through byte-for-byte.
 *
 * Deliberately free of Android/Bitmap types so it is unit-testable on the JVM; the caller converts
 * between Bitmap and ARGB ints at the edges.
 */
internal fun recolorIslandPixels(pixels: IntArray, palette: CsIslandPalette): IntArray {
    if (pixels.isEmpty()) return IntArray(0)
    val themeHue = hueTurnOf(palette.primary)
    val dominantHue = dominantHueTurn(pixels)
    val output = IntArray(pixels.size)
    for (index in pixels.indices) {
        val pixel = pixels[index]
        val r = ((pixel shr 16) and 0xFF) / 255f
        val g = ((pixel shr 8) and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val value = max
        val saturation = if (max > 0f) delta / max else 0f
        val hue = hueFromRgb(r, g, b, max, delta)
        // v5: only the hue family around the image's dominant hue follows the theme; decorations
        // further away keep their authored hue, and neutral pixels stay neutral.
        val shift = shortestTurnDelta(hue, dominantHue)
        val shiftedHue = normalizeTurn(themeHue + shift * HUE_COMPRESSION)
        val bandWeight = ((HUE_BAND_END - kotlin.math.abs(shift)) / HUE_BAND_SPAN)
            .coerceIn(0f, 1f)
        val newHue = normalizeTurn(hue + (shiftedHue - hue) * bandWeight)
        val shiftedSaturation = (saturation * SATURATION_SCALE).coerceIn(0f, 1f)
        val shiftedValue = (value * VALUE_SCALE).coerceIn(0f, 1f)
        // HSV -> RGB (sector interpolation); keeps the authored local light/dark and colour detail.
        val sectorPosition = newHue * 6f
        val sector = sectorPosition.toInt().coerceIn(0, 5)
        val fraction = sectorPosition - sector
        val p = shiftedValue * (1f - shiftedSaturation)
        val q = shiftedValue * (1f - shiftedSaturation * fraction)
        val t = shiftedValue * (1f - shiftedSaturation * (1f - fraction))
        val outR: Float
        val outG: Float
        val outB: Float
        when (sector) {
            0 -> { outR = shiftedValue; outG = t; outB = p }
            1 -> { outR = q; outG = shiftedValue; outB = p }
            2 -> { outR = p; outG = shiftedValue; outB = t }
            3 -> { outR = p; outG = q; outB = shiftedValue }
            4 -> { outR = t; outG = p; outB = shiftedValue }
            else -> { outR = shiftedValue; outG = p; outB = q }
        }
        // Alpha is preserved byte-for-byte: only hue/saturation/value are theme-shifted.
        val alpha = (pixels[index] ushr 24) shl 24
        output[index] = alpha or
            (toChannel(outR) shl 16) or
            (toChannel(outG) shl 8) or
            toChannel(outB)
    }
    return output
}

/**
 * Dominant hue of one image: saturation*value-weighted circular mean of the hue angles, over pixels
 * with visible alpha and enough saturation to carry a meaningful colour. Falls back to hue 0 for a
 * greyscale / fully transparent image so the recolor never throws.
 */
private fun dominantHueTurn(pixels: IntArray): Float {
    var sumX = 0.0
    var sumY = 0.0
    var totalWeight = 0.0
    for (pixel in pixels) {
        if (((pixel ushr 24) and 0xFF) <= DOMINANT_HUE_MIN_ALPHA) continue
        val r = ((pixel shr 16) and 0xFF) / 255f
        val g = ((pixel shr 8) and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        if (delta <= MIN_COLOUR_DELTA || max <= 0f) continue
        val saturation = delta / max
        if (saturation <= DOMINANT_HUE_MIN_SATURATION) continue
        val angle = hueFromRgb(r, g, b, max, delta) * 2.0 * PI
        val weight = saturation.toDouble() * max.toDouble()
        sumX += cos(angle) * weight
        sumY += sin(angle) * weight
        totalWeight += weight
    }
    if (totalWeight <= 1e-6) return 0f
    return normalizeTurn((atan2(sumY, sumX) / (2.0 * PI)).toFloat())
}

/** Hue of an sRGB colour in turns [0, 1), computed from its channels. */
private fun hueTurnOf(color: Int): Float {
    val r = ((color shr 16) and 0xFF) / 255f
    val g = ((color shr 8) and 0xFF) / 255f
    val b = (color and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    return hueFromRgb(r, g, b, max, max - min)
}

/** Standard HSV hue in turns [0, 1) for `max`/`delta` already computed; 0 for achromatic colours. */
private fun hueFromRgb(r: Float, g: Float, b: Float, max: Float, delta: Float): Float {
    if (delta <= MIN_COLOUR_DELTA) return 0f
    return when {
        max == r -> {
            val hue = (g - b) / delta / 6f
            if (hue < 0f) hue + 1f else hue
        }
        max == g -> ((b - r) / delta + 2f) / 6f
        else -> ((r - g) / delta + 4f) / 6f
    }
}

/** Shortest signed distance between two hue turns, in (-0.5, 0.5]. */
private fun shortestTurnDelta(from: Float, reference: Float): Float {
    var delta = from - reference
    if (delta > 0.5f) delta -= 1f
    if (delta < -0.5f) delta += 1f
    return delta
}

/** Wraps a hue turn into [0, 1). */
private fun normalizeTurn(hue: Float): Float {
    val wrapped = hue % 1f
    return if (wrapped < 0f) wrapped + 1f else wrapped
}

private fun toChannel(value: Float): Int = (value * 255f + 0.5f).toInt().coerceIn(0, 255)

/**
 * Embedded texture description for one `cs_island_*` material, parsed from the GLB JSON chunk.
 *
 * [materialImages] maps a material name to the image key of the emissive PNG it references;
 * [images] holds those PNG byte slices (BIN chunk ruler offsets already resolved); [samplers]
 * carries the glTF sampler of the material's emissive texture so the GPU sampler matches the
 * authored one.
 */
internal data class CsIslandGlbTextures(
    val materialImages: Map<String, String>,
    val images: Map<String, ByteArray>,
    val samplers: Map<String, CsIslandSamplerSpec>,
)

/** One glTF sampler definition, in raw glTF enum values (9728/9729/9984.. and 33071/33648/10497). */
internal data class CsIslandSamplerSpec(
    val minFilter: Int,
    val magFilter: Int,
    val wrapS: Int,
    val wrapT: Int,
)

/**
 * Reads the tiny subset of the GLB needed by the recolor: header, JSON chunk (org.json) and BIN
 * slice ruler for every `cs_island_*` material's emissive PNG.
 *
 * Throws when the container is not a valid binary glTF 2.0 asset, or when a placeholder material
 * cannot be resolved to an embedded PNG. The caller treats any throw as "keep the authored
 * materials" (fail-safe).
 */
internal fun parseCsIslandGlb(glb: ByteArray): CsIslandGlbTextures {
    require(glb.size >= GLB_HEADER_BYTES) { "GLB is shorter than the 12-byte header" }
    require(readIntLE(glb, 0) == GLB_MAGIC) { "Not a binary glTF container" }
    val version = readIntLE(glb, 4)
    require(version == GLB_VERSION_TWO) { "Unsupported GLB version $version" }
    val declaredLength = readIntLE(glb, 8)
    require(declaredLength in GLB_HEADER_BYTES..glb.size) {
        "GLB declares $declaredLength bytes but only ${glb.size} are available"
    }
    var jsonText: String? = null
    var binStart = -1
    var binLength = 0
    var offset = GLB_HEADER_BYTES
    while (offset + GLB_CHUNK_HEADER_BYTES <= declaredLength) {
        val chunkLength = readIntLE(glb, offset)
        val chunkType = readIntLE(glb, offset + 4)
        val dataStart = offset + GLB_CHUNK_HEADER_BYTES
        require(chunkLength >= 0 && dataStart.toLong() + chunkLength <= declaredLength.toLong()) {
            "GLB chunk at $offset overruns the file"
        }
        when (chunkType) {
            GLB_CHUNK_JSON -> jsonText = glb.decodeToString(dataStart, dataStart + chunkLength)
            GLB_CHUNK_BIN -> {
                binStart = dataStart
                binLength = chunkLength
            }
        }
        offset = dataStart + chunkLength
    }
    val json = JSONObject(checkNotNull(jsonText) { "GLB has no JSON chunk" })
    val materials = json.optJSONArray(JSON_MATERIALS)
        ?: error("GLB JSON has no materials array")
    val textures = json.optJSONArray(JSON_TEXTURES)
        ?: error("GLB JSON has no textures array")
    val images = json.optJSONArray(JSON_IMAGES)
        ?: error("GLB JSON has no images array")
    val bufferViews = json.optJSONArray(JSON_BUFFER_VIEWS)
        ?: error("GLB JSON has no bufferViews array")
    val samplers = json.optJSONArray(JSON_SAMPLERS)
    require(binStart >= 0) { "GLB has no BIN chunk for the embedded PNGs" }
    require(binLength > 0) { "GLB BIN chunk is empty" }

    val materialImages = LinkedHashMap<String, String>()
    val imageSlices = LinkedHashMap<String, ByteArray>()
    val materialSamplers = LinkedHashMap<String, CsIslandSamplerSpec>()
    val imageKeyBySlice = HashMap<String, String>()
    for (index in 0 until materials.length()) {
        val material = materials.optJSONObject(index) ?: continue
        val name = material.optString(JSON_NAME)
        if (!name.startsWith(CS_ISLAND_MATERIAL_PREFIX)) continue
        val emissive = material.optJSONObject(JSON_EMISSIVE_TEXTURE)
            ?: error("Placeholder material $name has no emissiveTexture")
        val textureIndex = emissive.optInt(JSON_INDEX, -1)
        check(textureIndex in 0 until textures.length()) {
            "Placeholder material $name references texture $textureIndex"
        }
        val texture = textures.getJSONObject(textureIndex)
        val source = resolveTextureSource(texture)
        check(source in 0 until images.length()) {
            "Texture $textureIndex of $name has no embedded image source"
        }
        val image = images.getJSONObject(source)
        val mimeType = image.optString(JSON_MIME_TYPE)
        check(mimeType == MIME_TYPE_PNG) {
            "Placeholder material $name uses unsupported embedded image type '$mimeType'"
        }
        val bufferViewIndex = image.optInt(JSON_BUFFER_VIEW, -1)
        check(bufferViewIndex in 0 until bufferViews.length()) {
            "Image $source of $name has no bufferView"
        }
        val bufferView = bufferViews.getJSONObject(bufferViewIndex)
        check(bufferView.optInt(JSON_BUFFER, 0) == 0) {
            "Image $source of $name is not stored in the GLB BIN chunk"
        }
        val byteOffset = bufferView.optInt(JSON_BYTE_OFFSET, 0)
        val byteLength = bufferView.optInt(JSON_BYTE_LENGTH, -1)
        check(byteOffset >= 0 && byteLength > 0) {
            "Image $source of $name has an invalid bufferView range"
        }
        check(binStart.toLong() + byteOffset.toLong() + byteLength.toLong() <= glb.size.toLong()) {
            "Image $source of $name overruns the BIN chunk"
        }
        val sliceKey = "$bufferViewIndex:$byteOffset:$byteLength"
        val imageKey = imageKeyBySlice.getOrPut(sliceKey) { "image$source" }
        imageSlices.getOrPut(imageKey) {
            glb.copyOfRange(binStart + byteOffset, binStart + byteOffset + byteLength)
        }
        materialImages[name] = imageKey
        materialSamplers[name] = parseSampler(texture, samplers)
    }
    check(materialImages.isNotEmpty()) {
        "GLB has no $CS_ISLAND_MATERIAL_PREFIX materials to recolor"
    }
    return CsIslandGlbTextures(materialImages, imageSlices, materialSamplers)
}

private fun resolveTextureSource(texture: JSONObject): Int {
    val direct = texture.optInt(JSON_SOURCE, -1)
    if (direct >= 0) return direct
    val extensions = texture.optJSONObject(JSON_EXTENSIONS) ?: return -1
    val basisu = extensions.optJSONObject(EXTENSION_BASISU) ?: return -1
    return basisu.optInt(JSON_SOURCE, -1)
}

private fun parseSampler(texture: JSONObject, samplers: JSONArray?): CsIslandSamplerSpec {
    val samplerIndex = texture.optInt(JSON_SAMPLER, -1)
    val sampler = if (samplers != null && samplerIndex in 0 until samplers.length()) {
        samplers.optJSONObject(samplerIndex)
    } else {
        null
    }
    return CsIslandSamplerSpec(
        minFilter = sampler?.optInt(JSON_MIN_FILTER, GLTF_FILTER_LINEAR) ?: GLTF_FILTER_LINEAR,
        magFilter = sampler?.optInt(JSON_MAG_FILTER, GLTF_FILTER_LINEAR) ?: GLTF_FILTER_LINEAR,
        wrapS = sampler?.optInt(JSON_WRAP_S, GLTF_WRAP_REPEAT) ?: GLTF_WRAP_REPEAT,
        wrapT = sampler?.optInt(JSON_WRAP_T, GLTF_WRAP_REPEAT) ?: GLTF_WRAP_REPEAT,
    )
}

private fun readIntLE(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)

/**
 * Owns the recolored [Texture]s of one placeholder island and binds them to that island's
 * `cs_island_*` material instances.
 *
 * All public methods must be called from the main thread (Filament's owning thread). The GLB parse,
 * PNG decode and pixel recolor run on a private worker thread; texture creation, upload and material
 * binding run on the main thread, deferred until gltfio reports its own async resource load complete
 * so the authored textures can never be re-applied over the overrides afterwards.
 *
 * `*_fade` overlay materials are excluded from the hue recolor: their emissive texture stays the
 * authored white gradient and only `emissiveFactor` is set to the theme background colour. The parsed
 * GLB and the decoded source bitmaps are cached on the worker, so a theme switch only re-runs the
 * pixel recolor (no JSON parse, no PNG decode); repeated `setTheme`/`onFrame` calls with the same
 * requested theme do no work at all.
 */
internal class CsIslandThemeRecolor(
    private val engine: Engine,
    initialTheme: AppTheme,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor(
        ThreadFactory { runnable -> Thread(runnable, "CsIslandTheme").apply { isDaemon = true } },
    )
    private var job: Future<*>? = null
    private var generation = 0
    private var released = false
    private var resourcesReady = false
    private var requestedTheme = initialTheme
    private var glbBytes: ByteArray? = null
    /** Turf/props materials that get the v5 hue-band recolor. */
    private var materialInstances: List<MaterialInstance> = emptyList()
    /** `*_fade` overlay materials: white gradient emissive texture tinted with the background only. */
    private var fadeMaterialInstances: List<MaterialInstance> = emptyList()
    private var pending: PreparedTheme? = null

    // ---- Worker-thread-only caches (parsed GLB + decoded source PNGs), so a theme switch only
    // re-runs the pixel recolor instead of re-parsing the GLB and re-decoding the PNGs. ----
    private var cachedGlbBytes: ByteArray? = null
    private var cachedGlbTextures: CsIslandGlbTextures? = null
    private val cachedDecodedImages = LinkedHashMap<String, Bitmap>()
    /** Every GPU texture this controller currently owns, so teardown can never leave one dangling. */
    private val ownedTextures = linkedSetOf<Texture>()
    /** Texture currently bound per material instance (`MaterialInstance.nativeObject`). */
    private var boundTextures: Map<Long, Texture> = emptyMap()
    private var boundFactor: Float? = null
    private val samplerCache = HashMap<CsIslandSamplerSpec, TextureSampler>()

    /** Theme currently bound to the materials; null while a theme change is still in flight. */
    var appliedTheme: AppTheme? = null
        private set

    /** Last recoverable failure message, for debug logging; the authored materials stay bound. */
    var failure: String? = null
        private set

    private class PreparedTheme(
        val theme: AppTheme,
        val images: Map<String, Bitmap>,
        val materialImages: Map<String, String>,
        val materialSamplers: Map<String, CsIslandSamplerSpec>,
    ) {
        fun discard() {
            images.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * Starts owning the placeholder island's materials. [glbBytes] is the already-loaded GLB, so no
     * second asset read is required; parsing is left to the worker.
     */
    fun bind(asset: FilamentAsset, glbBytes: ByteArray) {
        if (released) return
        clear()
        this.glbBytes = glbBytes
        val instances = asset.instance.materialInstances
            .filter { it.name.startsWith(CS_ISLAND_MATERIAL_PREFIX) }
            .distinctBy { it.nativeObject }
        materialInstances = instances.filterNot { isFadeMaterial(it.name) }
        fadeMaterialInstances = instances.filter { isFadeMaterial(it.name) }
        if (instances.isEmpty()) {
            failure = "No $CS_ISLAND_MATERIAL_PREFIX materials found to recolor"
            Timber.tag(TAG).w("%s", failure)
            return
        }
        Timber.tag(TAG).i(
            "Binding placeholder island recolor (%d turf, %d fade materials, theme=%s)",
            materialInstances.size,
            fadeMaterialInstances.size,
            requestedTheme.preferenceValue,
        )
        prepareTheme()
    }

    /** Theme change path: recolors from the original PNGs again; never binds stale colors. */
    fun setTheme(theme: AppTheme) {
        if (released || theme == requestedTheme) return
        requestedTheme = theme
        appliedTheme = null
        prepareTheme()
    }

    /** Called from the render loop; applies prepared textures once gltfio finished its own uploads. */
    fun onFrame(loaded: Boolean) {
        if (released) return
        resourcesReady = loaded
        applyPending()
    }

    /** Drops the model binding and every owned texture; called before the model is destroyed. */
    fun clear() {
        generation += 1
        job?.cancel(true)
        job = null
        pending?.discard()
        pending = null
        materialInstances = emptyList()
        fadeMaterialInstances = emptyList()
        boundTextures = emptyMap()
        boundFactor = null
        appliedTheme = null
        failure = null
        resourcesReady = false
        glbBytes = null
        ownedTextures.forEach { engine.destroyTexture(it) }
        ownedTextures.clear()
    }

    /** Final teardown; the owning view calls this before ModelViewer destroys the Engine. */
    fun release() {
        if (released) return
        clear()
        released = true
        worker.shutdownNow()
    }

    private fun prepareTheme() {
        if (released) return
        val bytes = glbBytes ?: return
        // Turf names only: fade overlay materials are never decoded or recolored.
        val materialNames = materialInstances.map { it.name } // main thread: Filament names are cached here
        val theme = requestedTheme
        val token = ++generation
        job?.cancel(true)
        pending?.discard()
        pending = null
        job = worker.submit {
            val prepared = runCatching { prepareThemeOnWorker(bytes, materialNames, theme) }
            handler.post {
                if (released || token != generation) {
                    prepared.onSuccess { it.discard() }
                    return@post
                }
                prepared.onSuccess { ready ->
                    pending = ready
                    applyPending()
                }.onFailure { error ->
                    failure = error.message ?: "Placeholder island recolor preparation failed"
                    Timber.tag(TAG).e(error, "Could not prepare the placeholder island recolor")
                }
            }
        }
    }

    private fun prepareThemeOnWorker(
        bytes: ByteArray,
        materialNames: List<String>,
        theme: AppTheme,
    ): PreparedTheme {
        val palette = CsIslandPalette.of(theme)
        if (materialNames.isEmpty()) {
            // Fade-only update: nothing to recolor; the apply step still tints the overlays.
            return PreparedTheme(theme, emptyMap(), emptyMap(), emptyMap())
        }
        val parsed = cachedParsedGlb(bytes)
        val neededImages = LinkedHashSet<String>()
        for (name in materialNames) {
            val imageKey = parsed.materialImages[name]
                ?: throw IllegalStateException("Material $name has no embedded emissive PNG")
            neededImages += imageKey
        }
        val bitmaps = LinkedHashMap<String, Bitmap>()
        var decodedNow = 0
        var recoloredNow = 0
        try {
            for (imageKey in neededImages) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val source = cachedDecodedImages[imageKey] ?: run {
                    val png = parsed.images[imageKey]
                        ?: throw IllegalStateException("Embedded image $imageKey is missing")
                    decodePng(png).also {
                        cachedDecodedImages[imageKey] = it
                        decodedNow += 1
                    }
                }
                bitmaps[imageKey] = recolorBitmap(source, palette)
                recoloredNow += 1
            }
            Timber.tag(TAG).i(
                "Prepared %s: decoded=%d (cached=%d), recolored=%d images",
                theme.preferenceValue,
                decodedNow,
                neededImages.size - decodedNow,
                recoloredNow,
            )
            return PreparedTheme(theme, bitmaps, parsed.materialImages, parsed.samplers)
        } catch (error: Throwable) {
            bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
            throw error
        }
    }

    /**
     * Parsed-GLB cache: the expensive JSON parse and BIN slicing run once per bound asset. A new
     * island (different GLB byte identity) invalidates it together with the decoded-image cache.
     * Worker-thread only.
     */
    private fun cachedParsedGlb(bytes: ByteArray): CsIslandGlbTextures {
        if (cachedGlbBytes !== bytes) {
            cachedDecodedImages.values.forEach { if (!it.isRecycled) it.recycle() }
            cachedDecodedImages.clear()
            cachedGlbTextures = null
            cachedGlbBytes = bytes
        }
        return cachedGlbTextures ?: parseCsIslandGlb(bytes).also { cachedGlbTextures = it }
    }

    /** Decodes one embedded PNG once. The returned bitmap stays cached for later theme switches. */
    private fun decodePng(png: ByteArray): Bitmap {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            // Never premultiply: the alpha channel has to survive byte-for-byte for MASK materials.
            inPremultiplied = false
        }
        var decoded = BitmapFactory.decodeByteArray(png, 0, png.size, options)
            ?: throw IllegalStateException("Could not decode an embedded placeholder PNG")
        if (decoded.config != Bitmap.Config.ARGB_8888) {
            val original = decoded
            decoded = original.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IllegalStateException("Could not convert an embedded placeholder PNG")
            original.recycle()
        }
        return decoded
    }

    /** Recolors one cached source bitmap for [palette]; the source stays cached (never recycled here). */
    private fun recolorBitmap(source: Bitmap, palette: CsIslandPalette): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val recolored = recolorIslandPixels(pixels, palette)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // A non-premultiplied target keeps getPixels/setPixels byte-exact, matching how gltfio
        // uploads its own PNGs (BitmapFactory inPremultiplied = false).
        bitmap.setPremultiplied(false)
        bitmap.setPixels(recolored, 0, width, 0, 0, width, height)
        return bitmap
    }

    private fun applyPending() {
        if (released || !resourcesReady) return
        val prepared = pending ?: return
        pending = null
        if (prepared.theme != requestedTheme) {
            prepared.discard()
            return
        }
        val instances = materialInstances
        val fades = fadeMaterialInstances
        if (instances.isEmpty() && fades.isEmpty()) {
            prepared.discard()
            return
        }
        // Validate the turf materials before mutating a single one: fail-safe keeps the authored look.
        val invalid = instances.firstOrNull { instance ->
            prepared.materialImages[instance.name] == null ||
                !instance.material.hasParameter(EMISSIVE_MAP_PARAMETER)
        }
        if (invalid != null) {
            prepared.discard()
            failure = "Material ${invalid.name} cannot receive the recolored emissive map"
            Timber.tag(TAG).e("%s", failure)
            return
        }
        val created = LinkedHashMap<String, Texture>()
        val submitted = LinkedHashSet<Bitmap>()
        try {
            for ((imageKey, bitmap) in prepared.images) {
                val texture = Texture.Builder()
                    .width(bitmap.width)
                    .height(bitmap.height)
                    .levels(MIPMAP_LEVELS_ALL)
                    .sampler(Texture.Sampler.SAMPLER_2D)
                    .format(Texture.InternalFormat.SRGB8_A8)
                    .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
                    .build(engine)
                created[imageKey] = texture
                ownedTextures += texture
                TextureHelper.setBitmap(
                    engine, texture, 0, bitmap, handler, Runnable { bitmap.recycle() },
                )
                submitted += bitmap
                texture.generateMipmaps(engine)
            }
            val factor = if (prepared.theme.palette.isDark) DARK_EMISSIVE_FACTOR else LIGHT_EMISSIVE_FACTOR
            val previousBound = boundTextures
            val previousFactor = boundFactor
            val newBound = LinkedHashMap<Long, Texture>(instances.size)
            try {
                for (instance in instances) {
                    val imageKey = prepared.materialImages.getValue(instance.name)
                    val texture = created.getValue(imageKey)
                    val sampler = samplerFor(prepared.materialSamplers[instance.name])
                    instance.setParameter(EMISSIVE_MAP_PARAMETER, texture, sampler)
                    if (instance.material.hasParameter(EMISSIVE_FACTOR_PARAMETER)) {
                        instance.setParameter(EMISSIVE_FACTOR_PARAMETER, factor, factor, factor)
                    }
                    newBound[instance.nativeObject] = texture
                }
            } catch (bindFailure: Exception) {
                // Roll back to the previous theme for every instance that still has one, so a
                // half-bound island can never show two themes at once.
                runCatching {
                    for (instance in instances) {
                        val previous = previousBound[instance.nativeObject] ?: continue
                        instance.setParameter(
                            EMISSIVE_MAP_PARAMETER,
                            previous,
                            samplerFor(prepared.materialSamplers[instance.name]),
                        )
                        if (previousFactor != null && instance.material.hasParameter(EMISSIVE_FACTOR_PARAMETER)) {
                            instance.setParameter(
                                EMISSIVE_FACTOR_PARAMETER,
                                previousFactor,
                                previousFactor,
                                previousFactor,
                            )
                        }
                    }
                }.onFailure { rollbackFailure ->
                    Timber.tag(TAG).w(rollbackFailure, "Could not roll back a failed placeholder recolor bind")
                }
                throw bindFailure
            }
            // The bottom-fade overlay materials are NOT hue-recolored: their authored white-gradient
            // emissiveMap is kept and only emissiveFactor is set to the app background colour, so the
            // island bottom fades into the same backdrop in every theme.
            val background = backgroundEmissiveFactor(prepared.theme)
            for (instance in fades) {
                if (!instance.material.hasParameter(EMISSIVE_FACTOR_PARAMETER)) continue
                runCatching {
                    instance.setParameter(
                        EMISSIVE_FACTOR_PARAMETER,
                        background[0],
                        background[1],
                        background[2],
                    )
                }.onFailure { fadeFailure ->
                    Timber.tag(TAG).w(fadeFailure, "Could not tint placeholder fade overlay ${instance.name}")
                }
            }
            // Success: every material points at the new textures, so the old theme's textures are
            // no longer referenced and can be destroyed.
            val previousTextures = ownedTextures - created.values.toSet()
            previousTextures.forEach { engine.destroyTexture(it) }
            ownedTextures.removeAll(previousTextures)
            boundTextures = newBound
            boundFactor = factor
            appliedTheme = prepared.theme
            failure = null
            Timber.tag(TAG).i(
                "Recolored %d turf textures for %s (%d turf, %d fade materials)",
                created.size,
                prepared.theme.preferenceValue,
                instances.size,
                fades.size,
            )
        } catch (error: Exception) {
            // Keep the created textures alive until teardown (some may already be uploaded); only
            // recycle the bitmaps that never reached TextureHelper.
            prepared.images.values.filter { it !in submitted }.forEach { if (!it.isRecycled) it.recycle() }
            failure = error.message ?: "Placeholder island recolor failed"
            Timber.tag(TAG).e(error, "Could not apply the placeholder island recolor")
        }
    }

    private fun samplerFor(spec: CsIslandSamplerSpec?): TextureSampler {
        val resolved = spec ?: CsIslandSamplerSpec(
            minFilter = GLTF_FILTER_LINEAR,
            magFilter = GLTF_FILTER_LINEAR,
            wrapS = GLTF_WRAP_REPEAT,
            wrapT = GLTF_WRAP_REPEAT,
        )
        return samplerCache.getOrPut(resolved) {
            TextureSampler(
                when (resolved.minFilter) {
                    GLTF_FILTER_NEAREST -> TextureSampler.MinFilter.NEAREST
                    GLTF_FILTER_LINEAR -> TextureSampler.MinFilter.LINEAR
                    GLTF_FILTER_NEAREST_MIPMAP_NEAREST -> TextureSampler.MinFilter.NEAREST_MIPMAP_NEAREST
                    GLTF_FILTER_LINEAR_MIPMAP_NEAREST -> TextureSampler.MinFilter.LINEAR_MIPMAP_NEAREST
                    GLTF_FILTER_NEAREST_MIPMAP_LINEAR -> TextureSampler.MinFilter.NEAREST_MIPMAP_LINEAR
                    GLTF_FILTER_LINEAR_MIPMAP_LINEAR -> TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR
                    else -> TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR
                },
                if (resolved.magFilter == GLTF_FILTER_NEAREST) {
                    TextureSampler.MagFilter.NEAREST
                } else {
                    TextureSampler.MagFilter.LINEAR
                },
                wrapMode(resolved.wrapS),
                wrapMode(resolved.wrapT),
                TextureSampler.WrapMode.REPEAT,
            )
        }
    }

    private fun wrapMode(value: Int): TextureSampler.WrapMode = when (value) {
        GLTF_WRAP_CLAMP_TO_EDGE -> TextureSampler.WrapMode.CLAMP_TO_EDGE
        GLTF_WRAP_MIRRORED_REPEAT -> TextureSampler.WrapMode.MIRRORED_REPEAT
        else -> TextureSampler.WrapMode.REPEAT
    }

    private companion object {
        const val TAG = "CsIslandTheme"
        const val EMISSIVE_MAP_PARAMETER = "emissiveMap"
        const val EMISSIVE_FACTOR_PARAMETER = "emissiveFactor"
        /** Request all mip levels; Filament derives the real count from width/height. */
        const val MIPMAP_LEVELS_ALL = 0xff
    }
}

// ---- GLB container constants (glTF 2.0 binary spec) ----

private const val GLB_MAGIC = 0x46546C67 // "glTF"
private const val GLB_VERSION_TWO = 2
private const val GLB_HEADER_BYTES = 12
private const val GLB_CHUNK_HEADER_BYTES = 8
private const val GLB_CHUNK_JSON = 0x4E4F534A // "JSON"
private const val GLB_CHUNK_BIN = 0x004E4942 // "BIN\0"

private const val CS_ISLAND_MATERIAL_PREFIX = "cs_island_"
/** Bottom-fade overlay materials; their emissiveMap stays authored (white gradient, background tint). */
private const val FADE_MATERIAL_SUFFIX = "_fade"
private const val MIME_TYPE_PNG = "image/png"

private const val JSON_MATERIALS = "materials"
private const val JSON_TEXTURES = "textures"
private const val JSON_IMAGES = "images"
private const val JSON_BUFFER_VIEWS = "bufferViews"
private const val JSON_SAMPLERS = "samplers"
private const val JSON_NAME = "name"
private const val JSON_EMISSIVE_TEXTURE = "emissiveTexture"
private const val JSON_INDEX = "index"
private const val JSON_SOURCE = "source"
private const val JSON_MIME_TYPE = "mimeType"
private const val JSON_BUFFER_VIEW = "bufferView"
private const val JSON_BUFFER = "buffer"
private const val JSON_BYTE_OFFSET = "byteOffset"
private const val JSON_BYTE_LENGTH = "byteLength"
private const val JSON_EXTENSIONS = "extensions"
private const val JSON_SAMPLER = "sampler"
private const val JSON_MIN_FILTER = "minFilter"
private const val JSON_MAG_FILTER = "magFilter"
private const val JSON_WRAP_S = "wrapS"
private const val JSON_WRAP_T = "wrapT"
private const val EXTENSION_BASISU = "KHR_texture_basisu"

// glTF sampler enum values (also used by EnvironmentThemeController).
private const val GLTF_FILTER_NEAREST = 9728
private const val GLTF_FILTER_LINEAR = 9729
private const val GLTF_FILTER_NEAREST_MIPMAP_NEAREST = 9984
private const val GLTF_FILTER_LINEAR_MIPMAP_NEAREST = 9985
private const val GLTF_FILTER_NEAREST_MIPMAP_LINEAR = 9986
private const val GLTF_FILTER_LINEAR_MIPMAP_LINEAR = 9987
private const val GLTF_WRAP_REPEAT = 10497
private const val GLTF_WRAP_CLAMP_TO_EDGE = 33071
private const val GLTF_WRAP_MIRRORED_REPEAT = 33648

// ---- Recolor constants (owner round 4, recipe v5: dominant-hue band shift) ----

/** Compress hue deviations from the image's dominant hue so the turf keeps a little variety. */
private const val HUE_COMPRESSION = 0.25f

/** Full theme shift within this hue distance (turns) of the image's dominant hue. */
private const val HUE_BAND_FULL = 0.08f

/** No theme shift at/after this hue distance (turns); decorations keep their authored hue. */
private const val HUE_BAND_END = 0.22f

/** Width of the fade band: full shift up to [HUE_BAND_FULL], no shift beyond [HUE_BAND_END]. */
private const val HUE_BAND_SPAN = HUE_BAND_END - HUE_BAND_FULL

/** Detail-preserving transforms: `S' = S * 0.97`, `V' = V * 0.97`. */
private const val SATURATION_SCALE = 0.97f
private const val VALUE_SCALE = 0.97f

/** Dominant-hue weighting only counts visible, meaningfully saturated pixels. */
private const val DOMINANT_HUE_MIN_ALPHA = 16
private const val DOMINANT_HUE_MIN_SATURATION = 0.15f

/** Channel delta below which a colour is treated as achromatic (hue 0). */
private const val MIN_COLOUR_DELTA = 1e-6f

// ---- Emissive multiplier per palette family (owner round 4 recipe) ----

/** Dark palettes keep the authored emissive brightness. */
private const val DARK_EMISSIVE_FACTOR = 1.0f

/** Light palettes are pulled slightly under 1.0 so the recolored island does not wash out. */
private const val LIGHT_EMISSIVE_FACTOR = 0.94f
