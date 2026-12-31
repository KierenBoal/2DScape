package com.kierenboal.npcsnap.targeting;

import static com.kierenboal.npcsnap.BillboardConstants.*;
import static com.kierenboal.npcsnap.targeting.ObjectClassification.*;
import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class ObjectClassifier {
    public ObjectClassification resolveObservedTileObjectType(ObjectObservation observed){
        if(observed == null) return UNKNOWN;
        TileObject object = observed.tileObject;
        if(object instanceof GameObject || object instanceof DecorativeObject
            || object instanceof WallObject || object instanceof GroundObject){
            if(observed.parts != null){
                for(var part : observed.parts){
                    if(part != null && isEffectRenderable(part.renderable))
                        return observed.classifiedType = EFFECT;
                }
            }
            if(object instanceof GameObject) observed.classifiedType = OBJECT;
        }
        return observed.classifiedType;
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
}
