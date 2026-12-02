package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardDepthSurface;
import com.kierenboal.npcsnap.rendering.BillboardCanvasPoint;
import com.kierenboal.npcsnap.rendering.BillboardDrawGeometry;
import com.kierenboal.npcsnap.rendering.BillboardProjectedQuad;
import com.kierenboal.npcsnap.rendering.BillboardFrameBuffer;
import com.kierenboal.npcsnap.rendering.BillboardRenderResult;
import com.kierenboal.npcsnap.rendering.PreparedBillboardDraw;
import com.kierenboal.npcsnap.rendering.BillboardRenderRequest;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import java.awt.Polygon;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import net.runelite.api.TileObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BillboardOcclusionMaskTest
{
	@Test
	public void rectangularAndProjectedSpritesRemainVisiblePastTheLastMaskPixel()
	{
		Rectangle sprite = new Rectangle(24, 8);
		Rectangle wall = new Rectangle(2, 0, 11, 8);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(wall, 100, "wall", 0, 0, null)),
			BillboardOcclusionQuality.LOW, wall.x, wall.y, wall.width, wall.height);
		BillboardDepthCalculator camera = new BillboardDepthCalculator(proxy(Client.class, method("getCameraY", -300), method("getScale", 512)));
		camera.beginRender();
		BillboardDepthSurface depth = new BillboardDepthSurface(camera, 0, 0, 0, 8, sprite, sprite);
		BillboardFrameBuffer frame = new BillboardFrameBuffer(mask, draw -> depth);
		BillboardProjectedQuad quad = BillboardProjectedQuad.create(
			new BillboardCanvasPoint(0, 0, 300, 0, 0), new BillboardCanvasPoint(24, 0, 300, 0, 0),
			new BillboardCanvasPoint(24, 8, 300, 0, 0), new BillboardCanvasPoint(0, 8, 300, 0, 0), sprite, sprite);
		BufferedImage pixel = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		pixel.setRGB(0, 0, 0xffffffff);
		for (BillboardDrawGeometry geometry : Arrays.asList(BillboardDrawGeometry.rectangular(sprite), BillboardDrawGeometry.projected(quad)))
		{
			frame.begin(sprite.width, sprite.height);
			frame.blit(new PreparedBillboardDraw(null, new BillboardRenderResult(geometry, pixel, sprite), 1), 0, 0, sprite.width, sprite.height, false);
			for (int x = 0; x < sprite.width; x++)
				assertEquals(wall.contains(x, 3) ? 0 : 0xffffffff, frame.image().getRGB(x, 3));
		}
	}

	@Test
	public void wholeSpriteProofUsesOnlyRequestedPixelsInBorderCells()
	{
		Rectangle viewport = new Rectangle(32, 24);
		Rectangle sprite = new Rectangle(7, 5, 18, 12);
		TileObject owner = proxy(TileObject.class);
		BillboardOcclusionMask.Occluder wall = new BillboardOcclusionMask.Occluder(viewport, 100, "wall", 0, 0, owner);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(wall), BillboardOcclusionQuality.MEDIUM,
			0, 0, 32, 24, viewport, Collections.singletonList(sprite));
		assertTrue(mask.fullyCovers(sprite, 200, null, null));
		assertFalse(mask.fullyCovers(sprite, 200, owner, null));
		assertFalse(mask.fullyCovers(new Rectangle(6, 5, 19, 12), 200, null, null));
	}

	@Test
	public void grazingTrianglesMatchExactCellRowsAtDepthBoundaries()
	{
		Rectangle viewport = new Rectangle(3, 5, 291, 80);
		java.util.List<BillboardOcclusionMask.Occluder> faces = Arrays.asList(
			BillboardOcclusionMask.Occluder.triangle(-21, 7, 71, 320, 69, 1300, 133, 41, 280, null, 0, 0xffffff, null),
			BillboardOcclusionMask.Occluder.triangle(302, 6, 930, -13, 72, 311, 96, 44, 600, null, 99, 0x226677, null));
		BillboardOcclusionMask full = new BillboardOcclusionMask(), strip = new BillboardOcclusionMask();
		for (BillboardOcclusionQuality quality : Arrays.asList(BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
		{
			MaskFixture.prepare(full, faces, quality, viewport.x, viewport.y, viewport.width, viewport.height);
			int step = quality.sampleStep();
			for (int top = viewport.y; top < viewport.y + viewport.height; top += step)
			{
				// A one-cell-high mask uses the original whole-triangle depth bounds.
				MaskFixture.prepare(strip, faces, quality, viewport.x, top, viewport.width, step);
				for (int y = top; y < top + step; y++)
				{
					for (int x = viewport.x; x < viewport.x + viewport.width; x++)
					{
						float z = strip.debugAt(x, y, null, null).depth;
						assertEquals(z, full.debugAt(x, y, null, null).depth, 0d);
						if (!Float.isFinite(z)) continue;
						double threshold = z + strip.occlusionDepthBias();
						for (int offset = -1; offset <= 1; offset++)
							assertEquals(strip.transmittanceAt(x, y, threshold + offset, null, null),
								full.transmittanceAt(x, y, threshold + offset, null, null));
					}
				}
			}
		}
	}

	@Test
	public void narrowTriangleSpansPreserveCoverageAcrossPartialCells()
	{
		Rectangle viewport = new Rectangle(-13, 3, 67, 45);
		Rectangle first = new Rectangle(-12, 5, 16, 30), second = new Rectangle(6, 8, 11, 25);
		BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
		interest.add(first, viewport);
		interest.add(second, viewport);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		BillboardOcclusionMask.Occluder triangle = BillboardOcclusionMask.Occluder.triangle(
			-8, 29, 100, 10, 29, 100, -1, 7, 100, null, 0, 0xffffff, null);
		BillboardOcclusionMask.Occluder offscreen = new BillboardOcclusionMask.Occluder(
			new Rectangle(100, 100, 1, 1), 100, null, 0, 0xffffff, null);
		java.util.List<BillboardOcclusionMask.Occluder> faces =
			new java.util.ArrayList<>(Collections.nCopies(600, offscreen));
		faces.add(triangle);
		for (BillboardOcclusionQuality quality : Arrays.asList(BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
		{
			mask.prepare(faces, quality, interest);
			for (int y = 5; y < 35; y++)
			{
				for (int x = -12; x < 17; x++)
				{
					if (!first.contains(x, y) && !second.contains(x, y)) continue;
					// The two sloped edges intersect this row at -1 - 7t and -1 + 11t.
					int row = y - 7;
					boolean inside = row >= 0 && row <= 22
						&& (x + 1) * 22 >= -7 * row && (x + 1) * 22 <= 11 * row;
					assertEquals(quality + " (" + x + ", " + y + ")", inside ? 0 : 255,
						mask.transmittanceAt(x, y, 200, null, null));
				}
			}
		}
	}

	@Test
	public void emptyFrameClearsPreviousMaskCoverage()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		Rectangle viewport = new Rectangle(32, 16);
		BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
		interest.add(viewport, viewport);

		mask.prepare(Collections.singletonList(new BillboardOcclusionMask.Occluder(viewport, 100, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH, interest);
		assertTrue(mask.transmittanceAt(2, 2, 200, null, null) == 0);

		mask.prepare(Collections.emptyList(), BillboardOcclusionQuality.HIGH, interest);
		assertEquals(0, mask.coveredCellCount());
		assertEquals(255, mask.transmittanceAt(2, 2, 200, null, null));
		assertFalse(mask.hasCoverageAt(2));
	}

	@Test
	public void mergedBandsPreservePartialCoverageTintAndDepthAcrossTheSplit()
	{
		Rectangle viewport = new Rectangle(3, 5, 291, 279);
		BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
		interest.add(new Rectangle(5, 6, 135, 270), viewport);
		interest.add(new Rectangle(120, 16, 165, 260), viewport);
		java.util.List<BillboardOcclusionMask.Occluder> faces = new java.util.ArrayList<>();
		for (int i = 0; i < 256; i++)
		{
			int x = 5 + (i % 16) * 16, y = 5 + (i / 16) * 16;
			faces.add(BillboardOcclusionMask.Occluder.triangle(x, y, 70, x + 29, y + 4, 400,
				x + 11, y + 36, 220, null, 0, 0xFFFFFF, null));
		}
		faces.add(new BillboardOcclusionMask.Occluder(viewport, 80, "glass", 120, 0x603090, null));
		faces.add(new BillboardOcclusionMask.Occluder(new Rectangle(15, 125, 270, 120), 127, "glass", 180, 0x306090, null));
		BillboardOcclusionMask serial = new BillboardOcclusionMask();
		BillboardOcclusionMask split = new BillboardOcclusionMask();
		java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();
		try
		{
			serial.prepare(faces, BillboardOcclusionQuality.MEDIUM, interest);
			split.prepare(faces, BillboardOcclusionQuality.MEDIUM, interest, false, worker);
			assertEquals(serial.coveredCellCount(), split.coveredCellCount());
			for (int y = viewport.y; y < viewport.y + viewport.height; y++)
			{
				for (int x = viewport.x; x < viewport.x + viewport.width; x++)
				{
					assertEquals(serial.debugAt(x, y, null, null).depth, split.debugAt(x, y, null, null).depth, 0d);
					assertEquals(serial.transmittanceAt(x, y, 210, null, null), split.transmittanceAt(x, y, 210, null, null));
					assertEquals(serial.tintPixel(x, y, 210, 0xff204080, null, null), split.tintPixel(x, y, 210, 0xff204080, null, null));
				}
			}
		}
		finally
		{
			worker.shutdownNow();
		}
	}

	@Test
	public void crowdedParallelAndSerialFramesMatchBaselineInEveryPixel()
	{
		CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(true);
		java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();
		try
		{
			for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
			{
				for (boolean debug : new boolean[] {false, true})
				{
					fixture.prepare(null, quality);
					fixture.composite(debug);
					int[] serial = fixture.pixels().clone();
					int hash = quality == BillboardOcclusionQuality.OFF ? 0x5a797af4 : debug ? 0xc75dc723 : 0xd786109e;
					assertEquals(quality.name(), hash, Arrays.hashCode(serial));
					fixture.prepare(worker, quality);
					fixture.composite(debug);
					org.junit.Assert.assertArrayEquals(quality.name(), serial, fixture.pixels());
				}
			}
		}
		finally
		{
			worker.shutdownNow();
		}
	}

	@Test
	public void currentFramePillarHidesOnlyBodyAndMovingPastItRevealsBodyImmediately()
	{
		Rectangle viewport = new Rectangle(32, 16);
		Rectangle body = new Rectangle(2, 3, 8, 8);
		BufferedImage sprite = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		sprite.setRGB(0, 0, 0xff00ff00);
		PreparedBillboardDraw draw = new PreparedBillboardDraw(null,
			new BillboardRenderResult(body, sprite, new Rectangle(1, 1)), 2);
		draw.shadow = new BillboardRenderResult(new Rectangle(12, 9, 8, 4), sprite, new Rectangle(1, 1));
		BillboardDepthCalculator camera = new BillboardDepthCalculator(proxy(Client.class, method("getScale", 512)));
		camera.beginRender();
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		BillboardFrameBuffer frame = new BillboardFrameBuffer(mask, layer ->
			new BillboardDepthSurface(camera, 0, 500, 0, 20, layer.sourceBounds, layer.bounds));
		for (boolean wallInFront : new boolean[] {true, false})
		{
			Rectangle pillar = new Rectangle(wallInFront ? 0 : 22, 0, 12, 16);
			MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(pillar, 100, null, 0, 0xFFFFFF, null)),
				BillboardOcclusionQuality.HIGH, 0, 0, viewport.width, viewport.height);
			frame.begin(32, 16);
			assertEquals(wallInFront, frame.blit(draw, 0, 0, 32, 16, false, true));
			assertEquals(wallInFront ? 0 : 0xff00ff00, frame.image().getRGB(4, 4));
			assertEquals(0xff00ff00, frame.image().getRGB(15, 10));
		}
	}

	@Test
	public void wholeLayerProofRequiresOpaqueCoverageInFrontAcrossCellSeams()
	{
		Rectangle region = new Rectangle(0, 0, 16, 8);
		BillboardOcclusionMask.Occluder left = new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 7, 8), 100f, "left", 0, 0xFFFFFF, null);
		BillboardOcclusionMask.Occluder right = new BillboardOcclusionMask.Occluder(
			new Rectangle(7, 0, 9, 8), 120f, "right", 0, 0xFFFFFF, null);
		for (BillboardOcclusionQuality quality : Arrays.asList(BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH))
		{
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			MaskFixture.prepare(mask, Arrays.asList(left, right), quality, 0, 0, 16, 8, region);
			assertTrue(mask.fullyCovers(region, 300, null, null));
			assertFalse(mask.fullyCovers(region, 110, null, null));
			MaskFixture.prepare(mask, Collections.singletonList(left), quality, 0, 0, 16, 8, region);
			assertFalse(mask.fullyCovers(region, 300, null, null));

			TileObject owner = proxy(TileObject.class);
			BillboardOcclusionMask.Occluder owned = new BillboardOcclusionMask.Occluder(region, 100f, "owned", 0, 0, owner);
			BillboardOcclusionMask.Occluder glass = new BillboardOcclusionMask.Occluder(region, 80f, "glass", 128, 0xFFFFFF, null);
			MaskFixture.prepare(mask, Arrays.asList(owned, glass), quality, 0, 0, 16, 8, region);
			assertTrue(mask.fullyCovers(region, 300, null, null));
			assertFalse(mask.fullyCovers(region, 300, owner, null));
		}
	}

	@Test
	public void shadowBelowBodySurfaceCutoffStillRespectsSceneryOcclusion()
	{
		Rectangle bounds = new Rectangle(0, 0, 32, 4);
		BillboardDrawGeometry geometry = BillboardDrawGeometry.projected(BillboardProjectedQuad.create(
			new BillboardCanvasPoint(0, 0, 300, 0, 0), new BillboardCanvasPoint(32, 0, 300, 0, 0),
			new BillboardCanvasPoint(32, 4, 300, 0, 0), new BillboardCanvasPoint(0, 4, 300, 0, 0), bounds, bounds));
		BufferedImage body = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
		BufferedImage shadow = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++) for (int x = 0; x < 32; x++) shadow.setRGB(x, y, 0x80000000);
		BillboardRenderRequest request = new BillboardRenderRequest(
			proxy(Renderable.class, method("getModelHeight", 100)), proxy(Model.class), new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		BillboardRenderResult layer = new BillboardRenderResult(geometry, shadow, bounds);
		PreparedBillboardDraw draw = new PreparedBillboardDraw(request,
			new BillboardRenderResult(geometry, body, bounds, layer), 1, null, 1);
		BillboardDepthCalculator camera = new BillboardDepthCalculator(proxy(Client.class));
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
		{
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(
				new Rectangle(0, 0, 16, 4), 100f, "wall", 0, 0xFFFFFF, null)), quality,
				0, 0, 32, 4, null, null);
			BillboardFrameBuffer frame = new BillboardFrameBuffer(mask,
				prepared -> BillboardDepthSurface.from(camera, prepared, 0));
			for (boolean debug : new boolean[] {false, true})
			{
				frame.begin(32, 4);
				frame.blit(draw, 0, 0, 32, 4, debug);
				assertEquals(debug ? new java.awt.Color(255, 32, 32, 150).getRGB() : 0,
					frame.image().getRGB(0, 3));
				assertEquals(0x80000000, frame.image().getRGB(31, 3));
			}
		}
	}

	@Test
	public void projectedPlaneUsesDifferentDepthsWithinTheSameCoarseOcclusionCell()
	{
		Rectangle imageBounds = new Rectangle(0, 0, 8, 8);
		BillboardProjectedQuad quad = BillboardProjectedQuad.create(
			new BillboardCanvasPoint(0, 0, 100, 0, 0), new BillboardCanvasPoint(8, 0, 300, 0, 0),
			new BillboardCanvasPoint(8, 8.0 / 3.0, 300, 0, 0), new BillboardCanvasPoint(0, 8, 100, 0, 0),
			imageBounds, imageBounds);
		BillboardDrawGeometry geometry = BillboardDrawGeometry.projected(quad);
		BufferedImage sprite = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		int[] pixels = new int[64];
		Arrays.fill(pixels, 0xFF804020);
		sprite.setRGB(0, 0, 8, 8, pixels, 0, 8);
		Renderable actor = proxy(Renderable.class, method("getModelHeight", 100));
		BillboardRenderRequest request = new BillboardRenderRequest(actor, proxy(Model.class), new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		PreparedBillboardDraw draw = new PreparedBillboardDraw(request,
			new BillboardRenderResult(geometry, sprite, imageBounds), 1);
		BillboardDepthCalculator camera = new BillboardDepthCalculator(proxy(Client.class));
		BillboardDepthSurface surface = BillboardDepthSurface.from(camera, draw, 0);
		assertTrue("Projected surfaces must support occlusion even with a flat source model", surface.supportsWorldOcclusion());
		assertEquals(quad.depthAt(0.5 / 8.0, 0.5 / 8.0), surface.depthAt(0, 0, 8, 8, 1), 1e-8);
		BillboardProjectedQuad.Sample sample = new BillboardProjectedQuad.Sample();
		assertTrue(quad.sample(7.5, 1.5, sample));
		double farDepth = sample.depth;
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
		{
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			BillboardFrameBuffer buffer = new BillboardFrameBuffer(mask,
				prepared -> BillboardDepthSurface.from(camera, prepared, 0));
			MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(imageBounds,
				180f, "wall", 128, 0x102030, null)), quality, 0, 0, 8, 8, null, null);
			buffer.begin(8, 8);
			buffer.blit(draw, 0, 0, 8, 8, false);
			assertEquals("Near side at " + quality, 0xFF804020, buffer.image().getRGB(0, 1));
			assertEquals("Far side at " + quality,
				mask.tintPixel(7, 1, farDepth, 0xFF804020, null, null),
				buffer.image().getRGB(7, 1));
			buffer.begin(8, 8);
			buffer.blit(new PreparedBillboardDraw(request, draw.result, 1, null, 1), 0, 0, 8, 8, false);
			assertEquals(0, buffer.image().getRGB(0, 1));
		}
	}

	@Test
	public void cachedSpriteOcclusionDoesNotAlternateWhenAnotherEntityReusesTheModel()
	{
		float[] vertexY = {0, 0, -100, -100};
		Model shared = proxy(Model.class, method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}), method("getVerticesY", vertexY),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));
		Renderable actor = proxy(Renderable.class, method("getModelHeight", 100));
		Client client = proxy(Client.class, method("getCameraY", -1000),
			method("getScale", 512), method("getViewportHeight", 8));
		BillboardDepthCalculator depth = new BillboardDepthCalculator(client);
		BufferedImage sprite = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 8; y++)
		{
			for (int x = 0; x < 8; x++) { sprite.setRGB(x, y, 0xFF804020); }
		}
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		BillboardFrameBuffer buffer = new BillboardFrameBuffer(mask,
			draw -> BillboardDepthSurface.from(depth, draw, 0));
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.LOW, BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
		{
			for (int frame = 0; frame < 6; frame++)
			{
				vertexY[2] = vertexY[3] = -100;
				BillboardRenderRequest request = new BillboardRenderRequest(actor, shared, new LocalPoint(0, 0),
					0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
				PreparedBillboardDraw draw = new PreparedBillboardDraw(request,
					new BillboardRenderResult(new Rectangle(0, 0, 8, 8), sprite, new Rectangle(-20, -100, 40, 100)), 1);
				// A later animated entity/scenery lookup overwrites the shared backing arrays.
				// The displayed sprite and its mask have not changed between these frames.
				vertexY[2] = vertexY[3] = frame % 2 == 0 ? -100 : -1;
				MaskFixture.prepare(mask, Arrays.asList(
					new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 4, 8), 20f, "opaque leaf", 0, 0xFFFFFF, null),
					new BillboardOcclusionMask.Occluder(new Rectangle(4, 0, 4, 8), 20f, "translucent leaf", 128, 0x102030, null)),
					quality, 0, 0, 8, 8, null, null);
				buffer.begin(8, 8);
				buffer.blit(draw, 0, 0, 8, 8, false);
				assertEquals("Opaque leaf at " + quality + " frame " + frame, 0, buffer.image().getRGB(1, 1));
				assertEquals("Translucent leaf at " + quality + " frame " + frame,
					mask.tintPixel(6, 1, 1000, 0xFF804020, null, null), buffer.image().getRGB(6, 1));
				buffer.begin(8, 8);
				buffer.blit(draw, 0, 0, 8, 8, true);
				assertEquals(new java.awt.Color(255, 32, 32, 150).getRGB(), buffer.image().getRGB(1, 1));
				assertEquals(0xFF804020, sprite.getRGB(1, 1));
			}
		}
	}

	@Test
	public void billboardCanIgnoreItsOwnWorldObjectOccluder()
	{
		TileObject owner = proxy(TileObject.class);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "self", 0, 0xFFFFFF, owner)),
			BillboardOcclusionQuality.HIGH, 0, 0, 8, 8);

		assertTrue(mask.transmittanceAt(2, 2, 100d, null, null) == 0);
		assertEquals(BillboardOcclusionMask.CellResult.REFINE, mask.classifySample(0, 2, 100d, owner, null));
		assertFalse(mask.transmittanceAt(2, 2, 100d, owner, null) == 0);

		MaskFixture.prepare(mask, Arrays.asList(
			new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "self", 0, 0xFFFFFF, owner),
			new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "other", 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH, 0, 0, 8, 8);
		assertTrue(mask.transmittanceAt(2, 2, 100d, owner, null) == 0);
	}

	@Test
	public void transparentSceneryAttenuatesAndTints()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		BillboardOcclusionMask.Occluder translucent = new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "canopy", 128, 0xFFFFFF, null);
		MaskFixture.prepare(mask, Collections.singletonList(translucent), BillboardOcclusionQuality.HIGH,
			0, 0, 8, 8, null, null);

		assertEquals(BillboardOcclusionMask.CellResult.REFINE, mask.classifySample(0, 2, 40d, null, null));
		assertEquals(128, mask.transmittanceAt(2, 2, 40d, null, null));
		assertEquals(0xFFFF7F7F, mask.tintPixel(2, 2, 40d, 0xFFFF0000, null, null));
		assertFalse(mask.transmittanceAt(2, 2, 40d, null, null) == 0);

	}

	@Test
	public void overlappingTransparentFacesMultiplyTheirTransmission()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Arrays.asList(
			new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "front", 128, 0xFFFFFF, null),
			new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "back", 128, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH, 			0, 0, 8, 8, null, null);

		assertEquals(64, mask.transmittanceAt(2, 2, 40d, null, null));
	}

	@Test
	public void faceColoursBlendNormallyAndPreserveSpriteAlphaAtEveryQuality()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		int[] colours = {0x000000, 0x102030, 0xFFFFFF};
		int[] expected = {0x402010, 0x483028, 0xBF9F8F};
		for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
		{
			for (int i = 0; i < colours.length; i++)
			{
				MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(
					new Rectangle(0, 0, 16, 16), 20f, "glass", 128, colours[i], null)),
					quality, 0, 0, 16, 16);
				for (int alpha : new int[] {0x80, 0xFF})
				{
					int source = (alpha << 24) | 0x804020;
					assertEquals("Colour " + i + " at " + quality,
						quality == BillboardOcclusionQuality.OFF ? source : (alpha << 24) | expected[i],
						mask.tintPixel(2, 2, 100d, source, null, null));
				}
			}
		}
	}

	@Test
	public void differentlyColouredLayersUseDepthRatherThanCollectionOrder()
	{
		BillboardOcclusionMask.Occluder red = new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 16, 16), 200f, "far red", 128, 0xFF0000, null);
		BillboardOcclusionMask.Occluder blue = new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 16, 16), 100f, "near blue", 128, 0x0000FF, null);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		for (BillboardOcclusionQuality quality : BillboardOcclusionQuality.values())
		{
			for (boolean reverse : new boolean[] {false, true})
			{
				MaskFixture.prepare(mask, reverse ? Arrays.asList(blue, red) : Arrays.asList(red, blue),
					quality, 0, 0, 16, 16);
				assertEquals("Layer order at " + quality,
					quality == BillboardOcclusionQuality.OFF ? 0xFF000000 : 0xFF40007F,
					mask.tintPixel(2, 2, 500d, 0xFF000000, null, null));
			}
		}
	}

	@Test
	public void intersectingFacesSortAtEachPixelEvenWhenBothAreEntirelyInFront()
	{
		BillboardOcclusionMask.Occluder red = BillboardOcclusionMask.Occluder.triangle(
			0, 0, 100f, 16, 0, 300f, 0, 16, 100f, "red", 128, 0xFF0000, null);
		BillboardOcclusionMask.Occluder blue = BillboardOcclusionMask.Occluder.triangle(
			0, 0, 300f, 16, 0, 100f, 0, 16, 300f, "blue", 128, 0x0000FF, null);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.LOW, BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
		{
			for (boolean reverse : new boolean[] {false, true})
			{
				MaskFixture.prepare(mask, reverse ? Arrays.asList(blue, red) : Arrays.asList(red, blue),
					quality, 0, 0, 16, 16);
				assertEquals(0xFF7F0040, mask.tintPixel(1, 1, 500d, 0xFF000000, null, null));
				assertEquals(0xFF40007F, mask.tintPixel(12, 1, 500d, 0xFF000000, null, null));
				// Equal depths apply colours in original occluder index order.
				assertEquals(reverse ? 0xFF7F0040 : 0xFF40007F,
					mask.tintPixel(8, 1, 500d, 0xFF000000, null, null));
			}
		}
	}

	@Test
	public void tintSkipsIgnoredOwnersInvisibleFacesAndGeometryBehindTheSprite()
	{
		TileObject owner = proxy(TileObject.class);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.LOW,
			BillboardOcclusionQuality.MEDIUM, BillboardOcclusionQuality.HIGH})
		{
			MaskFixture.prepare(mask, Arrays.asList(
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 100f, "self", 128, 0xFF0000, owner),
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 100f, "invisible", 255, 0x00FF00, null),
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 500f, "behind", 128, 0x00FF00, null),
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 200f, "blue", 128, 0x0000FF, null)),
				quality, 0, 0, 16, 16);
			assertEquals(0x8000007F, mask.tintPixel(2, 2, 400d, 0x80000000, owner, null));
			assertEquals(0x80000000, mask.tintPixel(2, 2, 200d + mask.occlusionDepthBias(), 0x80000000, owner, null));
			assertEquals(0x80000000, mask.tintPixel(2, 2, Double.NaN, 0x80000000, null, null));
			assertEquals(0x80000000, mask.tintPixel(-1, 2, 400d, 0x80000000, null, null));
		}
	}

	@Test
	public void layerScratchGrowsAndDoesNotLeakAcrossPixelsOrFrames()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.nCopies(20, new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "dark glass", 128, 0, null)),
			BillboardOcclusionQuality.HIGH, 0, 0, 16, 16);
		assertEquals(0xFF010101, mask.tintPixel(2, 2, 100d, 0xFFFFFFFF, null, null));
		assertEquals(0xFFFFFFFF, mask.tintPixel(12, 2, 100d, 0xFFFFFFFF, null, null));
		MaskFixture.prepare(mask, Collections.emptyList(), BillboardOcclusionQuality.HIGH, 0, 0, 16, 16);
		assertEquals(0xFFFFFFFF, mask.tintPixel(2, 2, 100d, 0xFFFFFFFF, null, null));
	}

	@Test
	public void tintedOpaqueBillboardStillOwnsItsPixelOverFartherBillboards()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new BillboardOcclusionMask.Occluder(
			new Rectangle(0, 0, 4, 4), 20f, "canopy", 128, 0x102030, null)),
			BillboardOcclusionQuality.HIGH, 			0, 0, 4, 4, null, null);
		Client client = proxy(
			Client.class,
			method("getCameraY", -1000),
			method("getScale", 512),
			method("getViewportHeight", 4));
		BillboardDepthSurface surface = new BillboardDepthSurface(
			new BillboardDepthCalculator(client),
			0, 0, 0d, 4, new Rectangle(0, -4, 4, 4), new Rectangle(0, 0, 4, 4));
		BillboardFrameBuffer buffer = new BillboardFrameBuffer(mask,  draw -> surface);
		BufferedImage near = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		BufferedImage far = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++)
		{
			for (int x = 0; x < 4; x++)
			{
				near.setRGB(x, y, 0xFFFFFFFF);
				far.setRGB(x, y, 0xFF0000FF);
			}
		}

		buffer.begin(4, 4);
		buffer.blit(new PreparedBillboardDraw(null,
			new BillboardRenderResult(new Rectangle(0, 0, 4, 4), near, new Rectangle(0, 0, 4, 4)), 10), 0, 0, 4, 4, false);
		buffer.blit(new PreparedBillboardDraw(null,
			new BillboardRenderResult(new Rectangle(0, 0, 4, 4), far, new Rectangle(0, 0, 4, 4)), 5), 0, 0, 4, 4, false);

		assertEquals(0xFF889098, buffer.image().getRGB(1, 1));
	}

	@Test
	public void runeLiteHullRetainsItsInteriorAtHighAndLow()
	{
		net.runelite.api.geometry.SimplePolygon hull = new net.runelite.api.geometry.SimplePolygon(
			new int[] {0, 64, 0}, new int[] {0, 0, 64}, 3);
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.HIGH, BillboardOcclusionQuality.LOW})
		{
			BillboardOcclusionMask mask = new BillboardOcclusionMask();
			MaskFixture.prepare(mask, Collections.singletonList(BillboardOcclusionMask.Occluder.vertical(
				hull, 64, 100f, 0, 200f, "runelite-hull")), quality, 0, 0, 64, 64);
			assertTrue(mask.transmittanceAt(20, 20, 300d, null, null) == 0);
			assertFalse(mask.transmittanceAt(48, 48, 300d, null, null) == 0);
			assertEquals(BillboardOcclusionMask.CellResult.OCCLUDED,
				mask.classifySample(mask.sampleX(20), 20, 300d, null, null));
		}
	}
	@Test
	public void verticalFallbackDoesNotFillItsBoundingRectangle()
	{
		Polygon shape = new Polygon(
			new int[] {0, 12, 0}, new int[] {0, 0, 12}, 3);
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(BillboardOcclusionMask.Occluder.vertical(
			shape, 12, 100f, 0, 200f, "wall")),
			BillboardOcclusionQuality.HIGH, 0, 0, 12, 12);
		assertTrue(mask.transmittanceAt(1, 1, 300d, null, null) == 0);
		assertFalse(mask.transmittanceAt(10, 10, 300d, null, null) == 0);
		assertEquals(null, mask.debugAt(10, 10, null, null).source);
	}

	@Test
	public void compositorRefinesTriangleEdgesWithinOneCoarseCell()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(BillboardOcclusionMask.Occluder.triangle(
			0, 0, 20f, 3, 0, 20f, 0, 3, 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH, 0, 0, 4, 4);
		// The center misses this triangle, but the cell must still be considered.
		assertEquals(BillboardOcclusionMask.CellResult.REFINE, mask.classifySample(0, 1, 1000d, null, null));
		Client client = proxy(
			Client.class,
			method("getCameraY", -1000),
			method("getScale", 512),
			method("getViewportHeight", 4));
		BillboardDepthSurface surface =
			new BillboardDepthSurface(
				new BillboardDepthCalculator(client),
				0, 0, 0d, 4, new Rectangle(0, -4, 4, 4), new Rectangle(0, 0, 4, 4));
		BillboardFrameBuffer buffer =
			new BillboardFrameBuffer(mask,
				 draw -> surface);
		BufferedImage sprite = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++)
		{
			for (int x = 0; x < 4; x++) { sprite.setRGB(x, y, 0xFFFFFFFF); }
		}
		buffer.begin(4, 4);
		buffer.blit(new PreparedBillboardDraw(null,
			new BillboardRenderResult(new Rectangle(0, 0, 4, 4),
				sprite, new Rectangle(0, 0, 4, 4)), 1), 0, 0, 4, 4, false);
		assertEquals(0, buffer.image().getRGB(1, 1));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(3, 1));
		assertFalse(mask.transmittanceAt(-1, 1, 1000d, null, null) == 0);

		// Exercise full interior cells as well as refined edges at both reported qualities.
		for (BillboardOcclusionQuality quality : new BillboardOcclusionQuality[] {
			BillboardOcclusionQuality.HIGH, BillboardOcclusionQuality.LOW})
		{
			MaskFixture.prepare(mask, Collections.singletonList(BillboardOcclusionMask.Occluder.triangle(
				0, 0, 20f, 31, 0, 20f, 0, 31, 20f, null, 0, 0xFFFFFF, null)), quality, 0, 0, 32, 32);
			for (int y = 0; y < 32; y++)
			{
				for (int x = 0; x < 32; x++)
				{
					BillboardOcclusionMask.CellResult result = mask.classifySample(mask.sampleX(x), y, 1000d, null, null);
					int[] row = new int[mask.sampleStep()];
					if (result == BillboardOcclusionMask.CellResult.REFINE)
					{
						result = mask.refinedSampleTransmittance(mask.sampleX(x), y, 1000d, row, null, null);
					}
					boolean hidden = result == BillboardOcclusionMask.CellResult.OCCLUDED
						|| (result == BillboardOcclusionMask.CellResult.REFINE
							&& row[mask.sampleOffset(x)] == 0);
					assertEquals(x + y <= 31, hidden);
				}
			}
		}
	}
	@Test
	public void offQualityDoesNotOcclude()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 1f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.OFF,
			0,
			0,
			16,
			16
		);

		assertFalse(mask.transmittanceAt(2, 2, 100d, null, null) == 0);
		assertEquals(0, mask.coveredCellCount());
	}

	@Test
	public void nullQualityDoesNotOcclude()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 1f, null, 0, 0xFFFFFF, null)),
			null,
			0,
			0,
			16,
			16
		);

		assertFalse(mask.transmittanceAt(2, 2, 100d, null, null) == 0);
		assertEquals(0, mask.coveredCellCount());
	}

	@Test
	public void shapeCoverageAndDepthBiasDetermineOcclusion()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		assertTrue(mask.transmittanceAt(2, 2, 40d, null, null) == 0);
		assertFalse(mask.transmittanceAt(2, 2, 28d, null, null) == 0);
		assertFalse(mask.transmittanceAt(12, 12, 40d, null, null) == 0);
		assertEquals(4, mask.coveredCellCount());
	}

	@Test
	public void reportsCoverageOnlyForRowsWithFiniteDepthCells()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 8, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		assertFalse(mask.hasCoverageAt(2));
		assertTrue(mask.hasCoverageAt(10));
	}

	@Test
	public void sampleCellLookupMatchesCanvasLookupForCoarseQuality()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		assertEquals(1, mask.sampleX(6));
		assertEquals(4, mask.sampleStep());
	}

	@Test
	public void triangleDepthIsInterpolatedNearEachVertex()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(BillboardOcclusionMask.Occluder.triangle(0, 0, 10f, 10, 0, 110f, 0, 10, 210f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			12,
			12
		);

		assertEquals(1f / (.8f / 10f + .1f / 110f + .1f / 210f), mask.debugAt(1, 1, null, null).depth, 0.01f);
		assertEquals(1f / (.1f / 10f + .8f / 110f + .1f / 210f), mask.debugAt(8, 1, null, null).depth, 0.01f);
		assertEquals(1f / (.1f / 10f + .1f / 110f + .8f / 210f), mask.debugAt(1, 8, null, null).depth, 0.01f);
	}

	@Test
	public void farPartOfTriangleDoesNotUseNearestVertexDepth()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(BillboardOcclusionMask.Occluder.triangle(0, 0, 10f, 10, 0, 100f, 0, 10, 100f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			12,
			12
		);

		assertTrue(mask.transmittanceAt(1, 1, 50d, null, null) == 0);
		assertFalse(mask.transmittanceAt(8, 1, 50d, null, null) == 0);
	}

	@Test
	public void flatFallbackKeepsConstantDepth()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 12, 12), 25f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			12,
			12
		);

		assertEquals(25f, mask.debugAt(1, 1, null, null).depth, 0.0f);
		assertEquals(25f, mask.debugAt(10, 10, null, null).depth, 0.0f);
	}

	@Test
	public void verticalFallbackTracksPerspectiveDepthByRow()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(BillboardOcclusionMask.Occluder.vertical(
				new Rectangle(0, 0, 12, 12),
				10, 100f,
				0, 200f,
				"vertical-wall")),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			12,
			12
		);

		assertEquals(200f, mask.debugAt(5, 0, null, null).depth, 0.01f);
		assertEquals(133.33f, mask.debugAt(5, 5, null, null).depth, 0.02f);
		assertEquals(100f, mask.debugAt(5, 10, null, null).depth, 0.01f);
		assertEquals("vertical-wall", mask.debugAt(5, 5, null, null).source);
		assertFalse(mask.transmittanceAt(5, 0, 200d, null, null) == 0);
		assertTrue(mask.transmittanceAt(5, 0, 220d, null, null) == 0);
	}

	@Test
	public void coarseVerticalFallbackRecomputesDepthWithinEachMaskRow()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(BillboardOcclusionMask.Occluder.vertical(
				new Rectangle(0, 0, 16, 16),
				16, 100f,
				0, 400f,
				"vertical-wall")),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		for (int y = 0; y < 16; y++)
		{
			double t = (y - 16) / -16.0d;
			double surfaceDepth = 1.0d / (((1.0d - t) / 100.0d) + (t / 400.0d));
			assertEquals(surfaceDepth, mask.debugAt(2, y, null, null).depth, 0.02d);
			assertFalse(mask.transmittanceAt(2, y, surfaceDepth, null, null) == 0);
			assertTrue(mask.transmittanceAt(2, y, surfaceDepth + 20.0d, null, null) == 0);
		}
	}

	@Test
	public void nearestOverlappingOccluderWins()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Arrays.asList(
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null),
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, null, 0, 0xFFFFFF, null)
			),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		assertTrue(mask.transmittanceAt(2, 2, 19d, null, null) == 0);
		assertEquals(4, mask.coveredCellCount());
	}

	@Test
	public void reportsSourceOfNearestOccluder()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Arrays.asList(
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "far-wall", 0, 0xFFFFFF, null),
				new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "near-wall", 0, 0xFFFFFF, null)
			),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);

		assertEquals("near-wall", mask.debugAt(2, 2, null, null).source);
		assertEquals(null, mask.debugAt(12, 12, null, null).source);
	}

	@Test
	public void interestBoundsLimitRasterizedArea()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16,
			new Rectangle(0, 0, 8, 8)
		);

		assertTrue(mask.transmittanceAt(2, 2, 40d, null, null) == 0);
		assertFalse(mask.transmittanceAt(12, 12, 40d, null, null) == 0);
		assertEquals(4, mask.coveredCellCount());
	}

	@Test
	public void activeRegionsSkipGapsInsideUnionBounds()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 32, 8), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			32,
			8,
			new Rectangle(0, 0, 32, 8),
			Arrays.asList(new Rectangle(0, 0, 8, 8), new Rectangle(24, 0, 8, 8))
		);

		assertTrue(mask.transmittanceAt(2, 2, 40d, null, null) == 0);
		assertFalse(mask.transmittanceAt(16, 2, 40d, null, null) == 0);
		assertTrue(mask.transmittanceAt(26, 2, 40d, null, null) == 0);
		assertEquals(8, mask.coveredCellCount());
	}

	@Test
	public void emptyPrepareClearsPreviousMask()
	{
		BillboardOcclusionMask mask = new BillboardOcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new BillboardOcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			BillboardOcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);
		assertTrue(mask.transmittanceAt(2, 2, 40d, null, null) == 0);

		MaskFixture.prepare(mask, Collections.emptyList(), BillboardOcclusionQuality.HIGH, 0, 0, 16, 16);

		assertFalse(mask.transmittanceAt(2, 2, 40d, null, null) == 0);
		assertEquals(0, mask.coveredCellCount());
	}
}
