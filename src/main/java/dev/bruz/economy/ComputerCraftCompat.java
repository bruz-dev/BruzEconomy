package dev.bruz.economy;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bruz.economy.core.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Optional CC:T bridge; nothing in this class is loaded on a server without ComputerCraft. */
public final class ComputerCraftCompat {
    private ComputerCraftCompat(){}
    // Session keys are main-thread only. Attachments are used for liveness and public events, never identity.
    private static final ComputerSessionKeys<ServerPlayer> keys=new ComputerSessionKeys<>();
    private static final Set<Attachment> watchers=ConcurrentHashMap.newKeySet();

    private static final class Attachment {
        final Terminal terminal;
        final IComputerAccess computer;
        volatile boolean live=true;
        Attachment(Terminal terminal,IComputerAccess computer){this.terminal=terminal;this.computer=computer;}
    }
    private static int now(){return BruzEconomy.server.getTickCount();}
    private static boolean online(ServerPlayer p){
        return BruzEconomy.server!=null&&!(p instanceof FakePlayer)&&
            BruzEconomy.server.getPlayerList().getPlayer(p.getUUID())==p;
    }
    static void clear(){keys.clear();watchers.clear();}
    static void tick(){
        if(BruzEconomy.server==null||now()%20!=0)return;
        keys.retain(ComputerCraftCompat::online);
    }
    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)keys.revoke(p.getUUID());
    }
    static void cleared(){
        // A wired network can have numerous consumers; only opt-in attachments receive events.
        for(Attachment a:watchers){
            try{
                if(!a.live||!a.terminal.present()){watchers.remove(a);continue;}
                a.computer.queueEvent("bruz_market_cleared",a.computer.getAttachmentName(),
                    Long.toString(BruzEconomy.store.market.ledger.window()));
            }catch(RuntimeException|LinkageError detached){watchers.remove(a);}
        }
    }
    static void register(IEventBus bus){
        bus.addListener(ComputerCraftCompat::capabilities);
        NeoForge.EVENT_BUS.addListener(ComputerCraftCompat::loggedOut);
    }
    private static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlock(PeripheralCapability.get(),(level,pos,state,be,side)->
            level instanceof ServerLevel serverLevel?new Exchange(serverLevel,pos):null,BruzEconomy.VENDOR.get());
        event.registerBlock(PeripheralCapability.get(),(level,pos,state,be,side)->
            level instanceof ServerLevel serverLevel?new Broker(serverLevel,pos):null,BruzEconomy.DISPLAY.get());
    }
    static Component keyMessage(String key){
        return Component.literal("Your new exchange key (click to copy): ")
            .append(Component.literal(key).withStyle(style->style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD,key))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.literal("Copy exchange key")))));
    }
    static LiteralArgumentBuilder<CommandSourceStack> commands(){
        return Commands.literal("cc")
            .requires(source->source.getEntity() instanceof ServerPlayer p&&!(p instanceof FakePlayer))
            .executes(ctx->{
                ServerPlayer p=ctx.getSource().getPlayerOrException();
                if(!online(p)){
                    ctx.getSource().sendFailure(Component.literal("Only a logged-in player can issue an exchange key."));
                    return 0;
                }
                String key=keys.issue(p.getUUID(),p);
                p.sendSystemMessage(keyMessage(key));
                p.sendSystemMessage(Component.literal("Previous keys and pending orders are invalid. Keep this key private; it grants access to your account while you are online. Use /bruzeconomy cc revoke to terminate it."));
                return 1;
            })
            .then(Commands.literal("revoke").executes(ctx->{
                ServerPlayer p=ctx.getSource().getPlayerOrException();
                keys.revoke(p.getUUID());
                p.sendSystemMessage(Component.literal("ComputerCraft exchange key revoked."));
                return 1;
            }));
    }

    /** Both blocks expose the same public, non-player-specific market data. All world reads run on the server thread. */
    public abstract static class Terminal implements IPeripheral {
        final ServerLevel level;
        final BlockPos pos;
        final boolean exchange;
        private final Map<IComputerAccess,Attachment> attachments=new ConcurrentHashMap<>();
        Terminal(ServerLevel level,BlockPos pos,boolean exchange){
            this.level=level;this.pos=pos.immutable();this.exchange=exchange;
        }
        @Override public final String getType(){return exchange?"bruz_exchange":"bruz_broker";}
        @Override public final Set<String> getAdditionalTypes(){return Set.of("bruz_market");}
        @Override public final boolean equals(IPeripheral other){
            return other instanceof Terminal t&&t.level==level&&t.pos.equals(pos)&&t.exchange==exchange;
        }
        @Override public final void attach(IComputerAccess computer){
            Attachment old=attachments.put(computer,new Attachment(this,computer));
            if(old!=null){old.live=false;watchers.remove(old);}
        }
        @Override public final void detach(IComputerAccess computer){
            Attachment a=attachments.remove(computer);
            if(a!=null){a.live=false;watchers.remove(a);}
        }
        private Attachment attachment(IComputerAccess computer)throws LuaException{
            Attachment a=attachments.get(computer);
            if(a==null||!a.live)throw new LuaException("Peripheral detached");
            return a;
        }
        final boolean present(){
            return BruzEconomy.server==level.getServer()&&level.hasChunkAt(pos)&&
                level.getBlockState(pos).is(exchange?BruzEconomy.VENDOR.get():BruzEconomy.DISPLAY.get());
        }
        final Market market()throws LuaException{
            if(!present())throw new LuaException("Market terminal no longer available");
            if(BruzEconomy.store==null)throw new LuaException("Market unavailable");
            return BruzEconomy.store.market;
        }
        final Market.Quote quote(Market market,String id,double quantity)throws LuaException{
            try{
                if(id.length()>128||Catalogue.stack(id).isEmpty())throw new IllegalArgumentException("Unknown or unavailable listing");
                return market.quote(id,ComputerMarketApi.quantity(quantity));
            }catch(IllegalArgumentException e){throw new LuaException("Invalid listing or quantity (whole number 1-"+Market.MAX_ORDER+")");}
        }
        private Map<String,Object> status(Market m){
            Map<String,Object> status=ComputerMarketApi.status(m);
            status.put("apiVersion",ComputerMarketApi.VERSION);
            status.put("terminal",getType());
            status.put("readOnly",!exchange);
            status.put("quarantined",BruzEconomy.store.quarantined());
            status.put("tradingAvailable",BruzEconomy.tradingAvailable());
            return status;
        }
        private Map<String,Object> row(Market m,Market.View view){
            Map<String,Object> row=ComputerMarketApi.row(m,view);
            ItemStack stack=Catalogue.stack(view.id());
            row.put("name",stack.isEmpty()?view.id():stack.getHoverName().getString());
            row.put("available",!stack.isEmpty());
            if(!stack.isEmpty())row.put("maxStackSize",stack.getMaxStackSize());
            return row;
        }
        private List<Map<String,Object>> items(Market m,Optional<String> query,Optional<String> side)throws LuaException{
            String term=query.orElse(""), direction=side.orElse("all").toLowerCase(Locale.ROOT);
            if(term.length()>128)throw new LuaException("Search too long");
            if(!Set.of("all","buy","sell").contains(direction))throw new LuaException("Side must be buy, sell, or all");
            List<Map<String,Object>> rows=new ArrayList<>();
            for(var view:m.views()){
                if(!direction.equals("all")&&!direction.equals(ComputerMarketApi.side(view.direction())))continue;
                var row=row(m,view);
                if(CatalogueQuery.matches(term,(String)row.get("name"),view.id(),view.sector()))rows.add(row);
            }
            return rows;
        }
        @LuaFunction public final int getApiVersion(){return ComputerMarketApi.VERSION;}
        @LuaFunction(mainThread=true) public final Map<String,Object> getLocation()throws LuaException{
            market();
            return Map.of("dimension",level.dimension().location().toString(),"x",pos.getX(),"y",pos.getY(),"z",pos.getZ());
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getMarketStatus()throws LuaException{return status(market());}
        @LuaFunction(mainThread=true) public final List<Map<String,Object>> getItems(Optional<String> query,Optional<String> side)throws LuaException{
            return items(market(),query,side);
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getSnapshot(Optional<String> query,Optional<String> side)throws LuaException{
            Market m=market();
            return Map.of("status",status(m),"items",items(m,query,side));
        }
        @LuaFunction(mainThread=true) public final List<String> getCategories()throws LuaException{
            return market().goods().stream().map(Market.Good::sector).distinct().sorted().toList();
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getItem(String id)throws LuaException{
            Market m=market();
            if(id.length()<=128)for(var view:m.views())if(view.id().equals(id))return row(m,view);
            throw new LuaException("Unknown listing");
        }
        @LuaFunction(mainThread=true) public final double getPrice(String id)throws LuaException{
            return (double)getItem(id).get("price");
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getQuote(String id,double quantity)throws LuaException{
            Market m=market();return ComputerMarketApi.quote(quote(m,id,quantity),m.ledger.window());
        }
        @LuaFunction(mainThread=true) public final boolean watchMarket(IComputerAccess computer,boolean enabled)throws LuaException{
            market();
            Attachment a=attachment(computer);
            if(enabled){watchers.add(a);if(!a.live)watchers.remove(a);}
            else watchers.remove(a);
            return enabled;
        }

        final Attachment exchangeAttachment(IComputerAccess computer)throws LuaException{
            market();return attachment(computer);
        }
    }
    public static final class Broker extends Terminal {
        Broker(ServerLevel level,BlockPos pos){super(level,pos,false);}
    }
    public static final class Exchange extends Terminal {
        Exchange(ServerLevel level,BlockPos pos){super(level,pos,true);}
        private ComputerSessionKeys.Session<ServerPlayer> keySession(IComputerAccess computer,String key)throws LuaException{
            exchangeAttachment(computer);
            var session=keys.resolve(key);
            if(session==null||!online(session.player())){
                if(session!=null)keys.revoke(session.owner());
                throw new LuaException("Invalid exchange key; run /bruzeconomy cc");
            }
            return session;
        }
        private ComputerSessionKeys.Session<ServerPlayer> session(IComputerAccess computer,String key)throws LuaException{
            var session=keySession(computer,key);
            var player=session.player();
            if(player.isSpectator()||!player.isAlive()||!BruzEconomy.trading(player))
                throw new LuaException("Trading unavailable for this player");
            return session;
        }
        private TerminalMenu.Vendor vendorMenu(ServerPlayer player)throws LuaException{
            if(!(player.containerMenu instanceof TerminalMenu.Vendor menu)||!menu.pos.equals(pos)||menu.level!=level||
                !menu.stillValid(player)||!menu.getCarried().isEmpty())
                throw new LuaException("Open this exchange before trading");
            return menu;
        }
        @LuaFunction(mainThread=true) public final boolean isKeyValid(IComputerAccess computer,String key)throws LuaException{
            try{keySession(computer,key);return true;}catch(LuaException e){return false;}
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getAccount(IComputerAccess computer,String key)throws LuaException{
            var g=session(computer,key);
            var player=g.player();
            var account=BankAdapter.account(player);
            var m=market();
            Map<String,Object> out=new LinkedHashMap<>();
            if(account!=null)out.put("balance",account.getBalance());
            out.put("bankAvailable",account!=null);
            ComputerMarketApi.money(out,"claim",m.ledger.claim(g.owner()));
            out.put("withdrawable",account==null?0:Math.max(0,Math.min(m.ledger.claim(g.owner())/Market.UNIT,
                (long)BankAdapter.STANDARD_CAP-1-account.getBalance())));

            return out;
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> getPersonalListing(IComputerAccess computer,String key,String id)throws LuaException{
            var g=session(computer,key);
            var m=market();
            Map<String,Object> out=getItem(id);
            if(out.get("side").equals("sell"))out.put("personal",ComputerMarketApi.personal(m,id,g.owner()));
            ItemStack proto=Catalogue.stack(id);
            int count=0,space=0;
            if(!proto.isEmpty())for(int i=0;i<36;i++){
                ItemStack stack=g.player().getInventory().getItem(i);
                if(stack.isEmpty())space+=proto.getMaxStackSize();
                else if(ItemStack.isSameItemSameComponents(stack,proto)){
                    count+=stack.getCount();space+=Math.max(0,proto.getMaxStackSize()-stack.getCount());
                }
            }
            out.put("inventoryCount",count);out.put("inventorySpace",space);
            return out;
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> prepareOrder(IComputerAccess computer,String key,String id,double quantity)throws LuaException{
            var g=session(computer,key);var menu=vendorMenu(g.player());Market m=market();
            Market.Quote q=quote(m,id,quantity);
            if(q.accepted()==0)throw new LuaException("No payable demand or shop quantity");
            Map<String,Object> out=ComputerMarketApi.quote(q,m.ledger.window());
            out.put("ticket",g.order().issue(m,q,now(),menu));
            out.put("expiresInTicks",ComputerOrderTicket.LIFETIME);
            return out;
        }
        @LuaFunction(mainThread=true) public final boolean cancelOrder(IComputerAccess computer,String key)throws LuaException{
            keySession(computer,key).order().clear();return true;
        }
        @LuaFunction(mainThread=true) public final Map<String,Object> confirmOrder(IComputerAccess computer,String key,String ticket)throws LuaException{
            var g=session(computer,key);var menu=vendorMenu(g.player());Market m=market();
            if(ticket.length()!=36)throw new LuaException("Unknown order ticket");
            Market.Quote q;
            try{
                q=g.order().consume(ticket,m,now(),menu);
                menu.beginComputerOrder();
                Settlement.execute(g.player(),menu,q);
            }catch(IllegalStateException e){throw new LuaException(e.getMessage()==null?"Trade declined":e.getMessage());}
            catch(Exception|LinkageError e){
                BruzEconomy.LOG.error("ComputerCraft exchange order failed",e);
                throw new LuaException("Trade failed; check market status and seek operator review if quarantined");
            }
            orderNotice(g.player(),menu,"ComputerCraft "+(q.direction()==Market.Direction.VENDOR_BUYS?"submitted ":"bought ")+q.accepted()+" "+q.id());
            Map<String,Object> out=ComputerMarketApi.quote(q,m.ledger.window());
            out.put("ok",true);return out;
        }
        @LuaFunction(mainThread=true) public final int withdraw(IComputerAccess computer,String key)throws LuaException{
            var g=session(computer,key);var menu=vendorMenu(g.player());
            int amount;
            try{
                g.order().clear();
                menu.beginComputerOrder();
                amount=Settlement.withdraw(g.player(),menu);
            }catch(IllegalStateException e){throw new LuaException(e.getMessage()==null?"Withdrawal declined":e.getMessage());}
            catch(Exception|LinkageError e){
                BruzEconomy.LOG.error("ComputerCraft exchange withdrawal failed",e);
                throw new LuaException("Withdrawal failed; check market status and seek operator review if quarantined");
            }
            orderNotice(g.player(),menu,"ComputerCraft banked "+amount+" Spurs");return amount;
        }
        private void orderNotice(ServerPlayer player,TerminalMenu.Vendor menu,String message){
            // Settlement is already complete; a UI/network failure must not look like a failed transaction.
            try{
                menu.notice=message;menu.lastRefresh=now()-20;
                player.sendSystemMessage(Component.literal(message));
                player.inventoryMenu.broadcastChanges();
            }catch(RuntimeException e){BruzEconomy.LOG.warn("ComputerCraft settlement notification failed",e);}
        }
    }
}
