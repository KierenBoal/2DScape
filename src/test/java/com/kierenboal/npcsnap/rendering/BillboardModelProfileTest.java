package com.kierenboal.npcsnap.rendering;

import net.runelite.api.Model;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BillboardModelProfileTest
{
	@Test
	public void shortModelsAreLowProfileAtAndBelowBoundary()
	{
		Model model = model(
			new float[] {-20, 20, 20, -20},
			new float[] {0, 0, -40, -40},
			new float[] {-20, -20, 20, 20});

		assertTrue(ModelBounds.isLowProfile(model, 0));
		assertTrue(ModelBounds.isLowProfile(model, 32));
		assertFalse(ModelBounds.isLowProfile(model, 33));
	}

	@Test
	public void broadFlatModelUsesAspectRatioRule()
	{
		Model model = model(
			new float[] {-100, 100, 100, -100},
			new float[] {0, 0, -1, -1},
			new float[] {-100, -100, 100, 100});

		assertTrue(ModelBounds.isLowProfile(model, 200));
	}

	@Test
	public void uprightSmallFootprintIsNotAspectFlat()
	{
		Model model = model(
			new float[] {-10, 10, 10, -10},
			new float[] {0, 0, -100, -100},
			new float[] {-10, -10, 10, 10});

		assertFalse(ModelBounds.isLowProfile(model, 100));
	}

	@Test
	public void paddedRuntimeVertexArraysRemainUsable()
	{
		Model model = proxy(Model.class,
			method("getVerticesCount", 4),
			method("getVerticesX", new float[] {-20, 20, 20, -20, Float.NaN}),
			method("getVerticesY", new float[] {0, 0, -100, -100, Float.NaN}),
			method("getVerticesZ", new float[] {-20, -20, 20, 20, Float.NaN}));

		assertFalse(ModelBounds.isLowProfile(model, 100));
		assertTrue(ModelBounds.measureActor(model, false).supportsVerticalPlane);
	}

	@Test
	public void missingOrInvalidGeometryFailsClosed()
	{
		assertFalse(ModelBounds.isLowProfile(null, 1));
		assertFalse(ModelBounds.isLowProfile(proxy(Model.class), 1));
		assertFalse(ModelBounds.isLowProfile(proxy(Model.class,
			method("getVerticesCount", 2),
			method("getVerticesX", new float[] {0, 1}),
			method("getVerticesY", new float[] {0}),
			method("getVerticesZ", new float[] {0, 1})), 1));
		assertFalse(ModelBounds.isLowProfile(proxy(Model.class,
			method("getVerticesCount", 1),
			method("getVerticesX", new float[] {Float.NaN}),
			method("getVerticesY", new float[] {0}),
			method("getVerticesZ", new float[] {0})), 1));
	}

	// Run with JUnitCore and -Xbatch without JaCoCo to exercise the original C2 crash path.
	@Test
	public void repeatedFlatModelMeasurementsSurviveCompilerWarmup()
	{
		float[] x = new float[256], y = new float[256], z = new float[256];
		for (int i = 0; i < x.length; i++)
		{
			x[i] = i % 97;
			y[i] = i % 3;
			z[i] = i % 71;
		}
		Model model = model(x, y, z);
		for (int i = 0; i < 12000; i++)
		{
			x[0] = i % 120;
			boolean measure = (i & 1) == 0;
			var profile = ModelBounds.measureActor(model, measure);
			assertTrue(profile.flat);
			assertFalse(profile.supportsVerticalPlane);
			if (measure)
			{
				org.junit.Assert.assertEquals(Math.max(96, x[0]), profile.bounds.width, 0);
			}
		}
	}

	private static Model model(float[] verticesX, float[] verticesY, float[] verticesZ)
	{
		return proxy(Model.class,
			method("getVerticesCount", verticesX.length),
			method("getVerticesX", verticesX),
			method("getVerticesY", verticesY),
			method("getVerticesZ", verticesZ));
	}
}
