// Bicubic sampling adapted from RuneLite. See upscale-notices.txt.
package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.RenderUpscale;
import java.awt.image.BufferedImage;
import java.io.InterruptedIOException;

import static java.lang.Math.*;

/** Samples at continuous source coordinates, with texel centers at i + 0.5. */
public final class SpriteSampler {
    private final int[] pixels;
    private final int width, height;
    private final RenderUpscale mode;
    private final double scaleX, scaleY;
    private final XbrSampler xbr;
    private final ColorSum sum = new ColorSum();

    public SpriteSampler(int[] pixels, int width, int height, RenderUpscale mode, double scaleX, double scaleY){
        this.pixels = pixels;
        this.width = width;
        this.height = height;
        this.mode = mode;
        this.scaleX = max(1, scaleX);
        this.scaleY = max(1, scaleY);
        xbr = mode == RenderUpscale.XBR ? new XbrSampler(this, ceil(this.scaleX)) : null;
    }

    public static BufferedImage upscale(BufferedImage source, RenderUpscale mode, int factor) throws InterruptedIOException {
        if(factor == 1) return source;
        int width = source.getWidth(), height = source.getHeight();
        int[] original = source.getRGB(0,0, width, height, null, 0, width);
        // Integer-aligned output centers never straddle a Hybrid transition.
        RenderUpscale filter = mode == RenderUpscale.HYBRID ? RenderUpscale.NEAREST_NEIGHBOR : mode;
        var sampler = new SpriteSampler(original, width, height, filter, factor, factor);
        int outputWidth = multiplyExact(width, factor), outputHeight = multiplyExact(height, factor);
        var output = new BufferedImage(outputWidth, outputHeight, BufferedImage.TYPE_INT_ARGB);
        int[] destination = SpriteColors.pixels(output);
        for(int y=0; y<outputHeight; y++){
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Export cancelled");
            double sourceY = (y + 0.5) / factor;
            for(int x=0; x<outputWidth; x++)
                destination[y*outputWidth + x] = sampler.sample((x + 0.5) / factor, sourceY);
        }
        return output;
    }

    public int sample(double x, double y){
        switch(mode){
            case XBR: return xbr.sample(x, y);
            case BICUBIC_MITCHELL:
            case BICUBIC_CATMULL_ROM: return cubic(x - 0.5, y - 0.5);
            case HYBRID: return bilinear(hybrid(x, scaleX), hybrid(y, scaleY));
            case BILINEAR: return bilinear(x - 0.5, y - 0.5);
            default: return texel((int)x, (int)y);
        }
    }

    // Preserve each texel's interior and limit blending to its screen-pixel boundary.
    // https://colececil.dev/blog/2017/scaling-pixel-art-without-destroying-it/
    private static double hybrid(double coordinate, double scale){
        double texel = floor(coordinate);
        double fraction = coordinate - texel;
        return texel + min(fraction*scale, 0.5) - min((1 - fraction) * scale, 0.5);
    }

    int blend(int first, int second, double weight){
        sum.clear();
        sum.add(first, 1 - weight);
        sum.add(second, weight);
        return sum.color(1, false);
    }

    private int bilinear(double x, double y){
        int left = (int)floor(x), top = (int)floor(y);
        double dx = x - left, dy = y - top;
        int a = texel(left, top), b = texel(left+1, top);
        int c = texel(left, top+1), d = texel(left+1, top+1);
        if((dx == 0 && dy == 0) || (a == b && a == c && a == d)) return a;
        sum.clear();
        sum.add(a, (1 - dx) * (1 - dy));
        sum.add(b, dx*(1 - dy));
        sum.add(c, (1 - dx) * dy);
        sum.add(d, dx*dy);
        return sum.color(1, false);
    }

    private int cubic(double x, double y){
        int left = (int)floor(x), top = (int)floor(y);
        boolean catmullRom = mode == RenderUpscale.BICUBIC_CATMULL_ROM;
        double total = 0;
        sum.clear();
        for(int row=top-1; row <= top+2; row++){
            for(int column=left-1; column <= left+2; column++){
                double dx = x - column, dy = y - row;
                double weight = cubicWeight(sqrt(dx*dx + dy*dy), catmullRom);
                total += weight;
                sum.add(texel(column, row), weight);
            }
        }
        return sum.color(total, catmullRom);
    }

    // Mitchell–Netravali kernel. Mitchell uses B = C = 1/3, Catmull-Rom uses B = 0, C = 1/2.
    private static double cubicWeight(double distance, boolean catmullRom){
        if(distance >= 2) return 0;
        if(catmullRom){
            return distance < 1 ? 1 + distance*distance*(1.5*distance - 2.5)
                : (2 - distance) * (2 - distance) * (0.5 - 0.5*distance);
        }
        return distance < 1 ? 8.0/9 + distance*distance*(7.0/6*distance-2)
            : (2 - distance) * (2 - distance) * (4.0/9 - 7.0/18*distance);
    }

    int texel(int x, int y){ return pixels[max(0, min(height-1, y)) * width + max(0, min(width-1, x))]; }

    /** Interpolate premultiplied channels so hidden RGB cannot create fringes. */
    private static final class ColorSum {
        private final double[] channels = new double[4];
        private final double[] minimum = new double[4];
        private final double[] maximum = new double[4];

        void clear(){
            for(int i=0; i<channels.length; i++){
                channels[i] = 0;
                minimum[i] = 255;
                maximum[i] = 0;
            }
        }

        void add(int color, double weight){
            int alpha = color >>> 24;
            double opacity = alpha/255.0;
            add(0, alpha, weight);
            for(int i=1; i<4; i++) add(i, (color >>> (24-8*i) & 255)*opacity, weight);
        }

        private void add(int channel, double value, double weight){
            channels[channel] += value*weight;
            minimum[channel] = min(minimum[channel], value);
            maximum[channel] = max(maximum[channel], value);
        }

        int color(double weight, boolean antiRinging){
            double alpha = channel(0, weight, antiRinging);
            int a = component(alpha);
            if(a == 0) return 0;
            double unpremultiply = 255/alpha;
            int result = a;
            for(int i=1; i<4; i++) result = result << 8 | component(channel(i, weight, antiRinging)*unpremultiply);
            return result;
        }

        private double channel(int index, double weight, boolean antiRinging){
            double value = channels[index] / weight;
            return antiRinging ? value*0.1 + 0.9*max(minimum[index], min(maximum[index], value)) : value;
        }

        private static int component(double value){ return (int)round(max(0, min(255, value))); }
    }
}
