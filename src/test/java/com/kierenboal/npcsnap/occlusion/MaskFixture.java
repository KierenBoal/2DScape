package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.occlusion.OcclusionMask.Occluder;
import java.awt.Rectangle;
import java.util.Collection;
import java.util.List;
import net.runelite.api.TileObject;

public final class MaskFixture
{
	private MaskFixture()
	{
	}

	static SampleDebug debugAt(OcclusionMask mask, int x, int y, TileObject ignored, SupportingFootprint ground)
	{
		SampleDebug sample = new SampleDebug();
		if (!mask.visitPixel(x, y, ignored, ground, (id, depth, source, terrain, excluded) ->
		{
			if (ground != null && ground.contains(terrain)) sample.supportingGroundExcluded = true;
			if (excluded) return;
			// Keep the first nearest terrain face, but break source ties by insertion order.
			if (depth < sample.depth) sample.terrain = terrain;
			if (depth < sample.depth || depth == sample.depth && id < sample.winner)
			{
				sample.depth = depth;
				sample.source = source;
				sample.winner = id;
			}
		})) sample.depth = Float.NaN;
		return sample;
	}

	static final class SampleDebug
	{
		private int winner = Integer.MAX_VALUE;
		float depth = Float.POSITIVE_INFINITY;
		String source;
		TerrainSurface terrain;
		boolean supportingGroundExcluded;
	}

	public static void prepare(OcclusionMask mask, List<Occluder> occluders, OcclusionQuality quality,
		int x, int y, int w, int h)
	{
		prepare(mask, occluders, quality, x, y, w, h, null, null);
	}

	public static void prepare(OcclusionMask mask, List<Occluder> occluders, OcclusionQuality quality,
		int x, int y, int w, int h, Rectangle interest)
	{
		prepare(mask, occluders, quality, x, y, w, h, interest, null);
	}

	public static void prepare(OcclusionMask mask, List<Occluder> occluders, OcclusionQuality quality,
		int x, int y, int w, int h, Rectangle interest, Collection<Rectangle> activeRegions)
	{
		Rectangle clip = new Rectangle(x, y, Math.max(0, w), Math.max(0, h));
		if (interest != null) clip = clip.intersection(interest);
		OcclusionRegions fallbackRegions = new OcclusionRegions();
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

	static Occluder triangle(int x0, int y0, float depth0, int x1, int y1, float depth1, int x2, int y2, float depth2,
		String source, int transmittance, int tintRgb, TileObject owner)
	{
		if (!Float.isFinite(depth0) || !Float.isFinite(depth1) || !Float.isFinite(depth2))
		{
			return null;
		}

		Occluder occluder = new Occluder();
		occluder.setTriangle(x0, y0, depth0, x1, y1, depth1, x2, y2, depth2, source, transmittance, tintRgb, owner, 0, null, false);
		return occluder;
	}

	static void addInterest(WorldOcclusionCollector collector, Rectangle bounds, Rectangle viewport)
	{
		collector.interest().add(OcclusionRegions.expanded(bounds, collector.occlusionInterestMargin()), viewport);
	}
}
