package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.ProjectileGeometry;
import com.kierenboal.npcsnap.targeting.ObjectClassifier.ClassificationDecision;

import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.*;
import org.slf4j.Logger;

@lombok.RequiredArgsConstructor
public final class ClassificationDebug {
    private final Client client;
    private final NpcSnapConfig config;
    private final Logger log;
    private final Map<Object, String> messages = new IdentityHashMap<>();

    public void clear(){ messages.clear(); }

    public ObjectClassification resolveObservedTileObjectType(ObjectObservation observed){
        if(observed == null) return ObjectClassification.UNKNOWN;

        var decision = ObjectClassifier.classifyObservation(observed);
        if(log.isDebugEnabled() && observed.tileObject != null && decision != observed.lastLoggedDecision){
            observed.lastLoggedDecision = decision;
            if(config.debugLogClassifications())
                logDecision(observed.tileObject, decision, observedRenderableTypes(observed));
        }
        if(decision.classification != ObjectClassification.UNKNOWN)
            observed.classifiedType = decision.classification;
        return observed.classifiedType;
    }

    public void logDecision(Object source){
        if(log.isDebugEnabled() && config.debugLogClassifications() && source != null)
            logDecision(source, ObjectClassifier.classifyDecision(source), null);
    }

    public void logDecision(ActorSpotAnim effect, Actor actor){
        if(log.isDebugEnabled() && config.debugLogClassifications() && effect != null){
            String owner = apiType(actor) + ":" + id(actor) + ":" + name(actor);
            logDecision(effect, ObjectClassifier.classifyDecision(effect), owner);
        }
    }

    private void logDecision(Object source, ClassificationDecision decision, String extraTypes){
        String message = message(source, decision, extraTypes);
        if(!message.equals(messages.put(source, message))) log.debug(message);
    }

    private String message(Object source, ClassificationDecision decision, String extraTypes){
        return "Classification: Type: " + apiType(source)
            + ", Impl: " + source.getClass().getSimpleName()
            + ", ID: " + id(source)
            + ", Name: " + name(source)
            + ", Position: " + position(source)
            + ", Related: " + (extraTypes == null || extraTypes.isEmpty() ? "-" : extraTypes)
            + ", Reason: '" + decision.reason + "'"
            + ", Classification: " + decision.classification;
    }

    private String apiType(Object source){
        if(source instanceof NPC) return "NPC";

        if(source instanceof Player) return "Player";

        if(source instanceof Projectile) return "Projectile";

        if(source instanceof GraphicsObject) return "GraphicsObject";

        if(source instanceof ActorSpotAnim) return "ActorSpotAnim";

        if(source instanceof TileItem) return "TileItem";

        if(source instanceof TileObject){
            var kind = ObjectClassifier.tileObjectKind((TileObject) source);
            return kind == null ? "TileObject" : kind.label;
        }

        if(source instanceof DynamicObject) return "DynamicObject";

        if(source instanceof Renderable) return "Renderable";

        return source.getClass().getSimpleName();
    }

    private String id(Object source){
        if(source instanceof TileObject) return Integer.toString(((TileObject) source).getId());

        if(source instanceof NPC) return Integer.toString(((NPC) source).getId());

        if(source instanceof TileItem) return Integer.toString(((TileItem) source).getId());

        if(source instanceof GraphicsObject) return Integer.toString(((GraphicsObject) source).getId());

        if(source instanceof ActorSpotAnim) return Integer.toString(((ActorSpotAnim) source).getId());

        if(source instanceof Projectile) return Integer.toString(((Projectile) source).getId());

        if(source instanceof Player){
            var player = (Player) source;
            return player.getName() != null ? player.getName() : "player";
        }

        return "-";
    }

    private String name(Object source){
        if(source instanceof Player || source instanceof NPC){
            String name = ((Actor) source).getName();
            return name != null && !name.isEmpty() ? name : "-";
        }

        if(source instanceof TileObject){
            if(!client.isClientThread()) return "-";

            var definition = client.getObjectDefinition(((TileObject) source).getId());
            if(definition == null) return "-";

            String name = definition.getName();
            return name != null && !name.trim().isEmpty() ? name : "-";
        }

        return "-";
    }

    private static String location(LocalPoint point, WorldPoint world, int plane){
        String coords = world == null ? "-" : world.getX() + "," + world.getY() + "," + plane;
        return "world=" + coords + " local=" + formatLocalPoint(point);
    }

    private String position(Object source){
        if(source instanceof TileObject){
            var object = (TileObject) source;
            return location(object.getLocalLocation(), object.getWorldLocation(), object.getPlane());
        }
        if(source instanceof Actor){
            var actor = (Actor) source;
            var point = actor.getLocalLocation();
            var world = actor.getWorldLocation();
            return location(point, world, world == null ? 0 : actor.getWorldView().getPlane());
        }

        if(source instanceof GraphicsObject){
            var graphic = (GraphicsObject) source;
            return "level=" + graphic.getLevel() + " local=" + formatLocalPoint(graphic.getLocation());
        }

        if(source instanceof Projectile){
            var projectile = (Projectile) source;
            return "floor=" + projectile.getFloor() + " local=" + formatLocalPoint(ProjectileGeometry.localPoint(projectile));
        }

        return "-";
    }

    private String observedRenderableTypes(ObjectObservation observed){
        if(observed.parts == null || observed.parts.isEmpty()) return "-";

        var builder = new StringBuilder();
        for(var part : observed.parts){
            if(part == null || part.renderable == null) continue;

            if(builder.length() > 0) builder.append(", ");

            builder.append(apiType(part.renderable))
                .append("(")
                .append(part.renderable.getClass().getSimpleName())
                .append(")");
        }

        return builder.length() > 0 ? builder.toString() : "-";
    }

    private static String formatLocalPoint(LocalPoint point){
        if(point == null) return "-";

        return point.getX() + "," + point.getY();
    }
}
