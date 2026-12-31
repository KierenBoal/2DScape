package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.TestProxies;

import java.awt.Color;
import java.awt.Rectangle;
import java.util.List;
import net.runelite.api.Model;
import org.junit.Assert;
import org.junit.Test;

public class BillboardGeometryUtilsTest
{
	@Test
	public void pixelBoundsHandlePartialRowsAndIgnoreUnusedScratchPixels()
	{
		int[] pixels = {0, 0, 0, 0, 0, 1, 1, 0, 1};
		Assert.assertEquals(new Rectangle(1, 1, 2, 1),
			SpriteGeometry.pixelBounds(pixels, 4, 8, pixel -> pixel != 0));
		Assert.assertEquals(new Rectangle(0, 1, 3, 2),
			SpriteGeometry.pixelBounds(pixels, 4, pixel -> pixel != 0));
		Assert.assertEquals(new Rectangle(4, 2, -4, -2),
			SpriteGeometry.pixelBounds(pixels, 4, pixel -> pixel > 1));
	}

	@Test
	public void drawSizeAndCanvasCoordinateGuardsEnforceSafetyLimits()
	{
		Assert.assertTrue(SpriteGeometry.isUsableDrawSize(1, 1));
		Assert.assertFalse(SpriteGeometry.isUsableDrawSize(0, 1));
		Assert.assertFalse(SpriteGeometry.isUsableDrawSize(Integer.MAX_VALUE, 1));
		Assert.assertTrue(SpriteGeometry.isUsableCanvasCoordinate(100));
		Assert.assertFalse(SpriteGeometry.isUsableCanvasCoordinate(Integer.MAX_VALUE));
	}

