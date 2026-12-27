package com.kierenboal.npcsnap.state;

import java.util.*;
import net.runelite.api.Renderable;

public final class SpriteCache {
    private final Map<Renderable, CachedBillboard> entries = new IdentityHashMap<>();

    public CachedBillboard get(Renderable entity){ return entries.get(entity); }

    public boolean contains(Renderable entity){ return entries.containsKey(entity); }

    public void put(Renderable entity, CachedBillboard cached){
        var previous = entries.put(entity, cached);
        if(previous != null && previous != cached) previous.flush();
    }

    public void remove(Renderable entity){
        var cached = entries.remove(entity);
        if(cached != null) cached.flush();
    }

    public void clear(){
        for(var cached : entries.values()) cached.flush();
        entries.clear();
    }

    public void expire(long now){
        entries.values().removeIf(cached -> {
            if(!cached.expired(now)) return false;
            cached.flush();
            return true;
        });
    }
}
