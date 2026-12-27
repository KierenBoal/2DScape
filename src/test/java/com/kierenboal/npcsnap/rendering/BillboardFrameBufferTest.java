package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.RenderUpscale;
import com.kierenboal.npcsnap.occlusion.OcclusionMask;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BillboardFrameBufferTest
{
	@Test
	public void filteredRectanglesAndProjectedQuadsMatchExportSampling() throws Exception
	{
		BufferedImage sprite = image(2, 2, new int[]{0xffff0000, 0, 0, 0xffffffff});
		Rectangle source = new Rectangle(2, 2);
		Rectangle bounds = new Rectangle(8, 8);
		DrawGeometry quad = DrawGeometry.projected(ProjectedQuad.create(
			point(0, 0, 100), point(8, 0, 100), point(8, 8, 100), point(0, 8, 100), source, source));
		SpriteFrameBuffer frame = buffer();
		for (RenderUpscale mode : RenderUpscale.values())
		{
			int[] expected = framePixels(SpriteSampler.upscale(sprite, mode, 4));
			for (DrawGeometry geometry : new DrawGeometry[]{DrawGeometry.rectangular(bounds), quad})
			{
				PreparedDraw layer = draw(sprite, geometry, 1);
				layer.result.rowSpans = com.kierenboal.npcsnap.state.CachedBillboard.opaqueRowSpans(sprite);
				frame.begin(8, 8, mode);
				frame.blit(layer, 0, 0, 8, 8, false, true);
				int[] actual = framePixels(frame.image());
				if (geometry.projectedQuad == null || mode == RenderUpscale.NEAREST_NEIGHBOR)
				{
					assertArrayEquals(mode.toString(), expected, actual);
				}
				else
				{
					// The homography can round interpolated channel halves in the other direction.
					for (int i = 0; i < expected.length; i++)
					{
						for (int shift = 0; shift < 32; shift += 8)
						{
							int delta = ((expected[i] >>> shift) & 255) - ((actual[i] >>> shift) & 255);
							assertTrue(mode + " pixel " + i + " channel " + shift, Math.abs(delta) <= 1);
						}
					}
				}
			}
		}
	}

	@Test
	public void offscreenBodyKeepsVisibleOutlineAndShadow()
	{
		BufferedImage sprite = image(1, 1, new int[]{0xffffffff});
		PreparedDraw layer = draw(sprite, new Rectangle(-2, 2, 2, 2), 1);
		layer.highlight = java.awt.Color.YELLOW;
		layer.highlightWidth = 2;
		layer.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(5, 5, 1, 1)), sprite, new Rectangle(1, 1));
		SpriteFrameBuffer frame = buffer();
		frame.begin(8, 8);
		frame.blit(layer, 0, 0, 8, 8, false, true);
		assertEquals(0xffffff00, frame.image().getRGB(0, 2));
		assertEquals(0xffffffff, frame.image().getRGB(5, 5));
	}

	@Test
	public void transparentMarginsMatchClippedScaledRows()
	{
		BufferedImage sprite = image(4, 3, new int[]{0, 0, 0, 0, 0, 0x80881234, 0xff123456, 0, 0, 0, 0, 0});
		for (int width : new int[]{3, 11, 29})
		{
			PreparedDraw layer = draw(sprite, new Rectangle(-2, 1, width, 11), 1);
			SpriteFrameBuffer frame = buffer();
			frame.begin(16, 14);
			frame.blit(layer, 0, 0, 16, 14, false, false);
			int[] expected = framePixels(frame.image());
			layer.result.rowSpans = com.kierenboal.npcsnap.state.CachedBillboard.opaqueRowSpans(sprite);
			frame.begin(16, 14);
			frame.blit(layer, 0, 0, 16, 14, false, false);
			assertArrayEquals(expected, framePixels(frame.image()));
		}
	}

	@Test
	public void opaqueBlockSkipsMatchPerPixelPainting()
	{
		Rectangle viewport = new Rectangle(7, 9, 161, 23);
		BufferedImage solid = image(1, 1, new int[] {0xff114477});
		BufferedImage cutout = image(5, 1, new int[] {0xff227733, 0, 0x90663311, 0xff118844, 0xff654321});
		PreparedDraw front = draw(cutout, viewport, 10);
		PreparedDraw projected = draw(solid, DrawGeometry.projected(ProjectedQuad.create(
			point(8, 10, 100), point(153, 10, 100), point(157, 26, 100), point(12, 26, 100),
			new Rectangle(1, 1), new Rectangle(1, 1))), 9);
		PreparedDraw sameOrder = draw(cutout, viewport, 9);
		PreparedDraw back = draw(solid, new Rectangle(20, 13, 128, 7), 1);
		back.highlight = java.awt.Color.YELLOW;
		back.highlightWidth = 2;
		back.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(11, 27, 100, 4)), cutout, new Rectangle(5, 1));
		SpriteFrameBuffer reference = buffer(), optimized = buffer();
		for (SpriteFrameBuffer frame : new SpriteFrameBuffer[] {reference, optimized})
		{
			frame.begin(viewport.width, viewport.height);
			frame.blitAll(List.of(back, sameOrder, projected, front), viewport.x, viewport.y,
				viewport.width, viewport.height, false, frame == optimized);
		}
		org.junit.Assert.assertTrue(optimized.skippedPixels() > 0);
		assertArrayEquals(framePixels(reference.image()), framePixels(optimized.image()));
	}

	@Test
	public void partialPresentationMatchesFullImageAcrossMovesResizesAndEmptyFrames()
	{
		SpriteFrameBuffer frame = buffer();
		BufferedImage sprite = image(1, 1, new int[] {0xff553311});
		for (int i = 0; i < 5; i++)
		{
			int width = i < 3 ? 96 : 57;
			frame.begin(width, 36);
			assertArrayEquals(new int[width * 36], framePixels(frame.image()));
			if (i != 2)
			{
				PreparedDraw layer = draw(sprite, new Rectangle(2 + i * 13, 10, 12, 10), 4);
				layer.highlight = java.awt.Color.YELLOW;
				layer.highlightWidth = 3;
				layer.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(15, 22, 9, 7)), sprite, new Rectangle(1, 1));
				frame.blit(layer, 5, 8, width, 36, false, true);
			}
			BufferedImage full = new BufferedImage(110, 50, BufferedImage.TYPE_INT_RGB);
			BufferedImage partial = new BufferedImage(110, 50, BufferedImage.TYPE_INT_RGB);
			java.awt.Graphics2D g = full.createGraphics(), h = partial.createGraphics();
			g.drawImage(frame.image(), 5, 8, null);
			frame.present(h, 5, 8, null);
			g.dispose();
			h.dispose();
			assertArrayEquals(framePixels(full), framePixels(partial));
		}
	}

	private static int[] framePixels(BufferedImage image)
	{
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}

	@Test
	public void highlightUsesScreenPixelsAndRespectsColorAlphaFeatherAndForeground()
	{
		SpriteFrameBuffer frame = buffer();
		PreparedDraw target = draw(image(1, 1, new int[] {0xff00ff00}), new Rectangle(1, 2, 2, 2), 3);
		target.highlight = new java.awt.Color(0x90ff0000, true);
		target.highlightWidth = 2;
		frame.begin(6, 6);
		frame.blit(target, 0, 0, 6, 6, false, false);
		assertEquals(0x90ff0000, frame.image().getRGB(4, 2));
		assertEquals(0, frame.image().getRGB(5, 2));
		assertEquals(0xff00ff00, frame.image().getRGB(1, 2));
		target.highlightFeather = 4;
		frame.begin(6, 6);
		frame.blit(draw(image(1, 1, new int[] {0xff0000ff}), new Rectangle(3, 2, 1, 1), 5), 0, 0, 6, 6, false, false);
		frame.blit(target, 0, 0, 6, 6, false, false);
		assertEquals(0xff0000ff, frame.image().getRGB(3, 2));
		assertEquals(0x30ff0000, frame.image().getRGB(4, 2));
	}

	@Test
	public void foregroundShadowStaysBehindEverySprite()
	{
		PreparedDraw rear = draw(image(2, 1, new int[] {0xFFFF0000, 0x80FF0000}), new Rectangle(0, 0, 2, 1), 1);
		PreparedDraw front = draw(image(1, 1, new int[] {0xFF00FF00}), new Rectangle(3, 0, 1, 1), 2);
		front.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 4, 1)),
			image(1, 1, new int[] {0x80000000}), new Rectangle(1, 1));
		SpriteFrameBuffer frame = buffer();
		frame.begin(4, 1);

		frame.blitAll(List.of(rear, front), 0, 0, 4, 1, false, true);

		assertArrayEquals(new int[] {0xFFFF0000, 0xBFAA0000, 0x80000000, 0xFF00FF00}, framePixels(frame.image()));
	}

	@Test
	public void selectedFilterSmoothsShadowAlphaBehindTheSprite()
	{
		PreparedDraw sprite = draw(image(1, 1, new int[]{0xff00ff00}), new Rectangle(3, 0, 1, 1), 2);
		sprite.shadow = new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 4, 1)),
			image(2, 1, new int[]{0x80000000, 0}), new Rectangle(2, 1));
		SpriteFrameBuffer frame = buffer();
		frame.begin(4, 1, RenderUpscale.BILINEAR);
		frame.blitAll(List.of(sprite), 0, 0, 4, 1, false, true);

		assertArrayEquals(new int[]{0x80000000, 0x60000000, 0x20000000, 0xff00ff00}, framePixels(frame.image()));
	}

	@Test
	public void shadowsIgnoreSurfaceCutoffWhileBodyStillClips()
	{
		Rectangle bodyBounds = new Rectangle(0, 0, 1, 4);
		BufferedImage body = image(1, 4, new int[] {0xFF00FF00, 0xFF00FF00, 0xFF00FF00, 0xFF00FF00});
		RenderResult cast = new RenderResult(DrawGeometry.rectangular(new Rectangle(1, 2, 1, 2)),
			image(1, 2, new int[] {0x80000000, 0x80000000}), new Rectangle(1, 2));
		RenderResult contact = new RenderResult(
			DrawGeometry.rectangular(new Rectangle(2, 2, 1, 2)),
			image(1, 2, new int[] {0x90000000, 0x90000000}), new Rectangle(1, 2), cast);
		RenderResult result = new RenderResult(
			DrawGeometry.rectangular(bodyBounds), body, bodyBounds, contact);
		for (int cutoff : new int[] {0, 2})
		{
			PreparedDraw draw = new PreparedDraw(null, result, 7, null, cutoff, null, 0);
			assertEquals(cutoff, draw.surfaceOcclusionRow);
			for (PreparedDraw shadow = draw.shadowDraw(); shadow != null; shadow = shadow.shadowDraw())
			{
				assertEquals(Integer.MAX_VALUE, shadow.surfaceOcclusionRow);
				assertEquals(0, shadow.paintOrder);
				assertEquals(draw.occlusionIgnoredTileObject, shadow.occlusionIgnoredTileObject);
			}
			for (boolean debug : new boolean[] {false, true})
			{
				SpriteFrameBuffer frame = buffer();
				frame.begin(3, 4);
				frame.blit(draw, 0, 0, 3, 4, debug, false);
				for (int y = 0; y < 4; y++)
				{
					assertEquals(y < cutoff ? 0xFF00FF00 : debug
						? new java.awt.Color(255, 32, 32, 150).getRGB() : 0, frame.image().getRGB(0, y));
					assertEquals(y < 2 ? 0 : 0x80000000, frame.image().getRGB(1, y));
					assertEquals(y < 2 ? 0 : 0x90000000, frame.image().getRGB(2, y));
				}
			}
		}
	}

	@Test
	public void surfaceOcclusionSkipsLowerRowsWithoutMovingOrCroppingTheCachedImage()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 4);
		BufferedImage source = image(1, 4, new int[] {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF});
		Rectangle bounds = new Rectangle(10, 20, 1, 4);
		RenderResult result = new RenderResult(DrawGeometry.rectangular(bounds), source, new Rectangle(0, 0, 1, 4));
		buffer.blit(new PreparedDraw(null, result, 1, null, 22, null, 0), 10, 20, 1, 4, false, false);
		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
		assertEquals(0xFF00FF00, buffer.image().getRGB(0, 1));
		assertEquals(0, buffer.image().getRGB(0, 2));
		assertEquals(0, buffer.image().getRGB(0, 3));
		assertEquals(0xFF0000FF, source.getRGB(0, 2));
		assertEquals(new Rectangle(10, 20, 1, 4), result.bounds);
		// A shallower NPC/cutoff can retain three quarters of the same sprite.
		buffer.begin(1, 4);
		buffer.blit(new PreparedDraw(null, result, 1, null, 23, null, 0), 10, 20, 1, 4, false, false);
		assertEquals(0xFF0000FF, buffer.image().getRGB(0, 2));
		assertEquals(0, buffer.image().getRGB(0, 3));
	}

	@Test
	public void fullySubmergedSpritesDoNotHideFartherSpritesOrWritePaintOrder()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		PreparedDraw submerged = new PreparedDraw(null,
			new RenderResult(DrawGeometry.rectangular(new Rectangle(0, 0, 1, 1)), image(1, 1, new int[] {0xFFFF0000}), new Rectangle(1, 1)),
			10, null, 0, null, 0);
		buffer.blit(submerged, 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFF0000FF}), new Rectangle(0, 0, 1, 1), 5), 0, 0, 1, 1, false, false);
		assertEquals(0xFF0000FF, buffer.image().getRGB(0, 0));
	}

	@Test
	public void surfaceOcclusionHonorsShearAndTheExistingOccludedPixelDebugMode()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(3, 2);
		DrawGeometry geometry = DrawGeometry.sheared(
			new Rectangle(0, 0, 2, 2), 1.0d, 0.0d, 2.0d, 1.0d, 0.0d);
		BufferedImage source = image(2, 2, new int[] {0xFFFF0000, 0xFFFF0000, 0xFFFF0000, 0xFFFF0000});
		PreparedDraw submerged = new PreparedDraw(null,
			new RenderResult(geometry, source, new Rectangle(2, 2)), 1, null, 1, null, 0);
		buffer.blit(submerged, 0, 0, 3, 2, false, false);
		assertEquals(0xFFFF0000, buffer.image().getRGB(1, 0));
		assertEquals(0, buffer.image().getRGB(0, 1));
		buffer.begin(3, 2);
		buffer.blit(submerged, 0, 0, 3, 2, true, false);
		assertEquals(new java.awt.Color(255, 32, 32, 150).getRGB(), buffer.image().getRGB(0, 1));
		assertEquals(0, buffer.image().getRGB(2, 1));
	}
	@Test
	public void blitsOpaqueAndTransparentPixelsIntoViewportBuffer()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(2, 2);
		BufferedImage source = image(2, 2, new int[] {
			0xFFFF0000, 0,
			0x8000FF00, 0xFF0000FF
		});

		buffer.blit(draw(source, new Rectangle(0, 0, 2, 2), 1), 0, 0, 2, 2, false, false);

		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
		assertEquals(0, buffer.image().getRGB(1, 0));
		assertEquals(0x8000FF00, buffer.image().getRGB(0, 1));
		assertEquals(0xFF0000FF, buffer.image().getRGB(1, 1));
	}

	@Test
	public void higherOpaquePaintOrderProtectsDestinationPixel()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFF0000}), new Rectangle(0, 0, 1, 1), 10), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFF0000FF}), new Rectangle(0, 0, 1, 1), 5), 0, 0, 1, 1, false, false);

		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
	}

	@Test
	public void transparentForegroundBlendsOverFartherOpaquePixel()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(draw(image(1, 1, new int[] {0x80FF0000}), new Rectangle(0, 0, 1, 1), 10), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFF0000FF}), new Rectangle(0, 0, 1, 1), 5), 0, 0, 1, 1, false, false);

		assertEquals(0xFF80007F, buffer.image().getRGB(0, 0));
	}

	@Test
	public void fartherTransparentPixelCannotDrawOverNearerOpaquePixel()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFF0000}), new Rectangle(0, 0, 1, 1), 10), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0x8000FF00}), new Rectangle(0, 0, 1, 1), 5), 0, 0, 1, 1, false, false);

		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
	}

	@Test
	public void multipleTransparentLayersCombineNearestToFarthest()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(draw(image(1, 1, new int[] {0x80FF0000}), new Rectangle(0, 0, 1, 1), 10), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0x8000FF00}), new Rectangle(0, 0, 1, 1), 8), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFF0000FF}), new Rectangle(0, 0, 1, 1), 5), 0, 0, 1, 1, false, false);

		assertEquals(0xFF7F3F40, buffer.image().getRGB(0, 0));
	}

	@Test
	public void beginClearsReusedBuffersAndResizeRecreatesThem()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFFFFFF}), new Rectangle(0, 0, 1, 1), 1), 0, 0, 1, 1, false, false);
		buffer.begin(1, 1);
		assertEquals(0, buffer.image().getRGB(0, 0));

		buffer.begin(3, 2);
		assertEquals(3, buffer.image().getWidth());
		assertEquals(2, buffer.image().getHeight());
	}

	@Test
	public void clippingUsesCanvasViewportOffsets()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(2, 2);
		BufferedImage source = image(2, 2, new int[] {
			0xFFFF0000, 0xFF00FF00,
			0xFF0000FF, 0xFFFFFFFF
		});

		buffer.blit(draw(source, new Rectangle(9, 19, 2, 2), 1), 10, 20, 2, 2, false, false);

		assertEquals(0xFFFFFFFF, buffer.image().getRGB(0, 0));
		assertEquals(0, buffer.image().getRGB(1, 1));
	}

	@Test
	public void ignoresNullInvalidAndOffscreenDraws()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(1, 1);
		buffer.blit(null, 0, 0, 1, 1, false, false);
		buffer.blit(new PreparedDraw(null, null, 0, null), 0, 0, 1, 1, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFFFFFF}), new Rectangle(5, 5, 1, 1), 1), 0, 0, 1, 1, false, false);

		assertEquals(0, buffer.image().getRGB(0, 0));
	}

	@Test
	public void blitsNegativeHorizontalShearByInverseMappingRows()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(3, 2);
		BufferedImage source = image(2, 2, new int[] {
			0xFFFF0000, 0xFF00FF00,
			0xFF0000FF, 0xFFFFFFFF
		});
		DrawGeometry geometry = DrawGeometry.sheared(
			new Rectangle(1, 0, 2, 2), 2.0d, 0.0d, 2.0d, -1.0d, 0.0d);

		buffer.blit(draw(source, geometry, 1), 0, 0, 3, 2, false, false);

		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
		assertEquals(0xFF00FF00, buffer.image().getRGB(1, 0));
		assertEquals(0, buffer.image().getRGB(2, 0));
		assertEquals(0, buffer.image().getRGB(0, 1));
		assertEquals(0xFF0000FF, buffer.image().getRGB(1, 1));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(2, 1));
	}

	@Test
	public void blitsPositiveHorizontalShearWithoutChangingSourcePixels()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(3, 2);
		BufferedImage source = image(2, 2, new int[] {
			0xFFFF0000, 0xFF00FF00,
			0xFF0000FF, 0xFFFFFFFF
		});
		DrawGeometry geometry = DrawGeometry.sheared(
			new Rectangle(0, 0, 2, 2), 1.0d, 0.0d, 2.0d, 1.0d, 0.0d);

		buffer.blit(draw(source, geometry, 1), 0, 0, 3, 2, false, false);

		assertEquals(0, buffer.image().getRGB(0, 0));
		assertEquals(0xFFFF0000, buffer.image().getRGB(1, 0));
		assertEquals(0xFF00FF00, buffer.image().getRGB(2, 0));
		assertEquals(0xFF0000FF, buffer.image().getRGB(0, 1));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(1, 1));
		assertEquals(0, buffer.image().getRGB(2, 1));
	}

	private static SpriteFrameBuffer buffer()
	{
		return new SpriteFrameBuffer(
			new OcclusionMask(),
			draw -> DepthSurface.invalid());
	}

	@Test
	public void subpixelLeanDoesNotSwitchSamplingRulesOrMakeAScaledSpriteShimmer()
	{
		BufferedImage source = image(3, 3, new int[] {
			0xFFFF0000, 0xFF00FF00, 0xFF0000FF,
			0xFFAAAAAA, 0xFFBBBBBB, 0xFFCCCCCC,
			0xFF123456, 0xFF789ABC, 0xFFABCDEF
		});
		Rectangle bounds = new Rectangle(1, 0, 4, 4);
		SpriteFrameBuffer reference = buffer();
		reference.begin(6, 4);
		reference.blit(draw(source, bounds, 1), 0, 0, 6, 4, false, false);
		for (double topOffset : new double[] {-0.51d, -0.49d, -0.001d, 0.0d, 0.001d, 0.49d, 0.51d})
		{
			SpriteFrameBuffer actual = buffer();
			actual.begin(6, 4);
			DrawGeometry geometry = DrawGeometry.sheared(bounds, 3.0d, 0.0d, 4.0d, topOffset, 0.0d);
			actual.blit(draw(source, geometry, 1), 0, 0, 6, 4, false, false);
			for (int y = 0; y < 4; y++)
			{
				for (int x = 0; x < 6; x++)
				{
					assertEquals(reference.image().getRGB(x, y), actual.image().getRGB(x, y));
				}
			}
		}
	}

	@Test
	public void skewCanBringAnOtherwiseOffscreenSpriteIntoView()
	{
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(2, 2);
		DrawGeometry geometry = DrawGeometry.sheared(
			new Rectangle(-2, 0, 2, 2), -1.0d, 0.0d, 2.0d, 1.0d, 0.0d);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFF0000}), geometry, 1), 0, 0, 2, 2, false, false);
		assertEquals(0xFFFF0000, buffer.image().getRGB(0, 0));
		assertEquals(0, buffer.image().getRGB(0, 1));
	}

	@Test
	public void projectedQuadPreservesNearestNeighbourPixelsAndTransparentLayerOrder()
	{
		Rectangle rect = new Rectangle(0, 0, 2, 2);
		DrawGeometry geometry = DrawGeometry.projected(ProjectedQuad.create(
			point(0, 0, 100), point(2, 0, 100), point(2, 2, 100), point(0, 2, 100), rect, rect));
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(2, 2);
		buffer.blit(draw(image(2, 2, new int[] {0x80FF0000, 0, 0xFF00FF00, 0xFF0000FF}), geometry, 10),
			0, 0, 2, 2, false, false);
		buffer.blit(draw(image(1, 1, new int[] {0xFFFFFFFF}), rect, 1), 0, 0, 2, 2, false, false);
		assertEquals(0xFFFF7F7F, buffer.image().getRGB(0, 0));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(1, 0));
		assertEquals(0xFF00FF00, buffer.image().getRGB(0, 1));
		assertEquals(0xFF0000FF, buffer.image().getRGB(1, 1));
	}

	@Test
	public void rotatedQuadSamplesBothTextureCoordinatesAndLeavesExteriorTransparent()
	{
		Rectangle rect = new Rectangle(0, 0, 2, 2);
		DrawGeometry geometry = DrawGeometry.projected(ProjectedQuad.create(
			point(2, 0, 100), point(4, 2, 100), point(2, 4, 100), point(0, 2, 100), rect, rect));
		SpriteFrameBuffer buffer = buffer();
		buffer.begin(4, 4);
		buffer.blit(draw(image(2, 2, new int[] {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF}), geometry, 1),
			0, 0, 4, 4, false, false);
		assertEquals(0, buffer.image().getRGB(0, 0));
		assertEquals(0, buffer.image().getRGB(3, 3));
		assertEquals(0xFFFF0000, buffer.image().getRGB(1, 0));
		assertEquals(0xFF00FF00, buffer.image().getRGB(2, 1));
		assertEquals(0xFF0000FF, buffer.image().getRGB(0, 1));
		assertEquals(0xFFFFFFFF, buffer.image().getRGB(2, 2));
	}

	@Test
	public void projectedPhysicalDimensionsAreIndependentOfTextureResolution()
	{
		Rectangle bounds = new Rectangle(-30, -100, 80, 100);
		net.runelite.api.Client client = com.kierenboal.npcsnap.TestProxies.proxy(net.runelite.api.Client.class,
			com.kierenboal.npcsnap.TestProxies.method("getScale", 500),
			com.kierenboal.npcsnap.TestProxies.method("getViewportWidth", 100),
			com.kierenboal.npcsnap.TestProxies.method("getViewportHeight", 100));
		DrawGeometry geometry = ActorWorldPlane.project(new SceneProjection(client),
			new net.runelite.api.coords.LocalPoint(0, 1000), 0, 0, bounds, bounds, null, 0);
		assertNotNull(geometry);
		int[] expected = null;
		for (int resolution : new int[] {1, 16, 64})
		{
			int[] pixels = new int[resolution * resolution];
			java.util.Arrays.fill(pixels, 0xFFFFFFFF);
			SpriteFrameBuffer buffer = buffer();
			buffer.begin(100, 100);
			buffer.blit(draw(image(resolution, resolution, pixels), geometry, 1), 0, 0, 100, 100, false, false);
			int[] actual = buffer.image().getRGB(0, 0, 100, 100, null, 0, 100);
			if (expected == null)
			{
				expected = actual;
				assertEquals(40 * 50, java.util.Arrays.stream(actual).filter(pixel -> pixel != 0).count());
			}
			else
			{
				assertArrayEquals(expected, actual);
			}
		}
	}

	private static CanvasPoint point(double x, double y, double depth)
	{
		return new CanvasPoint(x, y, depth, 0, 0);
	}

	private static PreparedDraw draw(BufferedImage image, Rectangle bounds, int paintOrder)
	{
		return new PreparedDraw(
			null,
			new RenderResult(DrawGeometry.rectangular(bounds), image, new Rectangle(0, 0, image.getWidth(), image.getHeight())),
			paintOrder, null);
	}

	private static PreparedDraw draw(BufferedImage image, DrawGeometry geometry, int paintOrder)
	{
		return new PreparedDraw(
			null,
			new RenderResult(geometry, image, new Rectangle(0, 0, image.getWidth(), image.getHeight())),
			paintOrder, null);
	}

	private static BufferedImage image(int width, int height, int[] pixels)
	{
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, width, height, pixels, 0, width);
		return image;
	}
}
