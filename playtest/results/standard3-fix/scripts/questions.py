#!/usr/bin/env python3
"""Ответы на вопросы серии standard3 по сводке summarize.py и отчётам партий: союзы (кто зовёт, кто вступает, начинает
ли союз новую войну), срывы сделок, авиация (вылеты на бомбардировщик), десант, заселение за морем.

    python3 questions.py --sum <каталог сводки> --runs <каталог отчётов standard3-<seed>.json[.gz]>
"""
import argparse
import collections
import csv
import glob
import gzip
import json
import os
import statistics


def load(f):
    return json.load((gzip.open if f.endswith(".gz") else open)(f, "rt", encoding="utf-8"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sum", required=True)
    ap.add_argument("--runs", required=True)
    a = ap.parse_args()
    wars = list(csv.DictReader(open(os.path.join(a.sum, "wars.csv"), encoding="utf-8")))
    deals = list(csv.DictReader(gzip.open(os.path.join(a.sum, "deals.csv.gz"), "rt", encoding="utf-8")))
    spans = collections.defaultdict(list)
    for w in wars:
        spans[(w["seed"], frozenset((w["a"], w["b"])))].append((int(w["start"]), int(w["end"])))

    def at_war(seed, x, y, t):
        return any(s <= t <= e for s, e in spans.get((seed, frozenset((x, y))), []))

    def starts(seed, x, y, t):
        return any(s == t for s, e in spans.get((seed, frozenset((x, y))), []))

    n = inviter_war = joiner_before = joiner_new = 0
    targets = collections.Counter()
    pairs = collections.Counter()
    turns = []
    for d in deals:
        for item in d["items"].split("; "):
            giver, rest = item.split(": ", 1)
            if not rest.startswith("alliance"):
                continue
            target = rest.split()[1]
            joiner = d["with"] if d["player"] == giver else d["player"]
            t = int(d["turn"])
            n += 1
            turns.append(t)
            inviter_war += at_war(d["seed"], giver, target, t)
            joiner_before += at_war(d["seed"], joiner, target, t - 1)
            joiner_new += starts(d["seed"], joiner, target, t)
            targets[target] += 1
            pairs[(giver, joiner)] += 1
    print(f"## Союзы\n\nсоюзов {n}; ход — медиана {statistics.median(turns) if turns else '—'}; зовущий воевал с целью — "
          f"{inviter_war}; вступающий воевал с целью до союза — {joiner_before}; война вступающего с целью началась в ход "
          f"союза — {joiner_new}")
    print("против кого:", dict(targets.most_common()))
    print("частые пары зовущий→вступающий:", dict(pairs.most_common(8)), "\n")

    broken = collections.Counter()
    broken_war = 0
    ended = 0
    sorties = collections.Counter()
    bombers_alive = []
    convoys = landings = sailed = joined = 0
    per_era_sorties = collections.Counter()
    for f in sorted(glob.glob(os.path.join(a.runs, "standard3-*.json*"))):
        stem = os.path.basename(f).split(".")[0]
        if not (f.endswith(".json") or f.endswith(".json.gz")) or not stem.split("-")[-1].isdigit():
            continue
        r = load(f)
        for e in r["events"]:
            if e["type"] == "deal_broken":
                broken[e["player"]] += 1
                broken_war += 1 if e.get("atWar") else 0
        for p, s in r["series"].items():
            ended += s.get("deals_ended", [0])[-1]
            sorties["sorties"] += s.get("sorties", [0])[-1]
            sorties["hit"] += s.get("sorties_hit", [0])[-1]
            sorties["shot"] += s.get("planes_shot_down", [0])[-1]
            sorties["kills"] += s.get("air_kills", [0])[-1]
            convoys += s.get("convoys", [0])[-1]
            landings += s.get("landings", [0])[-1]
            sailed += s.get("colonists_sailed", [0])[-1]
            joined += s.get("settlers_joined", [0])[-1]
        for p, d in r["unitTotals"].items():
            for t in ("bomber", "stealth_bomber", "fighter", "jet_fighter"):
                if t in d:
                    sorties[t + "_built"] += d[t]["built"]
                    sorties[t + "_gone"] += d[t]["gone"]
    print(f"## Сделки\n\nкончилось сделок {ended}; сорвано раньше срока {sum(broken.values())} (в войну {broken_war}); "
          f"кем: {dict(broken)}\n")
    built = sorties["bomber_built"] + sorties["stealth_bomber_built"]
    print(f"## Авиация\n\nбомбардировщиков построено {built}, потеряно {sorties['bomber_gone'] + sorties['stealth_bomber_gone']}; "
          f"истребителей {sorties['fighter_built'] + sorties['jet_fighter_built']}; вылетов {sorties['sorties']} "
          f"(долетели {sorties['hit']}, сбито {sorties['shot']}), убито бомбами {sorties['kills']}; вылетов на "
          f"бомбардировщик за партию — {sorties['sorties'] / max(1, built):.2f}\n")
    print(f"## Море\n\nконвоев замыслов {convoys}, высажено бойцов {landings}; поселенцев отплыло {sailed}, влилось в "
          f"города без места {joined}\n")


if __name__ == "__main__":
    main()
