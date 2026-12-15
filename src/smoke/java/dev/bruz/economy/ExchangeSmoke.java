package dev.bruz.economy;

import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.gametest.*;
import java.util.UUID;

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
        test.succeed();
    }
}
