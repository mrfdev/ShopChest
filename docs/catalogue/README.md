# Marketplace Snapshot Source

The 29 December 2026 capture at 10:28 CET lists 417 customer-buy offers from 30 owners
at `/warp shops`. All 417 have `UNCHECKED` stock. Use `/shops search <item>`
in game for current availability.

ShopChest build 857 exported a consistent copy of the server records on an
isolated Paper instance. The WorldGuard protection hook was off. The named
region still limited the results to the marketplace. No live inventories were read.

Keep `marketplace-snapshot.json` and `marketplace-snapshot.csv` together.
Both come from the same capture and use the ShopChest snapshot writer.
Review the [export and publication checklist](../marketplace-snapshot.md)
before replacing the pair. Keep identifiers, exact coordinates, inventory
contents and private storage fields out of both files.
