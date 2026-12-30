# Configuration

ShopChest creates `config.yml`, `hologram-format.yml`, and a `lang/` directory under `plugins/ShopChest/`. Keep backups before changing database settings or updating the plugin.

## Editing settings in game

Staff with `shopchest.config` can use tab completion to find editable settings.
Use `set` for one value and `add` or `remove` for one entry in a list.

```text
/shops config set hologram-text-scale 0.80
/shops config add blacklist DIAMOND
/shops config remove blacklist DIAMOND
```

Wait for the save confirmation before making another edit or reloading. The
command rejects unknown settings, invalid types, unsupported values, and
numbers outside the documented bounds. For example, a text scale of `2`
leaves the previous scale in place and shows the allowed range. The clamping
rules below apply when loading YAML directly. List removal matches the value,
including a numeric entry. Duplicate additions and missing removals leave the
file unchanged. Price limits and blacklist additions match material and damage
as they do when creating a shop. For example, `DIAMOND` and `minecraft:diamond`
refer to the same item. Use the existing key when updating a price limit.

The command writes a temporary copy and replaces `config.yml` atomically before
applying the edit. If the file changed on disk, review those edits and reload
before trying again. Keep all `database.*` settings in the private file and
change them with the server stopped. Never enter credentials in commands,
which can appear in server logs.

The confirmation tells you when a change needs another step.

- Restart for the command name, debug file, integration switches or WorldGuard flag defaults.
- Use `/shops reload` for language, economy log cleanup, storefront discovery
  and advertising terms, sound or polling. The advertising on/off switch applies immediately.
- Reopen existing menus to see tooltip wrapping changes. Display settings update loaded shops after saving.

## General and Trading

| Key | Default | Behavior |
| --- | --- | --- |
| `main-command-name` | `shops` | Dynamic root command. Requires a restart to re-register after changing. |
| `language-file` | `en_US` | Selects `messages-<locale>.lang` and `items-<locale>.lang`. |
| `shop-info-item` | `STICK` | Clicking a shop with this item shows details; an empty value disables it. |
| `gui.auto-wrap-tooltips` | `false` | Keeps authored lore lines in ShopChest menus. Set `true` for automatic Minecraft 26.4.1 tooltip wrapping. Reload ShopChest and reopen the menu to apply. |
| `confirm-shopping` | `false` | Requires a matching second click within 60 seconds. Direction, product, amount, price, and normal-versus-stack mode must remain unchanged. |
| `trade-interaction-cooldown-milliseconds` | `250` | Silently limits each player to one shop trade attempt per interval before permission, inventory, economy, or database work. Values are clamped from `0` (disabled) through `5000`. |
| `offline-revenue-notification-delay-seconds` | `3` | Waits after loading a joining player's offline shop revenue before showing the summary, leaving room for welcome/MOTD messages. Values are clamped from `0` (immediate) through `30`. |
| `creative-select-item` | `true` | Lets a creator with an empty hand select a product for up to 15 seconds. Closing the selector or leaving the world restores the previous game mode. |
| `refund-shop-creation` | `false` | Refunds the current creation price when the creator removes their own shop. |
| `auto-calculate-item-amount` | `false` | Reduces a trade and price when money, stock, items, or space are insufficient. Active only when decimal prices are allowed. |
| `allow-decimals-in-price` | `true` | Accepts decimal command prices. |
| `allow-broken-items` | `false` | Allows damaged damageable products. |
| `buy-greater-or-equal-sell` | `true` | Prevents a shop's buy-from-shop price from being below its sell-to-shop payout. |
| `invert-mouse-buttons` | `false` | Swaps the default right-click buy and left-click sell actions. |
| `minimum-prices` / `maximum-prices` | Empty | Per-material unit-price boundaries. |
| `blacklist` | Empty | Bukkit materials that cannot become shop products. |

`shop-creation-price.normal` defaults to `5`; `shop-creation-price.admin` defaults to `0`. `shop-limits.default` defaults to `5`, and `-1` disables the default limit. Permission limits override it.

