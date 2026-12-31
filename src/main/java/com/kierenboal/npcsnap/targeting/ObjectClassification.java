package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.NpcSnapConfig;
import java.util.function.Predicate;
import net.runelite.api.*;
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
    private final Predicate<NpcSnapConfig> enabled;

    public static ObjectClassification classify(ObjectObservation observed){
        if(observed == null) return UNKNOWN;
        TileObject object = observed.object;
        if(object instanceof GameObject || object instanceof DecorativeObject
            || object instanceof WallObject || object instanceof GroundObject){
            if(observed.parts != null){
                for(var part : observed.parts){
                    if(part != null && isEffectRenderable(part.entity)) return observed.classifiedType = EFFECT;
                }
            }
            if(object instanceof GameObject) observed.classifiedType = OBJECT;
        }
        return observed.classifiedType;
    }

    public boolean isEnabled(NpcSnapConfig config){
        return config != null && enabled.test(config);
    }

    static int renderPriority(ObjectClassification type){
        return type == null ? RENDER_PRIORITY_NONE : type.priority;
    }

    static boolean isEffectRenderable(Renderable entity){
        return entity instanceof GraphicsObject || entity instanceof ActorSpotAnim;
    }
}
