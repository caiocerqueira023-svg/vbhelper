"""Fast, offline checks for the Omnipet Dot-sprite augmentation pipeline."""
import hashlib
import io
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from PIL import Image

from tools.augment_dot_sprites import (
    AUTHOR, SOURCE, SpeciesIndex, build, check, decode_sheet, fingerprint_id, sheet_name,
)
from tools.build_dot_sprites import preferred_set, rgb565_frame, stable_sprite_id, write_json

ROLES = ["idle_1", "idle_2", "happy", "angry", "train_1", "train_2", "atk_1", "atk_2",
         "eat_1", "eat_2", "refuse", "sleep_1", "sleep_2", "sick", "lose"]


def frame(color, size=48):
    image = Image.new("RGBA", (size, size), color)
    stream = io.BytesIO()
    image.save(stream, format="PNG")
    return stream.getvalue()


def sheet_zip(entries: dict[str, dict[int, bytes]]) -> bytes:
    stream = io.BytesIO()
    with zipfile.ZipFile(stream, "w") as output:
        for name, frames in entries.items():
            inner = io.BytesIO()
            with zipfile.ZipFile(inner, "w") as nested:
                for index, png in frames.items():
                    nested.writestr(f"{index}.png", png)
            output.writestr(f"{name}_dmc.zip", inner.getvalue())
    return stream.getvalue()


def colored_sheet(color) -> dict[int, bytes]:
    return {index: frame(color) for index in range(15)}


class SpeciesIndexTest(unittest.TestCase):
    def species(self):
        return [
            {"id": "digimon.gokuwmon", "name": "Gokuwmon", "aliases": [], "kind": "DIGIMON",
             "dotSprites": {"defaultSetId": None, "setIds": []}},
            {"id": "digimon.other", "name": "Othermon", "aliases": ["Shared"], "kind": "DIGIMON",
             "dotSprites": {"defaultSetId": None, "setIds": []}},
        ]

    def test_reviewed_alias_reaches_its_canonical_identity(self):
        index = SpeciesIndex(self.species())
        self.assertEqual("digimon.gokuwmon", index.resolve("Gokuumon")["id"])
        self.assertTrue(index.alias_is_safe("Gokuumon", index.by_id["digimon.gokuwmon"]))

    def test_alias_is_rejected_when_another_species_owns_the_spelling(self):
        index = SpeciesIndex(self.species())
        self.assertFalse(index.alias_is_safe("Shared", index.by_id["digimon.gokuwmon"]))
        self.assertFalse(index.alias_is_safe("Gokuwmon", index.by_id["digimon.gokuwmon"]))

    def test_unknown_and_ambiguous_sheet_names_stay_unresolved(self):
        self.assertIsNone(SpeciesIndex(self.species()).resolve("BishopChessmon"))

    def test_shared_sheet_name_binds_to_its_documented_form_only(self):
        species = [
            {"id": "digimon.falcomon", "name": "Falcomon", "aliases": ["Falcomon"],
             "kind": "DIGIMON", "dotSprites": {"defaultSetId": None, "setIds": []}},
            {"id": "digimon.falcomon2006", "name": "Falcomon (2006)",
             "aliases": ["Falcomon 2006 Anime Version"], "kind": "DIGIMON",
             "dotSprites": {"defaultSetId": None, "setIds": []}},
        ]
        index = SpeciesIndex(species)
        self.assertEqual("digimon.falcomon2006", index.resolve("Falcomon")["id"])
        self.assertFalse(index.alias_is_safe("Falcomon", index.by_id["digimon.falcomon2006"]))

    def test_sheet_entry_name_requires_the_expected_suffix(self):
        self.assertEqual("Agumon", sheet_name("Agumon_dmc.zip"))
        self.assertIsNone(sheet_name("Agumon_penc.zip"))
        self.assertIsNone(sheet_name("readme.txt"))


class SheetDecodeTest(unittest.TestCase):
    def test_every_colored_frame_maps_to_its_shared_role_order(self):
        archive = sheet_zip({"Testmon": {index: frame((index * 10, 20, 30, 255)) for index in range(15)}})
        with tempfile.NamedTemporaryFile(suffix=".zip", delete=False) as handle:
            handle.write(archive)
            handle.flush()
        with zipfile.ZipFile(handle.name) as bulk:
            decoded = decode_sheet(bulk, "Testmon")
        self.assertEqual(ROLES, list(decoded.keys()))
        self.assertEqual(rgb565_frame(frame((0, 20, 30, 255)), 48, 48), decoded["idle_1"][1])

    def test_special_only_and_corrupt_sheets_are_rejected_before_install(self):
        archive = sheet_zip({
            "Special": {15: frame((1, 2, 3, 255))},
            "Broken": {0: frame((1, 2, 3, 255), 9), 1: frame((1, 2, 3, 255))},
        })
        with tempfile.NamedTemporaryFile(suffix=".zip", delete=False) as handle:
            handle.write(archive)
            handle.flush()
        with zipfile.ZipFile(handle.name) as bulk:
            with self.assertRaises(ValueError):
                decode_sheet(bulk, "Special")
            with self.assertRaises(ValueError):
                decode_sheet(bulk, "Broken")


class AugmentBuildTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.root = Path(self.directory.name)
        self.assets = self.root / "assets"
        self.assets.mkdir()
        self.lock = self.root / "lock.json"
        self.coverage = self.root / "coverage.json"
        self.bulk = self.root / "omnipet.zip"

    def tearDown(self):
        self.directory.cleanup()

    def species(self, name="Newmon", set_ids=(), default=None):
        return {"id": "digimon." + name.lower(), "name": name, "aliases": [], "kind": "DIGIMON",
                "level": "Child", "type": "Vaccine", "profile": None, "specialMoves": [],
                "cardSlots": [], "dotSprites": {"defaultSetId": default, "setIds": list(set_ids)}}

    def existing_set(self, set_id, frames, author="Bandai", source="Digitama Hatchery dot idle",
                     provider="digitama-hatchery"):
        return {"id": set_id, "spriteId": stable_sprite_id(set_id), "name": "Existing",
                "author": author, "source": source, "donationUrl": None, "format": 100,
                "width": 48, "height": 48, "stage": "2", "attribute": "3",
                "provider": provider, "frames": frames, "sourceImages": {}, "sourceHashes": {}}

    def write_assets(self, species, sets, pack_entries):
        pack = self.assets / "dot_sprites.zip"
        with zipfile.ZipFile(pack, "w", zipfile.ZIP_DEFLATED) as output:
            for path, raw in sorted(pack_entries.items()):
                output.writestr(path, raw)
        byte = pack.read_bytes()
        catalog = {"schemaVersion": 1, "speciesRevision": "test", "spriteRevision": "test",
                   "speciesSource": "test", "spriteSource": "test", "spriteSources": [],
                   "species": species, "spriteSets": sets,
                   "packSha256": hashlib.sha256(byte).hexdigest(), "packBytes": len(byte)}
        write_json(self.assets / "species_catalog.json", catalog)

    def write_source(self, archive):
        self.bulk.write_bytes(archive)
        with zipfile.ZipFile(io.BytesIO(archive)) as bulk:
            sheets = {sheet_name(entry): hashlib.sha256(bulk.read(entry)).hexdigest()
                      for entry in bulk.namelist() if sheet_name(entry)}
        write_json(self.lock, {"provider": "omnipet", "url": "https://example.test/color",
                               "sha256": hashlib.sha256(archive).hexdigest(), "bytes": len(archive),
                               "capturedAt": "2026-12-06", "credits": "test", "sheets": sheets})

    def augment(self):
        return build(assets=self.assets, bulk_path=self.bulk, lock_path=self.lock,
                     coverage_path=self.coverage)

    def test_missing_art_gains_the_complete_sheet_and_becomes_the_default(self):
        self.write_assets([self.species()], [], {})
        self.write_source(sheet_zip({"Newmon": colored_sheet((20, 40, 60, 255))}))
        result = self.augment()
        self.assertEqual(1, result["added"])
        check(self.assets)
        catalog = json.loads((self.assets / "species_catalog.json").read_text())
        added = [s for s in catalog["spriteSets"] if s["provider"] == "omnipet"]
        self.assertEqual(1, len(added))
        self.assertEqual(48, added[0]["width"])
        self.assertEqual("3", added[0]["attribute"])
        self.assertEqual(sorted(ROLES), sorted(added[0]["frames"].keys()))
        self.assertEqual(added[0]["id"], catalog["species"][0]["dotSprites"]["defaultSetId"])
        self.assertEqual(["omnipet"], [s["id"] for s in catalog["spriteSources"]])
        coverage = json.loads(self.coverage.read_text())
        self.assertEqual(1, coverage["omnipet"]["addedSets"])

    def test_idle_only_default_is_replaced_but_the_rip_stays_selectable(self):
        png = frame((10, 20, 30, 255))
        raw = rgb565_frame(png, 48, 48)
        path = f"frames/{hashlib.sha256(raw).hexdigest()}.bin"
        species = self.species("Oldmon", ["dot-old"], "dot-old")
        sets = [self.existing_set("dot-old", {"idle_1": path})]
        self.write_assets([self.species(), species], sets, {path: raw})
        self.write_source(sheet_zip({"Oldmon": colored_sheet((200, 100, 50, 255))}))
        self.augment()
        catalog = json.loads((self.assets / "species_catalog.json").read_text())
        old = next(s for s in catalog["species"] if s["name"] == "Oldmon")
        added = next(s for s in catalog["spriteSets"] if s["provider"] == "omnipet")
        self.assertEqual(added["id"], old["dotSprites"]["defaultSetId"])
        self.assertEqual(15, len(added["frames"]))
        self.assertIn("dot-old", old["dotSprites"]["setIds"])
        check(self.assets)

    def test_complete_equivalent_artwork_is_not_duplicated(self):
        png = frame((5, 6, 7, 255))
        raw = rgb565_frame(png, 48, 48)
        path = f"frames/{hashlib.sha256(raw).hexdigest()}.bin"
        frames = {role: path for role in ROLES}
        species = self.species("Newmon", ["dot-complete"], "dot-complete")
        sets = [self.existing_set("dot-complete", frames, source="Digimon Color Ver. 1",
                                  provider="dmc-sprites")]
        self.write_assets([species], sets, {path: raw})
        self.write_source(sheet_zip({"Newmon": colored_sheet((5, 6, 7, 255))}))
        result = self.augment()
        self.assertEqual(0, result["added"])
        catalog = json.loads((self.assets / "species_catalog.json").read_text())
        self.assertEqual(["dot-complete"], catalog["species"][0]["dotSprites"]["setIds"])

    def test_build_is_idempotent_on_a_second_run(self):
        self.write_assets([self.species()], [], {})
        self.write_source(sheet_zip({"Newmon": colored_sheet((40, 50, 60, 255))}))
        first = self.augment()
        second = self.augment()
        self.assertEqual(1, first["added"])
        self.assertEqual(0, second["added"])
        check(self.assets)

    def test_reviewed_sheet_moves_from_the_classic_form_to_2006(self):
        png = frame((9, 8, 7, 255))
        raw = rgb565_frame(png, 48, 48)
        path = f"frames/{hashlib.sha256(raw).hexdigest()}.bin"
        frames = {role: path for role in ROLES}
        paths = [f"omnipet-color/digital-monster-color/Falcomon/frame-{index}.png" for index in range(len(ROLES))]
        hashes = [hashlib.sha256(png).hexdigest() for _ in ROLES]
        set_id = fingerprint_id(AUTHOR, SOURCE, paths, hashes)
        classic = self.species("Falcomon", [set_id], set_id)
        classic["aliases"] = ["Falcomon"]
        modern = self.species("Falcomon (2006)")
        modern["aliases"] = ["Falcomon 2006 Anime Version"]
        shipped = {"id": set_id, "spriteId": stable_sprite_id(set_id), "name": "Falcomon",
                   "author": AUTHOR, "source": SOURCE, "format": 3, "provider": "omnipet",
                   "width": 48, "height": 48, "frames": frames}
        self.write_assets([classic, modern], [shipped], {path: raw})
        self.write_source(sheet_zip({"Falcomon": colored_sheet((9, 8, 7, 255))}))
        self.augment()
        check(self.assets)
        catalog = json.loads((self.assets / "species_catalog.json").read_text())
        by_name = {entry["name"]: entry for entry in catalog["species"]}
        self.assertEqual([], by_name["Falcomon"]["dotSprites"]["setIds"])
        self.assertEqual([set_id], by_name["Falcomon (2006)"]["dotSprites"]["setIds"])
        self.assertEqual(set_id, by_name["Falcomon (2006)"]["dotSprites"]["defaultSetId"])
        self.assertIsNone(by_name["Falcomon"]["dotSprites"]["defaultSetId"])
        self.assertEqual(0, self.augment()["added"])

    def test_default_ranking_prefers_the_complete_official_sheet(self):
        new = {"id": "dot-new", "spriteId": -5, "name": "Newmon", "author": "Bandai",
               "source": "Omnipet", "format": 3, "provider": "omnipet",
               "frames": {role: "frames/x.bin" for role in ROLES}}
        old = {"id": "dot-old", "spriteId": -6, "name": "Oldmon", "author": "Bandai",
               "source": "Digitama Hatchery dot idle", "format": 100, "provider": "digitama-hatchery",
               "frames": {"idle_1": "frames/x.bin"}}
        self.assertEqual(new, preferred_set([old, new]))


if __name__ == "__main__":
    unittest.main()
