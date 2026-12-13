package com.kierenboal.npcsnap.rendering;

import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Actor;
import net.runelite.api.Player;
import net.runelite.api.Client;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.gameval.SpotanimID;

public final class EffectGeometry
{
	private EffectGeometry()
	{
	}

	public static boolean thrownLaunch(int id)
	{
		switch (id)
		{
			case SpotanimID.BRONZE_TKNIFE_LAUNCH: case SpotanimID.IRON_TKNIFE_LAUNCH:
			case SpotanimID.STEEL_TKNIFE_LAUNCH: case SpotanimID.BLACK_TKNIFE_LAUNCH:
			case SpotanimID.MITHRIL_TKNIFE_LAUNCH: case SpotanimID.ADAMANT_TKNIFE_LAUNCH:
			case SpotanimID.RUNE_TKNIFE_LAUNCH: case SpotanimID.DRAGON_TKNIFE_LAUNCH:
			case SpotanimID.GOLD_TKNIFE_LAUNCH:
			case SpotanimID.BRONZE_DART_LAUNCH: case SpotanimID.IRON_DART_LAUNCH:
			case SpotanimID.STEEL_DART_LAUNCH: case SpotanimID.BLACK_DART_LAUNCH:
			case SpotanimID.MITHRIL_DART_LAUNCH: case SpotanimID.ADAMANT_DART_LAUNCH:
			case SpotanimID.RUNE_DART_LAUNCH: case SpotanimID.AMETHYST_DART_LAUNCH:
			case SpotanimID.II_DRAGONDART_LAUNCH: case SpotanimID.WASP_DART_LAUNCH:
			case SpotanimID.KILLER_WASP_DART_LAUNCH:
			case SpotanimID.BRONZE_TAXE_LAUNCH: case SpotanimID.IRON_TAXE_LAUNCH:
			case SpotanimID.STEEL_TAXE_LAUNCH: case SpotanimID.MITHRIL_TAXE_LAUNCH:
			case SpotanimID.ADAMANT_TAXE_LAUNCH: case SpotanimID.RUNE_TAXE_LAUNCH:
			case SpotanimID.DRAGON_TAXE_LAUNCH: case SpotanimID.DRAGON_TAXE_LAUNCH_SPEC:
			case SpotanimID.MORRIGANS_TAXE_LAUNCH:
				return true;
			default:
				return false;
		}
	}

	// Only the held weapon has a reach limit. Casts and impacts can sit above the head.
	static int attachmentLift(Model model, int height, int reachLimit)
	{
		if (height <= 0 && reachLimit <= 0) return 0;
		if (model == null || model.getVerticesCount() == 0) return Math.max(0, height);
		float[] y = model.getVerticesY();
		if (y == null || y.length < model.getVerticesCount()) return Math.max(0, height);
		float top = y[0], bottom = y[0];
		for (int i = 1, count = model.getVerticesCount(); i < count; i++)
		{
			top = Math.min(top, y[i]);
			bottom = Math.max(bottom, y[i]);
		}
		// A model spanning its origin has its own height, not a baked-in displacement.
		int raised = bottom < 0 ? Math.round(-(top + bottom) / 2f) : 0;
		int centre = Math.max(raised, height);
		// Keep the held weapon within reach even if a frame includes a second lift.
		if (reachLimit > 0) centre = Math.min(centre, reachLimit);
		return centre - raised;
	}

	public static int projectedLift(int lift, int pitch)
	{
		int angle = Math.floorMod(pitch, SpriteAngles.BILLBOARD_FULL_CIRCLE);
		return (int) Math.round(lift * (Perspective.COSINE14[angle] / 65536.0));
	}

	public static double spotCenterOffset(Actor actor, ActorSpotAnim spot)
	{
		double offset = actorSpotVerticalOffset(spot) + spot.getModelHeight() / 2.0;
		if (isGroundContactEffect(spot)) return offset;
		if (!(actor instanceof Player) || !thrownLaunch(spot.getId()))
			return spot.getHeight() > 0 ? actor.getAnimationHeightOffset() + offset : offset;
		int height = actor.getModelHeight();
		return actor.getAnimationHeightOffset() + (height > 0 ? Math.min(offset, height) : offset);
	}

	public static int actorSpotVerticalOffset(ActorSpotAnim spotAnimation)
	{
		if (spotAnimation == null)
		{
			return 0;
		}

		// Binding impacts are drawn around the actor's feet in the client. Their
		// model origin is not a reliable ground point, so the caller aligns the
		// lowest visible sprite pixel to the actor's base instead.
		if (isGroundContactEffect(spotAnimation))
		{
			return 0;
		}

		// Spot height is expressed in model units before projection.
		return Math.max(0, spotAnimation.getHeight());
	}

	public static VerticalAnchor actorSpotVerticalAnchor(ActorSpotAnim spotAnimation)
	{
		return isGroundContactEffect(spotAnimation) ? VerticalAnchor.GROUND_CONTACT : VerticalAnchor.BOTTOM;
	}

	public static boolean isGroundContactEffect(ActorSpotAnim spotAnimation)
	{
		if (spotAnimation == null)
		{
			return false;
		}

		int id = spotAnimation.getId();
		return id == SpotanimID.BIND_IMPACT
			|| id == SpotanimID.SNARE_IMPACT
			|| id == SpotanimID.ENTANGLE_IMPACT || id == SpotanimID.ENTANGLE_IMPACT_NO_RED;
	}

	public static int graphicsVerticalOffset(Client client, GraphicsObject object)
	{
		return (int) Math.round(SceneProjection.worldHeight(
			Perspective.getTileHeight(client, object.getLocation(), object.getLevel()), object.getZ()));
	}
}
