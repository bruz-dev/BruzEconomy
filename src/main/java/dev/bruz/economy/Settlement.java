package dev.bruz.economy;

import dev.bruz.economy.core.Market;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import java.util.*;

/** Main-thread transaction coordinator. Prepared journal is durable before either side effect. */
final class Settlement {
    record Change(int slot,ItemStack before,ItemStack after){}
    private static List<Change> plan(Inventory inv,ItemStack prototype,int quantity,boolean remove){
        List<Change> changes=new ArrayList<>();int left=quantity;
        // Ordinary storage slots only, no equipment, offhand, containers or world drops.
        for(int pass=0;pass<(remove?1:2)&&left>0;pass++)for(int i=0;i<36&&left>0;i++){
            ItemStack old=inv.getItem(i);
            boolean equal=!old.isEmpty()&&ItemStack.isSameItemSameComponents(old,prototype);
            if(remove){if(!equal)continue;int count=Math.min(left,old.getCount());changes.add(new Change(i,old.copy(),old.getCount()==count?ItemStack.EMPTY:old.copyWithCount(old.getCount()-count)));left-=count;}
            else {if(pass==0&&!equal||pass==1&&!old.isEmpty())continue;int current=old.isEmpty()?0:old.getCount();int count=Math.min(left,prototype.getMaxStackSize()-current);if(count<=0)continue;changes.add(new Change(i,old.copy(),prototype.copyWithCount(current+count)));left-=count;}
        }
        if(left!=0)throw new IllegalStateException(remove?"Not enough exact, unmodified items":"Not enough inventory space");
        return List.copyOf(changes);
    }
    private static boolean same(ItemStack a,ItemStack b){return a.isEmpty()&&b.isEmpty()||a.getCount()==b.getCount()&&ItemStack.isSameItemSameComponents(a,b);}
    private static void apply(Inventory inv,List<Change> changes){
        for(Change c:changes)if(!same(inv.getItem(c.slot),c.before))throw new IllegalStateException("Inventory changed");
        for(Change c:changes)inv.setItem(c.slot,c.after.copy());inv.setChanged();
    }
    static void execute(ServerPlayer player,TerminalMenu.Vendor menu,Market.Quote quote)throws Exception{
        if(player.containerMenu!=menu||!menu.stillValid(player)||!BruzEconomy.trading(player)||!menu.getCarried().isEmpty())throw new IllegalStateException("No authorized live vendor session");
        if(!player.getServer().isSameThread())throw new IllegalStateException("Not server thread");
        var store=BruzEconomy.store;var market=store.market;
        if(!market.quote(quote.id(),quote.requested()).equals(quote)||quote.accepted()<1||quote.total()<1)throw new IllegalStateException("Quote changed; reconfirm");
        boolean credit=quote.direction()==Market.Direction.VENDOR_BUYS;
        if(!credit&&quote.total()>market.money())throw new IllegalStateException("Estimated money stock too low; operator audit required");
        ItemStack prototype=Catalogue.stack(quote.id());
        if(prototype.isEmpty())throw new IllegalStateException("Item unavailable");
        if(credit&&prototype.getMaxStackSize()<2)throw new IllegalStateException("Unstackable procurement disabled");
        var account=BankAdapter.account(player);BankAdapter.check(account,quote.total(),credit);
        var changes=plan(player.getInventory(),prototype,quote.accepted(),credit);
        String slots=changes.stream().map(c->c.slot+":"+c.before.getCount()+"->"+c.after.getCount()).reduce((a,b)->a+","+b).orElse("");
        UUID transaction=store.prepare(player.getUUID(),quote,account.getBalance(),slots);
        try{
            if(credit){
                apply(player.getInventory(),changes);
                store.stage(transaction,true);
                BankAdapter.settle(account,Math.toIntExact(quote.total()),true);
                store.stage(transaction,false);
            }
            else{
                BankAdapter.settle(account,Math.toIntExact(quote.total()),false);
                store.stage(transaction,false);
                apply(player.getInventory(),changes);
                store.stage(transaction,true);
            }
            market.commit(quote,true);store.complete(transaction);
            if(credit)BruzEconomy.recordSupply(player.getUUID(),quote.total());
        }catch(Exception|LinkageError e){store.quarantine();BruzEconomy.LOG.error("Uncertain settlement {}; trading quarantined. Do not retry or automatically refund.",transaction,e);throw new IllegalStateException("Settlement uncertain; operator reconciliation required",e);}
    }
}
