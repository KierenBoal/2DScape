package com.kierenboal.npcsnap.rendering;

import java.util.Arrays;

import static java.lang.Math.*;

/** Lazy conversion of lit game HSL using the client's current brightness. */
public final class GamePalette {
    private final int[] palette = new int[65536];
    private double brightness = 0.8;

    public boolean brightness(double value){
        double next = Double.isFinite(value) && value > 0 ? value : 0.8;
        if(next != brightness){
            brightness = next;
            Arrays.fill(palette, 0);
            return true;
        }
        return false;
    }

    /** Use renderer lighting for scenery. Average smooth faces after gamma correction. */
    public int sceneRgb(int face, ModelFaces mesh, int texture){
        int[] a = mesh.colors1, b = mesh.colors2, c = mesh.colors3;
        var tint = mesh.tint(texture);
        boolean first = SpriteColors.hasLighting(a, face), second = SpriteColors.hasLighting(b, face);
        boolean third = SpriteColors.hasLighting(c, face);
        if(first && second && third)
            return SpriteColors.averageRgb(rgb(tint.applyAsInt(a[face])), rgb(tint.applyAsInt(b[face])), rgb(tint.applyAsInt(c[face])));

        // Partial faces prefer first, third, second, then unlit.
        if(first || second || third) return rgb(tint.applyAsInt(first ? a[face] : third ? c[face] : b[face]));
        short[] unlit = mesh.unlit;
        return unlit != null && face >= 0 && face < unlit.length && unlit[face] != -1
            ? rgb(tint.applyAsInt(Short.toUnsignedInt(unlit[face]))) : 0xffffff;
    }

    public int rgb(int packedHsl){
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
}
