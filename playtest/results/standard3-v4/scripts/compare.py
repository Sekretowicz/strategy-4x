#!/usr/bin/env python3
"""Сравнение двух серий standard3 «до/после» по сводкам summarize.py и сырым отчётам партий.

С --unpaired серии сравниваются распределениями по всем seed каждой (seed у серий разные: v3 — 101–200, v4 — 1–100),
иначе — по общим seed.

    python3 compare.py --before <sum до> --after <sum после> --before-runs <отчёты до> --after-runs <отчёты после>

Сводки — каталоги, которые пишет summarize.py (games.csv, players.csv, wars.csv, units.csv, deals.csv.gz); отчёты —
standard3-<seed>.json[.gz]. Сравнение идёт по общим seed. Печатает Markdown. Только стандартная библиотека.
"""
import argparse
import collections
import csv
import glob
import gzip
import json
import os
import statistics

TURNS = [100, 200, 300, 400, 500]
NEW = ["sorties", "sorties_hit", "planes_shot_down", "air_kills", "volleys", "volley_kills", "convoys", "landings",
       "ship_attacks", "colonists_sailed", "settlers_joined", "deals_broken", "deals_ended"]


def rows(d, name):
    p = os.path.join(d, name)
    if name.endswith(".gz"):
        return list(csv.DictReader(gzip.open(p, "rt", encoding="utf-8")))
    return list(csv.DictReader(open(p, encoding="utf-8")))


def med(xs):
    xs = [x for x in xs if x is not None]
    return statistics.median(xs) if xs else None


def q(xs, p):
    xs = sorted(x for x in xs if x is not None)
    if not xs:
        return None
    k = (len(xs) - 1) * p
    lo = int(k)
    hi = min(lo + 1, len(xs) - 1)
    return xs[lo] + (xs[hi] - xs[lo]) * (k - lo)


def fmt(x):
    if x is None:
        return "—"
    if isinstance(x, float):
        return f"{x:.1f}".rstrip("0").rstrip(".") if abs(x) < 1000 else f"{x:.0f}"
    return str(x)


def num(v):
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


def reports(d):
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "standard3-*.json*"))):
        base = os.path.basename(f)
        stem = base.split(".")[0]
        parts = stem.split("-")
        if len(parts) != 2 or not parts[1].isdigit():
            continue
        out[int(parts[1])] = f
    return out


def load(f):
    opener = gzip.open if f.endswith(".gz") else open
    return json.load(opener(f, "rt", encoding="utf-8"))


