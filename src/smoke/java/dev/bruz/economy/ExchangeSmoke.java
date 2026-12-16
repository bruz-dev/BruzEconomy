package dev.bruz.economy;

import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.gametest.*;
import java.util.UUID;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.core.BlockPos;
import com.mojang.authlib.GameProfile;

@GameTestHolder(BruzEconomy.ID)
@PrefixGameTestTemplate(false)
public final class ExchangeSmoke {
    @GameTest(template="counter")
    public static void exchange(GameTestHelper test) {
        test.assertTrue(BruzEconomy.store!=null,"market failed startup");
        test.assertTrue(BankAdapter.verify(),"incompatible currency or starter configuration");
        var account=new BankAccount(UUID.randomUUID(),BankAccount.Type.PLAYER);
        BankAdapter.settle(account,300,true);
        test.assertTrue(account.getBalance()==300,"credit");
        BankAdapter.settle(account,300,false);
        test.assertTrue(account.getBalance()==0,"debit");
        try {
            BankAdapter.settle(account,1,false);
            test.fail("overdraft allowed");
        }catch(IllegalStateException expected){
            test.assertTrue(account.getBalance()==0,"overdraft changed account");
        }
        var block=BruzEconomy.VENDOR.get().defaultBlockState();
        test.assertTrue(block.getPistonPushReaction()==PushReaction.BLOCK,"movable vendor");
        test.assertTrue(!Catalogue.stack("bruzeconomy:market_display").isEmpty(),"broker missing");
        test.assertTrue(!BruzEconomy.VENDOR_MENU.get().equals(BruzEconomy.DISPLAY_MENU.get()),"shared menu");
        try{
            trade(test);
            var server=test.getLevel().getServer();
            var panel=Admin.snapshot(UUID.randomUUID(),"");
            test.assertTrue(panel.values().containsKey("rate.minecraft:iron_ingot")&&panel.values().keySet().containsAll(Admin.POLICY),
                "missing settings");
            var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),server.registryAccess());
            try{
                Admin.Panel.CODEC.encode(buffer,panel);
                var decoded=Admin.Panel.CODEC.decode(buffer);
                test.assertTrue(panel.token().equals(decoded.token())&&panel.values().equals(decoded.values())&&panel.notice().equals(decoded.notice())
                    &&panel.icons().keySet().equals(decoded.icons().keySet()),"settings packet");
                for(String key:panel.icons().keySet())
                    test.assertTrue(ItemStack.isSameItemSameComponents(panel.icon(key),decoded.icon(key))&&panel.icon(key).getCount()==decoded.icon(key).getCount(),"icon packet "+key);
                test.assertTrue(decoded.icon("good.bruzeconomy:market_display").is(BruzEconomy.DISPLAY_ITEM.get()),"broker admin icon");
                for(String id:java.util.List.of("tacz:glock_17","tacz:ak47")){
                    var stack=Catalogue.stack(id);
                    if(!stack.isEmpty())
                        test.assertTrue(ItemStack.isSameItemSameComponents(stack,decoded.icon("good."+id)),"variant admin icon "+id);
                }
                var order=new ExchangeNetwork.Order(1,UUID.randomUUID(),2,"minecraft:iron_ingot",2,true,true);
                ExchangeNetwork.Order.CODEC.encode(buffer,order);
                test.assertTrue(order.equals(ExchangeNetwork.Order.CODEC.decode(buffer)),"payout order packet");
                var board=new ExchangeNetwork.Board(1,order.session(),2,0,false,0,order.id(),2,2,1,true,"",java.util.List.of());
                ExchangeNetwork.Board.CODEC.encode(buffer,board);
                test.assertTrue(board.equals(ExchangeNetwork.Board.CODEC.decode(buffer)),"payout board packet");
                var edit=new Admin.Edit(panel.token(),"dailyCap","100");
                Admin.Edit.CODEC.encode(buffer,edit);
                test.assertTrue(edit.equals(Admin.Edit.CODEC.decode(buffer)),"edit packet");
            }finally{buffer.release();Admin.invalidate();}
            var manager=server.getRecipeManager();
            var original=java.util.List.copyOf(manager.getRecipes());
            try{
                RecipeRules.filter(manager,server.registryAccess(),java.util.Set.of("out:minecraft:stick"));
                test.assertTrue(manager.getRecipes().size()<original.size(),"output rule failed");
                manager.replaceRecipes(original);
                RecipeRules.filter(manager,server.registryAccess(),java.util.Set.of("id:"+original.getFirst().id()));
                test.assertTrue(manager.getRecipes().size()==original.size()-1,"ID rule failed");
            }finally{manager.replaceRecipes(original);}
        }catch(Exception failure){
            throw new IllegalStateException("Settlement smoke test",failure);
        }
        test.succeed();
    }

    private static void trade(GameTestHelper test)throws Exception{
        var server=test.getLevel().getServer();
        var level=server.overworld();
        BlockPos pos=new BlockPos(0,120,0);
        level.getChunkAt(pos);

        var p=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"BruzSmoke"),ClientInformation.createDefault());
        p.setPos(.5,120,2);
        var builder=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"Builder"),ClientInformation.createDefault()){
            @Override public boolean isCreative(){return true;}
        };
        builder.setPos(.5,120,2);
        var hit=new net.minecraft.world.phys.BlockHitResult(pos.getCenter(),net.minecraft.core.Direction.UP,pos,false);
        for(ServerPlayer actor:new ServerPlayer[]{p,builder}){
            var stack=new ItemStack(BruzEconomy.VENDOR_ITEM.get());
            var ctx=new net.minecraft.world.item.context.BlockPlaceContext(actor,net.minecraft.world.InteractionHand.MAIN_HAND,stack,hit);
            BruzEconomy.VENDOR_ITEM.get().place(ctx);
            test.assertTrue(level.getBlockState(pos).is(BruzEconomy.VENDOR.get())==actor.isCreative(),"creative placement");
        }
        var inv=p.getInventory();
        var vendor=new TerminalMenu.Vendor(1,inv,p,level,pos);
        p.containerMenu=vendor;
        test.assertTrue(vendor.stillValid(p),"vendor placement or authorization failed");
        level.getChunkAt(pos).setBlockState(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),false);
        test.assertTrue(vendor.stillValid(p),"direct vendor removal succeeded");
        level.getChunkAt(pos).setBlockState(pos.east(),BruzEconomy.VENDOR.get().defaultBlockState(),false);
        test.assertTrue(!level.getBlockState(pos.east()).is(BruzEconomy.VENDOR.get()),"direct vendor copy succeeded");
        var account=BankAdapter.account(p);
        test.assertTrue(account!=null && account.getBalance()==0,"empty authorized account");
        var m=BruzEconomy.store.market;
        inv.setItem(0,new ItemStack(Items.IRON_INGOT,3));
        var zero=m.quote("minecraft:iron_ingot",1);
        test.assertTrue(zero.accepted()==0 && zero.total()==0,"zero-payout quote");
        try{
            Settlement.execute(p,vendor,zero);
            test.fail("zero-payout sale accepted");
        }catch(IllegalStateException expected){
            test.assertTrue(inv.getItem(0).getCount()==3 && account.getBalance()==0,"zero-payout side effects");
        }
        for(int i=0;i<720;i++)m.tickMinute(10);
        m.setPrice("minecraft:iron_ingot",.64);
        var sale=m.quote("minecraft:iron_ingot",2);
        test.assertTrue(sale.accepted()==2 && sale.total()==1,"rounded sale quote");
        Settlement.execute(p,vendor,sale);
        test.assertTrue(inv.getItem(0).getCount()==1 && account.getBalance()==sale.total(),"delivery");
        try{
            Settlement.execute(p,vendor,sale);
            test.fail("replayed sale");
        }catch(IllegalStateException expected){
            test.assertTrue(inv.getItem(0).getCount()==1,"replay removed items");
        }
        BankAdapter.settle(account,300,true);
        m.reconcile(account.getBalance());
        var purchase=m.quote("bruzeconomy:market_display",1);
        for(int i=1;i<36;i++)inv.setItem(i,new ItemStack(Items.STONE,64));
        try{
            Settlement.execute(p,vendor,purchase);
            test.fail("full inventory accepted");
        }catch(IllegalStateException expected){
            test.assertTrue(account.getBalance()==300+sale.total(),"lost money on full inventory");
        }
        inv.setItem(1,ItemStack.EMPTY);
        level.setBlockAndUpdate(pos.east(),BruzEconomy.DISPLAY.get().defaultBlockState());
        var display=new TerminalMenu.Display(2,inv,p,level,pos.east());
        p.containerMenu=display;
        test.assertTrue(display.stillValid(p) && display.slots.size()==36 && display.slots.stream().noneMatch(slot->slot.isActive()||slot.mayPickup(p)||slot.mayPlace(new ItemStack(Items.STONE))),"read-only display");
        try{
            Settlement.execute(p,vendor,purchase);
            test.fail("remote order accepted");
        }catch(IllegalStateException expected){
            test.assertTrue(account.getBalance()==300+sale.total(),"display debit");
        }
        p.containerMenu=vendor;
        Settlement.execute(p,vendor,purchase);
        test.assertTrue(inv.getItem(1).is(BruzEconomy.DISPLAY_ITEM.get()) && account.getBalance()==300+sale.total()-purchase.total(),"broker purchase");
        int beforeCash=account.getBalance();
        long issued=m.issued();
        inv.setItem(0,new ItemStack(Items.IRON_INGOT,3));
        var cash=m.quote("minecraft:iron_ingot",2);
        test.assertTrue(cash.accepted()==2&&cash.total()==1,"cash quote");
        try{
            Settlement.execute(p,vendor,cash,true);
            test.fail("cash payout accepted into full inventory");
        }catch(IllegalStateException expected){
            test.assertTrue(inv.getItem(0).getCount()==3&&account.getBalance()==beforeCash&&m.issued()==issued,"failed cash side effects");
        }
        inv.setItem(0,new ItemStack(Items.IRON_INGOT,2));
        Settlement.execute(p,vendor,cash,true);
        test.assertTrue(ItemStack.isSameItemSameComponents(inv.getItem(0),dev.ithundxr.createnumismatics.content.backend.Coin.SPUR.asStack())
            &&inv.getItem(0).getCount()==1&&account.getBalance()==beforeCash&&m.issued()==issued+1,"cash payout in freed slot");
        var state=level.getBlockState(pos);
        test.assertTrue(!state.onDestroyedByPlayer(level,pos,p,false,level.getFluidState(pos)),"survival removed vendor");
        test.assertTrue(state.onDestroyedByPlayer(level,pos,builder,false,level.getFluidState(pos)),"creative removal failed");
        p.setPos(16,120,16);
        test.assertTrue(!vendor.stillValid(p) && !display.stillValid(p),"distance check");
    }
}
