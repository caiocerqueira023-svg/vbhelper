#!/usr/bin/env python3
"""Build the shipped Time Stranger species/EXP/growth tables from the retail PC game data.

The tables come from `app_0.dx11.mvgl` / the DLC archives (`addcont_*.dx11.mvgl`) via
MVGLTools (`--game=dsts`), converted with `--mode=unpack-mbe`:

  * digimon_status.mbe            592 base species rows (stage, attribute, personality,
                                  growth type, EXP curve, seven base stats)
  * digimon_status_dlc01/02/03/06/17.mbe
                                  the playable DLC species (the ANAMNESIS database predates some
                                  of them and even has the wrong EXP curve for Omnimon Alter-B)
  * digimon_growth.mbe            18 growth curves (99 levels x 7 stats)
  * experience_table.csv          the four EXP curves (100 thresholds)

Names come from the editor database's `char_names` table (localized English), with the
`digimon` table and the internal id as fallbacks. The shipped species set is the playable set
(editor database ids plus every DLC status row), so enemy/NPC-only rows are not offered for
creation.

The EXP array is stored with one leading zero so the Kotlin reader's `row[level]` equals the
retail threshold for that level; growth curves are stored index=level (index 0 unused).

Usage (paths relative to the repo root by default):
    python analysis/time-stranger/tools/extract_game_tables.py \
        --csv-root analysis/time-stranger/extract/csv \
        --db analysis/time-stranger/dstsrc/anamnesis.db \
        --out game-save-core/src/main/resources/com/tamerslab/gamesave/time_stranger_data.json
"""
from __future__ import annotations

import argparse
import csv
import glob
import io
import json
import os
import sqlite3
import sys

STAT_ORDER = ["hp", "sp", "atk", "def", "int", "spi", "spd"]
EXPECTED_GROWTH_CURVES = 18
EXPECTED_EXP_CURVES = {1, 2, 3, 4}


def read_csv(path: str) -> list[list[str]]:
    return list(csv.reader(io.open(path, encoding="utf-8")))


