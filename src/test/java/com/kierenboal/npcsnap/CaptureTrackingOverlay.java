package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.state.CachedBillboard;
import java.util.IdentityHashMap;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Client;

/** Tracks the live and displayed frames only for tests that inspect capture cadence. */
class CaptureTrackingOverlay extends NpcBillboardOverlay
{
	static final class Frames
	{
		final int animationFrame;
		final int forcedAnimationFrame;

		Frames(int live, int displayed)
		{
			animationFrame = live;
			forcedAnimationFrame = displayed;
		}
	}

	final Map<Actor, Frames> frames = new IdentityHashMap<>();
	CachedBillboard lastBody;
	CachedBillboard lastAttachment;
	boolean tracking = true;

	CaptureTrackingOverlay(Client client, NpcSnapConfig config, NpcSnapDebug debug)
	{
		super(client, null, config, debug, null, null);
	}

	@Override
	RenderResult drawCachedBillboard(RenderRequest request, CachedBillboard cached, long touchMillis,
		DrawGeometry geometry)
	{
		if (tracking && cached != null && request.renderable instanceof Actor)
		{
			lastBody = cached;
			frames.put((Actor) request.renderable, new Frames(request.animationFrame, cached.key.animationFrame));
		}
		if (tracking && cached != null && request.attachmentOwner != null) lastAttachment = cached;
		return super.drawCachedBillboard(request, cached, touchMillis, geometry);
	}
}
