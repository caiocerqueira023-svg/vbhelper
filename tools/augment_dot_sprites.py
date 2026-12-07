"""Strengthen the bundled Dot sprite library with the Omnipet Digimon Database color sheets.

The Omnipet database (https://digimon-db.omnipet.app.br/) publishes one "Color" sheet per
Digital Monster Color Digimon: 15 colored 48x48 frames (idle 1/2, happy, angry, train 1/2,
attack 1/2, eat 1/2, refuse, sleep 1/2, sick, lose) in the same role order the bundled Dot
library uses. This tool augments the shipped `species_catalog.json` / `dot_sprites.zip`:

* adds missing artwork for catalog species that have no Dot set at all;
* replaces idle-only Hatchery/Wikimon rips as the default with the complete official sheet;
* completes the role coverage (attack/train/sleep...) of species whose current default only
  carries a partial format;
* records reviewed English-name aliases (for example "Gokuumon" -> "Gokuwmon") so the same
  sheet keeps matching the canonical identity after future rebuilds.

Identity, card slots and existing sets are never rewritten; the tool is idempotent and only
appends what the shipped artifacts are missing. Downloads stay outside the repository; the
checked-in lock records the exact source checksum used.

Usage:
    python tools/augment_dot_sprites.py --cache-dir <dir> [--offline] [--dry-run]
    python tools/augment_dot_sprites.py --check
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import sys
import unicodedata
import urllib.request
import zipfile
from collections import Counter, defaultdict
from datetime import date
from pathlib import Path
from urllib.parse import quote

try:
    from PIL import Image
except ImportError as error:  # pragma: no cover - environment guard
    raise SystemExit("Pillow is required to convert the Omnipet PNG sheets") from error

if __package__:
    from .build_dot_sprites import preferred_set, read_json, rgb565_frame, stable_sprite_id, write_json
else:
    from build_dot_sprites import preferred_set, read_json, rgb565_frame, stable_sprite_id, write_json

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
CATALOG = ASSETS / "species_catalog.json"
PACK = ASSETS / "dot_sprites.zip"
COVERAGE = ROOT / "tools/dot_sprite_coverage.json"
LOCK = ROOT / "tools/omnipet_dot_sources.json"

OMNIPET_URL = "https://digimon-db.omnipet.app.br/api/sprites/download?fmt=color"
PROVIDER = "omnipet"
AUTHOR = "Bandai"
SOURCE = "Omnipet \u00b7 Digital Monster Color \u00b7 color sheet"
FORMAT = 3
FRAME_ROLES = [
    "idle_1", "idle_2", "happy", "angry", "train_1", "train_2",
    "atk_1", "atk_2", "eat_1", "eat_2", "refuse", "sleep_1", "sleep_2", "sick", "lose",
]
ATTRIBUTE_CODES = {"Free": "0", "Virus": "1", "Data": "2", "Vaccine": "3", "Variable": "4", "Unknown": "6"}
LEVEL_STAGES = {
    "baby i": "0", "fresh": "0", "baby ii": "1", "in-training": "1", "child": "2", "rookie": "2",
    "adult": "3", "champion": "3", "armor": "3", "perfect": "4", "ultimate": "5", "mega": "5",
    "super ultimate": "6", "ultra": "6",
}
COLORS = ("black", "white", "red", "blue", "green", "yellow", "gold", "silver", "orange", "violet", "purple", "clear")

# Reviewed English/localization names the bundled catalog spells differently. Each entry keeps
# one canonical identity; ambiguous names (Bishop/Rook Chessmon colors, Rapidmon forms, Whamon
# (Champion) is verified by content) are deliberately absent.
SHEET_ALIASES = {
    "Agumon (Bond of Bravery)": "Agumon -Yuki no Kizuna-",
    "Gabumon (Bond of Friendship)": "Gabumon -Yujo no Kizuna-",
    "Cerberusmon_ Werewolf Mode": "Cerberumon(Werewolf Mode)",
    "Cherubimon (Black)": "Cherubimon (Vice)",
    "Cherubimon (Black) (X Antibody)": "Cherubimon (Vice) (X-Antibody)",
    "Crowmon (2006 Anime Version)": "Yatagaramon (2006)",
    "Gokuumon": "Gokuwmon",
    "Gyuukimon": "Gyukimon",
    "RagnaLoardmon": "Ragna Lordmon",
    "SeitenGokuumon": "Seiten Gokuwmon",
    "Shoutmon (King Version)": "Shoutmon (King Ver.)",
    "UltimateBrachiomon": "Ultimate Brachimon",
    "Volcanomon": "Volcamon",
    "Whamon (Champion)": "Whamon",
}

# A bare sheet name that the catalog keeps as two distinct forms is bound to the documented
# form explicitly. "Falcomon_dmc.zip" ships the 2006 (Savers) design; the classic Falcomon
# keeps its community sheets. Ownership is exclusive: the sheet is never offered for both.
SHEET_SPECIES = {
    "Falcomon": "Falcomon (2006)",
}

SHEET_RE = re.compile(r"^(.+)_dmc\.zip$")
FRAME_RE = re.compile(r"^(\d+)\.png$")


def compact(value: str) -> str:
    value = unicodedata.normalize("NFKD", value).lower()
    return "".join(c for c in value if c.isalnum() and not unicodedata.combining(c))


def catalog_key(name: str) -> str:
    """Mirror CanonicalSpeciesCatalog.key: color qualifiers first, X-Antibody suffix normalized."""
    value = compact(name)
    suffix = "xantibody" if value.endswith("xantibody") else ("x" if value.endswith("x") else "")
    base = value[:-len(suffix)] if suffix else value
    color = None
    for candidate in COLORS:
        if base.endswith(candidate) and base[:-len(candidate)].endswith("mon"):
            color = candidate
            break
    return (color + base[:-len(color)] if color else base) + ("xantibody" if suffix else "")


class SpeciesIndex:
    """Read-only canonical species lookup: id, exact name, compact name and reviewed alias key."""

    def __init__(self, species: list[dict]):
        self.species = species
        self.by_id = {s["id"]: s for s in species}
        self.by_name = {s["name"]: s for s in species}
        self.direct = defaultdict(list)
        self.aliases = defaultdict(list)
        for entry in species:
            self.direct[compact(entry["name"])].append(entry["id"])
            for name in set(entry.get("aliases") or []) | {entry["name"]}:
                self.aliases[catalog_key(name)].append(entry["id"])

    def resolve(self, name: str) -> dict | None:
        if name in self.by_id:
            return self.by_id[name]
        reviewed = SHEET_SPECIES.get(name)
        if reviewed is not None:
            return self.by_name.get(reviewed)
        direct = self.direct.get(compact(name))
        if direct and len(set(direct)) == 1:
            return self.by_id[direct[0]]
        aliased = self.aliases.get(catalog_key(name))
        if aliased:
            unique = list(dict.fromkeys(aliased))
            if len(unique) == 1:
                return self.by_id[unique[0]]
        target = SHEET_ALIASES.get(name)
        return self.by_name.get(target) if target else None

    def alias_is_safe(self, name: str, species: dict) -> bool:
        """A reviewed alias may be added only when it identifies this exact species."""
        if name == species["name"] or name in (species.get("aliases") or []):
            return False
        current = self.resolve(name)
        if current is not None and current["id"] != species["id"]:
            return False
        direct = self.direct.get(compact(name))
        aliased = self.aliases.get(catalog_key(name))
        owners = set(direct or []) | set(aliased or [])
        return not owners or owners == {species["id"]}


def sheet_name(entry: str) -> str | None:
    match = SHEET_RE.match(entry)
    return match.group(1) if match else None


def fingerprint_id(author: str, source: str, paths: list[str], hashes: list[str]) -> str:
    fingerprint = json.dumps([author, source, paths, hashes], sort_keys=True)
    return "dot-" + hashlib.sha256(fingerprint.encode()).hexdigest()[:24]


def decode_sheet(zip: zipfile.ZipFile, name: str) -> dict[str, tuple[bytes, str]]:
    """PNG bytes + converted frame per role. Any mismatch rejects the whole sheet."""
    nested = zipfile.ZipFile(io.BytesIO(zip.read(name + "_dmc.zip")))
    frames: dict[str, tuple[bytes, str]] = {}
    for entry in nested.namelist():
        match = FRAME_RE.match(entry)
        if not match:
            continue
        index = int(match.group(1))
        if index >= len(FRAME_ROLES):
            continue
        png = nested.read(entry)
        try:
            with Image.open(io.BytesIO(png)) as image:
                if image.format != "PNG" or image.size != (48, 48):
                    raise ValueError(f"unexpected frame {entry}: {image.format} {image.size}")
        except Exception as error:
            raise ValueError(f"{name}: {error}") from error
        frames[FRAME_ROLES[index]] = (png, rgb565_frame(png, 48, 48))
    if not frames:
        raise ValueError(f"{name}: no frames")
    return frames


def plan_sets(catalog: dict, pack: zipfile.ZipFile, bulk: zipfile.ZipFile) -> dict:
    """Decide which sheets strengthen the library; pure apart from reading the shipped pack."""
    index = SpeciesIndex(catalog["species"])
    sets = {s["id"]: s for s in catalog["spriteSets"]}
    species_sets = defaultdict(list)
    for entry in catalog["species"]:
        for set_id in entry["dotSprites"].get("setIds") or []:
            if set_id in sets:
                species_sets[entry["id"]].append(set_id)

    frame_cache: dict[str, bytes] = {}

    def frame_bytes(set_id: str, role: str) -> bytes | None:
        entry = sets[set_id]
        path = entry["frames"].get(role)
        if path is None:
            return None
        if path not in frame_cache:
            frame_cache[path] = pack.read(path)
        return frame_cache[path]

    def equivalent(set_id: str, frames: dict[str, tuple[bytes, str]]) -> bool:
        entry = sets[set_id]
        if (entry["width"], entry["height"]) != (48, 48):
            return False
        compared = 0
        for role, (_, raw) in frames.items():
            shipped = frame_bytes(set_id, role)
            if shipped is None:
                continue
            if shipped != raw:
                return False
            compared += 1
        return compared >= 2

    def covers(set_id: str, frames: dict[str, tuple[bytes, str]]) -> bool:
        return all(role in sets[set_id]["frames"] for role in frames)

    sheets: list[tuple[str, dict]] = []
    rejected: list[dict] = []
    unmatched: list[str] = []
    for entry in sorted(bulk.namelist()):
        name = sheet_name(entry)
        if name is None:
            continue
        species = index.resolve(name)
        if species is None:
            unmatched.append(name)
            continue
        try:
            frames = decode_sheet(bulk, name)
        except Exception as error:  # corrupt upstream uploads are reported, never installed
            rejected.append({"sheet": name, "reason": str(error)})
            continue
        sheets.append((name, {"species": species, "frames": frames}))

    # One sheet per species: deterministic choice keeps the augmentation idempotent.
    by_species: dict[str, list[tuple[str, dict]]] = defaultdict(list)
    for name, payload in sheets:
        by_species[payload["species"]["id"]].append((name, payload))

    additions: list[dict] = []
    skipped: list[dict] = []
    for species_id in sorted(by_species):
        candidates = sorted(by_species[species_id], key=lambda item: item[0])
        chosen = None
        skip_reason = None
        for name, payload in candidates:
            existing = species_sets.get(species_id) or []
            if any(equivalent(set_id, payload["frames"]) and covers(set_id, payload["frames"]) for set_id in existing):
                skip_reason = "complete equivalent artwork already shipped"
                break
            if chosen is None:
                chosen = (name, payload)
        if chosen is None:
            skipped.append({"species": candidates[0][1]["species"]["name"], "reason": skip_reason or "nothing to add",
                            "sheets": [name for name, _ in candidates]})
            continue
        name, payload = chosen
        species = payload["species"]
        frames = payload["frames"]
        roles = [role for role in FRAME_ROLES if role in frames]
        paths = [f"omnipet-color/digital-monster-color/{quote(name, safe='')}/frame-{index}.png"
                 for index in range(len(roles))]
        hashes = [hashlib.sha256(frames[role][0]).hexdigest() for role in roles]
        set_id = fingerprint_id(AUTHOR, SOURCE, paths, hashes)
        additions.append({
            "sheet": name, "species": species, "frames": frames, "roles": roles,
            "paths": paths, "hashes": hashes, "setId": set_id,
            "exclusive": name in SHEET_SPECIES,
        })

    return {"index": index, "sets": sets, "speciesSets": species_sets, "additions": additions,
            "skipped": skipped, "rejected": rejected, "unmatched": unmatched}


def unlink_elsewhere(catalog: dict, species: dict, set_id: str, species_sets: dict) -> None:
    """Attach a reviewed sheet to its documented form and detach every other form."""
    for entry in catalog["species"]:
        if entry["id"] == species["id"]:
            continue
        references = entry["dotSprites"].get("setIds") or []
        if set_id in references:
            entry["dotSprites"]["setIds"] = [value for value in references if value != set_id]
            species_sets[entry["id"]] = [value for value in species_sets.get(entry["id"], []) if value != set_id]
    association = species["dotSprites"]
    association["setIds"] = sorted(set(association.get("setIds") or []) | {set_id})
    species_sets[species["id"]] = sorted(set(species_sets.get(species["id"]) or []) | {set_id})


def refresh_defaults(catalog: dict, sets: dict, species_sets: dict) -> None:
    for species in catalog["species"]:
        association = species["dotSprites"]
        members = [sets[set_id] for set_id in species_sets.get(species["id"], []) if set_id in sets]
        association["setIds"] = sorted(set(association.get("setIds") or []))
        association["defaultSetId"] = preferred_set(members)["id"] if members else None


def apply_ownership(assets: Path = ASSETS) -> list[dict]:
    """Enforce reviewed sheet ownership on the shipped catalog (idempotent, pack-neutral)."""
    catalog = read_json(assets / "species_catalog.json")
    index = SpeciesIndex(catalog["species"])
    sets = {entry["id"]: entry for entry in catalog["spriteSets"]}
    species_sets = {entry["id"]: list(entry["dotSprites"].get("setIds") or []) for entry in catalog["species"]}
    moved: list[dict] = []
    for sheet, species_name in SHEET_SPECIES.items():
        target = index.by_name.get(species_name)
        if target is None:
            continue
        for record in sets.values():
            if record["provider"] != PROVIDER or compact(record["name"]) != compact(sheet):
                continue
            owners = [entry["id"] for entry in catalog["species"]
                      if record["id"] in (entry["dotSprites"].get("setIds") or [])]
            if owners == [target["id"]]:
                continue
            unlink_elsewhere(catalog, target, record["id"], species_sets)
            moved.append({"setId": record["id"], "species": target["name"], "previousOwners": owners})
    if moved:
        refresh_defaults(catalog, sets, species_sets)
        write_json(assets / "species_catalog.json", catalog)
    return moved


def build(assets: Path = ASSETS, cache_dir: Path | None = None, offline: bool = False,
          bulk_path: Path | None = None, dry_run: bool = False,
          lock_path: Path | None = LOCK, coverage_path: Path = COVERAGE) -> dict:
    catalog = read_json(assets / "species_catalog.json")
    pack_path = assets / "dot_sprites.zip"
    pack_bytes = pack_path.read_bytes()
    if hashlib.sha256(pack_bytes).hexdigest() != catalog["packSha256"] or len(pack_bytes) != catalog["packBytes"]:
        raise ValueError("Shipped Dot pack does not match its manifest; rebuild before augmenting")

    if bulk_path is None:
        if lock_path is None or not lock_path.is_file():
            raise ValueError("A source lock is required to download the Omnipet archive")
        lock = read_json(lock_path)
        if cache_dir is None:
            raise ValueError("--cache-dir is required to keep the Omnipet download out of the repository")
        cache_dir.mkdir(parents=True, exist_ok=True)
        bulk_path = cache_dir / f"omnipet-color-{lock['sha256'][:16]}.zip"
        if not bulk_path.is_file():
            if offline:
                raise ValueError("Omnipet color archive is not cached for --offline")
            with urllib.request.urlopen(urllib.request.Request(OMNIPET_URL, headers={
                    "User-Agent": "Mozilla/5.0 (compatible; TamersLab sprite builder)"}), timeout=300) as response:
                data = response.read(lock["bytes"] + 1)
            if len(data) != lock["bytes"] or hashlib.sha256(data).hexdigest() != lock["sha256"]:
                raise ValueError("Omnipet color archive differs from the checked-in lock")
            bulk_path.write_bytes(data)
        data = bulk_path.read_bytes()
        if len(data) != lock["bytes"] or hashlib.sha256(data).hexdigest() != lock["sha256"]:
            raise ValueError("Cached Omnipet archive differs from the checked-in lock")
    else:
        data = bulk_path.read_bytes()
    lock_entry = read_json(lock_path) if lock_path is not None and lock_path.is_file() else None
    if lock_entry is not None and hashlib.sha256(data).hexdigest() != lock_entry["sha256"]:
        raise ValueError("Provided Omnipet archive differs from the checked-in lock")

    with zipfile.ZipFile(io.BytesIO(data)) as bulk, zipfile.ZipFile(io.BytesIO(pack_bytes)) as pack:
        plan = plan_sets(catalog, pack, bulk)
        additions = plan["additions"]
        if plan["rejected"]:
            for item in plan["rejected"]:
                print(f"Rejected sheet {item['sheet']}: {item['reason']}")
        if not additions:
            print("Shipped Dot library already contains every stronger Omnipet sheet")
            return {"added": 0, "packBytes": len(pack_bytes)}
        if dry_run:
            print(f"Would add {len(additions)} sets for {len(additions)} species; "
                  f"{len(plan['skipped'])} skip, {len(plan['unmatched'])} unmatched sheets")
            for addition in additions:
                print(f"  + {addition['species']['name']} <- {addition['sheet']} roles={len(addition['roles'])}")
            return {"added": 0, "planned": len(additions)}

    pack_entries: dict[str, bytes] = {}
    with zipfile.ZipFile(io.BytesIO(pack_bytes)) as pack:
        for info in pack.infolist():
            pack_entries[info.filename] = pack.read(info.filename)

    sets = plan["sets"]
    species_sets = plan["speciesSets"]
    index = plan["index"]
    manifest_alias_additions: list[tuple[str, str]] = []
    for addition in additions:
        species = addition["species"]
        set_id = addition["setId"]
        if set_id in sets:
            # A reviewed ownership override may point an artwork set that already ships,
            # including the species it was first attached to, at its documented form only.
            if addition["exclusive"]:
                unlink_elsewhere(catalog, species, set_id, species_sets)
            continue
        if any(existing["spriteId"] == stable_sprite_id(set_id) for existing in sets.values()):
            raise ValueError("Reserved Sprite ID collision for " + set_id)
        frames = addition["frames"]
        role_frames: dict[str, str] = {}
        for role, path in zip(addition["roles"], addition["paths"]):
            _, raw = frames[role]
            frame_path = f"frames/{hashlib.sha256(raw).hexdigest()}.bin"
            pack_entries[frame_path] = raw
            role_frames[role] = frame_path
        level = (species.get("level") or "").strip().lower()
        record = {
            "id": set_id, "spriteId": stable_sprite_id(set_id), "name": species["name"],
            "author": AUTHOR, "source": SOURCE, "donationUrl": None, "format": FORMAT,
            "width": 48, "height": 48, "stage": LEVEL_STAGES.get(level, ""),
            "attribute": ATTRIBUTE_CODES.get((species.get("type") or "").strip(), ""),
            "provider": PROVIDER, "frames": role_frames,
            "sourceImages": dict(zip(addition["roles"], addition["paths"])),
            "sourceHashes": dict(zip(addition["roles"], addition["hashes"])),
        }
        sets[set_id] = record
        association = species["dotSprites"]
        association["setIds"] = sorted(set(association.get("setIds") or []) | {set_id})
        species_sets[species["id"]] = sorted(set(species_sets.get(species["id"]) or []) | {set_id})
        if index.alias_is_safe(addition["sheet"], species):
            species["aliases"] = sorted(set(species.get("aliases") or []) | {addition["sheet"]})
            index.__init__(catalog["species"])
            manifest_alias_additions.append((species["name"], addition["sheet"]))

    refresh_defaults(catalog, sets, species_sets)

    temporary_pack = assets / ".dot_sprites.zip.tmp"
    with zipfile.ZipFile(temporary_pack, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as output:
        for path, raw in sorted(pack_entries.items()):
            info = zipfile.ZipInfo(path, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            output.writestr(info, raw, compresslevel=9)
    temporary_pack.replace(pack_path)

    sources = [source for source in catalog.get("spriteSources", []) if source.get("id") != PROVIDER]
    sources.append({
        "id": PROVIDER, "url": "https://digimon-db.omnipet.app.br/",
        "revision": "sha256:" + lock_entry["sha256"] if lock_entry else "sha256:" + hashlib.sha256(data).hexdigest(),
        "capturedAt": lock_entry["capturedAt"] if lock_entry else date.today().isoformat(),
        "credits": "Bandai; omnipet Digimon Database (digimon-db.omnipet.app.br)",
    })
    catalog["spriteSources"] = sources
    pack_bytes = pack_path.read_bytes()
    catalog["packSha256"] = hashlib.sha256(pack_bytes).hexdigest()
    catalog["packBytes"] = len(pack_bytes)
    catalog["spriteSets"] = sorted(sets.values(), key=lambda item: item["id"])
    write_json(assets / "species_catalog.json", catalog)
    update_coverage(catalog, plan, additions, manifest_alias_additions, assets, pack_bytes,
                    coverage_path)
    print(f"Added {len(additions)} Omnipet sets; {len(manifest_alias_additions)} reviewed aliases; "
          f"pack {len(pack_bytes):,} bytes")
    check(assets)
    return {"added": len(additions), "packBytes": len(pack_bytes), "aliases": manifest_alias_additions}


def update_coverage(catalog: dict, plan: dict, additions: list[dict], alias_additions: list[tuple[str, str]],
                    assets: Path, pack_bytes: bytes, coverage_path: Path = COVERAGE) -> None:
    report = read_json(coverage_path) if coverage_path.is_file() else {}
    sets = {s["id"]: s for s in catalog["spriteSets"]}
    ready = [s for s in catalog["species"] if s.get("kind") == "DIGIMON" and (s.get("dotSprites") or {}).get("setIds")]
    with zipfile.ZipFile(assets / "dot_sprites.zip") as archive:
        unique_frames = len(archive.namelist())
    report.update({
        "sources": catalog.get("spriteSources", []),
        "setsByProvider": dict(Counter(s["provider"] for s in sets.values())),
        "catalogSpecies": len(catalog["species"]), "readyDigimon": len(ready),
        "bundledSets": len(sets), "uniqueFrames": unique_frames, "packBytes": len(pack_bytes),
        "missingDot": [{"id": s["id"], "name": s["name"], "level": s.get("level")}
                       for s in catalog["species"] if s.get("kind") == "DIGIMON" and not (s.get("dotSprites") or {}).get("setIds")],
        "omnipet": {
            "addedSets": len(additions),
            "reviewedAliases": [{"species": species, "alias": alias} for species, alias in alias_additions],
            "skippedComplete": plan["skipped"],
            "rejectedSheets": plan["rejected"],
            "unmatchedSheets": plan["unmatched"],
        },
    })
    write_json(coverage_path, report)


def check(assets: Path = ASSETS) -> None:
    manifest = read_json(assets / "species_catalog.json")
    pack_path = assets / "dot_sprites.zip"
    pack_bytes = pack_path.read_bytes()
    if hashlib.sha256(pack_bytes).hexdigest() != manifest["packSha256"] or len(pack_bytes) != manifest["packBytes"]:
        raise ValueError("Bundled pack checksum mismatch")
    sets = {s["id"]: s for s in manifest["spriteSets"]}
    if len(sets) != len(manifest["spriteSets"]) or len({s["spriteId"] for s in sets.values()}) != len(sets):
        raise ValueError("Duplicate artwork identity")
    checked = set()
    with zipfile.ZipFile(pack_path) as archive:
        for entry in sets.values():
            if entry["spriteId"] >= -1 or "idle_1" not in entry["frames"]:
                raise ValueError("Invalid reserved Sprite identity or missing idle frame")
            for path in entry["frames"].values():
                if path in checked:
                    continue
                raw = archive.read(path)
                if len(raw) != entry["width"] * entry["height"] * 2 or path != f"frames/{hashlib.sha256(raw).hexdigest()}.bin":
                    raise ValueError(f"Invalid frame: {path}")
                checked.add(path)
    species_ids = set()
    for entry in manifest["species"]:
        if entry["id"] in species_ids:
            raise ValueError("Duplicate species identity")
        species_ids.add(entry["id"])
        refs = entry["dotSprites"].get("setIds") or []
        if any(ref not in sets for ref in refs) or (refs and entry["dotSprites"].get("defaultSetId") not in refs):
            raise ValueError(f"Broken artwork association: {entry['name']}")
    print(f"Offline artifact check passed: {len(species_ids)} species, {len(sets)} sets, {len(checked)} frames")


def make_lock(cache_dir: Path, lock_path: Path = LOCK) -> None:
    cache_dir.mkdir(parents=True, exist_ok=True)
    target = cache_dir / "omnipet-color.zip"
    if not target.is_file():
        with urllib.request.urlopen(urllib.request.Request(OMNIPET_URL, headers={
                "User-Agent": "Mozilla/5.0 (compatible; TamersLab sprite builder)"}), timeout=300) as response:
            target.write_bytes(response.read())
    data = target.read_bytes()
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        sheets = {}
        for entry in sorted(archive.namelist()):
            name = sheet_name(entry)
            if name is not None:
                sheets[name] = hashlib.sha256(archive.read(entry)).hexdigest()
    lock = {
        "provider": PROVIDER, "url": OMNIPET_URL, "sha256": hashlib.sha256(data).hexdigest(),
        "bytes": len(data), "capturedAt": date.today().isoformat(),
        "credits": "Bandai; omnipet Digimon Database", "sheets": sheets,
    }
    write_json(lock_path, lock)
    print(f"Wrote {lock_path if not lock_path.is_relative_to(ROOT) else lock_path.relative_to(ROOT)} "
          f"({len(data):,} bytes, {len(sheets)} sheets)")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache-dir", type=Path)
    parser.add_argument("--bulk-path", type=Path, help="already downloaded omnipet color archive")
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--apply-ownership", action="store_true",
                        help="bind reviewed sheets to their documented species form")
    parser.add_argument("--make-lock", action="store_true")
    arguments = parser.parse_args(argv)
    if arguments.check:
        check()
    elif arguments.apply_ownership:
        moved = apply_ownership()
        for item in moved:
            print(f"Moved {item['setId']} from {item['previousOwners'] or 'unowned'} to {item['species']}")
        if not moved:
            print("Reviewed sheet ownership already applied")
        check()
    elif arguments.make_lock:
        if arguments.cache_dir is None:
            parser.error("--cache-dir is required for --make-lock")
        make_lock(arguments.cache_dir)
    else:
        build(assets=ASSETS, cache_dir=arguments.cache_dir, offline=arguments.offline,
              bulk_path=arguments.bulk_path, dry_run=arguments.dry_run)
    return 0


if __name__ == "__main__":
    sys.exit(main())
