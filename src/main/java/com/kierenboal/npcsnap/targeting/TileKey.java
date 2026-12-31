package com.kierenboal.npcsnap.targeting;

import lombok.*;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class TileKey {
    private final WorldView worldView;
    private final int plane, tileX, tileY;

    public static TileKey of(WorldView view, LocalPoint point, int plane){
        return point == null ? null : new TileKey(view, plane,
            point.getSceneX(), point.getSceneY());
    }

    @Override public boolean equals(Object other){
        if(this == other) return true;

        if(!(other instanceof TileKey)) return false;

        var that = (TileKey) other;
        return worldView == that.worldView && plane == that.plane && tileX == that.tileX
            && tileY == that.tileY;
    }

    @Override public int hashCode(){
        int tile = 31*(31*plane + tileX) + tileY;
        return 31*tile + System.identityHashCode(worldView);
    }
}
