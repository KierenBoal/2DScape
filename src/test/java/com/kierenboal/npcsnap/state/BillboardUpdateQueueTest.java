package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.targeting.TargetKey;
import com.kierenboal.npcsnap.targeting.TargetType;
import com.kierenboal.npcsnap.TestProxies;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Renderable;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BillboardUpdateQueueTest
{
	@Test
	public void frontBackInsertionIsOrderedAndDeduplicated()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey first = key();
		TargetKey second = key();

		queue.addLast(first);
		queue.addLast(first);
		queue.addFirst(second);

		assertEquals(2, queue.size());
		assertEquals(List.of(second, first), entries(queue));
		assertTrue(queue.contains(first));
	}

	@Test
	public void pollRemovesMembershipSoTargetCanBeRequeued()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey key = key();
		queue.addLast(key);

		assertEquals(key, queue.pollFirst());
		assertFalse(queue.contains(key));
		assertNull(queue.pollFirst());
		queue.addLast(key);
		assertEquals(1, queue.size());
	}

	@Test
	public void pruneReturnsRemovedKeysAndPreservesValidOrder()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey first = key();
		TargetKey removed = key();
		TargetKey last = key();
		queue.addLast(first);
		queue.addLast(removed);
		queue.addLast(last);

		assertEquals(List.of(removed), queue.prune(new HashSet<>(List.of(first, last))));
		assertEquals(List.of(first, last), entries(queue));
	}

	@Test
	public void replacementReordersEntriesAndScoresRemainAvailable()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey first = key();
		TargetKey second = key();
		queue.replaceWith(List.of(
			new QueuedTarget(second, 20d, 1),
			new QueuedTarget(first, 10d, 0)));
		queue.putDebugScore(first, 10d);
		queue.putDebugScore(second, 20d);

		assertEquals(List.of(second, first), entries(queue));
		assertEquals(20d, queue.debugScore(second), 0d);
		assertTrue(queue.hasDebugScores());
		assertEquals(Set.of(10d, 20d), new HashSet<>(queue.debugScores()));
	}

	@Test
	public void prioritizingAndRotatingKeepsQueueMembership()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey first = key();
		TargetKey second = key();
		queue.addLast(first);
		queue.addLast(second);
		queue.reorder(List.of(new QueuedTarget(second, 2d, 1), new QueuedTarget(first, 1d, 0)));

		assertEquals(second, queue.rotateFirst());
		queue.addLast(second);
		assertTrue(queue.contains(first));
		assertTrue(queue.contains(second));
		assertEquals(List.of(first, second), entries(queue));
	}

	@Test
	public void clearResetsQueueAndDebugState()
	{
		UpdateQueue queue = new UpdateQueue();
		TargetKey key = key();
		queue.addLast(key);
		queue.putDebugScore(key, 1d);

		queue.clear();

		assertTrue(queue.isEmpty());
		assertFalse(queue.contains(key));
		assertFalse(queue.hasDebugScores());
	}

	private static List<TargetKey> entries(UpdateQueue queue)
	{
		List<TargetKey> entries = new ArrayList<>();
		queue.forEach(entries::add);
		return entries;
	}

	private static TargetKey key()
	{
		return TargetKey.forRenderable(
			TargetType.PLAYER, TestProxies.proxy(Renderable.class), null, 0);
	}
}
