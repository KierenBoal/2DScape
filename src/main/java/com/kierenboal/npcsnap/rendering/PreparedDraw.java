package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.occlusion.SupportingFootprint;
import java.awt.Rectangle;
import java.awt.image.*;
import net.runelite.api.*;

public final class PreparedDraw {
    public final RenderRequest request;
    public java.awt.Color highlight;
    public int highlightWidth, highlightFeather;
    public final RenderResult result;
    public RenderResult shadow;
    public long stableCasterOrder;
    public double shadowDistanceSquared;
    public final int paintOrder;
    public final BufferedImage image;
    public final Rectangle bounds, sourceBounds;
    public final DrawGeometry geometry;
    public final TileObject ignoredObject;
    public final SupportingFootprint supportingGround;
    public final int surfaceRow, modelHeight;
    public final boolean supportsWorldOcclusion;

    DrawGeometry blitGeometry(){
        return geometry != null ? geometry : DrawGeometry.rectangular(bounds);
    }

    public boolean canBlit(){
        return image != null && bounds != null && !bounds.isEmpty()
            && image.getRaster().getDataBuffer() instanceof DataBufferInt;
    }

    public Actor overheadActor(){
        return request != null && request.entity instanceof Actor && bounds != null && !bounds.isEmpty()
            ? (Actor) request.entity : null;
    }

    public PreparedDraw shadowDraw(){
        // A projected shadow shares the footprint but is never clipped by submersion.
        return shadow == null ? null : new PreparedDraw(request, shadow, 0, ignoredObject,
            Integer.MAX_VALUE, null, modelHeight, this);
    }

    public PreparedDraw(
        RenderRequest request, RenderResult result, int paintOrder,
        TileObject ignoredObject){
        this(request, result, paintOrder, ignoredObject, Integer.MAX_VALUE, null, 0);
    }

    public PreparedDraw(RenderRequest request, RenderResult result, int paintOrder,
        TileObject ignoredObject, int surfaceRow, ModelBounds.ActorMeasurement observation,
        int observedModelHeight){
        this(request, result, paintOrder, ignoredObject, surfaceRow, observation, observedModelHeight, null);
    }

    private PreparedDraw(RenderRequest request, RenderResult result, int order, TileObject owner,
        int cutoff, ModelBounds.ActorMeasurement observation, int height, PreparedDraw parent){
        this.request = request;
        this.result = result;
        shadow = result != null ? result.shadow : null;
        paintOrder = order;
        image = result != null ? result.image : null;
        bounds = result != null ? result.bounds : null;
        sourceBounds = result != null ? result.sourceBounds : null;
        geometry = result != null ? result.geometry : null;
        ignoredObject = owner;
        surfaceRow = cutoff;
        supportingGround = parent == null ? SupportingFootprint.capture(request, owner) : parent.supportingGround;
        if(parent != null){
            modelHeight = Math.max(1, height);
            supportsWorldOcclusion = true;
            return;
        }
        // Animated models can reuse their model and vertex buffers on the next
        // getModel() call. Capture these scalars before preparing other entities
        // or gathering scenery; compositing must not reclassify overwritten data.
        // A world-object sprite always uses a camera-facing depth plane. Its live
        // animation can be flat or have stale/zero height while an upright cached
        // sprite is displayed; those frames must not bypass scenery occlusion.
        boolean heldActor = observation != null ? !observation.hasModel : request != null && request.entity instanceof Actor
            && (request.model == null || request.model.getVerticesCount() <= 0);
        if(observation == null) height = DepthSurface.modelHeight(request);
        boolean upright = owner != null || heldActor;
        modelHeight = upright ? Math.max(1, height) : height;
        supportsWorldOcclusion = upright
            || (modelHeight > 0 && (observation != null ? observation.supportsVerticalPlane
                : DepthSurface.supportsWorldOcclusion(request)));
    }
}

