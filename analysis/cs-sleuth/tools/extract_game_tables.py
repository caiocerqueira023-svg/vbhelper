#!/usr/bin/env python3
"""Build the shipped Cyber Sleuth Complete Edition stat tables from the retail PC data.

Input is the CSV output of MVGLTools for three MBE tables extracted from a legitimate local
install (``DSDB.steam.mvgl -> data/*.mbe``):

  * ``digimon_farm_para``  base stats, growth-type id, EXP curve id, max level, memory use
  * ``digimon_common_para`` stage (``level``), element (``attribute``) and type per species
  * ``lvup_para``          per-level stat gains ("gained after 100 level ups")
  * ``experience_table``   the seven ranked EXP curves (level 1..99)

The created-at-level formula was recovered from a real PC save and validated on every owned
Digimon in it: for each stat,

    stored_field = table_base / 100 + growth * (level - 1) / 100      (integer division)

and the save/display conventions are HP display = stored field * 10, other stats display =
stored field. Personality growth rates do not appear in the stored base fields of retail
records. ``tests/CS_REAL_SAVE.md`` records the validation.

Usage (paths relative to the repo root by default):

    python analysis/cs-sleuth/tools/extract_game_tables.py \
        --csv-root analysis/cs-sleuth/extract/csv \
        --out game-save-core/src/main/resources/com/tamerslab/gamesave/cyber_sleuth_stats.json
"""
from __future__ import annotations

import argparse
import csv
import io
import json
import os
import sys

EXPECTED_SPECIES = 375
EXPECTED_GROWTH_ROWS = 11
EXPECTED_CURVE_IDS = {1, 2, 3, 4, 5, 7, 8}
LEVELS = 99


def read_csv(root: str, name: str, filename: str | None = None) -> list[dict]:
    base = os.path.join(root, name, f"{name}.mbe")
    files = [f for f in os.listdir(base) if f.endswith(".csv")]
    if filename is not None:
        files = [f for f in files if f == filename]
    if len(files) != 1:
        raise SystemExit(f"{name}: expected one CSV in {base}, found {files}")
    with io.open(os.path.join(base, files[0]), encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def main() -> int:
    here = os.path.dirname(os.path.abspath(__file__))
    repo = os.path.abspath(os.path.join(here, "..", "..", ".."))
    parser = argparse.ArgumentParser()
    parser.add_argument("--csv-root", default=os.path.join(here, "..", "extract", "csv"))
    parser.add_argument("--out", default=os.path.join(
        repo, "game-save-core", "src", "main", "resources", "com", "tamerslab", "gamesave",
        "cyber_sleuth_stats.json"))
    args = parser.parse_args()
    csv_root = os.path.abspath(args.csv_root)

    farm = {int(r["id"]): r for r in read_csv(csv_root, "digimon_farm_para", "000_digimon.csv")}
    common = {int(r["id"]): r for r in read_csv(csv_root, "digimon_common_para", "000_digimon.csv")}
    lvup = {int(r["id"]): r for r in read_csv(csv_root, "lvup_para", "000_table.csv")}
    curves = {int(r["id"]): r for r in read_csv(csv_root, "experience_table", "000_table.csv")}

    if len(farm) != EXPECTED_SPECIES:
        raise SystemExit(f"expected {EXPECTED_SPECIES} species rows, found {len(farm)}")
    if sorted(lvup) != list(range(1, EXPECTED_GROWTH_ROWS + 1)):
        raise SystemExit(f"unexpected growth rows: {sorted(lvup)}")
    if set(curves) != EXPECTED_CURVE_IDS:
        raise SystemExit(f"unexpected EXP curves: {sorted(curves)}")

    species = []
    for species_id in sorted(farm):
        row = farm[species_id]
        info = common.get(species_id) or {}
        base = [int(row[k]) for k in ("baseHP", "baseSP", "baseATK", "baseDEF", "baseINT", "baseSPD")]
        for value in base:
            if value % 100 != 0:
                raise SystemExit(f"species {species_id}: base stat {value} is not a multiple of 100")
        species.append({
            "id": species_id,
            "base": base,
            "growthType": int(row["growthType"]),
            "curve": int(row["levelCurve"]),
            "maxLevel": int(row["maxLevel"]),
            "memory": int(row["memoryUse"]),
            "stage": int(info.get("level", 0) or 0),
            "element": int(info.get("attribute", 0) or 0),
            "type": int(info.get("type", 0) or 0),
        })

    growth = {}
    for row_id in sorted(lvup):
        row = lvup[row_id]
        growth[str(row_id)] = [int(row[k]) for k in ("HP", "SP", "ATK", "DEF", "INT", "SPD")]

    exp_curves = {}
    for curve_id in sorted(curves):
        row = curves[curve_id]
        exp_curves[str(curve_id)] = [int(row[f"level{level}"]) for level in range(1, LEVELS + 1)]

    payload = {
        "source": "Digimon Story Cyber Sleuth: Complete Edition PC (Steam) DSDB data tables: "
                  "digimon_farm_para/digimon_common_para/lvup_para/experience_table",
        "formula": "stored = base/100 + growth*(level-1)/100; hp display = stored*10",
        "species": species,
        "growth": growth,
        "expCurves": exp_curves,
    }
    text = json.dumps(payload, separators=(",", ":"), ensure_ascii=False)
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    with io.open(args.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
        f.write("\n")
    print(f"wrote {args.out} ({len(text)} bytes, {len(species)} species, "
          f"{len(growth)} growth rows, {len(exp_curves)} EXP curves)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
