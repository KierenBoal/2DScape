package com.kierenboal.npcsnap.rendering;

import net.runelite.api.*;
import static net.runelite.api.gameval.ItemID.*;
import net.runelite.api.kit.KitType;

@lombok.experimental.UtilityClass
public class AnimatedTextures {
    private final float ANIMATED_TEXTURE_V_SCROLL_PER_SECOND = -0.25f;
    private final int[] ANIMATED_TEXTURE_IDS = {
        TZHAAR_CAPE_FIRE, TZHAAR_CAPE_FIRE_DUMMY,
        TZHAAR_CAPE_FIRE_TROUVER, TZHAAR_CAPE_FIRE_BROKEN,
        INFERNAL_CAPE, INFERNAL_CAPE_DUMMY,
        INFERNAL_CAPE_TROUVER, INFERNAL_CAPE_BROKEN,
        BR_INFERNAL_CAPE
    };

    public int findAnimatedTextureId(Actor actor){
        if(!(actor instanceof Player)) return -1;

        var composition = ((Player) actor).getPlayerComposition();
        if(composition == null) return -1;

        int capeId = normalizeEquipmentItemId(composition.getEquipmentId(KitType.CAPE));
        if(isAnimatedTextureId(capeId)) return capeId;

        int[] equipmentIds = composition.getEquipmentIds();
        if(equipmentIds == null) return -1;

        for(int equipmentId : equipmentIds){
            int normalizedId = normalizeEquipmentItemId(equipmentId);
            if(isAnimatedTextureId(normalizedId)) return normalizedId;
        }

        return -1;
    }

    public boolean isAnimatedTextureId(int textureId){
        for(int animatedTextureId : ANIMATED_TEXTURE_IDS) if(animatedTextureId == textureId) return true;

        return false;
    }

    public float vOffset(long now, Texture texture){
        double speedMultiplier = texture != null && texture.getAnimationSpeed() > 0
            ? texture.getAnimationSpeed()
            : 1d;
        double offset = now/1000d*ANIMATED_TEXTURE_V_SCROLL_PER_SECOND*speedMultiplier;
        return (float)SpriteGeometry.wrapUnit(offset);
    }

    public int offsetStateHash(int textureId, long now){
        if(!isAnimatedTextureId(textureId)) return 0;

        return Float.floatToIntBits(vOffset(now, null));
    }

    private int normalizeEquipmentItemId(int equipmentId){
        if(equipmentId >= PlayerComposition.ITEM_OFFSET) return equipmentId - PlayerComposition.ITEM_OFFSET;

        return equipmentId;
    }
}
