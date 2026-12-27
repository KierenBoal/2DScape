package com.kierenboal.npcsnap.state;

public final class TextureCacheEntry extends TimedCacheEntry.Base {
    public final int[] pixels;
    public final int width, height;
    private Boolean cutouts;

    public TextureCacheEntry(int[] pixels, int width, int height, long now){
        super(now);
        this.pixels = pixels;
        this.width = width;
        this.height = height;
    }

    public boolean hasCutouts(){
        if(cutouts == null){
            cutouts = false;
            for(int pixel : pixels){
                if(pixel == 0){
                    cutouts = true;
                    break;
                }
            }
        }
        return cutouts;
    }
}

