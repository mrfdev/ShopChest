# ShopChest local test servers

Keep the maintained `servers/Paper-26.4.1` instance **stopped**. Its target is
Paper 26.4.1 build 91 BETA, the reviewed Library development baseline. The
additional compatibility runtime is build 90 BETA. Preserve the entire 26.2 and
26.3 instances for rollback. Never use a maintained world or database as a test
fixture. The new instance binds to loopback port 28683, with query and RCON
disabled. The launcher resolves installed Oracle JDK 27 dynamically.

Before compiling, follow the [freshness preflight](../build.md#paper-freshness-preflight).
Resolve failures, review new releases explicitly, and keep both PaperScript channel
selectors at BETA for this reviewed target. To stage the approved Paper server
binary locally and check its hash without starting the instance, use

```bash
cd servers/Paper-26.4.1
python3 -B paperscript/paperscript.py --server-dir "$PWD" --no-metadata-cache download --version 26.4.1 --build 91 --channel BETA
python3 -B paperscript/paperscript.py --server-dir "$PWD" --no-metadata-cache verify
```

All plugin verification uses fresh disposable servers for both runtimes as described in the
[build guide](../build.md#disposable-paper-integration-tests). The licensed inputs
are local JARs only. Include Vault, CMI, CMILib, LuckPerms, WorldEdit, WorldGuard,
PlaceholderAPI, Core and AutoSell. Record exact hashes, server build, API, JVM
and outcomes in the [migration record](../verification/paper-2641-2026-12-27.md).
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