ShopChest confirms a paid creation after saving the shop. With owner refunds
enabled, the database must first delete that owner's shop and record the
obligation. Review the current price before enabling refunds or increasing it.
The refund uses the configured price at removal, even for an older shop.

### CMI Worth Price Warnings

When CMI is installed, ShopChest can compare a proposed normal shop's per-item
prices with CMI's loaded `/sell` worth. The check is advisory: it does not
change a price or prevent shop creation or trade-term edits. Admin shops and
products without a positive CMI worth are skipped silently.

| Key | Default | Behavior |
| --- | --- | --- |
| `cmi-worth-price-warning.enabled` | `true` | Enables the optional CMI comparison when CMI and its worth API are available. |
| `cmi-worth-price-warning.warn-resale-risk` | `true` | Warns whenever a customer could buy an item below its CMI `/sell` worth and immediately resell it for profit. |
| `cmi-worth-price-warning.low-multiplier` | `0.50` | Warns when the shop's per-item payout is below this fraction of CMI worth. Clamped from `0.01` through `1.00`. |
| `cmi-worth-price-warning.high-multiplier` | `20.00` | Warns when either per-item price is above this multiple of CMI worth. Clamped from `1.00` through `10000.00`. |

The comparison uses CMI's in-memory `WorthManager` and emits at most one
customer-price warning and one shop-payout warning. During creation, one
metadata-aware lookup checks the selected product after validation and before
container selection. An amount/price edit checks the shop's existing product
and updated terms after the edit is saved, if the player is still online.
Warnings never cancel creation or undo an edit. Missing settings are added to
existing configuration files automatically, and `/shops reload` refreshes the
integration and thresholds.

### Storefront Discovery

Storefront profiles, in-game search, advertising eligibility, and catalogue
exports read a separate public projection of normal shop records. Discovery
never changes a shop and never force-loads a chunk.

| Key | Default | Behavior |
| --- | --- | --- |
| `storefront-discovery.location-scope` | `MARKETPLACE` | `MARKETPLACE` includes only the named world and WorldGuard region. `GLOBAL` includes eligible normal shops in every loaded world. Any other value is treated conservatively as marketplace-only. |
| `storefront-discovery.marketplace-world` | `general` | Exact world name for `/warp shops` marketplace discovery. |
| `storefront-discovery.marketplace-region` | `shops` | Exact WorldGuard region ID for the marketplace. |
| `storefront-discovery.search-cooldown-milliseconds` | `1500` | Minimum interval before one sender starts a new search. Clamped from `0` through `10000`. Paging through a still-valid result does not rebuild it. |
| `storefront-discovery.snapshot-seconds` | `30` | Time one viewer's immutable search result remains available for stable pagination. Clamped from `5` through `300`. |

`MARKETPLACE` is the recommended public default. It fails closed if WorldGuard
is unavailable, the named world is unavailable, the region lookup fails, or a
shop lies outside the region. Coordinates are displayed as directions but are
not clickable for ordinary players. A trusted player with
`shopchest.admin.list` receives a separate, revalidated teleport action.

`GLOBAL` intentionally discloses eligible shop coordinates from every included
world. It excludes admin shops and suspended storefronts. Each search only
includes offers in the chosen direction. The manually reviewed website export remains limited to
the configured marketplace even when in-game discovery is global.

The catalogue refreshes in bounded batches at startup, every 15 minutes as a
safety sweep, and after shop create/remove or profile moderation changes.
Unchanged refreshes stay silent in the console; startup and eligible-listing
count changes are announced. Search performs a bounded live stock and capacity inspection
of already-loaded containers. A result can therefore be `UNCHECKED` when its
chunk or the other half of a double chest is unloaded.

### Owner dashboard

