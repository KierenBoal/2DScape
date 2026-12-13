package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.targeting.SpriteTarget;
import com.kierenboal.npcsnap.targeting.TargetType;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.WorldViewCoordinates;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class RenderRequestFactory
{
	public com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
	public java.util.function.Function<Projectile, ProjectilePosition> flightPosition = projectile -> null;
	private final Client client;
	private final NpcSnapConfig config;
	private final SpriteOrientation orientationCalculator;


	public RenderRequest build(SpriteTarget target)
	{
		switch (target.type)
		{
			case NPC:
			case PLAYER:
				return buildActor((Actor) target.renderable);
			case ACTOR_SPOT_ANIM:
				return buildActorSpotAnimation((ActorSpotAnim) target.renderable, target.parentActor);
			case PROJECTILE:
				return buildProjectile((Projectile) target.renderable);
			case GRAPHICS_OBJECT:
				return buildGraphicsObject((GraphicsObject) target.renderable);
			case GROUND_ITEM:
				return buildGroundItem((TileItem) target.renderable, target.groundItem);
			default:
				return null;
		}
	}

	public RenderRequest build(SpriteTarget target, RenderablePart part)
	{
		return target.type == TargetType.TILE_OBJECT ? buildSceneryPart(part, true) : null;
	}

	private RenderRequest buildSceneryPart(RenderablePart part, boolean captureFrame)
	{
		if (part == null)
		{
			return null;
		}

		Model model = safeModel(part.renderable);
		if (model == null)
		{
			return null;
		}
		int animationId = -1;
		int originalFrame = -1;
		if (captureFrame)
		{
			// The model is the live frame. The scheduler holds that capture for the configured interval.
			if (part.renderable instanceof DynamicObject)
			{
				DynamicObject dynamicObject = (DynamicObject) part.renderable;
				originalFrame = dynamicObject.getAnimFrame();
				animationId = dynamicObject.getAnimation() != null ? dynamicObject.getAnimation().getId() : -1;
			}
			else if (compatibility != null && compatibility.isStandIn(part.renderable))
			{
				originalFrame = ModelStateHash.hash(model);
			}
		}
		boolean lowProfile = isLowProfile(part.renderable, model);
		return objectRequest(new RenderRequest(
			part.renderable, model, part.localPoint, part.plane, sceneryVerticalOffset(part),
			// World objects follow the same camera pitch as actors. Low-profile is
			// still carried on the request for depth/occlusion decisions, but it must
			// not activate the ground-item minimum pitch here.
			sceneryYaw(part), orientationCalculator.relativePitch(),
			animationId, originalFrame, -1, -1, captureFrame ? TextureResolver.SCENE_TEXTURES : -1,
			VerticalAnchor.BOTTOM, lowProfile), part);
	}

	public RenderRequest buildActor(Actor actor)
	{
		return buildActor(actor, true);
	}

	public RenderRequest buildActorPresentation(Actor actor)
	{
		return buildActor(actor, false);
	}

	private RenderRequest buildActor(Actor actor, boolean includeModel)
	{
		WorldView view = actor.getWorldView();
		boolean topLevel = view.isTopLevel();
		WorldViewCoordinates.ResolvedLocation resolved = topLevel ? null : WorldViewCoordinates.resolve(client, actor);
		if (!topLevel && resolved == null) return null;
		LocalPoint mainWorldLocation = topLevel ? actor.getLocalLocation() : resolved.mainPoint;
		Model model = includeModel ? (compatibility == null ? actor.getModel() : compatibility.model(actor)) : null;
		RenderRequest request = new RenderRequest(
			actor, model, mainWorldLocation,
			topLevel ? view.getPlane() : 0,
			actor.getAnimationHeightOffset(),
			orientationCalculator.relativeActorBodyYaw(actor,
				WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), mainWorldLocation),
			config.enableActorWorldPlaneProjection() ? 0 : orientationCalculator.relativePitch(actor),
			actor.getAnimation(), actor.getAnimationFrame(), actor.getPoseAnimation(), actor.getPoseAnimationFrame(),
			AnimatedTextures.findAnimatedTextureId(actor),
			VerticalAnchor.BOTTOM, false);
		return topLevel ? request : request.atSceneLocation(client, resolved);
	}

	public RenderRequest buildStaticObjectPart(RenderablePart part)
	{
		return buildSceneryPart(part, false);
	}

	public RenderRequest buildActorSpotAnimation(ActorSpotAnim spot, Actor actor)
	{
		if (spot == null || actor == null) return null;
		LocalPoint point = actor.getLocalLocation();
		WorldView view = actor.getWorldView();
		if (point == null || view == null) return null;

		boolean topLevel = view.isTopLevel();
		WorldViewCoordinates.ResolvedLocation location = topLevel ? null : WorldViewCoordinates.resolve(client, actor);
		if (!topLevel && location == null) return null;
		Model model = spot.getModel();
		int frame = spot.getFrame();
		boolean thrown = actor instanceof Player && EffectGeometry.thrownLaunch(spot.getId());
		// Keep flat effects at the feet on the ground plane. A small raised model
		// (such as a spark or arrow) still follows the body.
		if (!EffectGeometry.isGroundContactEffect(spot)
			&& (thrown || spot.getHeight() > 0 || !isLowProfile(spot, model)))
		{
			LocalPoint locationPoint = topLevel ? point : location.mainPoint;
			int yaw = orientationCalculator.relativeActorBodyYaw(actor,
				WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), locationPoint);
			int pitch = config.enableActorWorldPlaneProjection() ? 0 : orientationCalculator.relativePitch(actor);
			int lift = EffectGeometry.attachmentLift(model, spot.getHeight(), thrown ? actor.getModelHeight() : 0);
			RenderRequest attached = new RenderRequest(spot, model, locationPoint, topLevel ? view.getPlane() : 0,
				actor.getAnimationHeightOffset(), yaw, pitch, spot.getId(), frame, -1, -1, -1,
				VerticalAnchor.ACTOR_ATTACHED, false).attachedTo(actor, lift, yaw, pitch);
			return topLevel ? attached : attached.atSceneLocation(client, location);
		}
		RenderRequest request = buildEffect(spot, model, topLevel ? point : location.mainPoint,
			topLevel ? view.getPlane() : 0, EffectGeometry.actorSpotVerticalOffset(spot),
			orientationCalculator.relativeYaw(actor), spot.getId(), frame,
			EffectGeometry.actorSpotVerticalAnchor(spot));
		return topLevel ? request : request.atSceneLocation(client, location);
	}

	public RenderRequest buildProjectile(Projectile projectile)
	{
		int frame = projectile.getAnimationFrame();
		ProjectilePosition position = flightPosition.apply(projectile);
		if (position != null)
		{
			LocalPoint point = position.localPoint();
			int floor = projectile.getFloor();
			int offset = (int) Math.round(Perspective.getTileHeight(client, point, floor) - position.z);
			return buildEffect(projectile, projectile.getModel(), point, floor, offset,
				orientationCalculator.relativeYaw(projectile), projectile.getId(), frame, VerticalAnchor.BOTTOM);
		}
		return buildEffect(projectile, projectile.getModel(), ProjectileGeometry.localPoint(projectile),
			projectile.getFloor(), ProjectileGeometry.verticalOffset(client, projectile),
			orientationCalculator.relativeYaw(projectile), projectile.getId(), frame, VerticalAnchor.BOTTOM);
	}

	public RenderRequest buildGraphicsObject(GraphicsObject object)
	{
		int frame = object.getAnimationFrame();
		return buildEffect(object, object.getModel(), object.getLocation(), object.getLevel(),
			EffectGeometry.graphicsVerticalOffset(client, object), orientationCalculator.relativeYaw(),
			object.getId(), frame, VerticalAnchor.BOTTOM);
	}

	private RenderRequest buildEffect(Renderable effect, Model model, LocalPoint location,
		int plane, int offset, int yaw, int id, int capturedFrame, VerticalAnchor anchor)
	{
		boolean lowProfile = isLowProfile(effect, model);
		return new RenderRequest(effect, model, location, plane, offset, yaw,
			orientationCalculator.relativePitch(lowProfile), id, capturedFrame, -1, -1, -1, anchor, lowProfile);
	}

	public RenderRequest buildGroundItem(TileItem item, TrackedGroundItem groundItem)
	{
		if (groundItem == null)
		{
			return null;
		}
		Model model = item.getModel();
		boolean lowProfile = isLowProfile(item, model);
		return new RenderRequest(
			item, model, groundItem.localPoint, groundItem.plane, groundItem.verticalOffset,
			orientationCalculator.relativeGroundItemYaw(), orientationCalculator.relativeGroundItemPitch(),
			item.getId(), item.getQuantity(), -1, -1, item.getId(),
			VerticalAnchor.BOTTOM, lowProfile);
	}

	private int sceneryYaw(RenderablePart part)
    {
        int yaw = orientationCalculator.relativeYaw();
        return compatibility != null && compatibility.isStandIn(part.renderable)
            ? Math.floorMod(yaw + SpriteAngles.angleToBillboardUnits(part.modelOrientation,
                SpriteAngles.ACTOR_FULL_CIRCLE), SpriteAngles.BILLBOARD_FULL_CIRCLE) : yaw;
    }

    private int sceneryVerticalOffset(RenderablePart part)
    {
        if (compatibility == null || !compatibility.isStandIn(part.renderable)
            || part.worldHeight == Integer.MIN_VALUE || part.localPoint.getWorldView() != WorldView.TOPLEVEL) return 0;
        return Perspective.getTileHeight(client, part.localPoint, part.plane) - part.worldHeight;
    }

    private boolean isLowProfile(Renderable renderable, Model model)
	{
		return model != null && renderable != null
			&& ModelProfile.isLowProfile(model, renderable.getModelHeight());
	}

	private RenderRequest objectRequest(RenderRequest request, RenderablePart part)
	{
		if (part.localPoint.getWorldView() == WorldView.TOPLEVEL) return request;
		WorldView view = client.getWorldView(part.localPoint.getWorldView());
		if (view == null) return null;
		if (view.isTopLevel()) return request;
		return request.atSceneLocation(client, WorldViewCoordinates.resolvePart(client, view, part));
	}

	private static Model safeModel(Renderable renderable)
	{
		if (renderable == null)
		{
			return null;
		}

		// Static scenery is already a Model, and asking one for its model yields nothing.
		if (renderable instanceof Model)
		{
			return (Model) renderable;
		}

		try
		{
			return renderable.getModel();
		}
		catch (RuntimeException ex)
		{
			return null;
		}
	}

}
