"""Paper family selection and per-artifact integrity, with no external requests."""
from contextlib import redirect_stderr, redirect_stdout
import hashlib
from http.client import IncompleteRead
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import URLError
import zipfile


spec = importlib.util.spec_from_file_location('paper_check', Path(__file__).with_name('check-paper-stable.py'))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def build_record(build=94, channel='BETA', checksum='a' * 64):
    name = f'paper-26.4.1-{build}.jar'
    return {'id': build, 'channel': channel, 'time': '2026-12-29T08:55:31Z',
            'downloads': {'server:default': {'name': name, 'checksums': {'sha256': checksum},
                'url': f'https://fill-data.papermc.io/v1/objects/{checksum}/{name}'}}}


class PaperCheckTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.properties = self.root / 'gradle.properties'
        self.properties.write_text('shopchestPaperVersion=26.4.1\n')

    def invoke(self, records=None, error=None):
        stdout, stderr = io.StringIO(), io.StringIO()
        with patch.object(check, 'fetch_builds', return_value=records, side_effect=error), \
                redirect_stdout(stdout), redirect_stderr(stderr):
            status = check.main(['--properties', str(self.properties)])
        return status, stdout.getvalue(), stderr.getvalue()

    def test_select_latest_number_without_editing_the_family(self):
        before = self.properties.read_bytes()
        for number in (94, 95, 101):
            status, stdout, stderr = self.invoke([build_record(number), build_record(number-1)])
            self.assertEqual((status, stderr), (0, ''))
            latest = json.loads(stdout)['latest']
            self.assertEqual(latest['build'], number)
            self.assertEqual(latest['api'], f'26.4.1.build.{number}-beta')
            self.assertEqual(self.properties.read_bytes(), before)

    def test_stable_release_wins_when_newest(self):
        result = self.invoke([build_record(95, 'STABLE'), build_record(94)])
        self.assertEqual(json.loads(result[1])['latest']['api'], '26.4.1.build.95-stable')

    def test_version_cannot_be_substituted(self):
        for version in ('26.3', '26.4', '26.4.2', {'id': '26.5'}, None):
            self.assertEqual(self.invoke([build_record() | {'version': version}])[0], 1)
        for version in ('26.4.1', {'id': '26.4.1'}):
            self.assertEqual(self.invoke([build_record() | {'version': version}])[0], 0)

    def test_only_the_family_belongs_in_gradle_properties(self):
        for value in ('shopchestPaperVersion=26.3', '', 'shopchestPaperVersion=26.4.1\nshopchestPaperBuild=94',
                      'shopchestPaperVersion=26.4.1\nshopchestPaperVersion=26.4.1'):
            self.properties.write_text(value)
            with patch.object(check, 'fetch_builds') as fetch, redirect_stderr(io.StringIO()):
                self.assertEqual(check.main(['--properties', str(self.properties)]), 1)
            fetch.assert_not_called()

    def test_rejects_malformed_or_ambiguous_metadata(self):
        for records in ({'builds': []}, [], [None], [{'id': True, 'channel': 'BETA'}],
                        [build_record(95, 'UNKNOWN')], [build_record(), build_record()],
                        [build_record(), {'id': 95, 'channel': 'BETA'}]):
            with self.subTest(records=records):
                self.assertEqual(self.invoke(records)[0], 1)

    def test_no_fallback_to_old_build_for_invalid_newer_download(self):
        for key, value in [('url', 'http://fill-data.papermc.io/file.jar'),
                           ('url', 'https://fill-data.papermc.io.evil.example/file.jar'),
                           ('name', 'paper-26.3-95.jar'), ('checksums', {'sha256': 'bad'})]:
            newer = build_record(95)
            newer['downloads']['server:default'][key] = value
            self.assertEqual(self.invoke([build_record(), newer])[0], 1)

    def test_refuse_downgrade_and_changed_artifacts(self):
        current = {'build': '94', 'sha256': 'a' * 64, 'api': '26.4.1.build.94-beta'}
        newest = json.loads(self.invoke([build_record()])[1])['latest']
        check.guard_update(current, newest)
        check.guard_update(current, newest | {'build': 95})
        for change in ({'sha256': 'b'*64}, {'build': 93}, {'api': '26.4.1.build.94-stable'}):
            with self.assertRaises(check.CheckError):
                check.guard_update(current, newest | change)

    def test_api_must_match_the_server_library_and_maven_metadata(self):
        jar = self.root / 'server.jar'
        api = '26.4.1.build.95-beta'
        path = f'io/papermc/paper/paper-api/{api}/paper-api-{api}.jar'
        digest = hashlib.sha256(b'api').hexdigest()
        with zipfile.ZipFile(jar, 'w') as archive:
            archive.writestr('META-INF/libraries.list', f'{digest}\tio.papermc.paper:paper-api:{api}\t{path}\n')
            archive.writestr('META-INF/libraries/' + path, b'api')
        self.assertEqual(check.server_api_digest(jar, api), digest)
        with self.assertRaises(check.CheckError):
            check.server_api_digest(jar, '26.4.1.build.94-beta')
        with patch.object(check, 'published_digest', return_value='b'*64):
            with self.assertRaises(check.CheckError):
                check.verify_api(jar, api, self.root/'verification-metadata.xml')

    def test_only_exact_paper_dependency_added_and_an_existing_hash_cannot_change(self):
        xml = self.root/'metadata.xml'
        xml.write_text('<verification-metadata><components>\n      </components></verification-metadata>')
        api = '26.4.1.build.95-beta'
        hashes = {'jar': 'b'*64, 'module': 'c'*64, 'pom': 'd'*64}
        check.record_api(xml, api, hashes)
        once = xml.read_bytes()
        check.record_api(xml, api, hashes)
        self.assertEqual(once, xml.read_bytes())
        with self.assertRaises(check.CheckError):
            check.record_api(xml, api, hashes | {'jar': 'e'*64})
        self.assertEqual(once, xml.read_bytes())

    def test_request_is_fresh_and_scoped_to_official_family(self):
        with patch.object(check, 'urlopen') as urlopen:
            urlopen.return_value.__enter__.return_value.read.return_value = json.dumps([build_record()]).encode()
            self.assertEqual(check.fetch_builds(), [build_record()])
        req = urlopen.call_args.args[0]
        self.assertEqual(req.full_url, 'https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds')
        headers = {k.lower(): v for k,v in req.header_items()}
        self.assertIn('no-cache', headers['cache-control'])
        self.assertIn('ShopChest', headers['user-agent'])
        self.assertEqual(urlopen.call_args.kwargs['timeout'], 30)

    def test_network_and_invalid_json_fail_clearly(self):
        for error in (URLError('offline'), TimeoutError('timed out'), IncompleteRead(b'partial')):
            with self.subTest(error=error), patch.object(check, 'urlopen', side_effect=error):
                with self.assertRaisesRegex(check.CheckError, 'Cannot freshly check'):
                    check.fetch_builds()
        with patch.object(check, 'urlopen') as urlopen:
            urlopen.return_value.__enter__.return_value.read.return_value = b'not JSON'
            with self.assertRaises(check.CheckError):
                check.fetch_builds()
        status, stdout, stderr = self.invoke(error=check.CheckError('offline'))
        self.assertEqual(status, 1)
        self.assertEqual(stdout, '')
        self.assertIn('offline', stderr)


if __name__ == '__main__':
    unittest.main()
