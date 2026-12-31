package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import lombok.*;
import net.runelite.api.TileItem;

@RequiredArgsConstructor(access=AccessLevel.PACKAGE)
public final class DepthSurface {
    private static final DepthSurface INVALID = new DepthSurface(null, 0,0, Double.NaN, 0, false, null);

    private final SceneProjection camera;
    private final int localX, localY;
    final double baseHeight;
    private final int modelHeight;
    private final boolean supportsWorldOcclusion;
    private final ProjectedQuad quad;

    public static DepthSurface invalid(){ return INVALID; }

    public static DepthSurface from(SceneProjection camera, PreparedDraw draw, double baseHeight){
        if(draw == null || camera == null || !Double.isFinite(baseHeight)
            || !hasArea(draw.sourceBounds) || !hasArea(draw.bounds))
            return invalid();

        var request = draw.request;
        if(request == null || request.localPoint == null || request.entity == null) return invalid();
        ProjectedQuad quad = draw.geometry != null ? draw.geometry.quad : null;
        int height = quad != null ? Math.max(1, draw.modelHeight) : draw.modelHeight;
        var point = request.localPoint;
        return new DepthSurface(camera, point.getX(), point.getY(),
            SceneProjection.worldHeight(baseHeight, request.verticalOffset), height,
            quad != null || draw.supportsWorldOcclusion, quad);
    }

    private static boolean hasArea(Rectangle bounds){
        return bounds != null && !bounds.isEmpty();
    }

    static int modelHeight(RenderRequest request){
        if(request == null || request.entity == null) return 0;
        int height = request.entity.getModelHeight();
        return Math.max(request.entity instanceof TileItem ? 1 : 0, height);
    }

    static boolean supportsWorldOcclusion(RenderRequest request){
        // Ground-item sprites use the same camera-facing depth plane as actors,
        // even when their source model is flat or reports zero height.
        return request != null && (request.entity instanceof TileItem
            || (!request.lowProfile && (request.measurement != null
                ? request.measurement.supportsVerticalPlane : ModelBounds.measureActor(request.model, false).supportsVerticalPlane)));
    }

    public boolean supportsWorldOcclusion(){ return supportsWorldOcclusion; }

    private boolean canSampleRow(int height){
        return camera != null && height > 0 && modelHeight > 0 && Double.isFinite(baseHeight);
    }

    public double depthAtRow(int height, int canvasY){
        if(!canSampleRow(height)) return Double.NaN;

        return camera.cameraForwardDepthOnVerticalPlane(localX, localY, canvasY);
    }

    public double depthAt(int x, int y, int width, int height, int canvasY){
        if(width <= 0 || height <= 0) return Double.NaN;
        return quad == null ? depthAtRow(height, canvasY) : quad.depthAt((x + 0.5)/width, (y + 0.5)/height);
    }
}
