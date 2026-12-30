"""Exercise the real wrapper with installed JDKs and cached, offline Gradle dependencies."""
import os
from pathlib import Path
import subprocess
import unittest


ROOT = Path(__file__).resolve().parents[2]


class GradleWrapperTest(unittest.TestCase):
    def run_wrapper(self, *arguments, environment=None):
        env = os.environ.copy()
        env.update(environment or {})
        return subprocess.run(
            [str(ROOT / 'gradlew'), *arguments], cwd=ROOT, env=env,
            capture_output=True, text=True, timeout=120)

    def test_help_preserves_toolchain_settings_with_end_of_options(self):
        # Settings validate Gradle's Oracle 25 JVM and every enforced toolchain
        # property. Dropping the wrapper's flags after '--' fails this real build.
        for arguments in [('--offline', 'help'), ('--offline', '--', 'help')]:
            with self.subTest(arguments=arguments):
                result = self.run_wrapper(
                    *arguments, environment={'JAVA_HOME': '/unused-shell-java-home'})
                output = result.stdout + result.stderr
                self.assertEqual(result.returncode, 0, output)
                self.assertIn('BUILD SUCCESSFUL', output)
                self.assertIn('ShopChest Oracle JDK 25:', output)
                self.assertIn('ShopChest Oracle JDK 27:', output)

    def test_offline_cannot_use_an_old_or_injected_paper_selection_for_compilation(self):
        # The compiler input is evaluated before any Java source can be compiled.
        result = self.run_wrapper('--offline', ':plugin:compileJava', '--no-build-cache',
                                  environment={'SHOPCHEST_VERIFIED_PAPER': 'version=26.4.1\nbuild=1'})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('Run ./gradlew online to select and verify the latest Paper 26.4.1',
                      result.stdout + result.stderr)

    def test_weak_dependency_verification_is_rejected(self):
        for flags in [('--dependency-verification', 'off'), ('--dependency-verification=lenient',),
                      ('-F', 'lenient'), ('-Foff',)]:
            with self.subTest(flags=flags):
                result = self.run_wrapper('--offline', *flags, 'help')
                self.assertNotEqual(result.returncode, 0)
                self.assertIn('requires strict Gradle dependency verification', result.stdout + result.stderr)

    def test_release_identity_overrides_are_rejected(self):
        for flag in ('-PshopchestBuild=001', '-PshopchestVersion=x', '-PshopchestPaperBuild=0'):
            result = self.run_wrapper('--offline', flag, 'help')
            self.assertNotEqual(result.returncode, 0)
            self.assertIn('Do not override release metadata', result.stderr)

    def test_competing_selectors_remain_rejected(self):
        for selector in [
                ('-Porg.gradle.java.installations.auto-download=true',),
                ('-Dorg.gradle.java.home=/unvalidated-jdk',),
                ('--project-prop', 'shopchestTestJavaVersion=25')]:
            for arguments in [('--offline', *selector, 'help'),
                              ('--offline', '--', 'help', *selector)]:
                with self.subTest(arguments=arguments):
                    result = self.run_wrapper(*arguments)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn('Do not override Java selection', result.stderr)

    def test_missing_installed_home_is_rejected_with_end_of_options(self):
        for variable in ('ONE_MB_BUILD_JAVA_HOME', 'ONE_MB_TEST_JAVA_HOME'):
            with self.subTest(variable=variable):
                result = self.run_wrapper(
                    '--offline', '--', 'help',
                    environment={variable: '/missing-shopchest-oracle-jdk'})
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(f'{variable} must point to a full installed Oracle JDK', result.stderr)


if __name__ == '__main__':
    unittest.main()
