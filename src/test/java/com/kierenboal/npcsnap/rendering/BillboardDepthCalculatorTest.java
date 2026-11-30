package com.kierenboal.npcsnap.rendering;

import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Projectile;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BillboardDepthCalculatorTest
{
	@Test
	public void packedOcclusionProjectionPreservesSignedCoordinatesAndNearPlane()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Client client = proxy(Client.class, method("isGpu", gpu), method("getScale", 512),
				method("getViewportWidth", 801), method("getViewportHeight", 603));
			BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
			calculator.beginRender();
			long point = calculator.projectCameraSpaceCoordinates(new double[] {-800, -650, 512});
			assertEquals(gpu ? -399 : -400, BillboardDepthCalculator.screenX(point));
			assertEquals(gpu ? -348 : -349, BillboardDepthCalculator.screenY(point));
			assertEquals(BillboardDepthCalculator.INVALID_CAMERA_POINT,
				calculator.projectCameraSpaceCoordinates(new double[] {0, 0, 49}));
		}
	}

	@Test
	public void renderSnapshotIsStableAndReleasedBeforeTheNextPreparation()
	{
		java.util.concurrent.atomic.AtomicInteger cameraX = new java.util.concurrent.atomic.AtomicInteger(100);
		java.util.concurrent.atomic.AtomicInteger scale = new java.util.concurrent.atomic.AtomicInteger(512);
		Client client = proxy(Client.class, methodSupplier("getCameraX", cameraX::get),
			methodSupplier("getScale", scale::get), method("getViewportWidth", 800), method("getViewportHeight", 600));
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
		calculator.beginFrame();
		cameraX.set(200);
		scale.set(1600);
		calculator.beginRender();
		BillboardCanvasPoint captured = calculator.projectCanvasPoint(300, 1000, 0);
		assertEquals(Perspective.localToCanvas(client, 300, 1000, 0), calculator.localToCanvas(300, 1000, 0));
		cameraX.set(400);
		scale.set(777);
		assertEquals(captured.x, calculator.projectCanvasPoint(300, 1000, 0).x, 0.0d);
		calculator.endRender();
		assertEquals(new BillboardDepthCalculator(client).projectCanvasPoint(300, 1000, 0).x,
			calculator.projectCanvasPoint(300, 1000, 0).x, 0.0d);
		calculator.beginFrame();
		calculator.beginRender();
		assertEquals(Perspective.localToCanvas(client, 300, 1000, 0), calculator.localToCanvas(300, 1000, 0));
		calculator.endRender();
	}

	@Test
	public void preparationDoesNotRetainCameraOrViewportFromBeforeSceneDraw()
	{
		java.util.concurrent.atomic.AtomicInteger cameraX = new java.util.concurrent.atomic.AtomicInteger(100);
		java.util.concurrent.atomic.AtomicInteger viewport = new java.util.concurrent.atomic.AtomicInteger(600);
		java.util.concurrent.atomic.AtomicInteger scale = new java.util.concurrent.atomic.AtomicInteger(512);
		Client client = proxy(Client.class, methodSupplier("getCameraX", cameraX::get),
			methodSupplier("getViewportHeight", viewport::get), methodSupplier("getScale", scale::get),
			method("getViewportWidth", 800), method("getCameraPitch", 2048));
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
		calculator.beginFrame();
		assertNotNull(calculator.projectCanvasPoint(100, 1000, 0));
		cameraX.set(200);
		viewport.set(1009);
		scale.set(2048);
		BillboardCanvasPoint expected = new BillboardDepthCalculator(client).projectCanvasPoint(100, 1000, 0);
		BillboardCanvasPoint actual = calculator.projectCanvasPoint(100, 1000, 0);
		assertEquals(expected.x, actual.x, 0.0d);
		assertEquals(expected.y, actual.y, 0.0d);
	}

	@Test
	public void projectionAndRecoveredPlaneDepthAgreeDespiteDifferentRasterizerZoom()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Client client = proxy(Client.class, method("isGpu", gpu),
				method("getCameraX", 160), method("getCameraY", 240), method("getCameraZ", -320),
				method("getCameraFpX", 160.25f), method("getCameraFpY", 240.75f), method("getCameraFpZ", -320.5f),
				method("getCameraYaw", 555), method("getCameraPitch", 2100),
				method("getCameraFpYaw", .21287f), method("getCameraFpPitch", .80537f),
				method("getScale", 1600), method("get3dZoom", 512),
				method("getViewportWidth", 801), method("getViewportHeight", 1009),
				method("getViewportXOffset", 17), method("getViewportYOffset", 29));
			BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
			for (int height : new int[] {-200, -100, 0, 100})
			{
				BillboardCanvasPoint point = calculator.projectCanvasPoint(350, 1400, height);
				assertNotNull(point);
				assertEquals(point.depth, calculator.cameraForwardDepth(350, 1400, height), 1e-8d);
				assertEquals(point.depth, calculator.cameraForwardDepthOnVerticalPlane(350, 1400,
					(int) Math.round(point.y)), 1.0d);
			}
		}
	}

	@Test
	public void cachedRasterProjectionMatchesRuneLiteCpuAndGpuRounding()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			Client client = proxy(Client.class, method("isGpu", gpu),
				method("getCameraX", 160), method("getCameraY", 240), method("getCameraZ", -320),
				method("getCameraFpX", 160.25f), method("getCameraFpY", 240.75f), method("getCameraFpZ", -320.5f),
				method("getCameraYaw", 555), method("getCameraPitch", 2100),
				method("getCameraFpYaw", .2128f), method("getCameraFpPitch", .8053f),
				method("getScale", 567), method("getViewportWidth", 801), method("getViewportHeight", 603),
				method("getViewportXOffset", 17), method("getViewportYOffset", 29));
			BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
			calculator.beginFrame();
			calculator.beginRender();
			for (int x : new int[] {-5000, -64, 350, 1024, 18000})
				for (int y : new int[] {240, 400, 1200, 5000})
					for (int z : new int[] {-1500, -100, 700})
						assertEquals(Perspective.localToCanvas(client, x, y, z), calculator.localToCanvas(x, y, z));
			calculator.endRender();
		}
	}

	@Test
	public void projectileDistanceUsesFractionalFlightOriginWithoutModelHeightOrTerrain()
	{
		Client client = proxy(Client.class, method("getCameraFpX", 100.0f),
			method("getCameraFpY", 200.0f), method("getCameraFpZ", -100.0f));
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
		for (int modelHeight : new int[] {0, 20, 400})
		{
			Projectile projectile = proxy(Projectile.class, method("getX", 100.5d),
				method("getY", 203.0d), method("getZ", -104.0d), method("getModelHeight", modelHeight));
			assertEquals(Math.sqrt(25.25d), calculator.depth(projectile), 1e-10d);
		}
	}

	@Test
	public void positiveHeightOffsetProjectsAboveTheTile()
	{
		assertEquals(60.0d, BillboardDepthCalculator.worldHeight(100.0d, 40.0d), 0.0d);
		assertEquals(140.0d, BillboardDepthCalculator.worldHeight(100.0d, -40.0d), 0.0d);
	}

	@Test
	public void canvasProjectionPreservesSubpixelCoordinates()
	{
		Client client = proxy(
			Client.class,
			method("isGpu", false),
			method("getCameraX", 0),
			method("getCameraY", 0),
			method("getCameraZ", 0),
			method("getCameraYaw", 0),
			method("getCameraPitch", 0),
			method("getScale", 512),
			method("getViewportXOffset", 10),
			method("getViewportYOffset", 20),
			method("getViewportWidth", 800),
			method("getViewportHeight", 600)
		);
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);

		BillboardCanvasPoint projected = calculator.projectCanvasPoint(1.0d, 1000.0d, -64.0d);

		assertNotNull(projected);
		assertEquals(410.512d, projected.x, 0.0001d);
		assertEquals(287.232d, projected.y, 0.0001d);
		assertEquals(1000.0d, projected.depth, 0.0001d);
	}

	@Test
	public void fullHeightProjectionChangesLeanSideAcrossCameraAxis()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(projectionClient(0, 1024));
		BillboardCanvasPoint rightBase = calculator.projectCanvasPoint(200.0d, 1000.0d, 0.0d);
		BillboardCanvasPoint rightTop = calculator.projectCanvasPoint(200.0d, 1000.0d, -400.0d);
		BillboardCanvasPoint leftBase = calculator.projectCanvasPoint(-200.0d, 1000.0d, 0.0d);
		BillboardCanvasPoint leftTop = calculator.projectCanvasPoint(-200.0d, 1000.0d, -400.0d);

		assertNotNull(rightBase);
		assertNotNull(rightTop);
		assertNotNull(leftBase);
		assertNotNull(leftTop);
		assertTrue(rightTop.x > rightBase.x);
		assertTrue(leftTop.x < leftBase.x);
		assertEquals(
			BillboardGeometryUtils.projectionShearSlope(rightBase.verticalRight, rightBase.verticalUp),
			-BillboardGeometryUtils.projectionShearSlope(leftBase.verticalRight, leftBase.verticalUp),
			0.00001d);
	}

	@Test
	public void verticalDirectionMatchesProjectedAxisRegardlessOfModelHeight()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(projectionClient(0, 2048));
		BillboardCanvasPoint base = calculator.projectCanvasPoint(200.0d, 1000.0d, 0.0d);
		for (int height : new int[] {1, 20, 100, 400})
		{
			BillboardCanvasPoint top = calculator.projectCanvasPoint(200.0d, 1000.0d, -height);
			assertEquals((top.x - base.x) / (base.y - top.y),
				base.verticalRight / base.verticalUp, 1e-10d);
		}
	}

	@Test
	public void projectionMatchesRuneLiteAcrossGpuCpuYawPitchAndViewportOffsets()
	{
		for (boolean gpu : new boolean[] {false, true})
		{
			for (int yaw : new int[] {0, 1337, 4096, 12000, 16383})
			{
				for (int pitch : new int[] {0, 1024, 2048, 3584})
				{
					Client client = referenceProjectionClient(gpu, yaw, pitch);
					BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);
					double angle = yaw * Math.PI / 8192.0d;
					for (int lateral : new int[] {-300, 0, 300})
					{
						int x = 1000 + (int) Math.round(lateral * Math.cos(angle) - 1024 * Math.sin(angle));
						int y = 2000 + (int) Math.round(lateral * Math.sin(angle) + 1024 * Math.cos(angle));
						Point reference = Perspective.localToCanvas(client, x, y, -300);
						BillboardCanvasPoint point = calculator.projectCanvasPoint(x, y, -300);
						assertNotNull(reference);
						assertNotNull(point);
						// CPU projection truncates intermediate fixed-point rotations;
						// GPU only rounds the final screen point.
						assertEquals(reference.getX(), point.x, gpu ? 0.501d : 2.5d);
						assertEquals(reference.getY(), point.y, gpu ? 0.501d : 2.5d);
					}
				}
			}
		}
	}

	@Test
	public void nearPlaneAndInvalidProjectionsAreRejected()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(projectionClient(0, 0));
		assertNull(calculator.projectCanvasPoint(0, 49, 0));
		assertNull(calculator.projectCanvasPoint(0, -100, 0));
		assertNull(calculator.projectCanvasPoint(Double.NaN, 100, 0));
		assertNotNull(calculator.projectCanvasPoint(0, 50, 0));
	}

	@Test
	public void overheadAndBehindVerticalAxisDoNotInvertTheSpriteLean()
	{
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(referenceProjectionClient(true, 0, 4096));
		for (int forward : new int[] {-300, -1, 0, 1, 100})
		{
			BillboardCanvasPoint base = calculator.projectCanvasPoint(1300, 2000 + forward, 0);
			assertNotNull(base);
			assertEquals(0.0d, BillboardGeometryUtils.projectionShearSlope(base.verticalRight, base.verticalUp), 0.0d);
		}
	}

	@Test
	public void forwardDepthIncreasesAlongCameraViewDirection()
	{
		Client client = proxy(
			Client.class,
			method("getCameraFpX", 0.0f),
			method("getCameraFpY", 0.0f),
			method("getCameraFpZ", 0.0f),
			method("getCameraYaw", 0),
			method("getCameraPitch", 0)
		);
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);

		assertTrue(calculator.cameraForwardDepth(0, 256, 0.0d) > calculator.cameraForwardDepth(0, 128, 0.0d));
	}

	@Test
	public void forwardDepthIsNegativeBehindCamera()
	{
		Client client = proxy(
			Client.class,
			method("getCameraFpX", 0.0f),
			method("getCameraFpY", 0.0f),
			method("getCameraFpZ", 0.0f),
			method("getCameraYaw", 0),
			method("getCameraPitch", 0)
		);
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);

		assertTrue(calculator.cameraForwardDepth(0, -128, 0.0d) < 0.0d);
	}

	@Test
	public void forwardDepthIncludesCameraPitchVerticalComponent()
	{
		Client client = proxy(
			Client.class,
			method("getCameraFpX", 0.0f),
			method("getCameraFpY", 0.0f),
			method("getCameraFpZ", 0.0f),
			method("getCameraYaw", 0),
			method("getCameraPitch", 4096)
		);
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);

		assertTrue(calculator.cameraForwardDepth(0, 0, 256.0d) > calculator.cameraForwardDepth(0, 0, 128.0d));
	}

	@Test
	public void cameraAnglesAreConvertedFromClientUnitsToTrigTableUnits()
	{
		Client client = proxy(
			Client.class,
			method("getCameraFpX", 0.0f),
			method("getCameraFpY", 0.0f),
			method("getCameraFpZ", 0.0f),
			method("getCameraYaw", 14337),
			method("getCameraPitch", 1453)
		);
		BillboardDepthCalculator calculator = new BillboardDepthCalculator(client);

		assertTrue(Math.abs(calculator.cameraYawIndex() - 1792) <= 1);
		assertTrue(Math.abs(calculator.cameraPitchIndex() - 182) <= 1);
	}

	private static Client projectionClient(int yaw, int pitch)
	{
		return proxy(
			Client.class,
			method("isGpu", false),
			method("getCameraX", 0),
			method("getCameraY", 0),
			method("getCameraZ", 0),
			method("getCameraYaw", yaw),
			method("getCameraPitch", pitch),
			method("getScale", 512),
			method("getViewportXOffset", 0),
			method("getViewportYOffset", 0),
			method("getViewportWidth", 800),
			method("getViewportHeight", 600)
		);
	}

	private static Client referenceProjectionClient(boolean gpu, int yaw, int pitch)
	{
		return proxy(Client.class,
			method("isGpu", gpu),
			method("getCameraX", 1000), method("getCameraY", 2000), method("getCameraZ", -1200),
			method("getCameraFpX", 1000.0f), method("getCameraFpY", 2000.0f), method("getCameraFpZ", -1200.0f),
			method("getCameraYaw", yaw), method("getCameraPitch", pitch),
			method("getCameraFpYaw", (float) (yaw * Math.PI / 8192.0d)),
			method("getCameraFpPitch", (float) (pitch * Math.PI / 8192.0d)),
			method("getScale", 777),
			method("getViewportXOffset", 51), method("getViewportYOffset", 23),
			method("getViewportWidth", 801), method("getViewportHeight", 601));
	}
}
