package com.kierenboal.npcsnap.rendering;

import net.runelite.api.Model;
import java.util.function.IntUnaryOperator;

/** Face arrays from one model capture. The client may reuse them for the next model. */
@lombok.RequiredArgsConstructor
public final class ModelFaces {
    public final int count;
    public final int[] a, b, c, colors1, colors2, colors3;
    public final short[] unlit, textures;
    public final byte[] alpha;
    public final IntUnaryOperator tint;
    public static final IntUnaryOperator UNTINTED = hsl -> hsl;

    // Capture channels now. Animated models may reuse the same buffers and override fields.
    public static IntUnaryOperator captureTint(Model model){
        int amount = model.getOverrideAmount();
        if(amount <= 0) return UNTINTED;
        int hue = model.getOverrideHue(), saturation = model.getOverrideSaturation(), light = model.getOverrideLuminance();
        return hsl -> hsl < 0 ? hsl : SpriteColors.overridePackedHsl(hsl, hue, saturation, light, amount);
    }

    public ModelFaces(Model model){
        this(model.getFaceCount(), model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3(),
            model.getFaceColors1(), model.getFaceColors2(), model.getFaceColors3(),
            model.getUnlitFaceColors(), model.getFaceTextures(), model.getFaceTransparencies(), captureTint(model));
    }

    public IntUnaryOperator tint(int texture){ return texture < 0 ? tint : UNTINTED; }

    public boolean invisible(int face){ return SpriteColors.isInvisibleFace(face, colors3, alpha); }

    public int transmittance(int face){ return SpriteColors.faceTransmittance(face, alpha); }

    public int texture(int face){
        return textures == null || face >= textures.length || textures[face] == -1
            ? -1 : Short.toUnsignedInt(textures[face]);
    }
}
