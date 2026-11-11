#!/usr/bin/env python3
"""Аномалии серии standard3 по отчётам партий и сводке summarize.py: падения, нарушения инвариантов, державы без
городов, казна, поселенцы без дела, формы правления, войны без боёв, брошенные замыслы, застой науки, тихие партии и
выбросы по метрикам партии. Для каждой находки — seed и ход, чтобы её можно было воспроизвести.

    python3 anomalies.py --sum <каталог сводки> --runs <каталог standard3-<seed>.json[.gz]> [--times <каталог *.time>]

Пишет Markdown на stdout. Только стандартная библиотека.
"""
import argparse
import collections
import csv
import glob
import gzip
import json
import os
import statistics

GOV = ['anarchy', 'despotism', 'monarchy', 'communism', 'republic', 'democracy', 'fascism', 'feudalism']


def load(f):
    return json.load((gzip.open if f.endswith(".gz") else open)(f, "rt", encoding="utf-8"))


def reports(d):
    out = {}
    for f in glob.glob(os.path.join(d, "standard3-*.json*")):
        stem = os.path.basename(f).split(".")[0]
        parts = stem.split("-")
        if len(parts) == 2 and parts[1].isdigit() and (f.endswith(".json") or f.endswith(".json.gz")):
            out[int(parts[1])] = f
    return dict(sorted(out.items()))


def q(xs, p):
    xs = sorted(xs)
    k = (len(xs) - 1) * p
    lo = int(k)
    hi = min(lo + 1, len(xs) - 1)
    return xs[lo] + (xs[hi] - xs[lo]) * (k - lo)


