# Integrations

Paper 26.4.1 uses conventional Bukkit plugin dependencies. Keep optional hooks
at their configured values when updating an existing installation.

## Required Economy Stack

Vault is a hard dependency. ShopChest also requires an economy provider registered through Vault; Vault alone is not enough. All creation charges, refunds, buys, sells, balance checks, and displayed currency formatting use that provider.

ShopChest reserves physical trades before firing `ShopBuySellEvent`. This event
is a cancellable proposal before payment. Integrations must not grant rewards
based on observing it. Stock, permissions, buyer safety and the current economy
provider are rechecked before delivery. Only successful trades enter the optional
economy log. An interrupted or uncertain transaction stays held for staff review.
ShopChest respects a prior block-use denial. The separate hand-use result does
not authorize a denied block interaction. A provider with fixed currency precision
must be able to represent the exact price. ShopChest verifies both balances again
after the last provider callback. Cross-account side effects and ambiguous outcomes
require reconciliation before another trade on the affected accounts.

## Private Menu Chat Input

Shop menu replies are intercepted at the earliest event priority in both Paper's
modern chat event and Bukkit's legacy chat event. This keeps CMI's legacy chat
formatter from broadcasting an active menu prompt's reply before Paper handles
it. The shared prompt accepts a reply only once and applies it on the server
thread. Valid values, invalid values and `cancel` stay private while the prompt
is active. Ordinary chat resumes when the prompt has ended or expired.
Both handlers remain active regardless of CMI's selected chat implementation;
ShopChest needs no setting change when switching modes. CMI's own
`Settings/Chat.yml` setting `Chat.UsePaperType` selects legacy (`false`) or Paper
(`true`) chat and requires a full server restart when changed.

## 1MB Library AutoSell

From build 798, ShopChest blocks customer purchases while 1MB Library AutoSell is on for that
player. The message says: “You cannot buy this while AutoSell is on. Run
`/autosell toggle` to turn it off first.” This applies to normal and admin shops,
single bundles and sneaking stack purchases, and confirmation clicks. Selling
items to a shop remains available.

AutoSell can sell eligible ordinary items from the player's inventory, including
new purchases. ShopChest checks its current public reward-safety API before
charging money or moving items. The check deliberately does not depend on the
product's current AutoSell filter, world, cap, or cooldown. ShopChest never
dispatches a toggle command or requests automatic disabling.

If AutoSell is still saving its off state or settling a sale, the purchase waits
for a later player retry; no payment or delivery is queued. If the installed,
enabled AutoSell API cannot be checked, purchases fail closed with a staff-help
message. An absent or disabled AutoSell plugin does not block purchases. This
safety integration is automatic and has no permission bypass or config switch.

The bridge recognizes `1MB-CMIAPI-AutoSell` and `1MB-Lib-AutoSell`. Its isolated
adapter checks the public `preview(Player)` and
`prepare(Player, RewardDeliveryMode.MANUAL_CLAIM, String)` contracts, including
pending readiness. It uses reflection because the optional Library API is not a
published ShopChest dependency. It never reads private fields or player data
files. Incompatible API versions block purchases until compatibility is restored.
The shipped English and German messages have defaults for existing language files.

## Trading through a private Bolt lock

With Bolt 1.2.37, a customer can buy and sell at a registered shop whose
private stock lock belongs to the vendor. Customers keep their normal
`shopchest.buy` and `shopchest.sell` permissions. Leave the stock private.
No Bolt access grant, lock migration or change to WorldGuard is required.

ShopChest checks the main-hand click before Bolt handles it, matches the
private lock to the shop and checks both halves of a double chest. Bolt
still denies physical block and item use. The trade goes through the normal
region, permission, confirmation, AutoSell and journal checks. Replacing
the lock before settlement stops the trade. A pending Bolt command, a shop
management selection or a denial already present when ShopChest checks at
`LOW` cannot qualify. Both block and hand use must be denied at `NORMAL`
and `HIGHEST`. A conflicting result stops the trade and keeps the stock locked.

