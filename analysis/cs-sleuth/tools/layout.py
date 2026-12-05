#!/usr/bin/env python3
"""Compute the Digimon Story Cyber Sleuth: Complete Edition save layout.

Derived from DSCSModLoader's dscs::Savegame / StorySave / Digimon structures
(refs/modloader/include/dscs/Savegame.h, GameContext/*.h) and cross-checked
against the absolute offsets used by the Switch save editors
(csee-switch-editor/MainEditor.cs, refs/analogman/DigimonSaveEditor.py).

Writes layout.json next to this script.
"""
import json
from pathlib import Path

# ---------------------------------------------------------------- leaf structs
S_DIGIMON = 0x234           # static_assert in DigimonContext.h
S_MOVE = 0x08                # DigimonMove
S_SCAN = 0x04                # ScanData {u16 id, u16 rate}
S_SEEN = 0x08               # SeenData {u32 id, u16 state, u16 pad}
S_INV = 24                  # InventoryItem
S_BANKSV = 4 + 4 + 4 + S_DIGIMON      # BankSaveEntry  (0x240)
S_FARMSV = 4 + 4 + 4 + 4 + S_DIGIMON  # FarmSaveEntry  (0x244: extra u32)
S_BATTLEBOX = (1 + 40 + 3) + 11 * S_BANKSV   # SaveBattleBox
S_SETTINGS = 3 * 4 + 6 * 4 + 13 * 4 + 11 * 4  # SettingsData
S_USERSTATS = 95 * 4
S_OBBOX_SUB1 = 4 + 4 + 8 + 4 + 4 + 128 + 5 * 4  # OnlineBattleBox_sub1 (0xAC)
S_PLAYER = 0x2D0             # static_assert
S_LEARNED = 0x0C             # LearnedSkill
S_Q1, S_Q2, S_Q3 = 24, 8, 64  # quest_para_sub1/2/3
S_DL1 = 0x2F8                # DigilineEntry
S_DL2 = 0x234                # DigilineEntry2


def digimon_fields():
    """Offsets inside dscs::Digimon (record offset = 0x0C + this)."""
    f = []
    o = 0
    def add(name, size, note=""):
        nonlocal o
        f.append({"name": name, "offset": o, "size": size, "note": note})
        o += size
    add("uniqueId", 4, "local id of the Digimon in this save")
    add("digimonId", 4, "species id (u32; only low 16 bits used by editors)")
    add("element", 4, "elemental attribute 0..8 (Neutral..Dark)")
    add("type", 4, "0 Free / 1 Virus / 2 Vaccine / 3 Data")
    add("stage", 4, "0 Egg 1 TrainingI 2 TrainingII 3 Rookie 4 Champion 5 Ultimate 6 Mega 7 Ultra 8 Armor 9 Boss")
    add("name", 72, "ASCII, NUL padded")
    add("memoryCost", 2, "party memory")
    add("field19_0x5e", 2)
    add("sortType", 2)
    add("field23_0x62", 2)
    add("sortGeneration", 2)
    add("sortName", 2)
    add("level", 2)
    add("levelCapBonus", 2, "editor label 'Max LVL'")
    add("levelCapBase", 2, "editor label 'Extra Max LVL'")
    add("field32_0x6e", 2)
    add("exp", 4)
    add("growthType", 4, "presumably growth-curve id, never written by editors")
    add("personality", 4, "0 none, 1 Durable..8 Searcher")
    add("currentHP", 4)
    add("baseHP", 4, "display HP = stored * 10 (per editor)")
    add("trainedHP", 2, "display bonus = stored / 100 (per editor)")
    add("field43_0x86", 2)
    add("currentSP", 4)
    add("baseSP", 4)
    add("trainedSP", 2)
    add("baseATK", 2, "stored as baseOff_0x92 in the header")
    add("trainedATK", 2)
    add("baseDEF", 2)
    add("trainedDEF", 2)
    add("baseINT", 2)
    add("trainedINT", 2)
    add("baseSPD", 2)
    add("trainedSPD", 2)
    add("abi", 2)
    add("cam", 2)
    add("field58_0xa6", 2)
    add("move[6]", 6 * S_MOVE, "equipped skills: {u32 kind; u32 skillId}")
    add("learnedMoves[20]", 20 * S_MOVE, "learned pool")
    add("overflowMoves[20]", 20 * S_MOVE, "not touched by any editor")
    add("supportSkill", 4)
    add("numEquipSlots", 2)
    add("equip[3]", 6, "equipment ids")
    add("accessory", 2)
    add("leaderOfFarm", 2, "farm leader flag / island index")
    add("totalTrainedHP", 2)
    add("totalTrainedSP", 2)
    add("totalTrainedATK", 2)
    add("totalTrainedDEF", 2)
    add("totalTrainedINT", 2)
    add("totalTrainedSPD", 2)
    assert o == S_DIGIMON, hex(o)
    return f


