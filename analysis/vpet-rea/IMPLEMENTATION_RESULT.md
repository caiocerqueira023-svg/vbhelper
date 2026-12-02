# Implementation result — VPet support in Tamers Lab

Status: **implemented (all phases in one pass)** on 2026-11-16. English-only code, per the
repo conventions. Decisions D1–D8 from [PLAN.md](PLAN.md) were applied.

## Delivered

### `:hardware-vpet` (new Android library module, `com.tamerslab.hardware.vpet`)

- Protocol ported 1:1 from the recovered `lector.js`: `VpetModel`, `VpetDigiRom`
  (DM20/DMX/Pen20/PenZ/DMC/PenC commands + nibble/sum checksums + color block host XOR),
  `VpetDecoders` (all six decoders, version learning), `VpetModelSpec`, `VpetProtocol`,
  `VpetTables` (17.5 KB list resource `vpet-lists.txt` generated from the APK's `LISTAS`),
  `VpetReadSession` (30 s request timeout, 1.5 s re-arm, progress, version-learn re-request,
  8 attempts, Color resend rules) with `TimerVpetScheduler`.
- Transports: `AcomUsbLink` (usb-serial-for-android, 9600 8N1, DTR/RTS, prober + CDC/ACM
  fallback, USB permission PendingIntent), `BtComLink` (BLE NUS UUIDs, chunked write queue,
  no-response writes, 60 ms retry/watchdog), `BtSerieLink` (SPP), `VpetBluetoothDiscovery`
  (paired SPP + BLE scan), `ScriptedVpetLink` + `VpetSimulator` for hardware-free runs.
- Generator: `tools/vpet/extract-lists.mjs` (extracts lists and golden vectors from
  `recovered/lector.js`; idempotent). Golden data: 96 ROM vectors, decoder and
  simulator vectors.

### App layer

- Domain: `domain/vpet/VpetModels.kt` (`VpetReadSnapshot`, `VpetPendingRead`,
  `VpetPendingReason`, `VpetSpeciesChoice`, `VpetImportOutcome`, `VpetRepository`).
- Data: `transfer/vpet/VpetImportService.kt` (canonical species resolution with aliases →
  catalog definition → participation gate → `AppPartnerFactory.createLocked` with
  `origin = IMPORTED`, **no Room migration**; unknown/blocked reads become pending),
  `VpetPendingReadStore` (DataStore JSON), `VpetImportPolicy`, `VpetReadSnapshotMapper`;
  DI: `ContainerVpetRepository` + Koin binding + `DefaultAppContainer` lazy fields.
- UI: `transfer/ui/vpet/` (`VpetSectionScreen`, `VpetReadCoordinator`,
  `VpetDevicePicker`, `VpetResultCard`, `VpetPendingReads`, `VpetPreferences`), a new
  **“Virtual pet”** section in the Transfer hub (menu + page + title + back handling),
  103 new strings in `values` (English) and `values-pt-rBR` (Portuguese; `values-ja` got
  English fallbacks so the lint translation gate stays green).
- Manifest: USB host + BLE features (optional) and Bluetooth permissions
  (`BLUETOOTH_SCAN`/`CONNECT`, legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` ≤ API 30).
- Gradle: `settings.gradle.kts` include, `app` dependency, version-catalog entry for
  `usb-serial-for-android` 3.8.1.

### Behaviour

1. Transfer → ⋮ → **Virtual pet** → choose model (remembered) → connect A-Com (USB) or
   BTCom (BLE/SPP) → **Read** → progress/log → decoded result card.
2. **Import to Storage** creates a new APP partner (`DeviceType.APP`, `originKind =
   IMPORTED`, nickname = decoded name). Every read creates a new individual (no dedupe).
3. Unknown species or blocked participation → read is kept in **pending reads** with full
   provenance and can be mapped later (catalog search) or discarded.
4. Debug builds expose **Simulate read** (no hardware needed); the session/decoder path is
   the real one.

## Verification (run after all implementation landed)

| Command | Result |
|---|---|
| `.\gradlew.bat :hardware-vpet:test` | **42 tests, 0 failures** (22 decoders, 6 ROMs, 14 session) |
| `.\gradlew.bat :app:testIntegrityCheckUnitTest` | **full app JVM suite passes**, including 20 new VPet tests (`VpetImportPolicyTest` 7, `VpetPendingReadCodecTest` 7, `VpetPendingReadStoreTest` 6), `ArchitectureBoundaryTest` (4) and `KoinModuleGraphTest` (1) |
| `.\gradlew.bat :hardware-vpet:lintDebug` | **0 errors** |
| `.\gradlew.bat :app:lintIntegrityCheck` | **0 errors**, 562 warnings (baseline-filtered; blocking gate green) |
| `.\gradlew.bat :app:assembleIntegrityCheck` | **BUILD SUCCESSFUL** (`app-integrityCheck.apk`, 234.4 MB) |
| `.\gradlew.bat :app:assembleRelease` | **BUILD SUCCESSFUL** (R8; `app-release-unsigned.apk`, 146.8 MB) |

All of the above were re-run after the final resource-string fix; the last full run finished
green (lint `integrityCheck` 0 errors, module lint 0 errors, both APKs rebuilt).

Packaging checks: `vpet-lists.txt` is present in the APK; R8 `mapping.txt` keeps
`com.tamerslab.hardware.vpet.*` classes and `com.hoho.android.usbserial.driver.UsbSerialProber`.

## Incidental fixes required for the adopted gates

- `ItemCatalogue.kt` had a pre-existing lint error (`@StringRes` on a drawable resource id)
  and two pre-existing untranslated strings (`settings_debug_legacy_llm_*`). They were fixed/
  translated (pt-BR + English fallback in ja) so `:app:lintIntegrityCheck` can pass; no
  behaviour change.

## Known limitations / not verified

- **No hardware available** (D8): USB A-Com, BLE and SPP transports compile and are covered
  by the scripted/simulated path, but were not exercised on a physical VPet adapter. A
  manual checklist is in PLAN.md; first real session may need transport tuning (especially
  BLE write callbacks on some stacks).
- No device was attached during verification (`adb devices` empty), so the app was not
  installed/launched; Compose UI is compile/lint-verified only.
- Writing to the VPet is out of scope (D1); the protocol layer is prepared for a future
  write session but no write commands exist.
- `values-ja` uses English fallbacks for the new strings (the app's Japanese translation is
  not maintained for this feature yet).

## Follow-up round 2 — integrity, provenance and write scaffolding (2026-11-25)

Trigger: integrated review + plan (`vpet_plano_integrado_pesquisa_acom_btcom_wificom_digirom.md`)
and the ecosystem research (DMComm / A-COM / BTCom / WiFiCom). Scope applied: Etapa 1 (P0),
Etapa 2 (P1), Etapa 3 (P2), Etapa 4 (P3) and the **research/contract scaffolding** of Etapa 5/6
(P4). No write command was invented or sent to a device.

### P0 — a partial/invalid read can no longer become a partner

- `VpetReadSession.closeLocked()` now rejects 16-bit payloads with `checksumValid == false`
  **before** finishing the read and **before** version learning: it reports
  `[incomplete or invalid response; requesting again]`, asks again and, after the existing
  8-attempt limit, fails with `VpetReadFailure.InvalidData`. The Color branches are untouched
  (DMC has no checksum; PenC already discards invalid blocks).
- `VpetReadResult` keeps `checksumValid` and gained an `integrityValid` alias plus KDoc
  explaining that for DMX/DMC the flag means "complete payload".
- App layer (second barrier): `VpetImportPolicy.plan()` takes `snapshotValid` first and returns
  the new `RejectInvalid`; `VpetImportService.import()` maps it to the new
  `VpetImportOutcome.InvalidRead` and **never** creates a partner or a pending entry;
  `mapPending()` refuses invalid legacy pending reads without deleting them.
- UI: both exhaustive `when`s handle `InvalidRead`; the result card shows an explicit invalid
  warning and disables importing; `VpetReadCoordinator` no longer persists a learned version
  from an invalid result.

### P1 — provenance persisted with the partner (Room schema 61)

- New domain `VpetProfile` + `VpetReadSnapshot.toProfile(individualId)` mapper.
- New Room sidecar `vpet_profile` (`VpetProfileEntity`, `VpetProfileDao`, `VpetProfileSchema`):
  `individualId` is PK and a `ON DELETE CASCADE` FK to `DigimonIndividual`; columns:
  `sourceModelKey`, `sourceModelLabel`, `sourceVersion`, `sourceIndex`, `decodedName`, `stage`,
  `attribute`, `power`, `payloadHex`, `readAtMillis`, `profileFormatVersion`.
- `AppDatabase` version 61, `vpetProfileDao()` and `MIGRATION_60_61`, registered in
  `DefaultAppContainer`.
- `VpetImportService.createPartner()` writes partner **and** profile in the same
  `db.withTransaction` block: a profile failure rolls the partner back and yields `Failed`
  (only `PartnerUnavailableException` still means `Blocked`).
- `VpetRepository.profile(individualId)` / `ContainerVpetRepository` expose the stored profile.

### P3 — transport robustness

- **BLE (`BtComLink`)**: `ready = true` only after `onDescriptorWrite(…, GATT_SUCCESS)` following a
  successful `setCharacteristicNotification`; discovery status, missing service/characteristic,
  missing CCCD and failing `writeDescriptor` now report an error and tear the GATT down instead of
  leaving a "connected" link that cannot receive.
- **BLE write sequencing**: new pure `BleChunkSequencer` (+ 9 JVM tests). FIFO, one chunk in
  flight, generation-tagged writes; a 60 ms watchdog **retries the same chunk** (max 3) instead of
  pretending delivery; stale generations are ignored; retries exhausted => one transport failure
  and teardown.
- **USB (`AcomUsbLink`)**: new pure `VpetUsbCandidate`/`selectVpetUsbCandidate` (+ 11 JVM tests)
  and `AcomUsbLink.candidates(context)`. With several serial devices attached the link no longer
  opens the first one: it reports the candidates and the V-Pet screen shows an explicit adapter
  picker (`vpet_usb_pick` / `vpet_usb_device_label`); `preferredDeviceId` selects the chosen
  device. No VID/PID was invented.

### P4 — write path: research + contracts only

- New `analysis/vpet-rea/WRITE_RESEARCH.md`: open questions per model, compatibility matrix
  (nothing marked writable), evidence sources and safety rules.
- New `hardware-vpet/.../write/` package: `VpetTransferProfile`, `VpetCompatibility` +
  `UnverifiedVpetCompatibilityChecker` (every pair unsupported/requires-conversion),
  `VpetWriteEncoder` (no implementation ships), `VpetWriteResult`/`VpetWriteVerification`
  (`CompletedVerified` only with read-back), `VpetReadBackVerifier`, `VpetWriteSession`
  (+ 11 JVM tests). With no encoder, a write attempt ends as `Unsupported` before any byte is
  transmitted.
- Incidental: removed the orphan `TransferDirectionTest.kt` (it referenced
  `NfcTransferDirection`/`DigimonTransferMode`, deleted by the WIP committed in `ff070777`;
  the app unit-test gate could not compile with it).

### Verification (2026-11-25, offline Gradle, no hardware)

| Command | Result |
|---|---|
| `.\gradlew.bat :hardware-vpet:testDebugUnitTest` | **82 tests, 0 failures** (decoders 22, integrity 9, session 14, DigiRom 6, BLE sequencer 9, USB selection 11, write session 11) |
| `.\gradlew.bat :app:testIntegrityCheckUnitTest` | **1,380 tests in 220 suites, 0 failures**; V-Pet suites: import policy 10, pending codec 7, pending store 6, profile mapper 5 |
| `.\gradlew.bat :hardware-vpet:lintDebug` | **No issues found** |
| `.\gradlew.bat :app:compileIntegrityCheckAndroidTestKotlin` | **OK** (new `VpetProfilePersistenceTest` compiles) |
| `.\gradlew.bat :app:assembleIntegrityCheck` | **BUILD SUCCESSFUL** |
| Room `61.json` | generated; `createSql` of `vpet_profile` is **identical** to `VpetProfileSchema.migrate`, FK `DigimonIndividual(individualId)` `NO ACTION`/`CASCADE`, 0 indices, identity hash `40a27083d25138462b7f59c0b28df03f` |
| `.\gradlew.bat :app:lintIntegrityCheck` | **fails on 5 pre-existing errors outside this round**: `LocalContextGetResourceValueCall` in `transfer/ui/scan/screens/ReadingScreen.kt:165`, `WritingScreen.kt:88`, `settings/ui/SettingsScreen.kt:489/491/495` (scan/settings WIP, untouched here) |

### Not verified / pending

- **No physical adapter or V-Pet**: BLE CCCD confirmation, the 60 ms chunk retry pacing, USB
  adapter selection with two devices and every read still need hardware. Nothing here claims a
  validated physical transport.
- **Instrumented tests not executed**: `adb` shows a device, but installing the
  `integritycheck` test APK on it was not authorized in this round. `VpetProfilePersistenceTest`
  (DAO read, cascade, raw `PRAGMA` migration shape) is compiled only; the complete 60→61 upgrade
  of an existing on-device database remains covered by real build/deploy only.
- **Write path**: no protocol research was possible offline; `WRITE_RESEARCH.md` lists the
  questions to answer before any encoder exists. Never replay a read payload as a write command.
- `app:lintIntegrityCheck` gate stays red because of the pre-existing scan/settings errors above;
  the V-Pet files themselves add no lint error (module lint clean).

## Follow-up round 3 — first write path: DM20 copy-send, experimental (2026-11-25)

Trigger: "continue com a implementação da escrita", with the user-provided research
`digimon_acom_btcom_wificom_pesquisa.md` as the local base and the DMComm reference implementation
as the technical source. Only the model with a documented high-level frame builder was enabled;
nothing was invented for the others.

### Research output

- New [WRITE_PROTOCOL_SPEC.md](WRITE_PROTOCOL_SPEC.md): evidence chain (E1..E7), classic DigiROM
  syntax/checksum algorithm, the exact DM20 copy-send frame derivation, the canonical frame
  `V1-0101-0101-813E-010E-000E-000E-000E-000E-000E-F00E` (index 4 / version 3), what is still
  unknown, and the mandatory physical-validation checklist.
- Cross-checked against **real published “Copy Get” DigiROMs** for the DM20 (Humulos DM20 DigiROMs
  page, used with NacaSerial to inject a copymon — e.g. Blitz Greymon for a jogress). They have the
  same 10-word shape, the same turn/MODE_SEND/version word, and they carry the **attribute** in
  w4 (`03AE` = index 14 + attribute 2), which the DMComm `MODE_SEND` model zeroes. The encoder now
  sends `profile.attribute` (0 when unknown), pinned by
  `Dm20CopyEncoderTest.publishedCopyGetFramesShareOurLayoutExceptTheTamerName`.
- [WRITE_RESEARCH.md](WRITE_RESEARCH.md) updated: DM20 row is now “copy send (experimental)”,
  every other model remains unsupported.

### `hardware-vpet` (pure Kotlin, tested on JVM)

- `ClassicDigiRom.kt`: `ClassicDigiRomSegment` + `ClassicDigiRomBuilder`, faithful port of
  `digirom.py::ClassicDigiROM._pre_send` (accumulated nibble checksum mod 16, `@` digit position,
  input validation, `V1-…` serialization).
- `Dm20CopyEncoder.kt`: one DigiROM for `VpetModel.DM20` (`MODE_SEND=1`, `turn=1`, 10 words,
  roster 1..133, version 0..15); returns `emptyList()` for anything else. Never replays a read
  payload.
- `VpetCompatibilityMatrix.kt`: `DocumentedVpetCompatibilityChecker` — DM20→DM20 with identity =
  `Experimental`; same-family without a valid species index = `Unsupported`; other same-family
  models = `Unsupported`; cross-model = `RequiresConversion`.
- `VpetCompatibility.kt`: new `Experimental(reason)` verdict.
- `VpetWriteSession.kt`: trailing `allowExperimental = false` gate — an experimental verdict is
  rejected with `Unsupported` and nothing is sent unless the user explicitly acknowledged; the
  session still never reports a verified success on its own.
- `VpetProfileVerifier.kt`: `VpetProfileReadBackVerifier` compares model/version/index/name/
  stage/attribute/power; hidden species or wrong model = `Inconclusive`.
- Tests: 4 new suites (ClassicDigiRom 13, Dm20CopyEncoder 11, compatibility 7, verifier 10) plus
  4 experimental-gate tests in the write-session suite.

### App

- `VpetWriteCandidate` + `VpetRepository.writeCandidates()`: imported partners that have a
  persisted provenance profile (`vpet_profile` JOIN `DigimonIndividual` where origin = IMPORTED).
- `VpetImportService.writeCandidates()` / `writeCandidateLabel()` (pure, unit-tested).
- `VpetReadCoordinator`: complete write state machine (`VpetWriteState`), `writeCompatibility`,
  `startWrite`, `beginWriteVerification`, `clearWrite`; read-back classification happens at the
  end of `onReadFinished` and is the only path to `VERIFIED`; link loss / send failures abort as
  `FAILED`; the 450 ms acknowledgement pacing is explicitly documented as transport timing, not
  device confirmation, so a transmission alone stays `SENT_UNVERIFIED`.
- `VpetWritePanel` + `vpet_write_*` strings (EN/pt-BR/ja-English): candidate picker, experimental
  warning, mandatory confirmation checkbox, send/cancel, progress, unverified/verified/mismatch/
  failed states, read-back button and the sent frame shown for evidence.

### Verification (2026-11-25, offline Gradle, no hardware)

| Command | Result |
|---|---|
| `.\gradlew.bat :hardware-vpet:testDebugUnitTest` | **129 tests, 0 failures** (13 new classic DigiROM, 13 DM20 encoder, 7 compatibility, 10 verifier, 15 write session, plus all previous suites) |
| `.\gradlew.bat :app:testIntegrityCheckUnitTest` | **1,384 tests in 221 suites, 0 failures** (new `VpetWriteCandidateLabelTest` 4; all V-Pet suites green) |
| `.\gradlew.bat :hardware-vpet:lintDebug` | **No issues found** |
| `.\gradlew.bat :app:assembleIntegrityCheck` | **BUILD SUCCESSFUL** |
| `.\gradlew.bat :app:lintIntegrityCheck` | fails on the **same 5 pre-existing errors** as round 2 (`ReadingScreen.kt:165`, `WritingScreen.kt:88`, `SettingsScreen.kt:489/491/495`); the write panel/coordinator add no new error |

### Honest limits of this round

- The DM20 frame comes from community reference code (DMComm, MIT), **never** from a capture or a
  physical test. It is `Experimental` in the code, in the UI and in the docs.
- What still needs hardware: whether the DM20 must be in COPY→RECEIVE, whether `turn=1/MODE_SEND`
  is the correct side emulation, whether the toy stores the copy and where, whether the reader’s
  species index matches DMComm’s 134-slot roster, and the copy `version` semantics.
- The coordinator write state machine has no automated test (it needs the Compose/Android owner);
  it was reviewed line by line and exercised only by compilation. First hardware session must
  follow the checklist in `WRITE_PROTOCOL_SPEC.md` §6 on a test device.
- Other models (DMX, Pen20, PenZ, DMC, PenC) stay intentionally unsupported until a documented
  builder exists; no extrapolation from DM20 was made.


