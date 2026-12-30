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
        return overrides(model, hash, 255);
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

    public int appearanceHash(Model model){
        if(model == null) return 0;
        int hash = 31*model.getVerticesCount() + model.getFaceCount();
        hash = overrides(model, hash, -1);
        hash = sample(hash, model.getFaceColors1());
        hash = sample(hash, model.getFaceColors2());
        hash = sample(hash, model.getFaceColors3());
        short[] textures = model.getFaceTextures();
        if(textures != null && textures.length > 0){
            int n = textures.length;
            hash = sample(hash, n, textures[0], textures[n/2], textures[n-1]);
        }
        return (hash << 1) | (model instanceof OwnedModel ? 1 : 0);
    }

    private int sample(int hash, int[] values){
        if(values == null || values.length == 0) return 31*hash;
        int n = values.length;
        return sample(hash, n, values[0], values[n/2], values[n-1]);
    }

    private int sample(int seed, int length, int first, int middle, int last){
        int hash = 31*seed + length;
        hash = 31*hash + first;
        hash = 31*hash + middle;
        return 31*hash + last;
    }

    // State keys use unsigned channels, appearance keys historically use signed bytes.
    private int overrides(Model model, int hash, int mask){
        hash = 31*hash + (model.getOverrideAmount() & mask);
        hash = 31*hash + (model.getOverrideHue() & mask);
        hash = 31*hash + (model.getOverrideSaturation() & mask);
        return 31*hash + (model.getOverrideLuminance() & mask);
    }
}
