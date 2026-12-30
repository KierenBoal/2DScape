package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import net.runelite.api.DynamicObject;

@lombok.experimental.UtilityClass
public class UpdateScheduler {
    public boolean usesTileObjectAnimationCadence(Iterable<RenderablePart> parts, boolean limited){
        if(!limited || parts == null) return false;
        for(var part : parts){
            if(part != null && part.renderable instanceof DynamicObject
                && ((DynamicObject) part.renderable).getAnimation() != null)
                return true;
        }
        // Avoid fetching mutable models at all if an animation already sets the cadence.
        for(var part : parts){
            var model = part == null ? null : RenderablePart.model(part.renderable);
            if(model != null && model.getFaceTextures() != null) return true;
        }
        return false;
    }

    public double initialQualityScale(boolean cached, double fullQualityScale, int rank, int maxDrawsPerFrame){
        return cached
            ? RenderQuality.clamp(fullQualityScale)
            : RenderQuality.seededScale(fullQualityScale, rank, maxDrawsPerFrame);
    }

    public boolean allTileObjectPartsCached(Iterable<RenderablePart> parts, java.util.function.Predicate<net.runelite.api.Renderable> hasCache){
        if(parts == null || hasCache == null) return false;

        boolean found = false;
        for(var part : parts){
            if(part == null || part.renderable == null) continue;

            found = true;
            if(!hasCache.test(part.renderable)) return false;
        }

        return found;
    }
}

