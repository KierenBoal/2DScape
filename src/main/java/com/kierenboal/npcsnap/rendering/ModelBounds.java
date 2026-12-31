package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.BillboardConstants;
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
        return previous > 0 && abs(current - previous)/previous > min(100, percent)/100d;
    }

    public static int vertexCount(Model model, float[] x, float[] y, float[] z){
        return x == null || y == null || z == null ? 0
            : min(model.getVerticesCount(), min(x.length, min(y.length, z.length)));
    }

    public static ModelBounds sample(Model model, boolean rotationInvariant){
        if(model == null) return null;
        if(!rotationInvariant) return measureActor(model, true).bounds;

        // Projectile models may already contain their changing flight pitch.
        float[] x = model.getVerticesX(), y = model.getVerticesY(), z = model.getVerticesZ();
        int count = vertexCount(model, x, y, z);
        if(count <= 0) return null;
        double radiusSquared = 0;
        for(int i=0; i<count; i++){
            radiusSquared = max(radiusSquared, (double)x[i]*x[i] + (double)y[i]*y[i] + (double)z[i]*z[i]);
        }
        double diameter = 2*sqrt(radiusSquared);
        return new ModelBounds(diameter, diameter);
    }

    static boolean isLowProfile(Model model, int height){
        return measureActor(model, false).lowProfile(height);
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
        float minSum = minX, maxSum = maxX, minDiff = minX, maxDiff = maxX;
        // HotSpot 21.0.12 C2 crashes compiling the ten min/max reductions
        // together. Use comparisons and reject NaNs explicitly to keep the same profile checks.
        for(int i=0; i<count; i++){
            float vx = x[i], vy = y[i], vz = z[i];
            if(Float.isNaN(vx) || Float.isNaN(vy) || Float.isNaN(vz)){
                return new ActorMeasurement(null, true, false, false, false);
            }
            if(vx < minX) minX = vx;
            if(vx > maxX) maxX = vx;
            if(vy < minY) minY = vy;
            if(vy > maxY) maxY = vy;
            if(vz < minZ) minZ = vz;
            if(vz > maxZ) maxZ = vz;
            // Diagonal shafts can have an almost square axis-aligned box.
            float sum = vx + vz, diff = vx - vz;
            if(sum < minSum) minSum = sum;
            if(sum > maxSum) maxSum = sum;
            if(diff < minDiff) minDiff = diff;
            if(diff > maxDiff) maxDiff = diff;
        }

        // The profile uses the original float spans and requires all advertised vertices.
        double horizontalSpan = max(maxX - minX, maxZ - minZ), verticalSpan = maxY - minY;
        boolean validProfile = count > 0 && count == vertexCount
            && Double.isFinite(horizontalSpan) && Double.isFinite(verticalSpan);
        boolean vertical = validProfile && verticalSpan >= max(2d, horizontalSpan*0.10);
        var bounds = measureBounds ? measuredBounds(box,
            count > 0 ? (double)maxX - minX : 0, count > 0 ? (double)maxY - minY : 0,
            count > 0 ? (double)maxZ - minZ : 0) : null;
        // A broad footprint can disappear edge-on. Keep narrow shafts and small upright models as-is.
        double depth = min(maxX - minX, maxZ - minZ), sumSpan = maxSum - minSum, diffSpan = maxDiff - minDiff;
        boolean flat = validProfile && count >= 3 && depth > 0 && depth*4 >= horizontalSpan
            && min(sumSpan, diffSpan)*4 >= max(sumSpan, diffSpan) && verticalSpan*3 <= depth;
        return new ActorMeasurement(bounds, vertexCount > 0, validProfile, vertical, flat);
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
        private static final ActorMeasurement MISSING = new ActorMeasurement(null, false, false, false, false);
        public final ModelBounds bounds;
        public final boolean hasModel;
        final boolean validProfile;
        public final boolean supportsVerticalPlane;
        final boolean flat;

        // Short or ground-aligned models need a ground plane.
        boolean lowProfile(int height){
            return validProfile && (!supportsVerticalPlane || (height >= 0 && height <= BillboardConstants.LOCAL_TILE_SIZE/4));
        }
    }
}
