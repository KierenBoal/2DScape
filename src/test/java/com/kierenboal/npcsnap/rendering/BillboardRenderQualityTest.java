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
	public void paddingAlwaysLeavesOneRasterPixelAtReducedQuality()
	{
		Assert.assertEquals(0, RenderQuality.rasterSafePadding(0, 0.25d));
		Assert.assertEquals(1, RenderQuality.rasterSafePadding(1, 1.0d));
		Assert.assertEquals(2, RenderQuality.rasterSafePadding(1, 0.5d));
		Assert.assertEquals(4, RenderQuality.rasterSafePadding(1, 0.25d));
	}

}
