package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.BillboardConstants;

import net.runelite.api.Model;

/**
 * Classifies models that need ground-plane billboard handling instead of the
 * ordinary vertical-plane handling.
 */
@lombok.experimental.UtilityClass
class ModelProfile {
    private final int MAX_LOW_PROFILE_MODEL_HEIGHT = BillboardConstants.LOCAL_TILE_SIZE/4;
    private final double MAX_LOW_PROFILE_VERTICAL_RATIO = 0.10;

    boolean isLowProfile(Model model, int renderableModelHeight){
        return lowProfile(ModelBounds.measureActor(model, false), renderableModelHeight);
    }

    boolean lowProfile(ModelBounds.ActorMeasurement measurement, int renderableModelHeight){
        return measurement.validProfile && (!measurement.supportsVerticalPlane
            || (renderableModelHeight >= 0 && renderableModelHeight <= MAX_LOW_PROFILE_MODEL_HEIGHT));
    }

    boolean supportsVerticalPlaneOcclusion(Model model){
        return ModelBounds.measureActor(model, false).supportsVerticalPlane;
    }

    boolean supportsVerticalPlaneOcclusion(double horizontalSpan, double verticalSpan){
        return verticalSpan >= Math.max(2d, horizontalSpan*MAX_LOW_PROFILE_VERTICAL_RATIO);
    }
}
