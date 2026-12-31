package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.BillboardConstants;

public abstract class TimedCacheEntry {
    private long lastUsed;

    TimedCacheEntry(long now){ lastUsed = now; }

    public final void touch(long now){ lastUsed = now; }

    public final long lastUsedMillis(){ return lastUsed; }

    public final boolean expired(long now){
        return now - lastUsed > BillboardConstants.CACHE_TTL_MILLIS;
    }
}
