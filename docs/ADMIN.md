# Operating the Bruz exchange

## World setup

Back up the world, player data, Numismatics data and server scripts together. On first launch the mod creates `<world>/bruzeconomy/economy.properties` and `market.bin`. All terminals across all dimensions share one market. The broker works in any dimension.

New files enable personal account trading. Players can select Bank (default) or Inventory on the vendor Sell tab. Inventory payouts issue exact physical Numismatics coins without crediting the bank; sales are declined if the payout cannot fit after removing the goods. Purchases still use the bank. Existing settings, including the old `experimentalTrading=false` switch, remain in effect. Set the switch to false and run the economy reload to pause. Creative players can view prices. Fake players and spectators cannot use terminals. Owners receive a personal account on first vendor access if all Numismatics starter amounts are zero. The broker never opens an account.

For an existing currency supply, keep the vendor closed until the baseline is reconciled. Count standard bank balances once, add verified cash and other stores, adjust for known losses, then use the stock command. The exchange estimates circulating money from this baseline plus its own credits minus debits. It cannot observe every admin grant, hidden coin, private transfer, destroyed coin or overflow balance. The audit command is a lower bound. Reconcile after importing other economies or externally creating currency.

## Exchange desk

Run `/bruzeconomy admin` as a player with permission level 2. Use the mouse wheel to page through listings. Escape or right-click returns to the previous page. Changes are world-wide. A successful market edit closes open trading sessions and invalidates other operators’ snapshots.

- **Sell** and **Buy** follow the player’s perspective. Use **+** to search registered items by display name or ID. Sell also accepts procurement tags. Select a listing to set its starting price, bounds and depth. **More** contains sector, minutes per unit, territory footprint and removal. Save commits both pages. Removing a listing deletes its pool. Change direction by removing and adding it in the other category.
- **Live rate** changes a single pool’s marginal price within its bounds, keeping its depth and volume. It starts a fresh profitability trial. This applies immediately on Save and prices can still move. Changing **Start** recreates the pool with the specified starting depth.
- **Recipes** shows disabled rules. Use **+** to search loaded recipes, switch between recipe ID and output, or enter an exact ID. Select a blocked rule and confirm to restore it. An overlapping rule can still block the recipe. Output matching uses the declared result. Use ID for dynamic outputs. The vendor remains Creative-only.
- **Policy** controls trading, issuance, liquidity and sector disturbances. Rates are decimal fractions. The last page corrects estimated currency stock without altering accounts. Use only after auditing the actual supply.

Recipe edits reload server data, which can briefly interrupt gameplay. Rules persist in `<world>/bruzeconomy/recipes.txt` and are reapplied on startup and data reload. This covers recipes in the Minecraft recipe manager. Independent custom workstations, loot and scripted rewards may have other sources. On upgrade remove the old `kubejs/server_scripts/bruzeconomy_progression.js` if installed. BruzEconomy no longer needs KubeJS.

Catalogue and policy edits first validate the candidate and back up the previous settings and snapshot. The files are `economy.backup.properties` and `market.backup.bin`. Later backups can supersede the snapshot. Keep a full world backup for recovery. The journal repair command remains separate from ordinary configuration.

## Commands

All commands start with `/bruzeconomy` and require permission level 2.

| Subcommand | Effect |
| --- | --- |
| `admin` | Open the operator menu in game. |
| `status` | Check bank compatibility, trading switch, quarantine, active time, emergency issuance headroom, stock, credits and debits. |
| `market` | Inspect supplier concentration, depth, volumes and virtual profits. |
| `audit` | Compare estimated supply with standard Numismatics balances. |
| `stock amount confirm` | Correct the estimated stock only. Saves a market backup and logs the change. |
| `reload` | Validate the edited policy and catalogue, back up the old market, migrate compatible rows, close views and recheck the bank. |
| `backup` | Write market.backup.bin. Also keep complete world backups. |
| `checkpoint confirm` | Request synchronous player and world saves, then archive the applied journal. |
| `reconcile reviewed_and_confirm` | After manual repair, acknowledge an uncertain journal and unlock. Does not automatically replay or compensate. |

## Upgrade

Update all clients together with the server, even though the mod version remains 0.2.0-beta. The packet format changed. Resolve any interrupted settlement before upgrading. Existing vendor blocks work without a site registry. Use the Creative tab for placement and Creative breaking for removal.

