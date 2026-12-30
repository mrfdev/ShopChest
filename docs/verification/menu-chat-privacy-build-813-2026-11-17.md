# Private menu chat input, build 813

Date: 2026-11-17. The reported screenshot showed a shop price reply, `500`,
successfully changing the price while also appearing in public chat. Build 813
captures active menu replies before both legacy and modern chat formatters,
while applying each reply once on the server thread.

## Reproduction and diagnosis

The focused regression
`ShopMenuTextInputTest.legacyBroadcasterCannotLeakPriceBeforeModernCapture`
failed twice against the original input filter during the build 812 regression
stage. The public-message assertion expected `[]` but received `[500]`.
The repeat excluded both plugin compiler tasks and reran the same compiled
regression, consuming no additional build number. Evidence is
`.scratch/menu-chat-privacy-2026-11-17/repro-812.log` and
`repro-812-repeat.log`. Build 812 was not the corrected deliverable.

Three possible causes were checked:

| Hypothesis | Evidence and result |
| --- | --- |
| Legacy formatting broadcasts before Paper's modern event | Confirmed. Paper 253 posts `AsyncPlayerChatEvent` before `AsyncChatEvent`; CMI's legacy raw converter can deliver chat in that earlier phase. Cancelling only the modern event is too late. |
| Modern capture also runs too late for another formatter | Covered by moving the modern handler to `LOWEST`, with a regression against a `NORMAL`-priority public broadcaster. |
| Removing the prompt on the main thread loses cancellation between event phases | Not the cause. Paper copies legacy cancellation into the modern event before dispatch. A regression runs the queued submission between those phases and verifies continued privacy and one submission. |

The exact Paper runtime manifest identifies **26.3-253-63e41db**, API
`26.3.build.253-stable`. Its launcher checksum matches the official STABLE
build 253 metadata. `javap -p -c -l` on that runtime verified
`ChatProcessor.process()`, `processModern()`, both synchronous-event bridges,
and the cancellation guard in `complete()`. `MinecraftServer.tickChildren()`
runs the scheduler heartbeat before draining the bridge's `processQueue`, so
the between-phase main-thread callback is a valid ordering. Bytecode evidence
is in `.scratch/menu-chat-privacy-2026-11-17/paper253-chat-bytecode/`.

