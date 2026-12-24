"""Validate and package a signed Maven-layout DBFlow staging repository."""
import argparse
import hashlib
import lzma
from pathlib import Path
import re
import xml.etree.ElementTree as ET
import zipfile

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
CHECKSUM_SUFFIXES = {".md5", ".sha1", ".sha256", ".sha512"}
REQUIRED_MODULES = {
    "core", "core-jvm", "core-android",
    "lib", "lib-jvm", "lib-android",
    "compiler", "dbflow-compiler-gradle",
    "sqlcipher", "livedata", "paging", "reactive-streams",
}


def text_at(element, path):
    return element.findtext(path, namespaces=NS)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def make_bundle(repository, output, group, version):
    require(re.fullmatch(r"[A-Za-z0-9_.-]+", version) and
            not version.upper().endswith("-SNAPSHOT"),
            "Central releases must have a valid, non-SNAPSHOT version")
    group_dir = repository.joinpath(*group.split("."))
    poms = sorted(repository.rglob("*.pom"))
    require(poms, "No POM files in the staging repository")
    modules = {}
    dependencies = set()
    for pom in poms:
        root = ET.parse(pom).getroot()
        artifact = text_at(root, "m:artifactId")
        coordinates = (text_at(root, "m:groupId"), artifact, text_at(root, "m:version"))
        require(coordinates[0] == group and coordinates[2] == version,
                f"Unexpected group/version in {pom}: {coordinates}")
        require(artifact and re.fullmatch(r"[A-Za-z0-9_.-]+", artifact),
                f"Invalid artifact ID in {pom}")
        expected = group_dir / artifact / version / f"{artifact}-{version}.pom"
        require(pom == expected, f"Invalid Maven layout: {pom}")
        for field in ("m:name", "m:description", "m:url", "m:licenses/m:license",
                      "m:developers/m:developer", "m:scm/m:connection"):
            require(root.find(field, NS) is not None, f"Missing {field} in {pom}")
        for dependency in root.findall("m:dependencies/m:dependency", NS):
            if text_at(dependency, "m:groupId") == group:
                require(text_at(dependency, "m:version") == version,
                        f"Unexpected DBFlow dependency version in {pom}")
                dependencies.add(text_at(dependency, "m:artifactId"))
        modules[artifact] = pom

    marker = f"{group}.gradle.plugin"
    require(REQUIRED_MODULES | {marker} <= modules.keys(),
            f"Missing publications: {sorted((REQUIRED_MODULES | {marker}) - modules.keys())}")
    require(dependencies <= modules.keys(),
            f"Unpublished DBFlow dependencies: {sorted(dependencies - modules.keys())}")
    for module in ("core", "lib"):
        # KGP publishes the ZIP-based Kotlin Archive wrapped in XZ, not a
        # standalone .kar file. Require the primary artifact at its Maven path.
        archive = modules[module].parent / f"{module}-{version}.kar.xz"
        require(archive.is_file() and archive.stat().st_size > 0,
                f"No Kotlin Archive for {module}: expected {archive.name}")
        try:
            with lzma.open(archive, "rb") as contents:
                require(contents.read(4) == b"PK\x03\x04",
                        f"Invalid Kotlin Archive (expected XZ-compressed ZIP): {archive}")
        except (lzma.LZMAError, EOFError) as error:
            raise ValueError(f"Invalid Kotlin Archive: {archive}") from error

    entries = []
    for artifact, pom in sorted(modules.items()):
        stem = f"{artifact}-{version}"
        artifacts = sorted(p for p in pom.parent.iterdir()
                           if p.is_file() and p.suffix not in CHECKSUM_SUFFIXES | {".asc"})
        # Plugin markers are deliberately POM-only; all other JAR/AAR/KAR
        # publications have source and documentation archives attached.
        binaries = [p for p in artifacts if p.name in
                    {stem + suffix for suffix in (".jar", ".aar", ".kar.xz", ".klib")}]
        if artifact != marker:
            require(binaries, f"Missing primary artifact in {pom.parent}")
            for suffix in ("-sources.jar", "-javadoc.jar"):
                require((pom.parent / (stem + suffix)).is_file(),
                        f"Missing {stem + suffix}")
        for file in artifacts:
            require(file.stat().st_size > 0, f"Empty artifact: {file}")
            signature = file.with_name(file.name + ".asc")
            require(signature.is_file() and signature.stat().st_size > 0,
                    f"Missing signature: {signature}")
            entries.append((file, signature))

    # Maven metadata and Gradle's signature checksums are intentionally omitted.
    # Central generates repository metadata after the deployment is approved.
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as bundle:
        for file, signature in entries:
            path = file.relative_to(repository).as_posix()
            bundle.write(file, path)
            bundle.write(signature, path + ".asc")
            for algorithm in ("md5", "sha1"):
                digest = hashlib.new(algorithm, usedforsecurity=False)
                with file.open("rb") as stream:
                    for block in iter(lambda: stream.read(1024 * 1024), b""):
                        digest.update(block)
                bundle.writestr(f"{path}.{algorithm}", digest.hexdigest() + "\n")
    return len(modules)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--group", default="io.github.agrosner.dbflow5")
    parser.add_argument("--version", required=True)
    args = parser.parse_args()
    try:
        modules = make_bundle(args.repository, args.output, args.group, args.version)
    except (ValueError, ET.ParseError) as error:
        parser.error(str(error))
    print(f"Packaged {modules} signed Maven publications in {args.output}")


if __name__ == "__main__":
    main()
