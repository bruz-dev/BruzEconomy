# ComputerCraft integration (API v2)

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
market data without a key; protect your physical/network access accordingly.
Calls that touch world state execute on the server thread. No chunk loading is forced.

| Method | Returns |
| --- | --- |
| `getApiVersion()` | Integer API contract version (2). |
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

**The broker never exposes transaction or private-account methods.** Use a private
exchange key to authorize calls on the exchange. A computer cannot select a player's UUID
or act as a fake player. The key identifies the actual online player. Trades still use the
player's ordinary 36-slot inventory, personal Numismatics account, faction permissions
and live vendor GUI. The experimental-trading switch, bank safety checks and settlement
journal continue to apply.

### Generate an exchange key

1. Run `/bruzeconomy cc` as yourself. No computer ID or exchange coordinates are required.
2. Click the random key in your private chat message to copy it to the clipboard.
3. Paste it into a trusted Lua program, preferably with `read("*")` rather than saving it
   in a file. Pass the key as the first argument to every private/account-dependent method.
4. Run `/bruzeconomy cc` again to generate a new key; the previous key and its pending
   order are invalid immediately, on every computer. Use `/bruzeconomy cc revoke` to
   invalidate your key without issuing a replacement.

Keys are generated from 256 bits of secure randomness; the server-side registry is kept only in memory.
There is at most one active key per player; no attachment binding or separate connect
step exists. A key is reusable during your online player session. Logging out, replacing
the player's server entity (e.g. respawning) or restarting the server ends the session.
Closing the exchange GUI does not revoke your key, but prevents trading and invalidates
the old menu's order tickets. Account reads require your key and an eligible online
player; they do not require your GUI to be open. For order preparation, confirmation
or withdrawal, open the same exchange that the computer is calling.

Anyone with your key can access your account through an exchange peripheral while
the key is valid, so treat it like a password. Do not share, print, transmit over rednet,
or persist it. No unattended or remote trades from a broker, no inventory transfer API,
no administrator settings, and no bank transfers to other accounts.

| Method | Returns |
| --- | --- |
| `isKeyValid(key)` | Whether this key still authorizes an online player; does not guarantee trading is available. |
| `getAccount(key)` | `bankAvailable`, `balance` (omitted if unavailable), `claim`, `claimMicrospurs`, `withdrawable` (whole Spurs). |
| `getPersonalListing(key, id)` | Public listing plus exact matching `inventoryCount`, `inventorySpace`, and for sell listings `personal`: `submitted`, optional `lastWindow`, `lastQuantity`, `lastPayout`, `lastPayoutMicrospurs`. |
| `prepareOrder(key, id, quantity)` | Quote fields plus a single-use `ticket` and `expiresInTicks` (200 ticks). No side effects on market or inventory. Replaces the previous ticket for this key. |
| `confirmOrder(key, ticket)` | Completed quote table plus `ok=true`. Consumes a matching ticket before settlement; stale/expired tickets fail without executing. Requires the same live vendor menu used to prepare the ticket. |
| `cancelOrder(key)` | True; discards the pending ticket. |
| `withdraw(key)` | Number of whole Spurs withdrawn to your own account, retaining fractions. Clears the pending quote. |

```lua
local exchange = peripheral.find("bruz_exchange")
assert(exchange, "Connect an exchange")
write("Exchange key: ")
local key = read("*")
assert(exchange.isKeyValid(key), "Run /bruzeconomy cc for a new key")
local account = exchange.getAccount(key)
print("Balance:", account.balance)
-- For transactions, open this exchange GUI before the program makes these calls:
local q = exchange.prepareOrder(key, "minecraft:iron_ingot", 32)
if q.accepted == 32 and q.total >= 1 then
    local ok, result = pcall(exchange.confirmOrder, key, q.ticket)
    if ok then print("Submitted:", result.accepted)
    else print(result) end
else
    exchange.cancelOrder(key)
end
```

API v2 replaces the v1 separate connection flow: scripts must supply their key on each
private method call. Public methods are unchanged.

Quotes expire when the price, supply, funding, or clearing window changes. The server
revalidates all conditions, including exact item components and bank funds/space, at
confirmation. A purchase delivers goods to the same player's inventory. Submission
settles into the clearing claim, not the bank. `withdraw(key)` converts whole claims.
Mutating methods use the same two-tick GUI order throttle. Concurrent GUI transactions
can invalidate a ticket or be throttled. A reviewed failure may require a new quote;
**never automatically retry an uncertain settlement**. Check `quarantined` and follow
[operator reconciliation](ADMIN.md) if the settlement journal needs review.

## Examples and tests

- [Market monitor](examples/market_monitor.lua) – public price board with a one-second
  update timer and clearing events.
- [Exchange order](examples/exchange_order.lua) – one player's explicitly priced trade,
  with an interactive exchange-key prompt.

Developers: `gradle -Psmoke -PcomputerCraft runGameTestServer` installs the pinned
CC:T version and exercises registered capabilities. `gradle -Psmoke runGameTestServer`
still checks normal startup without CC. `bash scripts/core-test.sh` also exercises
the API data contract, session-key rotation/revocation and single-use ticket handling without Minecraft.
