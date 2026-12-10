package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.TestProxies;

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

		TargetKey first = TargetKey.forGroundItem(item, groundItem);
		TargetKey second = TargetKey.forGroundItem(item, groundItem);

		Assert.assertEquals(first, second);
		Assert.assertEquals(first.hashCode(), second.hashCode());
	}

	@Test
	public void queueOrderUsesStableEntityAndLocationBeforeIdentity()
	{
		TileItem lowerIdItem = proxy(TileItem.class, method("getId", 100));
		TileItem higherIdItem = proxy(TileItem.class, method("getId", 200));
		TrackedGroundItem groundItem = new TrackedGroundItem(0, new LocalPoint(128, 128), 0);

		TargetKey lowerIdKey = TargetKey.forGroundItem(lowerIdItem, groundItem);
		TargetKey higherIdKey = TargetKey.forGroundItem(higherIdItem, groundItem);

		Assert.assertTrue(TargetKey.compareForQueueOrder(lowerIdKey, higherIdKey) < 0);
		Assert.assertTrue(TargetKey.compareForQueueOrder(higherIdKey, lowerIdKey) > 0);
	}
}
