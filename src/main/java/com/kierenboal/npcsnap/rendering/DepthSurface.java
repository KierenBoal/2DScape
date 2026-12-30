package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import lombok.*;
import net.runelite.api.TileItem;

@RequiredArgsConstructor(access=AccessLevel.PACKAGE)
public final class DepthSurface {
    private static final DepthSurface INVALID = new DepthSurface(null, 0,0, Double.NaN, 0, false, null, null, null);

    private final SceneProjection depthCalculator;
    private final int baseLocalX, baseLocalY;
    private final double baseHeight;
    private final int modelHeight;
    private final boolean supportsWorldOcclusion;
    private final Rectangle sourceBounds, drawBounds;
    private final ProjectedQuad projectedQuad;

    public static DepthSurface invalid(){ return INVALID; }

    public static DepthSurface from(SceneProjection depthCalculator, PreparedDraw draw, double baseHeight){
        if(draw == null || depthCalculator == null || !Double.isFinite(baseHeight)
            || !hasArea(draw.sourceBounds) || !hasArea(draw.bounds))
            return invalid();

        var request = draw.request;
        if(request == null || request.localPoint == null || request.renderable == null) return invalid();
        ProjectedQuad quad = draw.geometry != null ? draw.geometry.projectedQuad : null;
        int height = quad != null ? Math.max(1, draw.modelHeight) : draw.modelHeight;
        var point = request.localPoint;
        return new DepthSurface(depthCalculator, point.getX(), point.getY(),
            SceneProjection.worldHeight(baseHeight, request.verticalOffset), height,
            quad != null || draw.supportsWorldOcclusion, draw.sourceBounds, draw.bounds, quad);
    }

    private static boolean hasArea(Rectangle bounds){
        return bounds != null && bounds.width > 0 && bounds.height > 0;
    }

    static int modelHeight(RenderRequest request){
        if(request == null || request.renderable == null) return 0;
        int height = request.renderable.getModelHeight();
        return request.renderable instanceof TileItem ? Math.max(1, height) : Math.max(0, height);
    }

    static boolean supportsWorldOcclusion(RenderRequest request){
        // Ground-item sprites use the same camera-facing depth plane as actors,
        // even when their source model is flat or reports zero height.
        return request != null && (request.renderable instanceof TileItem
            || (!request.lowProfile && (request.measurement != null
                ? request.measurement.supportsVerticalPlane : ModelProfile.supportsVerticalPlaneOcclusion(request.model))));
    }

    public boolean supportsWorldOcclusion(){ return supportsWorldOcclusion; }

    private boolean canSampleRow(int height){
        return depthCalculator != null && sourceBounds != null && drawBounds != null
            && height > 0 && modelHeight > 0 && Double.isFinite(baseHeight);
    }

    public double depthAtRow(int height, int canvasY){
        if(!canSampleRow(height)) return Double.NaN;

        return depthCalculator.cameraForwardDepthOnVerticalPlane(baseLocalX, baseLocalY, canvasY);
    }

    public DebugPoint debugPointAt(int sourceX, int sourceY, int width, int height, int canvasY){
        if(projectedQuad != null && width > 0 && height > 0){
            return new DebugPoint(baseLocalX, baseLocalY, baseHeight, 0d, 0d,
                projectedQuad.depthAt((sourceX + 0.5) / width, (sourceY + 0.5) / height));
        }
        if(width <= 0 || !canSampleRow(height)) return DebugPoint.invalid();

        double horizontalOffset = sourceBounds.x + (sourceX + 0.5) * sourceBounds.width/width;
        return new DebugPoint(baseLocalX, baseLocalY, baseHeight, horizontalOffset, 0d,
            depthCalculator.cameraForwardDepthOnVerticalPlane(baseLocalX, baseLocalY, canvasY));
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class DebugPoint {
        public final int localX, localY;
        public final double height, horizontalOffset, verticalOffset, depth;

        private static DebugPoint invalid(){
            return new DebugPoint(0,0, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
    }
}
