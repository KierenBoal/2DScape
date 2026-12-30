package com.kierenboal.npcsnap.rendering;

import java.awt.image.*;
import java.util.function.IntUnaryOperator;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class SpriteColors {
    private final int CAPE_ARTIFACT_FACE = 0xff938f8f;
    private final int NO_COLOR = -1;

    public int[] pixels(BufferedImage image){
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }

    /** Interpolate RGB only, rounding each channel to the nearest byte. */
    public int mixRgb(int first, int second, int weight){
        int rgb = 0;
        for(int shift=0; shift<24; shift+=8){
            int sum = (first >>> shift & 255)*weight + (second >>> shift & 255)*(255-weight);
            rgb |= ((sum+127)/255) << shift;
        }
        return rgb;
    }

    public int resolveFaceArgb(int face, int[] colors1, int[] colors2, int[] colors3,
        short[] unlitColors, int alpha, IntUnaryOperator override){
        int unlit = unlitColors != null && face < unlitColors.length && unlitColors[face] != -1
            ? faceRgb(Short.toUnsignedInt(unlitColors[face]), override) : NO_COLOR;
        int lit = decodedLitFaceRgb(face, colors1, colors2, colors3, override);
        int rgb = unlit == NO_COLOR ? max(0, lit) : unlit;
        if(unlit != NO_COLOR && lit != NO_COLOR && maxRgb(lit) > 2
            && colorfulness(lit) > colorfulness(unlit) + 0.03f)
            rgb = lit;
        return max(0, min(255, alpha)) << 24 | rgb;
    }

    private int decodedLitFaceRgb(int face, int[] colors1, int[] colors2, int[] colors3, IntUnaryOperator tint){
        if(!hasLighting(colors1, face) || colors3 == null || face >= colors3.length) return NO_COLOR;
        if(colors3[face] == -1) return faceRgb(colors1[face], tint);
        if(colors3[face] < 0 || !hasLighting(colors2, face)) return NO_COLOR;
        return averageRgb(faceRgb(colors1[face], tint), faceRgb(colors2[face], tint), faceRgb(colors3[face], tint));
    }

    public int overridePackedHsl(int hsl, int hue, int saturation, int luminance, int amount){
        int h = blend((hsl >>> 10) & 63, hue, amount);
        int s = blend((hsl >>> 7) & 7, saturation, amount);
        int l = blend(hsl & 127, luminance, amount);
        return ((h << 10) | (s << 7) | l) & 0xFFFF;
    }

    private int blend(int original, int replacement, int amount){
        // Match RuneLite's ModelUploader: 128-step interpolation, with -1 meaning
        // that this HSL component is left as it was.
        return replacement == -1 ? original : original + ((amount*(replacement - original)) >> 7);
    }

    public boolean isSkippedCapeArtifactFaceColor(int argb){ return argb == CAPE_ARTIFACT_FACE; }

    public boolean isInvisibleFace(int face, int[] colors3, byte[] transparencies){
        // -1 is flat shading, not hidden. RuneLite stores transparency separately:
        // unsigned 0 is opaque, while unsigned 255 has no visible opacity.
        return face >= 0
            && ((colors3 != null && face < colors3.length && colors3[face] == -2)
            || faceTransmittance(face, transparencies) == 255);
    }

    public int faceTransmittance(int face, byte[] transparencies){
        return transparencies != null && face >= 0 && face < transparencies.length
            ? Byte.toUnsignedInt(transparencies[face]) : 0;
    }

    public int faceTransmittance(int face, byte[] alpha, byte modelTransparency){
        return combineTransmittance(faceTransmittance(face, alpha), modelTransparency);
    }

    public int combineTransmittance(int faceTransparency, byte modelTransparency){
        // Match RuneLite's ModelUploader when applying the model-wide fade.
        int modelValue = Byte.toUnsignedInt(modelTransparency);
        if(modelValue == 255) return 255;
        return modelValue > 0 && faceTransparency < 253
            ? faceTransparency + (((253 - faceTransparency) * modelValue) >> 8) : faceTransparency;
    }

    public int applyLightBoost(int argb, double lightBoostPercent){
        double boost = lightBoostPercent/100d;
        int result = argb & 0xff000000;
        for(int shift=0; shift<24; shift+=8){
            int channel = argb >>> shift & 255;
            result |= min(255, (int)round(channel*boost)) << shift;
        }
        return result;
    }

    int modulateTexturePixel(int pixel, int shade, int bands){
        // Textures may supply RGB without an alpha channel. Black remains transparent.
        if(pixel != 0 && pixel >>> 24 == 0) pixel |= 0xff000000;
        int result = 0;
        for(int shift=0; shift<32; shift+=8){
            int product = (pixel >>> shift & 255)*(shade >>> shift & 255);
            result |= (product/255) << shift;
        }
        // Item icons apply their light boost and banding once, after rasterization.
        return bands == 0 ? result : NpcSnapColorBanding.snapTexturePixel(result, bands);
    }

    boolean hasLighting(int[] faceColors, int face){
        return faceColors != null && face >= 0 && face < faceColors.length && faceColors[face] >= 0;
    }

    public int averageRgb(int a, int b, int c){
        int red = ((a >>> 16) + (b >>> 16) + (c >>> 16)) / 3;
        int green = ((a >>> 8 & 255) + (b >>> 8 & 255) + (c >>> 8 & 255)) / 3;
        int blue = ((a & 255) + (b & 255) + (c & 255)) / 3;
        return red << 16 | green << 8 | blue;
    }

    private int maxRgb(int rgb){ return max(rgb >>> 16, max(rgb >>> 8 & 255, rgb & 255)); }

    private float colorfulness(int rgb){
        int max = maxRgb(rgb), min = min(rgb >>> 16, min(rgb >>> 8 & 255, rgb & 255));
        return max == 0 ? 0f : (float)(max - min) / max*(max/255f);
    }

    private int faceRgb(int hsl, IntUnaryOperator tint){
        return PackedHsl.RGB[tint.applyAsInt(hsl) & 0xffff];
    }

    private static final class PackedHsl {
        private static final int[] RGB = new int[1 << 16];
        static { java.util.Arrays.setAll(RGB, SpriteColors::packedHslToRgb); }
    }

    private int packedHslToRgb(int hsl){
        float h = (hsl >>> 10)/64f, s = (hsl >>> 7 & 7)/7f, l = (hsl & 127)/128f;
        float q = l < 0.5f ? l*(1f+s) : l+s-l*s;
        float p = 2f*l-q;
        return clamp(hueToRgb(p, q, h + 1f/3f)) << 16
            | clamp(hueToRgb(p, q, h)) << 8 | clamp(hueToRgb(p, q, h - 1f/3f));
    }

    private float hueToRgb(float p, float q, float t){
        if(t < 0) t += 1f;
        if(t > 1) t -= 1f;
        if(t < 1/6f) return p + (q - p) * 6f*t;
        if(t < 0.5f) return q;
        if(t < 2f/3f) return p + (q - p) * (2f/3f - t) * 6f;
        return p;
    }

    private int clamp(float component){ return max(0, min(255, round(component*255f))); }
}
