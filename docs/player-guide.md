# ShopChest Player Guide

## Introduction

ShopChest lets players turn supported storage containers into shops. A shop can sell items to other players, buy items from them, or do both. The floating item shows the product, while the hologram shows the owner, quantity, active prices, and useful enchantment or potion details.

## Shop Menu

Run `/shops` for your dashboard, or look at a shop and run `/shops menu` to
open that shop's details. When you are not looking at a shop, `/shops menu`
opens the dashboard. `/shops help` still shows the command reference in chat.

The dashboard brings together guided shop creation, your shops, shops needing attention, recent
transactions, Storefront Profile settings, advertising and help. Lists have
page controls. The blue border surrounds the content; the bottom row has your
player head to return home, a back arrow, page arrows when needed, a help book,
a Nether Star for the server's `/menu`, and a Barrier to close.
Gold lines in item lore highlight click instructions; ordinary details stay gray.

Click one of your shops to see its product, bundle prices, location and stock.
Shops in unloaded chunks are labelled unchecked. **Needs attention**
highlights low stock, full or unavailable containers, trade holds and
blocked display space. Refresh or reopen the page after restocking. Viewing a menu does not load remote chunks.
The back arrow on shop details returns to the same page and filter, even
after a refresh, a price change or a change of orientation. Your head always
returns to the dashboard.

Your loaded shop's details include owner controls for bundle amount, buy and sell
prices, and hologram orientation. Use Face me while in that shop's world, or
choose a fixed compass direction or automatic facing.
Other players see information without those controls. Existing shop commands
remain available, and their permission and ownership requirements still apply.

**Discover shops** helps you compare what you can buy or sell. Browse
categories, search for your exact held item or enter a name privately.
Results open in chat.

Storefront settings show the current name, advertisement line, description,
directions, Featured Listings and Storefront Display. These profile fields
describe your storefront as a whole, rather than renaming individual products.
Choose a text field and follow the private chat prompt; `cancel` abandons the
edit. The same text limits and publication rules apply as with profile commands.

Advertising shows the current pass and pending request alongside eligibility
and missing requirements. Purchases and advertisement requests require a
separate confirmation. The menu uses the existing AFK Shrine Token currency,
pass allowance, queue and cooldown rules.

Staff with relevant permissions also see an administration button. It is hidden
from ordinary players, and each staff action checks its own permission.
Left-click controls with an empty cursor. Menu icons cannot be taken, moved,
swapped or used as storage.

## Owner Dashboard

Choose **Owner dashboard** in `/shops`, or type `/shops menu dashboard`.
The chest shows active normal shops and complete bundles remaining.
A loaded, unobstructed shop counts as active when it has stock or space
for at least one enabled direction. Payment is checked at trade time.
A shop can be both active and low on stock.

- **Needs attention** opens `/shops menu attention`. By default, two or
  fewer complete bundles trigger a restock flag. A reminder names one
  shop. Click it for the list, with shops short of a full bundle first.
  Shops can load after you log in, so a reminder may arrive later.
  Stand near your shops and choose **Refresh** for a fresh count.
- Open a shop to see how many complete bundles remain. If it is missing from
  search, check the discovery message, its prices, its stock and free space.
  Choose **History for shop** to see trades at that shop alone.
- Choose **Today**, **7 days** or **30 days** for your normal shops' sales,
  purchases, income, spending and net amount. The best seller is the
  recorded product name with the most units sold. An extra period may
  appear if the server uses a different default.
- All periods include today so far in server time. Only recorded trades
  count. Logging gaps and deleted records can leave a period incomplete.
  The page warns when logging is disabled. Your personal shopping at
  other stores appears separately under `/shops recent`.

## Quick Start

1. Place a supported container with open space directly above it.
2. Hold the exact item you want the shop to trade.
3. Open `/shops` and click **Create a shop**. You can also use `/shops create`,
   the empty **My shops** list or the chest in Help. Set **Items per trade**,
   **Customers pay** and **Customers receive**. Each price covers the entire
   bundle. Enter answers privately in chat. Type `cancel` to keep the previous
   value. Zero disables that offer. At least one price must be positive.
