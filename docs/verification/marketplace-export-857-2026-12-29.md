# Marketplace export verification for build 857

On 29 December 2026, source `c85acc4f17967b4382d41f484de85d83de4fbfd5`
was verified on disposable Paper 26.4.1 servers. The maintained servers,
live configuration and published 417-offer snapshot stayed unchanged.

## Candidate

- File `plugin/build/libs/1MB-ShopChest-v1.15.5-SNAPSHOT-857-j25-26.4.1.jar`
- SHA-256 `2f00676e89eb645fa4ff91fb6c6740cd2a7c0d58ceaefc7603549d8dfa6cb470`
- API `26.4.1.build.91-beta`, also tested on 26.4.1 build 90 BETA.
  The [Paper preflight](../build.md#paper-freshness-preflight) verified both
  server hashes and returned `reviewed-pin` after review of
  [build 93's quit reason change](https://github.com/PaperMC/Paper/pull/14589).
  ShopChest does not select quit behavior by reason. Build 93 remains outside
  the test matrix.
- The [build workflow](../build.md) selected installed JDKs from Oracle
  Corporation. Gradle and javac used `25.0.5.1+4-LTS-20` at
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.1.jdk/Contents/Home`.
  The Gradle test worker and disposable servers ran `27.0.1.1+4-22` at
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.1.jdk/Contents/Home`.
  All 580 production, 127 test and 20 fixture classes have class major 69
  (`--release 25`).
- The regression failed against the existing build 828 classes. The canonical
  clean build passed 440 Java tests. All 440 passed again on the same build.
  The 37 Python verification tests and documentation and metadata checks passed.

## Export checks

Both Paper builds ran WorldGuard `7.0.23-SNAPSHOT+2439-c5bd397` with
WorldEdit `7.4.7-SNAPSHOT` (7756 on Paper 90, 7762 on Paper 91).
The [protection hook fixture](../build.md#disposable-paper-integration-tests)
uses synthetic owners with local saved names, a chest on the inclusive edge
of the named region and a barrel outside it. Both offer items to customers.

| Discovery | Protection hook | Result of `/shops admin export marketplace` on each runtime |
| --- | --- | --- |
| GLOBAL | On | Both shops discoverable, only the chest in JSON and CSV |
| GLOBAL | Off | Both shops discoverable, only the chest in JSON and CSV |
| MARKETPLACE | Off | Only the chest discoverable and exported |
| MARKETPLACE, missing region | Off | Clear error and both previous SHA-256 values unchanged |

The first fixture used only a user cache and Paper could not resolve the
offline owner's name by UUID. The exporter rejected that row. The corrected
fixture supplies synthetic saved player names. No owner checks were relaxed.
Unit tests also cover an unavailable provider, a changed region, an unloaded
world and matching coordinates in a different world.

## Wider regression checks

The [disposable runner](../../scripts/verification/run-paper-stable-smoke.py)
used loopback networking, local dependencies and synthetic SQLite databases.
Its ten completed fixtures recorded 44 clean process exits across the two
runtimes. Each runtime ran the same five suites.

| Suite | Starts per runtime | Result |
| --- | ---: | --- |
| Core trades and copper | 5 | Passed |
| Trades with PlaceholderAPI, Core and AutoSell | 5 | Passed |
| Protection hooks and marketplace | 4 | Passed |
| Upgrade from 820, restart and rollback | 4 | Passed |
| Upgrade and rollback with optional plugins | 4 | Passed |

Both trade suites recovered the interrupted reservation after restart and
finished without pending receipts or holds. The unavailable-database and
missing-economy cases disabled ShopChest as expected. The upgrade suites
verified the saved shops, profiles, advertising and display data across
restarts. No live player session, production database or server installation
was part of this verification.
