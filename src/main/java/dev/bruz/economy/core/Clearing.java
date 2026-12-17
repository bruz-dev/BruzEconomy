package dev.bruz.economy.core;

import java.io.*;
import java.math.*;
import java.util.*;
import static java.lang.Math.addExact;

/** One durable ledger. Each resource keeps fractional authority even while dormant. */
public final class Clearing {
    private static final long SCALE=1_000_000_000_000_000L;
    private static final BigInteger DAY=BigInteger.valueOf(86400);
    private static final BigInteger DEN=DAY.multiply(BigInteger.valueOf(SCALE));
    public record Result(long window,long quantity,long paid){}
    static final class Book {
        long reserve,total,lastReserve,lastSupply;
        BigInteger fraction=BigInteger.ZERO;
        final Map<UUID,Long> orders=new TreeMap<>();
        final Map<UUID,Result> results=new TreeMap<>();
    }
    private final Map<String,Book> books=new TreeMap<>();
    private final Map<UUID,Long> claims=new TreeMap<>();
    final Map<String,double[]> trends=new TreeMap<>();
    long window=1,seconds,earned,allocated,issued,opening,converted,carry;
    int elapsed;
    public long window(){return window;}
    public long earned(){return earned;}
    public long allocated(){return allocated;}
    public long issued(){return issued;}
    public long opening(){return opening;}
    public long claim(UUID player){return claims.getOrDefault(player,0L);}
    public long outstanding(){return issued-converted;}
    private Book book(String id){return books.computeIfAbsent(id,k->new Book());}
    private static final Book EMPTY=new Book();
    public long reserve(String id){return books.getOrDefault(id,EMPTY).reserve;}
    public long total(String id){return books.getOrDefault(id,EMPTY).total;}
    public long personal(String id,UUID player){return books.getOrDefault(id,EMPTY).orders.getOrDefault(player,0L);}
    public Result last(String id,UUID player){return books.getOrDefault(id,EMPTY).results.getOrDefault(player,new Result(0,0,0));}
    public double price(String id){
        var b=books.getOrDefault(id,EMPTY);
        return b.lastSupply==0?-1:b.lastReserve/(double)Market.UNIT/b.lastSupply;
    }
    void migrate(String id,double credit){
        long amount=new BigDecimal(credit).movePointRight(6).toBigInteger().longValueExact();
        book(id).reserve=amount;
        opening=addExact(opening,amount);
    }
    public static long payout(long funds,long quantity,long supply){
        if(funds<0||quantity<0||quantity>supply||supply<=0)throw new IllegalArgumentException();
        return BigInteger.valueOf(funds).multiply(BigInteger.valueOf(quantity)).divide(BigInteger.valueOf(supply)).longValueExact();
    }
    void submit(String id,UUID player,int n){
        var b=book(id);
        b.total=addExact(b.total,n);
        b.orders.merge(player,(long)n,Math::addExact);
    }
    public void withdraw(UUID player,int spurs){
        long debit=spurs*Market.UNIT;
        if(spurs<=0||debit>claim(player))throw new IllegalStateException("Insufficient claim");
        claims.put(player,claim(player)-debit);
        converted=addExact(converted,debit);
    }
    void accrue(Budget budget,Map<String,Double> weights,int measured){
        if(measured==0)return;
        seconds=addExact(seconds,measured);
        BigInteger gross=BigInteger.valueOf(budget.daily).multiply(BigInteger.valueOf(measured));
        var qr=gross.add(BigInteger.valueOf(carry)).divideAndRemainder(DAY);
        earned=addExact(earned,qr[0].longValueExact());
        carry=qr[1].longValueExact();
        // Quantise normalized weights without exceeding their parent budget.
        // This is monetary conservation, not a price or trend constraint.
        // Every earned fraction at those shares survives.
        long left=(long)(Math.min(1,budget.sum)*SCALE);
        for(var entry:budget.groups.entrySet()){
            long group=Math.min(left,(long)(weights.get(entry.getKey())*SCALE));
            left-=group;
            long remaining=group;
            for(String id:entry.getValue()){
                long share=Math.min(remaining,(long)(weights.get(id)*group));
                remaining-=share;
                Book b=book(id);
                qr=gross.multiply(BigInteger.valueOf(share)).add(b.fraction).divideAndRemainder(DEN);
                long delta=qr[0].longValueExact();
                b.reserve=addExact(b.reserve,delta);
                allocated=addExact(allocated,delta);
                b.fraction=qr[1];
            }
        }
        if(allocated>earned)throw new IllegalStateException("Funding mismatch");
    }
    long close(){
        long before=issued;
        for(Book b:books.values()){
            if(b.total==0)continue;
            b.lastReserve=b.reserve;
            b.lastSupply=b.total;
            b.orders.forEach((player,n)->{
                long paid=payout(b.lastReserve,n,b.total);
                claims.merge(player,paid,Math::addExact);
                b.results.put(player,new Result(window,n,paid));
                b.reserve-=paid;
                issued=addExact(issued,paid);
            });
            b.orders.clear();
            b.total=0;
        }
        window=addExact(window,1);
        elapsed=0;
        return issued-before;
    }
    void write(DataOutput out)throws IOException{
        for(long x:new long[]{window,seconds,earned,allocated,issued,opening,converted,carry})out.writeLong(x);
        out.writeInt(elapsed);
        writeAmounts(out,claims);
        out.writeInt(books.size());
        for(var e:books.entrySet()){
            Book b=e.getValue();
            out.writeUTF(e.getKey());
            out.writeLong(b.reserve);out.writeUTF(b.fraction.toString());
            out.writeLong(b.lastReserve);out.writeLong(b.lastSupply);
            writeAmounts(out,b.orders);
            out.writeInt(b.results.size());
            for(var r:b.results.entrySet()){
                out.writeUTF(r.getKey().toString());
                Result v=r.getValue();
                out.writeLong(v.window);out.writeLong(v.quantity);out.writeLong(v.paid);
            }
        }
        out.writeInt(trends.size());
        for(var e:trends.entrySet()){
            out.writeUTF(e.getKey());
            for(double z:e.getValue())out.writeDouble(z);
        }
    }
    private static void writeAmounts(DataOutput out,Map<UUID,Long> amounts)throws IOException{
        out.writeInt(amounts.size());
        for(var e:amounts.entrySet()){out.writeUTF(e.getKey().toString());out.writeLong(e.getValue());}
    }
    static void require(boolean ok)throws IOException{if(!ok)throw new IOException("Invalid clearing ledger");}
    static int count(DataInput in)throws IOException{int n=in.readInt();require(n>=0);return n;}
    static long amount(DataInput in)throws IOException{long value=in.readLong();require(value>=0);return value;}
    private static long readAmounts(DataInput in,Map<UUID,Long> amounts)throws IOException{
        long sum=0;
        for(int n=count(in);n>0;n--){
            UUID key=UUID.fromString(in.readUTF());
            long value=amount(in);
            require(amounts.put(key,value)==null);
            sum=addExact(sum,value);
        }
        return sum;
    }
    void read(DataInput in,Set<String> active,int interval)throws IOException{
        window=amount(in);seconds=amount(in);earned=amount(in);allocated=amount(in);
        issued=amount(in);opening=amount(in);converted=amount(in);carry=amount(in);
        elapsed=count(in);
        require(window>0&&carry<86400&&elapsed<interval&&elapsed%15==0&&allocated<=earned);
        require(readAmounts(in,claims)==outstanding());
        long reserves=0;
        BigInteger fractions=BigInteger.ZERO;
        for(int n=count(in);n>0;n--){
            String id=in.readUTF();
            Book b=new Book();
            require(books.put(id,b)==null);
            b.reserve=amount(in);
            reserves=addExact(reserves,b.reserve);
            b.fraction=new BigInteger(in.readUTF());
            require(b.fraction.signum()>=0&&b.fraction.compareTo(DEN)<0);
            fractions=fractions.add(b.fraction);
            b.lastReserve=amount(in);b.lastSupply=amount(in);
            b.total=readAmounts(in,b.orders);
            require(b.orders.isEmpty()||active.contains(id)&&!b.orders.containsValue(0L));
            for(int i=count(in);i>0;i--){
                UUID player=UUID.fromString(in.readUTF());
                Result r=new Result(amount(in),amount(in),amount(in));
                require(r.window<window&&r.quantity>0&&b.results.put(player,r)==null);
            }
        }
        require(addExact(reserves,issued)==addExact(opening,allocated));
        require(fractions.compareTo(BigInteger.valueOf(earned-allocated).multiply(DEN)
            .add(BigInteger.valueOf(carry).multiply(BigInteger.valueOf(SCALE))))<=0);
        for(int n=count(in);n>0;n--){
            double[] z=new double[7];
            require(trends.put(in.readUTF(),z)==null);
            for(int i=0;i<7;i++){z[i]=in.readDouble();require(Market.range(z[i],-100,100));}
        }
    }
}
