## Agent skills

### Issue tracker

Issues and specs are tracked in GitHub Issues for `mrfdev/ShopChest`. See `docs/agents/issue-tracker.md`.

### Domain docs

This repository uses a single-context domain-doc layout. See `docs/agents/domain.md`.

### Paper target and release checks

- Read `docs/agents/test-server.md` and `docs/release-readiness.md` before building or deploying.
- Pin only the Paper 26.4.1 family. Always compile and test against the latest Paper 26.4.1
  build at build time. Do not retain a fixed build number, match a separate project's
  baseline, test obsolete builds, or move to another Minecraft version.
- Begin every implementation or build task with `python3 scripts/verification/check-paper-stable.py`.
  Review the latest build, exact API and server digests using official sources.
  For changes, start with the live PaperMC LLM index and check the relevant
  API, roadmap, deprecations, event rules and configuration defaults.
  The online wrapper resolves the current build again, verifies the Paperclip
  server and embedded API against official Fill and Maven records and records
  only the exact Paper API checksums in Gradle's strict verification metadata.
  Stop on conflicting digests or unverified dependencies. Never use an offline
  fallback for a new compile. See the [build guide](docs/build.md#paper-freshness-preflight).
- Compile plugin and test sources with Oracle JDK 25 and `--release 25`; keep
  Gradle on Oracle JDK 25. Run all automated tests with Oracle JDK 27, including
  forked test JVMs and disposable Paper smoke servers.
- Use `./gradlew clean build :plugin:paperSmokeJars --no-build-cache` as the
  canonical local build. The wrapper resolves installed JDKs on every invocation
  through `scripts/java-toolchains.sh`, using `/usr/libexec/java_home -F -v 25`
  and `/usr/libexec/java_home -F -v 27` on macOS. Validate the actual major
  versions and Oracle vendor before Gradle starts. Explicit installed-home
  overrides are `ONE_MB_BUILD_JAVA_HOME` and `ONE_MB_TEST_JAVA_HOME`.
- Keep compiler and test toolchains explicit, JDK discovery/downloads disabled,
  and conflicting Gradle JVM/toolchain overrides rejected. Do not pin patch
  versions or installation folders. Record selected paths, versions, vendors,
  and Java 25 bytecode in verification evidence; see [the build guide](docs/build.md).
- The maintained server launcher also resolves installed Oracle JDK 27 using
  the disposable runner's validator. Keep it stopped during build verification.
- `gradle.properties` owns release metadata. Increment shopchestBuild before every new plugin compile.
  This includes fixes, features, and deliberate recompiles. Use the next unused
  number above the highest known compiled, delivered, or deployed build, also
  considering the current properties and verification records. Never reuse a
  number or roll it back after a failed build attempt. Read the current number,
  existing artifacts, and verification records for each task; dated examples
  never reserve a number for future work.
- Produce the incremented filename and embedded metadata through a fresh compile,
  never by renaming an older JAR. Testing an already-built artifact does not consume
  another number. Release numbers advance independently of Git commit counts.
  Keep the separate 26.2 archive branch outside the release branch ancestry so it
  consumes no release number.
- Preserve the stopped `servers/Paper-26.2` and `servers/Paper-26.3` archives.
  Keep `servers/Paper-26.4.1` stopped. Do not install anything there without separate
  approval. If authorized later, lock the destination, confirm it is stopped and back up
  only descriptor-identified ShopChest JARs before replacing a tested copy in its `plugins/`.
- Use fresh loopback-only disposable servers for the resolved runtime, with synthetic fixtures
  and licensed local dependency JARs only. Keep worlds, player data, configs, logs,
  credentials and binaries private. No live access, deployment or publishing is implied.
- Preserve the trade journal and UUID holds. Never retry uncertain Vault or inventory
  effects. Run the adversarial trades and interrupted-reservation restart checks on the
  selected runtime. See [trade recovery](docs/release-readiness.md#trade-recovery).
- For AutoSell integration changes, include the runner's
  `--autosell-dependencies /path/to/1mb-library/plugins` checks against actual
  Core/AutoSell JARs. Keep purchase safety before payment and delivery, use only
  the public manual reward-safety API, and never silently toggle AutoSell off.
  See `docs/verification/autosell-paper-241-2026-11-04.md` for the verified contract.
  The corrected deliverable and fresh checks are recorded in
  `docs/verification/build-798-2026-11-04.md`.
