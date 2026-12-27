package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.*;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.occlusion.ScenePlanes;
import com.kierenboal.npcsnap.rendering.*;

import java.awt.Rectangle;
import java.util.function.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.RequiredArgsConstructor
public final class BillboardTargetEligibility {
    private final Client client;
    private final NpcSnapConfig config;
    private final RenderRequestFactory requestFactory;
    private final Function<RenderRequest, Rectangle> projectedBounds;
    private final BiPredicate<Renderable, RenderRequest> renderedCenterInFront;
    private final BiPredicate<Renderable, RenderRequest> renderedVertexInFront;

    public boolean actor(LocalPoint playerPoint, LocalPoint actorLocation, Actor actor, Rectangle viewport){
        return actorOrSpotAnimation(playerPoint, actorLocation, actor, null, viewport);
    }

    private boolean actorOrSpotAnimation(LocalPoint player, LocalPoint point, Actor actor,
        ActorSpotAnim spot, Rectangle viewport){
        var view = actor.getWorldView();
        boolean nested = !view.isTopLevel();
        var location = nested ? WorldViewCoordinates.resolve(client, actor) : null;
        if(nested && location == null) return false;
        LocalPoint anchor = nested ? location.mainPoint : point;
        int plane = nested ? client.getTopLevelWorldView().getPlane() : view.getPlane();
        if(!hasEligibleLocation(player, anchor, plane)) return false;
        if(spot == null){
            var tilePolygon = actor.getCanvasTilePoly();
            if(tilePolygon != null && tilePolygon.getBounds().intersects(viewport)) return true;
        } else if(spot.getModel() == null){
            return false;
        }

        Renderable entity = spot != null ? spot : actor;
        int centerOffset = spot != null ? (int)EffectGeometry.spotCenterOffset(actor, spot)
            : actor.getAnimationHeightOffset() + actor.getModelHeight() / 2;
        Point center = projectCenter(anchor, plane, centerOffset, location);
        if(isInside(viewport, center)) return true;

        RenderRequest request = spot != null
            ? requestFactory.buildActorSpotAnimation(spot, actor) : requestFactory.buildActor(actor);
        return inView(entity, request, viewport);
    }

    public boolean projectile(LocalPoint playerPoint, Projectile projectile, Rectangle viewport){
        if(!projectileInWorld(playerPoint, projectile)) return false;

        Point canvasPoint = Perspective.localToCanvas(
            client, (int)projectile.getX(), (int)projectile.getY(), (int)Math.round(projectile.getZ()));
        return isInside(viewport, canvasPoint)
            || inView(projectile, requestFactory.buildProjectile(projectile), viewport);
    }

    public boolean projectileInWorld(LocalPoint playerPoint, Projectile projectile){
        return projectile != null
            && projectile.getModel() != null
            && hasEligibleLocation(playerPoint, ProjectileGeometry.localPoint(projectile), projectile.getFloor());
    }

    public boolean graphicsObject(LocalPoint playerPoint, GraphicsObject object, Rectangle viewport){
        var location = object.getLocation();
        if(!hasEligibleLocation(playerPoint, location, object.getLevel()) || object.getModel() == null)
            return false;

        Point canvasPoint = Perspective.localToCanvas(client, location, object.getLevel(),
            EffectGeometry.graphicsVerticalOffset(client, object));
        return isInside(viewport, canvasPoint)
            || inView(object, requestFactory.buildGraphicsObject(object), viewport);
    }

    public boolean actorSpotAnimation(Actor actor, ActorSpotAnim spotAnimation, Rectangle viewport){
        return actor != null && spotAnimation != null && viewport != null
            && actorOrSpotAnimation(WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer()),
                actor.getLocalLocation(), actor, spotAnimation, viewport);
    }

    public boolean groundItem(LocalPoint playerPoint, TileItem item, TrackedGroundItem groundItem, Rectangle viewport){
        if(groundItem == null || !hasEligibleLocation(playerPoint, groundItem.localPoint, groundItem.plane))
            return false;

        Point canvasPoint = Perspective.localToCanvas(
            client, groundItem.localPoint,
            groundItem.plane,
            groundItem.verticalOffset + Math.max(0, item.getModelHeight() / 2));
        return isInside(viewport, canvasPoint)
            || inView(item, requestFactory.buildGroundItem(item, groundItem), viewport);
    }

    public boolean tileObject(LocalPoint playerPoint, ObjectObservation observed, Rectangle viewport){
        if(playerPoint == null || observed == null) return false;

        for(var part : observed.parts){
            if(part.localPoint == null || part.renderable == null) continue;
            var mainPoint = part.localPoint;
            int plane = part.plane;
            WorldViewCoordinates.ResolvedLocation location = null;
            if(part.localPoint.getWorldView() != WorldView.TOPLEVEL){
                var view = client.getWorldView(part.localPoint.getWorldView());
                location = WorldViewCoordinates.resolvePart(client, view, part);
                if(location == null) continue;
                mainPoint = location.mainPoint;
                plane = client.getTopLevelWorldView().getPlane();
            }
            if(!hasEligibleLocation(playerPoint, mainPoint, plane)) continue;

            Point canvasPoint = projectCenter(mainPoint, plane, Math.max(0, part.renderable.getModelHeight() / 2), location);
            if(isInside(viewport, canvasPoint)) return true;

            var request = requestFactory.buildStaticObjectPart(part);
            if(inView(part.renderable, request, viewport)) return true;
        }
        return false;
    }

    private Point projectCenter(LocalPoint point, int plane, int offset, WorldViewCoordinates.ResolvedLocation location){
        return location == null ? Perspective.localToCanvas(client, point, plane, offset)
            : Perspective.localToCanvas(client, point.getX(), point.getY(), (int)Math.round(location.height) - offset);
    }

    public boolean hasEligibleLocation(LocalPoint player, LocalPoint target, int targetPlane){
        return player != null
            && target != null
            && eligiblePlane(targetPlane)
            && isWithinRadius(player, target, config.billboardRadiusTiles());
    }

    private boolean eligiblePlane(int targetPlane){
        return config.renderBillboardsOnAllPlanes()
            || ScenePlanes.shouldRenderTargetPlane(client.getPlane(), targetPlane);
    }

    private static boolean isWithinRadius(LocalPoint source, LocalPoint target, int radiusTiles){
        int dx = source.getX() - target.getX(), dy = source.getY() - target.getY();
        int radius = radiusTiles*BillboardConstants.LOCAL_TILE_SIZE;
        return dx*dx + dy*dy <= radius*radius;
    }

    private boolean inView(Renderable entity, RenderRequest request, Rectangle viewport){
        if(renderedCenterInFront.test(entity, request)) return true;
        var bounds = projectedBounds.apply(request);
        return (bounds != null && bounds.intersects(viewport)) || renderedVertexInFront.test(entity, request);
    }

    private static boolean isInside(Rectangle viewport, Point point){
        return point != null && viewport.contains(point.getX(), point.getY());
    }
}
