package com.kierenboal.npcsnap.state;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class BillboardUpdateScoreTest
{
	@Test
	public void resizeOutranksOrdinaryStateChanges()
	{
		UpdateState state = new UpdateState(1d);
		UpdateSnapshot initial = snapshot(100d);
		state.observe(initial);
		state.advance(1, 1d, initial, 1);
		UpdateSnapshot changed = new UpdateSnapshot(100d, 2, 2, 99, 2, 2, true);
		double ordinary = state.score(false, false, true, true, true, changed, 100, 0);
		double resize = state.score(true, true, false, false, false, initial, 2, 100);
		assertTrue(resize > ordinary);
	}
	@Test
	public void uncachedTargetsOutrankOrdinaryCachedTargets()
	{
		double cached = score(true, false, false, false, 0);
		double uncached = score(false, false, false, false, 0);
		assertTrue(uncached > cached);
	}

	@Test
	public void ownerAndSpotAnimationBonusesAreAdditive()
	{
		double ordinary = score(true, false, false, false, 0);
		double owned = score(true, true, true, false, 0);
		double ownedSpotAnimation = score(true, true, true, true, 0);

		assertTrue(owned > ordinary);
		assertTrue(ownedSpotAnimation > owned);
	}

	@Test
	public void nearerAndEarlierQueueEntriesWinOtherwiseEqualTies()
	{
		UpdateState state = new UpdateState(1d);
		double near = state.score(true, false, false, false, false, snapshot(100d), 10, 0);
		double far = state.score(true, false, false, false, false, snapshot(10_000d), 10, 0);
		double later = state.score(true, false, false, false, false, snapshot(100d), 10, 10);

		assertTrue(near > far);
		assertTrue(near > later);
	}

	private static double score(
		boolean cached,
		boolean ownerLocal,
		boolean ownerPriority,
		boolean spotAnimation,
		int queueIndex)
	{
		return new UpdateState(1d).score(
			cached, false, ownerLocal, ownerPriority, spotAnimation, snapshot(100d), 10, queueIndex);
	}

	private static UpdateSnapshot snapshot(double depth)
	{
		return new UpdateSnapshot(depth, 1, 1, 1, 1, 1, false);
	}
}
