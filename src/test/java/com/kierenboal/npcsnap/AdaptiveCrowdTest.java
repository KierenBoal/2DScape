package com.kierenboal.npcsnap;

import org.junit.Test;
import static org.junit.Assert.*;

public class AdaptiveCrowdTest
{
	@Test
	public void busyCrowdHoldsDistantModelsAndServicesEveryActor()
	{
		try (ActorCrowdRenderBenchmark.Fixture fixture = new ActorCrowdRenderBenchmark.Fixture(48, false, false))
		{
			fixture.clockStep = 7_000_000L;
			for (int cycle = 0; cycle < 65; cycle++) fixture.frame(cycle);
			int[] lastRead = fixture.reads.clone();
			int[] age = new int[lastRead.length];
			int holds = 0;
			for (int cycle = 65; cycle < 175; cycle++)
			{
				fixture.frame(cycle);
				assertTrue(fixture.reads[0] > lastRead[0]);
				for (int i = 0; i < lastRead.length; i++)
				{
					age[i] = fixture.reads[i] == lastRead[i] ? age[i] + 1 : 0;
					if (age[i] > 0) holds++;
					assertTrue("actor " + i + " waited " + age[i], age[i] <= 50);
				}
				lastRead = fixture.reads.clone();
			}
			assertTrue(holds > 2000);
			fixture.interactWith(47);
			for (int cycle = 175; cycle < 179; cycle++)
			{
				int before = fixture.reads[47];
				fixture.frame(cycle);
				assertTrue("interaction target must be on ordinary cadence", fixture.reads[47] > before);
			}
			lastRead = fixture.reads.clone();
			fixture.adaptiveEnabled = false;
			fixture.frame(179);
			for (int i = 0; i < lastRead.length; i++) assertTrue(fixture.reads[i] > lastRead[i]);
			fixture.adaptiveEnabled = true;
			fixture.leaveCrowd();
			lastRead = fixture.reads.clone();
			fixture.frame(180);
			for (int i = 0; i < 4; i++) assertTrue(fixture.reads[i] > lastRead[i]);
		}
	}
}