| Key | Default | Effect |
| --- | --- | --- |
| `owner-dashboard.statistics-days` | `7` | Initially selected period, 1 to 30 calendar days including today. Today, 7 and 30 days remain available. |
| `owner-dashboard.low-stock-reminders` | `true` | Remind online owners after login, a later shop load or a finalized customer purchase. Requires `enable-vendor-messages`. |
| `owner-dashboard.low-stock-bundles` | `2` | Flag normal shops at or below this many complete bundles, 0 to 64. Zero means out of stock. |
| `owner-dashboard.cooldown-minutes` | `60` | Per-owner reminder cooldown, 1 to 1440 minutes. Reconnecting preserves the cooldown during the server run. |

These settings apply to new requests after a successful configuration edit.
Reports use `enable-economy-log` and the retained history. A shorter
`cleanup-economy-log-days` period limits the records that remain available.
Each report scans at most the newest 100,000 eligible records from the
last 30 calendar days and flags truncation or invalid rows. The best
seller groups sales by recorded product name and counts units. Customer
activity at other shops, owner self-trades and admin shops are excluded.

ShopChest starts checking loaded shops about five seconds after a
request at normal tick speed. If no shop qualifies after login, it
checks again when the owner's shops load naturally during that session.
The check never loads chunks. Held, blocked, unloaded, missing and
conflicting records cannot trigger a reminder.

One message names a shop by product and ID and links to `/shops menu attention`.
A shop that cannot fill one bundle takes priority over a shop with a
few bundles left. A partial bundle shows the number of matching items
and the number needed. The check verifies the stock again before using
a low-stock result from an earlier tick. Only a delivered reminder starts
the owner cooldown, which lasts across reconnects and resets on restart.
A failed attempt to buy a full stack gives the owner a separate shortage
warning only if the shop cannot fill its ordinary bundle.

### Storefront Advertising

Advertising Passes are durable database records. The advertising currency is
not a configurable material or display name; an administrator captures the
complete genuine AFK Shrine Token ItemStack separately in
`plugins/ShopChest/advertising-currency.yml`.

| Key | Default | Behavior |
| --- | --- | --- |
| `advertising.enabled` | `true` | Enables pass purchase, preview, queue processing, and broadcast. Currency capture/status remain staff setup actions. |
| `advertising.token-cost` | `5` | Exact matching AFK Shrine Tokens consumed for one pass. Clamped from `1` through `64`. |
| `advertising.pass-days` | `7` | Firm pass window from issuance or credit activation. Clamped from `1` through `90`. Unused broadcasts become saved credits at expiry; passes do not stack. |
| `advertising.broadcasts-per-pass` | `3` | Successful broadcasts included in one pass. Clamped from `1` through `30`. A queued request reserves one until it broadcasts or closes. |
| `advertising.owner-cooldown-hours` | `24` | Minimum delay after one owner's successful broadcast. Clamped from `1` through `168`. |
| `advertising.global-cooldown-minutes` | `30` | Minimum interval between any two successful ShopChest advertisements. Clamped from `1` through `1440`. |
| `advertising.minimum-online-players` | `16` | Minimum online audience. At least 50% must also be confirmed non-AFK through CMI, rounded up. Unknown AFK information postpones dispatch. Clamped from `1` through `1000`. |
| `advertising.request-ttl-hours` | `48` | Maximum age of a queued request before it is closed and its reservation returned. Clamped from `1` through `168`. |
| `advertising.poll-seconds` | `15` | How often the durable queue checks for the next globally and owner-eligible request. Clamped from `5` through `300`. |
| `advertising.sound` | `minecraft:block.amethyst_block.chime` | Namespaced sound played locally to each online recipient. An invalid or unavailable key disables only the sound for that broadcast. |

The queue is first-in, first-out among eligible requests, stores at most one
open request per owner, has a fixed safety cap of 100 open requests, and
persists pass/request/global cooldown state. The
primary Featured Listing must be in stock when queued and is rechecked before
broadcast. At least the configured number of players must still be online,
with at least half confirmed non-AFK through CMI, rounded up. The owner must be
online unless their saved offline preference is enabled. These conditions are
checked immediately before dispatch. An insufficient or unknown audience and
temporary stock failure leave the request queued without spending a use.

