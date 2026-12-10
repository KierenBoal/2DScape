package com.kierenboal.npcsnap.rendering;

import org.junit.Assert;
import org.junit.Test;

public class BillboardRenderQualityTest
{
	@Test
	public void clampsQualityScaleToSupportedRange()
	{
		Assert.assertEquals(0.01d, RenderQuality.clamp(0.0d), 0.00001d);
		Assert.assertEquals(0.5d, RenderQuality.clamp(0.5d), 0.00001d);
		Assert.assertEquals(1.0d, RenderQuality.clamp(2.0d), 0.00001d);
	}

	@Test
	public void convertsPercentToQualityScale()
	{
		Assert.assertEquals(0.25d, RenderQuality.fromPercent(25), 0.00001d);
		Assert.assertEquals(1.0d, RenderQuality.fromPercent(250), 0.00001d);
	}

	@Test
	public void buildsStableIntegerQualityKeys()
	{
		Assert.assertEquals(100, RenderQuality.key(0.0d));
		Assert.assertEquals(2500, RenderQuality.key(0.25d));
		Assert.assertEquals(10_000, RenderQuality.key(2.0d));
	}

	@Test
	public void paddingAlwaysLeavesOneRasterPixelAtReducedQuality()
	{
		Assert.assertEquals(0, RenderQuality.rasterSafePadding(0, 0.25d));
		Assert.assertEquals(1, RenderQuality.rasterSafePadding(1, 1.0d));
		Assert.assertEquals(2, RenderQuality.rasterSafePadding(1, 0.5d));
		Assert.assertEquals(4, RenderQuality.rasterSafePadding(1, 0.25d));
	}

	@Test
	public void seededScaleDropsQualityByBootstrapTier()
	{
		Assert.assertEquals(0.8d, RenderQuality.seededScale(0.8d, 0, 2), 0.00001d);
		Assert.assertEquals(0.4d, RenderQuality.seededScale(0.8d, 2, 2), 0.00001d);
		Assert.assertEquals(0.2d, RenderQuality.seededScale(0.8d, 4, 2), 0.00001d);
	}
}
