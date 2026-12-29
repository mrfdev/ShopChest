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

## What the Snapshot Means

The website shows the offers found at capture time. Keep the date, time
zone and stock warning visible. The 29 December 2026 snapshot at 10:28 CET was exported
by build 857 from an isolated copy of the shop records. All 417 offers show
`UNCHECKED` because the export did not open live inventories. That label
says nothing about whether the item has sold out.

Players should use `/shops search <item>` in game for a fresher stock check.
The website search may match an owner name, storefront name, canonical material,
or item name from the captured file.

Only eligible, normal shops that sell items to customers in the configured
marketplace world and WorldGuard region are exported. Admin shops, shops that
only buy items from customers, suspended storefronts, malformed records, and
locations outside `/warp shops` are excluded. `GLOBAL` discovery mode does not
broaden the public website export.

From ShopChest build 857, staff can leave `enable-worldguard-integration: false`.
WorldGuard itself must be running. The command reads the configured region
(default `shops` in world `general`) at capture time without enabling shop
protection. If it cannot verify that boundary, it stops and keeps both
previous files. Check the capture timestamp before reviewing a pair.

The export records whether each listing was `IN_STOCK`, `OUT_OF_STOCK`, or
`UNCHECKED` at capture time. An unloaded chunk is `UNCHECKED`; the export does
not load it just to obtain a more favorable answer.

## Public Data Boundary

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
3. Investigate unexpected omissions before replacing the previous pair.
   A verified region may have no eligible offers. Check the candidate and
   exclusion counts before publishing an empty result.
   Do not change an `UNCHECKED` row to `IN_STOCK` by hand.
4. Replace `docs/catalogue/marketplace-snapshot.json` and
   `docs/catalogue/marketplace-snapshot.csv` with the reviewed pair.
5. Run the documentation repository's validation and build tasks.
6. Deploy the docs site. Keep the dated banner prominent and retain the in-game
   `/shops search` recommendation.

The two files should always come from the same export. Do not publish only one
side of the pair or combine files captured at different times.

## Build 857 capture on 29 December 2026

At 10:28 CET the standard command ran on an isolated Paper 26.4.1 instance
with the protection hook off and global discovery. The configured WorldGuard
region matched the server boundary. The export included 417 offers for 273
materials from 30 owners. An independent database query confirmed the count.
All listings matched the earlier review except for 119 item display names,
including enchantments and custom labels. The JSON and CSV were reviewed
together. The running game server still used build 820 during this capture.

## Earlier read-only capture on 29 December 2026

On the installed 1.15.4 build, the standard command found no candidates
because WorldGuard integration was disabled. The reviewed capture used the
configured marketplace world and cuboid region to select persisted customer-buy
offers in one read-only transaction. It excluded admin shops, suspended
owners and hidden text.
All 30 public owner names matched the server's saved player records and
CMI. Only public names, visible storefront information, base item labels,
quantities and prices went to the offline writer. The installed ShopChest
build produced both files with its usual listing checks and decimal unit
prices. It recorded 417 offers for 273 materials without accessing live stock
or changing discovery settings.
