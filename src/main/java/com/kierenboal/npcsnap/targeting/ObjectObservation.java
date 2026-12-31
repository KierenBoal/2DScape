package com.kierenboal.npcsnap.targeting;

import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.AllArgsConstructor
public final class ObjectObservation {
    public final TileObject object;
    public final List<RenderablePart> parts;
    public ObjectClassification classifiedType;

    public static ObjectObservation build(TileObject object){ return buildOrReuse(object, null); }

    public static ObjectObservation buildOrReuse(TileObject object, ObjectObservation previous){
        var location = object == null ? null : object.getLocalLocation();
        if(location == null) return null;

        int plane = object.getPlane(), height = object.getZ(), orientation = 0;
        Renderable first = null, second = null;
        int firstX = 0, firstY = 0, secondX = 0, secondY = 0;
        if(object instanceof GameObject){
            var game = (GameObject) object;
            first = game.getRenderable();
            orientation = game.getModelOrientation();
        } else if(object instanceof GroundObject){
            first = ((GroundObject) object).getRenderable();
        } else if(object instanceof WallObject){
            var wall = (WallObject) object;
            first = wall.getRenderable1();
            second = wall.getRenderable2();
        } else if(object instanceof DecorativeObject){
            var decoration = (DecorativeObject) object;
            first = decoration.getRenderable();
            second = decoration.getRenderable2();
            firstX = decoration.getXOffset();
            firstY = decoration.getYOffset();
            secondX = decoration.getXOffset2();
            secondY = decoration.getYOffset2();
        }

        boolean hasFirst = isScenePart(first), hasSecond = isScenePart(second);
        int partCount = (hasFirst ? 1 : 0) + (hasSecond ? 1 : 0);
        if(partCount == 0) return null;
        if(previous != null && previous.object == object && previous.parts.size() == partCount
            && (!hasFirst || matches(previous.parts.get(0), first, location, firstX, firstY, plane, height, orientation))
            && (!hasSecond || matches(previous.parts.get(partCount-1), second, location, secondX, secondY, plane, height, 0)))
            return previous;
        List<RenderablePart> parts = new ArrayList<>(partCount);
        if(hasFirst)
            parts.add(new RenderablePart(first, offset(location, firstX, firstY), plane, height, orientation));
        if(hasSecond)
            parts.add(new RenderablePart(second, offset(location, secondX, secondY), plane, height, 0));
        return new ObjectObservation(object, parts, ObjectClassification.UNKNOWN);
    }

    private static boolean isScenePart(Renderable entity){
        return entity != null && !(entity instanceof Actor)
            && !ObjectClassification.isEffectRenderable(entity) && !(entity instanceof Projectile)
            && !(entity instanceof TileItem);
    }

    private static boolean matches(RenderablePart part, Renderable entity, LocalPoint location,
        int xOffset, int yOffset, int plane, int height, int orientation){
        return part.entity == entity && part.plane == plane && part.worldHeight == height
            && part.modelOrientation == orientation && part.localPoint.getWorldView() == location.getWorldView()
            && part.localPoint.getX() == location.getX() + xOffset && part.localPoint.getY() == location.getY() + yOffset;
    }

    private static LocalPoint offset(LocalPoint location, int x, int y){
        return x == 0 && y == 0 ? location : location.plus(x, y);
    }
}
