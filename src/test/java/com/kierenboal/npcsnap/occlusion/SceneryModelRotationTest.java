package com.kierenboal.npcsnap.occlusion;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SceneryModelRotationTest
{
	@Test
	public void rotatesObjectVertexAtQuarterTurn()
	{
		assertEquals(0f, SceneryModelRotation.x(512, 100f, 0f), 0.01f);
		assertEquals(-100f, SceneryModelRotation.z(512, 100f, 0f), 0.01f);
	}

	@Test
	public void wrapsModelOrientation()
	{
		assertEquals(SceneryModelRotation.x(512, 40f, 60f),
			SceneryModelRotation.x(2560, 40f, 60f), 0.001f);
	}
	@Test
	public void gpuStaticVerticesTruncateBeforeFixedPointRotation()
	{
		assertEquals(100, SceneryModelRotation.gpuStaticX(0, 100.9f, -2.9f));
		assertEquals(-2, SceneryModelRotation.gpuStaticZ(0, 100.9f, -2.9f));
		assertEquals(-2, SceneryModelRotation.gpuStaticX(512, 100.9f, -2.9f));
		assertEquals(-100, SceneryModelRotation.gpuStaticZ(512, 100.9f, -2.9f));
		assertEquals(-1, SceneryModelRotation.gpuStaticX(256, -1.9f, 0));
	}

}
