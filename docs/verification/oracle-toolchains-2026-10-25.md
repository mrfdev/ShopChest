# Installed Oracle toolchain verification, 2026-10-25

This local verification retains Paper 26.3 build 207 STABLE, API
`26.3.build.207-stable`, plugin version `1.15.4-SNAPSHOT`, and build 797.
No release metadata was advanced, no deployment was performed, and no changes
were pushed. The maintained and shared servers were not started.

## Selected installations

The wrapper dynamically resolved both installed homes through
`/usr/libexec/java_home -F -v 25` and `-v 27`, then checked executable Java
properties and `javac`. These exact paths are evidence from this run, not
configuration requirements.

| Role | Actual Oracle version | Actual home |
| --- | --- | --- |
| Gradle launcher/daemon; plugin, test and fixture compiler | `25.0.5.0.3+1-LTS-2` | `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home` |
| Test worker, nested Java process, disposable Paper servers | `27.0.1.0.3+1-2` | `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home` |

Both installations report vendor `Oracle Corporation`. The existing Gradle
9.4.1 wrapper completed the build and tests; no build-tool upgrade was needed.
The compiler tasks reported the selected JDK 25 home, and the forked
`Gradle Test Executor` command used the selected JDK 27 `bin/java`.

## Clean build and automated tests

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
python3 -B -m unittest discover -s scripts/verification -p test_oracle_runtime.py -v
```

- Clean build, release metadata and documentation checks passed.
- All 318 Java tests passed, with zero failures, errors or skips.
- `JavaToolchainContractTest` verified the worker's actual major, Oracle vendor
  and installation home, the inherited `JAVA_HOME`, and a nested Java process
  launched through `PATH`.
- All nine Python runtime-selection regression tests passed.
- All 509 plugin, 99 test, and 11 Paper fixture class files have minor version
  0 and major version 69 (Java 25). Java compilation uses `--release 25`.
- The successful clean build reused the configuration cache; compiler and test
  launcher selection remained correct.

The shaded artifact is
`plugin/build/libs/1MB-ShopChest-v1.15.4-SNAPSHOT-797-j25-26.3.jar`, with SHA-256
`c30802cc06132f2a33b49dff80f0bf58bcebb7b81c04055342b6ea6235d5bc85`.
Detailed local build output is retained in
`.scratch/oracle-toolchains/clean-build.log`; HTML and XML test reports are under
`plugin/build/reports/tests/test/` and `plugin/build/test-results/test/`.

## Selection and override checks

No existing user Gradle properties, init scripts, or daemon JVM criteria were
found in the inspected standard locations. The repository's Foojay resolver,
legacy test-version selector, and exact JDK patch gates were removed.

Negative probes rejected missing installations, a wrong build major, a
non-Oracle vendor fixture, the old test-version property, competing Java-home
and download flags (including split command-line arguments), Gradle option
overrides, and JVM-wide property injection.

A temporary Gradle user home deliberately specified JDK 27 for Gradle,
automatic discovery/downloads, and a nonexistent installation path. With the
shell also selecting JDK 27, the wrapper still ran Gradle on Oracle JDK 25 and
passed release verification offline using the intended compiler/test launchers.
A conflicting `systemProp.org.gradle.java.installations.auto-download=true`
failed in settings before toolchain resolution with a clear error. The
temporary daemon was stopped and its injected properties removed afterward.
Logs are in `.scratch/oracle-toolchains/stale-settings.log` and
`.scratch/oracle-toolchains/conflicting-system-property.log`.

## Disposable Paper integration suite

```bash
python3 scripts/verification/run-paper-stable-smoke.py \
  --paper-jar servers/Paper-26.3/Paper-26.3-207.jar \
  --dependencies servers/Paper-26.3/plugins \
  --copper-lifecycle
```

The complete suite passed on the dynamically selected Oracle JDK 27. All four
server processes exited with status 0 after clean shutdown:

1. Fresh startup: metadata, persistence, displays, transfers, copper lifecycle,
   CMI/Vault trades and audit checks passed.
2. Restart: persisted shops and CMI visuals, chunk recovery, dependency reloads,
   copper transitions and trades passed; SQLite integrity and shop rows were
   preserved.
3. Unavailable database: the expected fail-closed disable and shutdown passed.
4. Missing economy: the expected fail-closed disable and shutdown passed.

The runner used only dependency JARs from the maintained instance, with fresh
worlds and plugin data. The receipt records the selected JVM, artifact checksum,
dependency checksums and each run in
`servers/paper-26.3-stable-7agkbx84/verification.json`. Logs are retained in that
ignored disposable directory and `.scratch/oracle-toolchains/paper-smoke.log`.
The final artifact checksum still matches the clean-build artifact above.

## Wrapper `--` regression follow-up

Review of commit `6cc243c` found that the wrapper appended enforced Gradle
properties after user arguments. With `./gradlew --offline -- help`, Gradle
treated those properties as task names and failed its toolchain settings check.
The fix prepends the enforced options, preserving the user's argument order
and the existing rejection of competing selectors.

The real-wrapper regression test reproduced that exact failure before the fix.
Afterward, all 12 wrapper/resolver tests passed, including ordinary and `--`
invocations with an invalid shell `JAVA_HOME`, conflicting selectors before
and after `--`, and missing explicit JDK homes.

```bash
python3 -B -m unittest discover -s scripts/verification -p 'test_*.py' -v
./gradlew --offline --no-build-cache --info -- clean build :plugin:paperSmokeJars
```

The clean build through `--` passed all 318 Java tests with no failures or skips.
Gradle and all three compilation tasks used the Oracle JDK 25 home recorded
above; the test executor and nested Java process used the recorded Oracle JDK
27 home. All 619 project classes still have minor 0 / major 69, and the shaded
artifact retains the SHA-256 recorded above. Gradle 9.4.1 required no upgrade.
Build and JVM evidence is retained in `.scratch/oracle-wrapper-fix/clean-build.log`
and `.scratch/oracle-wrapper-fix/gradle-version.log`.

The complete disposable Paper suite was rerun with `--copper-lifecycle` on
Oracle JDK 27. Fresh startup, restart, unavailable database, and missing economy
checks all passed; all four JVMs exited with status 0 after clean shutdown.
The receipt is `servers/paper-26.3-stable-uu8hpp1n/verification.json`, with the
console summary in `.scratch/oracle-wrapper-fix/paper-smoke.log`. Maintained and
shared servers remained stopped; nothing was deployed or pushed.

## Remaining boundaries

The ignored local maintained-server launcher was backed up to
`.scratch/oracle-toolchains/1MB-minecraft.sh.before` and changed to use the same
Oracle JDK 27 validator. Bash syntax and its isolated Java-selection block
passed, selecting the JDK 27 home recorded above. The full maintained launcher
was not executed and that server stayed stopped. Historical dated verification
records retain their original paths and results. No global Java settings were changed.

Existing Gradle deprecation, Mockito/final-field and SQLite native-access
warnings remain visible. They did not fail the automated tests; no warning
suppression or access-relaxation flags were added. Real client gameplay and the
manual beta checklist are outside this toolchain verification.

Use [the current build guide](../build.md) for repeatable commands.
