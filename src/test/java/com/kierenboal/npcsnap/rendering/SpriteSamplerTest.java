package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.RenderUpscale;
import com.kierenboal.npcsnap.export.ExportUpscale;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class SpriteSamplerTest
{
	@Test
	public void usesNearestNeighborAndSixteenTimesExportScaleByDefault()
	{
		NpcSnapConfig config = new NpcSnapConfig() {};
		assertEquals(RenderUpscale.NEAREST_NEIGHBOR, config.renderUpscale());
		assertEquals(ExportUpscale.X16, config.exportUpscale());
	}

	@Test
	public void sixFiltersPreserveTransparencyAndDifferAtFractionalScales() throws Exception
	{
		BufferedImage source = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 5; y++)
		{
			for (int x = 0; x < 5; x++)
			{
				// Leave hidden blue RGB wherever the red triangle is transparent.
				source.setRGB(x, y, x + y < 4 ? 0xffff0000 : 0x000000ff);
			}
		}
		Set<Integer> outputs = new HashSet<>();
		int[] original = source.getRGB(0, 0, 5, 5, null, 0, 5);
		for (RenderUpscale mode : RenderUpscale.values())
		{
			assertSame(source, SpriteSampler.upscale(source, mode, 1));
			BufferedImage result = SpriteSampler.upscale(source, mode, 4);
			assertEquals(20, result.getWidth());
			assertEquals(20, result.getHeight());
			if (mode == RenderUpscale.HYBRID)
			{
				BufferedImage nearest = SpriteSampler.upscale(source, RenderUpscale.NEAREST_NEIGHBOR, 4);
				assertArrayEquals(nearest.getRGB(0, 0, 20, 20, null, 0, 20),
					result.getRGB(0, 0, 20, 20, null, 0, 20));
			}

			double scale = 19.0 / 5;
			SpriteSampler sampler = new SpriteSampler(original, 5, 5, mode, scale, scale);
			int[] colors = new int[19 * 19];
			for (int y = 0; y < 19; y++)
			{
				for (int x = 0; x < 19; x++)
				{
					int color = sampler.sample((x + 0.5) / scale, (y + 0.5) / scale);
					if (color >>> 24 != 0)
					{
						assertEquals(mode.toString(), 0xff0000, color & 0xffffff);
					}
					colors[y * 19 + x] = color;
				}
			}
			assertTrue(mode.toString(), outputs.add(Arrays.hashCode(colors)));
		}
	}
}
