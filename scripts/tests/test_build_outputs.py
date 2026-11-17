"""Prevent stale generated packages from being mistaken for current release outputs."""
import json
from pathlib import Path
import runpy
import tempfile
import unittest

VERIFY = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'verify-build-outputs.py'))['verify_outputs']


class BuildOutputTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        for folder, variant, package in [('apk/debug', 'debug', 'com.ellenox.calendaralarm'), ('apk/release', 'release', 'com.ellenox.calendaralarm'), ('apk/androidTest/debug', 'debugAndroidTest', 'com.ellenox.calendaralarm.test')]:
            directory = self.root / folder
            directory.mkdir(parents=True)
            (directory / 'current.apk').write_bytes(b'fixture')
            (directory / 'output-metadata.json').write_text(json.dumps(dict(applicationId=package, variantName=variant, elements=[dict(outputFile='current.apk')])))
        bundle = self.root / 'bundle/release'
        bundle.mkdir(parents=True)
        (bundle / 'current-release.aab').write_bytes(b'fixture')

    def test_app_variants_and_test_companion_are_distinguished(self):
        result = VERIFY(self.root)
        self.assertEqual(result['application_id'], 'com.ellenox.calendaralarm')
        self.assertEqual(result['test_application_id'], 'com.ellenox.calendaralarm.test')

    def test_old_bundle_from_a_previous_module_name_is_rejected(self):
        (self.root / 'bundle/release/old-name-release.aab').write_bytes(b'old')
        with self.assertRaises(ValueError):
            VERIFY(self.root)

    def test_apk_not_referenced_by_current_metadata_is_rejected(self):
        (self.root / 'apk/debug/old-name.apk').write_bytes(b'old')
        with self.assertRaises(ValueError):
            VERIFY(self.root)

    def test_unexpected_application_id_or_missing_current_apk_is_rejected(self):
        metadata = self.root / 'apk/debug/output-metadata.json'
        value = json.loads(metadata.read_text())
        value['applicationId'] = 'com.ellenox.calendaralarm.accidental-copy'
        metadata.write_text(json.dumps(value))
        with self.assertRaises(ValueError):
            VERIFY(self.root)