Title, subtitle, chat, profile link, `/warp shops` link, and sound are sent after
the database commits a `CLAIMED` request; emission is then acknowledged as
`BROADCAST`. A claim withheld before emission is credited once. An unacknowledged
claim at least five minutes old becomes `UNDELIVERED` with one saved credit and
is never publicly replayed. A crash after sending but before acknowledgment can
grant a courtesy credit even though players saw the message. Recovery preserves
the conservative owner and global cooldowns.

Before enabling purchases on a new or restored server, hold one token obtained
from the real `/afkshrine` trade and run:

```text
/shops admin advertise currency capture
/shops admin advertise currency status
```

Capture normalizes only the amount to 1 and retains the complete serialized
ItemStack. Matching then normalizes each candidate amount and calls
`ItemStack.isSimilar(template)`. Material, name, lore, custom-model data, or a
guessed PDC key alone never establishes identity. Clear the template with
`/shops admin advertise currency clear` when purchases must immediately fail
closed, then capture a new genuine token before reopening the feature.

### Trade Feedback

Completed and failed trade attempts use separate, container-local effects. Both the
sound and particles are sent only to the player making the attempt, so nearby
players do not receive noise or effects from unrelated shops.

| Success key | Failure key | Success default | Failure default | Behavior |
| --- | --- | --- | --- | --- |
| `trade-feedback.success.enabled` | `trade-feedback.failure.enabled` | `true` | `true` | Enables the complete outcome effect. |
| `trade-feedback.success.sound` | `trade-feedback.failure.sound` | `minecraft:entity.experience_orb.pickup` | `minecraft:block.note_block.bass` | Namespaced sound event; use `none` to disable sound. |
| `trade-feedback.success.volume` | `trade-feedback.failure.volume` | `0.45` | `0.35` | Player-local sound volume, clamped from `0` through `2`. |
| `trade-feedback.success.pitch` | `trade-feedback.failure.pitch` | `1.20` | `0.70` | Sound pitch, clamped from `0.50` through `2`. |
| `trade-feedback.success.particle` | `trade-feedback.failure.particle` | `minecraft:happy_villager` | `minecraft:smoke` | Data-free namespaced particle; use `none` to disable particles. |
| `trade-feedback.success.particle-count` | `trade-feedback.failure.particle-count` | `4` | `3` | Particles emitted immediately above the container, clamped from `0` through `16`. |

These settings reload immediately through `/shops config set`, for example
`/shops config set trade-feedback.failure.enabled false`. Confirmation prompts
remain silent; feedback is emitted only after a terminal success or failure.
Modern display, feedback, cooldown, palette, and CMI advisory settings managed
by the built-in config migration are added to existing files automatically.

## Display and Messages

