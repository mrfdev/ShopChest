# AutoSell purchase protection and Paper 241 verification

**Superseded candidate number:** build 797 was already in use on the live server.
The corrected, freshly compiled deliverable is
[build 798](build-798-2026-11-04.md). This record preserves the original test
evidence; do not distribute its 797 JAR. Its local archive is now
`.scratch/build-798-2026-11-04/artifacts/`.

Verified on 2026-11-04 against working-tree changes based on
`8072e6315b232dbd73f55190d3ea111bd22a77ff`. The frozen artifact identifies this
candidate; no commit or deployment is implied by this record.

## Finding and behavior

The existing container purchase path had no AutoSell preflight. The regression
command below reached the real interaction listener and failed before the fix
with `AutoSell-enabled purchase reached money withdrawal`:

```bash
./gradlew :plugin:test --tests '*AutoSellPurchaseTest' --no-build-cache
```

The local 1MB Library AutoSell implementation schedules inventory-wide sales
after pickups, inventory clicks, and other triggers. Its eligible ordinary-item
selection does not distinguish items purchased from ShopChest. Thus a newly
purchased eligible item can be sold during a later AutoSell batch. This risk was
established from the AutoSell implementation and the unguarded purchase path;
the pre-fix regression intentionally stopped at the first attempted debit.

ShopChest now queries AutoSell before economy access or item delivery. With
AutoSell on, it sends:

> You cannot buy this while AutoSell is on. Run /autosell toggle to turn it off first.

The guard covers normal/admin shops and bundle/stack purchases, rechecks every
confirmation click, and clears a pending confirmation after a denial. Selling
to a shop remains available. A pending AutoSell save or sale settlement blocks
the attempt until the player retries. Unavailable or incompatible enabled APIs
fail closed. Absent/disabled AutoSell permits ordinary purchases.

The optional adapter uses only AutoSell's public `preview(Player)` and
`prepare(Player, RewardDeliveryMode.MANUAL_CLAIM, String)` methods and public
decision accessors. These signatures were corroborated with `javap` against the
tested AutoSell JAR. No private fields, file-backed profile reads, automatic
delivery mode, or toggle commands are used by ShopChest. Reflection isolates
the unpublished optional API without bundling 1MB Library classes. The smoke
fixture separately executes the actual `/autosell toggle` command and verifies
delivery after its durable save completes.

## Frozen versions and artifact

| Component | Verified selection |
| --- | --- |
| ShopChest | `1.15.4-SNAPSHOT`, reserved build `797` |
| Paper | `26.3`, build `241`, `STABLE` |
| Compile/test API | `26.3.build.241-stable` |
| Gradle/compiler | Oracle `25.0.5.0.3` |
| Unit/integration and Paper JVM | Oracle `27.0.1.0.3+1-2` |
| AutoSell / Library Core | `1.0.4-834`, Java 25 / Paper 26.3 artifacts |
| Economy dependencies | CMI `9.8.11.0`, CMILib `1.6.1.0`, Vault `1.7.4` |

Dynamic installed-home discovery selected:

- Compiler: `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home`.
- Test/server JVM: `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home`.
- Both report vendor `Oracle Corporation`. `java_home -V` listed these as the
  installed Oracle 25 and 27 selections; no JDK was downloaded.
- All 511 plugin, 107 test, and 12 smoke-fixture class files have major version
  `69` (Java 25). The Gradle test-worker command uses the Oracle 27 path above.

Frozen JAR: `plugin/build/libs/1MB-ShopChest-v1.15.4-SNAPSHOT-797-j25-26.3.jar`.

| Artifact | SHA-256 |
| --- | --- |
| ShopChest candidate | `42e0ec9bb1120e9ceab72db6833e3d1dc5ab92b7b0ce5689d2159b05a4607ff4` |
| Paper 241 | `ea1081663127a4256ca8ce500899a44b896c3a834a8bfac65d1e58ee1f1bee13` |
| AutoSell | `3a8b8dd44e1b3b2c1f5d97bbcae472d690a2cc118ae3238a74b782a9507d9b85` |
| Library Core | `d795403a4d7fb8d94a718edc1f67753cf532f318b4f31d8e31f525e24dfc36f1` |

