package dev.bruz.economy;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@Mod(value=BruzEconomy.ID,dist=Dist.CLIENT)
public final class ExchangeClient {
    static void panel(Admin.Panel data){
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen instanceof AdminScreen screen)screen.update(data);
        else if(data.notice().isEmpty())mc.setScreen(new AdminScreen(data));
    }
    public ExchangeClient(IEventBus bus){bus.addListener(this::register);}
    private void register(RegisterMenuScreensEvent event){
        event.register(BruzEconomy.VENDOR_MENU.get(),ExchangeScreen::new);
        event.register(BruzEconomy.DISPLAY_MENU.get(),ExchangeScreen::new);
    }
}
