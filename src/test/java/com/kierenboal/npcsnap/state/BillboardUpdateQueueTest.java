package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.targeting.TargetKey;
import com.kierenboal.npcsnap.targeting.TargetType;
import com.kierenboal.npcsnap.TestProxies;

import java.util.Set;
import net.runelite.api.Renderable;
import org.junit.Test;

import static org.junit.Assert.*;

public class BillboardUpdateQueueTest
{
	private final UpdateQueue queue = new UpdateQueue();
	private final TargetKey first = key();
	private final TargetKey second = key();

	@Test
	public void rescoringDiscardsPreviousFrameWorkButKeepsCadence()
	{
		queue.addFirst(first, 1);
		UpdateState state = queue.get(first).state;
		queue.prioritize((entry, index) ->
		{
			entry.snapshot = UpdateSnapshot.forDepth(20);
			entry.plan = new FrameUpdatePlan(1, state, entry.snapshot, 10, 1, 1, false);
		}, false);

		queue.prioritize((entry, index) ->
		{
			assertSame(state, entry.state);
			assertNull(entry.plan);
			assertNull(entry.snapshot);
			entry.snapshot = UpdateSnapshot.forDepth(30);
		}, false);
		assertEquals(30, queue.get(first).snapshot.depth, 0);
	}

	@Test
	public void duplicateCandidatesKeepFirstPositionAndLastQuality()
	{
		queue.addFirst(first, 1);
		queue.addFirst(second, 1);
		queue.addFirst(first, 0.5);
		assertEquals(2, queue.size());
		assertSame(second, queue.rotateFirst().key);
		assertEquals(0.5, queue.rotateFirst().state.qualityScale, 0);
	}

	@Test
	public void rotationPreservesStateAndBreaksTies()
	{
		queue.addFirst(first, 1);
		queue.addFirst(second, 1);
		UpdateQueue.Entry entry = queue.rotateFirst();
		queue.prioritize((target, index) -> target.score = 1, false);
		assertSame(first, queue.rotateFirst().key);
		assertSame(entry, queue.rotateFirst());
		assertSame(entry, queue.get(second));
	}

	@Test
	public void pruneDropsStateAndKeepsSurvivingOrder()
	{
		TargetKey removed = key();
		queue.addFirst(second, 1);
		queue.addFirst(removed, 1);
		queue.addFirst(first, 1);
		UpdateState old = queue.get(removed).state;
		queue.prune(Set.of(first, second));
		assertNull(queue.get(removed));
		assertSame(first, queue.rotateFirst().key);
		assertSame(second, queue.rotateFirst().key);
		queue.addFirst(removed, 1);
		assertNotSame(old, queue.rotateFirst().state);
	}

	@Test
	public void currentIndexDeterminesScoreBeforeDescendingSort()
	{
		queue.addFirst(first, 1);
		queue.addFirst(second, 1);
		queue.prioritize((entry, index) -> entry.score = index, false);
		assertSame(first, queue.rotateFirst().key);
		assertEquals(1, queue.get(first).score, 0);
	}

	@Test
	public void debugRangeTracksOnlyCurrentScores()
	{
		queue.addFirst(first, 1);
		queue.addFirst(second, 1);
		queue.prioritize((entry, index) -> entry.score = index * 30 - 10, true);
		assertEquals(-10, queue.minScore, 0);
		assertEquals(20, queue.maxScore, 0);
		queue.prune(Set.of(first));
		queue.prioritize((entry, index) -> entry.score = 5, true);
		assertEquals(5, queue.minScore, 0);
		assertEquals(5, queue.maxScore, 0);
	}

	private static TargetKey key()
	{
		return TargetKey.forRenderable(
			TargetType.PLAYER, TestProxies.proxy(Renderable.class), null, 0);
	}
}
