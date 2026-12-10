package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.TestProxies;

import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BillboardDepthSurfaceTest
{
	@Test
	public void pixelsUseWorldVerticalPlaneThroughLocalAnchor()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client(0, 2048));
		BillboardDepthSurface surface = BillboardDepthSurfaceFixture.verticalPlane(
			calculator,
			0,
			0,
			0.0d,
			100,
			new Rectangle(-10, -100, 20, 100),
			new Rectangle(0, 0, 20, 100)
		);

		double centerPixelDepth = surface.debugPointAt(9, 49, 20, 100, 50).depth;
		double anchorDepth = calculator.cameraForwardDepthOnVerticalPlane(0, 0, 50);

		assertEquals(anchorDepth, centerPixelDepth, 0.01d);
	}

	@Test
	public void topAndBottomPixelsFollowVerticalPlaneWithCameraPitch()
	{
		BillboardDepthSurface surface = BillboardDepthSurfaceFixture.verticalPlane(
			new BillboardDepthCalculator(client(0, 2048)),
			0,
			0,
			0.0d,
			100,
			new Rectangle(-10, -100, 20, 100),
			new Rectangle(0, 0, 20, 100)
		);

		assertTrue(surface.debugPointAt(10, 0, 20, 100, 1).depth < surface.debugPointAt(10, 99, 20, 100, 100).depth);
	}

	@Test
	public void leftAndRightPixelsDoNotDriftAcrossCameraFacingPlane()
	{
		BillboardDepthSurface surface = BillboardDepthSurfaceFixture.verticalPlane(
			new BillboardDepthCalculator(client(0, 2048)),
			0,
			0,
			0.0d,
			100,
			new Rectangle(-10, -100, 20, 100),
			new Rectangle(0, 0, 20, 100)
		);

		double leftDepth = surface.debugPointAt(0, 50, 20, 100, 51).depth;
		double rightDepth = surface.debugPointAt(19, 50, 20, 100, 51).depth;

		assertTrue(Math.abs(leftDepth - rightDepth) < 1.0d);
	}

	@Test
	public void fartherVerticalPlaneStaysBehindAtEveryScreenRow()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client(0, 2048));
		BillboardDepthSurface near = BillboardDepthSurfaceFixture.verticalPlane(
			calculator, 0, 0, 0.0d, 100,
			new Rectangle(-10, -100, 20, 100),
			new Rectangle(0, 0, 20, 100));
		BillboardDepthSurface far = BillboardDepthSurfaceFixture.verticalPlane(
			calculator, 0, 256, 0.0d, 100,
			new Rectangle(-10, -100, 20, 100),
			new Rectangle(0, 0, 20, 100));

		for (int sourceY : new int[]{0, 50, 99})
		{
			assertTrue(near.debugPointAt(10, sourceY, 20, 100, sourceY + 1).depth < far.debugPointAt(10, sourceY, 20, 100, sourceY + 1).depth);
		}
	}

	@Test
	public void spriteRenderYawDoesNotChangeWorldDepthSurface()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client(0, 2048));
		Renderable renderable = proxy(Renderable.class, method("getModelHeight", 100));
		Model model = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}),
			method("getVerticesY", new float[] {0, 0, -100, -100}),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));
		BillboardRenderRequest forwardRequest = new BillboardRenderRequest(
			renderable, model, new LocalPoint(0, 0), 0, 0, 0, 0,
			-1, -1, -1, -1, -1,
			VerticalAnchor.BOTTOM, null, false);
		BillboardRenderRequest turnedRequest = new BillboardRenderRequest(
			renderable, model, new LocalPoint(0, 0), 0, 0, 4096, 4096,
			-1, -1, -1, -1, -1,
			VerticalAnchor.BOTTOM, null, false);
		BillboardDepthSurface forwardSprite = BillboardDepthSurfaceFixture.fromRequest(
			calculator, forwardRequest, new Rectangle(-10, -100, 20, 100), new Rectangle(0, 0, 20, 100), 0.0d);
		BillboardDepthSurface turnedSprite = BillboardDepthSurfaceFixture.fromRequest(
			calculator, turnedRequest, new Rectangle(-10, -100, 20, 100), new Rectangle(0, 0, 20, 100), 0.0d);

		assertTrue(Math.abs(forwardSprite.debugPointAt(10, 80, 20, 100, 81).depth - turnedSprite.debugPointAt(10, 80, 20, 100, 81).depth) < 1.0d);
	}

	@Test
	public void canvasRowControlsVerticalPlaneIntersection()
	{
		BillboardDepthSurface surface = BillboardDepthSurfaceFixture.verticalPlane(
			new BillboardDepthCalculator(client(0, 2048)),
			0,
			0,
			0.0d,
			100,
			new Rectangle(-10, -200, 20, 100),
			new Rectangle(400, 100, 20, 100)
		);

		assertTrue(surface.debugPointAt(10, 49, 20, 100, -50).depth < surface.debugPointAt(10, 49, 20, 100, 150).depth);
	}

	@Test
	public void invalidSurfaceReturnsNan()
	{
		assertFalse(Double.isFinite(BillboardDepthSurface.invalid().debugPointAt(0, 0, 1, 1, 0).depth));
	}

	@Test
	public void positiveRequestHeightIsStoredAboveTheTile()
	{
		Renderable renderable = proxy(Renderable.class, method("getModelHeight", 100));
		Model model = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}),
			method("getVerticesY", new float[] {0, 0, -100, -100}),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));
		BillboardRenderRequest request = new BillboardRenderRequest(
			renderable, model, new LocalPoint(0, 0), 0, 40, 0, 0,
			-1, -1, -1, -1, -1,
			VerticalAnchor.BOTTOM, null, false);

		BillboardDepthSurface surface = BillboardDepthSurfaceFixture.fromRequest(
			new BillboardDepthCalculator(client(0, 2048)), request,
			new Rectangle(0, 0, 10, 10), new Rectangle(0, 0, 10, 10), 100.0d);

		assertEquals(60.0d, surface.debugPointAt(5, 5, 10, 10, 5).height, 0.0d);
	}

	@Test
	public void flatModelsBypassVerticalPlaneWorldOcclusion()
	{
		Model flat = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-50, 50, 50, -50}),
			method("getVerticesY", new float[] {0, 0, -1, -1}),
			method("getVerticesZ", new float[] {-50, -50, 50, 50}));
		Model upright = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}),
			method("getVerticesY", new float[] {0, 0, -100, -100}),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));

		assertFalse(BillboardDepthSurface.supportsVerticalPlaneOcclusion(flat));
		assertTrue(BillboardDepthSurface.supportsVerticalPlaneOcclusion(upright));
	}

	@Test
	public void preparedFlatSpriteCannotAcquireOcclusionFromALaterUprightModel()
	{
		float[] y = {0, 0, -1, -1};
		Model model = proxy(Model.class, method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}), method("getVerticesY", y),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));
		java.util.concurrent.atomic.AtomicInteger height = new java.util.concurrent.atomic.AtomicInteger(100);
		Renderable renderable = proxy(Renderable.class,
			com.kierenboal.npcsnap.TestProxies.methodSupplier("getModelHeight", height::get));
		BillboardRenderRequest request = new BillboardRenderRequest(renderable, model, new LocalPoint(0, 0),
			0, 0, 0, 0, -1, -1, -1, -1, -1, VerticalAnchor.BOTTOM, null, false);
		Rectangle bounds = new Rectangle(0, 0, 10, 10);
		PreparedBillboardDraw draw = new PreparedBillboardDraw(request,
			new BillboardRenderResult(BillboardDrawGeometry.rectangular(bounds), null, bounds), 1, null);
		y[2] = y[3] = -100;
		height.set(0);
		BillboardDepthSurface surface = BillboardDepthSurface.from(new BillboardDepthCalculator(client(0, 2048)), draw, 0);
		assertFalse(surface.supportsWorldOcclusion());
		assertEquals(100, draw.modelHeight);
		assertTrue(Double.isFinite(surface.depthAtRow(10, 5)));
	}

	@Test
	public void requestProfileControlsWorldOcclusionIndependentlyOfGeometry()
	{
		Model flat = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-50, 50, 50, -50}),
			method("getVerticesY", new float[] {0, 0, -1, -1}),
			method("getVerticesZ", new float[] {-50, -50, 50, 50}));
		Model upright = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20}),
			method("getVerticesY", new float[] {0, 0, -100, -100}),
			method("getVerticesZ", new float[] {-20, -20, 20, 20}));
		Renderable renderable = proxy(Renderable.class, method("getModelHeight", 100));
		Rectangle sourceBounds = new Rectangle(0, 0, 10, 10);
		Rectangle drawBounds = new Rectangle(0, 0, 10, 10);

		BillboardRenderRequest lowProfileRequest = new BillboardRenderRequest(
			renderable, flat, new LocalPoint(0, 0), 0, 0, 0, 0,
			-1, -1, -1, -1, -1,
			VerticalAnchor.BOTTOM, null, true);
		BillboardRenderRequest uprightRequest = new BillboardRenderRequest(
			renderable, upright, new LocalPoint(0, 0), 0, 0, 0, 0,
			-1, -1, -1, -1, -1,
			VerticalAnchor.BOTTOM, null, false);

		assertFalse(BillboardDepthSurfaceFixture.fromRequest(
			new BillboardDepthCalculator(client(0, 2048)), lowProfileRequest,
			sourceBounds, drawBounds, 0.0d).supportsWorldOcclusion());
		assertTrue(BillboardDepthSurfaceFixture.fromRequest(
			new BillboardDepthCalculator(client(0, 2048)), uprightRequest,
			sourceBounds, drawBounds, 0.0d).supportsWorldOcclusion());
	}

	private static Client client(int yaw, int pitch)
	{
		return proxy(
			Client.class,
			method("getCameraFpX", 0.0f),
			method("getCameraFpY", -1_000.0f),
			method("getCameraY", -1_000),
			method("getCameraFpZ", 0.0f),
			method("getCameraYaw", yaw),
			method("getCameraPitch", pitch),
			method("get3dZoom", 512),
			method("getScale", 512),
			method("getViewportYOffset", 0),
			method("getViewportHeight", 100)
		);
	}
}