def main() -> int:
    here = os.path.dirname(os.path.abspath(__file__))
    repo = os.path.abspath(os.path.join(here, "..", "..", ".."))
    parser = argparse.ArgumentParser()
    parser.add_argument("--csv-root", default=os.path.join(here, "..", "extract", "csv"))
    parser.add_argument("--db", default=os.path.join(here, "..", "dstsrc", "anamnesis.db"))
    parser.add_argument("--out", default=os.path.join(
        repo, "game-save-core", "src", "main", "resources", "com", "tamerslab", "gamesave",
        "time_stranger_data.json"))
    args = parser.parse_args()
    csv_root = os.path.abspath(args.csv_root)

    status_paths = [os.path.join(csv_root, "digimon_status", "digimon_status.mbe",
                                 "000_digimon_status_data.csv")]
    status_paths += sorted(glob.glob(os.path.join(csv_root, "digimon_status_dlc*",
                                                  "digimon_status_dlc*.mbe",
                                                  "000_digimon_status_data.csv")))
    if len(status_paths) < 5:
        raise SystemExit(f"expected base + DLC digimon_status tables, found {status_paths}")

    real_rows: dict[int, list[str]] = {}
    dlc_ids: set[int] = set()
    for index, path in enumerate(status_paths):
        rows = read_csv(path)[1:]
        for row in rows:
            if not row or not row[0].isdigit():
                continue
            species_id = int(row[0])
            real_rows[species_id] = row
            if index > 0:
                dlc_ids.add(species_id)

    exp_path = os.path.join(csv_root, "digimon_status", "digimon_status.mbe",
                            "001_experience_table.csv")
    exp_rows = read_csv(exp_path)[1:]
    exp_curves: dict[int, list[int]] = {}
    for row in exp_rows:
        if not row or not row[0].isdigit():
            continue
        curve_id = int(row[0])
        values = [int(value) for value in row[1:] if value != ""]
        if len(values) < 99:
            raise SystemExit(f"EXP curve {curve_id} has only {len(values)} thresholds")
        # The Kotlin reader indexes row[level]; retail level L is values[L-1].
        exp_curves[curve_id] = [0] + values[:99]
    if set(exp_curves) != EXPECTED_EXP_CURVES:
        raise SystemExit(f"unexpected EXP curves: {sorted(exp_curves)}")

    growth_files = sorted(glob.glob(os.path.join(csv_root, "digimon_growth",
                                                 "digimon_growth.mbe", "*.csv")))
    if len(growth_files) != EXPECTED_GROWTH_CURVES:
        raise SystemExit(f"expected {EXPECTED_GROWTH_CURVES} growth files, found {growth_files}")
    growth_curves: dict[int, list[list[int]]] = {}
    for path in growth_files:
        rows = read_csv(path)[1:]
        curve: list[list[int]] = [[0] * 7 for _ in range(100)]
        for row in rows:
            if not row or not row[0].isdigit():
                continue
            level = int(row[0])
            if not 1 <= level <= 99:
                continue
            curve[level] = [int(value) for value in row[1:8]]
        growth_curves[len(growth_curves) + 1] = curve

    con = sqlite3.connect(os.path.abspath(args.db))
    con.row_factory = sqlite3.Row
    db_names = {row["id"]: row["name"] for row in con.execute("SELECT id, name FROM digimon")}
    db_playable = set(db_names)
    char_names = {row["internal_id"]: row["name_en"] for row in
                  con.execute("SELECT internal_id, name_en FROM char_names")}
    stage_labels = {}
    attribute_labels = {}
    for row in con.execute("SELECT stage_id, stage FROM digimon"):
        stage_labels.setdefault(int(row["stage_id"]), row["stage"])
    for row in con.execute("SELECT attribute_id, attribute FROM digimon"):
        attribute_labels.setdefault(int(row["attribute_id"]), row["attribute"])
    type_by_id = {row["id"]: row["type"] for row in con.execute("SELECT id, type FROM digimon")}

    playable_ids = db_playable | dlc_ids
    species = []
    for species_id in sorted(playable_ids):
        row = real_rows.get(species_id)
        if row is None:
            raise SystemExit(f"playable species {species_id} has no retail status row")
        internal_id = row[2]
        name = char_names.get(internal_id) or db_names.get(species_id)
        if not name:
            name = internal_id.removeprefix("char_").replace("_", " ").title()
        base = [int(value) for value in row[64:71]]
        if len(base) != 7:
            raise SystemExit(f"species {species_id} has no seven base stats")
        growth = int(row[71])
        exp_curve = int(row[120])
        if growth not in growth_curves:
            raise SystemExit(f"species {species_id} uses missing growth curve {growth}")
        if exp_curve not in exp_curves:
            raise SystemExit(f"species {species_id} uses missing EXP curve {exp_curve}")
        stage_id = int(row[4])
        attribute_id = int(row[6])
        species.append({
            "id": species_id,
            "name": name,
            "stage": stage_labels.get(stage_id, f"Stage {stage_id}"),
            "attribute": attribute_labels.get(attribute_id, f"Attribute {attribute_id}"),
            "type": type_by_id.get(species_id, ""),
            "growth": growth,
            "expCurve": exp_curve,
            "base": base,
        })

    # Keep the existing personality labels; they are a fixed 1..16 table.
    existing = json.load(io.open(args.out, encoding="utf-8")) if os.path.exists(args.out) else {}
    personalities = existing.get("personalities") or {str(i): f"Personality {i}" for i in range(1, 17)}

    payload = {
        "version": 2,
        "statOrder": STAT_ORDER,
        "source": "Digimon Story Time Stranger PC retail data (app_0 + addcont archives): "
                  "digimon_status, digimon_status_dlc01/02/03/06/17, digimon_growth, experience_table",
        "species": species,
        "expCurves": {str(key): value for key, value in sorted(exp_curves.items())},
        "growthCurves": {str(key): value for key, value in sorted(growth_curves.items())},
        "personalities": personalities,
    }
    text = json.dumps(payload, separators=(",", ":"), ensure_ascii=False)
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    with io.open(args.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
        f.write("\n")
    alter_b = next((s for s in species if s["id"] == 693), None)
    print(f"wrote {args.out} ({len(text)} bytes, {len(species)} playable species, "
          f"{len(exp_curves)} EXP curves, {len(growth_curves)} growth curves)")
    print(f"Omnimon Alter-B: expCurve={alter_b['expCurve'] if alter_b else '?'} "
          f"growth={alter_b['growth'] if alter_b else '?'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
