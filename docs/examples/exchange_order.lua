-- Run: exchange_order <catalogue-id> <quantity>
-- This example places ONE explicitly confirmed order, not a retry loop.
local id, quantity = ...
quantity = tonumber(quantity)
assert(id and quantity, "Usage: exchange_order <catalogue-id> <quantity>")
local exchange = peripheral.find("bruz_exchange")
assert(exchange, "No exchange peripheral attached")
local location = exchange.getLocation()
local preview = exchange.getQuote(id, quantity)
print(("%s %d %s: %s %.6f Spurs"):format(
    preview.side, preview.accepted, preview.id, preview.estimated and "estimate" or "cost", preview.total))
print(("Run /bruzeconomy_cc link %d %d %d %d"):format(
    location.x, location.y, location.z, os.getComputerID()))
write("Pairing code: ")
local code = read("*")
print("Open the exchange GUI now. Connecting in 8 seconds.")
sleep(8)
exchange.connect(code)
code = nil
local ok, err = pcall(function()
    local order = exchange.prepareOrder(id, quantity)
    -- Only accept the exact preview quantity and total. Never auto-accept a new price.
    if order.accepted ~= quantity or order.accepted ~= preview.accepted
        or order.totalMicrospurs ~= preview.totalMicrospurs then
        exchange.cancelOrder()
        error("Quote changed or partially available. Review and run again.")
    end
    local result = exchange.confirmOrder(order.ticket)
    print(("Completed %s %d %s"):format(result.side, result.accepted, result.id))
end)
pcall(exchange.disconnect)
if not ok then error(err) end
