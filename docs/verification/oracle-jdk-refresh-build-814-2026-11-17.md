# Oracle JDK refresh, build 814

This rebuild on 2026-11-17 verifies the installed Oracle JDK 25 and 27 updates.
Build 814 was compiled from the existing worktree and its uncommitted changes
based on commit `0056f6684ec9ac7e426395139e9c58453672bed5`. The rebuilt JAR's
entries matched build 813 byte for byte except for the embedded build number.

The official Fill preflight at `2026-11-17T22:35:28.068062Z` confirmed that
Paper **26.3 build 253 STABLE**, API `26.3.build.253-stable`, remained current.
The verified Paper SHA-256 is
`f9df8e19f4bdee97dbded48095391ea69c64342a4e19624db4f5e0d0136dfe0b`.
No Paper target change was needed.

## Build and automated checks

The build-number audit found 813 as the highest prior compiled and installed
candidate. `shopchestBuild` advanced to **814** before the canonical compile:

```bash
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --info
```

The clean build and all **392 Java tests** passed, with zero failures, errors or
skips. The wrapper dynamically selected and validated these installed runtimes:

- Gradle and compilation: Oracle JDK `25.0.5.1`, runtime
  `25.0.5.1+4-LTS-20`, vendor `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.1.jdk/Contents/Home`.
- Test workers and disposable Paper: Oracle JDK `27.0.1.1`, runtime
  `27.0.1.1+4-22`, vendor `Oracle Corporation`, at
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.1.jdk/Contents/Home`.

All 560 plugin classes, 118 test classes and 20 fixture classes have bytecode
major **69**, Java 25.
The 560 plugin classes embedded in the shaded artifact also have major 69.

All **25 Python verification tests** passed. An initial sandboxed run could not
open Gradle's wrapper cache lock under `~/.gradle` and reported two failed
subtests. The same suite passed after rerunning with the required filesystem
access; no source or toolchain fix was needed for that environment restriction.

The resulting artifact is
`1MB-ShopChest-v1.15.4-SNAPSHOT-814-j25-26.3.jar`, SHA-256
`df4a3f0a00cbd1af75538f9f70f9161b6a7c12708130079d5f6027f7361b7a46`.
Its embedded metadata records build 814, Java 25 and the verified Paper target.
Evidence is under `.scratch/oracle-jdk-refresh-2026-11-17/`:
`build-814.log`, `artifact-814.json`, `python-814.log` and
`python-814-unrestricted.log`.

## Runtime verification and local installation

The frozen JAR passed all five disposable Paper phases on Oracle JDK 27. The
healthy phases exercised legacy, modern and legacy CMI chat across full restarts,
with 34, 29 and 34 privacy assertions respectively. Copper shop recovery and
purchase safeguards with the actual 1MB Library Core and AutoSell build 839 JARs
passed in all three phases. The unavailable-database and missing-economy phases
also passed. All five phases shut down cleanly. These checks use synthetic
players. The [connected-client checks](../storefront-beta-test.md#menu-and-client-input)
are separate.

The runtime receipt at `servers/paper-26.3-stable-sla_uy8r/verification.json`
matches the JAR checksum above. The build and documentation checks passed.
Additional logs are `paper-smoke-814.log` and `documentation-814.log` in the
same scratch directory.

At 23:39 CET, the verified JAR was staged in the stopped maintained
`servers/Paper-26.3/plugins` test server. A deployment lock and recoverable backup
protected the prior build 813. The installed copy matches the tested checksum.
The receipt is `.scratch/oracle-jdk-refresh-2026-11-17/local-install-814.json`.
