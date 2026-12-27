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
        float w0StepX = (y2 - y1) * inverseArea;
        float w1StepX = (y0 - y2) * inverseArea;
        float sampleX = minX + 0.5f;
        float rowW0 = edge(x1, y1, x2, y2, sampleX, minY + 0.5f) * inverseArea;
        float rowW1 = edge(x2, y2, x0, y0, sampleX, minY + 0.5f) * inverseArea;
        float w0StepY = (x1 - x2) * inverseArea;
        float w1StepY = (x2 - x0) * inverseArea;
        for(int y=minY; y<=maxY; y++){
            int row = y*width;
            float w0 = rowW0, w1 = rowW1;
            for(int x=minX; x<=maxX; x++){
                float w2 = 1f - w0 - w1;
                if(w0 >= 0 && w1 >= 0 && w2 >= 0){
                    int color = argb;
                    if(texture != null){
                        int texel = texture.pixel(w0*uv.u0 + w1*uv.u1 + w2*uv.u2,
                            w0*uv.v0 + w1*uv.v1 + w2*uv.v2);
                        color = texel == 0 ? 0 : SpriteColors.modulateTexturePixel(texel, argb, bands);
                    }
                    if(color != 0){
                        int index = row + x;
                        pixels[index] = blendPixel(pixels[index], color);
                    }
                }

                w0 += w0StepX;
                w1 += w1StepX;
            }
            rowW0 += w0StepY;
            rowW1 += w1StepY;
        }
    }

    public static int blendPixel(int destination, int source){
        int sourceAlpha = (source >>> 24) & 0xFF;
        if(sourceAlpha <= 0) return destination;

        if(sourceAlpha >= 0xFF) return source;

        int destinationAlpha = (destination >>> 24) & 0xFF;
        if(destinationAlpha == 0) return source;
        int outAlpha = sourceAlpha + destinationAlpha*(255 - sourceAlpha) / 255;

        int inverseAlpha = 255 - sourceAlpha;
        int sourceRed = (source >> 16) & 0xFF;
        int sourceGreen = (source >> 8) & 0xFF;
        int sourceBlue = source & 0xFF;
        int destinationRed = (destination >> 16) & 0xFF;
        int destinationGreen = (destination >> 8) & 0xFF;
        int destinationBlue = destination & 0xFF;
        if(destinationAlpha == 255){
            int red = (sourceRed*sourceAlpha + destinationRed*inverseAlpha) / 255;
            int green = (sourceGreen*sourceAlpha + destinationGreen*inverseAlpha) / 255;
            int blue = (sourceBlue*sourceAlpha + destinationBlue*inverseAlpha) / 255;
            return 0xff000000 | (red << 16) | (green << 8) | blue;
        }
        int outRed = (sourceRed*sourceAlpha + destinationRed*destinationAlpha*inverseAlpha/255) / outAlpha;
        int outGreen = (sourceGreen*sourceAlpha + destinationGreen*destinationAlpha*inverseAlpha/255) / outAlpha;
        int outBlue = (sourceBlue*sourceAlpha + destinationBlue*destinationAlpha*inverseAlpha/255) / outAlpha;
        return (outAlpha << 24) | (outRed << 16) | (outGreen << 8) | outBlue;
    }

    public static float edge(float ax, float ay, float bx, float by, float px, float py){
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    public static int clampRasterCoordinate(int coordinate, int dimension){
        return max(0, min(dimension-1, coordinate));
    }
}
