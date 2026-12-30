package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.SpriteShadowType;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;

import static java.lang.Math.*;
import static com.kierenboal.npcsnap.SpriteShadowType.*;

/** Native pixel alpha projections, matching the supplied Python experiment. */
@lombok.experimental.UtilityClass
public class SpriteShadowRenderer {
    private final int SHADOW_RGB = 0x1a181b;
    private final int BLUR_REACH = 6;
    private final int[][] SHADOW_PIXELS = shadowPixels();

    BufferedImage render(SourceAlpha source, SpriteShadowType type, Scratch scratch){
        int w = source.width, h = source.height, pad = horizontalPadding(w,type);
        int ow = w+2*pad, oh = h + (type == BLOB ? max(10,(int)ceil(w*0.125)+2) : 10);
        var out = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
        var bounds = source.bounds;
        if(bounds.isEmpty() || type == OFF) return out;
        int top = bounds.y, feet = top + bounds.height-1;
        int[] output = SpriteColors.pixels(out);
        Arrays.fill(output, SHADOW_RGB);
        if(type == BLOB){
            double halfWidth = bounds.width*1.2/2, halfHeight = max(3, bounds.width*0.9*0.25) / 2;
            double cx = bounds.x + (bounds.width-1) / 2.0 + pad, cy = feet+1;
            int left = max(0, (int)floor(cx - halfWidth));
            int right = min(ow-1, (int)ceil(cx + halfWidth));
            int blobTop = max(0, (int)floor(cy - halfHeight));
            int blobBottom = min(oh-1, (int)ceil(cy + halfHeight));
            for(int y=blobTop; y<=blobBottom; y++){
                double dy = (y - cy) / halfHeight;
                for(int x=left; x<=right; x++){
                    double dx = (x - cx) / halfWidth;
                    double radius = dx*dx + dy*dy;
                    if(radius < 1) output[y*ow + x] = shadowArgb((float)(0.45*(1 - radius) * (1 - radius)));
                }
            }
            return out;
        }
        boolean soft = type != FLAT;
        int rows = soft ? 7 : 5, below = soft ? 3 : 2;
        // Only these rows can receive a footprint sample or any of its three radius-two blur passes.
        int firstRow = max(0, feet + below - rows+1 - (soft ? BLUR_REACH : 0));
        int endRow = min(oh, feet + below+1 + (soft ? BLUR_REACH : 0));
        int size = (endRow - firstRow) * ow;
        if(scratch.mask.length < size) scratch.mask = new float[size];
        float[] mask = scratch.mask;
        Arrays.fill(mask, 0, size, 0f);
        for(int i=0; i<rows; i++){
            int start = top + (int)rint(i*(feet+1 - top) / (double)rows);
            int stop = min(h, max(start+1, top + (int)rint((i+1) * (feet+1-top) / (double)rows)));
            int dy = feet + below - rows+1 + i;
            if(dy < 0 || start >= h) continue;
            for(int x=bounds.x; x < bounds.x + bounds.width; x++){
                int solid = 0;
                for(int y=start; y<stop; y++)
                    if(source.opaque(y*w+x)) solid++;
                if(solid == 0) continue;
                float strength = 0.30f + 0.70f*((float)solid/(stop-start));
                int dx = soft ? x : (int)rint((w-1)/2.0 + (x-(w-1)/2.0)*0.94);
                int index = (dy-firstRow)*ow+dx+3;
                mask[index] = max(mask[index], strength);
            }
        }
        if(soft){
            scratch.ensureBlur(size);
            for(int i=0; i<size; i++) scratch.bytes[i] = (int)(mask[i]*255);
            int[] bytes = blur(ow, endRow-firstRow, scratch, false);
            int[] colors = SHADOW_PIXELS[type.ordinal()];
            for(int i=0; i<size; i++) output[firstRow*ow + i] = colors[bytes[i]];
        } else {
            for(int i=0; i<size; i++)
                if(mask[i] > 0.31f) output[firstRow*ow + i] = shadowArgb(0.49f);
        }
        int contact = shadowArgb(type == HARD ? 0.55f : soft ? 0.32f : 0.51f);
        for(int x=bounds.x; x<bounds.x + bounds.width; x++)
            for(int y=max(0,feet-(soft ? 4 : 3)); y<=feet; y++)
                if(source.opaque(y*w+x)){
                    int index = (feet+1)*ow+x+3;
                    if((output[index] >>> 24) < (contact >>> 24)) output[index] = contact;
                    break;
                }
        return out;
    }

    private int shadowArgb(float opacity){ return ((int)(opacity*255) << 24) | SHADOW_RGB; }

    private int[][] shadowPixels(){
        int[][] colors = new int[SpriteShadowType.values().length][256];
        for(var type : SpriteShadowType.values())
            for(int i=0; i<256; i++) colors[type.ordinal()][i] = shadowArgb(shadowOpacity(type, i/255f));
        return colors;
    }

    private float shadowOpacity(SpriteShadowType type, float density){
        return type == FLAT ? density*0.49f
            : type == HARD ? 0.80f*(float)pow(density, 0.70)
            : (float)floor(density*7f + 0.75f) / 7f*0.56f;
    }

