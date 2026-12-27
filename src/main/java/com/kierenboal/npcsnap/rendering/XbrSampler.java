// Adapted from Hyllian's xBR level 2 shader. See upscale-notices.txt.
package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

/** The four rotations of xBR level 2 share one corner classifier. */
@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
final class XbrSampler {
    private static final int TIP = 1;
    private static final int CORNER = 2;
    private static final int SHALLOW = 4;
    private static final int STEEP = 8;
    private static final int[] RIGHT_X = {1,0,-1,0};
    private static final int[] RIGHT_Y = {0,-1,0,1};
    private final SpriteSampler source;
    private final double scale;
    private final int[] cornerFlags = new int[4];
    private final int[] cornerColors = new int[4];
    private final SpriteSampler.ColorSum sum = new SpriteSampler.ColorSum();
    private int texelX = -1;
    private int texelY = -1;
    private int center;

    int sample(double x, double y){
        int ix = (int)x, iy = (int)y;
        if(ix != texelX || iy != texelY){
            texelX = ix;
            texelY = iy;
            center = source.texel(ix, iy);
            for(int corner=0; corner<cornerFlags.length; corner++) classify(corner);
        }

        double localX = x - ix, localY = y - iy;
        int even = center, odd = center;
        for(int corner=0; corner<cornerFlags.length; corner++){
            double weight = cornerWeight(cornerFlags[corner], localX, localY);
            if(weight > 0){
                if((corner & 1) == 0){
                    even = blend(even, cornerColors[corner], weight);
                } else {
                    odd = blend(odd, cornerColors[corner], weight);
                }
            }
            double nextX = 1 - localY;
            localY = localX;
            localX = nextX;
        }
        return difference(center, even) > difference(center, odd) ? even : odd;
    }

    private void classify(int corner){
        int rightX = RIGHT_X[corner], rightY = RIGHT_Y[corner];
        int right = at(1,0, rightX, rightY), below = at(0,1, rightX, rightY);
        cornerFlags[corner] = 0;
        double e = luma(center), f = luma(right), h = luma(below);
        if(e == f || e == h) return;
        // Neighborhood in this rotation:
        //        b
        //     d  e  f  f4
        //     g  h  i  i4
        //        h5 i5
        double b = luma(at(0,-1, rightX, rightY)), c = luma(at(1,-1, rightX, rightY));
        double d = luma(at(-1,0, rightX, rightY)), g = luma(at(-1,1, rightX, rightY));
        double i = luma(at(1,1, rightX, rightY));
        double f4 = luma(at(2,0, rightX, rightY)), h5 = luma(at(0,2, rightX, rightY));
        double i4 = luma(at(2,1, rightX, rightY)), i5 = luma(at(1,2, rightX, rightY));
        double across = distance(e, c, g, i, f4, h5, h, f, b, d, i4, i5);
        double along = distance(h, d, i5, f, b, i4, e, i, g, h5, c, f4);
        if(across > along) return;
        cornerColors[corner] = abs(e - f) <= abs(e - h) ? right : below;
        int flags = TIP;
        if(across + 0.1 <= along && (different(f, b) && different(f, c)
            || different(h, d) && different(h, g)
            || !different(e, i) && (different(f, f4) && different(f, i4) || different(h, h5) && different(h, i5))
            || !different(e, g) || !different(e, c))){
            flags |= CORNER;
            double fg = abs(f - g), hc = abs(h - c);
            if(2*fg <= hc && e != g && d != g) flags |= SHALLOW;
            if(2*hc <= fg && e != c && b != c) flags |= STEEP;
        }
        cornerFlags[corner] = flags;
    }

    private double cornerWeight(int flags, double x, double y){
        if(flags == 0) return 0;
        double weight = ramp(x + y - 1.75, scale/2);
        if((flags & CORNER) != 0) weight = max(weight, ramp(x + y - 1.5, scale/2));
        if((flags & SHALLOW) != 0) weight = max(weight, ramp(0.5*x + y-1, scale));
        if((flags & STEEP) != 0) weight = max(weight, ramp(x + 0.5*y-1, scale));
        return weight;
    }

    private static double ramp(double distance, double slope){ return min(1, max(0,0.5 + distance*slope)); }

    private int at(int x, int y, int rightX, int rightY){
        return source.texel(texelX + x*rightX - y*rightY, texelY + x*rightY + y*rightX);
    }

    private static double luma(int color){
        double alpha = (color >>> 24) / 255.0;
        double rgb = (14.352*((color >>> 16) & 255) + 28.176*((color >>> 8) & 255) + 5.472*(color & 255)) / 255;
        return (50 + rgb) * alpha;
    }

    private static boolean different(double first, double second){ return abs(first - second) > 9; }

    private static double distance(double a, double b, double c, double d, double e, double f,
        double g, double h, double i, double j, double k, double l){
        return abs(a - b) + abs(a - c) + abs(d - e) + abs(d - f)
            + abs(i - j) + abs(k - l) + 2*abs(g - h);
    }

    private int blend(int first, int second, double weight){
        sum.clear();
        sum.add(first, 1 - weight);
        sum.add(second, weight);
        return sum.color(1, false);
    }

    private static int difference(int first, int second){
        int a = first >>> 24, b = second >>> 24;
        return 255*abs(a - b) + abs(((first >>> 16) & 255) * a - ((second >>> 16) & 255) * b)
            + abs(((first >>> 8) & 255) * a - ((second >>> 8) & 255) * b)
            + abs((first & 255) * a - (second & 255) * b);
    }
}