The live [Paper documentation index](https://docs.papermc.io/llms.txt),
[chat event guidance](https://docs.papermc.io/paper/dev/chat-events/), and exact
26.3 build 253 Javadocs for
[AsyncChatEvent](https://jd.papermc.io/paper/26.3/io/papermc/paper/event/player/AsyncChatEvent.html)
and [AsyncPlayerChatEvent](https://jd.papermc.io/paper/26.3/org/bukkit/event/player/AsyncPlayerChatEvent.html)
were consulted. The ordering above was verified from the exact runtime, rather
than inferred from the API documentation.

Inspection of the actual **CMI 9.8.11.3** JAR verified that
`ChatFormatListener.AsyncPlayerChatEventRawConverter` runs at `HIGHEST` and
returns when the legacy event is cancelled. The modern
`Paper_ChatFormatListener` registers with `ignoreCancelled=true`; the disposable
runtime verifies its active priority and registration order. The existing
1MB Library Fireworks implementation provides the same local precedent:
`plugins/player-fun/fireworks/src/main/java/com/onemb/cmiapi/fireworks/FireworkGui.java`
in `/Users/floris/Projects/Codex/1mb-library` captures both event families at
`LOWEST` and shares an atomic prompt claim.

## Change and automated verification

`ShopMenuTextInput` now cancels both event families at `LOWEST`. A shared
`AtomicBoolean.compareAndSet(false, true)` admits one scheduled submission for
the prompt while each event remains cancelled. Validation and setting changes
still execute on the main thread. Existing cancellation, expiry, replacement,
quit, world-change, death and shutdown behavior is preserved. Tests cover
legacy-only and modern-only input, bridged events, duplicate replies, invalid
text, `cancel`, lifecycle invalidation and ordinary chat after the prompt ends.
Both handlers stay registered regardless of CMI's chat mode; no ShopChest
setting is needed when switching modes.

The fresh official preflight reported Paper **26.3 build 253 STABLE** current at
`2026-11-17T22:06:48Z`. Evidence is
`.scratch/menu-chat-privacy-2026-11-17/paper-preflight.json`.
The build number advanced from 812 to **813** before the canonical clean build:

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
```

All **392 automated tests** passed with zero failures, errors or skips.
All **25 Python verification tests** also passed. Final documentation and release
metadata checks passed without recompiling (`documentation-813.log`).

- Compiler/Gradle: Oracle JDK `25.0.5.0.3`, vendor `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home`.
- Test JVM and disposable Paper: Oracle JDK `27.0.1.0.3`, runtime
  `27.0.1.0.3+1-2`, vendor `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home`.
- All 560 main classes, 118 test classes and 20 fixture classes have bytecode
  major **69**, Java 25. Installed JDK selection remains dynamic; these paths
  record the invocation rather than pinning build configuration.
- Artifact: `1MB-ShopChest-v1.15.4-SNAPSHOT-813-j25-26.3.jar`.
- SHA-256: `c906407a65dee455ae2f8f76badad856b0e3940924018bb5eda252c204ec5644`.

Build, toolchain, test, bytecode and embedded release metadata are recorded in
`.scratch/menu-chat-privacy-2026-11-17/build-813.log`,
`python-tests-final.log` and `artifact-813.json`.

## Disposable runtime and verification limits

All five disposable phases passed with exit 0 and clean shutdowns. With CMI
9.8.11.3 and CMILib 1.6.1.4, the three healthy phases exercised
`Chat.UsePaperType=false`, then `true`, then `false` again. Each transition used
a full server restart and changed only the disposable CMI chat-mode setting;
ShopChest needed no toggle. The chat fixture passed **34**, **29** and **34**
assertions respectively. The unavailable-database and missing-economy phases
also passed. Existing GUI, advertising, transfer and persistence fixtures ran
in the healthy phases.

The expanded suite also passed all five phases against the same frozen artifact
with `--copper-lifecycle` and the actual 1MB Library Core/AutoSell build 839 JARs
from `/Users/floris/Projects/Codex/1MB-Library/servers/Paper-26.3/plugins`.
This verifies the added third healthy restart with the runner's optional suites.
Copper checks passed 4,991 / 5,214 / 5,213 assertions; AutoSell passed 685 in each
healthy phase, including 133 blocked purchases across 28 containers. Chat privacy
again passed 34 / 29 / 34 assertions. An initial expanded invocation selected the
library's source `plugins` directory, which contains no dependency JARs; its
dependency preflight failed before creating a server. Selecting the local test
server's plugin directory corrected the invocation without any rebuild.

The fixture invokes the real registered ShopChest input handlers and the
selected CMI formatting-handler subset in registered order. Its players and
price consumer are synthetic. It deliberately excludes CMI identity-loading
hooks, checks cancellation before invoking a formatter, and uses a public-chat
observer to detect leakage. Modern CMI's cancelled formatter is skipped through
its actual `ignoreCancelled` registration. Ordinary synthetic chat is checked
against the input listener alone. This verifies registration, cancellation,
mode transitions and one main-thread submission; it is **not** a complete
network-client chat or real price-persistence test. Connected Java and Bedrock
testing with a second player remains in the
[beta checklist](../storefront-beta-test.md#menu-and-client-input).

Runtime evidence is `servers/paper-26.3-stable-jfbalhpt/verification.json`, its
three healthy-phase logs and
`.scratch/menu-chat-privacy-2026-11-17/paper-smoke-813.log`. The verification
receipt's plugin checksum matches the frozen build above. All worlds, database
files and chat-mode changes used the disposable server; the live server was
untouched.

Expanded evidence is `servers/paper-26.3-stable-4pc2whzw/verification.json` and
`.scratch/menu-chat-privacy-2026-11-17/paper-smoke-813-full-retry.log`; its artifact
checksum also matches build 813. The initial dependency-path diagnostic is
`paper-smoke-813-full.log` in the same scratch directory.

## Local installation

The verified artifact was installed at `2026-11-17T23:17:07+01:00` into
`servers/Paper-26.3/plugins/1MB-ShopChest-v1.15.4-SNAPSHOT-813-j25-26.3.jar`.
The installed checksum and embedded metadata match the frozen build above.
The installer used a deployment lock, identified the replaced ShopChest JAR by
its manifest, and backed up build 811 under
`servers/Paper-26.3/plugins-disabled/shopchest-before-build-813-20261117-231706-972776`.
All eight unrelated plugin JARs and the maintained configuration were preserved.

Process, world-lock and port checks confirmed the maintained server was stopped
before and after installation. It was not started. The live server was neither
accessed nor changed. The installation receipt is
`.scratch/menu-chat-privacy-2026-11-17/local-install-813.json`.
