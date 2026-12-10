package com.kierenboal.npcsnap.state;

import java.awt.Rectangle;
import java.util.Collection;
import java.util.EnumSet;
import java.util.StringJoiner;

/** Independent causes of a dirty sprite, carried from its update plan to debug drawing. */
public enum RedrawReason
{
	INITIAL_DRAW("Initial sprite"),
	CAPTURE_STATE_CHANGE("Capture identity/appearance/view change"),
	FRAME_COUNT("Frame count"),
	ACTOR_RESIZE("Model/hull size change"),
	ANIMATION_CHANGE("Animation change"),
	VIEW_CHANGE("View angle change"),
	MODEL_CHANGE("Model change"),
	TEXTURE_CHANGE("Texture change"),
	QUALITY_CHANGE("Quality change"),
	APPEARANCE_CHANGE("Appearance change"),
	BOUNDS_CHANGE("Sprite bounds change"),
	CACHE_EXPIRY("Cache expiry");

	private final String label;

	RedrawReason(String label)
	{
		this.label = label;
	}

	public static String format(Collection<RedrawReason> reasons)
	{
		StringJoiner labels = new StringJoiner(", ");
		for (RedrawReason reason : reasons)
		{
			labels.add(reason.label);
		}
		return labels.toString();
	}

	public static EnumSet<RedrawReason> cacheChanges(CachedBillboard displayed, SpriteCacheKey current,
		Rectangle imageBounds, long nowMillis)
	{
		EnumSet<RedrawReason> reasons = EnumSet.noneOf(RedrawReason.class);
		if (displayed == null)
		{
			reasons.add(INITIAL_DRAW);
			return reasons;
		}
		SpriteCacheKey previous = displayed.key;
		if (previous.animationFrame != current.animationFrame || previous.poseAnimationFrame != current.poseAnimationFrame)
		{
			reasons.add(FRAME_COUNT);
		}
		if (previous.animationId != current.animationId || previous.poseAnimationId != current.poseAnimationId)
		{
			reasons.add(ANIMATION_CHANGE);
		}
		if (previous.relativeYaw != current.relativeYaw || previous.relativePitch != current.relativePitch)
		{
			reasons.add(VIEW_CHANGE);
		}
		if (previous.modelStateHash != current.modelStateHash)
		{
			reasons.add(MODEL_CHANGE);
		}
		if (previous.textureStateHash != current.textureStateHash
			|| previous.animatedTextureOffsetStateHash != current.animatedTextureOffsetStateHash)
		{
			reasons.add(TEXTURE_CHANGE);
		}
		if (previous.renderQuality != current.renderQuality)
		{
			reasons.add(QUALITY_CHANGE);
		}
		if (!previous.sameAppearance(current))
		{
			reasons.add(APPEARANCE_CHANGE);
		}
		if (!displayed.bounds.equals(imageBounds))
		{
			reasons.add(BOUNDS_CHANGE);
		}
		if (displayed.isRedrawExpired(nowMillis))
		{
			reasons.add(CACHE_EXPIRY);
		}
		return reasons;
	}
}
