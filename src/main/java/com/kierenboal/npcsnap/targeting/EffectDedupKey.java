package com.kierenboal.npcsnap.targeting;

import static com.kierenboal.npcsnap.BillboardConstants.LOCAL_TILE_SIZE;
import net.runelite.api.coords.LocalPoint;

import net.runelite.api.*;

import lombok.*;

@EqualsAndHashCode
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class EffectDedupKey {
    private final int id, plane, tileX, tileY;

    public static EffectDedupKey of(GraphicsObject graphic){
        var point = graphic.getLocation();
        return point == null ? null : key(graphic.getId(), graphic.getLevel(), point);
    }

    public static EffectDedupKey of(ActorSpotAnim spot, Actor actor){
        var point = actor.getLocalLocation();
        return point == null ? null : key(spot.getId(), actor.getWorldView().getPlane(), point);
    }

    private static EffectDedupKey key(int id, int plane, LocalPoint point){
        return new EffectDedupKey(id, plane, point.getX()/LOCAL_TILE_SIZE, point.getY()/LOCAL_TILE_SIZE);
    }
}
