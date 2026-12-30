package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.SpriteColors;
import java.awt.Color;

final class ItemOutline {
    private ItemOutline(){}

    static int color(Color tint, int adjacent){
        int strength = tint.getAlpha();
        if(strength == 0) return 0;
        if(strength == 255) return tint.getRGB();
        // The picker rounds half strength to 128. Keep odd channels rounded up
        // like the former 50% darkening option.
        if(strength == 128 && (tint.getRGB() & 0xffffff) == 0)
            return SpriteColors.applyLightBoost(adjacent | 0xff000000, 50);
        return 0xff000000 | SpriteColors.mixRgb(tint.getRGB(), adjacent, strength);
    }
}
