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
        boolean standIn = compatibility != null && compatibility.isStandIn(part.renderable);
        int animationId = -1, frame = -1;
        if(captureFrame){
            // The model is the live frame. The scheduler holds that capture for the configured interval.
            if(part.renderable instanceof DynamicObject){
                var dynamic = (DynamicObject) part.renderable;
                frame = dynamic.getAnimFrame();
                animationId = dynamic.getAnimation() != null ? dynamic.getAnimation().getId() : -1;
            } else if(standIn){
                frame = ModelStateHash.hash(model);
            }
        }
        int yaw = angles.relativeYaw(), offset = 0;
        var point = part.localPoint;
        int world = point.getWorldView();
        if(standIn){
            yaw = Math.floorMod(yaw + SpriteAngles.angleToBillboardUnits(part.modelOrientation,
                SpriteAngles.ACTOR_FULL_CIRCLE), SpriteAngles.BILLBOARD_FULL_CIRCLE);
            if(part.worldHeight != Integer.MIN_VALUE && world == WorldView.TOPLEVEL)
                offset = Perspective.getTileHeight(client, point, part.plane) - part.worldHeight;
        }
        // Low-profile scenery still uses the normal camera pitch.
        var request = new RenderRequest(part.renderable, model, point, part.plane, offset, yaw, angles.relativePitch(),
            animationId, frame, -1,-1, captureFrame ? TextureResolver.SCENE_TEXTURES : -1,
            BOTTOM, isLowProfile(part.renderable, model));
        if(world == WorldView.TOPLEVEL) return request;
        var view = client.getWorldView(world);
        if(view == null) return null;
        return view.isTopLevel() ? request
            : request.atSceneLocation(client, WorldViewCoordinates.resolvePart(client, view, part));
    }

    public RenderRequest buildActor(Actor actor){ return buildActor(actor, true); }

    public RenderRequest buildActorPresentation(Actor actor){ return buildActor(actor, false); }

    public RenderRequest bindActor(RenderRequest request, Model model){
        if(!(request.renderable instanceof NPC) || !config.enableRotationSnapping()
            || request.relativePitch <= -SpriteAngles.GROUND_ITEM_MIN_PITCH)
            return request.withModel(model);
        var profile = ModelBounds.measureActor(model, config.redrawOnClickboxResizePercent() > 0);
        return request.measured(model, profile, visiblePitch(request.relativePitch, profile));
    }

    public int visiblePitch(int pitch, ModelBounds.ActorMeasurement profile){
        return profile != null && profile.flat && config.enableRotationSnapping()
            ? Math.min(pitch, -SpriteAngles.GROUND_ITEM_MIN_PITCH) : pitch;
    }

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
        if(includeModel) request = bindActor(request, model);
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
        var origin = topLevel ? point : location.mainPoint;
        int plane = topLevel ? view.getPlane() : 0;
        RenderRequest request;
        var model = spot.getModel();
        int frame = spot.getFrame();
        var profile = ModelBounds.measureActor(model, false);
        boolean thrown = actor instanceof Player && EffectGeometry.thrownLaunch(spot.getId());
        // Keep flat effects at the feet on the ground plane. A small raised model
        // (such as a spark or arrow) still follows the body.
        if(!EffectGeometry.isGroundContactEffect(spot)
            && (thrown || spot.getHeight() > 0 || !ModelProfile.lowProfile(profile, spot.getModelHeight()))){
            int yaw = angles.relativeActorBodyYaw(actor,
                WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), origin);
            int pitch = config.enableActorWorldPlaneProjection() ? 0 : angles.relativePitch(actor);
            int lift = EffectGeometry.attachmentLift(model, spot.getHeight(), thrown ? actor.getModelHeight() : 0);
            request = new RenderRequest(spot, model, origin, plane,
                actor.getAnimationHeightOffset(), yaw, pitch, spot.getId(), frame, -1,-1,-1,
                ACTOR_ATTACHED, false).attachedTo(actor, lift, yaw, pitch, visiblePitch(pitch, profile), profile);
        } else {
            request = buildEffect(spot, model, origin, plane, EffectGeometry.actorSpotVerticalOffset(spot),
                angles.relativeYaw(actor), spot.getId(), frame, EffectGeometry.actorSpotVerticalAnchor(spot), profile);
        }
        return topLevel ? request : request.atSceneLocation(client, location);
    }

    public RenderRequest buildProjectile(Projectile projectile){
        int frame = projectile.getAnimationFrame();
        var position = flightPosition.apply(projectile);
        var point = position == null ? ProjectileGeometry.localPoint(projectile) : position.localPoint();
        int floor = projectile.getFloor();
        double z = position == null ? projectile.getZ() : position.z;
        int offset = (int)Math.round(Perspective.getTileHeight(client, point, floor) - z);
        return buildEffect(projectile, projectile.getModel(), point, floor, offset,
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
        return buildEffect(effect, model, location, plane, offset, yaw, id, capturedFrame, anchor,
            ModelBounds.measureActor(model, false));
    }

    private RenderRequest buildEffect(Renderable effect, Model model, LocalPoint location,
        int plane, int offset, int yaw, int id, int capturedFrame, VerticalAnchor anchor,
        ModelBounds.ActorMeasurement profile){
        boolean lowProfile = ModelProfile.lowProfile(profile, effect.getModelHeight());
        return new RenderRequest(effect, model, location, plane, offset, yaw,
            visiblePitch(angles.relativePitch(), profile), id, capturedFrame, -1,-1,-1, anchor, lowProfile);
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

    private boolean isLowProfile(Renderable entity, Model model){
        return model != null && entity != null
            && ModelProfile.isLowProfile(model, entity.getModelHeight());
    }

    private static Model safeModel(Renderable entity){
        try {
            return RenderablePart.model(entity);
        } catch(RuntimeException ex){
            return null;
        }
    }
}
