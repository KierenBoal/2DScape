package com.kierenboal.npcsnap.state;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.targeting.TargetKey;

@RequiredArgsConstructor
public final class QueuedTarget
{
	public final TargetKey key;
	private final double priorityScore;
	private final int queueIndex;

	public double getPriorityScore()
	{
		return priorityScore;
	}

	public int getQueueIndex()
	{
		return queueIndex;
	}
}

