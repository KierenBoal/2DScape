package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.*;
import java.awt.Color;
import java.awt.image.*;
import java.util.Arrays;

/** Immutable raster settings shared by scheduling, cache keys and drawing. */
@lombok.EqualsAndHashCode
@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
public final class OutlineRenderer {
    private static final byte EXTERIOR = 1, OUTER = 2, INNER = 3;
    private static final double SHADOW_DARKEN_FACTOR = 0.67, HIGHLIGHT_BRIGHTEN_FACTOR = 1.33;

    public final int bands;
    public final SpriteShadowType shadowType;
    private final boolean highlightOutline, shadowOutline, solidOutline, highlightInline, shadowInline, solidInline;
    private final Color solidOutlineColor;

    public OutlineRenderer(NpcSnapConfig config, int bands){
        this(bands, config.shadowType(), config.enableBillboardHighlightOutline(),
            config.enableBillboardShadowOutline(), config.enableBillboardSpriteOutline(),
            config.enableBillboardHighlightInline(), config.enableBillboardShadowInline(),
            config.enableBillboardSpriteInline(), config.billboardSpriteOutlineColor());
    }

    public int padding(){
        return highlightOutline || shadowOutline || solidOutline || shadowType != SpriteShadowType.OFF ? 1 : 0;
    }

    public int captureHash(int lightBoost, int quality){
        int hash = 31*bands + shadowType.ordinal() + lightBoost;
        hash = 31*hash + quality;
        hash = 31*hash + solidOutlineColor.getRGB();
        hash = 31*hash + padding();
        for(boolean flag : new boolean[]{highlightOutline, shadowOutline, solidOutline,
            shadowType != SpriteShadowType.OFF, highlightInline, shadowInline, solidInline})
            hash = 31*hash + (flag ? 1 : 0);
        return hash;
    }

    public void applyOutline(BufferedImage image, Scratch scratch){
        int width = image.getWidth(), height = image.getHeight();
        if(width <= 0 || height <= 0 || (!highlightOutline && !shadowOutline && !solidOutline && !highlightInline && !shadowInline && !solidInline))
            return;

        if(!(image.getRaster().getDataBuffer() instanceof DataBufferInt)) return;

        int pixelCount = width*height;
        int[] source = SpriteColors.pixels(image);
        scratch.trace(source, width, height);
        // Once the flood fill finishes, the queue can hold the output pixels.
        int[] result = scratch.queue;
        System.arraycopy(source, 0, result, 0, pixelCount);
        scratch.paint(source, width, height, INNER, highlightInline, shadowInline, solidInline, solidOutlineColor);
        scratch.paint(source, width, height, OUTER, highlightOutline, shadowOutline, solidOutline, solidOutlineColor);
        System.arraycopy(result, 0, source, 0, pixelCount);
    }

    public static final class Scratch {
        private int[] queue = new int[0];
        private byte[] state = new byte[0];
        private int tail;

        // Only transparent pixels reachable from the border contribute to outlines.
        private void trace(int[] pixels, int width, int height){
            int size = width*height;
            if(queue.length < size){
                queue = new int[size];
                state = new byte[size];
            } else Arrays.fill(state, 0, size, (byte)0);
            tail = 0;
            for(int x=0; x<width; x++){
                enqueue(pixels, x);
                enqueue(pixels, size-width+x);
            }
            for(int row=width; row<size-width; row+=width){
                enqueue(pixels, row);
                enqueue(pixels, row+width-1);
            }
            for(int head=0; head<tail; head++){
                int i = queue[head], x = i%width;
                if(x > 0) visit(pixels, i, i-1);
                if(x+1 < width) visit(pixels, i, i+1);
                if(i >= width) visit(pixels, i, i-width);
                if(i < size-width) visit(pixels, i, i+width);
            }
        }

        private void enqueue(int[] pixels, int i){
            if(state[i] == 0 && pixels[i] >>> 24 == 0){
                state[i] = EXTERIOR;
                queue[tail++] = i;
            }
        }

        private void visit(int[] pixels, int from, int to){
            if(pixels[to] >>> 24 == 0) enqueue(pixels, to);
            else {
                state[from] = OUTER;
                state[to] = INNER;
            }
        }

        private void paint(int[] pixels, int width, int height, byte edge,
            boolean highlight, boolean shadow, boolean solid, Color fallback){
            if(!highlight && !shadow && !solid) return;
            double factor = highlight ? HIGHLIGHT_BRIGHTEN_FACTOR : SHADOW_DARKEN_FACTOR;
            for(int i=0; i<width*height; i++){
                if(state[i] != edge) continue;
                int color = highlight || shadow ? shadeNeighbors(pixels, width, height, i, factor) : 0;
                if(color == 0 && solid) color = fallback.getRGB();
                if(color != 0) queue[i] = color;
            }
        }
    }

    private static int shadeNeighbors(int[] pixels, int width, int height, int index, double factor){
        int x = index%width, y = index/width;
        int alpha = 0, red = 0, green = 0, blue = 0, count = 0;
        for(int row=max(0, y-1); row<=min(height-1, y+1); row++){
            for(int col=max(0, x-1); col<=min(width-1, x+1); col++){
                int i = row*width+col;
                int argb = pixels[i];
                if(i == index || argb >>> 24 == 0) continue;
                alpha += argb >>> 24;
                red += (argb >>> 16) & 255;
                green += (argb >>> 8) & 255;
                blue += argb & 255;
                count++;
            }
        }
        if(count == 0) return 0;
        return ((alpha + count/2)/count << 24) | (shade(red, count, factor) << 16)
            | (shade(green, count, factor) << 8) | shade(blue, count, factor);
    }

    // Round the mean to a byte before scaling, as in the original two-pass blend.
    private static int shade(int sum, int count, double factor){
        int mean = (sum + count/2)/count;
        return min(255, (int)round(mean*factor));
    }
}
