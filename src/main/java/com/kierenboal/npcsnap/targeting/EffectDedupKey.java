package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.BillboardConstants;

import net.runelite.api.*;

import lombok.*;

@EqualsAndHashCode
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class EffectDedupKey {
    private final int id, plane, tileX, tileY;

    public static EffectDedupKey of(GraphicsObject graphic){
        var point = graphic.getLocation();
        if(point == null) return null;

        return new EffectDedupKey(
            graphic.getId(), graphic.getLevel(),
            point.getX() / BillboardConstants.LOCAL_TILE_SIZE,
            point.getY() / BillboardConstants.LOCAL_TILE_SIZE
        );
    }

    public static EffectDedupKey of(ActorSpotAnim actorSpotAnim, Actor actor){
        var point = actor.getLocalLocation();
        if(point == null) return null;

        return new EffectDedupKey(
            actorSpotAnim.getId(),
            actor.getWorldView().getPlane(),
            point.getX() / BillboardConstants.LOCAL_TILE_SIZE,
            point.getY() / BillboardConstants.LOCAL_TILE_SIZE
        );
    }
}
