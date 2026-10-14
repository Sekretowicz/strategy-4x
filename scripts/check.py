"""Builds and tests through the Maven wrapper and prints a short summary instead of the Maven log.

Arguments are "name:value" pairs (lowercase, like run.cmd):
  module:core          only this module (with -am, other modules' tests are not run)
  test:PathfinderTest  -Dtest=...; several classes joined by "+", a method after "#"
  goal:verify          Maven goal (default: verify without module, test with one)
  any other name:value becomes -Ds4x.name=value (soak:50, bench:on)

Output: one line on success; on failure the failed tests with message and the first frames of
the project's own code, or the [ERROR] lines of the build when it failed before the tests.
The full Maven log is kept in target/check.log.
"""
import glob
import os
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LOG = os.path.join(ROOT, "target", "check.log")
FRAMES = 6


def parse(args):
    opts, props = {}, []
    for arg in args:
        name, _, value = arg.partition(":")
        if name in ("module", "test", "goal"):
            opts[name] = value
        else:
            props.append(f"-Ds4x.{name}={value}")
    return opts, props


def command(opts, props):
    wrapper = os.path.join(ROOT, "mvnw.cmd" if os.name == "nt" else "mvnw")
    cmd = [wrapper, "-B", "-ntp"]
    module = opts.get("module")
    if module:
        cmd += ["-pl", module, "-am", "-Dsurefire.failIfNoSpecifiedTests=false"]
        if "test" not in opts:
            # -am builds dependencies too; their tests are not what was asked for
            cmd += [f"-Dtest={test_pattern(module)}"]
    if "test" in opts:
        cmd += [f"-Dtest={opts['test'].replace('+', ',')}", "-Dsurefire.failIfNoSpecifiedTests=false"]
    cmd.append(opts.get("goal") or ("test" if module else "verify"))
    return cmd + props


def test_pattern(module):
    names = []
    for path in glob.glob(os.path.join(ROOT, module, "src", "test", "java", "**", "*Test.java"), recursive=True):
        names.append(os.path.splitext(os.path.basename(path))[0])
    return ",".join(sorted(names)) or "NoTests"


def reports(since):
    for path in sorted(glob.glob(os.path.join(ROOT, "*", "target", "surefire-reports", "TEST-*.xml"))):
        if os.path.getmtime(path) >= since:
            yield path


def frames(trace):
    lines = [line.strip() for line in (trace or "").splitlines()]
    own = [line for line in lines if line.startswith("at dev.game4x.")]
    return own[:FRAMES] or lines[1:1 + FRAMES]


def main():
    opts, props = parse(sys.argv[1:])
    cmd = command(opts, props)
    os.makedirs(os.path.dirname(LOG), exist_ok=True)
    start = time.time()
    with open(LOG, "w", encoding="utf-8", errors="replace") as log:
        log.write(" ".join(cmd) + "\n")
        log.flush()
        code = subprocess.call(cmd, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
    seconds = round(time.time() - start)

    total = skipped = 0
    failed = []
    for path in reports(start):
        suite = ET.parse(path).getroot()
        total += int(suite.get("tests", 0))
        skipped += int(suite.get("skipped", 0))
        for case in suite.iter("testcase"):
            for problem in list(case.findall("failure")) + list(case.findall("error")):
                failed.append((case.get("classname", "").rsplit(".", 1)[-1], case.get("name"), problem))

    if code == 0 and not failed:
        print(f"OK: {total} tests, {skipped} skipped, {seconds}s")
        if total == 0 and "test" in opts:
            print("WARNING: no tests ran - check the class and method names")
        return 0
    if failed:
        print(f"FAILED: {len(failed)} of {total} tests, {seconds}s (log: target/check.log)")
        for cls, name, problem in failed:
            message = (problem.get("message") or problem.get("type") or "").strip().splitlines()
            print(f"- {cls}#{name}: {problem.get('type', '').rsplit('.', 1)[-1]}")
            for line in message[:4]:
                print(f"    {line[:200]}")
            for line in frames(problem.text):
                print(f"    {line}")
        return 1
    print(f"BUILD FAILED, {seconds}s (log: target/check.log)")
    with open(LOG, encoding="utf-8", errors="replace") as log:
        errors = []
        for line in log:
            if "-> [Help" in line:
                break  # the rest is Maven's advice on how to rerun
            if line.startswith("[ERROR]") and line.strip() != "[ERROR]" and line.rstrip() not in errors:
                errors.append(line.rstrip())
    for line in errors[:25]:
        print(line[:220])
    return code or 1


if __name__ == "__main__":
    sys.exit(main())
