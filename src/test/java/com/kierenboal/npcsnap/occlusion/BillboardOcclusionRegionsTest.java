package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.BillboardDrawGeometry;
import com.kierenboal.npcsnap.rendering.BillboardRenderResult;
import com.kierenboal.npcsnap.rendering.PreparedBillboardDraw;
import java.awt.Rectangle;
import org.junit.Test;

import static org.junit.Assert.*;

public class BillboardOcclusionRegionsTest
{
	@Test
	public void detachedShadowKeepsTraceWhenBodyLeavesViewport()
	{
		Rectangle body = new Rectangle(10, 8, 8, 8);
		Rectangle shadow = new Rectangle(60, 8, 16, 8);
		PreparedBillboardDraw draw = new PreparedBillboardDraw(null, new BillboardRenderResult(BillboardDrawGeometry.rectangular(body), null, body), 1, null);
		draw.highlightWidth = 2;
		draw.shadow = new BillboardRenderResult(BillboardDrawGeometry.rectangular(shadow), null, shadow);
		BillboardOcclusionRegions regions = new BillboardOcclusionRegions();
		for (int cameraX : new int[]{0, 20, 40, 60, 80})
		{
			regions.clear();
			Rectangle viewport = new Rectangle(cameraX, 0, 50, 24);
			assertEquals(cameraX < 80, regions.addDraw(draw, viewport, 1));
			assertEquals(viewport.contains(7, 8), regions.contains(7, 8));
			assertEquals(viewport.contains(60, 8), regions.contains(60, 8));
			assertFalse(regions.contains(40, 8));
		}
	}

	@Test
	public void indexedCoverageMatchesClippedRectanglesIncludingGaps()
	{
		BillboardOcclusionRegions regions = new BillboardOcclusionRegions();
		Rectangle viewport = new Rectangle(100, 200, 73, 14);
		assertTrue(regions.add(new Rectangle(95, 204, 12, 10), viewport));
		assertTrue(regions.add(new Rectangle(105, 211, 5, 6), viewport));
		assertTrue(regions.add(new Rectangle(163, 198, 15, 3), viewport));
		assertFalse(regions.add(new Rectangle(100, 214, 4, 8), viewport));
		assertEquals(viewport, regions.bounds());

		for (int y = 199; y <= 214; y++)
		{
			for (int x = 99; x <= 173; x++)
			{
				Rectangle pixel = new Rectangle(x, y, 1, 1);
				boolean expected = regions.rectangles().stream().anyMatch(r -> r.intersects(pixel));
				assertEquals(pixel.toString(), expected, regions.contains(x, y));
				if (viewport.contains(x, y))
				{
					int width = Math.min(16, viewport.x + viewport.width - x);
					int bits = 0;
					for (int bit = 0; bit < width; bit++)
						if (regions.contains(x + bit, y)) bits |= 1 << bit;
					assertEquals(pixel.toString(), bits, regions.rowBits(x, y, width));
				}
				for (int size : new int[] {0, 1, 4, 15})
				{
					Rectangle query = new Rectangle(x, y, size, size);
					assertEquals(query.toString(), regions.rectangles().stream().anyMatch(r -> r.intersects(query)),
						regions.intersects(query));
				}
			}
		}
		regions.clear();
		assertNull(regions.bounds());
		assertFalse(regions.contains(164, 200));
	}

	@Test
	public void crossingTheDirectIntersectionLimitPreservesGaps()
	{
		BillboardOcclusionRegions regions = new BillboardOcclusionRegions();
		Rectangle viewport = new Rectangle(200, 100, 160, 140);
		for (int i = 0; i < 10; i++)
		{
			regions.add(new Rectangle(200 + i * 16, 110, 8, 120), viewport);
			assertFalse(regions.intersects(new Rectangle(209, 109, 6, 122)));
			assertTrue(regions.intersects(new Rectangle(207, 229, 9, 11)));
		}
	}
}
