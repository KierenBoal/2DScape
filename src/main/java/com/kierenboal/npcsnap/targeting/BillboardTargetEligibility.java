package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.*;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.occlusion.ScenePlanes;
import com.kierenboal.npcsnap.rendering.*;
import static net.runelite.api.Perspective.localToCanvas;

import java.awt.Rectangle;
import java.util.function.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.RequiredArgsConstructor
public final class BillboardTargetEligibility {
    private final Client client;
    private final NpcSnapConfig config;
    private final RenderRequestFactory factory;
    private final Function<RenderRequest, Rectangle> projectedBounds;
    private final BiPredicate<Renderable, RenderRequest> centerInFront;
    private final BiPredicate<Renderable, RenderRequest> vertexInFront;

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

        int centerOffset = spot != null ? (int)EffectGeometry.spotCenterOffset(actor, spot)
            : actor.getAnimationHeightOffset() + actor.getModelHeight() / 2;
        Point center = projectCenter(anchor, plane, centerOffset, location);
        if(isInside(viewport, center)) return true;

        return spot == null ? inView(actor, factory.buildActor(actor), viewport)
            : inView(spot, factory.buildActorSpotAnimation(spot, actor), viewport);
    }

    public boolean projectile(LocalPoint playerPoint, Projectile projectile, Rectangle viewport){
        if(!projectileInWorld(playerPoint, projectile)) return false;

        Point center = localToCanvas(
            client, (int)projectile.getX(), (int)projectile.getY(), (int)Math.round(projectile.getZ()));
        return isInside(viewport, center)
            || inView(projectile, factory.buildProjectile(projectile), viewport);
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

        Point center = localToCanvas(client, location, object.getLevel(),
            EffectGeometry.graphicsVerticalOffset(client, object));
        return isInside(viewport, center)
            || inView(object, factory.buildGraphicsObject(object), viewport);
    }

    public boolean actorSpotAnimation(Actor actor, ActorSpotAnim spotAnimation, Rectangle viewport){
        return actor != null && spotAnimation != null && viewport != null
            && actorOrSpotAnimation(WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer()),
                actor.getLocalLocation(), actor, spotAnimation, viewport);
    }

    public boolean groundItem(LocalPoint playerPoint, TileItem item, TrackedGroundItem groundItem, Rectangle viewport){
        if(groundItem == null || !hasEligibleLocation(playerPoint, groundItem.localPoint, groundItem.plane))
            return false;

        Point center = localToCanvas(
            client, groundItem.localPoint,
            groundItem.plane,
            groundItem.verticalOffset + Math.max(0, item.getModelHeight() / 2));
        return isInside(viewport, center)
            || inView(item, factory.buildGroundItem(item, groundItem), viewport);
    }

    public boolean tileObject(LocalPoint playerPoint, ObjectObservation observed, Rectangle viewport){
        if(playerPoint == null || observed == null) return false;

        for(var part : observed.parts){
            if(part.localPoint == null || part.renderable == null) continue;
            int world = part.localPoint.getWorldView();
            boolean nested = world != WorldView.TOPLEVEL;
            var location = nested ? WorldViewCoordinates.resolvePart(client, client.getWorldView(world), part) : null;
            if(nested && location == null) continue;
            var mainPoint = nested ? location.mainPoint : part.localPoint;
            int plane = nested ? client.getTopLevelWorldView().getPlane() : part.plane;
            if(!hasEligibleLocation(playerPoint, mainPoint, plane)) continue;

            Point center = projectCenter(mainPoint, plane, Math.max(0, part.renderable.getModelHeight() / 2), location);
            if(isInside(viewport, center) || inView(part.renderable, factory.buildStaticObjectPart(part), viewport)) return true;
        }
        return false;
    }

    private Point projectCenter(LocalPoint point, int plane, int offset, WorldViewCoordinates.ResolvedLocation location){
        return location == null ? localToCanvas(client, point, plane, offset)
            : localToCanvas(client, point.getX(), point.getY(), (int)Math.round(location.height) - offset);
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
        if(centerInFront.test(entity, request)) return true;
        var bounds = projectedBounds.apply(request);
        return (bounds != null && bounds.intersects(viewport)) || vertexInFront.test(entity, request);
    }

    private static boolean isInside(Rectangle viewport, Point point){
        return point != null && viewport.contains(point.getX(), point.getY());
    }
}
