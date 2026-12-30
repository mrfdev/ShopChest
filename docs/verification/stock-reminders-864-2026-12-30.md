# Owner stock checks for ShopChest 1.16.2 build 864

**Local candidate, 30 December 2026.** The [build 863 baseline](shopchest-1162-863-2026-12-30.md)
and this candidate use schema 3. No migration, automatic removal or
selection of a new trading ID is part of this fix. The maintained test
server stayed stopped. Verification used fresh loopback servers with
synthetic data and no live connection.

## What the owner sees

| Situation | Build 864 |
| --- | --- |
| Two saved IDs share a container | Only the active ID supplies stock. The other entry is a read-only paper icon, **Record conflict**. It names the active ID for the same owner only. |
| A shop loads after login | An owner who has yet to receive a reminder gets another check when their shops load naturally. Unloaded shops stay unchecked. |
| Several shops need restocking | One message names an example and links to `/shops menu attention`. A shop short of one full bundle takes priority. The per-owner cooldown defaults to 60 minutes. |
| Someone requests a stack | A shortage warning goes to the owner only if the shop cannot fill a regular bundle. Customer feedback still uses the requested quantity. |

Stock is checked on the server thread in batches of up to 100 entries
with a two-millisecond budget per tick. The scan deduplicates shop IDs
and checks a low-stock candidate again before sending its notice. The
first confirmed shortage can use the cooldown before other chunks load.
Use **Refresh** near those shops to see the rest.

## Reproduction on Paper

A separate synthetic fixture persisted five rows. Two offered Dark
Prismarine in bundles of 64 at the same double chest. A third sold iron
ingots with two left, a fourth sold an enchanted diamond sword with zero
left, and a fifth was in an unloaded chunk.

| Check | 863 seed | 864 upgrade | 864 restart |
| --- | --- | --- | --- |
| Trading ID in the test | #2 | #1 | #2 |
| Dark Prismarine | 2,752 items, 43 bundles | Same | Same |
| First attention entry | Inactive prismarine, container unavailable | Empty sword | Empty sword |
| Other attention entries | Low iron, empty sword | Low iron, conflict | Low iron, conflict |
| Dashboard | 5 normal shops | 4 normal shops and 1 conflict | 4 normal shops and 1 conflict |
| Unloaded shop | Unchecked | Unchecked | Unchecked |

The complete five-row digest matched across all three stops. SQLite
integrity passed and the receipt count stayed at zero. The same saved
data can yield a different active ID after a restart. Neither ID order
nor a menu screenshot establishes which record should be retired.
While the location is loaded, compare `/shops inspect` with the read-only
`/shops admin audit state:stale`. The audit flagged both rows and identified
the inactive one. Preserve both until staff can review the records and
their history. See [troubleshooting](../troubleshooting.md#an-owner-gets-one-reminder-or-sees-different-stock-counts).

## Frozen artifact

| Check | Result |
| --- | --- |
| Source commit | `56df1b7562c578a5078aff59c9823db5b2b5b4fd` |
| JAR | `1MB-ShopChest-v1.16.2-864-j25-26.4.1.jar` |
| SHA-256 | `d1f31d37918c330b656dc59990726193fa4540cdf9ccf9737ab9b936d5ad9989` |
| [Paper release feed](https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds) | 26.4.1 build 94 BETA at verification |
| Server SHA-256 | `63ed116cc87ad2741044ee235b12f1bbcceddbf5699dfbfda6b528e2acf64010` |
| API | `26.4.1.build.94-beta` |
| Embedded and Maven API SHA-256 | `90e2f5cc83dfd05e1ae214b85c07e2b618b2476f69d82fd15f176d97b6b3c32a` |
| Gradle and javac | Oracle Corporation `25.0.5.1+4-LTS-20` at `/Library/Java/JavaVirtualMachines/jdk-25.0.5.1.jdk/Contents/Home` |
| Tests and servers | Oracle Corporation `27.0.1.1+4-22` at `/Library/Java/JavaVirtualMachines/jdk-27.0.1.1.jdk/Contents/Home` |
| Project bytecode | Java 25, major 69 for 612 production, 144 test and 23 fixture classes |

The [build workflow](../build.md) resolves the current 26.4.1 build and
installed JDKs on each build. These observed paths and hashes document
this run. The server-thread checks follow the [Paper scheduler guide](https://docs.papermc.io/paper/dev/scheduler/)
and the [26.4.1 world API](https://jd.papermc.io/paper/26.4.1/org/bukkit/World.html#isChunkLoaded(int,int)).

## Checks and boundaries

- On the previous binaries, tests reproduced the missed late load,
  ambiguous duplicate and false stack warning. The clean build passed
  533 Java tests. Two additional tests for a mid-scan load, configured
  command link and logout brought the full suite to 535 passed with zero
  skipped. The second run reused the frozen plugin classes. All 32 Python
  verification tests passed.
- The standard Paper menu fixture confirmed the inactive record was
  labelled, inert and left inventory unchanged on six healthy starts.
  The two five-start runs covered Bolt 1.2.37, PlaceholderAPI and
  Core/AutoSell 918 together and a control without these plugins.
  Both exercised CMI/Vault trades, partial stacks, rapid clicks, eight
  copper variants, interrupted reservations and restart recovery.
  Missing economy and database failures were intentional.
- Separate four-start runs exercised the 857 and 863 upgrade paths,
  restart and rollback. Four more starts covered protection hooks and
  marketplace scope. Together with the three-start reproduction, all
  25 starts in the passing runs ended with clean stops.
- The SQLite replay used real Paper containers and menus with a synthetic
  player and inventory view. The join timing and delivery tests used a
  simulated scheduler. Connected-client chat timing, individual live
  inventories and MySQL were outside this check. The source of a reported
  all-clear chat message remains unconfirmed.
- The six public ShopChest types used by the BlueMapAddons stock bridge
  retained all 18 checked signatures. No BlueMapAddons changes are
  needed for this artifact's API or schema. This was an API comparison.

Use the [owner playtest](../storefront-beta-test.md) before deployment.
