# ShopChest local test servers

Use the latest Paper 26.4.1 build resolved by the [build workflow](../build.md#paper-freshness-preflight).
Keep the maintained `servers/Paper-26.4.1` instance stopped. Its playtest
JAR and staged server build are independent of disposable verification.
Preserve the 26.2 and 26.3 archives for rollback. Never copy a maintained
world, database or credentials into a fixture. The playtest launcher selects
Oracle JDK 27 dynamically. Its loopback port is 28683.

Verify the candidate in [fresh local fixtures](../build.md#disposable-paper-integration-tests).
The licensed inputs
are local JARs only. Include Vault, CMI, CMILib, LuckPerms, WorldEdit, WorldGuard,
PlaceholderAPI, Core, AutoSell and Bolt 1.2.37. Repeat the copper checks
without optional plugins. Record exact hashes, server build, API, JVM
and outcomes in a dated verification record.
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
checks. Freeze the one shaded JAR and its SHA-256 for disposable testing.
Verify readiness, ShopChest enable, build/API/runtime diagnostics, shop audit,
database connections, advertising status, reload, and a clean `stop`. Check
database integrity and preserved shop rows after shutdown. For connected-client trade and display checks, see the
[beta checklist](../storefront-beta-test.md).

The project-local plugin installation destination is
`/Users/floris/Projects/Codex/ShopChest/servers/Paper-26.4.1/plugins`. **Do not start,
restart, or launch this maintained test server.** Before replacing JARs, confirm no
server process, open world lock, or listener belongs to that instance. Take a
deployment lock, recheck that it is stopped, and back up only JARs whose
manifest identifies `ShopChest` / `de.epiceric.shopchest.ShopChest`. Install the
exact tested artifact with an atomic rename. Check its destination checksum,
ensure no obsolete ShopChest JAR remains active (including the update directory),
and confirm the maintained test server is still stopped. Never remove other `1MB-*` JARs.
Do not use a server elsewhere under `~/MinecraftServer` as this project's default
destination. The live server is outside this local installation workflow.
The live Paper build should eventually match the tested target, but that
expectation does not authorize querying, changing, starting, or deploying to it.

See the [build 797 compatibility record](../verification/paper-cmi-java-2026-10-20.md)
for earlier compatibility evidence. The [alpha upgrade record](../verification/paper-26.3-2026-09-25.md)
is retained as dated history. The [previous stable migration](../verification/paper-26.3-stable-2026-10-11.md)
is also historical. Record the dynamically selected JDK paths and updates with
each new build and disposable-server run.
