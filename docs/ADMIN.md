# Operating the Bruz exchange

## World setup

Back up the world, player data, Numismatics data and server scripts together. On first launch the mod creates `<world>/bruzeconomy/economy.properties` and `market.bin`. All terminals across all dimensions share one market. The broker works in any dimension.

New files enable personal account trading. Submissions earn claims at clearing. Withdrawals transfer whole Spurs to the bank. Purchases still use the bank. Existing settings, including the old `experimentalTrading=false` switch, remain in effect. Set the switch to false and run the economy reload to pause. Creative players can view prices. Fake players and spectators cannot use terminals. Owners receive a personal account on first vendor access if all Numismatics starter amounts are zero. The broker never opens an account.

For an existing currency supply, keep the vendor closed until the baseline is reconciled. Count standard bank balances once, add outstanding claims, verified cash and other stores, adjust for known losses, then use the stock command. The exchange estimates circulating money from this baseline plus its own credits minus debits. It cannot observe every admin grant, hidden coin, private transfer, destroyed coin or overflow balance. The audit command is a lower bound. Reconcile after importing other economies or externally creating currency.

## Exchange desk

Run `/bruzeconomy admin` as a player with permission level 2. Use the mouse wheel to page through listings. Escape or right-click returns to the previous page. Changes are world-wide. A successful market edit closes open trading sessions and invalidates other operators’ snapshots.

- **Sell** and **Buy** follow the player’s perspective. Use **+** to search registered items by display name or ID. Sell also accepts procurement tags. Give each resource a sector. Prices adjust automatically. For exclusive goods, enter the fixed price in whole Spurs per unit (1–1,000,000). Existing listings update immediately and persist across restarts; new listings activate at clearing. Removed resources retain dormant reserves. Change direction by removing and adding the item.
- **Recipes** shows disabled rules. Use **+** to search loaded recipes, switch between recipe ID and output, or enter an exact ID. Select a blocked rule and confirm to restore it. An overlapping rule can still block the recipe. Output matching uses the declared result. Use ID for dynamic outputs. The vendor remains Creative-only.
- **Policy** controls trading, the clearing clock, global trends and the trend curve. Stock estimate corrects estimated currency stock without altering accounts. Use only after auditing the actual supply.

Recipe edits reload server data, which can briefly interrupt gameplay. Rules persist in `<world>/bruzeconomy/recipes.txt` and are reapplied on startup and data reload. This covers recipes in the Minecraft recipe manager. Independent custom workstations, loot and scripted rewards may have other sources. On upgrade remove the old `kubejs/server_scripts/bruzeconomy_progression.js` if installed. BruzEconomy no longer needs KubeJS.

Catalogue and policy edits first validate the candidate and back up the previous settings and snapshot. The files are `economy.backup.properties` and `market.backup.bin`. Later backups can supersede the snapshot. Keep a full world backup for recovery. The journal repair command remains separate from ordinary configuration.

## Commands

All commands start with `/bruzeconomy` and require permission level 2.

| Subcommand | Effect |
| --- | --- |
| `admin` | Open the operator menu in game. |
| `status` | Check bank compatibility, trading switch, quarantine, active time, reserves and claims, stock, credits and debits. |
| `market` | Inspect the window countdown, hourly allocations, submitted supply, reserves and lifetime volumes. |
| `audit` | Compare estimated supply with standard Numismatics balances. |
| `stock amount confirm` | Correct the estimated stock only. Saves a market backup and logs the change. |
| `reload` | Validate the edited policy and catalogue, back up the old market, migrate compatible rows, close views and recheck the bank. |
| `catalogue_defaults confirm` | Add missing default listings and their weights, preserving current rows, exclusions and prices. Queued for the next clearing. |
| `commodity_profile` | Describe the new procurement-only reset before confirmation. |
| `commodity_profile confirm` | Replace all procurement listings, procurement tags, category shares, weights and node trends with the 5,000-resident commodity profile. Preserve the shop, balances, outstanding claims, dormant reserves and real active-player funding rate. Queued for the next clearing; skips commodity IDs with a conflicting shop listing. |
| `recipe_defaults confirm` | Back up `recipes.txt` and add all default exclusions, including TaCZ gun recipes. Reloads data; deliberately separate from catalogue import. |
| `backup` | Write market.backup.bin. Also keep complete world backups. |
| `checkpoint confirm` | Request synchronous player and world saves, then archive the applied journal. |
| `reconcile reviewed_and_confirm` | After manual repair, acknowledge an uncertain journal and unlock. Does not automatically replay or compensate. |

