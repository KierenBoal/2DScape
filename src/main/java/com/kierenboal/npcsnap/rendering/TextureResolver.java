package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.state.TextureCacheEntry;

import java.util.*;
import net.runelite.api.*;

@lombok.RequiredArgsConstructor
public final class TextureResolver {
    public static final int SCENE_TEXTURES = -2;
    private static final TextureUvs DEFAULT_UVS = new TextureUvs(0f, 0f, 1f, 0f, 0f, 1f);
    private final Client client;
    private final Map<Integer, TextureCacheEntry> cache = new HashMap<>();
    private final float[] uvScratch = new float[6];

    public void clear(){ cache.clear(); }

    public void expire(long now){ cache.values().removeIf(entry -> entry.expired(now)); }

    public int animatedTextureOffsetStateHash(Model model, int textureId, long now){
        short[] faces = textureId == SCENE_TEXTURES && model != null ? model.getFaceTextures() : null;
        if(faces != null){
            var provider = client.getTextureProvider();
            var textures = provider == null ? null : provider.getTextures();
            if(textures != null){
                for(short faceTexture : faces){
                    int id = Short.toUnsignedInt(faceTexture);
                    if(id < textures.length && scrolls(textures[id])) return 1 + (client.getGameCycle() & 127);
                }
            }
        }
        return AnimatedTextures.offsetStateHash(textureId, now);
    }

    private static boolean scrolls(Texture texture){
        return texture != null && texture.getAnimationDirection() > 0 && texture.getAnimationSpeed() > 0;
    }

    public TextureSample resolveTextureSample(int textureId, long now, int animatedTextureId){
        var textureProvider = client.getTextureProvider();
        if(textureProvider == null) return null;

        var textures = textureProvider.getTextures();
        if(textures == null || textureId < 0 || textureId >= textures.length) return null;

        Texture texture = textures[textureId];
        int[] pixels = texture != null && texture.getPixels() != null ? texture.getPixels() : textureProvider.load(textureId);
        if(pixels == null || pixels.length == 0) return null;

        int dimension = (int)round(sqrt(pixels.length));
        if(dimension <= 0 || dimension*dimension != pixels.length) return null;

        var entry = cache.get(textureId);
        if(entry == null || entry.pixels != pixels || entry.width != dimension || entry.height != dimension){
            entry = new TextureCacheEntry(pixels, dimension, dimension, now);
            cache.put(textureId, entry);
        } else {
            entry.touch(now);
        }

        float uOffset = texture != null ? normalizeTextureOffset(texture.getU(), entry.width) : 0f;
        float vOffset = texture != null ? normalizeTextureOffset(texture.getV(), entry.height) : 0f;
        if(animatedTextureId == SCENE_TEXTURES){
            // The GPU scrolls UVs in the shader. The software provider updates its pixels.
            if(scrolls(texture) && client.isGpu()){
                float shift = (client.getGameCycle() & 127) * texture.getAnimationSpeed() / 128f;
                int direction = texture.getAnimationDirection();
                uOffset = direction == 2 ? -shift : direction == 4 ? shift : 0f;
                vOffset = direction == 1 ? -shift : direction == 3 ? shift : 0f;
            }
        } else if(AnimatedTextures.isAnimatedTextureId(animatedTextureId)){
            uOffset = 0f;
            vOffset = AnimatedTextures.vOffset(now, texture);
        }
        int stateHash = 31*textureId + Float.floatToIntBits(uOffset);
        stateHash = 31*stateHash + Float.floatToIntBits(vOffset);
        return new TextureSample(entry, uOffset, vOffset, stateHash);
    }

    public TextureUvs computeTextureUvs(Model model, int face){
        return computeTextureUvs(face, model.getVerticesX(), model.getVerticesY(), model.getVerticesZ(),
            model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3(), model.getTextureFaces(),
            model.getTexIndices1(), model.getTexIndices2(), model.getTexIndices3());
    }

    public TextureUvs computeTextureUvs(int face, float[] x, float[] y, float[] z,
        int[] indices1, int[] indices2, int[] indices3, byte[] textureFaces,
        int[] texIndices1, int[] texIndices2, int[] texIndices3){
        if(textureFaces == null || face >= textureFaces.length || textureFaces[face] == -1
            || texIndices1 == null || texIndices2 == null || texIndices3 == null)
            return DEFAULT_UVS;

        int uvFace = textureFaces[face] & 0xFF;
        if(uvFace >= texIndices1.length || uvFace >= texIndices2.length || uvFace >= texIndices3.length)
            return null;

        int a = texIndices1[uvFace], b = texIndices2[uvFace], c = texIndices3[uvFace];
        int limit = min(x.length, min(y.length, z.length));
        if(min(a, min(b, c)) < 0 || max(a, max(b, c)) >= limit) return null;
        double bx = x[b] - x[a], by = y[b] - y[a], bz = z[b] - z[a];
        double cx = x[c] - x[a], cy = y[c] - y[a], cz = z[c] - z[a];
        double bb = bx*bx + by*by + bz*bz, cc = cx*cx + cy*cy + cz*cz;
        double bc = bx*cx + by*cy + bz*cz;
        double determinant = bb*cc - bc*bc;
        if(!(determinant >= 1.0e-6)) return null;
        for(int i=0; i<3; i++){
            int vertex = i == 0 ? indices1[face] : i == 1 ? indices2[face] : indices3[face];
            if(vertex < 0 || vertex >= limit) return null;
            double dx = x[vertex] - x[a], dy = y[vertex] - y[a], dz = z[vertex] - z[a];
            double alongB = dx*bx + dy*by + dz*bz;
            double alongC = dx*cx + dy*cy + dz*cz;
            uvScratch[2*i] = (float)((cc*alongB - bc*alongC) / determinant);
            uvScratch[2*i+1] = (float)((bb*alongC - bc*alongB) / determinant);
        }
        return new TextureUvs(uvScratch[0], uvScratch[1], uvScratch[2], uvScratch[3], uvScratch[4], uvScratch[5]);
    }

    private static float normalizeTextureOffset(float offset, int dimension){
        if(!Float.isFinite(offset)) return 0f;

        return abs(offset) > 1 && dimension > 0 ? offset/dimension : offset;
    }
}
