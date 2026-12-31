package com.kierenboal.npcsnap.occlusion;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.rendering.*;
import java.awt.Rectangle;
import java.util.*;

public final class OcclusionRegions {
    private static final int DIRECT_INTERSECTION_LIMIT = 8;
    private final List<Rectangle> regions = new ArrayList<>();
    private long[] pixels = new long[0];
    private int usedWords;
    private Rectangle viewport, bounds;

    List<Rectangle> rectangles(){ return regions; }

    Rectangle bounds(){ return bounds; }

    void clear(){
        regions.clear();
        Arrays.fill(pixels, 0, usedWords, 0L);
        usedWords = 0;
        bounds = null;
    }

    public boolean addDraw(PreparedDraw draw, Rectangle viewport, int margin){
        boolean visible = add(expanded(draw.bounds, margin + draw.highlightWidth), viewport);
        for(RenderResult layer = draw.shadow; layer != null; layer = layer.shadow){
            if(layer.bounds != null) visible |= add(expanded(layer.bounds, margin), viewport);
        }
        return visible;
    }

    boolean add(Rectangle rectangle, Rectangle viewport){
        var clipped = viewport.intersection(rectangle);
        if(clipped.isEmpty()) return false;
        this.viewport = viewport;
        regions.add(clipped);
        if(bounds == null) bounds = new Rectangle(clipped);
        else bounds.add(clipped);
        int words = (int)(((long)viewport.width*viewport.height+63) >>> 6);
        if(words > pixels.length) pixels = Arrays.copyOf(pixels, words);
        int last = index(clipped.x + clipped.width-1, clipped.y + clipped.height-1);
        usedWords = max(usedWords, (last >>> 6)+1);
        return scanRows(clipped.x, clipped.y, clipped.width, clipped.height, true);
    }

    private int index(int x, int y){ return (y - viewport.y)*viewport.width + x - viewport.x; }

    // Mark a clipped rectangle or test whether any of its pixels have been marked.
    private boolean scanRows(int x, int y, int width, int height, boolean mark){
        int start = index(x, y);
        for(int row=0; row<height; row++, start += viewport.width){
            int last = start + width-1, from = start >>> 6, to = last >>> 6;
            long firstMask = -1L << start, lastMask = -1L >>> (63 - (last & 63));
            if(from == to) firstMask &= lastMask;
            if(mark){
                pixels[from] |= firstMask;
                if(from != to){
                    Arrays.fill(pixels, from+1, to, -1L);
                    pixels[to] |= lastMask;
                }
            } else {
                if((pixels[from] & firstMask) != 0) return true;
                if(from != to && (pixels[to] & lastMask) != 0) return true;
                for(int word=from+1; word<to; word++) if(pixels[word] != 0) return true;
            }
        }
        return mark;
    }

    boolean contains(int x, int y){
        if(bounds == null || !bounds.contains(x, y)) return false;
        int index = index(x, y);
        return (pixels[index >>> 6] & (1L << index)) != 0;
    }

    // Callers provide a row segment already clipped to the viewport (at most one mask cell).
    int rowBits(int x, int y, int width){
        int start = index(x, y), word = start >>> 6, shift = start & 63;
        long bits = pixels[word] >>> shift;
        if(shift + width > 64) bits |= pixels[word+1] << 64 - shift;
        return (int)bits & ((1 << width)-1);
    }

    boolean intersects(Rectangle rectangle){
        return rectangle != null && intersects(rectangle.x, rectangle.y, rectangle.width, rectangle.height);
    }

    boolean intersects(int left, int top, int width, int height){
        if(bounds == null || !bounds.intersects(left, top, width, height)) return false;
        if(regions.size() == 1) return true;
        if(regions.size() <= DIRECT_INTERSECTION_LIMIT){
            for(int i=0; i < regions.size(); i++)
                if(regions.get(i).intersects(left, top, width, height)) return true;
            return false;
        }
        int x = max(bounds.x, left), y = max(bounds.y, top);
        int endX = (int)min(bounds.x + bounds.width, (long)left + width);
        int endY = (int)min(bounds.y + bounds.height, (long)top + height);
        return scanRows(x, y, endX - x, endY - y, false);
    }

    public static Rectangle expanded(Rectangle bounds, int margin){
        return bounds == null || bounds.isEmpty() ? bounds : SpriteGeometry.expandedBounds(bounds, margin);
    }
}
