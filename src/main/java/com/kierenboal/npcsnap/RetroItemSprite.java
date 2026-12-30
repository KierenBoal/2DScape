package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.*;
import static java.lang.Math.*;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.BitSet;
import net.runelite.api.SpritePixels;

/** All masks and background sample locations are built once, never from a previous frame. */
final class RetroItemSprite {
    private static final int RGB = 0xffffff;
    private final int width, height;
    private final int[] original, reduced, display, background;
    private final boolean[] label;
    private final BitSet reducedRim, displayRim;
    private final int[] probes, edges;
    RetroItemSprite selected;
    private RetroItemSprite scaled;
    private int[] tagOutline;
    private boolean nativeShape;
    private int tagColor;
    private int tagFill;
    private int[] tinted;
    private BufferedImage preview;
    String paintResult;
    int matched, visiblePixels;

    void setTagOutline(int[] pixels, int color){
        tagOutline = pixels;
        tagColor = color;
    }

    void setTagFill(int fill){
        tagFill = fill;
        tinted = new int[original.length];
        for(int i=0; i<original.length; i++)
            if(original[i] != 0) tinted[i] = over(fill, original[i]);
    }

    private static boolean decoration(int pixel){
        int rgb = pixel & RGB;
        return rgb == 1 || rgb == SpritePixels.DEFAULT_SHADOW_COLOR;
    }

    static Rectangle artworkBounds(int[] pixels, int width){
        int left = width, top = pixels.length/width, right = -1, bottom = -1;
        for(int i=0; i<pixels.length; i++){
            if(pixels[i] == 0 || decoration(pixels[i])) continue;
            left = min(left, i%width);
            right = max(right, i%width);
            top = min(top, i/width);
            bottom = i/width;
        }
        return new Rectangle(left, top, right-left+1, bottom-top+1);
    }

    // Turn only the artwork. Rebuild outlines and shadows after fitting it to
    // the rectangular slot so stack counts stay upright and thin tips fit.
    static int[] classicTurn(int[] nativePixels, int[] model, int width, int height){
        int[] source = model == null ? nativePixels : model;
        Rectangle bounds = artworkBounds(source, width);
        if(bounds.isEmpty()) return model;
        double scale = min(1, min((width-2d)/bounds.height, (height-2d)/bounds.width));
        int w = max(1, (int)round(bounds.height*scale)), h = max(1, (int)round(bounds.width*scale));
        int left = max(1, min(width-1-w, (int)round(bounds.getCenterX()-w*.5)));
        int top = max(1, min(height-1-h, (int)round(bounds.getCenterY()-h*.5)));
        int[] result = new int[source.length];
        for(int y=0; y<h; y++) for(int x=0; x<w; x++){
            int sx = bounds.x+bounds.width-1-(2*y+1)*bounds.width/(2*h);
            int sy = bounds.y+(2*x+1)*bounds.height/(2*w);
            int pixel = source[sy*width+sx];
            if(pixel == 0 || (model == null && decoration(pixel))) continue;
            result[(top+y)*width+left+x] = model == null ? pixel | 0xff000000 : pixel;
        }
        return result;
    }

    static void includePlaceholderMask(int[] pixels, int[] linked, int[] labelled){
        for(int i=0; i<pixels.length; i++){
            if(pixels[i] == 0 && linked[i] != 0 && (labelled == null || labelled[i] == 0)){
                pixels[i] = SpritePixels.DEFAULT_SHADOW_COLOR;
                if(labelled != null) labelled[i] = pixels[i];
            }
        }
    }

    static int artworkArea(int[] pixels){
        int count = 0;
        for(int pixel : pixels) if(pixel != 0 && !decoration(pixel)) count++;
        return count;
    }

    // Compare the final raster with the unlabelled icon. Model-space scores
    // alone cannot see a hidden tablet glyph or a shaft lost to pixel rounding.
    static boolean readable(int[] original, int[] model, int width){
        var nativeArt = new IconDetail(original, width, true);
        var candidate = new IconDetail(model, width, false);
        return candidate.area > 0 && candidate.area >= nativeArt.area*.60
            && candidate.span >= nativeArt.span*.70
            && (nativeArt.coloured < 6 || candidate.coloured >= nativeArt.coloured*.45);
    }

