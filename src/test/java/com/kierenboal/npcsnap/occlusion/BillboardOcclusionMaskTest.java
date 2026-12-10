package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.BillboardDepthSurfaceFixture;
import com.kierenboal.npcsnap.rendering.SceneProjection;
import com.kierenboal.npcsnap.rendering.DepthSurface;
import com.kierenboal.npcsnap.rendering.CanvasPoint;
import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.ProjectedQuad;
import com.kierenboal.npcsnap.rendering.SpriteFrameBuffer;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.rendering.PreparedDraw;
import com.kierenboal.npcsnap.rendering.RenderRequest;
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(wall, 100, "wall", 0, 0, null)),
			OcclusionQuality.LOW, wall.x, wall.y, wall.width, wall.height);
		SceneProjection camera = new SceneProjection(proxy(Client.class, method("getCameraY", -300), method("getScale", 512)));
		camera.beginRender();
		DepthSurface depth = BillboardDepthSurfaceFixture.verticalPlane(camera, 0, 0, 0, 8, sprite, sprite);
		SpriteFrameBuffer frame = new SpriteFrameBuffer(mask, draw -> depth);
		ProjectedQuad quad = ProjectedQuad.create(
			new CanvasPoint(0, 0, 300, 0, 0), new CanvasPoint(24, 0, 300, 0, 0),
			new CanvasPoint(24, 8, 300, 0, 0), new CanvasPoint(0, 8, 300, 0, 0), sprite, sprite);
		BufferedImage pixel = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		pixel.setRGB(0, 0, 0xffffffff);
		for (DrawGeometry geometry : Arrays.asList(DrawGeometry.rectangular(sprite), DrawGeometry.projected(quad)))
		{
			frame.begin(sprite.width, sprite.height);
			frame.blit(new PreparedDraw(null, new RenderResult(geometry, pixel, sprite), 1, null), 0, 0, sprite.width, sprite.height, false, false);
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
		OcclusionMask.Occluder wall = new OcclusionMask.Occluder(viewport, 100, "wall", 0, 0, owner);
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(wall), OcclusionQuality.MEDIUM,
			0, 0, 32, 24, viewport, Collections.singletonList(sprite));
		assertTrue(mask.fullyCovers(sprite, 200, null, null));
		assertFalse(mask.fullyCovers(sprite, 200, owner, null));
		assertFalse(mask.fullyCovers(new Rectangle(6, 5, 19, 12), 200, null, null));
	}

	@Test
	public void grazingTrianglesMatchExactCellRowsAtDepthBoundaries()
	{
		Rectangle viewport = new Rectangle(3, 5, 291, 80);
		java.util.List<OcclusionMask.Occluder> faces = Arrays.asList(
			MaskFixture.triangle(-21, 7, 71, 320, 69, 1300, 133, 41, 280, null, 0, 0xffffff, null),
			MaskFixture.triangle(302, 6, 930, -13, 72, 311, 96, 44, 600, null, 99, 0x226677, null));
		OcclusionMask full = new OcclusionMask(), strip = new OcclusionMask();
		for (OcclusionQuality quality : Arrays.asList(OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH))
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
		OcclusionRegions interest = new OcclusionRegions();
		interest.add(first, viewport);
		interest.add(second, viewport);
		OcclusionMask mask = new OcclusionMask();
		OcclusionMask.Occluder triangle = MaskFixture.triangle(
			-8, 29, 100, 10, 29, 100, -1, 7, 100, null, 0, 0xffffff, null);
		OcclusionMask.Occluder offscreen = new OcclusionMask.Occluder(
			new Rectangle(100, 100, 1, 1), 100, null, 0, 0xffffff, null);
		java.util.List<OcclusionMask.Occluder> faces =
			new java.util.ArrayList<>(Collections.nCopies(600, offscreen));
		faces.add(triangle);
		for (OcclusionQuality quality : Arrays.asList(OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH))
		{
			mask.prepare(faces, quality, interest, false);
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
	public void sparseInterestPreservesWideTriangleAtBothEndsOfTheMask()
	{
		Rectangle viewport = new Rectangle(3, 5, 321, 307);
		Rectangle upper = new Rectangle(15, 21, 22, 20);
		Rectangle lower = new Rectangle(241, 244, 62, 32);
		OcclusionRegions sparse = new OcclusionRegions();
		sparse.add(upper, viewport);
		sparse.add(lower, viewport);
		OcclusionRegions solid = new OcclusionRegions();
		solid.add(sparse.bounds(), viewport);
		OcclusionMask.Occluder face = MaskFixture.triangle(
			-19, 9, 100, 321, 13, 240, 288, 289, 190, null, 120, 0x226677, null);
		OcclusionMask.Occluder outside = new OcclusionMask.Occluder(
			new Rectangle(400, 400, 1, 1), 100, null, 0, 0xffffff, null);
		java.util.List<OcclusionMask.Occluder> faces = new java.util.ArrayList<>(Collections.nCopies(600, outside));
		faces.add(face);
		OcclusionMask reference = new OcclusionMask(), mask = new OcclusionMask();
		for (OcclusionQuality quality : Arrays.asList(OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH))
		{
			reference.prepare(faces, quality, solid, false);
			mask.prepare(faces, quality, sparse, false);
			assertTrue(reference.hasCoverageAt(128));
			assertFalse(mask.hasCoverageAt(128));
			for (Rectangle region : Arrays.asList(upper, lower))
				for (int y = region.y; y < region.y + region.height; y++)
					for (int x = region.x; x < region.x + region.width; x++)
						assertEquals(reference.transmittanceAt(x, y, 400, null, null),
							mask.transmittanceAt(x, y, 400, null, null));
		}
	}

	@Test
	public void emptyFrameClearsPreviousMaskCoverage()
	{
		OcclusionMask mask = new OcclusionMask();
		Rectangle viewport = new Rectangle(32, 16);
		OcclusionRegions interest = new OcclusionRegions();
		interest.add(viewport, viewport);

		mask.prepare(Collections.singletonList(new OcclusionMask.Occluder(viewport, 100, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH, interest, false);
		assertTrue(mask.transmittanceAt(2, 2, 200, null, null) == 0);

		mask.prepare(Collections.emptyList(), OcclusionQuality.HIGH, interest, false);
		assertEquals(0, mask.coveredCellCount());
		assertEquals(255, mask.transmittanceAt(2, 2, 200, null, null));
		assertFalse(mask.hasCoverageAt(2));
	}

	@Test
	public void crowdedFramesMatchGoldenPixelsAtEveryQuality()
	{
		CrowdRenderBenchmark fixture = new CrowdRenderBenchmark(true);
		for (OcclusionQuality quality : OcclusionQuality.values())
		{
			for (boolean debug : new boolean[] {false, true})
			{
				fixture.prepare(quality);
				fixture.composite(debug);
				int hash = quality == OcclusionQuality.OFF ? 0xd191fa28 : debug ? 0xc9993da7 : 0x8b83db4b;
				assertEquals(quality.name(), hash, Arrays.hashCode(fixture.pixels()));
			}
		}
	}

	@Test
	public void currentFramePillarHidesOnlyBodyAndMovingPastItRevealsBodyImmediately()
	{
		Rectangle viewport = new Rectangle(32, 16);
		Rectangle body = new Rectangle(2, 3, 8, 8);
		BufferedImage sprite = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		sprite.setRGB(0, 0, 0xff00ff00);
		PreparedDraw draw = new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(body), sprite, new Rectangle(1, 1)), 2, null);
		draw.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(12, 9, 8, 4)), sprite, new Rectangle(1, 1));
		SceneProjection camera = new SceneProjection(proxy(Client.class, method("getScale", 512)));
		camera.beginRender();
		OcclusionMask mask = new OcclusionMask();
		SpriteFrameBuffer frame = new SpriteFrameBuffer(mask, layer ->
			BillboardDepthSurfaceFixture.verticalPlane(camera, 0, 500, 0, 20, layer.sourceBounds, layer.bounds));
		for (boolean wallInFront : new boolean[] {true, false})
		{
			Rectangle pillar = new Rectangle(wallInFront ? 0 : 22, 0, 12, 16);
			MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(pillar, 100, null, 0, 0xFFFFFF, null)),
				OcclusionQuality.HIGH, 0, 0, viewport.width, viewport.height);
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
		OcclusionMask.Occluder left = new OcclusionMask.Occluder(
			new Rectangle(0, 0, 7, 8), 100f, "left", 0, 0xFFFFFF, null);
		OcclusionMask.Occluder right = new OcclusionMask.Occluder(
			new Rectangle(7, 0, 9, 8), 120f, "right", 0, 0xFFFFFF, null);
		for (OcclusionQuality quality : Arrays.asList(OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH))
		{
			OcclusionMask mask = new OcclusionMask();
			MaskFixture.prepare(mask, Arrays.asList(left, right), quality, 0, 0, 16, 8, region);
			assertTrue(mask.fullyCovers(region, 300, null, null));
			assertFalse(mask.fullyCovers(region, 110, null, null));
			MaskFixture.prepare(mask, Collections.singletonList(left), quality, 0, 0, 16, 8, region);
			assertFalse(mask.fullyCovers(region, 300, null, null));

			TileObject owner = proxy(TileObject.class);
			OcclusionMask.Occluder owned = new OcclusionMask.Occluder(region, 100f, "owned", 0, 0, owner);
			OcclusionMask.Occluder glass = new OcclusionMask.Occluder(region, 80f, "glass", 128, 0xFFFFFF, null);
			MaskFixture.prepare(mask, Arrays.asList(owned, glass), quality, 0, 0, 16, 8, region);
			assertTrue(mask.fullyCovers(region, 300, null, null));
			assertFalse(mask.fullyCovers(region, 300, owner, null));
		}
	}

	@Test
	public void shadowBelowBodySurfaceCutoffStillRespectsSceneryOcclusion()
	{
		Rectangle bounds = new Rectangle(0, 0, 32, 4);
		DrawGeometry geometry = DrawGeometry.projected(ProjectedQuad.create(
			new CanvasPoint(0, 0, 300, 0, 0), new CanvasPoint(32, 0, 300, 0, 0),
			new CanvasPoint(32, 4, 300, 0, 0), new CanvasPoint(0, 4, 300, 0, 0), bounds, bounds));
		BufferedImage body = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
		BufferedImage shadow = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++) for (int x = 0; x < 32; x++) shadow.setRGB(x, y, 0x80000000);
		RenderRequest request = new RenderRequest(
			proxy(Renderable.class, method("getModelHeight", 100)), proxy(Model.class), new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		RenderResult layer = new RenderResult(geometry, shadow, bounds);
		PreparedDraw draw = new PreparedDraw(request,
			new RenderResult(geometry, body, bounds, layer), 1, null, 1, null, 0);
		SceneProjection camera = new SceneProjection(proxy(Client.class));
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
		{
			OcclusionMask mask = new OcclusionMask();
			MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(
				new Rectangle(0, 0, 16, 4), 100f, "wall", 0, 0xFFFFFF, null)), quality,
				0, 0, 32, 4, null, null);
			SpriteFrameBuffer frame = new SpriteFrameBuffer(mask,
				prepared -> DepthSurface.from(camera, prepared, 0));
			for (boolean debug : new boolean[] {false, true})
			{
				frame.begin(32, 4);
				frame.blit(draw, 0, 0, 32, 4, debug, false);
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
		ProjectedQuad quad = ProjectedQuad.create(
			new CanvasPoint(0, 0, 100, 0, 0), new CanvasPoint(8, 0, 300, 0, 0),
			new CanvasPoint(8, 8.0 / 3.0, 300, 0, 0), new CanvasPoint(0, 8, 100, 0, 0),
			imageBounds, imageBounds);
		DrawGeometry geometry = DrawGeometry.projected(quad);
		BufferedImage sprite = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		int[] pixels = new int[64];
		Arrays.fill(pixels, 0xFF804020);
		sprite.setRGB(0, 0, 8, 8, pixels, 0, 8);
		Renderable actor = proxy(Renderable.class, method("getModelHeight", 100));
		RenderRequest request = new RenderRequest(actor, proxy(Model.class), new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		PreparedDraw draw = new PreparedDraw(request,
			new RenderResult(geometry, sprite, imageBounds), 1, null);
		SceneProjection camera = new SceneProjection(proxy(Client.class));
		DepthSurface surface = DepthSurface.from(camera, draw, 0);
		assertTrue("Projected surfaces must support occlusion even with a flat source model", surface.supportsWorldOcclusion());
		assertEquals(quad.depthAt(0.5 / 8.0, 0.5 / 8.0), surface.debugPointAt(0, 0, 8, 8, 1).depth, 1e-8);
		ProjectedQuad.Sample sample = new ProjectedQuad.Sample();
		assertTrue(quad.sample(7.5, 1.5, sample));
		double farDepth = sample.depth;
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
		{
			OcclusionMask mask = new OcclusionMask();
			SpriteFrameBuffer buffer = new SpriteFrameBuffer(mask,
				prepared -> DepthSurface.from(camera, prepared, 0));
			MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(imageBounds,
				180f, "wall", 128, 0x102030, null)), quality, 0, 0, 8, 8, null, null);
			buffer.begin(8, 8);
			buffer.blit(draw, 0, 0, 8, 8, false, false);
			assertEquals("Near side at " + quality, 0xFF804020, buffer.image().getRGB(0, 1));
			assertEquals("Far side at " + quality,
				mask.tintPixel(7, 1, farDepth, 0xFF804020, null, null),
				buffer.image().getRGB(7, 1));
			buffer.begin(8, 8);
			buffer.blit(new PreparedDraw(request, draw.result, 1, null, 1, null, 0), 0, 0, 8, 8, false, false);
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
		SceneProjection depth = new SceneProjection(client);
		BufferedImage sprite = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 8; y++)
		{
			for (int x = 0; x < 8; x++) { sprite.setRGB(x, y, 0xFF804020); }
		}
		OcclusionMask mask = new OcclusionMask();
		SpriteFrameBuffer buffer = new SpriteFrameBuffer(mask,
			draw -> DepthSurface.from(depth, draw, 0));
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.LOW, OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
		{
			for (int frame = 0; frame < 6; frame++)
			{
				vertexY[2] = vertexY[3] = -100;
				RenderRequest request = new RenderRequest(actor, shared, new LocalPoint(0, 0),
					0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
				PreparedDraw draw = new PreparedDraw(request,
					new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 8, 8)), sprite, new Rectangle(-20, -100, 40, 100)), 1, null);
				// A later animated entity/scenery lookup overwrites the shared backing arrays.
				// The displayed sprite and its mask have not changed between these frames.
				vertexY[2] = vertexY[3] = frame % 2 == 0 ? -100 : -1;
				MaskFixture.prepare(mask, Arrays.asList(
					new OcclusionMask.Occluder(new Rectangle(0, 0, 4, 8), 20f, "opaque leaf", 0, 0xFFFFFF, null),
					new OcclusionMask.Occluder(new Rectangle(4, 0, 4, 8), 20f, "translucent leaf", 128, 0x102030, null)),
					quality, 0, 0, 8, 8, null, null);
				buffer.begin(8, 8);
				buffer.blit(draw, 0, 0, 8, 8, false, false);
				assertEquals("Opaque leaf at " + quality + " frame " + frame, 0, buffer.image().getRGB(1, 1));
				assertEquals("Translucent leaf at " + quality + " frame " + frame,
					mask.tintPixel(6, 1, 1000, 0xFF804020, null, null), buffer.image().getRGB(6, 1));
				buffer.begin(8, 8);
				buffer.blit(draw, 0, 0, 8, 8, true, false);
				assertEquals(new java.awt.Color(255, 32, 32, 150).getRGB(), buffer.image().getRGB(1, 1));
				assertEquals(0xFF804020, sprite.getRGB(1, 1));
			}
		}
	}

	@Test
	public void billboardCanIgnoreItsOwnWorldObjectOccluder()
	{
		TileObject owner = proxy(TileObject.class);
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "self", 0, 0xFFFFFF, owner)),
			OcclusionQuality.HIGH, 0, 0, 8, 8);

		assertTrue(mask.transmittanceAt(2, 2, 100d, null, null) == 0);
		assertEquals(OcclusionMask.CellResult.REFINE, mask.classifySample(0, 2, 100d, owner, null));
		assertFalse(mask.transmittanceAt(2, 2, 100d, owner, null) == 0);

		MaskFixture.prepare(mask, Arrays.asList(
			new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "self", 0, 0xFFFFFF, owner),
			new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "other", 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH, 0, 0, 8, 8);
		assertTrue(mask.transmittanceAt(2, 2, 100d, owner, null) == 0);
	}

	@Test
	public void transparentSceneryAttenuatesAndTints()
	{
		OcclusionMask mask = new OcclusionMask();
		OcclusionMask.Occluder translucent = new OcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "canopy", 128, 0xFFFFFF, null);
		MaskFixture.prepare(mask, Collections.singletonList(translucent), OcclusionQuality.HIGH,
			0, 0, 8, 8, null, null);

		assertEquals(OcclusionMask.CellResult.REFINE, mask.classifySample(0, 2, 40d, null, null));
		assertEquals(128, mask.transmittanceAt(2, 2, 40d, null, null));
		assertEquals(0xFFFF7F7F, mask.tintPixel(2, 2, 40d, 0xFFFF0000, null, null));
		assertFalse(mask.transmittanceAt(2, 2, 40d, null, null) == 0);

	}

	@Test
	public void overlappingTransparentFacesMultiplyTheirTransmission()
	{
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Arrays.asList(
			new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "front", 128, 0xFFFFFF, null),
			new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "back", 128, 0xFFFFFF, null)),
			OcclusionQuality.HIGH, 			0, 0, 8, 8, null, null);

		assertEquals(64, mask.transmittanceAt(2, 2, 40d, null, null));
	}

	@Test
	public void faceColoursBlendNormallyAndPreserveSpriteAlphaAtEveryQuality()
	{
		OcclusionMask mask = new OcclusionMask();
		int[] colours = {0x000000, 0x102030, 0xFFFFFF};
		int[] expected = {0x402010, 0x483028, 0xBF9F8F};
		for (OcclusionQuality quality : OcclusionQuality.values())
		{
			for (int i = 0; i < colours.length; i++)
			{
				MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(
					new Rectangle(0, 0, 16, 16), 20f, "glass", 128, colours[i], null)),
					quality, 0, 0, 16, 16);
				for (int alpha : new int[] {0x80, 0xFF})
				{
					int source = (alpha << 24) | 0x804020;
					assertEquals("Colour " + i + " at " + quality,
						quality == OcclusionQuality.OFF ? source : (alpha << 24) | expected[i],
						mask.tintPixel(2, 2, 100d, source, null, null));
				}
			}
		}
	}

	@Test
	public void differentlyColouredLayersUseDepthRatherThanCollectionOrder()
	{
		OcclusionMask.Occluder red = new OcclusionMask.Occluder(
			new Rectangle(0, 0, 16, 16), 200f, "far red", 128, 0xFF0000, null);
		OcclusionMask.Occluder blue = new OcclusionMask.Occluder(
			new Rectangle(0, 0, 16, 16), 100f, "near blue", 128, 0x0000FF, null);
		OcclusionMask mask = new OcclusionMask();
		for (OcclusionQuality quality : OcclusionQuality.values())
		{
			for (boolean reverse : new boolean[] {false, true})
			{
				MaskFixture.prepare(mask, reverse ? Arrays.asList(blue, red) : Arrays.asList(red, blue),
					quality, 0, 0, 16, 16);
				assertEquals("Layer order at " + quality,
					quality == OcclusionQuality.OFF ? 0xFF000000 : 0xFF40007F,
					mask.tintPixel(2, 2, 500d, 0xFF000000, null, null));
			}
		}
	}

	@Test
	public void intersectingFacesSortAtEachPixelEvenWhenBothAreEntirelyInFront()
	{
		OcclusionMask.Occluder red = MaskFixture.triangle(
			0, 0, 100f, 16, 0, 300f, 0, 16, 100f, "red", 128, 0xFF0000, null);
		OcclusionMask.Occluder blue = MaskFixture.triangle(
			0, 0, 300f, 16, 0, 100f, 0, 16, 300f, "blue", 128, 0x0000FF, null);
		OcclusionMask mask = new OcclusionMask();
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.LOW, OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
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
		OcclusionMask mask = new OcclusionMask();
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.LOW,
			OcclusionQuality.MEDIUM, OcclusionQuality.HIGH})
		{
			MaskFixture.prepare(mask, Arrays.asList(
				new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 100f, "self", 128, 0xFF0000, owner),
				new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 100f, "invisible", 255, 0x00FF00, null),
				new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 500f, "behind", 128, 0x00FF00, null),
				new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 200f, "blue", 128, 0x0000FF, null)),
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.nCopies(20, new OcclusionMask.Occluder(
			new Rectangle(0, 0, 8, 8), 20f, "dark glass", 128, 0, null)),
			OcclusionQuality.HIGH, 0, 0, 16, 16);
		assertEquals(0xFF010101, mask.tintPixel(2, 2, 100d, 0xFFFFFFFF, null, null));
		assertEquals(0xFFFFFFFF, mask.tintPixel(12, 2, 100d, 0xFFFFFFFF, null, null));
		MaskFixture.prepare(mask, Collections.emptyList(), OcclusionQuality.HIGH, 0, 0, 16, 16);
		assertEquals(0xFFFFFFFF, mask.tintPixel(2, 2, 100d, 0xFFFFFFFF, null, null));
	}

	@Test
	public void tintedOpaqueBillboardStillOwnsItsPixelOverFartherBillboards()
	{
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(new OcclusionMask.Occluder(
			new Rectangle(0, 0, 4, 4), 20f, "canopy", 128, 0x102030, null)),
			OcclusionQuality.HIGH, 			0, 0, 4, 4, null, null);
		Client client = proxy(
			Client.class,
			method("getCameraY", -1000),
			method("getScale", 512),
			method("getViewportHeight", 4));
		DepthSurface surface = BillboardDepthSurfaceFixture.verticalPlane(
			new SceneProjection(client),
			0, 0, 0d, 4, new Rectangle(0, -4, 4, 4), new Rectangle(0, 0, 4, 4));
		SpriteFrameBuffer buffer = new SpriteFrameBuffer(mask,  draw -> surface);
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
		buffer.blit(new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 4, 4)), near, new Rectangle(0, 0, 4, 4)), 10, null), 0, 0, 4, 4, false, false);
		buffer.blit(new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 4, 4)), far, new Rectangle(0, 0, 4, 4)), 5, null), 0, 0, 4, 4, false, false);

		assertEquals(0xFF889098, buffer.image().getRGB(1, 1));
	}

	@Test
	public void runeLiteHullRetainsItsInteriorAtHighAndLow()
	{
		net.runelite.api.geometry.SimplePolygon hull = new net.runelite.api.geometry.SimplePolygon(
			new int[] {0, 64, 0}, new int[] {0, 0, 64}, 3);
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.HIGH, OcclusionQuality.LOW})
		{
			OcclusionMask mask = new OcclusionMask();
			MaskFixture.prepare(mask, Collections.singletonList(OcclusionMask.Occluder.vertical(
				hull, 64, 100f, 0, 200f, "runelite-hull", null)), quality, 0, 0, 64, 64);
			assertTrue(mask.transmittanceAt(20, 20, 300d, null, null) == 0);
			assertFalse(mask.transmittanceAt(48, 48, 300d, null, null) == 0);
			assertEquals(OcclusionMask.CellResult.OCCLUDED,
				mask.classifySample(mask.sampleX(20), 20, 300d, null, null));
		}
	}
	@Test
	public void verticalFallbackDoesNotFillItsBoundingRectangle()
	{
		Polygon shape = new Polygon(
			new int[] {0, 12, 0}, new int[] {0, 0, 12}, 3);
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(OcclusionMask.Occluder.vertical(
			shape, 12, 100f, 0, 200f, "wall", null)),
			OcclusionQuality.HIGH, 0, 0, 12, 12);
		assertTrue(mask.transmittanceAt(1, 1, 300d, null, null) == 0);
		assertFalse(mask.transmittanceAt(10, 10, 300d, null, null) == 0);
		assertEquals(null, mask.debugAt(10, 10, null, null).source);
	}

	@Test
	public void compositorRefinesTriangleEdgesWithinOneCoarseCell()
	{
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask, Collections.singletonList(MaskFixture.triangle(
			0, 0, 20f, 3, 0, 20f, 0, 3, 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH, 0, 0, 4, 4);
		// The center misses this triangle, but the cell must still be considered.
		assertEquals(OcclusionMask.CellResult.REFINE, mask.classifySample(0, 1, 1000d, null, null));
		Client client = proxy(
			Client.class,
			method("getCameraY", -1000),
			method("getScale", 512),
			method("getViewportHeight", 4));
		DepthSurface surface =
			BillboardDepthSurfaceFixture.verticalPlane(
				new SceneProjection(client),
				0, 0, 0d, 4, new Rectangle(0, -4, 4, 4), new Rectangle(0, 0, 4, 4));
		SpriteFrameBuffer buffer =
			new SpriteFrameBuffer(mask,
				 draw -> surface);
		BufferedImage sprite = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++)
		{
			for (int x = 0; x < 4; x++) { sprite.setRGB(x, y, 0xFFFFFFFF); }
		}
		buffer.begin(4, 4);
		buffer.blit(new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 4, 4)),
				sprite, new Rectangle(0, 0, 4, 4)), 1, null), 0, 0, 4, 4, false, false);
		assertEquals(0, buffer.image().getRGB(1, 1));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(3, 1));
		assertFalse(mask.transmittanceAt(-1, 1, 1000d, null, null) == 0);

		// Exercise full interior cells as well as refined edges at both reported qualities.
		for (OcclusionQuality quality : new OcclusionQuality[] {
			OcclusionQuality.HIGH, OcclusionQuality.LOW})
		{
			MaskFixture.prepare(mask, Collections.singletonList(MaskFixture.triangle(
				0, 0, 20f, 31, 0, 20f, 0, 31, 20f, null, 0, 0xFFFFFF, null)), quality, 0, 0, 32, 32);
			for (int y = 0; y < 32; y++)
			{
				for (int x = 0; x < 32; x++)
				{
					OcclusionMask.CellResult result = mask.classifySample(mask.sampleX(x), y, 1000d, null, null);
					int[] row = new int[mask.sampleStep()];
					if (result == OcclusionMask.CellResult.REFINE)
					{
						result = mask.refinedSampleTransmittance(mask.sampleX(x), y, 1000d, row, null, null);
					}
					boolean hidden = result == OcclusionMask.CellResult.OCCLUDED
						|| (result == OcclusionMask.CellResult.REFINE
							&& row[mask.sampleOffset(x)] == 0);
					assertEquals(x + y <= 31, hidden);
				}
			}
		}
	}
	@Test
	public void offQualityDoesNotOcclude()
	{
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 1f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.OFF,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 1f, null, 0, 0xFFFFFF, null)),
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 8, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(MaskFixture.triangle(0, 0, 10f, 10, 0, 110f, 0, 10, 210f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(MaskFixture.triangle(0, 0, 10f, 10, 0, 100f, 0, 10, 100f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 12, 12), 25f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(OcclusionMask.Occluder.vertical(
				new Rectangle(0, 0, 12, 12),
				10, 100f,
				0, 200f,
				"vertical-wall", null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(OcclusionMask.Occluder.vertical(
				new Rectangle(0, 0, 16, 16),
				16, 100f,
				0, 400f,
				"vertical-wall", null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Arrays.asList(
				new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null),
				new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, null, 0, 0xFFFFFF, null)
			),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Arrays.asList(
				new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, "far-wall", 0, 0xFFFFFF, null),
				new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 10f, "near-wall", 0, 0xFFFFFF, null)
			),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 16, 16), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 32, 8), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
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
		OcclusionMask mask = new OcclusionMask();
		MaskFixture.prepare(mask,
			Collections.singletonList(new OcclusionMask.Occluder(new Rectangle(0, 0, 8, 8), 20f, null, 0, 0xFFFFFF, null)),
			OcclusionQuality.HIGH,
			0,
			0,
			16,
			16
		);
		assertTrue(mask.transmittanceAt(2, 2, 40d, null, null) == 0);

		MaskFixture.prepare(mask, Collections.emptyList(), OcclusionQuality.HIGH, 0, 0, 16, 16);

		assertFalse(mask.transmittanceAt(2, 2, 40d, null, null) == 0);
		assertEquals(0, mask.coveredCellCount());
	}
}
