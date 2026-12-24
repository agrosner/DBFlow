"""Measure generation and compilation in disposable checkouts. Run after publishDbflow."""
import argparse
import csv
import hashlib
import html
import re
import shutil
import statistics
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = re.search(r"^version=(\S+)", (ROOT / "gradle.properties").read_text(), re.M)[1]
SCENARIOS = ("clean", "unchanged", "unrelated", "model", "rename", "delete")


def generated(project):
    base = project / "build/generated/dbflow/commonMain/kotlin"
    return {file.relative_to(base): hashlib.sha256(file.read_bytes()).hexdigest()
            for file in sorted(base.rglob("*.kt"))}


def durations(project, names):
    profiles = list((project / "build/reports/profile").glob("profile-*.html"))
    if not profiles:
        raise RuntimeError("Missing Gradle profile")
    report = max(profiles, key=lambda path: path.stat().st_mtime_ns).read_text()
    records = {}
    for row in re.findall(r"<tr[^>]*>(.*?)</tr>", report, re.S):
        cells = [html.unescape(re.sub("<[^>]+>", "", cell)).strip()
                 for cell in re.findall(r"<td[^>]*>(.*?)</td>", row, re.S)]
        if len(cells) >= 2 and cells[0] in names:
            parts = re.findall(r"([0-9.]+)\s*([hms])", cells[1])
            if parts:
                records[cells[0]] = sum(float(v) * {"h": 3600, "m": 60, "s": 1}[u] for v, u in parts)
    return [records[name] for name in names]


def build(args, project, clean=False, use_cache=False):
    root = args.project == "repository"
    names = (":tests:dbflowGenerate", ":tests:compileKotlinJvm") if root else (":dbflowGenerate", ":compileKotlin")
    tasks = ([":tests:clean" if root else "clean"] if clean else []) + [names[-1]]
    if not use_cache:
        tasks.append("--profile")
    command = [str(ROOT / "gradlew"), "-p", str(project), *tasks, "--console=plain",
               "--build-cache" if use_cache else "--no-build-cache",
               "--configuration-cache" if args.configuration_cache else "--no-configuration-cache",
               "-Pkotlin.incremental=" + str(args.incremental).lower(), "--max-workers=2",
               "-PkotlinVersion=" + args.kotlin, "-PdbflowVersion=" + VERSION,
               "-PdbflowRepository=" + str(args.repository.resolve())]
    start = time.monotonic()
    result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    seconds = time.monotonic() - start
    if result.returncode:
        sys.stderr.write(result.stdout[-3200:])
        raise RuntimeError("Benchmark build failed")
    outcomes = []
    for task in names:
        match = re.search(r"^> Task " + task + r"(?: ([A-Z-]+))?$", result.stdout, re.M)
        if not match:
            raise RuntimeError("Missing task " + task)
        outcomes.append(match[1] or "EXECUTED")
    return [seconds, *(durations(project, names) if not use_cache else [])], outcomes


def checkout(home):
    return Path(shutil.copytree(ROOT / "integration-tests/published-consumer", home,
                                ignore=shutil.ignore_patterns("build", ".gradle", ".kotlin")))


def benchmark(args, home, count):
    if args.project == "repository":
        project = home / "fixture"
        files = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode().split("\0")
        for name in filter(None, files):
            (project / name).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / name, project / name)
        module = project / "tests"
        source = module / "src/commonMain/kotlin"
    else:
        project = checkout(home / "fixture")
        module = project
        source = project / "src/main/kotlin"
    models = source / "Extra.kt"
    unrelated = source / "Utility.kt"
    extra = ("package extra\nimport com.dbflow5.annotation.Table\nimport com.dbflow5.annotation.PrimaryKey\n" +
             "".join(f"@Table data class Entry{i}(@PrimaryKey val id: Long)\n"
                     for i in range(count)))
    times = {key: [] for key in SCENARIOS}
    writer = csv.writer(sys.stdout)
    for iteration in range(args.warmups + args.runs):
        models.write_text(extra)
        unrelated.write_text("fun utility() = 0")
        for scenario in SCENARIOS:
            if scenario == "unrelated":
                unrelated.write_text(f"fun utility() = {iteration + 1}")
            elif scenario == "model":
                models.write_text(extra.replace("id: Long", "id: Int", 1))
            elif scenario == "rename":
                models.write_text(models.read_text().replace("Entry0(", "Renamed("))
            elif scenario == "delete":
                models.unlink()
            seconds, outcomes = build(args, project, clean=scenario == "clean")
            if scenario == "unchanged" and outcomes[0] != "UP-TO-DATE":
                raise RuntimeError("Unchanged models triggered generation")
            if iteration >= args.warmups:
                times[scenario].append(seconds)
                writer.writerow([count, iteration - args.warmups, scenario, *[round(x, 3) for x in seconds], *outcomes])
            if iteration == 0 and scenario in ("model", "rename", "delete"):
                incremental = generated(module)
                build(args, project, clean=True)
                if incremental != generated(module):
                    raise RuntimeError("Stale generated files after " + scenario)
    for scenario, values in times.items():
        writer.writerow([count, "median", scenario, *[round(statistics.median(v), 3) for v in zip(*values)]])


def verify_cache(args, home):
    first = checkout(home / "a")
    second = checkout(home / "b")
    build(args, first, use_cache=True)
    original = generated(first)
    _, unchanged = build(args, first, use_cache=True)
    _, restored = build(args, second, use_cache=True)
    if not original or original != generated(second) or restored[0] != "FROM-CACHE" or unchanged[0] != "UP-TO-DATE":
        raise RuntimeError(f"Generation reuse failed {unchanged} {restored}")
    for file in (second / "src/main/kotlin").rglob("*.kt"):
        file.unlink()
    build(args, second, use_cache=True)
    if generated(second):
        raise RuntimeError("Deleting the last model left generated sources")
    print("Checked unchanged builds, reuse across directories and last-model deletion.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", choices=["consumer", "repository"], default="consumer")
    parser.add_argument("--runs", type=int, default=10)
    parser.add_argument("--warmups", type=int, default=2)
    parser.add_argument("--kotlin", default="2.5.0")
    parser.add_argument("--repository", type=Path, default=ROOT / "build/maven-repository")
    parser.add_argument("--configuration-cache", action="store_true")
    parser.add_argument("--incremental", action=argparse.BooleanOptionalAction, default=True)
    parser.add_argument("--verify-cache", action="store_true")
    options = parser.parse_args()
    if options.runs < 1 or options.warmups < 0 or (options.project == "consumer" and not options.repository.is_dir()):
        parser.error("Provide a staged Maven repository and valid run counts")
    if options.verify_cache and options.project != "consumer":
        parser.error("Cache verification uses the standalone consumer")
    with tempfile.TemporaryDirectory() as temp:
        if options.verify_cache:
            verify_cache(options, Path(temp))
        else:
            print("extra_models,iteration,change,seconds,generation_seconds,kotlin_seconds,generation_outcome,kotlin_outcome")
            for size in (1, 100):
                benchmark(options, Path(temp) / str(size), size)