def at(series, turns, t):
    idx = None
    for i, s in enumerate(turns):
        if s <= t:
            idx = i
    return None if idx is None or not series else series[idx]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--before", required=True)
    ap.add_argument("--after", required=True)
    ap.add_argument("--before-runs", required=True)
    ap.add_argument("--after-runs", required=True)
    ap.add_argument("--unpaired", action="store_true")
    a = ap.parse_args()
    gb = {int(r["seed"]): r for r in rows(a.before, "games.csv")}
    ga = {int(r["seed"]): r for r in rows(a.after, "games.csv")}
    seeds = sorted(set(gb) & set(ga))
    if a.unpaired:
        sb, sa = sorted(gb), sorted(ga)
        print(f"Распределения: до — {len(sb)} seed ({sb[0]}–{sb[-1]}), после — {len(sa)} seed ({sa[0]}–{sa[-1]})\n")
    else:
        sb = sa = seeds
        print(f"Общих seed: {len(seeds)} ({seeds[0]}–{seeds[-1]})\n" if seeds else "Общих seed нет\n")

    # --- Итоги партий
    print("## Итоги партий\n")
    print("| показатель | до: медиана (Q1–Q3) | после: медиана (Q1–Q3) |")
    print("|---|---|---|")
    for key in ["turnsPlayed", "wars", "alliances", "deals", "defeatedCount", "citiesFounded", "citiesTaken",
                "citiesDestroyed", "overseasFounded", "islandFounded", "overseasTaken", "overseasCampaignsPlanned",
                "overseasCampaignsWon", "campaignsPlanned", "campaignsWon", "freeLandPctT200", "freeLandPctEnd",
                "lastCityFounded", "maxTechs", "minTechs", "firstModernOn", "modernPlayers", "spacePartsBuilt",
                "airBuilt", "airGone", "settlersLeft", "unitsEnd", "cities"]:
        b = [num(gb[s].get(key)) for s in sb]
        f = [num(ga[s].get(key)) for s in sa]
        print(f"| {key} | {fmt(med(b))} ({fmt(q(b, .25))}–{fmt(q(b, .75))}) | "
              f"{fmt(med(f))} ({fmt(q(f, .25))}–{fmt(q(f, .75))}) |")
    print()
    for label, g, seeds in (("до", gb, sb), ("после", ga, sa)):
        kinds = collections.Counter((g[s].get("winKind") or "нет") for s in seeds)
        winners = collections.Counter(g[s].get("winner") or "-" for s in seeds)
        apollo = sum(1 for s in seeds if g[s].get("apolloOn"))
        turns = sorted(int(g[s]["turnsPlayed"]) for s in seeds if g[s].get("winner"))
        sums = sum(num(g[s].get(k)) or 0 for s in seeds for k in ["overseasFounded"])
        print(f"- {label}: победы {dict(kinds)}; победители {dict(winners)}; Аполлон в {apollo} партиях; "
              f"ход победы {turns[:1] and (turns[0], statistics.median(turns), turns[-1])}; "
              f"заморских городов всего {sums:.0f}")
    print()

    # --- Ряды по ходам из сырых отчётов
    rb, ra = reports(a.before_runs), reports(a.after_runs)
    pairs = [(s, s) for s in seeds if s in rb and s in ra]
    if a.unpaired:
        pairs = list(zip(sorted(rb), sorted(ra)))
    keys = ["techs", "era", "cities", "citizens", "gold", "income", "science_rate", "units", "settlers", "army_attack", "naval"]
    vals = {lab: {k: {t: [] for t in TURNS} for k in keys} for lab in ("до", "после")}
    new_tot = {k: [] for k in NEW}
    new_players = {k: [] for k in NEW}
    for s_b, s_a in pairs:
        for lab, f in (("до", rb[s_b]), ("после", ra[s_a])):
            r = load(f)
            st = r["sampleTurns"]
            for p, ser in r["series"].items():
                for k in keys:
                    for t in TURNS:
                        if t <= r["turnsPlayed"] and k in ser:
                            vals[lab][k][t].append(at(ser[k], st, t))
            if lab == "после":
                for k in NEW:
                    tot = sum(ser.get(k, [0])[-1] for ser in r["series"].values())
                    new_tot[k].append(tot)
                    new_players[k].append(sum(1 for ser in r["series"].values() if ser.get(k, [0])[-1] > 0))
    print("## По ходам: медиана по державам (живым и нет) на ходу\n")
    print("| метрика | " + " | ".join(f"ход {t}: до → после" for t in TURNS) + " |")
    print("|---|" + "---|" * len(TURNS))
    for k in keys:
        cells = [f"{fmt(med(vals['до'][k][t]))} → {fmt(med(vals['после'][k][t]))}" for t in TURNS]
        print(f"| {k} | " + " | ".join(cells) + " |")
    print("\n(после ~440-го хода часть партий «после» уже кончилась победой — поздние столбцы по меньшему числу партий)\n")
    print("## Новые счётчики (только «после»): на партию, сумма по державам\n")
    print("| счётчик | медиана | Q1–Q3 | max | всего | держав с ненулём (медиана на партию) |")
    print("|---|---|---|---|---|---|")
    for k in NEW:
        xs = new_tot[k]
        print(f"| {k} | {fmt(med(xs))} | {fmt(q(xs, .25))}–{fmt(q(xs, .75))} | {fmt(max(xs) if xs else None)} | "
              f"{sum(xs)} | {fmt(med(new_players[k]))} |")
    print()

    # --- Юниты
    ub = {r["unit"]: r for r in rows(a.before, "units.csv")}
    ua = {r["unit"]: r for r in rows(a.after, "units.csv")}
    print("## Юниты: построено за серию (держав, построивших хоть одного / кому доступен)\n")
    print("| юнит | до | после |")
    print("|---|---|---|")
    for u in sorted(set(ub) | set(ua), key=lambda u: -(num(ua.get(u, {}).get("built")) or 0)):
        x, y = ub.get(u, {}), ua.get(u, {})
        if not (num(x.get("availPlayers")) or num(y.get("availPlayers"))):
            continue
        print(f"| {u} | {x.get('built', '—')} ({x.get('builtPlayers', '—')}/{x.get('availPlayers', '—')}) | "
              f"{y.get('built', '—')} ({y.get('builtPlayers', '—')}/{y.get('availPlayers', '—')}) |")
    print()

    # --- Войны
    for lab, d, ss in (("до", a.before, sb), ("после", a.after, sa)):
        ws = [w for w in rows(d, "wars.csv") if int(w["seed"]) in set(ss)]
        dur = [int(w["duration"]) for w in ws]
        out = collections.Counter(w["outcome"].split(":")[0] for w in ws)
        twenty = sum(1 for x in dur if x == 20)
        shared = sum(1 for w in ws if w["sharedContinent"] == "True")
        print(f"- войны {lab}: {len(ws)}, длительность медиана {fmt(med(dur))}, ровно 20 ходов — {twenty}, "
              f"исходы {dict(out)}, общий материк у {shared}, в сроке сделки {sum(1 for w in ws if w['dealWithin20'] not in ('0', ''))}")
    print()


if __name__ == "__main__":
    main()