| Key | Default | Behavior |
| --- | --- | --- |
| `only-show-shops-in-sight` | `true` | Shows only the shop being targeted instead of all nearby shop holograms. |
| `hologram-fixed-bottom` | `true` | Anchors the bottom line so extra lines grow upward. |
| `hologram-lift` | `0.25` | Vertical offset for ordinary shop holograms in blocks; updates loaded shop holograms live through `/shops config set hologram-lift <value>`. Storefront Displays use their dedicated offsets below. |
| `hologram-panel-width` | `200` | Maximum width of an ordinary shop's unified TextDisplay panel in client font pixels. Text wraps inside the panel. Values are clamped from `40` through `1024`; Storefront Ender Chests use their dedicated width below. |
| `hologram-text-scale` | `0.50` | Uniform size of the TextDisplay text and background. Values are clamped from `0.50` through `1.25`, and loaded holograms update immediately. |
| `hologram-background-color` | `#315B7D` | Six-digit hex color used for the unified panel background. The default is a muted, readable blue. |
| `hologram-background-opacity` | `112` | Panel background alpha from `0` (transparent) through `255` (opaque). |
| `hologram-text-opacity` | `255` | Text alpha from `0` (invisible) through `255` (fully opaque). |
| `hologram-text-shadowed` | `false` | Enables Minecraft's native shadow behind each text glyph. |
| `hologram-text-see-through` | `false` | Allows text to remain visible through blocks. Keep this disabled unless that behavior is intentional. |
| `hologram-text-alignment` | `CENTER` | Aligns text inside the panel. Accepted values are `LEFT`, `CENTER`, and `RIGHT`. |
| `hologram-colors.owner` | `#DCE7FF` | Global pastel color for the shop owner name. |
| `hologram-colors.quantity` | `#D8E1EA` | Global pastel color for the trade quantity and `x` marker. |
| `hologram-colors.item` | `#FFE29A` | Global pastel color for the product name. |
| `hologram-colors.details` | `#D8CCFF` | Global pastel lavender for enchantment names, levels, and potion-effect details. |
| `hologram-colors.label` | `#C7D8E5` | Global pastel color for the `Buy:` and `Sell:` labels. |
| `hologram-colors.buy-value` | `#B8EBCB` | Global pastel color for the formatted purchase price. |
| `hologram-colors.sell-value` | `#FFC9B8` | Global pastel color for the formatted sale payout. |
| `hologram-colors.separator` | `#BDD0DE` | Global pastel color for the price-row separator. |
| `hologram-colors.admin` | `#FFC2CF` | Global pastel color for the admin-shop heading. |
| `hologram-colors.unavailable` | `#FFD0D0` | Global pastel color for unavailable trade states such as `[Out of stock]`. |
| `hologram-max-item-name-length` | `48` | Maximum visible characters for literal custom or overridden item names before the panel uses `...`; `0` disables truncation. Vanilla translatable names remain client-resolved and wrap to the configured panel width. |
| `hologram-max-item-detail-entries` | `7` | Maximum enchantments and potion effects shown before a localized `+N more` summary. Values are clamped from `1` through `32`. |
| `hologram-item-details-per-line` | `2` | Enchantment and potion detail entries placed on each panel line. Values are clamped from `1` through `4`. |
| `hologram-fixed-facing` | `true` | Keeps the panel aligned with the front of its container. Set to `false` to restore center billboarding toward each viewer. |
| `floating-icon-height` | `1.21` | Product icon's central height above the shop block, clamped from `0.25` through `4.0` blocks. |
| `floating-icon-scale` | `0.45` | Uniform product icon size, clamped from `0.10` through `2.0`. |
| `floating-icon-bobbing-enabled` | `true` | Enables the restrained vertical floating animation. |
| `floating-icon-bob-amplitude` | `0.06` | Maximum travel above and below the configured icon height, clamped from `0` through `0.50` blocks. |
| `floating-icon-bob-period-seconds` | `3.14` | Seconds per complete bob cycle, clamped from `0.50` through `60`. Larger values move more slowly. |
| `floating-icon-rotation-enabled` | `true` | Enables rotation around the vertical axis. |
| `floating-icon-rotation-period-seconds` | `6.28` | Seconds per complete rotation, clamped from `0.50` through `120`. Larger values rotate more slowly. |
| `maximal-distance` | `2` | Hologram visibility radius in blocks. YAML values are clamped to 0 through 256 to bound per-player sight checks. Non-finite values fall back to 2. |
| `maximal-item-distance` | `40` | Floating product visibility radius in blocks. |
| `append-potion-level-to-item-name` | `false` | Legacy key retained for existing files. It has no effect and is unavailable in the editor. |
| `enable-vendor-messages` | `true` | Notifies online vendors about trades and empty stock. |
| `enable-vendor-bungee-messages` | `false` | Publishes vendor notifications through the BungeeCord plugin channel. |

