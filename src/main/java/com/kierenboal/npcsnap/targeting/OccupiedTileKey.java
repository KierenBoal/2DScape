package com.kierenboal.npcsnap.targeting;

import lombok.*;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class OccupiedTileKey {
    private final WorldView worldView;
    private final int plane, tileX, tileY;

    public static OccupiedTileKey of(WorldView view, LocalPoint point, int plane){
        return point == null ? null : new OccupiedTileKey(view, plane,
            point.getSceneX(), point.getSceneY());
    }

    @Override public boolean equals(Object other){
        if(this == other) return true;

        if(!(other instanceof OccupiedTileKey)) return false;

        var that = (OccupiedTileKey) other;
        return worldView == that.worldView && plane == that.plane
            && tileX == that.tileX
            && tileY == that.tileY;
    }

    @Override public int hashCode(){
        int tile = 31*(31*plane + tileX) + tileY;
        return 31*tile + System.identityHashCode(worldView);
    }
}
