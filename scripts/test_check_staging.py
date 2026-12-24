import io
import lzma
import unittest
import zipfile
from check_staging import check


class StagingTest(unittest.TestCase):
    def test_nested_archive(self):
        marker = b"synthetic-ci-test-marker"
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("entry.txt", marker)
        data = lzma.compress(stream.getvalue())
        check(data, b"something else")
        with self.assertRaises(ValueError) as failure:
            check(data, marker)
        self.assertNotIn(marker.decode(), str(failure.exception))

    def test_log(self):
        with self.assertRaises(ValueError):
            check(b"line one\nsynthetic marker", b"synthetic marker")
