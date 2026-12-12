package com.kierenboal.npcsnap.targeting;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.kierenboal.npcsnap.NpcSnapConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Renderable;
import net.runelite.api.WallObject;
import net.runelite.api.coords.LocalPoint;
import org.junit.Assert;
import org.junit.Test;

import static com.kierenboal.npcsnap.TestProxies.method;
import static com.kierenboal.npcsnap.TestProxies.methodSupplier;
import static com.kierenboal.npcsnap.TestProxies.proxy;

public class ObjectClassifierTest
{
	@Test
	public void dynamicGroundObjectIsNotAnEffect()
	{
		DynamicObject dynamicObject = proxy(DynamicObject.class);
		GroundObject groundObject = proxy(GroundObject.class, method("getRenderable", dynamicObject));

		Assert.assertEquals(ObjectClassification.UNKNOWN, ObjectClassifier.classifyTileObject(groundObject, null));
	}

	@Test
	public void graphicsGroundObjectIsAnEffect()
	{
		GraphicsObject graphicsObject = proxy(GraphicsObject.class);
		GroundObject groundObject = proxy(GroundObject.class, method("getRenderable", graphicsObject));

		Assert.assertEquals(ObjectClassification.EFFECT, ObjectClassifier.classifyTileObject(groundObject, null));
	}

	@Test
	public void dynamicRenderableIsStillAnObject()
	{
		Renderable dynamicObject = proxy(DynamicObject.class);

		Assert.assertEquals(ObjectClassification.OBJECT, ObjectClassifier.classifyDecision(dynamicObject, null).classification);
	}

	@Test
	public void rawWallChecksBothPartsInOrderAndStopsAtTheFirstEffect()
	{
		GraphicsObject effect = proxy(GraphicsObject.class);
		AtomicInteger secondReads = new AtomicInteger();
		for (Renderable first : new Renderable[] {null, effect})
		{
			WallObject wall = proxy(WallObject.class, method("getRenderable1", first),
				methodSupplier("getRenderable2", () -> { secondReads.incrementAndGet(); return effect; }));
			ObjectClassifier.ClassificationDecision decision = ObjectClassifier.classifyTileObjectDecision(wall, null);
			Assert.assertEquals(ObjectClassification.EFFECT, decision.classification);
			Assert.assertEquals("tileObject instanceof WallObject && hasEffectLikeRenderable", decision.reason);
		}
		Assert.assertEquals(1, secondReads.get());
	}

	@Test
	public void observedDecorationLogsChangesAndKeepsItsLastKnownClassification()
	{
		GraphicsObject effect = proxy(GraphicsObject.class);
		DecorativeObject decoration = proxy(DecorativeObject.class, method("getRenderable", effect));
		Assert.assertEquals(ObjectClassification.UNKNOWN, ObjectClassifier.classifyTileObject(decoration, null));
		List<RenderablePart> parts = new ArrayList<>();
		parts.add(null);
		parts.add(new RenderablePart(effect, new LocalPoint(128, 128), 0, 0));
		ObjectObservation observed = new ObjectObservation(decoration, parts, ObjectClassification.UNKNOWN);
		LoggerContext context = new LoggerContext();
		context.start();
		try
		{
			Logger logger = context.getLogger(getClass().getName());
			logger.setLevel(Level.DEBUG);
			ListAppender<ILoggingEvent> messages = new ListAppender<>();
			messages.start();
			logger.addAppender(messages);
			ClassificationDebug debug = new ClassificationDebug(proxy(Client.class), new NpcSnapConfig()
			{
				@Override public boolean debugLogClassifications() { return true; }
			}, logger);

			Assert.assertEquals(ObjectClassification.EFFECT, debug.resolveObservedTileObjectType(observed));
			Assert.assertEquals(ObjectClassification.EFFECT, debug.resolveObservedTileObjectType(observed));
			Assert.assertEquals(1, messages.list.size());
			Assert.assertTrue(messages.list.get(0).getFormattedMessage().contains("observed DecorativeObject has effect-like part"));

			parts.clear();
			Assert.assertEquals(ObjectClassification.EFFECT, debug.resolveObservedTileObjectType(observed));
			Assert.assertEquals(ObjectClassification.EFFECT, debug.resolveObservedTileObjectType(observed));
			Assert.assertEquals(2, messages.list.size());
			Assert.assertTrue(messages.list.get(1).getFormattedMessage().contains("observed DecorativeObject has no effect-like part"));
		}
		finally
		{
			context.stop();
		}
	}
}
