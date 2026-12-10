package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Projectile;
import net.runelite.api.coords.LocalPoint;

@RequiredArgsConstructor
public final class SpriteOrientation
{
	private final Client client;
	private final NpcSnapConfig config;

	public int relativeYaw()
	{
		return snappedYaw(cameraYaw());
	}

	public int relativeYaw(Actor actor)
	{
		return relativeYaw(actor, actor != null ? actor.getCurrentOrientation() : 0);
	}

	public int relativeYaw(Actor actor, int actorOrientation)
	{
		int rawRelativeYaw = cameraYaw() + SpriteAngles.angleToBillboardUnits(actorOrientation, SpriteAngles.ACTOR_FULL_CIRCLE);
		if (shouldCombatSnap(actor))
		{
			return SpriteAngles.combatYaw(rawRelativeYaw);
		}

		return snappedYaw(rawRelativeYaw);
	}

	public int relativeYaw(Projectile projectile)
	{
		return snappedYaw(cameraYaw() + projectileYaw(projectile));
	}

	/** Body-only correction: spot animations and exported angles retain their existing yaw. */
	public int relativeActorBodyYaw(Actor actor, int actorOrientation, LocalPoint mainWorldLocation)
	{
		int yaw = actorBodyRawYaw(actorOrientation, mainWorldLocation);
		return shouldCombatSnap(actor) ? SpriteAngles.combatYaw(yaw) : snappedYaw(yaw);
	}

	public int actorBodyRawYaw(int actorOrientation, LocalPoint mainWorldLocation)
	{
		double bearing = ActorWorldPlane.viewingBearing(client, mainWorldLocation);
		int viewYaw = (int) Math.round(bearing * SpriteAngles.BILLBOARD_FULL_CIRCLE / (2.0d * Math.PI));
		return Math.floorMod(viewYaw + SpriteAngles.angleToBillboardUnits(actorOrientation,
			SpriteAngles.ACTOR_FULL_CIRCLE), SpriteAngles.BILLBOARD_FULL_CIRCLE);
	}

	public int relativeGroundItemYaw()
	{
		return snappedYaw(cameraYaw());
	}

	public int relativePitch()
	{
		return relativePitch(false);
	}

	public int relativePitch(boolean lowProfile)
	{
		int rawPitch = cameraPitch();
		if (!config.enableRotationSnapping())
		{
			return -rawPitch;
		}

		int minimumPitch = lowProfile ? SpriteAngles.GROUND_ITEM_MIN_PITCH : 0;
		int snappedPitch = SpriteAngles.snapPitchByAngles(rawPitch, minimumPitch, config.numberOfPitchRotationAngles());
		// Invert because model pitch is applied opposite to camera pitch.
		return -snappedPitch;
	}

	public int relativePitch(Actor actor)
	{
		return relativePitch(actor, false);
	}

	public int relativePitch(Actor actor, boolean lowProfile)
	{
		if (shouldCombatSnap(actor))
		{
			return 0;
		}

		return relativePitch(lowProfile);
	}

	public int relativeGroundItemPitch()
	{
		return relativePitch(true);
	}

	private int snappedYaw(int rawRelativeYaw)
	{
		if (!config.enableRotationSnapping())
		{
			return Math.floorMod(rawRelativeYaw, SpriteAngles.BILLBOARD_FULL_CIRCLE);
		}

		return SpriteAngles.snapJauByAngles(rawRelativeYaw, config.numberOfYawRotationAngles());
	}

	private int cameraYaw()
	{
		return SpriteAngles.angleToBillboardUnits(client.getCameraYaw(), SpriteAngles.CAMERA_FULL_CIRCLE);
	}

	private int cameraPitch()
	{
		int pitch = SpriteAngles.angleToBillboardUnits(client.getCameraPitch(), SpriteAngles.CAMERA_FULL_CIRCLE);
		return Math.max(0, Math.min(SpriteAngles.MAX_PITCH, pitch));
	}

	private static int projectileYaw(Projectile projectile)
	{
		return projectile == null
			? 0
			: SpriteAngles.angleToBillboardUnits(projectile.getOrientation(), SpriteAngles.PROJECTILE_FULL_CIRCLE);
	}

	private boolean shouldCombatSnap(Actor actor)
	{
		return config.enableBillboardCombatSnapping() && isMutuallyInteracting(actor);
	}

	private static boolean isMutuallyInteracting(Actor actor)
	{
		if (actor == null)
		{
			return false;
		}

		Actor interacting = actor.getInteracting();
		return interacting != null && interacting.getInteracting() == actor;
	}
}
