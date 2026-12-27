# Menu action lore, build 811

Date: 2026-11-17. This local update colors explicit click instructions in warm
gold `#ffd166`, matching 1MB Library's shared `GuiItems` and server-menu button
presentation. Normal lore remains gray and non-italic. The shared
`MenuSession` formatter recognizes `Click`, `Click,`, `Left-click`, `Right-click`
and `Shift-click` instruction prefixes. Existing menu actions and click admission
are unchanged; recognizing a text prefix does not enable another mouse action.

## Build and API verification

The fresh official Paper preflight returned current for Paper **26.3 build 253
STABLE**, API `26.3.build.253-stable`. The live
[Paper documentation index](https://docs.papermc.io/llms.txt),
[Adventure component styling](https://docs.papermc.io/adventure/text/) and the
exact build 253 `ItemMeta` Javadoc artifact were consulted for component lore.

Build 810 was the highest compiled and installed build before this change.
`shopchestBuild` advanced to **811** before the fresh canonical compile:

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
```

All **384 existing automated tests** passed, with zero failures, errors or skips.
No new test suite was added for this presentation-only change.

- Compiler/Gradle: Oracle JDK `25.0.5.0.3`, vendor `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home`.
- Test JVM: Oracle JDK `27.0.1.0.3`, runtime `27.0.1.0.3+1-2`, vendor
  `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home`.
- All 560 main classes, 116 test classes and 17 fixture classes have bytecode
  major **69**, Java 25. JDK discovery remains dynamic, with no patch paths pinned
  in the build configuration.
- Artifact: `1MB-ShopChest-v1.15.4-SNAPSHOT-811-j25-26.3.jar`.
- SHA-256: `b6c9db937e48a625c9c5ec246c70f758a63d898239d53b0d08148c2a3f9e2df1`.

## Disposable runtime and local installation

The existing default disposable Paper suite passed all four phases: first start,
persisted restart, unavailable database and missing economy, each with exit 0
and a clean shutdown. It includes GUI, advertising, CMI, transfer and persistence
checks. No maintained worlds or databases were used. Evidence is
`servers/paper-26.3-stable-td8i52z0/verification.json`; its artifact checksum
matches the frozen build above. Optional copper and AutoSell suites were not
repeated for this text-color-only change; their prior full run is recorded in
[build 810 verification](advertising-build-810-2026-11-16.md).

The exact tested artifact is installed under `servers/Paper-26.3/plugins`.
The installer verified that the maintained server was stopped, held a deployment
lock, backed up build 810, installed by atomic rename and verified the destination
checksum. All eight unrelated plugin JARs and the server configuration were
preserved. The test server stayed stopped and the live server was untouched.

Build logs, preflight metadata, artifact/bytecode evidence and installation
receipts are in `.scratch/menu-action-lore-2026-11-17/`. The receipt
`local-install-811.json` identifies the recoverable backup path and stopped-server
checks. Documentation and release-metadata checks were rerun after this record
was written, without recompiling the frozen artifact. Real-client visual review
of the new color remains for the next user test session.
