package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.targeting.RenderablePart;
import com.kierenboal.npcsnap.TestProxies;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.Animation;
import net.runelite.api.DynamicObject;
import org.junit.Test;

public class BillboardUpdateModelsTest
{
	@Test
	public void objectCadenceRequiresAnActiveAnimationAndAnEnabledLimit()
	{
		RenderablePart animated = new RenderablePart(TestProxies.proxy(DynamicObject.class,
			TestProxies.method("getAnimation", TestProxies.proxy(Animation.class))), null, 0, Integer.MIN_VALUE);
		RenderablePart idle = new RenderablePart(TestProxies.proxy(DynamicObject.class), null, 0, Integer.MIN_VALUE);
		RenderablePart stationary = new RenderablePart(renderable(), null, 0, Integer.MIN_VALUE);
		assertTrue(UpdateScheduler.usesTileObjectAnimationCadence(Arrays.asList(stationary, animated), true));
		assertFalse(UpdateScheduler.usesTileObjectAnimationCadence(Arrays.asList(stationary, animated), false));
		assertFalse(UpdateScheduler.usesTileObjectAnimationCadence(Arrays.asList(stationary, idle), true));
		assertFalse(UpdateScheduler.usesTileObjectAnimationCadence(null, true));
	}

	@Test
	public void detectsModelChangesIndependentlyFromAnimation()
	{
		UpdateState state = new UpdateState(1.0d);
		state.observe(snapshot(100L, 10, 20, 30, 40));

		UpdateSnapshot modelChanged = new UpdateSnapshot(100d, 100L, 10, 21, 30, 40, false);

		assertEquals(25_000d, state.changeScore(modelChanged), 0d);
	}

	@Test
	public void detectsAnimationChangesIndependentlyFromModel()
	{
		UpdateState state = new UpdateState(1.0d);
		state.observe(snapshot(100L, 10, 20, 30, 40));

		UpdateSnapshot animationChanged = new UpdateSnapshot(100d, 100L, 11, 20, 30, 40, false);

		assertEquals(12_000d, state.changeScore(animationChanged), 0d);
	}

	@Test
	public void detectsViewChangesIndependentlyFromModelAndAnimation()
	{
		UpdateState state = new UpdateState(1.0d);
		state.advance(0, 1.0d, snapshot(100L, 10, 20, 30, 40), 1);

		UpdateSnapshot viewChanged = new UpdateSnapshot(100d, 100L, 10, 20, 30, 41, false);

		assertEquals(6_000d, state.changeScore(viewChanged), 0d);
	}

	@Test
	public void modelChangeScoresAboveAnimationChange()
	{
		UpdateState modelState = observedState(snapshot(100L, 10, 20, 30, 40));
		UpdateState animationState = observedState(snapshot(100L, 10, 20, 30, 40));

		double modelScore = modelState.changeScore(snapshot(100L, 10, 21, 30, 40));
		double animationScore = animationState.changeScore(snapshot(100L, 11, 20, 30, 40));

		assertTrue(modelScore > animationScore);
	}

	@Test
	public void animationChangeScoresAboveMovement()
	{
		UpdateState animationState = observedState(snapshot(100L, 10, 20, 30, 40));
		UpdateState movementState = observedState(snapshot(100L, 10, 20, 30, 40));

		double animationScore = animationState.changeScore(snapshot(100L, 11, 20, 30, 40));
		double movementScore = movementState.changeScore(snapshot(101L, 10, 20, 30, 40));

		assertTrue(animationScore > movementScore);
	}

	@Test
	public void viewChangeReceivesPriorityBump()
	{
		UpdateState state = new UpdateState(1.0d);
		state.advance(0, 1.0d, snapshot(100L, 10, 20, 30, 40), 1);

		double score = state.changeScore(snapshot(100L, 10, 20, 30, 41));

		assertTrue(score >= 6_000.0d);
	}

	@Test
	public void modelPriorityPersistsUntilRedraw()
	{
		UpdateState state = new UpdateState(1.0d);
		state.advance(0, 1.0d, snapshot(100L, 10, 20, 30, 40), 1);
		UpdateSnapshot changed = snapshot(100L, 10, 21, 30, 40);
		state.observe(changed);

		double score = state.changeScore(changed);

		assertTrue(score >= 25_000.0d);
	}

	@Test
	public void animationPriorityPersistsUntilRedraw()
	{
		UpdateState state = new UpdateState(1.0d);
		state.advance(0, 1.0d, snapshot(100L, 10, 20, 30, 40), 1);
		UpdateSnapshot changed = snapshot(100L, 11, 20, 30, 40);
		state.observe(changed);

		double score = state.changeScore(changed);

		assertTrue(score >= 12_000.0d);
	}

