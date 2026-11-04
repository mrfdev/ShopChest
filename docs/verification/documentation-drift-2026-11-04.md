# Documentation consistency, 2026-11-04

Reviewed the documentation against source commit
`561e5376b82581c76a761190f3420803a6fb478a`, the shipped resources, and the
[build 798 verification](build-798-2026-11-04.md). This is a documentation-only
update. The release properties remain `1.15.4-SNAPSHOT`, build 798, Paper 26.3
STABLE build 241, API `26.3.build.241-stable`, Java 25 bytecode, and Oracle JDK 27
for automated tests and disposable servers.

## Corrections

- The player guide now includes unloaded, stock-unchecked offers in its search
  introduction and explains marketplace eligibility for public discovery and
  initial profile creation. Its command list is continuous, and the Storefront
  Display cooldown is identified as a configurable default.
- Player and staff guides now explain CMI worth warnings after saved amount or
  price edits. Source inspection confirmed that edit warnings use the existing
  product and saved terms while the player is online; they do not veto the edit.
- Installation and configuration guidance distinguishes automatic SQLite file
  creation from MySQL database/account provisioning. ShopChest creates tables
  inside the configured MySQL database, not the database itself.
- Active build/server guides now link to build 798 evidence. Earlier records
  retain their original checksums, targets, and results as dated history.
  Removed a stale build-number reservation example and fixed patch-version
  requirements in the backlog. The next build always uses installed JDK
  discovery and the next unused build number.
- Added a documentation-only validation command to the build, README, and
  release guidance so a prose review does not trigger a plugin compile.

## Validation

```bash
./gradlew --offline :plugin:verifyDocumentation :plugin:verifyReleaseMetadata --no-build-cache
git diff --check
```

Both Gradle checks passed. They cover configuration-key coverage, declared
permissions/defaults, the canonical profile route, the exact English AutoSell
warning, manifest references, private-document exclusions, local Markdown links,
release targets, and selected toolchains. A separate comparison of **105 scalar
configuration defaults** in documentation tables found no differences from
`plugin/src/main/resources/config.yml`.

The wrapper selected Oracle `25.0.5.0.3` and Oracle `27.0.1.0.3`, both reporting
`Oracle Corporation`, at the same installed paths recorded for build 798. Logs
are retained under `.scratch/docs-drift-2026-11-04/` and excluded from Git.

The live [Paper documentation index](https://docs.papermc.io/llms.txt) led to the
[Java requirements](https://docs.papermc.io/paper/getting-started/#requirements),
which still specify Java 25 for Paper 26.x. The hosted
[ItemStack Javadocs](https://jd.papermc.io/paper/26.3/org/bukkit/inventory/ItemStack.html)
identify the pinned `26.3.build.241-stable` API. No Paper target changed.

The existing `1MB-ShopChest-v1.15.4-SNAPSHOT-798-j25-26.3.jar` still has SHA-256
`e55456128758c8de990aa0e4a253be9eecf67eddf9d1b97e18390ca428c8d317`, matching the
build 798 record. No plugin compilation, unit/integration test rerun, server
start, deployment, or central documentation-site publication was performed.
The updated player and staff sources remain subject to the existing
[release and publication process](../release-readiness.md).
