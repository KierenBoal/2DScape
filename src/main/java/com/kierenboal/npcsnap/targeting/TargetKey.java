package com.kierenboal.npcsnap.targeting;

import lombok.*;

import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.features.TrackedGroundItem;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@EqualsAndHashCode
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class TargetKey {
    private final long orderKey, uniqueKey;

    public static TargetKey forRenderable(TargetType type, Renderable entity, LocalPoint point, int plane){
        return of(type, renderableEntityId(type, entity), point, plane, System.identityHashCode(entity));
    }

    public static TargetKey forActorSpotAnim(ActorSpotAnim actorSpotAnim, Actor actor, LocalPoint point, int plane){
        return of(TargetType.ACTOR_SPOT_ANIM, actorSpotAnim.getId(), point, plane,
            System.identityHashCode(actorSpotAnim) ^ System.identityHashCode(actor));
    }

    public static TargetKey forGroundItem(TileItem item, TrackedGroundItem groundItem){
        LocalPoint point = groundItem != null ? groundItem.localPoint : null;
        int plane = groundItem != null ? groundItem.plane : -1;
        return of(TargetType.GROUND_ITEM, item.getId(), point, plane, System.identityHashCode(item));
    }

    public static TargetKey forTileObject(TileObject object, LocalPoint point, int plane){
        int objectId = object != null ? object.getId() : -1;
        return of(TargetType.TILE_OBJECT, objectId, point, plane, System.identityHashCode(object));
    }

    private static TargetKey of(TargetType type, int id, LocalPoint point, int plane, int identityHash){
        long orderKey = composeOrderKey(type.ordinal(), id, locationKey(point, plane));
        return new TargetKey(orderKey, composeUniqueKey(orderKey, identityHash));
    }

    public static int compareForQueueOrder(TargetKey left, TargetKey right){
        int byOrder = Long.compare(left.orderKey, right.orderKey);
        if(byOrder != 0) return byOrder;

        return Long.compare(left.uniqueKey, right.uniqueKey);
    }

    public long stableSortOrder(){ return uniqueKey; }

    private static int renderableEntityId(TargetType type, Renderable entity){
        if(entity == null) return -1;

        switch(type){
            case NPC: return ((NPC) entity).getId();
            case PROJECTILE: return ((Projectile) entity).getId();
            case GRAPHICS_OBJECT: return ((GraphicsObject) entity).getId();
            case GROUND_ITEM: return ((TileItem) entity).getId();
            default: return System.identityHashCode(entity);
        }
    }

    private static long composeOrderKey(int typeOrdinal, int entityId, long locationKey){
        long key = ((long)typeOrdinal & 0xFFL) << 56;
        key |= ((long)entityId & 0xFFFFFFL) << 32;
        key |= locationKey & 0xFFFFFFFFL;
        return key;
    }

    private static long composeUniqueKey(long orderKey, int identityHash){
        return (orderKey*31L) ^ (identityHash & 0xFFFFFFFFL);
    }

    private static long locationKey(LocalPoint point, int plane){
        if(point == null) return plane & 0x3L;

        long tileX = (point.getX() / BillboardConstants.LOCAL_TILE_SIZE) & 0x7FFL;
        long tileY = (point.getY() / BillboardConstants.LOCAL_TILE_SIZE) & 0x7FFL;
        long planeBits = plane & 0x3L;
        return (planeBits << 22) | (tileX << 11) | tileY;
    }
}
