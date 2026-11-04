#!/usr/bin/env python3
"""Дополнительные таблицы к REPORT.md: то, что summarize.py не сводит в числа (по готовым CSV и JSON партий).

    python3 playtest/results/standard3-101-200/scripts/extra.py --runs <каталог JSON> --sum <каталог summarize.py> > extra.md
"""
import argparse
import collections
import csv
import glob
import gzip
import json
import os
import statistics

ERA = ["Ancient", "Middle Ages", "Industrial", "Modern"]


def rows(path):
    if not os.path.exists(path) and os.path.exists(path + ".gz"):
        return list(csv.DictReader(gzip.open(path + ".gz", "rt", encoding="utf-8")))
    return list(csv.DictReader(open(path, encoding="utf-8")))


def med(xs):
    xs = [float(x) for x in xs if x not in ("", None)]
    return round(statistics.median(xs), 1) if xs else "—"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--runs", required=True)
    ap.add_argument("--sum", required=True)
    a = ap.parse_args()
    games = rows(os.path.join(a.sum, "games.csv"))
    players = rows(os.path.join(a.sum, "players.csv"))
    wars = rows(os.path.join(a.sum, "wars.csv"))
    deals = rows(os.path.join(a.sum, "deals.csv"))
    n = len(games)
    out = []
    p = out.append

    # ---- эпохи
    p("## Эпохи: ход перехода (медиана по державам, дошедшим до эпохи) и доля дошедших\n")
    p("| Эпоха | дошли (из %d) | медиана хода | Q1 | Q3 |" % len(players))
    p("|---|---|---|---|---|")
    for key, name in (("middleOn", "Middle Ages"), ("industrialOn", "Industrial"), ("modernOn", "Modern")):
        xs = sorted(int(x[key]) for x in players if x[key] != "")
        q1 = xs[len(xs) // 4] if xs else "—"
        q3 = xs[3 * len(xs) // 4] if xs else "—"
        p(f"| {name} | {len(xs)} | {med(xs)} | {q1} | {q3} |")
    p("")
    # ---- господство: могло бы сработать?
    p("## Господство и завоевание «на бумаге» (в основной серии режимов нет)\n")
    dom_games = []
    near = []
    for f in sorted(glob.glob(os.path.join(a.runs, "standard3-*.json")) + glob.glob(os.path.join(a.runs, "standard3-*.json.gz"))):
        if not os.path.basename(f).split(".")[0][10:].isdigit():
            continue
        r = json.load((gzip.open if f.endswith(".gz") else open)(f, "rt", encoding="utf-8"))
        land = r["milestones"]["landTiles"]
        P = [x["civ"] for x in r["players"]]
        best = (0, None, None, None)
        for i, t in enumerate(r["sampleTurns"]):
            allcit = sum(r["series"][x]["citizens"][i] for x in P) or 1
            for x in P:
                lp = 100 * r["series"][x]["territory"][i] / land
                pp = 100 * r["series"][x]["citizens"][i] / allcit
                m = min(lp, pp)
                if m > best[0]:
                    best = (m, x, t, (round(lp), round(pp)))
                if lp >= 66 and pp >= 66 and not any(d[0] == r["seed"] for d in dom_games):
                    dom_games.append((r["seed"], x, t))
        near.append((r["seed"], round(best[0], 1), best[1], best[2], best[3]))
    p(f"Партий, где кто-то хотя бы на одном замере держал ≥ 66 % суши и ≥ 66 % жителей (порог господства файла): "
      f"**{len(dom_games)}** из {n}: " + ", ".join(f"{s} ({x}, ход {t})" for s, x, t in dom_games) + "\n")
    ms = [x[1] for x in near]
    p(f"Лучший на партию min(доля суши, доля жителей): медиана {med(ms)} %, максимум {max(ms)} %.\n")
    top = sorted(near, key=lambda x: -x[1])[:10]
    p("| seed | держава | ход | суша % | жители % |")
    p("|---|---|---|---|---|")
    for s, m, x, t, (lp, pp) in top:
        p(f"| {s} | {x} | {t} | {lp} | {pp} |")
    p("")
    # ---- войны по эпохам и парам
    p("## Войны\n")
    p("| Эпоха старшей стороны в начале | войн | медиана длительности | кончились миром | выбыванием | идут к концу |")
    p("|---|---|---|---|---|---|")
    for e in range(4):
        ws = [w for w in wars if int(w["eraMax"]) == e]
        if not ws:
            continue
        oc = collections.Counter(w["outcome"].split(":")[0] for w in ws)
        p(f"| {ERA[e]} | {len(ws)} | {med([w['duration'] for w in ws])} | {oc['peace']} | {oc['defeated']} | {oc['ongoing']} |")
    p("")
    dur = collections.Counter()
    for w in wars:
        d = int(w["duration"])
        dur["≤10" if d <= 10 else "11–19" if d < 20 else "20" if d == 20 else "21–30" if d <= 30 else "31–60" if d <= 60 else ">60"] += 1
    p("Длительность войн: " + ", ".join(f"{k}: {dur[k]}" for k in ["≤10", "11–19", "20", "21–30", "31–60", ">60"]) + "\n")
    known = [w for w in wars if w["aggressor"] != "-"]
    def share(pred, ws):
        return f"{sum(1 for w in ws if pred(w))}/{len(ws)}"
    rat = [float(w["attackToDefense"]) for w in known if w["attackToDefense"] not in ("", "None")]
    p(f"- Агрессор сильнее (атака агрессора / защита жертвы > 1): {sum(1 for x in rat if x > 1)}/{len(rat)}; "
      f"> 2: {sum(1 for x in rat if x > 2)}; < 0.5: {sum(1 for x in rat if x < 0.5)}.")
    p(f"- Общий материк в момент объявления (у сторон есть города на одном материке): "
      f"{share(lambda w: w['sharedContinent'] == 'True', wars)}; общий родной материк: {share(lambda w: w['sameHomeContinent'] == 'True', wars)}.")
    p(f"- Город сменил владельца между сторонами за войну: {share(lambda w: int(w['citiesChangedHands']) > 0, wars)}; "
      f"агрессор взял больше, чем потерял: {share(lambda w: int(w['takenByAggressor']) > int(w['takenByVictim']), known)}; "
      f"жертва взяла больше: {share(lambda w: int(w['takenByVictim']) > int(w['takenByAggressor']), known)}.")
    p(f"- Сделка той же пары за 20 ходов до объявления (сделка в сроке — война её срывает): {share(lambda w: int(w['dealWithin20']) > 0, wars)}.")
    p(f"- Агрессор подписывал союз против жертвы за ≤ 30 ходов до войны: {share(lambda w: w['viaAlliance'] == 'True', known)}.\n")
    # по силе — доля войн, кончившихся взятием
    p("| атака/защита | войн | агрессор взял больше | медиана длительности |")
    p("|---|---|---|---|")
    for lo, hi in ((0, .5), (.5, 1), (1, 2), (2, 4), (4, 1e9)):
        ws = [w for w in known if w["attackToDefense"] not in ("", "None") and lo <= float(w["attackToDefense"]) < hi]
        if ws:
            p(f"| {lo}–{hi if hi < 1e9 else '∞'} | {len(ws)} | {sum(1 for w in ws if int(w['takenByAggressor']) > int(w['takenByVictim']))} | {med([w['duration'] for w in ws])} |")
    p("")
    # частота по державам
    p("| Держава | черты | объявила (на партию) | на неё (на партию) | побед | выбыла | медиана технологий | медиана городов | медиана суши % |")
    p("|---|---|---|---|---|---|---|---|---|")
    for civ in sorted({x["civ"] for x in players}):
        rs = [x for x in players if x["civ"] == civ]
        p(f"| {civ} | {rs[0]['traits']} | {statistics.mean(int(x['warsDeclared']) for x in rs):.2f} | "
          f"{statistics.mean(int(x['warsVictim']) for x in rs):.2f} | {sum(x['winner'] == 'True' for x in rs)} | "
          f"{sum(x['defeatedOn'] != '' for x in rs)} | {med([x['techs'] for x in rs])} | {med([x['cities'] for x in rs])} | {med([x['territoryPct'] for x in rs])} |")
    p("")
    pairs = collections.Counter(f"{w['aggressor']}→{w['victim']}" for w in known)
    p("Чаще всего воюющие пары (агрессор→жертва): " + ", ".join(f"{k} {v}" for k, v in pairs.most_common(12)) + "\n")
    # ---- союзы и сделки
    p("## Сделки и союзы\n")
    kinds = collections.Counter()
    for d in deals:
        for k in d["kinds"].split("+"):
            kinds[k] += 1
    p("Сделок с пунктом каждого вида (на 100 партий): " + ", ".join(f"{k} {v}" for k, v in kinds.most_common()) + "\n")
    al = [d for d in deals if "alliance" in d["kinds"]]
    al_turns = []
    al_pairs = collections.Counter()
    al_targets = collections.Counter()
    for d in al:
        for it in d["items"].split("; "):
            if " alliance " in it:
                who, rest = it.split(": ", 1)
                target = rest.split()[1]
                other = d["with"] if who == d["player"] else d["player"]
                al_pairs[f"{who}+{other} против {target}"] += 1
                al_targets[target] += 1
                al_turns.append(int(d["turn"]))
    p(f"Союзов (пунктов «alliance»): {len(al_turns)}, в {len({d['seed'] for d in al})} партиях; ход — медиана {med(al_turns)}, "
      f"min {min(al_turns) if al_turns else '—'}, max {max(al_turns) if al_turns else '—'}.")
    p("Против кого союзы: " + ", ".join(f"{k} {v}" for k, v in al_targets.most_common()) + "\n")
    peace = [d for d in deals if "peace" in d["kinds"]]
    p(f"Мирных договоров (пункт peace): {len(peace)}; войн, кончившихся миром: "
      f"{sum(1 for w in wars if w['outcome'] == 'peace')}.\n")
    # сделка → война пары: через сколько ходов
    by_pair = collections.defaultdict(list)
    for d in deals:
        by_pair[(d["seed"], frozenset((d["player"], d["with"])))].append(int(d["turn"]))
    gaps = []
    for w in wars:
        ts = [t for t in by_pair.get((w["seed"], frozenset((w["a"], w["b"]))), []) if t <= int(w["start"])]
        if ts:
            gaps.append(int(w["start"]) - max(ts))
    gc = collections.Counter("0–5" if g <= 5 else "6–19" if g < 20 else "20–50" if g <= 50 else ">50" for g in gaps)
    p(f"Ходов от последней сделки пары до войны между ними (войн с хоть одной сделкой до неё: {len(gaps)}/{len(wars)}): "
      + ", ".join(f"{k}: {gc[k]}" for k in ["0–5", "6–19", "20–50", ">50"]) + f"; медиана {med(gaps)}.\n")
    print("\n".join(out))


if __name__ == "__main__":
    main()
