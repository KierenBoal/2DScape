package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;
import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.coords.LocalPoint;

/** Projects the captured sprite's model-space bounds onto a camera-facing world plane. */
public final class ActorWorldPlane
{
	public static final double MIN_HEIGHT_RATIO = 0.25d;
	private static final double CAMERA_RADIANS_PER_UNIT = 2.0d * Math.PI / BillboardAngleUtils.CAMERA_FULL_CIRCLE;
	private static final double MIN_ORBIT_FORWARD_FRACTION = Math.sin(Math.PI / 32.0d);

	private ActorWorldPlane()
	{
	}

	/** Horizontal camera-facing right axis, using the same camera conventions as projection. */
	public static double viewingBearing(Client client, LocalPoint location)
	{
		boolean gpu = client.isGpu();
		double yaw = gpu ? client.getCameraFpYaw() : client.getCameraYaw() * CAMERA_RADIANS_PER_UNIT;
		if (!Double.isFinite(yaw))
		{
			yaw = client.getCameraYaw() * CAMERA_RADIANS_PER_UNIT;
		}
		if (location == null)
		{
			return yaw;
		}

		double cameraX = gpu ? client.getCameraFpX() : client.getCameraX();
		double cameraY = gpu ? client.getCameraFpY() : client.getCameraY();
		double dx = location.getX() - cameraX, dy = location.getY() - cameraY;
		double retreat = overheadRetreat(client, gpu, cameraX, cameraY);
		if (retreat > 0.0d)
		{
			dx -= retreat * Math.sin(yaw);
			dy += retreat * Math.cos(yaw);
		}
		if (Double.isFinite(retreat) && Double.isFinite(dx) && Double.isFinite(dy) && Math.hypot(dx, dy) > 1.0d)
		{
			return Math.atan2(-dx, dy);
		}
		return yaw;
	}

	private static double overheadRetreat(Client client, boolean gpu, double cameraX, double cameraY)
	{
		double pitch = gpu ? client.getCameraFpPitch() : client.getCameraPitch() * CAMERA_RADIANS_PER_UNIT;
		if (!Double.isFinite(pitch))
		{
			return Double.NaN;
		}
		if (pitch <= 0.0d || pitch >= Math.PI)
		{
			return 0.0d;
		}

		// Near vertical, half the viewport height divided by the projection scale
		// approximates the visible depth along the ground as a fraction of the orbit radius.
		int scale = client.getScale();
		double viewportFraction = scale > 0 ? client.getViewportHeight() / (2.0d * scale) : 0.0d;
		double safeForwardFraction = Math.max(MIN_ORBIT_FORWARD_FRACTION, Math.min(1.0d, viewportFraction));
		double extraForwardFraction = safeForwardFraction - Math.cos(pitch);
		if (extraForwardFraction <= 0.0d)
		{
			return 0.0d;
		}

		double cameraZ = gpu ? client.getCameraFpZ() : client.getCameraZ();
		double horizontalRadius = Math.hypot(client.getCameraFocalPointX() - cameraX,
			client.getCameraFocalPointY() - cameraY);
		double radius = Math.hypot(horizontalRadius, client.getCameraFocalPointZ() - cameraZ);
		// Only the horizontal component of the virtual orbit is needed for the bearing.
		return Double.isFinite(radius) && radius > 1.0d ? radius * extraForwardFraction : Double.NaN;
	}

	public static BillboardDrawGeometry project(BillboardDepthCalculator calculator, LocalPoint location, double baseWorldZ,
		double viewingBearing, Rectangle image, Rectangle content)
	{
		return project(calculator, location, baseWorldZ, viewingBearing, image, content, null, 0);
	}

