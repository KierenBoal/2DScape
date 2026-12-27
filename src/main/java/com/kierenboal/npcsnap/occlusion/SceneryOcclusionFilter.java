package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.BillboardConstants;

import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class SceneryOcclusionFilter {
    public final int MIN_SCENERY_MODEL_HEIGHT = BillboardConstants.LOCAL_TILE_SIZE;

    public boolean isOccluder(TileObject object){
        if(object instanceof WallObject) return true;
        if(object instanceof DecorativeObject){
            var decoration = (DecorativeObject) object;
            return decoration.getRenderable() != null || decoration.getRenderable2() != null;
        }

        if(!(object instanceof GameObject)) return false;

        var entity = ((GameObject) object).getRenderable();
        // DynamicObject's cached renderable height is not authoritative: scene
        // animation updates can reset it even while the rendered model is tall.
        // Let the captured geometry's bounds/faces decide animated coverage.
        return entity instanceof DynamicObject
            || (entity != null && entity.getModelHeight() >= MIN_SCENERY_MODEL_HEIGHT);
    }
}
