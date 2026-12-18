package dev.bruz.economy;

import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;
import java.util.*;

/** Resolve only trusted server catalogue keys. Keep prototypes private and hand out copies. */
final class Catalogue {
    private final Map<String,ItemStack> items=new HashMap<>();
    static Catalogue active=new Catalogue();

    static List<String> tag(String key) {
        var tag=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,ResourceLocation.parse(key));
        var registry=net.minecraft.core.registries.BuiltInRegistries.ITEM;
        List<String> ids=new ArrayList<>();
        for(var holder:registry.getTagOrEmpty(tag)){
            var stack=new ItemStack(holder.value());
            if(stack.getMaxStackSize()>1 && !stack.isEmpty())ids.add(registry.getKey(holder.value()).toString());
        }
        if(ids.isEmpty())BruzEconomy.LOG.warn("Empty procurement tag {}",key);
        return ids;
    }
    boolean resolve(String id) {
        try {
            ItemStack stack=id.startsWith("tacz:") ? variant(ResourceLocation.parse(id)) :
                    new ItemStack(BruzEconomy.item(id));
            if(!stack.isEmpty() && stack.getCount()==1) {
                items.put(id,stack);
                return true;
            }
        }catch(ReflectiveOperationException | LinkageError | RuntimeException ex){
            BruzEconomy.LOG.warn("Could not resolve {}",id,ex);
        }
        BruzEconomy.LOG.warn("Catalogue item unavailable: {}",id);
        return false;
    }

    // Optional TaCZ 1.21.1 integration. Its API constructs the actual component-bearing stack.
    private static ItemStack variant(ResourceLocation id) throws ReflectiveOperationException {
        if(!ModList.get().isLoaded("tacz"))return ItemStack.EMPTY;
        var api=Class.forName("com.tacz.guns.api.TimelessAPI");
        var index=(Optional<?>)api.getMethod("getCommonGunIndex",ResourceLocation.class).invoke(null,id);
        if(index.isEmpty())return ItemStack.EMPTY;
        Object gunIndex=index.get();
        Object data=gunIndex.getClass().getMethod("getGunData").invoke(gunIndex);
        List<?> modes=(List<?>)data.getClass().getMethod("getFireModeSet").invoke(data);
        if(modes.isEmpty())return ItemStack.EMPTY;
        var type=Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
        Object builder=type.getMethod("create").invoke(null);
        type.getMethod("setId",ResourceLocation.class).invoke(builder,id);
        var mode=Class.forName("com.tacz.guns.api.item.gun.FireMode");
        type.getMethod("setFireMode",mode).invoke(builder,modes.getFirst());
        // Match the default pack's own built-in virtual attachments, but deliver empty guns.
        var attachments=Class.forName("com.tacz.guns.util.DefaultGunAttachments");
        type.getMethod("putAllVirtualAttachment",EnumMap.class)
            .invoke(builder,attachments.getMethod("defaults",ResourceLocation.class).invoke(null,id));
        return (ItemStack)type.getMethod("build",HolderLookup.Provider.class)
                .invoke(builder,BruzEconomy.server.registryAccess());
    }

    ItemStack prototype(String key){return items.getOrDefault(key,ItemStack.EMPTY).copy();}
    static ItemStack stack(String key) {
        return active.prototype(key);
    }
}