Only the reviewed Bolt service and its memory cache enable this integration.
Unknown versions retain normal protection behavior. The interaction marker
used to suppress the redundant lock notice is specific to Bolt 1.2.37.
Paper reports aggregate block and hand results. For an independent veto
on a sale while the block is already locked, cancel `ShopBuySellEvent` or
use a configured shop protection hook. A second identical block denial
cannot identify its source.

## BlueMap market

1MoreBlock uses **1MB-BlueMapAddons 0.3.7-038** to read ShopChest 1.16.2
shops and publish stock for loaded containers. MapHide and PlotMarkers
remain separate. Build 033 rejects schema 3. If the market reports
`Unsupported ShopChest database schema 3`, update the addon and restart
Paper. Leave ShopChest's schema and trade history intact.

1. Preserve the addon's configuration. Check the SQLite path and table
   prefix. Size `database.maximum-shops` for **all** saved shops before
   filtering. The default of 500 would reject the whole 1MoreBlock
   catalogue. The deployment used 1,000.
2. Check `/bmshops status` after the next refresh (30 seconds by default).
   Look for a recent success, published offers and no recurring errors.
   Use `/bmshops refresh` to request another check.
3. Compare a shop in a loaded area with `/shops inspect` and check its
   BlueMap listing after a trade. An inventory the addon cannot read
   shows unknown stock. Only a confirmed shortage means out of stock.

BlueMap filters offers by mapped world and supported product and bundle
sizes. Its count can differ from both the number of saved shops and the
dated website export for `/warp shops`.

## Optional Protection and World Integrations

| Plugin | ShopChest hook |
| --- | --- |
| WorldGuard | Registers `create-shop`, `use-shop`, and `use-admin-shop` state flags and checks them during creation and trading. It also supplies the region membership used by marketplace-scoped storefront discovery. |
| Towny | Restricts shop creation to configured plot types according to resident, mayor, and king context. |
| PlotSquared | Registers and evaluates shop flags for supported old and newer PlotSquared API layouts. |
| BentoBox | Registers a shop flag and checks island access. |
| GriefPrevention | Checks inventory permission on creation and extension. Uses the 16.18 permission API and retains the legacy 16.17 container check. |
| AreaShop | Removes shops on configured region lifecycle events; its listener is used with the WorldGuard-backed integration. |
| ASkyBlock / uSkyBlock / IslandWorld | Checks island ownership or access through the installed plugin API. |
| AuthMe | Ignores shop interactions from players who are not authenticated. |

Each hook has an `enable-*-integration` setting. Most are also listed as soft dependencies so they load before ShopChest when installed. Restart after adding, removing, updating, or toggling an integration.

`shopchest.external.bypass` lets trusted staff bypass integrated region, plot, island, or claim denials while using shops. `shopchest.create.protected` separately bypasses a cancelled creation event.

### `/warp shops` Discovery Scope

The default `storefront-discovery.location-scope: MARKETPLACE` includes a shop
only when WorldGuard confirms that it is in world `general` and region `shops`,
or the configured replacements. From build 857, this read-only lookup also
works with `enable-worldguard-integration: false`. Shop creation and trading
continue to respect the configured protection settings.

If WorldGuard itself is absent, disabled, or cannot answer the region lookup,
marketplace discovery fails closed. This affects public profiles, item search,
Featured Listing eligibility, and advertising. The export also stops and
preserves the previous pair.

`GLOBAL` is available for servers that intentionally want broader in-game
discovery. Ordinary coordinates remain non-clickable, and the reviewed website
snapshot remains limited to the configured `/warp shops` marketplace.

## AFK Shrine Token Advertising Currency

AFK Shrine Tokens are earned through the 1MB-Library `/afkshrine` trades, but
ShopChest does not depend on an AFK Shrine API or guess an internal PDC key.
An administrator holds one genuine token and runs
`/shops admin advertise currency capture`. ShopChest serializes that complete
ItemStack with amount normalized to 1 in its own data folder.

