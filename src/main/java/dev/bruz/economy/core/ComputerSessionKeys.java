package dev.bruz.economy.core;

import java.security.SecureRandom;
import java.util.*;
import java.util.function.Predicate;

/** Main-thread, in-memory bearer credentials. Reissuing a key revokes the old key and its order ticket. */
public final class ComputerSessionKeys<P> {
    public static final int KEY_LENGTH=43;
    private final SecureRandom random=new SecureRandom();
    private final Map<UUID,Session<P>> owners=new HashMap<>();
    private final Map<String,Session<P>> tokens=new HashMap<>();

    public static final class Session<P> {
        private final UUID owner;
        private final P player;
        private final String key;
        private final ComputerOrderTicket order=new ComputerOrderTicket();
        private Session(UUID owner,P player,String key){
            this.owner=owner;this.player=player;this.key=key;
        }
        public UUID owner(){return owner;}
        public P player(){return player;}
        public ComputerOrderTicket order(){return order;}
    }

    /** Returns the new secret exactly once to the caller issuing it. */
    public String issue(UUID owner,P player){
        Objects.requireNonNull(owner);Objects.requireNonNull(player);
        String key;
        do{
            byte[] bytes=new byte[32];
            random.nextBytes(bytes);
            key=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }while(tokens.containsKey(key));
        revoke(owner);
        Session<P> session=new Session<>(owner,player,key);
        owners.put(owner,session);tokens.put(key,session);
        return key;
    }
    public Session<P> resolve(String key){
        return key==null||key.length()!=KEY_LENGTH?null:tokens.get(key);
    }
    public boolean revoke(UUID owner){
        Session<P> old=owners.remove(owner);
        if(old==null)return false;
        tokens.remove(old.key,old);old.order.clear();
        return true;
    }
    public void retain(Predicate<P> valid){
        for(Session<P> s:List.copyOf(owners.values()))if(!valid.test(s.player))revoke(s.owner);
    }
    public void clear(){
        for(UUID owner:List.copyOf(owners.keySet()))revoke(owner);
    }
}