4. Check your product, shop slots used, bundle prices and creation fee.
   Click **Choose a container** and right-click the container within 15 seconds.
   **Cancel creation** discards your draft for free. Keep the same item in
   hand while editing. If the fee changes, review it again.
5. Wait for the saved-shop confirmation before adding stock. Put stock in the container when players should be able to buy from you. Leave room in it when players should be able to sell to you.

Supported containers are normal and trapped chests, barrels, undyed and dyed
shulker boxes, and every copper chest oxidation and waxed variant available in
Paper 26.4.1. Ender chests, hoppers, furnaces, and other inventory blocks are not
shop containers. Use an ordinary chest or barrel to buy shulker boxes from
other players. A shulker box cannot accept another shulker box as stock.

Both halves of a double chest belong to one shop. If you see
**Record conflict** or two entries at the same spot, leave the chest and shop in
place. Give staff the shop IDs so they can check which one handles trades.

To remove a shop, run `/shops remove` and click its container. Sneaking with
an axe also requests removal when you break the last shop block. Wait for
confirmation, then break the ordinary container if you want to take it.
Breaking one half of a double chest keeps the shop on the other half.

When an enabled buy side cannot supply the full configured purchase amount, its
hologram price changes to `[Out of stock]`. A separately enabled sell side
remains visible and usable. Normal chest interactions update the display on the
next server tick. Automated transfers into and out of shops are blocked,
including owner/admin hoppers and hopper minecarts. Restock shops manually.
Changes made by commands or other plugins are also reconciled automatically in
small batches, usually within a few seconds without moving an item by hand.
Large numbers of loaded shops or a slow server can make this take longer.

Enchanted books and other enchanted products list their enchantments and
levels. Potions list their localized effects, amplifiers, and durations. Dense
items are kept readable with two details per line and a short overflow summary.
Standard vanilla item names use Minecraft's client-side language, including
items introduced by newer supported server releases. Renamed items retain the
name chosen by the player.

The direct command `/shops create 8 40 20` creates a shop that trades 8 held items at a time. Other players pay 40 to buy that bundle and receive 20 when selling that bundle to the shop.

Set either price to `0` to disable that direction. For example, `/shops create 16 100 0` only sells items to players.

When the server uses CMI, ShopChest may show a brief price-check warning before
you choose the container. It can point out a direct `/sell` resale opportunity or a
price far outside the server's configured worth. The warning is informational:
your entered price is unchanged and you can continue creating the shop.

## Edit an Existing Shop

Change one setting at a time, then click the shop within 15 seconds:

```text
/shops edit amount 16
/shops edit buy 75
/shops edit sell 0
/shops edit holograms faceme
```

The amount is the number of items in one trade. `buy` is what a customer pays
to buy that bundle, and `sell` is what the shop pays a customer for it. Setting
a price to `0` disables that direction, but at least one direction must remain
enabled.

Editing is free and does not consume another shop slot. It keeps the same
product, owner, container, and shop type. You can edit only shops you own, and
the server applies the same item and price rules used during creation.

When the server uses CMI price warnings, changing a normal shop's amount or
prices can also show a price-check warning after the edit is saved. The warning
does not reject or undo your change.

If a fixed hologram faces into a wall or across a double chest instead of
toward the customer aisle, run `/shops edit holograms faceme` and click the
shop while standing on the side where customers should read it. Both the text
panel and rotating item icon use that orientation. You can instead choose an
exact `north`, `south`, `east`, or `west` direction. Use
`/shops edit holograms reset` to return to the container's automatic facing.

## How Players Use It

You can buy and sell at a shop with the owner's private Bolt lock in place.
The owner can keep the chest locked and customers can trade without
access to the inventory.

By default, right-click buys from a shop and left-click sells to it. The server can invert those controls. Sneak while clicking to trade up to one full item stack instead of the shop's normal bundle size. A shop cannot complete a trade when the buyer, vendor, container, or inventory lacks the required money, items, or space.

If the server requires confirmation, the first click shows the item, actual
quantity, total and controls. Repeat that action within 60 seconds. A changed
quote asks for confirmation again. When a trade fails, check the message for
missing items, space or money. The shop owner's balance stays private.

