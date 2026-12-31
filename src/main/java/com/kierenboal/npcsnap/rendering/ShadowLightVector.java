package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.ShadowLighting;
import lombok.*;

/** World-space shadow displacement per unit of silhouette height. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class ShadowLightVector {
    public static final ShadowLightVector CENTERED = new ShadowLightVector(0,0);
    private static final double DIAGONAL = 0.75/sqrt(2);
    private static final ShadowLightVector WORLD = new ShadowLightVector(DIAGONAL, -DIAGONAL);
    public final double x, y;

    public ShadowLightVector view(double yaw){
        return new ShadowLightVector(x*cos(yaw) + y*sin(yaw), -x*sin(yaw) + y*cos(yaw));
    }

    public static ShadowLightVector resolve(ShadowLighting mode){
        return mode == ShadowLighting.WORLD_DIRECTIONAL ? WORLD : CENTERED;
    }
}
