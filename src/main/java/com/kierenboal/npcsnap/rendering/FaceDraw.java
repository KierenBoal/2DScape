package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import lombok.*;

@RequiredArgsConstructor
public final class FaceDraw {
    public final int x0, y0, x1, y1, x2, y2;
    private final int argb;
    @Getter private final double depth;
    private final TextureSample texture;
    private final TextureUvs uv;

    public void rasterize(int[] pixels, int width, int height, Rectangle bounds, double scale, int bands){
        int color = argb >>> 24 == 0 ? argb : NpcSnapColorBanding.snapTexturePixel(argb, bands);
        boolean textured = texture != null && uv != null;
        TriangleRasterizer.rasterizeTriangle(pixels, width, height,
            (float)((x0 - bounds.x)*scale), (float)((y0 - bounds.y)*scale),
            (float)((x1 - bounds.x)*scale), (float)((y1 - bounds.y)*scale),
            (float)((x2 - bounds.x)*scale), (float)((y2 - bounds.y)*scale),
            color, textured ? texture : null, textured ? uv : null, textured ? bands : 0);
    }
}
