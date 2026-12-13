"""PreToolUse hook for Write/Edit: playtest sources must not create game definitions by hand.

Game data in playtests comes only from biq/conquests.biq through Civ3Ruleset. The same rule is enforced
for everyone by NoInventedDataTest; this hook stops the edit before it lands.
Reads the tool call as JSON on stdin; exit code 2 blocks the call and shows stderr to Claude.
"""
import json
import re
import sys

DEFINITIONS = ("UnitDef", "CivDef", "TechDef", "BuildingDef", "TerrainDef", "ResourceDef",
               "GovernmentDef", "GameRules", "ExperienceLevel", "JobDef")
FORBIDDEN = re.compile(r"new\s+(" + "|".join(DEFINITIONS) + r")\s*\(")


def main():
    try:
        call = json.load(sys.stdin)
    except ValueError:
        return 0
    args = call.get("tool_input") or {}
    path = (args.get("file_path") or "").replace("\\", "/")
    if "/playtest/" not in path or not path.endswith(".java"):
        return 0
    text = args.get("content") or args.get("new_string") or ""
    found = FORBIDDEN.search(text)
    if not found:
        return 0
    sys.stderr.write(
        "Blocked: playtest code must not create " + found.group(1) + " by hand. Game data in playtests "
        "comes only from biq/conquests.biq: take it from Civ3Ruleset (civ, unit, tech, building, rules) "
        "and change rules only through GameRules.with...().\n")
    return 2


sys.exit(main())
