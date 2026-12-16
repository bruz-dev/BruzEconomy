# Operating the Bruz exchange

## World setup

Back up the world, player data, Numismatics data and server scripts together. On first launch the mod creates `<world>/bruzeconomy/economy.properties` and `market.bin`. All terminals across all dimensions share one market. The broker works in any dimension.

New files enable personal account trading. Players can select Bank (default) or Inventory on the vendor Sell tab. Inventory payouts issue exact physical Numismatics coins without crediting the bank; sales are declined if the payout cannot fit after removing the goods. Purchases still use the bank. Existing settings, including the old `experimentalTrading=false` switch, remain in effect. Set the switch to false and run the economy reload to pause. Creative players can view prices. Fake players and spectators cannot use terminals. Owners receive a personal account on first vendor access if all Numismatics starter amounts are zero. The broker never opens an account.

For an existing currency supply, keep the vendor closed until the baseline is reconciled. Count standard bank balances once, add verified cash and other stores, adjust for known losses, then use the stock command. The exchange estimates circulating money from this baseline plus its own credits minus debits. It cannot observe every admin grant, hidden coin, private transfer, destroyed coin or overflow balance. The audit command is a lower bound. Reconcile after importing other economies or externally creating currency.

## Exchange desk

Run `/bruzeconomy admin` as a player with permission level 2. Use the mouse wheel to page through listings. Escape or right-click returns to the previous page. Changes are world-wide. A successful market edit closes open trading sessions and invalidates other operators’ snapshots.

- **Sell** and **Buy** follow the player’s perspective. Use **+** to search registered items by display name or ID. Sell also accepts procurement tags. Give each resource a sector. Prices adjust automatically. For exclusive goods, set a starting price, bounds and depth. **More** contains the sector, restock interval and territory footprint. Saving commits both pages. Removing a listing discards its history and reserve. Change direction by removing and adding the item.
- **Ref. rate** changes an exclusive price within its bounds. Changing **Start** resets that price.
- **Recipes** shows disabled rules. Use **+** to search loaded recipes, switch between recipe ID and output, or enter an exact ID. Select a blocked rule and confirm to restore it. An overlapping rule can still block the recipe. Output matching uses the declared result. Use ID for dynamic outputs. The vendor remains Creative-only.
- **Policy** controls trading, activity funding, smoothing, reserve capacity and circulation feedback. The last page corrects estimated currency stock without altering accounts. Use only after auditing the actual supply.

Recipe edits reload server data, which can briefly interrupt gameplay. Rules persist in `<world>/bruzeconomy/recipes.txt` and are reapplied on startup and data reload. This covers recipes in the Minecraft recipe manager. Independent custom workstations, loot and scripted rewards may have other sources. On upgrade remove the old `kubejs/server_scripts/bruzeconomy_progression.js` if installed. BruzEconomy no longer needs KubeJS.

Catalogue and policy edits first validate the candidate and back up the previous settings and snapshot. The files are `economy.backup.properties` and `market.backup.bin`. Later backups can supersede the snapshot. Keep a full world backup for recovery. The journal repair command remains separate from ordinary configuration.

## Commands

All commands start with `/bruzeconomy` and require permission level 2.

| Subcommand | Effect |
| --- | --- |
| `admin` | Open the operator menu in game. |
| `status` | Check bank compatibility, trading switch, quarantine, active time, emergency issuance headroom, stock, credits and debits. |
| `market` | Inspect supplier concentration, hourly spending targets, recent supply, reserves and lifetime volumes. |
| `audit` | Compare estimated supply with standard Numismatics balances. |
| `stock amount confirm` | Correct the estimated stock only. Saves a market backup and logs the change. |
| `reload` | Validate the edited policy and catalogue, back up the old market, migrate compatible rows, close views and recheck the bank. |
| `backup` | Write market.backup.bin. Also keep complete world backups. |
| `checkpoint confirm` | Request synchronous player and world saves, then archive the applied journal. |
| `reconcile reviewed_and_confirm` | After manual repair, acknowledge an uncertain journal and unlock. Does not automatically replay or compensate. |

## Upgrade to schema 6

Back up the complete world, including player and bank data. Resolve pending settlements with the previous version before upgrading. Update server and clients together. Start with the original properties and pack. The first successful upgrade saves the previous state as `pre-discovery.bin`. Keep the full backup for rollback.

Schema 5 retains the ledger, active time, fractional reserves, volumes and exclusive prices. Resource price history starts fresh because the old market did not record recent unit supply. The first sellers may see higher prices. Earlier versions keep their legacy conversion rules and start with no earned reserves. Old eight-field resource rows still load. Their numerical pricing fields no longer control payouts. Old liquidity probes and random disturbances are retired. Missing policy keys use the defaults below.

