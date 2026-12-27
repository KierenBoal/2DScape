package com.kierenboal.npcsnap.rendering;

import static java.lang.Double.isFinite;

import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.coords.LocalPoint;

import static java.lang.Math.*;

/** Projects the captured sprite's model-space bounds onto a camera-facing world plane. */
@lombok.experimental.UtilityClass
public class ActorWorldPlane {
    public final double MIN_HEIGHT_RATIO = 0.25;
    private final double CAMERA_RADIANS_PER_UNIT = 2d*PI/SpriteAngles.CAMERA_FULL_CIRCLE;
    private final double MIN_ORBIT_FORWARD_FRACTION = sin(PI/32d);

    /** Horizontal camera-facing right axis, using the same camera conventions as projection. */
    public double viewingBearing(Client client, LocalPoint location){
        boolean gpu = client.isGpu();
        double yaw = gpu ? client.getCameraFpYaw() : client.getCameraYaw() * CAMERA_RADIANS_PER_UNIT;
        if(!isFinite(yaw)) yaw = client.getCameraYaw() * CAMERA_RADIANS_PER_UNIT;
        if(location == null) return yaw;

        double cameraX = gpu ? client.getCameraFpX() : client.getCameraX();
        double cameraY = gpu ? client.getCameraFpY() : client.getCameraY();
        double dx = location.getX() - cameraX, dy = location.getY() - cameraY;
        double retreat = overheadRetreat(client, gpu, cameraX, cameraY);
        if(retreat > 0){
            dx -= retreat*sin(yaw);
            dy += retreat*cos(yaw);
        }
        if(isFinite(retreat) && isFinite(dx) && isFinite(dy) && hypot(dx, dy) > 1) return atan2(-dx, dy);
        return yaw;
    }

    private double overheadRetreat(Client client, boolean gpu, double cameraX, double cameraY){
        double pitch = gpu ? client.getCameraFpPitch() : client.getCameraPitch() * CAMERA_RADIANS_PER_UNIT;
        if(!isFinite(pitch)) return Double.NaN;
        if(pitch <= 0 || pitch >= PI) return 0d;

        // Near vertical, half the viewport height divided by the projection scale
        // approximates the visible depth along the ground as a fraction of the orbit radius.
        int scale = client.getScale();
        double viewportFraction = scale > 0 ? client.getViewportHeight() / (2d*scale) : 0d;
        double safeForwardFraction = max(MIN_ORBIT_FORWARD_FRACTION, min(1d, viewportFraction));
        double extraForwardFraction = safeForwardFraction - cos(pitch);
        if(extraForwardFraction <= 0) return 0d;

        double cameraZ = gpu ? client.getCameraFpZ() : client.getCameraZ();
        double horizontalRadius = hypot(client.getCameraFocalPointX() - cameraX,
            client.getCameraFocalPointY() - cameraY);
        double radius = hypot(horizontalRadius, client.getCameraFocalPointZ() - cameraZ);
        // Only the horizontal component of the virtual orbit is needed for the bearing.
        return isFinite(radius) && radius > 1 ? radius*extraForwardFraction : Double.NaN;
    }

