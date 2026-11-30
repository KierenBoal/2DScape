package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.occlusion.BillboardOcclusionMask.Occluder;
import java.awt.Rectangle;
import java.util.Collection;
import java.util.List;

public final class MaskFixture
{
	private MaskFixture()
	{
	}

	public static void prepare(BillboardOcclusionMask mask, List<Occluder> occluders, BillboardOcclusionQuality quality,
		int x, int y, int w, int h)
	{
		prepare(mask, occluders, quality, x, y, w, h, null, null);
	}

	public static void prepare(BillboardOcclusionMask mask, List<Occluder> occluders, BillboardOcclusionQuality quality,
		int x, int y, int w, int h, Rectangle interest)
	{
		prepare(mask, occluders, quality, x, y, w, h, interest, null);
	}

	public static void prepare(BillboardOcclusionMask mask, List<Occluder> occluders, BillboardOcclusionQuality quality,
		int x, int y, int w, int h, Rectangle interest, Collection<Rectangle> activeRegions)
	{
		Rectangle clip = new Rectangle(x, y, Math.max(0, w), Math.max(0, h));
		if (interest != null) clip = clip.intersection(interest);
		BillboardOcclusionRegions fallbackRegions = new BillboardOcclusionRegions();
		if (activeRegions == null || activeRegions.isEmpty())
		{
			fallbackRegions.add(clip, clip);
		}
		else
		{
			for (Rectangle region : activeRegions)
			{
				if (region != null) fallbackRegions.add(region, clip);
			}
		}
		mask.prepare(occluders, quality, clip, fallbackRegions, false);
	}
}