def at_idx(st, turn):
    idx = 0
    for i, t in enumerate(st):
        if t <= turn:
            idx = i
    return idx


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sum", required=True)
    ap.add_argument("--runs", required=True)
    ap.add_argument("--times")
    a = ap.parse_args()
    games = {int(g["seed"]): g for g in csv.DictReader(open(os.path.join(a.sum, "games.csv"), encoding="utf-8"))}
    wars = list(csv.DictReader(open(os.path.join(a.sum, "wars.csv"), encoding="utf-8")))

    crashes, violations = [], []
    ghosts, hoards, idle_settlers, gov_change, no_battle_wars = [], [], [], [], []
    abandon_all, tech_stall, quiet, disorder_end = [], [], [], []
    gold_all = []
    abandoned_reason = collections.Counter()
    campaigns = collections.Counter()
    for seed, f in reports(a.runs).items():
        r = load(f)
        st = r["sampleTurns"]
        P = [p["civ"] for p in r["players"]]
        ev = r["events"]
        last = len(st) - 1
        end = r["turnsPlayed"]
        defeated = {e["player"]: e["turn"] for e in ev if e["type"] == "defeated"}
        if r.get("crash"):
            c = r["crash"]
            crashes.append((seed, c.get("turn"), c.get("stage"), c.get("player"), str(c.get("error", c))[:160]))
        if r["violations"]["count"]:
            violations.append((seed, r["violations"]["count"], r["violations"]["first"][:3]))
        # --- города по событиям: когда у державы не осталось городов
        owner = {}
        zero_since = {}
        for e in ev:
            t = e["type"]
            if t == "city_founded":
                owner[e["city"]] = e["player"]
            elif t == "city_taken":
                owner[e["city"]] = e["player"]
            elif t == "city_destroyed":
                owner.pop(e["city"], None)
            else:
                continue
            have = collections.Counter(owner.values())
            for p in P:
                if have[p] == 0 and p not in zero_since and any(v == p for v in [e.get("from")]):
                    zero_since[p] = e["turn"]
                if have[p] > 0:
                    zero_since.pop(p, None)
        settlers_left = collections.Counter(s["player"] for s in r.get("settlersLeft", []))
        for p in P:
            s = r["series"][p]
            if p not in defeated and s["cities"][last] == 0:
                units = s["units"][last]
                where = "; ".join(f"{x['x']},{x['y']} {x['in']} {x['order']}" for x in r.get("settlersLeft", []) if x["player"] == p)
                ghosts.append((seed, p, zero_since.get(p, "?"), end, units, s["settlers"][last], where or "—"))
            if p not in defeated:
                gold_all.append((s["gold"][last], seed, p, end, s["gold"]))
            govs = sorted(set(s["government"]))
            if govs != [1]:
                gov_change.append((seed, p, [GOV[g] for g in govs]))
            if p not in defeated and s["cities"][last] >= 3 and s["disorder"][last] * 2 >= s["cities"][last]:
                disorder_end.append((seed, p, s["disorder"][last], s["cities"][last]))
            # застой науки: самый длинный перерыв между технологиями у державы с городами
            techs = sorted(t["turn"] for t in r["science"][p]["techs"])
            prev, worst, worst_from = 0, 0, 0
            for t in techs + [end if p not in defeated else defeated[p]]:
                if t - prev > worst:
                    worst, worst_from = t - prev, prev
                prev = t
            cities_then = s["cities"][at_idx(st, worst_from + worst)]
            if worst >= 60 and cities_then > 0 and r["science"][p]["learned"] < 83:
                tech_stall.append((seed, p, worst_from, worst_from + worst, worst, r["science"][p]["learned"]))
        # --- поселенцы без дела к концу
        if r.get("settlersLeft"):
            idle_settlers.append((seed, len(r["settlersLeft"]), dict(settlers_left), end))
        # --- замыслы
        planned = collections.Counter(e["player"] for e in ev if e["type"] == "campaign_planned")
        won = collections.Counter(e["player"] for e in ev if e["type"] == "campaign_won")
        aband = collections.Counter(e["player"] for e in ev if e["type"] == "campaign_abandoned")
        for e in ev:
            if e["type"] == "campaign_abandoned":
                abandoned_reason["atWar" if e.get("atWar") else "peace"] += 1
            if e["type"].startswith("campaign_"):
                campaigns[e["type"]] += 1
        for p in P:
            if planned[p] >= 8 and won[p] == 0:
                abandon_all.append((seed, p, planned[p], aband[p], won[p]))
        # --- войны без боёв: ни одна сторона не прибавила боёв с игроками за замеры войны и городов не взято
        for w in [w for w in wars if int(w["seed"]) == seed]:
            s0, e0 = int(w["start"]), int(w["end"])
            if e0 - s0 < 20 or int(w["citiesChangedHands"]):
                continue
            i0, i1 = at_idx(st, s0), at_idx(st, e0)
            if i1 <= i0:
                continue
            fought = sum(r["series"][x]["player_battles"][i1] - r["series"][x]["player_battles"][i0] for x in (w["a"], w["b"]))
            if fought == 0:
                no_battle_wars.append((seed, w["a"], w["b"], s0, e0, w["outcome"]))
        g = games[seed]
        if int(g["wars"]) <= 1 or int(g["citiesTaken"]) <= 5:
            quiet.append((seed, g["wars"], g["citiesTaken"], g["deals"], g["turnsPlayed"], g["winner"], g["winKind"]))

    pr = print
    pr("## Падения и инварианты\n")
    pr(f"- падений (`crash`): {len(crashes)}" + ("".join(f"\n  - seed {c[0]}, ход {c[1]}, стадия {c[2]}, игрок {c[3]}: {c[4]}" for c in crashes)))
    pr(f"- партий с `world.violations` > 0: {len(violations)}" + "".join(f"\n  - seed {v[0]}: {v[1]} — {v[2]}" for v in violations))
    pr()
    pr("## Державы без городов, но не выбывшие (к концу партии)\n")
    pr(f"всего {len(ghosts)} в {len({x[0] for x in ghosts})} партиях\n")
    pr("| seed | держава | без городов с хода | конец | юнитов | поселенцев | поселенец без дела: клетка, где, приказ |")
    pr("|---|---|---|---|---|---|---|")
    for x in ghosts:
        pr("| " + " | ".join(map(str, x)) + " |")
    pr()
    golds = [x[0] for x in gold_all]
    if golds:
        thr = q(golds, .75) + 3 * (q(golds, .75) - q(golds, .25))
        pr("## Казна живых держав к концу\n")
        pr(f"медиана {statistics.median(golds):.0f}, Q1–Q3 {q(golds, .25):.0f}–{q(golds, .75):.0f}, max {max(golds)}; "
           f"выбросы (> Q3 + 3·IQR = {thr:.0f}):\n")
        for x in sorted([x for x in gold_all if x[0] > thr], reverse=True)[:25]:
            pr(f"- seed {x[1]}, {x[2]}: {x[0]} к ходу {x[3]} (ряд по 20 ходов, последние 6: {x[4][-6:]})")
        pr()
    pr("## Поселенцы без дела к концу (`settlersLeft`)\n")
    n = [x[1] for x in idle_settlers]
    pr(f"партий с ними {len(idle_settlers)}; всего {sum(n)}; на партию (среди всех) медиана "
       f"{statistics.median(n + [0] * (len(games) - len(n))) if games else 0}; больше всего:\n")
    for x in sorted(idle_settlers, key=lambda x: -x[1])[:10]:
        pr(f"- seed {x[0]}: {x[1]} ({x[2]}), конец {x[3]}")
    pr()
    pr("## Формы правления\n")
    pr(f"державу, сменившую деспотию хоть раз: {len(gov_change)} из {len(games) * 8}" +
       "".join(f"\n- seed {x[0]}, {x[1]}: {x[2]}" for x in gov_change[:20]))
    pr()
    pr("## Войны дольше 20 ходов без боёв между державами и без взятых городов\n")
    pr(f"(по счётчику `player_battles` обеих сторон между замерами — грубо: бои с третьими тоже считаются, поэтому это "
       f"нижняя оценка) — {len(no_battle_wars)} из {len(wars)}\n")
    for x in no_battle_wars[:30]:
        pr(f"- seed {x[0]}: {x[1]}–{x[2]}, ходы {x[3]}–{x[4]}, {x[5]}")
    pr()
    long_wars = sorted([w for w in wars if int(w["duration"]) >= 100], key=lambda w: -int(w["duration"]))
    pr("## Затяжные войны: 100 ходов и дольше\n")
    pr(f"{len(long_wars)} из {len(wars)}\n")
    for w in long_wars[:30]:
        pr(f"- seed {w['seed']}: {w['a']}–{w['b']}, ходы {w['start']}–{w['end']} ({w['duration']}), {w['outcome']}, "
           f"городов сменило хозяина {w['citiesChangedHands']}")
    pr()
    pr("## Замыслы\n")
    pr(f"события: {dict(campaigns)}; брошенные — на войне {abandoned_reason['atWar']}, без войны {abandoned_reason['peace']}\n")
    pr(f"державы с ≥ 8 замыслами и ни одним удачным: {len(abandon_all)}\n")
    for x in abandon_all[:30]:
        pr(f"- seed {x[0]}, {x[1]}: задумано {x[2]}, брошено {x[3]}, удалось {x[4]}")
    pr()
    pr("## Застой науки: ≥ 60 ходов без новой технологии у державы с городами\n")
    pr(f"{len(tech_stall)} случаев\n")
    for x in sorted(tech_stall, key=lambda x: -x[4])[:25]:
        pr(f"- seed {x[0]}, {x[1]}: ходы {x[2]}–{x[3]} ({x[4]} ходов), технологий к концу {x[5]}")
    pr()
    pr("## Беспорядки к концу: половина городов державы и больше\n")
    for x in disorder_end[:20]:
        pr(f"- seed {x[0]}, {x[1]}: {x[2]} из {x[3]} городов")
    if not disorder_end:
        pr("нет")
    pr()
    pr("## Тихие партии: ≤ 1 войны или ≤ 5 взятых городов\n")
    pr("| seed | войн | городов взято | сделок | ходов | победитель | победа |")
    pr("|---|---|---|---|---|---|---|")
    for x in quiet:
        pr("| " + " | ".join(map(str, x)) + " |")
    pr()
    pr("## Выбросы по метрикам партии (за Q1 − 2·IQR или Q3 + 2·IQR)\n")
    for key in ["turnsPlayed", "wars", "deals", "alliances", "defeatedCount", "citiesFounded", "citiesTaken",
                "citiesDestroyed", "maxTechs", "minTechs", "unitsEnd", "airBuilt", "settlersLeft", "barbarians",
                "freeLandPctEnd", "lastCityFounded", "spacePartsBuilt"]:
        vals = [(float(g[key]), s) for s, g in games.items() if g.get(key) not in ("", None)]
        if len(vals) < 4:
            continue
        xs = [v for v, _ in vals]
        q1, q3 = q(xs, .25), q(xs, .75)
        lo, hi = q1 - 2 * (q3 - q1), q3 + 2 * (q3 - q1)
        out = sorted([(v, s) for v, s in vals if v < lo or v > hi])
        if out and q3 > q1:
            pr(f"- `{key}` (Q1–Q3 {q1:g}–{q3:g}): " + ", ".join(f"seed {s} — {v:g}" for v, s in out))
    pr()
    if a.times:
        ts = []
        for f in glob.glob(os.path.join(a.times, "*.time")):
            seed, t0, t1, rc = open(f).read().split()
            ts.append((int(t1) - int(t0), int(seed), int(rc)))
        if ts:
            xs = [t for t, _, _ in ts]
            pr("## Время на партию по часам (своя JVM на партию, 4 одновременно на 4 ядрах)\n")
            pr(f"партий {len(ts)}; секунд: min {min(xs)}, медиана {statistics.median(xs)}, max {max(xs)}, сумма {sum(xs)}; "
               f"ненулевой код выхода: {[s for t, s, rc in ts if rc]}")
            pr(f"самые долгие: {sorted(ts, reverse=True)[:5]}")


if __name__ == "__main__":
    main()