	@Test
	public void movementTakesPriorityOverTextureChanges()
	{
		UpdateState state = observedState(snapshot(100L, 10, 20, 30, 40));
		assertEquals(450d, state.changeScore(new UpdateSnapshot(100d, 100L, 10, 20, 31, 40, false)), 0d);
		assertEquals(1_200d, state.changeScore(new UpdateSnapshot(100d, 101L, 10, 20, 31, 40, false)), 0d);
	}

	@Test
	public void queuedPlanDoesNotAdvanceStateBeforeSuccessfulRender()
	{
		UpdateState state = new UpdateState(0.5d);
		new FrameUpdatePlan(0.5d, state, snapshot(100L, 10, 20, 30, 40), 10, 1.0d, 1, false);

		assertEquals(64, state.cyclesSinceRedraw(20));
		assertTrue(state.isReady(10, true));
	}

	@Test
	public void successfulRenderPlanAdvancesState()
	{
		UpdateState state = new UpdateState(0.5d);
		FrameUpdatePlan plan = new FrameUpdatePlan(0.5d, state, snapshot(100L, 10, 20, 30, 40), 10, 1.0d, 1, false);

		plan.markRedrawSucceeded();

		assertEquals(0, state.cyclesSinceRedraw(10));
		assertFalse(state.isReady(10, true));
		assertTrue(state.isReady(11, true));
	}

	@Test
	public void captureWithoutCadenceIsNotAnimated()
	{
		UpdateSnapshot snapshot = UpdateSnapshot.forCapture(request(-1, -1, -1, -1, -1), 100.0d, 0, 0, false, false);

		assertFalse(snapshot.animated);
		assertFalse(UpdateSnapshot.forCapture(request(7, 3, -1, -1, 3), 100, 123, 0, false, false).animated);
	}

	@Test
	public void captureUsesSchedulerCadenceRegardlessOfAnimationSource()
	{
		RenderRequest first = request(7, 1, -1, -1, -1);
		UpdateSnapshot animated = UpdateSnapshot.forCapture(first, 100, 0, 0, true, false);
		UpdateSnapshot next = UpdateSnapshot.forCapture(request(7, 2, -1, -1, -1), 100, 0, 0, true, false);
		assertTrue(animated.animated);
		assertEquals(animated.animationIdentityHash, next.animationIdentityHash);
		assertNotEquals(animated.animationHash, next.animationHash);
		assertTrue(UpdateSnapshot.forCapture(request(-1, -1, -1, -1, 3), 100.0d, 123, 0, true, false).animated);
	}

	@Test
	public void cachedTargetsSeedAtFullQuality()
	{
		assertEquals(0.8d, UpdateScheduler.initialQualityScale(true, 0.8d, 2, 1), 0.00001d);
		assertEquals(0.2d, UpdateScheduler.initialQualityScale(false, 0.8d, 2, 1), 0.00001d);
	}

	@Test
	public void tileObjectRequiresAllRenderablePartsCached()
	{
		Renderable first = renderable();
		Renderable second = renderable();
		Set<Renderable> cached = new HashSet<>(Arrays.asList(first, second));

		assertTrue(UpdateScheduler.allTileObjectPartsCached(
			Arrays.asList(new RenderablePart(first, null, 0, Integer.MIN_VALUE), new RenderablePart(second, null, 0, Integer.MIN_VALUE)),
			cached::contains));

		cached.remove(second);
		assertFalse(UpdateScheduler.allTileObjectPartsCached(
			Arrays.asList(new RenderablePart(first, null, 0, Integer.MIN_VALUE), new RenderablePart(second, null, 0, Integer.MIN_VALUE)),
			cached::contains));
	}

	private static UpdateState observedState(UpdateSnapshot snapshot)
	{
		UpdateState state = new UpdateState(1.0d);
		state.observe(snapshot);
		return state;
	}

	private static UpdateSnapshot snapshot(long positionKey, int animationHash, int modelStateHash, int textureStateHash, int viewHash)
	{
		return new UpdateSnapshot(
			100.0d,
			positionKey,
			animationHash,
			modelStateHash,
			textureStateHash,
			viewHash,
			animationHash >= 0);
	}

	private static RenderRequest request(int animationId, int animationFrame, int poseAnimationId, int poseAnimationFrame, int animatedTextureId)
	{
		return new RenderRequest(
			null,
			TestProxies.proxy(Model.class),
			null,
			0,
			0,
			0,
			0,
			animationId,
			animationFrame,
			poseAnimationId,
			poseAnimationFrame,
			animatedTextureId,
			VerticalAnchor.BOTTOM, false);
	}

	private static Renderable renderable()
	{
		return TestProxies.proxy(Renderable.class);
	}
}
