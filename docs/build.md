# Local build and test toolchains

Start every implementation or build task with the
[Paper freshness preflight](#paper-freshness-preflight). Run it explicitly before compiling.

Before every new plugin compile, increment `shopchestBuild` in `gradle.properties`
to the next unused number above the highest known compiled, delivered, or deployed
build. Check the current properties, existing artifacts, and verification records.
This applies to fixes, features, deliberate recompiles, and fresh attempts after
failures; never roll back or reuse a consumed number. Generate the filename,
descriptor, and embedded build metadata through the fresh compile, never by
renaming an existing JAR. Running checks against an already-built artifact does
not consume another number. The version and build number are independent.

Use Python 3.11 or newer for the checksum checks and the Gradle wrapper
from the repository root.

```bash
python3 scripts/verification/check-paper-stable.py
# Continue only after the preflight exits 0.
./gradlew --version
./gradlew clean build :plugin:paperSmokeJars --no-build-cache
python3 -B -m unittest discover -s scripts/verification -p 'test_*.py' -v
```

The clean build command runs the full Gradle automated test
suite and release/documentation checks, and creates the shaded plugin and
disposable Paper fixtures. The fixtures are separate JARs and are never included
in the plugin release artifact. Run the disposable server suite separately as
described below. The Python tests check discovery, installed-home overrides,
new patch versions, and rejection of invalid runtimes before a server starts.
They also exercise the real Gradle wrapper with installed Oracle JDKs and cached
Gradle dependencies offline, including `./gradlew --offline -- help`, an invalid
shell `JAVA_HOME`, and rejection of conflicting selectors or missing JDK homes.
Paper preflight tests cover new builds, other channels, the 26.4.1 family
boundary, checksum mismatches, malformed metadata, and network failures.

| Work | Required installed JDK | Class-file target |
| --- | --- | --- |
| Gradle, included build logic, Java compilation | Oracle JDK 25 | Java sources use `--release 25` |
| Plugin, test, and Paper fixture compilation | Oracle JDK 25 | Java 25, class-file major 69 |
| Unit/integration `Test` tasks and forked test workers | Oracle JDK 27 | Execute the Java 25 test classes |
| Disposable Paper integration servers | Oracle JDK 27 | Execute the tested plugin and fixtures |

## Paper freshness preflight

`gradle.properties` selects only the 26.4.1 family. The historical command
`python3 scripts/verification/check-paper-stable.py` reports the newest
published build number from [PaperMC Fill](https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds).
It selects the highest official build number within that family. It never
substitutes another Minecraft version. A failed lookup or verification stops the build.

Before each online build the wrapper runs the same check with `--resolve`.
It checks the server SHA-256 against Fill, compares the embedded API JAR and
library manifest with PaperMC Maven, and records the exact API JAR, module
and POM digests in `gradle/verification-metadata.xml`. Review that narrow diff.
Existing checksums cannot be replaced. Review new transitive inputs separately.
The ignored `.gradle/shopchest-paper/` cache holds the matching server and
selection. Keep the selection with the artifact if archiving it. The plugin
embeds its build inputs so later Paper updates cannot silently change a test.
Use `--offline` for tooling and checks of existing files after resolution.
New plugin compilations require a fresh successful check.

Check changed builds against the [PaperMC index](https://docs.papermc.io/llms.txt),
[roadmap](https://docs.papermc.io/paper/dev/roadmap/), configuration defaults
and [26.4.1 Javadocs](https://jd.papermc.io/paper/26.4.1/). Keep the
[maintained server](agents/test-server.md) stopped. Updating the build inputs
does not install the candidate anywhere.

## Dependency verification

The Gradle 9.4.1 wrapper distribution, wrapper JAR, AreaShop and IslandWorld files have
SHA-256 pins. Gradle checks dependency artifacts and module metadata against
`gradle/verification-metadata.xml`. Both builds reject lenient or disabled verification.
A snapshot repository can change bytes at a fixed coordinate. Investigate any mismatch,
compare the new artifact with upstream and trusted local evidence, and review a narrowly
scoped checksum update before building. Run `./gradlew --offline :plugin:verifyDependencyInputs`
to verify cached inputs before allocating a compile attempt. The additional check
validates changing API JARs directly against their single reviewed SHA-256. Never turn verification off to resolve drift.
The generated metadata task reads the actual shaded archive, checks the single plugin
descriptor and build record, and verifies all ShopChest classes use Java 25 bytecode.

## Documentation-only checks

For unrelated documentation-only work, the network preflight is not required.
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
`./gradlew --no-build-cache -- clean build :plugin:paperSmokeJars`.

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

For the deployed 1.16.2 release, see the
[build 865 restart and trade checks](verification/shopchest-1162-865-live-2026-12-31.md).
See the [creation safety verification](verification/shop-creation-865-2026-12-30.md),
[owner stock verification](verification/stock-reminders-864-2026-12-30.md),
[1.16.2 build 863 verification](verification/shopchest-1162-863-2026-12-30.md),
[1.16.1 build 861 verification](verification/shopchest-1161-861-2026-12-30.md),
[1.16.1 verification record](verification/shopchest-1161-2026-12-29.md),
[1.16.0 marketplace verification](verification/shopchest-1160-2026-12-29.md),
[1.15.6 verification record](verification/shopchest-1156-2026-12-28.md)
and [26.4.1 migration record](verification/paper-2641-2026-12-27.md) for the
candidate history, test matrix and checksums. The [build 814 verification](verification/oracle-jdk-refresh-build-814-2026-11-17.md)
records the earlier Oracle refresh.
The [2026-10-25 verification record](verification/oracle-toolchains-2026-10-25.md)
retains the earlier toolchain migration and override probes.

## Disposable Paper integration tests

Use the frozen JAR and a directory of approved dependency JARs. The runner
checks the local Mojang server archive against Paperclip. Supply a local
LuckPerms dependency cache. On macOS `--local-only` restricts the disposable
process to loopback. Expected denials for external service checks are tracked
separately. Unexpected exceptions fail a healthy run.

```bash
python3 -B scripts/verification/run-paper-stable-smoke.py \
  --dependencies "$PLUGINS" --mojang-jar "$VANILLA" --local-only \
  --luckperms-libs "$LUCKPERMS_LIBS" --placeholderapi --copper-lifecycle \
  --autosell-dependencies "$LIBRARY" --bolt "$BOLT_JAR"
```

The Bolt run checks buy and sell quotes on a private single chest, a barrel
and each side of a double chest. It uses real registered Bolt and ShopChest
listeners with synthetic customers. Physical access must remain denied. It
also verifies settlement, lock replacement and restart on copper stock.
Use the [connected-client checklist](storefront-beta-test.md#private-stock-and-upgrade-playtest)
to check client behavior and interactions with the full plugin stack.

By default, the runner uses the server in `.gradle/shopchest-paper/`.
An explicit `--paper-jar` path must match the candidate's server digest.
Repeat in separate fresh fixtures with the following options as needed.

- Keep `--copper-lifecycle` and omit `--bolt` and its path, `--placeholderapi` and
  `--autosell-dependencies` together with its path to run the same copper and
  customer trades without those optional plugins.
- For an upgrade, omit `--bolt` and its path, `--placeholderapi` and `--autosell-dependencies` and
  replace `--copper-lifecycle` with one of these baseline options. Run each
  applicable baseline separately against the candidate's exact Paper runtime.
  - `--upgrade-from-863 "$PRIVATE_863_BUILD"` for the first 1.16.2 release
  - `--upgrade-from-861 "$PRIVATE_861_BUILD"` for the 1.16.1 Bolt checkpoint
  - `--upgrade-from-856 "$PRIVATE_856_BUILD"` for the earlier 1.16.1 playtest
  - `--upgrade-from-857 "$PRIVATE_857_BUILD"` for the earlier 1.15.5 marketplace build
  - `--upgrade-from-858 "$PRIVATE_858_BUILD"` for the first Bolt fix
  - `--upgrade-from-859 "$PRIVATE_859_BUILD"` for the hardened Bolt fix
  - `--upgrade-from-840 "$PRIVATE_840_BUILD"` for 1.16.0
  - `--upgrade-from-831 "$PRIVATE_831_BUILD"` for 1.15.6
  - `--upgrade-from-828 "$PRIVATE_828_BUILD"` for 1.15.5
  - `--upgrade-from-820 "$PRIVATE_820_BUILD"` for 1.15.4

  Point it to the private archived `plugin/build` folder containing the exact
  archived plugin in `libs/` and the matching `PaperStableSmoke.jar` and
  `AdvertisingFairnessSmoke.jar` in `paper-smoke/`. The runner verifies all
  three digests. The baseline creates two fresh shops and profiles, a Storefront
  Display and advertising records. With that disposable server stopped, the
  runner seeds one featured listing per owner. It then verifies the new
  artifact twice and restores the old database and JAR from the disposable
  backup. The runner compares display and listing rows, advertising balances,
  opt-in choices, requests, passes, credit history and operator settings.
  All baselines from 828 onward include the journal. Check the journal tables
  across upgrade and rollback. The candidate must report schema 3 and
  `age:unknown` for shops from schema 2, even after a second start. The
  restored baseline must report its original schema. The two 1.16.1
  baselines already use schema 3. Preserve their exact existing timestamps
  through the upgrade and rollback. Use only disposable data.
- For supplemental integration checks, omit `--bolt` and replace `--copper-lifecycle` with
  `--protection-hooks "$PRIVATE_HOOKS"`. The private cache contains `plugins/` with matching PlotSquared, Multiverse-Core and BentoBox plugins, a
  `libraries/` tree of BentoBox dependencies, and a `sha256.json` object mapping
  relative input paths to SHA-256 values. In a fresh fixture the runner
  creates a WorldGuard region containing only the first shop. It removes
  that synthetic region, checks a cached result and both public profile
  views, then restarts with hooks off and checks stored rows and the previous
  export pair. With the region restored, it checks that both `MARKETPLACE`
  and `GLOBAL` discovery export only the owner inside the region.

For private stock checks, add `--bolt /path/to/Bolt-1.2.37.jar` alongside
`--copper-lifecycle --local-only`. The runner checks the exact digest, invokes
the installed handlers in Paper order, and tests both directions, a replaced
lock, repeated clicks and trade recovery. Run the core suite without Bolt too.
Gradle verifies the matching Modrinth artifact for compilation and tests.
The release JAR does not include Bolt.

The runner requires the exact recorded server digest and compares the boot log's
server and API versions with the digest. Each healthy phase checks SQLite
integrity after clean shutdown. The main suites check all 28 added item materials,
receipt and history counts and holds across restart. The upgrade and protection
suites compare shop rows, profiles and operator settings. The copper tests include a refused
inventory write with an actual Vault refund, a cancelled trade, stale sessions,
an advertising lock, a duplicate click and confirmed partial-stack trades using
the offhand. Unit tests cover provider rejection and ambiguous results.

For a MySQL installation, also exercise a backup and restore with a separate
disposable database. The [build 856 procedure](verification/shopchest-1161-2026-12-29.md#mysql-verification)
describes the SQL checks. The standard runner verifies SQLite only.

The runner resolves and validates installed Oracle JDK 27 independently. It
accepts `ONE_MB_TEST_JAVA_HOME`, or an explicit `--java-home` installed-home
override. No patch version is required. It verifies the pinned Paper checksum,
copies only JARs from the source instance, and creates fresh loopback-only
worlds and plugin data under a new ignored `servers/paper-26.4.1-<build>-*`
directory. Its logs and `verification.json` record the runtime and results.
This suite covers initial startup with legacy CMI chat, persisted-state restarts
with modern and then legacy chat, dependency reloads, database failure, missing
economy, and clean shutdown. CMI chat-mode changes use full server restarts.

The suite also runs `ShopMenuSmoke` against real Paper inventories and the
registered menu listener. Its player and inventory-view boundary is synthetic.
It checks the blue border and footer, hidden staff entry, click/drag/creative
cancellation, deferred navigation, rapid clicks, permission revocation, close,
quit and reload invalidation. It revokes staff access with a stock container
already open and checks every tested click and drag is refused. It also checks
the Creative selector guard and rejoin recovery after a game mode veto. Connected Java and Bedrock clients still need the
visual and input checks in the [beta checklist](storefront-beta-test.md).

`ShopMenuChatPrivacySmoke` invokes the real registered menu-input and CMI
formatting handlers in their registered order, using a synthetic player and
submission callback. It verifies private replies and one main-thread submission
in both chat modes, including switching back. It excludes CMI identity-loading
hooks and does not replace a connected-client privacy check. Only the disposable
CMI `Chat.UsePaperType` setting changes between phases; ShopChest needs no toggle.

With `--copper-lifecycle`, it also creates a separate disposable world containing
an admin minecart shop in an oxidized copper chest. It verifies cancelled unload,
two successful unload/reload cycles, delayed database callbacks, both display
modes, unchanged shop records and inventory, and exactly one text/item display
pair after recovery. This runs in each healthy startup/restart phase;
the synthetic shop is removed before the broader suite checks its fixture rows.
The viewer is synthetic; world loading, storage, blocks, and display entities are
real Paper objects. No live worlds or shop records are used.

To include the actual 1MB Library AutoSell integration, add
`--autosell-dependencies /path/to/1mb-library/plugins` to that command. The runner
copies only the Core and AutoSell JARs from this additional source. It seeds a
fresh synthetic AutoSell profile and verifies blocked purchases across all 28
supported containers, normal/admin shops, bundle/stack purchases, rapid retries,
and full inventories. It also checks selling while AutoSell is on and a successful
purchase after the real `/autosell toggle` command and its save complete.
The admin stack round trip verifies the customer balance, vendor balance and
unchanged physical stock. The same fixture vetoes a paid creation, then repeats
create and remove clicks to verify one charge, one conditional deletion and one
refund. It checks acknowledgments against CMI balances and journal outcomes.
These tests use real CMI/Vault, AutoSell, ShopChest and inventories with a
synthetic player connection.
No maintained configuration, player records, worlds, or databases are reused.

Keep the maintained `servers/Paper-26.4.1` instance stopped. Its plugin installation
destination is `servers/Paper-26.4.1/plugins`; local verification does not access or
change the live server.
The local maintained launcher also uses the disposable runner's Oracle JDK 27
validator, including `ONE_MB_TEST_JAVA_HOME`. Its Java selection can be checked
without launching the server; starting it remains a separate operation.
This build workflow neither deploys artifacts nor changes global Java settings.
See [the server guide](agents/test-server.md) and
[release readiness](release-readiness.md) for the separate rollout process.
