# ShopChest 1.16.0 and 1.16.1 review · 29 December 2026

Two independent reviews compared `2139cbe...8319877` with the branch
standards and [release roadmap](../../TODO.md#release-roadmap). The
findings refer to the reviewed revision. Follow-up fixes are in `687eb8f`.

## Standards

1. **P2 · Dormant profile disclosure.** `StorefrontProfileCommandHandler`
   passed all inspected rows to the overview and printed a title before
   checking individual rows in the browser. The owner's last shop could
   have fallen outside WorldGuard scope, contrary to the [profile rules](../commands.md#public-discovery-and-profiles).
   Both views now filter the source before rendering. An empty eligible
   set reveals no title, text, directions or counts. The display also
   checks eligibility when it refreshes.
2. **P2 · Conflicting local records.** `StaffLookup` checked online renames
   but could accept Paper's stale name when CMI held a different name for
   the same offline UUID. This violated the project identity rule. The
   lookup now checks the current cached CMI record by UUID. The regression
   covers a prefixed rename and continued access by verified UUID.
3. **P2 · Moderation during export.** `MarketplaceSnapshotExportService`
   checked each listing only when processing that row. A hide or suspension
   during a subsequent batch could leave earlier text in the snapshot.
   [Storefront Suspension](../../CONTEXT.md#language) applies throughout
   capture. An edit now aborts a pending export before writing the pair.
   Owner edits and staff moderation share a per-owner write guard.
4. **Judgment call · Duplicated code.** `ShopMenuAdmin` repeated the
   staff-permission list in `ShopMenuController`. Both entry points now
   use `ShopMenuController.isAdministrator`. Each action still checks its
   own permission.

## Spec

1. **Capacity reporting.** The marketplace checklist requires verified
   room and a separate unchecked-capacity label. `ShopSearchPageReconciler`
   kept rows changing between verified and unchecked without warning.
   `ShopSearchCommandHandler` could show an old zero-room total above a
   verified offer. Totals now say when they were captured. Both transition
   directions warn and preserve order.
2. **Stale reminders.** The reminder checklist excludes unloaded or
   unchecked shops. `LowStockReminders` accumulated counts over several
   ticks. A removed, unloaded or restocked shop could trigger a stale
   notice and cooldown. One combined notice now goes out on the tick of
   the first verified match. The link opens a fresh attention list.
3. **Incomplete exclusion reasons.** Owners need to know why a listing is
   missing. `RuntimePublicCatalogueService` recommended another refresh
   for rows beyond the 20,000-record limit. It now distinguishes the
   truncated ID range from newly created shops. Staff see the omitted count.
4. **Client navigation remains open.** The [input checks](../storefront-beta-test.md#4-exact-item-search)
   require connected keyboard, controller and touch clients. Synthetic
   handlers exercise server actions and inventory protections. They cannot
   establish layout or input behavior on real clients.

The spec review found no clear scope expansion.

Standards had four findings, with dormant profile disclosure among the highest priority. Spec had four findings, with misleading capacity reporting the most consequential.
