package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class RenderQuality {
    public final double MIN_RENDER_QUALITY = 0.01;

    public double fromPercent(double qualityPercent){ return clamp(qualityPercent/100d); }

    public double clamp(double quality){ return max(MIN_RENDER_QUALITY, min(1d, quality)); }

    public int key(double quality){ return (int)round(clamp(quality) * 10_000.0d); }

    public int rasterSafePadding(int sourcePadding, double quality){
        if(sourcePadding <= 0) return 0;

        return max(sourcePadding, (int)ceil(sourcePadding/clamp(quality)));
    }

    public double seededScale(double fullQualityScale, int nearPriorityIndex, int maxUpdatesPerFrame){
        int updatesPerFrame = max(1, maxUpdatesPerFrame);
        int maxBootstrapEntries = updatesPerFrame*3;
        int clampedPriorityIndex = min(max(0, nearPriorityIndex), max(0, maxBootstrapEntries-1));
        int qualityTier = clampedPriorityIndex/updatesPerFrame;
        double seededQualityScale = clamp(fullQualityScale);
        for(int i=0; i<qualityTier; i++) seededQualityScale *= 0.5;

        return clamp(seededQualityScale);
    }
}
