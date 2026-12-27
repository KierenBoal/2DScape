// Adapted from Hyllian's xBR level 2 shader. See upscale-notices.txt.
package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

/** The four rotations of xBR level 2 share one corner classifier. */
@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
final class XbrSampler {
    private static final int TIP = 1, CORNER = 2, SHALLOW = 4, STEEP = 8;
    private static final int[] RIGHT_X = {1,0,-1,0};
    private static final int[] RIGHT_Y = {0,-1,0,1};
    private final SpriteSampler source;
    private final double scale;
    private final int[] cornerFlags = new int[4];
    private final int[] cornerColors = new int[4];
    private int texelX = -1, texelY = -1, center;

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
                int color = cornerColors[corner];
                if((corner & 1) == 0) even = source.blend(even, color, weight);
                else odd = source.blend(odd, color, weight);
            }
            double nextX = 1 - localY;
            localY = localX;
            localX = nextX;
        }
        return difference(center, even) > difference(center, odd) ? even : odd;
    }

    private void classify(int corner){
        int dx = RIGHT_X[corner], dy = RIGHT_Y[corner];
        int right = at(1,0, dx, dy), below = at(0,1, dx, dy);
        cornerFlags[corner] = 0;
        double e = luma(center), f = luma(right), h = luma(below);
        if(e == f || e == h) return;
        // Neighborhood in this rotation:
        //        b
        //     d  e  f  f4
        //     g  h  i  i4
        //        h5 i5
        double b = luma(at(0,-1, dx, dy)), c = luma(at(1,-1, dx, dy));
        double d = luma(at(-1,0, dx, dy)), g = luma(at(-1,1, dx, dy));
        double i = luma(at(1,1, dx, dy));
        double f4 = luma(at(2,0, dx, dy)), h5 = luma(at(0,2, dx, dy));
        double i4 = luma(at(2,1, dx, dy)), i5 = luma(at(1,2, dx, dy));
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

    private int at(int x, int y, int dx, int dy){
        return source.texel(texelX + x*dx - y*dy, texelY + x*dy + y*dx);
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

    private static int difference(int first, int second){
        int a = first >>> 24, b = second >>> 24;
        int distance = 255*abs(a-b);
        for(int shift=0; shift<24; shift+=8)
            distance += abs((first >>> shift & 255)*a - (second >>> shift & 255)*b);
        return distance;
    }
}
