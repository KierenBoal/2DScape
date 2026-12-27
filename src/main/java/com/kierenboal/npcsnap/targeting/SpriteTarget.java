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
    public final Renderable renderable;
    public final Actor parentActor;
    public final TileObject tileObject;
    public final ObjectObservation observedTileObject;
    public final TrackedGroundItem groundItem;
    public final double depth;
    public final int renderPriority;
    public final long priorityGroup;
    public final TargetKey targetKey;

    private SpriteTarget(TargetType type, ObjectClassification classifiedType, Renderable entity,
        Actor parentActor, ObjectObservation observed, TrackedGroundItem groundItem, double depth,
        LocalPoint point, int plane, TargetKey targetKey){
        this.type = type;
        this.classifiedType = classifiedType;
        this.renderable = entity;
        this.parentActor = parentActor;
        this.tileObject = observed != null ? observed.tileObject : null;
        this.observedTileObject = observed;
        this.groundItem = groundItem;
        this.depth = depth;
        this.renderPriority = ObjectClassifier.renderPriority(classifiedType);
        this.priorityGroup = priorityGroup(point, plane, renderPriority);
        this.targetKey = targetKey;
    }

    public static SpriteTarget forRenderable(TargetType type, ObjectClassification classifiedType,
        Renderable entity, double depth, LocalPoint point, int plane){
        return new SpriteTarget(type, classifiedType, entity, null, null, null, depth, point, plane,
            TargetKey.forRenderable(type, entity, point, plane));
    }

    public static SpriteTarget forActorSpotAnim(ActorSpotAnim actorSpotAnim, Actor actor, double depth){
        var point = actor.getLocalLocation();
        int plane = actor.getWorldView().getPlane();
        return new SpriteTarget(TargetType.ACTOR_SPOT_ANIM, ObjectClassification.EFFECT, actorSpotAnim,
            actor, null, null, depth, point, plane, TargetKey.forActorSpotAnim(actorSpotAnim, actor, point, plane));
    }

    public static SpriteTarget forGroundItem(TileItem item, TrackedGroundItem groundItem, double depth){
        return new SpriteTarget(TargetType.GROUND_ITEM, ObjectClassification.GROUND_ITEM, item, null,
            null, groundItem, depth, groundItem.localPoint, groundItem.plane, TargetKey.forGroundItem(item, groundItem));
    }

    public static SpriteTarget forTileObject(ObjectObservation observed, double depth){
        var point = firstLocalPoint(observed);
        int plane = observed.parts.isEmpty() ? -1 : observed.parts.get(0).plane;
        return new SpriteTarget(TargetType.TILE_OBJECT, observed.classifiedType, null, null, observed,
            null, depth, point, plane, TargetKey.forTileObject(observed.tileObject, point, plane));
    }

    public List<RenderablePart> parts(){
        return observedTileObject == null ? List.of() : observedTileObject.parts;
    }

    public double getDepth(){ return depth; }

    public int getRenderPriority(){ return renderPriority; }

    static long priorityGroup(LocalPoint point, int plane, int priority){
        if(priority == BillboardConstants.RENDER_PRIORITY_NONE || point == null || plane < 0)
            return PaintOrder.NO_PRIORITY_GROUP;

        int tileX = point.getX() / BillboardConstants.LOCAL_TILE_SIZE;
        int tileY = point.getY() / BillboardConstants.LOCAL_TILE_SIZE;
        return ((long)plane << 48) ^ ((long)(tileX & 0xFFFFFF) << 24) ^ (tileY & 0xFFFFFFL);
    }

    private static LocalPoint firstLocalPoint(ObjectObservation observedTileObject){
        for(var part : observedTileObject.parts){
            if(part.localPoint != null) return part.localPoint;
        }

        return null;
    }
}