    private static final class IconDetail {
        int area, span, coloured;

        IconDetail(int[] pixels, int width, boolean nativeSprite){
            int left = width, right = 0, top = pixels.length/width, bottom = 0;
            for(int i=0; i<pixels.length; i++){
                int pixel = pixels[i];
                if(nativeSprite ? pixel == 0 || decoration(pixel) : (pixel >>> 24) <= 2) continue;
                area++;
                left = min(left, i%width);
                right = max(right, i%width);
                top = min(top, i/width);
                bottom = i/width;
                int r = pixel >>> 16 & 255, g = pixel >>> 8 & 255, b = pixel & 255;
                if(max(r, max(g, b))-min(r, min(g, b)) >= 40) coloured++;
            }
            span = max(right-left, bottom-top)+1;
        }
    }

    // A new camera can turn shaded faces towards the light. Match the original
    // artwork's average luma without letting a different visible material crush shadows.
    static int modelLight(int[] nativePixels, int[] model){
        double reference = meanLight(nativePixels, true), rendered = meanLight(model, false);
        if(reference <= 0 || rendered <= reference) return 100;
        return max(70, (int)round(100*reference/rendered));
    }

    private static double meanLight(int[] pixels, boolean nativeSprite){
        long total = 0, weight = 0;
        for(int pixel : pixels){
            if(pixel == 0 || (nativeSprite && decoration(pixel))) continue;
            int alpha = nativeSprite ? 255 : pixel >>> 24;
            total += alpha*(54*(pixel >>> 16 & 255) + 183*(pixel >>> 8 & 255) + 19*(pixel & 255));
            weight += alpha;
        }
        return weight == 0 ? 0 : (double)total/weight;
    }

    RetroItemSprite(int width, int height, int[] original, int[] labelled, int[] paper,
        int[] model, double quality, int bands, int lightBoost, Color outline, RenderUpscale filter){
        this.width = width;
        this.height = height;
        this.original = original;
        label = new boolean[original.length];
        int[] artwork = original.clone();
        boolean hasBorder = false;
        for(int i=0; i<original.length; i++){
            if((original[i] & RGB) == 1) hasBorder = true;
            boolean stationery = paper != null && paper[i] != 0 && original[i] == paper[i];
            label[i] = stationery || (labelled != null && labelled[i] != original[i]);
            if(decoration(original[i]) || stationery) artwork[i] = 0;
        }
        probes = samples();
        reduced = reduce(artwork, width, height, quality, bands, model == null ? lightBoost : 100, paper != null, filter);
        display = model == null || Arrays.stream(model).noneMatch(pixel -> pixel != 0)
            ? reduced : reduce(model, width, height, quality, bands, lightBoost, false, filter);
        nativeShape = display == reduced && quality == 100 && paper == null && hasBorder && Color.BLACK.equals(outline);
        reducedRim = nativeShape ? restoreNativeEdges() : outline(reduced, outline);
        displayRim = display == reduced ? reducedRim : outline(display, outline);
        if(!nativeShape) shadow(reduced, width);
        if(display != reduced) shadow(display, width);
        // Paper is part of the exported icon. The on-screen mask leaves it to the client.
        if(paper != null) for(int i=0; i<paper.length; i++)
            if(paper[i] != 0 && original[i] == paper[i]) display[i] = 0xff000000 | paper[i];
        background = backgroundSamples();
        edges = dragEdges();
    }

    // Colour banding changes only the interior. Preserve the client's exact
    // outline and shadow positions, including narrow tips and internal holes.
    private BitSet restoreNativeEdges(){
        BitSet rim = new BitSet(original.length);
        for(int i=0; i<original.length; i++){
            if((original[i] & RGB) == 1){
                rim.set(i);
                reduced[i] = 0xff000000;
            } else if((original[i] & RGB) == SpritePixels.DEFAULT_SHADOW_COLOR){
                reduced[i] = 0xff333333;
            }
        }
        return rim;
    }

