package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.targeting.TargetKey;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class UpdateQueue implements Iterable<TargetKey>
{
	private final Deque<TargetKey> entries = new ArrayDeque<>();
	private final Set<TargetKey> membership = new HashSet<>();
	private final Map<TargetKey, Double> debugScores = new HashMap<>();

	public void clear()
	{
		entries.clear();
		membership.clear();
		debugScores.clear();
	}

	public int size()
	{
		return entries.size();
	}

	public boolean isEmpty()
	{
		return entries.isEmpty();
	}

	public boolean contains(TargetKey key)
	{
		return membership.contains(key);
	}

	public TargetKey pollFirst()
	{
		TargetKey key = entries.pollFirst();
		if (key != null)
		{
			membership.remove(key);
		}
		return key;
	}

	public TargetKey rotateFirst()
	{
		TargetKey key = entries.pollFirst();
		if (key != null) entries.addLast(key);
		return key;
	}

	public void addLast(TargetKey key)
	{
		if (membership.add(key))
		{
			entries.addLast(key);
		}
	}

	public void addFirst(TargetKey key)
	{
		if (membership.add(key))
		{
			entries.addFirst(key);
		}
	}

	public List<TargetKey> prune(Set<TargetKey> validKeys)
	{
		List<TargetKey> removed = new ArrayList<>();
		Iterator<TargetKey> iterator = entries.iterator();
		while (iterator.hasNext())
		{
			TargetKey key = iterator.next();
			if (!validKeys.contains(key))
			{
				iterator.remove();
				membership.remove(key);
				debugScores.remove(key);
				removed.add(key);
			}
		}
		return removed;
	}

	public void replaceWith(List<QueuedTarget> prioritizedTargets)
	{
		entries.clear();
		membership.clear();
		for (QueuedTarget target : prioritizedTargets)
		{
			addLast(target.key);
		}
	}

	/** Applies a permutation of the current queue, leaving its membership intact. */
	public void reorder(List<QueuedTarget> prioritizedTargets)
	{
		entries.clear();
		for (QueuedTarget target : prioritizedTargets) entries.addLast(target.key);
	}

	public void putDebugScore(TargetKey key, double score)
	{
		debugScores.put(key, score);
	}

	public Double debugScore(TargetKey key)
	{
		return debugScores.get(key);
	}

	public Collection<Double> debugScores()
	{
		return debugScores.values();
	}

	public boolean hasDebugScores()
	{
		return !debugScores.isEmpty();
	}

	@Override
	public Iterator<TargetKey> iterator()
	{
		return entries.iterator();
	}
}
