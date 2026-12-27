package com.kierenboal.npcsnap;

public enum ShadowLighting {
    DIRECTIONAL_DOWN("Down"),
    WORLD_DIRECTIONAL("World directional");
    private final String label;
    ShadowLighting(String label){ this.label = label; }
    @Override public String toString(){ return label; }
}
