package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;
import com.kierenboal.npcsnap.features.TrackedGroundItem;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.NpcSnapDebug;
import com.kierenboal.npcsnap.targeting.SpriteTarget;
import com.kierenboal.npcsnap.targeting.TargetType;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.targeting.WorldViewCoordinates;

import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class RenderRequestFactory
{
	public com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
	private final Client client;
	private final NpcSnapConfig config;
	private final NpcSnapDebug debug;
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
		NpcSnapDebug.FrameDebugInfo frameDebugInfo = originalFrame >= 0
			? NpcSnapDebug.FrameDebugInfo.of(animationId, originalFrame, originalFrame)
			: null;
		boolean lowProfile = isLowProfile(part.renderable, model);
		return objectRequest(new RenderRequest(
			part.renderable, model, part.localPoint, part.plane, sceneryVerticalOffset(part),
			// World objects follow the same camera pitch as actors. Low-profile is
			// still carried on the request for depth/occlusion decisions, but it must
			// not activate the ground-item minimum pitch here.
			sceneryYaw(part), orientationCalculator.relativePitch(),
			animationId, originalFrame, -1, -1, captureFrame ? TextureResolver.SCENE_TEXTURES : -1,
			VerticalAnchor.BOTTOM, frameDebugInfo, lowProfile), part);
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
		boolean topLevel = actor.getWorldView().isTopLevel();
		WorldViewCoordinates.ResolvedLocation resolved = topLevel ? null : WorldViewCoordinates.resolve(client, actor);
		if (!topLevel && resolved == null) return null;
		LocalPoint mainWorldLocation = topLevel ? actor.getLocalLocation() : resolved.mainPoint;
		Model model = includeModel ? (compatibility == null ? actor.getModel() : compatibility.model(actor)) : null;
		RenderRequest request = new RenderRequest(
			actor, model, mainWorldLocation,
			actor.getWorldView().isTopLevel() ? actor.getWorldView().getPlane() : 0,
			actor.getAnimationHeightOffset(),
			orientationCalculator.relativeActorBodyYaw(actor,
				WorldViewCoordinates.toMainWorldOrientation(client.getTopLevelWorldView(), actor), mainWorldLocation),
			config.enableActorWorldPlaneProjection() ? 0 : orientationCalculator.relativePitch(actor),
			actor.getAnimation(), actor.getAnimationFrame(), actor.getPoseAnimation(), actor.getPoseAnimationFrame(),
			AnimatedTextures.findAnimatedTextureId(actor),
			VerticalAnchor.BOTTOM, debug.actorFrameDebugInfo(actor), false);
		return topLevel ? request : request.atSceneLocation(client, resolved);
	}

	public RenderRequest buildStaticObjectPart(RenderablePart part)
	{
		return buildSceneryPart(part, false);
	}

	public RenderRequest buildActorSpotAnimation(ActorSpotAnim spotAnimation, Actor actor)
	{
		if (spotAnimation == null || actor == null || actor.getLocalLocation() == null)
		{
			return null;
		}
		LocalPoint localPoint = WorldViewCoordinates.toMainWorld(client, actor);
		if (localPoint == null)
		{
			return null;
		}
		Model model = spotAnimation.getModel();
		boolean lowProfile = isLowProfile(spotAnimation, model);
		int plane = actor.getWorldView() != null && actor.getWorldView().isTopLevel()
			? actor.getWorldView().getPlane()
			: 0;
		return actorRequest(new RenderRequest(
			spotAnimation, model, localPoint,
			plane,
			EffectGeometry.actorSpotVerticalOffset(spotAnimation),
			orientationCalculator.relativeYaw(actor), orientationCalculator.relativePitch(lowProfile),
			spotAnimation.getId(), spotAnimation.getFrame(), -1, -1, -1,
			EffectGeometry.actorSpotVerticalAnchor(spotAnimation),
			NpcSnapDebug.FrameDebugInfo.of(spotAnimation.getId(), spotAnimation.getFrame(), spotAnimation.getFrame()), lowProfile), actor);
	}

	public RenderRequest buildProjectile(Projectile projectile)
	{
		int frame = projectile.getAnimationFrame();
		return buildEffect(projectile, projectile.getModel(), ProjectileGeometry.localPoint(projectile),
			projectile.getFloor(), ProjectileGeometry.verticalOffset(client, projectile),
			orientationCalculator.relativeYaw(projectile), projectile.getId(), projectile.getAnimationFrame(), frame);
	}

	public RenderRequest buildGraphicsObject(GraphicsObject object)
	{
		int frame = object.getAnimationFrame();
		return buildEffect(object, object.getModel(), object.getLocation(), object.getLevel(),
			EffectGeometry.graphicsVerticalOffset(client, object), orientationCalculator.relativeYaw(),
			object.getId(), object.getAnimationFrame(), frame);
	}

	private RenderRequest buildEffect(Renderable effect, Model model, LocalPoint location,
		int plane, int offset, int yaw, int id, int liveFrame, int capturedFrame)
	{
		boolean lowProfile = isLowProfile(effect, model);
		return new RenderRequest(effect, model, location, plane, offset, yaw,
			orientationCalculator.relativePitch(lowProfile), id, capturedFrame, -1, -1, -1, VerticalAnchor.BOTTOM,
			NpcSnapDebug.FrameDebugInfo.of(id, liveFrame, capturedFrame), lowProfile);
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
			VerticalAnchor.BOTTOM, null, lowProfile);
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
            || part.worldHeight == Integer.MIN_VALUE || part.localPoint.getWorldView() != net.runelite.api.WorldView.TOPLEVEL) return 0;
        return net.runelite.api.Perspective.getTileHeight(client, part.localPoint, part.plane) - part.worldHeight;
    }

    private boolean isLowProfile(Renderable renderable, Model model)
	{
		return model != null && renderable != null
			&& ModelProfile.isLowProfile(model, renderable.getModelHeight());
	}

	private RenderRequest actorRequest(RenderRequest request, Actor actor)
	{
		return actor.getWorldView().isTopLevel() ? request
			: request.atSceneLocation(client, WorldViewCoordinates.resolve(client, actor));
	}

	private RenderRequest objectRequest(RenderRequest request, RenderablePart part)
	{
		if (part.localPoint.getWorldView() == net.runelite.api.WorldView.TOPLEVEL) return request;
		net.runelite.api.WorldView view = client.getWorldView(part.localPoint.getWorldView());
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
