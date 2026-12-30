# Commands

The main command is created from `main-command-name` in `config.yml`; its default is `/shops`. It is registered dynamically rather than declared in `plugin.yml`.

## Player Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/shops` | Opens the player's shop dashboard. Console senders receive the command index. | None |
| `/shops menu dashboard` | Shows shop health, restock needs, and summaries for today, 7 days and 30 days. | `shopchest.recent` for financial details |
| `/shops menu attention` | Lists shops short of a full bundle first, followed by low stock, other issues and inactive records. | None |
| `/shops menu` | Opens details for the shop in sight, or the dashboard when no shop is targeted. | None; each action retains its existing permission and ownership checks |
| `/shops help` | Shows the permission-aware command index in chat. | None |
| `/shops info` | Shows a short introduction, numbered shop-creation instructions, installed version, clickable shop-health shortcut, and player-guide link. | None |
| `/shops create` | Opens guided normal-shop creation. Hold a sample, set the bundle and prices, review the fee and choose a container. | The same directional and material checks as the full command |
| `/shops create <amount> <buy-price> <sell-price> [normal]` | Selects the held product and starts a 15-second supported-container selection. A `0` price disables that trade direction. | `shopchest.create`, or the applicable directional/material permissions |
| `/shops edit <amount\|buy\|sell> <value>` | Starts a 15-second selection and changes one setting on a shop owned by the player. A price of `0` disables that direction. | The creation permissions required by the resulting trade directions and material |
| `/shops edit holograms <reset\|faceme\|north\|south\|east\|west>` | Starts a 15-second selection and changes the fixed text panel and rotating icon orientation together. | The same ownership and admin-shop rules as other edits |
| `/shops limits` | Shows used slots and the effective normal-shop limit. | None |
| `/shops list [page]` | Lists every shop owned by the player using compact rows and a whole-list health summary. Hover a row for prices, stock, type, world, and coordinates. Shop rows do not teleport the player. | None |
| `/shops recent [page]` | Shows recent purchases and sales made by the player, plus trades completed at the player's normal shops. Each page includes money earned, spent, and net change. | `shopchest.recent` (granted by default) |
| `/shops search [buy\|sell] <item\|held\|category:all> [filters] [page]` | Compare public offers to buy or sell. Four shops per page, verified offers first. | `shopchest.search` (granted by default) |
| `/shops profile [shops [page]]` | Shows the player's own public Storefront Profile, or browses its scoped shops four per page. | `shopchest.profile` (granted by default) |
| `/shops profile shopowner <player\|uuid> [shops [page]]` | Shows another shop owner's public Storefront Profile, or browses that storefront's scoped shops. Player names are suggested only after `shopowner`. | `shopchest.profile` (granted by default) |
| `/shops profile set <name\|advertisement\|description\|location> <text>` | Sets one plain-text field on the player's own profile. The internal aliases `tagline` and `directions` are also accepted. | `shopchest.profile` (granted by default) |
| `/shops profile clear <field>` | Clears one field without changing shop records or the remaining profile fields. | `shopchest.profile` (granted by default) |
| `/shops profile featured <add\|remove\|primary> <shop-id>` | Add or remove an eligible owned shop, or make an existing selection primary. Up to three may be selected. | `shopchest.profile` (granted by default) |
| `/shops profile featured clear` | Clears all Featured Listings. | `shopchest.profile` (granted by default) |
| `/shops profile display [status]` | Shows whether the player owns a Storefront Display and reports its anchor and current visible state. | `shopchest.profile` (granted by default) |
| `/shops profile display create` | Starts a 15-second Ender Chest selection for the player's single persistent Storefront Display. | `shopchest.profile` (granted by default) |
| `/shops profile display remove` | Removes the player's display record and text entity without changing or removing its Ender Chest. | `shopchest.profile` (granted by default) |
| `/shops advertise` | Shows Advertising Pass state and previews a pass purchase or the next storefront advertisement. | `shopchest.advertise` (granted by default) |
| `/shops advertise pass` | Previews the configured exact-token cost and creates a one-use 60-second purchase confirmation. | `shopchest.advertise` (granted by default) |
| `/shops advertise status` | Shows pass expiry, unreserved broadcasts, owner cooldown, and open queue request. | `shopchest.advertise` (granted by default) |
| `/shops advertise cancel` | Cancels the player's waiting request and returns its reserved broadcast to the pass. | `shopchest.advertise` (granted by default) |
| `/shops advertise credits` | Previews using saved unused broadcasts in a fresh pass window, without another token charge. | `shopchest.advertise` (granted by default) |
| `/shops advertise offline <on\|off>` | Saves whether ads may run while the owner is offline. Defaults to `off`. | `shopchest.advertise` (granted by default) |
| `/shops inspect` | Immediately inspects the shop in sight; otherwise starts a 15-second selection. Owners and staff see its unique ID. | None |
| `/shops info shop` | Compatibility alias for `/shops inspect`. | None |
| `/shops open` | Starts a 15-second selection to open a shop container. Owners need no extra permission. | `shopchest.openOther` for another player's shop |
| `/shops remove` | Starts a 15-second selection to remove a shop. Owners need no extra permission. | Elevated permissions apply to other players' and admin shops |

