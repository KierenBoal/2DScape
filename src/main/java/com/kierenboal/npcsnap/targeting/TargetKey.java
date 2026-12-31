package com.kierenboal.npcsnap.targeting;

import lombok.*;

import static com.kierenboal.npcsnap.BillboardConstants.LOCAL_TILE_SIZE;
import static java.lang.System.identityHashCode;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@EqualsAndHashCode
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public final class TargetKey {
    private final long orderKey, uniqueKey;

    public static TargetKey forRenderable(TargetType type, Renderable entity, LocalPoint point, int plane){
        return of(type, renderableEntityId(type, entity), point, plane, identityHashCode(entity));
    }

    static TargetKey forTarget(TargetType type, Renderable entity, Actor owner, TileObject object,
        LocalPoint point, int plane){
        if(object != null || (type == TargetType.TILE_OBJECT && entity == null))
            return of(type, object == null ? -1 : object.getId(), point, plane, identityHashCode(object));
        if(owner != null)
            return of(type, ((ActorSpotAnim) entity).getId(), point, plane, identityHashCode(entity) ^ identityHashCode(owner));
        return forRenderable(type, entity, point, plane);
    }

    private static TargetKey of(TargetType type, int id, LocalPoint point, int plane, int identityHash){
        // The high word stores type and entity ID. The low word stores the tile.
        long order = (long)type.ordinal() << 56 | (id & 0xffffffL) << 32 | locationKey(point, plane);
        return new TargetKey(order, order*31 ^ Integer.toUnsignedLong(identityHash));
    }

    public long stableSortOrder(){ return uniqueKey; }

    private static int renderableEntityId(TargetType type, Renderable entity){
        if(entity == null) return -1;

        switch(type){
            case NPC: return ((NPC) entity).getId();
            case PROJECTILE: return ((Projectile) entity).getId();
            case GRAPHICS_OBJECT: return ((GraphicsObject) entity).getId();
            case GROUND_ITEM: return ((TileItem) entity).getId();
            default: return identityHashCode(entity);
        }
    }

    private static long locationKey(LocalPoint point, int plane){
        if(point == null) return plane & 0x3L;

        long tileX = (point.getX()/LOCAL_TILE_SIZE) & 0x7FFL, tileY = (point.getY()/LOCAL_TILE_SIZE) & 0x7FFL;
        return ((plane & 3L) << 22) | (tileX << 11) | tileY;
    }
}
