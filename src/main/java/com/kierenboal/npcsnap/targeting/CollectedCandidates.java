package com.kierenboal.npcsnap.targeting;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;
import net.runelite.api.Actor;

@RequiredArgsConstructor
public final class CollectedCandidates
{
	public final List<SpriteTarget> candidates;
	public final Map<OccupiedTileKey, Actor> topActorsByTile;
	public final Map<OccupiedTileKey, List<Actor>> actorsByTile;

}

