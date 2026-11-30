package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import java.util.Arrays;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

public class BillboardPaintOrderTest
{
	@Test
	public void overlappingBillboardsSortByScreenBottom()
	{
		List<String> ordered = BillboardPaintOrder.sort(Arrays.asList(
			new BillboardPaintOrder.Entry<>("near-high", new Rectangle(20, 10, 30, 40), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 50, 100.0d, 2L),
			new BillboardPaintOrder.Entry<>("far-low", new Rectangle(25, 30, 30, 40), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 70, 140.0d, 1L)
		));

		Assert.assertEquals(Arrays.asList("near-high", "far-low"), ordered);
	}

	@Test
	public void sameTilePriorityStillKeepsGroundItemsUnderActors()
	{
		long sameTile = 1234L;
		List<String> ordered = BillboardPaintOrder.sort(Arrays.asList(
			new BillboardPaintOrder.Entry<>("actor", new Rectangle(40, 20, 24, 36), 1, sameTile, 56, 120.0d, 2L),
			new BillboardPaintOrder.Entry<>("ground", new Rectangle(42, 34, 20, 12), 0, sameTile, 46, 90.0d, 1L)
		));

		Assert.assertEquals(Arrays.asList("ground", "actor"), ordered);
	}

	@Test
	public void nonOverlappingGroupsStillSortByDepth()
	{
		List<String> ordered = BillboardPaintOrder.sort(Arrays.asList(
			new BillboardPaintOrder.Entry<>("near-left", new Rectangle(10, 20, 20, 20), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 40, 80.0d, 1L),
			new BillboardPaintOrder.Entry<>("far-right", new Rectangle(200, 20, 20, 20), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 40, 140.0d, 2L)
		));

		Assert.assertEquals(Arrays.asList("far-right", "near-left"), ordered);
	}

	@Test
	public void equallyRankedGroupsRetainRootOrderAfterMerging()
	{
		long group = BillboardPaintOrder.NO_PRIORITY_GROUP;
		List<String> ordered = BillboardPaintOrder.sort(Arrays.asList(
			new BillboardPaintOrder.Entry<>("isolated", new Rectangle(40, 0, 8, 8), 1, group, 8, 100d, 1L),
			new BillboardPaintOrder.Entry<>("bottom", new Rectangle(15, 6, 12, 13), 1, group, 19, 100d, 1L),
			new BillboardPaintOrder.Entry<>("top", new Rectangle(0, 0, 10, 12), 1, group, 12, 100d, 1L),
			new BillboardPaintOrder.Entry<>("middle", new Rectangle(8, 5, 10, 10), 1, group, 15, 100d, 1L)
		));

		Assert.assertEquals(Arrays.asList("isolated", "top", "middle", "bottom"), ordered);
	}

	@Test
	public void projectileUsesThreeDimensionalDepthBeforeScreenBottom()
	{
		List<String> ordered = BillboardPaintOrder.sort(Arrays.asList(
			new BillboardPaintOrder.Entry<>("projectile", new Rectangle(40, 20, 24, 24), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 44, 100.0d, true, 1L),
			new BillboardPaintOrder.Entry<>("npc", new Rectangle(42, 34, 24, 36), 1, BillboardPaintOrder.NO_PRIORITY_GROUP, 70, 140.0d, false, 2L)
		));

		Assert.assertEquals(Arrays.asList("npc", "projectile"), ordered);
	}
}
