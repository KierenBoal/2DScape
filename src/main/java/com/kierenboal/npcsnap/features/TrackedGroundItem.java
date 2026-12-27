package com.kierenboal.npcsnap.features;

import net.runelite.api.coords.LocalPoint;

public final class TrackedGroundItem {
    public final int plane;
    public final LocalPoint localPoint;
    public final int verticalOffset;

    public TrackedGroundItem(int plane, LocalPoint point, int verticalOffset){
        this.plane = plane;
        this.localPoint = point;
        this.verticalOffset = Math.max(0, verticalOffset);
    }
}

