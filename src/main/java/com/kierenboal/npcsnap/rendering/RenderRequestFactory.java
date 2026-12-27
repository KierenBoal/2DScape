package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.targeting.*;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import static com.kierenboal.npcsnap.rendering.VerticalAnchor.*;

@lombok.RequiredArgsConstructor
public final class RenderRequestFactory {
    public com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
    public java.util.function.Function<Projectile, ProjectilePosition> flightPosition = projectile -> null;
    private final Client client;
    private final NpcSnapConfig config;
    private final SpriteOrientation angles;

    public RenderRequest build(SpriteTarget target){
        switch(target.type){
            case NPC:
            case PLAYER: return buildActor((Actor) target.renderable);
            case ACTOR_SPOT_ANIM:
                return buildActorSpotAnimation((ActorSpotAnim) target.renderable, target.parentActor);
            case PROJECTILE: return buildProjectile((Projectile) target.renderable);
            case GRAPHICS_OBJECT: return buildGraphicsObject((GraphicsObject) target.renderable);
            case GROUND_ITEM: return buildGroundItem((TileItem) target.renderable, target.groundItem);
            default: return null;
        }
    }

    public RenderRequest build(SpriteTarget target, RenderablePart part){
        return target.type == TargetType.TILE_OBJECT ? buildSceneryPart(part, true) : null;
    }

    private RenderRequest buildSceneryPart(RenderablePart part, boolean captureFrame){
        if(part == null) return null;

        Model model = safeModel(part.renderable);
        if(model == null) return null;
        int animationId = -1;
        int originalFrame = -1;
        if(captureFrame){
            // The model is the live frame. The scheduler holds that capture for the configured interval.
            if(part.renderable instanceof DynamicObject){
                var dynamic = (DynamicObject) part.renderable;
                originalFrame = dynamic.getAnimFrame();
                animationId = dynamic.getAnimation() != null ? dynamic.getAnimation().getId() : -1;
            } else if(compatibility != null && compatibility.isStandIn(part.renderable)){
                originalFrame = ModelStateHash.hash(model);
            }
        }
        boolean lowProfile = isLowProfile(part.renderable, model);
        return objectRequest(new RenderRequest(
            part.renderable, model, part.localPoint, part.plane, sceneryVerticalOffset(part),
            // World objects follow the same camera pitch as actors. Low-profile is
            // still carried on the request for depth/occlusion decisions, but it must
            // not activate the ground-item minimum pitch here.
            sceneryYaw(part), angles.relativePitch(),
            animationId, originalFrame, -1,-1, captureFrame ? TextureResolver.SCENE_TEXTURES : -1,
            BOTTOM, lowProfile), part);
    }

    public RenderRequest buildActor(Actor actor){ return buildActor(actor, true); }

    public RenderRequest buildActorPresentation(Actor actor){ return buildActor(actor, false); }

