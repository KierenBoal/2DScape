package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.features.GroundItemBillboard;
import com.kierenboal.npcsnap.targeting.ObjectRenderablePart;
import com.kierenboal.npcsnap.targeting.ObservedTileObject;
import com.kierenboal.npcsnap.targeting.WorldViewLocationResolver;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Perspective;
import net.runelite.api.Projectile;
import net.runelite.api.Point;
import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;

public final class BillboardDepthCalculator
{
	public static final long INVALID_CAMERA_POINT = Long.MIN_VALUE;
	private static final double MIN_CANVAS_PROJECTION_DEPTH = 50.0d;
	private final Client client;
	private Camera frameCamera;

	public void beginFrame()
	{
		// BeforeRender precedes the scene's final camera, viewport and zoom setup.
		frameCamera = null;
	}

	public void beginRender()
	{
		frameCamera = new Camera(client);
	}

	public void endRender()
	{
		frameCamera = null;
	}

	public String projectionDebugState()
	{
		Camera camera = camera();
		return "gpu=" + camera.gpu + " camera=(" + camera.x + "," + camera.y + "," + camera.z
			+ ") scale=" + camera.scale + " viewport=(" + camera.viewportX + "," + camera.viewportY
			+ "," + camera.width + "," + camera.height + ")";
	}

	private Camera camera()
	{
		return frameCamera != null ? frameCamera : new Camera(client);
	}

	public interface CanvasProjection
	{
		/** Returns packed screen coordinates or {@link #INVALID_CAMERA_POINT}. */
		long project(int x, int y, int z);
	}

	private static final class Camera implements CanvasProjection
	{
		final boolean gpu, nativeGpu;
		final double sceneNearDepth;
		final int fixedYawSin, fixedYawCos, fixedPitchSin, fixedPitchCos;
		final double x, y, z, yawSin, yawCos, pitchSin, pitchCos, scale;
		final double distanceX, distanceY, distanceZ;
		final int yaw, pitch;
		final int viewportX, viewportY, width, height;
		Camera(Client client)
		{
			gpu = client.isGpu();
			nativeGpu = com.kierenboal.npcsnap.occlusion.BillboardSceneVisibility.renderer(client.getDrawCallbacks())
				instanceof net.runelite.client.plugins.gpu.GpuPlugin;
			sceneNearDepth = nativeGpu ? 100d : 50d;
			x = gpu ? client.getCameraFpX() : client.getCameraX();
			y = gpu ? client.getCameraFpY() : client.getCameraY();
			z = gpu ? client.getCameraFpZ() : client.getCameraZ();
			yaw = Math.floorMod(client.getCameraYaw(), Perspective.SINE14.length);
			pitch = Math.floorMod(client.getCameraPitch(), Perspective.SINE14.length);
			fixedYawSin = Perspective.SINE14[yaw]; fixedYawCos = Perspective.COSINE14[yaw];
			fixedPitchSin = Perspective.SINE14[pitch]; fixedPitchCos = Perspective.COSINE14[pitch];
			// Radial paint ordering retains its existing floating-point origin.
			distanceX = client.getCameraFpX(); distanceY = client.getCameraFpY(); distanceZ = client.getCameraFpZ();
			yawSin = gpu ? Math.sin(client.getCameraFpYaw()) : Perspective.SINE14[yaw] / 65536d;
			yawCos = gpu ? Math.cos(client.getCameraFpYaw()) : Perspective.COSINE14[yaw] / 65536d;
			pitchSin = gpu ? Math.sin(client.getCameraFpPitch()) : Perspective.SINE14[pitch] / 65536d;
			pitchCos = gpu ? Math.cos(client.getCameraFpPitch()) : Perspective.COSINE14[pitch] / 65536d;
			scale = client.getScale();
			viewportX = client.getViewportXOffset(); viewportY = client.getViewportYOffset();
			width = client.getViewportWidth(); height = client.getViewportHeight();
		}

		@Override
		public long project(int x, int y, int z)
		{
			return projectCanvasCoordinates(this, x, y, z);
		}
	}

	public BillboardDepthCalculator(Client client)
	{
		this.client = client;
	}

	public Point localToCanvas(int x, int y, int z)
	{
		long projected = camera().project(x, y, z);
		return projected == INVALID_CAMERA_POINT ? null : new Point(screenX(projected), screenY(projected));
	}

	/** Captures the current viewport and camera for one model projection. */
	public CanvasProjection snapshotCanvasProjection()
	{
		return new Camera(client);
	}