Wait for the result of a trade before clicking again. Stay close to the same
shop and keep your inventory available. ShopChest checks your permissions,
the offer and available stock again before payment. A cancelled purchase
moves no money. If a delivery fails after payment, look for a confirmed refund
or a trade reference. Give that reference to staff and wait for them to check
the trade before trying again.

The default setup charges 5 economy units to create a normal shop and allows 5 normal shops per player. Server ranks and configuration may change both values. Admin shops are not counted toward player limits and have unlimited stock and funds.

### Buying with 1MB AutoSell

From ShopChest build 798, buying checks that your 1MB Library AutoSell is off
before charging you or moving items. This prevents eligible purchases from
being sold by AutoSell afterward. If AutoSell is on, you see:

> You cannot buy this while AutoSell is on. Run `/autosell toggle` to turn it off first.

Run `/autosell toggle`, confirm AutoSell says it is off, then click the shop
again. ShopChest does not turn it off for you. The check also applies to admin
shops, sneaking stack purchases, and confirmation clicks. You can still sell
items to shops while AutoSell is on.

If AutoSell is finishing a save or sale, wait briefly and retry the purchase.
You have not been charged. If the message says its safety check is unavailable,
contact staff. Once AutoSell is off, do not toggle it again just to retry buying.

## Find Shops and Browse Storefronts

Open **Discover shops** from `/shops`. Pick **I want to buy** or **I want
to sell**, then choose **Search by name**, **Search held item** or **Browse
marketplace**. Select a category or **All**. The back arrow remembers which
way you want to trade. Results appear privately in chat.

- `/shops search sell diamond` compares buyer payouts per bundle and per item.
  Check how many full bundles fit. `CAPACITY UNCHECKED` means the container
  is unloaded. The shop owner's funds are checked at trade time.
- `/shops search held` matches your exact sample, including its components.
  Keep it in hand while paging. Your off hand works if your main hand is empty.
- `/shops search category:books enchant:mending` finds Mending books.
- `/shops search potion effect:speed:2 duration:60` finds Speed II potions
  lasting at least a minute. Short details are visible without hovering.
  Hover the item for its full Minecraft tooltip.

Use an exact base item name to find eligible normal player shops selling that
material. Results include shops with verified stock and unloaded shops whose
stock has not yet been checked:

```text
/shops search stone_bricks
/shops search stone bricks
/shops search minecraft:stone_bricks
```

All three examples search the same vanilla material. Search is exact rather
than fuzzy: `stone_bricks` does not also mean cracked or mossy stone bricks.
Item metadata is still respected when stock is counted, so a shop is in stock
only when its container holds its exact configured item variant and full bundle
amount.

Results show four shops per page with bundle price, unit price, storefront, and
coordinates. Shops with verified stock appear first and show their available
full bundles. A database-known offer whose chunk is unloaded still appears with
a yellow `STOCK UNCHECKED` label and a message explaining that visiting will
load the chunk and verify current stock. The listing and price are known, but
ShopChest does not pretend the unseen chest inventory is current and never
force-loads it for search. Confirmed out-of-stock shops are summarized but not
listed. Admin shops, suspended storefronts, and shops that only buy items from
customers are excluded from this default buying view.

By default, public discovery includes only shops inside the server's
`/warp shops` marketplace region. Shops elsewhere can still trade, but do not
appear in public profiles or search unless staff enable a wider discovery scope.

If an item cannot be resolved, ShopChest may show up to three clickable exact
material suggestions that are actually present in the public shop catalogue.
Suggestions never broaden the search until you choose one.

The seller's storefront name opens their public profile. Locations are useful
directions but do not teleport ordinary players. Use the clickable
`/warp shops` link to visit the marketplace. Trusted staff with the shop-list
permission receive a separately checked teleport action.

Hover a shop's item row, price line, or location in a Storefront Profile to see
its unique shop ID. An enchanted book or potion keeps its exact Minecraft item
tooltip on the item name itself, so hover its bullet, quantity, price, or
location when you need the shop ID.