The release JAR contains neither the test-only Library API contract fixture nor
the disposable smoke plugins. PaperScript staged the checksum-verified 241 JAR
without starting the maintained server. Its `current_*` values continue to
describe its last actual launch; `staged_*` identifies build 241.

## Verification

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
python3 -B -m unittest discover -s scripts/verification -p 'test_*.py' -v
python3 scripts/verification/run-paper-stable-smoke.py \
  --paper-jar servers/Paper-26.3/Paper-26.3-241.jar \
  --dependencies servers/Paper-26.3/plugins \
  --copper-lifecycle \
  --autosell-dependencies /Users/floris/Projects/Codex/1MB-Library/servers/Paper-26.3/plugins
```

- Clean Gradle build: **333 tests passed**, including 15 new AutoSell cases.
- Runtime-selection/wrapper tests: **12 passed**.
- Actual AutoSell fixture, both initial startup and restart: **685 assertions**
  and **133 blocked purchase attempts per run**. Covered all 28 supported
  container materials, normal/admin shops, bundle/stack purchases, rapid
  retries, and full inventories. Denials preserved stock, player inventories,
  both CMI balances, and the trade-event count. Selling while on succeeded;
  buying after the real off toggle delivered exactly one item and transferred
  exactly the agreed payment.
- The existing copper lifecycle, native hopper/minecart, component-rich item,
  display, CMI/Vault trade, database, reload, persistence, and audit checks passed.
- Four server runs passed: first startup, persisted-state restart, unavailable
  database, and missing economy. All exited `0` and shut down cleanly. Healthy
  runs contained no errors/exceptions, and SQLite integrity and persisted shop
  rows were checked after shutdown.

Ignored local evidence is in `.scratch/autosell-2026-11-04/` and
`servers/paper-26.3-stable-gd2somkl/verification.json`, with each run's log
beside that receipt. The receipt includes the full dependency checksums and
actual runtime properties.

The player connection is synthetic. The fixtures exercise real registered
ShopChest handling, actual AutoSell state and command execution, CMI/Vault, and
Bukkit inventories. A connected-client permission/rendering/interaction pass
and the complete live beta checklist remain release gates. No maintained
worlds, player data, or credentials were copied, and the candidate was not
installed on a live server.

## Paper documentation and drift review

Discovery began with the live [PaperMC LLM index](https://docs.papermc.io/llms.txt).
Reviewed the [download service](https://docs.papermc.io/misc/downloads-service/),
[plugin dependency/alias rules](https://docs.papermc.io/paper/dev/plugin-yml/),
[scheduling](https://docs.papermc.io/paper/dev/scheduler/),
[roadmap](https://docs.papermc.io/paper/dev/roadmap/), and
[global configuration defaults](https://docs.papermc.io/paper/reference/global-configuration/).

The [official build list](https://fill.papermc.io/v3/projects/paper/versions/26.3/builds)
reported 241 as the latest STABLE build at verification time. Reviewed changes
208–241, including cancelled interaction swing packets, custom inventory data
counts, cancelled task state, and shutdown handling. No exploit protection was
relaxed.

Directly fetched [PluginManager](https://jd.papermc.io/paper/26.3/org/bukkit/plugin/PluginManager.html),
[PlayerInteractEvent](https://jd.papermc.io/paper/26.3/org/bukkit/event/player/PlayerInteractEvent.html),
and the [deprecation list](https://jd.papermc.io/paper/26.3/deprecated-list.html).
Their current HTML identifies API **26.3.build.241-stable**. An initially cached
web result identified build 230; the direct fetch verified the exact current
metadata. The new assertions inspect both interaction result channels instead
of relying on deprecated `isCancelled()`.

Current release metadata, development instructions, and build documentation
now target 241. Earlier dated verification records remain unchanged as history.
