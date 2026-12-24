from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from benchmark_build import durations, generated


class BenchmarkTest(unittest.TestCase):
    def test_profile(self):
        with TemporaryDirectory() as folder:
            project = Path(folder)
            report = project / "build/reports/profile/profile-01.html"
            report.parent.mkdir(parents=True)
            report.write_text("""
                <tr><td>:dbflowGenerate</td><td class="numeric">0.005s</td></tr>
                <tr><td>:compileKotlin</td><td class="numeric">1m2.30s</td></tr>
            """)
            self.assertEqual([0.005, 62.3], durations(project, [":dbflowGenerate", ":compileKotlin"]))

    def test_changed_source_is_detected(self):
        with TemporaryDirectory() as folder:
            project = Path(folder)
            model = project / "build/generated/dbflow/commonMain/kotlin/Model.kt"
            model.parent.mkdir(parents=True)
            model.write_text("class Model")
            original = generated(project)
            model.write_text("class Model(val id: Long)")
            self.assertNotEqual(original, generated(project))
