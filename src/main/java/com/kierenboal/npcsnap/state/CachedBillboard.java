package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.BillboardConstants;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.*;

public final class CachedBillboard extends TimedCacheEntry.Base {
    public final SpriteCacheKey key;
    public final Rectangle bounds, contentBounds;
    public final BufferedImage image;
    public final int[] rowSpans;

    public static int[] opaqueRowSpans(BufferedImage image){
        if(image == null || image.getType() != BufferedImage.TYPE_INT_ARGB) return null;
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = SpriteColors.pixels(image);
        int[] spans = new int[2*height];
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
    private int debugRedrawFramesRemaining = 3;
    private Set<RedrawReason> debugRedrawReasons = Collections.singleton(RedrawReason.INITIAL_DRAW);
    private boolean debugFrameInvalidated;
    private Color debugFrameInvalidatedColor;

    public CachedBillboard(SpriteCacheKey key, Rectangle bounds, Rectangle contentBounds,
        SpriteCapture capture, long lastUsedMillis, ModelBounds modelBounds, float lowestY){
        super(lastUsedMillis);
        this.shadow = capture.shadow;
        this.modelBounds = modelBounds;
        this.lowestY = lowestY;
        this.key = key;
        this.bounds = new Rectangle(bounds);
        this.contentBounds = new Rectangle(contentBounds);
        this.image = capture.image;
        this.rowSpans = opaqueRowSpans(image);
        this.lastRedrawMillis = lastUsedMillis;
    }

    public long lastRedrawMillis(){ return lastRedrawMillis; }

    public boolean isRedrawExpired(long now){
        return now - lastRedrawMillis > BillboardConstants.CACHE_TTL_MILLIS;
    }

    public boolean matchesPreviewKey(SpriteCacheKey previewKey){ return key.matchesPreview(previewKey); }

    public void markDebugFrameRedrawn(Collection<RedrawReason> reasons){
        EnumSet<RedrawReason> capturedReasons = EnumSet.noneOf(RedrawReason.class);
        capturedReasons.addAll(reasons);
        debugRedrawReasons = Collections.unmodifiableSet(capturedReasons);
        debugRedrawFramesRemaining = 3;
        debugFrameInvalidated = false;
        debugFrameInvalidatedColor = null;
    }

    public int consumeDebugRedrawOutlineWidth(){
        if(debugRedrawFramesRemaining == 0){
            debugRedrawReasons = Collections.emptySet();
            return 0;
        }
        return debugRedrawFramesRemaining--;
    }

    public Set<RedrawReason> debugRedrawReasons(){ return debugRedrawReasons; }

    public void markDebugFrameInvalidated(Color color){
        debugFrameInvalidated = true;
        debugFrameInvalidatedColor = color;
    }

    public boolean consumeDebugFrameInvalidated(){
        boolean wasInvalidated = debugFrameInvalidated;
        debugFrameInvalidated = false;
        return wasInvalidated;
    }

    public Color consumeDebugFrameInvalidatedColor(){
        Color color = debugFrameInvalidatedColor;
        debugFrameInvalidatedColor = null;
        return color;
    }

    public void flush(){
        image.flush();
        if(shadow != null) shadow.flush();
    }
}

