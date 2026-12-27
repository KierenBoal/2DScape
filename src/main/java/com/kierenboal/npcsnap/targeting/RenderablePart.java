package com.kierenboal.npcsnap.targeting;

import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;

@lombok.RequiredArgsConstructor
public final class RenderablePart {
    public final Renderable renderable;
    public final LocalPoint localPoint;
    public final int plane, worldHeight, modelOrientation;

    public RenderablePart(Renderable entity, LocalPoint point, int plane, int worldHeight){
        this(entity, point, plane, worldHeight, 0);
    }
}

