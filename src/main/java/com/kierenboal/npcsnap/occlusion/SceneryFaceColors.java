package com.kierenboal.npcsnap.occlusion;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.rendering.SpriteColors;
import java.util.Arrays;

/** Scene colours must use renderer lighting, not the sprite's artistic colour picker. */
final class SceneryFaceColors {
    private final int[] palette = new int[65536];
    private double brightness = 0.8;

    void brightness(double value){
        double next = Double.isFinite(value) && value > 0 ? value : 0.8;
        if(next != brightness){
            brightness = next;
            Arrays.fill(palette, 0);
        }
    }

    int faceTintRgb(int face, int[] first, int[] second, int[] third, short[] unlit,
        int hue, int saturation, int luminance, int amount){
        boolean a = hasColor(first, face), b = hasColor(second, face), c = hasColor(third, face);
        if(a && b && c)
            return SpriteColors.averageRgb(tintedRgb(first[face], hue, saturation, luminance, amount),
                tintedRgb(second[face], hue, saturation, luminance, amount),
                tintedRgb(third[face], hue, saturation, luminance, amount));

        // A partial face prefers the first color, then the third, then the second.
        int hsl;
        if(a || b || c) hsl = a ? first[face] : c ? third[face] : second[face];
        else if(unlit != null && face >= 0 && face < unlit.length && unlit[face] != -1)
            hsl = Short.toUnsignedInt(unlit[face]);
        else return 0xffffff;
        return tintedRgb(hsl, hue, saturation, luminance, amount);
    }

    private int tintedRgb(int hsl, int hue, int saturation, int luminance, int amount){
        return rgb(amount > 0 ? SpriteColors.overridePackedHsl(hsl, hue, saturation, luminance, amount) : hsl);
    }

    int rgb(int packedHsl){
        int hsl = packedHsl & 0xFFFF;
        if(palette[hsl] != 0) return palette[hsl] & 0xFFFFFF;
        // Same bin centres and gamma as RuneLite GPU's hsl_to_rgb.glsl.
        double hue = ((hsl >>> 10) + 0.5) / 64d;
        double saturation = (((hsl >>> 7) & 7) + 0.5) / 8d;
        double lightness = (hsl & 127) / 128d;
        int rgb = (hslChannel(hue, saturation, lightness, 0) << 16)
            | (hslChannel(hue, saturation, lightness, 8) << 8)
            | hslChannel(hue, saturation, lightness, 4);
        palette[hsl] = 0x01000000 | rgb;
        return rgb;
    }

    private int hslChannel(double hue, double saturation, double lightness, int offset){
        double phase = (offset + hue*12d) % 12d;
        double amplitude = saturation*min(lightness, 1d - lightness);
        double value = lightness - amplitude*max(-1d, min(1d, min(phase - 3d, 9d - phase)));
        return max(0, min(255, (int)round(255d*pow(value, brightness))));
    }

    private static boolean hasColor(int[] colors, int face){
        return colors != null && face >= 0 && face < colors.length && colors[face] >= 0;
    }
}
