#!/usr/bin/env python3
"""Проверка правок ИИ серией «до/после» по их метрикам: мир, сорванный союзом в тот же ход; поселенцы, влившиеся
обратно; корабли (боевые и транспорты: построено, атак на корабль); итоги партий.

    python3 fixes_compare.py --runs до=<каталог> после=<каталог>

Каталоги — отчёты standard3-<seed>.json[.gz]; сравнение по общим seed. Печатает Markdown.
"""
import argparse
import collections
import glob
import gzip
import json
import os
import statistics

TRANSPORTS = {"galley", "caravel", "galleon", "transport"}


def load(f):
    return json.load((gzip.open if f.endswith(".gz") else open)(f, "rt", encoding="utf-8"))


def reports(d):
    out = {}
    for f in glob.glob(os.path.join(d, "standard3-*.json*")):
        parts = os.path.basename(f).split(".")[0].split("-")
        if len(parts) == 2 and parts[1].isdigit() and (f.endswith(".json") or f.endswith(".json.gz")):
            out[int(parts[1])] = f
    return out


def game(r):
    ev = r["events"]
    peace = {(e["turn"], frozenset((e["player"], e["with"]))) for e in ev
             if e["type"] == "deal" and any(i.split(": ", 1)[1] == "peace" for i in e["items"])}
    broken_same = sum(1 for e in ev if e["type"] == "deal_broken"
                      and (e["turn"], frozenset((e["player"], e["with"]))) in peace)
    ships = collections.Counter()
    for p, d in r["unitTotals"].items():
        if p == "barbarians":
            continue
        for k, v in d.items():
            if v.get("kind") != "naval":
                continue
            g = "transport" if k in TRANSPORTS else "warship"
            ships[g + "_built"] += v["built"]
            ships[g + "_attacks"] += v.get("attacked", 0)
            if k == "curragh":
                ships["curragh_built"] += v["built"]
            ships[g + "_attacks_on_players"] += v.get("attacked", 0) - v.get("attackedBarbarians", 0)
            ships[g + "_gone"] += v["gone"]
            if k == "carrier":
                ships["carrier_built"] += v["built"]
                ships["carrier_gone"] += v["gone"]
        for k, v in d.items():
            if k in ("fighter", "jet_fighter", "stealth_fighter"):
                ships["fighters_built"] += v["built"]
            if k in ("bomber", "stealth_bomber"):
                ships["bombers_built"] += v["built"]
    s = r["series"]
    return {
        "win": r.get("win") or "none", "turns": r["turnsPlayed"],
        "brokenSame": broken_same, "broken": sum(1 for e in ev if e["type"] == "deal_broken"),
        "joined": sum(x["settlers_joined"][-1] for x in s.values()),
        "settlersBuilt": sum(d.get("settler", {}).get("built", 0) for p, d in r["unitTotals"].items() if p != "barbarians"),
        "cities": sum(x["cities"][-1] for x in s.values()),
        "techsMax": max(x["techs"][-1] for x in s.values()),
        "unitsEnd": sum(x["units"][-1] for x in s.values()),
        "defeated": sum(1 for e in ev if e["type"] == "defeated"),
        "wars": sum(1 for e in ev if e["type"] == "war"),
        "sorties": sum(x.get("sorties", [0])[-1] for x in s.values()),
        "airBattles": sum(x.get("air_battles", [0])[-1] for x in s.values()),
        "interceptorsLost": sum(x.get("interceptors_lost", [0])[-1] for x in s.values()),
        "shotDown": sum(x.get("planes_shot_down", [0])[-1] for x in s.values()),
        **ships,
    }


def med(xs):
    return statistics.median(xs) if xs else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--runs", nargs="+", required=True)
    a = ap.parse_args()
    series = [(x.split("=", 1)[0], reports(x.split("=", 1)[1])) for x in a.runs]
    seeds = sorted(set.intersection(*[set(r) for _, r in series]))
    print(f"Общих seed: {len(seeds)}\n")
    data = {lab: [game(load(rs[s])) for s in seeds] for lab, rs in series}
    labs = [lab for lab, _ in series]
    print("| показатель | " + " | ".join(labs) + " |")
    print("|---|" + "---|" * len(labs))

    def row(name, f):
        print(f"| {name} | " + " | ".join(str(f(data[lab])) for lab in labs) + " |")

    row("победы", lambda g: dict(collections.Counter(x["win"] for x in g).most_common()))
    row("ход конца, медиана", lambda g: med([x["turns"] for x in g]))
    row("мир, сорванный в ход подписания (всего)", lambda g: sum(x["brokenSame"] for x in g))
    row("сорвано сделок (всего)", lambda g: sum(x["broken"] for x in g))
    row("поселенцев построено / влилось обратно, на партию (медиана)",
        lambda g: f"{med([x['settlersBuilt'] for x in g])} / {med([x['joined'] for x in g])}")
    row("влилось обратно, max за партию", lambda g: max(x["joined"] for x in g))
    row("городов к концу, медиана", lambda g: med([x["cities"] for x in g]))
    row("боевых кораблей на партию (медиана) / атак на корабль",
        lambda g: f"{med([x.get('warship_built', 0) for x in g])} / "
                  f"{sum(x.get('warship_attacks', 0) for x in g) / max(1, sum(x.get('warship_built', 0) for x in g)):.2f}")
    row("из них курраг, медиана", lambda g: med([x.get("curragh_built", 0) for x in g]))
    row("транспортов на партию (медиана)", lambda g: med([x.get("transport_built", 0) for x in g]))
    row("атак кораблей на корабли держав, медиана на партию",
        lambda g: med([x.get("warship_attacks_on_players", 0) for x in g]))
    row("транспортов потоплено (пропало) / построено, всего",
        lambda g: f"{sum(x.get('transport_gone', 0) for x in g)} / {sum(x.get('transport_built', 0) for x in g)}")
    row("авианосцев потеряно / построено, всего",
        lambda g: f"{sum(x.get('carrier_gone', 0) for x in g)} / {sum(x.get('carrier_built', 0) for x in g)}")
    row("бомбардировщиков / истребителей на партию (медиана)",
        lambda g: f"{med([x.get('bombers_built', 0) for x in g])} / {med([x.get('fighters_built', 0) for x in g])}")
    row("вылетов на партию (медиана)", lambda g: med([x["sorties"] for x in g]))
    row("воздушных боёв (перехватов) / истребителей в них погибло / сбито самолётов всего, всего",
        lambda g: f"{sum(x['airBattles'] for x in g)} / {sum(x['interceptorsLost'] for x in g)} / "
                  f"{sum(x['shotDown'] for x in g)}")
    row("технологий у лучшей, медиана", lambda g: med([x["techsMax"] for x in g]))
    row("юнитов к концу, медиана", lambda g: med([x["unitsEnd"] for x in g]))
    row("войн / выбыло (всего)", lambda g: f"{sum(x['wars'] for x in g)} / {sum(x['defeated'] for x in g)}")


if __name__ == "__main__":
    main()