Creation arguments are the number of items per normal trade, the price paid by a buyer, and the price paid to a seller. Prices may be decimal values when enabled. The command validates configured price floors, ceilings, blacklist entries, broken-item policy, shop limit, and creation funds before asking for a supported-container click.

Editing applies the same amount, price, decimal, direction, material-permission,
blacklist, broken-item, configured price-bound, and buy-versus-sell checks to
the complete resulting shop. It persists all three terms in one database update
before changing the live shop or hologram. A failed update
leaves the previous terms active. Editing does not charge a creation fee,
consume another shop slot, or change the product, owner, container, or shop
type. Players can edit only their own shops; editing an owned admin shop also
requires `shopchest.create.admin`.

For normal shops, optional CMI worth warnings run after a successful amount or
price edit while the player is still online. They use the saved terms and
existing product and never reject or undo the edit.

For display orientation, `faceme` selects the side where the player is standing
when the shop is clicked. `north`, `south`, `east`, and `west` set an exact
fixed direction. `reset` removes the shop override and resumes the container's
automatic facing. The override is stored on every block in the shop container,
so double-chest settings survive restarts without changing the chest blocks.

Help output and top-level tab completion use the same visibility rules. Player-only commands are omitted for console senders, and staff commands appear only when the sender has their required permission. Staff help lines include the relevant permission node.

## Public Discovery and Profiles

`/shops search` accepts a canonical vanilla base item with spaces, underscores,
or an optional `minecraft:` prefix. For example, `stone bricks`,
`stone_bricks`, and `minecraft:stone_bricks` resolve to the same material. The
parser tries the complete item name before treating a final positive number as
a page, so numbered material names remain usable.

The default is `buy`. Use `sell` to find a shop that pays the customer.
Material suggestions come from the selected direction and require explicit
selection. `held` compares the main-hand sample (or off hand when empty)
including its components. Keep the sample while turning pages. Categories are
`category:all`, `category:blocks`, `category:gear`, `category:food`,
`category:books`, `category:potions` and `category:other`.

Append `enchant:<key>[:level]` or `effect:<key>[:level]` to a material or
category. Use vanilla keys such as `sharpness` or `fire_resistance`. Omit
the level for any level. `duration:<seconds>` requires a matching effect
lasting at least that long. The optional page number goes last.

```text
/shops search sell diamond
/shops search buy held
/shops search category:books enchant:mending
/shops search sell potion effect:speed:2 duration:60
```

Only scoped normal offers in the requested direction qualify. Verified
complete bundles or room appear first. Unloaded shops show `STOCK UNCHECKED`
or `CAPACITY UNCHECKED`. Full and out-of-stock offers are counted separately.
A sale quote does not reserve funds. Each group gives each owner one row before
repeating owners, ordered by lowest unit price or highest unit payout.
Changing direction, filters or held variant starts a separate search. Paging
rechecks the selected rows without shifting pages. Totals describe the
original search. Rows that change between verified and unchecked stay in
place with updated details. Replaced or unavailable offers disappear.
Search again for fresh totals.

Locations are informational for ordinary players. Marketplace results include
a clickable `/warp shops` call to action. Only a player with
`shopchest.admin.list` receives a location teleport action, and the command
rechecks the permission and recently listed target before teleporting.

Storefront profile text lives separately from shop records. The public fields
and limits are:

| Player field | Internal alias | Maximum characters |
| --- | --- | --- |
| `name` | None | 32 |
| `advertisement` | `tagline` | 80 |
| `description` | None | 180 |
| `location` | `directions` | 120 |

