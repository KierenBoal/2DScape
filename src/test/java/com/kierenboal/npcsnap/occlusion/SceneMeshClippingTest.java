package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.BillboardTextureResolver;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.TextureSample;
import com.kierenboal.npcsnap.rendering.TextureUvs;
import com.kierenboal.npcsnap.state.TextureCacheEntry;
import java.awt.Rectangle;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.TileObject;
import net.runelite.client.plugins.gpu.GpuPlugin;
import org.junit.Test;
import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class SceneMeshClippingTest
{
	private Client client(boolean gpu)
	{
		return proxy(Client.class, method("getDrawCallbacks", gpu ? new GpuPlugin() : null),
			method("getScale", 100), method("getViewportWidth", 400), method("getViewportHeight", 400));
	}

	@Test public void rendererPolicyIsSeparateFromSpriteProjection()
	{
		BillboardDepthCalculator gpu = new BillboardDepthCalculator(client(true));
		assertEquals(100d, gpu.sceneNearDepth(), 0d);
		assertNotNull(gpu.projectCanvasPoint(0, 79, 0));
		assertEquals(50d, new BillboardDepthCalculator(client(false)).sceneNearDepth(), 0d);
	}

	@Test public void clippedFacesPreserveCoverageWithoutDoubleTransparency()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			BillboardDepthCalculator depth = new BillboardDepthCalculator(client(gpu));
			BillboardWorldOcclusionCollector collector = new BillboardWorldOcclusionCollector(client(gpu),
				new NpcSnapConfig() {}, depth, org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client(gpu)));
			for (double z : new double[] {-10, 49, 50, 79, 99, 100, 101, 200})
			{
				collector.resetFrame();
			MaskFixture.addInterest(collector, new Rectangle(0, 0, 400, 400), new Rectangle(0, 0, 400, 400));
				collector.addMeshTriangle(new double[] {-100, 0, z}, new double[] {100, 0, z},
					new double[] {0, -100, z}, "test", 128, 0xFFFFFF, null, 0, null, null, null);
				assertEquals(z >= depth.sceneNearDepth() ? 1 : 0, collector.occluders().size());
			}
			collector.resetFrame();
			MaskFixture.addInterest(collector, new Rectangle(0, 0, 400, 400), new Rectangle(0, 0, 400, 400));
			collector.addMeshTriangle(new double[] {-100, 0, 200}, new double[] {100, 0, 200},
				new double[] {0, -100, 20}, "test", 128, 0xFFFFFF, null, 0, null, null, null);
			assertEquals(2, collector.occluders().size());
			for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
			{
				if (quality == BillboardOcclusionQuality.OFF) continue;
				BillboardOcclusionMask mask = new BillboardOcclusionMask();
				MaskFixture.prepare(mask, collector.occluders(), quality, 0, 0, 400, 400);
				for (int y = 0; y < 400; y++) for (int x = 0; x < 400; x++)
				{
					int t = mask.transmittanceAt(x, y, 1000, null, null);
					assertTrue("Split face must only blend once", t == 128 || t == 255);
				}
			}
			collector.resetFrame();
			MaskFixture.addInterest(collector, new Rectangle(0, 0, 400, 400), new Rectangle(0, 0, 400, 400));
			collector.addMeshTriangle(new double[] {-100, 0, 20}, new double[] {100, 0, 200},
				new double[] {0, -100, 20}, "test", 0, 0xFFFFFF, null, 256, null, null, null);
			assertEquals(1, collector.occluders().size());
			collector.resetFrame();
			MaskFixture.addInterest(collector, new Rectangle(0, 0, 400, 400), new Rectangle(0, 0, 400, 400));
			collector.addMeshTriangle(new double[] {-100, 0, 200}, new double[] {0, -100, 200},
				new double[] {100, 0, 200}, "back", 0, 0xFFFFFF, null, 0, null, null, null);
			assertTrue(collector.occluders().isEmpty());
			collector.addMeshTriangle(new double[] {Double.NaN, 0, 200}, new double[] {0, 0, 200},
				new double[] {0, -100, 200}, "invalid", 0, 0xFFFFFF, null, 0, null, null, null);
			assertTrue(collector.occluders().isEmpty());
		}
	}

	@Test public void clippedCutoutUsesPerspectiveCorrectCoverageAtEveryQuality()
	{
		Rectangle viewport = new Rectangle(0, 0, 400, 400);
		TextureSample cutout = new TextureSample(new TextureCacheEntry(new int[] {0, 1, 0, 1}, 2, 2, 0), 0, 0, 0);
		for (boolean gpu : new boolean[] {false, true})
		{
			Client client = client(gpu);
			BillboardWorldOcclusionCollector collector = new BillboardWorldOcclusionCollector(client, new NpcSnapConfig() {},
				new BillboardDepthCalculator(client), org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client));
			MaskFixture.addInterest(collector, viewport, viewport);
			collector.addMeshTriangle(new double[] {-100, 0, 200}, new double[] {100, 0, 200},
				new double[] {0, -100, 20}, "spray", 0, 0xFFFFFF, null, 0, null, cutout,
				new TextureUvs(.05f, .2f, .65f, .2f, .9f, .2f));
			assertEquals(2, collector.occluders().size());
			for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
			{
				if (quality == BillboardOcclusionQuality.OFF) continue;
				BillboardOcclusionMask mask = new BillboardOcclusionMask();
				mask.prepare(collector.occluders(), quality, collector.interest(), false);
				assertEquals("A transparent texel does not block", 255, mask.transmittanceAt(174, 180, 1000, null, null));
				assertNull(mask.debugAt(174, 180, null, null).source);
				assertEquals("Perspective interpolation places this pixel on the opaque side", 0,
					mask.transmittanceAt(203, 180, 1000, null, null));
				assertEquals("spray", mask.debugAt(203, 180, null, null).source);
				assertFalse(mask.transmittanceAt(174, 180, 1000, null, null) == 0);
				assertTrue(mask.transmittanceAt(203, 180, 1000, null, null) == 0);
			}
		}
	}

	@Test public void disjointBillboardRegionsSampleOnlyTheirOwnPixelsAtEveryQuality()
	{
		Rectangle viewport = new Rectangle(90, 90, 80, 80);
		BillboardOcclusionRegions regions = new BillboardOcclusionRegions();
		regions.add(new Rectangle(110, 100, 3, 3), viewport);
		regions.add(new Rectangle(145, 100, 3, 3), viewport);
		TextureSample cutout = new TextureSample(new TextureCacheEntry(new int[] {0, 1, 0, 1}, 2, 2, 0), 0, 0, 0);
		BillboardOcclusionMask.Occluder spray = MaskFixture.triangle(
			96, 96, 200, 160, 96, 200, 96, 160, 200, "spray", 128, 0x00FF00, null);
		spray.cutout(cutout, new double[] {.05, .2}, new double[] {.95, .2}, new double[] {.05, .2}, false);
		BillboardOcclusionMask.Occluder opaque = MaskFixture.triangle(
			96, 96, 250, 160, 96, 250, 96, 160, 250, "stone", 0, 0xFFFFFF, null);
		for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
		{
			if (quality == BillboardOcclusionQuality.OFF) continue;
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			mask.prepare(List.of(spray, opaque), quality, regions, true);
			assertEquals("stone", mask.debugAt(111, 101, null, null).source);
			assertEquals("spray", mask.debugAt(146, 101, null, null).source);
			assertEquals(250, mask.debugAt(111, 101, null, null).depth, 0);
			assertEquals(200, mask.debugAt(146, 101, null, null).depth, 0);
			assertEquals(0, mask.transmittanceAt(111, 101, 1000, null, null));
			assertEquals(255, mask.transmittanceAt(111, 101, 240, null, null));
			assertEquals(128, mask.transmittanceAt(146, 101, 240, null, null));
			assertEquals(0xFF007F00, mask.tintPixel(146, 101, 240, 0xFF000000, null, null));
			assertNull(mask.debugAt(130, 101, null, null).source);
			assertTrue(Float.isNaN(mask.debugAt(130, 101, null, null).depth));

			int[] row = new int[quality.sampleStep()];
			mask.refinedSampleTransmittance(mask.sampleX(146), 101, 240, row, null, null);
			assertEquals(128, row[mask.sampleOffset(146)]);
			assertEquals(255, row[mask.sampleOffset(148)]);
			assertTrue(mask.drainDebugStats().endsWith("cutoutTexelTests=18"));
		}
	}

	@Test public void wideSpansMatchSingleCellCoverageAtCutoutsAndExclusiveEdges()
	{
		Rectangle viewport = new Rectangle(2, 3, 137, 67);
		TextureSample cutout = new TextureSample(new TextureCacheEntry(new int[] {0, 1, 0, 1}, 2, 2, 0), 0, 0, 0);
		BillboardOcclusionMask.Occluder face = MaskFixture.triangle(
			2, 51, 200, 137, 51, 200, 77, 3, 200, "edge", 128, 0x00ff00, null);
		BillboardOcclusionMask wide = new BillboardOcclusionMask(), cell = new BillboardOcclusionMask();
		for (boolean textured : new boolean[] {false, true})
		{
			face.excludeThirdWeightZero = true;
			if (textured) face.cutout(cutout, new double[] {.05, .2}, new double[] {.95, .2}, new double[] {.05, .2}, false);
			for (BillboardOcclusionQuality quality : List.of(BillboardOcclusionQuality.LOW,
				BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
			{
				MaskFixture.prepare(wide, List.of(face), quality, viewport.x, viewport.y, viewport.width, viewport.height);
				assertEquals(255, wide.transmittanceAt(77, 51, 500, null, null));
				int step = quality.sampleStep();
				for (int left = viewport.x; left < viewport.x + viewport.width; left += step)
				{
					int width = Math.min(step, viewport.x + viewport.width - left);
					MaskFixture.prepare(cell, List.of(face), quality, left, viewport.y, width, viewport.height);
					for (int y = viewport.y; y < viewport.y + viewport.height; y++)
						for (int x = left; x < left + width; x++)
							assertEquals(cell.transmittanceAt(x, y, 500, null, null),
								wide.transmittanceAt(x, y, 500, null, null));
				}
			}
		}
	}

	@Test public void pooledTriangleDropsCutoutAndOwnerBeforeTheNextFrame()
	{
		Client client = client(false);
		BillboardWorldOcclusionCollector collector = new BillboardWorldOcclusionCollector(client, new NpcSnapConfig() {},
			new BillboardDepthCalculator(client), org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client));
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		Rectangle viewport = new Rectangle(400, 400);
		double[] a = {-100, 0, 200}, b = {100, 0, 200}, c = {0, -100, 200};
		TileObject owner = proxy(TileObject.class);
		TextureSample cutout = new TextureSample(new TextureCacheEntry(new int[] {0, 1, 0, 1}, 2, 2, 0), 0, 0, 0);
		MaskFixture.addInterest(collector, viewport, viewport);
		collector.addMeshTriangle(a, b, c, "cutout", 0, 0xFFFFFF, owner, 0, null, cutout,
			new TextureUvs(.05f, .2f, .05f, .2f, .05f, .2f));
		BillboardOcclusionMask.Occluder first = collector.occluders().get(0);
		mask.prepare(collector.occluders(), BillboardOcclusionQuality.HIGH, collector.interest(), false);
		assertEquals(255, mask.transmittanceAt(200, 180, 1000, null, null));

		mask.clearFrame();
		collector.releaseOccluders();
		assertEquals(0, mask.coveredCellCount());
		assertNull(mask.debugAt(200, 180, null, null).source);
		collector.addMeshTriangle(a, b, c, "opaque", 0, 0xFFFFFF, null, 0, null, null, null);
		assertSame(first, collector.occluders().get(0));
		mask.prepare(collector.occluders(), BillboardOcclusionQuality.HIGH, collector.interest(), false);
		assertEquals(0, mask.transmittanceAt(200, 180, 1000, owner, null));
		assertEquals("opaque", mask.debugAt(200, 180, owner, null).source);

		mask.clearFrame();
		collector.clear();
		collector.resetFrame();
		MaskFixture.addInterest(collector, viewport, viewport);
		collector.addMeshTriangle(a, b, c, "new scene", 0, 0xFFFFFF, null, 0, null, null, null);
		assertNotSame(first, collector.occluders().get(0));
	}

	@Test public void mediumWidthScanlinesMatchExactTriangleCoverage()
	{
		Rectangle viewport = new Rectangle(3, 4, 56, 28);
		BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
		interest.add(new Rectangle(3, 4, 26, 28), viewport);
		interest.add(new Rectangle(31, 4, 28, 28), viewport);
		BillboardOcclusionMask.Occluder fence = MaskFixture.triangle(
			7, 7, 200, 43, 9, 200, 23, 21, 200, "fence", 0, 0xFFFFFF, null);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		for (BillboardOcclusionQuality quality : List.of(BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
		{
			mask.prepare(List.of(fence), quality, interest, false);
			for (int y = viewport.y; y < viewport.y + viewport.height; y++)
			{
				for (int x = viewport.x; x < viewport.x + viewport.width; x++)
				{
					int a = -12 * (x - 23) - 20 * (y - 21);
					int b = 14 * (x - 23) - 16 * (y - 21);
					boolean covered = interest.contains(x, y) && a >= 0 && b >= 0 && a + b <= 472;
					assertEquals(quality + " at " + x + "," + y, covered ? 0 : 255,
						mask.transmittanceAt(x, y, 1000, null, null));
				}
			}
		}
	}

	@Test public void trianglesBeyondThePoolCapacityStillOccludeAndAreNotRetained()
	{
		Client client = client(false);
		BillboardWorldOcclusionCollector collector = new BillboardWorldOcclusionCollector(client, new NpcSnapConfig() {},
			new BillboardDepthCalculator(client), org.slf4j.LoggerFactory.getLogger(getClass()), null, new BillboardTextureResolver(client));
		Rectangle viewport = new Rectangle(400, 400);
		double[] a = {-100, 0, 200}, b = {100, 0, 200}, c = {0, -100, 200};
		MaskFixture.addInterest(collector, viewport, viewport);
		for (int i = 0; i < 16_384; i++) collector.addMeshTriangle(a, b, c, "fence", 0, 0xFFFFFF, null, 0, null, null, null);
		BillboardOcclusionMask.Occluder retained = collector.occluders().get(16_383);
		collector.addMeshTriangle(a, b, c, "overflow", 0, 0xFFFFFF, null, 0, null, null, null);
		assertEquals(16_385, collector.occluders().size());
		BillboardOcclusionMask.Occluder overflow = collector.occluders().get(16_384);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		mask.prepare(List.of(overflow), BillboardOcclusionQuality.HIGH, collector.interest(), false);
		assertEquals("overflow", mask.debugAt(200, 180, null, null).source);

		mask.clearFrame();
		collector.releaseOccluders();
		for (int i = 0; i < 16_385; i++) collector.addMeshTriangle(a, b, c, "next", 0, 0xFFFFFF, null, 0, null, null, null);
		assertSame(retained, collector.occluders().get(16_383));
		assertNotSame(overflow, collector.occluders().get(16_384));
	}
}
