## Agent skills

### Issue tracker

Issues and specs are tracked in GitHub Issues for `mrfdev/ShopChest`. See `docs/agents/issue-tracker.md`.

### Domain docs

This repository uses a single-context domain-doc layout. See `docs/agents/domain.md`.

### Paper target and release checks

- Read `docs/agents/test-server.md` and `docs/release-readiness.md` before building or deploying.
- Maintain Paper 26.3 build 207 STABLE and API `26.3.build.207-stable`; consult the live
  PaperMC documentation index, official references, and exact-version Javadocs
  before changing the target. Use only verified STABLE builds for development.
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
- `gradle.properties` owns release metadata. Build 797 is reserved for
  `1.15.4-SNAPSHOT`; reuse it after failures. Release numbers advance independently
  of Git commit counts and must never regress below the committed build. Keep the
  separate 26.2 archive branch outside the release branch ancestry so it consumes
  no release number.
- Preserve `servers/Paper-26.2`; only `servers/Paper-26.3` is maintained now.
  Keep both instances, generated artifacts, logs, and database files out of Git.
- The shared test server must stay stopped. Replace only manifest-identified
  ShopChest JARs after local tests, using a deployment lock and recoverable backups.
- Use a fresh disposable server for compatibility verification; do not reuse
  maintained worlds, databases, credentials, or running services.