def story_fields():
    f = []
    o = 0
    def add(name, size, note=""):
        nonlocal o
        f.append({"name": name, "offset": o, "size": size, "end": o + size, "note": note})
        o += size
    add("scanData[400]", 400 * S_SCAN, "per-game scan rate: {u16 speciesId; u16 percent}")
    add("bank[300]", 300 * S_BANKSV, "DigiBank, 300 slots")
    add("bankSize", 4, "number of used bank slots")
    add("farm[5][10]", 50 * S_FARMSV, "DigiFarm: 5 islands x 10 residents")
    add("party[11]", 11 * S_BANKSV, "active party, 11 slots")
    add("guest[2]", 2 * S_BANKSV, "temporary story guests")
    add("digiFarm", 5 * 0xA8 + 12, "DigiFarmData: 5 x DigiFarmEntry (0xA8) + 12")
    add("inventoryBag[2000]", 2000 * S_INV, "InventoryItem = 24 bytes")
    add("inventoryUnk1[100]", 100 * S_INV)
    add("inventoryUnk2[100]", 100 * S_INV)
    add("pad1", 16)
    add("player", S_PLAYER, "PlayerData")
    add("hackingSkills[30]", 30 * S_LEARNED)
    add("pad2", 8)
    add("questUnk1[350]", 350 * S_Q1)
    add("questUnk2[350]", 350 * S_Q2)
    add("questUnk3[350]", 350 * S_Q2, "same 8-byte quest_para_sub2 as questUnk2")
    add("questUnk4", S_Q3)
    add("digiline1[30]", 30 * S_DL1)
    add("digiline2[30]", 30 * S_DL1)
    add("digiline3[30]", 30 * S_DL1)
    add("digilineUnk[90]", 90 * 4)
    add("digiline4[90]", 90 * S_DL2)
    add("pad3", 16, "modeled as 16; StorySave stride 0x617A0 implies 0x20 (16 bytes unmodeled)")
    return f, o


STORY_STRIDE_SWITCH = 0x617A0  # hmOffset used by both Switch editors
STORY_STRIDE_PC = 0x61790      # exactly what the structs add up to (DSCSModLoader = PC)
SAVE_HEADER = 0xB010           # end of Savegame header == start of saveCS

story, story_size = story_fields()
story_remainder = STORY_STRIDE_SWITCH - story_size

save = []
o = 0
def sadd(name, size, note=""):
    global o
    save.append({"name": name, "offset": o, "size": size, "end": o + size, "note": note})
    o += size

sadd("version", 4, "0x13 (19) on a freshly created PC save")
sadd("flags[626]", 626 * 4, "story/achievement flag bitfield")
sadd("seenData[400]", 400 * S_SEEN, "Field Guide: {u32 entryId; u16 seenState; u16 pad}")
sadd("work[100]", 400)
sadd("settings", S_SETTINGS, "SettingsData")
sadd("stats", S_USERSTATS, "UserStatsData")
sadd("battleBoxData", S_OBBOX_SUB1, "OnlineBattleBox_sub1")
sadd("battleBoxes[6]", 6 * S_BATTLEBOX, "SaveBattleBox = 0x2C + 11 x BankSaveEntry")
sadd("saveCS", STORY_STRIDE_SWITCH, "StorySave (Cyber Sleuth)")
sadd("saveHM", STORY_STRIDE_SWITCH, "StorySave (Hacker's Memory)")

# ------------------------------------------------------------- cross-checks
checks = {}
party = next(x for x in story if x["name"].startswith("party"))
inv = next(x for x in story if x["name"].startswith("inventoryBag"))
player = next(x for x in story if x["name"] == "player")
for label, base in (("CS", next(x for x in save if x["name"] == "saveCS")["offset"]),
                    ("HM", next(x for x in save if x["name"] == "saveHM")["offset"])):
    checks[f"{label}_party0"] = base + party["offset"]
    checks[f"{label}_inventory"] = base + inv["offset"]
    checks[f"{label}_player"] = base + player["offset"]

