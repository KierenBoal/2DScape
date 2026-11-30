package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.TestProxies;

import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Renderable;
import net.runelite.api.WallObject;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.proxy;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BillboardSceneryOcclusionFilterTest
{
	@Test
	public void wallsAreAlwaysSceneryOccluders()
	{
		assertTrue(BillboardSceneryOcclusionFilter.isOccluder(proxy(WallObject.class)));
	}

	@Test
	public void tallGameObjectsAreSceneryOccluders()
	{
		Renderable renderable = proxy(Renderable.class, method("getModelHeight", BillboardSceneryOcclusionFilter.MIN_SCENERY_MODEL_HEIGHT));
		GameObject gameObject = proxy(GameObject.class, method("getRenderable", renderable));

		assertTrue(BillboardSceneryOcclusionFilter.isOccluder(gameObject));
	}

	@Test
	public void shortGameObjectsAreNotSceneryOccluders()
	{
		Renderable renderable = proxy(Renderable.class, method("getModelHeight", BillboardSceneryOcclusionFilter.MIN_SCENERY_MODEL_HEIGHT - 1));
		GameObject gameObject = proxy(GameObject.class, method("getRenderable", renderable));

		assertFalse(BillboardSceneryOcclusionFilter.isOccluder(gameObject));
	}

	@Test
	public void animatedObjectsRemainCandidatesWhenTheirCachedHeightIsUnset()
	{
		DynamicObject animated = proxy(DynamicObject.class,
			TestProxies.methodSupplier("getModel", () -> { throw new AssertionError("Filtering must not regenerate models"); }));
		assertTrue(BillboardSceneryOcclusionFilter.isOccluder(proxy(GameObject.class, method("getRenderable", animated))));
	}

	@Test
	public void decorativeAndGroundObjectsAreNotSceneryOccluders()
	{
		assertFalse(BillboardSceneryOcclusionFilter.isOccluder(proxy(DecorativeObject.class)));
		assertFalse(BillboardSceneryOcclusionFilter.isOccluder(proxy(GroundObject.class)));
	}

	@Test
	public void visibleDecorativeGeometryCanOcclude()
	{
		DecorativeObject decoration = proxy(DecorativeObject.class,
			method("getRenderable", proxy(Renderable.class)));
		assertTrue(BillboardSceneryOcclusionFilter.isOccluder(decoration));
	}
}
