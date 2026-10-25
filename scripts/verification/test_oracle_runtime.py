"""Regression checks for the disposable Paper runner's installed-JDK boundary."""
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch


spec = importlib.util.spec_from_file_location(
    'paper_smoke', Path(__file__).with_name('run-paper-stable-smoke.py'))
smoke = importlib.util.module_from_spec(spec)
spec.loader.exec_module(smoke)


class OracleRuntimeTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.home = Path(self.directory.name).resolve()
        (self.home / 'bin').mkdir()
        for executable in ('java', 'javac'):
            binary = self.home / 'bin' / executable
            binary.touch()
            binary.chmod(0o755)
        self.environment = patch.dict(os.environ, {}, clear=True)
        self.environment.start()
        self.addCleanup(self.environment.stop)

    def probe(self, major='27', vendor='Oracle Corporation', home=None):
        return subprocess.CompletedProcess([], 0, stdout='', stderr=(
            f'    java.home = {home or self.home}\n'
            f'    java.specification.version = {major}\n'
            '    java.runtime.version = 27.0.99.0.7+12\n'
            f'    java.vendor = {vendor}\n'))

    def test_macos_discovers_required_major_and_accepts_new_patch(self):
        discovery = subprocess.CompletedProcess([], 0, stdout=str(self.home) + '\n', stderr='')
        with patch.object(smoke.sys, 'platform', 'darwin'), \
                patch.object(smoke.subprocess, 'run', side_effect=[discovery, self.probe()]) as run:
            home, properties, _ = smoke.resolve_runtime()
        self.assertEqual(home, self.home)
        self.assertEqual(properties['java.runtime.version'], '27.0.99.0.7+12')
        self.assertEqual(run.call_args_list[0].args[0], ['/usr/libexec/java_home', '-F', '-v', '27'])
        self.assertEqual(run.call_args_list[1].args[0][0], str(self.home / 'bin/java'))

    def test_explicit_home_takes_precedence_over_environment(self):
        with patch.dict(os.environ, {'ONE_MB_TEST_JAVA_HOME': '/missing'}), \
                patch.object(smoke.subprocess, 'run', return_value=self.probe()) as run:
            self.assertEqual(smoke.resolve_runtime(self.home)[0], self.home)
        self.assertEqual(run.call_count, 1)

    def test_environment_override_works_off_macos(self):
        with patch.object(smoke.sys, 'platform', 'linux'), \
                patch.dict(os.environ, {'ONE_MB_TEST_JAVA_HOME': str(self.home)}), \
                patch.object(smoke.subprocess, 'run', return_value=self.probe()):
            self.assertEqual(smoke.resolve_runtime()[0], self.home)

    def test_rejects_wrong_vendor_or_major(self):
        for major, vendor in [('25', 'Oracle Corporation'), ('27', 'Eclipse Adoptium')]:
            with self.subTest(major=major, vendor=vendor), \
                    patch.object(smoke.subprocess, 'run', return_value=self.probe(major, vendor)):
                with self.assertRaisesRegex(RuntimeError, 'Expected Oracle JDK 27'):
                    smoke.resolve_runtime(self.home)

    def test_missing_compiler_is_not_an_installed_jdk(self):
        (self.home / 'bin/javac').unlink()
        with patch.object(smoke.subprocess, 'run') as run:
            with self.assertRaisesRegex(RuntimeError, 'requires an executable'):
                smoke.resolve_runtime(self.home)
        run.assert_not_called()

    def test_rejects_mismatched_running_home(self):
        with patch.object(smoke.subprocess, 'run', return_value=self.probe(home='/different')):
            with self.assertRaisesRegex(RuntimeError, 'does not match'):
                smoke.resolve_runtime(self.home)

    def test_failed_discovery_has_actionable_error(self):
        with patch.object(smoke.sys, 'platform', 'darwin'), \
                patch.object(smoke.subprocess, 'run', side_effect=subprocess.CalledProcessError(1, [])):
            with self.assertRaisesRegex(RuntimeError, 'ONE_MB_TEST_JAVA_HOME'):
                smoke.resolve_runtime()

    def test_off_macos_requires_explicit_installation(self):
        with patch.object(smoke.sys, 'platform', 'linux'), patch.object(smoke.subprocess, 'run') as run:
            with self.assertRaisesRegex(RuntimeError, 'ONE_MB_TEST_JAVA_HOME'):
                smoke.resolve_runtime()
        run.assert_not_called()

    def test_rejects_jvm_environment_overrides_before_starting_java(self):
        for name in ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS'):
            with self.subTest(name=name), patch.dict(os.environ, {name: '-Djava.vendor=Oracle Corporation'}), \
                    patch.object(smoke.subprocess, 'run') as run:
                with self.assertRaisesRegex(RuntimeError, 'Unset JAVA_TOOL_OPTIONS'):
                    smoke.resolve_runtime(self.home)
                run.assert_not_called()


if __name__ == '__main__':
    unittest.main()
