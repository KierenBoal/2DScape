package com.kierenboal.npcsnap.targeting;

import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.experimental.UtilityClass
public class ObjectObservationBuilder {
    public ObjectObservation build(TileObject object){ return buildOrReuse(object, null); }

    public ObjectObservation buildOrReuse(TileObject tileObject, ObjectObservation previous){
        var location = tileObject == null ? null : tileObject.getLocalLocation();
        if(location == null) return null;

        int plane = tileObject.getPlane();
        int height = tileObject.getZ();
        int orientation = 0;
        Renderable first = null;
        Renderable second = null;
        int firstX = 0, firstY = 0, secondX = 0, secondY = 0;
        if(tileObject instanceof GameObject){
            var object = (GameObject) tileObject;
            first = object.getRenderable();
            orientation = object.getModelOrientation();
        } else if(tileObject instanceof GroundObject){
            first = ((GroundObject) tileObject).getRenderable();
        } else if(tileObject instanceof WallObject){
            var wallObject = (WallObject) tileObject;
            first = wallObject.getRenderable1();
            second = wallObject.getRenderable2();
        } else if(tileObject instanceof DecorativeObject){
            var decoration = (DecorativeObject) tileObject;
            first = decoration.getRenderable();
            second = decoration.getRenderable2();
            firstX = decoration.getXOffset();
            firstY = decoration.getYOffset();
            secondX = decoration.getXOffset2();
            secondY = decoration.getYOffset2();
        }

        boolean hasFirst = isScenePart(first);
        boolean hasSecond = isScenePart(second);
        int partCount = (hasFirst ? 1 : 0) + (hasSecond ? 1 : 0);
        if(partCount == 0) return null;
        if(previous != null && previous.tileObject == tileObject && previous.parts.size() == partCount
            && (!hasFirst || matches(previous.parts.get(0), first, location, firstX, firstY, plane, height, orientation))
            && (!hasSecond || matches(previous.parts.get(partCount-1), second, location, secondX, secondY, plane, height, 0)))
            return previous;
        List<RenderablePart> parts = new ArrayList<>(partCount);
        if(hasFirst)
            parts.add(new RenderablePart(first, offset(location, firstX, firstY), plane, height, orientation));
        if(hasSecond)
            parts.add(new RenderablePart(second, offset(location, secondX, secondY), plane, height, 0));
        return new ObjectObservation(tileObject, parts, ObjectClassification.UNKNOWN);
    }

    private boolean isScenePart(Renderable entity){
        return entity != null
            && !(entity instanceof Actor)
            && !ObjectClassifier.isEffectRenderable(entity)
            && !(entity instanceof Projectile)
            && !(entity instanceof TileItem);
    }

    private boolean matches(RenderablePart part, Renderable entity, LocalPoint location,
        int xOffset, int yOffset, int plane, int height, int orientation){
        return part.renderable == entity && part.plane == plane && part.worldHeight == height
            && part.modelOrientation == orientation && part.localPoint.getWorldView() == location.getWorldView()
            && part.localPoint.getX() == location.getX() + xOffset && part.localPoint.getY() == location.getY() + yOffset;
    }

    private LocalPoint offset(LocalPoint location, int x, int y){
        return x == 0 && y == 0 ? location : location.plus(x, y);
    }
}
