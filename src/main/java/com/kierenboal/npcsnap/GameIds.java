package com.kierenboal.npcsnap;

import java.util.BitSet;

/** Compact membership checks for nonnegative game IDs, without boxing per lookup. */
public final class GameIds {
    private final BitSet ids = new BitSet();

    public GameIds(int... values){
        for(int id : values) ids.set(id);
    }

    public boolean contains(int id){ return id >= 0 && ids.get(id); }
}
