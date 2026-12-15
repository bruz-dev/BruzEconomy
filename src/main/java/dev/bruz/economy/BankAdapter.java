package dev.bruz.economy;

import dev.ithundxr.createnumismatics.Numismatics;
import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import dev.ithundxr.createnumismatics.content.backend.Coin;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import java.util.Arrays;

/** Numismatics 1.1.0 personal accounts. Only create after checking all starter values. */
final class BankAdapter {
    static final int STANDARD_CAP=Integer.MAX_VALUE>>1;
    static boolean verify(){
        try{
            String version=ModList.get().getModContainerById("numismatics").orElseThrow().getModInfo().getVersion().toString();
            return version.equals("1.1.0+neoforge-mc1.21.1")&&Arrays.equals(Arrays.stream(Coin.values()).mapToInt(c->c.value).toArray(),new int[]{1,8,16,64,512,4096})&&starterZero();
        }catch(RuntimeException|LinkageError e){BruzEconomy.LOG.error("Numismatics API/version mismatch",e);return false;}
    }
    static boolean starterZero(){
        try{
            Object config=Class.forName("dev.ithundxr.createnumismatics.config.NumismaticsConfig").getMethod("server").invoke(null);
            for(String field:new String[]{"starterSpurs","starterBevels","starterSprockets","starterCogs","starterCrowns","starterSuns"}){
                Object value=config.getClass().getField(field).get(config);
                if(((Number)value.getClass().getMethod("get").invoke(value)).longValue()!=0)return false;
            }return true;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){return false;}
    }
    static BankAccount account(ServerPlayer p){
        BankAccount a=Numismatics.BANK.getAccount(p.getUUID());
        if(a==null&&starterZero())a=Numismatics.BANK.getAccount(p);
        if(a==null||a.type!=BankAccount.Type.PLAYER||!a.id.equals(p.getUUID())||!a.isAuthorized(p)||a.isClientSide())return null;
        return a;
    }
    static long observed(){long total=0;for(BankAccount a:Numismatics.BANK.accounts.values())total=Math.addExact(total,a.getBalance());return total;}
    static void check(BankAccount a,long amount,boolean credit){
        if(a==null)throw new IllegalStateException("Open your personal Numismatics bank account at a bank terminal first");
        if(amount<1||amount>Integer.MAX_VALUE||a.getBalance()<0||a.getBalance()>=STANDARD_CAP)throw new IllegalStateException("Unsupported bank balance or amount");
        if(credit&&amount>=STANDARD_CAP-a.getBalance())throw new IllegalStateException("Bank standard balance limit");
        if(!credit&&a.getBalance()<amount)throw new IllegalStateException("Insufficient bank funds");
    }
    static void settle(BankAccount a,int amount,boolean credit){
        check(a,amount,credit);int old=a.getBalance();
        if(credit)a.deposit(amount);else if(!a.deduct(amount,false))throw new IllegalStateException("Bank debit refused");
        if(a.getBalance()!=(credit?old+amount:old-amount))throw new IllegalStateException("Bank balance mismatch; manual reconciliation required");
    }
}
