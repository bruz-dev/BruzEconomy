-- Connect a wired modem or place a computer next to a broker/exchange.
local market = peripheral.find("bruz_market")
assert(market, "No market peripheral attached")
local monitor = peripheral.find("monitor") or term.current()
market.watchMarket(true)
while true do
    local ok, snapshot = pcall(market.getSnapshot, "", "sell")
    monitor.clear()
    monitor.setCursorPos(1, 1)
    if ok then
        local status, items = snapshot.status, snapshot.items
        table.sort(items, function(a, b) return a.price > b.price end)
        local _, height = monitor.getSize()
        monitor.write(("Window %s | %ds"):format(status.window, status.secondsRemaining))
        for i = 1, math.min(#items, height - 1) do
            local item = items[i]
            monitor.setCursorPos(1, i + 1)
            monitor.write(("%s %.3f"):format(item.name, item.price))
        end
    else
        monitor.write("Market unavailable")
    end
    local timer = os.startTimer(1)
    while true do
        local event, arg = os.pullEvent()
        if event == "timer" and arg == timer then break end
        if event == "bruz_market_cleared" then os.cancelTimer(timer) break end
    end
end
