package com.kierenboal.npcsnap.rendering;

import static java.lang.Double.isFinite;

import java.awt.Rectangle;
import java.util.List;
import net.runelite.api.*;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class SpriteGeometry {
    private final int MAX_SOURCE_SIZE = 4096;
    private final int MAX_SOURCE_COORD = 32768;
    private final int MAX_DRAW_SIZE = 8192;
    private final int MAX_CANVAS_COORDINATE = 1_000_000;
    private final double MAX_PROJECTION_SHEAR_SLOPE = 0.20;
    private final double MIN_VERTICAL_PROJECTION = 0.15;
    private final double FULL_VERTICAL_PROJECTION = 0.50;

    public Rectangle expandedBounds(Rectangle bounds, int padding){
        if(bounds == null || padding <= 0) return bounds;

        return new Rectangle(bounds.x - padding, bounds.y - padding, bounds.width + padding*2, bounds.height + padding*2);
    }

    public boolean isUsableSourceBounds(Rectangle bounds){
        return bounds != null
            && bounds.width > 0
            && bounds.height > 0
            && bounds.width <= MAX_SOURCE_SIZE
            && bounds.height <= MAX_SOURCE_SIZE
            && abs(bounds.x) <= MAX_SOURCE_COORD
            && abs(bounds.y) <= MAX_SOURCE_COORD;
    }

    public boolean isUsableDistance(double distance){ return isFinite(distance) && distance >= 1; }

    public int scaledSize(int sourceSize, double scale){
        if(!isFinite(scale) || scale <= 0) return -1;

        double scaled = sourceSize*scale;
        if(!isFinite(scaled) || scaled <= 0 || scaled > MAX_DRAW_SIZE) return -1;

        return max(1, (int)round(scaled));
    }

    public int projectedHeight(Point basePoint, Point topPoint){
        if(basePoint == null || topPoint == null) return 0;

        long height = abs((long)basePoint.getY() - topPoint.getY());
        if(height > MAX_DRAW_SIZE) return -1;

        return (int)height;
    }

    public int aspectWidth(Rectangle bounds, int height){
        if(height <= 0 || bounds.height <= 0) return -1;

        return scaledSize(bounds.width, height/(double)bounds.height);
    }

    /**
     * Place an orthographic sprite at its model origin using RuneLite's canvas
     * scale and depth at that same origin. Using an animated model's height to
     * choose the scale makes even a cached frame breathe as the animation runs.
     */
    public Rectangle projectedDrawBounds(Rectangle bounds, CanvasPoint origin, double canvasScale){
        if(bounds == null || bounds.isEmpty() || origin == null
            || !isUsableDistance(origin.depth) || !isFinite(origin.x) || !isFinite(origin.y))
            return null;
        double scale = canvasScale/origin.depth;
        int width = scaledSize(bounds.width, scale), height = scaledSize(bounds.height, scale);
        if(!isUsableDrawSize(width, height)) return null;
        int x = (int)round(origin.x + bounds.x*(width/(double)bounds.width));
        int y = (int)round(origin.y + bounds.y*(height/(double)bounds.height));
        return isUsableCanvasCoordinate(x) && isUsableCanvasCoordinate(y)
            ? new Rectangle(x, y, width, height)
            : null;
    }

    /**
     * Follow the projected world-up direction without fitting the animated model.
     * Inputs are the screen derivative divided by scale / depth, so zoom, model
     * height and sprite padding cannot change the lean. Near an overhead view the
     * projected up direction degenerates; smoothly fade it out before dividing.
     */
    public double projectionShearSlope(double verticalRight, double verticalUp){
        if(!isFinite(verticalRight) || !isFinite(verticalUp)
            || verticalUp <= MIN_VERTICAL_PROJECTION)
            return 0d;

        double fraction = min(1d,
            (verticalUp - MIN_VERTICAL_PROJECTION) / (FULL_VERTICAL_PROJECTION - MIN_VERTICAL_PROJECTION));
        double fade = fraction*fraction*(3d - 2d*fraction);
        double slope = verticalRight/verticalUp;
        // A soft limit avoids a sudden change in speed as the camera pans.
        return fade*MAX_PROJECTION_SHEAR_SLOPE*tanh(slope/MAX_PROJECTION_SHEAR_SLOPE);
    }

    public boolean isUsableDrawSize(int width, int height){
        return validDimension(width) && validDimension(height);
    }

    public boolean isUsableCanvasCoordinate(int coordinate){
        return abs(coordinate) <= MAX_CANVAS_COORDINATE;
    }

    /**
     * Returns the body bottom when a flying NPC has a separate shadow near model zero.
     * Model Y increases downward.
     */
    public float airborneBodyBottom(Model model){
        byte[] transparency = model.getFaceTransparencies();
        if(transparency == null) return Float.NaN;
        int[] a = model.getFaceIndices1(), b = model.getFaceIndices2(), c = model.getFaceIndices3();
        int[] colors = model.getFaceColors3();
        short[] textures = model.getFaceTextures();
        float[] y = model.getVerticesY();
        float bodyBottom = Float.NEGATIVE_INFINITY;
        float shadowTop = Float.POSITIVE_INFINITY;
        int faces = model.getFaceCount();
        for(int face=0; face<faces; face++){
            if(SpriteColors.isInvisibleFace(face, colors, transparency)) continue;
            float bottom = max(y[a[face]], max(y[b[face]], y[c[face]]));
            if(bottom < -32){
                bodyBottom = max(bodyBottom, bottom);
                continue;
            }
            float top = min(y[a[face]], min(y[b[face]], y[c[face]]));
            // Require a thin, translucent, untextured layer close to the ground.
            // Feet or other solid geometry reaching the ground rule out a separate shadow.
            if(top < -32 || bottom > 32 || bottom - top > 8
                || face >= transparency.length || Byte.toUnsignedInt(transparency[face]) < 128
                || (textures != null && face < textures.length && textures[face] != -1))
                return Float.NaN;
            shadowTop = min(shadowTop, top);
        }
        return Float.isFinite(bodyBottom) && Float.isFinite(shadowTop) && shadowTop - bodyBottom >= 64
            ? bodyBottom : Float.NaN;
    }

    /**
     * Transform model vertices into billboard space and return the lowest model-space Y.
     */
    public float transformVertices(
        Model model, int yaw, int pitch, int offsetX,
        int offsetZ, float[] spriteX, float[] spriteY, float[] spriteDepth){
        return project(model, yaw, pitch, offsetX, offsetZ, spriteX, spriteY, spriteDepth, null);
    }

    public float estimateBounds(RenderRequest request, Rectangle bounds){
        return project(request.model, request.relativeYaw, request.relativePitch, 0, 0, null, null, null, bounds);
    }

    // Preview measures rounded double coordinates. Capture stores float coordinates and depth.
    private float project(Model model, int yaw, int pitch, int offsetX, int offsetZ,
        float[] spriteX, float[] spriteY, float[] spriteDepth, Rectangle bounds){
        int minX = Integer.MAX_VALUE, minY = minX, maxX = Integer.MIN_VALUE, maxY = maxX;
        float[] verticesX = model.getVerticesX(), verticesY = model.getVerticesY();
        float[] verticesZ = model.getVerticesZ();
        int vertices = model.getVerticesCount();
        double yawSin = Perspective.SINE14[yaw] / 65536.0;
        double yawCos = Perspective.COSINE14[yaw] / 65536.0;
        int inversePitch = floorMod(-pitch, SpriteAngles.BILLBOARD_FULL_CIRCLE);
        double pitchSin = Perspective.SINE14[inversePitch] / 65536.0;
        double pitchCos = Perspective.COSINE14[inversePitch] / 65536.0;
        float lowestY = Float.NEGATIVE_INFINITY;
        for(int i=0; i<vertices; i++){
            double modelX = verticesX[i] + offsetX, modelZ = verticesZ[i] + offsetZ;
            double rotatedX = modelX*yawCos + modelZ*yawSin;
            double rotatedZ = modelZ*yawCos - modelX*yawSin;
            double y = verticesY[i]*pitchCos - rotatedZ*pitchSin;
            if(bounds == null){
                spriteX[i] = (float)rotatedX;
                spriteY[i] = (float)y;
                spriteDepth[i] = (float)(rotatedZ*pitchCos + verticesY[i]*pitchSin);
            } else {
                if(!isFinite(rotatedX) || !isFinite(y)) continue;
                int px = (int)round(rotatedX), py = (int)round(y);
                minX = min(minX, px);
                minY = min(minY, py);
                maxX = max(maxX, px);
                maxY = max(maxY, py);
            }
            lowestY = max(lowestY, verticesY[i]);
        }
        if(bounds != null){
            if(minX == Integer.MAX_VALUE) bounds.setBounds(0,0,0,0);
            else bounds.setBounds(minX, minY, max(1, maxX-minX+1), max(1, maxY-minY+1));
        }
        return lowestY;
    }

    public boolean isBackFace(float[] spriteX, float[] spriteY, float[] spriteDepth, int a, int b, int c){
        float abx = spriteX[b] - spriteX[a], aby = spriteY[b] - spriteY[a];
        float acx = spriteX[c] - spriteX[a], acy = spriteY[c] - spriteY[a];
        float normalZ = abx*acy - aby*acx;
        if(abs(normalZ) <= 1.0e-4f) return true;

        float abz = spriteDepth[b] - spriteDepth[a], acz = spriteDepth[c] - spriteDepth[a];
        float normalDepth = aby*acz - abz*acy;
        return normalZ >= 0 || !Float.isFinite(normalDepth);
    }

    public Rectangle computeBounds(List<FaceDraw> faces){
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;

        for(var face : faces){
            minX = min(minX, min(face.x0, min(face.x1, face.x2)));
            minY = min(minY, min(face.y0, min(face.y1, face.y2)));
            maxX = max(maxX, max(face.x0, max(face.x1, face.x2)));
            maxY = max(maxY, max(face.y0, max(face.y1, face.y2)));
        }

        if(minX == Integer.MAX_VALUE) return new Rectangle();

        return inclusivePixelBounds(minX, minY, maxX, maxY);
    }

    public Rectangle inclusivePixelBounds(int minX, int minY, int maxX, int maxY){
        return new Rectangle(minX, minY, max(1, maxX - minX+1), max(1, maxY - minY+1));
    }

    public double wrapUnit(double coordinate){
        double wrapped = coordinate - floor(coordinate);
        return wrapped < 0 ? wrapped + 1d : wrapped;
    }

    private boolean validDimension(int dimension){
        return dimension > 0 && dimension <= MAX_DRAW_SIZE;
    }
}
