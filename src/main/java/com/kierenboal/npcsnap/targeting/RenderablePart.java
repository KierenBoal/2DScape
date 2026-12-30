package com.kierenboal.npcsnap.targeting;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.RequiredArgsConstructor
public final class RenderablePart {
    public final Renderable renderable;
    public final LocalPoint localPoint;
    public final int plane, worldHeight, modelOrientation;

    public RenderablePart(Renderable entity, LocalPoint point, int plane, int worldHeight){
        this(entity, point, plane, worldHeight, 0);
    }

    // Static scenery already is a Model. Calling getModel on it can return null.
    public static Model model(Renderable entity){
        return entity instanceof Model ? (Model) entity : entity != null ? entity.getModel() : null;
    }
}