expect = {
    "CS_party0": 0x3CA9C,      # MainEditor.cs:84
    "CS_inventory": 0x3EB30,   # AnalogMan CS_Inv_Addr
    "CS_player": 0x4B980,      # MainEditor.cs:1655 (gender)
    "HM_party0": 0x9E23C,      # MainEditor.cs:1681 (0x3CA9C + hmOffset)
    "HM_inventory": 0xA02D0,   # AnalogMan HM_Inv_Addr
    "HM_player": 0xAD120,      # MainEditor.cs:3247 (0x4B980 + hmOffset)
}
result = {k: {"computed": hex(v), "expected": hex(expect[k]), "ok": v == expect[k]} for k, v in checks.items()}

out = {
    "leaf_struct_sizes": {
        "Digimon": S_DIGIMON, "BankSaveEntry": S_BANKSV, "FarmSaveEntry": S_FARMSV,
        "SaveBattleBox": S_BATTLEBOX, "SettingsData": S_SETTINGS, "UserStatsData": S_USERSTATS,
        "OnlineBattleBox_sub1": S_OBBOX_SUB1, "PlayerData": S_PLAYER, "InventoryItem": S_INV,
        "DigilineEntry": S_DL1, "DigilineEntry2": S_DL2, "DigiFarmData": 5 * 0xA8 + 12,
    },
    "digimon_fields": digimon_fields(),
    "story_fields": story,
    "story_size_modeled": story_size,
    "story_stride_switch": STORY_STRIDE_SWITCH,
    "story_stride_pc": STORY_STRIDE_PC,
    "file_size_switch": SAVE_HEADER + 2 * STORY_STRIDE_SWITCH,
    "file_size_pc": SAVE_HEADER + 2 * STORY_STRIDE_PC,
    "story_unmodeled_tail": story_remainder,
    "savegame_fields": save,
    "file_size_pc_hex": hex(SAVE_HEADER + 2 * STORY_STRIDE_PC),
    "file_size_switch_hex": hex(SAVE_HEADER + 2 * STORY_STRIDE_SWITCH),
    "cross_checks": result,
}

# absolute anchors for both games
cs = next(x for x in save if x["name"] == "saveCS")["offset"]
hm = next(x for x in save if x["name"] == "saveHM")["offset"]
anchors = []
for f in story:
    anchors.append({"region": f["name"], "story_offset": f["offset"],
                    "cs_abs": cs + f["offset"], "hm_abs": hm + f["offset"]})
out["absolute_regions"] = anchors
out["digimon_abs"] = {
    "cs_party[0]": cs + party["offset"], "cs_party[10]": cs + party["offset"] + 10 * S_BANKSV,
    "cs_bank[0]": cs + next(f for f in story if f["name"].startswith("bank["))["offset"],
    "cs_bank[299]": cs + next(f for f in story if f["name"].startswith("bank["))["offset"] + 299 * S_BANKSV,
    "cs_farm[0][0]": cs + next(f for f in story if f["name"].startswith("farm["))["offset"],
    "cs_farm[4][9]": cs + next(f for f in story if f["name"].startswith("farm["))["offset"] + 49 * S_FARMSV,
    "cs_guest[0]": cs + next(f for f in story if f["name"] == "guest[2]")["offset"],
    "hm_party[0]": hm + party["offset"], "hm_bank[0]": hm + next(f for f in story if f["name"].startswith("bank["))["offset"],
    "hm_farm[0][0]": hm + next(f for f in story if f["name"].startswith("farm["))["offset"],
}

p = Path(__file__).with_name("layout.json")
p.write_text(json.dumps(out, indent=2) + "\n", encoding="utf-8")
print("story_size_modeled", hex(story_size), "switch stride", hex(STORY_STRIDE_SWITCH), "pc stride", hex(STORY_STRIDE_PC), "tail", hex(story_remainder))
print("pc size", hex(SAVE_HEADER + 2 * STORY_STRIDE_PC), SAVE_HEADER + 2 * STORY_STRIDE_PC)
print("switch size", hex(SAVE_HEADER + 2 * STORY_STRIDE_SWITCH), SAVE_HEADER + 2 * STORY_STRIDE_SWITCH)
for k, v in result.items():
    print(k, v)
print("wrote", p)
for a in out["absolute_regions"]:
    print(f'  {a["region"]:22s} story+0x{a["story_offset"]:05X}  CS 0x{a["cs_abs"]:06X}  HM 0x{a["hm_abs"]:06X}')
print("digimon abs:", out["digimon_abs"])
