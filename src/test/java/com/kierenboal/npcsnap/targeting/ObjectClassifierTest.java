package com.kierenboal.npcsnap.targeting;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Renderable;
import net.runelite.api.GameObject;
import net.runelite.api.coords.LocalPoint;
import org.junit.Assert;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.proxy;

public class ObjectClassifierTest
{
	@Test
	public void dynamicGroundObjectIsNotAnEffect()
	{
		DynamicObject dynamicObject = proxy(DynamicObject.class);
		ObjectObservation groundObject = observation(proxy(GroundObject.class), dynamicObject);

		Assert.assertEquals(ObjectClassification.UNKNOWN, ObjectClassifier.resolveObservedTileObjectType(groundObject));
	}

	@Test
	public void graphicsGroundObjectIsAnEffect()
	{
		GraphicsObject graphicsObject = proxy(GraphicsObject.class);
		ObjectObservation groundObject = observation(proxy(GroundObject.class), graphicsObject);

		Assert.assertEquals(ObjectClassification.EFFECT, ObjectClassifier.resolveObservedTileObjectType(groundObject));
	}

	@Test
	public void dynamicRenderableIsStillAnObject()
	{
		Renderable dynamicObject = proxy(DynamicObject.class);

		Assert.assertEquals(ObjectClassification.OBJECT, ObjectClassifier.resolveObservedTileObjectType(observation(proxy(GameObject.class), dynamicObject)));
	}

	private ObjectObservation observation(net.runelite.api.TileObject object, Renderable part)
	{
		return new ObjectObservation(object, List.of(new RenderablePart(part, new LocalPoint(128, 128), 0, 0)), ObjectClassification.UNKNOWN);
	}

	@Test
	public void observedDecorationKeepsItsLastKnownClassification()
	{
		GraphicsObject effect = proxy(GraphicsObject.class);
		DecorativeObject decoration = proxy(DecorativeObject.class);
		List<RenderablePart> parts = new ArrayList<>();
		parts.add(null);
		parts.add(new RenderablePart(effect, new LocalPoint(128, 128), 0, 0));
		ObjectObservation observed = new ObjectObservation(decoration, parts, ObjectClassification.UNKNOWN);
		Assert.assertEquals(ObjectClassification.EFFECT, ObjectClassifier.resolveObservedTileObjectType(observed));
		parts.clear();
		Assert.assertEquals(ObjectClassification.EFFECT, ObjectClassifier.resolveObservedTileObjectType(observed));
	}
}
