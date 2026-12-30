# ShopChest

ShopChest is 1MoreBlock's persistent container-shop plugin for Paper. Players
attach a shop to a supported storage container, stock it with an exact item
variant, and trade through a Vault-compatible economy. Each shop has a compact
TextDisplay panel and a floating, rotating ItemDisplay showing the product.

This repository is a maintained fork of
[EpicEricEE/ShopChest](https://github.com/EpicEricEE/ShopChest), based on later
compatibility work from
[Flowsqy/ShopChest](https://github.com/Flowsqy/ShopChest). It is maintained as a
Paper-first 1MoreBlock build.

Player-facing documentation is published at
<https://docs.1moreblock.com/player-guides/custom-server-plugins/shopchest/>.

**ShopChest 1.16.2 build 865 is live on 1MoreBlock.** It prevents a second
shop from being created on a saved container, including either half of a
double chest. It also includes the Bolt trading and stock reminder fixes.
See the [changelog](CHANGELOG.md), [live verification](docs/verification/shopchest-1162-865-live-2026-12-31.md)
and [release roadmap](TODO.md#release-roadmap).

## Compatibility

| Component | Supported target |
| --- | --- |
| Minecraft / Paper | latest Paper 26.4.1 |
| Server runtime | Oracle JDK 27 |
| Plugin bytecode | Java 25 |
| Build toolchain | Gradle wrapper with Oracle JDK 25 |
| Automated tests | Oracle JDK 27 |
| Required plugins | Vault and a Vault-compatible economy provider |
| Optional price advisory | CMI |
| Optional purchase protection | 1MB Library AutoSell; buyers must turn it off with `/autosell toggle` |
| Plugin version | 1.16.2 |
| Release status | Build 865 live on 1MoreBlock since 31 December 2026 (CET) |

The build selects the newest official release in the 26.4.1 family and
checks the API against that exact server. The plugin requires Java 25 bytecode.

The [Bolt integration](docs/integrations.md#trading-through-a-private-bolt-lock)
lets customers trade while stock stays private. Installations that publish
shops on BlueMap should also check the
[schema 3 reader](docs/integrations.md#bluemap-market).

The [build configuration](gradle.properties) fixes only `shopchestPaperVersion=26.4.1`.
The JAR records the resolved build, channel, API and server SHA-256 for reproducible
testing. The deployable JAR uses
Paper APIs directly and does not contain version-specific NMS, CraftBukkit
reflection, or legacy Spigot compatibility modules.

Spigot and Paper releases before 26.4.1 are not supported by this artifact. A newer
Paper release is considered compatible only after a clean build, contract
tests, test-server startup, and focused shop testing pass.

## Features

### Shops and trading

- Normal player shops and unlimited-stock admin shops
- One shop per container. A saved shop blocks repeat creation even while
  the chunk loads. Older [record conflicts](docs/troubleshooting.md#reviewing-two-shop-ids-on-one-container)
  require individual review.
- Combined restock reminders link to `/shops menu attention`. Owners can
  refresh near their shops to check stock that was unavailable at login.
- Reserved trades, checked Vault balance changes and exact inventory transfers.
  Interrupted or ambiguous trades stay held for [staff review](docs/release-readiness.md#trade-recovery).
- Independent buy and sell prices; setting either price to `0` disables that
  trade direction
- Normal chests, trapped chests, barrels, every dyed and undyed shulker box,
  and every vanilla copper chest oxidation and waxed variant
- Exact item matching that retains custom names, enchantments, potion data, and
  other item metadata
- Complete-bundle stock checks, including an `[Out of stock]` display when a
  shop cannot supply its configured trade amount
- Immediate stock-display updates for normal inventory actions plus a bounded
  main-thread reconciliation sweep for plugin or command-driven changes that
  do not emit a reliable inventory event
- Configurable creation cost, refunds, price bounds, confirmation clicks,
  automatic amount calculation, and a default 250 ms interaction cooldown
- Per-player shop limits and optional material-specific creation permissions
- Player-local success and failure sounds and particles
- Optional CMI worth advisory for unusually high, low, or directly resellable
  prices during creation and after trade-term edits; warnings never change or
  block the entered price

### Displays and item names

- One modern Paper `TextDisplay` panel with configurable lift, width, scale,
  background color, background opacity, orientation, and semantic pastel colors
- A separate floating and rotating Paper `ItemDisplay` product icon
- Client-localized vanilla item names from Paper/Adventure translation keys, so
  future vanilla items do not require a manually generated name list
- Custom item names remain visible; configured locale overrides remain
  available for intentional server-specific naming
- Enchantment names and levels, including stored enchanted-book enchantments
- Potion effect names, amplifiers, and durations
- Compact wrapping and truncation for long names and detail-heavy products
- Per-player display visibility with configurable distance and line-of-sight
  checks

### Management and reliability

- Player shop lists, stock state, locations, and native item hover details for
  enchanted books and potions in profile and search results; public profile
  listing rows reveal their unique shop ID on hover, while owners also see IDs
  and one-click Featured Listing controls
- Separate public Storefront Profiles with safe plain-text name, advertisement,
  description, location hint, and up to three ordered Featured Listings
- One persistent Storefront Display per owner, anchored to a non-tradable Ender
  Chest and rebuilt from live profile and public-shop data across chunk loads,
  with an independently sized and positioned panel whose advertisement wraps
  across two lines, a right-click target that opens the owner's profile with an
  enforced per-player cooldown, a rotating End Crystal item, and a proximity-only
  orbit of configurable aqua dust particles
- Discover shops by material, held item or category. Compare what you pay
  or receive, filter enchantments and potion effects, and see verified stock
  or room before unchecked offers. Pages interleave owners without loading chunks.
- Durable AFK Shrine Token Advertising Passes with exact captured-ItemStack
  currency matching, one-use purchase confirmation, owner/global cooldowns,
  a default 16-player audience with at least half non-AFK, saved owner consent
  for offline ads, FIFO queueing, and unused weekly broadcasts returned as
  credits for a fresh pass window
- Review-only JSON/CSV marketplace snapshot export for the dated, searchable
  player website; exports never publish themselves
- Read-only shop-health summaries for ready, out-of-stock, full, blocked,
  unavailable, and unloaded shops
- Recent purchase and sale history with earned, spent, and net totals when
  economy logging is enabled
- Owner dashboard with complete bundles, restock reminders, per-shop history,
  recorded sales and spending for today, seven days and 30 days
- Private staff history and read-only receipt and hold lookup
- Staff shop lookup with authorized click-to-teleport rows
- Batched, read-only staff audits for persisted records, container state, and
  conflict/stale candidates without force-loading chunks
- Privacy-conscious support status plus command, permission, and internal
  hologram-placeholder catalogs through `/shops debug`
- SQLite by default or MySQL for shared/networked storage
- Built-in legacy schema migration and database-backed unloaded-chunk lookup
- Protection hooks for WorldGuard, Towny, PlotSquared, BentoBox,
  GriefPrevention, AreaShop, AuthMe, ASkyBlock, uSkyBlock, and IslandWorld
- Optional BungeeCord plugin-channel vendor notifications
- No bStats metrics collection and no remote update checker

Unsupported containers include ender chests, hoppers, furnaces, and other
inventory blocks not listed above.

Automated transfers into and out of registered shops are blocked, including
owner/admin hoppers and hopper minecarts. Restock shops manually. Build 795
removes snapshot-heavy transfer checks; see the
[verification record](docs/verification/automated-transfers-2026-09-26.md).

## Installation

### Requirements

1. Paper 26.4.1 running on Oracle JDK 27.
2. Vault.
3. A Vault-compatible economy plugin registered before ShopChest enables.
4. The shaded `1MB-ShopChest-v1.16.2-<build>-j25-26.4.1.jar`.

Vault alone does not provide an economy. ShopChest disables itself when Vault,
an economy provider, or its configured database is unavailable.

### Fresh installation

1. Stop the server cleanly.
2. Put Vault and the chosen economy provider in the server's top-level
   `plugins/` directory.
3. Put the shaded ShopChest jar in `plugins/`. Remove older ShopChest jars so
   exactly one top-level ShopChest jar remains.
4. Start the server and confirm that ShopChest enables without an exception.
5. Review `plugins/ShopChest/config.yml` and
   `plugins/ShopChest/hologram-format.yml`.
6. With the default `MARKETPLACE` discovery scope, verify that WorldGuard has
   the configured world and region.
7. Capture and verify one genuine AFK Shrine Token with
   `/shops admin advertise currency capture` and
   `/shops admin advertise currency status`; capture does not consume it.
8. Run `/shops info`, `/shops limits`, and controlled shop, profile, display,
   search, advertising, buy, and sell tests before opening the server to
   players.

Do not hot-swap ShopChest or use a plugin manager to reload its jar. Use a clean
server stop and start.

### Updating

1. Stop the server.
2. Back up the complete `plugins/ShopChest/` directory. For MySQL, also back up
   the configured ShopChest tables.
3. Use a single replacement JAR. Either replace the stopped plugin directly
   or stage it in Paper's configured `plugins/update/` directory.
4. Preserve `config.yml`, `hologram-format.yml`, language files,
   `advertising-currency.yml`, and database data.
5. Start the server, verify a single active ShopChest JAR and check the
   migration and enable messages. Then test
   `/shops info`, `/shops reload`, existing displays, shop creation, both trade
   directions, storefront profiles, search, advertising status, and queue
   cancellation.

Modern display, feedback, cooldown, palette, and CMI advisory settings managed
by the built-in config migration are added without overwriting existing values.
Review newly added settings after an update. Database migrations can create
backup tables, but do not migrate data between SQLite and MySQL. ShopChest
creates its profile, display and advertising tables automatically.

Version 1.16.1 adds creation dates for new shops and three history indexes.
Existing shops retain an unknown age. Check for schema 3 in `/shops debug status`.
For rollback, restore the matching pre-upgrade data and plugin together.
See [updating ShopChest](docs/installation.md#updating) for the full procedure.

A normal shulker-box shop cannot trade shulker boxes. Use a chest or barrel
for those products. ShopChest checks this before charging the creation fee.

## Player Quick Start

1. Place a supported container with open space directly above every block it
   occupies.
2. Hold the exact item variant the shop should trade.
3. Open `/shops` and choose **Create a shop**, or use `/shops create`.
   Set a bundle amount and at least one price, then review the fee and click
   **Choose a container**. The command with all three numbers still works.
4. Right-click the container within 15 seconds. Wait for the saved-shop message.
5. Put products in the container so players can buy from it. Leave enough empty
   capacity so players can sell products to it.

Example:

```text
/shops create 8 40 20
```

This shop trades 8 held items at a time:

- A customer pays `40` to buy 8 items from the shop.
- A customer receives `20` for selling 8 items to the shop.

Set a price to `0` to disable that side:

```text
/shops create 16 100 0
/shops create 64 0 25
```

The first shop only sells bundles to customers. The second only buys bundles
from customers.

By default, right-click buys from a shop and left-click sells to it. Sneaking
while clicking trades up to one full item stack instead of one configured
bundle. Server configuration can invert or otherwise adjust these controls.

To find a buyer for the exact item in your hand, run `/shops search sell held`.
To shop for a potion, try `/shops search category:potions effect:speed:2`.
Open `/shops menu dashboard` to see your own sales and restock needs.

### More player commands

```text
/shops info
/shops edit amount 16
/shops edit holograms faceme
/shops limits
/shops list
/shops recent
/shops search stone_bricks
/shops profile
/shops profile display create
/shops advertise
/shops inspect
/shops open
/shops remove
```

## Commands

The main command is read from `main-command-name` in `config.yml` and defaults
to `/shops`. It is registered dynamically, so changing the command name
requires a clean server restart.

### Player commands

| Command | Description | Permission |
| --- | --- | --- |
| `/shops` | Opens your shop dashboard; console senders receive the command index. | None |
| `/shops menu dashboard` | Shows shop health, restock needs, and summaries for today, 7 days and 30 days. | `shopchest.recent` for financial details |
| `/shops menu attention` | Opens your shops needing attention, including low stock. | None |
| `/shops menu` | Opens the shop in sight, or your dashboard when no shop is targeted. | Individual controls retain their existing permissions |
| `/shops help` | Shows the player and permitted staff command index in chat. | None |
| `/shops info` | Shows an introduction, creation steps, version, player-guide link, and a shortcut to shop health. | None |
| `/shops create` | Opens guided creation for a normal shop using your held item. | The same directional and material checks as the command below |
| `/shops create <amount> <buy-price> <sell-price> [normal]` | Selects the held item and starts a 15-second container selection. | `shopchest.create`, or matching directional/material nodes |
| `/shops edit <amount\|buy\|sell> <value>` | Changes one trade setting after a 15-second selection of an owned shop. | The same directional/material nodes required to create the resulting shop |
| `/shops edit holograms <reset\|faceme\|north\|south\|east\|west>` | Changes the text panel and floating-icon orientation after selecting an owned shop. | The same ownership and admin-shop rules as other edits |
| `/shops limits` | Shows used slots and the effective normal-shop limit. | None |
| `/shops list [page]` | Lists owned shops with whole-list health counts. Hover rows for prices, stock, type, world, and coordinates. | None |
| `/shops recent [page]` | Shows recorded purchases, sales, shop income, spending, and net change. | `shopchest.recent` |
| `/shops search [buy\|sell] <item\|held\|category:all> [filters] [page]` | Find public offers in either direction. A plain material search defaults to buying. | `shopchest.search` |
| `/shops profile [shops [page]]` | Shows your own public Storefront Profile or paginated listings. | `shopchest.profile` |
| `/shops profile shopowner <player\|uuid> [shops [page]]` | Shows another shop owner's public Storefront Profile or paginated listings. Player names are suggested only after `shopowner`. | `shopchest.profile` |
| `/shops profile set <name\|advertisement\|description\|location> <text>` | Sets one safe plain-text storefront field. | `shopchest.profile` |
| `/shops profile clear <field>` | Clears one storefront field without changing shops or the remaining profile. | `shopchest.profile` |
| `/shops profile featured <add\|remove\|primary> <shop-id>` | Manages up to three ordered Featured Listings. Use `featured clear` to remove all selections. | `shopchest.profile` |
| `/shops profile display <create\|remove\|status>` | Manages the player's one persistent Ender Chest-anchored Storefront Display. | `shopchest.profile` |
| `/shops advertise [pass\|status\|cancel\|credits]` | Previews or manages a token-funded pass, saved broadcast credits and queued request. | `shopchest.advertise` |
| `/shops advertise offline <on\|off>` | Allows or disallows advertising while the owner is offline; defaults to off. | `shopchest.advertise` |
| `/shops inspect` | Immediately inspects the shop in sight; otherwise starts a 15-second selection. Owners and staff see its unique ID. | None |
| `/shops info shop` | Compatibility alias for `/shops inspect`. | None |
| `/shops open` | Starts a 15-second selection to open a shop container. | `shopchest.openOther` for another player's shop |
| `/shops remove` | Starts a 15-second shop removal selection. | Elevated nodes apply to other players' and admin shops |

### Staff commands

| Command | Description | Permission |
| --- | --- | --- |
| `/shops create <amount> <buy-price> <sell-price> admin` | Creates an unlimited-stock admin shop. | `shopchest.create.admin` |
| `/shops admin` | Shows the permitted administration commands. | Any `shopchest.admin.*` action permission |
| `/shops admin recent <player\|uuid> [page]` | Opens private history for a player using a server UUID or an exact cached name. | `shopchest.admin.recent` |
| `/shops admin trade <reference>` | Looks up a full receipt UUID and displays its state, stage, timestamps and active holds privately. | `shopchest.admin.trade` |
| `/shops admin list <player> [page]` | Lists a player's shops. In-game rows can teleport authorized staff. | `shopchest.admin.list` |
| `/shops admin audit [player\|all] [filters] [page]` | Runs a paginated dry-run maintenance audit over all shops or one player UUID or cached name. | `shopchest.admin.audit` |
| `/shops admin storefront <player> <hide\|show\|suspend\|unsuspend\|clear>` | Moderates storefront text or public discovery independently from shop records. | `shopchest.admin.storefront` |
| `/shops admin storefront <player> display remove` | Removes a persistent Storefront Display without changing the Ender Chest, profile, or shops. | `shopchest.admin.storefront` |
| `/shops admin advertise currency <status\|capture\|clear>` | Manages the authoritative AFK Shrine Token ItemStack template; no template means purchases fail closed. | `shopchest.admin.advertise` |
| `/shops admin export marketplace` | Writes a review-only public marketplace JSON/CSV snapshot without publishing it. | `shopchest.admin.export` |
| `/shops debug [status]` | Generates a copyable platform, dependency, database, config, translation, and shop-state report. | `shopchest.admin.debug` |
| `/shops debug <commands\|permissions\|placeholders> [page]` | Lists documented runtime commands, declared and dynamic permissions, or internal hologram placeholders. | `shopchest.admin.debug` |
| `/shops admin debug` | Compatibility alias for `/shops debug status`. | `shopchest.admin.debug` |
| `/shops removeall <player>` | Removes normal and admin shops for a locally known player or UUID. Reports held or failed removals separately. | `shopchest.remove.other` |
| `/shops reload` | Reloads config, language, hologram format, database connection, visibility tasks, and loaded shops. | `shopchest.reload` |
| `/shops config set <property> <value>` | Validates and saves an editable setting. The reply explains when it takes effect. | `shopchest.config` |
| `/shops config add <property> <value>` | Adds a validated entry to a supported list. | `shopchest.config` |
| `/shops config remove <property> <value>` | Removes a list entry by value. | `shopchest.config` |

### Command examples

```text
# Sell 8 held items to customers for 40 and buy them back for 20
/shops create 8 40 20

# Customer-buy-only shop
/shops create 16 100 0

# Customer-sell-only shop
/shops create 64 0 25

# Find sellers of stone bricks, with verified stock first
/shops search stone_bricks

# Find buyers with room for a matching bundle
/shops search sell held

# Compare Speed II potions lasting at least one minute
/shops search category:potions effect:speed:2 duration:60

# Set and preview a public Storefront Profile
/shops profile set name JahLion's special gear shop!
/shops profile set advertisement Need protection? I sell OP armor and weapons
/shops profile

# Place the one persistent Storefront Display, then right-click an Ender Chest
/shops profile display create

# Choose the first advertised product, then preview the ad dashboard
/shops profile featured add 123
/shops advertise

# Change one setting on an owned shop, then click it within 15 seconds
/shops edit amount 16
/shops edit buy 75
/shops edit sell 0

# Face both displays toward the side where you stand when clicking the shop
/shops edit holograms faceme

# Use an exact direction, or return to the container's automatic front
/shops edit holograms west
/shops edit holograms reset

# Unlimited admin shop
/shops create 1 100 0 admin

# Show another player's registered shops
/shops admin list mrfloris

# Audit every persisted shop, or only one player UUID or cached name
/shops admin audit
/shops admin audit mrfloris
/shops admin audit world:general product:diamond state:ready age:newer-7d
/shops admin recent mrfloris 2

# Use a four-block hologram visibility distance
/shops config set maximal-distance 4

# Set the default normal-shop limit
/shops config set shop-limits.default 10
```

Display settings such as `hologram-text-scale`, `hologram-lift`, and
`maximal-distance` update loaded displays immediately. Command registration,
database selection, debug-file creation, and startup integrations require a
clean restart.

## Permissions

Defaults come from `plugin.yml`. `true` means granted to all players and `op`
means granted to server operators by default.

| Permission | Default | Effect |
| --- | --- | --- |
| `shopchest.*` | `op` | Grants all declared ShopChest permissions, including unlimited shops. |
| `shopchest.create` | `true` | Creates normal shops and grants both directional creation nodes. |
| `shopchest.create.buy` | `true` | Creates shops that sell products to customers. |
| `shopchest.create.sell` | `true` | Creates shops that buy products from customers. |
| `shopchest.create.admin` | `op` | Creates unlimited-stock admin shops. |
| `shopchest.create.protected` | `op` | Bypasses a cancelled shop-creation protection event. |
| `shopchest.buy` | `true` | Buys products from shops. |
| `shopchest.sell` | `true` | Sells products to shops. |
| `shopchest.remove.other` | `op` | Removes another player's shops and uses `/shops removeall`. |
| `shopchest.remove.admin` | `op` | Removes admin shops. |
| `shopchest.openOther` | `op` | Opens another player's shop inventory. The capital `O` is required. |
| `shopchest.reload` | `op` | Uses `/shops reload`. |
| `shopchest.config` | `op` | Changes configuration through `/shops config`. |
| `shopchest.extend.other` | `op` | Extends another player's shop into a double chest. |
| `shopchest.extend.protected` | `op` | Extends a shop into a protected location. |
| `shopchest.external.bypass` | `op` | Bypasses an integrated claim, region, plot, or island denial. |
| `shopchest.recent` | `true` | Views personal and per-shop history and financial totals in the owner dashboard. |
| `shopchest.profile` | `true` | Creates, edits, and views public storefront profiles, Featured Listings, and the player's one Storefront Display. |
| `shopchest.search` | `true` | Finds scoped buy and sell offers by exact material, held item, category and filters. |
| `shopchest.advertise` | `true` | Purchases a pass and previews, queues, checks, or cancels a storefront advertisement. |
| `shopchest.admin` | `op` | Parent permission for ShopChest administration. |
| `shopchest.admin.recent` | `op` | Reads another player's recorded transactions from their perspective. Includes private shop locations in hover details. |
| `shopchest.admin.trade` | `op` | Reads receipt state, stage, timestamps and hold identifiers. Grants no recovery actions. |
| `shopchest.admin.list` | `op` | Lists another player's shops and teleports to an authorized listed shop. |
| `shopchest.admin.audit` | `op` | Runs a read-only maintenance audit without loading shop chunks. Output includes owner UUIDs, world names, and exact coordinates. |
| `shopchest.admin.debug` | `op` | Uses `/shops debug` for support status and metadata catalogs. |
| `shopchest.admin.storefront` | `op` | Moderates public storefront data and removes persistent Storefront Displays without changing shop records. |
| `shopchest.admin.advertise` | `op` | Captures, checks, or clears the exact advertising currency template. |
| `shopchest.admin.export` | `op` | Creates review-only public marketplace snapshot files. |
| `shopchest.limit.*` | `op` | Removes the normal-shop limit. |

No permission is required for `/shops`, `/shops help`, `/shops info`,
`/shops limits`, `/shops list`, `/shops inspect`, or removing a player's own
normal shops. Editing uses the creation permissions described below.

### Dynamic shop limits

`shopchest.limit.<number>` assigns a normal-shop limit. When several numeric
limits apply, the highest value wins. A negative limit or
`shopchest.limit.*` means unlimited. Admin shops do not count toward the limit.

LuckPerms examples:

```text
/lp group vip permission set shopchest.limit.20 true
/lp group admin permission set shopchest.limit.* true
```

The configuration fallback is `shop-limits.default`, which defaults to `5`.
Players can see their effective value with `/shops limits`.

### Material-specific creation

Servers that revoke the broad creation nodes can grant exact materials:

```text
shopchest.create.<MATERIAL>
shopchest.create.<MATERIAL>.<durability>
shopchest.create.buy.<MATERIAL>[.<durability>]
shopchest.create.sell.<MATERIAL>[.<durability>]
```

Material names use Bukkit enum names such as `DIAMOND` and `OAK_LOG`. The broad
`shopchest.create` node overrides material-specific requirements.

`/shops edit` reuses these creation permissions for the shop's resulting buy
and sell directions. It does not charge another creation fee or consume a shop
slot. Players can edit only shops they own, and editing an admin shop also
requires `shopchest.create.admin`. The product, owner, container, and normal or
admin type cannot be changed through this command.

Display orientation is stored on every physical container block, including
both halves of a double chest, and survives restarts. `faceme` resolves to the
side where the player stands when selecting the shop. The explicit compass
options are useful for tightly arranged market stalls, while `reset` resumes
the container's automatic orientation.

## Hologram Placeholders

These placeholders belong only to
`plugins/ShopChest/hologram-format.yml`. ShopChest does not register a
PlaceholderAPI expansion.

| Placeholder | Output |
| --- | --- |
| `%VENDOR%` | Locally cached shop-owner name, or the owner's UUID when unavailable. |
| `%AMOUNT%` | Number of products in one configured trade. |
| `%ITEMNAME%` | Localized vanilla name or preserved custom item name. |
| `%ITEM-DETAILS%` | Combined multiline enchantment and potion details. |
| `%ENCHANTMENT%` | Multiline enchantment names and levels, including enchanted-book entries. |
| `%POTION-EFFECT%` | Multiline potion effects with amplifier and duration where applicable. |
| `%BUY-PRICE%` | Customer purchase price, or `[Out of stock]` when a full bundle is unavailable. |
| `%SELL-PRICE%` | Amount a customer receives for selling a bundle. |
| `%STOCK%` | Matching products currently stored in a normal shop container. |
| `%MAX-STACK%` | Product maximum stack size. |
| `%CHEST-SPACE%` | Number of matching products that can still fit in the shop container. |
| `%DURABILITY%` | Legacy durability value stored for the product. |
| `%COLOR-OWNER%` | Global owner color. |
| `%COLOR-QUANTITY%` | Global quantity color. |
| `%COLOR-ITEM%` | Global product-name color. |
| `%COLOR-LABEL%` | Global price-label color. |
| `%COLOR-BUY-VALUE%` | Global customer-buy price color. |
| `%COLOR-SELL-VALUE%` | Global customer-sell value color. |
| `%COLOR-SEPARATOR%` | Global separator color. |
| `%COLOR-ADMIN%` | Global admin-shop value color. |
| `%COLOR-UNAVAILABLE%` | Global unavailable/out-of-stock color. |
| `%COLOR-RESET%` | Clears the active color and text decoration. |

`%ITEM-DETAILS%`, `%ENCHANTMENT%`, and `%POTION-EFFECT%` are Adventure
components so Minecraft can preserve client-side translations. The legacy name
`%CHEST-SPACE%` applies to every supported shop container.

Format lines support ordered conditions and numeric braced expressions. See
[the placeholder reference](docs/placeholders.md) for requirements,
calculations, and layout examples. Run `/shops reload` after editing
`hologram-format.yml`.

## Build From Source

### Prerequisites

- Git
- Installed Oracle JDK 25 for Gradle and compilation; installed Oracle JDK 27 for tests
- Python 3 for runtime-selection tests and the disposable Paper integration suite
- Network access for the Gradle wrapper and Maven dependencies

The repository includes the Gradle wrapper; a separate Gradle installation is
not required.

```bash
git clone https://github.com/mrfdev/ShopChest.git
cd ShopChest

python3 scripts/verification/check-paper-stable.py
# After exit 0, allocate the next unused shopchestBuild in gradle.properties.
./gradlew --version
./gradlew clean build :plugin:paperSmokeJars --no-build-cache
```

The wrapper resolves installed Oracle JDKs on every invocation with
`/usr/libexec/java_home -F -v 25` and `-v 27`, checks their actual major versions
and Oracle vendor, and keeps Gradle and all Java compilation on JDK 25 with
`--release 25`. All automated test JVMs use JDK 27. Automatic JDK downloads are
disabled; missing or invalid installations fail before building. New Oracle
patch installations require no project edits. Explicit installed-home overrides
are `ONE_MB_BUILD_JAVA_HOME` and `ONE_MB_TEST_JAVA_HOME`.

See [the build guide](docs/build.md) for toolchain checks, override handling,
disposable server verification, and bytecode inspection.

The build runs the test suite and writes the deployable shaded jar to:

```text
plugin/build/libs/1MB-ShopChest-v1.16.2-<build>-j25-26.4.1.jar
```

`<build>` is the shared zero-padded release build from `gradle.properties`,
independent of Git commit counts. Increment `shopchestBuild` before every new
plugin compile, including a fix, feature, or deliberate recompile. Use the next
unused number above all known compiled, delivered, or deployed builds; never
reuse or roll back a number after a failed build attempt. Existing-artifact
verification does not consume another number. Release verification also rejects
build numbers below the committed release build. The separate 26.2 archive branch
does not advance the release branch. The build disables the unshaded jar and assembles only the
deployable `1MB-ShopChest-...jar`. Test reports are available under
`plugin/build/reports/tests/test/`.

Local `servers/`, Gradle output, logs, and test-server jars are ignored and must
not be committed.

See the [build 865 verification](docs/verification/shop-creation-865-2026-12-30.md)
for the artifact checksum, compiler and test JVMs, clean build, and
Paper/AutoSell results. The [26.4.1 migration record](docs/verification/paper-2641-2026-12-27.md)
documents the earlier platform upgrade. The
[Oracle toolchain verification](docs/verification/oracle-toolchains-2026-10-25.md)
records the earlier toolchain migration and override probes. The
[Paper, CMI and Java compatibility record](docs/verification/paper-cmi-java-2026-10-20.md)
is historical evidence for build 797 and its then-pinned dependencies.
The [2026-10-16 documentation check](docs/verification/documentation-drift-2026-10-16.md)
records the earlier build 796 help-text correction, build checksum, and drift probes.
The [local server guide](docs/agents/test-server.md) describes the maintained instance.
The [build guide](docs/build.md#disposable-paper-integration-tests) documents the
repeatable disposable-server suite (`:plugin:paperSmokeJars` and
`scripts/verification/run-paper-stable-smoke.py`).
Its fixture plugins are separate artifacts and are never packaged in ShopChest.

## Configuration and Operations

Primary files:

| File | Purpose |
| --- | --- |
| `plugins/ShopChest/config.yml` | Commands, prices, limits, controls, displays, database, integrations, and feedback. |
| `plugins/ShopChest/hologram-format.yml` | TextDisplay lines, placeholders, conditions, and calculations. |
| `plugins/ShopChest/lang/` | Messages and intentional display-name overrides. |
| `plugins/ShopChest/shopchest.db` | Default SQLite data store. |
| `plugins/ShopChest/advertising-currency.yml` | Complete administrator-captured AFK Shrine Token ItemStack template. |
| `plugins/ShopChest/exports/marketplace/` | Manually reviewed marketplace snapshot JSON/CSV output. |

Useful settings:

```text
/shops config set maximal-distance 4
/shops config set hologram-lift 0.25
/shops config set hologram-text-scale 0.50
/shops config set hologram-background-color #315B7D
/shops config set hologram-background-opacity 112
/shops config set hologram-text-opacity 255
/shops config set hologram-text-shadowed false
/shops config set hologram-text-see-through false
/shops config set hologram-text-alignment CENTER
/shops config set hologram-max-item-name-length 40
/shops config set floating-icon-height 1.21
/shops config set floating-icon-scale 0.45
/shops config set floating-icon-bobbing-enabled true
/shops config set floating-icon-bob-amplitude 0.06
/shops config set floating-icon-bob-period-seconds 3.14
/shops config set floating-icon-rotation-enabled true
/shops config set floating-icon-rotation-period-seconds 6.28
/shops config set shop-limits.default 10
```

The bundled display defaults use a `0.50` text scale, `#315B7D` background,
and opacity `112`. Color settings are global server presentation choices;
players cannot customize individual shop colors. All display commands above
save to `config.yml` and update loaded displays immediately. Animation periods
are measured in seconds; increasing a period slows that animation.

`/shops recent` reads database-backed history. New rows are recorded only while
`enable-economy-log` is enabled. Disabling it preserves existing history.
`/shops menu dashboard` separates recorded activity at your own normal
shops from personal shopping elsewhere. See the [owner dashboard guide](docs/player-guide.md#owner-dashboard)
and [reminder settings](docs/configuration.md#owner-dashboard).

`/shops list` and the admin listing do not force-load chunks. Their health line
covers the complete owner result, not only the current page. A loaded normal
shop is out of stock or full when it cannot supply or accept one complete
configured bundle. A loaded shop whose display space is obstructed is blocked.
A world that is unavailable because it is missing or not currently loaded, or
a loaded location without its supported container, makes the shop unavailable.
Unloaded shop chunks, including cross-chunk double containers whose other half
is not loaded, remain unchecked instead of being reported as broken. Reason
counts may overlap, while the attention count includes each affected shop once.
Admin shops have unlimited stock and capacity but can still be blocked or
unavailable.

`/shops admin audit [player|all] [filters] [page]` builds a complete, immutable report
snapshot from the shop table and reports malformed owner/type/terms/product
data, unavailable worlds (missing or unloaded), missing containers,
unsupported or incomplete containers, blocked display space, and persisted
record conflicts. Invoking the command without a page number refreshes the
snapshot. Pagination reuses the completed snapshot for up to 60 seconds so
pages cannot drift while staff review them.

Use `world:`, `owner:`, `product:`, `state:` and `age:` to narrow results.
Schema 3 captures creation time for new shops. Existing records match
`age:unknown`. See the [staff command reference](docs/commands.md#administrative-commands).

Only one audit build can be in flight globally, preventing competing scans on
the live server. The database `SELECT` and non-Bukkit preprocessing run off the
server thread; Bukkit-backed product decoding, already-loaded world/container
inspection, and report finalization are bounded across server ticks, with at
most 25 records processed per phase per tick. The audit checks only chunks that
are already loaded, leaving other records explicitly unchecked. Reason counts
can overlap, while the known issue and review-row totals deduplicate each
record.

Conflict candidates mean multiple records point at one stored or resolved
container, a different loaded shop occupies the location, or a persisted
record is not active in the loaded runtime. These conflict/stale candidates
require manual review and are never proof that a record is safe to delete. The
audit performs no repair, database write, schema migration, chunk load, block
or inventory mutation, PDC update, or configuration change. Use `all`
explicitly when navigating an unfiltered report; the optional player accepts
an online player, UUID, or locally cached name, like `/shops admin list`.

Audit rows contain staff-sensitive owner UUIDs, world names, and exact
coordinates. Review and redact the output before sharing it; unlike
`/shops debug`, the audit is not a privacy-filtered support report.

## Data Safety and Diagnostics

- Back up the entire plugin directory or MySQL tables before every update.
- Do not delete or replace the database while registered shops still exist in
  the worlds.
- Keep only one ShopChest jar in the top-level `plugins/` directory.
- Use `/shops debug` for support reports. It excludes database
  credentials, filesystem paths, player names, world names, and individual
  shop coordinates.
- Use `/shops admin audit` before manual database maintenance. Treat its
  conflict results as investigation leads, not automatic deletion advice.
- Audit output contains owner UUIDs, world names, and exact coordinates. Review
  and redact it before sharing.
- A clean restart is required after changing the main command, database engine,
  debug-file creation, or startup-only integrations.
- Test high-risk updates with existing shops, unloaded chunks, full inventories,
  insufficient stock, insufficient container space, and rapid interaction.

## Integrations

Vault and an economy provider are mandatory. Optional integrations are
documented in [docs/integrations.md](docs/integrations.md), including CMI worth
advisories and supported protection, world, authentication, and proxy hooks.

ShopChest does not integrate with mcMMO and does not expose PlaceholderAPI
placeholders. Its display entities are Paper display entities, not players.

## Documentation

- [Player guide](docs/player-guide.md)
- [Installation and updates](docs/installation.md)
- [Commands](docs/commands.md)
- [Permissions](docs/permissions.md)
- [Hologram placeholders](docs/placeholders.md)
- [Configuration](docs/configuration.md)
- [Integrations](docs/integrations.md)
- [Marketplace snapshot export](docs/marketplace-snapshot.md)
- [Storefront beta test checklist](docs/storefront-beta-test.md)
- [Release readiness and documentation freeze](docs/release-readiness.md)
- [Troubleshooting](docs/troubleshooting.md)

The source documentation in this repository is imported into the central
1MoreBlock documentation site. This repository does not build or force-push
that public site.

For documentation-only changes, run these checks without compiling the plugin
or consuming a build number:

```bash
./gradlew :plugin:verifyDocumentation :plugin:verifyReleaseMetadata --no-build-cache
```

`verifyDocumentation` checks every shipped configuration
leaf key, every declared permission and default, the canonical external
Storefront Profile route, the exact shipped AutoSell purchase warning in the
player guide, imported manifest references, declared private-doc exclusions, and local Markdown
links in README, TODO, AGENTS, CONTEXT, and `docs/`.
`verifyReleaseMetadata` also checks the documented Paper target
and server runtime against `gradle.properties`. Both tasks run as part of `check`,
so these mismatches block a release build. Behavior prose still needs review
against the implementation and dated verification evidence.

## License, Credits, and Support

The project is distributed under the license in [LICENSE.txt](LICENSE.txt).
Credit remains with the original ShopChest authors and compatibility forks
linked above.

Report reproducible source issues at
<https://github.com/mrfdev/ShopChest/issues>. Include the Paper build,
ShopChest artifact name, relevant configuration, reproduction steps, and full
exception or `/shops debug` report where applicable.
