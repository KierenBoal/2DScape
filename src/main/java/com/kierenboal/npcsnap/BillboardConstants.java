package com.kierenboal.npcsnap;

public final class BillboardConstants {
    public static final int LOCAL_TILE_SIZE = 128;
    public static final long CACHE_TTL_MILLIS = 60_000L;
    public static final int RENDER_PRIORITY_NONE = -1;
    public static final int RENDER_PRIORITY_GROUND_ITEM = 0;
    public static final int RENDER_PRIORITY_ACTOR = 1;
    public static final int RENDER_PRIORITY_EFFECT = 2;
    public static final double MIN_FORWARD_VISIBLE_DEPTH = 8d;

    private BillboardConstants(){}
}
