# Advertising fairness verification, build 810

Date: 2026-11-16. Build, disposable runtime verification and local test-server
installation are complete for this candidate. This is not a live deployment. The
maintained `servers/Paper-26.3` instance remains stopped; no live server was
accessed or changed for this work.

The source candidate includes uncommitted changes on base commit
`0056f6684ec9ac7e426395139e9c58453672bed5`.

The candidate extends the menu work recorded in
[Shop menu verification, build 807](menu-build-807-2026-11-16.md). Target and
dependency preparation remain documented in
[Paper 253 and local dependencies](paper-253-dependencies-2026-11-16.md).

## Candidate behavior

The default Advertising Pass has a firm seven-day window and three broadcasts.
Expiry closes queued requests, releases their queue capacity, and returns only
unused broadcasts as saved Advertising Credits exactly once. One successful
broadcast from a three-use pass leaves two credits. Saved credits do not expire;
their activation starts a fresh default seven-day window with up to three
broadcasts, using only the available allowance and leaving any excess saved.
Activation charges no physical tokens, preserves owner cooldown history, and
requires the exact quoted credit balance. Durable redemption identities prevent
repeated confirmation from spending twice or replacing a later pass.

The default audience minimum is **16 online players**, with at least **50%
confirmed non-AFK**, rounded up: 8 active at 16 online, 9 at 17. All online
players count. CMI activity is read from existing UUID-keyed in-memory records;
unavailable CMI or unknown AFK state postpones dispatch. The owner must be online
unless their saved **Allow ads while offline** preference is enabled, through
the menu or `/shops advertise offline on`. This preference never bypasses
audience, stock or cooldown requirements.

The advertising menu and command status expose credits, expiry, pending request,
offline preference, audience counts and missing eligibility. The source default
is 16, but an existing explicit configuration value such as 6 is preserved. A
future live rollout must deliberately adopt 16; this work does not change live
configuration.

Dispatch first persists a `CLAIMED` request, then checks the claim, pass lifetime,
owner and audience again on the server thread before public effects. Successful
emission is acknowledged as `BROADCAST`. A known undelivered claim returns one
credit. An unacknowledged claim at least five minutes old becomes `UNDELIVERED`
with one credit and is never publicly replayed. Recovery and expiry continue
while advertising broadcasts are disabled or the audience is too small.

Minecraft public effects cannot participate in the database transaction. A
partial delivery, or a crash after sending but before acknowledgment, can grant
one courtesy credit even when some players saw the advertisement. Recovery
preserves paid value without replaying the same public message and retains the
conservative owner and global cooldowns.

The menu player head now copies a profile only when it already contains cached
skin textures. Without those textures, it retains the labelled generic player
head. Opening a menu therefore does not ask Paper to resolve a synthetic,
Floodgate, or otherwise incomplete head profile through Mojang.

## Target and build sequence