## Upgrade to schema 7

Back up the complete world, including player and bank data. Resolve pending settlements with the previous version before upgrading. Update server and clients together. Start with the original properties and pack. The first successful upgrade saves the previous state as `pre-clearing.bin`. Keep the full backup for rollback.

Schema 6 and 5 imports retain the money ledger, active time, item volumes, exclusive prices and unused resource credit rounded down to microspurs. Earlier formats retain their prior conversion rules. The first window starts empty. The migration leaves existing bank accounts alone. The snapshot embeds both live and queued settings. If settings and state disagree after a crash during an edit, restore matching properties from backup before restarting.

## Catalogue

Use the desk or edit economy.properties while the server runs, then run `/bruzeconomy reload`. Explicit items beat tags; an exclusion of the form `exclude.<id>=true` prevents tag expansion for that item unless it has an explicit listing. If two tags overlap, the lexically first key owns the item. Only resolved items count. Keep interchangeable resources in the same sector so adding variants cannot increase that sector's total allocation.

```properties
good.minecraft\:iron_ingot=VENDOR_BUYS,metals
tag.c\:ingots/copper=VENDOR_BUYS,metals
good.bruzeconomy\:market_display=VENDOR_SELLS,information,48,0
```

The [factions catalogue](CATALOGUE.md) contains the starting balance and procurement sectors. The vendor buys resources and sells exclusives. Exclusive rows give sector, starting fixed price and optional territory footprint. Edit an existing listing in the desk to change its saved price; changing the configured starting price also resets it at the next clearing. Old eight-field rows remain readable: their price bounds, depth and replenishment interval no longer influence prices. Existing saved shop prices are retained, rounded up to whole Spurs. Territory footprint has no effect on price. Check alternate crafting, loot and modded workstations before treating a good as exclusive.

## Market controls

The server samples once per second. Movement or block interaction within 60 seconds counts. Creative, spectator, dead and fake players are excluded. The heuristic cannot prove human presence. Every 300 server ticks, measured player-seconds fund reserves. Offline time adds nothing. Online empty periods advance the clock. The countdown uses nominal server seconds, which can take longer under lag.

In **Budget**, click the hourly amount to set funding per active player. The bar shows the split by category. Pick a segment or a category on the left to inspect its items. Use **+ Category** to create one, or click the selected name above the items to rename it, edit volatility or remove an empty category.

- **Share** sets the allocation percentage. **Target/h** sets the equivalent hourly amount before scaling. Allocations above 100% scale down proportionally.
- **Effective** shows projected hourly funding after scaling and trends. Hover a category for the full amounts on compact screens.
- Scroll over either list to browse it, or use its arrows. Shift + scroll always moves the category list.
- **+ Item** adds a stackable resource. Select a resource to edit its category, relative weight and volatility, toggle trends or remove it. The multiplier beside each resource is its weight.

Existing reserves are retained when an item is removed. For tag-backed items, a removal records an exclusion (`exclude.<id>=true`) so the tag cannot immediately re-add it; explicitly adding that item again overrides the exclusion. Use **Sell** to manage the underlying tag listings. Move or remove all items and tags before deleting a category. The trading pause takes effect immediately. Budget, interval and catalogue changes wait for the current window to settle. Reopening the desk shows the latest queued settings.

```properties
hourlyRate=10
clearingSeconds=60
group.metals=30
group.agriculture=25
group.components=45
trends=true
curve=0,8,25,55,100,75,30
trend.metals=true,50
weight.minecraft\:iron_ingot=3
trend.minecraft\:iron_ingot=false,50
```

