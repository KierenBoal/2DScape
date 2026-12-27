package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.BillboardConstants;

public interface TimedCacheEntry {
    long lastUsedMillis();

    abstract class Base implements TimedCacheEntry {
        private long lastUsed;

        Base(long now){ lastUsed = now; }

        public final void touch(long now){ lastUsed = now; }

        @Override public final long lastUsedMillis(){ return lastUsed; }

        public final boolean expired(long now){
            return now - lastUsed > BillboardConstants.CACHE_TTL_MILLIS;
        }
    }
}