	public static BillboardDrawGeometry project(BillboardDepthCalculator calculator, LocalPoint location, double baseWorldZ,
		double viewingBearing, Rectangle image, Rectangle content, BillboardCanvasPoint ground, double lowestY)
	{
		if (location == null || image == null || image.isEmpty() || content == null || content.isEmpty()
			|| !Double.isFinite(baseWorldZ) || !Double.isFinite(viewingBearing))
		{
			return null;
		}
		// Sprite selection has already applied actor rotation and snapping. The
		// sheet itself faces the camera on yaw, independently of that captured view.
		double bearing = viewingBearing;
		double rightX = Math.cos(bearing), rightY = Math.sin(bearing);
		// Bounds are in captured model units, not texture pixels. Preserve both
		// dimensions and their offset from model zero, including outline padding.
		ProjectionBasis basis = projectionBasis(calculator, location, baseWorldZ, rightX, rightY);
		if (basis == null) return null;
		double shiftX = 0.0d, shiftY = 0.0d;
		if (ground != null)
		{
			// The height floor applies to the body and the flight pivot alike.
			// Move the entire quad so the floor cannot leave the pivot elevated overhead.
			BillboardCanvasPoint flight = corner(calculator, location, baseWorldZ, rightX, rightY, 0, lowestY, basis, 0, 0);
			if (flight != null)
			{
				double blend = calculator.overheadBlend();
				shiftX = (ground.x - flight.x) * blend;
				shiftY = (ground.y - flight.y) * blend;
			}
		}
		double left = image.x, right = image.getMaxX();
		double top = image.y, bottom = image.getMaxY();
		return BillboardDrawGeometry.projected(BillboardProjectedQuad.create(
			corner(calculator, location, baseWorldZ, rightX, rightY, left, top, basis, shiftX, shiftY),
			corner(calculator, location, baseWorldZ, rightX, rightY, right, top, basis, shiftX, shiftY),
			corner(calculator, location, baseWorldZ, rightX, rightY, right, bottom, basis, shiftX, shiftY),
			corner(calculator, location, baseWorldZ, rightX, rightY, left, bottom, basis, shiftX, shiftY),
			image, content));
	}

	public static double heightRatio(BillboardDepthCalculator calculator, LocalPoint location,
		double baseWorldZ, double viewingBearing)
	{
		ProjectionBasis basis = projectionBasis(calculator, location, baseWorldZ,
			Math.cos(viewingBearing), Math.sin(viewingBearing));
		return basis == null ? 1.0d : basis.ratio;
	}

	private static ProjectionBasis projectionBasis(BillboardDepthCalculator calculator, LocalPoint location,
		double baseWorldZ, double rightX, double rightY)
	{
		if (location == null) return null;
		BillboardCanvasPoint base = calculator.projectCanvasPoint(location.getX(), location.getY(), baseWorldZ);
		BillboardCanvasPoint right = calculator.projectCanvasPoint(location.getX() + rightX,
			location.getY() + rightY, baseWorldZ);
		if (base == null || right == null) return null;
		// A yaw-facing world plane rolls in screen space as the camera moves over
		// it. Its horizontal axis can even reverse after the camera passes overhead.
		// Resolve that roll from the final projection and remove it about model zero.
		double widthX = right.x - base.x, widthY = right.y - base.y;
		double width = Math.hypot(widthX, widthY);
		if (width < 1e-9) return null;
		double axisX = widthX / width, axisY = widthY / width;
		double height = axisY * base.verticalRight + axisX * base.verticalUp;
		double missingHeight = Math.max(0.0d, MIN_HEIGHT_RATIO - height);
		return new ProjectionBasis(base, axisX, axisY, missingHeight,
			Math.max(MIN_HEIGHT_RATIO, Math.min(1.0d, height)));
	}

	@RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
	private static final class ProjectionBasis
	{
		final BillboardCanvasPoint base;
		final double axisX, axisY, missingHeight, ratio;

	}

	private static BillboardCanvasPoint corner(BillboardDepthCalculator calculator, LocalPoint location,
		double baseWorldZ, double rightX, double rightY, double horizontal, double vertical, ProjectionBasis basis,
		double shiftX, double shiftY)
	{
		BillboardCanvasPoint point = calculator.projectCanvasPoint(location.getX() + rightX * horizontal,
			location.getY() + rightY * horizontal, baseWorldZ + vertical);
		if (point == null) return null;
		// A rotation about the feet is affine in screen space, so it preserves the
		// perspective divide, inverse mapping and per-pixel depth. Apply the height
		// floor along the now-upright screen axis, never along the rolled plane.
		double dx = point.x - basis.base.x, dy = point.y - basis.base.y;
		double lift = vertical * basis.missingHeight * calculator.projectionScale() / point.depth;
		return new BillboardCanvasPoint(
			basis.base.x + basis.axisX * dx + basis.axisY * dy + shiftX,
			basis.base.y - basis.axisY * dx + basis.axisX * dy + lift + shiftY,
			point.depth,
			basis.axisX * point.verticalRight - basis.axisY * point.verticalUp,
			basis.axisY * point.verticalRight + basis.axisX * point.verticalUp + basis.missingHeight);
	}
}
