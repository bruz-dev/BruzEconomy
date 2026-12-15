# Operating the Bruz exchange

## World setup

Back up the world, player data, Numismatics data and server scripts together. On first launch the mod creates `<world>/bruzeconomy/economy.properties`, `market.bin` and a separate site registry when the first vendor is placed. All terminals across all enabled dimensions share one market. The broker works in any dimension.

New files enable personal account trading. Existing settings, including the old `experimentalTrading=false` switch, remain in effect. Set the switch to false and run the economy reload to pause. Creative players can view prices. Fake players and spectators cannot use terminals. Owners receive a personal account on first vendor access if all Numismatics starter amounts are zero. The broker never opens an account.

For an existing currency supply, keep the vendor closed until the baseline is reconciled. Count standard bank balances once, add verified cash and other stores, adjust for known losses, then use the stock command. The exchange estimates circulating money from this baseline plus its own credits minus debits. It cannot observe every admin grant, hidden coin, private transfer, destroyed coin or overflow balance. The audit command is a lower bound. Reconcile after importing other economies or externally creating currency.

## Commands

All commands start with `/bruzeconomy` and require permission level 2.

| Subcommand | Effect |
| --- | --- |
| `placevendor x y z` | Register a counter facing the operator. Requires a loaded empty spot and air above within 64 blocks of 0,0 by default. Repeating a placement is safe. Limit 16 sites. |
| `removevendor x y z confirm` | Deregister and remove the vendor without drops. |
| `status` | Check bank compatibility, trading switch, quarantine, active time, reserve, stock, participation, credits and debits. |
| `market` | Show participation factors, session supplier concentration, gross issuance target, chunk-equivalents sold and commodity statistics. |
| `audit` | Compare estimated supply with standard Numismatics balances. |
| `stock amount confirm` | Correct the estimated stock only. Saves a market backup and logs the change. |
| `reload` | Validate the edited policy and catalogue, back up the old market, migrate compatible rows, close views and recheck the bank. |
| `backup` | Write market.backup.bin. Also keep complete world backups. |
| `checkpoint confirm` | Request synchronous player and world saves, then archive the applied journal. |
| `reconcile reviewed_and_confirm` | After manual repair, acknowledge an uncertain journal and unlock. Does not automatically replay or compensate. |

Use ordinary coordinates without the letters x y z. For example, stand near the counter location and run `/bruzeconomy placevendor 4 75 2` if the blocks at heights 75 and 76 are clear. Keep the front accessible and test interaction as a non-operator. Protect the surrounding entrance with existing spawn or faction policies. Check vanilla spawn protection if an operator can trade but ordinary players cannot.

## Catalogue and policy

A property row has nine comma-separated fields. Escape the colon in a properties **key**. Values are case sensitive.

```properties
good.minecraft\:iron_ingot=VENDOR_BUYS,metals,4,1,30,100,2,0,false
good.bruzeconomy\:market_display=VENDOR_SELLS,information,300,100,1000,0.1,1,0,true
tag.c\:ingots/tin=VENDOR_BUYS,metals,4,1,30,80,1,0,false
```

Fields are direction, sector, base spurs, floor, ceiling, target units per participant-day, relative procurement weight, chunk-equivalent and stable-price flag. Each stackable tag member receives its own row and weight. Explicit entries win, followed by tags in lexical order. Keep the total below 513 entries. Unknown IDs log warnings and are omitted. A changed resolved catalogue at startup fails closed to protect the old ledger. Restore the original mods and settings before migrating through the live reload command. Apply policy edits while the previous state is loaded, then run the economy reload before restarting. Restore the previous properties file if validation fails.

The catalogue accepts exact default stacks only for procurement. Different components, customized names, nested contents, damage and unsupported nonstackable goods are refused. Numismatics, Bruz and TaCZ items are excluded from procurement. TaCZ strategic entries identify variants via the release's own builder. Adding one requires reviewing its acquisition paths and adding matching pack gates. Check for conversion loops before adding new items.

| Setting | Default and interpretation |
| --- | --- |
| dimensions, radius | minecraft:overworld, 64. Dimension list uses commas without spaces. Removal remains possible after a dimension is disabled. |
| baseline | 0 on first creation. For later corrections use the stock command. |
| moneyPerParticipant, dailyCap, correction | 5000 target spurs, 1500 spurs per normalized participant-day, 0.1 correction with a 5% stock deadband. |
| technology, access | Neutral 1.0 each. EPI equals smoothed population times the square root of their product. Manual factors until sustained pack data supports estimates. |
| decay, sensitivity, maxChange | 2.0 exponential marginal decay, 0.2 feedback sensitivity, 0.1 maximum reference move per six active hours. |
| territoryTarget | 10 purchased chunk-equivalents per normalized player-day. Small equals one, large equals 25. Discounts freeze when capacity is unknown. |
| shortMinHours, shortMaxHours, shortAmplitude | 2, 12, 0.25. Seeded per-sector triangular cycles. Set amplitude to zero to disable. |
| longMinHours, longMaxHours, longAmplitude | 72, 336, 0.4. Combined events reweight the existing issuance pool. |

Time advances with server ticks. Every minute, movement or a recent interaction contributes to effective activity. The rolling seven-day window normalizes four hours per player-day and ramps up over the first week. Automation and alts can bias this estimate. Disconnected time grants no catch-up budget. The first active vendor session can open one reserve of at most six hours of issuance at one normalized participant. This is spendable procurement capacity, never a direct payment. Subsequent hourly grants replace forecast burns plus bounded stock correction. Allocation by commodity weight and sector disturbances cannot exceed the global reserve. A fixed seed and active hour restore the disturbance phases on restart. A partial hour of activity can be lost on restart.

Purchases consume the displayed total in spurs. Sales pay differences of cumulative marginal payouts, preventing split-order rounding gains at unchanged demand. Hourly demand recovery and a 72-hour flow estimate inform the six-hour reference updates. The broker records up to 12 reference samples. Market signals describe artificial vendor demand. A supplier HHI near one means one supplier received most of this server session's issuance. Statistics become unavailable above 4096 distinct suppliers. Private trade and barter are unobserved.

## Settlement recovery

A live quote is single-use, expires after 200 ticks and is tied to the original menu and market revision. Only slots 0–35 participate. No drops or remote delivery. The server journals PREPARED, then INVENTORY and BANK in actual application order, then the market snapshot and APPLIED. Every entry is flushed. The last marker before a crash may lag the actual operation.

An orderly stop requests a world save before archiving a clean journal. The bank, market and player saves are independent. A successful save request cannot prove all three stores survived power loss together. A nonempty pending.log at startup freezes trading, even if the last entry says APPLIED. Checkpoint before the 1 MiB journal limit on busy servers. Preserve previous.log externally if longer retention is required.

1. Stop access and preserve the entire world plus pending.log, previous.log, vendors.txt and both snapshots.
2. Match transaction UUIDs to the recorded prior balance, slot counts, quote and market counters. Compare player and bank data with the last consistent backup. Do not blindly reissue money or goods.
3. Restore a consistent backup or repair each affected domain under maintenance. Correct the stock estimate only after accounting for the actual balances.
4. Run the reviewed reconciliation command, audit, test one small trade and checkpoint. Never delete market.bin to reset a market.
