"""Privacy and fail-closed behavior for the optional read-only device audit."""
from pathlib import Path
import runpy
import unittest

AUDIT = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'audit-device.py'))


class DeviceAuditTests(unittest.TestCase):
    def test_test_runner_is_not_reported_as_another_app(self):
        packages = AUDIT['package_inventory']('package:com.ellenox.calendaralarm\npackage:com.ellenox.calendaralarm.test\npackage:com.ellenox.calendaralarm.debug\npackage:com.other.app\n')
        self.assertEqual(packages['applications'], ['com.ellenox.calendaralarm', 'com.ellenox.calendaralarm.debug'])
        self.assertEqual(packages['instrumentation'], ['com.ellenox.calendaralarm.test'])

    def test_only_pending_records_are_counted_and_content_is_not_returned(self):
        raw = '''Alarm manager state:
  3 pending alarms:
    RTC_WAKEUP #0: Alarm{abc type 0 origWhen 1800000000000 whenElapsed 50 com.ellenox.calendaralarm}
      tag=*walarm*:com.ellenox.calendaralarm/.platform.MeetingAlarmReceiver
    RTC_WAKEUP #1: Alarm{def type 0 origWhen 1800000000000 whenElapsed 50 com.ellenox.calendaralarm}
      tag=*walarm*:com.ellenox.calendaralarm/.platform.MeetingAlarmReceiver
    RTC_WAKEUP #2: Alarm{123 type 0 origWhen 1800000010000 whenElapsed 50 com.other.app}
      title=Invented private title
  Alarm history:
    RTC_WAKEUP #0: Alarm{bad type 0 origWhen 1800000000000 whenElapsed 50 com.ellenox.calendaralarm}
'''
        result = AUDIT['pending_inventory'](raw)
        self.assertEqual(result['meeting_receiver_records'], 2)
        self.assertEqual(result['application_alarm_records'], 2)
        self.assertEqual(result['coincident_due_groups'], 1)
        self.assertNotIn('Invented private title', str(result))
        self.assertNotIn('1800000000000', str(result))

    def test_unknown_or_truncated_dump_never_claims_zero_alarms(self):
        for raw in ['OEM-specific output', '  1 pending alarms:\n  Stats:\n']:
            result = AUDIT['pending_inventory'](raw)
            self.assertEqual(result['status'], 'unsupported_dump_format')
            self.assertNotIn('application_alarm_records', result)

    def test_empty_recognized_pending_store_is_valid(self):
        result = AUDIT['pending_inventory']('  0 pending alarms:\n  Stats:\n')
        self.assertEqual(result['status'], 'parsed')
        self.assertEqual(result['application_alarm_records'], 0)
