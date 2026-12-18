package dev.bruz.economy.core;

import java.util.*;

/** Detached Lua-compatible market snapshots. No player identities or mutable market objects escape. */
public final class ComputerMarketApi {
    public static final int VERSION=2;
    private ComputerMarketApi(){}
    public static String side(Market.Direction direction){
        return direction==Market.Direction.VENDOR_BUYS?"sell":"buy";
    }
    public static int quantity(double value){
        if(!Double.isFinite(value)||value!=Math.rint(value)||value<1||value>Market.MAX_ORDER)
            throw new IllegalArgumentException("Quantity must be a whole number from 1 to "+Market.MAX_ORDER);
        return (int)value;
    }
    // Lua numbers cannot represent every Java long exactly. Monetary microspurs and
    // revision/window identifiers are also supplied as decimal strings where exactness matters.
    public static void money(Map<String,Object> result,String field,long microspurs){
        result.put(field,microspurs/(double)Market.UNIT);
        result.put(field+"Microspurs",Long.toString(microspurs));
    }
    public static Map<String,Object> status(Market market){
        Map<String,Object> out=new LinkedHashMap<>();
        out.put("window",Long.toString(market.ledger.window()));
        out.put("ticksRemaining",Math.max(0,market.remaining()));
        out.put("secondsRemaining",(Math.max(0,market.remaining())+19)/20);
        out.put("clearingSeconds",market.policyBudget().interval);
        out.put("listings",market.goods().size());
        out.put("maxOrder",Market.MAX_ORDER);
        money(out,"reserve",market.budget());
        return out;
    }
    public static Map<String,Object> row(Market market,Market.View view){
        Map<String,Object> out=new LinkedHashMap<>();
        String id=view.id();
        boolean sell=view.direction()==Market.Direction.VENDOR_BUYS;
        out.put("id",id);
        out.put("side",side(view.direction()));
        out.put("category",view.sector());
        out.put("price",view.marginal());
        out.put("estimated",sell);
        out.put("maxQuantity",view.remaining());
        out.put("volume",Long.toString(view.volume()));
        if(sell){
            money(out,"reserve",market.ledger.reserve(id));
            out.put("submitted",Long.toString(market.ledger.total(id)));
            out.put("hourlyDemand",view.hourlyDemand());
            double last=market.ledger.price(id);
            if(last>=0)out.put("lastPrice",last);
        }
        return out;
    }
    public static Map<String,Object> quote(Market.Quote quote,long window){
        Map<String,Object> out=new LinkedHashMap<>();
        boolean sell=quote.direction()==Market.Direction.VENDOR_BUYS;
        out.put("id",quote.id());
        out.put("side",side(quote.direction()));
        out.put("requested",quote.requested());
        out.put("accepted",quote.accepted());
        out.put("estimated",sell);
        money(out,"total",sell?quote.total():Math.multiplyExact(quote.total(),Market.UNIT));
        out.put("revision",Long.toString(quote.revision()));
        out.put("window",Long.toString(window));
        return out;
    }
    public static Map<String,Object> personal(Market market,String id,UUID player){
        var ledger=market.ledger;
        Map<String,Object> out=new LinkedHashMap<>();
        out.put("id",id);
        out.put("submitted",Long.toString(ledger.personal(id,player)));
        var last=ledger.last(id,player);
        if(last.window()!=0){
            out.put("lastWindow",Long.toString(last.window()));
            out.put("lastQuantity",Long.toString(last.quantity()));
            money(out,"lastPayout",last.paid());
        }
        return out;
    }
}
