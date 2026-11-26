## Agent skills

### Issue tracker

Issues and specs are tracked in GitHub Issues for `mrfdev/ShopChest`. See `docs/agents/issue-tracker.md`.

### Domain docs

This repository uses a single-context domain-doc layout. See `docs/agents/domain.md`.

### Paper target and release checks

- Read `docs/agents/test-server.md` and `docs/release-readiness.md` before building or deploying.
- Maintain Paper 26.3 build 263 STABLE and API `26.3.build.263-stable`; consult the live
  PaperMC documentation index, official references, and exact-version Javadocs
  before changing the target. Use only verified STABLE builds for development.
- Before compiling, check the latest STABLE build within 26.3 using the
  [Paper freshness preflight](docs/build.md#paper-263-freshness-preflight).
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
- Preserve `servers/Paper-26.2`; only `servers/Paper-26.3` is maintained now.
  Keep both instances, generated artifacts, logs, and database files out of Git.
- The shared test server must stay stopped. Replace only manifest-identified
  ShopChest JARs after local tests, using a deployment lock and recoverable backups.
- Use a fresh disposable server for compatibility verification; do not reuse
  maintained worlds, databases, credentials, or running services.
- For AutoSell integration changes, include the runner's
  `--autosell-dependencies /path/to/1mb-library/plugins` checks against actual
  Core/AutoSell JARs. Keep purchase safety before payment and delivery, use only
  the public manual reward-safety API, and never silently toggle AutoSell off.
  See `docs/verification/autosell-paper-241-2026-11-04.md` for the verified contract.
  The corrected deliverable and fresh checks are recorded in
  `docs/verification/build-798-2026-11-04.md`.
