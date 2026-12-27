"""Checks the Paper update boundary without network access or server processes."""
from contextlib import redirect_stderr, redirect_stdout
import copy
from http.client import IncompleteRead
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import URLError


spec = importlib.util.spec_from_file_location(
    'paper_stable_check', Path(__file__).with_name('check-paper-stable.py'))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def build_record(build=91, channel='BETA', checksum='a' * 64):
    name = f'paper-26.4.1-{build}.jar'
    return {'id': build, 'channel': channel, 'time': '2026-11-14T21:25:02Z',
            'downloads': {'server:default': {'name': name, 'checksums': {'sha256': checksum},
                'url': f'https://fill-data.papermc.io/v1/objects/{checksum}/{name}'}}}


class PaperStableCheckTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.properties = Path(directory.name) / 'gradle.properties'
        self.properties.write_text(
            'shopchestPaperVersion=26.4.1\nshopchestPaperBuild=91\n'
            'shopchestPaperChannel=BETA\nshopchestPaperApiVersion=26.4.1.build.91-beta\n'
            f'shopchestPaperSha256={"a" * 64}\n')
        self.pinned = check.read_pinned(self.properties)
        self.targets = {'version': '26.4.1', 'channel': 'BETA',
                        'library': {'build': 91, 'sha256': 'a' * 64},
                        'compatibility': {'build': 90, 'sha256': 'a' * 64},
                        'reviewedOnly': {'build': 92, 'sha256': 'c' * 64}}
        patcher = patch.object(check, 'read_targets', return_value=self.targets)
        patcher.start()
        self.addCleanup(patcher.stop)

    def invoke(self, records=None, error=None):
        stdout, stderr = io.StringIO(), io.StringIO()
        with patch.object(check, 'fetch_builds', return_value=records, side_effect=error), \
                redirect_stdout(stdout), redirect_stderr(stderr):
            status = check.main(['--properties', str(self.properties)])
        return status, stdout.getvalue(), stderr.getvalue()

    def test_current_reports_exact_metadata_without_changing_properties(self):
        before = self.properties.read_bytes()
        status, stdout, stderr = self.invoke([build_record(), build_record(90)])
        result = json.loads(stdout)
        self.assertEqual(status, 0)
        self.assertEqual(stderr, '')
        self.assertEqual(result['status'], 'current')
        self.assertEqual(result['latest']['api'], '26.4.1.build.91-beta')
        self.assertEqual(result['latest']['sha256'], 'a' * 64)
        self.assertEqual(result['source'], check.BUILDS_URL)
        self.assertEqual(self.properties.read_bytes(), before)

    def test_selects_highest_beta_without_switching_channel(self):
        other_channels = [{'id': 997 + i, 'channel': channel}
                          for i, channel in enumerate(('ALPHA', 'STABLE', 'RECOMMENDED'))]
        status, stdout, _ = self.invoke([build_record(92, checksum='b' * 64), *other_channels,
                                         build_record(), build_record(90)])
        result = json.loads(stdout)
        self.assertEqual(status, 2)
        self.assertEqual(result['status'], 'update-needed')
        self.assertEqual(result['latest']['build'], 92)

    def test_reviewed_later_beta_does_not_change_the_library_target(self):
        pinned = self.pinned
        releases = [build_record(90), build_record(), build_record(92, checksum='c' * 64)]
        result, code = check.compare(pinned, releases)
        self.assertEqual((0, 'reviewed-pin', 91, 92),
                         (code, result['status'], result['pinned']['build'], result['latest']['build']))
        self.assertEqual(2, check.compare(pinned, [*releases, build_record(93)])[1])
        self.assertEqual(2, check.compare(pinned, [*releases[:2], build_record(92)])[1])

    def test_both_approved_runtime_digests_are_required(self):
        for records in ([build_record()], [build_record(), build_record(90, checksum='b' * 64)]):
            with self.subTest(records=records), self.assertRaisesRegex(check.CheckError, 'Compatibility'):
                check.compare(self.pinned, records)
        self.targets['library']['sha256'] = 'b' * 64
        with self.assertRaisesRegex(check.CheckError, 'Library'):
            check.compare(self.pinned, [build_record(), build_record(90)])

    def test_unknown_channel_cannot_hide_newer_build(self):
        for channel in ('STBALE', 'stable', {}, None):
            status, stdout, stderr = self.invoke([build_record(), {'id': 92, 'channel': channel}])
            with self.subTest(channel=channel):
                self.assertEqual(status, 1)
                self.assertEqual(stdout, '')
                self.assertIn('Unknown or malformed channel', stderr)

    def test_duplicate_ids_across_channels_fail(self):
        for channel in ('ALPHA', 'STABLE', 'RECOMMENDED', 'BETA'):
            with self.subTest(channel=channel), self.assertRaisesRegex(check.CheckError, 'Duplicate'):
                check.compare(self.pinned, [build_record(), build_record(channel=channel)])

    def test_other_pinned_family_is_rejected_before_network(self):
        self.properties.write_text(self.properties.read_text().replace('26.4.1', '26.4'))
        with patch.object(check, 'fetch_builds') as fetch, redirect_stderr(io.StringIO()):
            self.assertEqual(check.main(['--properties', str(self.properties)]), 1)
        fetch.assert_not_called()

    def test_inconsistent_pinned_metadata_fails(self):
        original = self.properties.read_text()
        invalid = [original.replace('26.4.1.build.91-beta', '26.4.1.build.90-beta'),
                   original.replace('Channel=BETA', 'Channel=ALPHA'),
                   original.replace('Build=91', 'Build=0'),
                   original.replace('a' * 64, 'bad'),
                   original + 'shopchestPaperBuild=92\n',
                   original.replace('shopchestPaperBuild=91\n', '')]
        for content in invalid:
            with self.subTest(content=content):
                self.properties.write_text(content)
                with self.assertRaises(check.CheckError):
                    check.read_pinned(self.properties)

    def test_record_version_is_checked_when_present(self):
        for version in ('26.4', {'id': '26.4'}, None):
            record = build_record()
            record['version'] = version
            with self.subTest(version=version), self.assertRaisesRegex(check.CheckError, 'family'):
                check.compare(self.pinned, [record])
        for version in ('26.4.1', {'id': '26.4.1'}):
            record = build_record()
            record['version'] = version
            self.assertEqual(check.compare(self.pinned, [record, build_record(90)])[1], 0)

    def test_same_build_checksum_mismatch_fails_even_with_newer_available(self):
        for records in ([build_record(checksum='b' * 64)],
                        [build_record(checksum='b' * 64), build_record(92)]):
            with self.subTest(records=records), self.assertRaisesRegex(check.CheckError, 'same build'):
                check.compare(self.pinned, records)

    def test_missing_pin_cannot_be_treated_as_an_update(self):
        with self.assertRaisesRegex(check.CheckError, 'Pinned build missing'):
            check.compare(self.pinned, [build_record(92)])

    def test_refuses_downgrade_or_stale_metadata(self):
        with self.assertRaisesRegex(check.CheckError, 'downgrade or stale'):
            check.compare(self.pinned, [build_record(90), build_record(92, channel='ALPHA')])

    def test_rejects_malformed_or_no_beta_metadata(self):
        for records in ({'builds': []}, [], [None], [{'id': True, 'channel': 'BETA'}],
                        [{'id': 91}], [build_record(channel='ALPHA')],
                        [build_record(), build_record()], [{'id': 91, 'channel': 'BETA'}]):
            with self.subTest(records=records), self.assertRaises(check.CheckError):
                check.compare(self.pinned, records)

    def test_rejects_untrusted_downloads_and_invalid_checksums(self):
        original = build_record()
        changes = [('url', 'http://fill-data.papermc.io/file.jar'),
                   ('url', 'https://fill-data.papermc.io.evil.example/file.jar'),
                   ('url', original['downloads']['server:default']['url'].replace('a' * 64, 'b' * 64)),
                   ('name', 'paper-26.4-91.jar'), ('checksums', {'sha256': 'bad'})]
        for key, value in changes:
            record = copy.deepcopy(original)
            record['downloads']['server:default'][key] = value
            with self.subTest(key=key, value=value), self.assertRaises(check.CheckError):
                check.compare(self.pinned, [record])

    def test_request_is_fresh_and_scoped_to_official_family(self):
        with patch.object(check, 'urlopen') as urlopen:
            urlopen.return_value.__enter__.return_value.read.return_value = json.dumps([build_record()]).encode()
            self.assertEqual(check.fetch_builds(), [build_record()])
        request = urlopen.call_args.args[0]
        self.assertEqual(request.full_url, 'https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds')
        headers = {key.lower(): value for key, value in request.header_items()}
        self.assertIn('no-cache', headers['cache-control'])
        self.assertEqual(headers['pragma'], 'no-cache')
        self.assertIn('ShopChest', headers['user-agent'])
        self.assertEqual(urlopen.call_args.kwargs['timeout'], 30)

    def test_network_and_invalid_json_fail_clearly(self):
        for error in (URLError('offline'), TimeoutError('timed out'), IncompleteRead(b'partial')):
            with self.subTest(error=error), patch.object(check, 'urlopen', side_effect=error):
                with self.assertRaisesRegex(check.CheckError, 'Cannot freshly check'):
                    check.fetch_builds()
        with patch.object(check, 'urlopen') as urlopen:
            urlopen.return_value.__enter__.return_value.read.return_value = b'not JSON'
            with self.assertRaisesRegex(check.CheckError, 'not valid JSON'):
                check.fetch_builds()
        status, stdout, stderr = self.invoke(error=check.CheckError('offline'))
        self.assertEqual(status, 1)
        self.assertEqual(stdout, '')
        self.assertIn('offline', stderr)


if __name__ == '__main__':
    unittest.main()
