package dev.bruz.economy;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.ClickEvent;
import java.lang.reflect.Proxy;
import java.util.*;

/** Loaded only from the ordinary exchange GameTest when CC:T is installed. */
final class ComputerCraftSmoke {
    static void check(GameTestHelper test,ServerLevel level,BlockPos vendor,BlockPos broker,ServerPlayer player)throws Exception{
        var root=level.getServer().getCommands().getDispatcher().getRoot();
        var command=root.getChild("bruzeconomy");
        var source=player.createCommandSourceStack().withPermission(0);
        test.assertTrue(command!=null&&command.canUse(source)&&command.getChild("cc").canUse(source),"regular player CC command denied");
        for(var child:command.getChildren())if(!child.getName().equals("cc"))
            test.assertTrue(!child.canUse(source)&&child.canUse(source.withPermission(2)),"admin permissions changed: "+child.getName());
        test.assertTrue(root.getChild("bruzeconomy_cc")==null,"obsolete command registered");
        String sample="A".repeat(43);
        var click=ComputerCraftCompat.keyMessage(sample).getSiblings().getFirst().getStyle().getClickEvent();
        test.assertTrue(click!=null&&click.getAction()==ClickEvent.Action.COPY_TO_CLIPBOARD&&click.getValue().equals(sample),"key is not copyable");

        var exchange=level.getCapability(PeripheralCapability.get(),vendor,Direction.NORTH);
        var display=level.getCapability(PeripheralCapability.get(),broker,Direction.UP);
        test.assertTrue(exchange instanceof ComputerCraftCompat.Exchange,"missing exchange capability");
        test.assertTrue(display instanceof ComputerCraftCompat.Broker,"missing broker capability");
        var e=(ComputerCraftCompat.Exchange)exchange;
        var b=(ComputerCraftCompat.Broker)display;
        test.assertTrue(e.getApiVersion()==2&&b.getApiVersion()==2,"wrong API version");
        test.assertTrue(e.getType().equals("bruz_exchange")&&b.getType().equals("bruz_broker"),"peripheral types");
        test.assertTrue(e.equals(level.getCapability(PeripheralCapability.get(),vendor,Direction.SOUTH))&&!e.equals(b),"peripheral identity");
        test.assertTrue(b.getItems(Optional.of("iron"),Optional.of("sell")).stream()
            .anyMatch(row->row.get("id").equals("minecraft:iron_ingot")),"market search");
        test.assertTrue(e.getQuote("minecraft:iron_ingot",1).equals(b.getQuote("minecraft:iron_ingot",1)),"market quote parity");
        test.assertTrue(b.getMarketStatus().get("readOnly").equals(true)&&
            e.getMarketStatus().get("readOnly").equals(false),"read-only status");
        test.assertTrue(!b.getItem("minecraft:iron_ingot").containsKey("personal"),"public response leaked personal data");
        for(var method:b.getClass().getMethods())if(method.isAnnotationPresent(LuaFunction.class))
            test.assertTrue(!Set.of("isKeyValid","prepareOrder","confirmOrder","cancelOrder","withdraw","getAccount","getPersonalListing").contains(method.getName()),
                "broker exposes privileged method "+method.getName());

        for(var method:e.getClass().getMethods())if(method.isAnnotationPresent(LuaFunction.class))
            test.assertTrue(!Set.of("connect","disconnect","isConnected").contains(method.getName()),"obsolete pairing method");
        // Mock the attachment boundary, not the bank or settlement. Lua cannot issue credentials.
        var computer=(IComputerAccess)Proxy.newProxyInstance(IComputerAccess.class.getClassLoader(),new Class<?>[]{IComputerAccess.class},
            (proxy,method,args)->switch(method.getName()){
                case "getID"->1;
                case "getAttachmentName"->"left";
                case "hashCode"->System.identityHashCode(proxy);
                case "equals"->proxy==args[0];
                case "toString"->"CC smoke attachment";
                case "queueEvent"->null;
                default->throw new UnsupportedOperationException(method.getName());
            });
        e.attach(computer);
        try{
            test.assertTrue(!e.isKeyValid(computer,sample),"guessed key authorized");
            try{e.getAccount(computer,sample);test.fail("unkeyed account access");}
            catch(LuaException expected){}
            try{e.getPersonalListing(computer,sample,"minecraft:iron_ingot");test.fail("unkeyed private listing");}
            catch(LuaException expected){}
            try{e.prepareOrder(computer,sample,"minecraft:iron_ingot",1);test.fail("unkeyed order");}
            catch(LuaException expected){}
            try{e.confirmOrder(computer,sample,UUID.randomUUID().toString());test.fail("unkeyed confirmation");}
            catch(LuaException expected){}
            try{e.cancelOrder(computer,sample);test.fail("unkeyed cancellation");}
            catch(LuaException expected){}
            try{e.withdraw(computer,sample);test.fail("unkeyed withdrawal");}
            catch(LuaException expected){}
            try{b.getQuote("minecraft:iron_ingot",1.5);test.fail("fractional quantity");}
            catch(LuaException expected){}
            test.assertTrue(e.watchMarket(computer,true),"event subscription");
        }finally{e.detach(computer);}
        test.assertTrue(!e.isKeyValid(computer,sample),"detached attachment authorized");
        try{e.watchMarket(computer,true);test.fail("detached event subscription");}
        catch(LuaException expected){}
    }
}
