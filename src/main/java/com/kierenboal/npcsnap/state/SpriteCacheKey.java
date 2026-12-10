package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.SpriteShadowType;
import com.kierenboal.npcsnap.rendering.ModelStateHash;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import lombok.EqualsAndHashCode;

@lombok.RequiredArgsConstructor
@EqualsAndHashCode
public final class SpriteCacheKey
{
	public final int animationId;
	public final int animationFrame;
	public final int poseAnimationId;
	public final int poseAnimationFrame;
	public final int relativeYaw;
	public final int relativePitch;
	public final int colorBands;
	public final int lightBoost;
	public final int outlinePadding;
	public final boolean highlightOutline;
	public final boolean shadowOutline;
	public final boolean solidOutline;
	public final SpriteShadowType shadowType;
	public final boolean highlightInline;
	public final boolean shadowInline;
	public final boolean solidInline;
	public final int outlineColor;
	public final int renderQuality;
	public final int modelStateHash;
	public final int textureStateHash;
	public final int animatedTextureOffsetStateHash;

	public static SpriteCacheKey create(
		RenderRequest request,
		NpcSnapConfig config,
		int outlinePadding,
		int colorBands,
		int renderQuality,
		int textureStateHash,
		int animatedTextureOffsetStateHash,
		int effectiveLightBoost)
	{
		return new SpriteCacheKey(
			request.animationId,
			request.animationFrame,
			request.poseAnimationId,
			request.poseAnimationFrame,
			request.relativeYaw,
			request.relativePitch,
			colorBands,
			effectiveLightBoost,
			outlinePadding,
			config.enableBillboardHighlightOutline(),
			config.enableBillboardShadowOutline(),
			config.enableBillboardSpriteOutline(),
			config.shadowType(),
			config.enableBillboardHighlightInline(),
			config.enableBillboardShadowInline(),
			config.enableBillboardSpriteInline(),
			config.billboardSpriteOutlineColor().getRGB(),
			renderQuality,
			ModelStateHash.hash(request.model),
			textureStateHash,
			animatedTextureOffsetStateHash);
	}

	public static SpriteCacheKey preview(
		RenderRequest request, NpcSnapConfig config, int outlinePadding,
		int renderQuality, int animatedTextureOffsetStateHash, int effectiveLightBoost)
	{
		return create(request, config, outlinePadding, config.billboardColorBands(),
			renderQuality, 0, animatedTextureOffsetStateHash, effectiveLightBoost);
	}

	public boolean matchesPreview(SpriteCacheKey preview)
	{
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

	boolean sameAppearance(SpriteCacheKey other)
	{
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