- Without hourlyRate, dailyCap divided by 24 applies. Hourly rates accept six decimal places. Use multiples of 15 seconds from 15 through 3600.
- Without explicit group keys, sectors split equally. Once explicit, unspecified groups get zero. Empty groups and unassigned percentages leave funding unused. Totals over 100% scale proportionally. Existing reserves follow item IDs across moves and removals.
- Resources have relative admin weights (default 1). A weight of 0 stops new allocation but retains accrued reserves. All-zero resource groups leave their budget unused. An item weight of 3 has three times the baseline demand of an item with weight 1 in the same group.
- Global trends are enabled for fresh commodity-profile worlds and explicitly enabled when importing the commodity profile. Existing worlds otherwise retain their setting (older/custom worlds without a setting default to off). Node settings are enabled, log-volatility percent (default true,50). The effective weight is admin weight times exp(volatility/100 × trend signal); weights normalize within each group and across groups to conserve their assigned budget. No deviation limits, price caps or price feedback apply. The seven curve weights span 1h, 6h, 1d, 3d, 7d, 30d and 90d. Drag points vertically on the log-time graph. Disabled nodes retain their stochastic state.
- Old three-field trend rows remain readable: enabled,volatility,maximum. Nonzero maximum values are ignored; zero maximum remains disabled. Existing volatility numbers now describe log-weight volatility instead of percentage points. Editing a node writes the new format. Schema 7 upgrades retain all balances, outstanding submissions and pending settings; pre-weighted-budget.bin preserves the previous snapshot.
- Exclusive purchases consume bank currency at the fixed unit price. No price movement or inventory replenishment is applied. Legacy memoryMinutes, sinkResponse, populationMinutes, reserveHours and stockHours have no economic effect.

Fresh worlds start at 20 Spurs per active player-hour. Existing saves retain their configured hourly rate/daily cap. The virtual population never counts toward active player hours or creates Spurs. An explicit budget remains unchanged when using the add-only catalogue import; new sectors require manual allocations. The separate commodity profile reset deliberately replaces procurement policy and enables trends. If the old budget was implicit and used only the default sector names, import installs the new recommended sector shares. Otherwise implicit shares continue to be equal.

### Clearing and claims

There is no independent resource price: the clearing price is the accumulated reserve divided by total delivered units. A single supplier can capture the entire reserve; arbitrarily large supply can drive the price towards zero. For each resource, the exchange credits each UUID the floor of reserve microspurs times that player's units divided by all units. It retains rounding dust and unsupplied funds. One Spur equals 1,000,000 microspurs. Clearing issues the claim once, including for offline players. The stock estimate includes claims and displays whole units. A withdrawal transfers up to available standard bank capacity. A failed precheck leaves the claim intact.

## Settlement recovery

A live quote is single-use, expires after 200 ticks and is tied to the original menu and market revision. Only slots 0–35 participate. No drops or remote delivery. The server journals PREPARED, then INVENTORY and BANK in actual application order (submissions use INVENTORY only, withdrawals use BANK only), then the market snapshot and APPLIED. Every entry is flushed. The last marker before a crash may lag the actual operation.

An orderly stop requests a world save before archiving a clean journal. The bank, market and player saves are independent. A successful save request cannot prove all three stores survived power loss together. A nonempty pending.log at startup freezes trading, even if the last entry says APPLIED. Checkpoint before the 1 MiB journal limit on busy servers. Preserve previous.log externally if longer retention is required.

1. Stop access and preserve the entire world plus pending.log, previous.log and both snapshots.
2. Match transaction UUIDs to the recorded prior balance, slot counts, quote and market counters. Withdrawal plans record the amount and prior claim in microspurs. Check the external deposit and the claim deduction separately. Review the window ID on each submission against the surviving market snapshot. Compare player and bank data with the last consistent backup. Do not blindly reissue money or goods.
3. Restore a consistent backup or repair each affected domain under maintenance. Correct the stock estimate only after accounting for the actual balances.
4. Run the reviewed reconciliation command, audit, test one small trade and checkpoint. Never delete market.bin to reset a market.
