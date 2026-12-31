package com.kierenboal.npcsnap.rendering;

import static java.lang.Double.isFinite;

import com.kierenboal.npcsnap.targeting.*;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

import static java.lang.Math.*;

@lombok.RequiredArgsConstructor
public final class SceneProjection {
    public static final long INVALID_CAMERA_POINT = Long.MIN_VALUE;
    private static final double MIN_CANVAS_PROJECTION_DEPTH = 50d;
    private final Client client;
    private Camera frameCamera;

    // Bounds, actor bearings and shadows follow Perspective's CPU/GPU origin.
    public static double cameraX(Client c){ return c.isGpu() ? c.getCameraFpX() : c.getCameraX(); }
    public static double cameraY(Client c){ return c.isGpu() ? c.getCameraFpY() : c.getCameraY(); }
    public static double cameraZ(Client c){ return c.isGpu() ? c.getCameraFpZ() : c.getCameraZ(); }

    public void beginFrame(){
        // BeforeRender precedes the scene's final camera, viewport and zoom setup.
        frameCamera = null;
    }

    public void beginRender(){ frameCamera = new Camera(client); }

    public void endRender(){ frameCamera = null; }

    private Camera camera(){ return frameCamera != null ? frameCamera : new Camera(client); }

    public interface CanvasProjection {
        /** Returns packed screen coordinates or {@link #INVALID_CAMERA_POINT}. */
        long project(int x, int y, int z);
    }

    private static final class Camera implements CanvasProjection {
        final boolean gpu, nativeGpu;
        final double sceneNearDepth;
        final int fixedYawSin, fixedYawCos, fixedPitchSin, fixedPitchCos;
        final double x, y, z, yawSin, yawCos, pitchSin, pitchCos, scale;
        final double distanceX, distanceY, distanceZ;
        final int viewportX, viewportY, width, height;
        Camera(Client client){
            gpu = client.isGpu();
            nativeGpu = com.kierenboal.npcsnap.occlusion.SceneVisibility.renderer(client.getDrawCallbacks())
                instanceof net.runelite.client.plugins.gpu.GpuPlugin;
            sceneNearDepth = nativeGpu ? 100d : 50d;
            // Radial paint ordering always uses the floating-point origin.
            distanceX = client.getCameraFpX(); distanceY = client.getCameraFpY(); distanceZ = client.getCameraFpZ();
            x = gpu ? distanceX : client.getCameraX();
            y = gpu ? distanceY : client.getCameraY();
            z = gpu ? distanceZ : client.getCameraZ();
            int yaw = floorMod(client.getCameraYaw(), Perspective.SINE14.length);
            int pitch = floorMod(client.getCameraPitch(), Perspective.SINE14.length);
            fixedYawSin = Perspective.SINE14[yaw]; fixedYawCos = Perspective.COSINE14[yaw];
            fixedPitchSin = Perspective.SINE14[pitch]; fixedPitchCos = Perspective.COSINE14[pitch];
            yawSin = gpu ? sin(client.getCameraFpYaw()) : fixedYawSin/65536d;
            yawCos = gpu ? cos(client.getCameraFpYaw()) : fixedYawCos/65536d;
            pitchSin = gpu ? sin(client.getCameraFpPitch()) : fixedPitchSin/65536d;
            pitchCos = gpu ? cos(client.getCameraFpPitch()) : fixedPitchCos/65536d;
            scale = client.getScale();
            viewportX = client.getViewportXOffset(); viewportY = client.getViewportYOffset();
            width = client.getViewportWidth(); height = client.getViewportHeight();
        }

        double centerX(){ return viewportX + width/2d; }

        double centerY(){ return viewportY + height/2d; }

        double pitchMagnitudeSquared(){ return pitchCos*pitchCos + pitchSin*pitchSin; }

        double forward(double localX, double localY){ return (localY - y)*yawCos - (localX - x)*yawSin; }

        /** Matches RuneLite Perspective's integer CPU and float GPU rasterization. */
        @Override public long project(int x, int y, int z){
            int extension = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE)/2;
            int minimum = -extension << Perspective.LOCAL_COORD_BITS;
            int maximum = (Constants.SCENE_SIZE + extension) << Perspective.LOCAL_COORD_BITS;
            if(x < minimum || y < minimum || x > maximum || y > maximum) return INVALID_CAMERA_POINT;
            return gpu ? transformGpu(x, y, z, null) : transformCpu(x, y, z, null);
        }

        // A destination requests raw camera coordinates, before either projection's clipping.
        private long transformGpu(float x, float y, float z, double[] out){
            float fx = x - (float)this.x, fy = y - (float)this.y, fz = z - (float)this.z;
            float ys = (float)yawSin, yc = (float)yawCos;
            float ps = (float)pitchSin, pc = (float)pitchCos, right = fx*yc + fy*ys;
            float forward = fy*yc - fx*ys, vertical = fz*pc - forward*ps, depth = forward*pc + fz*ps;
            if(out != null) return writeCameraSpace(out, right, vertical, depth);
            if(depth < MIN_CANVAS_PROJECTION_DEPTH) return INVALID_CAMERA_POINT;
            return pack(viewportX + gpuOffset(width, right, depth),
                viewportY + gpuOffset(height, vertical, depth));
        }

