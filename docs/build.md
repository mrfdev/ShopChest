# Local build and test toolchains

Before every new plugin compile, increment `shopchestBuild` in `gradle.properties`
to the next unused number above the highest known compiled, delivered, or deployed
build. Check the current properties, existing artifacts, and verification records.
This applies to fixes, features, deliberate recompiles, and fresh attempts after
failures; never roll back or reuse a consumed number. Generate the filename,
descriptor, and embedded build metadata through the fresh compile, never by
renaming an existing JAR. Running checks against an already-built artifact does
not consume another number. The version and build number are independent.

Use the Gradle wrapper from the repository root:

```bash
./gradlew --version
./gradlew clean build :plugin:paperSmokeJars --no-build-cache
python3 -B -m unittest discover -s scripts/verification -p 'test_*.py' -v
```

The second command performs a clean build, runs the full Gradle automated test
suite and release/documentation checks, and creates the shaded plugin and
disposable Paper fixtures. The fixtures are separate JARs and are never included
in the plugin release artifact. Run the disposable server suite separately as
described below. The Python tests check discovery, installed-home overrides,
new patch versions, and rejection of invalid runtimes before a server starts.
They also exercise the real Gradle wrapper with installed Oracle JDKs and cached
Gradle dependencies offline, including `./gradlew --offline -- help`, an invalid
shell `JAVA_HOME`, and rejection of conflicting selectors or missing JDK homes.

| Work | Required installed JDK | Class-file target |
| --- | --- | --- |
| Gradle, included build logic, Java compilation | Oracle JDK 25 | Java sources use `--release 25` |
| Plugin, test, and Paper fixture compilation | Oracle JDK 25 | Java 25, class-file major 69 |
| Unit/integration `Test` tasks and forked test workers | Oracle JDK 27 | Execute the Java 25 test classes |
| Disposable Paper integration servers | Oracle JDK 27 | Execute the tested plugin and fixtures |

## Paper 26.3 freshness preflight

