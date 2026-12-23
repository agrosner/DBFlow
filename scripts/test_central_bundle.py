"""Tests for Central bundle validation without credentials or network access."""
import io
import lzma
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from central_bundle import make_bundle, REQUIRED_MODULES


GROUP, VERSION = "io.github.agrosner.dbflow5", "5.0.0-alpha2"
MARKER = f"{GROUP}.gradle.plugin"


class BundleTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name) / "repository"
        self.output = Path(self.temp.name) / "bundle.zip"
        for module in REQUIRED_MODULES | {MARKER}:
            directory = self.repo / "io/github/agrosner/dbflow5" / module / VERSION
            directory.mkdir(parents=True)
            stem = f"{module}-{VERSION}"
            pom = f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion><groupId>{GROUP}</groupId>
              <artifactId>{module}</artifactId><version>{VERSION}</version>
              <name>DBFlow</name><description>Database library</description>
              <url>https://github.com/agrosner/DBFlow</url>
              <licenses><license><name>MIT</name></license></licenses>
              <developers><developer><id>agrosner</id></developer></developers>
              <scm><connection>scm:git:https://github.com/agrosner/DBFlow.git</connection></scm>
              </project>"""
            self.artifact(directory / (stem + ".pom"), pom)
            if module != MARKER:
                for suffix in (".jar", "-sources.jar", "-javadoc.jar"):
                    self.artifact(directory / (stem + suffix), "artifact")
            if module in ("core", "lib"):
                # Model the actual publication format: an XZ-compressed ZIP.
                archive = io.BytesIO()
                with ZipFile(archive, "w") as kar:
                    kar.writestr("fixture.klib", "Kotlin library")
                self.artifact(directory / (stem + ".kar.xz"), lzma.compress(archive.getvalue()))
            (directory.parent / "maven-metadata.xml").write_text("repository metadata")

    @staticmethod
    def artifact(path, content):
        if isinstance(content, bytes):
            path.write_bytes(content)
        else:
            path.write_text(content)
        path.with_name(path.name + ".asc").write_text("fixture signature")
        path.with_name(path.name + ".sha256").write_text("fixture checksum")

    def path(self, module, suffix):
        return self.repo / "io/github/agrosner/dbflow5" / module / VERSION / f"{module}-{VERSION}{suffix}"

    def bundle(self):
        return make_bundle(self.repo, self.output, GROUP, VERSION)

    def test_signed_bundle_has_maven_layout_and_required_checksums(self):
        self.assertEqual(self.bundle(), len(REQUIRED_MODULES) + 1)
        with ZipFile(self.output) as bundle:
            entries = bundle.namelist()
            archive = self.path("lib", ".kar.xz").relative_to(self.repo).as_posix()
            for suffix in ("", ".asc", ".md5", ".sha1"):
                self.assertIn(archive + suffix, entries)
            self.assertFalse(any("maven-metadata.xml" in name for name in entries))
            self.assertFalse(any(name.endswith(".sha256") for name in entries))

    def test_missing_signature_rejected(self):
        self.path("lib", ".jar.asc").unlink()
        with self.assertRaisesRegex(ValueError, "Missing signature"):
            self.bundle()

    def test_missing_sources_rejected(self):
        self.path("compiler", "-sources.jar").unlink()
        with self.assertRaisesRegex(ValueError, "Missing .*sources"):
            self.bundle()

    def test_missing_kar_rejected(self):
        self.path("core", ".kar.xz").unlink()
        with self.assertRaisesRegex(ValueError, "No Kotlin Archive"):
            self.bundle()

    def test_uncompressed_kar_rejected(self):
        self.path("core", ".kar.xz").rename(self.path("core", ".kar"))
        with self.assertRaisesRegex(ValueError, "No Kotlin Archive"):
            self.bundle()

    def test_invalid_kar_xz_rejected(self):
        self.path("core", ".kar.xz").write_bytes(b"not an XZ archive")
        with self.assertRaisesRegex(ValueError, "Invalid Kotlin Archive"):
            self.bundle()

    def test_xz_that_is_not_zip_rejected(self):
        self.path("lib", ".kar.xz").write_bytes(lzma.compress(b"not a ZIP"))
        with self.assertRaisesRegex(ValueError, "Invalid Kotlin Archive"):
            self.bundle()

    def test_missing_kar_signature_rejected(self):
        self.path("lib", ".kar.xz.asc").unlink()
        with self.assertRaisesRegex(ValueError, "Missing signature"):
            self.bundle()

    def test_missing_module_rejected(self):
        self.path("core-jvm", ".pom").unlink()
        with self.assertRaisesRegex(ValueError, "Missing publications"):
            self.bundle()

    def test_snapshot_rejected(self):
        with self.assertRaisesRegex(ValueError, "non-SNAPSHOT"):
            make_bundle(self.repo, self.output, GROUP, "5.0.0-SNAPSHOT")

    def test_unpublished_dependency_rejected(self):
        pom = self.path("lib", ".pom")
        pom.write_text(pom.read_text().replace("</project>", f"""
          <dependencies><dependency><groupId>{GROUP}</groupId>
          <artifactId>internal-only</artifactId><version>{VERSION}</version>
          </dependency></dependencies></project>"""))
        with self.assertRaisesRegex(ValueError, "Unpublished DBFlow dependencies"):
            self.bundle()


if __name__ == "__main__":
    unittest.main()