	/** Matches RuneLite Perspective's integer CPU and float GPU rasterization. */
	private static long projectCanvasCoordinates(Camera camera, int x, int y, int z)
	{
		int extension = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
		int minimum = -extension << Perspective.LOCAL_COORD_BITS;
		int maximum = (Constants.SCENE_SIZE + extension) << Perspective.LOCAL_COORD_BITS;
		if (x < minimum || y < minimum || x > maximum || y > maximum) return INVALID_CAMERA_POINT;
		if (camera.gpu)
		{
			float fx = x - (float) camera.x, fy = y - (float) camera.y, fz = z - (float) camera.z;
			float ys = (float) camera.yawSin, yc = (float) camera.yawCos;
			float ps = (float) camera.pitchSin, pc = (float) camera.pitchCos;
			float right = fx * yc + fy * ys;
			float forward = fy * yc - fx * ys;
			float vertical = fz * pc - forward * ps;
			float depth = forward * pc + fz * ps;
			if (depth < MIN_CANVAS_PROJECTION_DEPTH) return INVALID_CAMERA_POINT;
			return packCoordinates(camera.viewportX + Math.round(camera.width / 2f + right * (int) camera.scale / depth),
				camera.viewportY + Math.round(camera.height / 2f + vertical * (int) camera.scale / depth));
		}
		x -= (int) camera.x; y -= (int) camera.y; z -= (int) camera.z;
		int right = (x * camera.fixedYawCos + y * camera.fixedYawSin) >> 16;
		int forward = (y * camera.fixedYawCos - x * camera.fixedYawSin) >> 16;
		int vertical = (z * camera.fixedPitchCos - forward * camera.fixedPitchSin) >> 16;
		int depth = (forward * camera.fixedPitchCos + z * camera.fixedPitchSin) >> 16;
		return depth < MIN_CANVAS_PROJECTION_DEPTH ? INVALID_CAMERA_POINT
			: packCoordinates(camera.viewportX + camera.width / 2 + right * (int) camera.scale / depth,
				camera.viewportY + camera.height / 2 + vertical * (int) camera.scale / depth);
	}

	public boolean nativeGpuRenderer()
	{
		return camera().nativeGpu;
	}

	/** Scene clipping is independent of the 50-unit sprite anchor projection. */
	public double sceneNearDepth()
	{
		return camera().sceneNearDepth;
	}

	public void cameraSpace(double x, double y, double z, double[] out)
	{
		Camera c = camera();
		if (!c.gpu)
		{
			int ix = (int) x - (int) c.x, iy = (int) y - (int) c.y, iz = (int) z - (int) c.z;
			int f = (iy * c.fixedYawCos - ix * c.fixedYawSin) >> 16;
			out[0] = (ix * c.fixedYawCos + iy * c.fixedYawSin) >> 16;
			out[1] = (iz * c.fixedPitchCos - f * c.fixedPitchSin) >> 16;
			out[2] = (f * c.fixedPitchCos + iz * c.fixedPitchSin) >> 16;
		}
		else
		{
			float fx = (float) x - (float) c.x, fy = (float) y - (float) c.y, fz = (float) z - (float) c.z;
			float f = fy * (float) c.yawCos - fx * (float) c.yawSin;
			out[0] = fx * (float) c.yawCos + fy * (float) c.yawSin;
			out[1] = fz * (float) c.pitchCos - f * (float) c.pitchSin;
			out[2] = f * (float) c.pitchCos + fz * (float) c.pitchSin;
		}
	}

	public Point projectCameraSpace(double[] point)
	{
		long projected = projectCameraSpaceCoordinates(point);
		return projected == INVALID_CAMERA_POINT ? null : new Point(screenX(projected), screenY(projected));
	}

	/** Projects to signed screen coordinates packed into a long without allocating a point. */
	public long projectCameraSpaceCoordinates(double[] point)
	{
		Camera c = camera();
		if (!Double.isFinite(point[0]) || !Double.isFinite(point[1])
			|| !Double.isFinite(point[2]) || point[2] < c.sceneNearDepth) return INVALID_CAMERA_POINT;
		int x = c.gpu ? c.viewportX + Math.round(c.width / 2f + (float) point[0] * (int) c.scale / (float) point[2])
			: c.viewportX + c.width / 2 + (int) (point[0] * c.scale / point[2]);
		int y = c.gpu ? c.viewportY + Math.round(c.height / 2f + (float) point[1] * (int) c.scale / (float) point[2])
			: c.viewportY + c.height / 2 + (int) (point[1] * c.scale / point[2]);
		return Math.abs((long) x) < Integer.MAX_VALUE / 4d && Math.abs((long) y) < Integer.MAX_VALUE / 4d
			? packCoordinates(x, y) : INVALID_CAMERA_POINT;
	}

	private static long packCoordinates(int x, int y)
	{
		return ((long) x << 32) | Integer.toUnsignedLong(y);
	}

	public static int screenX(long point)
	{
		return (int) (point >> 32);
	}

	public static int screenY(long point)
	{
		return (int) point;
	}