    public DrawGeometry project(SceneProjection calculator, LocalPoint location, double baseZ,
        double viewingBearing, Rectangle image, Rectangle content, CanvasPoint ground, double lowestY){
        if(location == null || image == null || image.isEmpty() || content == null || content.isEmpty()
            || !isFinite(baseZ) || !isFinite(viewingBearing))
            return null;
        // Sprite selection has already applied actor rotation and snapping. The
        // sheet itself faces the camera on yaw, independently of that captured view.
        double bearing = viewingBearing;
        double rightX = cos(bearing), rightY = sin(bearing);
        // Bounds are in captured model units, not texture pixels. Preserve both
        // dimensions and their offset from model zero, including outline padding.
        var basis = projectionBasis(calculator, location, baseZ, rightX, rightY);
        if(basis == null) return null;
        double shiftX = 0d, shiftY = 0d;
        if(ground != null){
            // The height floor applies to the body and the flight pivot alike.
            // Move the entire quad so the floor cannot leave the pivot elevated overhead.
            var flight = corner(calculator, location, baseZ, rightX, rightY, 0, lowestY, basis, 0,0);
            if(flight != null){
                double blend = calculator.overheadBlend();
                shiftX = (ground.x - flight.x) * blend;
                shiftY = (ground.y - flight.y) * blend;
            }
        }
        double left = image.x, right = image.getMaxX();
        double top = image.y, bottom = image.getMaxY();
        return DrawGeometry.projected(ProjectedQuad.create(
            corner(calculator, location, baseZ, rightX, rightY, left, top, basis, shiftX, shiftY),
            corner(calculator, location, baseZ, rightX, rightY, right, top, basis, shiftX, shiftY),
            corner(calculator, location, baseZ, rightX, rightY, right, bottom, basis, shiftX, shiftY),
            corner(calculator, location, baseZ, rightX, rightY, left, bottom, basis, shiftX, shiftY),
            image, content));
    }

    public double heightRatio(SceneProjection calculator, LocalPoint location,
        double baseZ, double viewingBearing){
        var basis = projectionBasis(calculator, location, baseZ,
            cos(viewingBearing), sin(viewingBearing));
        return basis == null ? 1d : basis.ratio;
    }

    private ProjectionBasis projectionBasis(SceneProjection calculator, LocalPoint location,
        double baseZ, double rightX, double rightY){
        if(location == null) return null;
        var base = calculator.projectCanvasPoint(location.getX(), location.getY(), baseZ);
        var right = calculator.projectCanvasPoint(location.getX() + rightX,
            location.getY() + rightY, baseZ);
        if(base == null || right == null) return null;
        // A yaw-facing world plane rolls in screen space as the camera moves over
        // it. Its horizontal axis can even reverse after the camera passes overhead.
        // Resolve that roll from the final projection and remove it about model zero.
        double widthX = right.x - base.x, widthY = right.y - base.y, width = hypot(widthX, widthY);
        if(width < 1e-9) return null;
        double axisX = widthX/width, axisY = widthY/width;
        double height = axisY*base.verticalRight + axisX*base.verticalUp;
        double missingHeight = max(0d, MIN_HEIGHT_RATIO - height);
        return new ProjectionBasis(base, axisX, axisY, missingHeight,
            max(MIN_HEIGHT_RATIO, min(1d, height)));
    }

    @lombok.RequiredArgsConstructor
    private static final class ProjectionBasis {
        final CanvasPoint base;
        final double axisX, axisY, missingHeight, ratio;

    }

    private CanvasPoint corner(SceneProjection calculator, LocalPoint location,
        double baseZ, double rightX, double rightY, double horizontal, double vertical, ProjectionBasis basis,
        double shiftX, double shiftY){
        var point = calculator.projectCanvasPoint(location.getX() + rightX*horizontal,
            location.getY() + rightY*horizontal, baseZ + vertical);
        if(point == null) return null;
        // A rotation about the feet is affine in screen space, so it preserves the
        // perspective divide, inverse mapping and per-pixel depth. Apply the height
        // floor along the now-upright screen axis, never along the rolled plane.
        double dx = point.x - basis.base.x, dy = point.y - basis.base.y;
        double lift = vertical*basis.missingHeight*calculator.projectionScale() / point.depth;
        return new CanvasPoint(
            basis.base.x + basis.axisX*dx + basis.axisY*dy + shiftX,
            basis.base.y - basis.axisY*dx + basis.axisX*dy + lift + shiftY, point.depth,
            basis.axisX*point.verticalRight - basis.axisY*point.verticalUp,
            basis.axisY*point.verticalRight + basis.axisX*point.verticalUp + basis.missingHeight);
    }
}
