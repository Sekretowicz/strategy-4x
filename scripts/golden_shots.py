#!/usr/bin/env python3
"""Эталонные кадры рендера: снять набор состояний и сравнить с прежним набором (страховка для рефакторинга GUI).

  python scripts/golden_shots.py record <каталог> [art]     снять кадры в каталог (art: proc по умолчанию, civ3)
  python scripts/golden_shots.py compare <каталог> [art]    снять заново и сравнить с каталогом; код 1 — есть различия

Каталог держать вне репозитория и вне target (кадры не коммитятся). Типичный порядок: record до правки, compare после.
Кадры art=civ3 снимаются только там, где есть установка Civ3 (local.properties); в облаке — только proc.
Без дисплея (Linux) окно открывается через xvfb-run. Сравнение побайтовое: рендер детерминирован при одинаковом окне.
Состояния — параметры -Ds4x.* из скилла /render-check; добавлять новые сюда же.
"""
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODULES = ["core", "assets", "civ3-import", "render-common", "render-proc", "render-civ3", "playtest", "desktop"]
WINDOW = "1280x800"

# имя кадра -> параметры -Ds4x.*; все кадры на одном seed, чтобы мир был один и тот же.
ANCIENT = {"spec": "ancient", "seed": "31", "ai": "all", "turns": "20"}
SETTLE = {"spec": "settle", "seed": "31"}
STATES = {
    "map": SETTLE,
    "map-city": {**SETTLE, "found": "2,32", "build": "warrior"},
    "city-screen": {**SETTLE, "found": "2,32", "keys": "C"},
    "advisor-domestic": {**ANCIENT, "advisor": "domestic"},
    "advisor2-domestic": {**ANCIENT, "advisor": "domestic", "newadvisors": "on"},
    "advisor2-culture": {**ANCIENT, "advisor": "culture", "newadvisors": "on"},
    "advisor2-trade": {**ANCIENT, "advisor": "trade", "newadvisors": "on"},
    "advisor2-science": {**ANCIENT, "advisor": "science", "newadvisors": "on"},
    "advisor2-military": {**ANCIENT, "advisor": "military", "newadvisors": "on", "army": "unit"},
    "advisor2-foreign": {**ANCIENT, "advisor": "foreign", "newadvisors": "on"},
    "advisor-trade": {**ANCIENT, "advisor": "trade"},
    "advisor-military": {**ANCIENT, "advisor": "military"},
    "advisor-foreign": {**ANCIENT, "advisor": "foreign"},
    "advisor-culture": {**ANCIENT, "advisor": "culture"},
    "advisor-science": {**ANCIENT, "advisor": "science"},
    "diplomacy": {**ANCIENT, "talk": "1"},
    "diplomacy-table": {**ANCIENT, "war": "1", "talk": "1", "table": "on", "offer": "0:7+0:8+1:8"},
    "diplomacy-deal": {**ANCIENT, "war": "1", "talk": "1", "table": "on", "offer": "0:8+1:8", "dealitem": "0:1+1:2", "mouse": "300,500"},
    "espionage": {**ANCIENT, "espionage": "1", "spyprep": "on"},
    "espionage-mission": {**ANCIENT, "espionage": "1", "spyprep": "on", "spy": "on", "mission": "2", "spyrisk": "1", "spycity": "0"},
    "tile-info": {**SETTLE, "tileinfo": "2,32"},
    "tile-menu": {**SETTLE, "menu": "2,32"},
    "hud-hover": {**SETTLE, "buttonstate": "hover:3"},
    "hud-pressed": {**SETTLE, "buttonstate": "pressed:3"},
    "hud-list-unit": {**SETTLE, "hudlist": "unit"},
    "hud-list-player": {**ANCIENT, "hudlist": "player"},
    "hud-list-research": {**SETTLE, "hudlist": "research"},
    "console-tooltip": {**ANCIENT, "buttonstate": "hover:5"},
    "tile-note": {**SETTLE, "tilenote": "2,32:This unit has already moved."},
    "popup-governor": {**SETTLE, "popup": "governor"},
}


def classpath():
    cp_file = os.path.join(ROOT, "desktop", "target", "classpath.txt")
    mvn = shutil.which("mvn") or os.path.join(ROOT, "mvnw.cmd" if os.name == "nt" else "mvnw")
    command = [mvn, "-q", "-pl", "desktop", "-am", "compile", "dependency:build-classpath", "-Dmdep.outputFile=" + cp_file]
    if mvn.endswith("mvnw") and not os.access(mvn, os.X_OK):
        command = ["sh"] + command
    subprocess.run(command, cwd=ROOT, check=True)
    with open(cp_file, encoding="utf-8") as stream:
        libs = stream.read().strip()
    classes = [os.path.join(ROOT, module, "target", "classes") for module in MODULES]
    return os.pathsep.join(classes + [libs])


def shoot(cp, art, out):
    os.makedirs(out, exist_ok=True)
    failed = []
    for name, params in STATES.items():
        png = os.path.join(out, name + ".png")
        command = ["java", "-Ds4x.art=" + art, "-Ds4x.window=" + WINDOW, "-Ds4x.screenshot=" + png]
        command += ["-Ds4x.%s=%s" % item for item in params.items()]
        command += ["-cp", cp, "dev.game4x.desktop.DesktopLauncher"]
        if sys.platform.startswith("linux") and not os.environ.get("DISPLAY") and shutil.which("xvfb-run"):
            command = ["xvfb-run", "-a", "-s", "-screen 0 1920x1080x24"] + command
        result = subprocess.run(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=180)
        if not os.path.exists(png):
            failed.append(name)
            sys.stderr.write("no frame for %s:\n%s\n" % (name, result.stdout.decode("utf-8", "replace")[-600:]))
    return failed


def digest(path):
    with open(path, "rb") as stream:
        return hashlib.sha256(stream.read()).hexdigest()


def main(argv):
    if len(argv) < 3 or argv[1] not in ("record", "compare"):
        sys.stderr.write(__doc__)
        return 2
    mode, directory = argv[1], os.path.abspath(argv[2])
    art = argv[3] if len(argv) > 3 else "proc"
    cp = classpath()
    if mode == "record":
        failed = shoot(cp, art, directory)
        print("recorded %d frames in %s%s" % (len(STATES) - len(failed), directory,
                                              "; no frame: " + ", ".join(failed) if failed else ""))
        return 1 if failed else 0
    fresh = tempfile.mkdtemp(prefix="golden-")
    failed = shoot(cp, art, fresh)
    differ = []
    for name in STATES:
        old, new = os.path.join(directory, name + ".png"), os.path.join(fresh, name + ".png")
        if os.path.exists(old) != os.path.exists(new) or (os.path.exists(old) and digest(old) != digest(new)):
            differ.append(name)
    print("compared %d frames: %s" % (len(STATES), "same" if not differ else "DIFFER: " + ", ".join(differ)))
    if differ:
        print("fresh frames: " + fresh)
    else:
        shutil.rmtree(fresh, ignore_errors=True)
    return 1 if differ or failed else 0


sys.exit(main(sys.argv))
