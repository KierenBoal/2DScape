package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

public final class BillboardPaintOrder
{
	public static final long NO_PRIORITY_GROUP = Long.MIN_VALUE;

	private BillboardPaintOrder()
	{
	}

	public static <T> List<T> sort(List<Entry<T>> entries)
	{
		if (entries.isEmpty())
		{
			return new ArrayList<>();
		}

		int size = entries.size();
		int[] parent = new int[size];
		List<List<Entry<T>>> groupEntriesByRoot = new ArrayList<>(size);
		for (int i = 0; i < size; i++)
		{
			parent[i] = i;
			groupEntriesByRoot.add(null);
		}

		for (int i = 0; i < size; i++)
		{
			Rectangle left = entries.get(i).bounds;
			if (left == null)
			{
				continue;
			}

			for (int j = i + 1; j < size; j++)
			{
				Rectangle right = entries.get(j).bounds;
				if (right != null && left.intersects(right))
				{
					union(parent, i, j);
				}
			}
		}

		for (int i = 0; i < size; i++)
		{
			int root = find(parent, i);
			List<Entry<T>> groupEntries = groupEntriesByRoot.get(root);
			if (groupEntries == null)
			{
				groupEntries = new ArrayList<>();
				groupEntriesByRoot.set(root, groupEntries);
			}
			groupEntries.add(entries.get(i));
		}

		List<Group<T>> groups = new ArrayList<>();
		for (List<Entry<T>> groupEntries : groupEntriesByRoot)
		{
			if (groupEntries != null)
			{
				groups.add(Group.of(sortWithinGroup(groupEntries)));
			}
		}

		groups.sort(Comparator
			.comparingDouble(Group<T>::getDepth).reversed()
			.thenComparingInt(Group::getTopY)
			.thenComparingLong(Group::getStableOrder));

		List<T> ordered = new ArrayList<>(size);
		for (Group<T> group : groups)
		{
			for (Entry<T> entry : group.entries)
			{
				ordered.add(entry.value);
			}
		}

		return ordered;
	}

	private static <T> List<Entry<T>> sortWithinGroup(List<Entry<T>> entries)
	{
		if (entries.size() < 2)
		{
			return entries;
		}

		List<Entry<T>> projectiles = new ArrayList<>();
		entries.removeIf(entry ->
		{
			if (!entry.depthFirst)
			{
				return false;
			}
			projectiles.add(entry);
			return true;
		});
		entries.sort(BillboardPaintOrder::compareByScreenBottom);
		applyTilePriorities(entries);
		return projectiles.isEmpty() ? entries : insertProjectilesByDepth(entries, projectiles);
	}

	private static <T> void applyTilePriorities(List<Entry<T>> entries)
	{
		// A group of only players and NPCs needs no tile buckets.
		int firstDifferentPriority = 1;
		while (firstDifferentPriority < entries.size()
			&& entries.get(firstDifferentPriority).renderPriority == entries.get(0).renderPriority)
		{
			firstDifferentPriority++;
		}
		if (firstDifferentPriority >= entries.size())
		{
			return;
		}

		Map<Long, List<Entry<T>>> byTile = new HashMap<>();
		for (Entry<T> entry : entries)
		{
			if (entry.priorityGroup != NO_PRIORITY_GROUP)
			{
				byTile.computeIfAbsent(entry.priorityGroup, tile -> new ArrayList<>()).add(entry);
			}
		}
		for (List<Entry<T>> tileEntries : byTile.values())
		{
			tileEntries.sort(Comparator.comparingInt(entry -> entry.renderPriority));
		}
		// Refill each tile's positions in reverse so removing from its list stays constant time.
		for (int i = entries.size() - 1; i >= 0; i--)
		{
			List<Entry<T>> tileEntries = byTile.get(entries.get(i).priorityGroup);
			if (tileEntries != null)
			{
				entries.set(i, tileEntries.remove(tileEntries.size() - 1));
			}
		}
	}

	private static <T> List<Entry<T>> insertProjectilesByDepth(List<Entry<T>> entries, List<Entry<T>> projectiles)
	{
		projectiles.sort(BillboardPaintOrder::compareByDepth);
		List<Entry<T>> ordered = new ArrayList<>(entries.size() + projectiles.size());
		int next = 0;
		for (Entry<T> projectile : projectiles)
		{
			// Keep the established sprite order. Choose the slot with the fewest depth conflicts,
			// preferring the foreground when two slots fit equally well.
			int slot = next;
			int conflictsChange = 0;
			int bestChange = 0;
			for (int i = next; i < entries.size(); i++)
			{
				conflictsChange += compareByDepth(entries.get(i), projectile) <= 0 ? -1 : 1;
				if (conflictsChange <= bestChange)
				{
					bestChange = conflictsChange;
					slot = i + 1;
				}
			}
			while (next < slot)
			{
				ordered.add(entries.get(next++));
			}
			ordered.add(projectile);
		}
		ordered.addAll(entries.subList(next, entries.size()));
		return ordered;
	}

	private static int compareByDepth(Entry<?> left, Entry<?> right)
	{
		int byDepth = Double.compare(right.depth, left.depth);
		return byDepth != 0 ? byDepth : compareByScreenBottom(left, right);
	}

	private static int compareByScreenBottom(Entry<?> left, Entry<?> right)
	{
		int byBottom = Integer.compare(left.screenBottomY, right.screenBottomY);
		if (byBottom != 0)
		{
			return byBottom;
		}

		int byDepth = Double.compare(right.depth, left.depth);
		if (byDepth != 0)
		{
			return byDepth;
		}

		return Long.compare(left.stableOrder, right.stableOrder);
	}

	private static int find(int[] parent, int index)
	{
		int root = index;
		while (parent[root] != root)
		{
			root = parent[root];
		}

		while (parent[index] != index)
		{
			int next = parent[index];
			parent[index] = root;
			index = next;
		}

		return root;
	}

	private static void union(int[] parent, int left, int right)
	{
		int leftRoot = find(parent, left);
		int rightRoot = find(parent, right);
		if (leftRoot != rightRoot)
		{
			parent[rightRoot] = leftRoot;
		}
	}

	@RequiredArgsConstructor
	public static final class Entry<T>
	{
		private final T value;
		private final Rectangle bounds;
		private final int renderPriority;
		private final long priorityGroup;
		private final int screenBottomY;
		private final double depth;
		private final boolean depthFirst;
		private final long stableOrder;

		public Entry(T value, Rectangle bounds, int renderPriority, long priorityGroup, int screenBottomY, double depth, long stableOrder)
		{
			this(value, bounds, renderPriority, priorityGroup, screenBottomY, depth, false, stableOrder);
		}

	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class Group<T>
	{
		private final List<Entry<T>> entries;
		private final double depth;
		private final int topY;
		private final long stableOrder;

		private static <T> Group<T> of(List<Entry<T>> entries)
		{
			double maxDepth = Double.NEGATIVE_INFINITY;
			int minTopY = Integer.MAX_VALUE;
			long minStableOrder = Long.MAX_VALUE;
			for (Entry<T> entry : entries)
			{
				maxDepth = Math.max(maxDepth, entry.depth);
				minTopY = Math.min(minTopY, entry.bounds != null ? entry.bounds.y : entry.screenBottomY);
				minStableOrder = Math.min(minStableOrder, entry.stableOrder);
			}

			return new Group<>(entries, maxDepth, minTopY, minStableOrder);
		}

		private double getDepth()
		{
			return depth;
		}

		private int getTopY()
		{
			return topY;
		}

		private long getStableOrder()
		{
			return stableOrder;
		}
	}
}