Every display setting in this table can be changed while the server is running
with `/shops config set <key> <value>`. Text panels, icon locations, and icon
animations refresh in place; no shop reload, entity recreation, or server
restart is required. Boolean values and text alignment provide tab completion.

Storefront Displays have their own panel width and reuse the shared background,
opacity, shadow, see-through, alignment, and semantic color palette rather than
adding a player-controlled theme. Their vertical placement is independent from
`hologram-lift`, their profile panel uses 80 percent of `hologram-text-scale`,
and it always faces the viewer. Their dedicated landmark is not an ordinary
shop product icon and is not governed by the ordinary shop sight-selection
radius.

### Storefront Display Landmark

| Setting | Default | Purpose |
| --- | --- | --- |
| `storefront-display.presentation-version` | `3` | Internal one-time presentation migration marker. ShopChest manages this value; administrators should not change it manually. |
| `storefront-display.panel.width` | `260` | Ender Chest-only panel width in client font pixels, clamped from `120` through `512`. The advertisement wraps across at most two manually bounded lines before ellipsizing, without widening ordinary shop holograms. |
| `storefront-display.panel.vertical-offset` | `-0.15` | Ender Chest-only text-panel adjustment, clamped from `-1.0` through `1.0` blocks. Negative values lower it without moving ordinary shop holograms. |
| `storefront-display.interaction.enabled` | `true` | Adds a transient vanilla `Interaction` hitbox over the Storefront panel. Right-clicking it opens `/shops profile shopowner <owner>` and still requires `shopchest.profile`. |
| `storefront-display.interaction.cooldown-milliseconds` | `3000` | Enforced per-player delay between Storefront panel activations, clamped from `1000` through `30000`. Rejected rapid clicks are silent and do not query profile or shop data. |
| `storefront-display.icon.enabled` | `true` | Shows a transient landmark `ItemDisplay` above each active Storefront Display. |
| `storefront-display.icon.material` | `minecraft:end_crystal` | Item held by the landmark display. It must resolve to an item material; ShopChest never spawns a live End Crystal entity. |
| `storefront-display.icon.vertical-offset` | `-0.35` | Ender Chest-only landmark adjustment, clamped from `-1.0` through `1.0` blocks. Negative values lower it independently from both the panel and ordinary shop icons. |
| `storefront-display.icon.height` | `2.55` | Base landmark center above the Ender Chest block, clamped from `1.25` through `4.50` blocks before its dedicated vertical offset is applied. |
| `storefront-display.icon.scale` | `0.50` | Uniform item size, clamped from `0.10` through `1.50`. |
| `storefront-display.icon.bob-amplitude` | `0.08` | Maximum vertical travel, clamped from `0` through `0.35` blocks. Use `0` to disable bobbing. |
| `storefront-display.icon.bob-period-seconds` | `3.5` | Seconds per complete bob cycle, clamped from `0.50` through `30`. |
| `storefront-display.icon.rotation-period-seconds` | `8.0` | Seconds per complete rotation, clamped from `0.50` through `120`. |
| `storefront-display.icon.view-distance` | `24.0` | Per-player landmark visibility radius, clamped from `2` through `64` blocks. |
| `storefront-display.particles.enabled` | `true` | Enables the player-local particle orbit near active displays. |
| `storefront-display.particles.particle` | `minecraft:dust` | Particle used for the orbit. `dust`, any data-free particle, and `none` are accepted. Colored dust avoids the Ender Chest's native purple effect without the white bloom of End Rod particles. |
| `storefront-display.particles.color` | `#42D6C7` | Aqua RGB color used when the selected particle is `minecraft:dust`. Six hexadecimal digits are accepted with or without `#`. |
| `storefront-display.particles.size` | `0.75` | Dust-particle size, clamped from `0.25` through `2.0`. It has no effect on data-free particle types. |
| `storefront-display.particles.radius` | `8.0` | Radius where the orbit begins, clamped from `1` through `16` blocks. |
| `storefront-display.particles.count` | `6` | Maximum particles per half-second effect update, clamped from `0` through `8`; density increases as the viewer approaches. |

