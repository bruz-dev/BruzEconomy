package dev.bruz.economy;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import java.lang.reflect.Proxy;
import java.util.*;

/** Loaded only from the ordinary exchange GameTest when CC:T is installed. */
final class ComputerCraftSmoke {
    static void check(GameTestHelper test,ServerLevel level,BlockPos vendor,BlockPos broker)throws Exception{
        var exchange=level.getCapability(PeripheralCapability.get(),vendor,Direction.NORTH);
        var display=level.getCapability(PeripheralCapability.get(),broker,Direction.UP);
        test.assertTrue(exchange instanceof ComputerCraftCompat.Exchange,"missing exchange capability");
        test.assertTrue(display instanceof ComputerCraftCompat.Broker,"missing broker capability");
        var e=(ComputerCraftCompat.Exchange)exchange;
        var b=(ComputerCraftCompat.Broker)display;
        test.assertTrue(e.getType().equals("bruz_exchange")&&b.getType().equals("bruz_broker"),"peripheral types");
        test.assertTrue(e.equals(level.getCapability(PeripheralCapability.get(),vendor,Direction.SOUTH))&&!e.equals(b),"peripheral identity");
        test.assertTrue(b.getItems(Optional.of("iron"),Optional.of("sell")).stream()
            .anyMatch(row->row.get("id").equals("minecraft:iron_ingot")),"market search");
        test.assertTrue(e.getQuote("minecraft:iron_ingot",1).equals(b.getQuote("minecraft:iron_ingot",1)),"market quote parity");
        test.assertTrue(b.getMarketStatus().get("readOnly").equals(true)&&
            e.getMarketStatus().get("readOnly").equals(false),"read-only status");
        test.assertTrue(!b.getItem("minecraft:iron_ingot").containsKey("personal"),"public response leaked personal data");
        for(var method:b.getClass().getMethods())if(method.isAnnotationPresent(LuaFunction.class))
            test.assertTrue(!Set.of("connect","prepareOrder","confirmOrder","withdraw","getAccount","getPersonalListing").contains(method.getName()),
                "broker exposes privileged method "+method.getName());

        // Mock the attachment boundary, not the bank or settlement. No grant may be made by Lua.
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
            test.assertTrue(!e.isConnected(computer),"unpaired attachment authorized");
            try{e.connect(computer,UUID.randomUUID().toString());test.fail("guessed code accepted");}
            catch(LuaException expected){}
            try{e.getAccount(computer);test.fail("unpaired account access");}
            catch(LuaException expected){}
            try{e.prepareOrder(computer,"minecraft:iron_ingot",1);test.fail("unpaired order");}
            catch(LuaException expected){}
            try{e.confirmOrder(computer,UUID.randomUUID().toString());test.fail("unpaired confirmation");}
            catch(LuaException expected){}
            try{e.withdraw(computer);test.fail("unpaired withdrawal");}
            catch(LuaException expected){}
            try{b.getQuote("minecraft:iron_ingot",1.5);test.fail("fractional quantity");}
            catch(LuaException expected){}
            test.assertTrue(e.watchMarket(computer,true),"event subscription");
        }finally{e.detach(computer);}
        test.assertTrue(!e.isConnected(computer),"detached attachment authorized");
        try{e.watchMarket(computer,true);test.fail("detached event subscription");}
        catch(LuaException expected){}
    }
}
