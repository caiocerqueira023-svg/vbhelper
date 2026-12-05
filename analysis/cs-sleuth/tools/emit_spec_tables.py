#!/usr/bin/env python3
"""Render the markdown tables used by SPEC.md from layout.json (computed model)."""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
data = json.loads((HERE / "layout.json").read_text(encoding="utf-8"))

REC = 0x0C          # Digimon starts 12 bytes into a 0x240-byte record
out = []

out.append("### A. Savegame (file) layout\n")
out.append("| offset | size | field | notes |")
out.append("|---|---|---|---|")
for f in data["savegame_fields"]:
    out.append(f'| 0x{f["offset"]:05X} | 0x{f["size"]:X} | `{f["name"]}` | {f["note"]} |')
out.append(f'| 0x{data["file_size_switch_hex"][2:].upper()} | | **EOF (Switch, 843 600 B)** | |')
out.append(f'| 0x{data["file_size_pc_hex"][2:].upper()} | | **EOF (PC, 843 568 B)** | |')

out.append("\n### B. StorySave (one per game) layout\n")
out.append("| story offset | size | field | CS abs (0x0B010+) | HM abs switch (0x6C7B0+) |")
out.append("|---|---|---|---|---|")
for f in data["story_fields"]:
    out.append(f'| 0x{f["offset"]:05X} | 0x{f["size"]:X} | `{f["name"]}` | 0x{f["end"] and (0xB010 + f["offset"]):06X} | 0x{(0x6C7B0 + f["offset"]):06X} |')

out.append("\n### C. Digimon record (stride 0x240, fields are `record + 0x0C + n`)\n")
out.append("| record off | size | struct field | notes |")
out.append("|---|---|---|---|")
for f in data["digimon_fields"]:
    out.append(f'| 0x{REC + f["offset"]:03X} | {f["size"]} | `{f["name"]}` | {f["note"]} |')
out.append(f'| 0x{REC + 0x234:03X} | | end of Digimon (0x234 = 564) | record total 0x240 = 576 |')

print("\n".join(out))