Before a new build, check the [official Paper download metadata](https://fill.papermc.io/v3/projects/paper/versions/26.3/builds)
for the latest STABLE build in the 26.3 family. As of November 26, 2026 the pin is
Paper 26.3 build 263 STABLE, with API `26.3.build.263-stable`. Verify the server
JAR against the SHA-256 in `gradle.properties`. Use the [Paper documentation index](https://docs.papermc.io/llms.txt)
to locate the current guides, roadmap, and configuration references. Review the
[26.3 API Javadocs](https://jd.papermc.io/paper/26.3/) before changing API usage
or upgrading the pin.

If the 26.3 pin changes, update the API coordinate, Paper checksum, and current
documentation together. Stage and verify the Paper JAR with PaperScript while
the [maintained instance](agents/test-server.md) stays stopped. Run the clean
build, Python checks, disposable integration suite, and documentation checks
using the exact new target. A migration to another Minecraft family is a
separate task.

## Documentation-only checks

When only documentation changes, run:

```bash
./gradlew :plugin:verifyDocumentation :plugin:verifyReleaseMetadata --no-build-cache
```

These tasks check documentation contracts, local links, release metadata, and
the selected toolchains without compiling plugin classes or replacing the JAR.
They do not consume a build number. With dependencies already cached, add
`--offline` to run without repository access. Review behavior prose against the
source and dated evidence as well; configuration-key coverage does not compare
every documented default or prove every behavioral claim.

## Installed JDK selection

`gradlew` loads `scripts/java-toolchains.sh` before starting Java. On every
invocation, macOS resolves each installation with:

```bash
/usr/libexec/java_home -F -v 25
/usr/libexec/java_home -F -v 27
```

The script runs the selected Java executable and validates its actual major
version, `Oracle Corporation` vendor, and reported installation home. It also
requires a matching `javac`. Gradle runs on the validated Oracle JDK 25, while
explicit Oracle toolchains select JDK 25 compilers and JDK 27 test launchers.
The shell's existing `JAVA_HOME` and default `java` do not select these JDKs.

No JDK is downloaded. Discovery fails clearly if the major is missing or the
selected installation belongs to another vendor. Install the required Oracle
JDK, or select an already installed home explicitly with
`ONE_MB_BUILD_JAVA_HOME` and `ONE_MB_TEST_JAVA_HOME`. These overrides receive the
same validation and can also be used on a machine without macOS discovery.
An override must name the JDK home containing `bin/java` and `bin/javac`.

Do not encode patch versions or installation folders in project settings.
After an Oracle patch update, the next wrapper invocation resolves the new
installed homes automatically. Exact paths and versions belong in dated
verification evidence, rather than build requirements.

## Conflicting settings

The wrapper supplies installation discovery/download properties at command-line
priority so stale project or user `gradle.properties` cannot silently replace
them. Both the main and included build validate the selected configuration.
Automatic toolchain detection and download remain disabled, and Foojay is not
configured.

The enforced options precede user arguments so Gradle's `--` end-of-options
separator remains supported. Put your Gradle options before `--`, for example
`./gradlew --offline --no-build-cache -- clean build :plugin:paperSmokeJars`.

Do not pass competing `org.gradle.java.*`, `org.gradle.jvmargs`, or the former
`shopchestTestJavaVersion` selector in command-line arguments, `JAVA_OPTS`, or
`GRADLE_OPTS`. The wrapper rejects them. Use the two installed-home overrides
for JDK selection and ordinary JVM memory options in `JAVA_OPTS` when needed.
Nonempty `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, and `_JAVA_OPTIONS` are rejected
because they affect every Java process and can alter the properties used for
validation. Stale `gradle/gradle-daemon-jvm.properties` files are also rejected;
daemon criteria otherwise override the wrapper's validated JVM selection.

Use `./gradlew` for builds. A separate Gradle installation or an IDE configured
to bypass the wrapper must use the same validated environment and settings;
unvalidated invocations fail with an instruction to use the wrapper.

## Verification evidence

Record the wrapper's Oracle JDK path/version/vendor lines and Gradle's launcher
and daemon JVM information from `./gradlew --version`. For task-level evidence,
add `--info` to the clean build command and retain the selected compiler and
forked `Gradle Test Executor` command lines. Test results are written under
`plugin/build/test-results/test/` and the HTML report is
`plugin/build/reports/tests/test/index.html`.

Inspect plugin, test, and fixture classes with the selected JDK 25 `javap -verbose`
or inspect their class-file headers. Every project Java class must report
major version 69 (Java 25). The test launcher must report Oracle JDK 27 even
though those test classes were compiled with JDK 25. Inspect project classes
separately from bundled third-party dependencies, whose bytecode may be older.

The [build 817 verification](verification/paper-263-build-817-2026-11-26.md)
records the current clean build and runtime matrix.
The [build 802 verification](verification/world-reload-build-802-2026-11-15.md)
records the selected installations, test results, and bytecode for the earlier
world reload fix.
The [2026-10-25 verification record](verification/oracle-toolchains-2026-10-25.md)
retains the earlier toolchain migration and override probes.

## Disposable Paper integration tests

After the clean build, run the complete isolated suite, including the copper
lifecycle cases:

```bash
python3 scripts/verification/run-paper-stable-smoke.py \
  --paper-jar /path/to/paper-26.3-263.jar \
  --dependencies /path/to/verified-plugin-jars \
  --copper-lifecycle
```

The runner resolves and validates installed Oracle JDK 27 independently. It
accepts `ONE_MB_TEST_JAVA_HOME`, or an explicit `--java-home` installed-home
override. It verifies the pinned Paper checksum, selects the freshly compiled
ShopChest JAR by the version and build number in `gradle.properties`, and copies
the selected JARs into a new ignored `servers/paper-26.3-stable-*` directory.
Each disposable server binds to loopback and creates fresh worlds and plugin
data. The logs and `verification.json` record the runtime and results.
This suite covers initial startup, persisted-state restart, dependency reloads,
database failure, missing economy, and clean shutdown. Supply exactly one JAR
for each of Vault, CMI, CMILib, LuckPerms, WorldEdit, and WorldGuard. Add
`--placeholderapi` to include a verified PlaceholderAPI JAR from the same
directory and check coexistence in the disposable stack.

With `--copper-lifecycle`, it also creates a separate disposable world containing
an admin minecart shop in an oxidized copper chest. It verifies cancelled unload,
two successful unload/reload cycles, delayed database callbacks, both display
modes, unchanged shop records and inventory, and exactly one text/item display
pair after recovery. This runs on both initial startup and persisted-state restart;
the synthetic shop is removed before the broader suite checks its fixture rows.
The viewer is synthetic; world loading, storage, blocks, and display entities are
real Paper objects. No live worlds or shop records are used.

To include the actual 1MB Library AutoSell integration, add
`--autosell-dependencies /path/to/1mb-library/plugins` to that command. The runner
copies only the Core and AutoSell JARs from this additional source. It seeds a
fresh synthetic AutoSell profile and verifies blocked purchases across all 28
supported containers, normal/admin shops, bundle/stack purchases, rapid retries,
and full inventories. It also checks selling while AutoSell is on and a successful
purchase after the real `/autosell toggle` command and its save complete. CMI/Vault,
AutoSell, ShopChest, and inventories are real; the player connection is synthetic.
No maintained configuration, player records, worlds, or databases are reused.

Keep the maintained `servers/Paper-26.3` instance stopped. Its launcher shares
the disposable runner's Oracle JDK 27 validator and honors `ONE_MB_TEST_JAVA_HOME`.
See [the local server guide](agents/test-server.md) for local staging and
[release readiness](release-readiness.md) for the separate rollout process.
