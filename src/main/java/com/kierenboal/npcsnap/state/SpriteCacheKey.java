package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.*;

@lombok.RequiredArgsConstructor
@lombok.EqualsAndHashCode
public final class SpriteCacheKey {
    public final int animationId, animationFrame, poseAnimationId, poseAnimationFrame;
    public final int relativeYaw, relativePitch, lightBoost, outlinePadding, renderQuality;
    public final OutlineRenderer style;
    public final int modelStateHash, textureStateHash, textureOffsetHash;

    public static SpriteCacheKey create(
        RenderRequest request, OutlineRenderer style, int outlinePadding,
        int renderQuality, int textureStateHash, int textureOffsetHash,
        int effectiveLightBoost){
        return new SpriteCacheKey(
            request.animationId, request.animationFrame,
            request.poseAnimationId, request.poseAnimationFrame,
            request.relativeYaw, request.relativePitch,
            effectiveLightBoost, outlinePadding, renderQuality, style,
            ModelStateHash.hash(request.model), textureStateHash,
            textureOffsetHash);
    }

    public boolean matchesPreview(SpriteCacheKey preview){
        return preview != null && animationId == preview.animationId
            && animationFrame == preview.animationFrame && poseAnimationId == preview.poseAnimationId
            && poseAnimationFrame == preview.poseAnimationFrame && relativeYaw == preview.relativeYaw
            && relativePitch == preview.relativePitch && sameAppearance(preview)
            && renderQuality == preview.renderQuality && modelStateHash == preview.modelStateHash
            && textureOffsetHash == preview.textureOffsetHash;
    }

    boolean sameAppearance(SpriteCacheKey other){
        return lightBoost == other.lightBoost && outlinePadding == other.outlinePadding && style.equals(other.style);
    }
}
