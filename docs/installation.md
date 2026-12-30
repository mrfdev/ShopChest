# Installation and Updates

## Requirements

- The latest Paper 26.4.1 build at compile time. Paper 26.3.x and earlier are unsupported.
- Oracle JDK 27 for automated tests and disposable Paper 26.4.1 verification
- Vault
- A Vault-compatible economy provider registered before ShopChest enables
- CMI is optional; when present, it enables the configurable worth-price advisory
- WorldGuard is required for the marketplace export and the default
  `MARKETPLACE` discovery mode. `GLOBAL` broadens only in-game discovery.
  From build 857, the WorldGuard protection hook can stay off for either mode.
- A genuine AFK Shrine Token obtained through `/afkshrine` is needed once for
  administrator currency capture before players can purchase Advertising Passes

ShopChest's own classes target Java 25 bytecode. This project runs Paper and
automated tests on Oracle JDK 27.

1MoreBlock runs ShopChest 1.16.2 build 865 with schema 3. Check both the
version and build with `/shops debug status`. Builds 863 and 864 also report
1.16.2. For private stock, keep Bolt 1.2.37 locks in the shop vendor's name. See
[private stock requirements](integrations.md#trading-through-a-private-bolt-lock).

## Fresh Installation

1. Stop the server cleanly.
2. Install Vault and the chosen economy plugin in the top-level `plugins/` directory.
3. Place the generated `1MB-ShopChest-v1.16.2-<build>-j25-26.4.1.jar` in `plugins/`. Remove older ShopChest jars so only one top-level jar remains.
4. Start the server and verify that ShopChest reports its version without disabling itself.
5. Review `plugins/ShopChest/config.yml` and `hologram-format.yml`.
6. For the recommended `MARKETPLACE` discovery mode, verify that WorldGuard has
   the configured world and region (defaults: `general` and `shops`).
7. Hold one genuine AFK Shrine Token in the main hand and run
   `/shops admin advertise currency capture`, then verify it with
   `/shops admin advertise currency status`. The setup item is not consumed.
8. Run `/shops info`, `/shops limits`, and a controlled create/buy/sell test.
9. Create a test storefront, run an exact item search, preview an advertisement,
   and confirm that ordinary location rows do not teleport.

ShopChest disables itself when Vault, an economy provider, or database access
is unavailable.

SQLite creates its local database file automatically. For MySQL, provision the
configured database and account before connecting. ShopChest creates its own
shop, profile, display, advertising and trade journal tables in the selected
database. On update, it applies the supported legacy migrations before the plugin becomes
available. No manual storefront schema upgrade is required. A backup is still
required before every rollout.

## Updating

### From build 863 or 864 to 865

Keep the existing ShopChest configuration and schema 3 database. This
update needs no new migration. If you also publish the BlueMap market,
check the [BlueMap reader and row limit](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/integrations/#bluemap-market).
At 1MoreBlock the matching addon is 0.3.7-038. MapHide and PlotMarkers
remain separate plugins.

Build 865 prevents repeat creation. It leaves older records intact.
If two IDs share one container, follow the
[conflict review](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/troubleshooting/#reviewing-two-shop-ids-on-one-container)
before removing anything.

### Update procedure

1. During an approved maintenance window, close admissions and stop cleanly.
2. Make a consistent private backup of the current JAR, `plugins/ShopChest/`,
   database and SQLite sidecars or MySQL tables, economy store, player inventories
   and affected worlds. Check for unresolved trades before changing versions.
3. Verify the SHA-256 of the tested shaded JAR before and after the replacement.
   If Paper uses `plugins/update/`, stage one replacement there and leave
   the active JAR in place for Paper to replace at startup. Otherwise,
   replace the active JAR while stopped. Check for stale queued copies.
   Never hot-swap the plugin or replace other plugins with test dependencies.
4. Preserve `config.yml`, `hologram-format.yml`, language files,
   `advertising-currency.yml`, and database data.
5. Start the server. Confirm one active ShopChest JAR, the expected build
   and schema, and an empty queue for the updated plugins. Test `/shops info`,
   `/shops reload`, shop creation, holograms, both trade directions, storefront
   profiles, search, advertising status, and queue cancellation.
6. Run `/shops admin advertise currency status`. Recapture only when the
   authoritative token intentionally changed or the template is absent.

ShopChest adds two tables using the existing database prefix, `trade_receipts`
and `trade_holds`. Keep them with the database. If startup reports an interrupted
trade, ask staff to reconcile the exact balances and inventory before releasing
the affected shop or UUIDs. Avoid older builds while any trade is held.

In 1.16.1, schema 3 adds nullable `created_ms` to the shops table.
New shops record their creation time. Older shops keep an unknown age
even when edited or moved. ShopChest also tries to create history indexes
for customers, vendors and shops. A warning about index creation means
reports may take longer. Check database permissions and free space.

Verify schema 3 with `/shops debug status`. Check one existing shop with
`/shops admin audit age:unknown state:ready` and a new shop with
`/shops admin audit age:newer-1d state:ready`. Before allowing trades, test
the owner dashboard and confirm that the original log settings remain in
effect. To roll back a test upgrade, restore the matching pre-upgrade data
and JAR together. After new trades, reconcile all affected stores before
any restore to avoid losing balances, inventory changes or receipts.

Legacy database migrations create backup tables before converting old
unprefixed shop and economy-log schemas. They do not migrate data between
database engines.

## Build From Source

From the repository root:

```bash
python3 scripts/verification/check-paper-stable.py
# After exit 0, allocate the next unused shopchestBuild in gradle.properties.
./gradlew clean build :plugin:paperSmokeJars --no-build-cache
```

The output is `plugin/build/libs/1MB-ShopChest-v1.16.2-<build>-j25-26.4.1.jar`,
where `<build>` is the shared release build in `gradle.properties`. Verification
rejects any number below the committed release build. Before every new plugin
compile, increment to the next unused build number, independently of Git commit
count. Never reuse a compiled, delivered, or deployed number, including after a
failed attempt. Running checks against an already-built JAR does not consume
another number. The unshaded intermediate
jar is disabled, leaving one deployable artifact. Local `servers/`, Gradle output,
logs, and test-server jars are ignored
and must not be committed.

Every normal wrapper invocation dynamically selects and validates installed
Oracle JDK 25 for Gradle and compilation, and Oracle JDK 27 for all automated
tests. Plugin and test classes target Java 25 bytecode. The wrapper does not
download JDKs or depend on the shell's default Java. Explicit installed-home
overrides are `ONE_MB_BUILD_JAVA_HOME` and `ONE_MB_TEST_JAVA_HOME`; both are
validated for the required Oracle vendor and Java major version.

## Compatibility Policy

The project compiles against the exact reviewed Paper API coordinate
`io.papermc.paper:paper-api:26.4.1.build.<number>-<channel>` and uses Paper APIs directly.
It does not support Spigot or older Paper/Minecraft releases. A newer Paper
release is considered compatible only after the platform contract tests, clean
build, and test-server smoke checks pass; there is no version-specific NMS gate
that would reject it preemptively.

Before a live rollout, verify the exact candidate JAR with the server's intended
dependencies and ordinary player permissions, including the AutoSell purchase
check described in [Integrations](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/integrations/#1mb-library-autosell).
