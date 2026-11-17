#!/usr/bin/env python3
"""Read-only package/alarm inventory. Never installs, cancels, triggers, or clears alarms."""
import argparse
from collections import Counter
import json
import re
import subprocess

PACKAGE = 'com.ellenox.calendaralarm'


def package_inventory(text):
    packages = sorted(set(re.findall(r'^package:(com\.ellenox\.calendaralarm(?:\.[A-Za-z0-9_]+)*)\s*$', text, re.MULTILINE)))
    return dict(applications=[name for name in packages if name != PACKAGE + '.test'], instrumentation=[name for name in packages if name == PACKAGE + '.test'])


def pending_inventory(text):
    lines = text.expandtabs().splitlines()
    for index, line in enumerate(lines):
        match = re.fullmatch(r'(\s*)(\d+) pending alarms:\s*', line)
        if match:
            indentation = len(match[1])
            expected = int(match[2])
            break
    else:
        return dict(status='unsupported_dump_format', scope='pending store only; history is excluded')
    records = {}
    current = None
    for line in lines[index + 1:]:
        if not line.strip():
            continue
        if len(line) - len(line.lstrip()) <= indentation:
            break
        alarm = re.search(r'Alarm\{([0-9a-fA-F]+)\s+([^}]+)\}', line)
        if alarm:
            current = alarm[1]
            fields = alarm[2]
            due = re.search(r'\borigWhen\s+(\d+)\b', fields)
            records[current] = dict(package=fields.split()[-1], due=due[1] if due else None, receiver=False)
        if current and 'MeetingAlarmReceiver' in line:
            records[current]['receiver'] = True
    if len(records) != expected:
        return dict(status='unsupported_dump_format', reason='pending-store count/inventory mismatch')
    owned = [record for record in records.values() if record['package'] == PACKAGE]
    meetings = [record for record in owned if record['receiver']]
    coincident = Counter(record['due'] for record in meetings if record['due'] is not None)
    return dict(
        status='parsed', scope='all device users; pending store only',
        application_alarm_records=len(owned), meeting_receiver_records=len(meetings),
        coincident_due_groups=sum(count > 1 for count in coincident.values()),
        limits='Counts cannot distinguish tests, separate meetings, or selected lead checkpoints; coincident times do not prove duplicates.',
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', help='ADB device serial when more than one device is attached')
    parser.add_argument('--user', type=int, help='Android user/profile ID (defaults to foreground user)')
    args = parser.parse_args()
    command = ['adb'] + (['-s', args.serial] if args.serial else [])

    def read(*arguments):
        result = subprocess.run(command + list(arguments), capture_output=True, text=True, timeout=20, check=False)
        if result.returncode != 0 or result.stdout.lstrip().startswith(('Error:', 'Permission Denial')):
            raise ValueError('ADB read failed; connect/unlock/authorize one device or provide --serial/--user.')
        return result.stdout

    try:
        if read('get-state').strip() != 'device':
            raise ValueError('No authorized Android device is available.')
        user = str(args.user) if args.user is not None else read('shell', 'am', 'get-current-user').strip()
        if not user.isdigit():
            raise ValueError('Could not identify the Android user/profile.')
        packages = package_inventory(read('shell', 'pm', 'list', 'packages', '--user', user, PACKAGE))
        pending = pending_inventory(read('shell', 'dumpsys', 'alarm'))
    except (OSError, subprocess.TimeoutExpired, ValueError) as failure:
        raise SystemExit(str(failure)) from None
    print(json.dumps(dict(
        user=int(user), packages=packages, pending=pending,
        notes=['Other profiles are not inspected for installs; use --user for them.', 'The .test package is the test runner, not a second production app.', 'Raw alarm dumps, titles, event IDs, timestamps, and other app contents are not printed or saved.'],
    ), indent=2))
    if pending['status'] != 'parsed':
        raise SystemExit(2)


if __name__ == '__main__':
    main()
