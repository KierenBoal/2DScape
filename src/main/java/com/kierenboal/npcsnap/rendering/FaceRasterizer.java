package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;

@lombok.experimental.UtilityClass
public class FaceRasterizer {
    public void rasterizeFace(int[] imagePixels, int width, int height,
        Rectangle bounds, double quality, FaceDraw face, int bands){
        var texture = face.isTextured() ? face.getTextureSample() : null;
        int argb = NpcSnapColorBanding.snapFacePixel(face.getArgb(), bands);
        TriangleRasterizer.rasterizeTriangle(
            imagePixels, width,
            height,
            scaled(face.x0, bounds.x, quality),
            scaled(face.y0, bounds.y, quality),
            scaled(face.x1, bounds.x, quality),
            scaled(face.y1, bounds.y, quality),
            scaled(face.x2, bounds.x, quality),
            scaled(face.y2, bounds.y, quality),
            argb, texture, texture == null ? null : face.getTextureUvs(), texture == null ? 0 : bands
        );
    }

    private float scaled(int coordinate, int origin, double quality){
        return (float)((coordinate - origin) * quality);
    }
}
