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
        return (pixel & 0xff000000) | snapRgb(pixel >>> 16 & 255, pixel >>> 8 & 255, pixel & 255, bands);
    }

    private float snapBrightness(float brightness, int colorBands){
        if(colorBands <= 1) return 0.5f;
        int steps = colorBands-1;
        float minimum = 0.1f, maximum = 0.9f;
        float compressed = minimum + clamp01(brightness) * (maximum - minimum);

        float normalized = (compressed - minimum) / (maximum - minimum);
        float snapped = round(normalized*steps) / (float)steps;
        return minimum + snapped*(maximum - minimum);
    }

    private float clamp01(float value){ return max(0f, min(1f, value)); }
}
