# Maintained local test server

The maintained development instance is `servers/Paper-26.3`, cloned from the stopped
`servers/Paper-26.2` instance. Preserve the entire 26.2 directory for rollback.
Never open its worlds or databases with a newer server.

The instance targets Paper 26.3 build 241 STABLE. Its local
`1MB-minecraft.sh` launcher selects only the 26.3 JAR family and dynamically
resolves installed Oracle JDK 27 through the disposable runner's validator.
It accepts `ONE_MB_TEST_JAVA_HOME` and validates the actual major, vendor and
home. Keep this instance stopped during build verification.

The Gradle wrapper dynamically resolves installed Oracle JDK 25 for Gradle and
compilation, and Oracle JDK 27 for automated tests and disposable Paper servers.
Plugin, test, and smoke-fixture classes target Java 25 bytecode. See
[the build guide](../build.md) for discovery, validation, and explicit overrides.

The instance binds to loopback on TCP 28673. Query UDP 28674 and RCON TCP 28675
are reserved but disabled. Its session name is `shopchest-paper-26.3-28673`.
Before starting, check both TCP and UDP availability and other projects' saved
server ports. PaperScript uses this distinct session and server directory,
with both channel selectors set to `STABLE`. Stage and verify exact builds
without starting this instance:

```bash
cd servers/Paper-26.3
python3 paperscript/paperscript.py --server-dir "$PWD" download --version 26.3 --build 241 --channel STABLE
python3 paperscript/paperscript.py --server-dir "$PWD" verify
```

Keep external messaging plugins such as DiscordSRV inactive. The maintained instance
contains Vault, CMI, CMILib, LuckPerms, PlaceholderAPI, CoreProtect, WorldEdit, and
WorldGuard. The disposable stable suite copies only Vault, CMI, CMILib, LuckPerms,
WorldEdit, and WorldGuard JARs and creates fresh configuration and data.
Compatible JARs may be copied from the shared server; preserve the
project-local configuration and data. Copied plugins outside this smoke scope
are retained in `plugins-disabled/copied-paper-26.2/`.

Use a fresh disposable server for compatibility verification. Never copy worlds,
databases, player records, or credentials from the maintained or shared servers.
The current isolated test commands are in the
[build guide](../build.md#disposable-paper-integration-tests). The latest candidate
results are in the [build 802 record](../verification/world-reload-build-802-2026-11-15.md).
Use `--copper-lifecycle` for the
[persistent copper shop regression](../verification/copper-lifecycle-2026-10-20.md),
including all eight copper variants, real chunk recovery and CMI/Vault trades
through a synthetic player boundary.
Add `--autosell-dependencies /path/to/1mb-library/plugins` to verify purchase
blocking with the actual 1MB Library Core and AutoSell JARs and fresh synthetic
profiles. The maintained instances remain stopped.
Staging a Paper JAR changes `staged_*` metadata; `current_*` and the last-launched
marker continue to describe the last actual launch. Do not start the maintained
instance as part of this migration.

Run `./gradlew clean build :plugin:paperSmokeJars --no-build-cache` from the
repository root. This includes unit tests,
platform contracts, release metadata, generated descriptors, and documentation
checks. Freeze the one shaded JAR and its SHA-256 before installing it locally.
Verify readiness, ShopChest enable, build/API/runtime diagnostics, shop audit,
database connections, advertising status, reload, and a clean `stop`. Check
database integrity and preserved shop rows after shutdown. Player trade,
display interaction, and adversarial economy checks remain manual; see the
[beta checklist](../storefront-beta-test.md).

The shared destination is
`/Users/floris/MinecraftServer/test-1mb-3.14-mc-26.3/plugins`. **Do not start,
restart, or launch that shared server.** Before replacing JARs, confirm no
server process, open world lock, or listener belongs to that instance. Take a
shared deployment lock, recheck that it is stopped, and back up only JARs whose
manifest identifies `ShopChest` / `de.epiceric.shopchest.ShopChest`. Install the
exact tested artifact with an atomic rename. Check its destination checksum,
ensure no obsolete ShopChest JAR remains active (including the update directory),
and confirm the shared server is still stopped. Never remove other `1MB-*` JARs.

See the [build 797 compatibility record](../verification/paper-cmi-java-2026-10-20.md)
for earlier compatibility evidence. The [alpha upgrade record](../verification/paper-26.3-2026-09-25.md)
is retained as dated history. The [previous stable migration](../verification/paper-26.3-stable-2026-10-11.md)
is also historical. Record the dynamically selected JDK paths and updates with
each new build and disposable-server run.
