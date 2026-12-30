# ShopChest changelog

## 1.16.2 · Build 865 live on 31 December 2026 (CET)

### Build 865

- Check for a saved shop before charging a creation fee and again when
  saving. Repeating `/shops create` during chunk loading can no longer
  create a second shop on the same container or its other half. Separate
  single chests next to each other still work independently.
- Keep existing conflicts available for [staff review](docs/troubleshooting.md#reviewing-two-shop-ids-on-one-container).
  Staff resolved the confirmed duplicate offline. The active trading
  shop, stock, protection and history survived the repair.
- Builds 863 through 865 use schema 3. The separate BlueMapAddons
  0.3.7-038 update restored market refreshes and live stock for loaded
  shops. See the [release checks](docs/verification/shopchest-1162-865-live-2026-12-31.md).

### Build 864

- Show a read-only record conflict when a saved shop and the shop
  trading at its block have different IDs. Only the active one contributes
  stock. Both records stay in the database for staff review.
- Recheck shops that load after the owner's login. A single reminder
  identifies the product and shop ID and links to the attention list.
  Shops short of a full bundle come first. Partial bundles show how many
  matching items remain.
- Skip the owner's shortage warning when a customer requests a full
  stack and the shop can still supply an ordinary bundle.

### Build 863

- Keep private stock locked while ordinary customers buy and sell through
  Bolt 1.2.37. Retain confirmation, AutoSell and recovery checks.
- Preserve the owner dashboard, recent history, staff diagnostics, guided
  creation, search and marketplace features from the 1.16 releases.
- Verify every captured marketplace location against the current region
  before export. Keep the previous files if the boundary shrank during a
  batch. Sort and assemble public data off the server thread.
- Preserve item-specific translations and handle wrappers with a missing
  translation delegate. Build and test against the latest Paper 26.4.1
  only. The server and API digests are recorded in verification evidence.
- Upgrading from 1.15.5 applies schema 3. Back up the database and plugin
  together before any deployment. See the [update guide](docs/installation.md#updating).

## 1.16.1-SNAPSHOT · Owner dashboard and staff support · local candidate

### Build 861

- Restore customer trades at vendor-owned private Bolt 1.2.37 locks. Keep
  inventory access blocked and recheck the original lock before settlement.
  Conflicting decisions cancel the click.
- Preserve the build 857 marketplace boundary even with the WorldGuard
  protection switch off. Keep the existing export if the region is missing.
- Render item names for wrappers that supply a material without a Paper
  translation delegate. Preserve custom names and stack-specific translations.
- Build and verify against the latest Paper 26.4.1 release. Record the
  server digest and exact API used for each candidate.

### Dashboard and support

- Check active shops, complete bundles, restock needs, full containers,
  earnings, spending and the best-selling item. Open one shop's history.
- Combine low-stock reminders, explain missing discovery results and make
  an existing Featured Listing primary in one action.
- Inspect private player history and trade receipts with separate staff
  permissions. Check catalogue refresh age and WorldGuard scope in diagnostics.
- Filter dry-run audits by owner, world, product, state and age. Schema 3
  stores the creation time for new shops. Existing dates remain unknown.

## 1.16.0-SNAPSHOT · Find products and buyers · local candidate

- Choose **I want to buy** or **I want to sell** in Discover shops. Browse
  categories, type an item privately or use the item in your hand as a sample.
- Compare prices or payouts per item and bundle. Unloaded shops clearly mark
  unchecked stock or capacity. The trade itself checks funds.
- Read enchantment levels and potion effects directly in results and Featured
  Listing choices. Filter by enchantment, effect level or minimum duration.
- Keep exact material searches, owner interleaving and four-row pages. Recheck
  the offer and its public scope before displaying a cached location.
- Add safe variant summaries to both reviewed marketplace export formats.

## 1.15.6-SNAPSHOT · Guided shop creation · local candidate

- Hold a sample and choose **Create a shop** or use `/shops create`. Set the
  bundle size, review what customers pay or receive and check the fee before
  choosing a container. The full command and admin shop syntax still work.
- Return to the same owner page and attention filter after refreshing or
  editing a shop. Creation receipts explain how to stock the shop.
- Trade prompts show quantities, totals, the configured click and the
  confirmation window. Shortage messages explain what the player needs.
- Reject shulker boxes as products in normal shulker-box shops before
  charging a fee. Flag existing incompatible shops for their owners and
  exclude them from public discovery.
- Validate staff configuration edits before saving. Keep the current value
  when validation or saving fails. Show which changes need a reload or restart.
  Edit database settings only in the private configuration file.

## 1.15.5-SNAPSHOT · Paper 26.4.1 · local candidate

### Compatibility

- The original candidate targeted the December 2026 Library baseline.
  Current builds follow the latest Paper 26.4.1 release.
- Combine the 26.3 menu, private chat input, advertising, copper chest,
  display and AutoSell work with the independent integration fixes from
  build 817 and the authored tooltip layout from build 820.
- Keep the existing ShopChest identity, command root, Vault dependency,
  permissions and configuration defaults. Preserve existing operator values
  and the captured AFK Shrine Token template.
- Accept Minecraft material keys, use the runtime item registry and check
  all 28 items added since the previous 26.3 development baseline.

### Trades and shops

- Reserve transactions before changing money or stock. Fire the cancellable
  `ShopBuySellEvent` before payment. Recheck the shop, player, permissions,
  container, price, provider and AutoSell state before delivery.
- Check every changed slot and both balances. Restore only known changes,
  refund only a verified debit and keep ambiguous transactions on hold.
  Duplicate attempts cannot replay a pending receipt after a restart.
- Record a paid creation with its shop row. Confirm owner refunds only after
  one conditional deletion and a verified payout. Report confirmed bulk
  removals and keep held shops protected.
- Preserve the last container on a sneaking axe removal. Wait for shop
  removal confirmation before breaking the ordinary container. Double chests
  still split onto the surviving block.
- Prevent shulker boxes entering other shulker boxes, keep metadata intact
  on transfers and protect against offhand access and stale selection state.
  Recheck stock permissions after a viewer opens the container.
- Delay Creative item acceptance to the next tick. Keep the selector guard
  if another plugin prevents restoring the original mode. Recover an
  interrupted temporary mode from the player's ShopChest marker on join.

### Build and operations

- Verify dependencies and wrapper inputs by SHA-256. Compile with installed
  Oracle JDK 25 and run tests and disposable Paper on installed Oracle JDK 27.
  Consume a fresh build number before each plugin compile attempt.
- Back up the two new prefixed journal tables along with all existing data.
  Never retry an uncertain payment or downgrade while a hold is unresolved.
  See [recovery and rollback](docs/release-readiness.md#trade-recovery).
- See the [migration record](docs/verification/paper-2641-2026-12-27.md) for
  build attempts, exact checksums, test evidence and remaining limits.

## Earlier checkpoints

The original dated [verification records](docs/verification/) remain the
historical record. These include the [814 worktree](docs/verification/oracle-jdk-refresh-build-814-2026-11-17.md)
and [817 integration changes](docs/verification/paper-263-build-817-2026-11-26.md).