These settings are independent from `floating-icon-*` and can also be changed
live with `/shops config set <key> <value>`. The click hitbox is sized from the
current Storefront panel width, scale, and rendered line count. It is removed
alongside the text whenever the display is inactive or its chunk unloads. The
landmark is only sent within
its configured view distance, and its animation is updated only while it has a
viewer. Particles are emitted only to the approaching player. ShopChest limits
each player to the six nearest particle-emitting Storefront Displays per update
so a dense marketplace remains bounded. Unloaded chunks have no transient
landmark entities or effects and are never force-loaded. Existing installations
still using either earlier default particle are migrated once to aqua `dust`
with count `6`, and the previous `-0.35` panel default is raised to `-0.15`.
Values differing from those earlier defaults are preserved.

### Item Name Localization

Vanilla product names are resolved automatically from the runtime
`ItemStack.translationKey()`. Holograms send an Adventure translatable
component to the client, allowing Minecraft or the active resource pack to
localize the name. ShopChest also supplies a readable fallback for plain-text
contexts and clients that do not know a future key. A new vanilla item therefore
does not require a generated language-file update.

`lang/items-<locale>.lang` is an optional administrator override file. New
installations receive an empty, commented template. Existing files remain
compatible and may use a full translation key, namespaced item key, simple key,
or Bukkit material name:

```properties
block.minecraft.oak_log=Timber
minecraft:oak_log=Timber
oak_log=Timber
OAK_LOG=Timber
```

Custom item names take precedence over these overrides. Blank values and known
failure sentinels such as `ERROR`, `unknown item`, and `not configured` are
ignored rather than displayed. Startup logs and `/shops admin debug` report
runtime translation-key coverage, loaded override count, and invalid override
count.