Text is trimmed and repeated spaces are collapsed. Legacy color codes,
MiniMessage tags, URLs, placeholders, newlines, control characters, hidden
formatting, and private-use characters are rejected. Initial publication
requires an eligible scoped normal shop. A retained profile remains editable
after its last eligible shop is removed, but stays dormant until another one
exists.

The profile overview counts public listings, Customer-Buy stock and
Customer-Sell capacity. Public pages omit unavailable shops and shops on
a trade hold. When no eligible shop remains, the profile stays private.
Customer-Sell Offers show whether the container can accept a complete
matching bundle, is full or still needs a capacity check.
The shop browser sorts the owner's valid Featured Listings first and shows four
rows per page. `/shops list` exposes each owned shop's `#ID` for the featured
commands. The first selected listing is the primary advertised product; up to
two later selections support it. Use `/shops profile featured primary 123`
or **Make primary** on a selected shop. ShopChest checks the current order,
ownership, scope and offer again. A stale selection must be refreshed.

A Storefront Display is a separate persistent in-world presentation, not a Shop
and not an Advertisement Request. An eligible owner may have exactly one. After
`/shops profile display create`, right-clicking an Ender Chest saves only its
world and block coordinates as the anchor. The Ender Chest stays a normal Ender
Chest and cannot buy, sell, hold shared shop stock, or consume a normal-shop
slot. Its viewer-facing panel uses the Storefront Profile name, owner, bounded
profile text, and live counts for shops selling to and buying from players. It
is recreated when its chunk loads and after restart or reload, without
force-loading its world or chunk. Active displays also have a visual-only,
slowly rotating End Crystal item above the panel and a player-local particle
orbit of soft aqua dust that becomes denser as the viewer approaches.
The item is an
`ItemDisplay`, never an explosive End Crystal entity, and these landmark
effects have dedicated `storefront-display.*` live configuration controls.

## Advertising Pass and Queue

The dashboard's clickable confirmations run hidden nonce-bearing forms of
`/shops advertise pass confirm <nonce>` and
`/shops advertise confirm <nonce>` and `/shops advertise credits confirm <nonce>`.
They are intentionally not ordinary manual
workflow commands: each nonce belongs to one player, is accepted once, and
expires after 60 seconds.

With defaults, a non-stacking pass costs 5 exact captured AFK Shrine Tokens,
lasts 7 days, and allows 3 successful broadcasts. A player may keep one open
request. The first broadcast is immediately owner-eligible; later broadcasts
wait 24 hours after that owner's previous broadcast. The durable queue,
hard-capped at 100 open requests, also enforces a 30-minute global interval. A
request that cannot run immediately waits instead of creating chat spam.
Requests are ordered by their eligible time, then submission time; parked
requests yield to other ready requests.

Pass expiry is a firm deadline, including for requests already queued. Unused
allowance is returned once as Advertising Credits, with the reservation released
in the same transaction. Saved credits do not expire. Credit activation starts
a new configured window with at most the configured broadcasts-per-pass, using
only the credits owned; extra credits remain saved. It preserves the prior
owner cooldown and does not consume physical tokens. Existing retained expired
passes are settled too; already overwritten historical passes are not inferred.

Preview and dispatch both require an eligible first Featured Listing. It must
have at least one complete exact bundle in stock. Dispatch revalidates the live
profile, featured shops, scope, shop state, and primary stock. Temporary stock
failure parks the request for a later retry. Fewer than the configured minimum
online players (default 16), fewer than 50% confirmed non-AFK players, or unknown
CMI AFK state leaves it queued without spending a use. The active requirement
rounds up: 8 at 16 online, 9 at 17. The owner must also be online unless their
saved offline-advertising preference is enabled. Invalid, cancelled, or expired
requests release their reservation.

An atomic claim reserves the dispatch and increments pass usage before chat,
title, and sound are emitted. Successful emission is then acknowledged as
`BROADCAST`. A claim withheld before emission because eligibility changed returns
one saved credit exactly once. An unacknowledged `CLAIMED` request at least five
minutes old is recovered as `UNDELIVERED` with one credit and is never publicly
replayed. Both recovery paths preserve the conservative dispatch cooldowns. If
the server crashes after sending but before acknowledgment, recovery may grant
one courtesy credit for an advertisement players already saw. Minecraft effects
cannot join the database transaction; the recovery favors preserving paid value
without repeating the public message.

