package com.kierenboal.npcsnap;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.features.GroundItemBillboard;
import com.kierenboal.npcsnap.features.GroundItemBillboardTracker;
import com.kierenboal.npcsnap.features.ActorOverheadRenderer;
import com.kierenboal.npcsnap.features.SkillingThoughtBubbleOverlay;
import com.kierenboal.npcsnap.export.BillboardExportAngles;
import com.kierenboal.npcsnap.export.BillboardExportAnimationFrames;
import com.kierenboal.npcsnap.export.BillboardExportBatch;
import com.kierenboal.npcsnap.export.BillboardExportFrame;
import com.kierenboal.npcsnap.export.BillboardExportPaths;
import com.kierenboal.npcsnap.export.BillboardObjectExportTarget;
import com.kierenboal.npcsnap.export.BillboardObjectExportResolver;
import com.kierenboal.npcsnap.occlusion.BillboardOcclusionDebugSampler;
import com.kierenboal.npcsnap.occlusion.BillboardOcclusionMask;
import com.kierenboal.npcsnap.occlusion.BillboardOcclusionQuality;
import com.kierenboal.npcsnap.occlusion.BillboardWorldOcclusionCollector;
import com.kierenboal.npcsnap.occlusion.BillboardSceneVisibility;
import com.kierenboal.npcsnap.occlusion.BillboardNpcSurfaceOcclusion;
import com.kierenboal.npcsnap.rendering.BillboardModelBounds;
import com.kierenboal.npcsnap.rendering.ActorWorldPlane;
import com.kierenboal.npcsnap.rendering.BillboardAngleUtils;
import com.kierenboal.npcsnap.rendering.BillboardCanvasPoint;
import com.kierenboal.npcsnap.rendering.BillboardColorUtils;
import com.kierenboal.npcsnap.rendering.BillboardBrightness;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardDepthSurface;
import com.kierenboal.npcsnap.rendering.BillboardDrawGeometry;
import com.kierenboal.npcsnap.rendering.BillboardFaceRasterizer;
import com.kierenboal.npcsnap.rendering.BillboardFrameBuffer;
import com.kierenboal.npcsnap.rendering.BillboardGeometryUtils;
import com.kierenboal.npcsnap.rendering.BillboardOrientationCalculator;
import com.kierenboal.npcsnap.rendering.BillboardOutlineRenderer;
import com.kierenboal.npcsnap.rendering.ScreenFade;
import com.kierenboal.npcsnap.rendering.SpriteShadowRenderer;
import com.kierenboal.npcsnap.rendering.SpriteCapture;
import com.kierenboal.npcsnap.rendering.SpriteShadowMask;
import com.kierenboal.npcsnap.rendering.ShadowLightVector;
import com.kierenboal.npcsnap.rendering.ShadowProjection;
import com.kierenboal.npcsnap.rendering.ActorGroundAnchor;
import com.kierenboal.npcsnap.rendering.ShadowExportImage;
import com.kierenboal.npcsnap.rendering.BillboardPaintOrder;
import com.kierenboal.npcsnap.rendering.BillboardProjectileGeometry;
import com.kierenboal.npcsnap.rendering.BillboardRenderQuality;
import com.kierenboal.npcsnap.rendering.BillboardRenderRequest;
import com.kierenboal.npcsnap.rendering.BillboardRenderRequestFactory;
import com.kierenboal.npcsnap.rendering.BillboardRenderResult;
import com.kierenboal.npcsnap.rendering.BillboardTextureResolver;
import com.kierenboal.npcsnap.state.FrameRenderableTracker;
import com.kierenboal.npcsnap.rendering.BuiltFaces;
import com.kierenboal.npcsnap.rendering.FaceDraw;
import com.kierenboal.npcsnap.rendering.NpcSnapColorBanding;
import com.kierenboal.npcsnap.rendering.PreparedBillboardDraw;
import com.kierenboal.npcsnap.rendering.OwnedModel;
import com.kierenboal.npcsnap.rendering.TextureSample;
import com.kierenboal.npcsnap.rendering.TextureUvs;
import com.kierenboal.npcsnap.rendering.VerticalAnchor;
import com.kierenboal.npcsnap.state.BillboardCacheKey;
import com.kierenboal.npcsnap.state.BillboardCacheStore;
import com.kierenboal.npcsnap.state.BillboardPerformanceMetrics;
import com.kierenboal.npcsnap.state.BillboardPerformanceMetrics.Timer;
import com.kierenboal.npcsnap.state.BillboardRedrawReason;
import com.kierenboal.npcsnap.state.BillboardUpdateQueue;
import com.kierenboal.npcsnap.state.BillboardUpdateScheduler;
import com.kierenboal.npcsnap.state.BillboardUpdateScore;
import com.kierenboal.npcsnap.state.BillboardUpdateState;
import com.kierenboal.npcsnap.state.BillboardVisibilityState;
import com.kierenboal.npcsnap.state.CachedBillboard;
import com.kierenboal.npcsnap.state.FrameUpdatePlan;
import com.kierenboal.npcsnap.state.QueuedBillboardTarget;
import com.kierenboal.npcsnap.state.UpdateHeuristicSnapshot;
import com.kierenboal.npcsnap.targeting.ActorStackTracker;
import com.kierenboal.npcsnap.targeting.BillboardClassificationDebug;
import com.kierenboal.npcsnap.targeting.ActorDrawOrderTracker;
import com.kierenboal.npcsnap.targeting.BillboardInteractionState;
import com.kierenboal.npcsnap.targeting.BillboardHoverInteractionResolver;
import com.kierenboal.npcsnap.targeting.BillboardTarget;
import com.kierenboal.npcsnap.targeting.BillboardTargetEligibility;
import com.kierenboal.npcsnap.targeting.BillboardTargetKey;
import com.kierenboal.npcsnap.targeting.BillboardTargetType;
import com.kierenboal.npcsnap.targeting.ClassifiedObjectType;
import com.kierenboal.npcsnap.targeting.CollectedCandidates;
import com.kierenboal.npcsnap.targeting.EffectDedupKey;
import com.kierenboal.npcsnap.targeting.ObjectClassifier;
import com.kierenboal.npcsnap.targeting.ObjectRenderablePart;
import com.kierenboal.npcsnap.targeting.ObservedTileObject;
import com.kierenboal.npcsnap.targeting.ObservedTileObjectBuilder;
import com.kierenboal.npcsnap.targeting.OccupiedTileKey;
import com.kierenboal.npcsnap.targeting.WorldViewLocationResolver;
import com.kierenboal.npcsnap.targeting.BillboardWorldViewVisibility;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Hitsplat;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.GameObject;
import com.kierenboal.npcsnap.targeting.SceneryCategories;
import com.kierenboal.npcsnap.targeting.SceneryCategory;
import com.kierenboal.npcsnap.targeting.StaticScenerySprites;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.MenuEntry;
import net.runelite.api.Tile;
import net.runelite.api.ItemLayer;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import lombok.extern.slf4j.Slf4j;

@Slf4j
class NpcBillboardOverlay extends Overlay
{
	private static final int BILLBOARD_FULL_CIRCLE = BillboardAngleUtils.BILLBOARD_FULL_CIRCLE;
	private final SpriteShadowRenderer.Scratch shadowScratch =
		new SpriteShadowRenderer.Scratch();
	private static final int OUTLINE_PADDING = 1;
	private static final int FALLBACK_MAX_DRAW_SIZE = 8192;
	private static final double INVENTORY_GROUND_ITEM_MIN_ZOOM_SCALE = 0.75d;
	private static final double INVENTORY_GROUND_ITEM_MAX_ZOOM_SCALE = 1.5d;
	private final Client client;
	private final ItemManager itemManager;
	private final NpcSnapConfig config;
	private final NpcSnapDebug debug;
	private final BillboardDepthCalculator depthCalculator;
	private final BillboardWorldOcclusionCollector worldOcclusionCollector;
	private WorldView occlusionWorldView;
	private final BillboardOrientationCalculator orientationCalculator;
	private final BillboardCacheStore billboardCache = new BillboardCacheStore();
	private final BillboardTextureResolver textureResolver;
	private final BillboardPerformanceMetrics performanceMetrics = new BillboardPerformanceMetrics();
	private final GroundItemBillboardTracker groundItemTracker = new GroundItemBillboardTracker();
	private final Map<Renderable, GroundItemPile> groundPiles = new IdentityHashMap<>();
	private final Set<GroundItemPile> drawableGroundPiles = IdentitySets.create();
	private final Map<TileObject, ObservedTileObject> observedTileObjects = new IdentityHashMap<>();
	private final Map<TileObject, ObservedTileObject> visibleTileObjects = new IdentityHashMap<>();
	private final Object observedTileObjectsLock = new Object();
	private final Map<Renderable, BillboardTarget> activeRenderableTargets = new IdentityHashMap<>();
	private final BillboardVisibilityState visibility = new BillboardVisibilityState();
	private final FrameRenderableTracker<Renderable> sceneRenderables = new FrameRenderableTracker<>();
	private final FrameRenderableTracker<TileObject> suppressedTileObjects = new FrameRenderableTracker<>();
	private final StaticScenerySprites staticScenery = new StaticScenerySprites();
	private final SceneryCategories sceneryCategories;
	private volatile boolean gpuScenery;
	private final BillboardUpdateQueue updateQueue = new BillboardUpdateQueue();
	private final BillboardClassificationDebug classificationDebug;
	private final Map<BillboardTargetKey, BillboardUpdateState> billboardUpdateStates = new HashMap<>();
	private final Map<BillboardTargetKey, FrameUpdatePlan> frameUpdatePlans = new HashMap<>();
	private final Map<BillboardTargetKey, UpdateHeuristicSnapshot> frameSnapshots = new HashMap<>();
	private final Map<Actor, ActorFrameObservation> frameActorObservations = new IdentityHashMap<>();
	private final Map<Actor, ActorGroundAnchor> frameGroundAnchors = new IdentityHashMap<>();
	private boolean groundAnchorsActive;
	private final Set<BillboardTargetKey> compositeResizes = new HashSet<>();
	private final Map<Actor, Boolean> actorResizeObservations = new IdentityHashMap<>();
	private final BillboardOutlineRenderer.Scratch outlineScratch = new BillboardOutlineRenderer.Scratch();

	private final BillboardOcclusionMask occlusionMask = new BillboardOcclusionMask();
	private float[] spriteXScratch = new float[0];
	private float[] spriteYScratch = new float[0];
	private float[] spriteDepthScratch = new float[0];
	private final BillboardFrameBuffer frameBuffer = new BillboardFrameBuffer(occlusionMask, this::billboardDepthSurface);
	private final BillboardOcclusionDebugSampler occlusionDebugSampler = new BillboardOcclusionDebugSampler(occlusionMask, this::billboardDepthSurface);
	private final Set<Renderable> shadowCasters = IdentitySets.create();
	private final List<PreparedBillboardDraw> shadowCandidates = new ArrayList<>();
	private int activeBillboardsGameCycle = Integer.MIN_VALUE;
	private final BillboardInteractionState interactionState = new BillboardInteractionState();
	private final ActorStackTracker actorStackTracker = new ActorStackTracker();
	private final ActorDrawOrderTracker actorDrawOrderTracker = new ActorDrawOrderTracker();
	private int lastEffectiveLightBoostPercent = Integer.MIN_VALUE;
	private int lastEffectiveRetroNpcSwapperBrightness = Integer.MIN_VALUE;
	private final BillboardRenderRequestFactory requestFactory;
	private final BillboardSceneVisibility sceneVisibility;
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
	private final BillboardWorldViewVisibility worldViewVisibility;

	NpcBillboardOverlay(Client client, ItemManager itemManager, NpcSnapConfig config, NpcSnapDebug debug, BillboardSceneVisibility sceneVisibility)
	{
		this(client, itemManager, config, debug, sceneVisibility, null);
	}

