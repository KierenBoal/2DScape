package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

public final class RenderResult {
    public int[] rowSpans;
    public final RenderResult shadow;
    public final Rectangle bounds;
    public final BufferedImage image;
    public final Rectangle sourceBounds;
    public final DrawGeometry geometry;

    public RenderResult(DrawGeometry geometry, BufferedImage image, Rectangle sourceBounds){
        this(geometry,image,sourceBounds,null);
    }

    public RenderResult(DrawGeometry geometry, BufferedImage image, Rectangle sourceBounds,
        RenderResult shadow){
        this.shadow=shadow;
        this.geometry = geometry;
        this.bounds = geometry != null ? geometry.bounds : null;
        this.image = image;
        this.sourceBounds = sourceBounds;
    }
}

