#!/usr/bin/env python3
"""Сводка серии плейтеста standard3 по JSON-отчётам партий и журналам решений.

Запуск (из корня репозитория):
    python3 playtest/results/standard3-101-200/scripts/summarize.py \
        --runs <каталог с standard3-*.json [ещё каталоги...]> \
        --rules playtest/results/standard3-101-200/data/rules.json \
        --maps  <maps.json от DumpMaps.java> \
        --out   playtest/results/standard3-101-200/<подкаталог>

rules.json — выгрузка DumpRules.java (юниты, технологии, постройки, цивилизации); maps.json — материки карт
(DumpMaps.java): в отчёте партии материков нет. Журнал решений (<спека>-<seed>.decisions.jsonl) нужен для
построек (Аполлон, части корабля): если рядом с JSON его нет, эти столбцы пусты.

Пишет CSV: games.csv (партия), players.csv (держава в партии), wars.csv (война пары), deals.csv (сделка),
deals.csv.gz,
units.csv (тип юнита: доступность и постройка), air.csv (авиация по эпохам), и summary.json (сводные числа,
которыми пользуется REPORT.md). Только стандартная библиотека Python.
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
DEAL_TURNS = 20  # Civ3Scenario.DIPLOMACY.dealTurns: столько ходов сделка обязательна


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


def at(series, sample_turns, turn):
    """Значение ряда в последнем замере не позже хода turn."""
    idx = 0
    for i, t in enumerate(sample_turns):
        if t <= turn:
            idx = i
    return series[idx] if series else None


def era_at(science, player, turn):
    era = 0
    for e, t in science[player].get("eraOnTurn", {}).items():
        if t <= turn:
            era = max(era, int(e))
    return era


class Game:
    def __init__(self, path, rules, maps):
        self.path = path
        opener = gzip.open if path.endswith(".gz") else open
        self.r = json.load(opener(path, "rt", encoding="utf-8"))
        self.seed = self.r["seed"]
        self.players = [p["civ"] for p in self.r["players"]]
        self.traits = {p["civ"]: p["traits"] for p in self.r["players"]}
        self.st = self.r["sampleTurns"]
        self.events = self.r["events"]
        self.rules = rules
        m = maps.get(str(self.seed)) if maps else None
        self.tiles = m["tiles"] if m else {}
        sizes = m["sizes"] if m else {}
        # Материки: три больших (≥ 200 клеток) — «материки», остальные — острова.
        self.big = {int(k) for k, v in sizes.items() if v >= 200}
        self.sizes = {int(k): v for k, v in sizes.items()}
        base = path[:-8] if path.endswith(".json.gz") else path[:-5]
        # Полный журнал решений или выжимка из него — только достроенные постройки (pack.sh).
        dec = base + ".decisions.jsonl"
        if not os.path.exists(dec):
            dec = base + ".buildings.jsonl.gz"
        self.built_buildings = []  # (turn, player, building)
        self.has_decisions = os.path.exists(dec)
        if self.has_decisions:
            with (gzip.open(dec, "rt", encoding="utf-8") if dec.endswith(".gz") else open(dec, encoding="utf-8")) as f:
                for line in f:
                    if '"kind":"built"' in line and '"building"' in line:
                        d = json.loads(line)
                        self.built_buildings.append((d["turn"], d["player"], d["building"]))
        self.replay_cities()

    def cont(self, x, y):
        c = self.tiles.get(f"{x},{y}")
        return None if c is None else int(c)

    def replay_cities(self):
        """Владельцы городов по ходам из событий: имя → (владелец, материк)."""
        self.city = {}
        self.home = {}
        self.city_cont_by_name = {}
        self.overseas_founded = collections.Counter()
        self.island_founded = collections.Counter()
        self.overseas_taken = collections.Counter()
        self.founded = collections.Counter()
        self.taken = collections.Counter()
        self.taken_how = collections.Counter()
        self.snapshots = []  # (turn, {player: set(continents)})
        for e in self.events:
            t = e["type"]
            if t == "city_founded":
                p = e["player"]
                c = self.cont(e["x"], e["y"])
                self.city[e["city"]] = p
                self.city_cont_by_name[e["city"]] = c
                self.founded[p] += 1
                if p not in self.home:
                    self.home[p] = c
                elif c is not None and c != self.home[p]:
                    if c in self.big:
                        self.overseas_founded[p] += 1
                    else:
                        self.island_founded[p] += 1
            elif t == "city_taken":
                p = e["player"]
                self.city[e["city"]] = p
                self.taken[p] += 1
                self.taken_how[e.get("how", "?")] += 1
                c = self.city_cont_by_name.get(e["city"])
                if c is not None and c != self.home.get(p):
                    self.overseas_taken[p] += 1
            elif t == "city_destroyed":
                self.city.pop(e["city"], None)

    def continents_at(self, turn):
        """Материки, на которых у каждого игрока есть города к ходу turn."""
        owner = {}
        res = collections.defaultdict(set)
        for e in self.events:
            if e["turn"] > turn:
                break
            if e["type"] in ("city_founded", "city_taken"):
                owner[e["city"]] = e["player"]
            elif e["type"] == "city_destroyed":
                owner.pop(e["city"], None)
        for name, p in owner.items():
            c = self.city_cont_by_name.get(name)
            if c is not None:
                res[p].add(c)
        return res


def load_rules(path):
    r = json.load(open(path, encoding="utf-8"))
    units = {u["id"]: u for u in r["units"]}
    techs = {t["id"]: t for t in r["techs"]}
    return r, units, techs


def unit_allowed(u, civ):
    return "buildable" in u["tags"] and (not u["civs"] or civ in u["civs"])


def availability(g, units, p):
    """Для каждого замера — набор типов юнитов, которые игрок p мог строить (технология, цивилизация,
    ресурсы в сети хотя бы одного города, тип не устарел — как CityRules.canBuild без проверки побережья)."""
    known = {}
    for t in g.r["science"][p]["techs"]:
        known[t["tech"]] = t["turn"]
    res = g.r["resources"].get(p, {})
    out = []
    for si, turn in enumerate(g.st):
        def ok(uid):
            u = units.get(uid)
            if u is None or not unit_allowed(u, p):
                return False
            if u["requiresTech"] and known.get(u["requiresTech"], 10 ** 9) > turn:
                return False
            for rr in u["requiresResources"]:
                if res.get(rr, {}).get("cities", [0] * len(g.st))[si] <= 0:
                    return False
            return True
        avail = set()
        for uid, u in units.items():
            if not ok(uid):
                continue
            nxt = u["upgradesTo"][0] if u["upgradesTo"] else None
            guard = 0
            obsolete = False
            while nxt and guard < 200:
                if ok(nxt):
                    obsolete = True
                    break
                nu = units.get(nxt)
                nxt = nu["upgradesTo"][0] if nu and nu["upgradesTo"] else None
                guard += 1
            if not obsolete:
                avail.add(uid)
        out.append(avail)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--runs", nargs="+", required=True)
    ap.add_argument("--rules", required=True)
    ap.add_argument("--maps")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    rules, units, techs = load_rules(a.rules)
    maps = json.load(open(a.maps, encoding="utf-8")) if a.maps else {}
    def seed_of(f):
        tail = os.path.basename(f).rsplit("-", 1)[-1].split(".")[0]
        return int(tail) if tail.isdigit() else None
    files = {}
    for d in a.runs:
        for f in glob.glob(os.path.join(d, "*.json")) + glob.glob(os.path.join(d, "*.json.gz")):
            if seed_of(f) is not None:
                files.setdefault(seed_of(f), f)
    files = [files[k] for k in sorted(files)]
    os.makedirs(a.out, exist_ok=True)
    air_types = {uid for uid, u in units.items() if "air" in u["tags"]}
    space_parts = {b["id"] for b in rules["buildings"] if b["id"].startswith("ss_")}

    games_rows, player_rows, war_rows, deal_rows, air_rows = [], [], [], [], []
    unit_stats = collections.defaultdict(lambda: {"availPlayers": 0, "builtPlayers": 0, "built": 0,
                                                  "availSamples": 0, "civs": set(), "builtInGames": set()})
    for f in files:
        g = Game(f, rules, maps)
        r = g.r
        P = g.players
        last = len(g.st) - 1
        world = r["world"]
        land = r["milestones"]["landTiles"]
        defeated = {e["player"]: e["turn"] for e in g.events if e["type"] == "defeated"}
        # ---- войны пар
        open_wars = {}
        wars = []
        for e in g.events:
            if e["type"] == "war":
                key = tuple(sorted((e["player"], e["with"])))
                open_wars[key] = {"start": e["turn"], "aggressor": e.get("aggressor", "-"),
                                  "freeLand": e.get("freeLandPercent")}
            elif e["type"] == "peace":
                key = tuple(sorted((e["player"], e["with"])))
                w = open_wars.pop(key, None)
                if w:
                    wars.append((key, w, e["turn"], "peace"))
            elif e["type"] == "defeated":
                for key in [k for k in open_wars if e["player"] in k]:
                    wars.append((key, open_wars.pop(key), e["turn"], "defeated:" + e["player"]))
        for key, w in open_wars.items():
            wars.append((key, w, r["turnsPlayed"], "ongoing"))
        deals = [e for e in g.events if e["type"] == "deal"]
        for key, w, end, how in sorted(wars, key=lambda x: x[1]["start"]):
            a_, b_ = key
            agg = w["aggressor"]
            if agg not in key:
                agg = "-"
            vic = (b_ if agg == a_ else a_) if agg != "-" else "-"
            st = w["start"]
            cont = g.continents_at(st)
            shared = bool(cont.get(a_, set()) & cont.get(b_, set()))
            same_home = g.home.get(a_) is not None and g.home.get(a_) == g.home.get(b_)
            ser = r["series"]
            def power(p, m):
                return at(ser[p][m], g.st, st)
            ratio = None
            if agg != "-":
                d = power(vic, "army_defense") or 0
                ratio = round((power(agg, "army_attack") or 0) / d, 2) if d else None
            taken_ab = sum(1 for e in g.events if e["type"] == "city_taken" and st <= e["turn"] <= end
                           and {e["player"], e["from"]} == {a_, b_})
            taken_by_agg = sum(1 for e in g.events if e["type"] == "city_taken" and st <= e["turn"] <= end
                               and e["player"] == agg and e["from"] == vic)
            taken_by_vic = sum(1 for e in g.events if e["type"] == "city_taken" and st <= e["turn"] <= end
                               and e["player"] == vic and e["from"] == agg)
            recent_deal = [d for d in deals if {d["player"], d["with"]} == {a_, b_} and st - DEAL_TURNS < d["turn"] <= st]
            joined_by_alliance = any(
                d["turn"] <= st and st - d["turn"] <= 30 and any(it.startswith(agg + ": alliance " + vic) for it in d["items"])
                for d in deals) if agg != "-" else False
            war_rows.append({
                "seed": g.seed, "a": a_, "b": b_, "aggressor": agg, "victim": vic, "start": st, "end": end,
                "duration": end - st, "outcome": how,
                "eraAggressor": era_at(r["science"], agg, st) if agg != "-" else "",
                "eraMax": max(era_at(r["science"], p, st) for p in key),
                "attackToDefense": ratio, "sharedContinent": shared, "sameHomeContinent": same_home,
                "freeLandPercent": w["freeLand"], "citiesChangedHands": taken_ab, "takenByAggressor": taken_by_agg,
                "takenByVictim": taken_by_vic, "dealWithin20": len(recent_deal),
                "aggressorTraits": "+".join(g.traits.get(agg, [])) if agg != "-" else "",
                "viaAlliance": joined_by_alliance,
            })
        # ---- сделки
        for d in deals:
            kinds = sorted({it.split(": ", 1)[1].split()[0] for it in d["items"]})
            deal_rows.append({"seed": g.seed, "turn": d["turn"], "player": d["player"], "with": d["with"],
                              "kinds": "+".join(kinds), "items": "; ".join(d["items"])})
        # ---- постройки корабля
        apollo = [(t, p) for t, p, b in g.built_buildings if b == "apollo_program"]
        parts = [(t, p, b) for t, p, b in g.built_buildings if b in space_parts]
        # ---- авиация
        ubt = r["unitsBuiltByType"]
        air_built = 0
        for p in P:
            prev = 0
            for si, turn in enumerate(g.st):
                n = sum(ubt[p].get(u, [0] * len(g.st))[si] for u in air_types)
                if n > prev:
                    air_rows.append({"seed": g.seed, "player": p, "turn": turn, "era": ERA[era_at(r["science"], p, turn)],
                                     "built": n - prev,
                                     "alive": sum(r["unitsByType"][p].get(u, [0] * len(g.st))[si] for u in air_types)})
                prev = n
            air_built += prev
        air_attacks = sum(v.get("attacked", 0) for p in P for u, v in r["unitTotals"][p].items() if u in air_types)
        # Пропавшие самолёты: сбитые перехватчиком или ПВО, погибшие с авианосцем, распущенные — причины отчёт не пишет.
        air_gone = sum(v.get("gone", 0) for p in P for u, v in r["unitTotals"][p].items() if u in air_types)
        air_alive_end = sum(r["unitsByType"][p].get(u, [0])[-1] for p in P for u in air_types)
        air_by_type = collections.Counter()
        for p in P:
            for u in air_types:
                air_by_type[u] += r["unitTotals"][p].get(u, {}).get("built", 0)
        # ---- победа
        winner = r.get("winner")
        win_kind = ""
        if winner and r.get("win"):
            # С 8bea2ec отчёт пишет вид победы сам (VictoryRules.win строчными); space_race → space, как раньше.
            win_kind = {"space_race": "space"}.get(r["win"], r["win"])
        elif winner:
            alive = [p for p in P if p not in defeated]
            terr = r["series"][winner]["territory"][last]
            cit = r["series"][winner]["citizens"][last]
            allcit = sum(r["series"][p]["citizens"][last] for p in P)
            if alive == [winner]:
                win_kind = "conquest"
            elif any(p == winner for t, p, b in parts) and len({b for t, p, b in parts if p == winner}) >= len(space_parts):
                win_kind = "space"
            elif land and terr * 100 >= 66 * land and allcit and cit * 100 >= 66 * allcit:
                win_kind = "domination"
            elif r["turnsPlayed"] >= r["specification"]["turns"] or r["turnsPlayed"] >= 540:
                win_kind = "time"
            else:
                vp = rules["victory"]
                civ_culture = r["series"][winner]["culture"][last]
                city_culture = max([c["culture"] for c in r["cities"] if c["owner"] == winner] or [0])
                if civ_culture >= vp["civCulture"] or city_culture >= vp["cityCulture"]:
                    win_kind = "culture"
                else:
                    win_kind = "unknown"
        # ---- нетронутая суша
        free = world.get("free_land", [])
        games_rows.append({
            "seed": g.seed, "end": r["end"], "turnsPlayed": r["turnsPlayed"], "winner": winner or "",
            "winKind": win_kind, "passed": r["passed"], "crash": json.dumps(r.get("crash"))[:300] if r.get("crash") else "",
            "violations": r["violations"]["count"], "defeated": " ".join(f"{p}@{t}" for p, t in sorted(defeated.items(), key=lambda x: x[1])),
            "defeatedCount": len(defeated), "wars": len(wars), "deals": len(deals),
            "alliances": sum(1 for d in deals for it in d["items"] if " alliance " in it),
            "citiesFounded": sum(g.founded.values()), "citiesTaken": sum(g.taken.values()),
            "citiesDestroyed": sum(1 for e in g.events if e["type"] == "city_destroyed"),
            "overseasFounded": sum(g.overseas_founded.values()), "islandFounded": sum(g.island_founded.values()),
            "overseasTaken": sum(g.overseas_taken.values()),
            "overseasCampaignsPlanned": sum(1 for e in g.events if e["type"] == "campaign_planned" and e.get("overseas")),
            "overseasCampaignsWon": sum(1 for e in g.events if e["type"] == "campaign_won" and e.get("overseas")),
            "campaignsPlanned": sum(1 for e in g.events if e["type"] == "campaign_planned"),
            "campaignsWon": sum(1 for e in g.events if e["type"] == "campaign_won"),
            "landTiles": land, "freeLandEnd": r["milestones"].get("freeLandAtEnd"),
            "freeLandPctT100": round(100 * at(free, g.st, 100) / land, 1) if free and land else "",
            "freeLandPctT200": round(100 * at(free, g.st, 200) / land, 1) if free and land else "",
            "freeLandPctEnd": round(100 * free[-1] / land, 1) if free and land else "",
            "lastCityFounded": r["milestones"].get("lastCityFounded"),
            "claimed90On": r["milestones"].get("landClaimedPercentOnTurn", {}).get("90"),
            "maxTechs": max(r["science"][p]["learned"] for p in P), "minTechs": min(r["science"][p]["learned"] for p in P),
            "maxEra": max(r["science"][p]["era"] for p in P),
            "firstModernOn": min([int(r["science"][p]["eraOnTurn"]["3"]) for p in P if "3" in r["science"][p]["eraOnTurn"]], default=""),
            "modernPlayers": sum(1 for p in P if r["science"][p]["era"] >= 3 and p not in defeated),
            "apolloOn": min([t for t, p in apollo], default=""), "apolloBy": " ".join(p for t, p in apollo),
            "spacePartsBuilt": len(parts), "win": r.get("win") or "",
            "airBuilt": air_built, "airAttacks": air_attacks, "airGone": air_gone, "airAliveEnd": air_alive_end,
            "airByType": " ".join(f"{k}:{v}" for k, v in sorted(air_by_type.items()) if v),
            "cities": world["cities"][last], "barbCamps": world["camps"][last], "barbarians": world["barbarians"][last],
            "settlersLeft": len(r.get("settlersLeft", [])),
            "unitsEnd": sum(r["series"][p]["units"][last] for p in P),
            "governmentsUsed": " ".join(sorted({str(v) for p in P for v in r["series"][p]["government"]})),
            "fingerprint": r.get("fingerprint"),
        })
        # ---- державы
        for p in P:
            s = r["series"][p]
            sc = r["science"][p]
            avail = availability(g, units, p)
            ever = set().union(*avail) if avail else set()
            ut = r["unitTotals"][p]
            for uid in ever:
                st_ = unit_stats[uid]
                st_["availPlayers"] += 1
                st_["availSamples"] += sum(1 for a_s in avail if uid in a_s)
                b = ut.get(uid, {}).get("built", 0)
                st_["built"] += b
                if b > 0:
                    st_["builtPlayers"] += 1
                    st_["builtInGames"].add(g.seed)
                st_["civs"].add(p)
            never = sorted(u for u in ever if ut.get(u, {}).get("built", 0) == 0)
            player_rows.append({
                "seed": g.seed, "civ": p, "traits": "+".join(g.traits[p]), "winner": p == winner,
                "defeatedOn": defeated.get(p, ""), "homeContinent": g.home.get(p, ""),
                "cities": s["cities"][last], "citizens": s["citizens"][last], "territory": s["territory"][last],
                "territoryPct": round(100 * s["territory"][last] / land, 1) if land else "",
                "culture": s["culture"][last], "score": s["score"][last], "techs": sc["learned"], "era": sc["era"],
                "eraName": ERA[sc["era"]], "middleOn": sc["eraOnTurn"].get("1", ""), "industrialOn": sc["eraOnTurn"].get("2", ""),
                "modernOn": sc["eraOnTurn"].get("3", ""),
                "units": s["units"][last], "unitsBuilt": s["units_built"][last], "armyAttack": s["army_attack"][last],
                "armyDefense": s["army_defense"][last], "naval": s["naval"][last],
                "citiesFounded": g.founded[p], "citiesTaken": s["cities_taken"][last], "citiesLost": s["cities_lost"][last],
                "overseasFounded": g.overseas_founded[p], "islandFounded": g.island_founded[p], "overseasTaken": g.overseas_taken[p],
                "warsDeclared": sum(1 for w in war_rows if w["seed"] == g.seed and w["aggressor"] == p),
                "warsVictim": sum(1 for w in war_rows if w["seed"] == g.seed and w["victim"] == p),
                "warsAny": sum(1 for w in war_rows if w["seed"] == g.seed and p in (w["a"], w["b"])),
                "deals": s["trades"][last], "techsGot": s["techs_got"][last], "techsGiven": s["techs_given"][last],
                "gold": s["gold"][last], "government": s["government"][last],
                "airBuilt": sum(r["unitsBuiltByType"][p].get(u, [0])[-1] for u in air_types),
                "apollo": any(pp == p for t, pp in apollo), "spaceParts": sum(1 for t, pp, b in parts if pp == p),
                "techList": " ".join(t["tech"] for t in sc["techs"]),
                "availableNeverBuilt": " ".join(never),
            })
    # ---- запись
    def write(name, rows):
        if not rows:
            return
        path = os.path.join(a.out, name)
        with (gzip.open(path, "wt", newline="", encoding="utf-8") if name.endswith(".gz")
              else open(path, "w", newline="", encoding="utf-8")) as fh:
            w = csv.DictWriter(fh, fieldnames=list(rows[0].keys()), lineterminator="\n")
            w.writeheader()
            w.writerows(rows)
    write("games.csv", games_rows)
    write("players.csv", player_rows)
    write("wars.csv", war_rows)
    write("deals.csv.gz", deal_rows)  # все сделки — несколько МБ, поэтому сжато
    write("air.csv", air_rows)
    urows = []
    for uid, v in sorted(unit_stats.items(), key=lambda kv: (kv[1]["builtPlayers"] / max(1, kv[1]["availPlayers"]), kv[0])):
        u = units[uid]
        urows.append({"unit": uid, "tech": u["requiresTech"] or "", "era": techs[u["requiresTech"]]["era"] if u["requiresTech"] in techs else 0,
                      "attack": u["attack"], "defense": u["defense"], "moves": u["moves"], "cost": u["cost"],
                      "tags": "+".join(t for t in u["tags"] if t.startswith("ai_") or t in ("air", "sea")),
                      "resources": "+".join(u["requiresResources"]),
                      "availPlayers": v["availPlayers"], "builtPlayers": v["builtPlayers"],
                      "builtShare": round(v["builtPlayers"] / max(1, v["availPlayers"]), 3),
                      "built": v["built"], "builtPerAvail": round(v["built"] / max(1, v["availPlayers"]), 2),
                      "availSamplesPerPlayer": round(v["availSamples"] / max(1, v["availPlayers"]), 1),
                      "gamesBuilt": len(v["builtInGames"])})
    write("units.csv", urows)
    # ---- сводные числа
    n = len(games_rows)
    summ = {"games": n, "seeds": [x["seed"] for x in games_rows]}
    def dist(key, rows=games_rows):
        xs = [x[key] for x in rows if x[key] not in ("", None)]
        return {"median": med(xs), "q1": q(xs, .25), "q3": q(xs, .75), "min": min(xs) if xs else None,
                "max": max(xs) if xs else None, "n": len(xs)}
    summ["winKind"] = collections.Counter(x["winKind"] or x["end"] for x in games_rows)
    summ["winners"] = collections.Counter(x["winner"] for x in games_rows)
    summ["ends"] = collections.Counter(x["end"] for x in games_rows)
    for k in ["wars", "deals", "alliances", "defeatedCount", "citiesTaken", "citiesDestroyed", "overseasFounded",
              "islandFounded", "overseasTaken", "overseasCampaignsPlanned", "overseasCampaignsWon", "campaignsPlanned",
              "campaignsWon", "freeLandPctT100", "freeLandPctT200", "freeLandPctEnd", "lastCityFounded", "claimed90On",
              "maxTechs", "minTechs", "maxEra", "firstModernOn", "modernPlayers", "airBuilt", "airAttacks", "airGone", "airAliveEnd", "spacePartsBuilt",
              "cities", "violations", "barbCamps", "barbarians", "settlersLeft", "unitsEnd"]:
        summ[k] = dist(k)
    summ["gamesWithModern"] = sum(1 for x in games_rows if x["maxEra"] >= 3)
    summ["gamesWithApollo"] = sum(1 for x in games_rows if x["apolloOn"] != "")
    summ["gamesWithAir"] = sum(1 for x in games_rows if x["airBuilt"] > 0)
    summ["gamesWithCrash"] = [x["seed"] for x in games_rows if x["crash"]]
    summ["gamesWithViolations"] = [x["seed"] for x in games_rows if x["violations"]]
    summ["gamesFailed"] = [x["seed"] for x in games_rows if not x["passed"]]
    summ["playerEraEnd"] = collections.Counter(x["eraName"] for x in player_rows if x["defeatedOn"] == "")
    for k in ["techs", "cities", "citizens", "territoryPct", "warsDeclared", "warsAny", "deals", "airBuilt", "overseasFounded"]:
        summ["player_" + k] = dist(k, player_rows)
    by_civ = {}
    for civ in sorted({x["civ"] for x in player_rows}):
        rows = [x for x in player_rows if x["civ"] == civ]
        by_civ[civ] = {"traits": rows[0]["traits"], "wins": sum(x["winner"] for x in rows),
                       "defeated": sum(1 for x in rows if x["defeatedOn"] != ""),
                       "warsDeclared": round(statistics.mean(x["warsDeclared"] for x in rows), 2),
                       "warsVictim": round(statistics.mean(x["warsVictim"] for x in rows), 2),
                       "techsMedian": med([x["techs"] for x in rows]), "citiesMedian": med([x["cities"] for x in rows]),
                       "territoryPctMedian": med([x["territoryPct"] for x in rows]),
                       "airBuiltMean": round(statistics.mean(x["airBuilt"] for x in rows), 1),
                       "overseasFoundedMean": round(statistics.mean(x["overseasFounded"] for x in rows), 2),
                       "overseasTakenMean": round(statistics.mean(x["overseasTaken"] for x in rows), 2)}
    summ["byCiv"] = by_civ
    if war_rows:
        known = [w for w in war_rows if w["aggressor"] != "-"]
        summ["warsTotal"] = len(war_rows)
        summ["warsAggressorKnown"] = len(known)
        summ["warStartEra"] = collections.Counter(ERA[w["eraMax"]] for w in war_rows)
        summ["warOutcome"] = collections.Counter(w["outcome"].split(":")[0] for w in war_rows)
        summ["warDuration"] = dist("duration", war_rows)
        summ["warStart"] = dist("start", war_rows)
        summ["warSharedContinent"] = sum(1 for w in war_rows if w["sharedContinent"])
        summ["warSameHome"] = sum(1 for w in war_rows if w["sameHomeContinent"])
        summ["warViaAlliance"] = sum(1 for w in war_rows if w["viaAlliance"])
        summ["warDealWithin20"] = sum(1 for w in war_rows if w["dealWithin20"])
        rat = [w["attackToDefense"] for w in known if w["attackToDefense"] is not None]
        summ["warAttackToDefense"] = {"median": med(rat), "q1": q(rat, .25), "q3": q(rat, .75), "n": len(rat)}
        summ["warAggressorWonCities"] = sum(1 for w in known if w["takenByAggressor"] > w["takenByVictim"])
        summ["warNoCities"] = sum(1 for w in war_rows if w["citiesChangedHands"] == 0)
        bytr = collections.defaultdict(list)
        for x in player_rows:
            for t in x["traits"].split("+"):
                bytr[t].append(x["warsDeclared"])
        summ["warsDeclaredByTrait"] = {t: round(statistics.mean(v), 2) for t, v in sorted(bytr.items())}
    kinds = collections.Counter()
    for d in deal_rows:
        for k in d["kinds"].split("+"):
            kinds[k] += 1
    summ["dealKinds"] = kinds
    json.dump(summ, open(os.path.join(a.out, "summary.json"), "w", encoding="utf-8"), indent=1, default=list,
              ensure_ascii=False)
    print(json.dumps(summ, indent=1, default=list, ensure_ascii=False)[:6000])


if __name__ == "__main__":
    main()