	@Inject
	NpcBillboardOverlay(Client client, ItemManager itemManager, NpcSnapConfig config, NpcSnapDebug debug, BillboardSceneVisibility sceneVisibility, BillboardWorldViewVisibility worldViewVisibility)
	{
		this.client = client;
		this.sceneVisibility = sceneVisibility;
		this.worldViewVisibility = worldViewVisibility;
		this.itemManager = itemManager;
		this.config = config;
		this.debug = debug;
		this.depthCalculator = new BillboardDepthCalculator(client);
		this.sceneryCategories = new SceneryCategories(client);
		this.textureResolver = new BillboardTextureResolver(client);
		this.worldOcclusionCollector = new BillboardWorldOcclusionCollector(client, config, depthCalculator, log, sceneVisibility, textureResolver);
		this.orientationCalculator = new BillboardOrientationCalculator(client, config);
		this.requestFactory = new BillboardRenderRequestFactory(
			client, config, debug, orientationCalculator);
		this.targetEligibility = new BillboardTargetEligibility(
			client, config, requestFactory, this::projectedModelCanvasBounds,
			this::isRenderedCenterInFront, this::isRenderedVertexInFront);
		this.classificationDebug = new BillboardClassificationDebug(client, config, log);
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
			List<BillboardTarget> visibleTargets;
			try (Timer timer = performanceMetrics.time("Find visible targets"))
			{
				visibleTargets = getVisibleTargets(worldView);
			}

			interactionState.update(client, groundItemTracker.entries());
			frameUpdatePlans.clear();
			frameSnapshots.clear();
			frameActorObservations.clear();
			compositeResizes.clear();
			List<PreparedBillboardDraw> preparedDraws = new ArrayList<>(visibleTargets.size());
			prepareTargetDraws(visibleTargets, preparedDraws);
			preparedDraws.removeIf(draw ->
			{
				GroundItemPile pile = groundPiles.get(draw.request.renderable);
				return pile != null && !drawableGroundPiles.contains(pile);
			});
			Set<TileObject> drawableScenery = IdentitySets.create();
			for (PreparedBillboardDraw draw : preparedDraws)
			{
				if (draw.occlusionIgnoredTileObject != null && draw.image != null && draw.bounds != null && !draw.bounds.isEmpty())
				{
					drawableScenery.add(draw.occlusionIgnoredTileObject);
				}
			}
			if (modelCompatibility != null)
			{
				drawableScenery.removeIf(modelCompatibility::replaces);
				// Warm the sprite cache while the original stand-ins are still drawing.
				preparedDraws.removeIf(draw -> modelCompatibility.isStandIn(draw.request.renderable)
					&& !modelCompatibility.suppressesStandIns(draw.occlusionIgnoredTileObject));
			}
			try (Timer timer = performanceMetrics.time("Update static scenery"))
			{
				staticScenery.update(drawableScenery, client.getDrawCallbacks());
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
		if (!active) frameBuffer.clearHighlight();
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
	}

	private void clearActiveState()
	{
		worldOcclusionCollector.clear();
		activeRenderableTargets.clear();
		actorStackTracker.clear();
		actorDrawOrderTracker.clear();
		worldOcclusionCollector.clearInterest();
		clearInteractionState();
		clearActiveSelections();
		clearRenderQueue();
		clearActiveSnapshots();
	}

	private void clearActiveSelections()
	{
		visibility.clearSelections();
	}

	private void clearActiveSnapshots()
	{
		frameGroundAnchors.clear();
		visibility.clearSnapshots();
	}

	private void clearRenderQueue()
	{
		updateQueue.clear();
		classificationDebug.clear();
		billboardUpdateStates.clear();
		frameUpdatePlans.clear();
		actorResizeObservations.clear();
		frameSnapshots.clear();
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
		crowdActors.clear();
		actorResizeObservations.clear();
		frameSnapshots.clear();
		compositeResizes.clear();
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
		BillboardTarget target = activeRenderableTargets.get(actor);
		UpdateHeuristicSnapshot snapshot = target != null ? frameSnapshots.get(target.targetKey) : null;
		BillboardModelBounds current = snapshot != null ? snapshot.geometry : BillboardModelBounds.sample(modelCompatibility == null ? actor.getModel() : modelCompatibility.model(actor), false);
		boolean resized = current != null && current.exceeds(cached.modelBounds, config.redrawOnClickboxResizePercent());
		actorResizeObservations.put(actor, resized);
		if (resized)
		{
			return true;
		}
		return false;
	}

	void noteSceneRenderable(Renderable renderable)
	{
		sceneRenderables.record(renderable);
	}

	void noteSceneActorDraw(Actor actor)
	{
		actorDrawOrderTracker.record(actor);
	}

	private void clearObservedTileObjectBillboards(Collection<ObservedTileObject> observedTileObjects)
	{
		for (ObservedTileObject observed : observedTileObjects)
		{
			if (observed == null)
			{
				continue;
			}

			for (ObjectRenderablePart part : observed.parts)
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
		actorResizeObservations.clear();
		frameSnapshots.clear();
		compositeResizes.clear();
		performanceMetrics.beginFrame(config.debugPerformanceMetrics());
		depthCalculator.beginFrame();
		try (Timer ignored = performanceMetrics.time("Begin frame"))
		{
			int effectiveLightBoost = BillboardBrightness.effectiveLightBoostPercent(client,
				config.billboardLightBoostPercent());
			int effectiveRetroNpcSwapperBrightness = BillboardBrightness.effectiveLightBoostPercent(client,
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
			sceneRenderables.advanceFrame();
			suppressedTileObjects.advanceFrame();
			actorDrawOrderTracker.advanceFrame();
			synchronized (observedTileObjectsLock)
			{
				visibleTileObjects.clear();
				visibleTileObjects.putAll(observedTileObjects);
				observedTileObjects.clear();
			}
			clearActiveSelections();
			activeBillboardsGameCycle = Integer.MIN_VALUE;
		}
	}

	void prepareFrame(WorldView worldView)
	{
		depthCalculator.beginRender();
		try (Timer ignored = performanceMetrics.time("Prepare frame"))
		{
			ensureActiveBillboardsCurrent(worldView);
			if (modelCompatibility != null && ObjectClassifier.isEnabled(ClassifiedObjectType.OBJECT, config))
			{
				modelCompatibility.publishSuppression(visibility.activeTileObjects, billboardCache::contains);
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
			if (!ObjectClassifier.isEnabled(ClassifiedObjectType.OBJECT, config))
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

	BillboardExportBatch captureExport(MenuEntry sourceEntry)
	{
		BillboardTarget target = resolveExportTarget(sourceEntry);
		return captureExport(target);
	}

	BillboardExportBatch captureExport(Player player)
	{
		return captureExport(player == null ? null : activeRenderableTargets.get(player));
	}

	BillboardExportBatch captureExport(BillboardObjectExportTarget context)
	{
		TileObject object = BillboardObjectExportResolver.resolve(client, context);
		if (object == null)
		{
			log.debug("Object export target unresolved: id={}, tile=({}, {}), worldView={}, plane={}",
				context.identifier, context.sceneX, context.sceneY, context.worldViewId, context.plane);
			return null;
		}
		ObservedTileObject observed = buildObservedTileObject(object);
		if (observed == null)
		{
			log.debug("Object export target has no renderable parts: id={}", object.getId());
			return null;
		}
		return captureExport(BillboardTarget.forTileObject(observed, depthCalculator.depth(observed)));
	}

	private BillboardExportBatch captureExport(BillboardTarget target)
	{
		if (target == null)
		{
			return null;
		}

		String name = exportTargetName(target);
		if (target.renderable instanceof Actor)
		{
			return captureActorExport(target, (Actor) target.renderable, name);
		}
		return captureExportAtFrame(target, name, 0);
	}

	private BillboardExportBatch captureActorExport(BillboardTarget target, Actor actor, String name)
	{
		int actionAnimation = actor.getAnimation();
		boolean poseAnimation = actionAnimation < 0;
		int animationId = poseAnimation ? actor.getPoseAnimation() : actionAnimation;
		net.runelite.api.Animation animation = animationId >= 0 ? client.loadAnimation(animationId) : null;
		int totalFrames = animation != null
			? Math.max(animation.getNumFrames(), animation.getDuration())
			: 1;
		int originalActionFrame = actor.getAnimationFrame();
		int originalPoseFrame = actor.getPoseAnimationFrame();
		List<BillboardExportFrame> frames = new ArrayList<>();
		try
		{
			for (int frame : BillboardExportAnimationFrames.sampledFrames(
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
				BillboardExportBatch frameBatch = captureExportAtFrame(target, name, frame);
				if (frameBatch != null)
				{
					frames.addAll(frameBatch.frames);
				}
			}
		}
		finally
		{
			actor.setAnimationFrame(originalActionFrame);
			actor.setPoseAnimationFrame(originalPoseFrame);
		}
		return frames.isEmpty() ? null : new BillboardExportBatch(name, frames);
	}

	private BillboardExportBatch captureExportAtFrame(BillboardTarget target, String name, int animationFrame)
	{
		List<BillboardRenderRequest> requests = new ArrayList<>();
		if (isCompositeObjectTarget(target))
		{
			for (ObjectRenderablePart part : target.observedTileObject.parts)
			{
				BillboardRenderRequest request = requestFactory.build(target, part);
				if (request != null)
				{
					requests.add(request);
				}
			}
		}
		else
		{
			BillboardRenderRequest request = requestFactory.build(target);
			if (request != null)
			{
				requests.add(request);
			}
		}
		if (requests.isEmpty())
		{
			log.debug("Sprite export has no available model requests: target={}", name);
			return null;
		}

		LocalPoint exportPlayer = lanternPlayerLocation(config.shadowLighting());
		SpriteShadowType shadowType = shadowTypeFor(target);
		boolean groundItem = target.type == BillboardTargetType.GROUND_ITEM;
		List<BillboardExportFrame> frames = new ArrayList<>();
		for (int pitch : BillboardExportAngles.pitches(config.numberOfPitchRotationAngles(), groundItem))
		{
			for (int yaw : BillboardExportAngles.yaws(config.numberOfYawRotationAngles()))
			{
				List<ExportRenderedPart> partImages = new ArrayList<>(requests.size());
				LocalPoint origin = requests.get(0).localPoint;
				for (BillboardRenderRequest request : requests)
				{
					ExportRenderedPart image = renderExportRequest(request, yaw, pitch, origin, exportPlayer, shadowType);
					if (image != null)
					{
						partImages.add(image);
					}
				}
				BufferedImage image = compositeExportParts(partImages);
				if (image != null)
				{
					frames.add(new BillboardExportFrame(animationFrame, pitch, yaw, image));
				}
			}
		}
		if (frames.isEmpty())
		{
			log.debug("Sprite export rasterization produced no images: target={}", name);
			return null;
		}
		return new BillboardExportBatch(name, frames);
	}

	private BillboardTarget resolveExportTarget(MenuEntry entry)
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
		if (BillboardHoverInteractionResolver.isGroundItemAction(entry.getType()))
		{
			TileItem item = BillboardHoverInteractionResolver.groundItem(entry, groundItemTracker.entries());
			return item == null ? null : activeRenderableTargets.get(item);
		}

		TileObject object = BillboardObjectExportResolver.resolve(client, BillboardObjectExportTarget.snapshot(client, entry));
		ObservedTileObject observed = buildObservedTileObject(object);
		return observed == null ? null : BillboardTarget.forTileObject(observed, depthCalculator.depth(observed));
	}

	private String exportTargetName(BillboardTarget target)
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
		else if (target.type == BillboardTargetType.GROUND_ITEM)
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
		return BillboardExportPaths.sanitizeName(name, fallback);
	}

	private ExportRenderedPart renderExportRequest(BillboardRenderRequest original, int yaw, int pitch,
		LocalPoint origin, LocalPoint exportPlayer, SpriteShadowType shadowType)
	{
		Model model = original.model;
		if (model == null || model.getVerticesCount() <= 0)
		{
			return null;
		}
		int vertexCount = model.getVerticesCount();
		float[] spriteX = new float[vertexCount];
		float[] spriteY = new float[vertexCount];
		float[] spriteDepth = new float[vertexCount];
		int offsetX = origin != null && original.localPoint != null ? original.localPoint.getX() - origin.getX() : 0;
		int offsetZ = origin != null && original.localPoint != null ? original.localPoint.getY() - origin.getY() : 0;
		BillboardGeometryUtils.transformVertices(model, yaw, pitch, offsetX, offsetZ,
			spriteX, spriteY, spriteDepth);
		BuiltFaces builtFaces = buildFaces(model, spriteX, spriteY, spriteDepth,
			System.currentTimeMillis(), original.animatedTextureId, true, Float.NaN);
		if (builtFaces.faces.isEmpty())
		{
			builtFaces = buildFaces(model, spriteX, spriteY, spriteDepth,
				System.currentTimeMillis(), original.animatedTextureId, false, Float.NaN);
		}
		if (builtFaces.faces.isEmpty())
		{
			return null;
		}
		builtFaces.faces.sort(Comparator.comparingDouble(FaceDraw::getDepth).reversed());
		Rectangle bounds = BillboardGeometryUtils.computeBounds(builtFaces.faces);
		if (!BillboardGeometryUtils.isUsableSourceBounds(bounds))
		{
			return null;
		}
		double qualityScale = renderQualityScale();
		int outlinePadding = outlinePadding(qualityScale);
		SpriteCapture rendered = renderBillboardImage(
			builtFaces.faces, bounds, outlinePadding, qualityScale, shadowType);
		if(rendered==null) return null;
		Rectangle imageBounds=BillboardGeometryUtils.expandedBounds(bounds,outlinePadding);
		BillboardCanvasPoint exportOrigin=original.renderable instanceof Actor ? new BillboardCanvasPoint(
			-imageBounds.x*qualityScale,-imageBounds.y*qualityScale,100,0,0) : null;
		ShadowLighting lighting = config.shadowLighting();
		double yawRadians = yaw * Math.PI * 2 / BILLBOARD_FULL_CIRCLE;
		ShadowExportImage exported=ShadowExportImage.render(rendered,lighting,config.shadowColor(),
			lightVector(lighting, original, exportPlayer, yawRadians).view(yawRadians),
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

	private boolean wasSceneRenderableDrawnThisFrame(Renderable renderable)
	{
		return sceneRenderables.containsCurrent(renderable);
	}

	void observeTileObject(TileObject tileObject)
	{
		ObservedTileObject observed = ObservedTileObjectBuilder.build(tileObject);
		if (observed != null)
		{
			synchronized (observedTileObjectsLock)
			{
				observedTileObjects.put(tileObject, observed);
			}
		}
	}

	void observeOcclusionTile(net.runelite.api.Tile tile, TileObject object)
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

	boolean shouldHideRenderable(Renderable renderable)
	{
		if (renderable == null)
		{
			return false;
		}

		return visibility.shouldHideRenderable(renderable, client.isClientThread());
	}

	boolean shouldHideActor2d(Renderable renderable)
	{
		if (!(renderable instanceof Actor)
			|| !visibility.hasActiveBillboard(renderable, client.isClientThread())
			|| !visibility.hadDrawableActor2dBillboard(renderable))
		{
			return false;
		}

		return actorOverheadRenderer.shouldReplace((Actor) renderable);
	}

	private void publishDrawableActor2d(List<PreparedBillboardDraw> preparedDraws)
	{
		Set<Renderable> drawable = IdentitySets.create();
		Set<Actor> drawableActors = IdentitySets.create();
		for (PreparedBillboardDraw draw : preparedDraws)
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

	boolean shouldHideTileObject(TileObject tileObject)
	{
		if (tileObject == null)
		{
			return false;
		}

		boolean clientThread = client.isClientThread();
		return visibility.hasActiveTileObject(tileObject, clientThread)
			&& (!clientThread || tileObjectHasCachedBillboard(tileObject));
	}

	private final Map<Actor, BillboardRenderRequest> actorPresentations = new IdentityHashMap<>();
	private final Map<Renderable, BillboardDrawGeometry> actorPreviewGeometry = new IdentityHashMap<>();
	private static final long CROWD_BUDGET_NANOS = 3_000_000L;
	private final Map<Actor, CrowdActor> crowdActors = new IdentityHashMap<>();

	long crowdNanoTime()
	{
		return System.nanoTime();
	}

	private static final class CrowdActor
	{
		final BillboardUpdateState state;
		int lastAttempt = Integer.MIN_VALUE;
		int signature;
		int bottomY;
		BillboardModelBounds.ActorMeasurement measurement;

		CrowdActor(double quality)
		{
			state = new BillboardUpdateState(quality);
		}
	}

	private BillboardRenderRequest frameRequest(BillboardTarget target)
	{
		if (!(target.renderable instanceof Actor)) return requestFactory.build(target);
		Actor actor = (Actor) target.renderable;
		BillboardRenderRequest presentation = actorPresentations.computeIfAbsent(actor, requestFactory::buildActorPresentation);
		if (presentation == null) return null;
		// RuneLite can reuse a model buffer for the next actor. Attach it only for this call.
		return presentation.withModel(modelCompatibility == null ? actor.getModel() : modelCompatibility.model(actor));
	}

	private void prepareTargetDraws(List<BillboardTarget> targets, List<PreparedBillboardDraw> draws)
	{
		int cycle = client.getGameCycle();
		List<BillboardTarget> actors = new ArrayList<>();
		if (config.adaptiveCrowdAnimation())
			for (BillboardTarget target : targets)
				if (target.renderable instanceof Actor) actors.add(target);

		List<BillboardTarget> ordinary;
		Map<Actor, Integer> distant = new IdentityHashMap<>();
		long started = crowdNanoTime();
		try (Timer timer = performanceMetrics.time("Schedule frame updates"))
		{
			targets = sortTargetsForRender(targets);
			ordinary = targets;
			if (actors.size() >= 32)
			{
				actors.removeIf(t -> t.renderable == client.getLocalPlayer() || t.renderable == interactionState.priorityTarget());
				LocalPoint player = WorldViewLocationResolver.toMainWorld(client, client.getLocalPlayer());
				Map<BillboardTarget, Double> distances = new IdentityHashMap<>();
				for (BillboardTarget target : actors)
				{
					BillboardRenderRequest presentation = actorPresentations.get(target.renderable);
					LocalPoint point = presentation == null ? WorldViewLocationResolver.toMainWorld(client, (Actor) target.renderable) : presentation.localPoint;
					distances.put(target, player != null && point != null ? player.distanceTo(point) : target.getDepth());
				}
				actors.sort(Comparator.<BillboardTarget>comparingDouble(distances::get)
					.thenComparingLong(t -> t.targetKey.stableSortOrder()));
				for (int i = 8; i < actors.size(); i++) distant.put((Actor) actors.get(i).renderable, 0);
				ordinary = new ArrayList<>(targets.size() - distant.size());
				for (int i = 0; i < targets.size(); i++)
				{
					BillboardTarget target = targets.get(i);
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
			BillboardTarget target = targets.get(i);
			if (distant.containsKey(target.renderable)) continue;
			long start = !distant.isEmpty() && target.renderable instanceof Actor ? crowdNanoTime() : 0;
			renderTarget(target, i + 1, draws);
			if (start != 0) spent += crowdNanoTime() - start;
		}
		if (distant.isEmpty()) return;

		FrameCaptureSettings settings = new FrameCaptureSettings();
		actors.removeIf(t -> !distant.containsKey(t.renderable));
		for (BillboardTarget target : actors)
			crowdActors.computeIfAbsent((Actor) target.renderable, ignored -> new CrowdActor(settings.qualityScale));
		actors.sort(Comparator.comparingInt(t -> crowdActors.get(t.renderable).lastAttempt));
		int remaining = settings.maxDraws - frameUpdatePlans.size();
		int refreshWindow = Math.min(50, (int) Math.ceil(4 * settings.minimumInterval));
		int overdueAllowance = (actors.size() + refreshWindow - 1) / refreshWindow;
		for (BillboardTarget target : actors)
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

	private boolean prepareDistantActor(BillboardTarget target, int order, int cycle, FrameCaptureSettings settings,
		int remaining, long spent, int overdueAllowance, int refreshWindow, List<PreparedBillboardDraw> draws)
	{
		Actor actor = (Actor) target.renderable;
		CrowdActor entry = crowdActors.get(actor);
		BillboardRenderRequest request = actorPresentations.computeIfAbsent(actor, requestFactory::buildActorPresentation);
		if (request == null) return false;
		int signature = 31 * request.animationId + request.poseAnimationId;
		if (actor instanceof NPC) signature = 31 * signature + ((NPC) actor).getId();
		if (actor instanceof Player)
		{
			net.runelite.api.PlayerComposition composition = ((Player) actor).getPlayerComposition();
			if (composition != null)
			{
				signature = 31 * signature + java.util.Arrays.hashCode(composition.getEquipmentIds());
				signature = 31 * signature + java.util.Arrays.hashCode(composition.getColors());
			}
		}
		CachedBillboard cached = billboardCache.get(actor);
		boolean urgent = entry.measurement == null || entry.signature != signature || cached == null;
		long age = (long) cycle - entry.lastAttempt;
		boolean capture = remaining > 0 && age > 0 && (urgent || entry.state.isReady(cycle, true))
			&& (spent < CROWD_BUDGET_NANOS || (overdueAllowance > 0 && age >= refreshWindow));
		BillboardRenderResult result = null;
		if (capture)
		{
			entry.lastAttempt = cycle;
			BillboardRenderRequest live = frameRequest(target);
			if (live != null && live.model != null && live.model.getVerticesCount() > 0)
			{
				UpdateHeuristicSnapshot snapshot = captureSnapshot(live, target.getDepth(), settings.limitFrames, settings, true);
				entry.measurement = frameActorObservations.get(actor).measurement;
				if (actor instanceof NPC)
				{
					live.model.calculateBoundsCylinder();
					entry.bottomY = live.model.getBottomY();
				}
				FrameUpdatePlan plan = new FrameUpdatePlan(entry.state.qualityScale, false, entry.state, snapshot,
					cycle, 1, settings.qualityScale, settings.minimumInterval);
				plan.forceStateChangeRedraw = urgent || entry.state.hasCaptureException(snapshot, settings.resizePercent);
				result = renderRenderableBillboard(live, plan, shadowTypeFor(target));
				if (plan.isCompleted()) entry.signature = signature;
			}
		}
		if (result == null && cached != null)
			result = drawCachedBillboard(request, actor, cached, System.currentTimeMillis(), actorPreviewGeometry.get(actor));
		if (result != null)
		{
			int row = BillboardNpcSurfaceOcclusion.firstOccludedRow(client, depthCalculator, request, entry.bottomY);
			PreparedBillboardDraw draw = new PreparedBillboardDraw(request, result, order, null, row,
				entry.measurement, actor.getModelHeight());
			draw.stableCasterOrder = target.targetKey.stableSortOrder();
			draws.add(draw);
		}
		return capture;
	}

	private void renderTarget(BillboardTarget target, int paintOrder, List<PreparedBillboardDraw> preparedDraws)
	{
		Actor owner = targetOwnerActor(target);
		if (owner != null && !isActorWorldViewVisible(owner))
		{
			return;
		}
		try (Timer ignored = performanceMetrics.time("Per-target billboard render"))
		{
			if (target.type == BillboardTargetType.TILE_OBJECT)
			{
				renderTileObjectTarget(target, paintOrder, preparedDraws);
				return;
			}

			FrameUpdatePlan updatePlan = frameUpdatePlans.get(target.targetKey);
			ActorFrameObservation held = updatePlan == null && target.renderable instanceof Actor
				? frameActorObservations.get((Actor) target.renderable) : null;
			CachedBillboard cached = held != null ? billboardCache.get(target.renderable) : null;
			if (cached == null) held = null;
			BillboardRenderRequest request = held != null ? held.presentation : frameRequest(target);
			if (request == null)
			{
				return;
			}

			BillboardRenderResult result = held != null
				? drawCachedBillboard(request, target.renderable, cached, System.currentTimeMillis(), actorPreviewGeometry.get(target.renderable))
				: renderRenderableBillboard(request, updatePlan, shadowTypeFor(target));
			if (result == null)
			{
				return;
			}

			isReadyToRedrawDebug(target);
			PreparedBillboardDraw draw = held != null
				? new PreparedBillboardDraw(request, result, paintOrder, null,
					held.surfaceRow, held.measurement, held.modelHeight)
				: new PreparedBillboardDraw(request, result, paintOrder, null,
					BillboardNpcSurfaceOcclusion.firstOccludedRow(client, depthCalculator, request));
			draw.stableCasterOrder = target.targetKey.stableSortOrder();
			preparedDraws.add(draw);
		}
	}

	private static boolean isCompositeObjectTarget(BillboardTarget target)
	{
		return target != null && target.type == BillboardTargetType.TILE_OBJECT;
	}

	private void renderTileObjectTarget(BillboardTarget target, int paintOrder, List<PreparedBillboardDraw> preparedDraws)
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
		for (ObjectRenderablePart part : target.observedTileObject.parts)
		{
			BillboardRenderRequest request;
			request = requestFactory.build(target, part);
			if (request == null)
			{
				continue;
			}

			BillboardRenderResult result = renderRenderableBillboard(request, tilePlan, shadowType);
			if (result == null)
			{
				continue;
			}

			isReadyToRedrawDebug(target);
			PreparedBillboardDraw draw = new PreparedBillboardDraw(request, result, paintOrder, target.tileObject);
			draw.stableCasterOrder = target.targetKey.stableSortOrder();
			preparedDraws.add(draw);
		}
	}

	private boolean isReadyToRedrawDebug(BillboardTarget target)
	{
		if (!config.debugShowFrameRedraws() || target == null || frameUpdatePlans.containsKey(target.targetKey))
		{
			return false;
		}

		BillboardUpdateState updateState = billboardUpdateStates.get(target.targetKey);
		if (updateState == null)
		{
			return false;
		}

		int gameCycle = client.getGameCycle();
		if (!updateState.isReady(gameCycle, targetHasCachedBillboard(target)))
		{
			return false;
		}

		boolean readyToRedraw = needsBillboardRedraw(target, updateState.qualityScale);
		if (readyToRedraw)
		{
			markDebugFrameInvalidated(target, readyToRedrawColor(target));
		}

		return readyToRedraw;
	}

	private void drawRenderDebug(Graphics2D graphics, BillboardRenderResult result, BillboardRenderRequest request, int paintOrder,
		BillboardRenderResult shadow)
	{
		CachedBillboard cached = request != null ? billboardCache.get(request.renderable) : null;
		int redrawWidth = cached != null ? cached.consumeDebugRedrawOutlineWidth() : 0;
		boolean invalidated = cached != null && cached.consumeDebugFrameInvalidated();
		Color invalidatedColor = cached != null ? cached.consumeDebugFrameInvalidatedColor() : null;
		if (!config.debugShowFrameRedraws() && !config.debugDrawBillboardOutline()) return;
		NpcSnapDebug.RenderDebug renderDebug = NpcSnapDebug.RenderDebug.forGeometry(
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

	private void markDebugFrameInvalidated(BillboardTarget target, Color color)
	{
		if (target == null)
		{
			return;
		}

		if (isCompositeObjectTarget(target) && target.observedTileObject != null)
		{
			for (ObjectRenderablePart part : target.observedTileObject.parts)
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

	private Color readyToRedrawColor(BillboardTarget target)
	{
		if (target == null)
		{
			return null;
		}

		Double score = updateQueue.debugScore(target.targetKey);
		if (score == null || !updateQueue.hasDebugScores())
		{
			return null;
		}

		double minScore = Double.POSITIVE_INFINITY;
		double maxScore = Double.NEGATIVE_INFINITY;
		for (double candidateScore : updateQueue.debugScores())
		{
			minScore = Math.min(minScore, candidateScore);
			maxScore = Math.max(maxScore, candidateScore);
		}

		return NpcSnapDebug.readyToRedrawColor(score, minScore, maxScore);
	}

	private void compositePreparedDraws(Graphics2D graphics, List<PreparedBillboardDraw> preparedDraws, ScreenFade.Tint tint)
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
			BillboardOcclusionQuality quality = BillboardOcclusionQuality.normalize(config.billboardOcclusionQuality());
			Set<TileObject> billboardedObjects = IdentitySets.create();
			List<BillboardWorldOcclusionCollector.TraceTarget> liveTraces = new ArrayList<>(preparedDraws.size());
			for (PreparedBillboardDraw draw : preparedDraws)
			{
				Object owner = draw.occlusionIgnoredTileObject != null ? draw.occlusionIgnoredTileObject : draw.request.renderable;
				draw.highlight = owner == interactionState.interacted && interact != null ? interact
					: owner == interactionState.hovered ? hover : null;
				if (draw.highlight != null && draw.highlight.getAlpha() > 0)
				{
					draw.highlightWidth = highlights.width();
					draw.highlightFeather = highlights.feather();
				}
				if (quality == BillboardOcclusionQuality.OFF) continue;
				if (worldOcclusionCollector.addDrawInterest(draw, viewportBounds))
				{
					liveTraces.add(new BillboardWorldOcclusionCollector.TraceTarget(draw.request.localPoint, draw.request.plane));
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
				for (int i = preparedDraws.size() - 1; i >= 0; i--)
				{
					PreparedBillboardDraw draw = preparedDraws.get(i);
					frameBuffer.blit(draw, viewportX, viewportY, viewportWidth, viewportHeight, debugPixels, proveOcclusion);
				}
			}

			frameBuffer.present(graphics, viewportX, viewportY, tint);
			for (PreparedBillboardDraw draw : preparedDraws)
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

	private BillboardDepthSurface billboardDepthSurface(PreparedBillboardDraw draw)
	{
		if (draw == null || draw.request == null || draw.request.localPoint == null || draw.request.renderable == null)
		{
			return BillboardDepthSurface.invalid();
		}

		BillboardRenderRequest request = draw.request;
		double baseHeight = request.renderable instanceof Actor
			? actorWorldHeight((Actor) request.renderable, request) + request.verticalOffset
			: tileHeightAt(request.localPoint.getX(), request.localPoint.getY(), request.plane);
		return BillboardDepthSurface.from(depthCalculator, draw, baseHeight);
	}

	private List<BillboardTarget> getVisibleTargets(WorldView worldView)
	{
		ensureActiveBillboardsCurrent(worldView);

		List<BillboardTarget> visibleTargets = new ArrayList<>(activeRenderableTargets.size() + visibility.activeTileObjects.size());
		for (BillboardTarget target : activeRenderableTargets.values())
		{
			Actor owner = targetOwnerActor(target);
			if (owner == null || isActorWorldViewVisible(owner))
			{
				visibleTargets.add(target);
			}
		}

		for (TileObject tileObject : visibility.activeTileObjects)
		{
			BillboardTarget target = buildActiveTarget(worldView, tileObject);
			if (target != null)
			{
				visibleTargets.add(target);
			}
		}

		return visibleTargets;
	}

	private List<BillboardTarget> sortTargetsForRender(List<BillboardTarget> targets)
	{
		if (targets.isEmpty())
		{
			return targets;
		}

		List<BillboardPaintOrder.Entry<BillboardTarget>> entries = new ArrayList<>(targets.size());
		for (BillboardTarget target : targets)
		{
			GroundItemPile pile = groundPiles.get(target.renderable);
			if (pile != null && target != pile.top())
			{
				continue;
			}
			Rectangle previewBounds = buildSortPreviewBounds(target);
			if (pile != null)
			{
				for (BillboardTarget member : pile.members)
				{
					if (member == target) continue;
					Rectangle bounds = buildSortPreviewBounds(member);
					if (bounds != null) previewBounds = previewBounds == null ? bounds : previewBounds.union(bounds);
				}
			}
			entries.add(new BillboardPaintOrder.Entry<>(
				target,
				previewBounds,
				target.getRenderPriority(),
				target.priorityGroupSortKey(),
				sortBottomY(target, previewBounds),
				sortDepth(target),
				target.type == BillboardTargetType.PROJECTILE,
				target.targetKey.stableSortOrder()
			));
		}

		List<BillboardTarget> ordered = new ArrayList<>(targets.size());
		for (BillboardTarget target : BillboardPaintOrder.sort(entries))
		{
			GroundItemPile pile = groundPiles.get(target.renderable);
			if (pile == null) ordered.add(target);
			else ordered.addAll(pile.members);
		}
		return ordered;
	}

	int sortBottomY(BillboardTarget target, Rectangle previewBounds)
	{
		if (target.groundItem != null)
		{
			GroundItemBillboard item = target.groundItem;
			BillboardCanvasPoint anchor = depthCalculator.projectCanvasPoint(item.localPoint, item.plane, item.verticalOffset);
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
			for (ObjectRenderablePart part : target.observedTileObject.parts)
			{
				BillboardCanvasPoint anchor = depthCalculator.projectCanvasPoint(part.localPoint, part.plane, 0);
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

	double sortDepth(BillboardTarget target)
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

	private Rectangle buildSortPreviewBounds(BillboardTarget target)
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

			for (ObjectRenderablePart part : target.observedTileObject.parts)
			{
				BillboardRenderRequest request = requestFactory.build(target, part);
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

	private Rectangle buildSortPreviewBounds(BillboardRenderRequest request)
	{
		if (request == null || request.renderable == null)
		{
			return null;
		}

		CachedBillboard cached = billboardCache.get(request.renderable);
		BillboardDrawGeometry geometry = cached != null
			? buildCachedDrawGeometry(request, cached) : estimateBillboardGeometry(request);
		if (cached != null && request.renderable instanceof Actor && geometry != null)
			actorPreviewGeometry.put(request.renderable, geometry);
		return geometry != null ? geometry.bounds : null;
	}

	private BillboardDrawGeometry estimateBillboardGeometry(BillboardRenderRequest request)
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

		Rectangle sourceBounds = BillboardGeometryUtils.inclusivePixelBounds(minX, minY, maxX, maxY);
		if (!BillboardGeometryUtils.isUsableSourceBounds(sourceBounds))
		{
			return null;
		}

		Rectangle imageBounds = BillboardGeometryUtils.expandedBounds(sourceBounds, outlinePadding());
		if (request.renderable instanceof NPC)
		{
			float bodyBottom = BillboardGeometryUtils.airborneBodyBottom(model);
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
		clearActiveSelections();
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
		List<BillboardTarget> candidates = collected.candidates;
		// Score once per candidate; the comparator would otherwise redo it per comparison.
		Map<BillboardTarget, Integer> priorities = new IdentityHashMap<>();
		for (BillboardTarget candidate : candidates)
		{
			priorities.put(candidate, candidateSelectionPriority(candidate));
		}
		candidates.sort(Comparator
			.<BillboardTarget>comparingInt(priorities::get).reversed()
			.thenComparingDouble(BillboardTarget::getDepth)
			.thenComparingLong(target -> target.targetKey.stableSortOrder()));
		int limit = Math.max(1, config.billboardMaxEntities());
		Set<GroundItemPile> consideredPiles = IdentitySets.create();
		for (BillboardTarget target : candidates)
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

		updateActiveSnapshots();
	}

	private void selectTarget(BillboardTarget target)
	{
		if (target.renderable != null)
		{
			activeRenderableTargets.put(target.renderable, target);
			if (billboardCache.contains(target.renderable))
			{
				visibility.activeBillboards.add(target.renderable);
			}
		}
		else if (target.tileObject != null)
		{
			visibility.activeTileObjects.add(target.tileObject);
			addActiveTileObjectBillboardParts(target);
		}
	}

	private void selectGroundPile(GroundItemPile pile)
	{
		boolean ready = pile.members.stream().allMatch(target -> billboardCache.contains(target.renderable));
		for (BillboardTarget target : pile.members)
		{
			activeRenderableTargets.put(target.renderable, target);
			if (ready)
			{
				visibility.activeBillboards.add(target.renderable);
			}
		}
		if (ready)
		{
			drawableGroundPiles.add(pile);
		}
	}

	private void addActiveTileObjectBillboardParts(BillboardTarget target)
	{
		if (target == null || target.observedTileObject == null)
		{
			return;
		}

		for (ObjectRenderablePart part : target.observedTileObject.parts)
		{
			if (part != null && part.renderable != null && billboardCache.contains(part.renderable))
			{
				visibility.activeBillboards.add(part.renderable);
			}
		}
	}

	private int candidateSelectionPriority(BillboardTarget target)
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
		if (target.tileObject != null && target.classifiedType == ClassifiedObjectType.OBJECT
			&& sceneryCategories.categoryOf(target.tileObject) == SceneryCategory.TREE)
		{
			score += 5;
		}

		return score;
	}

	private Actor targetOwnerActor(BillboardTarget target)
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
			if (topActor == null || !activeRenderableTargets.containsKey(topActor) || !billboardCache.contains(topActor))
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

	private void scheduleFrameUpdates(List<BillboardTarget> orderedTargets, int gameCycle)
	{
		if (orderedTargets.isEmpty())
		{
			pruneRenderQueue(Collections.emptySet());
			return;
		}
		FrameCaptureSettings settings = new FrameCaptureSettings();
		Map<BillboardTargetKey, BillboardTarget> candidatesByKey = new HashMap<>();
		for (BillboardTarget candidate : orderedTargets)
		{
			candidatesByKey.put(candidate.targetKey, candidate);
		}

		pruneRenderQueue(candidatesByKey.keySet());
		appendNewQueueEntries(orderedTargets, settings);
		reprioritizeRenderQueue(candidatesByKey, gameCycle, settings);

		int maxDraws = settings.maxDraws;
		int baseRefreshInterval = Math.max(1, (int) Math.ceil((double) Math.max(1, orderedTargets.size()) / maxDraws));
		int queueBudget = updateQueue.size();
		int scheduled = 0;
		while (queueBudget-- > 0 && scheduled < maxDraws && !updateQueue.isEmpty())
		{
			// Each of the existing keys is considered at most once before the budget runs out.
			BillboardTargetKey key = updateQueue.rotateFirst();
			BillboardTarget target = candidatesByKey.get(key);

			UpdateHeuristicSnapshot snapshot = frameSnapshots.get(key);
			BillboardUpdateState updateState = billboardUpdateStates.get(key);
			boolean forceActorResizeRedraw = settings.limitFrames
				&& (updateState.resized(snapshot, settings.resizePercent) || compositeResizes.contains(key)
					|| (target.renderable instanceof Actor && shouldForceActorResizeRedraw((Actor) target.renderable)));
			boolean stateChange = updateState.hasCaptureException(snapshot,
				settings.limitFrames ? settings.resizePercent : 0);
			boolean hasCached = targetHasCachedBillboard(target);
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

			frameUpdatePlans.put(key, new FrameUpdatePlan(
				qualityScale,
				forceActorResizeRedraw,
				updateState,
				snapshot,
				gameCycle,
				baseRefreshInterval,
				settings.qualityScale,
				settings.minimumInterval));
			FrameUpdatePlan plan = frameUpdatePlans.get(key);
			plan.forceStateChangeRedraw = stateChange;
			if (stateChange) plan.redrawReasons.add(BillboardRedrawReason.CAPTURE_STATE_CHANGE);
			scheduled++;
		}
	}

	private void reprioritizeRenderQueue(Map<BillboardTargetKey, BillboardTarget> candidatesByKey, int gameCycle,
		FrameCaptureSettings settings)
	{
		if (updateQueue.isEmpty())
		{
			return;
		}

		List<QueuedBillboardTarget> prioritizedTargets = new ArrayList<>(updateQueue.size());
		Actor localPlayer = client.getLocalPlayer();
		Renderable priorityActor = interactionState.priorityTarget();
		boolean debugRedraws = config.debugShowFrameRedraws();
		int queueIndex = 0;
		for (BillboardTargetKey key : updateQueue)
		{
			BillboardTarget target = candidatesByKey.get(key);

			BillboardUpdateState state = billboardUpdateStates.computeIfAbsent(key, ignored -> new BillboardUpdateState(settings.qualityScale));
			boolean hasCached = targetHasCachedBillboard(target);
			UpdateHeuristicSnapshot snapshot = buildUpdateHeuristicSnapshot(target, settings, hasCached);
			double score = computeUpdatePriorityScore(target, state, snapshot, gameCycle, queueIndex,
				hasCached, settings.resizePercent, localPlayer, priorityActor);
			if (debugRedraws) updateQueue.putDebugScore(key, score);
			prioritizedTargets.add(new QueuedBillboardTarget(key, score, queueIndex));
			state.observe(snapshot);
			queueIndex++;
		}

		prioritizedTargets.sort(Comparator
			.comparingDouble(QueuedBillboardTarget::getPriorityScore).reversed()
			.thenComparingInt(QueuedBillboardTarget::getQueueIndex));
		updateQueue.reorder(prioritizedTargets);
	}

	private double computeUpdatePriorityScore(
		BillboardTarget target,
		BillboardUpdateState state,
		UpdateHeuristicSnapshot snapshot,
		int gameCycle,
		int queueIndex,
		boolean hasCached,
		int resizePercent,
		Actor localPlayer,
		Renderable priorityActor
	)
	{
		Actor owner = targetOwnerActor(target);
		return BillboardUpdateScore.compute(
			hasCached,
			(state.resized(snapshot, resizePercent) || compositeResizes.contains(target.targetKey)),
			owner == localPlayer,
			owner == priorityActor,
			target.type == BillboardTargetType.ACTOR_SPOT_ANIM,
			state,
			snapshot,
			gameCycle,
			queueIndex);
	}

	private void pruneRenderQueue(Set<BillboardTargetKey> validKeys)
	{
		for (BillboardTargetKey key : updateQueue.prune(validKeys))
		{
			billboardUpdateStates.remove(key);
			frameUpdatePlans.remove(key);
		}
	}

	private void appendNewQueueEntries(List<BillboardTarget> orderedTargets, FrameCaptureSettings settings)
	{
		List<BillboardTarget> newTargets = new ArrayList<>();
		for (BillboardTarget target : orderedTargets)
		{
			if (!updateQueue.contains(target.targetKey) && !billboardUpdateStates.containsKey(target.targetKey))
			{
				newTargets.add(target);
			}
		}

		int maxDraws = settings.maxDraws;
		int newTargetCount = newTargets.size();
		for (int i = 0; i < newTargetCount; i++)
		{
			BillboardTarget target = newTargets.get(i);
			int nearPriorityIndex = (newTargetCount - 1) - i;
			double initialQualityScale = BillboardUpdateScheduler.initialQualityScale(
				targetHasCachedBillboard(target),
				settings.qualityScale,
				nearPriorityIndex,
				maxDraws);
			billboardUpdateStates.put(target.targetKey, new BillboardUpdateState(initialQualityScale));
			updateQueue.addFirst(target.targetKey);
		}
	}

	private void updateActiveSnapshots()
	{
		visibility.publishSnapshots();
	}

	private CollectedCandidates collectCandidates(WorldView worldView)
	{
		Player localPlayer = client.getLocalPlayer();
		LocalPoint localPlayerLocation = WorldViewLocationResolver.toMainWorld(client, localPlayer);
		Rectangle viewport = getViewportBounds();
		List<BillboardTarget> candidates = new ArrayList<>();
		Map<OccupiedTileKey, Actor> topActorsByTile = new HashMap<>();
		Map<Actor, BillboardTarget> actorTargets = new IdentityHashMap<>();
		Map<OccupiedTileKey, List<Actor>> actorsByTile = new HashMap<>();
		Map<OccupiedTileKey, List<Actor>> actorOccupancyByTile = new HashMap<>();
		Set<EffectDedupKey> claimedActorEffects = new HashSet<>();
		Set<OccupiedTileKey> claimedActorEffectTiles = new HashSet<>();

		boolean npcs = config.applyToNpcs();
		boolean players = config.applyToPlayers();
		boolean effects = config.applyToGraphicsObjects();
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
			if (effects)
			{
				noteActorOccupancy(effectOccupancy, actor);
			}
			boolean isNpc = actor instanceof NPC;
			if (isNpc ? !npcs : !players)
			{
				continue;
			}
			noteActorOccupancy(actorOccupancyByTile, actor);
			if ((actor.getWorldView().isTopLevel() && !wasSceneRenderableDrawnLastFrame(actor))
				|| !targetEligibility.actor(localPlayerLocation, actor.getLocalLocation(), actor, viewport))
			{
				continue;
			}
			WorldViewLocationResolver.ResolvedLocation resolved = WorldViewLocationResolver.resolve(client, actor);
			LocalPoint point = resolved != null ? resolved.mainPoint : actor.getWorldView().isTopLevel() ? actor.getLocalLocation() : null;
			BillboardTarget target = BillboardTarget.forRenderable(
				isNpc ? BillboardTargetType.NPC : BillboardTargetType.PLAYER,
				isNpc ? ClassifiedObjectType.NPC : ClassifiedObjectType.PLAYER,
				actor, actorDepth(actor, point, resolved), point,
				actor.getWorldView().isTopLevel() ? actor.getWorldView().getPlane() : 0);
			considerTopActorCandidate(topActorsByTile, actorsByTile, actorTargets, actor, target);
			classificationDebug.logDecision(actor);
		}

		applyConfirmedActorStacks(topActorsByTile, actorsByTile, actorOccupancyByTile, actorTargets);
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

		if (ObjectClassifier.isEnabled(ClassifiedObjectType.PROJECTILE, config))
		{
			for (Projectile projectile : client.getProjectiles())
			{
				if (projectile != null && billboardCache.contains(projectile)
					&& targetEligibility.projectileInWorld(localPlayerLocation, projectile))
				{
					// Keep its 3D model hidden while the sprite is clipped by the viewport.
					visibility.suppressedRenderables.add(projectile);
				}
				if (projectile == null
					|| !wasSceneRenderableDrawnLastFrame(projectile)
					|| !targetEligibility.projectile(localPlayerLocation, projectile, viewport))
				{
					continue;
				}

				candidates.add(BillboardTarget.forRenderable(
					BillboardTargetType.PROJECTILE,
					ClassifiedObjectType.PROJECTILE,
					projectile,
					depthCalculator.depth(projectile),
					BillboardProjectileGeometry.localPoint(projectile),
					projectile.getFloor()
				));
				classificationDebug.logDecision(projectile);
			}
		}

		if (ObjectClassifier.isEnabled(ClassifiedObjectType.EFFECT, config))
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

				candidates.add(BillboardTarget.forRenderable(
					BillboardTargetType.GRAPHICS_OBJECT,
					ClassifiedObjectType.EFFECT,
					graphicsObject,
					depthCalculator.depth(graphicsObject),
					graphicsObject.getLocation(),
					graphicsObject.getLevel()
				));
				classificationDebug.logDecision(graphicsObject);
			}
		}

		if (ObjectClassifier.isEnabled(ClassifiedObjectType.GROUND_ITEM, config))
		{
			collectGroundPiles(candidates, localPlayerLocation, viewport);
		}

		if (ObjectClassifier.isEnabled(ClassifiedObjectType.OBJECT, config) || ObjectClassifier.isEnabled(ClassifiedObjectType.EFFECT, config))
		{
			Set<SceneryCategory> wantedScenery = SceneryCategories.enabled(config);
			if (ObjectClassifier.isEnabled(ClassifiedObjectType.OBJECT, config))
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
			for (Map.Entry<TileObject, ObservedTileObject> entry : visibleTileObjects.entrySet())
			{
				TileObject object = entry.getKey();
				ObservedTileObject observed = modelCompatibility == null ? null : modelCompatibility.observed(object);
				if (observed == null)
				{
					ObservedTileObject previous = entry.getValue();
					Renderable current = object instanceof GameObject ? ((GameObject) object).getRenderable() : null;
					observed = current instanceof Model && previous != null && previous.parts.get(0).renderable == current
						? previous : ObservedTileObjectBuilder.build(object);
				}
				if (observed == null) continue;
				entry.setValue(observed);
				if (worldViewVisibility != null && observed.tileObject.getWorldView() != null && !worldViewVisibility.isVisible(observed.tileObject.getWorldView())) continue;
				if (!targetEligibility.tileObject(localPlayerLocation, observed, viewport))
				{
					continue;
				}

				ClassifiedObjectType classifiedType = classificationDebug.resolveObservedTileObjectType(observed);
				if (classifiedType == ClassifiedObjectType.EFFECT)
				{
					if (ObjectClassifier.isEnabled(ClassifiedObjectType.EFFECT, config))
					{
						candidates.add(BillboardTarget.forTileObject(observed, depthCalculator.depth(observed)));
					}
				}
				else if (classifiedType == ClassifiedObjectType.OBJECT
					&& wantedScenery.contains(sceneryCategories.categoryOf(observed.tileObject)))
				{
					candidates.add(BillboardTarget.forTileObject(observed, depthCalculator.depth(observed)));
				}
			}
		}

		return new CollectedCandidates(candidates, topActorsByTile, actorsByTile);
	}

	private void collectGroundPiles(List<BillboardTarget> candidates, LocalPoint localPlayerLocation, Rectangle viewport)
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
			GroundItemBillboard placement = new GroundItemBillboard(tile.getPlane(), tile.getLocalLocation(), layer.getHeight());
			List<BillboardTarget> members = new ArrayList<>(3);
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
				members.add(BillboardTarget.forGroundItem(item, placement, depth));
			}
			if (!members.isEmpty())
			{
				GroundItemPile pile = new GroundItemPile(members);
				for (BillboardTarget member : members)
				{
					groundPiles.put(member.renderable, pile);
				}
				candidates.addAll(members);
			}
		}
	}

	private static final class GroundItemPile
	{
		final List<BillboardTarget> members;

		GroundItemPile(List<BillboardTarget> members)
		{
			this.members = members;
		}

		BillboardTarget top()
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

	private double actorDepth(Actor player, LocalPoint point, WorldViewLocationResolver.ResolvedLocation resolved)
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

	private void applyConfirmedActorStacks(
		Map<OccupiedTileKey, Actor> topActorsByTile,
		Map<OccupiedTileKey, List<Actor>> actorsByTile,
		Map<OccupiedTileKey, List<Actor>> actorOccupancyByTile,
		Map<Actor, BillboardTarget> actorTargets)
	{
		Set<OccupiedTileKey> confirmedTiles = actorStackTracker.confirmedStackedTiles(
			actorOccupancyByTile,
			topActorsByTile,
			client.getTickCount());
		actorsByTile.clear();
		for (OccupiedTileKey tile : confirmedTiles)
		{
			List<Actor> occupants = actorOccupancyByTile.get(tile);
			if (occupants != null && occupants.size() > 1 && topActorsByTile.containsKey(tile))
			{
				actorsByTile.put(tile, occupants);
			}
		}
		for (Map.Entry<OccupiedTileKey, List<Actor>> entry : actorsByTile.entrySet())
		{
			Actor topActor = topActorsByTile.get(entry.getKey());
			for (Actor actor : entry.getValue())
			{
				if (actor != topActor)
				{
					actorTargets.remove(actor);
				}
			}
		}
	}

	private void noteActorOccupancy(Map<OccupiedTileKey, List<Actor>> actorOccupancyByTile, Actor actor)
	{
		if (actor == null || actor.getLocalLocation() == null || actor.getWorldView() == null)
		{
			return;
		}

		OccupiedTileKey tileKey = occupiedTileKey(actor);
		if (tileKey != null)
		{
			actorOccupancyByTile.computeIfAbsent(tileKey, ignored -> new ArrayList<>()).add(actor);
		}
	}

	private void considerTopActorCandidate(
		Map<OccupiedTileKey, Actor> topActorsByTile,
		Map<OccupiedTileKey, List<Actor>> actorsByTile,
		Map<Actor, BillboardTarget> actorTargets,
		Actor actor,
		BillboardTarget candidate
	)
	{
		if (actor == null || candidate == null)
		{
			return;
		}

		LocalPoint localPoint = actor.getLocalLocation();
		OccupiedTileKey tileKey = occupiedTileKey(actor);
		if (tileKey == null)
		{
			actorTargets.put(actor, candidate);
			return;
		}

		actorsByTile.computeIfAbsent(tileKey, ignored -> new ArrayList<>()).add(actor);
		actorTargets.put(actor, candidate);
		// Use the completed scene draw order, with the local player on top.
		topActorsByTile.put(tileKey, actorDrawOrderTracker.preferred(
			topActorsByTile.get(tileKey), actor, client.getLocalPlayer()));
	}

	private OccupiedTileKey occupiedTileKey(Actor actor)
	{
		if (actor == null || actor.getWorldView() == null)
		{
			return null;
		}
		WorldView view = actor.getWorldView();
		return OccupiedTileKey.of(
			view, actor.getLocalLocation(), view.getPlane());
	}

	private BillboardTarget buildActiveTarget(WorldView worldView, TileObject tileObject)
	{
		if (worldViewVisibility != null && !worldViewVisibility.isVisible(worldView))
		{
			return null;
		}
		ObservedTileObject observed = visibleTileObjects.get(tileObject);
		if (observed == null)
		{
			return null;
		}

		classificationDebug.resolveObservedTileObjectType(observed);
		return BillboardTarget.forTileObject(observed, depthCalculator.depth(observed));
	}

	private void addActorSpotAnimCandidates(
		List<BillboardTarget> candidates,
		Actor actor,
		Rectangle viewport,
		Set<EffectDedupKey> claimedActorEffects,
		Set<OccupiedTileKey> claimedActorEffectTiles,
		boolean claimTileForGraphicsDedup
	)
	{
		if (actor == null || !ObjectClassifier.isEnabled(ClassifiedObjectType.EFFECT, config))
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

			candidates.add(BillboardTarget.forActorSpotAnim(actorSpotAnim, actor, depthCalculator.depth(actorSpotAnim, actor)));
			classificationDebug.logDecision(actorSpotAnim, actor);
			claimedActorEffects.add(EffectDedupKey.of(actorSpotAnim, actor));
			if (claimTileForGraphicsDedup)
			{
				claimedActorEffectTiles.add(OccupiedTileKey.of(actor.getWorldView(), actor.getLocalLocation(), actor.getWorldView().getPlane()));
			}
		}
	}

	private boolean shouldRefreshCache(Renderable renderable, BillboardCacheKey cacheKey, Rectangle bounds, long nowMillis)
	{
		CachedBillboard cached = billboardCache.get(renderable);
		if (cached == null)
		{
			return true;
		}

		boolean sizeChanged = cached.bounds.width != bounds.width || cached.bounds.height != bounds.height;
		if (sizeChanged)
		{
			return true;
		}

		if (nowMillis - cached.lastRedrawMillis() > BillboardConstants.CACHE_TTL_MILLIS)
		{
			return true;
		}

		if (cached.key.equals(cacheKey))
		{
			return false;
		}

		return true;
	}

	private boolean targetHasCachedBillboard(BillboardTarget target)
	{
		if (target == null)
		{
			return false;
		}

		if (target.type == BillboardTargetType.TILE_OBJECT)
		{
			return targetHasCachedTileObjectBillboard(target);
		}

		return billboardCache.contains(target.renderable);
	}

	private boolean targetHasCachedTileObjectBillboard(BillboardTarget target)
	{
		if (target == null || target.observedTileObject == null)
		{
			return false;
		}

		return BillboardUpdateScheduler.allTileObjectPartsCached(
			target.observedTileObject.parts,
			billboardCache::contains);
	}

	private boolean tileObjectHasCachedBillboard(TileObject tileObject)
	{
		ObservedTileObject observed = visibleTileObjects.get(tileObject);
		if (observed == null)
		{
			return false;
		}

		for (ObjectRenderablePart part : observed.parts)
		{
			if (part.renderable != null && billboardCache.contains(part.renderable))
			{
				return true;
			}
		}

		return false;
	}

	private boolean needsBillboardRedraw(BillboardTarget target, double qualityScale)
	{
		if (target.type == BillboardTargetType.TILE_OBJECT)
		{
			return needsTileObjectBillboardRedraw(target, qualityScale);
		}

		BillboardRenderRequest request = requestFactory.build(target);
		return request != null && needsBillboardRedraw(request, qualityScale);
	}

	private boolean needsTileObjectBillboardRedraw(BillboardTarget target, double qualityScale)
	{
		if (target == null || target.observedTileObject == null)
		{
			return false;
		}

		for (ObjectRenderablePart part : target.observedTileObject.parts)
		{
			BillboardRenderRequest request = requestFactory.build(target, part);
			if (request != null && needsBillboardRedraw(request, qualityScale))
			{
				return true;
			}
		}

		return false;
	}

	private boolean needsBillboardRedraw(BillboardRenderRequest request, double qualityScale)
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

		long nowMillis = System.currentTimeMillis();
		if (nowMillis - cached.lastRedrawMillis() > BillboardConstants.CACHE_TTL_MILLIS)
		{
			return true;
		}

		return !cached.matchesPreviewKey(buildPreviewCacheKey(request, qualityScale, nowMillis));
	}

	private Rectangle projectedModelCanvasBounds(BillboardRenderRequest request)
	{
		if (request == null || request.model == null || request.localPoint == null)
		{
			return null;
		}

		BillboardDepthCalculator.CanvasProjection projection = depthCalculator.snapshotCanvasProjection();
		Rectangle bounds = new Rectangle(0, 0, -1, -1);
		visitWorldVertices(request, (x, y, height) ->
		{
			long point = projection.project(x, y, height);
			if (point != BillboardDepthCalculator.INVALID_CAMERA_POINT)
			{
				bounds.add(BillboardDepthCalculator.screenX(point), BillboardDepthCalculator.screenY(point));
			}
			return false;
		});
		return bounds.width < 0 ? null : BillboardGeometryUtils.inclusivePixelBounds(
			bounds.x, bounds.y, bounds.x + bounds.width, bounds.y + bounds.height);
	}

	private boolean isRenderedCenterInFront(Renderable renderable, BillboardRenderRequest request)
	{
		if (!hasRenderEvidence(renderable, request)) return false;

		double centerDepth = depthCalculator.cameraForwardDepth(
			request.localPoint,
			request.plane,
			request.verticalOffset + Math.max(0, renderable.getModelHeight() / 2.0d)
		);
		return centerDepth > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH;
	}

	private boolean isRenderedVertexInFront(Renderable renderable, BillboardRenderRequest request)
	{
		return hasRenderEvidence(renderable, request) && visitWorldVertices(request, (x, y, height) ->
			depthCalculator.cameraForwardDepth(x, y, height) > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH);
	}

	private boolean hasRenderEvidence(Renderable renderable, BillboardRenderRequest request)
	{
		return renderable != null && request != null && request.localPoint != null && wasSceneRenderableDrawnThisFrame(renderable);
	}

	private interface WorldVertexVisitor
	{
		boolean visit(int x, int y, int height);
	}

	private boolean visitWorldVertices(BillboardRenderRequest request, WorldVertexVisitor visitor)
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

	private UpdateHeuristicSnapshot buildUpdateHeuristicSnapshot(BillboardTarget target, FrameCaptureSettings settings,
		boolean hasCached)
	{
		return frameSnapshots.computeIfAbsent(target.targetKey, ignored ->
		{
			if (isCompositeObjectTarget(target)) return buildTileObjectHeuristicSnapshot(target, settings);
			BillboardRenderRequest request = frameRequest(target);
			return request != null ? captureSnapshot(request, target.getDepth(), settings.limitFrames, settings, hasCached)
				: UpdateHeuristicSnapshot.forDepth(target.getDepth());
		});
	}

	private UpdateHeuristicSnapshot captureSnapshot(BillboardRenderRequest request, double depth, boolean animated,
		FrameCaptureSettings settings, boolean hasCached)
	{
		int view = 31 * (request.renderable instanceof Projectile ? orientationCalculator.relativeYaw() : request.relativeYaw)
			+ request.relativePitch;
		// World-plane pitch and shadows are presentation transforms of this capture.
		boolean actor = request.renderable instanceof Actor;
		boolean measureBounds = settings.resizePercent > 0;
		UpdateHeuristicSnapshot snapshot = UpdateHeuristicSnapshot.forCapture(request, depth,
			textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, System.currentTimeMillis()),
			view, animated, measureBounds && !actor);
		BillboardModelBounds geometry = snapshot.geometry;
		if (actor && (measureBounds || hasCached))
		{
			BillboardModelBounds.ActorMeasurement measurement = BillboardModelBounds.measureActor(request.model, measureBounds);
			geometry = measurement.bounds;
			if (hasCached)
			{
				// Retain scalars only. A subsequent getModel can overwrite this actor's buffers.
				int surfaceRow = BillboardNpcSurfaceOcclusion.firstOccludedRow(client, depthCalculator, request);
				frameActorObservations.put((Actor) request.renderable, new ActorFrameObservation(request.withoutModel(),
					measurement, Math.max(0, request.renderable.getModelHeight()), surfaceRow));
			}
		}
		int style = request.model instanceof OwnedModel ? settings.replacementStyle : settings.nativeStyle;
		return new UpdateHeuristicSnapshot(depth, snapshot.positionKey, snapshot.animationHash, snapshot.modelStateHash,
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
		private final BillboardRenderRequest presentation;
		private final BillboardModelBounds.ActorMeasurement measurement;
		private final int modelHeight;
		private final int surfaceRow;
	}

	private boolean isCadenceControlledObject(BillboardTarget target, boolean limitFrames)
	{
		if (!limitFrames) return false;
		if (BillboardUpdateScheduler.usesTileObjectAnimationCadence(target.observedTileObject.parts, true)) return true;
		for (ObjectRenderablePart part : target.observedTileObject.parts)
		{
			Model model = part.renderable instanceof Model ? (Model) part.renderable
				: part.renderable != null ? part.renderable.getModel() : null;
			if (model != null && model.getFaceTextures() != null) return true;
		}
		return false;
	}

	private UpdateHeuristicSnapshot buildTileObjectHeuristicSnapshot(BillboardTarget target, FrameCaptureSettings settings)
	{
		if (target.observedTileObject == null) return UpdateHeuristicSnapshot.empty();
		long position = 0;
		int animation = 1, identity = 1, model = 1, appearance = target.tileObject.getId(), texture = 1, view = 1;
		boolean animated = isCadenceControlledObject(target, settings.limitFrames);
		for (ObjectRenderablePart part : target.observedTileObject.parts)
		{
			BillboardRenderRequest request = requestFactory.build(target, part);
			if (request == null) continue;
			UpdateHeuristicSnapshot snapshot = captureSnapshot(request, target.getDepth(), animated, settings, false);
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
		return new UpdateHeuristicSnapshot(target.getDepth(), position, animation, model, texture, view,
			animated, identity, appearance, null);
	}

	private SpriteShadowType shadowTypeFor(BillboardTarget target)
	{
		return target.classifiedType == ClassifiedObjectType.EFFECT || target.classifiedType == ClassifiedObjectType.PROJECTILE
			? SpriteShadowType.OFF : config.shadowType();
	}

	private SpriteCapture renderBillboardImage(
		List<FaceDraw> faces,
		Rectangle bounds,
		int outlinePadding,
		double qualityScaleOverride,
		SpriteShadowType shadowType)
	{
		Rectangle imageBounds = BillboardGeometryUtils.expandedBounds(bounds, outlinePadding);
		double qualityScale = renderQualityScale(qualityScaleOverride);
		int imageWidth = Math.max(1, (int) Math.round(imageBounds.width * qualityScale));
		int imageHeight = Math.max(1, (int) Math.round(imageBounds.height * qualityScale));
		if (!BillboardGeometryUtils.isUsableDrawSize(imageWidth, imageHeight))
		{
			return null;
		}

		BufferedImage image = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB);
		int[] imagePixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		int colorBands = config.billboardColorBands();
		for (FaceDraw face : faces)
		{
			if (face.isTextured())
			{
				BillboardFaceRasterizer.rasterizeTexturedFace(
					imagePixels,
					imageWidth,
					imageHeight,
					imageBounds,
					qualityScale,
					face,
					colorBands
				);
				continue;
			}

			int snappedColor = NpcSnapColorBanding.snapFacePixel(face.getArgb(), colorBands);
			BillboardFaceRasterizer.rasterizeSolidFace(
				imagePixels,
				imageWidth,
				imageHeight,
				imageBounds,
				qualityScale,
				face,
				snappedColor
			);
		}

		SpriteShadowMask projectedShadow = SpriteShadowRenderer.capture(imagePixels, imageWidth, imageHeight, shadowType, shadowScratch);
		if (hasAnyEdgeEffect())
		{
			BillboardOutlineRenderer.applyOutline(image, outlineScratch,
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
		return BillboardRenderQuality.fromPercent(config.renderBillboardQuality());
	}

	private double renderQualityScale(double qualityScale)
	{
		return BillboardRenderQuality.clamp(qualityScale);
	}

	private int qualityKey(double qualityScale)
	{
		return BillboardRenderQuality.key(qualityScale);
	}

	private void ensureSpriteScratchCapacity(int vertexCount)
	{
		if (spriteXScratch.length >= vertexCount)
		{
			return;
		}

		spriteXScratch = new float[vertexCount];
		spriteYScratch = new float[vertexCount];
		spriteDepthScratch = new float[vertexCount];
	}

	private boolean canCullBodyAlone(BillboardRenderRequest request, Rectangle bounds)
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

	private BuiltFaces buildFaces(
		Model model,
		float[] spriteX,
		float[] spriteY,
		float[] spriteDepth,
		long nowMillis,
		int animatedTextureId,
		boolean cullBackFaces,
		float bodyBottom
	)
	{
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
		int lightBoostPercent = BillboardBrightness.effectiveLightBoostPercent(client, config, model);

		for (int face = 0; face < faceCount; face++)
		{
			int a = faceIndices1[face];
			int b = faceIndices2[face];
			int c = faceIndices3[face];
			if (BillboardColorUtils.isInvisibleFace(face, faceColors3, transparencies))
			{
				continue;
			}
			if (modelY != null && Math.max(modelY[a], Math.max(modelY[b], modelY[c])) > bodyBottom)
			{
				continue;
			}
			if (cullBackFaces && BillboardGeometryUtils.isBackFace(spriteX, spriteY, spriteDepth, a, b, c))
			{
				continue;
			}

			int alpha = transparencies == null || face >= transparencies.length ? 255 : 255 - (transparencies[face] & 0xFF);
			int textureId = textures != null && face < textures.length ? Short.toUnsignedInt(textures[face]) : 0xFFFF;
			int rawColor = BillboardColorUtils.resolveFaceArgb(face, faceColors1, faceColors2, faceColors3,
				unlitFaceColors, alpha, textureId == 0xFFFF ? model : null);
			if (BillboardColorUtils.isSkippedCapeArtifactFaceColor(rawColor))
			{
				continue;
			}
			int color = BillboardColorUtils.applyLightBoost(rawColor, lightBoostPercent);

			double depth = (spriteDepth[a] + spriteDepth[b] + spriteDepth[c]) / 3.0;
			TextureSample sample = null;
			TextureUvs uvs = null;
			if (textureId != 0xFFFF)
			{
				sample = textureResolver.resolveTextureSample(textureId, nowMillis, animatedTextureId);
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

		return new BuiltFaces(faces, textureStateHash);
	}

	private BillboardRenderResult renderRenderableBillboard(BillboardRenderRequest request, FrameUpdatePlan updatePlan,
		SpriteShadowType shadowType)
	{
		if (updatePlan != null && updatePlan.isCompleted()) updatePlan = null;
		Renderable renderable = request.renderable;
		Model model = request.model;
		LocalPoint localPoint = request.localPoint;
		if (localPoint == null)
		{
			return null;
		}

		long nowMillis = System.currentTimeMillis();
		CachedBillboard cached = billboardCache.get(renderable);
		int vertexCount = model == null ? 0 : model.getVerticesCount();
		if (vertexCount <= 0)
		{
			return renderable instanceof Actor && cached != null
				? drawCachedBillboard(request, renderable, cached, nowMillis, null) : null;
		}
		boolean cacheInvalidated = false;
		boolean spriteRedrawn = false;
		boolean updatePlanSucceeded = false;
		BillboardDrawGeometry reusableGeometry = null;
		if (updatePlan != null)
		{
			ensureSpriteScratchCapacity(vertexCount);
			float[] spriteX = spriteXScratch;
			float[] spriteY = spriteYScratch;
			float[] spriteDepth = spriteDepthScratch;
			float lowestY = BillboardGeometryUtils.transformVertices(model, request.relativeYaw, request.relativePitch,
				0, 0, spriteX, spriteY, spriteDepth);
			float bodyBottom = renderable instanceof NPC ? BillboardGeometryUtils.airborneBodyBottom(model) : Float.NaN;
			if (Float.isFinite(bodyBottom))
			{
				// Let the ground shadow renderer handle the shadow independently of the sprite.
				lowestY = bodyBottom;
			}

			BuiltFaces builtFaces = buildFaces(model, spriteX, spriteY, spriteDepth, nowMillis, request.animatedTextureId, true, bodyBottom);
			if (builtFaces.faces.isEmpty())
			{
				builtFaces = buildFaces(model, spriteX, spriteY, spriteDepth, nowMillis, request.animatedTextureId, false, bodyBottom);
			}
			if (!builtFaces.faces.isEmpty())
			{
				List<FaceDraw> faces = builtFaces.faces;
				Rectangle sourceBounds;
				sourceBounds = BillboardGeometryUtils.computeBounds(faces);
				if (BillboardGeometryUtils.isUsableSourceBounds(sourceBounds))
				{
					int outlinePadding = outlinePadding(updatePlan.qualityScale);
					Rectangle imageBounds = BillboardGeometryUtils.expandedBounds(sourceBounds, outlinePadding);
					BillboardDrawGeometry previewGeometry;
					previewGeometry = buildDrawGeometry(request, renderable, imageBounds, sourceBounds, lowestY, request.relativePitch);
					if (previewGeometry == null)
					{
						return cached == null ? null : drawCachedBillboard(request, renderable, cached, nowMillis, null);
					}

					BillboardCacheKey cacheKey;
					cacheKey = buildCacheKey(
						request,
						outlinePadding,
						config.billboardColorBands(),
						builtFaces.textureStateHash,
						qualityKey(updatePlan.qualityScale),
						textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, nowMillis)
					);
					cacheInvalidated = updatePlan.isForcedRedraw()
						|| shouldRefreshCache(renderable, cacheKey, imageBounds, nowMillis);
					if (cacheInvalidated)
					{
						updatePlan.redrawReasons.addAll(BillboardRedrawReason.cacheChanges(cached, cacheKey, imageBounds, nowMillis));
					}
					if (!cacheInvalidated && cached != null)
					{
						cached.touch(nowMillis);
						updatePlanSucceeded = true;
						if (imageBounds.equals(cached.bounds) && sourceBounds.equals(cached.contentBounds)
							&& (!(renderable instanceof NPC) || Float.compare(lowestY, cached.lowestY) == 0))
						{
							reusableGeometry = previewGeometry;
						}
					}
					if (cacheInvalidated)
					{
						faces.sort(Comparator.comparingDouble(FaceDraw::getDepth).reversed());
						SpriteCapture rendered = renderBillboardImage(
							faces,
							sourceBounds,
							outlinePadding,
							updatePlan.qualityScale,
							shadowType
						);
						if (rendered != null)
						{
							BillboardModelBounds modelBounds = BillboardModelBounds.sample(model, renderable instanceof Projectile);
							cached = new CachedBillboard(cacheKey, imageBounds, sourceBounds, rendered, nowMillis, modelBounds, lowestY);
							debug.recordBillboardRedraw(cached, updatePlan.redrawReasons);
							billboardCache.put(renderable, cached);
							actorResizeObservations.remove(renderable);
							spriteRedrawn = true;
							updatePlanSucceeded = true;
							reusableGeometry = previewGeometry;
						}
					}
				}
			}
		}

		if (cached == null)
		{
			return null;
		}

		if (updatePlan != null && updatePlanSucceeded)
		{
			updatePlan.partSucceeded(renderable);
		}

		return drawCachedBillboard(request, renderable, cached, spriteRedrawn ? -1L : nowMillis, reusableGeometry);
	}

	private BillboardRenderResult drawCachedBillboard(
		BillboardRenderRequest request,
		Renderable renderable,
		CachedBillboard cached,
		long touchMillis,
		BillboardDrawGeometry reusableGeometry)
	{
		if (touchMillis >= 0L)
		{
			cached.touch(touchMillis);
		}

		if (renderable instanceof Actor)
			debug.recordActorFrames((Actor) renderable, request.animationId, request.animationFrame,
				cached.key.animationFrame, request.poseAnimationFrame, cached.key.poseAnimationFrame);
		BillboardDrawGeometry geometry = reusableGeometry != null ? reusableGeometry
			: buildCachedDrawGeometry(request, cached);
		if (geometry == null) return null;
		BillboardRenderResult result = new BillboardRenderResult(geometry, cached.image, cached.bounds);
		result.rowSpans = cached.rowSpans;
		return result;
	}

	BillboardDrawGeometry buildCachedDrawGeometry(BillboardRenderRequest request, CachedBillboard cached)
	{
		return buildDrawGeometry(request, request.renderable, cached.bounds, cached.contentBounds,
			cached.lowestY, cached.key.relativePitch);
	}

	private void prepareShadows(List<PreparedBillboardDraw> draws, Rectangle viewport)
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
		for (PreparedBillboardDraw draw : draws)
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
				.comparingDouble((PreparedBillboardDraw draw) -> draw.shadowDistanceSquared)
				.thenComparing(draw -> !shadowCasters.contains(draw.request.renderable))
				.thenComparingLong(draw -> draw.stableCasterOrder)
				.thenComparingInt(draw -> System.identityHashCode(draw.request.renderable)));
		}
		shadowCasters.clear();
		for (PreparedBillboardDraw draw : shadowCandidates)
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

	private BillboardRenderResult projectShadow(PreparedBillboardDraw draw, CachedBillboard cached,
		ShadowLighting lighting, LocalPoint lantern, double yaw, Color color, Rectangle viewport)
	{
		BillboardRenderRequest request = draw.request;
		ActorGroundAnchor actorGround = request.renderable instanceof Actor ? actorGroundAnchor((Actor) request.renderable) : null;
		if (lighting != ShadowLighting.DIRECTIONAL_DOWN)
		{
			return groundShadowLayer(cached.shadow.directionalCaster(), draw.geometry, request, cached,
				lightVector(lighting, request, lantern, yaw), actorGround, color, viewport);
		}
		BillboardCanvasPoint ground = actorGround != null ? actorGround.canvas
			: depthCalculator.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset);
		if (ground == null)
		{
			return null;
		}
		BillboardDrawGeometry geometry = actorGround != null
			? ShadowProjection.downward(cached.shadow, draw.geometry, lighting, ground)
			: ShadowProjection.downward(cached.shadow, draw.geometry, lighting, ground.depth);
		return geometry != null && viewport.intersects(geometry.bounds)
			? new BillboardRenderResult(geometry, cached.shadow.tinted(color), cached.bounds) : null;
	}

	private BillboardRenderResult groundShadowLayer(SpriteShadowMask mask, BillboardDrawGeometry geometry,
		BillboardRenderRequest request, CachedBillboard cached, ShadowLightVector light, ActorGroundAnchor actorGround,
		Color color, Rectangle viewport)
	{
		if(mask==null) return null;
		LocalPoint location=actorGround==null ? request.localPoint : actorGround.localPoint;
		if (location == null) return null;
		double groundZ=actorGround==null ? BillboardDepthCalculator.worldHeight(
			Perspective.getTileHeight(client,request.localPoint,request.plane),request.verticalOffset) : actorGround.height;
		double unit=cached.bounds.width/(double)cached.image.getWidth();
		BillboardDrawGeometry projected=ShadowProjection.ground(mask,geometry,depthCalculator,
			location.getX(),location.getY(),groundZ,unit,
			ActorWorldPlane.viewingBearing(client,location),light,actorGround==null ? null : actorGround.canvas);
		return projected != null && viewport.intersects(projected.bounds)
			? new BillboardRenderResult(projected, mask.tinted(color), cached.bounds) : null;
	}

	private LocalPoint lanternPlayerLocation(ShadowLighting lighting)
	{
		return lighting == ShadowLighting.PLAYER_LANTERN
			? WorldViewLocationResolver.toMainWorld(client, client.getLocalPlayer()) : null;
	}
	private double cameraYawRadians()
	{
		return client.isGpu() ? client.getCameraFpYaw() : client.getCameraYaw()*Math.PI*2/Perspective.SINE14.length;
	}
	private ShadowLightVector lightVector(ShadowLighting lighting, BillboardRenderRequest request, LocalPoint player, double yaw)
	{
		if (lighting == ShadowLighting.PLAYER_LANTERN)
		{
			return ShadowLightVector.lantern(request.localPoint, player);
		}
		return ShadowLightVector.resolve(lighting, 0, 0, Double.NaN, Double.NaN, yaw);
	}

	private BillboardCacheKey buildCacheKey(
		BillboardRenderRequest request,
		int outlinePadding,
		int colorBands,
		int textureStateHash,
		int renderQualityKey,
		int animatedTextureOffsetStateHash)
	{
		return BillboardCacheKey.create(
			request,
			config,
			outlinePadding,
			colorBands,
			renderQualityKey,
			textureStateHash,
			animatedTextureOffsetStateHash,
			BillboardBrightness.effectiveLightBoostPercent(client, config, request.model));
	}

	private BillboardCacheKey buildPreviewCacheKey(BillboardRenderRequest request, double qualityScale, long nowMillis)
	{
		return BillboardCacheKey.preview(
			request,
			config,
			outlinePadding(qualityScale),
			qualityKey(qualityScale),
			textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, nowMillis),
			BillboardBrightness.effectiveLightBoostPercent(client, config, request.model));
	}

	private Rectangle buildDrawRect(Rectangle cachedBounds, int anchorX, int anchorY, int targetWidth, int targetHeight)
	{
		double originX = (-cachedBounds.x) * (targetWidth / (double) cachedBounds.width);
		double originY = (-cachedBounds.y) * (targetHeight / (double) cachedBounds.height);
		int drawX = (int) Math.round(anchorX - originX);
		int drawY = (int) Math.round(anchorY - originY);
		if (!BillboardGeometryUtils.isUsableDrawSize(targetWidth, targetHeight))
		{
			return null;
		}

		return new Rectangle(drawX, drawY, targetWidth, targetHeight);
	}

	BillboardDrawGeometry buildDrawGeometry(
		BillboardRenderRequest request,
		Renderable renderable,
		Rectangle billboardBounds,
		Rectangle contentBounds)
	{
		return buildDrawGeometry(request, renderable, billboardBounds, contentBounds, Float.NaN, request.relativePitch);
	}

	private BillboardDrawGeometry buildDrawGeometry(BillboardRenderRequest request, Renderable renderable,
		Rectangle billboardBounds, Rectangle contentBounds, float lowestY, int capturedPitch)
	{
		boolean actor = renderable instanceof Actor;
		boolean worldPlane = actor && config.enableActorWorldPlaneProjection();
		double actorHeight = actor && request.localPoint != null ? actorWorldHeight((Actor) renderable, request) : Double.NaN;
		BillboardCanvasPoint flightGround = null;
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
			BillboardDrawGeometry projected = ActorWorldPlane.project(depthCalculator, location, actorHeight,
				ActorWorldPlane.viewingBearing(client, location), billboardBounds, contentBounds, flightGround, lowestY);
			if (projected == null) return null;
			Rectangle visible = projected.bounds;
			return !isOutsideViewport(visible.x, visible.y, visible.width, visible.height)
				|| !canCullBodyAlone(request, visible) ? projected : null;
		}
		// Scenery and items must keep the cached sprite's scale independent of
		// mutable model height. Effects retain their specialized anchors below.
		boolean modelOrigin = !(renderable instanceof Projectile)
			&& !(renderable instanceof ActorSpotAnim) && !(renderable instanceof GraphicsObject);
		BillboardCanvasPoint base = actor && request.localPoint != null
			? depthCalculator.projectCanvasPoint(request.localPoint.getX(), request.localPoint.getY(), actorHeight)
			: modelOrigin ? depthCalculator.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset) : null;
		double canvasScale = client.getScale();
		Rectangle drawRect = renderable instanceof Projectile
			? BillboardProjectileGeometry.drawBounds(depthCalculator, (Projectile) renderable, billboardBounds, client.getScale())
			: modelOrigin
				? BillboardGeometryUtils.projectedDrawBounds(billboardBounds, base, canvasScale)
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

		BillboardDrawGeometry geometry;
		if (actor && base != null)
		{
			double slope = BillboardGeometryUtils.projectionShearSlope(base.verticalRight, base.verticalUp);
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
			geometry = BillboardDrawGeometry.actorSkew(drawRect, billboardBounds, contentBounds, slope);
		}
		else
		{
			geometry = BillboardDrawGeometry.rectangular(drawRect);
		}
		Rectangle visibleBounds = geometry.bounds;
		return !isOutsideViewport(visibleBounds.x, visibleBounds.y, visibleBounds.width, visibleBounds.height)
			|| !canCullBodyAlone(request, visibleBounds)
			? geometry
			: null;
	}

	private double actorWorldHeight(Actor actor, BillboardRenderRequest request)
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
		return BillboardDepthCalculator.worldHeight(tileHeight, request.verticalOffset);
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

	private Rectangle buildLegacyDrawRect(
		BillboardRenderRequest request,
		Renderable renderable,
		Rectangle billboardBounds)
	{
		Point basePoint = Perspective.localToCanvas(client, request.localPoint, request.plane, request.verticalOffset);
		Point centerPoint = Perspective.localToCanvas(client, request.localPoint, request.plane, request.verticalOffset + (renderable.getModelHeight() / 2));
		Point topPoint = Perspective.localToCanvas(client, request.localPoint, request.plane, request.verticalOffset + renderable.getModelHeight());
		// Scale in model space using the camera-forward depth. Radial distance makes
		// targets at the edge of the FOV too small, while the projected endpoint height
		// varies excessively because the endpoints have different perspective depths.
		double forwardDepth = depthCalculator.cameraForwardDepth(
			request.localPoint,
			request.plane,
			request.verticalOffset + (renderable.getModelHeight() / 2.0));
		int targetHeight = 0;
		if (BillboardGeometryUtils.isUsableDistance(forwardDepth))
		{
			// Perspective.localToCanvas uses the client scale for both CPU and GPU
			// projections. Keep effect sprites on the same scale as occlusion rays.
			double perspectiveScale = client.getScale() / forwardDepth;
			targetHeight = BillboardGeometryUtils.scaledSize(billboardBounds.height, perspectiveScale);
		}
		if (targetHeight <= 0)
		{
			targetHeight = BillboardGeometryUtils.projectedHeight(basePoint, topPoint);
		}
		if (targetHeight <= 0)
		{
			targetHeight = fallbackDrawHeight(projectedModelCanvasBounds(request));
		}
		int targetWidth = BillboardGeometryUtils.aspectWidth(billboardBounds, targetHeight);
		Point anchorPoint = drawAnchorPoint(request, basePoint, centerPoint, topPoint);
		if (anchorPoint == null)
		{
			Rectangle modelBounds = projectedModelCanvasBounds(request);
			anchorPoint = modelBounds != null && !modelBounds.isEmpty()
				? new Point(modelBounds.x + (modelBounds.width / 2), modelBounds.y + (modelBounds.height / 2))
				: viewportCenterPoint();
			billboardBounds = new Rectangle(
				billboardBounds.x,
				billboardBounds.y + (billboardBounds.height / 2),
				billboardBounds.width,
				billboardBounds.height
			);
		}

		int anchorX = anchorPoint.getX();
		int anchorY = anchorPoint.getY();
		if (!BillboardGeometryUtils.isUsableCanvasCoordinate(anchorX) || !BillboardGeometryUtils.isUsableCanvasCoordinate(anchorY))
		{
			return null;
		}

		return buildDrawRect(billboardBounds, anchorX, anchorY, targetWidth, targetHeight);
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

	private Point drawAnchorPoint(BillboardRenderRequest request, Point basePoint, Point centerPoint, Point topPoint)
	{
		if (request.verticalAnchor == VerticalAnchor.CENTER)
		{
			if (centerPoint != null)
			{
				return centerPoint;
			}

			if (basePoint != null && topPoint != null)
			{
				return new Point((basePoint.getX() + topPoint.getX()) / 2, (basePoint.getY() + topPoint.getY()) / 2);
			}

			if (basePoint != null)
			{
				return basePoint;
			}

			return topPoint;
		}

		if (basePoint != null)
		{
			return basePoint;
		}

		if (centerPoint != null && topPoint != null)
		{
			int x = (centerPoint.getX() * 2) - topPoint.getX();
			int y = (centerPoint.getY() * 2) - topPoint.getY();
			return new Point(x, y);
		}

		if (centerPoint != null)
		{
			return centerPoint;
		}

		return topPoint;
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
		return BillboardRenderQuality.rasterSafePadding(outlinePadding(), qualityScale);
	}

	private boolean hasAnyEdgeEffect()
	{
		return config.enableBillboardHighlightOutline()
			|| config.enableBillboardShadowOutline()
			|| config.enableBillboardSpriteOutline()
			|| (config.shadowType() != SpriteShadowType.OFF)
			|| config.enableBillboardHighlightInline()
			|| config.enableBillboardShadowInline()
			|| config.enableBillboardSpriteInline();
	}

	private ObservedTileObject buildObservedTileObject(TileObject tileObject)
	{
		ObservedTileObject replacement = modelCompatibility == null ? null : modelCompatibility.observed(tileObject);
        return replacement != null ? replacement : ObservedTileObjectBuilder.build(tileObject);
	}

	private int modelWorldHeight(BillboardRenderRequest request, int localX, int localY, float vertexY)
	{
		if (request == null || !Float.isFinite(vertexY))
		{
			return 0;
		}

		// Model Y is signed in RuneLite model space: negative values are above
		// the model origin. Height offsets use the same upward-positive convention
		// as Perspective.localToCanvas, so both are subtracted from world z.
		if (Double.isFinite(request.resolvedWorldHeight)) return (int) Math.round(request.resolvedWorldHeight + vertexY);
		return (int) Math.round(BillboardDepthCalculator.worldHeight(
			tileHeightAt(localX, localY, request.plane), request.verticalOffset) + vertexY);
	}

	private int tileHeightAt(int localX, int localY, int plane)
	{
		return Perspective.getTileHeight(client, new LocalPoint(localX, localY), plane);
	}

}
