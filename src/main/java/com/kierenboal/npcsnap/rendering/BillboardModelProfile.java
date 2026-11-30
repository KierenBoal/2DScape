package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.BillboardConstants;

import net.runelite.api.Model;

/**
 * Classifies models that need ground-plane billboard handling instead of the
 * ordinary vertical-plane handling.
 */
final class BillboardModelProfile
{
	private static final int MAX_LOW_PROFILE_MODEL_HEIGHT = BillboardConstants.LOCAL_TILE_SIZE / 4;
	private static final double MAX_LOW_PROFILE_VERTICAL_RATIO = 0.10d;

	private BillboardModelProfile()
	{
	}

	static boolean isLowProfile(Model model, int renderableModelHeight)
	{
		BillboardModelBounds.ActorMeasurement measurement = BillboardModelBounds.measureActor(model, false);
		return measurement.validProfile && (!measurement.supportsVerticalPlane
			|| (renderableModelHeight >= 0 && renderableModelHeight <= MAX_LOW_PROFILE_MODEL_HEIGHT));
	}

	static boolean supportsVerticalPlaneOcclusion(Model model)
	{
		return BillboardModelBounds.measureActor(model, false).supportsVerticalPlane;
	}

	static boolean supportsVerticalPlaneOcclusion(double horizontalSpan, double verticalSpan)
	{
		return verticalSpan >= Math.max(2.0d, horizontalSpan * MAX_LOW_PROFILE_VERTICAL_RATIO);
	}
}
