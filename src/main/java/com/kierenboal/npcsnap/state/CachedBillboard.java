package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.BillboardConstants;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.*;

public final class CachedBillboard extends TimedCacheEntry {
    public final SpriteCacheKey key;
    public final Rectangle bounds, contentBounds;
    public final BufferedImage image;
    public final int[] rowSpans;

    public static int[] opaqueRowSpans(BufferedImage image){
        if(image == null || image.getType() != BufferedImage.TYPE_INT_ARGB) return null;
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = SpriteColors.pixels(image), spans = new int[2*height];
        for(int y=0; y<height; y++){
            int left = 0, right = width, row = y*width;
            while(left < right && pixels[row + left] >>> 24 == 0) left++;
            while(right > left && pixels[row + right-1] >>> 24 == 0) right--;
            spans[2*y] = left;
            spans[2*y+1] = right;
        }
        return spans;
    }
    public final ModelBounds modelBounds;
    public final float lowestY;
    public final SpriteShadowMask shadow;
    private final long lastRedrawMillis;
    private int outlineFrames = 3;
    private Set<RedrawReason> reasons = Set.of(RedrawReason.INITIAL_DRAW);
    private Color invalidated;

    public CachedBillboard(SpriteCacheKey key, Rectangle bounds, Rectangle contentBounds,
        SpriteCapture capture, long lastUsedMillis, ModelBounds modelBounds, float lowestY){
        super(lastUsedMillis);
        shadow = capture.shadow;
        this.modelBounds = modelBounds;
        this.lowestY = lowestY;
        this.key = key;
        this.bounds = new Rectangle(bounds);
        this.contentBounds = new Rectangle(contentBounds);
        image = capture.image;
        rowSpans = opaqueRowSpans(image);
        lastRedrawMillis = lastUsedMillis;
    }

    public long lastRedrawMillis(){ return lastRedrawMillis; }

    public boolean isRedrawExpired(long now){
        return now - lastRedrawMillis > BillboardConstants.CACHE_TTL_MILLIS;
    }

    public void markDebugFrameRedrawn(EnumSet<RedrawReason> changes){
        reasons = Collections.unmodifiableSet(changes.clone());
        outlineFrames = 3;
        invalidated = null;
    }

    public int consumeDebugRedrawOutlineWidth(){
        if(outlineFrames == 0){
            reasons = Set.of();
            return 0;
        }
        return outlineFrames--;
    }

    public Set<RedrawReason> debugRedrawReasons(){ return reasons; }

    public void markDebugFrameInvalidated(Color color){
        invalidated = color == null ? Color.MAGENTA : color;
    }

    public Color consumeDebugFrameInvalidatedColor(){
        Color color = invalidated;
        invalidated = null;
        return color;
    }

    public void flush(){
        image.flush();
        if(shadow != null) shadow.flush();
    }
}

