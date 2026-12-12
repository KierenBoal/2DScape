package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.ObjectObservation;
import com.kierenboal.npcsnap.targeting.WorldViewCoordinates;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Perspective;
import net.runelite.api.Projectile;
import net.runelite.api.Point;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

public final class SceneProjection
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
			nativeGpu = com.kierenboal.npcsnap.occlusion.SceneVisibility.renderer(client.getDrawCallbacks())
				instanceof net.runelite.client.plugins.gpu.GpuPlugin;
			sceneNearDepth = nativeGpu ? 100d : 50d;
			// Radial paint ordering always uses the floating-point origin.
			distanceX = client.getCameraFpX(); distanceY = client.getCameraFpY(); distanceZ = client.getCameraFpZ();
			x = gpu ? distanceX : client.getCameraX();
			y = gpu ? distanceY : client.getCameraY();
			z = gpu ? distanceZ : client.getCameraZ();
			yaw = Math.floorMod(client.getCameraYaw(), Perspective.SINE14.length);
			pitch = Math.floorMod(client.getCameraPitch(), Perspective.SINE14.length);
			fixedYawSin = Perspective.SINE14[yaw]; fixedYawCos = Perspective.COSINE14[yaw];
			fixedPitchSin = Perspective.SINE14[pitch]; fixedPitchCos = Perspective.COSINE14[pitch];
			yawSin = gpu ? Math.sin(client.getCameraFpYaw()) : fixedYawSin / 65536d;
			yawCos = gpu ? Math.cos(client.getCameraFpYaw()) : fixedYawCos / 65536d;
			pitchSin = gpu ? Math.sin(client.getCameraFpPitch()) : fixedPitchSin / 65536d;
			pitchCos = gpu ? Math.cos(client.getCameraFpPitch()) : fixedPitchCos / 65536d;
			scale = client.getScale();
			viewportX = client.getViewportXOffset(); viewportY = client.getViewportYOffset();
			width = client.getViewportWidth(); height = client.getViewportHeight();
		}

		double centerX()
		{
			return viewportX + width / 2.0d;
		}

		double centerY()
		{
			return viewportY + height / 2.0d;
		}

		double pitchMagnitudeSquared()
		{
			return pitchCos * pitchCos + pitchSin * pitchSin;
		}

		double forward(double localX, double localY)
		{
			return (localY - y) * yawCos - (localX - x) * yawSin;
		}

		/** Matches RuneLite Perspective's integer CPU and float GPU rasterization. */
		@Override
		public long project(int x, int y, int z)
		{
			int extension = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
			int minimum = -extension << Perspective.LOCAL_COORD_BITS;
			int maximum = (Constants.SCENE_SIZE + extension) << Perspective.LOCAL_COORD_BITS;
			if (x < minimum || y < minimum || x > maximum || y > maximum) return INVALID_CAMERA_POINT;
			return gpu ? transformGpu(this, x, y, z, null) : transformCpu(this, x, y, z, null);
		}
	}

	public SceneProjection(Client client)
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

	// A destination requests raw camera coordinates, before either projection's clipping.
	private static long transformGpu(Camera camera, float x, float y, float z, double[] out)
	{
		float fx = x - (float) camera.x, fy = y - (float) camera.y, fz = z - (float) camera.z;
		float ys = (float) camera.yawSin, yc = (float) camera.yawCos;
		float ps = (float) camera.pitchSin, pc = (float) camera.pitchCos;
		float right = fx * yc + fy * ys;
		float forward = fy * yc - fx * ys;
		float vertical = fz * pc - forward * ps;
		float depth = forward * pc + fz * ps;
		if (out != null) return writeCameraSpace(out, right, vertical, depth);
		if (depth < MIN_CANVAS_PROJECTION_DEPTH) return INVALID_CAMERA_POINT;
		return packCoordinates(camera.viewportX + Math.round(camera.width / 2f + right * (int) camera.scale / depth),
			camera.viewportY + Math.round(camera.height / 2f + vertical * (int) camera.scale / depth));
	}

	private static long transformCpu(Camera camera, int x, int y, int z, double[] out)
	{
		x -= (int) camera.x; y -= (int) camera.y; z -= (int) camera.z;
		int right = (x * camera.fixedYawCos + y * camera.fixedYawSin) >> 16;
		int forward = (y * camera.fixedYawCos - x * camera.fixedYawSin) >> 16;
		int vertical = (z * camera.fixedPitchCos - forward * camera.fixedPitchSin) >> 16;
		int depth = (forward * camera.fixedPitchCos + z * camera.fixedPitchSin) >> 16;
		if (out != null) return writeCameraSpace(out, right, vertical, depth);
		return depth < MIN_CANVAS_PROJECTION_DEPTH ? INVALID_CAMERA_POINT
			: packCoordinates(camera.viewportX + camera.width / 2 + right * (int) camera.scale / depth,
				camera.viewportY + camera.height / 2 + vertical * (int) camera.scale / depth);
	}

	private static long writeCameraSpace(double[] out, double right, double vertical, double depth)
	{
		out[0] = right;
		out[1] = vertical;
		out[2] = depth;
		return INVALID_CAMERA_POINT;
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
		Camera camera = camera();
		java.util.Objects.requireNonNull(out);
		if (camera.gpu) transformGpu(camera, (float) x, (float) y, (float) z, out);
		else transformCpu(camera, (int) x, (int) y, (int) z, out);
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

		double verticalOffset = EffectGeometry.graphicsVerticalOffset(client, graphicsObject)
			+ (graphicsObject.getModelHeight() / 2.0);
		return cameraDistance(localPoint, graphicsObject.getLevel(), verticalOffset);
	}

	public double depth(ActorSpotAnim spot, Actor actor)
	{
		WorldView view = actor == null ? null : actor.getWorldView();
		if (view == null) return Double.NEGATIVE_INFINITY;
		if (!view.isTopLevel())
		{
			WorldViewCoordinates.ResolvedLocation location = WorldViewCoordinates.resolve(client, actor);
			return location == null ? Double.NEGATIVE_INFINITY
				: cameraDistance(location.mainPoint.getX(), location.mainPoint.getY(), location.height
					- EffectGeometry.actorSpotVerticalOffset(spot) - spot.getModelHeight() / 2d);
		}
		LocalPoint point = actor.getLocalLocation();
		return point == null ? Double.NEGATIVE_INFINITY : cameraDistance(point, view.getPlane(),
			EffectGeometry.actorSpotVerticalOffset(spot) + spot.getModelHeight() / 2d);
	}

	public double depth(TileItem item, TrackedGroundItem groundItem)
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

	public double depth(ObjectObservation observed)
	{
		double nearest = Double.POSITIVE_INFINITY;
		for (RenderablePart part : observed.parts)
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
				WorldViewCoordinates.ResolvedLocation location = WorldViewCoordinates.resolvePart(client, view, part);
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
		return (worldHeight - camera.z) * camera.pitchSin
			+ camera.forward(localX, localY) * camera.pitchCos;
	}

	public double cameraForwardDepthOnVerticalPlane(int localX, int localY, int canvasY)
	{
		Camera camera = camera();
		double forward = camera.forward(localX, localY);
		double scale = camera.scale;
		if (!Double.isFinite(forward) || forward <= 0.0d || !Double.isFinite(scale) || scale <= 0.0d)
		{
			return Double.NaN;
		}

		double screenSlope = (canvasY - camera.centerY()) / scale;
		double denominator = camera.pitchCos - (screenSlope * camera.pitchSin);
		if (!Double.isFinite(denominator) || denominator <= 0.0d)
		{
			return Double.NaN;
		}

		// Intersect the pixel's camera ray with the yaw-facing world-vertical
		// plane through the target. In camera coordinates:
		// forward * (cos^2(pitch) + sin^2(pitch)) = depth *
		// (cos(pitch) - screenSlope * sin(pitch)). Retain CPU table rounding.
		return forward * camera.pitchMagnitudeSquared() / denominator;
	}

	public CanvasPoint projectCanvasPoint(LocalPoint localPoint, int plane, double verticalOffset)
	{
		if (localPoint == null || !Double.isFinite(verticalOffset))
		{
			return null;
		}

		double worldZ = worldHeight(Perspective.getTileHeight(client, localPoint, plane), verticalOffset);
		return projectCanvasPoint(localPoint.getX(), localPoint.getY(), worldZ);
	}

	public CanvasPoint projectCanvasPoint(double localX, double localY, double worldZ)
	{
		// Match Perspective.localToCanvas's GPU/CPU camera conventions, retaining
		// subpixel precision until rasterization. RuneLite's vertical axis points
		// down, so world-up is decreasing worldZ.
		Camera camera = camera();
		double translatedZ = worldZ - camera.z;
		double right = (localX - camera.x) * camera.yawCos + (localY - camera.y) * camera.yawSin;
		double forward = camera.forward(localX, localY);
		double vertical = translatedZ * camera.pitchCos - forward * camera.pitchSin;
		double depth = forward * camera.pitchCos + translatedZ * camera.pitchSin;
		double scale = camera.scale;
		if (!Double.isFinite(depth) || depth < MIN_CANVAS_PROJECTION_DEPTH
			|| !Double.isFinite(scale) || scale <= 0.0d)
		{
			return null;
		}

		double canvasX = camera.centerX()
			+ ((right * scale) / depth);
		double canvasY = camera.centerY()
			+ ((vertical * scale) / depth);
		// Differentiate the perspective divide with respect to world-up. Removing
		// the common scale/depth factor gives (right*sin(pitch)/depth, forward/depth)
		// for unit-length trig values. Retain the CPU table's rounding below.
		// Unlike a base-to-model-top delta, this never depends on animated height.
		return Double.isFinite(canvasX) && Double.isFinite(canvasY)
			? new CanvasPoint(canvasX, canvasY, depth,
				right * camera.pitchSin / depth,
				forward * camera.pitchMagnitudeSquared() / depth)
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
			(int) Math.round((Math.floorMod(cameraAngle, SpriteAngles.CAMERA_FULL_CIRCLE) * (double) Perspective.SINE.length) / SpriteAngles.CAMERA_FULL_CIRCLE),
			Perspective.SINE.length
		);
	}

}
