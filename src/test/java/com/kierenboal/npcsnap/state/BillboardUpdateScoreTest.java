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
		state.advance(1, 1, 1d, initial, 1);
		UpdateSnapshot changed = new UpdateSnapshot(100d, 2, 2, 99, 2, 2, true);
		double ordinary = UpdateScore.compute(false, false, true, true, true,
			state, changed, 100, 0);
		double resize = UpdateScore.compute(true, true, false, false, false,
			state, initial, 2, 100);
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
		double near = UpdateScore.compute(true, false, false, false, false,
			state, snapshot(100d), 10, 0);
		double far = UpdateScore.compute(true, false, false, false, false,
			state, snapshot(10_000d), 10, 0);
		double later = UpdateScore.compute(true, false, false, false, false,
			state, snapshot(100d), 10, 10);

		assertTrue(near > far);
		assertTrue(near > later);
	}

	@Test
	public void changedModelOutranksUnchangedAnimation()
	{
		UpdateState unchangedState = new UpdateState(1d);
		UpdateState changedState = new UpdateState(1d);
		UpdateSnapshot initial = snapshot(100d);
		unchangedState.observe(initial);
		changedState.observe(initial);

		double unchanged = UpdateScore.compute(true, false, false, false, false,
			unchangedState, initial, 10, 0);
		UpdateSnapshot changed = new UpdateSnapshot(100d, 1, 1, 99, 1, 1, false);
		double modelChanged = UpdateScore.compute(true, false, false, false, false,
			changedState, changed, 10, 0);

		assertTrue(modelChanged > unchanged);
	}

	private static double score(
		boolean cached,
		boolean ownerLocal,
		boolean ownerPriority,
		boolean spotAnimation,
		int queueIndex)
	{
		return UpdateScore.compute(
			cached, false, ownerLocal, ownerPriority, spotAnimation,
			new UpdateState(1d), snapshot(100d), 10, queueIndex);
	}

	private static UpdateSnapshot snapshot(double depth)
	{
		return new UpdateSnapshot(depth, 1, 1, 1, 1, 1, false);
	}
}
