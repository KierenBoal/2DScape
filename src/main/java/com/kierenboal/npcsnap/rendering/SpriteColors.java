package com.kierenboal.npcsnap.rendering;

import java.awt.image.*;
import net.runelite.api.Model;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class SpriteColors {
    private final int CAPE_ARTIFACT_FACE = 0xff938f8f;
    private final int NO_COLOR = -1;

    public int[] pixels(BufferedImage image){
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }

    public int resolveFaceArgb(int face, int[] colors1, int[] colors2, int[] colors3,
        short[] unlitColors, int alpha, Model model){
        Model override = model != null && model.getOverrideAmount() > 0 ? model : null;
        int unlit = unlitColors != null && face < unlitColors.length && unlitColors[face] != -1
            ? faceRgb(Short.toUnsignedInt(unlitColors[face]), override) : NO_COLOR;
        int lit = decodedLitFaceRgb(face, colors1, colors2, colors3, override);
        int rgb = unlit == NO_COLOR ? max(0, lit) : unlit;
        if(unlit != NO_COLOR && lit != NO_COLOR && maxRgb(lit) > 2
            && colorfulness(lit) > colorfulness(unlit) + 0.03f)
            rgb = lit;
        return max(0, min(255, alpha)) << 24 | rgb;
    }

    private int decodedLitFaceRgb(int face, int[] colors1, int[] colors2, int[] colors3, Model model){
        if(hasFlatFaceColor(face, colors1, colors3)) return faceRgb(colors1[face], model);
        if(hasLitFaceColors(face, colors1, colors2, colors3))
            return averageRgb(faceRgb(colors1[face], model), faceRgb(colors2[face], model), faceRgb(colors3[face], model));
        return NO_COLOR;
    }

    int applyHslOverride(int hsl, Model model){
        int amount = model.getOverrideAmount();
        if(amount <= 0 || hsl < 0) return hsl;
        return overridePackedHsl(hsl, model.getOverrideHue(), model.getOverrideSaturation(),
            model.getOverrideLuminance(), amount);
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

    public int combineTransmittance(int faceTransparency, byte modelTransparency){
        // Match RuneLite's ModelUploader when applying the model-wide fade.
        int modelValue = Byte.toUnsignedInt(modelTransparency);
        if(modelValue == 255) return 255;
        return modelValue > 0 && faceTransparency < 253
            ? faceTransparency + (((253 - faceTransparency) * modelValue) >> 8) : faceTransparency;
    }

    public int applyLightBoost(int argb, double lightBoostPercent){
        double boost = lightBoostPercent/100d;
        int red = min(255, (int)round((argb >>> 16 & 255) * boost));
        int green = min(255, (int)round((argb >>> 8 & 255) * boost));
        int blue = min(255, (int)round((argb & 255) * boost));
        return (argb & 0xff000000) | red << 16 | green << 8 | blue;
    }

    int modulateTexturePixel(int samplePixel, int shade, int bands){
        int sampleAlpha = (samplePixel >>> 24) & 0xFF;
        if(sampleAlpha == 0 && (samplePixel & 0xFFFFFF) != 0) sampleAlpha = 0xFF;

        int alpha = (sampleAlpha*(shade >>> 24)) / 255;
        int red = ((samplePixel >>> 16 & 255) * (shade >>> 16 & 255)) / 255;
        int green = ((samplePixel >>> 8 & 255) * (shade >>> 8 & 255)) / 255;
        int blue = ((samplePixel & 255) * (shade & 255)) / 255;
        int modulatedPixel = (alpha << 24) | (red << 16) | (green << 8) | blue;
        return NpcSnapColorBanding.snapTexturePixel(modulatedPixel, bands);
    }

    private boolean hasLitFaceColors(int face, int[] colors1, int[] colors2, int[] colors3){
        return hasLighting(colors1, face)
            && hasLighting(colors2, face)
            && hasLighting(colors3, face);
    }

    private boolean hasLighting(int[] faceColors, int face){
        return faceColors != null && face < faceColors.length && faceColors[face] >= 0;
    }

    private boolean hasFlatFaceColor(int face, int[] colors1, int[] colors3){
        return hasLighting(colors1, face)
            && colors3 != null
            && face < colors3.length
            && colors3[face] == -1;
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

    private int faceRgb(int packedHsl, Model model){
        int hsl = model != null ? applyHslOverride(packedHsl, model) : packedHsl;
        return PackedHsl.RGB[hsl & 0xffff];
    }

    private static final class PackedHsl {
        private static final int[] RGB = buildRgb();

        private static int[] buildRgb(){
            int[] colors = new int[1 << 16];
            for(int hsl=0; hsl<colors.length; hsl++) colors[hsl] = packedHslToRgb(hsl);
            return colors;
        }
    }

    private int packedHslToRgb(int hsl){
        int hue = (hsl >> 10) & 0x3F;
        int saturation = (hsl >> 7) & 0x07;
        int lightness = hsl & 0x7F;
        float h = hue/64f, s = saturation/7f;
        float l = lightness/128f;

        float r, g, b;

        if(s == 0){
            r = l;
            g = l;
            b = l;
        } else {
            float q = l < 0.5f ? l*(1f + s) : l + s - l*s;
            float p = 2f*l - q;
            r = hueToRgb(p, q, h + 1f/3f);
            g = hueToRgb(p, q, h);
            b = hueToRgb(p, q, h - 1f/3f);
        }

        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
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
