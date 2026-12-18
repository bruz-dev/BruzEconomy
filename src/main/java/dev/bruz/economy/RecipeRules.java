package dev.bruz.economy;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** World-specific recipe exclusions. Rebuild from data packs to restore a removed recipe. */
final class RecipeRules {
    static final Set<String> DEFAULTS=dev.bruz.economy.core.DefaultCatalogue.recipeRules();
    private static final String VENDOR="out:bruzeconomy:vendor";
    private static volatile Set<String> rules=Set.of();
    private static Path file;
    private static boolean busy;
    static Set<String> entries(){return rules;}
    static void clear(){file=null;rules=Set.of();busy=false;}
    static void start(ServerAboutToStartEvent event){
        MinecraftServer server=event.getServer();
        file=server.getWorldPath(LevelResource.ROOT).resolve(BruzEconomy.ID).resolve("recipes.txt");
        try{
            Files.createDirectories(file.getParent());
            if(!Files.exists(file))write(DEFAULTS);
            TreeSet<String> loaded=new TreeSet<>(Files.readAllLines(file));
            loaded.removeIf(String::isBlank);
            for(String key:loaded)validate(key);
            loaded.add(VENDOR);
            rules=Set.copyOf(loaded);
        }catch(IOException error){throw new UncheckedIOException(error);}
        filter(server.getRecipeManager(),server.registryAccess(),rules);
    }
    static void onReload(AddReloadListenerEvent event){
        // Initial pack loading precedes world selection. start() handles that case.
        if(file!=null)event.addListener((ResourceManagerReloadListener) resources->
            filter(event.getServerResources().getRecipeManager(),event.getRegistryAccess(),rules));
    }
    static void filter(RecipeManager manager,RegistryAccess access,Set<String> blocked){
        List<RecipeHolder<?>> keep=new ArrayList<>();
        for(var holder:manager.getRecipes()){
            if(blocked.contains("id:"+holder.id()))continue;
            try{
                var stack=holder.value().getResultItem(access);
                if(!stack.isEmpty()&&blocked.contains("out:"+BuiltInRegistries.ITEM.getKey(stack.getItem())))continue;
            }catch(RuntimeException e){
                BruzEconomy.LOG.debug("Dynamic result for {}",holder.id(),e);
            }
            keep.add(holder);
        }
        manager.replaceRecipes(keep);
    }
    private static void validate(String key){
        if(key.length()>180||!(key.startsWith("id:")||key.startsWith("out:")))throw new IllegalArgumentException("Invalid rule");
        String id=key.substring(key.indexOf(':')+1);
        if(!ResourceLocation.parse(id).toString().equals(id))throw new IllegalArgumentException("Use namespace:path");
    }
    private static void write(Set<String> next)throws IOException{
        Path tmp=Files.createTempFile(file.getParent(),"recipes",".tmp");
        try{
            Files.write(tmp,new TreeSet<>(next));
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    static void change(MinecraftServer server,String key,boolean block,java.util.function.Consumer<Boolean> result)throws IOException{
        validate(key);
        if(busy||key.equals(VENDOR))throw new IllegalArgumentException("Rule locked");
        var next=new TreeSet<>(rules);
        if(block)next.add(key);else next.remove(key);
        apply(server,next,result);
    }
    static void addDefaults(MinecraftServer server,java.util.function.Consumer<Boolean> result)throws IOException{
        if(busy||file==null)throw new IllegalArgumentException("Recipe rules unavailable or busy");
        var next=new TreeSet<>(rules);
        next.addAll(DEFAULTS);
        if(!next.equals(rules))Files.copy(file,file.resolveSibling("recipes.backup.txt"),StandardCopyOption.REPLACE_EXISTING);
        apply(server,next,result);
    }
    private static void apply(MinecraftServer server,Set<String> next,java.util.function.Consumer<Boolean> result)throws IOException{
        if(busy||file==null)throw new IllegalArgumentException("Recipe rules unavailable or busy");
        Set<String> before=rules;
        if(next.equals(before)){result.accept(true);return;}
        if(next.size()>1024)throw new IllegalArgumentException("Too many recipe rules");
        write(next);
        rules=Set.copyOf(next);
        busy=true;
        try{
            server.reloadResources(server.getPackRepository().getSelectedIds()).whenCompleteAsync((ignored,error)->{
                if(server!=BruzEconomy.server)return;
                busy=false;
                if(error!=null){
                    rules=before;
                    try{write(before);}catch(IOException e){BruzEconomy.LOG.error("Cannot restore recipe file",e);}
                    BruzEconomy.LOG.error("Recipe reload failed",error);
                }
                result.accept(error==null);
            },server);
        }catch(RuntimeException e){busy=false;rules=before;write(before);throw e;}
    }
}
