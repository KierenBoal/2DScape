package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.RenderQuality;

public final class UpdateState
{
	public double qualityScale;
	private double nextEligibleGameCycle;
	private UpdateSnapshot captured;
	private double previousInterval;
	private int lastRedrawGameCycle;
	private UpdateSnapshot observed = UpdateSnapshot.empty();
	private UpdateSnapshot lastRedraw = UpdateSnapshot.empty();

	public UpdateState(double qualityScale)
	{
		this.qualityScale = qualityScale;
		this.nextEligibleGameCycle = Integer.MIN_VALUE;
		this.lastRedrawGameCycle = Integer.MIN_VALUE;

	}

	public boolean isReady(int gameCycle, boolean hasCachedBillboard)
	{
		return !hasCachedBillboard || gameCycle >= Math.ceil(nextEligibleGameCycle - 1e-9);
	}

	double changeScore(UpdateSnapshot snapshot)
	{
		if (snapshot == null) return 0;
		double score = 0;
		if (knownChanged(observed.modelStateHash, snapshot.modelStateHash)
			|| knownChanged(lastRedraw.modelStateHash, snapshot.modelStateHash))
		{
			score += 25_000;
		}
		if (knownChanged(observed.animationHash, snapshot.animationHash)
			|| knownChanged(lastRedraw.animationHash, snapshot.animationHash))
		{
			score += 12_000;
		}
		if (knownChanged(lastRedraw.viewHash, snapshot.viewHash))
		{
			score += 6_000;
		}
		if (snapshot.hasPosition() && observed.hasPosition() && observed.positionKey != snapshot.positionKey)
		{
			score += 1_200;
		}
		else if (knownChanged(observed.textureStateHash, snapshot.textureStateHash)
			|| knownChanged(lastRedraw.textureStateHash, snapshot.textureStateHash) || snapshot.animated)
		{
			score += 450;
		}
		return score;
	}

	private static boolean knownChanged(int previous, int current)
	{
		return previous != Integer.MIN_VALUE && previous != current;
	}

	public boolean hasCaptureException(UpdateSnapshot snapshot, int resizePercent)
	{
		return captured != null && snapshot != null
			&& (captured.animationIdentityHash != snapshot.animationIdentityHash
				|| captured.appearanceHash != snapshot.appearanceHash
				|| captured.viewHash != snapshot.viewHash
				|| (!snapshot.animated && captured.modelStateHash != snapshot.modelStateHash)
				|| resized(snapshot, resizePercent));
	}

	public boolean resized(UpdateSnapshot snapshot, int percent)
	{
		return captured != null && snapshot != null && snapshot.geometry != null
			&& snapshot.geometry.exceeds(captured.geometry, percent);
	}

	public void resetCadence()
	{
		nextEligibleGameCycle = Integer.MIN_VALUE;
	}

	public int cyclesSinceRedraw(int gameCycle)
	{
		if (lastRedrawGameCycle == Integer.MIN_VALUE)
		{
			return 64;
		}

		return Math.max(0, gameCycle - lastRedrawGameCycle);
	}

	public int overdueCycles(int gameCycle)
	{
		if (nextEligibleGameCycle == Integer.MIN_VALUE)
		{
			return cyclesSinceRedraw(gameCycle);
		}

		return Math.max(0, gameCycle - (int) Math.ceil(nextEligibleGameCycle - 1e-9));
	}

	public void observe(UpdateSnapshot snapshot)
	{
		if (snapshot == null)
		{
			return;
		}

		observed = snapshot;
	}

	public void defer(int gameCycle, int baseRefreshInterval)
	{
		nextEligibleGameCycle = gameCycle + Math.max(1, baseRefreshInterval);
	}

	public void advance(int gameCycle, int baseRefreshInterval, double fullQualityScale, UpdateSnapshot snapshot, double minimumAnimatedRedrawInterval)
	{
		double clampedFullQuality = RenderQuality.clamp(fullQualityScale);
		double clampedCurrentQuality = Math.max(RenderQuality.MIN_RENDER_QUALITY, Math.min(clampedFullQuality, qualityScale));
		double interval = snapshot != null && snapshot.animated ? Math.max(1d, minimumAnimatedRedrawInterval) : 1d;
		boolean reset = captured == null || previousInterval != interval || !isReady(gameCycle, true)
			|| hasCaptureException(snapshot, 0);
		if (reset || nextEligibleGameCycle == Integer.MIN_VALUE)
		{
			nextEligibleGameCycle = gameCycle + interval;
		}
		else
		{
			// Preserve the fractional phase, skip missed deadlines, and never catch up in bursts.
			nextEligibleGameCycle += (Math.floor((gameCycle - nextEligibleGameCycle) / interval) + 1) * interval;
		}
		nextEligibleGameCycle = Math.max(gameCycle + 1d, nextEligibleGameCycle);
		previousInterval = interval;
		captured = snapshot;
		qualityScale = Math.min(clampedFullQuality, clampedCurrentQuality * 2.0d);
		lastRedrawGameCycle = gameCycle;
		if (snapshot != null)
		{
			lastRedraw = snapshot;
		}
	}
}

