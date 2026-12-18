package dev.bruz.economy.core;

import java.util.UUID;

/** In-memory, single-use code bound to one computer ID; a live attachment gets a bounded lease. */
public final class ComputerPairing {
    public static final int CODE_TICKS=1200, SESSION_TICKS=6000;
    private final int computer;
    private String code=UUID.randomUUID().toString();
    private int start;
    private Object attachment;
    private boolean revoked;
    public ComputerPairing(int computer,int now){this.computer=computer;start=now;}
    public String code(){return code;}
    public int remaining(int now){
        if(revoked)return 0;
        int elapsed=now-start;
        int duration=attachment==null?CODE_TICKS:SESSION_TICKS;
        return elapsed<0||elapsed>=duration?0:duration-elapsed;
    }
    public boolean matches(String candidate,int id,int now){
        return code!=null&&remaining(now)>0&&computer==id&&code.equals(candidate);
    }
    public void connect(String candidate,int id,Object client,int now){
        if(client==null||!matches(candidate,id,now))throw new IllegalStateException("Invalid or expired pairing code");
        code=null;attachment=client;start=now;
    }
    public boolean authorized(Object client,int now){
        return client!=null&&attachment==client&&remaining(now)>0;
    }
    public void revoke(){revoked=true;code=null;attachment=null;}
}
