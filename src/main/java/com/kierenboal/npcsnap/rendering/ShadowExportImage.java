package com.kierenboal.npcsnap.rendering;

import lombok.*;

import com.kierenboal.npcsnap.ShadowLighting;
import java.awt.*;
import java.awt.image.BufferedImage;

/** CPU export rasterizer uses the requested export view, independent of the live camera. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class ShadowExportImage {
    public final BufferedImage image;
    public final Rectangle bounds;

    public static ShadowExportImage render(SpriteCapture capture, ShadowLighting lighting, Color color,
        ShadowLightVector light, double pitch, CanvasPoint groundOrigin){
        var sprite = capture.image;
        var bounds = new Rectangle(0,0, sprite.getWidth(), sprite.getHeight());
        var mask = capture.shadow;
        DrawGeometry geometry = null;
        if(mask != null && color.getAlpha() != 0){
            if(lighting != ShadowLighting.DIRECTIONAL_DOWN){
                mask = mask.directionalCaster();
                geometry = obliqueGeometry(mask, light, pitch, groundOrigin);
            } else {
                var spriteGeometry = DrawGeometry.rectangular(bounds);
                geometry = groundOrigin == null ? ShadowProjection.downward(mask, spriteGeometry, lighting)
                    : ShadowProjection.downward(mask, spriteGeometry, lighting, groundOrigin);
            }
            if(geometry != null) bounds = bounds.union(geometry.bounds);
        }
        var out = new BufferedImage(bounds.width, bounds.height, BufferedImage.TYPE_INT_ARGB);
        if(geometry != null){
            var shadow = mask.tinted(color);
            var sample = new ProjectedQuad.Sample();
            for(int y=geometry.bounds.y; y < geometry.bounds.getMaxY(); y++){
                for(int x=geometry.bounds.x; x < geometry.bounds.getMaxX(); x++){
                    if(!geometry.projectedQuad.sample(x + 0.5, y + 0.5, sample)) continue;
                    int pixel = shadow.getRGB(
                        Math.min(shadow.getWidth() - 1, (int)(sample.u*shadow.getWidth())),
                        Math.min(shadow.getHeight() - 1, (int)(sample.v*shadow.getHeight())));
                    int dx = x - bounds.x, dy = y - bounds.y;
                    out.setRGB(dx, dy, TriangleRasterizer.blendPixel(out.getRGB(dx, dy), pixel));
                }
            }
        }
        var g = out.createGraphics();
        try { g.drawImage(sprite, -bounds.x, -bounds.y, null); }
        finally { g.dispose(); }
        return new ShadowExportImage(out, bounds);
    }

    private static DrawGeometry obliqueGeometry(SpriteShadowMask mask, ShadowLightVector light, double pitch, CanvasPoint groundOrigin){
        // The caller supplies the light vector in the requested export view.
        double sin = Math.max(0.25, Math.abs(Math.sin(pitch)));
        double[] basis=ShadowProjection.groundBasis(mask,0,light);
        double anchorX=groundOrigin==null ? mask.centerX : groundOrigin.x;
        double anchorY=groundOrigin==null ? mask.feet+1 : groundOrigin.y;
        CanvasPoint[] corners = new CanvasPoint[4];
        for(int i=0; i<4; i++){
            double x = mask.cornerX(i) - mask.centerX, y = mask.cornerY(i) - (mask.feet+1);
            corners[i] = new CanvasPoint(anchorX+x*basis[0]+y*basis[2],anchorY-sin*(x*basis[1]+y*basis[3]),100,0,0);
        }
        return ShadowProjection.groundQuad(corners, mask, light, anchorX, anchorY, null, null);
    }
}
