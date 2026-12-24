"""Measure generation and compilation in disposable checkouts. Run after publishDbflow."""
import argparse
import csv
import hashlib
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


def build(args, project, clean=False, use_cache=False):
    tasks = (["clean"] if clean else []) + ["compileKotlin"]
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
    for task in ("dbflowGenerate", "compileKotlin"):
        match = re.search(r"^> Task :" + task + r"(?: ([A-Z-]+))?$", result.stdout, re.M)
        if not match:
            raise RuntimeError("Missing task " + task)
        outcomes.append(match[1] or "EXECUTED")
    return seconds, outcomes


def checkout(home):
    return Path(shutil.copytree(ROOT / "integration-tests/published-consumer", home,
                                ignore=shutil.ignore_patterns("build", ".gradle", ".kotlin")))


def benchmark(args, home, count):
    project = checkout(home / "fixture")
    source = project / "src/main/kotlin"
    models = source / "Extra.kt"
    unrelated = source / "Utility.kt"
    extra = ("package extra\nimport com.dbflow5.annotation.*\n" +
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
                writer.writerow([count, iteration - args.warmups, scenario, round(seconds, 3), *outcomes])
            if iteration == 0 and scenario in ("model", "rename", "delete"):
                incremental = generated(project)
                build(args, project, clean=True)
                if incremental != generated(project):
                    raise RuntimeError("Stale generated files after " + scenario)
    for scenario, values in times.items():
        writer.writerow([count, "median", scenario, round(statistics.median(values), 3)])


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
    parser.add_argument("--runs", type=int, default=10)
    parser.add_argument("--warmups", type=int, default=2)
    parser.add_argument("--kotlin", default="2.5.0")
    parser.add_argument("--repository", type=Path, default=ROOT / "build/maven-repository")
    parser.add_argument("--configuration-cache", action="store_true")
    parser.add_argument("--incremental", action=argparse.BooleanOptionalAction, default=True)
    parser.add_argument("--verify-cache", action="store_true")
    options = parser.parse_args()
    if options.runs < 1 or options.warmups < 0 or not options.repository.is_dir():
        parser.error("Provide a staged Maven repository and valid run counts")
    with tempfile.TemporaryDirectory() as temp:
        if options.verify_cache:
            verify_cache(options, Path(temp))
        else:
            print("extra_models,iteration,change,seconds,dbflowGenerate,compileKotlin")
            for size in (1, 100):
                benchmark(options, Path(temp) / str(size), size)