When you browse your own storefront's shop pages, each row shows its shop ID.
Eligible Customer-Buy Offers include a clickable Feature action, while current
Featured Listings include Remove and, for later selections, Make primary. The grey
`/shops profile featured add <shop-id>` prompt opens this picker, and pressing
Tab after `/shops profile featured add ` suggests your eligible shop IDs.

On BlueMap, **unknown** stock means the map couldn't check the inventory.
Visit the shop to check it in person. Stock updates on the next map refresh
while the shop is loaded.

The [searchable marketplace snapshot](https://docs.1moreblock.com/player-guides/custom-server-plugins/shopchest/marketplace-snapshot/)
can also be searched by owner or item. It clearly shows when its data was
captured and may be older than the live server. Use the in-game search for a
fresher stock check.

## Create a Public Storefront Profile

A Storefront Profile describes the seller, while the underlying shop records
continue to manage products, prices, stock, and locations. Create at least one
normal shop eligible for public discovery, then set any of these optional
plain-text fields:

```text
/shops profile set name JahLion's special gear shop!
/shops profile set advertisement Need protection? I sell OP armor and weapons
/shops profile set description Overpowered suits, weapons, and adventure gear
/shops profile set location At /warp shops, look for the lion head on the left
```

`name` is limited to 32 characters, `advertisement` to 80, `description` to
180, and `location` to 120. Formatting codes, MiniMessage tags, links,
placeholders, line breaks, control characters, and hidden formatting characters
are rejected. Staff can moderate public text without changing the player's
shops.

Preview your own or another seller's profile, then browse its four-shops-per-page
listing:

```text
/shops profile
/shops profile shopowner JahLion
/shops profile shopowner JahLion shops 2
/shops profile shopowner 00000000-0000-0000-0000-000000000000
```

The overview counts your public shops that sell to players and those that
buy from players. Unavailable shops and shops on a trade hold stay out of
public profiles. If none qualify, your profile stays private. Each shop page
shows the price for each direction. When you buy, check the stock. When
you sell, look for room for at least one matching bundle. An unchecked
container still needs a capacity check.

Choose up to three ordered Featured Listings for advertising. `/shops list`
shows each owned shop's `#ID`:

```text
/shops profile featured add 123
/shops profile featured add 456
/shops profile featured primary 456
/shops profile featured remove 123
/shops profile featured clear
```

The first Featured Listing is the primary advertised product. Choose
**Make primary** on another selection to move it to the front and keep the
other two in order. The primary shop needs stock before an ad can run. Only your eligible normal shops that sell to customers can be
featured. Remove a field without affecting the others with, for example,
`/shops profile clear description`.

## Place Your Storefront Display

Once you have an eligible normal shop, you can turn one Ender Chest into the
anchor for your persistent Storefront Display:

```text
/shops profile display create
```

Right-click the chosen Ender Chest within 15 seconds. Leave the block directly
above it empty. The panel shows your Storefront Profile name, owner name,
advertisement wrapped across up to two lines, bounded description and
directions, and live counts for shops selling to and buying from players. Its
wider Ender Chest-only panel uses the server's shop-hologram theme at a smaller
size and faces each viewer. A slowly rotating End Crystal item marks the panel
from a distance. As a player approaches, a soft aqua particle orbit becomes denser
around the chest and remains distinct from its native purple particles. These
are visual-only display effects: no live End Crystal entity is spawned, so it
cannot explode, drop, or interact with the world.

Right-click anywhere on the visible profile panel to open the same public view
as `/shops profile shopowner <owner>`. This still requires the normal
`shopchest.profile` permission. By default, a server-enforced three-second
cooldown applies per viewer across all Storefront Displays; extra rapid clicks
are ignored silently.

The Ender Chest is only a display anchor. It remains an ordinary personal Ender
Chest, is never a tradable Shop inventory, does not consume a normal-shop slot,
and is unrelated to paid storefront advertisements. Each player may have
exactly one Storefront Display, so choose the location carefully. Check or
remove it with:

```text
/shops profile display status
/shops profile display remove
```

Removing the display does not break the Ender Chest. Breaking the Ender Chest
through an otherwise permitted block break removes the display and releases
the one-display allowance. Its text disappears while the storefront is staff
suspended, when the chunk is unloaded, or while the block above is obstructed;
the saved anchor returns automatically when those temporary conditions clear.
The landmark item is only sent to nearby players, and the orbit particles are
sent separately to each nearby viewer. Neither effect force-loads the chunk.

## Advertise Your Storefront

Storefront advertising uses AFK Shrine Tokens earned through `/afkshrine`
trades. With the default beta settings, one Advertising Pass costs 5 exact
tokens, lasts 7 days, and includes 3 successful public broadcasts. Passes do
not stack, a seller can broadcast at most once every 24 hours, and the whole
server waits at least 30 minutes between advertisements. An advertisement runs
only while at least 16 players are online and at least half are non-AFK according
to CMI: 8 active players at 16 online, 9 at 17, and so on. With a smaller or
unverified audience it waits without spending the reserved broadcast.

By default, you must also be online. The advertising menu has an **Allow ads
while offline** toggle, also available through `/shops advertise offline on`.
Use `off` to require your presence again. This choice is saved for your account;
allowing offline ads never bypasses the audience, stock or cooldown requirements.

The pass has a firm one-week deadline. Every unused broadcast, including a
waiting request, becomes a saved **Advertising Credit** when the window ends.
If one of three broadcasts ran, you retain two credits. Credits do not expire
while saved and are separate from physical AFK Shrine Tokens.

Rebuild or restock your storefront, then choose **Use saved credits** in the
advertising menu or preview `/shops advertise credits`. Confirming starts a new
week using your saved allowance, up to three broadcasts with the default
settings. Two credits give two broadcasts, not a new set of three. Extra credits
remain saved, and your existing owner cooldown is preserved. No new tokens are
charged. Unused credits can carry forward again after that week.

Start with `/shops advertise`. The command shows the pass or queue state and
clickable previews. A purchase preview never charges automatically: its
one-use confirmation expires after 60 seconds. Once a pass is active, the same
dashboard previews an advertisement built from the profile and Featured
Listings. Confirming that preview either broadcasts when eligible or creates
one durable queued request.

```text
/shops advertise
/shops advertise pass
/shops advertise status
/shops advertise cancel
/shops advertise credits
/shops advertise offline on
/shops advertise offline off
```

The primary Featured Listing must have one complete exact bundle in stock when
you queue the advertisement and is checked again before broadcast. A temporarily
out-of-stock primary listing waits in the queue; an invalid or expired request
closes without spending its reserved broadcast. Cancelling a waiting request
returns the reservation to the pass. Only a successful broadcast consumes one
of the three uses. If a committed advertisement is withheld before sending
because eligibility changed, its allowance is returned as one saved credit.
`/shops advertise status` shows saved credits, your offline preference, the
online audience and active-player requirement.

An advertisement sends online players a title, subtitle, chat message,
configured sound, and a clickable storefront profile. It includes a
`/warp shops` link when the primary listing is at the marketplace. The message uses
the storefront advertisement line first, then the description, then a neutral
fallback.

Only items that exactly match the administrator-captured AFK Shrine Token count
toward a purchase. Plain or renamed dyes and copied name/lore lookalikes are not
accepted. If a purchase is interrupted, ShopChest uses the saved transaction to
finish pass delivery or return the exact tokens. If recovery needs staff help,
follow the status message before attempting another purchase.

## Commands

- `/shops` - Open your shop dashboard.
- `/shops menu` - Open the targeted shop's details, or your dashboard when no shop is targeted.
- `/shops help` - Show the player commands available to you. Permitted staff actions appear in a separate section.
- `/shops info` - Show a short introduction, numbered creation instructions, the installed version, and clickable links to your shop health and this guide.
- `/shops create <amount> <buy-price> <sell-price>` - Prepare a shop using the held item, then click a supported container within 15 seconds.
- `/shops edit <amount|buy|sell> <value>` - Change one setting, then click one of your shops within 15 seconds.
- `/shops edit holograms <reset|faceme|north|south|east|west>` - Reorient both shop displays without rotating or recreating the container.
- `/shops limits` - Show used and available normal-shop slots.
- `/shops list [page]` - List every shop you created and summarize how many are ready, need attention, are out of stock, full, blocked, unavailable, or unchecked. Hover a compact row for its prices, stock, type, world, and coordinates. Known problem shops are marked `[Out of stock]`, `[Full]`, `[Blocked]`, or `[Unavailable]`; distant unloaded shops remain unchecked rather than being treated as broken. The locations are informational and do not teleport you.
- `/shops recent [page]` - Review recent purchases and sales, including trades at your normal shops and the money you earned or spent. Hover a compact trade row for its date, per-item price, and shop location. History is available only for trades recorded by the server.
- `/shops search [buy|sell] <item|held|category:all> [filters] [page]` - Compare public offers, four per page.
- `/shops profile [shops [page]]` - View your Storefront Profile and scoped public shops.
- `/shops profile shopowner <player|uuid> [shops [page]]` - View another seller's Storefront Profile and scoped public shops; player names are suggested after `shopowner`.
- `/shops profile set <name|advertisement|description|location> <text>` - Set one public profile field.
- `/shops profile clear <field>` - Clear one public profile field.
- `/shops profile featured <add|remove|primary> <shop-id>` - Manage up to three ordered Featured Listings. Use `featured clear` to remove all.
- `/shops profile display <create|remove|status>` - Place, remove, or inspect your one persistent Ender Chest-anchored Storefront Display.
- `/shops advertise` - Open the Advertising Pass, preview, and queue dashboard.
- `/shops advertise status` - Show the active pass, remaining broadcasts, cooldown, and open request.
- `/shops advertise cancel` - Cancel a waiting request and return its reserved broadcast.
- `/shops inspect` - Inspect the shop you are looking at immediately. If none is in sight, click one within 15 seconds. Shop owners and staff can also see its unique shop ID. `/shops info shop` is a compatibility alias.
- `/shops open` - Enter open mode, then click one of your shops within 15 seconds.
- `/shops remove` - Enter removal mode, then click one of your shops within 15 seconds.

The server may configure a different main command, but `/shops` is the default.

When recorded trades changed your shop balance while you were offline, joining
shows a compact revenue summary. Hover **View recent trades** for its action and
click it to run `/shops recent`.

## Permissions and Rank Requirements

Shop creation, buying, and selling are available to everyone by default. Opening or removing another player's shop, creating admin shops, bypassing protection rules, and administrative commands require elevated permissions. Rank-specific shop limits can be assigned by the server.

## Costs, Limits, and Cooldowns

- Normal shop creation costs 5 by default. The actual charge is shown by the server's economy formatting.
- The default limit is 5 normal shops. `/shops limits` shows the value that applies to you.
- The fallback click step after create, inspect, open, or remove expires after 15 seconds.
- Storefront Display placement also expires after 15 seconds, and each player may own exactly one display.
- There is no recurring shop fee or reward in ShopChest.
- Creation refunds are disabled by default. When enabled, only the creator receives the configured current creation price after removing their own shop.
- A matching second click within 60 seconds may be required for a purchase or sale when confirmation is enabled. Changing direction, terms, product, or normal-versus-stack mode prompts again.

## Important Notes

- Every block occupied by the shop container must have air directly above it so ShopChest can display the product and hologram.
- Shop products retain their item metadata. Hold the exact item variant you intend to trade.
- Keep sale stock in the container and leave enough empty capacity for purchases from players.
- Protection plugins may prevent creation or trading in a region, plot, island, or claim.
- Creative-mode trading is blocked. Creative players can still use the configured item-selection workflow when creating a shop.
- Holding the configured information item, a stick by default, and clicking a shop shows its details.

## Related Features

ShopChest uses the server's Vault economy and can respect region, plot, island, claim, and authentication plugins configured by staff. Those integrations do not add player placeholders or separate player commands.

## Technical Documentation

For command syntax, permissions, configuration, and troubleshooting, see the
[ShopChest technical documentation](https://github.com/mrfdev/1MB-Plugins-Docs/tree/main/project-docs/shopchest/).
