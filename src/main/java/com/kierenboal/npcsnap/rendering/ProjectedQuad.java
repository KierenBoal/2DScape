package com.kierenboal.npcsnap.rendering;

import static java.lang.Double.isFinite;

import java.awt.*;
import lombok.*;
import net.runelite.api.Point;

import static java.lang.Math.*;

/** A world parallelogram projected through the camera, including its perspective divide. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class ProjectedQuad {
    public final Rectangle bounds;
    private final double[] forward, inverse;
    private final double contentCenterU, contentTopV;

    public static ProjectedQuad create(CanvasPoint topLeft, CanvasPoint topRight,
        CanvasPoint bottomRight, CanvasPoint bottomLeft, Rectangle image, Rectangle content){
        CanvasPoint[] corners = {topLeft, topRight, bottomRight, bottomLeft};
        if(image == null || image.isEmpty() || content == null || content.isEmpty()) return null;
        double minX = Double.POSITIVE_INFINITY, minY = minX, maxX = -minX, maxY = maxX;
        double area = 0d;
        for(var p : corners){
            if(p == null || !isFinite(p.x) || !isFinite(p.y)
                || !isFinite(p.depth) || p.depth < 50d
                || abs(p.x) > 1_000_000 || abs(p.y) > 1_000_000)
                return null;
            minX = min(minX, p.x);
            minY = min(minY, p.y);
            maxX = max(maxX, p.x);
            maxY = max(maxY, p.y);
        }
        for(int i=0; i<4; i++){
            CanvasPoint a = corners[i], b = corners[(i+1) % 4];
            area += a.x*b.y - b.x*a.y;
        }
        int left = (int)floor(minX), top = (int)floor(minY);
        int width = (int)ceil(maxX)-left, height = (int)ceil(maxY)-top;
        if(abs(area) < 2 || maxX-minX < 1 || maxY-minY < 1 || width > 8192 || height > 8192) return null;
        // Homogeneous camera coordinates are affine over a world plane. Columns
        // are its two edges and origin; division by the third row supplies depth.
        double x = topLeft.x*topLeft.depth, y = topLeft.y*topLeft.depth;
        double[] h = {
            topRight.x*topRight.depth - x, bottomLeft.x*bottomLeft.depth - x, x,
            topRight.y*topRight.depth - y, bottomLeft.y*bottomLeft.depth - y, y,
            topRight.depth - topLeft.depth, bottomLeft.depth - topLeft.depth, topLeft.depth
        };
        double[] inv = invert(h);
        if(inv == null) return null;
        return new ProjectedQuad(new Rectangle(left, top, width, height), h, inv,
            (content.getCenterX() - image.x) / image.width, (content.y - image.y) / (double)image.height);
    }

    /** Reusable output avoids allocating in the pixel loop. Depth is camera-forward depth. */
    public static final class Sample {
        public double u, v, depth;

        int pixel(int[] pixels, int width, int height){
            int x = min(width-1, (int)(u*width)), y = min(height-1, (int)(v*height));
            return pixels[y*width+x];
        }
    }

    boolean sameSampling(ProjectedQuad other){
        return other != null && java.util.Arrays.equals(inverse, other.inverse);
    }

    public boolean sample(double x, double y, Sample result){
        double reciprocalDepth = inverse[6] * x + inverse[7] * y + inverse[8];
        if(!isFinite(reciprocalDepth) || reciprocalDepth <= 0) return false;
        result.u = (inverse[0] * x + inverse[1] * y + inverse[2]) / reciprocalDepth;
        result.v = (inverse[3] * x + inverse[4] * y + inverse[5]) / reciprocalDepth;
        result.depth = 1d/reciprocalDepth;
        return result.u >= 0 && result.u < 1 && result.v >= 0 && result.v < 1
            && isFinite(result.depth);
    }

    public double nearestDepth(){ return depthAt(forward[6] < 0 ? 1 : 0, forward[7] < 0 ? 1 : 0); }

    public double depthAt(double u, double v){ return forward[6] * u + forward[7] * v + forward[8]; }

    /** Screen-space length of a texture axis, estimated at the center of the quad. */
    double axisLength(boolean horizontal){
        int axis = horizontal ? 0 : 1;
        double depth = depthAt(0.5,0.5);
        double x = (0.5*(forward[0] + forward[1]) + forward[2]) / depth;
        double y = (0.5*(forward[3] + forward[4]) + forward[5]) / depth;
        return hypot(forward[axis] - x*forward[6 + axis],
            forward[3 + axis] - y*forward[6 + axis]) / depth;
    }

    public Point canvasPoint(double u, double v){
        double depth = depthAt(u, v);
        return new Point((int)round((forward[0] * u + forward[1] * v + forward[2]) / depth),
            (int)round((forward[3] * u + forward[4] * v + forward[5]) / depth));
    }

    public Point contentTopCenter(){ return canvasPoint(contentCenterU, contentTopV); }

    public Polygon polygon(){
        Point a = canvasPoint(0,0), b = canvasPoint(1,0), c = canvasPoint(1,1), d = canvasPoint(0,1);
        return new Polygon(new int[] {a.getX(), b.getX(), c.getX(), d.getX()},
            new int[] {a.getY(), b.getY(), c.getY(), d.getY()}, 4);
    }

    private static double[] invert(double[] m){
        double a = m[0], b = m[1], c = m[2];
        double d = m[3], e = m[4], f = m[5];
        double g = m[6], h = m[7], i = m[8];
        double[] cofactors = {
            e*i-f*h, c*h-b*i, b*f-c*e,
            f*g-d*i, a*i-c*g, c*d-a*f,
            d*h-e*g, b*g-a*h, a*e-b*d
        };
        double determinant = a*cofactors[0] + b*cofactors[3] + c*cofactors[6];
        if(!isFinite(determinant) || abs(determinant) < 1e-8d) return null;
        for(int k=0; k<9; k++){
            cofactors[k] /= determinant;
            if(!isFinite(cofactors[k])) return null;
        }
        return cofactors;
    }
}
