package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.RenderUpscale;
import com.kierenboal.npcsnap.rendering.SpriteSampler;
import java.awt.image.BufferedImage;
import java.io.InterruptedIOException;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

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

	@Test
	public void interruptedExportStopsBeforeSamplingAndPreservesInterruptStatus()
	{
		BufferedImage source = frame(4, 3).image;
		try
		{
			Thread.currentThread().interrupt();
			SpriteSampler.upscale(source, RenderUpscale.XBR, 2);
			fail("Interrupted export continued");
		}
		catch (InterruptedIOException expected)
		{
			assertEquals("Export cancelled", expected.getMessage());
			assertTrue(Thread.currentThread().isInterrupted());
		}
		finally
		{
			Thread.interrupted();
		}
	}

	private static ExportFrame frame(int width, int height)
	{
		return new ExportFrame(0, 0, 0, new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB));
	}
}