At purchase time a candidate stack is also normalized to amount 1 and accepted
only when Bukkit's `ItemStack.isSimilar` says it matches the captured template.
Plain `LIGHT_BLUE_DYE`, renamed dyes, copied display names/lore, and items with
missing, extra, or changed PDC/components are rejected. A missing or unreadable
template disables purchases rather than falling back to a weaker identity.

This capture boundary lets the AFK Shrine implementation evolve without making
ShopChest depend on a guessed token schema. After an intentional token format
change, staff should clear and recapture the new genuine item during a
maintenance window.

## CMI Advertising Audience

Advertising dispatch requires CMI's AFK information. With defaults, at least 16
players must be online and at least 50% must be non-AFK, rounded up: 8 active at
16 online, 9 at 17. The audience includes all online players. CMI being absent,
disabled, unavailable, or missing an online player's AFK state postpones the
request without spending a broadcast. Other shop features do not acquire a hard
CMI dependency.

The adapter reads CMI's existing in-memory user map using each online player's
actual server UUID and then the public AFK state. It runs on the server thread
and performs no offline-user loads, name resolution, database reads, or external
identity requests. It preserves Java and Floodgate/Bedrock UUIDs.

The owner must be online by default, but may enable **Allow ads while offline**
in the advertising menu or use `/shops advertise offline on`. The preference
persists per owner and never bypasses audience or stock requirements. The
owner may be AFK provided enough of the complete audience is non-AFK.

Low attendance and owner absence do not extend a pass beyond its default
seven-day deadline. Unused broadcasts, including a queued reservation, become
saved credits exactly once. Activating those credits starts a fresh default
seven-day window with up to three broadcasts, using only the credits owned and
without charging additional AFK Shrine Tokens.

## CMI Worth Price Advisory

CMI is an optional soft dependency. When installed and
`cmi-worth-price-warning.enabled` is true, ShopChest uses CMI's public
`WorthManager` API to compare proposed normal-shop unit prices with the
product's loaded `/sell` worth. It can flag direct resale opportunities and
unusually low or high ratios without blocking shop creation or trade-term edits.

ShopChest does not parse `Worth.yml`, schedule a file scan, or perform this
comparison during normal trades. It makes one lookup for a valid normal-shop
creation proposal before container selection, or after an amount/price edit is
saved while the player remains online. Edits use the shop's existing product
and updated terms. CMI remains responsible for interpreting item metadata and
its worth configuration. `/shops admin debug` reports whether the advisory is
active and which thresholds are loaded.

## Local Owner Names

Shop holograms resolve an owner's name by their authoritative server UUID: first
from an online player, then CMI's existing in-memory user record when available,
then Paper's local profile cache. This lookup does not read offline player NBT,
query a database, or contact an external identity service. CMI is optional, and
this cache lookup is independent of the CMI worth-warning setting.

Loaded holograms share the cached name, including a UUID fallback when no local
name is available. Names and Bedrock prefixes are preserved. An owner joining
updates their cached name; after the last hologram releases the entry, a later
display creation checks the local sources again. The periodic refresh applies
name changes even when the hologram format has no stock placeholders.

## Multiworld and Proxy Behavior

Multiverse-Core and MultiWorld are soft dependencies used to improve load ordering for persisted shops in multiple worlds. Shop records include world and block coordinates.

When `enable-vendor-bungee-messages` is enabled, ShopChest sends vendor notifications over the outgoing `BungeeCord` plugin channel. This is message forwarding, not shared shop storage. A network that needs common shops must configure a shared MySQL database and validate concurrent behavior in staging.

## Metrics and Updates

This custom fork does not include bStats or transmit usage metrics. It also
does not contact the original Spigot resource for update information. Plugin
updates are distributed as reviewed 1MoreBlock builds through normal server
maintenance.

## Permissions and Placeholders

LuckPerms can supply standard Bukkit permission grants. ShopChest checks those
permissions through Bukkit and reports LuckPerms in `/shops debug status`.
PlaceholderAPI can run alongside ShopChest and its status appears in the same
report. Tokens in `hologram-format.yml` are resolved by ShopChest. ShopChest
provides no PlaceholderAPI expansion or mcMMO hook.
