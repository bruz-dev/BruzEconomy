# ComputerCraft integration (API v1)

BruzEconomy exposes its **Central Exchange** (`bruzeconomy:vendor`) and **Market Broker**
(`bruzeconomy:market_display`) as CC: Tweaked peripherals on Minecraft 1.21.1 / NeoForge.
Install [CC: Tweaked](https://tweaked.cc/) for NeoForge, version 1.120.2 or newer for 1.21.1,
on the server and clients. CC is optional: BruzEconomy loads and trades normally without it.
No new blocks, block entities, world data format or recipes are required.

Place a computer/turtle against either block or connect a wired modem/network. Activate
the modem on the market block, then use `peripheral.getNames()`.
Both expose the additional type `bruz_market`; the primary types are
`bruz_exchange` and `bruz_broker`. They refer to the same central market across dimensions.

```lua
local market = peripheral.find("bruz_market")
assert(market, "Connect a broker or an exchange")
print(textutils.serialize(market.getMarketStatus()))
for _, item in ipairs(market.getItems("category:metals", "sell")) do
    print(item.id, item.price, item.reserve, item.submitted)
end
```

## Public methods (both blocks)

These methods read aggregate market data, not a player's identity, claims, inventory,
bank or submissions. A connected computer or wired network can read this public
market data without pairing; protect your physical/network access accordingly.
Calls that touch world state execute on the server thread. No chunk loading is forced.

| Method | Returns |
| --- | --- |
| `getApiVersion()` | Integer API contract version (1). |
| `getLocation()` | Table with `dimension`, `x`, `y`, `z`. |
| `getMarketStatus()` | Current market status, clearing countdown, availability and reserve. |
| `getItems([query [, side]])` | Array of listing tables, ordered by catalogue ID. Side: `"all"` (default), `"buy"`, or `"sell"`, from the player's perspective. |
| `getSnapshot([query [, side]])` | `{status=..., items=...}` captured together on the server thread. |
| `getCategories()` | Sorted array of current categories. |
| `getItem(id)` | One listing table; raises an error if unknown. |
| `getPrice(id)` | Indicative price per unit in Spurs (not an executable offer). |
| `getQuote(id, quantity)` | Non-binding quote table; quantity must be a whole number between 1 and 4096. |
| `watchMarket(enabled)` | Subscribe/unsubscribe this attachment to clearing events. |

Query matches the in-game catalogue search, including `category:metals`. IDs are exact catalogue
keys, including supported item variants rather than only Minecraft registry IDs.

### Status table

- `apiVersion`, `terminal`, `readOnly` (true on the broker), `quarantined`,
  `tradingAvailable` (global exchange readiness, not permission to trade).
- `window` (decimal string), `ticksRemaining`, `secondsRemaining`, `clearingSeconds`,
  `maxOrder`, `listings`, `reserve` (Spurs), `reserveMicrospurs` (exact decimal string).

### Listing table

- `id`, `name` (server display name), `side` (`sell` = submit goods to the exchange;
  `buy` = buy from the exchange), `category`, `available` (resolved prototype),
  `maxStackSize` (if resolved).
- `price` in Spurs per unit, `estimated` (true for procurement), `maxQuantity`
  (market order cap, **not** player stock or funds), `volume` (lifetime units, exact decimal string).
- Sell listings additionally include `reserve`, `reserveMicrospurs`, `submitted` (total units
  in current window, decimal string), `hourlyDemand` (Spurs/hour at the current allocation)
  and `lastPrice` (Spurs/unit, omitted until there has been a clearing with supply).

### Quote table

`id`, `side`, `requested`, `accepted`, `estimated`, `total` (Spurs),
`totalMicrospurs` (exact decimal string), `revision` and `window` (decimal strings).
A procurement quote reflects the additional units' estimated share of the reserve, not an
immediate payment or guaranteed final price. Buy prices are fixed by operators. Large purchases
can be partially accepted; confirm only a quantity/price you are willing to accept.
Lua numbers are floating point; use the exact string fields for monetary comparisons or
large counters. In particular, one Spur = 1,000,000 microspurs.

### Events

Call `watchMarket(true)` to receive `bruz_market_cleared` with arguments
`attachmentName, newWindow` (window is a decimal string). Example:

```lua
market.watchMarket(true)
while true do
    local _, name, window = os.pullEvent("bruz_market_cleared")
    print(name, "started window", window)
    print(textutils.serialize(market.getMarketStatus()))
end
```

After detach or reboot subscribe again. Prices can also change between clearings,
so poll at a reasonable rate (e.g. every 1–5 seconds) for dashboards.

## Exchange-only transactions

**The broker never exposes transaction or private-account methods.** A computer is not
a Minecraft player and cannot select an arbitrary player's UUID or silently act as a fake
player. Trades always use the real, non-creative player's ordinary 36-slot inventory,
personal Numismatics account, faction permissions and live vendor GUI. The existing
experimental-trading switch, bank safety checks and settlement journal apply.

### Pair a trusted computer

1. Find the computer ID with `os.getComputerID()` and the exchange coordinates with
   `exchange.getLocation()`.
2. While within six blocks of this exchange, run
   `/bruzeconomy_cc link <x> <y> <z> <computer-id>` as yourself.
3. Privately enter the generated one-time code on the trusted computer (e.g. a Lua script
   using `read("*")`). Open the same vendor GUI before the script calls `connect(code)`.
   The command's code expires in 60 seconds; the successful session lasts up to five minutes.
4. Closing the vendor GUI, moving out of range, losing access, changing world/store,
   disconnecting the peripheral or player, pairing again, expiry, or server restart invalidates
   the session. `/bruzeconomy_cc revoke` or `disconnect()` explicitly ends access.

A paired program can debit your bank, submit your goods and inspect your own data while
the vendor remains open; use only computers and programs you trust. Do not save or broadcast
the code. No unattended or remote trades from a broker, no inventory transfer API, no
administrator settings, no bank transfers to other accounts.

| Method | Returns |
| --- | --- |
| `connect(code)` | True after a one-time code, computer ID and live vendor session are validated. |
| `isConnected()` | Whether this attachment currently has valid authorization. |
| `disconnect()` | True if an active session was revoked. |
| `getAccount()` | `bankAvailable`, `balance` (omitted if unavailable), `claim`, `claimMicrospurs`, `withdrawable` (whole Spurs), `ticksRemaining` (authorization TTL). |
| `getPersonalListing(id)` | Public listing plus exact matching `inventoryCount`, `inventorySpace`, and for sell listings `personal`: `submitted`, optional `lastWindow`, `lastQuantity`, `lastPayout`, `lastPayoutMicrospurs`. |
| `prepareOrder(id, quantity)` | Quote fields plus a single-use `ticket` and `expiresInTicks` (200 ticks). No side effects on market or inventory. Replaces the previous ticket on that attachment. |
| `confirmOrder(ticket)` | Completed quote table plus `ok=true`. Consumes a matching ticket before settlement; stale/expired tickets fail without executing. |
| `cancelOrder()` | True; discards the pending ticket. |
| `withdraw()` | Number of whole Spurs withdrawn to your own account, retaining fractions. Clears the pending quote. |

```lua
-- After explicit pairing with the GUI open:
local q = exchange.prepareOrder("minecraft:iron_ingot", 32)
if q.accepted == 32 and q.total >= 1 then
    local ok, result = pcall(exchange.confirmOrder, q.ticket)
    if ok then print("Submitted:", result.accepted)
    else print(result) end
else
    exchange.cancelOrder()
end
```

Quotes expire when the price, supply, funding, or clearing window changes. The server
revalidates all conditions, including exact item components and bank funds/space, at
confirmation. A purchase delivers goods to the same player's inventory. Submission
settles into the clearing claim, not the bank. `withdraw()` converts whole claims.
Mutating methods use the same two-tick GUI order throttle. Concurrent GUI transactions
can invalidate a ticket or be throttled. A reviewed failure may require a new quote;
**never automatically retry an uncertain settlement**. Check `quarantined` and follow
[operator reconciliation](ADMIN.md) if the settlement journal needs review.

## Examples and tests

- [Market monitor](examples/market_monitor.lua) – public price board with a one-second
  update timer and clearing events.
- [Exchange order](examples/exchange_order.lua) – one player's explicitly priced trade,
  with an interactive pairing prompt.

Developers: `gradle -Psmoke -PcomputerCraft runGameTestServer` installs the pinned
CC:T version and exercises registered capabilities. `gradle -Psmoke runGameTestServer`
still checks normal startup without CC. `bash scripts/core-test.sh` also exercises
the API data contract and single-use ticket handling without Minecraft.