## Catalogue

Use the desk or edit economy.properties while the server runs, then run `/bruzeconomy reload`. Explicit items beat tags. If two tags overlap, the lexically first key owns the item. Only resolved items count. Keep interchangeable resources in the same sector so adding variants cannot increase that sector's total allocation.

```properties
good.minecraft\:iron_ingot=VENDOR_BUYS,metals
tag.c\:ingots/copper=VENDOR_BUYS,metals
good.bruzeconomy\:market_display=VENDOR_SELLS,information,48,16,160,14400,256,0
```

The vendor buys resources and sells exclusives. Exclusive rows give sector, initial price, minimum, maximum, active player-minutes per replenished unit, exponential depth and territory footprint. Territory footprint has no effect on price. Check alternate crafting, loot and modded workstations before treating a good as exclusive.

## Market controls

| Key | Default | Effect |
| --- | ---: | --- |
| dailyCap | 240 | Global purchasing authority per 24 non-AFK player-hours, equivalent to 10 spurs per hour |
| memoryMinutes | 120 | Time constant for supply, recent currency flows and the spending adjustment |
| populationMinutes | 15 | Time constant for estimated active population |
| reserveHours | 12 | Capacity measured in hours of funding at smoothed population, with at least one player and four spurs of capacity |
| stockHours | 72 | Circulation threshold in hours of global funding per active player. Set to 0 to disable |
| sinkResponse | 0.35 | Maximum fractional adjustment to exclusive replenishment speed |

The server samples once per second. Movement or block interaction within 60 seconds counts. Creative, spectator, dead and fake players are excluded. This heuristic cannot prove human presence. Every 300 ticks the Exchange splits measured funding equally among populated sectors, then equally among their items. Empty windows freeze prices and funding. Excess funding above capacity expires. Falling capacity preserves prior credit. No credit enters player accounts until settlement.

### Pricing a sale

Let D be an item's target spending over one memory interval and S its exponentially weighted number of units already purchased. After one interval about 37% of a sale's weight remains. Quotes and failed orders add nothing. The next unit has marginal price D/(1+S), with one prior unit to keep the initial price finite. For Q units, the integrated value is D × ln(1 + Q/(1+S)). Steady supply pushes this towards target spending divided by units supplied. Completed sales immediately add Q to S.

Below two spurs of reserve, marginal payout scales with remaining credit divided by two, including during the order. The threshold is independent of demand and reserve capacity. Player sales round down and exclusive purchases round up. If the order pays less than one spur, no items change hands. The server checks earned credit, the ledger ceiling and the current quote before settlement. No guaranteed resource floor applies.

### Currency circulation

At defaults the circulation threshold is 720 spurs times smoothed active population, with a minimum of one player. Above the threshold, the target spending fraction moves towards the square of threshold divided by estimated stock. Below it, the fraction recovers towards 100%. The Exchange still allocates the full measured activity budget subject to capacity. The fraction affects prices and never confiscates balances. Check `/bruzeconomy status` for this fraction and `/bruzeconomy market` for individual targets.

Exclusive purchases raise prices along a capped exponential curve and remove currency. Active time replenishes supply. A surplus of recent issuance slows replenishment and a surplus of recent spending speeds it up. Prices stay inside shop bounds. If players stop buying, issuance can slow substantially and some orders may become unpayable. See the [paired simulations](SIMULATION.md). Audit external grants and provide useful repeat purchases.

## Settlement recovery

A live quote is single-use, expires after 200 ticks and is tied to the original menu and market revision. Only slots 0–35 participate. No drops or remote delivery. The server journals PREPARED, then INVENTORY and BANK in actual application order (cash sales use a single INVENTORY stage and no BANK stage), then the market snapshot and APPLIED. Every entry is flushed. The last marker before a crash may lag the actual operation.

An orderly stop requests a world save before archiving a clean journal. The bank, market and player saves are independent. A successful save request cannot prove all three stores survived power loss together. A nonempty pending.log at startup freezes trading, even if the last entry says APPLIED. Checkpoint before the 1 MiB journal limit on busy servers. Preserve previous.log externally if longer retention is required.

1. Stop access and preserve the entire world plus pending.log, previous.log and both snapshots.
2. Match transaction UUIDs to the recorded prior balance, slot counts, quote and market counters. Cash sales have a cash-prefixed slot plan with before/after item IDs and counts; their recorded bank balance is not changed. Compare player and bank data with the last consistent backup. Do not blindly reissue money or goods.
3. Restore a consistent backup or repair each affected domain under maintenance. Correct the stock estimate only after accounting for the actual balances.
4. Run the reviewed reconciliation command, audit, test one small trade and checkpoint. Never delete market.bin to reset a market.
