# Maintained local test server

The maintained development instance is `servers/Paper-26.3`, cloned from the stopped
`servers/Paper-26.2` instance. Preserve the entire 26.2 directory for rollback.
Never open its worlds or databases with a newer server.

The current verification target is Paper 26.3 build 263 STABLE. The local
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
with both channel selectors set to `STABLE`. Stage and verify the exact Paper build in a dedicated local distribution
directory for compatibility testing:

```bash
mkdir -p .scratch/paper-distribution
python3 servers/Paper-26.3/paperscript/paperscript.py --server-dir "$PWD/.scratch/paper-distribution" --no-metadata-cache download --version 26.3 --build 263 --channel STABLE
python3 servers/Paper-26.3/paperscript/paperscript.py --server-dir "$PWD/.scratch/paper-distribution" --no-metadata-cache verify
```

Keep external messaging plugins such as DiscordSRV inactive. The maintained instance
contains Vault, CMI, CMILib, LuckPerms, PlaceholderAPI, CoreProtect, WorldEdit, and
WorldGuard. The disposable suite uses Vault, CMI, CMILib, LuckPerms, WorldEdit,
and WorldGuard JARs from a read-only dependency directory. Add `--placeholderapi`
to include PlaceholderAPI from that directory. Use verified release artifacts
and let the runner create fresh configuration and data.

Use a fresh disposable server for compatibility verification. Use only the
runner-generated worlds, databases, configuration, and synthetic profiles.
The current isolated test commands are in the
[build guide](../build.md#disposable-paper-integration-tests). The
[build 817 record](../verification/paper-263-build-817-2026-11-26.md) documents
the current verification matrix. The [build 802 record](../verification/world-reload-build-802-2026-11-15.md) documents
the earlier world reload checks.
Use `--copper-lifecycle` for the
[persistent copper shop regression](../verification/copper-lifecycle-2026-10-20.md),
including all eight copper variants, real chunk recovery and CMI/Vault trades
through a synthetic player boundary.
Add `--autosell-dependencies /path/to/1mb-library/plugins` to verify purchase
blocking with the actual 1MB Library Core and AutoSell JARs and fresh synthetic
profiles.
Staging a Paper JAR changes `staged_*` metadata; `current_*` and the last-launched
marker continue to describe the last actual launch.

Run `./gradlew clean build :plugin:paperSmokeJars --no-build-cache` from the
repository root. This includes unit tests,
platform contracts, release metadata, generated descriptors, and documentation
checks. Freeze the one shaded JAR and its SHA-256 before installing it locally.
Verify readiness, ShopChest enable, build/API/runtime diagnostics, shop audit,
database connections, advertising status, reload, and a clean `stop`. Check
database integrity and preserved shop rows after shutdown. Use the separate
[beta checklist](../storefront-beta-test.md) for connected-client trade, display,
and adversarial economy checks.

When staging an exact tested ShopChest JAR locally, use `servers/Paper-26.3/plugins`
in the maintained project checkout. Keep the instance stopped. Before replacing
JARs, confirm that no server process, open world lock, or listener belongs to it.
Take a deployment lock, recheck that it is stopped, and move only JARs identified
as ShopChest by the plugin manifest to a recoverable backup. Install the exact
tested artifact with an atomic rename. Check the destination checksum and ensure
that it is the only active ShopChest JAR, including the update directory. Confirm
that the maintained instance is still stopped after staging.

See the [build 797 compatibility record](../verification/paper-cmi-java-2026-10-20.md)
for earlier compatibility evidence. The [alpha upgrade record](../verification/paper-26.3-2026-09-25.md)
is retained as dated history. The [previous stable migration](../verification/paper-26.3-stable-2026-10-11.md)
is also historical. Record the dynamically selected JDK paths and updates with
each new build and disposable-server run.
