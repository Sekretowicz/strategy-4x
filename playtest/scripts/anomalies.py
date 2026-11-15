"""Аномалии в отчётах плейтеста каталога: python3 playtest/scripts/anomalies.py каталог [каталог...]

Для стресс-серий (`playtest/specs/stress-*.json`), где важны не медианы, а редкие странности. По каждому каталогу —
сколько партий и чем кончились, затем находки по видам (до 8 примеров на вид):

  DATA       отчёт не на biq/conquests.biq (сумма, verified) или с подменой правил вне ожидаемых
  CRASH      падение хода; VIOLATION — нарушены инварианты мира
  NEGATIVE   отрицательная метрика, которая отрицательной не бывает (кроме излишка еды, дохода, казны, счёта)
  REGRESS    накопительная метрика уменьшилась
  HUGE       юнитов у игрока больше UNITS, город больше POPULATION жителей, технологий больше, чем в файле
  CITYLESS   у державы нет городов, но есть юниты — с какого замера (держава с поселенцем не выбывает)
  FLIPBACK   взятый город вернулся к прежнему владельцу за <= 3 хода переходом: сколько раз и юнитов в нём пропало
  PINGPONG   город сменил владельца больше 5 раз
  DUPNAME    два города с одним именем
  PEACE      город взят силой, бой или война при закреплённом мире
"""
import collections
import glob
import json
import os
import sys

SHA = "1bd610ab1420217f7d64a9214b60c0bc7686e4781a0d6e66590171535495609c"
OVERRIDES = {"barbarians", "victory", "optimalCities", "diplomacy"}
SIGNED = {"food_surplus", "income", "gold", "score"}
MONOTONE = {"techs", "units_built", "buildings_built", "cities_founded", "cities_taken", "cities_lost",
            "barbarian_battles", "player_battles", "trades"}
UNITS = 600
POPULATION = 40


def numbers(values):
    return [x for x in values if isinstance(x, (int, float))]


def check(path, flags, stats):
    r = json.load(open(path, encoding="utf-8"))
    name = os.path.basename(path)[:-5]

    def add(kind, text):
        flags[kind].append(f"{name}: {text}")

    peace = r.get("specification", {}).get("peace")
    turns = r.get("sampleTurns", [])
    stats["games"] += 1
    stats["turns"] += r.get("turnsPlayed") or 0
    stats["end " + str(r.get("end")) + ("/" + r["win"] if r.get("win") else "")] += 1
    biq = r.get("biq", {})
    if biq.get("sha256") != SHA or not biq.get("verified"):
        add("DATA", f"biq {biq.get('sha256')} verified={biq.get('verified')}")
    extra = set(r.get("ruleOverrides", {})) - OVERRIDES
    if extra:
        add("DATA", f"rule overrides {sorted(extra)}")
    if r.get("crash"):
        c = r["crash"]
        add("CRASH", f"turn {c.get('turn')} {c.get('stage')}: {str(c.get('message') or c.get('trace'))[:200]}")
    if (r.get("violations") or {}).get("count"):
        add("VIOLATION", f"{r['violations']['count']}, first {str(r['violations'].get('first'))[:200]}")
    for player, series in r.get("series", {}).items():
        for metric, values in series.items():
            vals = numbers(values)
            if vals and metric not in SIGNED and min(vals) < 0:
                add("NEGATIVE", f"{player}.{metric} min {min(vals)}")
            if metric in MONOTONE:
                for i in range(1, len(values)):
                    a, b = values[i - 1], values[i]
                    if isinstance(a, (int, float)) and isinstance(b, (int, float)) and b < a:
                        add("REGRESS", f"{player}.{metric} {a} -> {b} at turn {turns[i] if i < len(turns) else i}")
                        break
        units = numbers(series.get("units", []))
        if units and max(units) > UNITS:
            add("HUGE", f"{player} units {max(units)}")
        techs = numbers(series.get("techs", []))
        if techs and max(techs) > biq.get("techs", 10 ** 6):
            add("HUGE", f"{player} techs {max(techs)} > {biq.get('techs')}")
        cities = series.get("cities", [])
        if cities and cities[-1] == 0 and units and units[-1] > 0 and max(numbers(cities) or [0]) > 0:
            first = next(i for i in range(len(cities)) if all(x == 0 for x in cities[i:]))
            kinds = {k: v[-1] for k, v in r.get("unitsByType", {}).get(player, {}).items() if v and v[-1]}
            add("CITYLESS", f"{player} from turn {turns[first]} to {turns[-1]}: {kinds}")
        if peace and (series.get("player_battles") or [0])[-1]:
            add("PEACE", f"{player} {series['player_battles'][-1]} battles with players")
    seen = {}
    for c in r.get("cities", []):
        if c.get("population", 0) > POPULATION:
            add("HUGE", f"city {c['name']} population {c['population']}")
        seen.setdefault(c["name"], []).append(c["owner"])
    for city, owners in seen.items():
        if len(owners) > 1:
            add("DUPNAME", f"{city}: {owners}")
    history = collections.defaultdict(list)
    for e in r.get("events", []):
        if e.get("type") == "city_taken":
            stats["taken " + str(e.get("how"))] += 1
            history[e["city"]].append(e)
            if peace and e.get("how") == "captured" and "barbarians" not in (e.get("player"), e.get("from")):
                add("PEACE", f"city taken by force: {e}")
        if e.get("type") == "war" and peace:
            add("PEACE", f"war: {e}")
    back = lost = 0
    for city, changes in history.items():
        if len(changes) > 5:
            add("PINGPONG", f"{city} {len(changes)} times: "
                + " ".join(f"{e['turn']}:{e['player']}({e['how'][0]})" for e in changes[:12]))
        for a, b in zip(changes, changes[1:]):
            if (a["how"] == "captured" and b["how"] == "defected" and b["player"] == a["from"]
                    and b["turn"] - a["turn"] <= 3):
                back += 1
                lost += b.get("garrison", 0)
    if back:
        add("FLIPBACK", f"{back} captured cities flipped back within 3 turns, {lost} units lost in them")


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(2)
    for folder in sys.argv[1:]:
        files = sorted(f for f in glob.glob(os.path.join(folder, "*.json")) if not f.endswith(".spec.json"))
        flags = collections.defaultdict(list)
        stats = collections.Counter()
        for f in files:
            try:
                check(f, flags, stats)
            except (ValueError, KeyError) as e:
                flags["READ"].append(f"{f}: {e!r}")
        ends = ", ".join(f"{k} {v}" for k, v in sorted(stats.items()) if k not in ("games", "turns"))
        print(f"### {folder}: {stats['games']} games, {stats['turns']} turns; {ends}")
        for kind in sorted(flags):
            print(f"  {kind} ({len(flags[kind])})")
            for line in flags[kind][:8]:
                print("    " + line)


main()
