package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.Assert;
import org.junit.Test;

public class BillboardPaintOrderTest
{
	@Test
	public void overlappingBillboardsSortByScreenBottom()
	{
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("near-high", new Rectangle(20, 10, 30, 40), 1, PaintOrder.NO_PRIORITY_GROUP, 50, 100.0d, false, 2L),
			new PaintOrder.Entry<>("far-low", new Rectangle(25, 30, 30, 40), 1, PaintOrder.NO_PRIORITY_GROUP, 70, 140.0d, false, 1L)
		));

		Assert.assertEquals(Arrays.asList("near-high", "far-low"), ordered);
	}

	@Test
	public void groundItemsMoveBehindSameTileActorsWithoutSwappingActors()
	{
		long sameTile = 1234L;
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("actor", new Rectangle(40, 20, 24, 36), 1, sameTile, 56, 120.0d, false, 2L),
			new PaintOrder.Entry<>("other actor", new Rectangle(40, 25, 24, 36), 1, sameTile + 1, 61, 110.0d, false, 3L),
			new PaintOrder.Entry<>("ground", new Rectangle(42, 54, 20, 12), 0, sameTile, 66, 90.0d, false, 1L)
		));

		Assert.assertEquals(Arrays.asList("ground", "actor", "other actor"), ordered);
	}

	@Test
	public void sameTileEffectsStayAboveActorsWithoutSwappingActors()
	{
		long tile = 1234L;
		long otherTile = tile + 1;
		Rectangle bounds = new Rectangle(40, 20, 24, 50);
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("effect", bounds, 2, tile, 45, 100, false, 1),
			new PaintOrder.Entry<>("far actor", bounds, 1, tile, 50, 100, false, 2),
			new PaintOrder.Entry<>("other actor", bounds, 1, otherTile, 55, 100, false, 3),
			new PaintOrder.Entry<>("near actor", bounds, 1, tile, 60, 100, false, 4),
			new PaintOrder.Entry<>("item", bounds, 0, tile, 65, 100, false, 5)
		));

		Assert.assertEquals(Arrays.asList("item", "far actor", "other actor", "near actor", "effect"), ordered);
	}

	@Test
	public void nonOverlappingGroupsStillSortByDepth()
	{
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("near-left", new Rectangle(10, 20, 20, 20), 1, PaintOrder.NO_PRIORITY_GROUP, 40, 80.0d, false, 1L),
			new PaintOrder.Entry<>("far-right", new Rectangle(200, 20, 20, 20), 1, PaintOrder.NO_PRIORITY_GROUP, 40, 140.0d, false, 2L)
		));

		Assert.assertEquals(Arrays.asList("far-right", "near-left"), ordered);
	}

	@Test
	public void equallyRankedGroupsRetainRootOrderAfterMerging()
	{
		long group = PaintOrder.NO_PRIORITY_GROUP;
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("isolated", new Rectangle(40, 0, 8, 8), 1, group, 8, 100d, false, 1L),
			new PaintOrder.Entry<>("bottom", new Rectangle(15, 6, 12, 13), 1, group, 19, 100d, false, 1L),
			new PaintOrder.Entry<>("top", new Rectangle(0, 0, 10, 12), 1, group, 12, 100d, false, 1L),
			new PaintOrder.Entry<>("middle", new Rectangle(8, 5, 10, 10), 1, group, 15, 100d, false, 1L)
		));

		Assert.assertEquals(Arrays.asList("isolated", "top", "middle", "bottom"), ordered);
	}

	@Test
	public void projectileUsesThreeDimensionalDepthBeforeScreenBottom()
	{
		List<String> ordered = PaintOrder.sort(Arrays.asList(
			new PaintOrder.Entry<>("near projectile", new Rectangle(40, 20, 24, 24), 1, PaintOrder.NO_PRIORITY_GROUP, 44, 100.0d, true, 1L),
			new PaintOrder.Entry<>("npc", new Rectangle(42, 34, 24, 36), 1, PaintOrder.NO_PRIORITY_GROUP, 70, 140.0d, false, 2L),
			new PaintOrder.Entry<>("far projectile", new Rectangle(40, 50, 24, 24), 1, PaintOrder.NO_PRIORITY_GROUP, 74, 180.0d, true, 3L)
		));

		Assert.assertEquals(Arrays.asList("far projectile", "npc", "near projectile"), ordered);
	}

	@Test
	public void overlappingCrowdKeepsActorAndProjectileOrderAcrossInputPermutations()
	{
		Random random = new Random(4);
		List<PaintOrder.Entry<Integer>> entries = new ArrayList<>();
		List<Integer> actors = new ArrayList<>();
		List<Integer> projectiles = new ArrayList<>();
		for (int i = 0; i < 96; i++)
		{
			int bottomY = 40 + i;
			boolean projectile = i % 3 == 0;
			double depth = 100 + (projectile ? i : random.nextInt(96));
			entries.add(new PaintOrder.Entry<>(i, new Rectangle(0, 0, 24, bottomY), 1,
				PaintOrder.NO_PRIORITY_GROUP, bottomY, depth, projectile, i));
			(projectile ? projectiles : actors).add(i);
		}
		Collections.reverse(projectiles);
		Collections.shuffle(entries, random);

		List<Integer> ordered = PaintOrder.sort(entries);
		List<Integer> sortedActors = new ArrayList<>();
		List<Integer> sortedProjectiles = new ArrayList<>();
		for (int id : ordered)
		{
			(id % 3 == 0 ? sortedProjectiles : sortedActors).add(id);
		}
		Assert.assertEquals(actors, sortedActors);
		Assert.assertEquals(projectiles, sortedProjectiles);

		Collections.reverse(entries);
		Assert.assertEquals(ordered, PaintOrder.sort(entries));
	}
}
