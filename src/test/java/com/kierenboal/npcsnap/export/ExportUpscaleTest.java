package com.kierenboal.npcsnap.export;

import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ExportUpscaleTest
{
	@Test
	public void largestFrameAndPixelBudgetDetermineMaximumScale()
	{
		ExportFrame tiny = frame(1, 1);
		ExportFrame larger = frame(10, 20);
		assertEquals(1024, SpritePngExporter.maximumScale(List.of(tiny), 1024L * 1024));
		assertEquals(512, SpritePngExporter.maximumScale(List.of(tiny), 1024L * 1024 - 1));
		assertEquals(4, SpritePngExporter.maximumScale(List.of(tiny, larger), 3200));
		assertEquals(2, SpritePngExporter.maximumScale(List.of(larger, tiny), 3199));
		assertEquals(0, SpritePngExporter.maximumScale(List.of(larger), 199));
	}

	private static ExportFrame frame(int width, int height)
	{
		return new ExportFrame(0, 0, 0, new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB));
	}
}
