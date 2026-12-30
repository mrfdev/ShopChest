# Troubleshooting

## Plugin Disables During Startup

Check the first ShopChest error in `logs/latest.log`.

- `Could not find plugin "Vault"`: install a compatible Vault jar.
- `Could not find any Vault economy dependency`: install and enable an economy provider; Vault by itself does not hold balances.
- Database connection failure: verify SQLite file access or MySQL host, port, database, credentials, and network access.
- Unsupported server/platform: verify the isolated candidate on Paper 26.4.1.
- `UnsupportedClassVersionError`: check the Java executable used by the launcher.
  ShopChest bytecode requires Java 25 or newer; this project's test runtime is Oracle JDK 27.

## Shop creation stops at the review screen

Hold the original item and check the bundle amount, the two offers and the
available shop slots. At least one price must be greater than zero. If the
creation fee changes, review the new amount before choosing a container.
A draft does not charge you. Wait for the saved-shop message before stocking it.

To sell or buy shulker boxes through a normal shop, use a chest or barrel.
A shulker box cannot hold another shulker box, even when both are empty.
For an older incompatible shop, keep the product and move to a supported
container by removing and recreating the shop. Check the fee and refund
policy first.

## A staff setting did not change

Wait for the save confirmation and follow the reload or restart instruction
in chat. If an external edit was detected, review `config.yml` and reload
before retrying. For a rejected value, check the
[editable settings and ranges](configuration.md#editing-settings-in-game).
Database connection settings require a clean restart.

## Trade in Progress or Under Review

A confirmed trade waits for its database reservation. Rapid duplicate clicks cannot
queue a second payment. If a pending-trade warning persists after restart, preserve
the transaction UUID and contact staff. Keep the shop closed until staff compare
the exact item, stock, both balances and any provider logs. Do not pay again,
reissue stock, delete holds or downgrade the plugin to clear the warning.

The same safeguard applies to paid creation and refunds. If the owner saw a
debit without a saved shop, or a shop disappeared without its expected refund,
keep the receipt UUID. Staff should compare the exact location, ownership,
stored row and provider records before taking any corrective action.
Use the Trade recovery procedure in the private ShopChest release guide.

ShopChest rechecks whether the viewer owns the shop or has `shopchest.openOther`
on every click and drag. A newly registered shop, a pending transaction or
a permission change can block access even with the inventory open. Close the
view, check the permission and any unresolved transaction, then reopen the shop.

## Shop Creation Does Not Finish

After `/shops create`, the player must click a supported container within 15 seconds. Confirm that:

- The player is holding the intended item.
- The amount is positive and at least one price is above zero.
- The price respects decimal, minimum, maximum, and buy-versus-sell settings.
- The item is not blacklisted or disallowed because it is damaged.
- The player has available shop slots and enough money for the creation fee.
- Every block occupied by the container has air directly above it and is not already a shop.
- A protection integration did not deny the location.
- If Bolt reports a magical spell, check the [private stock requirements](integrations.md#trading-through-a-private-bolt-lock).
  Check both halves, the vendor UUID, any pending lock command and the
  ShopChest startup message for Bolt 1.2.37. Keep the lock in place.

Start with `/shops debug` and copy its support report. This snapshot does
not require verbose logging and excludes credentials, filesystem paths, player
names, world names, and individual shop locations. Enable `enable-debug-log`
and restart only when the snapshot is insufficient; `debug.txt` can grow
quickly.

If the optional Creative item selector closes but a game mode plugin vetoes
restoration, ShopChest keeps the interaction guard and retries on the next
tick. A continuing veto can disconnect the player. Resolve the game mode
conflict before asking the player to reconnect. ShopChest checks its own
`shopchest:selector_origin` marker on join and removes it after restoration.
Avoid manually deleting the marker while a player remains in temporary Creative.

## Hologram or Product Name Is Wrong

Run `/shops reload` after editing `hologram-format.yml` or language files.
Vanilla names normally come from the runtime item's Paper translation key and
are localized by the Minecraft client. `lang/items-<locale>.lang` is only an
optional administrator override layer; a missing entry is expected and does
not mean the item is unsupported. Custom and renamed items keep their own
display name.

Run `/shops debug` and inspect `Item naming`. Runtime translation-key
coverage should match the total runtime item count. The report also identifies
invalid overrides, while known failure values such as `ERROR`, `unknown item`,
and `not configured` are ignored instead of reaching a hologram. A
`craftDelegate` exception indicates an outdated jar, so remove duplicate jars
and confirm the installed version with `/shops info`.

Use `/shops config set hologram-lift 0.35` to test a higher hologram position live. The default is `0.25`. Adjust in small increments, then keep the final value in `config.yml`.

Use `/shops config set hologram-text-scale 0.50` to resize loaded holograms
without restarting. The supported range is `0.50` through `1.25`; smaller
values help distinguish neighboring shops, while the default remains readily
legible.

Blue entity outlines or direction lines are normally the client's entity-hitbox debug view. Toggle Minecraft's hitbox display off before treating those lines as a ShopChest rendering fault.

## Shop Exists but Cannot Trade

- Right-click buys and left-click sells by default; `invert-mouse-buttons` swaps them.
- Creative-mode trading is blocked.
- The relevant price may be `0`, which disables that direction.
- The buyer may lack funds or inventory space.
- A normal shop may lack stock, container space, or vendor funds.
- The player may lack `shopchest.buy` or `shopchest.sell`.
- A WorldGuard, PlotSquared, BentoBox, Towny, island, or claim rule may deny use.
- When confirmation is enabled, repeat the same click within 60 seconds. Changing direction, terms, product, or normal-versus-stack mode prompts again.

### 1MB AutoSell Blocks Buying

From build 798, ShopChest checks 1MB Library AutoSell before charging for a
purchase or moving items. When AutoSell is on, the message tells the player to
run `/autosell toggle` to turn it off first. Confirm the off message, then retry
the shop. Normal/admin shops and bundle/stack purchases use the same check;
selling to shops remains available.

A message that AutoSell is finishing a change means its save or sale is still
pending. Wait and retry without toggling AutoSell back on. Nothing was spent,
and ShopChest does not queue a purchase for automatic completion.

If the safety check cannot be completed, staff should check that the enabled
1MB AutoSell version exposes the compatible public reward-safety API. Purchases
stay blocked until the check succeeds. There is no bypass permission or config
switch. See [the integration reference](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/integrations/#1mb-library-autosell).

## Search or a Storefront Is Missing a Shop

Open the individual shop from **My shops** to read its discovery status.
Check the direction and prices with `/shops inspect`. A plain search finds
normal shops selling to customers. Use `/shops search sell diamond` to
find shops paying customers for diamonds. Check for at least one full
bundle of stock or matching room. Admin shops stay out of public search.

With the default `MARKETPLACE` scope, confirm that the shop is in the exact
configured world and inside the exact WorldGuard region ID. The default is
world `general`, region `shops`. Discovery fails closed if WorldGuard is absent
or the lookup fails. A staff-suspended storefront is excluded from profiles,
search, advertising, and export; hiding only its text should leave eligible
listings visible.

Material keys such as `stone_bricks` or `minecraft:stone_bricks` include
variants. Try `/shops search held` for the exact sample in your hand.
Loaded shops check the configured variant and full bundle amount.
`STOCK UNCHECKED` and `CAPACITY UNCHECKED` mean that a chunk needed
for inspection is unloaded. Visit the location, then repeat the search
for fresh totals. The original totals stay fixed while paging. A row can
change when a container loads or become unavailable and disappear.

The public catalogue warms up in bounded batches after startup or reload. If
the command says it is warming, wait briefly and retry. Shop create/remove and
profile moderation request a refresh; the periodic refresh also reconciles
persisted changes. Check `/shops debug status` for readiness, last refresh,
WorldGuard availability and truncation. The catalogue processes the first
20,000 stored shops in ID order. A refresh alone cannot include a shop
beyond that limit. Review the dry-run audit before planning maintenance.

## Statistics or Reminders Are Missing

Check `shopchest.recent` for financial access and `enable-economy-log`
for new history. Earlier gaps cannot be reconstructed by enabling logging.
The owner view includes only recorded customer trades at normal shops.
Compare a single shop's history for the same dates in server time. Staff
can use `/shops admin recent <player|uuid>` for personal purchases too.
For a disputed payment, use `/shops admin trade <reference>` and keep
the receipt and holds private. Follow the recovery procedure before
taking any action.

## Reviewing Two Shop IDs on One Container

One double chest normally has one saved ID. Both halves open the same
shop. Two shops can sell the same item from separate adjacent containers.
Identical products or adjacent coordinates alone are insufficient evidence
for removal.

1. Leave both blocks, the lock and the stock in place. Compare `/shops inspect`
   on both sides with `/shops admin audit state:stale` while nearby. Record
   the IDs and owner UUID privately. Unloaded locations remain unchecked.
2. Avoid `/shops remove` or recreating a listing to clear a conflict.
   Removal can target the trading shop and may trigger a fee refund.
   Even the active ID can change on restart.
3. Before any authorized repair, stop the server cleanly. Preserve matching
   database, plugin, world and protection backups. Check the current owner,
   exact product, terms, transactions, featured listings and holds for both
   IDs. Pause for review if ownership, references or terms disagree.
4. Rehearse any approved record retirement on a copy. Require exactly one
   intended change, an unchanged survivor and intact history. Check both
   halves, stock, owner dashboard and protections after restart. Keep the
   rollback copy until verification is complete.

From build 865, free and paid creation check the saved location before
a fee, including both halves during chunk loading. Existing rows remain
available for staff review.

## An Owner Gets One Reminder or Sees Different Stock Counts

1. Compare the shop ID in the notice or menu with `/shops inspect` at the
   container. Two saved IDs can point to the same block. A paper icon
   marked **Record conflict** identifies the inactive row. The menu shows
   the active ID only when both belong to the same owner. Staff can check
   `/shops admin audit state:stale` while the area is loaded. The active ID
   can change after a restart. Preserve both records until staff have
   [reviewed ownership, history and any holds](#reviewing-two-shop-ids-on-one-container).
2. Open `/shops menu attention` and use **Refresh** near the shops.
   Unloaded chunks are unchecked. A partial bundle can look stocked
   while holding too few matching items for one purchase. For example,
   63 matching blocks cannot fill an order for 64.
3. Check `enable-vendor-messages`, `owner-dashboard.low-stock-reminders`
   and the per-owner cooldown (60 minutes by default). A reminder
   identifies one shop and links to the list. Reconnecting during the
   cooldown does not produce a message for each remaining shop.
4. After login, allow about five seconds for the initial check. If no
   notice was sent, a later natural shop load can trigger another check
   while the owner is online. Silence tells you nothing about unloaded
   shops. Blocked, held and inactive shops cannot trigger the reminder.

## Storefront Profile Text Is Rejected

Use one line of plain text and remain within the field limit: name 32,
advertisement 80, description 180, and location 120 characters. ShopChest
rejects legacy color codes, MiniMessage tags, URLs, placeholders, newlines,
control characters, hidden formatting characters, and private-use characters.
A player also needs at least one normal shop before publishing profile text.

Use `/shops profile clear <field>` to remove one field. If players see that the
text is hidden or the storefront is unavailable, trusted staff should inspect
the moderation state and use `/shops admin storefront <player> show` or
`unsuspend` only after review.

## Storefront Display Is Missing or Cannot Be Placed

Run `/shops profile display status` first. Placement requires the public
catalogue to be ready, at least one eligible normal shop, an Ender Chest the
player is allowed to interact with, and air directly above it. The 15-second
selection accepts a right-click in the main hand. Another ShopChest selection
must be finished first.

Each owner has a hard limit of one Storefront Display, and each Ender Chest can
anchor only one display. Remove the old record with
`/shops profile display remove` before moving it. Trusted staff can use
`/shops admin storefront <player> display remove` when the owner cannot.

The anchor persists without force-loading its world or chunk. Its TextDisplay
is intentionally absent while the chunk or world is unloaded, the storefront
is suspended, or the block above is obstructed. It returns when the chunk loads,
the storefront is unsuspended, or the obstruction is removed. If the Ender
Chest itself was removed while the plugin was offline, loading that chunk
cleans up the stale anchor and releases the player's allowance.

The rotating End Crystal item is intentionally visible only inside
`storefront-display.icon.view-distance`; orbit particles begin inside
`storefront-display.particles.radius` and become denser closer to the chest.
They can be adjusted independently from ordinary shop holograms while the
server is running:

```text
/shops config set storefront-display.panel.width 260
/shops config set storefront-display.panel.vertical-offset -0.15
/shops config set storefront-display.interaction.enabled true
/shops config set storefront-display.interaction.cooldown-milliseconds 3000
/shops config set storefront-display.icon.vertical-offset -0.35
/shops config set storefront-display.icon.height 2.55
/shops config set storefront-display.icon.view-distance 24
/shops config set storefront-display.particles.radius 8
/shops config set storefront-display.particles.particle minecraft:dust
/shops config set storefront-display.particles.color #42D6C7
/shops config set storefront-display.particles.size 0.75
/shops config set storefront-display.particles.count 6
```

Use `storefront-display.icon.enabled false` or
`storefront-display.particles.enabled false` to disable either layer. Do not
change the shared `hologram-panel-width` or `hologram-lift` to resize or move
this special display. Use `panel.width` and the panel and icon
`vertical-offset` settings above; negative offsets lower only the Storefront
Display. Use `icon.height` when changing the gap between the panel and landmark.

If the visible panel does not open a profile when right-clicked, confirm
`storefront-display.interaction.enabled` is `true` and that the viewer has
`shopchest.profile`. The invisible hitbox follows the panel's current width,
scale, line count, vertical offset, chunk lifecycle, and suspension state. It
does not require CMI or a separate hologram plugin.

## Advertising Purchase or Queue Problems

Run `/shops admin advertise currency status` first. If no authoritative token
is captured, every purchase fails closed. To set it up, obtain one genuine AFK
Shrine Token through the real `/afkshrine` flow, hold it in the main hand, and
run `/shops admin advertise currency capture`. Capture does not consume the
held setup item.

A pass purchase accepts only inventory storage stacks whose amount-normalized
ItemStack is similar to the complete capture. Material, display name, lore, or
custom-model data alone are not enough. Plain or renamed dyes and copied
lookalikes should be rejected. If the token format intentionally changed, run
`currency clear`, capture the new genuine token, and recheck status. Do not edit
`advertising-currency.yml` by hand.

The clickable purchase confirmation expires after 60 seconds and executes at
most once. Preview `/shops advertise pass` again after expiry. Passes do not
stack; `/shops advertise status` reports the current pass, unreserved uses,
saved credits, offline preference, owner cooldown, and open request.

An advertisement needs at least one Featured Listing. Find an owned shop ID in
`/shops list`, then use `/shops profile featured add <shop-id>`. The first
featured shop must be a normal customer-buy offer and have one complete exact
bundle in stock both at preview and dispatch. A later stock problem parks the
request; the owner cooldown, global cooldown, and older eligible requests can
also delay it. With defaults, dispatch needs at least 16 players online and at
least half confirmed non-AFK by CMI, rounded up: 8 active at 16 online, 9 at 17.
An unavailable CMI provider or unknown AFK state postpones dispatch. Status
shows the current audience and active-player requirement. The owner must also
be online unless they enable **Allow ads while offline** in the menu or run
`/shops advertise offline on`. This saved preference never bypasses audience,
stock, or cooldown checks; `offline off` restores the owner-online requirement.
Use `/shops advertise cancel` to close a waiting request and return its reserved
use.

The default seven-day pass deadline also applies to queued requests. At expiry,
unused broadcasts become saved credits exactly once and the queue reservation
is released. A pass with one of three broadcasts used returns two credits.
Credits do not expire while saved. `/shops advertise credits` previews a new
seven-day window using up to three saved credits with default terms; it spends
only that allowance, keeps extra credits saved, and charges no tokens. The
confirmation rejects a changed credit balance, so open a fresh preview if
another settlement or action changed it. Renewal preserves the owner cooldown.

If a claim is withheld before sending because eligibility changed, its use is
returned as one credit. An interrupted delivery left in `CLAIMED` for at least
five minutes is also credited once and closed as `UNDELIVERED`; it is never
automatically broadcast again. A crash after players saw the message but before
the database acknowledged it can therefore grant one courtesy credit. Check the
saved balance and request state before considering manual compensation.

Existing configurations retain an explicit audience minimum, including the old
value `6`. The new default does not overwrite it. For the eventual live upgrade,
staff must deliberately set `advertising.minimum-online-players: 16`; perform
that change only during the separately authorized live rollout.

If pass persistence fails after tokens are removed, ShopChest attempts to
restore the exact removed stacks before unlocking the inventory. A warning that
manual recovery is required means the inventory changed in conflict with that
rollback. Preserve logs and the player's UUID, stop repeated purchases, and
restore only after comparing the transaction and pass records.

## Marketplace Website Snapshot Looks Stale

The website catalogue is intentionally historical. Its banner and timestamp
state when staff captured it, and it does not query the live Minecraft server.
Players should use `/shops search` for a fresher in-game check.

Staff can generate a new review pair with
`/shops admin export marketplace`. The command does not publish anything.
If you see `Cannot verify /warp shops`, check that WorldGuard is running,
`storefront-discovery.marketplace-world` is loaded and
`storefront-discovery.marketplace-region` names a region in that world.
From build 857, you can leave `enable-worldguard-integration: false`.
The previous files stay in place after a failed lookup. Confirm that the
capture time changed after retrying.

Review both files in `plugins/ShopChest/exports/marketplace/`, then replace the JSON and CSV
sources together and run the docs validation/build. See
[Marketplace Snapshot Export](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/marketplace-snapshot/) for the full public-data
boundary and checklist.

## Database and World Problems

Keep `remove-shop-on-error: false` while recovering temporarily unavailable worlds or blocked containers; otherwise failed records may be deleted. Stop the server before moving databases. ShopChest migrates known legacy schemas but does not transfer data between SQLite and MySQL automatically.

Run `/shops admin audit` for a read-only view of malformed records, unavailable
worlds (missing or unloaded), missing or unsupported containers, blocked
display space, and conflict/stale candidates. A persisted record that is not
active in the loaded runtime is an advisory candidate for investigation, never
proof that it is safe to delete.

Invoking the audit without a page number builds a fresh, immutable report.
Pagination reuses the completed snapshot for up to 60 seconds. Only one audit
build runs globally at a time; database and non-Bukkit processing stay off the
server thread, while Bukkit inspection and report finalization are spread
across bounded batches. The audit does not load chunks, modify records, or
invoke the normal shop-loading cleanup path. Unloaded locations remain
unchecked. Rerun it after ordinary chunk loading or concurrent shop changes
have finished when a fresh view is needed.

Audit rows include staff-sensitive owner UUIDs, world names, and exact
coordinates. Review and redact them before sharing. Use `/shops debug` when a
privacy-filtered support report is needed.

For a report, run `/shops debug`, click **Copy full support report**, and
include the result with exact reproduction steps and the complete first
exception with its `Caused by` chain. Console can run the same command and gets
the full report as plain text. Never publish database passwords or verbose
debug logs without reviewing them first.
