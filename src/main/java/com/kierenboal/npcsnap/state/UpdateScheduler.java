package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import net.runelite.api.DynamicObject;

public final class UpdateScheduler
{
	private UpdateScheduler()
	{
	}

	public static boolean usesTileObjectAnimationCadence(Iterable<RenderablePart> parts, boolean frameLimitingEnabled)
	{
		if (!frameLimitingEnabled || parts == null)
		{
			return false;
		}
		for (RenderablePart part : parts)
		{
			if (part != null && part.renderable instanceof DynamicObject
				&& ((DynamicObject) part.renderable).getAnimation() != null)
			{
				return true;
			}
		}
		return false;
	}

	public static double initialQualityScale(boolean hasCachedBillboard, double fullQualityScale, int nearPriorityIndex, int maxDrawsPerFrame)
	{
		return hasCachedBillboard
			? RenderQuality.clamp(fullQualityScale)
			: RenderQuality.seededScale(fullQualityScale, nearPriorityIndex, maxDrawsPerFrame);
	}

	public static boolean allTileObjectPartsCached(Iterable<RenderablePart> parts, java.util.function.Predicate<net.runelite.api.Renderable> hasCache)
	{
		if (parts == null || hasCache == null)
		{
			return false;
		}

		boolean sawRenderablePart = false;
		for (RenderablePart part : parts)
		{
			if (part == null || part.renderable == null)
			{
				continue;
			}

			sawRenderablePart = true;
			if (!hasCache.test(part.renderable))
			{
				return false;
			}
		}

		return sawRenderablePart;
	}
}

