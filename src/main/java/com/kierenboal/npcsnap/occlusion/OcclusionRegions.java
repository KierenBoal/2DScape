package com.kierenboal.npcsnap.occlusion;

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
        int start = (clipped.y - viewport.y) * viewport.width + clipped.x - viewport.x;
        int end = start + (clipped.height-1) * viewport.width + clipped.width;
        int words = ((end-1) >>> 6) + 1;
        int viewportWords = (int)(((long)viewport.width*viewport.height+63) >>> 6);
        if(viewportWords > pixels.length) pixels = Arrays.copyOf(pixels, viewportWords);
        usedWords = Math.max(usedWords, words);
        for(int row=0; row<clipped.height; row++, start += viewport.width){
            int last = start + clipped.width-1;
            int from = start >>> 6, to = last >>> 6;
            long firstMask = -1L << start, lastMask = -1L >>> (63 - (last & 63));
            if(from == to) pixels[from] |= firstMask & lastMask;
            else {
                pixels[from] |= firstMask;
                Arrays.fill(pixels, from+1, to, -1L);
                pixels[to] |= lastMask;
            }
        }
        return true;
    }

    boolean contains(int x, int y){
        if(bounds == null || !bounds.contains(x, y)) return false;
        int index = (y - viewport.y) * viewport.width + x - viewport.x;
        return (pixels[index >>> 6] & (1L << index)) != 0;
    }

    // Callers provide a row segment already clipped to the viewport (at most one mask cell).
    int rowBits(int x, int y, int width){
        int start = (y - viewport.y) * viewport.width + x - viewport.x;
        int word = start >>> 6, shift = start & 63;
        long bits = pixels[word] >>> shift;
        if(shift + width > 64) bits |= pixels[word+1] << 64 - shift;
        return (int)bits & ((1 << width) - 1);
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
        int x = Math.max(bounds.x, left), y = Math.max(bounds.y, top);
        int endX = (int)Math.min(bounds.x + bounds.width, (long)left + width);
        int endY = (int)Math.min(bounds.y + bounds.height, (long)top + height);
        int start = (y - viewport.y) * viewport.width + x - viewport.x;
        int clippedWidth = endX - x;
        for(int row=y; row<endY; row++, start += viewport.width){
            int last = start + clippedWidth-1;
            int firstWord = start >>> 6, lastWord = last >>> 6;
            long first = pixels[firstWord] & (-1L << start);
            long lastMask = -1L >>> (63 - (last & 63));
            if(firstWord == lastWord){
                if((first & lastMask) != 0) return true;
                continue;
            }
            if(first != 0 || (pixels[lastWord] & lastMask) != 0) return true;
            for(int word=firstWord+1; word<lastWord; word++)
                if(pixels[word] != 0) return true;
        }
        return false;
    }

    public static Rectangle expanded(Rectangle bounds, int margin){
        if(bounds == null || bounds.isEmpty() || margin <= 0) return bounds;
        return new Rectangle(
            bounds.x - margin,
            bounds.y - margin,
            bounds.width + margin*2,
            bounds.height + margin*2);
    }
}
