package com.kierenboal.npcsnap.rendering;

import net.runelite.api.gameval.ItemID;
import org.junit.Assert;
import org.junit.Test;

public class BillboardAnimatedTexturesTest
{
	@Test
	public void recognizesKnownAnimatedCapeTextures()
	{
		Assert.assertTrue(AnimatedTextures.isAnimatedTextureId(ItemID.TZHAAR_CAPE_FIRE));
		Assert.assertTrue(AnimatedTextures.isAnimatedTextureId(ItemID.INFERNAL_CAPE));
		Assert.assertTrue(AnimatedTextures.isAnimatedTextureId(ItemID.BR_INFERNAL_CAPE));
	}

	@Test
	public void rejectsNonAnimatedTextureIds()
	{
		Assert.assertFalse(AnimatedTextures.isAnimatedTextureId(-1));
		Assert.assertFalse(AnimatedTextures.isAnimatedTextureId(ItemID.COINS));
	}

	@Test
	public void scrollPreservesSubframeMovementAndWrapsAfterAFullCycle()
	{
		Assert.assertEquals(0.875f, AnimatedTextures.vOffset(500L, null), 0.00001f);
		Assert.assertEquals(0.75f, AnimatedTextures.vOffset(1_000L, null), 0.00001f);
		Assert.assertEquals(0f, AnimatedTextures.vOffset(4_000L, null), 0.00001f);
		Assert.assertEquals(0.875f, AnimatedTextures.vOffset(4_500L, null), 0.00001f);
	}

	@Test
	public void offsetStateHashIgnoresNonAnimatedTextureIds()
	{
		Assert.assertEquals(0, AnimatedTextures.offsetStateHash(ItemID.COINS, 1_000L));
	}
}
