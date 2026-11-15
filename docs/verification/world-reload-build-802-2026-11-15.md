# World unload/reload verification, build 802

Date: 2026-11-15. Local candidate only; no live server access, deployment,
configuration changes, reloads, stops, or restarts were performed for this fix.
The operator's replacement live shop was not read or modified.

## Failure and correction

The old display path compared world names before calling `Location.distanceSquared`.
Unloading and reloading a world creates a different `World` object with the same
name and UUID. Paper requires object identity for distance calculations, while
`Location.equals` and `Location.isWorldLoaded` delegate to world equality rather
than checking the exact world instance. The retained shop location could cause the identical-name
`Cannot measure distance between minecraft:santa and minecraft:santa` exception.

Build 802 retires a world's in-memory shop entries, transient displays, cached
viewer positions, and pending chunk batch entries on uncancelled world unload.
It preserves persistent shop rows and owner counts. World load schedules fresh
hydration of loaded chunks. Chunk unload within the same world still retains
shop membership and restores its displays normally.

Shop lookup, both distance paths, cached viewer positions, and queued world
refreshes now distinguish world instances. Chunk queries retain their original
world identity and reject callbacks crossing an unload/reload, including rows
rehydrated by name onto the replacement world. Unaffected worlds in mixed batches
continue to load.

## Artifact and installed toolchains

- Artifact: `1MB-ShopChest-v1.15.4-SNAPSHOT-802-j25-26.3.jar`.
- SHA-256: `6e31da8f31c2ffe7fc0babe866fa2d4dac76e15a54940b26301aebe7af7b0641`.
- Maintained target: Paper 26.3 build 241 STABLE, API `26.3.build.241-stable`.
- Gradle 9.4.1 launcher/daemon and compiler: Oracle JDK `25.0.5.0.3`,
  `/Library/Java/JavaVirtualMachines/jdk-25.0.5.0.3.jdk/Contents/Home`.
- Gradle test worker and disposable Paper JVM: Oracle JDK `27.0.1.0.3+1-2`,
  `/Library/Java/JavaVirtualMachines/jdk-27.0.1.0.3.jdk/Contents/Home`.
- Both vendors: `Oracle Corporation`. Paths were discovered and validated on
  each invocation, not added as build configuration.
- All 511 plugin, 108 test, and 14 fixture classes had class-file major
  69 (Java 25). Embedded metadata reports build 802 and the pinned Paper target.

## Automated evidence

The focused regression command reproduced the exact distance exception in both
display modes before the production changes:

```sh
./gradlew :plugin:test --tests de.epiceric.shopchest.utils.ShopWorldLifecycleTest --no-build-cache --offline
```

The expanded 10-case lifecycle suite covers same-name/same-UUID world instances,
real queued updates, unchanged viewer coordinates across world replacement,
cancelled unload, double-chest membership cleanup, unrelated worlds, delayed
callbacks, absent worlds/chunks, ordinary chunk recovery, and pending batches.

```sh
./gradlew clean build :plugin:paperSmokeJars --no-build-cache --offline --info
python3 -B -m unittest discover -s scripts/verification -p 'test_*.py' -v
```

Results: all 343 Gradle tests passed, with no failures, errors, or skips; all
12 Python toolchain/runner tests passed. The clean build also passed release
metadata and documentation checks. Logs are under the ignored
`.scratch/world-reload-2026-11-15/` directory.

Build-number history: 799 stopped before Gradle could obtain its sandboxed cache
lock; 800 recorded the failing regression; 801 compiled the initial fix and
exposed a Mockito setup error, then passed after the test-only correction; 802
is the clean candidate. No earlier number was reused or rolled back.

## Disposable Paper verification

```sh
python3 scripts/verification/run-paper-stable-smoke.py \
  --paper-jar servers/Paper-26.3/Paper-26.3-241.jar \
  --dependencies servers/Paper-26.3/plugins \
  --copper-lifecycle
```

The complete suite passed on the fresh loopback-only instance
`servers/paper-26.3-stable-38_pmq27` (port 53571). All four runs exited 0:
initial startup, persisted-state restart, unavailable database, and missing
economy. The healthy runs had no unexpected errors; all runs shut down cleanly.
SQLite integrity and the broader suite's original shop rows remained intact.
Machine-readable evidence is that instance's `verification.json`; the summary
is `.scratch/world-reload-2026-11-15/paper-smoke-802-rerun.log`.

Each healthy run passed 186 world-lifecycle assertions: two real world reloads,
one cancelled unload, two delayed callbacks, preserved shop identity/terms/stock
and entire database row, both text/item visibility modes, one shop registration,
and exactly one text/item display pair. This gives four successful world reloads
across startup and restart. The admin minecart shop used an oxidized copper chest
at `(2, -32, 211)` in a fresh, uniquely named world. Existing copper transitions,
chunk recovery, transfer protection, CMI/Vault checks, and dependency reloads
also passed.

The first run stopped cleanly after finding a
fixture viewer outside the configured two-block text range. The corrected
fixture places the viewer within range and facing the chest, and asserts text
and item visibility in both modes. Only the fixture was recompiled, explicitly
excluding `:plugin:compileJava`; the build 802 plugin artifact stayed frozen.
Its SHA-256 was rechecked after the complete suite.

## API references and limits

Reviewed the live [Paper documentation index](https://docs.papermc.io/llms.txt),
[scheduler guidance](https://docs.papermc.io/paper/dev/scheduler/),
[world unload event contract](https://jd.papermc.io/paper/26.3/org/bukkit/event/world/WorldUnloadEvent.html),
and [Location contract](https://jd.papermc.io/paper/26.3/org/bukkit/Location.html).
The public Javadoc pages are rolling within 26.3; exact build 241 API bytecode
was inspected locally with `javap` to confirm equality, loaded-world, distance,
and cancellation behavior. The exact server's `CraftWorld.equals` bytecode was
also checked. Evidence: `paper-241-api-javap.txt` and
`paper-241-world-equality.txt` in the scratch directory above.

The Paper tests use real worlds, blocks, SQLite, and display entities, with a
synthetic player boundary. They do not verify a connected client's rendering or
Multiverse's command routing. No live data, credentials, worlds, or databases
were copied. Maintained and shared local servers were left stopped.