	@Test
	public void projectionShearIsSymmetricBoundedAndContinuousAcrossTheCameraAxis()
	{
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(0.0d, 1.0d), 0.0d);
		double previous = -0.20d;
		for (int i = -1000; i <= 1000; i++)
		{
			double right = i / 1000.0d;
			double slope = SpriteGeometry.projectionShearSlope(right, 1.0d);
			Assert.assertEquals(slope, -SpriteGeometry.projectionShearSlope(-right, 1.0d), 1e-12d);
			Assert.assertTrue(Math.abs(slope) <= 0.20d);
			Assert.assertTrue(slope >= previous && slope - previous < 0.0011d);
			previous = slope;
		}
		Assert.assertTrue(SpriteGeometry.projectionShearSlope(0.10d, 1.0d) > 0.09d);
	}

	@Test
	public void projectionShearFadesBeforeWorldUpBecomesHorizontalOrInverted()
	{
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(0.4d, 0.15d), 0.0d);
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(0.4d, 0.0d), 0.0d);
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(0.4d, -0.5d), 0.0d);
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(Double.NaN, 1.0d), 0.0d);
		Assert.assertEquals(0.0d, SpriteGeometry.projectionShearSlope(1.0d, Double.POSITIVE_INFINITY), 0.0d);
		double previous = 0.0d;
		for (int i = 150; i <= 500; i++)
		{
			double up = i / 1000.0d;
			double slope = SpriteGeometry.projectionShearSlope(up * 0.2d, up);
			Assert.assertTrue(slope >= previous && slope - previous < 0.001d);
			previous = slope;
		}
	}

	@Test
	public void projectedBoundsKeepModelOriginAndUniformScaleForPitchedFrames()
	{
		Rectangle source = new Rectangle(-50, -100, 100, 120);
		CanvasPoint base = new CanvasPoint(300.25d, 500.25d, 1000.0d, 0.0d, 1.0d);
		Rectangle bounds = SpriteGeometry.projectedDrawBounds(source, base, 500.0d);

		Assert.assertEquals(new Rectangle(275, 450, 50, 60), bounds);
		// The visible content is allowed below the origin; it is not pulled up to it.
		Assert.assertEquals(500.0d, bounds.y - source.y * 0.5d, 0.001d);
		Assert.assertNull(SpriteGeometry.projectedDrawBounds(source, base, Double.NaN));
		Assert.assertNull(SpriteGeometry.projectedDrawBounds(source, null, 500.0d));
	}

	@Test
	public void backFaceCheckDistinguishesOppositeWindings()
	{
		float[] x = {0, 2, 0};
		float[] y = {0, 0, 2};
		float[] depth = {1, 1, 1};
		Assert.assertTrue(SpriteGeometry.isBackFace(x, y, depth, 0, 1, 2));
		Assert.assertFalse(SpriteGeometry.isBackFace(x, y, depth, 0, 2, 1));
	}

	@Test
	public void previewRoundsBeforeFloatConversionAndIgnoresInvalidVertices()
	{
		// At yaw 1, cosine is 65535 and sine is 25 in fixed-point units.
		// X projects just below 1024.5, which rounds up if stored as a float first.
		float[] x = {1024f, Float.NaN};
		Model model = TestProxies.proxy(
			Model.class,
			TestProxies.method("getVerticesCount", 2),
			TestProxies.method("getVerticesX", x),
			TestProxies.method("getVerticesY", new float[] {-3f, 50f}),
			TestProxies.method("getVerticesZ", new float[] {1351.64f, 0f})
		);
		RenderRequest request = new RenderRequest(null, model, null, 0, 0, 1, 0,
			-1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, false);
		Rectangle bounds = new Rectangle();
		Assert.assertEquals(-3f, SpriteGeometry.estimateBounds(request, bounds), 0f);
		Assert.assertEquals(new Rectangle(1024, -3, 1, 1), bounds);

		x[0] = Float.POSITIVE_INFINITY;
		Assert.assertEquals(Float.NEGATIVE_INFINITY, SpriteGeometry.estimateBounds(request, bounds), 0f);
		Assert.assertTrue(bounds.isEmpty());
	}

	@Test
	public void transformVerticesAppliesZeroAndNonZeroWorldOffsets()
	{
		Model model = TestProxies.proxy(
			Model.class,
			TestProxies.method("getVerticesCount", 3),
			TestProxies.method("getVerticesX", new float[] {1f, -2f, 3f}),
			TestProxies.method("getVerticesY", new float[] {4f, 5f, 6f}),
			TestProxies.method("getVerticesZ", new float[] {7f, 8f, 9f})
		);
		float[] spriteX = new float[3];
		float[] spriteY = new float[3];
		float[] spriteDepth = new float[3];

		SpriteGeometry.transformVertices(model, 0, 0, 0, 0, spriteX, spriteY, spriteDepth);

		Assert.assertArrayEquals(new float[] {1f, -2f, 3f}, spriteX, 0f);
		Assert.assertArrayEquals(new float[] {4f, 5f, 6f}, spriteY, 0f);
		Assert.assertArrayEquals(new float[] {7f, 8f, 9f}, spriteDepth, 0f);

		SpriteGeometry.transformVertices(model, 0, 0, 10, -20, spriteX, spriteY, spriteDepth);

		Assert.assertArrayEquals(new float[] {11f, 8f, 13f}, spriteX, 0f);
		Assert.assertArrayEquals(new float[] {4f, 5f, 6f}, spriteY, 0f);
		Assert.assertArrayEquals(new float[] {-13f, -12f, -11f}, spriteDepth, 0f);

		SpriteGeometry.transformVertices(model, 4096, 4096, 10, -20, spriteX, spriteY, spriteDepth);

		Assert.assertArrayEquals(new float[] {-13f, -12f, -11f}, spriteX, 0f);
		Assert.assertArrayEquals(new float[] {-11f, -8f, -13f}, spriteY, 0f);
		Assert.assertArrayEquals(new float[] {-4f, -5f, -6f}, spriteDepth, 0f);
	}

	@Test
	public void computesUnionOfFaceCoordinates()
	{
		FaceDraw first = face(-2, 3, 5, 8, 1, -4);
		FaceDraw second = face(10, 2, 4, 12, 6, 7);

		Assert.assertEquals(new Rectangle(-2, -4, 13, 17), SpriteGeometry.computeBounds(List.of(first, second)));
		Assert.assertEquals(new Rectangle(), SpriteGeometry.computeBounds(List.of()));
	}

	private static FaceDraw face(int x0, int y0, int x1, int y1, int x2, int y2)
	{
		return new FaceDraw(x0, y0, x1, y1, x2, y2, Color.WHITE.getRGB(), 1d, null, null);
	}
}
