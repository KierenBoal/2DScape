package com.kierenboal.npcsnap.occlusion;

import java.util.Arrays;
import net.runelite.api.Model;

/** Owns one animated object's data before RuneLite reuses its shared model buffers. */
final class SceneryModelSnapshot {
    // Identity only: consumers read captured data, never the live model's arrays.
    final Model model;
    final WorldOcclusionCollector.ModelGeometry geometry;
    final int[] colors1, colors2, colors3;
    final short[] unlitColors, textures;
    final byte[] textureFaces;
    final int[] texIndices1, texIndices2, texIndices3;
    final byte[] transparencies;
    final byte transparency;
    final int overrideHue, overrideSaturation, overrideLuminance, overrideAmount;

    private SceneryModelSnapshot(Model model, SceneryModelSnapshot previous){
        this.model = model;
        geometry = WorldOcclusionCollector.ModelGeometry.copyOf(model, previous == null ? null : previous.geometry);
        int faces = geometry.faceCount;
        transparencies = copy(model.getFaceTransparencies(), faces, previous == null ? null : previous.transparencies);
        transparency = model.getTransparency();
        boolean needsTint = hasTintedFaces(faces);
        colors1 = needsTint ? copy(model.getFaceColors1(), faces, previous == null ? null : previous.colors1) : null;
        colors2 = needsTint ? copy(model.getFaceColors2(), faces, previous == null ? null : previous.colors2) : null;
        // The third color also carries the hidden-face sentinel on opaque meshes.
        colors3 = copy(model.getFaceColors3(), faces, previous == null ? null : previous.colors3);
        unlitColors = needsTint ? copy(model.getUnlitFaceColors(), faces, previous == null ? null : previous.unlitColors) : null;
        textures = copy(model.getFaceTextures(), faces, previous == null ? null : previous.textures);
        textureFaces = textures == null ? null : copy(model.getTextureFaces(), faces, previous == null ? null : previous.textureFaces);
        texIndices1 = textureFaces == null ? null : copy(model.getTexIndices1(), Integer.MAX_VALUE, previous == null ? null : previous.texIndices1);
        texIndices2 = textureFaces == null ? null : copy(model.getTexIndices2(), Integer.MAX_VALUE, previous == null ? null : previous.texIndices2);
        texIndices3 = textureFaces == null ? null : copy(model.getTexIndices3(), Integer.MAX_VALUE, previous == null ? null : previous.texIndices3);
        overrideHue = model.getOverrideHue();
        overrideSaturation = model.getOverrideSaturation();
        overrideLuminance = model.getOverrideLuminance();
        overrideAmount = model.getOverrideAmount();
    }

    static SceneryModelSnapshot capture(Model model){ return capture(model, null); }

    static SceneryModelSnapshot capture(Model model, SceneryModelSnapshot previous){
        return new SceneryModelSnapshot(model, previous);
    }

    private boolean hasTintedFaces(int faces){
        if(faces == 0 || transparency == (byte)255) return false;
        int alphaFaces = transparencies == null ? 0 : transparencies.length;
        for(int face=0; face<alphaFaces; face++){
            int transmittance = WorldOcclusionCollector.faceTransmittance(face, transparencies, transparency);
            if(transmittance > 0 && transmittance < 255) return true;
        }
        return alphaFaces < faces
            && WorldOcclusionCollector.faceTransmittance(alphaFaces, null, transparency) > 0;
    }

    // Copy only the active range. The previous array already belongs to the plugin.
    static int[] copy(int[] values, int count, int[] previous){
        if(values == null) return null;
        int length = Math.min(values.length, count);
        return previous != null && Arrays.equals(values, 0, length, previous, 0, previous.length)
            ? previous : Arrays.copyOf(values, length);
    }

    private static byte[] copy(byte[] values, int count, byte[] previous){
        if(values == null) return null;
        int length = Math.min(values.length, count);
        return previous != null && Arrays.equals(values, 0, length, previous, 0, previous.length)
            ? previous : Arrays.copyOf(values, length);
    }

    private static short[] copy(short[] values, int count, short[] previous){
        if(values == null) return null;
        int length = Math.min(values.length, count);
        return previous != null && Arrays.equals(values, 0, length, previous, 0, previous.length)
            ? previous : Arrays.copyOf(values, length);
    }
}