    // Walk backwards so the shadow cannot cast another shadow.
    static void shadow(int[] art, int width){
        for(int i=art.length-1; i>width; i--)
            if(i%width != 0 && art[i] == 0 && art[i-width-1] != 0) art[i] = 0xff333333;
    }

    BufferedImage preview(){
        if(preview == null) preview = exportImage();
        return preview;
    }

    BufferedImage exportImage(){
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, display, 0, width);
        return image;
    }

    private int[] samples(){
        int[] samples = new int[original.length];
        int count = 0;
        for(int i=0; i<original.length; i++)
            if(original[i] != 0 && !decoration(original[i]) && !label[i]) samples[count++] = i;
        // Include the extremities. Interior probes alone can match one pixel off
        // on a flat-coloured item, leaving a strip of the old outline behind.
        if(count <= 16) return Arrays.copyOf(samples, count);
        int left = samples[0], right = left;
        for(int i=1; i<count; i++){
            if(samples[i]%width < left%width) left = samples[i];
            if(samples[i]%width > right%width) right = samples[i];
        }
        int[] result = new int[18];
        for(int i=0; i<16; i++) result[i] = samples[i*(count-1)/15];
        result[16] = left;
        result[17] = right;
        return result;
    }

    private BitSet outline(int[] art, Color style){
        // Record the geometry independently of the colour so Use can turn even an invisible rim white.
        BitSet rim = new BitSet(art.length);
        for(int i=0; i<art.length; i++){
            if(art[i] != 0) continue;
            int adjacent = 0;
            if(i%width > 0 && !rim.get(i-1)) adjacent = art[i-1];
            if(i%width < width-1 && (art[i+1] >>> 24) > (adjacent >>> 24)) adjacent = art[i+1];
            if(i >= width && !rim.get(i-width) && (art[i-width] >>> 24) > (adjacent >>> 24)) adjacent = art[i-width];
            if(i+width < art.length && (art[i+width] >>> 24) > (adjacent >>> 24)) adjacent = art[i+width];
            if(adjacent != 0){
                rim.set(i);
                art[i] = ItemOutline.color(style, adjacent);
            }
        }
        return rim;
    }

    private static int[] selectedRim(int[] art, BitSet rim){
        int[] result = art.clone();
        for(int i=rim.nextSetBit(0); i>=0; i=rim.nextSetBit(i+1)) result[i] = 0xffffffff;
        return result;
    }

    private RetroItemSprite(RetroItemSprite base, int[] selectedPixels){
        width = base.width;
        height = base.height;
        original = selectedPixels.clone();
        label = base.label;
        reducedRim = base.reducedRim;
        displayRim = base.displayRim;
        reduced = selectedRim(base.reduced, reducedRim);
        display = base.display == base.reduced ? reduced : selectedRim(base.display, displayRim);
        probes = samples();
        background = backgroundSamples();
        edges = dragEdges();
    }

    RetroItemSprite selected(int[] pixels){
        return new RetroItemSprite(this, pixels);
    }

    private RetroItemSprite(RetroItemSprite base, int width, int height){
        this.width = width;
        this.height = height;
        original = new int[width*height];
        reduced = new int[original.length];
        display = new int[original.length];
        label = new boolean[original.length];
        reducedRim = new BitSet();
        displayRim = new BitSet();
        int stepX = (base.width << 16)/width, stepY = (base.height << 16)/height;
        for(int y=0; y<height; y++) for(int x=0; x<width; x++){
            int source = ((y*stepY) >>> 16)*base.width+((x*stepX) >>> 16);
            int target = y*width+x;
            original[target] = base.original[source];
            reduced[target] = base.reduced[source];
            display[target] = base.display[source];
            label[target] = base.label[source];
        }
        probes = samples();
        background = backgroundSamples();
        edges = dragEdges();
    }

    boolean fits(Rectangle bounds){ return bounds.width == width && bounds.height == height; }

    RetroItemSprite matchingWidgetSize(int[] frame, int stride, Rectangle bounds){
        // Some interface graphics stretch the whole item sprite to the widget's dimensions.
        // Check the rendered pixels before using a scaled mask.
        if(stride <= 0 || bounds.width <= 0 || bounds.height <= 0 || bounds.width > width || bounds.height > height ||
            (bounds.width == width && bounds.height == height) || score(frame, stride, bounds.x, bounds.y, null) == probes.length)
            return this;
        if(scaled == null || scaled.width != bounds.width || scaled.height != bounds.height)
            scaled = new RetroItemSprite(this, bounds.width, bounds.height);
        return scaled.probes.length > 0 && scaled.score(frame, stride, bounds.x, bounds.y, null)*4 >= scaled.probes.length*3
            ? scaled : this;
    }

    // Average in approximately linear light, weighting colours by opacity. Transparent
    // space is geometry, not black paint. Keep sparse cells from swelling thin shafts.
    static int[] reduce(int[] source, int width, int height, double quality, int bands, int lightBoost,
        boolean keepMask, RenderUpscale filter){
        int w = max(1, (int)round(width*quality/100));
        int h = max(1, (int)round(height*quality/100));
        int[] output = new int[source.length];
        int[] grid = null;
        if(w != width || h != height){
            if(filter != RenderUpscale.NEAREST_NEIGHBOR) grid = new int[w*h];
            int area = 0;
            for(int pixel : source) if(pixel != 0) area++;
            keepMask |= w < 5 || h < 5 || area < 5*max(width, height);
        }
        for(int row=0; row<h; row++) for(int col=0; col<w; col++){
            // Match the sampler's pixel centres at non-integer scales.
            int left = (col*width+(w-1)/2)/w, right = ((col+1)*width+(w-1)/2)/w;
            int top = (row*height+(h-1)/2)/h, bottom = ((row+1)*height+(h-1)/2)/h;
            int count = 0, weight = 0, color = 0;
            long red = 0, green = 0, blue = 0;
            for(int y=top; y<bottom; y++) for(int x=left; x<right; x++){
                int pixel = source[y*width+x];
                if(pixel == 0) continue;
                // Native sprites store RGB, whereas the model rasterizer supplies straight ARGB.
                color = (pixel >>> 24) == 0 ? pixel | 0xff000000 : pixel;
                int alpha = color >>> 24;
                int r = color >>> 16 & 255, g = color >>> 8 & 255, b = color & 255;
                red += r*r*alpha;
                green += g*g*alpha;
                blue += b*b*alpha;
                weight += alpha;
                count++;
            }
            if(count == 0) continue;
            if(count > 1){
                color = ((weight+count/2)/count) << 24 | channel(red, weight) << 16 |
                    channel(green, weight) << 8 | channel(blue, weight);
            }
            if(lightBoost != 100) color = SpriteColors.applyLightBoost(color, lightBoost);
            color = NpcSnapColorBanding.snapTexturePixel(color, bands);
            if(grid != null) grid[row*w+col] = color;
            boolean fill = !keepMask && count*3 >= (right-left)*(bottom-top)*2;
            for(int y=top; y<bottom; y++) for(int x=left; x<right; x++){
                int i = y*width+x;
                if(fill || source[i] != 0) output[i] = color;
            }
        }
        if(grid != null){
            double scaleX = (double)width/w, scaleY = (double)height/h;
            var sampler = new SpriteSampler(grid, w, h, filter, scaleX, scaleY);
            for(int i=0; i<output.length; i++){
                if(output[i] == 0) continue;
                int sample = sampler.sample((i%width+.5)/scaleX, (i/width+.5)/scaleY);
                if(sample != 0 || source[i] == 0) output[i] = sample;
            }
        }
        return output;
    }

    private static int channel(long sum, int weight){
        return (int)round(sqrt((double)sum/weight));
    }

    private int[] backgroundSamples(){
        int[] indices = new int[original.length];
        Arrays.fill(indices, -1);
        for(int i=0; i<indices.length; i++){
            if(original[i] == 0 || label[i]) continue;
            indices[i] = findSample(i, 0, 0, null, null);
            // A wide item can touch all four sides at a crossing. Try the clear corners too.
            if(indices[i] < 0){
                int x = i%width, y = i/width;
                int best = Integer.MAX_VALUE;
                for(int j=0; j<original.length; j++){
                    if(!empty(j)) continue;
                    int distance = abs(x-j%width)+abs(y-j/width);
                    if(distance < best){
                        best = distance;
                        indices[i] = j;
                    }
                }
            }
        }
        return indices;
    }

    private boolean empty(int i){ return original[i] == 0 && !label[i]; }

    // Scrolling the bank can hide the precomputed sample behind the header.
    // Use a visible clear pixel in the same row or column in that case.
    private int visibleSample(int i, int x, int y, Rectangle clip){
        int sample = background[i];
        if(sample < 0 || clip == null || clip.contains(x+sample%width, y+sample/width)) return sample;
        return findSample(i, x, y, clip, null);
    }

    private boolean clearSample(int i, int x, int y, Rectangle clip, int[] tag){
        return empty(i) && (tag == null || tag[i] == 0)
            && (clip == null || clip.contains(x+i%width, y+i/width));
    }

    private int findSample(int i, int x, int y, Rectangle clip, int[] tag){
        int col = i%width, row = i/width;
        for(int d=1; d<max(width, height); d++){
            if(col>=d && clearSample(i-d, x, y, clip, tag)) return i-d;
            if(col+d<width && clearSample(i+d, x, y, clip, tag)) return i+d;
            if(row>=d && clearSample(i-d*width, x, y, clip, tag)) return i-d*width;
            if(row+d<height && clearSample(i+d*width, x, y, clip, tag)) return i+d*width;
        }
        return -1;
    }

    // Translate a sprite pixel into a visible framebuffer index, or -1 for a missing sample.
    private int frameIndex(int[] frame, int stride, int x, int y, int i, Rectangle clip){
        if(i < 0) return -1;
        int px = x+i%width, py = y+i/width;
        return px>=0 && px<stride && py>=0 && py<frame.length/stride && (clip == null || clip.contains(px, py))
            ? py*stride+px : -1;
    }

    // Widget bounds can differ from the native sprite origin by the outline or centring inset.
    private int score(int[] frame, int stride, int x, int y, Rectangle clip){
        int score = 0;
        for(int i : probes){
            int index = frameIndex(frame, stride, x, y, i, clip);
            if(index >= 0 && ((frame[index]^original[i]) & RGB) == 0) score++;
        }
        return score;
    }

    private boolean edgePixel(int i){
        return decoration(original[i]) || (original[i] & RGB) == RGB;
    }

    private int[] dragEdges(){
        int[] indices = new int[original.length];
        int count = 0;
        for(int i=0; i<original.length; i++)
            if(background[i] >= 0 && edgePixel(i)) indices[count++] = i;
        return Arrays.copyOf(indices, count);
    }

    enum Blend { NORMAL, PRESSED, PLACEHOLDER, BANK_DRAG }

    boolean paintTranslucent(int[] frame, int stride, Rectangle bounds, Rectangle clip, int[] scratch,
        boolean gpu, int transparency, Blend blend){
        boolean uncertainBlend = blend == Blend.PRESSED, placeholder = blend == Blend.PLACEHOLDER;
        boolean bankDrag = blend == Blend.BANK_DRAG;
        if(stride <= 0 || probes.length == 0) return false;
        // A press, drag or bank placeholder can have a different blend from an idle item.
        if(score(frame, stride, bounds.x, bounds.y, null) == probes.length){
            paint(frame, stride, bounds, clip, Paint.NORMAL, scratch);
            return true;
        }
        int best = Integer.MIN_VALUE, x = bounds.x, y = bounds.y;
        // Reject missing late draws without searching neighbouring slots.
        if(bankDrag && dragScore(frame, stride, x, y, gpu, transparency, probes)
            + dragScore(frame, stride, x, y, gpu, transparency, edges) <= 0) return false;
        int matchedTransparency = transparency;
        // Stationary bank slots supply both origin and opacity. A guessed drag
        // offset would contaminate the background samples with the old outline.
        for(int dy=-2; !placeholder && !bankDrag && dy<=2; dy++) for(int dx=-2; dx<=2; dx++){
            int left = bounds.x+dx, top = bounds.y+dy;
            if(score(frame, stride, left, top, null) == probes.length){
                paint(frame, stride, new Rectangle(left, top, width, height), clip, Paint.NORMAL, scratch);
                return true;
            }
            for(int delta=uncertainBlend ? -64 : 0; delta<=(uncertainBlend ? 64 : 0); delta+=16){
                int candidate = transparency+delta;
                if(candidate < 1 || candidate > 255) continue;
                int match = dragScore(frame, stride, left, top, gpu, candidate, probes) - abs(dx) - abs(dy);
                if(!uncertainBlend) match += dragScore(frame, stride, left, top, gpu, candidate, edges);
                match -= abs(delta)/8;
                if(match > best){
                    best = match;
                    x = left;
                    y = top;
                    matchedTransparency = candidate;
                }
            }
        }
        if(best <= 0 && !placeholder && !bankDrag) return false;
        paintResult = placeholder ? "stationary placeholder" : "blended";
        if(placeholder) matched = visiblePixels = 0;
        transparency = matchedTransparency;
        // Sample outside the source silhouette before replacing it. Reversing a
        // guessed blend leaves the old silhouette visible on zero-count slots.
        for(int i=0; !bankDrag && i<original.length; i++){
            if(!needsSample(i, uncertainBlend, placeholder)) continue;
            int sample = visibleSample(i, x, y, clip);
            int index = frameIndex(frame, stride, x, y, sample, null);
            scratch[i] = index < 0 ? Integer.MIN_VALUE : frame[index];
        }
        for(int i=0; i<original.length; i++){
            if(label[i]) continue;
            int index = frameIndex(frame, stride, x, y, i, clip);
            if(index < 0) continue;
            int old = original[i], next = display[i];
            if(old == 0 && next == 0) continue;
            int pixel = frame[index];
            if(!bankDrag && needsSample(i, uncertainBlend, placeholder) && scratch[i] != Integer.MIN_VALUE){
                pixel = scratch[i];
                old = 0;
                if(placeholder) matched++;
            }
            if(placeholder && original[i] != 0) visiblePixels++;
            // Remove the old contribution and composite the replacement at the same opacity.
            int opacity = 256-transparency;
            int alpha = pixel >>> 24;
            int coverage = ((next >>> 24)*opacity+127)/255;
            if(gpu && old != 0) alpha = max(0, (256*alpha-opacity*255)/transparency);
            if(gpu && old != 0 && alpha <= 1) alpha = 0;
            if(gpu) alpha = (alpha*(256-coverage)+255*coverage+128)/256;
            int result = alpha << 24;
            for(int shift=0; shift<24; shift+=8){
                int channel = pixel >>> shift & 255;
                if(old != 0) channel = max(0, min(255, (256*channel-opacity*(old >>> shift & 255))/transparency));
                if(next != 0) channel = (channel*(256-coverage)+coverage*(next >>> shift & 255))/256;
                result |= channel << shift;
            }
            frame[index] = gpu && alpha <= 1 ? 0 : result;
        }
        return true;
    }

    private boolean needsSample(int i, boolean uncertainBlend, boolean placeholder){
        return background[i] >= 0 && (placeholder || (uncertainBlend && edgePixel(i)) ||
            (original[i] & RGB) == SpritePixels.DEFAULT_SHADOW_COLOR);
    }

    // Compare the contrast across native sprite edges with the expected widget blend.
    private int dragScore(int[] frame, int stride, int x, int y, boolean gpu, int transparency, int[] samples){
        int match = 0;
        for(int i : samples){
            int sample = frameIndex(frame, stride, x, y, background[i], null);
            if(sample < 0) continue;
            int index = frameIndex(frame, stride, x, y, i, null);
            if(index < 0) continue;
            int edge = frame[index], outside = frame[sample];
            if(gpu){
                int before = outside >>> 24, after = edge >>> 24;
                match += abs(before-after) - abs((before*transparency+255*(256-transparency)+128)/256-after);
            }
            for(int shift=0; shift<24; shift+=8){
                int before = outside >>> shift & 255, after = edge >>> shift & 255;
                int expected = (before*transparency+(original[i] >>> shift & 255)*(256-transparency))/256;
                match += abs(before-after) - abs(expected-after);
            }
        }
        return match;
    }

    // The client stores premultiplied colour in its GPU interface buffer.
    private static int over(int pixel, int behind){
        if(pixel == 0) return behind;
        int alpha = pixel >>> 24;
        if(alpha == 255) return pixel;
        int combined = alpha + ((behind >>> 24)*(255-alpha)+127)/255;
        return combined << 24 | SpriteColors.mixRgb(pixel, behind, alpha);
    }

    enum Paint { NORMAL, TAGGED, PARTIAL }

    void paint(int[] frame, int stride, Rectangle bounds, Rectangle clip, Paint mode, int[] scratch){
        if(probes.length == 0 || stride <= 0) return;
        paintResult = "no match";
        matched = visiblePixels = 0;
        boolean tagged = !nativeShape && mode == Paint.TAGGED && removeNativeTag(frame, stride, bounds, clip);
        boolean filled = mode == Paint.TAGGED && removeNativeFill(frame, stride, bounds, clip);
        int x = bounds.x, y = bounds.y;
        int best = score(frame, stride, x, y, clip);
        for(int dy=-2; dy<=2 && best<probes.length; dy++) for(int dx=-2; dx<=2; dx++){
            int score = score(frame, stride, bounds.x+dx, bounds.y+dy, clip);
            if(score > best){
                x = bounds.x+dx;
                y = bounds.y+dy;
                best = score;
            }
        }
        if(best == 0 && !tagged) return;
        // Equipment slots can clip the sprite padding or have a few pixels covered
        // by another overlay. Validate the visible artwork, not the whole rectangle.
        boolean replace = mode != Paint.PARTIAL;
        if(x<0 || y<0 || x+width>stride || y+height>frame.length/stride){
            Rectangle canvas = new Rectangle(0, 0, stride, frame.length/stride);
            clip = clip == null ? canvas : clip.intersection(canvas);
        }
        if(replace){
            int left = max(0, -x), right = min(width, stride-x);
            for(int row=max(0, -y); row<min(height, frame.length/stride-y); row++)
                System.arraycopy(frame, (y+row)*stride+x+left, scratch, row*width+left, right-left);
            int visible = 0, changed = 0;
            for(int i=0; i<original.length; i++){
                if(label[i] || original[i] == 0 || decoration(original[i]) ||
                    (clip != null && !clip.contains(x+i%width, y+i/width))) continue;
                visible++;
                if(((scratch[i]^original[i]) & RGB) != 0) changed++;
            }
            replace = visible > 0 && changed*4 <= visible;
            matched = visible-changed;
            visiblePixels = visible;
        }
        paintResult = replace ? (display == reduced ? "native pose" : "model") : "partial match";
        for(int row=0; row<height; row++){
            int py = y+row;
            if(py<0 || py>=frame.length/stride) continue;
            for(int col=0; col<width; col++){
                int i = row*width+col, px = x+col;
                if(label[i] || px<0 || px>=stride || (clip != null && !clip.contains(px, py))) continue;
                int target = py*stride+px;
                // At native size the tag already follows the correct silhouette.
                if(nativeShape && mode == Paint.TAGGED && tagOutline != null && tagOutline[i] >>> 24 == 255
                    && ((frame[target]^tagOutline[i]) & RGB) == 0) continue;
                int old = original[i], pixel = replace ? display[i] : reduced[i];
                if(filled && pixel != 0) pixel = over(tagFill, pixel);
                if(replace){
                    if(old == 0 && pixel == 0) continue;
                    if(old != 0 && !decoration(old) && ((scratch[i]^old) & RGB) != 0) continue;
                } else if(old == 0 || ((frame[target]^old) & RGB) != 0) continue;

                if((pixel >>> 24) == 255) frame[target] = pixel;
                else {
                    int sample = visibleSample(i, x, y, clip);
                    if(replace) frame[target] = over(pixel, scratch[sample >= 0 ? sample : i]);
                    else if(sample >= 0) frame[target] = over(pixel, frame[(y+sample/width)*stride+x+sample%width]);
                }
            }
        }
        if(tagged){
            BitSet rim = replace ? displayRim : reducedRim;
            for(int i=rim.nextSetBit(0); i>=0; i=rim.nextSetBit(i+1)){
                int target = frameIndex(frame, stride, x, y, i, clip);
                if(!label[i] && target >= 0) frame[target] = over(tagColor, frame[target]);
            }
        }
    }

    // Inventory Tags draws over the original sprite before our exact RGB probes.
    // Require visible evidence of fill, since the same cache also serves untagged widgets.
    private boolean removeNativeFill(int[] frame, int stride, Rectangle bounds, Rectangle clip){
        if(tinted == null) return false;
        int expected = 0, matches = 0, changed = 0;
        for(int i=0; i<original.length; i++){
            if(original[i] == 0 || label[i] || decoration(original[i])) continue;
            int target = frameIndex(frame, stride, bounds.x, bounds.y, i, clip);
            if(target < 0) continue;
            expected++;
            if(matchesFill(frame[target], tinted[i])){
                matches++;
                if(((frame[target]^original[i]) & RGB) != 0) changed++;
            }
        }
        if(changed == 0 || matches*4 < expected*3) return false;
        for(int i=0; i<original.length; i++){
            if(original[i] == 0 || label[i]) continue;
            int target = frameIndex(frame, stride, bounds.x, bounds.y, i, clip);
            if(target >= 0 && matchesFill(frame[target], tinted[i]))
                frame[target] = frame[target] & ~RGB | original[i] & RGB;
        }
        return true;
    }

    // Java2D can round the source and destination channels separately.
    private static boolean matchesFill(int actual, int expected){
        for(int shift=0; shift<24; shift+=8)
            if(abs((actual >>> shift & 255)-(expected >>> shift & 255)) > 1) return false;
        return true;
    }

    private boolean removeNativeTag(int[] frame, int stride, Rectangle bounds, Rectangle clip){
        int x = bounds.x, y = bounds.y;
        if(tagOutline == null || x<0 || y<0 || x+width>stride || y+height>frame.length/stride ||
            (clip != null && !clip.contains(x, y, width, height))) return false;
        int expected = 0, matched = 0;
        for(int i=0; i<tagOutline.length; i++){
            if(tagOutline[i] >>> 24 != 255 || label[i]) continue;
            expected++;
            if(((frame[(y+i/width)*stride+x+i%width]^tagOutline[i]) & RGB) == 0) matched++;
        }
        if(matched == 0 || matched*4 < expected*3) return false;
        for(int i=0; i<tagOutline.length; i++){
            if(tagOutline[i] >>> 24 != 255 || label[i]) continue;
            int target = (y+i/width)*stride+x+i%width;
            if(((frame[target]^tagOutline[i]) & RGB) != 0) continue;
            if(original[i] != 0){
                frame[target] = frame[target] & ~RGB | original[i] & RGB;
                continue;
            }
            int source = findSample(i, x, y, null, tagOutline);
            if(source >= 0) frame[target] = frame[(y+source/width)*stride+x+source%width];
        }
        return true;
    }
}
