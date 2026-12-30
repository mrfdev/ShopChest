# Storefront Beta Test Checklist

Use a private test server and disposable shop/token data. Most checks need at
least two ordinary players plus one staff account so permission boundaries and
queue ordering are visible. The default audience boundary checks need up to 17
online accounts; the automated fixture separately verifies the policy with
synthetic audience snapshots.

## Private stock and upgrade playtest

Use a fresh local Paper 26.4.1 test server with the candidate, Vault, a funded
test economy and Bolt 1.2.37. The previously staged build 856 cannot verify
these changes. Use Survival, an ordinary customer with `shopchest.buy` and
`shopchest.sell`, and a separate vendor. Give the customer no stock access,
operator status, or bypass. Leave AutoSell off for the first trade.

- [ ] On the disposable server only, set `confirm-shopping: true` and
  `enable-economy-log: true` in the test config before startup. Both
  default to false. Keep `invert-mouse-buttons: false`. Use an empty
  main hand and stand normally for single-bundle trades.
- [ ] If WorldGuard and the shop hook are active, allow `create-shop`
  for the vendor and `use-shop` for the customer in the disposable test
  region. These flags default to deny. Leave unrelated regions alone.
- [ ] As staff, check `/shops debug status` for 1.16.2, the candidate build, schema 3, the
  expected Paper API and a valid economy. Existing shops and profiles
  should still be there. Shops upgraded from schema 2 should show an
  unknown creation date. Existing schema 3 dates should be unchanged.
