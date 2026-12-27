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
        if(values == null) return 31*seed-1;

        int hash = 31*seed + values.length;
        if(values.length > 0){
            hash = 31*hash + Float.floatToIntBits(values[0]);
            hash = 31*hash + Float.floatToIntBits(values[values.length/2]);
            hash = 31*hash + Float.floatToIntBits(values[values.length-1]);
        }
        return hash;
    }

    private int sample(int seed, byte[] values){
        if(values == null) return 31*seed-1;

        int hash = 31*seed + values.length;
        if(values.length > 0){
            hash = 31*hash + values[0];
            hash = 31*hash + values[values.length/2];
            hash = 31*hash + values[values.length-1];
        }
        return hash;
    }
}
