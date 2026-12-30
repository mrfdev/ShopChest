# Release Readiness and Documentation Freeze

**ShopChest 1.16.2 build 865** went live on 1MoreBlock on
31 December 2026 (CET). The [restart and trade record](verification/shopchest-1162-865-live-2026-12-31.md)
describes the checks performed. The [connected-client follow-up](../TODO.md#connected-client-follow-up)
tracks the remaining coverage. Use the checklist below to review future
releases. Installing a JAR and publishing the central site are separate steps.

## Sources of Truth

Use these files when implementation and prose disagree:

1. `gradle.properties` defines the plugin version, build number, Java targets
   and supported Paper family. The latest Paper 26.4.1 build is resolved during
   the build. `shopchest-build.properties` in the finished JAR records the
   actual Paper build, channel, API and server SHA-256.
2. `plugin/src/main/resources/config.yml` defines every shipped configuration
   key and default.
3. `plugin/src/main/resources/plugin.yml` defines declared permissions and
   their Bukkit defaults.
4. `ShopCommand`, `ShopTabCompleter`, and their handlers define executable
   command syntax and suggestions.
5. `docs/plugin-docs.yml` defines the files imported by the central
   documentation site.
6. The reviewed JSON and CSV under `docs/catalogue/` are a dated marketplace
   snapshot. They are data artifacts, not current-stock documentation.

For a documentation-only review, run
`./gradlew --offline :plugin:verifyDocumentation :plugin:verifyReleaseMetadata --no-build-cache`.
These tasks do not compile the plugin or consume a build number. They enforce
release metadata and documented server runtimes,
complete configuration-key coverage, declared-permission coverage, the canonical
Storefront Profile route, manifest file references, and local Markdown links in
README, TODO, AGENTS, CONTEXT, and `docs/`. A failure is a release blocker, not a
warning to ignore. They also run during the canonical clean build below, which
requires a new build number. Behavior prose, configuration defaults, and
historical verification claims still need review against the implementation
and dated evidence.

## Freeze the Candidate

Begin every new implementation or build task with
`python3 scripts/verification/check-paper-stable.py`. Use the
[26.4.1 freshness workflow](build.md#paper-freshness-preflight).
Resolve any metadata or digest failure before compiling. Never widen the family. The network check reads
official PaperMC metadata and gives no authorization to access a live server.

Complete these steps on one fixed commit:

1. Finish the [Storefront beta test](storefront-beta-test.md), including rapid
   trade and Storefront Display interaction checks with ordinary player
   permissions.
2. Review [commands](commands.md), [configuration](configuration.md),
   [permissions](permissions.md), [integrations](integrations.md), and
   [troubleshooting](troubleshooting.md) against that commit.
3. Increment `shopchestBuild` to the next unused number before compiling, following
   [the build-number rule](build.md). Never reuse a compiled, delivered, or deployed
   number, including after failures. Run
   `./gradlew clean build :plugin:paperSmokeJars --no-build-cache` to check the
   documentation, run the automated suite, and build the shaded jar and isolated fixtures.
   Gradle and compilation use Oracle JDK 25; all test JVMs use Oracle JDK 27.
   The wrapper selects installed JDKs dynamically and validates their vendor and
   major version. Record actual paths and updates using [the build guide](build.md).
4. Record the commit, complete artifact filename, and SHA-256 checksum in the
   release record. Do not rebuild after recording the checksum.
5. Start a disposable Paper 26.4.1 test server with exactly the
   candidate jar on Oracle JDK 27 and the intended live dependencies. Follow the
   [isolated verification instructions](build.md#disposable-paper-integration-tests)
   using only the runner command with the already-frozen artifact; do not repeat
   its build commands after recording the checksum. Stop the server cleanly
   after the final checks. Verify the runtime digest against the candidate.
6. Confirm that `/shops profile ` suggests profile actions and `shopowner`, and
   that player names appear only after `/shops profile shopowner `.
7. Confirm the selected `storefront-discovery.location-scope`. Test the actual
   WorldGuard region when using `MARKETPLACE`; explicitly approve coordinate
   disclosure when using `GLOBAL`.
8. Verify `/shops admin advertise currency status`. Recapture only if the
   authoritative AFK Shrine Token template is missing or intentionally changed.

If code, defaults, permissions, command syntax, release metadata, or imported
files change after this freeze, restart the checklist. Any new plugin compile
requires another build-number increment and a new artifact checksum.

## Controlled Go-Live Order

When a future maintenance window is approved:

1. Freeze trading. Record hashes for the prior JAR, dependency set and server build.
   Close admissions and stop cleanly. Never hot-swap or plugin-manager reload ShopChest.
2. Secure a consistent backup of the JAR, `plugins/ShopChest/`, configured database,
   economy store, player inventories and affected worlds. Include SQLite sidecar files.
   Inspect outstanding holds before moving between versions. Keep the existing settings
   and AFK Shrine Token template. Do not copy fixture settings or replace operator choices.
3. Verify the SHA-256 of the frozen candidate against its dated release record.
   Check existing plugin descriptors and pending updates. Use one
   [update procedure](installation.md#update-procedure), either a direct
   replacement while stopped or a single staged JAR for Paper to install.
   Leave the smoke-test plugins and private verification material on the
   development Mac.
4. Start the server. Confirm one active ShopChest JAR with the tested
   digest, the expected schema and no stale pending replacement. Where
   installed, verify [BlueMap market refreshes](integrations.md#bluemap-market)
   and [private Bolt trades](integrations.md#trading-through-a-private-bolt-lock).
5. Verify search, own and `shopowner` profiles, the clickable Storefront
   Display, advertising status and one controlled trade in each direction.
   Confirm the actual balances and items, the trade journal, history when
   enabled and zero unresolved holds. Keep admissions closed on any mismatch.
6. With separate publishing approval, publish the matching documentation only after the installed artifact passes
   those checks. From the central `1MB-Plugins-Docs` checkout, sync only the
   frozen, clean ShopChest source commit, regenerate, validate, and build:

   ```text
   node scripts/sync-docs.mjs --project shopchest
   npm run docs:generate
   npm run docs:validate
   npm run build
   ```

   Review only the ShopChest namespace diff and confirm its `SYNCED_FROM.md`
   names the recorded source commit with a clean source state. Do not imply
   that an unreleased feature is already live.
7. Export and publish a new marketplace snapshot only when explicitly desired;
   review and replace its JSON and CSV together.

## Trade recovery

The journal uses two prefixed tables and remains independent of the
schema 3 shop creation timestamp. A legacy shop with unknown age keeps
its existing identity and holds. Verify the [upgrade and restore procedure](installation.md#updating)
on matching backups before a rollout.
`trade_receipts` stores a transaction UUID before any money or goods move.
`trade_holds` prevents another journaled operation from reusing those resources.

| Operation | Keys held | What commits together |
| --- | --- | --- |
| Normal `BUY` or `SELL` | Shop ID and both account UUIDs | Completion, optional history row and release of all three holds |
| Admin `BUY` or `SELL` | Shop ID and customer UUID | Completion, optional history row and release of both holds |
| Paid `CREATE` | Site derived from world and block coordinates, owner UUID | Finalization and insertion of the new shop after the verified debit |
| Owner `REFUND` | Shop ID and owner UUID | One conditional deletion and a pending refund obligation before any payout |

A terminal receipt keeps the UUID, outcome, stage and times. Detailed fields are
cleared. `FAILED` means no confirmed movement remains. `REFUNDED` means a verified
refund, including restored inventory where a trade was reversed. `FINALIZED`
means a verified purchase, sale or paid creation. Creation and removal fees
do not appear in buy/sell history. The optional economy log does not control
the journal.

Staff with `shopchest.admin.trade` can inspect a full receipt UUID privately
using `/shops admin trade <reference>`. Capture the state, stage, timestamps
and holds for the incident record. The lookup never changes a receipt,
unlocks an account, pays a refund or schedules a retry. The optional
`/shops admin recent <player|uuid>` history can have gaps and cannot
establish delivery.

A crash or lost callback can leave `PENDING`. An ambiguous balance, refund or
inventory write leaves `REVIEW`. Both hold the affected resources across restarts.
Vault, the world save and the SQL store cannot commit atomically. Never replay a
payment or item delivery based only on the receipt state or on a player report.

1. With the server stopped and a verified independent backup, inspect the affected
   rows privately using the configured prefix. On SQLite, use a read-only connection
   for diagnosis. Correlate timestamps, shop and player UUIDs, the exact product,
   balances, provider logs and saved inventory/stock, including the offhand.
   For `CREATE`, inspect the coordinates, owner and any committed shop row. A
   debit may have succeeded before insertion failed. For `REFUND`, verify the
   original owner's row is gone and whether the provider already credited them.
   A pending refund does not establish that the account is still unpaid.
2. Keep the hold if any outcome is uncertain. Reconcile only the missing leg under
   separate operator approval, then verify both balances and both inventories.
   Save the evidence and exact recovery decision privately. Never grant by name.
3. In a single reviewed database transaction, condition on the **specific UUID**
   and previous `PENDING` or `REVIEW` state. Record the reconciled terminal outcome
   and stage, account for any missing history row exactly once, clear the sensitive
   receipt fields and remove only its corresponding hold keys. Verify exactly one
   receipt and the matching two or three holds from the table above. Roll back the
   database transaction if any precondition differs. This is a manual procedure.
   There is no automatic replay or bulk unlock command.
4. Verify the journal, provider balances, stock, customer items and audit after
   restart. Keep other unresolved holds in place.

## Rollback

Close admissions, stop cleanly and take a second private copy of the failed
state. Inspect outstanding trades **before** allowing an older binary to trade.
The previous binary does not enforce the new holds. If nobody has traded, restore
the previous verified JAR, plugin folder and matched database snapshot together.
If trading occurred, reconcile all effects first. Never restore only one side of
a payment or roll back unrelated player progress. Recheck hashes and the single
active descriptor, start only with separate authorization, verify shop counts,
economy, displays and a controlled round trip, and keep documentation unpublished.
