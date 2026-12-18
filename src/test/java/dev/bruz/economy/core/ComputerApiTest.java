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

        var pair=new ComputerPairing(7,100);
        String code=pair.code();
        Object attachment=new Object(), otherAttachment=new Object();
        check(pair.matches(code,7,101),"valid pairing");
        check(!pair.matches(code,8,101),"wrong computer");
        check(!pair.matches("guessed",7,101),"guessed code");
        check(!pair.authorized(attachment,101),"code alone authorized");
        fails(()->pair.connect(code,8,attachment,101),"wrong computer linked");
        pair.connect(code,7,attachment,101);
        check(pair.authorized(attachment,102)&&!pair.authorized(otherAttachment,102),"attachment identity");
        fails(()->pair.connect(code,7,otherAttachment,103),"code replay");
        check(!pair.authorized(attachment,6101),"lease expiry");
        var pending=new ComputerPairing(7,100);
        check(!pending.matches(pending.code(),7,1300),"code expiry");
        var cancelled=new ComputerPairing(7,100);
        cancelled.connect(cancelled.code(),7,attachment,101);
        cancelled.revoke();
        check(!cancelled.authorized(attachment,102),"revocation");

        var order=new ComputerOrderTicket();
        String t=order.issue(m,q,100);
        fails(()->order.consume("wrong",m,101),"guessed token");
        check(order.consume(t,m,101).equals(q),"valid ticket");
        fails(()->order.consume(t,m,102),"replay");
        String expired=order.issue(m,q,100);
        fails(()->order.consume(expired,m,300),"expired");
        String replaced=order.issue(m,q,100);
        String fresh=order.issue(m,q,101);
        fails(()->order.consume(replaced,m,102),"superseded");
        check(order.consume(fresh,m,103).equals(q),"new ticket lost");
        String reload=order.issue(m,q,100);
        Market copy=m.copy();
        fails(()->order.consume(reload,copy,101),"reload");
        String stale=order.issue(m,q,100);
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID();
        m.submit(owner,q);
        fails(()->order.consume(stale,m,101),"changed supply");
        check(ComputerMarketApi.personal(m,iron,owner).get("submitted").equals("2"),"personal quantity");
        check(ComputerMarketApi.personal(m,iron,other).get("submitted").equals("0"),"other player leaked");
        String boundary=order.issue(m,m.quote(broker,1),100);
        m.tickMinute(0);
        fails(()->order.consume(boundary,m,101),"clearing boundary");
        check(ComputerMarketApi.personal(m,iron,owner).containsKey("lastPayoutMicrospurs"),"payout missing");
        check(!ComputerMarketApi.personal(m,iron,other).containsKey("lastPayoutMicrospurs"),"other payout leaked");
        check(ComputerMarketApi.status(m).get("window").equals(Long.toString(m.ledger.window())),"status window");
        var precise=new HashMap<String,Object>();
        ComputerMarketApi.money(precise,"claim",Long.MAX_VALUE);
        check(precise.get("claimMicrospurs").equals(Long.toString(Long.MAX_VALUE)),"precision");
        System.out.println("ComputerApiTest passed");
    }
}