First load converts the previous nine-field catalogue and v1/v2 ledger to the new eight-field catalogue and v3 snapshot. Keep the complete pre-upgrade backup to roll back. The converter also saves pre-amm.properties and, when present, pre-amm.bin. The default price and issuance scale is 0.16 of the old scale, except the large claim uses 0.24 to start at 480. Old artificial throughput is converted to mean intervals. Pool prices restart from configured initial values. No player money is redenominated. Check purchasing power on established worlds.

## Catalogue

Edit economy.properties while the server is running, then use the economy reload command. Explicit entries override tag entries. Tags support procurement only. Escape colons in property keys.

```properties
good.minecraft\:iron_ingot=VENDOR_BUYS,metals,0.64,0.16,4.8,14.4,800,0
good.bruzeconomy\:market_display=VENDOR_SELLS,information,48,16,160,14400,256,0
```

In order, the fields are direction from the vendor's perspective, sector, initial spurs per unit, minimum, maximum, mean minutes per virtual unit per active player, starting exponential depth and territory size. Territory size describes the footprint, independent of pricing. Changing initial price resets that pool. Changing only depth scales sensitivity without moving price.

## Market controls

- Each active minute, independent Poisson events consume goods from Sell pools and supply Buy pools. The active count samples movement and recent block interactions, excluding Creative, fake, dead and spectator players. With no active players, artificial volume and liquidity experiments stop. Sector shocks use shortMinHours/shortMaxHours (2–12) and longMinHours/longMaxHours (72–336). Set shortAmplitude and longAmplitude to zero to disable shocks.
- Genuine player purchases move the price up by exp(q/depth); sales move it down by exp(-q/depth). The total integrates the exponential marginal price curve, continuing at the floor or ceiling for any remainder. Purchases round up and sales round down once per order. The exchange never runs out of items or artificial demand. Order limit denotes technical settlement limits (4,096 items, integer payment representation or emergency ledger headroom), not stock.
- dailyCap is a soft issuance target per individual procurement market per active player-day (default 240). Each market accumulates credit at dailyCap × active / 1440 per minute, up to six hours of credit; actual payouts debit only that market. Negative credit attenuates only its future artificial demand by 1/(1 + debt/(dailyCap × active)). This never rejects a sale or takes liquidity from another item. The global 10^12-spur accounting ceiling remains an emergency backstop. Sustained sales at positive price floors can still create money.
- Every trialMinutes (360 active minutes), the LP measures absolute daily profit from genuine turnover at ammFee (0.02) less dailyCost (0.0001) times average capital (twice marginal price times depth). It compares paired windows with a random log-depth step probeStep (0.08) and moves half a step toward the better result. Set probeStep to zero to disable experiments. Changing depth preserves price. Each market owns its profit trial and quote revision. Virtual events, fees and costs never touch player balances. See [simulation](SIMULATION.md).

## Settlement recovery

A live quote is single-use, expires after 200 ticks and is tied to the original menu and market revision. Only slots 0–35 participate. No drops or remote delivery. The server journals PREPARED, then INVENTORY and BANK in actual application order (cash sales use a single INVENTORY stage and no BANK stage), then the market snapshot and APPLIED. Every entry is flushed. The last marker before a crash may lag the actual operation.

An orderly stop requests a world save before archiving a clean journal. The bank, market and player saves are independent. A successful save request cannot prove all three stores survived power loss together. A nonempty pending.log at startup freezes trading, even if the last entry says APPLIED. Checkpoint before the 1 MiB journal limit on busy servers. Preserve previous.log externally if longer retention is required.

1. Stop access and preserve the entire world plus pending.log, previous.log and both snapshots.
2. Match transaction UUIDs to the recorded prior balance, slot counts, quote and market counters. Cash sales have a cash-prefixed slot plan with before/after item IDs and counts; their recorded bank balance is not changed. Compare player and bank data with the last consistent backup. Do not blindly reissue money or goods.
3. Restore a consistent backup or repair each affected domain under maintenance. Correct the stock estimate only after accounting for the actual balances.
4. Run the reviewed reconciliation command, audit, test one small trade and checkpoint. Never delete market.bin to reset a market.

## Exponential market upgrade (schema 4)

Back up the entire world. The v3 snapshot migrates to schema 4, retaining the ledger, item volumes and marginal prices. Old item reserve / 2 becomes exponential depth, clamped to configured limits, matching local sensitivity before clamping. The old shared budget is discarded; LP trial statistics restart and local credit begins at zero. The first v3 load saves `pre-exponential.bin`. Existing policy keys and catalogue rows remain compatible. Resolve pending journals before trading; do not downgrade a schema-4 snapshot without a consistent world backup.
