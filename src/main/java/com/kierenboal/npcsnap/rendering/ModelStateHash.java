package com.kierenboal.npcsnap.rendering;

import net.runelite.api.Model;

@lombok.experimental.UtilityClass
public class ModelStateHash {
    public int hash(Model model){
        if(model == null) return 0;

        int hash = 31 + model.getVerticesCount();
        hash = 31*hash + model.getModelHeight();
        hash = sample(hash, model.getVerticesX());
        hash = sample(hash, model.getVerticesY());
        hash = sample(hash, model.getVerticesZ());
        hash = sample(hash, model.getFaceTransparencies());
        hash = 31*hash + Byte.toUnsignedInt(model.getTransparency());
        hash = 31*hash + Byte.toUnsignedInt(model.getOverrideAmount());
        hash = 31*hash + Byte.toUnsignedInt(model.getOverrideHue());
        hash = 31*hash + Byte.toUnsignedInt(model.getOverrideSaturation());
        return 31*hash + Byte.toUnsignedInt(model.getOverrideLuminance());
    }

    private int sample(int seed, float[] values){
        int n = values == null ? -1 : values.length;
        if(n <= 0) return 31*seed + n;
        return sample(seed, n, Float.floatToIntBits(values[0]),
            Float.floatToIntBits(values[n/2]), Float.floatToIntBits(values[n-1]));
    }

    private int sample(int seed, byte[] values){
        int n = values == null ? -1 : values.length;
        if(n <= 0) return 31*seed + n;
        return sample(seed, n, values[0], values[n/2], values[n-1]);
    }

    public int sample(int seed, int length, int first, int middle, int last){
        int hash = 31*seed + length;
        hash = 31*hash + first;
        hash = 31*hash + middle;
        return 31*hash + last;
    }
}
