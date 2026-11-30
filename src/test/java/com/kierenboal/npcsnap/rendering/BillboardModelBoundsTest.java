package com.kierenboal.npcsnap.rendering;

import net.runelite.api.AABB;
import net.runelite.api.Model;
import org.junit.Test;
import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class BillboardModelBoundsTest
{
	@Test
	public void resizeComparesBothBoxAndHullAgainstCapturedModel()
	{
		BillboardModelBounds captured = BillboardModelBounds.sample(model(50, 50, true), false);
		assertFalse(BillboardModelBounds.sample(model(55, 55, true), false).exceeds(captured, 10));
		assertTrue(BillboardModelBounds.sample(model(70, 50, true), false).exceeds(captured, 10));
		assertTrue(BillboardModelBounds.sample(model(50, 70, true), false).exceeds(captured, 10));
		assertTrue(BillboardModelBounds.sample(model(70, 50, false), false).exceeds(captured, 10));
		assertNull(BillboardModelBounds.sample(null, false));
	}

	private static Model model(int hullHalfWidth, int boxHalfWidth, boolean withBox)
	{
		AABB box = proxy(AABB.class, method("getExtremeX", boxHalfWidth), method("getExtremeY", 50),
			method("getExtremeZ", 10), method("getCenterY", -50));
		return proxy(Model.class, method("getVerticesCount", 4),
			method("getVerticesX", new float[] { -hullHalfWidth, hullHalfWidth, hullHalfWidth, -hullHalfWidth }),
			method("getVerticesY", new float[] { -100, -100, 0, 0 }),
			method("getVerticesZ", new float[4]), method("getAABB", withBox ? box : null));
	}
}
