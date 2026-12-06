package com.kierenboal.npcsnap.targeting;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Actor;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;
import org.junit.Assert;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;

public class ObservedTileObjectBuilderTest
{
	@Test
	public void gameObjectBuildsSingleRenderablePartAtTileLocation()
	{
		Renderable renderable = proxy(Renderable.class);
		LocalPoint localPoint = new LocalPoint(128, 256);
		GameObject gameObject = proxy(
			GameObject.class,
			method("getRenderable", renderable),
			method("getLocalLocation", localPoint),
			method("getPlane", 2),
			method("getModelOrientation", 512),
			method("getZ", -417)
		);

		ObservedTileObject observed = ObservedTileObjectBuilder.build(gameObject);

		Assert.assertNotNull(observed);
		Assert.assertSame(gameObject, observed.tileObject);
		Assert.assertEquals(1, observed.parts.size());
		Assert.assertSame(renderable, observed.parts.get(0).renderable);
		Assert.assertEquals(localPoint, observed.parts.get(0).localPoint);
		Assert.assertEquals(2, observed.parts.get(0).plane);
		Assert.assertEquals(-417, observed.parts.get(0).worldHeight);
		Assert.assertEquals(512, observed.parts.get(0).modelOrientation);
	}

	@Test
	public void decorativeObjectAppliesPerRenderableOffsets()
	{
		Renderable first = proxy(Renderable.class);
		Renderable second = proxy(Renderable.class);
		DecorativeObject decorativeObject = proxy(
			DecorativeObject.class,
			method("getRenderable", first),
			method("getRenderable2", second),
			method("getLocalLocation", new LocalPoint(128, 256)),
			method("getPlane", 1),
			method("getZ", -288),
			method("getXOffset", 10),
			method("getYOffset", -20),
			method("getXOffset2", -30),
			method("getYOffset2", 40)
		);

		ObservedTileObject observed = ObservedTileObjectBuilder.build(decorativeObject);

		Assert.assertNotNull(observed);
		Assert.assertEquals(2, observed.parts.size());
		Assert.assertSame(first, observed.parts.get(0).renderable);
		Assert.assertEquals(new LocalPoint(138, 236), observed.parts.get(0).localPoint);
		Assert.assertSame(second, observed.parts.get(1).renderable);
		Assert.assertEquals(new LocalPoint(98, 296), observed.parts.get(1).localPoint);
		Assert.assertEquals(-288, observed.parts.get(0).worldHeight);
		Assert.assertEquals(-288, observed.parts.get(1).worldHeight);
	}

	@Test
	public void buildIgnoresDynamicSceneRenderablesOwnedByOtherPipelines()
	{
		Assert.assertNull(observedGameObject(proxy(Actor.class)));
		Assert.assertNull(observedGameObject(proxy(Projectile.class)));
		Assert.assertNull(observedGameObject(proxy(GraphicsObject.class)));
		Assert.assertNull(observedGameObject(proxy(TileItem.class)));
	}

	@Test
	public void reuseChecksPositionPlaneHeightAndOrientation()
	{
		AtomicReference<LocalPoint> position = new AtomicReference<>(new LocalPoint(128, 256));
		AtomicInteger plane = new AtomicInteger(1);
		AtomicInteger height = new AtomicInteger(-100);
		AtomicInteger orientation = new AtomicInteger(512);
		GameObject object = proxy(GameObject.class, method("getRenderable", proxy(Renderable.class)),
			methodSupplier("getLocalLocation", position::get), methodSupplier("getPlane", plane::get),
			methodSupplier("getZ", height::get), methodSupplier("getModelOrientation", orientation::get));

		ObservedTileObject original = ObservedTileObjectBuilder.build(object);
		position.set(new LocalPoint(128, 256));
		Assert.assertSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));

		position.set(new LocalPoint(128, 256, 5));
		Assert.assertNotSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));
		position.set(new LocalPoint(128, 272));
		Assert.assertNotSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));
		position.set(new LocalPoint(128, 256));

		plane.set(2);
		Assert.assertNotSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));
		plane.set(1);
		height.set(-110);
		Assert.assertNotSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));
		height.set(-100);
		orientation.set(768);
		ObservedTileObject turned = ObservedTileObjectBuilder.buildOrReuse(object, original);
		Assert.assertNotSame(original, turned);
		Assert.assertEquals(768, turned.parts.get(0).modelOrientation);
	}

	@Test
	public void reuseChecksRenderableIdentitiesAndDecorativeOffsets()
	{
		AtomicReference<Renderable> first = new AtomicReference<>(proxy(Renderable.class));
		Renderable second = proxy(Renderable.class);
		AtomicInteger offset = new AtomicInteger(12);
		DecorativeObject object = proxy(DecorativeObject.class,
			method("getLocalLocation", new LocalPoint(128, 256)), methodSupplier("getRenderable", first::get),
			method("getRenderable2", second), methodSupplier("getXOffset2", offset::get));

		ObservedTileObject original = ObservedTileObjectBuilder.build(object);
		Assert.assertSame(original, ObservedTileObjectBuilder.buildOrReuse(object, original));

		offset.set(24);
		ObservedTileObject moved = ObservedTileObjectBuilder.buildOrReuse(object, original);
		Assert.assertNotSame(original, moved);
		Assert.assertEquals(new LocalPoint(152, 256), moved.parts.get(1).localPoint);

		first.set(proxy(Renderable.class));
		ObservedTileObject replaced = ObservedTileObjectBuilder.buildOrReuse(object, moved);
		Assert.assertNotSame(moved, replaced);
		Assert.assertSame(first.get(), replaced.parts.get(0).renderable);

		first.set(null);
		ObservedTileObject secondOnly = ObservedTileObjectBuilder.buildOrReuse(object, replaced);
		Assert.assertEquals(1, secondOnly.parts.size());
		Assert.assertSame(second, secondOnly.parts.get(0).renderable);
		Assert.assertSame(secondOnly, ObservedTileObjectBuilder.buildOrReuse(object, secondOnly));
	}

	private static ObservedTileObject observedGameObject(Renderable renderable)
	{
		GameObject gameObject = proxy(
			GameObject.class,
			method("getRenderable", renderable),
			method("getLocalLocation", new LocalPoint(128, 256)),
			method("getPlane", 0)
		);
		return ObservedTileObjectBuilder.build(gameObject);
	}
}