    // Pillow radius-two weights in 24-bit fixed point, with clamped edges.
    // Full casts use two passes of the smaller [1, 2, 1] kernel per axis.
    private int[] blur(int width, int height, Scratch scratch, boolean cast){
        int[] src = scratch.bytes, dst = scratch.temp;
        float sigma2 = 4f/3f;
        float radius = 1 + 3*(2-3*sigma2)/(6*(sigma2-4));
        long inner = (long)((1 << 24)/(radius*2+1)), outer = ((1 << 24)-3*inner)/2;
        for(int axis=0; axis<2; axis++){
            int stride = axis == 0 ? 1 : width;
            int length = axis == 0 ? width : height;
            for(int pass=0; pass<(cast ? 2 : 3); pass++){
                for(int y=0; y<height; y++) for(int x=0; x<width; x++){
                    int i = y*width+x, pos = axis == 0 ? x : y;
                    int left = pos == 0 ? i : i-stride;
                    int right = pos == length-1 ? i : i+stride;
                    int pair = src[left] + src[right];
                    if(cast) dst[i] = (pair + 2*src[i] + 2)/4;
                    else {
                        int ends = src[pos < 2 ? left : left-stride] + src[pos+2 >= length ? right : right+stride];
                        dst[i] = (int)(((pair + src[i])*inner + ends*outer + (1<<23)) >> 24);
                    }
                }
                int[] swap = src;
                src = dst;
                dst = swap;
            }
        }
        return src;
    }

    /** Unlike the short footprint, this texture retains every captured silhouette row. */
    private SpriteShadowMask fullSilhouette(SourceAlpha source, SpriteShadowType type, Scratch scratch){
        // Blur the padded image, including below the feet, before cropping its alpha.
        int pad=BLUR_REACH, w=source.width, h=source.height, width=w+2*pad, height=h+2*pad;
        BufferedImage out=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        int[] output = SpriteColors.pixels(out);
        int[] colors = SHADOW_PIXELS[type.ordinal()];
        if(type == FLAT){
            Arrays.fill(output, SHADOW_RGB);
            for(int y=0; y<h; y++) for(int x=0; x<w; x++)
                if(source.opaque(y*w + x)) output[(y + pad) * width + x + pad] = colors[255];
        } else {
            scratch.ensureBlur(width*height);
            Arrays.fill(scratch.bytes, 0, width*height, 0);
            for(int y=0; y<h; y++) for(int x=0; x<w; x++)
                if(source.opaque(y*w + x)) scratch.bytes[(y + pad) * width + x + pad] = 255;
            int[] blurred = blur(width, height, scratch, true);
            for(int i=0; i<output.length; i++) output[i] = colors[blurred[i]];
        }
        return new SpriteShadowMask(source,out,type,true,-pad,-pad);
    }

    public int horizontalPadding(int width, SpriteShadowType type){
        return type==BLOB ? max(3,(int)ceil(width*0.1)+1) : 3;
    }

    public SpriteShadowMask capture(BufferedImage sprite, SpriteShadowType type, Scratch scratch){
        if(type == OFF) return null;
        return capture(new SourceAlpha(sprite), type, scratch);
    }

    /** Reads a tightly packed capture synchronously before the caller adds outlines. */
    public SpriteShadowMask capture(int[] pixels, int width, int height, SpriteShadowType type, Scratch scratch){
        if(type == OFF) return null;
        return capture(new SourceAlpha(pixels, width, height), type, scratch);
    }

    private SpriteShadowMask capture(SourceAlpha source, SpriteShadowType type, Scratch scratch){
        if(source.bounds.isEmpty()) return null;
        int pad = horizontalPadding(source.width, type);
        var mask = render(source, type, scratch);
        SpriteShadowMask result=new SpriteShadowMask(source,mask,type,false,-pad,0);
        if(type==FLAT || type==HARD || type==RADIAL)
            result.setDirectionalCaster(fullSilhouette(source,type,scratch));
        return result;
    }

    Rectangle alphaBounds(int[] pixels, int width, int height){
        return alphaBounds(pixels, width, height, 1);
    }

    private Rectangle alphaBounds(int[] pixels, int width, int height, int minimumAlpha){
        int left = width, top = height, right = -1, bottom = -1;
        for(int y=0; y<height; y++){
            int row = y*width;
            int first = 0, last = width-1;
            while(first <= last && (pixels[row + first] >>> 24) < minimumAlpha) first++;
            if(first > last) continue;
            while(last > first && (pixels[row + last] >>> 24) < minimumAlpha) last--;
            left = min(left, first);
            right = max(right, last);
            top = min(top, y);
            bottom = y;
        }
        return right < left ? new Rectangle() : SpriteGeometry.inclusivePixelBounds(left, top, right, bottom);
    }

    static final class SourceAlpha {
        final int width, height;
        final int[] pixels;
        final Rectangle bounds;

        SourceAlpha(BufferedImage sprite){
            this(sprite.getType() == BufferedImage.TYPE_INT_ARGB
                    ? (int[]) sprite.getRaster().getDataElements(0,0, sprite.getWidth(), sprite.getHeight(), null)
                    : sprite.getRGB(0,0, sprite.getWidth(), sprite.getHeight(), null, 0, sprite.getWidth()),
                sprite.getWidth(), sprite.getHeight());
        }

        SourceAlpha(int[] pixels, int width, int height){
            this.width = width;
            this.height = height;
            this.pixels = pixels;
            bounds = alphaBounds(pixels, width, height, 255);
        }

        // TriangleRasterizer rounds alpha down, so translucent layers alone
        // never reach 255. An opaque surface behind them still casts a shadow.
        boolean opaque(int index){
            return (pixels[index] >>> 24) == 255;
        }
    }

    public static final class Scratch {
        private float[] mask = new float[0];
        private int[] bytes = new int[0], temp = new int[0];
        public void clear(){
            mask = new float[0]; bytes = new int[0]; temp = new int[0];
        }
        private void ensureBlur(int size){
            if(bytes.length < size){
                bytes = new int[size]; temp = new int[size];
            }
        }
    }
}