The default advertisement presents a title, subtitle, player-local sound, and
chat line to online players. It links to
`/shops profile shopowner <owner-uuid>`. It also links to `/warp shops` when
the primary listing is at the marketplace. Public text prefers the
`advertisement` field, then the description, then a neutral stock message.

## Administrative Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/shops create <amount> <buy-price> <sell-price> admin` | Creates an unlimited-stock admin shop after supported-container selection. | `shopchest.create.admin` |
| `/shops admin` | Shows the ShopChest administration commands permitted for the sender. | Any permitted `shopchest.admin.*` action |
| `/shops admin recent <player\|uuid> [page]` | Opens private history for a player using a server UUID or an exact cached name. | `shopchest.admin.recent` |
| `/shops admin trade <reference>` | Looks up a full receipt UUID and displays its state, stage, timestamps and active holds privately. | `shopchest.admin.trade` |
| `/shops admin list <player> [page]` | Lists every normal and admin shop registered to a player UUID or cached name. In-game staff get the same detailed hover and can click a row to teleport onto the block above its container; console rows retain plain-text coordinates. | `shopchest.admin.list` |
| `/shops admin audit [player\|all] [filters] [page]` | Runs a paginated, read-only maintenance audit across all persisted shops or one player UUID or cached name. | `shopchest.admin.audit` |
| `/shops admin storefront <player> <hide\|show\|suspend\|unsuspend\|clear>` | Moderates public profile text or removes a storefront from discovery without changing the player's shop records. | `shopchest.admin.storefront` |
| `/shops admin storefront <player> display remove` | Removes that player's persistent Storefront Display without changing the Ender Chest, profile, or shops. | `shopchest.admin.storefront` |
| `/shops admin advertise currency status` | Reports whether an authoritative advertising token ItemStack has been captured. | `shopchest.admin.advertise` |
| `/shops admin advertise currency capture` | Captures the genuine token held in the administrator's main hand and persists its complete amount-normalized ItemStack template. | `shopchest.admin.advertise` |
| `/shops admin advertise currency clear` | Deletes the captured template and immediately returns advertising purchases to the fail-closed state. | `shopchest.admin.advertise` |
| `/shops admin export marketplace` | Creates a review-only JSON and CSV snapshot for the searchable website page. It does not publish either file. | `shopchest.admin.export` |
| `/shops debug [status]` | Collects a support snapshot covering the artifact target, Paper/Java runtime, platform, dependencies and hooks, database health and counts, runtime item translation-key coverage, loaded shop displays, stock state, and relevant configuration. Players can click to copy the full report; console receives plain text. | `shopchest.admin.debug` |
| `/shops debug commands [page]` | Lists ShopChest commands with descriptions and applicable permissions. | `shopchest.admin.debug` |
| `/shops debug permissions [page]` | Lists declared permissions, defaults, descriptions, and dynamic permission patterns. | `shopchest.admin.debug` |
| `/shops debug placeholders [page]` | Lists internal `hologram-format.yml` placeholders and clearly identifies that they are not PlaceholderAPI tokens. | `shopchest.admin.debug` |
| `/shops admin debug` | Compatibility alias for `/shops debug status`. | `shopchest.admin.debug` |
| `/shops removeall <player>` | Removes normal and admin shops for a locally known player or UUID. Reports held or failed removals separately. | `shopchest.remove.other` |
| `/shops reload` | Reloads config, language, hologram format, shop visibility tasks, database connection, and shops in loaded chunks. | `shopchest.reload` |
| `/shops config set <property> <value>` | Validates and saves an editable setting. The reply explains when it takes effect. | `shopchest.config` |
| `/shops config add <property> <value>` | Adds a validated entry to a supported list. | `shopchest.config` |
| `/shops config remove <property> <value>` | Removes a list entry by value. | `shopchest.config` |