    private RenderRequest buildActor(Actor actor, boolean includeModel){
        var view = actor.getWorldView();
        boolean topLevel = view.isTopLevel();
        var resolved = topLevel ? null : WorldViewCoordinates.resolve(client, actor);
        if(!topLevel && resolved == null) return null;
        var origin = topLevel ? actor.getLocalLocation() : resolved.mainPoint;
        Model model = includeModel ? (compatibility == null ? actor.getModel() : compatibility.model(actor)) : null;
        var request = new RenderRequest(
            actor, model, origin,
            topLevel ? view.getPlane() : 0, actor.getAnimationHeightOffset(),
            angles.relativeActorBodyYaw(actor,
                WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), origin),
            config.enableActorWorldPlaneProjection() ? 0 : angles.relativePitch(actor),
            actor.getAnimation(), actor.getAnimationFrame(), actor.getPoseAnimation(), actor.getPoseAnimationFrame(),
            AnimatedTextures.findAnimatedTextureId(actor),
            BOTTOM, false);
        return topLevel ? request : request.atSceneLocation(client, resolved);
    }

    public RenderRequest buildStaticObjectPart(RenderablePart part){ return buildSceneryPart(part, false); }

    public RenderRequest buildActorSpotAnimation(ActorSpotAnim spot, Actor actor){
        if(spot == null || actor == null) return null;
        var point = actor.getLocalLocation();
        var view = actor.getWorldView();
        if(point == null || view == null) return null;

        boolean topLevel = view.isTopLevel();
        var location = topLevel ? null : WorldViewCoordinates.resolve(client, actor);
        if(!topLevel && location == null) return null;
        var model = spot.getModel();
        int frame = spot.getFrame();
        boolean thrown = actor instanceof Player && EffectGeometry.thrownLaunch(spot.getId());
        // Keep flat effects at the feet on the ground plane. A small raised model
        // (such as a spark or arrow) still follows the body.
        if(!EffectGeometry.isGroundContactEffect(spot)
            && (thrown || spot.getHeight() > 0 || !isLowProfile(spot, model))){
            var origin = topLevel ? point : location.mainPoint;
            int yaw = angles.relativeActorBodyYaw(actor,
                WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), origin);
            int pitch = config.enableActorWorldPlaneProjection() ? 0 : angles.relativePitch(actor);
            int lift = EffectGeometry.attachmentLift(model, spot.getHeight(), thrown ? actor.getModelHeight() : 0);
            var attached = new RenderRequest(spot, model, origin, topLevel ? view.getPlane() : 0,
                actor.getAnimationHeightOffset(), yaw, pitch, spot.getId(), frame, -1,-1,-1,
                ACTOR_ATTACHED, false).attachedTo(actor, lift, yaw, pitch);
            return topLevel ? attached : attached.atSceneLocation(client, location);
        }
        var request = buildEffect(spot, model, topLevel ? point : location.mainPoint,
            topLevel ? view.getPlane() : 0, EffectGeometry.actorSpotVerticalOffset(spot),
            angles.relativeYaw(actor), spot.getId(), frame,
            EffectGeometry.actorSpotVerticalAnchor(spot));
        return topLevel ? request : request.atSceneLocation(client, location);
    }

    public RenderRequest buildProjectile(Projectile projectile){
        int frame = projectile.getAnimationFrame();
        var position = flightPosition.apply(projectile);
        if(position != null){
            var point = position.localPoint();
            int floor = projectile.getFloor();
            int offset = (int)Math.round(Perspective.getTileHeight(client, point, floor) - position.z);
            return buildEffect(projectile, projectile.getModel(), point, floor, offset,
                angles.relativeYaw(projectile), projectile.getId(), frame, BOTTOM);
        }
        return buildEffect(projectile, projectile.getModel(), ProjectileGeometry.localPoint(projectile),
            projectile.getFloor(), ProjectileGeometry.verticalOffset(client, projectile),
            angles.relativeYaw(projectile), projectile.getId(), frame, BOTTOM);
    }

    public RenderRequest buildGraphicsObject(GraphicsObject object){
        int frame = object.getAnimationFrame();
        return buildEffect(object, object.getModel(), object.getLocation(), object.getLevel(),
            EffectGeometry.graphicsVerticalOffset(client, object), angles.relativeYaw(),
            object.getId(), frame, BOTTOM);
    }

    private RenderRequest buildEffect(Renderable effect, Model model, LocalPoint location,
        int plane, int offset, int yaw, int id, int capturedFrame, VerticalAnchor anchor){
        boolean lowProfile = isLowProfile(effect, model);
        return new RenderRequest(effect, model, location, plane, offset, yaw,
            angles.relativePitch(lowProfile), id, capturedFrame, -1,-1,-1, anchor, lowProfile);
    }

    public RenderRequest buildGroundItem(TileItem item, TrackedGroundItem groundItem){
        if(groundItem == null) return null;
        var model = item.getModel();
        boolean lowProfile = isLowProfile(item, model);
        return new RenderRequest(
            item, model, groundItem.localPoint, groundItem.plane, groundItem.verticalOffset,
            angles.relativeGroundItemYaw(), angles.relativeGroundItemPitch(),
            item.getId(), item.getQuantity(), -1,-1, item.getId(),
            BOTTOM, lowProfile);
    }

    private int sceneryYaw(RenderablePart part){
        int yaw = angles.relativeYaw();
        return compatibility != null && compatibility.isStandIn(part.renderable)
            ? Math.floorMod(yaw + SpriteAngles.angleToBillboardUnits(part.modelOrientation,
                SpriteAngles.ACTOR_FULL_CIRCLE), SpriteAngles.BILLBOARD_FULL_CIRCLE) : yaw;
    }

    private int sceneryVerticalOffset(RenderablePart part){
        if(compatibility == null || !compatibility.isStandIn(part.renderable)
            || part.worldHeight == Integer.MIN_VALUE || part.localPoint.getWorldView() != WorldView.TOPLEVEL) return 0;
        return Perspective.getTileHeight(client, part.localPoint, part.plane) - part.worldHeight;
    }

    private boolean isLowProfile(Renderable entity, Model model){
        return model != null && entity != null
            && ModelProfile.isLowProfile(model, entity.getModelHeight());
    }

    private RenderRequest objectRequest(RenderRequest request, RenderablePart part){
        if(part.localPoint.getWorldView() == WorldView.TOPLEVEL) return request;
        var view = client.getWorldView(part.localPoint.getWorldView());
        if(view == null) return null;
        if(view.isTopLevel()) return request;
        return request.atSceneLocation(client, WorldViewCoordinates.resolvePart(client, view, part));
    }

    private static Model safeModel(Renderable entity){
        if(entity == null) return null;

        // Static scenery is already a Model, and asking one for its model yields nothing.
        if(entity instanceof Model) return (Model) entity;

        try {
            return entity.getModel();
        } catch(RuntimeException ex){
            return null;
        }
    }
}
