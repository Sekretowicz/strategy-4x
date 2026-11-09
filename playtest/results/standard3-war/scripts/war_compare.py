#!/usr/bin/env python3
"""Сравнение серий «до/после» по войне и военным победам: виды побед, войны (число, длительность, исход), выбывшие,
пик доли жителей лидера (господству нужно 66 %), и итоги выбранных держав.

    python3 war_compare.py --runs до=<каталог> после=<каталог> [--civs germany,zululand]

Каталоги — отчёты партий standard3-<seed>.json[.gz]; сравнение по общим seed. Печатает Markdown. Только стандартная
библиотека.
"""
import argparse
import collections
import glob
import gzip
import json
import os
import statistics


def load(f):
    return json.load((gzip.open if f.endswith(".gz") else open)(f, "rt", encoding="utf-8"))


def reports(d):
    out = {}
    for f in glob.glob(os.path.join(d, "standard3-*.json*")):
        stem = os.path.basename(f).split(".")[0]
        parts = stem.split("-")
        if len(parts) == 2 and parts[1].isdigit() and (f.endswith(".json") or f.endswith(".json.gz")):
            out[int(parts[1])] = f
    return out


def wars(r):
    """Войны пар: (начало, конец, исход)."""
    open_, res = {}, []
    for e in r["events"]:
        if e["type"] == "war":
            open_[frozenset((e["player"], e["with"]))] = e["turn"]
        elif e["type"] == "peace":
            k = frozenset((e["player"], e["with"]))
            if k in open_:
                res.append((open_.pop(k), e["turn"], "peace"))
        elif e["type"] == "defeated":
            for k in [k for k in open_ if e["player"] in k]:
                res.append((open_.pop(k), e["turn"], "defeated"))
    res += [(s, r["turnsPlayed"], "ongoing") for s in open_.values()]
    return res


def game(r, civs):
    P = list(r["series"])
    peak, peak_civ, peak_turn = 0, "", 0
    for i, t in enumerate(r["sampleTurns"]):
        tc = sum(r["series"][p]["citizens"][i] for p in P) or 1
        for p in P:
            s = r["series"][p]
            # Доля жителей: господство упирается в неё (метрика territory считает и воду в границах, а правило
            # господства — только сушу, поэтому долю суши из отчёта не взять).
            v = 100 * s["citizens"][i] / tc
            if v > peak:
                peak, peak_civ, peak_turn = v, p, t
    defeated = [e["player"] for e in r["events"] if e["type"] == "defeated"]
    w = wars(r)
    return {
        "seed": r["seed"], "turns": r["turnsPlayed"], "win": r.get("win") or "none", "winner": r.get("winner") or "-",
        "wars": len(w), "dur": [e - s for s, e, _ in w], "outcome": collections.Counter(o for _, _, o in w),
        "defeated": defeated, "taken": sum(1 for e in r["events"] if e["type"] == "city_taken"),
        "peak": peak, "peakCiv": peak_civ, "peakTurn": peak_turn,
        "civ": {c: {"cities": r["series"][c]["cities"][-1], "taken": r["series"][c]["cities_taken"][-1],
                    "lost": r["series"][c]["cities_lost"][-1], "out": c in defeated,
                    "warsDeclared": sum(1 for e in r["events"] if e["type"] == "war" and e.get("aggressor") == c)}
                for c in civs if c in r["series"]},
    }


def med(xs):
    return statistics.median(xs) if xs else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--runs", nargs="+", required=True, help="метка=каталог")
    ap.add_argument("--civs", default="germany,zululand")
    a = ap.parse_args()
    civs = a.civs.split(",")
    series = [(x.split("=", 1)[0], reports(x.split("=", 1)[1])) for x in a.runs]
    seeds = sorted(set.intersection(*[set(r) for _, r in series]))
    print(f"Общих seed: {len(seeds)} ({seeds[0]}–{seeds[-1]})\n")
    data = {lab: [game(load(rs[s]), civs) for s in seeds] for lab, rs in series}
    labs = [lab for lab, _ in series]
    rows = []

    def row(name, f):
        rows.append((name, [f(data[lab]) for lab in labs]))

    row("победы", lambda g: dict(collections.Counter(x["win"] for x in g).most_common()))
    row("военные победы (domination + conquest)", lambda g: sum(x["win"] in ("domination", "conquest") for x in g))
    row("ход конца: медиана (min–max)", lambda g: f"{med([x['turns'] for x in g])} ({min(x['turns'] for x in g)}–{max(x['turns'] for x in g)})")
    row("войн на партию: медиана", lambda g: med([x["wars"] for x in g]))
    row("длительность войны: медиана (Q1–Q3)", lambda g: (lambda d: f"{med(d)} ({statistics.quantiles(d, n=4)[0]:g}–{statistics.quantiles(d, n=4)[2]:g})")(sum((x["dur"] for x in g), [])))
    row("войн 100+ ходов", lambda g: sum(1 for x in g for d in x["dur"] if d >= 100))
    row("исходы войн", lambda g: dict(sum((x["outcome"] for x in g), collections.Counter())))
    row("городов взято на партию: медиана", lambda g: med([x["taken"] for x in g]))
    row("выбыло держав: всего / медиана на партию / max", lambda g: f"{sum(len(x['defeated']) for x in g)} / {med([len(x['defeated']) for x in g])} / {max(len(x['defeated']) for x in g)}")
    row("пик доли жителей лидера, %: медиана / max", lambda g: f"{med([x['peak'] for x in g]):.1f} / {max(x['peak'] for x in g):.1f}")
    row("партий с пиком жителей ≥ 50 % / ≥ 66 %", lambda g: f"{sum(x['peak'] >= 50 for x in g)} / {sum(x['peak'] >= 66 for x in g)}")
    for c in civs:
        row(f"{c}: побед / выбыл / городов к концу (медиана) / войн объявил (сумма)",
            lambda g, c=c: f"{sum(x['winner'] == c for x in g)} / {sum(x['civ'][c]['out'] for x in g)} / "
                           f"{med([x['civ'][c]['cities'] for x in g])} / {sum(x['civ'][c]['warsDeclared'] for x in g)}")
    print("| показатель | " + " | ".join(labs) + " |")
    print("|---|" + "---|" * len(labs))
    for name, vals in rows:
        print(f"| {name} | " + " | ".join(str(v) for v in vals) + " |")
    print()
    for lab in labs:
        mil = [x for x in data[lab] if x["win"] in ("domination", "conquest")]
        print(f"- {lab}: военные победы — " + (", ".join(f"seed {x['seed']} {x['winner']} {x['win']} на {x['turns']}-м"
                                                       for x in mil) or "нет"))
        top = sorted(data[lab], key=lambda x: -x["peak"])[:5]
        print(f"  выше всех пик: " + ", ".join(f"seed {x['seed']} {x['peakCiv']} {x['peak']:.0f} % на {x['peakTurn']}-м"
                                              for x in top))


if __name__ == "__main__":
    main()
