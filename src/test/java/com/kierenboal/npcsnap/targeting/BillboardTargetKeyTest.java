package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.features.TrackedGroundItem;

import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;
import org.junit.Assert;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;

public class BillboardTargetKeyTest
{
	@Test
	public void keysForSameRenderableAndLocationAreEqual()
	{
		TileItem item = proxy(TileItem.class, method("getId", 4151));
		TrackedGroundItem groundItem = new TrackedGroundItem(0, new LocalPoint(128, 256), 0);

		TargetKey first = SpriteTarget.forGroundItem(item, groundItem, 0).key;
		TargetKey second = SpriteTarget.forGroundItem(item, groundItem, 0).key;

		Assert.assertEquals(first, second);
		Assert.assertEquals(first.hashCode(), second.hashCode());
	}

	@Test
	public void stableSortOrderDistinguishesItemIdsOnTheSameTile()
	{
		TileItem lowerIdItem = proxy(TileItem.class, method("getId", 100));
		TileItem higherIdItem = proxy(TileItem.class, method("getId", 200));
		TrackedGroundItem groundItem = new TrackedGroundItem(0, new LocalPoint(128, 128), 0);

		TargetKey lowerIdKey = SpriteTarget.forGroundItem(lowerIdItem, groundItem, 0).key;
		TargetKey higherIdKey = SpriteTarget.forGroundItem(higherIdItem, groundItem, 0).key;

		Assert.assertTrue(lowerIdKey.stableSortOrder() < higherIdKey.stableSortOrder());
		Assert.assertEquals(lowerIdKey.stableSortOrder(),
			SpriteTarget.forGroundItem(lowerIdItem, groundItem, 100).key.stableSortOrder());
	}
}
