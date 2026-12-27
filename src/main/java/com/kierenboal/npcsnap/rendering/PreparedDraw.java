package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.occlusion.SupportingFootprint;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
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
    public final TileObject occlusionIgnoredTileObject;
    public final SupportingFootprint supportingGround;
    public final int surfaceOcclusionRow, modelHeight;
    public final boolean supportsWorldOcclusion;

    public PreparedDraw shadowDraw(){ return shadow == null ? null : new PreparedDraw(this, shadow); }
    private PreparedDraw(PreparedDraw parent, RenderResult result){
        this.request=parent.request; this.result=result; this.shadow=result.shadow;
        this.paintOrder = 0;
        this.image=result.image; this.bounds=result.bounds; this.sourceBounds=result.sourceBounds;
        this.geometry=result.geometry; this.occlusionIgnoredTileObject=parent.occlusionIgnoredTileObject;
        // Ground/water submersion clips the body, not its projected shadow.
        this.surfaceOcclusionRow=Integer.MAX_VALUE; this.modelHeight=Math.max(1,parent.modelHeight);
        this.supportsWorldOcclusion=true;
        this.supportingGround=parent.supportingGround;
    }

    public Rectangle visualBounds(){
        Rectangle visual=new Rectangle(bounds);
        visual.grow(highlightWidth, highlightWidth);
        for(RenderResult layer=shadow; layer!=null; layer=layer.shadow)
            if(layer.bounds!=null) visual=visual.union(layer.bounds);
        return visual;
    }

    public PreparedDraw(
        RenderRequest request, RenderResult result, int paintOrder,
        TileObject occlusionIgnoredTileObject){
        this(request, result, paintOrder, occlusionIgnoredTileObject, Integer.MAX_VALUE, null, 0);
    }

    public PreparedDraw(RenderRequest request, RenderResult result, int paintOrder,
        TileObject occlusionIgnoredTileObject, int surfaceOcclusionRow, ModelBounds.ActorMeasurement observation,
        int observedModelHeight){
        this.request = request;
        this.result = result;
        this.shadow = result != null ? result.shadow : null;
        this.paintOrder = paintOrder;
        this.image = result != null ? result.image : null;
        this.bounds = result != null ? result.bounds : null;
        this.sourceBounds = result != null ? result.sourceBounds : null;
        this.geometry = result != null ? result.geometry : null;
        this.occlusionIgnoredTileObject = occlusionIgnoredTileObject;
        this.surfaceOcclusionRow = surfaceOcclusionRow;
        this.supportingGround=SupportingFootprint.capture(request,occlusionIgnoredTileObject);
        // Animated models can reuse their model and vertex buffers on the next
        // getModel() call. Capture these scalars before preparing other entities
        // or gathering scenery; compositing must not reclassify overwritten data.
        boolean worldObjectSprite = occlusionIgnoredTileObject != null;
        // A world-object sprite always uses a camera-facing depth plane. Its live
        // animation can be flat or have stale/zero height while an upright cached
        // sprite is displayed; those frames must not bypass scenery occlusion.
        boolean heldActor = observation != null ? !observation.hasModel : request != null && request.renderable instanceof Actor
            && (request.model == null || request.model.getVerticesCount() <= 0);
        int liveHeight = observation != null ? observedModelHeight : DepthSurface.modelHeight(request);
        this.modelHeight = worldObjectSprite || heldActor ? Math.max(1, liveHeight) : liveHeight;
        this.supportsWorldOcclusion = worldObjectSprite || heldActor
            || (modelHeight > 0 && (observation != null ? observation.supportsVerticalPlane
                : DepthSurface.supportsWorldOcclusion(request)));
    }
}

