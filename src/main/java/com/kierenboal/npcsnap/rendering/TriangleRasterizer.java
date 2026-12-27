package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

public final class TriangleRasterizer {
    private static final float MIN_TRIANGLE_AREA = 1.0e-6f;

    private TriangleRasterizer(){}

    static void rasterizeTriangle(int[] pixels, int width, int height,
        float x0, float y0, float x1, float y1, float x2, float y2,
        int argb, TextureSample texture, TextureUvs uv, int bands){
        if(texture == null && argb >>> 24 == 0) return;

        float area = edge(x0, y0, x1, y1, x2, y2);
        if(abs(area) < MIN_TRIANGLE_AREA) return;

        int minX = clampRasterCoordinate((int)floor(min(x0, min(x1, x2))), width);
        int maxX = clampRasterCoordinate((int)ceil(max(x0, max(x1, x2))), width);
        int minY = clampRasterCoordinate((int)floor(min(y0, min(y1, y2))), height);
        int maxY = clampRasterCoordinate((int)ceil(max(y0, max(y1, y2))), height);
        if(minX > maxX || minY > maxY) return;

        float inverseArea = 1f/area;
        float dx0 = (y2-y1)*inverseArea, dx1 = (y0-y2)*inverseArea;
        float sampleX = minX + 0.5f, sampleY = minY + 0.5f;
        float rowW0 = edge(x1, y1, x2, y2, sampleX, sampleY) * inverseArea;
        float rowW1 = edge(x2, y2, x0, y0, sampleX, sampleY) * inverseArea;
        float dy0 = (x1-x2)*inverseArea, dy1 = (x2-x0)*inverseArea;
        for(int y=minY; y<=maxY; y++){
            int index = y*width + minX;
            float w0 = rowW0, w1 = rowW1;
            for(int x=minX; x<=maxX; x++, index++){
                float w2 = 1f - w0 - w1;
                if(w0 >= 0 && w1 >= 0 && w2 >= 0){
                    int color = argb;
                    if(texture != null){
                        int texel = texture.pixel(w0*uv.u0 + w1*uv.u1 + w2*uv.u2,
                            w0*uv.v0 + w1*uv.v1 + w2*uv.v2);
                        color = texel == 0 ? 0 : SpriteColors.modulateTexturePixel(texel, argb, bands);
                    }
                    if(color != 0) pixels[index] = blendPixel(pixels[index], color);
                }

                w0 += dx0;
                w1 += dx1;
            }
            rowW0 += dy0;
            rowW1 += dy1;
        }
    }

    public static int blendPixel(int destination, int source){
        int alpha = source >>> 24;
        if(alpha == 0) return destination;
        int behind = destination >>> 24;
        if(alpha == 255 || behind == 0) return source;

        // Keep the destination weight unrounded until each channel is multiplied.
        int weight = behind*(255-alpha);
        int opacity = alpha + weight/255;
        int result = opacity << 24;
        for(int shift=0; shift<24; shift+=8){
            int front = source >>> shift & 255, back = destination >>> shift & 255;
            int channel = behind == 255 ? (front*alpha + back*(255-alpha))/255
                : (front*alpha + back*weight/255)/opacity;
            result |= channel << shift;
        }
        return result;
    }

    public static float edge(float ax, float ay, float bx, float by, float px, float py){
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    public static int clampRasterCoordinate(int coordinate, int dimension){
        return max(0, min(dimension-1, coordinate));
    }
}
