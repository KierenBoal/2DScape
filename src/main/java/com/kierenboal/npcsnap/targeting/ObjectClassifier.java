package com.kierenboal.npcsnap.targeting;

import lombok.*;

import static com.kierenboal.npcsnap.BillboardConstants.*;
import static com.kierenboal.npcsnap.targeting.ObjectClassification.*;
import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class ObjectClassifier {
    private final ClassificationDecision NULL_OBSERVATION =
        decision(UNKNOWN, "observed == null || observed.tileObject == null");
    private final ClassificationDecision UNKNOWN_OBSERVATION =
        decision(UNKNOWN, "observed tileObject wrapper not handled");

    public ClassificationDecision classifyDecision(Object object){
        if(object == null) return decision(UNKNOWN, "object == null");

        if(object instanceof NPC) return decision(NPC, "object instanceof NPC");

        if(object instanceof Player) return decision(PLAYER, "object instanceof Player");

        if(object instanceof Projectile) return decision(PROJECTILE, "object instanceof Projectile");

        if(object instanceof GraphicsObject || object instanceof ActorSpotAnim)
            return decision(EFFECT, "object instanceof GraphicsObject || object instanceof ActorSpotAnim");

        if(object instanceof TileItem) return decision(GROUND_ITEM, "object instanceof TileItem");

        if(object instanceof TileObject) return classifyTileObjectDecision((TileObject) object);

        if(!(object instanceof Renderable)) return decision(UNKNOWN, "object type not handled");
        if(object instanceof DynamicObject) return decision(OBJECT, "renderable instanceof DynamicObject");

        if(object instanceof Actor) return decision(UNKNOWN, "renderable instanceof Actor");

        return decision(OBJECT, "renderable defaulted to OBJECT");
    }

    public ObjectClassification classifyTileObject(TileObject object){
        return classifyTileObjectDecision(object).classification;
    }

    public ClassificationDecision classifyTileObjectDecision(TileObject object){
        if(object == null) return decision(UNKNOWN, "tileObject == null");
        var kind = tileObjectKind(object);
        if(kind == null) return decision(UNKNOWN, "tileObject wrapper not handled");
        switch(kind){
            case GAME: return kind.raw(isEffectRenderable(((GameObject) object).getRenderable()));
            case WALL:
                var wall = (WallObject) object;
                return kind.raw(isEffectRenderable(wall.getRenderable1()) || isEffectRenderable(wall.getRenderable2()));
            case GROUND: return kind.raw(isEffectRenderable(((GroundObject) object).getRenderable()));
            default: return kind.raw(false);
        }
    }

    /** Reuses decisions so diagnostics can detect changes by identity. */
    ClassificationDecision classifyObservation(ObjectObservation observed){
        if(observed.tileObject == null) return NULL_OBSERVATION;
        var kind = tileObjectKind(observed.tileObject);
        if(kind == null) return UNKNOWN_OBSERVATION;
        if(observed.parts != null){
            for(var part : observed.parts){
                if(part != null && isEffectRenderable(part.renderable)) return kind.observedEffect;
            }
        }
        return kind.observedPlain;
    }

    TileObjectKind tileObjectKind(TileObject object){
        if(object instanceof GameObject) return TileObjectKind.GAME;
        if(object instanceof DecorativeObject) return TileObjectKind.DECORATIVE;
        if(object instanceof WallObject) return TileObjectKind.WALL;
        if(object instanceof GroundObject) return TileObjectKind.GROUND;
        return null;
    }

    enum TileObjectKind {
        GAME("GameObject", OBJECT),
        DECORATIVE("DecorativeObject", UNKNOWN),
        WALL("WallObject", UNKNOWN),
        GROUND("GroundObject", UNKNOWN);

        final String label;
        final ClassificationDecision observedPlain, observedEffect;

        TileObjectKind(String label, ObjectClassification fallback){
            this.label = label;
            String observed = "observed " + label;
            observedPlain = decision(fallback, observed + " has no effect-like part");
            observedEffect = decision(EFFECT, observed + " has effect-like part");
        }

        ClassificationDecision raw(boolean effect){
            return decision(effect ? EFFECT : observedPlain.classification,
                "tileObject instanceof " + label + (effect ? " && hasEffectLikeRenderable" : " && !hasEffectLikeRenderable"));
        }
    }

    public boolean isEnabled(ObjectClassification type, NpcSnapConfig config){
        return type != null && config != null && type.enabled.test(config);
    }

    public int renderPriority(ObjectClassification type){
        return type == null ? RENDER_PRIORITY_NONE : type.priority;
    }

    boolean isEffectRenderable(Renderable entity){
        return entity instanceof GraphicsObject
            || entity instanceof ActorSpotAnim;
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class ClassificationDecision {
        final ObjectClassification classification;
        final String reason;
    }

    private ClassificationDecision decision(ObjectClassification type, String reason){
        return new ClassificationDecision(type, reason);
    }
}
