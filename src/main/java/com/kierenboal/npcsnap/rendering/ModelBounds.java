package com.kierenboal.npcsnap.rendering;

import lombok.*;
import net.runelite.api.*;

import static java.lang.Math.*;

/** Model-unit dimensions: camera movement and perspective cannot trigger a resize. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class ModelBounds {
    public final double width, height;
    private final double hullWidth, hullHeight, hullDepth;

    public ModelBounds(double width, double height){ this(width, height, width, height, 0); }

    public boolean exceeds(ModelBounds previous, int percent){
        return previous != null && percent > 0
            && (changed(width, previous.width, percent) || changed(height, previous.height, percent)
                || changed(hullWidth, previous.hullWidth, percent) || changed(hullHeight, previous.hullHeight, percent)
                || changed(hullDepth, previous.hullDepth, percent));
    }

    private static boolean changed(double current, double previous, int percent){
        return previous > 0 && abs(current - previous) / previous > min(100, percent) / 100d;
    }

    public static ModelBounds sample(Model model, boolean rotationInvariant){
        if(model == null) return null;
        if(!rotationInvariant) return measureActor(model, true).bounds;

        // Projectile models may already contain their changing flight pitch.
        float[] x = model.getVerticesX(), y = model.getVerticesY(), z = model.getVerticesZ();
        int count = x == null || y == null || z == null ? 0
            : min(model.getVerticesCount(), min(x.length, min(y.length, z.length)));
        if(count <= 0) return null;
        double radiusSquared = 0;
        for(int i=0; i<count; i++){
            radiusSquared = max(radiusSquared, (double)x[i] * x[i] + (double)y[i] * y[i] + (double)z[i] * z[i]);
        }
        double diameter = 2*sqrt(radiusSquared);
        return new ModelBounds(diameter, diameter);
    }

    public static ActorMeasurement measureActor(Model model, boolean measureBounds){
        if(model == null) return ActorMeasurement.MISSING;
        AABB box = measureBounds ? model.getAABB(0) : null;
        int vertexCount = model.getVerticesCount();
        float[] x = model.getVerticesX(), y = model.getVerticesY(), z = model.getVerticesZ();
        int count = x == null || y == null || z == null ? 0
            : min(vertexCount, min(x.length, min(y.length, z.length)));
        float minX = Float.POSITIVE_INFINITY, minY = minX, minZ = minX;
        float maxX = Float.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for(int i=0; i<count; i++){
            minX = min(minX, x[i]); maxX = max(maxX, x[i]);
            minY = min(minY, y[i]); maxY = max(maxY, y[i]);
            minZ = min(minZ, z[i]); maxZ = max(maxZ, z[i]);
        }

        // The profile uses the original float spans and requires all advertised vertices.
        double horizontalSpan = max(maxX - minX, maxZ - minZ);
        double verticalSpan = maxY - minY;
        boolean validProfile = count > 0 && count == vertexCount
            && Double.isFinite(horizontalSpan) && Double.isFinite(verticalSpan);
        boolean vertical = validProfile && ModelProfile.supportsVerticalPlaneOcclusion(horizontalSpan, verticalSpan);
        var bounds = measureBounds ? measuredBounds(box,
            count > 0 ? (double)maxX - minX : 0, count > 0 ? (double)maxY - minY : 0,
            count > 0 ? (double)maxZ - minZ : 0) : null;
        return new ActorMeasurement(bounds, vertexCount > 0, validProfile, vertical);
    }

    private static ModelBounds measuredBounds(AABB box, double spanX, double spanY, double spanZ){
        double hullWidth = max(spanX, spanZ), hullDepth = min(spanX, spanZ);
        double width = hullWidth, height = spanY;
        if(box != null){
            width = max(width, 2d*max(box.getExtremeX(), box.getExtremeZ()));
            height = max(height, 2d*box.getExtremeY());
        }
        return width > 0 || height > 0 ? new ModelBounds(width, height, hullWidth, spanY, hullDepth) : null;
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class ActorMeasurement {
        private static final ActorMeasurement MISSING = new ActorMeasurement(null, false, false, false);
        public final ModelBounds bounds;
        public final boolean hasModel;
        final boolean validProfile;
        public final boolean supportsVerticalPlane;
    }
}
