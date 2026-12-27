package com.kierenboal.npcsnap;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.features.*;
import com.kierenboal.npcsnap.export.*;
import com.kierenboal.npcsnap.occlusion.*;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.state.*;
import com.kierenboal.npcsnap.state.RenderMetrics.Timer;
import com.kierenboal.npcsnap.targeting.SceneDrawCallbacks.OverlayAccess;
import com.kierenboal.npcsnap.targeting.*;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.*;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import lombok.extern.slf4j.Slf4j;

@Slf4j
class NpcBillboardOverlay extends Overlay implements OverlayAccess
{
	private static final int BILLBOARD_FULL_CIRCLE = SpriteAngles.BILLBOARD_FULL_CIRCLE;
	private final SpriteShadowRenderer.Scratch shadowScratch =
		new SpriteShadowRenderer.Scratch();
	private static final int OUTLINE_PADDING = 1;
	private static final int FALLBACK_MAX_DRAW_SIZE = 8192;
	private final Client client;
	private final ItemManager itemManager;
	private final NpcSnapConfig config;
	private final NpcSnapDebug debug;
	private final SceneProjection depthCalculator;
	private final WorldOcclusionCollector worldOcclusionCollector;
	private WorldView occlusionWorldView;
	private final SpriteOrientation orientationCalculator;
	private final SpriteCache billboardCache = new SpriteCache();
	private final TextureResolver textureResolver;
	private final RenderMetrics performanceMetrics = new RenderMetrics();
	private final GroundItemTracker groundItemTracker = new GroundItemTracker();
	private final Map<Renderable, GroundItemPile> groundPiles = new IdentityHashMap<>();
	private final Set<GroundItemPile> drawableGroundPiles = IdentitySets.create();
	private final Map<TileObject, ObjectObservation> observedTileObjects = new IdentityHashMap<>();
	private final Map<TileObject, ObjectObservation> visibleTileObjects = new IdentityHashMap<>();
	private final Object observedTileObjectsLock = new Object();
	private final Map<Renderable, SpriteTarget> activeRenderableTargets = new IdentityHashMap<>();
	private final SpriteVisibility visibility = new SpriteVisibility();
	private final Set<TileObject> selectedTiles = IdentitySets.create();
	private final Set<Renderable> failedCaptures = IdentitySets.create();
	private final Set<TileObject> failedTiles = IdentitySets.create();
	private volatile Set<TileObject> evaluatedTiles = Collections.emptySet();
	private volatile Set<SceneryCategory> wantedScenery = Collections.emptySet();
	private final FrameRenderableTracker<Renderable> sceneRenderables = new FrameRenderableTracker<>();
	private final FrameRenderableTracker<TileObject> suppressedTileObjects = new FrameRenderableTracker<>();
	private final StaticScenerySprites staticScenery = new StaticScenerySprites();
	private final SceneryCategories sceneryCategories;
	private volatile boolean gpuScenery;
	private final UpdateQueue updateQueue = new UpdateQueue();
	private final ClassificationDebug classificationDebug;
	final RetroProjectileTracker retroProjectiles;
	private final Map<TargetKey, FrameUpdatePlan> frameUpdatePlans = new HashMap<>();
	private final Map<TargetKey, UpdateSnapshot> frameSnapshots = new HashMap<>();
	private final Set<TargetKey> attachedEffects = new HashSet<>();
	private final Map<Actor, ActorFrameObservation> frameActorObservations = new IdentityHashMap<>();
	private final Map<Actor, ActorGroundAnchor> frameGroundAnchors = new IdentityHashMap<>();
	private boolean groundAnchorsActive;
	private final Set<TargetKey> compositeResizes = new HashSet<>();
	private final Map<Actor, Boolean> actorResizeObservations = new IdentityHashMap<>();
	private final OutlineRenderer.Scratch outlineScratch = new OutlineRenderer.Scratch();

	private final OcclusionMask occlusionMask = new OcclusionMask();
	private final SpriteVertices spriteVertices = new SpriteVertices();
	private final SpriteFrameBuffer frameBuffer = new SpriteFrameBuffer(occlusionMask, this::billboardDepthSurface);
	private final OcclusionDebugSampler occlusionDebugSampler = new OcclusionDebugSampler(occlusionMask, this::billboardDepthSurface);
	private final Set<Renderable> shadowCasters = IdentitySets.create();
	private final List<PreparedDraw> shadowCandidates = new ArrayList<>();
	private int activeBillboardsGameCycle = Integer.MIN_VALUE;
	private final InteractionState interactionState = new InteractionState();
	private final ActorStackTracker actorStackTracker = new ActorStackTracker();
	private final ActorDrawOrderTracker actorDrawOrderTracker = new ActorDrawOrderTracker();
	private int lastEffectiveLightBoostPercent = Integer.MIN_VALUE;
	private int lastEffectiveRetroNpcSwapperBrightness = Integer.MIN_VALUE;
	private final RenderRequestFactory requestFactory;
	private final SceneVisibility sceneVisibility;
	private com.kierenboal.npcsnap.compatibility.RetroModelCompatibility modelCompatibility;

	@Inject
	void setCompatibility(com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility)
	{
		requestFactory.compatibility = compatibility;
        modelCompatibility = compatibility;
        worldOcclusionCollector.compatibility = compatibility;
	}

	@Inject private com.kierenboal.npcsnap.compatibility.InteractHighlightCompatibility highlights;
	@Inject private ScreenFade screenFade;
	@Inject private SkillingThoughtBubbleOverlay skillingThoughtBubbleOverlay;
	private final BillboardTargetEligibility targetEligibility;
	private final ActorOverheadRenderer actorOverheadRenderer;
	private volatile boolean active;
	private final WorldViewVisibility worldViewVisibility;

