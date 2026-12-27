package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.*;
import com.kierenboal.npcsnap.rendering.*;

@lombok.RequiredArgsConstructor
@lombok.EqualsAndHashCode
public final class SpriteCacheKey {
    public final int animationId, animationFrame, poseAnimationId, poseAnimationFrame;
    public final int relativeYaw, relativePitch, colorBands, lightBoost, outlinePadding;
    public final boolean highlightOutline, shadowOutline, solidOutline;
    public final SpriteShadowType shadowType;
    public final boolean highlightInline, shadowInline, solidInline;
    public final int outlineColor, renderQuality;
    public final int modelStateHash, textureStateHash, animatedTextureOffsetStateHash;

    public static SpriteCacheKey create(
        RenderRequest request, NpcSnapConfig config, int outlinePadding, int bands,
        int renderQuality, int textureStateHash, int animatedTextureOffsetStateHash,
        int effectiveLightBoost){
        return new SpriteCacheKey(
            request.animationId, request.animationFrame,
            request.poseAnimationId, request.poseAnimationFrame,
            request.relativeYaw, request.relativePitch,
            bands, effectiveLightBoost,
            outlinePadding, config.enableBillboardHighlightOutline(),
            config.enableBillboardShadowOutline(), config.enableBillboardSpriteOutline(),
            config.shadowType(), config.enableBillboardHighlightInline(),
            config.enableBillboardShadowInline(), config.enableBillboardSpriteInline(),
            config.billboardSpriteOutlineColor().getRGB(), renderQuality,
            ModelStateHash.hash(request.model), textureStateHash,
            animatedTextureOffsetStateHash);
    }

    public static SpriteCacheKey preview(
        RenderRequest request, NpcSnapConfig config, int outlinePadding,
        int renderQuality, int animatedTextureOffsetStateHash, int effectiveLightBoost){
        return create(request, config, outlinePadding, config.billboardColorBands(),
            renderQuality, 0, animatedTextureOffsetStateHash, effectiveLightBoost);
    }

    public boolean matchesPreview(SpriteCacheKey preview){
        return preview != null
            && animationId == preview.animationId
            && animationFrame == preview.animationFrame
            && poseAnimationId == preview.poseAnimationId
            && poseAnimationFrame == preview.poseAnimationFrame
            && relativeYaw == preview.relativeYaw
            && relativePitch == preview.relativePitch
            && sameAppearance(preview)
            && renderQuality == preview.renderQuality
            && modelStateHash == preview.modelStateHash
            && animatedTextureOffsetStateHash == preview.animatedTextureOffsetStateHash;
    }

    boolean sameAppearance(SpriteCacheKey other){
        return colorBands == other.colorBands
            && lightBoost == other.lightBoost
            && outlinePadding == other.outlinePadding
            && highlightOutline == other.highlightOutline
            && shadowOutline == other.shadowOutline
            && solidOutline == other.solidOutline
            && shadowType == other.shadowType
            && highlightInline == other.highlightInline
            && shadowInline == other.shadowInline
            && solidInline == other.solidInline
            && outlineColor == other.outlineColor;
    }
}
