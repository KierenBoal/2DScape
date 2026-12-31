package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.rendering.PaintOrder;

import java.util.List;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

public final class SpriteTarget {
    public final TargetType type;
    public final ObjectClassification classifiedType;
    public final Renderable entity;
    public final Actor owner;
    public final TileObject object;
    public final ObjectObservation observation;
    public final TrackedGroundItem groundItem;
    public final double depth;
    public final int renderPriority;
    public final long priorityGroup;
    public final TargetKey key;

    private SpriteTarget(TargetType type, ObjectClassification classifiedType, Renderable entity,
        Actor parentActor, ObjectObservation observed, TrackedGroundItem groundItem, double depth,
        LocalPoint point, int plane){
        this.type = type;
        this.classifiedType = classifiedType;
        this.entity = entity;
        owner = parentActor != null ? parentActor : entity instanceof Actor ? (Actor) entity : null;
        object = observed != null ? observed.object : null;
        observation = observed;
        this.groundItem = groundItem;
        this.depth = depth;
        renderPriority = ObjectClassification.renderPriority(classifiedType);
        priorityGroup = priorityGroup(point, plane, renderPriority);
        key = TargetKey.forTarget(type, entity, parentActor, object, point, plane);
    }

    public static SpriteTarget forRenderable(TargetType type, ObjectClassification classifiedType,
        Renderable entity, double depth, LocalPoint point, int plane){
        return new SpriteTarget(type, classifiedType, entity, null, null, null, depth, point, plane);
    }

    public static SpriteTarget forActorSpotAnim(ActorSpotAnim actorSpotAnim, Actor actor, double depth){
        var point = actor.getLocalLocation();
        int plane = actor.getWorldView().getPlane();
        return new SpriteTarget(TargetType.ACTOR_SPOT_ANIM, ObjectClassification.EFFECT, actorSpotAnim,
            actor, null, null, depth, point, plane);
    }

    public static SpriteTarget forGroundItem(TileItem item, TrackedGroundItem groundItem, double depth){
        return new SpriteTarget(TargetType.GROUND_ITEM, ObjectClassification.GROUND_ITEM, item, null,
            null, groundItem, depth, groundItem.localPoint, groundItem.plane);
    }

    public static SpriteTarget forTileObject(ObjectObservation observed, double depth){
        var point = firstLocalPoint(observed);
        int plane = observed.parts.isEmpty() ? -1 : observed.parts.get(0).plane;
        return new SpriteTarget(TargetType.TILE_OBJECT, observed.classifiedType, null, null, observed,
            null, depth, point, plane);
    }

    public List<RenderablePart> parts(){
        return observation == null ? List.of() : observation.parts;
    }

    static long priorityGroup(LocalPoint point, int plane, int priority){
        if(priority == BillboardConstants.RENDER_PRIORITY_NONE || point == null || plane < 0)
            return PaintOrder.NO_PRIORITY_GROUP;

        int tileX = point.getX()/BillboardConstants.LOCAL_TILE_SIZE;
        int tileY = point.getY()/BillboardConstants.LOCAL_TILE_SIZE;
        return ((long)plane << 48) ^ ((long)(tileX & 0xFFFFFF) << 24) ^ (tileY & 0xFFFFFFL);
    }

    private static LocalPoint firstLocalPoint(ObjectObservation observation){
        for(var part : observation.parts){
            if(part.localPoint != null) return part.localPoint;
        }

        return null;
    }
}