`hologram-format.yml` defines ordered line options, conditions, colors, and internal placeholders. All active lines are rendered in one TextDisplay panel, so wrapped custom item names cannot overlap the owner or price lines. Enchanted items show their enchantments and levels; potions show all base and custom effects with amplifiers and non-instant durations. Details retain client-side Minecraft translations, use the global item/separator colors, wrap at two entries per line by default, and show at most seven entries plus an overflow summary. Normal shops that cannot supply one complete configured purchase replace the buy price with the localized `[Out of stock]` state while retaining an independently enabled sell price; admin shops remain unlimited. The `hologram-colors` palette is server-wide and cannot be overridden by players. Missing modern display keys are added to existing configuration files automatically, and invalid values fall back to the documented default with a console warning. See [Hologram Placeholders](https://docs.1moreblock.com/staff-reference/custom-server-plugins/shopchest/placeholders/).

## Safety, Logging, and Maintenance

| Key | Default | Behavior |
| --- | --- | --- |
| `enable-economy-log` | `false` | Stores completed buy/sell transactions for `/shops recent` and vendor revenue reporting. Disabling it stops new history without deleting existing rows. |
| `cleanup-economy-log-days` | `30` | Deletes older economy logs at startup; `0` disables cleanup. This also controls how far back `/shops recent` can report. |
| `enable-debug-log` | `false` | Writes verbose diagnostics to `plugins/ShopChest/debug.txt`; restart after changing. |
| `remove-shop-on-error` | `false` | Deletes a database record when its world, container, or display space cannot be loaded. Keep disabled while diagnosing recoverable world-loading issues. |

ShopChest records a trade reservation even with `enable-economy-log: false`.
The prefixed `trade_receipts` and `trade_holds` tables protect against duplicate
execution while a payment or item delivery is unresolved. Each finished receipt
retains a transaction UUID, outcome, stage and timestamps. Its account, product,
location and price fields are cleared. Economy history cleanup does not delete
these safeguards. Include both tables in backups. Unresolved trades hold the
affected shop and accounts across restarts until staff verify the outcome.
Unresolved creation charges use the site and owner. Refunds use the shop and
owner. These holds apply even when `enable-economy-log` is false.

The former `enable-update-checker` key is obsolete. Existing configuration
files may retain it harmlessly, but new files omit it and ShopChest never makes
remote update requests.

## Protection Integrations

Each optional protection hook has an explicit startup setting:

- `enable-worldguard-integration`
- `enable-towny-integration`
- `enable-authme-integration`
- `enable-plotsquared-integration`
- `enable-uskyblock-integration`
- `enable-askyblock-integration`
- `enable-bentobox-integration`
- `enable-islandworld-integration`
- `enable-griefprevention-integration`
- `enable-areashop-integration`

Integrations and custom flags are registered during startup, so restart after
changing these values or the installed plugin set.

From build 857, `enable-worldguard-integration: false` keeps the protection
hook off while allowing read-only marketplace checks. Both `MARKETPLACE`
discovery and the website export require a running WorldGuard plugin, a loaded
marketplace world and the named region in that world. The export keeps the
previous files if it cannot verify the region.

`worldguard-default-flag-values.create-shop`,
`worldguard-default-flag-values.use-shop`, and
`worldguard-default-flag-values.use-admin-shop` set the three WorldGuard flag
defaults. `towny-shop-plots.residents`, `towny-shop-plots.mayor`, and
`towny-shop-plots.king` list allowed plot types by role. Use `RESIDENTIAL`
for Towny’s Default plots and `COMMERCIAL` for Towny’s Shop plots. Each
protection hook uses its own switch for shop creation and extension.
`areashop-remove-shops` selects the AreaShop lifecycle events that remove
shops; valid values are `DELETE`, `UNRENT`, `RESELL`, and `SELL`.

## Database

Database settings take effect only at startup. Reloading reconnects to the
existing database with the original table prefix.

`database.type` accepts exactly `SQLite` or `MySQL`.
`database.table-prefix` defaults to `shopchest_` and may contain only letters,
numbers, dashes, and underscores. SQLite stores its file in the plugin data
folder. MySQL uses `database.mysql.hostname`, `database.mysql.port`,
`database.mysql.database`, `database.mysql.username`, and
`database.mysql.password`; `database.mysql.ping-interval` defaults to `3600`
seconds and `0` disables keepalive pings. Keep database credentials private.

Provision the configured MySQL database and its account before connecting;
ShopChest creates its tables inside that database. SQLite creates its local
database file automatically.

Storefront Profiles, ordered Featured Listings, and Storefront Display anchors
use dedicated prefixed tables instead of adding player-written text or Ender
Chest coordinates to the authoritative shop rows. The display table has a
unique owner key and a unique world/block key, enforcing one display per player
and preventing two displays from sharing an anchor.
Advertising Passes, requests, and the global dispatch cooldown likewise use
separate durable tables. This separation lets discovery/presentation features
be moderated, rebuilt, or disabled without rewriting shop products, prices,
containers, or ownership.

Database selection, connection details, and table prefix should be changed only while the server is stopped. ShopChest reconnects during `/shops reload`, but moving existing data between SQLite and MySQL is not an automatic migration.

## Reload Versus Restart

`/shops reload` reloads normal configuration values, language files, the hologram format, CMI worth-price thresholds, storefront discovery policy, Storefront Display anchors, advertising terms and queue poller, shop visibility tasks, database connection, and shops in loaded chunks. The captured advertising ItemStack is loaded from its dedicated file rather than reconstructed from configuration. Use a full restart for `main-command-name`, database backend changes, debug-file creation, integration registration, or plugin dependency changes. Display and positioning settings changed through `/shops config set` refresh loaded shop holograms and Storefront Displays immediately, including any `hologram-colors.*` value.

`/shops admin debug` is independent of `enable-debug-log`. It collects a
bounded, privacy-conscious runtime snapshot on demand, while the debug log is a
verbose file intended only for deeper temporary troubleshooting.
