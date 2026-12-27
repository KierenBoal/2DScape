package com.kierenboal.npcsnap.occlusion;

@lombok.experimental.UtilityClass
public class ScenePlanes {
    public boolean shouldRenderTargetPlane(int plane, int targetPlane){ return plane == targetPlane; }
}
