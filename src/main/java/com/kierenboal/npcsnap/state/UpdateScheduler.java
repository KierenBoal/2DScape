package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import net.runelite.api.DynamicObject;

@lombok.experimental.UtilityClass
public class UpdateScheduler {
    public boolean usesTileObjectAnimationCadence(Iterable<RenderablePart> parts, boolean frameLimitingEnabled){
        if(!frameLimitingEnabled || parts == null) return false;
        for(var part : parts){
            if(part != null && part.renderable instanceof DynamicObject
                && ((DynamicObject) part.renderable).getAnimation() != null)
                return true;
        }
        return false;
    }

    public double initialQualityScale(boolean hasCachedBillboard, double fullQualityScale, int nearPriorityIndex, int maxDrawsPerFrame){
        return hasCachedBillboard
            ? RenderQuality.clamp(fullQualityScale)
            : RenderQuality.seededScale(fullQualityScale, nearPriorityIndex, maxDrawsPerFrame);
    }

    public boolean allTileObjectPartsCached(Iterable<RenderablePart> parts, java.util.function.Predicate<net.runelite.api.Renderable> hasCache){
        if(parts == null || hasCache == null) return false;

        boolean sawRenderablePart = false;
        for(var part : parts){
            if(part == null || part.renderable == null) continue;

            sawRenderablePart = true;
            if(!hasCache.test(part.renderable)) return false;
        }

        return sawRenderablePart;
    }
}