The official freshness preflight at `2026-11-16T03:21:17.853798+00:00` returned
`current`: **Paper 26.3 build 253 STABLE**, API `26.3.build.253-stable`.
Its server SHA-256 is
`f9df8e19f4bdee97dbded48095391ea69c64342a4e19624db4f5e0d0136dfe0b`.
The fetched source is the
[official 26.3 build index](https://fill.papermc.io/v3/projects/paper/versions/26.3/builds).
The exact evidence is `.scratch/advertising-2026-11-16/paper-preflight.json`.

Build numbers advanced before every fresh compilation and were not reused:

- **808** passed the clean build and 383 automated tests. Its disposable first
  startup and persisted-restart functional checks passed, including advertising
  fairness with 82 seed assertions and 33 restart assertions. The overall smoke
  run **failed** its restart error scan because a menu head triggered a Mojang
  session-profile request that returned HTTP 429. Functional markers alone did
  not qualify this candidate as a passed runtime verification.
- **809** passed the clean build and 384 automated tests. It was superseded by
  the cached-skin head correction before final runtime acceptance.
- **810** includes that head correction and passed the clean build and all
  **384 automated tests**, with zero failures, errors or skipped tests.

The canonical build command was:

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
```

Documentation, generated release metadata and release-metadata checks passed
within build 810. All **25 Python verification tests** also passed. The first
sandboxed Python invocation could not access the installed Gradle cache lock;
the approved rerun passed. These wrapper-only checks did not compile the plugin.

## Frozen artifact and Java evidence

- Artifact: `plugin/build/libs/1MB-ShopChest-v1.15.4-SNAPSHOT-810-j25-26.3.jar`.
- SHA-256: `a250711e6cf7a9274289b2c5cb985363c17f13648e3db93084e6efe3af9d0690`.
- Descriptor version: `1.15.4-SNAPSHOT`.
- Embedded metadata: build 810, Java target 25, Paper target 26.3, build 253,
  channel STABLE, API `26.3.build.253-stable`.
- Gradle/compiler installation:
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home`,
  version `25.0.5.0.3`, vendor `Oracle Corporation`.
- Test installation:
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home`,
  runtime `27.0.1.0.3+1-2`, vendor `Oracle Corporation`.
- The build log records Oracle JDK 25 compiling main, test and Paper fixture
  sources, and the test worker invoking the selected Oracle JDK 27 `bin/java`.
- Bytecode inspection reports major version **69**, Java 25, for all 560 main
  classes, 116 test classes and 17 Paper fixture classes.

These paths describe the installed JDKs used for this verification. The wrapper
continues to discover and validate Oracle 25 and 27 dynamically; these patch
installation paths are not pinned in the build workflow.

Evidence is retained in the ignored `.scratch/advertising-2026-11-16/`
directory: `artifact-808.json`, `artifact-809.json`, `artifact-810.json`,
`build-808.log`, `build-809.log`, `build-810.log`, `python-tests.log`, and
`cmi-afk-bytecode.txt`. The build 808 smoke failure is recorded in
`paper-smoke-808.log` and
`servers/paper-26.3-stable-38jicr6c/verification-restart.log`.

## Coverage and remaining limits

The automated tests cover the 16-player and rounded-half boundary, unknown CMI
state, offline consent, UUID-based snapshots, and refusal of asynchronous player
inspection. SQLite repository tests cover expiry settlement, queue release,
exact credit balance and renewal limits, replay-safe redemption, inherited
cooldowns, purchase receipt preservation, and one-time interrupted-claim credit.
Advertising confirmations also test changes to quoted terms and currency.

`AdvertisingFairnessSmoke` uses the initialized ShopChest asynchronous repository
and dedicated synthetic owners. Its seed and restart phases exercise persistent
offline consent, expired queued reservations, unused-only renewal, compensation
and stale-claim recovery. It observes the actual CMI adapter with an empty online
audience, and checks populated audience arithmetic using synthetic UUID
snapshots. The runner also checks that the persisted queue counter agrees with
the absence of queued requests.

No MySQL runtime test was performed. The automated audience snapshots do not
replace connected-client testing with 16 or more players, actual CMI AFK changes,
owner logout/login and opt-in behavior. Java and Floodgate/Bedrock visual review,
menu interactions, token handling under gameplay, and public title/chat/sound
delivery remain part of the
[Storefront beta checklist](../storefront-beta-test.md) before live staging.

## Completed runtime and local installation

The full disposable suite passed, exit 0, using the frozen artifact above on
Oracle JDK 27 and Paper 26.3 build 253 STABLE. First startup, persisted-state
restart, unavailable database and missing economy phases all shut down cleanly.
The runner's error scan passed, including the corrected player-head behavior.
All worlds, databases and player records used by these servers were synthetic.

| Fixture | First startup | Persisted restart |
| --- | --- | --- |
| Shop menu | 105 | 105 |
| Advertising fairness | 82 | 33 |
| Copper lifecycle | 4,991 | 5,213 |
| World reload | 186 | 186 |
| Container transfers | 1,691 | 1,691 |
| AutoSell purchase safety | 685 | 685 |

CMI/Vault integration, persisted metadata and the shop audit also passed.
The advertising queue contained zero queued requests and zero reserved capacity
after shutdown. The suite used CMI 9.8.11.3, CMILib 1.6.1.4, LuckPerms 5.5.91,
and actual 1MB Library Core/AutoSell build 839 JARs, with their hashes recorded
alongside the other runtime dependencies.

Authoritative runtime evidence is
`servers/paper-26.3-stable-8ghiqgw5/verification.json`, the phase logs in that
directory, and `.scratch/advertising-2026-11-16/paper-smoke-810.log`. Its artifact
and Paper hashes match the frozen values above.

The tested JAR is installed at
`servers/Paper-26.3/plugins/1MB-ShopChest-v1.15.4-SNAPSHOT-810-j25-26.3.jar`.
Installation completed at `2026-11-16T04:32:41+01:00`. The installer took a
deployment lock, verified stopped processes, world locks and ports, backed up
manifest-identified ShopChest JARs, and installed with an atomic rename. It
verified the destination hash and absence of duplicate active ShopChest JARs.
All eight unrelated plugin JARs were preserved.

The local test configuration's `advertising.minimum-online-players` changed from
6 to 16. Its other bytes were preserved. Build 807 and the original configuration
are backed up under
`servers/Paper-26.3/plugins-disabled/shopchest-before-build-810-20261116-043241-155917/`.
The maintained test server remained stopped before and after installation; the
live server was not accessed.

Installation evidence is
`.scratch/advertising-2026-11-16/install-build-810.py`, `install-810.log` and
`local-install-810.json`. The receipt records artifact/configuration hashes and
recoverable backup paths. Documentation and release metadata were checked again
after this record was finalized, without recompiling the frozen JAR.
