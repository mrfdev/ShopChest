# Duplicate creation checks for ShopChest 1.16.2 build 865

**Local verification · 30 December 2026.** The
[live release record](shopchest-1162-865-live-2026-12-31.md) covers the
subsequent restart and purchase.
Build 865 includes the [owner stock fixes in 864](stock-reminders-864-2026-12-30.md).
It keeps schema 3 and preserves existing conflicts for review. No installation
on a maintained server, deployment or merge was part of this verification.

## Why a repeat click could succeed

A double chest uses one shop ID. Its saved location identifies one block.
The runtime registers both halves to that ID. A chunk can become available
before its saved shops reach the registry. ShopChest batches chunk loads
for ten ticks, then reads the database asynchronously. Previously, a
creation request could see a free location during that interval.

The replay invoked the registered creation handler through a synthetic
player on real Paper. Four original shops were saved, then the server
restarted. Three clicks occurred in the same tick as chunk load, before
the corresponding shop had registered. A fourth click waited 35 ticks.
The fee shown here was configured solely for testing.

| Attempt | 863 and 864 | 865 |
| --- | --- | --- |
| Single chest, free | A second ID at the same block | Blocked |
| Double chest, original half, fee 5 | A second ID and an additional debit of 5 | Blocked before reservation |
| Double chest, opposite half, free | A second ID on the partner block | Blocked |
| Registered shop, fee 5 | Blocked | Blocked |
| Saved rows after the clicks | 7 | 4 |

The 865 replay repeated the checks after another restart. Both passes
kept all four rows identical and produced zero fee receipts or holds.
The tests deliberately narrow the interval between a chunk load and a
click. They do not establish the origin of any particular historical row.

## Creation safeguards

- Use the actual container layout. A pending creation covers every
  participating block. Two independent neighboring chests remain separate.
- Check stored world and block coordinates and unresolved site holds on
  a database worker before the creation event or any charge. A saved
  record with unreadable product data still occupies its location.
- Recheck the player, permissions, terms, inventory, and complete block
  layout on the server thread. Cancel stale proposals and keep the existing
  trade journal rules for uncertain effects.
- Refuse to replace an active registration. Check occupancy again in the
  insert statement. A late conflict rolls back the paid insert and its
  receipt finalization together. Staff must reconcile any uncertain debit
  before a retry. There is no automatic refund, deletion or renumbering
  of historical records.

The implementation follows Paper’s [scheduler guidance](https://docs.papermc.io/paper/dev/scheduler/),
[26.4.1 chest block states](https://jd.papermc.io/paper/26.4.1/org/bukkit/block/data/type/Chest.Type.html)
and [double chest inventory API](https://jd.papermc.io/paper/26.4.1/org/bukkit/inventory/DoubleChestInventory.html).

## Verification

The clean build passed 539 Java tests with no skips. All 32 Python
verification tests passed. SQL tests include two racing opposite-side
inserts, a late conflict after reservation, an unresolved partner hold,
unreadable rows, existing duplicates and distinct locations.

| Fresh loopback fixture | Starts | Result |
| --- | ---: | --- |
| Cold registration replay, SQLite | 3 | Original rows and balances unchanged |
| Independent single chests and cross-chunk double, SQLite | 2 | Two singles persisted, two competing players created one double, and a cold repeat on the partner was blocked |
| Existing duplicate, 863 seed and 865 restarts, SQLite | 7 | Both original rows preserved until a deliberate offline rehearsal in the fixture. Each survivor retained its ID, all 54 slots and 43 full bundles through another restart |
| Bolt 1.2.37, PlaceholderAPI and Core/AutoSell 918, SQLite | 5 | Paid and free repeats rejected, one valid creation fee and one refund. Includes deliberate database and economy failures |
| Control without those optional plugins, SQLite | 5 | CMI/Vault trades, copper, interrupted reservations and restart recovery |
| Bolt, PlaceholderAPI and Core/AutoSell, MySQL 8.4.13 | 3 | Paid and free repeats, refund, table integrity and persistence on all starts |
| 863 upgrade, restart and rollback, SQLite | 4 | Exact saved rows preserved |
| Protection hooks and marketplace scopes, SQLite | 4 | Hooks enabled and disabled, regional and global discovery |

All 33 starts in the passing runs ended with clean shutdown. Quit,
world change, a replaced chest and a change from single to double during
preflight left no new shop or debit. A subsequent valid request succeeded.
The real inventory rehearsal used synthetic items and owners. No private
world or player data was installed in a fixture.

The first version of the removal test expected the last-block behavior
while the chest still had two halves. Only the test harness was rebuilt
after restoring a single chest for that step. Both database runs passed
with the same ShopChest JAR. The registered site and refund checks run
with `--autosell-dependencies` in the [Paper test workflow](../build.md#disposable-paper-integration-tests).

These checks cover one Paper server with synthetic client actions.
Connected players, simultaneous independent servers sharing a database
and current production data are outside the test. See the [private
playtest](../storefront-beta-test.md#private-stock-and-upgrade-playtest)
and [conflict review](../troubleshooting.md#reviewing-two-shop-ids-on-one-container).

## Frozen artifact

| Check | Result |
| --- | --- |
| Source commit | `5f06a730ffad7d477a4df781810577fc8e781927` |
| JAR | `1MB-ShopChest-v1.16.2-865-j25-26.4.1.jar` |
| SHA-256 | `22d945d89f9081eb11c876286ad32cca6ac91febc60e7449488b1040afb96366` |
| Latest Paper 26.4.1 at compile time | 94 BETA, API `26.4.1.build.94-beta` |
| Server SHA-256 | `63ed116cc87ad2741044ee235b12f1bbcceddbf5699dfbfda6b528e2acf64010` |
| API SHA-256 | `90e2f5cc83dfd05e1ae214b85c07e2b618b2476f69d82fd15f176d97b6b3c32a` |
| Gradle and javac | Oracle Corporation `25.0.5.1+4-LTS-20` at `/Library/Java/JavaVirtualMachines/jdk-25.0.5.1.jdk/Contents/Home` |
| Tests and servers | Oracle Corporation `27.0.1.1+4-22` at `/Library/Java/JavaVirtualMachines/jdk-27.0.1.1.jdk/Contents/Home` |
| Class files | Java 25, major 69 for 614 production, 144 test and 23 fixture classes |

The paths and versions above describe this run. The build dynamically
selects installed Oracle JDKs and the latest Paper 26.4.1 build.