	public double depth(Projectile projectile)
	{
		// Use the same flight origin as the sprite, independent of animated height.
		return cameraDistance(projectile.getX(), projectile.getY(), projectile.getZ());
	}

	public double depth(GraphicsObject graphicsObject)
	{
		LocalPoint localPoint = graphicsObject.getLocation();
		if (localPoint == null)
		{
			return Double.NEGATIVE_INFINITY;
		}

		double verticalOffset = BillboardEffectGeometry.graphicsVerticalOffset(client, graphicsObject)
			+ (graphicsObject.getModelHeight() / 2.0);
		return cameraDistance(localPoint, graphicsObject.getLevel(), verticalOffset);
	}

	public double depth(ActorSpotAnim actorSpotAnim, Actor actor)
	{
		if (actor != null && actor.getWorldView() != null && !actor.getWorldView().isTopLevel())
		{
			WorldViewLocationResolver.ResolvedLocation location = WorldViewLocationResolver.resolve(client, actor);
			return location == null ? Double.NEGATIVE_INFINITY
				: cameraDistance(location.mainPoint.getX(), location.mainPoint.getY(), location.height
					- BillboardEffectGeometry.actorSpotVerticalOffset(actorSpotAnim) - actorSpotAnim.getModelHeight() / 2d);
		}
		LocalPoint localPoint = actor != null
			? WorldViewLocationResolver.toMainWorld(client, actor)
			: null;
		if (localPoint == null)
		{
			return Double.NEGATIVE_INFINITY;
		}

		double verticalOffset = BillboardEffectGeometry.actorSpotVerticalOffset(actorSpotAnim);
		int plane = actor.getWorldView() != null && actor.getWorldView().isTopLevel()
			? actor.getWorldView().getPlane()
			: 0;
		return cameraDistance(localPoint, plane,
			verticalOffset + (actorSpotAnim.getModelHeight() / 2.0));
	}

	public double depth(TileItem item, GroundItemBillboard groundItem)
	{
		if (groundItem == null)
		{
			return Double.NEGATIVE_INFINITY;
		}

		return cameraDistance(
			groundItem.localPoint,
			groundItem.plane,
			groundItem.verticalOffset + (item.getModelHeight() / 2.0));
	}

	public double depth(ObservedTileObject observed)
	{
		double nearest = Double.POSITIVE_INFINITY;
		for (ObjectRenderablePart part : observed.parts)
		{
			if (part.localPoint == null || part.renderable == null)
			{
				continue;
			}

			// Sort scenery by its fixed world origin, independently of the live
			// animated height while a previously captured sprite is displayed.
			double distance;
			if (part.localPoint.getWorldView() != net.runelite.api.WorldView.TOPLEVEL)
			{
				net.runelite.api.WorldView view = client.getWorldView(part.localPoint.getWorldView());
				if (view == null) continue;
				double height = part.worldHeight != Integer.MIN_VALUE ? part.worldHeight
					: view.getTileHeight(part.localPoint.getX(), part.localPoint.getY(), part.plane);
				WorldViewLocationResolver.ResolvedLocation location = WorldViewLocationResolver.resolve(client, view, part.localPoint, part.plane, height);
				if (location == null) continue;
				distance = cameraDistance(location.mainPoint.getX(), location.mainPoint.getY(), location.height);
			}
			else distance = cameraDistance(part.localPoint, part.plane, 0);
			if (distance < nearest)
			{
				nearest = distance;
			}
		}

		return Double.isFinite(nearest) ? nearest : Double.NEGATIVE_INFINITY;
	}

	public double cameraDistance(LocalPoint localPoint, int plane, double verticalOffset)
	{
		double groundHeight = Perspective.getTileHeight(client, localPoint, plane);
		return cameraDistance(localPoint.getX(), localPoint.getY(), worldHeight(groundHeight, verticalOffset));
	}

	public double cameraDistance(double localX, double localY, double worldZ)
	{
		Camera camera = camera();
		double dx = localX - camera.distanceX;
		double dy = localY - camera.distanceY;
		double dz = worldZ - camera.distanceZ;
		return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
	}

	/**
	 * Converts RuneLite's positive height offset (above the tile) to its world
	 * z coordinate. RuneLite's world z axis increases downwards, so height is
	 * subtracted from the tile height.
	 */
	public static double worldHeight(double tileHeight, double verticalOffset)
	{
		return tileHeight - verticalOffset;
	}

	public double cameraForwardDepth(LocalPoint localPoint, int plane, double verticalOffset)
	{
		if (localPoint == null)
		{
			return Double.NaN;
		}

		double worldHeight = worldHeight(Perspective.getTileHeight(client, localPoint, plane), verticalOffset);
		return cameraForwardDepth(localPoint.getX(), localPoint.getY(), worldHeight);
	}

