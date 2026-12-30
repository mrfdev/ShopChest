# Marketplace Snapshot Export

ShopChest can produce a reviewable website snapshot of the player marketplace:

```text
/shops admin export marketplace
```

The command requires `shopchest.admin.export`. It inspects the current public
catalogue without force-loading chunks, writes both JSON and CSV under
`plugins/ShopChest/exports/marketplace/`, and reports the resulting files to the sender.
Generating an export never publishes it. Staff must review the files and copy
the approved snapshot into the documentation source before deploying the
website.

If a profile changes during capture, ShopChest cancels the export. Wait
for the catalogue refresh and repeat the command. Confirm the new capture
time on both files before reviewing them. Check for later moderation
changes before publication.

## What the Snapshot Means

The website shows the offers found at capture time. Keep the date, time
zone and stock warning visible. A read-only capture shows `UNCHECKED`
for every listing because it does not inspect shop inventories. That label
says nothing about whether the item has sold out.

Players should use `/shops search <item>` in game for a fresher stock check.
The website search may match an owner name, storefront name, canonical material,
or item name from the captured file.

Only eligible, normal shops that sell items to customers in the configured
marketplace world and WorldGuard region are exported. Admin shops, shops that
only buy items from customers, suspended storefronts, malformed records, and
locations outside `/warp shops` are excluded. `GLOBAL` discovery mode does not
broaden the public website export.

Staff can leave `enable-worldguard-integration: false`. WorldGuard itself
must be running. ShopChest reads the configured region at capture time,
even with shop protection disabled. A missing world or region keeps both
previous files intact. Check the capture timestamp before reviewing them.
A verified region can still have no eligible offers. ShopChest checks
candidate locations again after the last batch. If a location no longer
belongs to that region, or the check runs past its time budget, both prior
files stay in place. Retry when the region is stable and the server is quiet.

The export records whether each listing was `IN_STOCK`, `OUT_OF_STOCK`, or
`UNCHECKED` at capture time. An unloaded chunk is `UNCHECKED`; the export does
not load it just to obtain a more favorable answer.

## Public Data Boundary

The optional `variantSummary` uses up to three vanilla enchantment or effect
labels with numeric levels and potion durations, plus an overflow count.
It never reads lore, PDC, nested items or a custom potion name. Validate both
files together with the site importer before reviewing a replacement.

The JSON and CSV contain only the website allowlist:

- captured time, display timezone, ShopChest source version, banner, and
  marketplace label;
- aggregate candidate, published, availability, unavailable, and invalid-row
  counts;
- owner name, optional storefront name, and optional player-written directions;
- canonical material, visible item name, and an optional variant summary;
- configured bundle amount, customer price, and calculated unit price;
- availability at capture and a public location label.

Owner UUIDs, shop IDs, database row numbers, exact coordinates, inventory
contents, balances, token data, moderation state, and private database fields
are not exported. The JSON encoder escapes text for safe embedding, and the CSV
neutralizes spreadsheet formula prefixes.

The artifact schema is currently version `2`, recorded as `schemaVersion` in
JSON and `schema_version` in CSV. The CSV repeats the same aggregate counts on
each listing row; an empty export contains one metadata-only row so
its capture details and zero-listing outcome are still reviewable.

## Review and Publication Workflow

1. Run `/shops admin export marketplace` on the live server at the intended
   capture time.
2. Open both generated files and confirm the banner, timestamp, listing count,
   owner names, directions, prices, and availability labels are suitable for
   public release.
3. Investigate unexpected omissions in game. Check that the timestamps
   advanced before accepting a zero-listing snapshot. In 1.16.2, a failed
   region check leaves the previous pair in place. Never change an
   `UNCHECKED` row to `IN_STOCK` by hand.
4. Replace `docs/catalogue/marketplace-snapshot.json` and
   `docs/catalogue/marketplace-snapshot.csv` with the reviewed pair.
5. Run the documentation repository's validation and build tasks.
6. Deploy the docs site. Keep the dated banner prominent and retain the in-game
   `/shops search` recommendation.

The two files should always come from the same export. Do not publish only one
side of the pair or combine files captured at different times.

## Read-only capture on 29 December 2026

The reviewed files date from 07:21 CET and identify ShopChest
`1.15.4-SNAPSHOT` as their source. That version's export found no candidates
with WorldGuard integration disabled. The capture used the configured marketplace world
and cuboid region to select persisted customer-buy offers in one read-only
transaction. It excluded admin shops, suspended owners and hidden text.
All 30 public owner names matched the server's saved player records and
CMI. Only public names, visible storefront information, base item labels,
quantities and prices went to the offline writer. The installed ShopChest
build produced both files with its usual listing checks and decimal unit
prices. It recorded 417 offers for 273 materials without accessing live stock
or changing discovery settings.
