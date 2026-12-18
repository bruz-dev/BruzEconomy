package dev.bruz.economy.core;

import java.util.*;

/** Checks the numeric Lua contract and quote lifetime without Minecraft or CC installed. */
public final class ComputerApiTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void fails(Runnable run,String message){
        try{run.run();throw new AssertionError(message);}
        catch(IllegalArgumentException|IllegalStateException expected){}
    }
    public static void main(String[] args)throws Exception{
        Market m=new Market(Market.DEFAULT,Market.defaults(),100_000,42);
        String iron="minecraft:iron_ingot",broker="bruzeconomy:market_display";
        check(ComputerMarketApi.quantity(4096)==4096,"max quantity");
        for(double n:new double[]{0,-1,1.5,4097,Double.NaN,Double.POSITIVE_INFINITY})
            fails(()->ComputerMarketApi.quantity(n),"malformed quantity");
        m.tickMinute(10);
        var q=m.quote(iron,2);
        var view=m.views().stream().filter(v->v.id().equals(iron)).findFirst().orElseThrow();
        var row=ComputerMarketApi.row(m,view);
        check(row.get("side").equals("sell")&&row.get("estimated").equals(true),"sell direction");
        check(row.get("reserveMicrospurs").equals(Long.toString(m.ledger.reserve(iron))),"exact reserve");
        var quote=ComputerMarketApi.quote(q,m.ledger.window());
        check(quote.get("totalMicrospurs").equals(Long.toString(q.total())),"procurement units");
        var buy=m.quote(broker,1);
        var purchase=ComputerMarketApi.quote(buy,m.ledger.window());
        check(purchase.get("side").equals("buy")&&purchase.get("estimated").equals(false),"buy direction");
        check(purchase.get("totalMicrospurs").equals(Long.toString(buy.total()*Market.UNIT)),"shop units");

        Object firstPlayer=new Object(),secondPlayer=new Object(),menu=new Object(),otherMenu=new Object();
        UUID firstOwner=UUID.randomUUID(),secondOwner=UUID.randomUUID();
        var keys=new ComputerSessionKeys<Object>();
        String key=keys.issue(firstOwner,firstPlayer);
        String otherKey=keys.issue(secondOwner,secondPlayer);
        check(key.matches("[A-Za-z0-9_-]{43}")&&!key.equals(otherKey),"random URL-safe keys");
        var original=keys.resolve(key);
        check(original.owner().equals(firstOwner)&&original.player()==firstPlayer,"key identity");
        check(keys.resolve(key)==original,"key is reusable");
        check(keys.resolve("guessed")==null&&keys.resolve("A".repeat(43))==null,"invalid key");
        check(keys.resolve(otherKey).player()==secondPlayer,"separate account");
        String oldOrder=original.order().issue(m,q,100,menu);
        String replacement=keys.issue(firstOwner,firstPlayer);
        check(!replacement.equals(key)&&keys.resolve(key)==null,"rotation terminates old key");
        check(keys.resolve(replacement).player()==firstPlayer,"replacement valid");
        fails(()->original.order().consume(oldOrder,m,101,menu),"rotation clears old ticket");
        fails(()->keys.resolve(replacement).order().consume(oldOrder,m,101,menu),"old order cannot use new key");
        check(keys.resolve(otherKey).player()==secondPlayer,"rotation leaves other players alone");
        check(keys.revoke(firstOwner)&&keys.resolve(replacement)==null,"explicit revocation");
        keys.retain(p->p!=secondPlayer);
        check(keys.resolve(otherKey)==null,"offline session removed");
        String restarted=keys.issue(firstOwner,firstPlayer);
        keys.clear();
        check(keys.resolve(restarted)==null,"server restart clears sessions");

        var order=new ComputerOrderTicket();
        String t=order.issue(m,q,100,menu);
        fails(()->order.consume("wrong",m,101,menu),"guessed token");
        check(order.consume(t,m,101,menu).equals(q),"valid ticket");
        fails(()->order.consume(t,m,102,menu),"replay");
        String expired=order.issue(m,q,100,menu);
        fails(()->order.consume(expired,m,300,menu),"expired");
        String replaced=order.issue(m,q,100,menu);
        String fresh=order.issue(m,q,101,menu);
        fails(()->order.consume(replaced,m,102,menu),"superseded");
        check(order.consume(fresh,m,103,menu).equals(q),"new ticket lost");
        String reload=order.issue(m,q,100,menu);
        Market copy=m.copy();
        fails(()->order.consume(reload,copy,101,menu),"reload");
        String wrongMenu=order.issue(m,q,100,menu);
        fails(()->order.consume(wrongMenu,m,101,otherMenu),"different vendor menu");
        String stale=order.issue(m,q,100,menu);
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID();
        m.submit(owner,q);
        fails(()->order.consume(stale,m,101,menu),"changed supply");
        check(ComputerMarketApi.personal(m,iron,owner).get("submitted").equals("2"),"personal quantity");
        check(ComputerMarketApi.personal(m,iron,other).get("submitted").equals("0"),"other player leaked");
        String boundary=order.issue(m,m.quote(broker,1),100,menu);
        m.tickMinute(0);
        fails(()->order.consume(boundary,m,101,menu),"clearing boundary");
        check(ComputerMarketApi.personal(m,iron,owner).containsKey("lastPayoutMicrospurs"),"payout missing");
        check(!ComputerMarketApi.personal(m,iron,other).containsKey("lastPayoutMicrospurs"),"other payout leaked");
        check(ComputerMarketApi.status(m).get("window").equals(Long.toString(m.ledger.window())),"status window");
        var precise=new HashMap<String,Object>();
        ComputerMarketApi.money(precise,"claim",Long.MAX_VALUE);
        check(precise.get("claimMicrospurs").equals(Long.toString(Long.MAX_VALUE)),"precision");
        System.out.println("ComputerApiTest passed");
    }
}