	public double cameraForwardDepth(int localX, int localY, double worldHeight)
	{
		Camera camera = camera();
		double forward = (localY - camera.y) * camera.yawCos - (localX - camera.x) * camera.yawSin;
		return (worldHeight - camera.z) * camera.pitchSin + forward * camera.pitchCos;
	}

	public double cameraForwardDepthOnVerticalPlane(int localX, int localY, int canvasY)
	{
		Camera camera = camera();
		double x = localX - camera.x;
		double y = localY - camera.y;
		double yawSin = camera.yawSin, yawCos = camera.yawCos;
		double pitchSin = camera.pitchSin, pitchCos = camera.pitchCos;
		double cameraY = (y * yawCos) - (x * yawSin);
		double scale = camera.scale;
		if (!Double.isFinite(cameraY) || cameraY <= 0.0d || !Double.isFinite(scale) || scale <= 0.0d)
		{
			return Double.NaN;
		}

		double viewportCenterY = camera.viewportY + (camera.height / 2.0d);
		double screenSlope = (canvasY - viewportCenterY) / scale;
		double denominator = pitchCos - (screenSlope * pitchSin);
		if (!Double.isFinite(denominator) || denominator <= 0.0d)
		{
			return Double.NaN;
		}

		// Intersect the pixel's camera ray with the yaw-facing world-vertical
		// plane through the target. In camera coordinates:
		// cameraY * (cos^2(pitch) + sin^2(pitch)) = depth *
		// (cos(pitch) - screenSlope * sin(pitch)). Retain CPU table rounding.
		return cameraY * (pitchCos * pitchCos + pitchSin * pitchSin) / denominator;
	}

	public BillboardCanvasPoint projectCanvasPoint(LocalPoint localPoint, int plane, double verticalOffset)
	{
		if (localPoint == null || !Double.isFinite(verticalOffset))
		{
			return null;
		}

		double worldZ = worldHeight(Perspective.getTileHeight(client, localPoint, plane), verticalOffset);
		return projectCanvasPoint(localPoint.getX(), localPoint.getY(), worldZ);
	}

	public BillboardCanvasPoint projectCanvasPoint(double localX, double localY, double worldZ)
	{
		// Match Perspective.localToCanvas's GPU/CPU camera conventions, retaining
		// subpixel precision until rasterization. RuneLite's vertical axis points
		// down, so world-up is decreasing worldZ.
		Camera camera = camera();
		double cameraX = camera.x, cameraY = camera.y, cameraZ = camera.z;
		double yawSin = camera.yawSin, yawCos = camera.yawCos;
		double pitchSin = camera.pitchSin, pitchCos = camera.pitchCos;
		double translatedX = localX - cameraX;
		double translatedY = localY - cameraY;
		double translatedZ = worldZ - cameraZ;
		double cameraRight = (translatedX * yawCos) + (translatedY * yawSin);
		double cameraForward = (translatedY * yawCos) - (translatedX * yawSin);
		double cameraVertical = (translatedZ * pitchCos) - (cameraForward * pitchSin);
		double depth = (cameraForward * pitchCos) + (translatedZ * pitchSin);
		double scale = camera.scale;
		if (!Double.isFinite(depth) || depth < MIN_CANVAS_PROJECTION_DEPTH
			|| !Double.isFinite(scale) || scale <= 0.0d)
		{
			return null;
		}

		double canvasX = camera.viewportX + (camera.width / 2.0d)
			+ ((cameraRight * scale) / depth);
		double canvasY = camera.viewportY + (camera.height / 2.0d)
			+ ((cameraVertical * scale) / depth);
		// Differentiate the perspective divide with respect to world-up. Removing
		// the common scale/depth factor gives (right*sin(pitch)/depth, forward/depth)
		// for unit-length trig values. Retain the CPU table's rounding below.
		// Unlike a base-to-model-top delta, this never depends on animated height.
		return Double.isFinite(canvasX) && Double.isFinite(canvasY)
			? new BillboardCanvasPoint(canvasX, canvasY, depth,
				cameraRight * pitchSin / depth,
				cameraForward * (pitchCos * pitchCos + pitchSin * pitchSin) / depth)
			: null;
	}

	public double projectionScale() { return camera().scale; }

	public double overheadBlend()
	{
		return 1.0d - Math.max(0.0d, Math.min(1.0d, camera().pitchCos));
	}

	public int cameraYawIndex()
	{
		return cameraAngleIndex(camera().yaw);
	}

	public int cameraPitchIndex()
	{
		return cameraAngleIndex(camera().pitch);
	}

	private int cameraAngleIndex(int cameraAngle)
	{
		return Math.floorMod(
			(int) Math.round((Math.floorMod(cameraAngle, BillboardAngleUtils.CAMERA_FULL_CIRCLE) * (double) Perspective.SINE.length) / BillboardAngleUtils.CAMERA_FULL_CIRCLE),
			Perspective.SINE.length
		);
	}

}