        private long transformCpu(int x, int y, int z, double[] out){
            x -= (int)this.x; y -= (int)this.y; z -= (int)this.z;
            int right = (x*fixedYawCos + y*fixedYawSin) >> 16;
            int forward = (y*fixedYawCos - x*fixedYawSin) >> 16;
            int vertical = (z*fixedPitchCos - forward*fixedPitchSin) >> 16;
            int depth = (forward*fixedPitchCos + z*fixedPitchSin) >> 16;
            if(out != null) return writeCameraSpace(out, right, vertical, depth);
            return depth < MIN_CANVAS_PROJECTION_DEPTH ? INVALID_CAMERA_POINT
                : pack(viewportX + width/2 + right*(int)scale/depth,
                    viewportY + height/2 + vertical*(int)scale/depth);
        }

        private static long writeCameraSpace(double[] out, double right, double vertical, double depth){
            out[0] = right;
            out[1] = vertical;
            out[2] = depth;
            return INVALID_CAMERA_POINT;
        }

        private int gpuOffset(int size, float offset, float depth){
            return round(size/2f + offset*(int)scale/depth);
        }

        private int screenOffset(int size, double offset, double depth){
            return gpu ? gpuOffset(size, (float)offset, (float)depth) : size/2 + (int)(offset*scale/depth);
        }
    }

    public Point localToCanvas(int x, int y, int z){
        long projected = camera().project(x, y, z);
        return projected == INVALID_CAMERA_POINT ? null : new Point(screenX(projected), screenY(projected));
    }

    /** Captures the current viewport and camera for one model projection. */
    public CanvasProjection snapshotCanvasProjection(){ return new Camera(client); }

    public boolean nativeGpuRenderer(){ return camera().nativeGpu; }

    /** Scene clipping is independent of the 50-unit sprite anchor projection. */
    public double sceneNearDepth(){ return camera().sceneNearDepth; }

    public void cameraSpace(double x, double y, double z, double[] out){
        var camera = camera();
        java.util.Objects.requireNonNull(out);
        if(camera.gpu) camera.transformGpu((float)x, (float)y, (float)z, out);
        else camera.transformCpu((int)x, (int)y, (int)z, out);
    }

    /** Projects to signed screen coordinates packed into a long without allocating a point. */
    public long projectCameraSpaceCoordinates(double[] point){
        var c = camera();
        if(!isFinite(point[0]) || !isFinite(point[1])
            || !isFinite(point[2]) || point[2] < c.sceneNearDepth) return INVALID_CAMERA_POINT;
        int x = c.viewportX + c.screenOffset(c.width, point[0], point[2]);
        int y = c.viewportY + c.screenOffset(c.height, point[1], point[2]);
        return abs((long)x) < Integer.MAX_VALUE/4d && abs((long)y) < Integer.MAX_VALUE/4d
            ? pack(x, y) : INVALID_CAMERA_POINT;
    }

    private static long pack(int x, int y){ return ((long)x << 32) | Integer.toUnsignedLong(y); }

    public static int screenX(long point){ return (int)(point >> 32); }

    public static int screenY(long point){ return (int)point; }

    public double depth(Projectile projectile){
        // Use the same flight origin as the sprite, independent of animated height.
        return cameraDistance(projectile.getX(), projectile.getY(), projectile.getZ());
    }

    public double depth(GraphicsObject graphic){
        var point = graphic.getLocation();
        if(point == null) return Double.NEGATIVE_INFINITY;

        double verticalOffset = EffectGeometry.graphicsVerticalOffset(client, graphic)
            + graphic.getModelHeight()/2.0;
        return cameraDistance(point, graphic.getLevel(), verticalOffset);
    }

    public double depth(ActorSpotAnim spot, Actor actor){
        var view = actor == null ? null : actor.getWorldView();
        if(view == null) return Double.NEGATIVE_INFINITY;
        if(!view.isTopLevel()){
            var location = WorldViewCoordinates.resolve(client, actor);
            return location == null ? Double.NEGATIVE_INFINITY
                : cameraDistance(location.mainPoint.getX(), location.mainPoint.getY(), location.height
                    - EffectGeometry.spotCenterOffset(actor, spot));
        }
        var point = actor.getLocalLocation();
        return point == null ? Double.NEGATIVE_INFINITY : cameraDistance(point, view.getPlane(),
            EffectGeometry.spotCenterOffset(actor, spot));
    }

    public double depth(ObjectObservation observed){
        double nearest = Double.POSITIVE_INFINITY;
        for(var part : observed.parts){
            if(part.localPoint == null || part.entity == null) continue;

            // Sort scenery by its fixed world origin, independently of the live
            // animated height while a previously captured sprite is displayed.
            double distance;
            if(part.localPoint.getWorldView() != WorldView.TOPLEVEL){
                var view = client.getWorldView(part.localPoint.getWorldView());
                var location = WorldViewCoordinates.resolvePart(client, view, part);
                if(location == null) continue;
                distance = cameraDistance(location.mainPoint.getX(), location.mainPoint.getY(), location.height);
            } else distance = cameraDistance(part.localPoint, part.plane, 0);
            if(distance < nearest) nearest = distance;
        }

        return isFinite(nearest) ? nearest : Double.NEGATIVE_INFINITY;
    }

    public double cameraDistance(LocalPoint point, int plane, double verticalOffset){
        double groundHeight = Perspective.getTileHeight(client, point, plane);
        return cameraDistance(point.getX(), point.getY(), worldHeight(groundHeight, verticalOffset));
    }

    public double cameraDistance(double localX, double localY, double worldZ){
        var camera = camera();
        double dx = localX - camera.distanceX, dy = localY - camera.distanceY, dz = worldZ - camera.distanceZ;
        return sqrt(dx*dx + dy*dy + dz*dz);
    }

    /**
     * Converts RuneLite's positive height offset (above the tile) to its world
     * z coordinate. RuneLite's world z axis increases downwards, so height is
     * subtracted from the tile height.
     */
    public static double worldHeight(double tileHeight, double verticalOffset){
        return tileHeight - verticalOffset;
    }

    public double cameraForwardDepth(LocalPoint point, int plane, double verticalOffset){
        if(point == null) return Double.NaN;

        double worldHeight = worldHeight(Perspective.getTileHeight(client, point, plane), verticalOffset);
        return cameraForwardDepth(point.getX(), point.getY(), worldHeight);
    }

    public double cameraForwardDepth(int localX, int localY, double worldHeight){
        var camera = camera();
        return (worldHeight - camera.z)*camera.pitchSin
            + camera.forward(localX, localY)*camera.pitchCos;
    }

    public double cameraForwardDepthOnVerticalPlane(int localX, int localY, int canvasY){
        var camera = camera();
        double forward = camera.forward(localX, localY), scale = camera.scale;
        if(!isFinite(forward) || forward <= 0 || !isFinite(scale) || scale <= 0) return Double.NaN;

        double screenSlope = (canvasY - camera.centerY())/scale;
        double denominator = camera.pitchCos - screenSlope*camera.pitchSin;
        if(!isFinite(denominator) || denominator <= 0) return Double.NaN;

        // Intersect the pixel's camera ray with the yaw-facing world-vertical
        // plane through the target. In camera coordinates:
        // forward * (cos^2(pitch) + sin^2(pitch)) = depth *
        // (cos(pitch) - screenSlope * sin(pitch)). Retain CPU table rounding.
        return forward*camera.pitchMagnitudeSquared()/denominator;
    }

    public CanvasPoint projectCanvasPoint(LocalPoint point, int plane, double verticalOffset){
        if(point == null || !isFinite(verticalOffset)) return null;

        double worldZ = worldHeight(Perspective.getTileHeight(client, point, plane), verticalOffset);
        return projectCanvasPoint(point.getX(), point.getY(), worldZ);
    }

    public CanvasPoint projectCanvasPoint(double localX, double localY, double worldZ){
        // Match Perspective.localToCanvas's GPU/CPU camera conventions, retaining
        // subpixel precision until rasterization. RuneLite's vertical axis points
        // down, so world-up is decreasing worldZ.
        var camera = camera();
        double translatedZ = worldZ - camera.z;
        double right = (localX - camera.x)*camera.yawCos + (localY - camera.y)*camera.yawSin;
        double forward = camera.forward(localX, localY);
        double vertical = translatedZ*camera.pitchCos - forward*camera.pitchSin;
        double depth = forward*camera.pitchCos + translatedZ*camera.pitchSin, scale = camera.scale;
        if(!isFinite(depth) || depth < MIN_CANVAS_PROJECTION_DEPTH || !isFinite(scale) || scale <= 0)
            return null;

        double canvasX = camera.centerX() + right*scale/depth, canvasY = camera.centerY() + vertical*scale/depth;
        // Differentiate the perspective divide with respect to world-up. Removing
        // the common scale/depth factor gives (right*sin(pitch)/depth, forward/depth)
        // for unit-length trig values. Retain the CPU table's rounding below.
        // Unlike a base-to-model-top delta, this never depends on animated height.
        return isFinite(canvasX) && isFinite(canvasY)
            ? new CanvasPoint(canvasX, canvasY, depth,
                right*camera.pitchSin/depth,
                forward*camera.pitchMagnitudeSquared()/depth)
            : null;
    }

    public double projectionScale(){ return camera().scale; }

    public double overheadBlend(){ return 1d - max(0d, min(1d, camera().pitchCos)); }
}
