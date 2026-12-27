package com.kierenboal.npcsnap.targeting;

import java.util.*;
import net.runelite.api.Actor;

@lombok.RequiredArgsConstructor
public final class CollectedCandidates {
    public final List<SpriteTarget> candidates;
    public final Map<OccupiedTileKey, Actor> topActorsByTile;
    public final Map<OccupiedTileKey, List<Actor>> actorsByTile;
}

