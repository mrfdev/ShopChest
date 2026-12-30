# Private Bolt shop trades, 30 December 2026

All runs used fresh, isolated Paper servers on loopback with synthetic data.
No maintained or live server was modified. These are local test artifacts.

## Findings and scope

The original trade listener returned when block use was denied. Bolt 1.2.37
denies interaction with private stock at NORMAL, including both block and hand
use for a customer without access. This explains why a customer could see
the protection notice while staff with stock access could trade. The failure
reproduced without WorldGuard shop protection. No exception was required.

The [Bolt integration](../integrations.md#trading-through-a-private-bolt-lock)
matches the registered shop, vendor and private lock before allowing the usual
trade checks. Bolt retains control of inventory access. Only the exact reviewed
provider and in-memory protection cache qualify. A delayed trade must still
match its original lock. Existing trade guards and the recovery journal apply.

Paper exposes aggregate event results. An additional listener setting the
same denial after LOW cannot be distinguished from Bolt's result. Use
ShopChest's independent protection hooks or cancel `ShopBuySellEvent` for
trade-specific vetoes. Keep stock private and grant no general bypass.

## 1.15.5 artifacts

| Build | Source | Compiled API | Java tests | SHA-256 |
| --- | --- | --- | ---: | --- |
| 858 | `a33535f` | `26.4.1.build.91-beta` | 449 | `abd233e6b94dc3041e44bc62164988ac95863c4af24362bb998892769f85302a` |
| 859 | `49b9d0f` | `26.4.1.build.94-beta` | 456 | `ae6c553c6d475c18f4eb5163edb2d69f6f7d68879e37d62ca144695a64fe267d` |

Use 858 only for comparison. Its first fixture counted every Bolt listener,
including a pressure plate handler. The corrected probe observes the single
denial transition. It passed on build 94 with the original plugin bytes.

Subsequent tests exposed a changed click result and a marker left behind if a
lock disappeared during dispatch. Build 859 keeps the decision through HIGHEST,
blocks both forms of use if proof fails and clears only a marker it set when
Bolt cannot finish. Its 16 Bolt tests include a paired chest, conflicting
owners and replacement of either lock. No lock or access list was changed by
the integration.

Two additional tests passed against the same compiled 859 classes, bringing
the suite to 458 tests. With the WorldGuard hook enabled, a denied `use-shop`
flag blocks both buying and selling through a private Bolt lock. Neither
operation changes balances or the lock.

## Local verification

The [normal build](../build.md) used installed Oracle Corporation JDK
`25.0.5.1+4-LTS-20` at `/Library/Java/JavaVirtualMachines/jdk-25.0.5.1.jdk/Contents/Home`
for Gradle and javac with `--release 25`. The test workers and Paper servers
used Oracle Corporation JDK `27.0.1.1+4-22` at
`/Library/Java/JavaVirtualMachines/jdk-27.0.1.1.jdk/Contents/Home`. Build 859
has 583 production, 128 test and 21 fixture classes at class-file major 69.
The wrapper discovers the installations on every invocation.

The [official 26.4.1 feed](https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds)
reported build 94 BETA. PaperScript verified the server. Its SHA-256 was
`63ed116cc87ad2741044ee235b12f1bbcceddbf5699dfbfda6b528e2acf64010`.
Paperclip's embedded API and the Maven API agreed at
`90e2f5cc83dfd05e1ae214b85c07e2b618b2476f69d82fd15f176d97b6b3c32a`.
The build selects the latest 26.4.1 automatically. These numbers record this
test only. Review used the [Paper documentation index](https://docs.papermc.io/llms.txt),
[download service](https://docs.papermc.io/misc/downloads-service/),
[project setup](https://docs.papermc.io/paper/dev/project-setup/),
[roadmap](https://docs.papermc.io/paper/dev/roadmap/),
[event ordering](https://docs.papermc.io/paper/dev/event-listeners/),
[PlayerInteractEvent](https://jd.papermc.io/paper/26.4.1/org/bukkit/event/player/PlayerInteractEvent.html),
[deprecations](https://jd.papermc.io/paper/26.4.1/deprecated-list.html) and
[server defaults](https://docs.papermc.io/paper/reference/global-configuration/).

Build 859 completed 18 clean server starts and stops on build 94.

- Five phases with Bolt 1.2.37, PlaceholderAPI and Core/AutoSell 918 used
  the registered Bolt and ShopChest listeners, a synthetic player, real
  inventories and CMI/Vault. The journal ended with 175 finalized, 34
  deliberately rejected or interrupted and six refunded transactions.
  No holds or unresolved receipts remained.
- The five-phase control without those optional plugins ended with 154
  finalized, 25 expected failures, three refunds and no holds. Both groups
  covered eight copper variants, restarts, blocked and duplicate trades,
  failed delivery, missing economy and unavailable database.
- Four WorldGuard integration phases checked hooks on and off, a region edge,
  both discovery scopes, and retention of both prior files on missing region.
- Four upgrade phases seeded build 820, verified 859 twice, then restored the
  archived baseline and its backup. Stored rows and settings were checked.
- The runner blocked external service checks. Only the listed sandbox
  denials and deliberate dependency failures were expected. No real player
  joined. A manual client check remains necessary before rollout.
