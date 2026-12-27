package com.kierenboal.npcsnap.targeting;

import lombok.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

/** Resolves nested-world-view coordinates (used by sailing) into the top-level scene. */
@lombok.experimental.UtilityClass
public class WorldViewCoordinates {
    /** Coordinates use RuneLite's X, height (down), Y projection convention. */
    public ResolvedLocation resolve(Client client, Actor actor){
        if(actor == null || actor.getWorldView() == null || actor.getLocalLocation() == null) return null;
        var source = actor.getWorldView();
        var point = actor.getLocalLocation();
        double height = source.isTopLevel()
            ? Perspective.getFootprintTileHeight(client, point, source.getPlane(), actor.getFootprintSize())
            : source.getTileHeight(point.getX(), point.getY(), source.getPlane());
        return resolve(client, source, point, source.getPlane(), height);
    }

    public ResolvedLocation resolve(Client client, WorldView source, LocalPoint point, int plane, double height){
        var top = client.getTopLevelWorldView();
        if(top == null || source == null || point == null) return null;
        if(source.isTopLevel()) return new ResolvedLocation(source, point, plane, point, height);
        var owner = owningEntity(top, source);
        var projection = source.getMainWorldProjection();
        if(owner == null || owner.isHiddenForOverlap() || projection == null || owner.getLocalLocation() == null)
            return null;
        var origin = owner.getLocalLocation();
        height += top.getTileHeight(origin.getX(), origin.getY(), top.getPlane());
        float[] projected = projection.project(point.getX(), (float)height, point.getY());
        if(projected == null || projected.length < 3 || !Float.isFinite(projected[0]) || !Float.isFinite(projected[1]) || !Float.isFinite(projected[2]))
            return null;
        return new ResolvedLocation(source, point, plane,
            new LocalPoint(Math.round(projected[0]), Math.round(projected[2]), top), projected[1]);
    }

    public ResolvedLocation resolvePart(Client client, WorldView view, RenderablePart part){
        if(view == null) return null;
        double height = part.worldHeight != Integer.MIN_VALUE ? part.worldHeight
            : view.getTileHeight(part.localPoint.getX(), part.localPoint.getY(), part.plane);
        return resolve(client, view, part.localPoint, part.plane, height);
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class ResolvedLocation {
        public final WorldView source;
        public final LocalPoint sourcePoint;
        public final int sourcePlane;
        public final LocalPoint mainPoint;
        public final double height;
    }

    public LocalPoint toMainWorld(WorldView topLevel, Actor actor){
        if(actor == null) return null;
        return toMainWorld(topLevel, actor.getWorldView(), actor.getLocalLocation());
    }

    public LocalPoint toMainWorld(Client client, Actor actor){
        if(actor == null || actor.getWorldView() == null) return null;
        if(actor.getWorldView().isTopLevel()) return actor.getLocalLocation();
        var location = resolve(client, actor);
        return location != null ? location.mainPoint : null;
    }

    public WorldEntity owningEntity(WorldView topLevel, WorldView source){
        if(topLevel == null || source == null || source.isTopLevel() || topLevel.worldEntities() == null)
            return null;
        for(var entity : topLevel.worldEntities()){
            if(entity != null && entity.getWorldView() == source) return entity;
        }
        return null;
    }

    public int toMainWorldOrientation(WorldView topLevel, Actor actor){
        if(actor == null) return 0;
        var owner = owningEntity(topLevel, actor.getWorldView());
        return Math.floorMod(actor.getCurrentOrientation() + (owner != null ? owner.getOrientation() : 0), 2048);
    }

    public LocalPoint toMainWorld(WorldView topLevel, WorldView source, LocalPoint point){
        if(point == null || source == null || source.isTopLevel()) return point;
        if(topLevel == null) return null;
        if(topLevel.worldEntities() == null) return null;
        var owner = owningEntity(topLevel, source);
        return owner != null ? owner.transformToMainWorld(point) : null;
    }
}