	@Inject
	NpcBillboardOverlay(Client client, ItemManager itemManager, NpcSnapConfig config, NpcSnapDebug debug, SceneVisibility sceneVisibility, WorldViewVisibility worldViewVisibility)
	{
		this.client = client;
		this.sceneVisibility = sceneVisibility;
		this.worldViewVisibility = worldViewVisibility;
		this.itemManager = itemManager;
		this.config = config;
		this.debug = debug;
		this.depthCalculator = new SceneProjection(client);
		this.sceneryCategories = new SceneryCategories(client);
		this.textureResolver = new TextureResolver(client);
		this.worldOcclusionCollector = new WorldOcclusionCollector(client, config, depthCalculator, log, sceneVisibility, textureResolver);
		this.orientationCalculator = new SpriteOrientation(client, config);
		this.requestFactory = new RenderRequestFactory(
			client, config, orientationCalculator);
		this.targetEligibility = new BillboardTargetEligibility(
			client, config, requestFactory, this::projectedModelCanvasBounds,
			this::isRenderedCenterInFront, this::isRenderedVertexInFront);
		this.classificationDebug = new ClassificationDebug(client, config, log);
		this.retroProjectiles = new RetroProjectileTracker(client, config);
		this.requestFactory.flightPosition = retroProjectiles::position;
		this.actorOverheadRenderer = new ActorOverheadRenderer(client, config);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_HIGHEST);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!active)
		{
			return null;
		}

		try (Timer ignored = performanceMetrics.time("Render overlay"))
		{
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				clearActiveState();
				clearBillboardCache();
				return null;
			}

			WorldView worldView = client.getTopLevelWorldView();
			if (worldView == null)
			{
				clearActiveState();
				clearBillboardCache();
				return null;
			}

			// The scene has now established the camera and viewport for this draw.
			depthCalculator.beginRender();
			frameGroundAnchors.clear();
			groundAnchorsActive=true;
			List<SpriteTarget> visibleTargets;
			try (Timer timer = performanceMetrics.time("Find visible targets"))
			{
				visibleTargets = getVisibleTargets(worldView);
			}

			interactionState.update(client, groundItemTracker.entries());
			frameUpdatePlans.clear();
			frameSnapshots.clear();
			attachedEffects.clear();
			frameActorObservations.clear();
			compositeResizes.clear();
			List<PreparedDraw> preparedDraws = new ArrayList<>(visibleTargets.size());
			prepareTargetDraws(visibleTargets, preparedDraws);
			preparedDraws.removeIf(draw ->
			{
				GroundItemPile pile = groundPiles.get(draw.request.renderable);
				// A successful retry must wait until the native fallback is hidden again.
				return (pile != null && !drawableGroundPiles.contains(pile))
					|| (draw.occlusionIgnoredTileObject != null
						? !visibility.activeTileObjects.contains(draw.occlusionIgnoredTileObject)
						: !visibility.shouldHideRenderable(draw.request.renderable, true));
			});
			if (modelCompatibility != null)
			{
				preparedDraws.removeIf(draw -> modelCompatibility.isStandIn(draw.request.renderable)
					&& !modelCompatibility.suppressesStandIns(draw.occlusionIgnoredTileObject));
			}

			preparedDraws.removeIf(draw -> staticScenery.manages(draw.occlusionIgnoredTileObject)
				&& !staticScenery.isReplaced(draw.occlusionIgnoredTileObject)
                && (modelCompatibility == null || !modelCompatibility.replaces(draw.occlusionIgnoredTileObject)));
			ScreenFade.Tint tint = screenFade == null ? null : screenFade.currentTint();
			compositePreparedDraws(graphics, preparedDraws, tint);

			try (Timer timer = performanceMetrics.time("Render actor overheads"))
			{
				if (tint != null && config.useRetroOverheads() && !preparedDraws.isEmpty())
				{
					screenFade.drawTinted(graphics, tint, layer -> actorOverheadRenderer.render(layer, preparedDraws));
				}
				else
				{
					actorOverheadRenderer.render(graphics, preparedDraws);
				}
			}
			if (skillingThoughtBubbleOverlay != null)
			{
				skillingThoughtBubbleOverlay.render(graphics, preparedDraws, tint);
			}
			publishDrawableActor2d(preparedDraws);

			return null;
		}
		finally
		{
			depthCalculator.endRender();
			groundAnchorsActive=false;
			frameGroundAnchors.clear();
			actorPreviewGeometry.clear();
			actorPresentations.clear();
			frameActorObservations.clear();
			performanceMetrics.finishFrame();
			drawPerformanceMetrics(graphics);
		}
	}

	void setActive(boolean active)
	{
		this.active = active;
		if (active && client.getLocalPlayer() != null)
			interactionState.onLocalPlayerInteractionChanged(client.getLocalPlayer().getInteracting(), client.getTickCount());
		if (!active)
		{
			frameBuffer.clearHighlight();
			retroProjectiles.clear();
			clearActiveState();
		}
		if (!active && worldViewVisibility != null)
		{
			worldViewVisibility.clear();
		}
	}

	private void drawPerformanceMetrics(Graphics2D graphics)
	{
		if (!performanceMetrics.isEnabled() || graphics == null)
		{
			return;
		}

		Rectangle viewport = getViewportBounds();
		if (viewport.width <= 0 || viewport.height <= 0)
		{
			return;
		}

		debug.drawPerformanceMetrics(graphics, viewport, performanceMetrics.rows(Integer.MAX_VALUE));
	}

	void trackGroundItem(TileItem item, Tile tile)
	{
		groundItemTracker.track(item, tile);
	}

	void untrackGroundItem(TileItem item)
	{
		if (item == null)
		{
			return;
		}

		groundItemTracker.untrack(item);
		clearGroundItemRenderState(item);
	}

	void clearGroundItems()
	{
		for (TileItem item : groundItemTracker.items())
		{
			clearGroundItemRenderState(item);
		}

		groundItemTracker.clear();
		groundPiles.clear();
		drawableGroundPiles.clear();
	}

	private void clearGroundItemRenderState(TileItem item)
	{
		clearInteractionIfMatches(item);
		billboardCache.remove(item);
		activeRenderableTargets.remove(item);
		visibility.activeBillboards.remove(item);
		visibility.suppressedRenderables.remove(item);
		failedCaptures.remove(item);
	}

	private void clearActiveState()
	{
		worldOcclusionCollector.clear();
		activeRenderableTargets.clear();
		actorStackTracker.clear();
		actorDrawOrderTracker.clear();
		worldOcclusionCollector.clearInterest();
		clearInteractionState();
		visibility.clearSelections();
		clearRenderQueue();
		clearActiveSnapshots();
	}

	private void clearActiveSnapshots()
	{
		frameGroundAnchors.clear();
		visibility.clearSnapshots();
		sceneRenderables.clear();
		evaluatedTiles = Collections.emptySet();
		selectedTiles.clear();
		failedCaptures.clear();
		failedTiles.clear();
	}

	private void clearRenderQueue()
	{
		updateQueue.clear();
		classificationDebug.clear();
		frameUpdatePlans.clear();
		clearResizeObservations();
	}

	private void clearResizeObservations()
	{
		actorResizeObservations.clear();
		frameSnapshots.clear();
		attachedEffects.clear();
		compositeResizes.clear();
	}

	/** A varbit changed, so farming patches and similar objects may show a new form. */
	void invalidateSceneryTransforms()
	{
		sceneryCategories.invalidateTransforms();
	}

	void clearTileObjects()
	{
		sceneryCategories.clear();
		interactionState.clear();
		synchronized (observedTileObjectsLock)
		{
			clearObservedTileObjectBillboards(observedTileObjects.values());
			clearObservedTileObjectBillboards(visibleTileObjects.values());
			observedTileObjects.clear();
			visibleTileObjects.clear();
		}
		visibility.clearActiveTileObjects();
		evaluatedTiles = Collections.emptySet();
		selectedTiles.clear();
		failedTiles.clear();
	}

	void clearTextureCache()
	{
		textureResolver.clear();
	}

	void invalidateModelCompatibility()
	{
		clearBillboardCache();
		clearActiveSnapshots();
		activeBillboardsGameCycle = Integer.MIN_VALUE;
		worldOcclusionCollector.clear();
	}

	void clearBillboardCache()
	{
		shadowCasters.clear();
		shadowCandidates.clear();
		shadowScratch.clear();
		billboardCache.clear();
		failedCaptures.clear();
		failedTiles.clear();
		crowdActors.clear();
		clearResizeObservations();
	}

	boolean isActorWorldViewVisible(Actor actor)
	{
		return worldViewVisibility == null || worldViewVisibility.isVisible(actor);
	}

	boolean shouldForceActorResizeRedraw(Actor actor)
	{
		if (!isActorWorldViewVisible(actor) || !config.enableAnimationFrameSnapping()
			|| config.redrawOnClickboxResizePercent() <= 0)
		{
			return false;
		}
		CachedBillboard cached = billboardCache.get(actor);
		if (cached == null || cached.modelBounds == null)
		{
			return false;
		}
		Boolean observedResize = actorResizeObservations.get(actor);
		if (observedResize != null)
		{
			return observedResize;
		}
		SpriteTarget target = activeRenderableTargets.get(actor);
		UpdateSnapshot snapshot = target != null ? frameSnapshots.get(target.targetKey) : null;
		ModelBounds current = snapshot != null ? snapshot.geometry : ModelBounds.sample(modelCompatibility == null ? actor.getModel() : modelCompatibility.model(actor), false);
		boolean resized = current != null && current.exceeds(cached.modelBounds, config.redrawOnClickboxResizePercent());
		actorResizeObservations.put(actor, resized);
		return resized;
	}

	@Override
	public void noteSceneRenderable(Renderable renderable)
	{
		sceneRenderables.record(renderable);
	}

	@Override
	public void noteSceneActorDraw(Actor actor)
	{
		actorDrawOrderTracker.record(actor);
	}

	private void clearObservedTileObjectBillboards(Collection<ObjectObservation> observedTileObjects)
	{
		for (ObjectObservation observed : observedTileObjects)
		{
			if (observed == null)
			{
				continue;
			}

			for (RenderablePart part : observed.parts)
			{
				if (part.renderable != null)
				{
					billboardCache.remove(part.renderable);
				}
			}
		}
	}

	void beginFrame()
	{
		frameGroundAnchors.clear();
		if (worldViewVisibility != null)
		{
			worldViewVisibility.beginFrame();
		}
		clearResizeObservations();
		performanceMetrics.beginFrame(config.debugPerformanceMetrics());
		depthCalculator.beginFrame();
		try (Timer ignored = performanceMetrics.time("Begin frame"))
		{
			int effectiveLightBoost = SpriteBrightness.effectiveLightBoostPercent(client,
				config.billboardLightBoostPercent());
			int effectiveRetroNpcSwapperBrightness = SpriteBrightness.effectiveLightBoostPercent(client,
				config.retroNpcSwapperBrightness());
			if (lastEffectiveLightBoostPercent != effectiveLightBoost
				|| lastEffectiveRetroNpcSwapperBrightness != effectiveRetroNpcSwapperBrightness)
			{
				clearBillboardCache();
				lastEffectiveLightBoostPercent = effectiveLightBoost;
				lastEffectiveRetroNpcSwapperBrightness = effectiveRetroNpcSwapperBrightness;
			}
			expireCaches(System.currentTimeMillis());
			worldOcclusionCollector.resetFrame();
			occlusionWorldView = null;
			occlusionDebugSampler.clear();
			wantedScenery = SceneryCategories.enabled(config);
			sceneRenderables.advanceFrame();
			suppressedTileObjects.advanceFrame();
			actorDrawOrderTracker.advanceFrame();
			synchronized (observedTileObjectsLock)
			{
				visibleTileObjects.clear();
				visibleTileObjects.putAll(observedTileObjects);
				// Static GPU placements have their own upload decisions. Only snapshot
				// objects observed by the ordinary draw callback.
				evaluatedTiles = observedTileObjects.isEmpty() ? Collections.emptySet()
					: IdentitySets.copyOf(observedTileObjects.keySet());
				observedTileObjects.clear();
			}
			visibility.clearSelections();
			activeBillboardsGameCycle = Integer.MIN_VALUE;
		}
	}

	void prepareFrame(WorldView worldView)
	{
		depthCalculator.beginRender();
		try (Timer ignored = performanceMetrics.time("Prepare frame"))
		{
			ensureActiveBillboardsCurrent(worldView);
			if (modelCompatibility != null)
			{
				// The selected owner controls all its stand-ins, including during capture.
				modelCompatibility.publishSuppression(wantedScenery.isEmpty()
					? Collections.emptySet() : visibility.activeTileObjects, part -> true);
			}
			if (gpuScenery && !wantedScenery.isEmpty())
			{
				try (Timer timer = performanceMetrics.time("Update static scenery"))
				{
					Set<TileObject> replacements = IdentitySets.copyOf(visibility.activeTileObjects);
					if (modelCompatibility != null) replacements.removeIf(modelCompatibility::replaces);
					staticScenery.update(replacements, client.getDrawCallbacks());
				}
			}
		}
		finally
		{
			depthCalculator.endRender();
		}
	}

	void prepareStaticScenery(boolean gpu, WorldView view)
	{
		try (Timer ignored = performanceMetrics.time("Prepare static scenery"))
		{
			gpuScenery = gpu;
			staticScenery.useScene(gpu && view != null ? view.getScene() : null);
			if (!ObjectClassifier.isEnabled(ObjectClassification.OBJECT, config))
			{
				staticScenery.update(Collections.emptySet(), client.getDrawCallbacks());
				return;
			}
		}
	}

	void restoreStaticScenery()
	{
		worldOcclusionCollector.clear();
		staticScenery.update(Collections.emptySet(), client.getDrawCallbacks());
		staticScenery.useScene(null);
	}

	void addStaticScenery(GameObject object)
	{
		WorldView view = object.getWorldView();
		if (view != null) staticScenery.add(view.getScene(), object);
	}

	void removeStaticScenery(GameObject object)
	{
		staticScenery.remove(object);
	}

	Boolean drawStaticScenery(Scene scene, TileObject object)
	{
		Boolean decision = staticScenery.drawObject(scene, object);
		// A new scene can upload before BeforeRender seeds its placements.
		// Always let those uploads through until the new scene has ready sprites.
		if (decision == null && gpuScenery && scene != null && scene.getWorldViewId() == WorldView.TOPLEVEL
			&& object instanceof GameObject && ((GameObject) object).getRenderable() instanceof Model)
		{
			return true;
		}
		return decision;
	}

	void noteSuppressedTileObject(TileObject object)
	{
		suppressedTileObjects.record(object);
	}

	void noteInteraction(MenuEntry entry, boolean itemOp)
	{
		interactionState.click(client, entry, itemOp, groundItemTracker.entries());
	}

	void clearObjectInteraction(TileObject object)
	{
		interactionState.clearIfMatches(object);
	}

	void clearStaleInteraction()
	{
		interactionState.clearOnArrival(client);
	}

	void onLocalPlayerInteractionChanged(Actor target, int tickCount)
	{
		interactionState.onLocalPlayerInteractionChanged(target, tickCount);
	}

	void clearInteractionIfMatches(Actor actor)
	{
		interactionState.clearIfMatches(actor);
		actorOverheadRenderer.clear(actor);
	}

	void recordHitsplat(Actor actor, Hitsplat hitsplat)
	{
		actorOverheadRenderer.recordHitsplat(actor, hitsplat);
	}

	void clearInteractionIfMatches(TileItem item)
	{
		interactionState.clearIfMatches(item);
	}

	void clearInteractionState()
	{
		interactionState.clear();
		actorOverheadRenderer.clear();
	}

	ExportBatch captureExport(MenuEntry sourceEntry)
	{
		SpriteTarget target = resolveExportTarget(sourceEntry);
		return captureExport(target);
	}

	ExportBatch captureExport(Player player)
	{
		return captureExport(player == null ? null : activeRenderableTargets.get(player));
	}

	ExportBatch captureExport(ObjectExportTarget context)
	{
		TileObject object = ObjectExportResolver.resolve(client, context);
		if (object == null)
		{
			log.debug("Object export target unresolved: id={}, tile=({}, {}), worldView={}, plane={}",
				context.identifier, context.sceneX, context.sceneY, context.worldViewId, context.plane);
			return null;
		}
		ObjectObservation observed = buildObservedTileObject(object);
		if (observed == null)
		{
			log.debug("Object export target has no renderable parts: id={}", object.getId());
			return null;
		}
		return captureExport(SpriteTarget.forTileObject(observed, depthCalculator.depth(observed)));
	}

	private ExportBatch captureExport(SpriteTarget target)
	{
		if (target == null)
		{
			return null;
		}

		String name = exportTargetName(target);
		List<ExportFrame> frames = new ArrayList<>();
		if (target.renderable instanceof Actor)
		{
			captureActorExport(target, (Actor) target.renderable, name, frames);
		}
		else
		{
			captureExportFrames(target, name, 0, frames);
		}
		return frames.isEmpty() ? null : new ExportBatch(name, frames);
	}

	private void captureActorExport(SpriteTarget target, Actor actor, String name, List<ExportFrame> frames)
	{
		int actionAnimation = actor.getAnimation();
		boolean poseAnimation = actionAnimation < 0;
		int animationId = poseAnimation ? actor.getPoseAnimation() : actionAnimation;
		Animation animation = animationId >= 0 ? client.loadAnimation(animationId) : null;
		int totalFrames = animation != null
			? Math.max(animation.getNumFrames(), animation.getDuration())
			: 1;
		int originalActionFrame = actor.getAnimationFrame();
		int originalPoseFrame = actor.getPoseAnimationFrame();
		try
		{
			for (int frame : ExportAnimationFrames.sampledFrames(
				totalFrames, config.enableAnimationFrameSnapping()
					? config.animationFrameCount()
					: totalFrames))
			{
				if (poseAnimation)
				{
					actor.setPoseAnimationFrame(frame);
				}
				else
				{
					actor.setAnimationFrame(frame);
				}
				captureExportFrames(target, name, frame, frames);
			}
		}
		finally
		{
			actor.setAnimationFrame(originalActionFrame);
			actor.setPoseAnimationFrame(originalPoseFrame);
		}
	}

	private void captureExportFrames(SpriteTarget target, String name, int animationFrame, List<ExportFrame> frames)
	{
		List<RenderRequest> requests = new ArrayList<>();
		if (isCompositeObjectTarget(target))
		{
			for (RenderablePart part : target.observedTileObject.parts)
			{
				RenderRequest request = requestFactory.build(target, part);
				if (request != null)
				{
					requests.add(request);
				}
			}
		}
		else
		{
			RenderRequest request = requestFactory.build(target);
			if (request != null)
			{
				requests.add(request);
			}
		}
		if (requests.isEmpty())
		{
			log.debug("Sprite export has no available model requests: target={}", name);
			return;
		}

		LocalPoint exportPlayer = lanternPlayerLocation(config.shadowLighting());
		SpriteShadowType shadowType = shadowTypeFor(target);
		boolean groundItem = target.type == TargetType.GROUND_ITEM;
		int previousFrameCount = frames.size();
		LocalPoint origin = requests.get(0).localPoint;
		SpriteVertices vertices = new SpriteVertices();
		for (int pitch : ExportAngles.pitches(config.numberOfPitchRotationAngles(), groundItem))
		{
			for (int yaw : ExportAngles.yaws(config.numberOfYawRotationAngles()))
			{
				List<ExportRenderedPart> partImages = new ArrayList<>(requests.size());
				for (RenderRequest request : requests)
				{
					ExportRenderedPart image = renderExportRequest(request, yaw, pitch, origin, exportPlayer, shadowType, vertices);
					if (image != null)
					{
						partImages.add(image);
					}
				}
				BufferedImage image = compositeExportParts(partImages);
				if (image != null)
				{
					frames.add(new ExportFrame(animationFrame, pitch, yaw, image));
				}
			}
		}
		if (frames.size() == previousFrameCount)
		{
			log.debug("Sprite export rasterization produced no images: target={}", name);
		}
	}

	private SpriteTarget resolveExportTarget(MenuEntry entry)
	{
		if (entry == null)
		{
			return null;
		}
		Actor actor = entry.getActor();
		if (actor != null)
		{
			return activeRenderableTargets.get(actor);
		}
		if (HoverTargets.isGroundItemAction(entry.getType()))
		{
			TileItem item = HoverTargets.groundItem(entry, groundItemTracker.entries());
			return item == null ? null : activeRenderableTargets.get(item);
		}

		TileObject object = ObjectExportResolver.resolve(client, ObjectExportTarget.snapshot(client, entry));
		ObjectObservation observed = buildObservedTileObject(object);
		return observed == null ? null : SpriteTarget.forTileObject(observed, depthCalculator.depth(observed));
	}

	private String exportTargetName(SpriteTarget target)
	{
		String name = null;
		String fallback = "Sprite";
		if (target.renderable instanceof NPC)
		{
			NPC npc = (NPC) target.renderable;
			name = npc.getName();
			fallback = "NPC_" + npc.getId();
		}
		else if (target.renderable instanceof Player)
		{
			name = ((Player) target.renderable).getName();
			fallback = "Player";
		}
		else if (target.type == TargetType.GROUND_ITEM)
		{
			TileItem item = (TileItem) target.renderable;
			name = itemManager.getItemComposition(item.getId()).getName();
			fallback = "Item_" + item.getId();
		}
		else if (target.tileObject != null)
		{
			name = client.getObjectDefinition(target.tileObject.getId()).getName();
			fallback = "Object_" + target.tileObject.getId();
		}
		return ExportPaths.sanitizeName(name, fallback);
	}

	private ExportRenderedPart renderExportRequest(RenderRequest request, int yaw, int pitch,
		LocalPoint origin, LocalPoint exportPlayer, SpriteShadowType shadowType, SpriteVertices vertices)
	{
		Model model = request.model;
		int vertexCount = model == null ? 0 : model.getVerticesCount();
		if (vertexCount <= 0) return null;
		LocalPoint point = request.localPoint;
		int offsetX = origin != null && point != null ? point.getX() - origin.getX() : 0;
		int offsetZ = origin != null && point != null ? point.getY() - origin.getY() : 0;
		vertices.transform(model, vertexCount, yaw, pitch, offsetX, offsetZ);
		BuiltFaces faces = buildFacesWithFallback(request, vertices, -1L, Float.NaN);
		if (faces == null) return null;

		double qualityScale = renderQualityScale();
		Rectangle imageBounds = SpriteGeometry.expandedBounds(faces.bounds, outlinePadding(qualityScale));
		SpriteCapture rendered = renderBillboardImage(faces.faces, imageBounds, qualityScale, shadowType);
		if (rendered == null) return null;
		CanvasPoint exportOrigin=request.renderable instanceof Actor ? new CanvasPoint(
			-imageBounds.x*qualityScale,-imageBounds.y*qualityScale,100,0,0) : null;
		ShadowLighting lighting = config.shadowLighting();
		double yawRadians = yaw * Math.PI * 2 / BILLBOARD_FULL_CIRCLE;
		ShadowExportImage exported=ShadowExportImage.render(rendered,lighting,config.shadowColor(),
			lightVector(lighting, request, exportPlayer, yawRadians).view(yawRadians),
			pitch * Math.PI * 2 / BILLBOARD_FULL_CIRCLE, exportOrigin);
		Rectangle exportBounds=new Rectangle(
			imageBounds.x+(int)Math.floor(exported.bounds.x/qualityScale),
			imageBounds.y+(int)Math.floor(exported.bounds.y/qualityScale),
			Math.max(1,(int)Math.round(exported.bounds.width/qualityScale)),
			Math.max(1,(int)Math.round(exported.bounds.height/qualityScale)));
		if(rendered.shadow!=null) rendered.shadow.flush();
		rendered.image.flush();
		return new ExportRenderedPart(exported.image,exportBounds);
	}

	private static BufferedImage compositeExportParts(List<ExportRenderedPart> images)
	{
		if (images.isEmpty())
		{
			return null;
		}
		if (images.size() == 1)
		{
			return images.get(0).image;
		}
		Rectangle union = null;
		for (ExportRenderedPart image : images)
		{
			union = union == null ? new Rectangle(image.bounds) : union.union(image.bounds);
		}
		BufferedImage composite = new BufferedImage(Math.max(1, union.width), Math.max(1, union.height), BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = composite.createGraphics();
		try
		{
			for (ExportRenderedPart image : images)
			{
				graphics.drawImage(image.image, image.bounds.x - union.x, image.bounds.y - union.y, null);
			}
		}
		finally
		{
			graphics.dispose();
		}
		return composite;
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class ExportRenderedPart
	{
		private final BufferedImage image;
		private final Rectangle bounds;

	}

	private boolean wasSceneRenderableDrawnLastFrame(Renderable renderable)
	{
		return sceneRenderables.containsPrevious(renderable);
	}

	@Override
	public void observeTileObject(TileObject tileObject)
	{
		ObjectObservation observed = ObjectObservationBuilder.build(tileObject);
		if (observed != null)
		{
			synchronized (observedTileObjectsLock)
			{
				observedTileObjects.put(tileObject, observed);
			}
		}
	}

	void observeSpawnedTile(Tile tile, TileObject object)
	{
		// Prime the category on the client thread before the first worker draw.
		if (object != null && !wantedScenery.isEmpty() && client.isClientThread())
		{
			sceneryCategories.categoryOf(object);
		}
		observeOcclusionTile(tile, object);
	}

	void observeOcclusionTile(Tile tile, TileObject object)
	{
		if (object != null) worldOcclusionCollector.observeTileChange(tile, object);
	}

	void unloadOcclusionWorldView(WorldView view)
	{
		worldOcclusionCollector.unload(view);
		interactionState.unloadWorldView(view);
	}

	void seedGroundItems(WorldView worldView)
	{
		groundItemTracker.seed(worldView);
	}

	@Override
	public boolean shouldHideRenderable(Renderable renderable)
	{
		if (renderable == null)
		{
			return false;
		}

		if (visibility.shouldHideRenderable(renderable, client.isClientThread())) return true;
		// Selection uses the previous scene traversal. Keep recording this traversal
		// even when the first native draw is vetoed, so rejection lasts just one pass.
		if (sceneRenderables.containsPrevious(renderable)) return false;
		if (renderable instanceof NPC) return config.applyToNpcs();
		if (renderable instanceof Player) return config.applyToPlayers();
		if (renderable instanceof Projectile) return config.applyToProjectiles();
		if (renderable instanceof GraphicsObject || renderable instanceof ActorSpotAnim)
			return config.applyToGraphicsObjects();
		return renderable instanceof TileItem && config.applyToGroundItems();
	}

	@Override
	public boolean shouldHideActor2d(Renderable renderable)
	{
		if (!(renderable instanceof Actor)
			|| !visibility.hasActiveBillboard(renderable, client.isClientThread())
			|| !visibility.hadDrawableActor2dBillboard(renderable))
		{
			return false;
		}

		return actorOverheadRenderer.shouldReplace((Actor) renderable);
	}

	private void publishDrawableActor2d(List<PreparedDraw> preparedDraws)
	{
		Set<Renderable> drawable = IdentitySets.create();
		Set<Actor> drawableActors = IdentitySets.create();
		for (PreparedDraw draw : preparedDraws)
		{
			if (draw != null && draw.request != null && draw.request.renderable instanceof Actor
				&& draw.image != null && draw.bounds != null && !draw.bounds.isEmpty()
				&& actorOverheadRenderer.shouldReplace((Actor) draw.request.renderable))
			{
				drawable.add(draw.request.renderable);
				drawableActors.add((Actor) draw.request.renderable);
			}
		}
		actorOverheadRenderer.updateDrawableActors(drawableActors);
		visibility.publishDrawableActor2d(drawable);
	}

	@Override
	public boolean shouldHideTileObject(TileObject tileObject)
	{
		if (tileObject == null)
		{
			return false;
		}

		boolean clientThread = client.isClientThread();
		if (visibility.hasActiveTileObject(tileObject, clientThread)) return true;
		if (wantedScenery.isEmpty() || evaluatedTiles.contains(tileObject)) return false;
		synchronized (observedTileObjectsLock)
		{
			if (!observedTileObjects.containsKey(tileObject)) return false;
		}
		return wantedScenery.contains(clientThread ? sceneryCategories.categoryOf(tileObject)
			: sceneryCategories.cachedCategoryOf(tileObject));
	}

	private final Map<Actor, RenderRequest> actorPresentations = new IdentityHashMap<>();
	private final Map<Renderable, DrawGeometry> actorPreviewGeometry = new IdentityHashMap<>();
	private static final long CROWD_BUDGET_NANOS = 3_000_000L;
	private final Map<Actor, CrowdActor> crowdActors = new IdentityHashMap<>();

	long crowdNanoTime()
	{
		return System.nanoTime();
	}

	private static final class CrowdActor
	{
		final UpdateState state;
		int lastAttempt = Integer.MIN_VALUE;
		int signature;
		int bottomY;
		ModelBounds.ActorMeasurement measurement;

		CrowdActor(double quality)
		{
			state = new UpdateState(quality);
		}
	}

	private RenderRequest frameRequest(SpriteTarget target)
	{
		if (target.type == TargetType.ACTOR_SPOT_ANIM)
		{
			RenderRequest effect = requestFactory.build(target);
			if (effect == null || effect.attachmentOwner == null) return effect;
			SpriteTarget owner = activeRenderableTargets.get(effect.attachmentOwner);
			if (owner == null) return effect;
			FrameUpdatePlan update = frameUpdatePlans.get(owner.targetKey);
			if (update != null && !update.isCompleted()) return effect;
			CachedBillboard held = billboardCache.get(effect.attachmentOwner);
			if (held == null || (held.key.relativeYaw == effect.relativeYaw && held.key.relativePitch == effect.relativePitch))
				return effect;
			return effect.attachedTo(effect.attachmentOwner, effect.attachmentLift, held.key.relativeYaw, held.key.relativePitch);
		}
		if (!(target.renderable instanceof Actor)) return requestFactory.build(target);
		Actor actor = (Actor) target.renderable;
		RenderRequest presentation = actorPresentations.computeIfAbsent(actor, requestFactory::buildActorPresentation);
		if (presentation == null) return null;
		// RuneLite can reuse a model buffer for the next actor. Attach it only for this call.
		return presentation.withModel(modelCompatibility == null ? actor.getModel() : modelCompatibility.model(actor));
	}

	private void prepareTargetDraws(List<SpriteTarget> targets, List<PreparedDraw> draws)
	{
		int cycle = client.getGameCycle();
		List<SpriteTarget> actors = new ArrayList<>();
		if (config.adaptiveCrowdAnimation())
			for (SpriteTarget target : targets)
				if (target.renderable instanceof Actor) actors.add(target);

		List<SpriteTarget> ordinary;
		Map<Actor, Integer> distant = new IdentityHashMap<>();
		long started = crowdNanoTime();
		try (Timer timer = performanceMetrics.time("Schedule frame updates"))
		{
			targets = sortTargetsForRender(targets);
			ordinary = targets;
			if (actors.size() >= 32)
			{
				actors.removeIf(t -> t.renderable == client.getLocalPlayer() || t.renderable == interactionState.priorityTarget());
				LocalPoint player = WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer());
				Map<SpriteTarget, Double> distances = new IdentityHashMap<>();
				for (SpriteTarget target : actors)
				{
					RenderRequest presentation = actorPresentations.get(target.renderable);
					LocalPoint point = presentation == null ? WorldViewCoordinates.toMainWorld(client, (Actor) target.renderable) : presentation.localPoint;
					distances.put(target, player != null && point != null ? player.distanceTo(point) : target.getDepth());
				}
				actors.sort(Comparator.<SpriteTarget>comparingDouble(distances::get)
					.thenComparingLong(t -> t.targetKey.stableSortOrder()));
				for (int i = 8; i < actors.size(); i++) distant.put((Actor) actors.get(i).renderable, 0);
				ordinary = new ArrayList<>(targets.size() - distant.size());
				for (int i = 0; i < targets.size(); i++)
				{
					SpriteTarget target = targets.get(i);
					if (distant.containsKey(target.renderable)) distant.put((Actor) target.renderable, i + 1);
					else ordinary.add(target);
				}
			}
			crowdActors.keySet().retainAll(distant.keySet());
			scheduleFrameUpdates(ordinary, cycle);
		}
		long spent = crowdNanoTime() - started;
		for (int i = 0; i < targets.size(); i++)
		{
			SpriteTarget target = targets.get(i);
			if (distant.containsKey(target.renderable)) continue;
			long start = !distant.isEmpty() && target.renderable instanceof Actor ? crowdNanoTime() : 0;
			renderTarget(target, i + 1, draws);
			// Only an attempted capture can fail. Queue delays keep the native model hidden.
			if (frameUpdatePlans.containsKey(target.targetKey) && !targetHasCachedBillboard(target))
			{
				if (target.tileObject != null) failedTiles.add(target.tileObject);
				else failedCaptures.add(target.renderable);
			}
			if (start != 0) spent += crowdNanoTime() - start;
		}
		if (distant.isEmpty()) return;

		FrameCaptureSettings settings = new FrameCaptureSettings();
		actors.removeIf(t -> !distant.containsKey(t.renderable));
		for (SpriteTarget target : actors)
			crowdActors.computeIfAbsent((Actor) target.renderable, ignored -> new CrowdActor(settings.qualityScale));
		actors.sort(Comparator.comparingInt(t -> crowdActors.get(t.renderable).lastAttempt));
		int remaining = settings.maxDraws - frameUpdatePlans.size();
		int refreshWindow = Math.min(50, (int) Math.ceil(4 * settings.minimumInterval));
		int overdueAllowance = (actors.size() + refreshWindow - 1) / refreshWindow;
		for (SpriteTarget target : actors)
		{
			long start = crowdNanoTime();
			try (Timer timer = performanceMetrics.time("Per-target billboard render"))
			{
				if (prepareDistantActor(target, distant.get(target.renderable), cycle, settings, remaining, spent, overdueAllowance, refreshWindow, draws))
				{
					remaining--;
					overdueAllowance--;
				}
			}
			spent += crowdNanoTime() - start;
		}
		draws.sort(Comparator.comparingInt(draw -> draw.paintOrder));
	}

	private boolean prepareDistantActor(SpriteTarget target, int order, int cycle, FrameCaptureSettings settings,
		int remaining, long spent, int overdueAllowance, int refreshWindow, List<PreparedDraw> draws)
	{
		Actor actor = (Actor) target.renderable;
		CrowdActor entry = crowdActors.get(actor);
		RenderRequest request = actorPresentations.computeIfAbsent(actor, requestFactory::buildActorPresentation);
		if (request == null) return false;
		int signature = 31 * request.animationId + request.poseAnimationId;
		signature = UpdateSnapshot.actorAppearanceHash(actor, signature);
		CachedBillboard cached = billboardCache.get(actor);
		boolean urgent = entry.measurement == null || entry.signature != signature || cached == null;
		long age = (long) cycle - entry.lastAttempt;
		boolean capture = remaining > 0 && age > 0 && (urgent || entry.state.isReady(cycle, true))
			&& (spent < CROWD_BUDGET_NANOS || (overdueAllowance > 0 && age >= refreshWindow));
		RenderResult result = null;
		if (capture)
		{
			entry.lastAttempt = cycle;
			RenderRequest live = frameRequest(target);
			if (live != null && live.model != null && live.model.getVerticesCount() > 0)
			{
				UpdateSnapshot snapshot = captureSnapshot(live, target.getDepth(), settings.limitFrames, settings, true);
				entry.measurement = frameActorObservations.get(actor).measurement;
				if (actor instanceof NPC)
				{
					live.model.calculateBoundsCylinder();
					entry.bottomY = live.model.getBottomY();
				}
				FrameUpdatePlan plan = new FrameUpdatePlan(entry.state.qualityScale, entry.state, snapshot, cycle,
					settings.qualityScale, settings.minimumInterval, urgent || entry.state.hasCaptureException(snapshot, settings.resizePercent));
				result = renderRenderableBillboard(live, plan, shadowTypeFor(target));
				if (result == null) cached = billboardCache.get(actor);
				if (plan.isCompleted()) entry.signature = signature;
			}
		}
		if (capture && cached == null && !billboardCache.contains(actor)) failedCaptures.add(actor);
		if (result == null && cached != null)
			result = drawCachedBillboard(request, cached, System.currentTimeMillis(), actorPreviewGeometry.get(actor));
		if (result != null)
		{
			int row = NpcSurfaceClip.firstOccludedRow(client, depthCalculator, request, entry.bottomY);
			addPreparedDraw(draws, target, new PreparedDraw(request, result, order, null, row,
				entry.measurement, actor.getModelHeight()));
		}
		return capture;
	}

	private void renderTarget(SpriteTarget target, int paintOrder, List<PreparedDraw> preparedDraws)
	{
		Actor owner = targetOwnerActor(target);
		if (owner != null && !isActorWorldViewVisible(owner))
		{
			return;
		}
		try (Timer ignored = performanceMetrics.time("Per-target billboard render"))
		{
			if (target.type == TargetType.TILE_OBJECT)
			{
				renderTileObjectTarget(target, paintOrder, preparedDraws);
				return;
			}

			FrameUpdatePlan updatePlan = frameUpdatePlans.get(target.targetKey);
			ActorFrameObservation held = updatePlan == null && target.renderable instanceof Actor
				? frameActorObservations.get((Actor) target.renderable) : null;
			CachedBillboard cached = held != null ? billboardCache.get(target.renderable) : null;
			if (cached == null) held = null;
			RenderRequest request = held != null ? held.presentation : frameRequest(target);
			if (request == null)
			{
				return;
			}

			RenderResult result = held != null
				? drawCachedBillboard(request, cached, System.currentTimeMillis(), actorPreviewGeometry.get(target.renderable))
				: renderRenderableBillboard(request, updatePlan, shadowTypeFor(target));
			if (result == null)
			{
				return;
			}

			isReadyToRedrawDebug(target);
			PreparedDraw draw = held != null
				? new PreparedDraw(request, result, paintOrder, null,
					held.surfaceRow, held.measurement, held.modelHeight)
				: new PreparedDraw(request, result, paintOrder, null,
					NpcSurfaceClip.firstOccludedRow(client, depthCalculator, request), null, 0);
			addPreparedDraw(preparedDraws, target, draw);
		}
	}

	private static void addPreparedDraw(List<PreparedDraw> draws, SpriteTarget target, PreparedDraw draw)
	{
		draw.stableCasterOrder = target.targetKey.stableSortOrder();
		draws.add(draw);
	}

	private static boolean isCompositeObjectTarget(SpriteTarget target)
	{
		return target != null && target.type == TargetType.TILE_OBJECT;
	}

	private void renderTileObjectTarget(SpriteTarget target, int paintOrder, List<PreparedDraw> preparedDraws)
	{
		if (target.observedTileObject == null)
		{
			return;
		}
		if (worldViewVisibility != null && target.tileObject.getWorldView() != null
			&& !worldViewVisibility.isVisible(target.tileObject.getWorldView()))
		{
			return;
		}

		SpriteShadowType shadowType = shadowTypeFor(target);
		FrameUpdatePlan tilePlan = frameUpdatePlans.get(target.targetKey);
		if (tilePlan != null) tilePlan.expectParts((int) target.observedTileObject.parts.stream()
			.filter(part -> part != null && part.renderable != null).map(part -> part.renderable).distinct().count());
		for (RenderablePart part : target.observedTileObject.parts)
		{
			RenderRequest request;
			request = requestFactory.build(target, part);
			if (request == null)
			{
				continue;
			}

			RenderResult result = renderRenderableBillboard(request, tilePlan, shadowType);
			if (result == null)
			{
				continue;
			}

			isReadyToRedrawDebug(target);
			addPreparedDraw(preparedDraws, target, new PreparedDraw(request, result, paintOrder, target.tileObject));
		}
	}

	private boolean isReadyToRedrawDebug(SpriteTarget target)
	{
		if (!config.debugShowFrameRedraws() || target == null || frameUpdatePlans.containsKey(target.targetKey))
		{
			return false;
		}

		UpdateQueue.Entry entry = updateQueue.get(target.targetKey);
		if (entry == null)
		{
			return false;
		}

		int gameCycle = client.getGameCycle();
		if (!entry.state.isReady(gameCycle, targetHasCachedBillboard(target)))
		{
			return false;
		}

		boolean readyToRedraw = needsBillboardRedraw(target, entry.state.qualityScale);
		if (readyToRedraw)
		{
			markDebugFrameInvalidated(target, NpcSnapDebug.readyToRedrawColor(entry.score, updateQueue.minScore, updateQueue.maxScore));
		}

		return readyToRedraw;
	}

	private void drawRenderDebug(Graphics2D graphics, RenderResult result, RenderRequest request, int paintOrder,
		RenderResult shadow)
	{
		CachedBillboard cached = request != null ? billboardCache.get(request.renderable) : null;
		int redrawWidth = cached != null ? cached.consumeDebugRedrawOutlineWidth() : 0;
		boolean invalidated = cached != null && cached.consumeDebugFrameInvalidated();
		Color invalidatedColor = cached != null ? cached.consumeDebugFrameInvalidatedColor() : null;
		if (!config.debugShowFrameRedraws() && !config.debugDrawBillboardOutline()) return;
		NpcSnapDebug.RenderDebug renderDebug = new NpcSnapDebug.RenderDebug(
			result.geometry,
			paintOrder,
			redrawWidth,
			cached != null ? Long.hashCode(cached.lastRedrawMillis()) ^ System.identityHashCode(request.renderable) : 0,
			invalidated,
			invalidatedColor,
			cached != null ? cached.debugRedrawReasons() : Collections.emptySet()
		);
		debug.drawBillboardDebugForeground(graphics, renderDebug);
		debug.drawShadowBounds(graphics, shadow);
	}

	private void markDebugFrameInvalidated(SpriteTarget target, Color color)
	{
		if (target == null)
		{
			return;
		}

		if (isCompositeObjectTarget(target) && target.observedTileObject != null)
		{
			for (RenderablePart part : target.observedTileObject.parts)
			{
				CachedBillboard cached = part != null && part.renderable != null ? billboardCache.get(part.renderable) : null;
				if (cached != null)
				{
					cached.markDebugFrameInvalidated(color);
				}
			}
			return;
		}

		CachedBillboard cached = target.renderable != null ? billboardCache.get(target.renderable) : null;
		if (cached != null)
		{
			cached.markDebugFrameInvalidated(color);
		}
	}

	private void compositePreparedDraws(Graphics2D graphics, List<PreparedDraw> preparedDraws, ScreenFade.Tint tint)
	{
		try (Timer ignored = performanceMetrics.time("Composite prepared draws"))
		{
			preparedDraws.removeIf(draw -> draw.request.sceneLocation != null
				&& worldViewVisibility != null && !worldViewVisibility.isVisible(draw.request.sceneLocation.source));
			if (preparedDraws.isEmpty())
			{
				shadowCasters.clear();
				return;
			}

			int viewportX = client.getViewportXOffset();
			int viewportY = client.getViewportYOffset();
			int viewportWidth = client.getViewportWidth();
			int viewportHeight = client.getViewportHeight();
			if (viewportWidth <= 0 || viewportHeight <= 0)
			{
				shadowCasters.clear();
				return;
			}

			boolean showHighlights = config.useInteractionHighlight() && highlights != null;
			Color hover = showHighlights ? highlights.color(interactionState.hovered, false, interactionState.hoverAttack, 0) : null;
			Color interact = showHighlights ? highlights.color(interactionState.interacted, true, interactionState.attacked,
				interactionState.clickAge(client.getGameCycle())) : null;
			frameBuffer.begin(viewportWidth, viewportHeight);
			Rectangle viewportBounds = new Rectangle(viewportX, viewportY, viewportWidth, viewportHeight);
			prepareShadows(preparedDraws, viewportBounds);
			// ABOVE_SCENE runs after preSceneDraw has supplied this frame's actual
			// roof groups and floor range. Preparing targets in BeforeRender is too
			// early to decide which scenery the renderer will hide.
			// Gather from actual draw bounds so outer pixels receive scenery occlusion.
			worldOcclusionCollector.clearInterest();
			OcclusionQuality quality = OcclusionQuality.normalize(config.billboardOcclusionQuality());
			Set<TileObject> billboardedObjects = IdentitySets.create();
			List<WorldOcclusionCollector.TraceTarget> liveTraces = new ArrayList<>(preparedDraws.size());
			for (PreparedDraw draw : preparedDraws)
			{
				Object owner = draw.occlusionIgnoredTileObject != null ? draw.occlusionIgnoredTileObject : draw.request.renderable;
				draw.highlight = owner == interactionState.interacted && interact != null ? interact
					: owner == interactionState.hovered ? hover : null;
				if (draw.highlight != null && draw.highlight.getAlpha() > 0)
				{
					draw.highlightWidth = highlights.width();
					draw.highlightFeather = highlights.feather();
				}
				if (quality == OcclusionQuality.OFF) continue;
				if (worldOcclusionCollector.addDrawInterest(draw, viewportBounds))
				{
					liveTraces.add(new WorldOcclusionCollector.TraceTarget(draw.request.localPoint, draw.request.plane));
				}
				if (draw.occlusionIgnoredTileObject != null && (!gpuScenery
					|| staticScenery.isReplaced(draw.occlusionIgnoredTileObject)
					|| suppressedTileObjects.containsCurrent(draw.occlusionIgnoredTileObject)
                            || (modelCompatibility != null && modelCompatibility.replaces(draw.occlusionIgnoredTileObject))))
				{
					billboardedObjects.add(draw.occlusionIgnoredTileObject);
				}
			}
			if (!liveTraces.isEmpty())
			{
				Set<Renderable> renderEvidence = client.isGpu() ? Collections.emptySet() : sceneRenderables.previousSnapshot();
				try (Timer timer = performanceMetrics.time("Collect terrain occluders"))
				{
					worldOcclusionCollector.collectTerrainOccluders(occlusionWorldView, liveTraces,
						quality, renderEvidence, billboardedObjects);
				}
				try (Timer timer = performanceMetrics.time("Collect nested occluders"))
				{
					worldOcclusionCollector.collectNestedOccluders(occlusionWorldView, worldViewVisibility,
						quality, renderEvidence, billboardedObjects);
				}
			}
			boolean debugLogging = worldOcclusionCollector.isDebugLoggingEnabled();
			try (Timer maskTimer = performanceMetrics.time("Prepare occlusion mask"))
			{
				occlusionMask.prepare(worldOcclusionCollector.occluders(), quality, worldOcclusionCollector.interest(),
					debugLogging);
			}
			occlusionDebugSampler.collect(preparedDraws, debugLogging);
			worldOcclusionCollector.logDebugStats(occlusionMask, occlusionDebugSampler.samples());
			boolean debugPixels = config.debugDrawBillboardOcclusionMask();
			boolean proveOcclusion = !debugPixels && !debugLogging;
			try (Timer timer = performanceMetrics.time("Composite billboards"))
			{
				frameBuffer.blitAll(preparedDraws, viewportX, viewportY, viewportWidth, viewportHeight, debugPixels, proveOcclusion);
			}

			frameBuffer.present(graphics, viewportX, viewportY, tint);
			for (PreparedDraw draw : preparedDraws)
			{
				drawRenderDebug(graphics, draw.result, draw.request, draw.paintOrder, draw.shadow);
			}
		}
		finally
		{
			occlusionMask.clearFrame();
			worldOcclusionCollector.releaseOccluders();
		}
	}

	private DepthSurface billboardDepthSurface(PreparedDraw draw)
	{
		if (draw == null || draw.request == null || draw.request.localPoint == null || draw.request.renderable == null)
		{
			return DepthSurface.invalid();
		}

		RenderRequest request = draw.request;
		double baseHeight = request.renderable instanceof Actor
			? actorWorldHeight((Actor) request.renderable, request) + request.verticalOffset
			: tileHeightAt(request.localPoint.getX(), request.localPoint.getY(), request.plane);
		return DepthSurface.from(depthCalculator, draw, baseHeight);
	}

	private List<SpriteTarget> getVisibleTargets(WorldView worldView)
	{
		ensureActiveBillboardsCurrent(worldView);

		List<SpriteTarget> visibleTargets = new ArrayList<>(activeRenderableTargets.size() + selectedTiles.size());
		for (SpriteTarget target : activeRenderableTargets.values())
		{
			Actor owner = targetOwnerActor(target);
			if (owner == null || isActorWorldViewVisible(owner))
			{
				visibleTargets.add(target);
			}
		}

		for (TileObject tileObject : selectedTiles)
		{
			SpriteTarget target = buildActiveTarget(worldView, tileObject);
			if (target != null)
			{
				visibleTargets.add(target);
			}
		}

		return visibleTargets;
	}

	private List<SpriteTarget> sortTargetsForRender(List<SpriteTarget> targets)
	{
		if (targets.isEmpty())
		{
			return targets;
		}

		List<PaintOrder.Entry<SpriteTarget>> entries = new ArrayList<>(targets.size());
		for (SpriteTarget target : targets)
		{
			GroundItemPile pile = groundPiles.get(target.renderable);
			if (pile != null && target != pile.top())
			{
				continue;
			}
			Rectangle previewBounds = buildSortPreviewBounds(target);
			if (pile != null)
			{
				for (SpriteTarget member : pile.members)
				{
					if (member == target) continue;
					Rectangle bounds = buildSortPreviewBounds(member);
					if (bounds != null) previewBounds = previewBounds == null ? bounds : previewBounds.union(bounds);
				}
			}
			entries.add(new PaintOrder.Entry<>(
				target,
				previewBounds,
				target.getRenderPriority(),
				target.priorityGroup,
				sortBottomY(target, previewBounds),
				sortDepth(target),
				target.type == TargetType.PROJECTILE,
				target.targetKey.stableSortOrder()
			));
		}

		List<SpriteTarget> ordered = new ArrayList<>(targets.size());
		for (SpriteTarget target : PaintOrder.sort(entries))
		{
			GroundItemPile pile = groundPiles.get(target.renderable);
			if (pile == null) ordered.add(target);
			else ordered.addAll(pile.members);
		}
		return ordered;
	}

	int sortBottomY(SpriteTarget target, Rectangle previewBounds)
	{
		if (target.groundItem != null)
		{
			TrackedGroundItem item = target.groundItem;
			CanvasPoint anchor = depthCalculator.projectCanvasPoint(item.localPoint, item.plane, item.verticalOffset);
			if (anchor != null) return (int) Math.round(anchor.y);
		}
		if(target.renderable instanceof Actor)
		{
			ActorGroundAnchor anchor=actorGroundAnchor((Actor)target.renderable);
			if(anchor!=null) return (int)Math.round(anchor.canvas.y);
		}
		if (isCompositeObjectTarget(target) && target.observedTileObject != null)
		{
			// Sprite bottoms include projecting roofs, padding and animated vertices.
			// Use the object's world anchor so redraws cannot swap overlapping sprites.
			int anchorY = Integer.MIN_VALUE;
			for (RenderablePart part : target.observedTileObject.parts)
			{
				CanvasPoint anchor = depthCalculator.projectCanvasPoint(part.localPoint, part.plane, 0);
				if (anchor != null && Double.isFinite(anchor.y))
				{
					anchorY = Math.max(anchorY, (int) Math.round(anchor.y));
				}
			}
			if (anchorY != Integer.MIN_VALUE)
			{
				return anchorY;
			}
		}
		return previewBounds != null ? previewBounds.y + previewBounds.height : Integer.MAX_VALUE;
	}

	double sortDepth(SpriteTarget target)
	{
		ActorGroundAnchor anchor=target.renderable instanceof Actor ? actorGroundAnchor((Actor)target.renderable) : null;
		return anchor==null ? target.getDepth() : anchor.cameraDistance;
	}

	private ActorGroundAnchor actorGroundAnchor(Actor actor)
	{
		if(!groundAnchorsActive) return ActorGroundAnchor.resolve(client,depthCalculator,actor);
		if(!frameGroundAnchors.containsKey(actor))
			frameGroundAnchors.put(actor,ActorGroundAnchor.resolve(client,depthCalculator,actor));
		return frameGroundAnchors.get(actor);
	}

	private Rectangle buildSortPreviewBounds(SpriteTarget target)
	{
		if (target == null)
		{
			return null;
		}
		if (isCompositeObjectTarget(target))
		{
			Rectangle combined = null;
			if (target.observedTileObject == null)
			{
				return null;
			}

			for (RenderablePart part : target.observedTileObject.parts)
			{
				RenderRequest request = requestFactory.build(target, part);
				Rectangle preview = buildSortPreviewBounds(request);
				if (preview == null)
				{
					continue;
				}

				combined = combined == null ? new Rectangle(preview) : combined.union(preview);
			}

			return combined;
		}

		return buildSortPreviewBounds(target.renderable instanceof Actor && billboardCache.contains(target.renderable)
			? actorPresentations.computeIfAbsent((Actor) target.renderable, requestFactory::buildActorPresentation) : requestFactory.build(target));
	}

	private Rectangle buildSortPreviewBounds(RenderRequest request)
	{
		if (request == null || request.renderable == null)
		{
			return null;
		}

		CachedBillboard cached = billboardCache.get(request.renderable);
		DrawGeometry geometry = cached != null
			? buildCachedDrawGeometry(request, cached) : estimateBillboardGeometry(request);
		if (cached != null && request.renderable instanceof Actor && geometry != null)
			actorPreviewGeometry.put(request.renderable, geometry);
		return geometry != null ? geometry.bounds : null;
	}

	private DrawGeometry estimateBillboardGeometry(RenderRequest request)
	{
		Model model = request != null ? request.model : null;
		if (model == null)
		{
			return null;
		}

		int vertexCount = model.getVerticesCount();
		if (vertexCount <= 0)
		{
			return null;
		}

		float[] verticesX = model.getVerticesX();
		float[] verticesY = model.getVerticesY();
		float[] verticesZ = model.getVerticesZ();
		double yawSin = Perspective.SINE14[request.relativeYaw] / 65536.0;
		double yawCos = Perspective.COSINE14[request.relativeYaw] / 65536.0;
		int inversePitch = Math.floorMod(-request.relativePitch, BILLBOARD_FULL_CIRCLE);
		double pitchSin = Perspective.SINE14[inversePitch] / 65536.0;
		double pitchCos = Perspective.COSINE14[inversePitch] / 65536.0;
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		float lowestY = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < vertexCount; i++)
		{
			double rotatedX = (verticesX[i] * yawCos) + (verticesZ[i] * yawSin);
			double rotatedZ = (verticesZ[i] * yawCos) - (verticesX[i] * yawSin);
			double spriteY = (verticesY[i] * pitchCos) - (rotatedZ * pitchSin);
			if (!Double.isFinite(rotatedX) || !Double.isFinite(spriteY))
			{
				continue;
			}

			int projectedX = (int) Math.round(rotatedX);
			int projectedY = (int) Math.round(spriteY);
			minX = Math.min(minX, projectedX);
			minY = Math.min(minY, projectedY);
			maxX = Math.max(maxX, projectedX);
			maxY = Math.max(maxY, projectedY);
			lowestY = Math.max(lowestY, verticesY[i]);
		}

		if (minX == Integer.MAX_VALUE)
		{
			return null;
		}

		Rectangle sourceBounds = SpriteGeometry.inclusivePixelBounds(minX, minY, maxX, maxY);
		if (!SpriteGeometry.isUsableSourceBounds(sourceBounds))
		{
			return null;
		}

		Rectangle imageBounds = SpriteGeometry.expandedBounds(sourceBounds, outlinePadding());
		if (request.renderable instanceof NPC)
		{
			float bodyBottom = SpriteGeometry.airborneBodyBottom(model);
			if (Float.isFinite(bodyBottom))
			{
				lowestY = bodyBottom;
			}
		}
		return buildDrawGeometry(request, request.renderable, imageBounds, imageBounds, lowestY, request.relativePitch);
	}

	private void ensureActiveBillboardsCurrent(WorldView worldView)
	{
		int gameCycle = client.getGameCycle();
		if (activeBillboardsGameCycle == gameCycle)
		{
			return;
		}

		activeRenderableTargets.clear();
		visibility.clearSelections();
		selectedTiles.clear();
		activeBillboardsGameCycle = gameCycle;
		frameUpdatePlans.clear();
		if (client.getGameState() != GameState.LOGGED_IN || worldView == null)
		{
			clearRenderQueue();
			clearActiveSnapshots();
			return;
		}

		groundPiles.clear();
		drawableGroundPiles.clear();
		CollectedCandidates collected;
		try (Timer ignored = performanceMetrics.time("Collect candidates"))
		{
			collected = collectCandidates(worldView);
		}
		List<SpriteTarget> candidates = collected.candidates;
		// Score once per candidate; the comparator would otherwise redo it per comparison.
		Map<SpriteTarget, Integer> priorities = new IdentityHashMap<>();
		for (SpriteTarget candidate : candidates)
		{
			priorities.put(candidate, candidateSelectionPriority(candidate));
		}
		candidates.sort(Comparator
			.<SpriteTarget>comparingInt(priorities::get).reversed()
			.thenComparingDouble(SpriteTarget::getDepth)
			.thenComparingLong(target -> target.targetKey.stableSortOrder()));
		int limit = Math.max(1, config.billboardMaxEntities());
		Set<GroundItemPile> consideredPiles = IdentitySets.create();
		for (SpriteTarget target : candidates)
		{
			if (limit == 0)
			{
				break;
			}
			GroundItemPile pile = groundPiles.get(target.renderable);
			if (pile != null)
			{
				if (consideredPiles.add(pile) && pile.members.size() <= limit)
				{
					selectGroundPile(pile);
					limit -= pile.members.size();
				}
				continue;
			}

			selectTarget(target);
			limit--;
		}
		occlusionWorldView = worldView;
		markSuppressedStackedActors(collected);
		failedCaptures.retainAll(activeRenderableTargets.keySet());
		failedTiles.retainAll(selectedTiles);
		updateActiveSnapshots();
	}

	private void selectTarget(SpriteTarget target)
	{
		if (target.renderable != null)
		{
			activeRenderableTargets.put(target.renderable, target);
			if (billboardCache.contains(target.renderable))
			{
				failedCaptures.remove(target.renderable);
				visibility.activeBillboards.add(target.renderable);
			}
			else if (!failedCaptures.contains(target.renderable))
			{
				visibility.suppressedRenderables.add(target.renderable);
			}
		}
		else if (target.tileObject != null)
		{
			selectedTiles.add(target.tileObject);
			if (failedTiles.contains(target.tileObject) && !targetHasCachedTileObjectBillboard(target)) return;
			failedTiles.remove(target.tileObject);
			visibility.activeTileObjects.add(target.tileObject);
			addActiveTileObjectBillboardParts(target);
		}
	}

	private void selectGroundPile(GroundItemPile pile)
	{
		boolean ready = pile.members.stream().allMatch(target -> billboardCache.contains(target.renderable));
		boolean fallback = !ready && pile.members.stream().anyMatch(target -> failedCaptures.contains(target.renderable));
		for (SpriteTarget target : pile.members)
		{
			activeRenderableTargets.put(target.renderable, target);
			if (ready)
			{
				failedCaptures.remove(target.renderable);
				visibility.activeBillboards.add(target.renderable);
			}
			else if (!fallback)
			{
				visibility.suppressedRenderables.add(target.renderable);
			}
		}
		if (ready)
		{
			drawableGroundPiles.add(pile);
		}
	}

	private void addActiveTileObjectBillboardParts(SpriteTarget target)
	{
		if (target == null || target.observedTileObject == null)
		{
			return;
		}

		for (RenderablePart part : target.observedTileObject.parts)
		{
			if (part != null && part.renderable != null && billboardCache.contains(part.renderable))
			{
				visibility.activeBillboards.add(part.renderable);
			}
		}
	}

	private int candidateSelectionPriority(SpriteTarget target)
	{
		if (target == null)
		{
			return Integer.MIN_VALUE;
		}

		int score = target.getRenderPriority() * 10;
		Actor owner = targetOwnerActor(target);
		Player localPlayer = client.getLocalPlayer();
		if (owner == localPlayer)
		{
			score += 900;
		}
		// When the render cap bites, keep trees ahead of other scenery.
		if (target.tileObject != null && target.classifiedType == ObjectClassification.OBJECT
			&& sceneryCategories.categoryOf(target.tileObject) == SceneryCategory.TREE)
		{
			score += 5;
		}

		return score;
	}

	private Actor targetOwnerActor(SpriteTarget target)
	{
		if (target == null)
		{
			return null;
		}

		if (target.parentActor != null)
		{
			return target.parentActor;
		}

		return target.renderable instanceof Actor ? (Actor) target.renderable : null;
	}

	private void markSuppressedStackedActors(CollectedCandidates collected)
	{
		if (collected == null)
		{
			return;
		}

		for (Map.Entry<OccupiedTileKey, List<Actor>> entry : collected.actorsByTile.entrySet())
		{
			List<Actor> actors = entry.getValue();
			if (actors == null || actors.size() < 2)
			{
				continue;
			}

			Actor topActor = collected.topActorsByTile.get(entry.getKey());
			if (topActor == null || !activeRenderableTargets.containsKey(topActor) || !visibility.shouldHideRenderable(topActor, true))
			{
				continue;
			}

			for (Actor actor : actors)
			{
				if (actor != null && actor != topActor)
				{
					visibility.suppressedRenderables.add(actor);
				}
			}
		}
	}

	private void scheduleFrameUpdates(List<SpriteTarget> orderedTargets, int gameCycle)
	{
		if (orderedTargets.isEmpty())
		{
			updateQueue.prune(Collections.emptySet());
			return;
		}
		FrameCaptureSettings settings = new FrameCaptureSettings();
		Map<TargetKey, SpriteTarget> candidatesByKey = new HashMap<>();
		for (SpriteTarget candidate : orderedTargets)
		{
			candidatesByKey.put(candidate.targetKey, candidate);
		}

		updateQueue.prune(candidatesByKey.keySet());
		appendNewQueueEntries(orderedTargets, settings);
		reprioritizeRenderQueue(candidatesByKey, gameCycle, settings);

		int maxDraws = settings.maxDraws;
		int baseRefreshInterval = Math.max(1, (int) Math.ceil((double) Math.max(1, orderedTargets.size()) / maxDraws));
		int queueBudget = updateQueue.size();
		int scheduled = 0;
		while (queueBudget-- > 0 && scheduled < maxDraws)
		{
			// Each of the existing keys is considered at most once before the budget runs out.
			UpdateQueue.Entry entry = updateQueue.rotateFirst();
			TargetKey key = entry.key;
			SpriteTarget target = candidatesByKey.get(key);

			UpdateSnapshot snapshot = frameSnapshots.get(key);
			UpdateState updateState = entry.state;
			boolean forceActorResizeRedraw = settings.limitFrames
				&& (updateState.resized(snapshot, settings.resizePercent) || compositeResizes.contains(key)
					|| (target.renderable instanceof Actor && shouldForceActorResizeRedraw((Actor) target.renderable)));
			boolean stateChange = updateState.hasCaptureException(snapshot,
				settings.limitFrames ? settings.resizePercent : 0);
			boolean hasCached = targetHasCachedBillboard(target);
			if (hasCached && target.type == TargetType.ACTOR_SPOT_ANIM && attachedEffects.contains(key))
			{
				// A cast captured while the owner was held can differ from its scheduled view.
				CachedBillboard effect = billboardCache.get(target.renderable);
				if (effect != null && 31 * effect.key.relativeYaw + effect.key.relativePitch != snapshot.viewHash)
				{
					// Give the last slot to the owner instead of recapturing the same held angles.
					if (scheduled + 1 == maxDraws && waitingForBody(target.parentActor, effect, snapshot.viewHash)) continue;
					stateChange = true;
				}
			}
			boolean bypassCadence = forceActorResizeRedraw
				|| stateChange || !hasCached;
			if (!bypassCadence && !updateState.isReady(gameCycle, true))
			{
				continue;
			}

			double qualityScale = updateState.qualityScale;
			if (!forceActorResizeRedraw
				&& !snapshot.animated && !stateChange
				&& !needsBillboardRedraw(target, qualityScale))
			{
				updateState.defer(gameCycle, baseRefreshInterval);
				continue;
			}

			FrameUpdatePlan plan = new FrameUpdatePlan(qualityScale, updateState, snapshot, gameCycle,
				settings.qualityScale, settings.minimumInterval, forceActorResizeRedraw || stateChange);
			frameUpdatePlans.put(key, plan);
			if (forceActorResizeRedraw) plan.redrawReasons.add(RedrawReason.ACTOR_RESIZE);
			if (stateChange) plan.redrawReasons.add(RedrawReason.CAPTURE_STATE_CHANGE);
			scheduled++;
		}
	}

	private void reprioritizeRenderQueue(Map<TargetKey, SpriteTarget> candidatesByKey, int gameCycle,
		FrameCaptureSettings settings)
	{
		Actor localPlayer = client.getLocalPlayer();
		Renderable priorityActor = interactionState.priorityTarget();
		updateQueue.prioritize((entry, queueIndex) ->
		{
			TargetKey key = entry.key;
			SpriteTarget target = candidatesByKey.get(key);

			UpdateState state = entry.state;
			boolean hasCached = targetHasCachedBillboard(target);
			UpdateSnapshot snapshot = buildUpdateHeuristicSnapshot(target, settings, hasCached);
			entry.score = computeUpdatePriorityScore(target, state, snapshot, gameCycle, queueIndex,
				hasCached, settings.resizePercent, localPlayer, priorityActor);
			state.observe(snapshot);
		}, config.debugShowFrameRedraws());
	}

	private boolean waitingForBody(Actor actor, CachedBillboard effect, int view)
	{
		SpriteTarget owner = activeRenderableTargets.get(actor);
		if (owner == null || frameUpdatePlans.containsKey(owner.targetKey)) return false;
		UpdateSnapshot next = frameSnapshots.get(owner.targetKey);
		CachedBillboard body = billboardCache.get(actor);
		return next != null && next.viewHash == view && body != null
			&& body.key.relativeYaw == effect.key.relativeYaw && body.key.relativePitch == effect.key.relativePitch;
	}

	private double computeUpdatePriorityScore(
		SpriteTarget target,
		UpdateState state,
		UpdateSnapshot snapshot,
		int gameCycle,
		int queueIndex,
		boolean hasCached,
		int resizePercent,
		Actor localPlayer,
		Renderable priorityActor
	)
	{
		Actor owner = targetOwnerActor(target);
		return UpdateScore.compute(
			hasCached,
			(state.resized(snapshot, resizePercent) || compositeResizes.contains(target.targetKey)),
			owner == localPlayer,
			owner == priorityActor,
			target.type == TargetType.ACTOR_SPOT_ANIM,
			state,
			snapshot,
			gameCycle,
			queueIndex);
	}

	private void appendNewQueueEntries(List<SpriteTarget> orderedTargets, FrameCaptureSettings settings)
	{
		List<SpriteTarget> newTargets = new ArrayList<>();
		for (SpriteTarget target : orderedTargets)
		{
			if (updateQueue.get(target.targetKey) == null)
			{
				newTargets.add(target);
			}
		}

		int maxDraws = settings.maxDraws;
		int newTargetCount = newTargets.size();
		for (int i = 0; i < newTargetCount; i++)
		{
			SpriteTarget target = newTargets.get(i);
			int nearPriorityIndex = (newTargetCount - 1) - i;
			double initialQualityScale = UpdateScheduler.initialQualityScale(
				targetHasCachedBillboard(target),
				settings.qualityScale,
				nearPriorityIndex,
				maxDraws);
			updateQueue.addFirst(target.targetKey, initialQualityScale);
		}
	}

	private void updateActiveSnapshots()
	{
		visibility.publishSnapshots();
	}

	private CollectedCandidates collectCandidates(WorldView worldView)
	{
		Player localPlayer = client.getLocalPlayer();
		LocalPoint localPlayerLocation = WorldViewCoordinates.toMainWorld(client, localPlayer);
		Rectangle viewport = getViewportBounds();
		List<SpriteTarget> candidates = new ArrayList<>();
		Map<OccupiedTileKey, Actor> topActorsByTile = new HashMap<>();
		Map<Actor, SpriteTarget> actorTargets = new IdentityHashMap<>();
		Map<OccupiedTileKey, List<Actor>> actorOccupancyByTile = new HashMap<>();
		Set<EffectDedupKey> claimedActorEffects = new HashSet<>();
		Set<OccupiedTileKey> claimedActorEffectTiles = new HashSet<>();

		boolean npcs = config.applyToNpcs();
		boolean players = config.applyToPlayers();
		boolean effects = config.applyToGraphicsObjects();
		boolean retro = config.applyToProjectiles() && (config.useRetroRangeProjectiles() || config.useRetroMageProjectiles());
		Player shooter = retro ? localPlayer : null;
		OccupiedTileKey shooterTile = shooter == null ? null : occupiedTileKey(shooter);
		boolean stackedShooter = false;
		List<Actor> actors = new ArrayList<>();
		if (npcs || effects)
		{
			appendActors(worldView, WorldView::npcs, actors);
		}
		if (players || effects)
		{
			appendActors(worldView, WorldView::players, actors);
		}

		Map<OccupiedTileKey, List<Actor>> effectOccupancy = effects ? new HashMap<>() : null;
		for (Actor actor : actors)
		{
			OccupiedTileKey tile = occupiedTileKey(actor);
			if (shooterTile != null && actor != shooter && shooterTile.equals(tile)) stackedShooter = true;
			if (effects) noteActorOccupancy(effectOccupancy, tile, actor);
			boolean isNpc = actor instanceof NPC;
			if (isNpc ? !npcs : !players)
			{
				continue;
			}
			noteActorOccupancy(actorOccupancyByTile, tile, actor);
			if ((actor.getWorldView().isTopLevel() && !wasSceneRenderableDrawnLastFrame(actor))
				|| !targetEligibility.actor(localPlayerLocation, actor.getLocalLocation(), actor, viewport))
			{
				continue;
			}
			WorldViewCoordinates.ResolvedLocation resolved = WorldViewCoordinates.resolve(client, actor);
			LocalPoint point = resolved != null ? resolved.mainPoint : actor.getWorldView().isTopLevel() ? actor.getLocalLocation() : null;
			SpriteTarget target = SpriteTarget.forRenderable(
				isNpc ? TargetType.NPC : TargetType.PLAYER,
				isNpc ? ObjectClassification.NPC : ObjectClassification.PLAYER,
				actor, actorDepth(actor, point, resolved), point,
				actor.getWorldView().isTopLevel() ? actor.getWorldView().getPlane() : 0);
			actorTargets.put(actor, target);
			if (tile != null)
			{
				// Use the completed scene draw order, with the local player on top.
				topActorsByTile.put(tile, actorDrawOrderTracker.preferred(
					topActorsByTile.get(tile), actor, client.getLocalPlayer()));
			}
			classificationDebug.logDecision(actor);
		}

		Map<OccupiedTileKey, List<Actor>> actorsByTile =
			applyConfirmedActorStacks(topActorsByTile, actorOccupancyByTile, actorTargets);
		candidates.addAll(actorTargets.values());

		if (effects)
		{
			for (Actor actor : actors)
			{
				addActorSpotAnimCandidates(
					candidates,
					actor,
					viewport,
					claimedActorEffects,
					claimedActorEffectTiles,
					!isStackedActorTile(effectOccupancy, actor)
				);
			}
		}

		if (ObjectClassifier.isEnabled(ObjectClassification.PROJECTILE, config))
		{
			List<Projectile> activeProjectiles = new ArrayList<>();
			Set<Projectile> includedProjectiles = Collections.newSetFromMap(new IdentityHashMap<>());
			for (Projectile projectile : client.getProjectiles())
			{
				if (projectile != null && includedProjectiles.add(projectile)) activeProjectiles.add(projectile);
			}
			retroProjectiles.addExtendedProjectiles(activeProjectiles, includedProjectiles);
			for (Projectile projectile : activeProjectiles)
			{
				if (retro) retroProjectiles.observe(projectile, stackedShooter);
				RetroProjectile style = retro ? retroProjectiles.resolve(projectile) : null;
				ProjectilePosition position = retroProjectiles.updatePosition(projectile, style);
				LocalPoint point = position == null ? ProjectileGeometry.localPoint(projectile) : position.localPoint();
				boolean inWorld = style != null
					? targetEligibility.hasEligibleLocation(localPlayerLocation, point, projectile.getFloor())
					: billboardCache.contains(projectile) && targetEligibility.projectileInWorld(localPlayerLocation, projectile);
				if (inWorld && billboardCache.contains(projectile))
				{
					// Keep its 3D model hidden while the sprite is clipped by the viewport.
					visibility.suppressedRenderables.add(projectile);
				}
				boolean drawn = style == null ? wasSceneRenderableDrawnLastFrame(projectile)
					: client.getGameCycle() >= projectile.getStartCycle()
						&& client.getGameCycle() <= retroProjectiles.displayEndCycle(projectile, style);
				boolean eligible;
				if (style != null)
				{
					// Invisible travel graphics may have neither a native model nor a scene draw.
					Rectangle bounds = drawn && inWorld ? projectileBounds(projectile, style.bounds()) : null;
					eligible = bounds != null && bounds.intersects(viewport);
					if (drawn && inWorld && !eligible && position != null)
						visibility.suppressedRenderables.add(projectile);
				}
				else eligible = drawn && targetEligibility.projectile(localPlayerLocation, projectile, viewport);
				if (retro) retroProjectiles.trace(projectile, !drawn ? "awaiting scene" : eligible ? "eligible" : "culled");
				if (!eligible)
				{
					continue;
				}

				candidates.add(SpriteTarget.forRenderable(
					TargetType.PROJECTILE,
					ObjectClassification.PROJECTILE,
					projectile,
					position == null ? depthCalculator.depth(projectile) : depthCalculator.cameraDistance(position.x, position.y, position.z),
					point,
					projectile.getFloor()
				));
				classificationDebug.logDecision(projectile);
			}
		}

		if (ObjectClassifier.isEnabled(ObjectClassification.EFFECT, config))
		{
			for (GraphicsObject graphicsObject : worldView.getGraphicsObjects())
			{
				if (graphicsObject == null
					|| !wasSceneRenderableDrawnLastFrame(graphicsObject)
					|| !targetEligibility.graphicsObject(localPlayerLocation, graphicsObject, viewport))
				{
					continue;
				}

				if (claimedActorEffects.contains(EffectDedupKey.of(graphicsObject)))
				{
					continue;
				}

				OccupiedTileKey graphicsObjectTile = OccupiedTileKey.of(client.getWorldView(graphicsObject.getLocation().getWorldView()), graphicsObject.getLocation(), graphicsObject.getLevel());
				if (graphicsObjectTile != null && claimedActorEffectTiles.contains(graphicsObjectTile))
				{
					continue;
				}

				candidates.add(SpriteTarget.forRenderable(
					TargetType.GRAPHICS_OBJECT,
					ObjectClassification.EFFECT,
					graphicsObject,
					depthCalculator.depth(graphicsObject),
					graphicsObject.getLocation(),
					graphicsObject.getLevel()
				));
				classificationDebug.logDecision(graphicsObject);
			}
		}

		if (ObjectClassifier.isEnabled(ObjectClassification.GROUND_ITEM, config))
		{
			collectGroundPiles(candidates, localPlayerLocation, viewport);
		}

		if (ObjectClassifier.isEnabled(ObjectClassification.OBJECT, config) || ObjectClassifier.isEnabled(ObjectClassification.EFFECT, config))
		{

			if (ObjectClassifier.isEnabled(ObjectClassification.OBJECT, config))
			{
				// The filter's answers hold until the ticked categories or a transformed object's form change.
				staticScenery.addCandidates(visibleTileObjects,
					List.of(wantedScenery, sceneryCategories.transformRevision()),
					object -> wantedScenery.contains(sceneryCategories.categoryOf(object)));
				if (modelCompatibility != null)
				{
					modelCompatibility.addCandidates(visibleTileObjects, sceneVisibility::isObjectVisible);
				}
			}
			for (Map.Entry<TileObject, ObjectObservation> entry : visibleTileObjects.entrySet())
			{
				TileObject object = entry.getKey();
				ObjectObservation observed = modelCompatibility == null ? null : modelCompatibility.observed(object);
				if (observed == null)
				{
					ObjectObservation previous = entry.getValue();
					Renderable current = object instanceof GameObject ? ((GameObject) object).getRenderable() : null;
					observed = current instanceof Model && previous != null && previous.parts.get(0).renderable == current
						? previous : ObjectObservationBuilder.build(object);
				}
				if (observed == null) continue;
				entry.setValue(observed);
				if (worldViewVisibility != null && observed.tileObject.getWorldView() != null && !worldViewVisibility.isVisible(observed.tileObject.getWorldView())) continue;
				if (!targetEligibility.tileObject(localPlayerLocation, observed, viewport))
				{
					continue;
				}

				ObjectClassification classifiedType = classificationDebug.resolveObservedTileObjectType(observed);
				if (classifiedType == ObjectClassification.EFFECT)
				{
					if (ObjectClassifier.isEnabled(ObjectClassification.EFFECT, config))
					{
						candidates.add(SpriteTarget.forTileObject(observed, depthCalculator.depth(observed)));
					}
				}
				else if (classifiedType == ObjectClassification.OBJECT
					&& wantedScenery.contains(sceneryCategories.categoryOf(observed.tileObject)))
				{
					candidates.add(SpriteTarget.forTileObject(observed, depthCalculator.depth(observed)));
				}
			}
		}

		return new CollectedCandidates(candidates, topActorsByTile, actorsByTile);
	}

	private void collectGroundPiles(List<SpriteTarget> candidates, LocalPoint localPlayerLocation, Rectangle viewport)
	{
		Set<Tile> visited = IdentitySets.create();
		for (TileItem trackedItem : groundItemTracker.items())
		{
			Tile tile = groundItemTracker.tile(trackedItem);
			if (tile == null || !visited.add(tile))
			{
				continue;
			}
			ItemLayer layer = tile.getItemLayer();
			if (layer == null)
			{
				continue;
			}
			TrackedGroundItem placement = new TrackedGroundItem(tile.getPlane(), tile.getLocalLocation(), layer.getHeight());
			List<SpriteTarget> members = new ArrayList<>(3);
			for (Renderable part : new Renderable[]{layer.getBottom(), layer.getMiddle(), layer.getTop()})
			{
				if (part == null)
				{
					continue;
				}
				if (!(part instanceof TileItem) || groundItemTracker.tile((TileItem) part) != tile)
				{
					members.clear();
					break;
				}
				TileItem item = (TileItem) part;
				if (!wasSceneRenderableDrawnLastFrame(item)
					|| !targetEligibility.groundItem(localPlayerLocation, item, placement, viewport))
				{
					members.clear();
					break;
				}
				double depth = depthCalculator.cameraDistance(placement.localPoint, placement.plane, placement.verticalOffset);
				members.add(SpriteTarget.forGroundItem(item, placement, depth));
			}
			if (!members.isEmpty())
			{
				GroundItemPile pile = new GroundItemPile(members);
				for (SpriteTarget member : members)
				{
					groundPiles.put(member.renderable, pile);
				}
				candidates.addAll(members);
			}
		}
	}

	private static final class GroundItemPile
	{
		final List<SpriteTarget> members;

		GroundItemPile(List<SpriteTarget> members)
		{
			this.members = members;
		}

		SpriteTarget top()
		{
			return members.get(members.size() - 1);
		}
	}

	private void appendActors(WorldView topLevel, Function<WorldView, Iterable<? extends Actor>> actorsInView, List<Actor> actors)
	{
		Set<Actor> seen = IdentitySets.create();
		appendOrderedIdentityDistinct(actorsInView.apply(topLevel), actors, seen);
		if (topLevel.worldViews() != null)
		{
			for (WorldView nested : topLevel.worldViews())
			{
				if (nested != null && (worldViewVisibility == null || worldViewVisibility.isVisible(nested)))
				{
					appendOrderedIdentityDistinct(actorsInView.apply(nested), actors, seen);
				}
			}
		}
	}

	private double actorDepth(Actor player, LocalPoint point, WorldViewCoordinates.ResolvedLocation resolved)
	{
		if (resolved != null)
		{
			double dx = resolved.mainPoint.getX() - client.getCameraFpX();
			double dy = resolved.mainPoint.getY() - client.getCameraFpY();
			double dz = resolved.height - player.getAnimationHeightOffset() - player.getModelHeight() / 2d - client.getCameraFpZ();
			return Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
		return point == null ? Double.NEGATIVE_INFINITY : depthCalculator.cameraDistance(
			point, player.getWorldView().isTopLevel() ? player.getWorldView().getPlane() : 0,
			player.getAnimationHeightOffset() + (player.getModelHeight() / 2.0));
	}

	private <T extends Actor> void appendOrderedIdentityDistinct(
		Iterable<? extends T> source,
		List<T> destination,
		Set<T> seen)
	{
		if (source == null)
		{
			return;
		}

		for (T value : source)
		{
			if (value != null && isActorWorldViewVisible(value) && seen.add(value))
			{
				destination.add(value);
			}
		}
	}

	private boolean isStackedActorTile(Map<OccupiedTileKey, List<Actor>> actorsByTile, Actor actor)
	{
		if (actor == null)
		{
			return false;
		}

		OccupiedTileKey tileKey = occupiedTileKey(actor);
		if (tileKey == null)
		{
			return false;
		}

		List<Actor> actors = actorsByTile.get(tileKey);
		return actors != null && actors.size() > 1;
	}

	private Map<OccupiedTileKey, List<Actor>> applyConfirmedActorStacks(
		Map<OccupiedTileKey, Actor> topActorsByTile,
		Map<OccupiedTileKey, List<Actor>> occupancy,
		Map<Actor, SpriteTarget> actorTargets)
	{
		Set<OccupiedTileKey> confirmed = actorStackTracker.confirmedStackedTiles(
			occupancy, topActorsByTile, client.getTickCount());
		Map<OccupiedTileKey, List<Actor>> stacked = new HashMap<>();
		for (OccupiedTileKey tile : confirmed)
		{
			Actor topActor = topActorsByTile.get(tile);
			if (topActor == null) continue;
			List<Actor> occupants = occupancy.get(tile);
			stacked.put(tile, occupants);
			for (Actor actor : occupants)
			{
				if (actor != topActor) actorTargets.remove(actor);
			}
		}
		return stacked;
	}

	private static void noteActorOccupancy(Map<OccupiedTileKey, List<Actor>> occupancy, OccupiedTileKey tile, Actor actor)
	{
		if (tile != null) occupancy.computeIfAbsent(tile, ignored -> new ArrayList<>()).add(actor);
	}

	private OccupiedTileKey occupiedTileKey(Actor actor)
	{
		WorldView view = actor == null ? null : actor.getWorldView();
		return view == null ? null : OccupiedTileKey.of(view, actor.getLocalLocation(), view.getPlane());
	}

	private SpriteTarget buildActiveTarget(WorldView worldView, TileObject tileObject)
	{
		if (worldViewVisibility != null && !worldViewVisibility.isVisible(worldView))
		{
			return null;
		}
		ObjectObservation observed = visibleTileObjects.get(tileObject);
		if (observed == null)
		{
			return null;
		}

		classificationDebug.resolveObservedTileObjectType(observed);
		return SpriteTarget.forTileObject(observed, depthCalculator.depth(observed));
	}

	private void addActorSpotAnimCandidates(
		List<SpriteTarget> candidates,
		Actor actor,
		Rectangle viewport,
		Set<EffectDedupKey> claimedActorEffects,
		Set<OccupiedTileKey> claimedActorEffectTiles,
		boolean claimTileForGraphicsDedup
	)
	{
		if (actor == null || !ObjectClassifier.isEnabled(ObjectClassification.EFFECT, config))
		{
			return;
		}

		Iterable<ActorSpotAnim> spotAnims = actor.getSpotAnims();
		if (spotAnims == null)
		{
			return;
		}

		for (ActorSpotAnim actorSpotAnim : spotAnims)
		{
			if (!wasSceneRenderableDrawnLastFrame(actorSpotAnim) || !targetEligibility.actorSpotAnimation(actor, actorSpotAnim, viewport))
			{
				continue;
			}

			candidates.add(SpriteTarget.forActorSpotAnim(actorSpotAnim, actor, depthCalculator.depth(actorSpotAnim, actor)));
			classificationDebug.logDecision(actorSpotAnim, actor);
			claimedActorEffects.add(EffectDedupKey.of(actorSpotAnim, actor));
			if (claimTileForGraphicsDedup)
			{
				claimedActorEffectTiles.add(OccupiedTileKey.of(actor.getWorldView(), actor.getLocalLocation(), actor.getWorldView().getPlane()));
			}
		}
	}

	private static boolean needsCapture(CachedBillboard cached, SpriteCacheKey key, Rectangle bounds, long now)
	{
		return cached == null || cached.bounds.width != bounds.width || cached.bounds.height != bounds.height
			|| cached.isRedrawExpired(now) || !cached.key.equals(key);
	}

	private boolean targetHasCachedBillboard(SpriteTarget target)
	{
		if (target == null)
		{
			return false;
		}

		if (target.type == TargetType.TILE_OBJECT)
		{
			return targetHasCachedTileObjectBillboard(target);
		}

		return billboardCache.contains(target.renderable);
	}

	private boolean targetHasCachedTileObjectBillboard(SpriteTarget target)
	{
		if (target == null || target.observedTileObject == null)
		{
			return false;
		}

		return UpdateScheduler.allTileObjectPartsCached(
			target.observedTileObject.parts,
			billboardCache::contains);
	}



	private boolean needsBillboardRedraw(SpriteTarget target, double qualityScale)
	{
		if (target.type == TargetType.TILE_OBJECT)
		{
			return needsTileObjectBillboardRedraw(target, qualityScale);
		}

		RenderRequest request = requestFactory.build(target);
		return request != null && needsBillboardRedraw(request, qualityScale);
	}

	private boolean needsTileObjectBillboardRedraw(SpriteTarget target, double qualityScale)
	{
		if (target == null || target.observedTileObject == null)
		{
			return false;
		}

		for (RenderablePart part : target.observedTileObject.parts)
		{
			RenderRequest request = requestFactory.build(target, part);
			if (request != null && needsBillboardRedraw(request, qualityScale))
			{
				return true;
			}
		}

		return false;
	}

	private boolean needsBillboardRedraw(RenderRequest request, double qualityScale)
	{
		Renderable renderable = request.renderable;
		if (renderable == null)
		{
			return false;
		}

		CachedBillboard cached = billboardCache.get(renderable);
		if (cached == null)
		{
			return true;
		}
		if (renderable instanceof Projectile)
		{
			RetroProjectile star = retroProjectiles.resolve((Projectile) renderable);
			if (star != null) return cached.image != star.image;
			if (cached.image == RetroProjectile.RANGE.image || cached.image == RetroProjectile.MAGE.image) return true;
		}

		long nowMillis = System.currentTimeMillis();
		if (cached.isRedrawExpired(nowMillis))
		{
			return true;
		}

		return !cached.matchesPreviewKey(buildCacheKey(request, outlinePadding(qualityScale), qualityScale, 0, nowMillis));
	}

	private Rectangle projectedModelCanvasBounds(RenderRequest request)
	{
		if (request == null || request.model == null || request.localPoint == null)
		{
			return null;
		}

		SceneProjection.CanvasProjection projection = depthCalculator.snapshotCanvasProjection();
		Rectangle bounds = new Rectangle(0, 0, -1, -1);
		visitWorldVertices(request, (x, y, height) ->
		{
			long point = projection.project(x, y, height);
			if (point != SceneProjection.INVALID_CAMERA_POINT)
			{
				bounds.add(SceneProjection.screenX(point), SceneProjection.screenY(point));
			}
			return false;
		});
		return bounds.width < 0 ? null : SpriteGeometry.inclusivePixelBounds(
			bounds.x, bounds.y, bounds.x + bounds.width, bounds.y + bounds.height);
	}

	private boolean isRenderedCenterInFront(Renderable renderable, RenderRequest request)
	{
		if (!hasRenderEvidence(renderable, request)) return false;

		double centerDepth = depthCalculator.cameraForwardDepth(
			request.localPoint,
			request.plane,
			request.verticalOffset + Math.max(0, renderable.getModelHeight() / 2.0d)
		);
		return centerDepth > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH;
	}

	private boolean isRenderedVertexInFront(Renderable renderable, RenderRequest request)
	{
		return hasRenderEvidence(renderable, request) && visitWorldVertices(request, (x, y, height) ->
			depthCalculator.cameraForwardDepth(x, y, height) > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH);
	}

	private boolean hasRenderEvidence(Renderable renderable, RenderRequest request)
	{
		return renderable != null && request != null && request.localPoint != null && sceneRenderables.containsCurrent(renderable);
	}

	private interface WorldVertexVisitor
	{
		boolean visit(int x, int y, int height);
	}

	private boolean visitWorldVertices(RenderRequest request, WorldVertexVisitor visitor)
	{
		Model model = request.model;
		if (model == null || model.getVerticesCount() <= 0)
		{
			return false;
		}

		float[] verticesX = model.getVerticesX();
		float[] verticesY = model.getVerticesY();
		float[] verticesZ = model.getVerticesZ();
		if (verticesX == null || verticesY == null || verticesZ == null)
		{
			return false;
		}

		int vertexCount = Math.min(model.getVerticesCount(), Math.min(verticesX.length, Math.min(verticesY.length, verticesZ.length)));
		for (int i = 0; i < vertexCount; i++)
		{
			if (!Float.isFinite(verticesX[i]) || !Float.isFinite(verticesY[i]) || !Float.isFinite(verticesZ[i]))
			{
				continue;
			}

			int localX = (int) Math.round(request.localPoint.getX() + verticesX[i]);
			int localY = (int) Math.round(request.localPoint.getY() + verticesZ[i]);
			int height = modelWorldHeight(request, localX, localY, verticesY[i]);
			if (visitor.visit(localX, localY, height))
			{
				return true;
			}
		}

		return false;
	}

	private UpdateSnapshot buildUpdateHeuristicSnapshot(SpriteTarget target, FrameCaptureSettings settings,
		boolean hasCached)
	{
		return frameSnapshots.computeIfAbsent(target.targetKey, ignored ->
		{
			if (isCompositeObjectTarget(target)) return buildTileObjectHeuristicSnapshot(target, settings);
			// Schedule against the live pose. Only bind to a held body after the budget is assigned.
			RenderRequest request = target.type == TargetType.ACTOR_SPOT_ANIM ? requestFactory.build(target) : frameRequest(target);
			if (request != null && request.attachmentOwner != null) attachedEffects.add(target.targetKey);
			return request != null ? captureSnapshot(request, target.getDepth(), settings.limitFrames, settings, hasCached)
				: UpdateSnapshot.forDepth(target.getDepth());
		});
	}

	private UpdateSnapshot captureSnapshot(RenderRequest request, double depth, boolean animated,
		FrameCaptureSettings settings, boolean hasCached)
	{
		int view = 31 * (request.renderable instanceof Projectile ? orientationCalculator.relativeYaw() : request.relativeYaw)
			+ request.relativePitch;
		// World-plane pitch and shadows are presentation transforms of this capture.
		boolean actor = request.renderable instanceof Actor;
		boolean measureBounds = settings.resizePercent > 0;
		UpdateSnapshot snapshot = UpdateSnapshot.forCapture(request, depth,
			textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, System.currentTimeMillis()),
			view, animated, measureBounds && !actor);
		ModelBounds geometry = snapshot.geometry;
		if (actor && (measureBounds || hasCached))
		{
			ModelBounds.ActorMeasurement measurement = ModelBounds.measureActor(request.model, measureBounds);
			geometry = measurement.bounds;
			if (hasCached)
			{
				// Retain scalars only. A subsequent getModel can overwrite this actor's buffers.
				int surfaceRow = NpcSurfaceClip.firstOccludedRow(client, depthCalculator, request);
				frameActorObservations.put((Actor) request.renderable, new ActorFrameObservation(request.withModel(null),
					measurement, Math.max(0, request.renderable.getModelHeight()), surfaceRow));
			}
		}
		int style = request.model instanceof OwnedModel ? settings.replacementStyle : settings.nativeStyle;
		return new UpdateSnapshot(depth, snapshot.positionKey, snapshot.animationHash, snapshot.modelStateHash,
			snapshot.textureStateHash, snapshot.viewHash, snapshot.animated, snapshot.animationIdentityHash,
			31 * snapshot.appearanceHash + style, geometry);
	}

	private static int captureStyleHash(int hash, int quality, int color, int padding, boolean[] flags)
	{
		hash = 31 * hash + quality;
		hash = 31 * hash + color;
		hash = 31 * hash + padding;
		for (boolean flag : flags) hash = 31 * hash + (flag ? 1 : 0);
		return hash;
	}

	private final class FrameCaptureSettings
	{
		private final int maxDraws = Math.max(1, config.billboardMaxDrawsPerFrame());
		private final int resizePercent = config.redrawOnClickboxResizePercent();
		private final boolean limitFrames = config.enableAnimationFrameSnapping();
		private final double qualityScale = renderQualityScale();
		private final double minimumInterval = limitFrames ? Math.max(1d, 50d / Math.max(1, config.animationFrameCount())) : 1d;
		private final int nativeStyle;
		private final int replacementStyle;

		private FrameCaptureSettings()
		{
			SpriteShadowType shadowType = config.shadowType();
			int base = shadowType.ordinal() + 31 * config.billboardColorBands();
			int quality = qualityKey(qualityScale), color = config.billboardSpriteOutlineColor().getRGB(), padding = outlinePadding();
			boolean[] flags = {config.enableBillboardHighlightOutline(), config.enableBillboardShadowOutline(),
				config.enableBillboardSpriteOutline(), shadowType != SpriteShadowType.OFF,
				config.enableBillboardHighlightInline(), config.enableBillboardShadowInline(), config.enableBillboardSpriteInline()};
			nativeStyle = captureStyleHash(base + config.billboardLightBoostPercent(), quality, color, padding, flags);
			replacementStyle = captureStyleHash(base + config.retroNpcSwapperBrightness(), quality, color, padding, flags);
		}
	}

	@lombok.RequiredArgsConstructor
	private static final class ActorFrameObservation
	{
		private final RenderRequest presentation;
		private final ModelBounds.ActorMeasurement measurement;
		private final int modelHeight;
		private final int surfaceRow;
	}

	private boolean isCadenceControlledObject(SpriteTarget target, boolean limitFrames)
	{
		if (!limitFrames) return false;
		if (UpdateScheduler.usesTileObjectAnimationCadence(target.observedTileObject.parts, true)) return true;
		for (RenderablePart part : target.observedTileObject.parts)
		{
			Model model = part.renderable instanceof Model ? (Model) part.renderable
				: part.renderable != null ? part.renderable.getModel() : null;
			if (model != null && model.getFaceTextures() != null) return true;
		}
		return false;
	}

	private UpdateSnapshot buildTileObjectHeuristicSnapshot(SpriteTarget target, FrameCaptureSettings settings)
	{
		if (target.observedTileObject == null) return UpdateSnapshot.empty();
		long position = 0;
		int animation = 1, identity = 1, model = 1, appearance = target.tileObject.getId(), texture = 1, view = 1;
		boolean animated = isCadenceControlledObject(target, settings.limitFrames);
		for (RenderablePart part : target.observedTileObject.parts)
		{
			RenderRequest request = requestFactory.build(target, part);
			if (request == null) continue;
			UpdateSnapshot snapshot = captureSnapshot(request, target.getDepth(), animated, settings, false);
			position = 31 * position + snapshot.positionKey;
			animation = 31 * animation + snapshot.animationHash;
			identity = 31 * identity + snapshot.animationIdentityHash;
			model = 31 * model + snapshot.modelStateHash;
			appearance = 31 * appearance + snapshot.appearanceHash;
			texture = 31 * texture + snapshot.textureStateHash;
			view = 31 * view + snapshot.viewHash;
			CachedBillboard cached = billboardCache.get(part.renderable);
			if (animated && cached != null && snapshot.geometry != null
				&& snapshot.geometry.exceeds(cached.modelBounds, settings.resizePercent))
				compositeResizes.add(target.targetKey);
		}
		return new UpdateSnapshot(target.getDepth(), position, animation, model, texture, view,
			animated, identity, appearance, null);
	}

	private SpriteShadowType shadowTypeFor(SpriteTarget target)
	{
		return target.classifiedType == ObjectClassification.EFFECT || target.classifiedType == ObjectClassification.PROJECTILE
			? SpriteShadowType.OFF : config.shadowType();
	}

	private SpriteCapture renderBillboardImage(
		List<FaceDraw> faces,
		Rectangle imageBounds,
		double qualityScaleOverride,
		SpriteShadowType shadowType)
	{
		double qualityScale = renderQualityScale(qualityScaleOverride);
		int imageWidth = Math.max(1, (int) Math.round(imageBounds.width * qualityScale));
		int imageHeight = Math.max(1, (int) Math.round(imageBounds.height * qualityScale));
		if (!SpriteGeometry.isUsableDrawSize(imageWidth, imageHeight))
		{
			return null;
		}

		faces.sort(Comparator.comparingDouble(FaceDraw::getDepth).reversed());
		BufferedImage image = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB);
		int[] imagePixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		int colorBands = config.billboardColorBands();
		for (FaceDraw face : faces)
		{
			FaceRasterizer.rasterizeFace(imagePixels, imageWidth, imageHeight,
				imageBounds, qualityScale, face, colorBands);
		}

		SpriteShadowMask projectedShadow = SpriteShadowRenderer.capture(imagePixels, imageWidth, imageHeight, shadowType, shadowScratch);
		if (hasAnyEdgeEffect())
		{
			OutlineRenderer.applyOutline(image, outlineScratch,
				config.enableBillboardHighlightOutline(), config.enableBillboardShadowOutline(),
				config.enableBillboardSpriteOutline(), config.enableBillboardHighlightInline(),
				config.enableBillboardShadowInline(), config.enableBillboardSpriteInline(),
				config.billboardSpriteOutlineColor());
		}

		return new SpriteCapture(image,projectedShadow);
	}

	private void expireCaches(long nowMillis)
	{
		billboardCache.expire(nowMillis);
		textureResolver.expire(nowMillis);
	}

	private double renderQualityScale()
	{
		return RenderQuality.fromPercent(config.renderBillboardQuality());
	}

	private double renderQualityScale(double qualityScale)
	{
		return RenderQuality.clamp(qualityScale);
	}

	private int qualityKey(double qualityScale)
	{
		return RenderQuality.key(qualityScale);
	}

	private static final class SpriteVertices
	{
		private float[] x = new float[0], y = new float[0], depth = new float[0];

		private float transform(Model model, int vertexCount, int yaw, int pitch, int offsetX, int offsetZ)
		{
			if (x.length < vertexCount)
			{
				x = new float[vertexCount];
				y = new float[vertexCount];
				depth = new float[vertexCount];
			}
			return SpriteGeometry.transformVertices(model, yaw, pitch, offsetX, offsetZ, x, y, depth);
		}
	}

	private boolean canCullBodyAlone(RenderRequest request, Rectangle bounds)
	{
		if (config.useInteractionHighlight() && highlights != null
			&& (interactionState.hovered != null || interactionState.interacted != null))
		{
			int margin = highlights.width();
			if (!isOutsideViewport(bounds.x - margin, bounds.y - margin, bounds.width + 2 * margin,
				bounds.height + 2 * margin)) return false;
		}
		boolean effect = request.renderable instanceof Projectile || request.renderable instanceof ActorSpotAnim
			|| request.renderable instanceof GraphicsObject;
		return (effect || config.shadowType() == SpriteShadowType.OFF || config.maxShadows() == 0)
			&& (!config.useRetroOverheads() || !(request.renderable instanceof Actor))
			&& !config.debugDrawBillboardOutline() && !config.debugShowFrameRedraws();
	}

	private boolean isOutsideViewport(int x, int y, int width, int height)
	{
		int viewportX = client.getViewportXOffset();
		int viewportY = client.getViewportYOffset();
		int viewportWidth = client.getViewportWidth();
		int viewportHeight = client.getViewportHeight();
		return (long) x + width < viewportX
			|| x > (long) viewportX + viewportWidth
			|| (long) y + height < viewportY
			|| y > (long) viewportY + viewportHeight;
	}

	private Rectangle getViewportBounds()
	{
		return new Rectangle(
			client.getViewportXOffset(),
			client.getViewportYOffset(),
			client.getViewportWidth(),
			client.getViewportHeight()
		);
	}

	// Exports resolve the current texture time at each attempt. Live captures
	// reuse the time supplied by the frame for both attempts and the cache key.
	private BuiltFaces buildFacesWithFallback(RenderRequest request, SpriteVertices vertices, long nowMillis, float bodyBottom)
	{
		BuiltFaces built = buildFaces(request, vertices, nowMillis, true, bodyBottom);
		if (built == null) built = buildFaces(request, vertices, nowMillis, false, bodyBottom);
		return built != null && SpriteGeometry.isUsableSourceBounds(built.bounds) ? built : null;
	}

	private BuiltFaces buildFaces(RenderRequest request, SpriteVertices vertices, long nowMillis,
		boolean cullBackFaces, float bodyBottom)
	{
		nowMillis = nowMillis < 0L ? System.currentTimeMillis() : nowMillis;
		Model model = request.model;
		byte modelTransparency = model.getTransparency();
		if (modelTransparency == (byte) 255)
		{
			return null;
		}
		float[] spriteX = vertices.x, spriteY = vertices.y, spriteDepth = vertices.depth;
		int faceCount = model.getFaceCount();
		List<FaceDraw> faces = new ArrayList<>(faceCount);
		int[] faceIndices1 = model.getFaceIndices1();
		int[] faceIndices2 = model.getFaceIndices2();
		int[] faceIndices3 = model.getFaceIndices3();
		int[] faceColors1 = model.getFaceColors1();
		int[] faceColors2 = model.getFaceColors2();
		int[] faceColors3 = model.getFaceColors3();
		short[] unlitFaceColors = model.getUnlitFaceColors();
		byte[] transparencies = model.getFaceTransparencies();
		short[] textures = model.getFaceTextures();
		float[] modelY = Float.isFinite(bodyBottom) ? model.getVerticesY() : null;
		int textureStateHash = 1;
		int lightBoostPercent = SpriteBrightness.effectiveLightBoostPercent(client, config, model);

		for (int face = 0; face < faceCount; face++)
		{
			int a = faceIndices1[face];
			int b = faceIndices2[face];
			int c = faceIndices3[face];
			if (SpriteColors.isInvisibleFace(face, faceColors3, transparencies))
			{
				continue;
			}
			if (modelY != null && Math.max(modelY[a], Math.max(modelY[b], modelY[c])) > bodyBottom)
			{
				continue;
			}
			if (cullBackFaces && SpriteGeometry.isBackFace(spriteX, spriteY, spriteDepth, a, b, c))
			{
				continue;
			}

			int faceTransparency = SpriteColors.faceTransmittance(face, transparencies);
			int textureId = textures != null && face < textures.length ? Short.toUnsignedInt(textures[face]) : 0xFFFF;
			int rawColor = SpriteColors.resolveFaceArgb(face, faceColors1, faceColors2, faceColors3,
				unlitFaceColors, 255 - faceTransparency, textureId == 0xFFFF ? model : null);
			if (SpriteColors.isSkippedCapeArtifactFaceColor(rawColor))
			{
				continue;
			}
			int alpha = 255 - SpriteColors.combineTransmittance(faceTransparency, modelTransparency);
			int color = SpriteColors.applyLightBoost((alpha << 24) | (rawColor & 0xFFFFFF), lightBoostPercent);

			double depth = (spriteDepth[a] + spriteDepth[b] + spriteDepth[c]) / 3.0;
			TextureSample sample = null;
			TextureUvs uvs = null;
			if (textureId != 0xFFFF)
			{
				sample = textureResolver.resolveTextureSample(textureId, nowMillis, request.animatedTextureId);
				uvs = textureResolver.computeTextureUvs(model, face);
				if (sample != null && uvs != null)
				{
					textureStateHash = 31 * textureStateHash + sample.stateHash;
				}
				else
				{
					sample = null;
					uvs = null;
				}
			}
			faces.add(new FaceDraw(
				Math.round(spriteX[a]), Math.round(spriteY[a]),
				Math.round(spriteX[b]), Math.round(spriteY[b]),
				Math.round(spriteX[c]), Math.round(spriteY[c]),
				color, depth, sample, uvs));
		}

		return faces.isEmpty() ? null : new BuiltFaces(faces, SpriteGeometry.computeBounds(faces), textureStateHash);
	}

	private RenderResult renderRenderableBillboard(RenderRequest request, FrameUpdatePlan plan, SpriteShadowType shadowType)
	{
		if (request.localPoint == null) return null;
		Renderable renderable = request.renderable;
		Model model = request.model;
		if (model != null && model.getTransparency() == (byte) 255)
		{
			billboardCache.remove(renderable);
			return null;
		}
		long now = System.currentTimeMillis();
		CachedBillboard cached = billboardCache.get(renderable);
		if (renderable instanceof Projectile)
		{
			RetroProjectile star = retroProjectiles.resolve((Projectile) renderable);
			if (star != null)
			{
				if (cached == null || cached.image != star.image)
				{
					Rectangle bounds = star.bounds();
					double quality = plan == null ? renderQualityScale() : plan.qualityScale;
					SpriteCacheKey key = buildCacheKey(request, outlinePadding(quality), quality, 0, now);
					cached = new CachedBillboard(key, bounds, bounds, new SpriteCapture(star.image, null),
						now, ModelBounds.sample(model, true), 0);
					billboardCache.put(renderable, cached);
				}
				if (plan != null && !plan.isCompleted()) plan.partSucceeded(renderable);
				RenderResult result = drawCachedBillboard(request, cached, now, null);
				retroProjectiles.trace((Projectile) renderable, result == null ? "star clipped" : star.name());
				return result;
			}
			retroProjectiles.trace((Projectile) renderable, "ordinary sprite");
			if (cached != null && (cached.image == RetroProjectile.RANGE.image || cached.image == RetroProjectile.MAGE.image))
				cached = null;
		}
		int vertexCount = model == null ? 0 : model.getVerticesCount();
		if (vertexCount <= 0)
			return renderable instanceof Actor ? drawCachedBillboard(request, cached, now, null) : null;
		if (plan == null || plan.isCompleted())
			return drawCachedBillboard(request, cached, now, null);

		float lowestY = spriteVertices.transform(model, vertexCount, request.relativeYaw, request.relativePitch, 0, 0);
		float bodyBottom = renderable instanceof NPC ? SpriteGeometry.airborneBodyBottom(model) : Float.NaN;
		// Let the ground shadow renderer handle the shadow independently of the sprite.
		if (Float.isFinite(bodyBottom)) lowestY = bodyBottom;

		BuiltFaces built = buildFacesWithFallback(request, spriteVertices, now, bodyBottom);
		if (built == null) return drawCachedBillboard(request, cached, now, null);
		Rectangle sourceBounds = built.bounds;

		int padding = outlinePadding(plan.qualityScale);
		Rectangle imageBounds = SpriteGeometry.expandedBounds(sourceBounds, padding);
		DrawGeometry preview = buildDrawGeometry(request, renderable, imageBounds, sourceBounds, lowestY, request.relativePitch);
		if (preview == null) return drawCachedBillboard(request, cached, now, null);

		SpriteCacheKey key = buildCacheKey(request, padding, plan.qualityScale, built.textureStateHash, now);
		if (plan.forced || needsCapture(cached, key, imageBounds, now))
		{
			plan.redrawReasons.addAll(RedrawReason.cacheChanges(cached, key, imageBounds, now));
			SpriteCapture capture = renderBillboardImage(built.faces, imageBounds, plan.qualityScale, shadowType);
			if (capture == null) return drawCachedBillboard(request, cached, now, null);

			ModelBounds modelBounds = ModelBounds.sample(model, renderable instanceof Projectile);
			cached = new CachedBillboard(key, imageBounds, sourceBounds, capture, now, modelBounds, lowestY);
			debug.recordBillboardRedraw(cached, plan.redrawReasons);
			billboardCache.put(renderable, cached);
			actorResizeObservations.remove(renderable);
		}
		else
		{
			cached.touch(now);
			if (!imageBounds.equals(cached.bounds) || !sourceBounds.equals(cached.contentBounds)
				|| (renderable instanceof NPC && Float.compare(lowestY, cached.lowestY) != 0))
			{
				preview = null;
			}
		}
		plan.partSucceeded(renderable);
		return drawCachedBillboard(request, cached, -1L, preview);
	}

	RenderResult drawCachedBillboard(RenderRequest request, CachedBillboard cached, long touchMillis,
		DrawGeometry reusableGeometry)
	{
		if (cached == null) return null;
		if (touchMillis >= 0L)
		{
			cached.touch(touchMillis);
		}

		DrawGeometry geometry = reusableGeometry != null ? reusableGeometry
			: buildCachedDrawGeometry(request, cached);
		if (geometry == null) return null;
		RenderResult result = new RenderResult(geometry, cached.image, cached.bounds);
		result.rowSpans = cached.rowSpans;
		return result;
	}

	DrawGeometry buildCachedDrawGeometry(RenderRequest request, CachedBillboard cached)
	{
		return buildDrawGeometry(request, request.renderable, cached.bounds, cached.contentBounds,
			cached.lowestY, cached.key.relativePitch);
	}

	private void prepareShadows(List<PreparedDraw> draws, Rectangle viewport)
	{
		int remaining = Math.max(0, Math.min(256, config.maxShadows()));
		Color color = config.shadowColor();
		if (remaining == 0 || color.getAlpha() == 0 || config.shadowType() == SpriteShadowType.OFF)
		{
			shadowCasters.clear();
			return;
		}
		ShadowLighting lighting = config.shadowLighting();
		LocalPoint lantern = lanternPlayerLocation(lighting);
		double yaw = cameraYawRadians();
		boolean gpu = client.isGpu();
		double cameraX = gpu ? client.getCameraFpX() : client.getCameraX();
		double cameraY = gpu ? client.getCameraFpY() : client.getCameraY();
		shadowCandidates.clear();
		for (PreparedDraw draw : draws)
		{
			Renderable renderable = draw.request.renderable;
			GroundItemPile pile = groundPiles.get(renderable);
			if (pile != null && pile.top().renderable != renderable)
			{
				continue;
			}
			CachedBillboard cached = billboardCache.get(renderable);
			if (cached == null || cached.shadow == null)
			{
				continue;
			}
			LocalPoint point = draw.request.localPoint;
			if (point == null) continue;
			double dx = point.getX() - cameraX, dy = point.getY() - cameraY;
			draw.shadowDistanceSquared = dx * dx + dy * dy;
			shadowCandidates.add(draw);
		}
		if (shadowCandidates.size() > remaining)
		{
			shadowCandidates.sort(Comparator
				.comparingDouble((PreparedDraw draw) -> draw.shadowDistanceSquared)
				.thenComparing(draw -> !shadowCasters.contains(draw.request.renderable))
				.thenComparingLong(draw -> draw.stableCasterOrder)
				.thenComparingInt(draw -> System.identityHashCode(draw.request.renderable)));
		}
		shadowCasters.clear();
		for (PreparedDraw draw : shadowCandidates)
		{
			Renderable renderable = draw.request.renderable;
			draw.shadow = projectShadow(draw, billboardCache.get(renderable), lighting, lantern, yaw, color, viewport);
			if (draw.shadow != null)
			{
				shadowCasters.add(renderable);
				if (--remaining == 0) break;
			}
		}
		shadowCandidates.clear();
	}

	boolean castsShadow(Renderable renderable)
	{
		return shadowCasters.contains(renderable);
	}

	private RenderResult projectShadow(PreparedDraw draw, CachedBillboard cached,
		ShadowLighting lighting, LocalPoint lantern, double yaw, Color color, Rectangle viewport)
	{
		RenderRequest request = draw.request;
		ActorGroundAnchor actorGround = request.renderable instanceof Actor ? actorGroundAnchor((Actor) request.renderable) : null;
		SpriteShadowMask mask = cached.shadow;
		DrawGeometry geometry;
		if (lighting == ShadowLighting.DIRECTIONAL_DOWN)
		{
			CanvasPoint ground = actorGround != null ? actorGround.canvas
				: depthCalculator.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset);
			if (ground == null) return null;
			geometry = actorGround != null
				? ShadowProjection.downward(mask, draw.geometry, lighting, ground)
				: ShadowProjection.downward(mask, draw.geometry, lighting, ground.depth);
		}
		else
		{
			mask = mask.directionalCaster();
			if (mask == null) return null;
			ShadowLightVector light = lightVector(lighting, request, lantern, yaw);
			LocalPoint location = actorGround != null ? actorGround.localPoint : request.localPoint;
			if (location == null) return null;
			double groundZ = actorGround != null ? actorGround.height : SceneProjection.worldHeight(
				Perspective.getTileHeight(client, location, request.plane), request.verticalOffset);
			double unit = cached.bounds.width / (double) cached.image.getWidth();
			geometry = ShadowProjection.ground(mask, draw.geometry, depthCalculator,
				location.getX(), location.getY(), groundZ, unit, ActorWorldPlane.viewingBearing(client, location),
				light, actorGround != null ? actorGround.canvas : null);
		}
		return geometry != null && viewport.intersects(geometry.bounds)
			? new RenderResult(geometry, mask.tinted(color), cached.bounds) : null;
	}

	private LocalPoint lanternPlayerLocation(ShadowLighting lighting)
	{
		return lighting == ShadowLighting.PLAYER_LANTERN
			? WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer()) : null;
	}
	private double cameraYawRadians()
	{
		return client.isGpu() ? client.getCameraFpYaw() : client.getCameraYaw()*Math.PI*2/Perspective.SINE14.length;
	}
	private ShadowLightVector lightVector(ShadowLighting lighting, RenderRequest request, LocalPoint player, double yaw)
	{
		if (lighting == ShadowLighting.PLAYER_LANTERN)
		{
			return ShadowLightVector.lantern(request.localPoint, player);
		}
		return ShadowLightVector.resolve(lighting, 0, 0, Double.NaN, Double.NaN, yaw);
	}

	private SpriteCacheKey buildCacheKey(RenderRequest request, int padding, double scale, int textureHash, long now)
	{
		return SpriteCacheKey.create(request, config, padding, config.billboardColorBands(), qualityKey(scale), textureHash,
			textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, now),
			SpriteBrightness.effectiveLightBoostPercent(client, config, request.model));
	}

	private Rectangle projectileBounds(Projectile projectile, Rectangle bounds)
	{
		ProjectilePosition position = retroProjectiles.position(projectile);
		if (position == null) return ProjectileGeometry.drawBounds(depthCalculator, projectile, bounds, client.getScale());
		return SpriteGeometry.projectedDrawBounds(bounds,
			depthCalculator.projectCanvasPoint(position.x, position.y, position.z), client.getScale());
	}

	DrawGeometry buildDrawGeometry(RenderRequest request, Renderable renderable,
		Rectangle billboardBounds, Rectangle contentBounds, float lowestY, int capturedPitch)
	{
		boolean actor = renderable instanceof Actor;
		Actor owner = actor ? (Actor) renderable : request.attachmentOwner;
		boolean worldPlane = owner != null && config.enableActorWorldPlaneProjection();
		double actorHeight = owner != null && request.localPoint != null ? actorWorldHeight(owner, request) : Double.NaN;
		if (request.attachmentOwner != null)
		{
			// Move both bounds in actor space. The world plane supplies its own pitch.
			int lift = worldPlane ? request.attachmentLift : EffectGeometry.projectedLift(request.attachmentLift, capturedPitch);
			if (lift != 0)
			{
				billboardBounds = new Rectangle(billboardBounds);
				contentBounds = new Rectangle(contentBounds);
				billboardBounds.translate(0, -lift);
				contentBounds.translate(0, -lift);
			}
		}
		CanvasPoint flightGround = null;
		if (renderable instanceof NPC && Float.isFinite(lowestY))
		{
			ActorGroundAnchor ground = actorGroundAnchor((NPC) renderable);
			// Model Y increases downward. A negative lowest Y can encode flight even
			// when RuneLite reports no animation height offset.
			if (ground != null && ground.localPoint.equals(request.localPoint) && actorHeight + lowestY < ground.height)
			{
				flightGround = ground.canvas;
			}
		}
		if (worldPlane)
		{
			LocalPoint location = request.localPoint;
			if (location == null) return null;
			DrawGeometry projected = ActorWorldPlane.project(depthCalculator, location, actorHeight,
				ActorWorldPlane.viewingBearing(client, location), billboardBounds, contentBounds, flightGround, lowestY);
			return visibleGeometry(request, projected);
		}
		// Scenery and items must keep the cached sprite's scale independent of
		// mutable model height. Effects retain their specialized anchors below.
		boolean modelOrigin = !(renderable instanceof Projectile)
			&& !(renderable instanceof ActorSpotAnim) && !(renderable instanceof GraphicsObject);
		CanvasPoint base = owner != null && request.localPoint != null
			? depthCalculator.projectCanvasPoint(request.localPoint.getX(), request.localPoint.getY(), actorHeight)
			: modelOrigin ? depthCalculator.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset) : null;
		double canvasScale = client.getScale();
		Rectangle drawRect = renderable instanceof Projectile
			? projectileBounds((Projectile) renderable, billboardBounds)
			: modelOrigin || owner != null
				? SpriteGeometry.projectedDrawBounds(billboardBounds, base, canvasScale)
				: buildLegacyDrawRect(request, renderable, billboardBounds);
		if (drawRect == null)
		{
			return null;
		}
		if (request.verticalAnchor == VerticalAnchor.GROUND_CONTACT)
		{
			Point groundPoint = base != null
				? new Point((int) Math.round(base.x), (int) Math.round(base.y))
				: Perspective.localToCanvas(client, request.localPoint, request.plane, request.verticalOffset);
			drawRect = alignGroundContact(drawRect, billboardBounds, contentBounds, groundPoint);
			if (drawRect == null)
			{
				return null;
			}
		}

		DrawGeometry geometry;
		if (owner != null && base != null)
		{
			double slope = SpriteGeometry.projectionShearSlope(base.verticalRight, base.verticalUp);
			if (flightGround != null)
			{
				// Locate the flight pivot in the held image, then translate the
				// sprite without changing its scale or shear.
				int pitch = Math.floorMod(capturedPitch, BILLBOARD_FULL_CIRCLE);
				double pivotY = lowestY * (Perspective.COSINE14[pitch] / 65536.0d);
				double scaleY = drawRect.height / (double) billboardBounds.height;
				double scaleX = drawRect.width / (double) billboardBounds.width;
				double flightX = drawRect.x - billboardBounds.x * scaleX - pivotY * scaleY * slope;
				double flightY = drawRect.y + (pivotY - billboardBounds.y) * scaleY;
				double blend = depthCalculator.overheadBlend();
				drawRect.translate((int) Math.round((flightGround.x - flightX) * blend),
					(int) Math.round((flightGround.y - flightY) * blend));
			}
			geometry = DrawGeometry.actorSkew(drawRect, billboardBounds, contentBounds, slope);
		}
		else
		{
			geometry = DrawGeometry.rectangular(drawRect);
		}
		return visibleGeometry(request, geometry);
	}

	private DrawGeometry visibleGeometry(RenderRequest request, DrawGeometry geometry)
	{
		if (geometry == null) return null;
		Rectangle bounds = geometry.bounds;
		return isOutsideViewport(bounds.x, bounds.y, bounds.width, bounds.height) && canCullBodyAlone(request, bounds)
			? null : geometry;
	}

	private double actorWorldHeight(Actor actor, RenderRequest request)
	{
		if (Double.isFinite(request.resolvedWorldHeight))
		{
			return request.resolvedWorldHeight;
		}
		ActorGroundAnchor ground = actorGroundAnchor(actor);
		double tileHeight;
		if (ground != null && request.localPoint.equals(ground.localPoint))
		{
			tileHeight = ground.height;
		}
		else if (actor.getWorldView() != null && actor.getWorldView().isTopLevel())
		{
			tileHeight = Perspective.getFootprintTileHeight(client, request.localPoint, request.plane,
				Math.max(1, actor.getFootprintSize()));
		}
		else
		{
			tileHeight = Perspective.getTileHeight(client, request.localPoint, request.plane);
		}
		return SceneProjection.worldHeight(tileHeight, request.verticalOffset);
	}

	static Rectangle alignGroundContact(
		Rectangle drawRect,
		Rectangle imageBounds,
		Rectangle contentBounds,
		Point groundPoint)
	{
		if (drawRect == null || imageBounds == null || imageBounds.isEmpty()
			|| contentBounds == null || contentBounds.isEmpty() || groundPoint == null
			|| drawRect.height <= 0)
		{
			return drawRect;
		}

		double scaleY = drawRect.height / (double) imageBounds.height;
		double contentBottomOffset = (contentBounds.getMaxY() - imageBounds.y) * scaleY;
		if (!Double.isFinite(contentBottomOffset))
		{
			return drawRect;
		}

		return new Rectangle(
			drawRect.x,
			(int) Math.round(groundPoint.getY() - contentBottomOffset),
			drawRect.width,
			drawRect.height);
	}

	private Rectangle buildLegacyDrawRect(RenderRequest request, Renderable renderable, Rectangle billboardBounds)
	{
		LocalPoint location = request.localPoint;
		int plane = request.plane, offset = request.verticalOffset, height = renderable.getModelHeight();
		Point base = Perspective.localToCanvas(client, location, plane, offset);
		Point center = Perspective.localToCanvas(client, location, plane, offset + height / 2);
		Point top = Perspective.localToCanvas(client, location, plane, offset + height);
		// Scale by camera-forward depth in model space so effects and occlusion rays agree.
		double depth = depthCalculator.cameraForwardDepth(location, plane, offset + height / 2.0);
		int drawHeight = SpriteGeometry.isUsableDistance(depth)
			? SpriteGeometry.scaledSize(billboardBounds.height, client.getScale() / depth) : 0;
		if (drawHeight <= 0) drawHeight = SpriteGeometry.projectedHeight(base, top);

		Point anchor = drawAnchorPoint(request, base, center, top);
		Rectangle modelBounds = drawHeight <= 0 || anchor == null ? projectedModelCanvasBounds(request) : null;
		if (drawHeight <= 0) drawHeight = fallbackDrawHeight(modelBounds);
		int drawWidth = SpriteGeometry.aspectWidth(billboardBounds, drawHeight);
		int sourceY = billboardBounds.y;
		if (anchor == null)
		{
			anchor = modelBounds != null && !modelBounds.isEmpty()
				? new Point(modelBounds.x + modelBounds.width / 2, modelBounds.y + modelBounds.height / 2)
				: viewportCenterPoint();
			sourceY += billboardBounds.height / 2;
		}

		int x = anchor.getX(), y = anchor.getY();
		if (!SpriteGeometry.isUsableCanvasCoordinate(x) || !SpriteGeometry.isUsableCanvasCoordinate(y)
			|| !SpriteGeometry.isUsableDrawSize(drawWidth, drawHeight)) return null;
		double originX = -billboardBounds.x * (drawWidth / (double) billboardBounds.width);
		double originY = -sourceY * (drawHeight / (double) billboardBounds.height);
		return new Rectangle((int) Math.round(x - originX), (int) Math.round(y - originY), drawWidth, drawHeight);
	}

	private int fallbackDrawHeight(Rectangle projectedModelBounds)
	{
		if (projectedModelBounds != null && projectedModelBounds.height > 0)
		{
			return Math.min(FALLBACK_MAX_DRAW_SIZE, Math.max(1, projectedModelBounds.height));
		}

		int viewportHeight = Math.max(1, client.getViewportHeight());
		return Math.min(FALLBACK_MAX_DRAW_SIZE, Math.max(viewportHeight * 2, 1));
	}

	private Point viewportCenterPoint()
	{
		return new Point(
			client.getViewportXOffset() + (Math.max(1, client.getViewportWidth()) / 2),
			client.getViewportYOffset() + (Math.max(1, client.getViewportHeight()) / 2)
		);
	}

	private Point drawAnchorPoint(RenderRequest request, Point base, Point center, Point top)
	{
		if (request.verticalAnchor == VerticalAnchor.CENTER)
		{
			if (center != null) return center;
			if (base != null && top != null)
			{
				return new Point((base.getX() + top.getX()) / 2, (base.getY() + top.getY()) / 2);
			}
		}
		else if (base == null && center != null && top != null)
		{
			return new Point(center.getX() * 2 - top.getX(), center.getY() * 2 - top.getY());
		}
		return base != null ? base : center != null ? center : top;
	}

	private int outlinePadding()
	{
		return config.enableBillboardHighlightOutline()
			|| config.enableBillboardShadowOutline()
			|| config.enableBillboardSpriteOutline()
			|| (config.shadowType() != SpriteShadowType.OFF)
			? OUTLINE_PADDING
			: 0;
	}

	private int outlinePadding(double qualityScale)
	{
		return RenderQuality.rasterSafePadding(outlinePadding(), qualityScale);
	}

	private boolean hasAnyEdgeEffect()
	{
		return outlinePadding() > 0
			|| config.enableBillboardHighlightInline()
			|| config.enableBillboardShadowInline()
			|| config.enableBillboardSpriteInline();
	}

	private ObjectObservation buildObservedTileObject(TileObject tileObject)
	{
		ObjectObservation replacement = modelCompatibility == null ? null : modelCompatibility.observed(tileObject);
        return replacement != null ? replacement : ObjectObservationBuilder.build(tileObject);
	}

	private int modelWorldHeight(RenderRequest request, int localX, int localY, float vertexY)
	{
		if (request == null || !Float.isFinite(vertexY))
		{
			return 0;
		}

		// Model Y is signed in RuneLite model space: negative values are above
		// the model origin. Height offsets use the same upward-positive convention
		// as Perspective.localToCanvas, so both are subtracted from world z.
		if (Double.isFinite(request.resolvedWorldHeight)) return (int) Math.round(request.resolvedWorldHeight + vertexY);
		return (int) Math.round(SceneProjection.worldHeight(
			tileHeightAt(localX, localY, request.plane), request.verticalOffset) + vertexY);
	}

	private int tileHeightAt(int localX, int localY, int plane)
	{
		return Perspective.getTileHeight(client, new LocalPoint(localX, localY), plane);
	}

}
