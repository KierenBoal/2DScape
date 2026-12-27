package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.NpcSnapConfig;
import java.util.function.Predicate;
import static com.kierenboal.npcsnap.BillboardConstants.*;

@lombok.RequiredArgsConstructor
public enum ObjectClassification {
    NPC(RENDER_PRIORITY_ACTOR, NpcSnapConfig::applyToNpcs),
    PLAYER(RENDER_PRIORITY_ACTOR, NpcSnapConfig::applyToPlayers),
    EFFECT(RENDER_PRIORITY_EFFECT, NpcSnapConfig::applyToGraphicsObjects),
    PROJECTILE(RENDER_PRIORITY_NONE, NpcSnapConfig::applyToProjectiles),
    GROUND_ITEM(RENDER_PRIORITY_GROUND_ITEM, NpcSnapConfig::applyToGroundItems),
    OBJECT(RENDER_PRIORITY_NONE, SceneryCategories::anyEnabled),
    UNKNOWN(RENDER_PRIORITY_NONE, config -> false);

    final int priority;
    final Predicate<NpcSnapConfig> enabled;
}