Display settings such as `/shops config set hologram-text-scale 0.50`,
positioning settings such as `/shops config set hologram-lift 0.25`, and icon
settings such as `/shops config set floating-icon-scale 0.45` update currently
loaded entities immediately. The Ender Chest-only panel width and position can
be adjusted with `storefront-display.panel.width` and
`storefront-display.panel.vertical-offset`; the landmark position uses
`storefront-display.icon.vertical-offset`. None of these move or resize normal
shops. Storefront panels are right-clickable and open the same permission-checked
view as `/shops profile shopowner <owner>`; this is not a separate command or
permission.
Use tab completion to discover editable settings. Wait for the save
confirmation before editing again. Keep database settings in the private
configuration file. See [editing settings](configuration.md#editing-settings-in-game)
for validation, reload and restart requirements.

This custom fork does not perform remote update checks. Deploy reviewed builds
from the project repository through the normal server maintenance process.

`hide` suppresses a profile's player-written text while its otherwise eligible
shop listings remain discoverable. `show` restores that text. `suspend`
removes the complete storefront from profiles, search, advertising, and public
catalogue exports; `unsuspend` restores normal eligibility. `clear` removes the
stored text fields while preserving the moderation flags and underlying shops.
Suspension or loss of the last eligible listing hides the Storefront
Display on refresh. Its durable anchor remains available when the
storefront qualifies again. `display remove` releases the
anchor and the owner's one-display allowance.

Advertising currency capture never guesses token identity from material,
display name, lore, custom-model data, or a PDC key. It clones one genuine item
from the administrator's main hand, normalizes the saved amount to 1, and
persists the complete Bukkit ItemStack. The held item is not consumed by setup.
At purchase time each candidate is amount-normalized and must pass
`ItemStack.isSimilar(template)`. Plain or renamed dyes, copied name/lore, and
items with missing, additional, or changed persistent data/components are
rejected. Purchases fail closed whenever the template cannot be loaded.

The pass purchase is revalidated immediately before mutation. Only exact
matching stacks from storage inventory are removed under a short inventory
lock. The delivery uses a one-use transaction identity to prevent duplicate
execution. If database delivery fails, the exact removal plan is rolled back;
an exceptional conflicting inventory recovery is logged for manual staff
resolution instead of silently duplicating or substituting tokens.

`/shops admin export marketplace` writes
`plugins/ShopChest/exports/marketplace/marketplace-snapshot.json` and
`marketplace-snapshot.csv` atomically. The export is marketplace-only even when
in-game discovery is configured as `GLOBAL`. From build 857, it can read the
configured WorldGuard region with `enable-worldguard-integration: false`.
If the region cannot be verified, the command keeps both previous files.
The snapshot contains an explicit date
banner and a small player-safe allowlist, but no UUIDs, shop IDs, exact
coordinates, balances, or inventory data. See
[Marketplace Snapshot Export](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/marketplace-snapshot/) before publication.

Shop listing is database-backed, so it includes registered shops in unloaded
chunks. Results are sorted by world and coordinates and shown eight per page.
Player chat uses compact item rows with location, prices, type, and stock in a
hover tooltip. A loaded normal shop that cannot supply one complete configured
purchase is visibly marked `[Out of stock]`; one that cannot accept a complete
configured sell bundle is marked `[Full]`. Obstructed display space is marked
`[Blocked]`. A world that is unavailable because it is missing or not loaded,
or a loaded location without its supported container, is marked
`[Unavailable]`. If another shop is active at that block, hover over the
inactive row for the reason. Its stock remains unknown. The owner menu
shows these records separately as **Record conflict** and prevents editing
them through that entry.

The health line is calculated across every returned shop, not only the current
page. Ready means the shop was inspected in an already-loaded chunk and has no
known stock, capacity, display-space, or availability problem. Reason counts
can overlap, but the attention count includes an affected shop only once.
Unloaded chunks are never forced to load, so their shops are unchecked rather
than ready or broken. A cross-chunk double container is also left unchecked
unless both halves are loaded, preventing a misleading count from a partial
inventory. Admin shops report unlimited stock and capacity, and sell-only shops
report that sale stock is not applicable. The command performs no persistence
or repair action.

### Private history and receipt lookup

`/shops admin recent .Trader 2` shows page two from .Trader's perspective.
Pages include the player's own purchases and sales and customer activity
at their normal shops. Earned, spent and net totals cover that page.
Hover a trade for its time, other party, unit price, shop and location.
Use a full server UUID or an exact cached name, including any Bedrock prefix.
Ambiguous or missing names require the UUID. Navigation retains the UUID
and checks staff access again. Disabled logging leaves existing rows readable.

`/shops admin trade <reference>` accepts the full receipt UUID from a
trade warning. It returns the state, stage, UTC timestamps and active shop,
site or account holds. Treat account identifiers as private. This operation
cannot retry a trade, release a hold or issue a refund. Keep manual recovery
separate. Both staff lookups reply to the requesting player or server console.

### Filter an audit

```text
/shops admin audit world:general product:diamond state:ready
/shops admin audit owner:.Trader state:blocked age:7d 2
/shops admin audit state:unchecked age:unknown
/shops admin audit age:newer-7d
```

Filters combine with AND. Use one of each and put a positive page number last.

| Filter | Matching records |
| --- | --- |
| `world:name` | Exact world name, ignoring case. No world is loaded. |
| `owner:name` | Exact cached name or full UUID. A positional player still works. |
| `product:item` | Exact vanilla material key such as `stone_bricks`. |
| `state:value` | `all`, `ready`, `attention`, `review`, `unchecked`, `unavailable`, `blocked`, `missing`, `invalid`, `stale` or a specific issue such as `invalid_product`. |
| `age:7d` | At least seven complete 24-hour days since creation. Use `newer-7d` for less than seven, or `unknown` for legacy, invalid or missing timestamps. |

A bare or owner-only audit lists rows needing review. Add another filter
or `state:all` to list every match, including healthy shops. The filters
apply after conflict detection, so an excluded duplicate still flags a
matching shop. Age and order stay fixed for the captured pages.

The administrator audit builds a complete, immutable report snapshot from an
asynchronous, explicit-column `SELECT` over the shop table. Invoking the command
without a page number refreshes that snapshot. Page requests reuse the completed
snapshot for up to 60 seconds, keeping counts and rows stable while staff move
between pages.

Only one audit build can be in flight globally, preventing overlapping scans on
the live server. The database query and non-Bukkit preprocessing run off the
server thread. Bukkit-backed product decoding, world/container inspection, and
report finalization are bounded across server ticks, with at most 25 records
processed per phase per tick while validating raw IDs, owner UUIDs, shop types,
intrinsic trade terms, and encoded products independently. One malformed row
therefore becomes one finding and does not abort the remaining report. Physical
inspection checks world and height bounds first, then uses only already-loaded
chunks. Unloaded anchor chunks and cross-chunk double containers with an
unloaded half are marked unchecked, never broken or safe to remove.

Known physical findings distinguish a world that is unavailable because it is
missing or unloaded, missing blocks, unsupported or incomplete containers, and
obstructed display space. Conflict/stale candidates include duplicate stored
locations, multiple rows resolving to one physical container, a different
loaded shop occupying that location, or a persisted record that is not active
in the loaded runtime. These are advisory maintenance leads, never proof that
any particular row is safe to delete. Reason totals can overlap; known-issue,
unchecked, and review-row counts remain deduplicated by record.

`/shops admin audit` and `/shops admin audit all` inspect every owner. A cached
name or player UUID scopes the displayed result to one owner, and a following
page number selects a page. Navigation uses the explicit `all` selector for
global reports. The command never repairs or removes a shop, writes the
database, changes schema, loads a chunk, mutates a block or inventory, writes
PDC, or changes configuration.

Audit rows expose staff-sensitive owner UUIDs, world names, and exact
coordinates. Review and redact them before sharing. Use `/shops debug` for a
privacy-filtered support report.

The hidden teleport action accepts only shop IDs from the most recent
authorized admin listing and checks `shopchest.admin.list` again when clicked.

The `/shops debug` report shows catalogue readiness, refresh age, listing count
and scope. For marketplace discovery, check that WorldGuard is active, the
world is loaded and the configured region exists. GLOBAL discovery can work
without WorldGuard, but the marketplace website export still needs that region.

The `/shops debug` status diagnostics query runs asynchronously and does not load shop chunks. Its
copyable report excludes database credentials, filesystem paths, player names,
world names, and individual shop locations. Registered and loaded totals can
legitimately differ because shops in unloaded chunks remain in the database.

Recent activity is also database-backed and shown eight transactions per page,
newest first. It distinguishes purchases and sales made by the player from
customer activity at the player's normal shops. Admin-shop activity is included
for the customer, but it does not report fictional earnings or spending for the
admin-shop owner. Each transaction uses one compact chat row; hovering it shows
the full timestamp, other party, item quantity, signed balance change,
calculated per-item price, and original shop location. New history is recorded
only while `enable-economy-log` is enabled; disabling it preserves any existing
rows and `/shops recent` warns that only previously recorded activity is
available.
