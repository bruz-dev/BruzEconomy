package dev.bruz.economy.core;

import java.util.UUID;

/** One pending quote per session key, scoped to the live vendor menu. Consumption precedes settlement, including failures. */
public final class ComputerOrderTicket {
    public static final int LIFETIME=200;
    private record Pending(String id,Market market,long window,int issued,Market.Quote quote,Object scope){}
    private Pending pending;
    public String issue(Market market,Market.Quote quote,int now,Object scope){
        String id=UUID.randomUUID().toString();
        pending=new Pending(id,market,market.ledger.window(),now,quote,scope);
        return id;
    }
    public void clear(){pending=null;}
    public Market.Quote consume(String id,Market market,int now,Object scope){
        Pending prior=pending;
        if(prior==null||!prior.id.equals(id))throw new IllegalStateException("Unknown order ticket");
        pending=null;
        int elapsed=now-prior.issued;
        if(prior.scope!=scope||elapsed<0||elapsed>=LIFETIME||market!=prior.market||market.ledger.window()!=prior.window)
            throw new IllegalStateException("Quote expired; prepare a new order");
        Market.Quote current;
        try{current=market.quote(prior.quote.id(),prior.quote.requested());}
        catch(IllegalArgumentException e){throw new IllegalStateException("Listing changed; prepare a new order");}
        if(!current.equals(prior.quote)||current.accepted()==0)
            throw new IllegalStateException("Quote changed or unavailable; prepare a new order");
        return current;
    }
}
