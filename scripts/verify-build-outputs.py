#!/usr/bin/env python3
"""Check current Gradle output metadata and reject stale duplicate artifacts."""
import json
from pathlib import Path

APPLICATION_ID = 'com.ellenox.calendaralarm'


def verify_outputs(outputs):
    expected_apks = set()
    for folder, variant, package in [
        ('apk/debug', 'debug', APPLICATION_ID),
        ('apk/release', 'release', APPLICATION_ID),
        ('apk/androidTest/debug', 'debugAndroidTest', APPLICATION_ID + '.test'),
    ]:
        directory = outputs / folder
        metadata = json.loads((directory / 'output-metadata.json').read_text())
        if metadata.get('applicationId') != package or metadata.get('variantName') != variant:
            raise ValueError(f'Unexpected package or variant in {folder}')
        elements = metadata.get('elements', [])
        if not elements:
            raise ValueError(f'Missing APK outputs in {folder}')
        for element in elements:
            name = element['outputFile']
            if Path(name).name != name or not name.endswith('.apk'):
                raise ValueError('Invalid APK output filename')
            apk = directory / name
            if not apk.is_file():
                raise ValueError(f'Current APK missing in {folder}')
            expected_apks.add(apk)
    actual_apks = set((outputs / 'apk').rglob('*.apk'))
    if actual_apks != expected_apks:
        raise ValueError('Stale or unexpected APKs found; run ./gradlew clean and rebuild')
    bundles = list((outputs / 'bundle').rglob('*.aab'))
    if len(bundles) != 1 or bundles[0].parent != outputs / 'bundle/release':
        raise ValueError('Expected one current release AAB; run ./gradlew clean and rebuild')
    return dict(application_id=APPLICATION_ID, test_application_id=APPLICATION_ID + '.test', apk_count=len(expected_apks), release_bundle=bundles[0].name)


def main():
    root = Path(__file__).resolve().parents[1]
    print(json.dumps(verify_outputs(root / 'build/outputs'), indent=2))


if __name__ == '__main__':
    main()
