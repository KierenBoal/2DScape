package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.*;
import java.util.Arrays;
import static java.lang.Integer.MAX_VALUE;
import net.runelite.api.Model;

/** Owns one animated object's data before RuneLite reuses its shared model buffers. */
@lombok.NoArgsConstructor(force=true, access=lombok.AccessLevel.PRIVATE)
final class SceneryModelSnapshot {
    // Null buffers give the first capture the same copy path as later captures.
    private static final SceneryModelSnapshot EMPTY = new SceneryModelSnapshot();
    private static final ModelFaces EMPTY_FACES = new ModelFaces(0, null, null, null, null, null, null, null, null, null, ModelFaces.UNTINTED);

    // Identity only. Geometry and colours come from the captured arrays.
    final Model model;
    final WorldOcclusionCollector.ModelGeometry geometry;
    final ModelFaces faces;
    final byte[] textureFaces;
    final int[] texIndices1, texIndices2, texIndices3;
    final byte transparency;

    private SceneryModelSnapshot(Model model, SceneryModelSnapshot previous){
        this.model = model;
        geometry = WorldOcclusionCollector.ModelGeometry.copyOf(model, previous.geometry);
        int count = geometry.faceCount;
        var prior = previous.faces == null ? EMPTY_FACES : previous.faces;
        byte[] transparencies = copy(model.getFaceTransparencies(), count, prior.alpha);
        transparency = model.getTransparency();
        boolean needsTint = hasTintedFaces(count, transparencies, transparency);
        int[] colors1 = needsTint ? copy(model.getFaceColors1(), count, prior.colors1) : null;
        int[] colors2 = needsTint ? copy(model.getFaceColors2(), count, prior.colors2) : null;
        // The third color also carries the hidden-face sentinel on opaque meshes.
        int[] colors3 = copy(model.getFaceColors3(), count, prior.colors3);
        short[] unlit = needsTint ? copy(model.getUnlitFaceColors(), count, prior.unlit) : null;
        short[] textures = copy(model.getFaceTextures(), count, prior.textures);
        faces = new ModelFaces(count, geometry.a, geometry.b, geometry.c,
            colors1, colors2, colors3, unlit, textures, transparencies, ModelFaces.captureTint(model));
        textureFaces = textures == null ? null : copy(model.getTextureFaces(), count, previous.textureFaces);
        texIndices1 = textureFaces == null ? null : copy(model.getTexIndices1(), MAX_VALUE, previous.texIndices1);
        texIndices2 = textureFaces == null ? null : copy(model.getTexIndices2(), MAX_VALUE, previous.texIndices2);
        texIndices3 = textureFaces == null ? null : copy(model.getTexIndices3(), MAX_VALUE, previous.texIndices3);
    }

    static SceneryModelSnapshot capture(Model model){ return capture(model, null); }

    static SceneryModelSnapshot capture(Model model, SceneryModelSnapshot previous){
        return new SceneryModelSnapshot(model, previous == null ? EMPTY : previous);
    }

    private static boolean hasTintedFaces(int faces, byte[] transparencies, byte transparency){
        if(faces == 0 || transparency == (byte)255) return false;
        int alphaFaces = transparencies == null ? 0 : transparencies.length;
        for(int face=0; face<alphaFaces; face++){
            int transmittance = SpriteColors.faceTransmittance(face, transparencies, transparency);
            if(transmittance > 0 && transmittance < 255) return true;
        }
        return alphaFaces < faces && SpriteColors.faceTransmittance(alphaFaces, null, transparency) > 0;
    }

    // Copy only the active range. The previous array already belongs to the plugin.
    static float[] copy(float[] vertices, int count, float[] previous){
        if(vertices == null) return null;
        return previous != null && Arrays.equals(vertices, 0, count, previous, 0, previous.length)
            ? previous : Arrays.copyOf(vertices, count);
    }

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