- [ ] With build 865 or later, repeat creation at a saved test chest
  and on each half of a double chest. Try once immediately after visiting
  the area after restart. Verify the shop ID, owner count, inventory and
  balance stay unchanged with both free and paid creation. Two adjacent
  single chests should still support separate listings. If two IDs already
  share a chest, follow the [conflict review](troubleshooting.md#reviewing-two-shop-ids-on-one-container).
- [ ] Stock a vendor-owned normal chest with 32 diamonds. Set the bundle
  to eight, buy to 40 and sell to 20. The vendor should own its private
  lock. Keep test fees off and fund both accounts.
- [ ] As the customer, right-click. Expect a quote without an inventory
  window or a magical-spell warning. Confirm after one second. Check for
  exactly eight diamonds, 40 debited, 24 stock left and one history row.
- [ ] Left-click and confirm. Expect eight returned to stock and 20 credited.
  Check both balances and `/shops recent`. The customer spent 20 in total.
  Rapid extra clicks must never deliver a second copy for one payment.
- [ ] Repeat on a barrel and each side of a double chest. Verify that an unrelated
  locked chest stays protected, a conflicting owner cannot trade and the
  vendor can still manage the shop. Check a moderator separately.
- [ ] With Core and AutoSell installed, turn AutoSell on for the customer.
  A purchase must stop before payment and leave AutoSell on. Switch it off
  again. Check a full inventory and a denied shop permission separately.
  No money or stock should move on a blocked attempt.
- [ ] With the WorldGuard shop hook enabled, set `use-shop` to deny in
  the test region. Both directions must stop. Restore the test flag and
  verify the customer can trade again. Keep the vendor lock private.
- [ ] Set `confirm-shopping: false` on the test server, reload and repeat
  the round trip. One click per direction should complete the trade.
  Restore the original test settings when finished.
- [ ] Restart cleanly. Confirm stock, balances, history, vendor lock and
  search scope. Review the manual player and Bedrock checks below.

## Build 856 local playtest

Connect with Java 26.4.1 on the same Mac at `127.0.0.1:28683`.
The local world is `general`. The WorldGuard region `shops` spans X and Z
from −64 to 64 around spawn. Stay near spawn for the discovery checks.
Only the existing local test operator is whitelisted. Trade confirmations
and history are on for this playtest. Leave the live server alone.

### Solo checks

- [ ] **Open the menu.** Run `/shops info` and `/shops debug status`.
  Expect 1.16.1-SNAPSHOT, build 856, schema 3 and a ready marketplace.
  Try `/shops`, Help, Back and Close. Check the text at your usual GUI scale.
- [ ] **Set up.** In Survival, use `/minecraft:give @s barrel 5` and
  `/minecraft:give @s diamond 32`. Place two barrels with air above.
  Check `/cmi balance`. Keep some diamonds in hand for later searches.
- [ ] **Create a normal shop.** Hold diamonds, run `/shops create` and
  set 8 per bundle, 40 for customers to buy and 20 for them to sell.
  Try an invalid price, then correct it. Confirm the fee and click the
  first barrel within 15 seconds. Expect one shop and one quoted fee.
  Right-click your barrel to stock it with 24 diamonds.
- [ ] **Compare both directions.** Wait for the catalogue refresh.
  Run `/shops search held`, then `/shops search sell held` with the
  same sample. Expect 40 per bundle (5 each) and a payout of 20
  (2.50 each), with free space shown for sales. Try both directions
  under Discover shops and check that Back preserves the choice.
- [ ] **Check restocking.** Open `/shops menu dashboard`. Expect three
  complete bundles. Take eight diamonds out and refresh. Two bundles
  should trigger Needs attention. Rejoin, wait a few seconds and check
  the combined reminder and its link. Restock and refresh again.
- [ ] **Trade solo.** A normal shop opens for its owner. To trade alone,
  hold a diamond, use `/shops create 8 40 20 admin` and click the second
  barrel. Stay in Survival with AutoSell off. Right-click once to see
  the quote and check that nothing moves. Repeat after a second, within
  60 seconds. Expect eight diamonds and a debit of 40. Left-click
  twice with the same pause to sell eight for 20. Compare `/cmi balance`
  and `/shops recent`. The round trip costs 20. Admin trades should stay
  out of normal-shop owner statistics and public search.
- [ ] **Test both fixes.** Give yourself two shulker boxes with
  `/minecraft:give @s shulker_box 2`. Place one, hold the other and try
  `/shops create 1 10 5` on the placed box. Expect a rejection and no fee.
  Try `/shops config set hologram-text-scale 2`. Expect a validation
  message and the previous scale to stay in effect.
- [ ] **Test variants and Featured Listings.** Use Creative to obtain
  a Mending book and a Speed II potion, then return to Survival. Create
  a normal shop for each, stock them and try
  `/shops search category:books enchant:mending` and
  `/shops search category:potions effect:speed:2`. Compare the summary
  lines with the item tooltips. Feature the three normal shops, make the
  third primary, then reopen `/shops profile shops`. Expect it first and
  the other two in their original order.
- [ ] **Check staff tools.** Run
  `/shops admin audit world:general product:diamond age:newer-1d`
  and `/shops admin recent <your-name>`. Verify the filters and totals.
  If a trade warning includes a full receipt UUID, keep it private and
  use `/shops admin trade <reference>` to inspect it. Do not retry an
  uncertain trade.

### Checks for a separate multiplayer session

- [ ] Have an ordinary customer trade at the normal shop. Compare both
  balances and inventories with the owner's per-shop history, Today,
  7 days and 30 days. Check private chat prompts from the other account.
- [ ] Repeat navigation and item tooltips with a connected Floodgate
  client using touch and controller input. This local setup is Java-only.

For any failure, record the command or click, expected and actual result,
game mode and shop ID. Keep player information and trade references private.

## Menu and Client Input

Use both a Java player and a Floodgate/Bedrock player for this section. These
connected-client checks supplement the automated inventory/event checks.

1. Open `/shops`; check the blue border, readable icon names/lore, own player
   head, back/page controls, help book, `/menu` star and close barrier. Browse
   more than one page of shops and recent transactions.
2. Point at your shop and run `/shops menu`. Verify product, bundle prices,
   location, stock and hologram controls. Check all six orientations, including
   reset. Repeat with another owner's shop and confirm editing is unavailable.
3. Restock an empty shop, fill a customer-sell container and unload a shop's
   chunk. Refresh the list; distinguish out of stock, full and unchecked.
4. With a second player watching chat and CMI chat formatting enabled, edit a
   shop price (for example `500`) and each profile text field. Valid replies,
   invalid replies and `cancel` must never appear to the other player while a
   prompt is active. Each valid reply applies once. Let a prompt expire or
   reopen another page before replying; ordinary chat must resume and the old
   setting must not change. Confirm current values, Featured Listings and
   Storefront Display state after saving, removing and reconnecting.
   Repeat the privacy checks with CMI's `Chat.UsePaperType` set to `false`, then
   `true`, then back to `false`, restarting the private test server between modes.
   Do not change ShopChest settings between these runs.
5. Review advertising with missing requirements, no currency authority, no
   pass, an active pass, an open request and an expired confirmation. Rapidly
   click confirm with a full inventory and then disconnect during purchase;
   verify the existing durable transaction recovery and exact token accounting.
6. Try shift-click, number keys, offhand swap, double-click, drag across both
   inventories, outside clicks, Q/drop and creative middle-click/insertion.
   Repeat while holding a valuable component-rich item on the cursor and with a
   full inventory. No menu item may enter a player inventory or the world, and
   player items must remain unchanged.
7. Close, quit, kick, die, change world and reload while a page or text prompt is
   active. A stale click or database reply must not reopen a previous page or
   apply an unintended action. Confirm navigation cannot act twice from rapid
   repeated clicks.
8. Verify ordinary players cannot see the staff entry. Open it as staff, revoke
   the relevant permission and click an old button; the action must be denied.
   Confirm player management targets the displayed authoritative owner UUID.

Do not install these fixtures or test changes on the live server.

### Guided creation and trade feedback

1. Open **Create a shop** from the dashboard, Help and an empty owner list.
   Repeat with `/shops create`. An empty hand gives a hint without changing
   game mode. Try a custom item in the main hand and then in the offhand.
2. Enter 8 items, 40 paid by the customer and 20 received by the customer.
   Try zero in each price, invalid numbers, missing permissions, cancelled
   input and an expired prompt. Ask another player to confirm replies stay
   private. Check the fee, slots and directions before continuing.
3. Switch item variants while entering a price, change the fee before and
   after choosing a container, and repeat clicks rapidly. A stale selection
   must never charge. Confirm one successful creation and one debit.
4. Try to create a shulker-box shop trading a dyed shulker box. Check the
   chest or barrel hint, unchanged balance and absence of a saved shop.
5. On a later page of **Needs attention**, refresh a shop, edit its price
   and change its orientation. Use Back to verify the filter and page.
6. With confirmations enabled, test buying and selling a bundle and a
   sneaking partial stack with normal and inverted controls. Compare the
   displayed total with the receipt. Test short stock, space and funds.
   Verify sellers never see the owner's balance.

### Owner dashboard and staff support

Use disposable data. Keep separate results for keyboard and mouse, controller
and touch. Record the client versions and input method for each pass.

1. Give one owner a normal shop with 17 matching items in bundles of 8,
   a full shop buying from customers, an empty shop, an admin shop and
   an unloaded shop. Open `/shops menu dashboard` and compare the active,
   full, restock, unchecked and complete bundle counts with the containers.
   Check the attention list and Back from a filtered second page.
2. With logging enabled, buy from the owner, sell to them and have them
   buy elsewhere. Check Today, 7 days, 30 days, best seller by units and
   per-shop history. Compare earned and spent totals from the owner's
   perspective. Check server midnight, a short retention period and disabled
   logging. Remove `shopchest.recent` while a page is loading and while
   choosing a period. Financial data must remain private.
3. Join or finish several purchases in a burst. Expect a single reminder
   with a working attention link. Reconnect during cooldown. Repeat after
   restocking, unloading and blocking the only qualifying shop before the
   scan reaches it. No notice should consume cooldown in those cases.
   Join with the shop chunks unloaded. After the first check, visit a
   group of shops where one is empty and another has two bundles. Expect
   a single message identifying the empty shop by ID. Refresh the linked
   page and check that both are present. Try a stack purchase with only
   eight items left in a one-item shop and partial fills disabled. The
   customer should see the shortage without an empty-shop warning to the
   owner. Use only a disposable fixture for duplicate records. The inactive
   ID should appear as a paper icon with no click action or restock count.
4. Move one of three Featured Listings to first place in the menu and
   via `/shops profile featured primary <id>`. Check the remaining order.
   With an old menu open, change the selection, suspend the profile or
   remove the region. The stale action must fail. Confirm both the profile
   header and details disappear when the last eligible shop is held.
5. Give staff only `shopchest.admin.recent`. Check a Java name, a prefixed
   Bedrock name, ambiguous and renamed records, an exact UUID and pagination.
   Revoke the permission before the next page. Grant `shopchest.admin.trade`
   separately and compare a read-only inspection with an existing receipt.
   Confirm no money, items or holds change. Keep screenshots private.
6. Combine owner, world, product, state and age filters on a multi-page
   audit. Revisit a page within 60 seconds and compare order and counts.
   Check `age:unknown` against an upgraded database and `age:newer-1d`
   against a newly created shop. No filter should load a remote chunk.

## 1. Staff Setup

1. Confirm WorldGuard contains region `shops` in world `general`, or change the
   two `storefront-discovery` names to the test fixtures.
2. Run `/shops reload` and wait for the public catalogue ready log line.
3. Run `/shops admin advertise currency status`. It should say no template is
   captured on a clean setup.
4. Obtain one genuine token through the real `/afkshrine` trade, hold it in the
   main hand, and run `/shops admin advertise currency capture`.
5. Run `/shops admin advertise currency status` again. Keep the setup token;
   capture should not consume it.

Create these normal test shops inside the marketplace region:

- an in-stock `STONE_BRICKS` customer-buy shop;
- an out-of-stock `STONE_BRICKS` customer-buy shop;
- a `STONE_BRICKS` shop that only buys from customers;
- at least five in-stock `STONE_BRICKS` shops across two owners for pagination
  and owner interleaving;
- one admin shop selling `STONE_BRICKS`;
- one normal shop just outside the marketplace region.

Use `/shops list` to record each shop's displayed `#ID`.

Look directly at one of your shops and run `/shops inspect`. Confirm its details
appear immediately, no selection prompt appears, and the unique `#ID` matches
`/shops list`. Look away and run it again; confirm ShopChest asks for a click and
then inspects the selected shop. A second ordinary player should not see the ID
for someone else's shop, while a staff account should see it.

For one normal customer-buy shop, exercise each stock-update path. Empty and
restock it with ordinary clicks, shift-clicks, and an inventory drag,
then confirm the hologram updates immediately after the inventory settles. Also
change its contents with a command or test helper that bypasses inventory
events. Without opening or touching the container afterward, verify the stale
`[Out of stock]` state repairs itself after the periodic sweep reaches the shop.
Allow a few seconds for a small fixture; larger loaded-shop collections and
server lag take longer because the sweep checks at most 32 container entries
per tick and pauses 40 ticks between sweeps. Repeat with a full configured
bundle of an enchanted book to confirm exact metadata matching.

Hoppers, hopper minecarts and droppers must not insert into or extract from any
shop, including owner/admin shops and either half of a double chest. Check
unchanged item counts/components and no transfer-triggered hologram updates after
repeated blocked attempts. Confirm ordinary container transfers still work. Repeat after shop
creation, extension, splitting, chunk unload/reload, removal and a clean restart.

### Payment and inventory recovery

Use a fresh private fixture with two accounts. Record balances and exact slot
contents before each case, including the offhand and nested item components.

1. Repeat create, buy, sell and remove clicks rapidly. A veto must cost nothing.
   Verify a single charge per saved shop and, with refunds enabled, one refund
   after deletion. Break the last shop block with an axe while sneaking and
   confirm the container survives until a separate ordinary break.
2. While the reservation is outstanding, try disconnect, world change, death,
   permission loss, an inventory swap, a block replacement and a reload.
   Verify the original shop and item identity before any settlement.
3. Try offhand opening, unauthorized inventory access and a shulker product
   inside a shulker shop. Round-trip a component-rich box through an ordinary
   chest and compare its nested items and foreign PDC.
4. Force a provider rejection, lost response, write failure and interrupted
   reservation in separate fixtures. Inspect the journal after restart.
   Revoke `shopchest.openOther` with stock open. Check that the existing
   viewer cannot click, swap, drop, shift-click, drag or reopen the stock.
   Confirm that held shops refuse changes, including staff removal. Check
   both balances and all affected slots before accepting a reversal.
5. Check the optional Creative item selector with a blocked game mode reset,
   disconnect, login, world change and expiry. Never expose an unrestricted
   temporary Creative inventory. Retain the operator's production setting.

Follow [trade recovery](release-readiness.md#trade-recovery) for ambiguous
cases. Reconcile accounts and inventory together before clearing a hold.

### 1MB AutoSell Purchase Protection

On build 798 or later, enable the actual 1MB Library AutoSell for an ordinary
player with `/autosell toggle`. Attempt normal and sneaking purchases from both
normal and admin shops. Each must explain that AutoSell is on and instruct the
player to turn it off with `/autosell toggle`. Confirm neither balance, the shop
stock, nor the player's inventory changes. Repeat rapidly and with a full
inventory. Selling items to a shop must still work.

Turn AutoSell off, wait for any saving message to clear, and repeat the purchase.
Confirm the agreed items and payment move exactly once. With trade confirmation
enabled, turn AutoSell on between the first and second clicks: the purchase must
be blocked and its old confirmation discarded. Turn it off again and confirm a
fresh pair of clicks is required. Repeat after reconnect and clean restart.

If the enabled AutoSell API is unavailable, purchases must fail with a staff-help
message and no money/item changes. A missing or disabled AutoSell plugin must
leave ordinary purchases available. Check ordinary items and component-rich
items from other live plugins; the purchase block does not depend on AutoSell's
current item filters, world, cap, or cooldown.

## 2. Profile and Moderation

As an ordinary shop owner, run:

```text
/shops profile
/shops profile set name JahLion's Gear
/shops profile set advertisement Need protection? I sell OP armor and weapons
/shops profile set description Armor, weapons, and adventure gear
/shops profile set location At /warp shops, look for the lion head on the left
/shops profile
/shops profile shops 1
```

Verify the fields, shop counts, Customer-Buy stock, Customer-Sell capacity,
four-row page size, coordinates, and clickable `/warp shops` link. Hover the
item row, price line, and coordinates and confirm each names the same unique
shop ID. Confirm that the coordinates themselves do not teleport the ordinary
player. From the second account, verify `/shops profile ` suggests only profile
actions and `shopowner`, while `/shops profile shopowner ` suggests online
player names. View the same profile by player name and UUID through that route.

Create or locate an enchanted-book shop plus regular, splash, and lingering
potion shops. In both profile shop pages and search results, hover each generic
item name and verify Minecraft's item tooltip shows the exact stored
enchantments or potion effects. In profile pages, verify the bullet, quantity,
price, and coordinates still show the shop-ID tooltip. Confirm an ordinary item
name in search results has no item tooltip.

Run each invalid text case and confirm it is rejected without changing the
previous value:

```text
/shops profile set description &aGreen shop
/shops profile set description <green>Green shop</green>
/shops profile set description https://example.com
/shops profile set description %player_name%
```

Also test an empty value, a line break pasted into chat, and text one character
over each documented limit. Then clear and restore one field:

```text
/shops profile clear description
/shops profile set description Armor, weapons, and adventure gear
```

Feature the recorded IDs in order:

```text
/shops profile featured add <in-stock-shop-id>
/shops profile featured add <second-in-stock-shop-id>
/shops profile featured add <third-in-stock-shop-id>
/shops profile featured add <fourth-shop-id>
```

Before entering an ID manually, type `/shops profile featured add ` and press
Tab. Suggestions must contain only this player's scoped, normal Customer-Buy
shop IDs. Trigger the grey add-command prompt from `/shops advertise`, click
it, and confirm it opens the owner's four-row shop page. Eligible rows must
show `#ID` plus a clickable Feature action; already featured rows must offer a
clickable Remove action; customer-sell-only rows must say they are ineligible.

The first three should succeed and retain order; the fourth should be rejected.
Confirm that another owner's ID, an admin-shop ID, and a customer-sell-only ID
are rejected. Exercise `featured remove` and `featured clear`, then restore at
least one in-stock primary listing.

As staff, test moderation:

```text
/shops admin storefront JahLion hide
/shops admin storefront JahLion show
/shops admin storefront JahLion suspend
/shops admin storefront JahLion unsuspend
/shops admin storefront JahLion clear
```

`hide` should suppress player-written text but preserve eligible listings.
`suspend` should remove the storefront from profile, search, advertising, and
export. `clear` should remove text without deleting shop or Featured Listing
records and should retain the current moderation flags.

## 3. Persistent Storefront Display

As an eligible owner, place an Ender Chest with air above it and run:

```text
/shops profile display status
/shops profile display create
```

Right-click a wrong block and confirm selection remains active, then right-click
the Ender Chest. Verify the panel shows the profile name, owner, bounded profile
text, live shop/selling/buying counts, and the profile command. Confirm the
Ender Chest still opens as the player's ordinary personal Ender Chest, does not
trade on either click, shows the configured rotating landmark item rather than
a shop product, and does not change `/shops limits`. Confirm no live End Crystal
entity exists and the landmark therefore cannot explode, take damage, or drop.
Walk from outside the configured view distance toward the chest: the item
should appear only nearby, and the soft aqua, player-local dust-particle orbit
should begin at its smaller radius and become denser on approach. It
should be easy to distinguish from the Ender Chest's native purple particles.

Try to create a second display, use another player's occupied anchor, obstruct
the block above, place in a protected location, start another ShopChest
selection first, and let selection expire. Each path must fail without creating
a record. Rapidly repeat `create` and verify the owner and anchor uniqueness
constraints still leave only one display.

Unload and reload the chunk, run `/shops reload`, and restart the server. The
transient text entity should disappear while unloaded and be recreated once for
the saved anchor afterward, together with exactly one transient landmark item.
Change profile text and create or remove an eligible shop, then wait for the
catalogue refresh and confirm the panel updates. Block and clear the space above
it and confirm the panel, landmark, and particles follow the obstruction.

Set an 80-character `advertisement` and confirm it wraps onto no more than two
panel lines without the old early truncation. Change `storefront-display.panel.width`,
`storefront-display.panel.vertical-offset`,
`storefront-display.icon.vertical-offset`, icon height, material, scale,
periods, view distance, particle type, color, size, radius, and count with
`/shops config set`; each change should apply live without moving ordinary shop holograms.
Disable the icon and particle layers separately and verify that no stale entity
or effect remains. In a dense area, confirm each viewer receives particles from
at most the six nearest active Storefront Displays.

Right-click the title, middle, and footer areas of the panel and confirm each
opens `/shops profile shopowner <owner>`. Rapidly click the same panel and
alternate between multiple panels; only one profile load per player should be
accepted within `storefront-display.interaction.cooldown-milliseconds`.
Off-hand packets must not trigger a second load. Disable
`storefront-display.interaction.enabled` live and confirm the invisible hitbox
is removed, then enable it again. Unload the chunk and verify both the text and
interaction entity disappear.

Suspend and unsuspend the storefront. Suspension must hide the text while
retaining the anchor; unsuspension restores it. Verify
`/shops admin storefront <player> display remove` releases the owner's allowance.
Place again, then break the Ender Chest through an otherwise permitted block
break and confirm the record is cleaned up. Finally, use
`/shops profile display remove` and confirm it removes only the display, leaving
the Ender Chest, profile, Featured Listings, ordinary shops, and advertising
state unchanged.

## 4. Exact Item Search

Use Java keyboard and mouse, Bedrock touch and a controller on the test server.
Open Discover shops, switch to selling, browse a category, go back, then
search a held item with custom components. Check that the selected direction
survives Back and that the sample stays in hand. Compare two potions with
different durations and two books with different enchantments. Verify
readable summary lines without hover and native tooltips where supported.
Try `/shops search sell category:potions effect:speed:2 duration:60`.
Fill the target shop, unload it and revoke access between pages. Verify room,
full and unchecked states, no balance disclosure and no stale location after
suspension. Check both JSON and CSV for identical, sanitized summaries.

Run these equivalent searches:

```text
/shops search stone_bricks
/shops search stone bricks
/shops search minecraft:stone_bricks
/shops search stone_bricks 2
```

Verify exact material resolution, stable four-row pagination, bundle and unit
prices, full-bundle availability, storefront links, and owner interleaving.
The summary should mention the out-of-stock shop. It must not list the admin
shop, customer-sell-only shop, suspended owner, or outside-region shop.

Unload a candidate shop chunk and search again after the previous snapshot
expires. It should remain on the result pages after all verified-stock rows,
with a yellow `STOCK UNCHECKED` label and the registered-offer explanation,
without loading the chunk. Visit its displayed location, search again, and
confirm the row changes to a verified bundle count or moves to the out-of-stock
count according to its chest contents. Remove the complete configured bundle
from one loaded shop and confirm it moves from the result rows to the
out-of-stock count. Stock an item with the same material but different metadata
and verify that it does not satisfy the exact configured variant.

Misspell a material, such as `/shops search stone_briks`, and confirm no fuzzy
results appear. At most three clickable suggestions may be offered, and every
suggestion must be an exact material currently sold by a public Customer-Buy
Offer.

Repeat a search immediately to confirm rate limiting. Navigate an existing
result's next/previous links and confirm it reuses a stable snapshot. As staff
with `shopchest.admin.list`, verify a listed coordinate is clickable and the
target/permission are revalidated. Remove the permission before clicking a
cached row and confirm teleport is denied.

Temporarily set `storefront-discovery.location-scope` to `GLOBAL`, reload, and
confirm the outside-region normal shop becomes discoverable but still does not
give ordinary players a teleport action. Restore `MARKETPLACE` afterward.

## 5. Exact Advertising Currency

Prepare these inventory fixtures beside genuine tokens:

- plain `LIGHT_BLUE_DYE`;
- a dye renamed to the token's visible name;
- an item with copied name and lore;
- token-like items with missing, additional, and changed PDC/components.

Run `/shops advertise pass`. Its preview should count only genuine stacks that
pass complete amount-normalized `ItemStack.isSimilar` matching. Confirm that a
stack spread over multiple storage slots is counted and that armor/offhand
slots are not treated as payment storage.

Click the generated confirmation once. Verify exactly the configured number of
genuine tokens is removed and no lookalike changes. Click the same confirmation
again and confirm it cannot execute twice. Try an expired confirmation, too few
tokens, two rapid confirmations, and an already active pass. None may create a
second pass or consume extra items.

In a controlled failure-injection test, fail pass persistence after exact stack
removal. Confirm the exact removed items, including their metadata/components,
return and the player can retry only after recovery. Also exercise a full or
concurrently changed inventory and verify ShopChest logs an explicit manual
recovery condition instead of substituting or duplicating items.

Run `/shops admin advertise currency clear` and confirm the template file is
removed, status reports fail-closed state, and purchases consume nothing.
Recapture the genuine token before continuing.

## 6. Advertisement Preview and Queue

With an active pass and restored Featured Listings, run:

```text
/shops advertise
/shops advertise status
```

Verify the preview uses the first Featured Listing as primary and includes only
in-stock support listings. Remove the primary bundle and confirm queueing is
refused. Restock it, open a new preview, and confirm the request. Confirm there
is at most one open request and that status shows its eligibility.

Queue eligible requests from two owners. For a shorter test, temporarily set
`advertising.global-cooldown-minutes` to `1`, reload, and restore `30` after the
test. Verify FIFO eligible order and at least one minute between title/chat/sound
broadcasts. A successful message should link both the seller profile and
`/warp shops`, and decrement exactly one use.

With 15 players online, confirm an eligible request stays queued and no pass use
or owner/global cooldown begins. With 16 online and only 7 non-AFK according to
CMI, it must still wait; 8 non-AFK meets the requirement. At 17 online, verify
that 8 non-AFK waits and 9 meets the requirement. Check the displayed online and
active counts, and confirm unavailable or unknown CMI AFK state postpones
dispatch. Restore `advertising.minimum-online-players` to `16` if it was changed.

With an otherwise eligible audience, disconnect the owner and verify the default
preference keeps the ad queued. Reconnect, enable **Allow ads while offline** or
run `/shops advertise offline on`, then disconnect again. The ad may now run
once while the audience remains eligible. Repeat with too few active players to
confirm the preference cannot bypass the audience rule. Use `offline off` to
restore the default, and verify both saved preference values across a restart.

After one owner broadcasts, confirm a new request respects the configured owner
cooldown. Cancel a waiting request with `/shops advertise cancel`; its reserved
use should return. Make a queued primary temporarily out of stock and confirm
it waits rather than spends a use. Restore stock and verify a later poll can
broadcast it. Exercise request expiry on disposable data and verify the
reservation returns.

On disposable data, expire a default seven-day pass after one of its three
broadcasts, with a second request still queued. Verify that the pass cannot
broadcast beyond its deadline, the queue slot is released, and exactly two
credits are saved. Repeat settlement and restart; neither may add more credits
or reopen the old request. Review `/shops advertise status` and the GUI for the
same balance and expiry explanation.

Preview `/shops advertise credits` and confirm the quoted two credits start a
fresh seven-day pass with two broadcasts, no token charge, and the existing
owner cooldown. Reuse the confirmation and confirm it cannot spend twice.
Change the saved balance after preview and require a fresh confirmation. Verify
that activating more than three saved credits uses only three with default
terms and leaves the remainder saved. Expiry can return the unused portion
again, but must never increase the paid allowance.

Use the disposable `AdvertisingFairnessSmoke` fixture for persistence and
interrupted-delivery checks. A claim withheld before sending receives one
credit. An unacknowledged `CLAIMED` request at least five minutes old must become
`UNDELIVERED`, receive one credit, and never replay its public message. Repeat
recovery and restart to verify the credit remains one-time. A crash after sending
but before acknowledgment may grant a courtesy credit; it must not send the same
request again. The fixture's `seed` and `verify` phases use dedicated synthetic
owners, actual asynchronous repository calls, and the CMI audience adapter.

## 7. Website Snapshot Export

Run:

```text
/shops admin export marketplace
```

Verify the JSON and CSV pair appears under
`plugins/ShopChest/exports/marketplace/`. Confirm both carry the same capture
time, display timezone, source version, schema version, aggregate candidate and
availability counts, banner, and listing data. Check that
only marketplace-region normal customer-buy shops are present, including their
captured in-stock/out-of-stock/unchecked state.

On a disposable server, put one eligible shop on the region edge and one
just outside it. Run the command with `GLOBAL` discovery and the WorldGuard
protection hook on, then off after a restart. Repeat with `MARKETPLACE` and
the hook off. Only the first shop should appear in both files each time.
Configure a missing region and verify the command reports the problem
without changing either file.

Search the files for UUIDs, exact coordinates, shop IDs, database row numbers,
inventory contents, balances, token data, and private moderation data. None
should be present. Open the CSV with a formula-prefixed public fixture and
confirm it is neutralized. Confirm JSON public text is escaped rather than
interpreted as markup.

Finally, review and copy the pair into `docs/catalogue/`, run the docs validation
and build, and open the website page. Search by owner name, storefront name,
item name, and material. The capture banner must stay prominent and explain
that prices and stock may have changed.

## 8. Restore Beta Defaults

Before handing the test server back, restore:

```text
/shops config set storefront-discovery.location-scope MARKETPLACE
/shops config set advertising.global-cooldown-minutes 30
/shops config set advertising.minimum-online-players 16
/shops reload
```

Run currency status, profile, search, advertise status, and one final export.
Record any intentionally queued request so another tester does not mistake it
for a duplicate.
