package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import java.awt.Color;

@lombok.experimental.UtilityClass
public class NpcSnapColorBanding {
    public int snapRgb(int red, int green, int blue, int bands){
        // Keep the same operation order as Color.RGBtoHSB without a per-pixel array.
        int max = max(red, max(green, blue)), min = min(red, min(green, blue));
        float saturation = max == 0 ? 0f : (float)(max - min) / max;
        float hue = 0f;
        if(saturation != 0){
            float redPart = (float)(max - red) / (max - min);
            float greenPart = (float)(max - green) / (max - min);
            float bluePart = (float)(max - blue) / (max - min);
            if(red == max) hue = bluePart - greenPart;
            else if(green == max) hue = 2f + redPart - bluePart;
            else hue = 4f + greenPart - redPart;
            hue /= 6f;
            if(hue < 0) hue += 1f;
        }
        float brightness = snapBrightness(max/255f, bands);

        return Color.HSBtoRGB(hue, clamp01(saturation*1.15f), brightness) & 0xFFFFFF;
    }

    public int snapFacePixel(int argb, int bands){
        return (argb >>> 24) == 0 ? argb : snapTexturePixel(argb, bands);
    }

    public int snapTexturePixel(int pixel, int bands){
        int alpha = (pixel >>> 24) & 0xFF;
        int red = (pixel >> 16) & 0xFF;
        int green = (pixel >> 8) & 0xFF;
        int blue = pixel & 0xFF;
        int snapped = snapRgb(red, green, blue, bands);

        if(alpha == 0) return snapped;

        return (alpha << 24) | snapped;
    }

    private float snapBrightness(float brightness, int colorBands){
        int bands = max(1, colorBands);
        float minimum = 0.1f, maximum = 0.9f;
        float compressed = minimum + clamp01(brightness) * (maximum - minimum);

        if(bands == 1) return (minimum + maximum) * 0.5f;

        float normalized = (compressed - minimum) / (maximum - minimum);
        float snapped = round(normalized*(bands-1)) / (float)(bands-1);
        return minimum + snapped*(maximum - minimum);
    }

    private float clamp01(float value){ return max(0f, min(1f, value)); }
}
