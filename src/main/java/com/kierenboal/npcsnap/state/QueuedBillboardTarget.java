package com.kierenboal.npcsnap.state;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.targeting.BillboardTargetKey;

@RequiredArgsConstructor
public final class QueuedBillboardTarget
{
	public final BillboardTargetKey key;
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

