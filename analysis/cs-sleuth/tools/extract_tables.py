#!/usr/bin/env python3
"""Extract the ID -> name tables shipped in the CSEE save editor's resources.

Source: csee-switch-editor/Resources/*.txt  (format "<id>:<name>", one per line)
Output: species.json (required deliverable) + skills.json (bonus, used by the
per-record skill fields).
"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "csee-switch-editor" / "Resources"


def parse(name: str):
    rows = []
    for line in (RES / name).read_text(encoding="utf-8-sig").splitlines():
        line = line.rstrip("\r")
        if not line.strip():
            continue
        m = re.match(r"^\s*(\d+)\s*:(.*)$", line)
        if not m:
            raise SystemExit(f"unparsable line in {name}: {line!r}")
        ident = int(m.group(1))
        label = re.sub(r"\s{2,}", " ", m.group(2).strip())
        rows.append({"id": ident, "name": label})
    return rows


def report(tag, rows):
    ids = [r["id"] for r in rows]
    dupes = sorted({i for i in ids if ids.count(i) > 1})
    print(f"{tag}: {len(rows)} entries, id {min(ids)}..{max(ids)}, duplicates={dupes}")
    return ids


species = parse("ID Alphabetized.txt")
ids = report("species", species)
named = [r for r in species if r["id"] not in (0, 65535)]
gaps = [i for i in range(min(named[0]["id"], 1), max(r["id"] for r in named) + 1)
        if i not in set(r["id"] for r in named)]
print(f"  gaps in 1..{max(r['id'] for r in named)}: {len(gaps)} -> {gaps[:20]}")
print(f"  special rows: {[r for r in species if r['id'] in (0, 65535)]}")

species_out = {
    "source": "csee-switch-editor/Resources/ID Alphabetized.txt",
    "source_repo": "M1CR0H4CK3R/Digimon-Story-Cyber-Sleuth-Complete-Edition-Switch-Save-Editor",
    "games": "shared by Cyber Sleuth and Hacker's Memory (single table in the editor)",
    "encoding": "id is the u32 digimonId stored at Digimon+0x04 (record+0x10); 0 = none, 65535 = empty slot",
    "count": len(species),
    "species": species,
}
(ROOT / "species.json").write_text(json.dumps(species_out, indent=2, ensure_ascii=False) + "\n",
                                  encoding="utf-8")

skills = parse("Skills.txt")
report("skills", skills)
(ROOT / "skills.json").write_text(json.dumps({
    "source": "csee-switch-editor/Resources/Skills.txt",
    "encoding": "skill id = u32 DigimonMove.move (record+0xB8 + 8*n); 0 = none",
    "count": len(skills),
    "skills": skills,
}, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

print("wrote species.json, skills.json")
