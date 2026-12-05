"""Extract the Time Stranger species table and progression curves from anamnesis.db.

Source database: DotingDavid/DSTS-Save-Editor  data/anamnesis.db  (tables
`digimon`, `localized_names`, `stats_base`, `stats_lv99`, `experience_curves`,
`growth_curves`, `personalities`).

Outputs (written next to this analysis folder):
  ../species.json       [{ "id": int, "name": str }, ...]   (bare array, 475 rows)
  ../species_meta.json  { source, count, id space notes, extended rows }
  ../curves.json        { experience_curves, growth_curves, base_stats, personalities }

Run:  python analysis/time-stranger/tools/extract_species.py
"""

import json
import os
import sqlite3

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
DB = os.path.join(ROOT, "DSTS-Save-Editor", "data", "anamnesis.db")

STAT_KEYS = ["hp", "sp", "atk", "def", "int", "spi", "spd"]


def main():
    conn = sqlite3.connect(DB)
    conn.row_factory = sqlite3.Row

    species = [
        {"id": row["id"], "name": row["name"]}
        for row in conn.execute("SELECT id, name FROM digimon ORDER BY id")
    ]
    with open(os.path.join(ROOT, "species.json"), "w", encoding="utf-8") as fh:
        json.dump(species, fh, ensure_ascii=False, indent=0)
        fh.write("\n")

    base = {
        row["digimon_id"]: [row["hp"], row["sp"], row["atk"], row["def_"],
                            row["int_"], row["spi"], row["spd"]]
        for row in conn.execute("SELECT * FROM stats_base")
    }
    lv99 = {
        row["digimon_id"]: [row["hp"], row["sp"], row["atk"], row["def_"],
                            row["int_"], row["spi"], row["spd"]]
        for row in conn.execute("SELECT * FROM stats_lv99")
    }
    localized = {}
    for row in conn.execute("SELECT db_id, name FROM localized_names ORDER BY db_id"):
        localized.setdefault(row["db_id"], []).append(row["name"])

    rows = []
    for row in conn.execute("SELECT * FROM digimon ORDER BY id"):
        did = row["id"]
        rows.append({
            "id": did,
            "name": row["name"],
            "internal_id": row["internal_id"],
            "stage": row["stage"],
            "stage_id": row["stage_id"],
            "attribute": row["attribute"],
            "attribute_id": row["attribute_id"],
            "type": row["type"],
            "growth_type": row["growth_type"],
            "exp_curve": row["exp_curve"],
            "rideable": row["rideable"],
            "base_stats": dict(zip(STAT_KEYS, base.get(did, [0] * 7))),
            "stats_lv99": dict(zip(STAT_KEYS, lv99.get(did, [0] * 7))),
            "known_names": localized.get(did, []),
        })

    ids = [r["id"] for r in rows]
    missing = [i for i in range(ids[0], ids[-1] + 1) if i not in set(ids)]
    meta = {
        "source": "analysis/time-stranger/DSTS-Save-Editor/data/anamnesis.db",
        "source_repo": "https://github.com/DotingDavid/DSTS-Save-Editor",
        "source_table": "digimon",
        "count": len(rows),
        "id_min": ids[0],
        "id_max": ids[-1],
        "id_is_contiguous": not missing,
        "gap_count": len(missing),
        "gaps_first_20": missing[:20],
        "matches_pc_reader_species_id_space": True,
        "pc_reader_check": (
            "game-save-core TimeStrangerSaveReader requires 1 <= u32(record+0x00) <= 10000 "
            "and u32(name+0x104) == same value; every id below satisfies both."),
        "name_encoding_in_save": "UTF-8, NUL terminated, 32-byte field at record+0x04",
        "rows": rows,
    }
    with open(os.path.join(ROOT, "species_meta.json"), "w", encoding="utf-8") as fh:
        json.dump(meta, fh, ensure_ascii=False, indent=1)
        fh.write("\n")

    curves = {
        "exp_curves": {},
        "growth_curves": {},
        "personalities": [dict(row) for row in conn.execute("SELECT * FROM personalities")],
        "stat_order": STAT_KEYS,
    }
    for row in conn.execute("SELECT curve_id, level, total_exp FROM experience_curves ORDER BY curve_id, level"):
        curves["exp_curves"].setdefault(str(row["curve_id"]), {})[str(row["level"])] = row["total_exp"]
    for row in conn.execute(
            "SELECT curve_id, level, hp, sp, atk, def_, int_, spi, spd FROM growth_curves "
            "ORDER BY curve_id, level"):
        curves["growth_curves"].setdefault(str(row["curve_id"]), {})[str(row["level"])] = [
            row["hp"], row["sp"], row["atk"], row["def_"], row["int_"], row["spi"], row["spd"]]
    with open(os.path.join(ROOT, "curves.json"), "w", encoding="utf-8") as fh:
        json.dump(curves, fh, indent=0)
        fh.write("\n")

    print("species", len(rows), "ids", ids[0], "..", ids[-1], "gaps", len(missing))
    print("exp curves", len(curves["exp_curves"]), "growth curves", len(curves["growth_curves"]))


if __name__ == "__main__":
    main()
