package com.kierenboal.npcsnap.targeting;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.ProjectileGeometry;
import com.kierenboal.npcsnap.targeting.ObjectClassifier.ClassificationDecision;
import com.kierenboal.npcsnap.targeting.ObjectClassifier.TileObjectKind;

import java.util.IdentityHashMap;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import org.slf4j.Logger;

@RequiredArgsConstructor
public final class ClassificationDebug
{
	private final Client client;
	private final NpcSnapConfig config;
	private final Logger log;
	private final Map<Object, String> previousMessages = new IdentityHashMap<>();

	public void clear()
	{
		previousMessages.clear();
	}

	public ObjectClassification resolveObservedTileObjectType(ObjectObservation observed)
	{
		if (observed == null)
		{
			return ObjectClassification.UNKNOWN;
		}

		ClassificationDecision decision = ObjectClassifier.classifyObservation(observed);
		if (log.isDebugEnabled() && observed.tileObject != null && decision != observed.lastLoggedDecision)
		{
			observed.lastLoggedDecision = decision;
			if (config.debugLogClassifications())
			{
				logDecision(observed.tileObject, decision, observedRenderableTypes(observed));
			}
		}
		if (decision.classification != ObjectClassification.UNKNOWN)
		{
			observed.classifiedType = decision.classification;
		}
		return observed.classifiedType;
	}

	public void logDecision(Object source)
	{
		if (log.isDebugEnabled() && config.debugLogClassifications() && source != null)
		{
			logDecision(source, ObjectClassifier.classifyDecision(source, client), null);
		}
	}

	public void logDecision(ActorSpotAnim effect, Actor actor)
	{
		if (log.isDebugEnabled() && config.debugLogClassifications() && effect != null)
		{
			String owner = classificationDebugApiType(actor) + ":" + classificationDebugId(actor) + ":" + classificationDebugName(actor);
			logDecision(effect, ObjectClassifier.classifyDecision(effect, client), owner);
		}
	}

	private void logDecision(Object source, ClassificationDecision decision, String extraTypes)
	{
		String message = classificationDebugMessage(source, decision, extraTypes);
		String previousMessage = previousMessages.put(source, message);
		if (message.equals(previousMessage))
		{
			return;
		}

		log.debug(message);
	}

	private String classificationDebugMessage(Object source, ClassificationDecision decision, String extraTypes)
	{
		String type = classificationDebugApiType(source);
		String implType = source.getClass().getSimpleName();
		String id = classificationDebugId(source);
		String name = classificationDebugName(source);
		String position = classificationDebugPosition(source);
		String relatedTypes = extraTypes == null || extraTypes.isEmpty() ? "-" : extraTypes;
		return "Classification: Type: " + type
			+ ", Impl: " + implType
			+ ", ID: " + id
			+ ", Name: " + name
			+ ", Position: " + position
			+ ", Related: " + relatedTypes
			+ ", Reason: '" + decision.reason + "'"
			+ ", Classification: " + decision.classification;
	}

	private String classificationDebugApiType(Object source)
	{
		if (source instanceof NPC)
		{
			return "NPC";
		}

		if (source instanceof Player)
		{
			return "Player";
		}

		if (source instanceof Projectile)
		{
			return "Projectile";
		}

		if (source instanceof GraphicsObject)
		{
			return "GraphicsObject";
		}

		if (source instanceof ActorSpotAnim)
		{
			return "ActorSpotAnim";
		}

		if (source instanceof TileItem)
		{
			return "TileItem";
		}

		if (source instanceof TileObject)
		{
			TileObjectKind kind = ObjectClassifier.tileObjectKind((TileObject) source);
			return kind == null ? "TileObject" : kind.label;
		}

		if (source instanceof DynamicObject)
		{
			return "DynamicObject";
		}

		if (source instanceof Renderable)
		{
			return "Renderable";
		}

		return source.getClass().getSimpleName();
	}

	private String classificationDebugId(Object source)
	{
		if (source instanceof TileObject)
		{
			return Integer.toString(((TileObject) source).getId());
		}

		if (source instanceof NPC)
		{
			return Integer.toString(((NPC) source).getId());
		}

		if (source instanceof TileItem)
		{
			return Integer.toString(((TileItem) source).getId());
		}

		if (source instanceof GraphicsObject)
		{
			return Integer.toString(((GraphicsObject) source).getId());
		}

		if (source instanceof ActorSpotAnim)
		{
			return Integer.toString(((ActorSpotAnim) source).getId());
		}

		if (source instanceof Projectile)
		{
			return Integer.toString(((Projectile) source).getId());
		}

		if (source instanceof Player)
		{
			Player player = (Player) source;
			return player.getName() != null ? player.getName() : "player";
		}

		return "-";
	}

	private String classificationDebugName(Object source)
	{
		if (source instanceof Player || source instanceof NPC)
		{
			String name = ((Actor) source).getName();
			return name != null && !name.isEmpty() ? name : "-";
		}

		if (source instanceof TileObject)
		{
			if (!client.isClientThread())
			{
				return "-";
			}

			net.runelite.api.ObjectComposition objectDefinition = client.getObjectDefinition(((TileObject) source).getId());
			if (objectDefinition == null)
			{
				return "-";
			}

			String name = objectDefinition.getName();
			return name != null && !name.trim().isEmpty() ? name : "-";
		}

		return "-";
	}

	private String classificationDebugPosition(Object source)
	{
		if (source instanceof TileObject)
		{
			TileObject tileObject = (TileObject) source;
			LocalPoint localPoint = tileObject.getLocalLocation();
			String local = formatLocalPoint(localPoint);
			String world = tileObject.getWorldLocation() != null
				? tileObject.getWorldLocation().getX() + "," + tileObject.getWorldLocation().getY() + "," + tileObject.getPlane()
				: "-";
			return "world=" + world + " local=" + local;
		}

		if (source instanceof Actor)
		{
			Actor actor = (Actor) source;
			LocalPoint localPoint = actor.getLocalLocation();
			String local = formatLocalPoint(localPoint);
			String world = actor.getWorldLocation() != null
				? actor.getWorldLocation().getX() + "," + actor.getWorldLocation().getY() + "," + actor.getWorldView().getPlane()
				: "-";
			return "world=" + world + " local=" + local;
		}

		if (source instanceof GraphicsObject)
		{
			GraphicsObject graphicsObject = (GraphicsObject) source;
			return "level=" + graphicsObject.getLevel() + " local=" + formatLocalPoint(graphicsObject.getLocation());
		}

		if (source instanceof Projectile)
		{
			Projectile projectile = (Projectile) source;
			return "floor=" + projectile.getFloor() + " local=" + formatLocalPoint(ProjectileGeometry.localPoint(projectile));
		}

		return "-";
	}

	private String observedRenderableTypes(ObjectObservation observed)
	{
		if (observed.parts == null || observed.parts.isEmpty())
		{
			return "-";
		}

		StringBuilder builder = new StringBuilder();
		for (RenderablePart part : observed.parts)
		{
			if (part == null || part.renderable == null)
			{
				continue;
			}

			if (builder.length() > 0)
			{
				builder.append(", ");
			}

			builder.append(classificationDebugApiType(part.renderable))
				.append("(")
				.append(part.renderable.getClass().getSimpleName())
				.append(")");
		}

		return builder.length() > 0 ? builder.toString() : "-";
	}

	private static String formatLocalPoint(LocalPoint localPoint)
	{
		if (localPoint == null)
		{
			return "-";
		}

		return localPoint.getX() + "," + localPoint.getY();
	}

}
