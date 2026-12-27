package com.kierenboal.npcsnap;

import static java.util.Collections.*;
import java.awt.*;
import java.util.List;
import net.runelite.api.Point;
import lombok.*;
import com.kierenboal.npcsnap.compatibility.*;

import com.kierenboal.npcsnap.features.*;
import com.kierenboal.npcsnap.export.*;
import com.kierenboal.npcsnap.occlusion.*;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.state.*;
import com.kierenboal.npcsnap.state.RenderMetrics.Timer;
import com.kierenboal.npcsnap.targeting.SceneDrawCallbacks.OverlayAccess;
import com.kierenboal.npcsnap.targeting.*;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.*;

import static java.lang.Math.*;
import static com.kierenboal.npcsnap.targeting.ObjectClassification.*;

@lombok.extern.slf4j.Slf4j
@lombok.experimental.FieldDefaults(level=AccessLevel.PRIVATE)
class NpcBillboardOverlay extends Overlay implements OverlayAccess {
    private static final int BILLBOARD_FULL_CIRCLE = SpriteAngles.BILLBOARD_FULL_CIRCLE;
    private final SpriteShadowRenderer.Scratch shadowScratch =
        new SpriteShadowRenderer.Scratch();
    private static final int OUTLINE_PADDING = 1;
    private static final int FALLBACK_MAX_DRAW_SIZE = 8192;
    final Client client;
    final ItemManager itemManager;
    final NpcSnapConfig config;
    final NpcSnapDebug debug;
    final SceneProjection camera;
    final WorldOcclusionCollector collector;
    WorldView occlusionView;
    final SpriteOrientation orientation;
    final SpriteCache cache = new SpriteCache();
    final TextureResolver textureResolver;
    final RenderMetrics metrics = new RenderMetrics();
    final GroundItemTracker groundItems = new GroundItemTracker();
    final Map<Renderable, GroundItemPile> groundPiles = new IdentityHashMap<>();
    final Set<GroundItemPile> drawablePiles = IdentitySets.create();
    final Map<TileObject, ObjectObservation> observations = new IdentityHashMap<>();
    final Map<TileObject, ObjectObservation> visibleObjects = new IdentityHashMap<>();
    final Object observationLock = new Object();
    final Map<Renderable, SpriteTarget> activeTargets = new IdentityHashMap<>();
    final SpriteVisibility visibility = new SpriteVisibility();
    final Set<TileObject> selectedTiles = IdentitySets.create();
    final Set<Renderable> failedCaptures = IdentitySets.create();
    final Set<TileObject> failedTiles = IdentitySets.create();
    volatile Set<TileObject> evaluatedTiles = emptySet();
    volatile Set<SceneryCategory> categories = emptySet();
    final FrameRenderableTracker<Renderable> sceneDraws = new FrameRenderableTracker<>();
    final FrameRenderableTracker<TileObject> suppressedTiles = new FrameRenderableTracker<>();
    final StaticScenerySprites scenery = new StaticScenerySprites();
    final SceneryCategories filters;
    volatile boolean gpuScenery;
    final UpdateQueue updateQueue = new UpdateQueue();
    final ClassificationDebug classification;
    @lombok.experimental.PackagePrivate final RetroProjectileTracker retroProjectiles;
    final Map<TargetKey, FrameUpdatePlan> plans = new HashMap<>();
    final Map<TargetKey, UpdateSnapshot> snapshots = new HashMap<>();
    final Set<TargetKey> attachedEffects = new HashSet<>();
    final Map<Actor, ActorFrameObservation> actorFrames = new IdentityHashMap<>();
    final Map<Actor, ActorGroundAnchor> anchors = new IdentityHashMap<>();
    boolean anchorsActive;
    final Set<TargetKey> compositeResizes = new HashSet<>();
    final Map<Actor, Boolean> resizeChecks = new IdentityHashMap<>();
    final OutlineRenderer.Scratch outlineScratch = new OutlineRenderer.Scratch();

    final OcclusionMask mask = new OcclusionMask();
    final SpriteVertices spriteVertices = new SpriteVertices();
    final SpriteFrameBuffer frameBuffer = new SpriteFrameBuffer(mask, this::depthSurface);
    final OcclusionDebugSampler occlusionDebug = new OcclusionDebugSampler(mask, this::depthSurface);
    final Set<Renderable> casters = IdentitySets.create();
    final List<PreparedDraw> sortedCasters = new ArrayList<>();
    int selectionCycle = Integer.MIN_VALUE;
    final InteractionState interaction = new InteractionState();
    final ActorStackTracker stacks = new ActorStackTracker();
    final ActorDrawOrderTracker drawOrder = new ActorDrawOrderTracker();
    int lastLightBoost = Integer.MIN_VALUE;
    int lastRetroBoost = Integer.MIN_VALUE;
    final RenderRequestFactory factory;
    final SceneVisibility sceneVisibility;
    RetroModelCompatibility retroModels;

    @Inject
    void setCompatibility(RetroModelCompatibility compatibility){
        factory.compatibility = compatibility;
        retroModels = compatibility;
        collector.compatibility = compatibility;
    }

    @Inject private InteractHighlightCompatibility highlights;
    @Inject private ScreenFade screenFade;
    @Inject private SkillingThoughtBubbleOverlay bubbles;
    final BillboardTargetEligibility eligibility;
    final ActorOverheadRenderer overheads;
    volatile boolean active;
    final WorldViewVisibility visibleViews;

    @Inject
    NpcBillboardOverlay(Client client, ItemManager itemManager, NpcSnapConfig config, NpcSnapDebug debug, SceneVisibility sceneVisibility, WorldViewVisibility visibleViews){
        this.client = client;
        this.sceneVisibility = sceneVisibility;
        this.visibleViews = visibleViews;
        this.itemManager = itemManager;
        this.config = config;
        this.debug = debug;
        this.camera = new SceneProjection(client);
        this.filters = new SceneryCategories(client);
        this.textureResolver = new TextureResolver(client);
        this.collector = new WorldOcclusionCollector(client, config, camera, log, sceneVisibility, textureResolver);
        this.orientation = new SpriteOrientation(client, config);
        this.factory = new RenderRequestFactory(
            client, config, orientation);
        this.eligibility = new BillboardTargetEligibility(
            client, config, factory, this::projectedBounds,
            this::centerInFront, this::vertexInFront);
        this.classification = new ClassificationDebug(client, config, log);
        this.retroProjectiles = new RetroProjectileTracker(client, config);
        this.factory.flightPosition = retroProjectiles::position;
        this.overheads = new ActorOverheadRenderer(client, config);
        setLayer(OverlayLayer.ABOVE_SCENE);
        setPosition(OverlayPosition.DYNAMIC);
        setPriority(PRIORITY_HIGHEST);
    }

    @Override public Dimension render(Graphics2D graphics){
        if(!active) return null;

        try (Timer ignored = metrics.time("Render overlay")){
            var view = client.getGameState() == GameState.LOGGED_IN
                ? client.getTopLevelWorldView() : null;
            if(view == null){
                clearActiveState();
                clearBillboardCache();
                return null;
            }

            // The scene has now established the camera and viewport for this draw.
            camera.beginRender();
            anchors.clear();
            anchorsActive=true;
            List<SpriteTarget> visibleTargets;
            try (Timer timer = metrics.time("Find visible targets")){
                visibleTargets = currentTargets(view);
            }

            interaction.update(client, groundItems.entries());
            plans.clear();
            clearFrameSnapshots();
            actorFrames.clear();
            List<PreparedDraw> draws = new ArrayList<>(visibleTargets.size());
            prepareDraws(visibleTargets, draws);
            draws.removeIf(this::hiddenDraw);
            var tint = screenFade == null ? null : screenFade.currentTint();
            compositeDraws(graphics, draws, tint);

            try (Timer timer = metrics.time("Render actor overheads")){
                if(tint != null && config.useRetroOverheads() && !draws.isEmpty()){
                    screenFade.drawTinted(graphics, tint, layer -> overheads.render(layer, draws));
                } else {
                    overheads.render(graphics, draws);
                }
            }
            if(bubbles != null) bubbles.render(graphics, draws, tint);
            publishDrawableActor2d(draws);

            return null;
        } finally {
            camera.endRender();
            anchorsActive=false;
            anchors.clear();
            actorPreviewGeometry.clear();
            presentations.clear();
            actorFrames.clear();
            metrics.finishFrame();
            drawPerformanceMetrics(graphics);
        }
    }

    void setActive(boolean active){
        this.active = active;
        if(active && client.getLocalPlayer() != null)
            interaction.onLocalPlayerInteractionChanged(client.getLocalPlayer().getInteracting(), client.getTickCount());
        if(!active){
            frameBuffer.clearHighlight();
            retroProjectiles.clear();
            clearActiveState();
        }
        if(!active && visibleViews != null) visibleViews.clear();
    }

    private void drawPerformanceMetrics(Graphics2D graphics){
        if(!metrics.isEnabled() || graphics == null) return;

        var viewport = getViewportBounds();
        if(viewport.width <= 0 || viewport.height <= 0) return;

        debug.drawPerformanceMetrics(graphics, viewport, metrics.rows(Integer.MAX_VALUE));
    }

    void trackGroundItem(TileItem item, Tile tile){ groundItems.track(item, tile); }

    void untrackGroundItem(TileItem item){
        if(item == null) return;

        groundItems.untrack(item);
        clearGroundItem(item);
    }

    void clearGroundItems(){
        for(var item : groundItems.items()) clearGroundItem(item);

        groundItems.clear();
        groundPiles.clear();
        drawablePiles.clear();
    }

    private boolean hiddenDraw(PreparedDraw draw){
        var entity = draw.request.renderable;
        var object = draw.occlusionIgnoredTileObject;
        var pile = groundPiles.get(entity);
        // A successful retry must wait until the native fallback is hidden again.
        if(pile != null && !drawablePiles.contains(pile)) return true;
        if(object != null ? !visibility.activeTileObjects.contains(object)
            : !visibility.shouldHideRenderable(entity, true)) return true;
        if(retroModels != null && retroModels.isStandIn(entity) && !retroModels.suppressesStandIns(object))
            return true;
        return scenery.manages(object) && !scenery.isReplaced(object)
            && (retroModels == null || !retroModels.replaces(object));
    }

    private void clearGroundItem(TileItem item){
        clearInteractionIfMatches(item);
        cache.remove(item);
        activeTargets.remove(item);
        visibility.activeBillboards.remove(item);
        visibility.suppressedRenderables.remove(item);
        failedCaptures.remove(item);
    }

    private void clearActiveState(){
        collector.clear();
        activeTargets.clear();
        stacks.clear();
        drawOrder.clear();
        collector.clearInterest();
        clearInteractionState();
        visibility.clearSelections();
        clearRenderQueue();
        clearActiveSnapshots();
    }

    private void clearActiveSnapshots(){
        anchors.clear();
        visibility.clearSnapshots();
        sceneDraws.clear();
        evaluatedTiles = emptySet();
        selectedTiles.clear();
        failedCaptures.clear();
        failedTiles.clear();
    }

    private void clearRenderQueue(){
        updateQueue.clear();
        classification.clear();
        plans.clear();
        clearResizeChecks();
    }

    private void clearResizeChecks(){
        resizeChecks.clear();
        clearFrameSnapshots();
    }

    private void clearFrameSnapshots(){
        snapshots.clear();
        attachedEffects.clear();
        compositeResizes.clear();
    }

    /** A varbit changed, so farming patches and similar objects may show a new form. */
    void invalidateSceneryTransforms(){ filters.invalidateTransforms(); }

    void clearTileObjects(){
        filters.clear();
        interaction.clear();
        synchronized(observationLock){
            clearObjectSprites(observations.values());
            clearObjectSprites(visibleObjects.values());
            observations.clear();
            visibleObjects.clear();
        }
        visibility.clearActiveTileObjects();
        evaluatedTiles = emptySet();
        selectedTiles.clear();
        failedTiles.clear();
    }

    void clearTextureCache(){ textureResolver.clear(); }

    void invalidateModelCompatibility(){
        clearBillboardCache();
        clearActiveSnapshots();
        selectionCycle = Integer.MIN_VALUE;
        collector.clear();
    }

    void clearBillboardCache(){
        casters.clear();
        sortedCasters.clear();
        shadowScratch.clear();
        cache.clear();
        failedCaptures.clear();
        failedTiles.clear();
        crowdActors.clear();
        clearResizeChecks();
    }

    boolean isActorWorldViewVisible(Actor actor){
        return visibleViews == null || visibleViews.isVisible(actor);
    }

    boolean shouldForceActorResizeRedraw(Actor actor){
        if(!isActorWorldViewVisible(actor) || !config.enableAnimationFrameSnapping()
            || config.redrawOnClickboxResizePercent() <= 0)
            return false;
        var cached = cache.get(actor);
        if(cached == null || cached.modelBounds == null) return false;
        Boolean observedResize = resizeChecks.get(actor);
        if(observedResize != null) return observedResize;
        var target = activeTargets.get(actor);
        var snapshot = target != null ? snapshots.get(target.targetKey) : null;
        var current = snapshot != null ? snapshot.geometry : ModelBounds.sample(retroModels == null ? actor.getModel() : retroModels.model(actor), false);
        boolean resized = current != null && current.exceeds(cached.modelBounds, config.redrawOnClickboxResizePercent());
        resizeChecks.put(actor, resized);
        return resized;
    }

    @Override public void noteSceneRenderable(Renderable entity){ sceneDraws.record(entity); }

    @Override public void noteSceneActorDraw(Actor actor){ drawOrder.record(actor); }

    private void clearObjectSprites(Collection<ObjectObservation> observations){
        for(var observed : observations){
            if(observed == null) continue;

            for(var part : observed.parts){
                if(part.renderable != null) cache.remove(part.renderable);
            }
        }
    }

    void beginFrame(){
        anchors.clear();
        if(visibleViews != null) visibleViews.beginFrame();
        clearResizeChecks();
        metrics.beginFrame(config.debugPerformanceMetrics());
        camera.beginFrame();
        try (Timer ignored = metrics.time("Begin frame")){
            int effectiveLightBoost = SpriteBrightness.effectiveLightBoostPercent(client,
                config.billboardLightBoostPercent());
            int effectiveRetroNpcSwapperBrightness = SpriteBrightness.effectiveLightBoostPercent(client,
                config.retroNpcSwapperBrightness());
            if(lastLightBoost != effectiveLightBoost
                || lastRetroBoost != effectiveRetroNpcSwapperBrightness){
                clearBillboardCache();
                lastLightBoost = effectiveLightBoost;
                lastRetroBoost = effectiveRetroNpcSwapperBrightness;
            }
            long now = System.currentTimeMillis();
            cache.expire(now);
            textureResolver.expire(now);
            collector.resetFrame();
            occlusionView = null;
            occlusionDebug.clear();
            categories = SceneryCategories.enabled(config);
            sceneDraws.advanceFrame();
            suppressedTiles.advanceFrame();
            drawOrder.advanceFrame();
            synchronized(observationLock){
                visibleObjects.clear();
                visibleObjects.putAll(observations);
                // Static GPU placements have their own upload decisions. Only snapshot
                // objects observed by the ordinary draw callback.
                evaluatedTiles = observations.isEmpty() ? emptySet()
                    : IdentitySets.copyOf(observations.keySet());
                observations.clear();
            }
            visibility.clearSelections();
            selectionCycle = Integer.MIN_VALUE;
        }
    }

    void prepareFrame(WorldView view){
        camera.beginRender();
        try (Timer ignored = metrics.time("Prepare frame")){
            updateTargets(view);
            if(retroModels != null){
                // The selected owner controls all its stand-ins, including during capture.
                retroModels.publishSuppression(categories.isEmpty()
                    ? emptySet() : visibility.activeTileObjects, part -> true);
            }
            if(gpuScenery && !categories.isEmpty()){
                try (Timer timer = metrics.time("Update static scenery")){
                    Set<TileObject> replacements = IdentitySets.copyOf(visibility.activeTileObjects);
                    if(retroModels != null) replacements.removeIf(retroModels::replaces);
                    scenery.update(replacements, client.getDrawCallbacks());
                }
            }
        } finally {
            camera.endRender();
        }
    }

    void prepareStaticScenery(boolean gpu, WorldView view){
        try (Timer ignored = metrics.time("Prepare static scenery")){
            gpuScenery = gpu;
            scenery.useScene(gpu && view != null ? view.getScene() : null);
            if(!ObjectClassifier.isEnabled(OBJECT, config)){
                scenery.update(emptySet(), client.getDrawCallbacks());
                return;
            }
        }
    }

    void restoreStaticScenery(){
        collector.clear();
        scenery.update(emptySet(), client.getDrawCallbacks());
        scenery.useScene(null);
    }

    void addStaticScenery(GameObject object){
        var view = object.getWorldView();
        if(view != null) scenery.add(view.getScene(), object);
    }

    void removeStaticScenery(GameObject object){ scenery.remove(object); }

    Boolean drawStaticScenery(Scene scene, TileObject object){
        Boolean decision = scenery.drawObject(scene, object);
        // A new scene can upload before BeforeRender seeds its placements.
        // Always let those uploads through until the new scene has ready sprites.
        if(decision == null && gpuScenery && scene != null && scene.getWorldViewId() == WorldView.TOPLEVEL
            && object instanceof GameObject && ((GameObject) object).getRenderable() instanceof Model)
            return true;
        return decision;
    }

    void noteSuppressedTileObject(TileObject object){ suppressedTiles.record(object); }

    void noteInteraction(MenuEntry entry, boolean itemOp){
        interaction.click(client, entry, itemOp, groundItems.entries());
    }

    void clearObjectInteraction(TileObject object){ interaction.clearIfMatches(object); }

    void clearStaleInteraction(){ interaction.clearOnArrival(client); }

    void onLocalPlayerInteractionChanged(Actor target, int tickCount){
        interaction.onLocalPlayerInteractionChanged(target, tickCount);
    }

    void clearInteractionIfMatches(Actor actor){
        interaction.clearIfMatches(actor);
        overheads.clear(actor);
    }

    void recordHitsplat(Actor actor, Hitsplat hitsplat){ overheads.recordHitsplat(actor, hitsplat); }

    void clearInteractionIfMatches(TileItem item){ interaction.clearIfMatches(item); }

    void clearInteractionState(){
        interaction.clear();
        overheads.clear();
    }

    ExportBatch captureExport(MenuEntry sourceEntry){
        var target = resolveExportTarget(sourceEntry);
        return captureExport(target);
    }

    ExportBatch captureExport(Player player){
        return captureExport(player == null ? null : activeTargets.get(player));
    }

    ExportBatch captureExport(ObjectExportTarget context){
        var object = ObjectExportResolver.resolve(client, context);
        if(object == null){
            log.debug("Object export target unresolved: id={}, tile=({}, {}), worldView={}, plane={}",
                context.identifier, context.sceneX, context.sceneY, context.worldViewId, context.plane);
            return null;
        }
        var observed = observeObject(object);
        if(observed == null){
            log.debug("Object export target has no renderable parts: id={}", object.getId());
            return null;
        }
        return captureExport(SpriteTarget.forTileObject(observed, camera.depth(observed)));
    }

    private ExportBatch captureExport(SpriteTarget target){
        if(target == null) return null;

        String name = exportTargetName(target);
        List<ExportFrame> frames = new ArrayList<>();
        if(target.renderable instanceof Actor){
            captureActorExport(target, (Actor) target.renderable, name, frames);
        } else {
            captureExportFrames(target, name, 0, frames);
        }
        return frames.isEmpty() ? null : new ExportBatch(name, frames, config.renderUpscale(), config.exportUpscale());
    }

    private void captureActorExport(SpriteTarget target, Actor actor, String name, List<ExportFrame> frames){
        int actionAnimation = actor.getAnimation();
        boolean poseAnimation = actionAnimation < 0;
        int animationId = poseAnimation ? actor.getPoseAnimation() : actionAnimation;
        var animation = animationId >= 0 ? client.loadAnimation(animationId) : null;
        int totalFrames = animation != null
            ? max(animation.getNumFrames(), animation.getDuration())
            : 1;
        int originalActionFrame = actor.getAnimationFrame();
        int originalPoseFrame = actor.getPoseAnimationFrame();
        try {
            for(int frame : ExportAnimationFrames.sampledFrames(
                totalFrames, config.enableAnimationFrameSnapping()
                    ? config.animationFrameCount()
                    : totalFrames)){
                if(poseAnimation){
                    actor.setPoseAnimationFrame(frame);
                } else {
                    actor.setAnimationFrame(frame);
                }
                captureExportFrames(target, name, frame, frames);
            }
        } finally {
            actor.setAnimationFrame(originalActionFrame);
            actor.setPoseAnimationFrame(originalPoseFrame);
        }
    }

    private void captureExportFrames(SpriteTarget target, String name, int frame, List<ExportFrame> frames){
        List<RenderRequest> requests = new ArrayList<>();
        if(isTileTarget(target)){
            for(var part : target.parts()){
                var request = factory.build(target, part);
                if(request != null) requests.add(request);
            }
        } else {
            var request = factory.build(target);
            if(request != null) requests.add(request);
        }
        if(requests.isEmpty()){
            log.debug("Sprite export has no available model requests: target={}", name);
            return;
        }

        var shadowType = shadowFor(target);
        boolean groundItem = target.type == TargetType.GROUND_ITEM;
        int previousFrameCount = frames.size();
        var origin = requests.get(0).localPoint;
        var vertices = new SpriteVertices();
        for(int pitch : ExportAngles.pitches(config.numberOfPitchRotationAngles(), groundItem)){
            for(int yaw : ExportAngles.yaws(config.numberOfYawRotationAngles())){
                List<ExportRenderedPart> partImages = new ArrayList<>(requests.size());
                for(var request : requests){
                    var image = renderExportRequest(request, yaw, pitch, origin, shadowType, vertices);
                    if(image != null) partImages.add(image);
                }
                var image = compositeExportParts(partImages);
                if(image != null) frames.add(new ExportFrame(frame, pitch, yaw, image));
            }
        }
        if(frames.size() == previousFrameCount){
            log.debug("Sprite export rasterization produced no images: target={}", name);
        }
    }

    private SpriteTarget resolveExportTarget(MenuEntry entry){
        if(entry == null) return null;
        var actor = entry.getActor();
        if(actor != null) return activeTargets.get(actor);
        if(HoverTargets.isGroundItemAction(entry.getType())){
            var item = HoverTargets.groundItem(entry, groundItems.entries());
            return item == null ? null : activeTargets.get(item);
        }

        var object = ObjectExportResolver.resolve(client, ObjectExportTarget.snapshot(client, entry));
        var observed = observeObject(object);
        return observed == null ? null : SpriteTarget.forTileObject(observed, camera.depth(observed));
    }

    private String exportTargetName(SpriteTarget target){
        String name = null;
        String fallback = "Sprite";
        if(target.renderable instanceof NPC){
            var npc = (NPC) target.renderable;
            name = npc.getName();
            fallback = "NPC_" + npc.getId();
        } else if(target.renderable instanceof Player){
            name = ((Player) target.renderable).getName();
            fallback = "Player";
        } else if(target.type == TargetType.GROUND_ITEM){
            var item = (TileItem) target.renderable;
            name = itemManager.getItemComposition(item.getId()).getName();
            fallback = "Item_" + item.getId();
        } else if(target.tileObject != null){
            name = client.getObjectDefinition(target.tileObject.getId()).getName();
            fallback = "Object_" + target.tileObject.getId();
        }
        return ExportPaths.sanitizeName(name, fallback);
    }

    private ExportRenderedPart renderExportRequest(RenderRequest request, int yaw, int pitch,
        LocalPoint origin, SpriteShadowType shadowType, SpriteVertices vertices){
        var model = request.model;
        int vertexCount = model == null ? 0 : model.getVerticesCount();
        if(vertexCount <= 0) return null;
        var point = request.localPoint;
        int offsetX = origin != null && point != null ? point.getX() - origin.getX() : 0;
        int offsetZ = origin != null && point != null ? point.getY() - origin.getY() : 0;
        vertices.transform(model, vertexCount, yaw, pitch, offsetX, offsetZ);
        var faces = buildFaces(request, vertices, -1L, Float.NaN);
        if(faces == null) return null;

        double quality = renderQualityScale();
        var bounds = SpriteGeometry.expandedBounds(faces.bounds, outlinePadding(quality));
        var rendered = rasterize(faces.faces, bounds, quality, shadowType);
        if(rendered == null) return null;
        CanvasPoint exportOrigin=request.renderable instanceof Actor ? new CanvasPoint(
            -bounds.x*quality,-bounds.y*quality,100,0,0) : null;
        var lighting = config.shadowLighting();
        double yawRadians = yaw*PI*2/BILLBOARD_FULL_CIRCLE;
        ShadowExportImage exported=ShadowExportImage.render(rendered,lighting,config.shadowColor(),
            ShadowLightVector.resolve(lighting).view(yawRadians),
            pitch*PI*2/BILLBOARD_FULL_CIRCLE, exportOrigin);
        Rectangle exportBounds=new Rectangle(
            bounds.x+(int)floor(exported.bounds.x/quality),
            bounds.y+(int)floor(exported.bounds.y/quality),
            max(1,(int)round(exported.bounds.width/quality)),
            max(1,(int)round(exported.bounds.height/quality)));
        if(rendered.shadow!=null) rendered.shadow.flush();
        rendered.image.flush();
        return new ExportRenderedPart(exported.image,exportBounds);
    }

    private static BufferedImage compositeExportParts(List<ExportRenderedPart> images){
        if(images.isEmpty()) return null;
        if(images.size() == 1) return images.get(0).image;
        Rectangle union = null;
        for(var image : images)
            union = union == null ? new Rectangle(image.bounds) : union.union(image.bounds);
        var composite = new BufferedImage(max(1, union.width), max(1, union.height), BufferedImage.TYPE_INT_ARGB);
        var graphics = composite.createGraphics();
        try {
            for(var image : images)
                graphics.drawImage(image.image, image.bounds.x - union.x, image.bounds.y - union.y, null);
        } finally {
            graphics.dispose();
        }
        return composite;
    }

    @RequiredArgsConstructor
    private static final class ExportRenderedPart {
        private final BufferedImage image;
        private final Rectangle bounds;

    }

    private boolean wasDrawn(Renderable entity){ return sceneDraws.containsPrevious(entity); }

    @Override public void observeTileObject(TileObject object){
        var observed = ObjectObservationBuilder.build(object);
        if(observed != null){
            synchronized(observationLock){
                observations.put(object, observed);
            }
        }
    }

    void observeSpawnedTile(Tile tile, TileObject object){
        // Prime the category on the client thread before the first worker draw.
        if(object != null && !categories.isEmpty() && client.isClientThread()) filters.categoryOf(object);
        observeOcclusionTile(tile, object);
    }

    void observeOcclusionTile(Tile tile, TileObject object){
        if(object != null) collector.observeTileChange(tile, object);
    }

    void unloadOcclusionWorldView(WorldView view){
        collector.unload(view);
        interaction.unloadWorldView(view);
    }

    void seedGroundItems(WorldView worldView){ groundItems.seed(worldView); }

    @Override public boolean shouldHideRenderable(Renderable entity){
        if(entity == null) return false;

        if(visibility.shouldHideRenderable(entity, client.isClientThread())) return true;
        // Selection uses the previous scene traversal. Keep recording this traversal
        // even when the first native draw is vetoed, so rejection lasts just one pass.
        if(sceneDraws.containsPrevious(entity)) return false;
        if(entity instanceof NPC) return config.applyToNpcs();
        if(entity instanceof Player) return config.applyToPlayers();
        if(entity instanceof Projectile) return config.applyToProjectiles();
        if(entity instanceof GraphicsObject || entity instanceof ActorSpotAnim)
            return config.applyToGraphicsObjects();
        return entity instanceof TileItem && config.applyToGroundItems();
    }

    @Override public boolean shouldHideActor2d(Renderable entity){
        if(!(entity instanceof Actor)
            || !visibility.hasActiveBillboard(entity, client.isClientThread())
            || !visibility.hadDrawableActor2dBillboard(entity))
            return false;

        return overheads.shouldReplace((Actor) entity);
    }

    private void publishDrawableActor2d(List<PreparedDraw> draws){
        Set<Renderable> drawable = IdentitySets.create();
        Set<Actor> drawableActors = IdentitySets.create();
        for(var draw : draws){
            if(draw != null && draw.request != null && draw.request.renderable instanceof Actor
                && draw.image != null && draw.bounds != null && !draw.bounds.isEmpty()
                && overheads.shouldReplace((Actor) draw.request.renderable)){
                drawable.add(draw.request.renderable);
                drawableActors.add((Actor) draw.request.renderable);
            }
        }
        overheads.updateDrawableActors(drawableActors);
        visibility.publishDrawableActor2d(drawable);
    }

    @Override public boolean shouldHideTileObject(TileObject object){
        if(object == null) return false;

        boolean clientThread = client.isClientThread();
        if(visibility.hasActiveTileObject(object, clientThread)) return true;
        if(categories.isEmpty() || evaluatedTiles.contains(object)) return false;
        synchronized(observationLock){
            if(!observations.containsKey(object)) return false;
        }
        return categories.contains(clientThread ? filters.categoryOf(object)
            : filters.cachedCategoryOf(object));
    }

    final Map<Actor, RenderRequest> presentations = new IdentityHashMap<>();
    final Map<Renderable, DrawGeometry> actorPreviewGeometry = new IdentityHashMap<>();
    private static final long CROWD_BUDGET_NANOS = 3_000_000L;
    final Map<Actor, CrowdActor> crowdActors = new IdentityHashMap<>();

    long crowdNanoTime(){ return System.nanoTime(); }

    private static final class CrowdActor {
        final UpdateState state;
        int lastAttempt = Integer.MIN_VALUE;
        int signature, bottomY;
        ModelBounds.ActorMeasurement measurement;

        CrowdActor(double quality){
            state = new UpdateState(quality);
        }
    }

    private RenderRequest frameRequest(SpriteTarget target){
        if(target.type == TargetType.ACTOR_SPOT_ANIM){
            var effect = factory.build(target);
            if(effect == null || effect.attachmentOwner == null) return effect;
            var owner = activeTargets.get(effect.attachmentOwner);
            if(owner == null) return effect;
            var update = plans.get(owner.targetKey);
            if(update != null && !update.isCompleted()) return effect;
            var held = cache.get(effect.attachmentOwner);
            if(held == null || (held.key.relativeYaw == effect.relativeYaw && held.key.relativePitch == effect.relativePitch))
                return effect;
            return effect.attachedTo(effect.attachmentOwner, effect.attachmentLift, held.key.relativeYaw, held.key.relativePitch);
        }
        if(!(target.renderable instanceof Actor)) return factory.build(target);
        var actor = (Actor) target.renderable;
        RenderRequest presentation = presentations.computeIfAbsent(actor, factory::buildActorPresentation);
        if(presentation == null) return null;
        // RuneLite can reuse a model buffer for the next actor. Attach it only for this call.
        return presentation.withModel(retroModels == null ? actor.getModel() : retroModels.model(actor));
    }

    private void prepareDraws(List<SpriteTarget> targets, List<PreparedDraw> draws){
        int cycle = client.getGameCycle();
        List<SpriteTarget> actors = new ArrayList<>();
        if(config.adaptiveCrowdAnimation())
            for(var target : targets)
                if(target.renderable instanceof Actor) actors.add(target);

        List<SpriteTarget> ordinary;
        Map<Actor, Integer> distant = new IdentityHashMap<>();
        long started = crowdNanoTime();
        try (Timer timer = metrics.time("Schedule frame updates")){
            targets = sortTargets(targets);
            ordinary = targets;
            if(actors.size() >= 32){
                actors.removeIf(t -> t.renderable == client.getLocalPlayer() || t.renderable == interaction.priorityTarget());
                var player = WorldViewCoordinates.toMainWorld(client, client.getLocalPlayer());
                Map<SpriteTarget, Double> distances = new IdentityHashMap<>();
                for(var target : actors){
                    var presentation = presentations.get(target.renderable);
                    var point = presentation == null ? WorldViewCoordinates.toMainWorld(client, (Actor) target.renderable) : presentation.localPoint;
                    distances.put(target, player != null && point != null ? player.distanceTo(point) : target.getDepth());
                }
                actors.sort(Comparator.<SpriteTarget>comparingDouble(distances::get)
                    .thenComparingLong(t -> t.targetKey.stableSortOrder()));
                for(int i=8; i < actors.size(); i++) distant.put((Actor) actors.get(i).renderable, 0);
                ordinary = new ArrayList<>(targets.size() - distant.size());
                for(int i=0; i < targets.size(); i++){
                    var target = targets.get(i);
                    if(distant.containsKey(target.renderable)) distant.put((Actor) target.renderable, i+1);
                    else ordinary.add(target);
                }
            }
            crowdActors.keySet().retainAll(distant.keySet());
            scheduleUpdates(ordinary, cycle);
        }
        long spent = crowdNanoTime() - started;
        for(int i=0; i < targets.size(); i++){
            var target = targets.get(i);
            if(distant.containsKey(target.renderable)) continue;
            long start = !distant.isEmpty() && target.renderable instanceof Actor ? crowdNanoTime() : 0;
            renderTarget(target, i+1, draws);
            // Only an attempted capture can fail. Queue delays keep the native model hidden.
            if(plans.containsKey(target.targetKey) && !isCached(target)){
                if(target.tileObject != null) failedTiles.add(target.tileObject);
                else failedCaptures.add(target.renderable);
            }
            if(start != 0) spent += crowdNanoTime() - start;
        }
        if(distant.isEmpty()) return;

        var settings = new FrameCaptureSettings();
        actors.removeIf(t -> !distant.containsKey(t.renderable));
        for(var target : actors)
            crowdActors.computeIfAbsent((Actor) target.renderable, ignored -> new CrowdActor(settings.qualityScale));
        actors.sort(Comparator.comparingInt(t -> crowdActors.get(t.renderable).lastAttempt));
        int remaining = settings.maxDraws - plans.size();
        int refreshWindow = min(50, (int)ceil(4*settings.minimumInterval));
        int overdueAllowance = (actors.size() + refreshWindow-1) / refreshWindow;
        for(var target : actors){
            long start = crowdNanoTime();
            try (Timer timer = metrics.time("Per-target billboard render")){
                if(prepareCrowdActor(target, distant.get(target.renderable), cycle, settings, remaining, spent, overdueAllowance, refreshWindow, draws)){
                    remaining--;
                    overdueAllowance--;
                }
            }
            spent += crowdNanoTime() - start;
        }
        draws.sort(Comparator.comparingInt(draw -> draw.paintOrder));
    }

    private boolean prepareCrowdActor(SpriteTarget target, int order, int cycle, FrameCaptureSettings settings,
        int remaining, long spent, int overdueAllowance, int refreshWindow, List<PreparedDraw> draws){
        var actor = (Actor) target.renderable;
        var entry = crowdActors.get(actor);
        RenderRequest request = presentations.computeIfAbsent(actor, factory::buildActorPresentation);
        if(request == null) return false;
        int signature = 31*request.animationId + request.poseAnimationId;
        signature = UpdateSnapshot.actorAppearanceHash(actor, signature);
        var cached = cache.get(actor);
        boolean urgent = entry.measurement == null || entry.signature != signature || cached == null;
        long age = (long)cycle - entry.lastAttempt;
        boolean capture = remaining > 0 && age > 0 && (urgent || entry.state.isReady(cycle, true))
            && (spent < CROWD_BUDGET_NANOS || (overdueAllowance > 0 && age >= refreshWindow));
        RenderResult result = null;
        if(capture){
            entry.lastAttempt = cycle;
            var live = frameRequest(target);
            if(live != null && live.model != null && live.model.getVerticesCount() > 0){
                var snapshot = captureSnapshot(live, target.getDepth(), settings.limitFrames, settings, true);
                entry.measurement = actorFrames.get(actor).measurement;
                if(actor instanceof NPC){
                    live.model.calculateBoundsCylinder();
                    entry.bottomY = live.model.getBottomY();
                }
                var plan = new FrameUpdatePlan(entry.state.qualityScale, entry.state, snapshot, cycle,
                    settings.qualityScale, settings.minimumInterval, urgent || entry.state.hasCaptureException(snapshot, settings.resizePercent));
                result = renderBillboard(live, plan, shadowFor(target));
                if(result == null) cached = cache.get(actor);
                if(plan.isCompleted()) entry.signature = signature;
            }
        }
        if(capture && cached == null && !cache.contains(actor)) failedCaptures.add(actor);
        if(result == null && cached != null)
            result = drawCachedBillboard(request, cached, System.currentTimeMillis(), actorPreviewGeometry.get(actor));
        if(result != null){
            int row = NpcSurfaceClip.firstOccludedRow(client, camera, request, entry.bottomY);
            addDraw(draws, target, new PreparedDraw(request, result, order, null, row,
                entry.measurement, actor.getModelHeight()));
        }
        return capture;
    }

    private void renderTarget(SpriteTarget target, int paintOrder, List<PreparedDraw> draws){
        Actor owner = ownerActor(target);
        if(owner != null && !isActorWorldViewVisible(owner)) return;
        try (Timer ignored = metrics.time("Per-target billboard render")){
            if(target.type == TargetType.TILE_OBJECT){
                renderTileTarget(target, paintOrder, draws);
                return;
            }

            var updatePlan = plans.get(target.targetKey);
            ActorFrameObservation held = updatePlan == null && target.renderable instanceof Actor
                ? actorFrames.get((Actor) target.renderable) : null;
            var cached = held != null ? cache.get(target.renderable) : null;
            if(cached == null) held = null;
            var request = held != null ? held.presentation : frameRequest(target);
            if(request == null) return;

            RenderResult result = held != null
                ? drawCachedBillboard(request, cached, System.currentTimeMillis(), actorPreviewGeometry.get(target.renderable))
                : renderBillboard(request, updatePlan, shadowFor(target));
            if(result == null) return;

            markRedrawDebug(target);
            PreparedDraw draw = held != null
                ? new PreparedDraw(request, result, paintOrder, null,
                    held.surfaceRow, held.measurement, held.modelHeight)
                : new PreparedDraw(request, result, paintOrder, null,
                    NpcSurfaceClip.firstOccludedRow(client, camera, request), null, 0);
            addDraw(draws, target, draw);
        }
    }

    private static void addDraw(List<PreparedDraw> draws, SpriteTarget target, PreparedDraw draw){
        draw.stableCasterOrder = target.targetKey.stableSortOrder();
        draws.add(draw);
    }

    private static boolean isTileTarget(SpriteTarget target){
        return target != null && target.type == TargetType.TILE_OBJECT;
    }

    private void renderTileTarget(SpriteTarget target, int paintOrder, List<PreparedDraw> draws){
        if(target.observedTileObject == null) return;
        if(visibleViews != null && target.tileObject.getWorldView() != null
            && !visibleViews.isVisible(target.tileObject.getWorldView()))
            return;

        var shadowType = shadowFor(target);
        var tilePlan = plans.get(target.targetKey);
        if(tilePlan != null) tilePlan.expectParts((int)target.parts().stream()
            .filter(part -> part != null && part.renderable != null).map(part -> part.renderable).distinct().count());
        for(var part : target.parts()){
            var request = factory.build(target, part);
            if(request == null) continue;

            var result = renderBillboard(request, tilePlan, shadowType);
            if(result == null) continue;

            markRedrawDebug(target);
            addDraw(draws, target, new PreparedDraw(request, result, paintOrder, target.tileObject));
        }
    }

    private void markRedrawDebug(SpriteTarget target){
        if(!config.debugShowFrameRedraws() || target == null || plans.containsKey(target.targetKey)) return;

        var entry = updateQueue.get(target.targetKey);
        if(entry == null) return;

        int cycle = client.getGameCycle();
        if(!entry.state.isReady(cycle, isCached(target))) return;

        if(needsRedraw(target, entry.state.qualityScale))
            markInvalidated(target, NpcSnapDebug.readyToRedrawColor(entry.score, updateQueue.minScore, updateQueue.maxScore));
    }

    private void drawRenderDebug(Graphics2D graphics, RenderResult result, RenderRequest request, int paintOrder,
        RenderResult shadow){
        var cached = request != null ? cache.get(request.renderable) : null;
        int redrawWidth = cached != null ? cached.consumeDebugRedrawOutlineWidth() : 0;
        boolean invalidated = cached != null && cached.consumeDebugFrameInvalidated();
        Color invalidatedColor = cached != null ? cached.consumeDebugFrameInvalidatedColor() : null;
        if(!config.debugShowFrameRedraws() && !config.debugDrawBillboardOutline()) return;
        var renderDebug = new NpcSnapDebug.RenderDebug(
            result.geometry, paintOrder,
            redrawWidth,
            cached != null ? Long.hashCode(cached.lastRedrawMillis()) ^ System.identityHashCode(request.renderable) : 0,
            invalidated,
            invalidatedColor,
            cached != null ? cached.debugRedrawReasons() : emptySet()
        );
        debug.drawBillboardDebugForeground(graphics, renderDebug);
        debug.drawShadowBounds(graphics, shadow);
    }

    private void markInvalidated(SpriteTarget target, Color color){
        if(target == null) return;

        if(isTileTarget(target)){
            for(var part : target.parts()){
                if(part != null) markInvalidated(part.renderable, color);
            }
        } else {
            markInvalidated(target.renderable, color);
        }
    }

    private void markInvalidated(Renderable source, Color color){
        var cached = source == null ? null : cache.get(source);
        if(cached != null) cached.markDebugFrameInvalidated(color);
    }

    private void compositeDraws(Graphics2D graphics, List<PreparedDraw> draws, ScreenFade.Tint tint){
        try (Timer ignored = metrics.time("Composite prepared draws")){
            draws.removeIf(draw -> draw.request.sceneLocation != null
                && visibleViews != null && !visibleViews.isVisible(draw.request.sceneLocation.source));
            if(draws.isEmpty()){
                casters.clear();
                return;
            }

            var viewport = getViewportBounds();
            if(viewport.isEmpty()){
                casters.clear();
                return;
            }

            boolean showHighlights = config.useInteractionHighlight() && highlights != null;
            Color hover = showHighlights ? highlights.color(interaction.hovered, false, interaction.hoverAttack, 0) : null;
            Color interact = showHighlights ? highlights.color(interaction.interacted, true, interaction.attacked,
                interaction.clickAge(client.getGameCycle())) : null;
            frameBuffer.begin(viewport.width, viewport.height, config.renderUpscale());
            prepareShadows(draws, viewport);
            // ABOVE_SCENE runs after preSceneDraw has supplied this frame's actual
            // roof groups and floor range. Preparing targets in BeforeRender is too
            // early to decide which scenery the renderer will hide.
            // Gather from actual draw bounds so outer pixels receive scenery occlusion.
            collector.clearInterest();
            var quality = OcclusionQuality.normalize(config.billboardOcclusionQuality());
            Set<TileObject> billboardedObjects = IdentitySets.create();
            List<WorldOcclusionCollector.TraceTarget> liveTraces = new ArrayList<>(draws.size());
            for(var draw : draws){
                var object = draw.occlusionIgnoredTileObject;
                var owner = object != null ? object : draw.request.renderable;
                draw.highlight = owner == interaction.interacted && interact != null ? interact
                    : owner == interaction.hovered ? hover : null;
                if(draw.highlight != null && draw.highlight.getAlpha() > 0){
                    draw.highlightWidth = highlights.width();
                    draw.highlightFeather = highlights.feather();
                }
                if(quality == OcclusionQuality.OFF) continue;
                if(collector.addDrawInterest(draw, viewport))
                    liveTraces.add(new WorldOcclusionCollector.TraceTarget(draw.request.localPoint, draw.request.plane));
                if(object != null && (!gpuScenery
                    || scenery.isReplaced(object)
                    || suppressedTiles.containsCurrent(object)
                    || (retroModels != null && retroModels.replaces(object))))
                    billboardedObjects.add(object);
            }
            if(!liveTraces.isEmpty()){
                Set<Renderable> renderEvidence = client.isGpu() ? emptySet() : sceneDraws.previousSnapshot();
                try (Timer timer = metrics.time("Collect terrain occluders")){
                    collector.collectTerrainOccluders(occlusionView, liveTraces,
                        quality, renderEvidence, billboardedObjects);
                }
                try (Timer timer = metrics.time("Collect nested occluders")){
                    collector.collectNestedOccluders(occlusionView, visibleViews,
                        quality, renderEvidence, billboardedObjects);
                }
            }
            boolean debugLogging = collector.isDebugLoggingEnabled();
            try (Timer maskTimer = metrics.time("Prepare occlusion mask")){
                mask.prepare(collector.occluders(), quality, collector.interest(), debugLogging);
            }
            occlusionDebug.collect(draws, debugLogging);
            collector.logDebugStats(mask, occlusionDebug.samples());
            boolean debugPixels = config.debugDrawBillboardOcclusionMask();
            boolean proveOcclusion = !debugPixels && !debugLogging;
            try (Timer timer = metrics.time("Composite billboards")){
                frameBuffer.blitAll(draws, viewport.x, viewport.y, viewport.width, viewport.height, debugPixels, proveOcclusion);
            }

            frameBuffer.present(graphics, viewport.x, viewport.y, tint);
            for(var draw : draws)
                drawRenderDebug(graphics, draw.result, draw.request, draw.paintOrder, draw.shadow);
        } finally {
            mask.clearFrame();
            collector.releaseOccluders();
        }
    }

    private DepthSurface depthSurface(PreparedDraw draw){
        if(draw == null || draw.request == null || draw.request.localPoint == null || draw.request.renderable == null)
            return DepthSurface.invalid();

        var request = draw.request;
        double baseHeight = request.renderable instanceof Actor
            ? actorWorldHeight((Actor) request.renderable, request) + request.verticalOffset
            : heightAt(request.localPoint.getX(), request.localPoint.getY(), request.plane);
        return DepthSurface.from(camera, draw, baseHeight);
    }

    private List<SpriteTarget> currentTargets(WorldView view){
        updateTargets(view);

        List<SpriteTarget> visibleTargets = new ArrayList<>(activeTargets.size() + selectedTiles.size());
        for(var target : activeTargets.values()){
            Actor owner = ownerActor(target);
            if(owner == null || isActorWorldViewVisible(owner)) visibleTargets.add(target);
        }

        for(var object : selectedTiles){
            var target = tileTarget(view, object);
            if(target != null) visibleTargets.add(target);
        }

        return visibleTargets;
    }

    private List<SpriteTarget> sortTargets(List<SpriteTarget> targets){
        if(targets.isEmpty()) return targets;

        List<PaintOrder.Entry<SpriteTarget>> entries = new ArrayList<>(targets.size());
        for(var target : targets){
            var pile = groundPiles.get(target.renderable);
            if(pile != null && target != pile.top()) continue;
            var previewBounds = sortPreview(target);
            if(pile != null){
                for(var member : pile.members){
                    if(member == target) continue;
                    var bounds = sortPreview(member);
                    if(bounds != null) previewBounds = previewBounds == null ? bounds : previewBounds.union(bounds);
                }
            }
            entries.add(new PaintOrder.Entry<>(
                target, previewBounds,
                target.getRenderPriority(), target.priorityGroup,
                sortBottomY(target, previewBounds),
                sortDepth(target),
                target.type == TargetType.PROJECTILE,
                target.targetKey.stableSortOrder()
            ));
        }

        List<SpriteTarget> ordered = new ArrayList<>(targets.size());
        for(SpriteTarget target : PaintOrder.sort(entries)){
            var pile = groundPiles.get(target.renderable);
            if(pile == null) ordered.add(target);
            else ordered.addAll(pile.members);
        }
        return ordered;
    }

    int sortBottomY(SpriteTarget target, Rectangle previewBounds){
        if(target.groundItem != null){
            var item = target.groundItem;
            var anchor = camera.projectCanvasPoint(item.localPoint, item.plane, item.verticalOffset);
            if(anchor != null) return (int)round(anchor.y);
        }
        if(target.renderable instanceof Actor){
            ActorGroundAnchor anchor=groundAnchor((Actor)target.renderable);
            if(anchor!=null) return (int)round(anchor.canvas.y);
        }
        if(isTileTarget(target)){
            // Sprite bottoms include projecting roofs, padding and animated vertices.
            // Use the object's world anchor so redraws cannot swap overlapping sprites.
            int anchorY = Integer.MIN_VALUE;
            for(var part : target.parts()){
                var anchor = camera.projectCanvasPoint(part.localPoint, part.plane, 0);
                if(anchor != null && Double.isFinite(anchor.y)) anchorY = max(anchorY, (int)round(anchor.y));
            }
            if(anchorY != Integer.MIN_VALUE) return anchorY;
        }
        return previewBounds != null ? previewBounds.y + previewBounds.height : Integer.MAX_VALUE;
    }

    double sortDepth(SpriteTarget target){
        ActorGroundAnchor anchor=target.renderable instanceof Actor ? groundAnchor((Actor)target.renderable) : null;
        return anchor==null ? target.getDepth() : anchor.cameraDistance;
    }

    private ActorGroundAnchor groundAnchor(Actor actor){
        if(!anchorsActive) return ActorGroundAnchor.resolve(client,camera,actor);
        if(!anchors.containsKey(actor))
            anchors.put(actor,ActorGroundAnchor.resolve(client,camera,actor));
        return anchors.get(actor);
    }

    private Rectangle sortPreview(SpriteTarget target){
        if(target == null) return null;
        if(isTileTarget(target)){
            Rectangle combined = null;

            for(var part : target.parts()){
                var request = factory.build(target, part);
                var preview = sortPreview(request);
                if(preview == null) continue;

                combined = combined == null ? new Rectangle(preview) : combined.union(preview);
            }

            return combined;
        }

        return sortPreview(target.renderable instanceof Actor && cache.contains(target.renderable)
            ? presentations.computeIfAbsent((Actor) target.renderable, factory::buildActorPresentation) : factory.build(target));
    }

    private Rectangle sortPreview(RenderRequest request){
        if(request == null || request.renderable == null) return null;

        var cached = cache.get(request.renderable);
        DrawGeometry geometry = cached != null
            ? buildCachedDrawGeometry(request, cached) : estimateGeometry(request);
        if(cached != null && request.renderable instanceof Actor && geometry != null)
            actorPreviewGeometry.put(request.renderable, geometry);
        return geometry != null ? geometry.bounds : null;
    }

    private DrawGeometry estimateGeometry(RenderRequest request){
        Model model = request != null ? request.model : null;
        if(model == null) return null;

        int vertices = model.getVerticesCount();
        if(vertices <= 0) return null;

        float[] verticesX = model.getVerticesX(), verticesY = model.getVerticesY();
        float[] verticesZ = model.getVerticesZ();
        double yawSin = Perspective.SINE14[request.relativeYaw] / 65536.0;
        double yawCos = Perspective.COSINE14[request.relativeYaw] / 65536.0;
        int inversePitch = floorMod(-request.relativePitch, BILLBOARD_FULL_CIRCLE);
        double pitchSin = Perspective.SINE14[inversePitch] / 65536.0;
        double pitchCos = Perspective.COSINE14[inversePitch] / 65536.0;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        float lowestY = Float.NEGATIVE_INFINITY;
        for(int i=0; i<vertices; i++){
            double rotatedX = verticesX[i] * yawCos + verticesZ[i] * yawSin;
            double rotatedZ = verticesZ[i] * yawCos - verticesX[i] * yawSin;
            double spriteY = verticesY[i] * pitchCos - rotatedZ*pitchSin;
            if(!Double.isFinite(rotatedX) || !Double.isFinite(spriteY)) continue;

            int projectedX = (int)round(rotatedX), projectedY = (int)round(spriteY);
            minX = min(minX, projectedX);
            minY = min(minY, projectedY);
            maxX = max(maxX, projectedX);
            maxY = max(maxY, projectedY);
            lowestY = max(lowestY, verticesY[i]);
        }

        if(minX == Integer.MAX_VALUE) return null;

        var sourceBounds = SpriteGeometry.inclusivePixelBounds(minX, minY, maxX, maxY);
        if(!SpriteGeometry.isUsableSourceBounds(sourceBounds)) return null;

        var bounds = SpriteGeometry.expandedBounds(sourceBounds, outlinePadding());
        if(request.renderable instanceof NPC){
            float bodyBottom = SpriteGeometry.airborneBodyBottom(model);
            if(Float.isFinite(bodyBottom)) lowestY = bodyBottom;
        }
        return buildDrawGeometry(request, request.renderable, bounds, bounds, lowestY, request.relativePitch);
    }

    private void updateTargets(WorldView view){
        int cycle = client.getGameCycle();
        if(selectionCycle == cycle) return;

        activeTargets.clear();
        visibility.clearSelections();
        selectedTiles.clear();
        selectionCycle = cycle;
        plans.clear();
        if(client.getGameState() != GameState.LOGGED_IN || view == null){
            clearRenderQueue();
            clearActiveSnapshots();
            return;
        }

        groundPiles.clear();
        drawablePiles.clear();
        CollectedCandidates collected;
        try (Timer ignored = metrics.time("Collect candidates")){
            collected = collectCandidates(view);
        }
        List<SpriteTarget> candidates = collected.candidates;
        // Score once per candidate; the comparator would otherwise redo it per comparison.
        Map<SpriteTarget, Integer> priorities = new IdentityHashMap<>();
        for(var candidate : candidates) priorities.put(candidate, selectionPriority(candidate));
        candidates.sort(Comparator
            .<SpriteTarget>comparingInt(priorities::get).reversed()
            .thenComparingDouble(SpriteTarget::getDepth)
            .thenComparingLong(target -> target.targetKey.stableSortOrder()));
        int limit = max(1, config.billboardMaxEntities());
        Set<GroundItemPile> consideredPiles = IdentitySets.create();
        for(var target : candidates){
            if(limit == 0) break;
            var pile = groundPiles.get(target.renderable);
            if(pile != null){
                if(consideredPiles.add(pile) && pile.members.size() <= limit){
                    selectGroundPile(pile);
                    limit -= pile.members.size();
                }
                continue;
            }

            selectTarget(target);
            limit--;
        }
        occlusionView = view;
        suppressStackedActors(collected);
        failedCaptures.retainAll(activeTargets.keySet());
        failedTiles.retainAll(selectedTiles);
        visibility.publishSnapshots();
    }

    private void selectTarget(SpriteTarget target){
        if(target.renderable != null){
            boolean ready = cache.contains(target.renderable);
            selectRenderable(target, ready, !ready && failedCaptures.contains(target.renderable));
        } else if(target.tileObject != null){
            selectedTiles.add(target.tileObject);
            if(failedTiles.contains(target.tileObject) && !isTileCached(target)) return;
            failedTiles.remove(target.tileObject);
            visibility.activeTileObjects.add(target.tileObject);
            activateObjectParts(target);
        }
    }

    private void selectGroundPile(GroundItemPile pile){
        boolean ready = pile.members.stream().allMatch(target -> cache.contains(target.renderable));
        boolean fallback = !ready && pile.members.stream().anyMatch(target -> failedCaptures.contains(target.renderable));
        for(var target : pile.members) selectRenderable(target, ready, fallback);
        if(ready) drawablePiles.add(pile);
    }

    private void selectRenderable(SpriteTarget target, boolean ready, boolean fallback){
        activeTargets.put(target.renderable, target);
        if(ready){
            failedCaptures.remove(target.renderable);
            visibility.activeBillboards.add(target.renderable);
        } else if(!fallback){
            visibility.suppressedRenderables.add(target.renderable);
        }
    }

    private void activateObjectParts(SpriteTarget target){
        if(target == null) return;

        for(var part : target.parts()){
            if(part != null && part.renderable != null && cache.contains(part.renderable))
                visibility.activeBillboards.add(part.renderable);
        }
    }

    private int selectionPriority(SpriteTarget target){
        if(target == null) return Integer.MIN_VALUE;

        int score = target.getRenderPriority() * 10;
        Actor owner = ownerActor(target);
        var localPlayer = client.getLocalPlayer();
        if(owner == localPlayer) score += 900;
        // When the render cap bites, keep trees ahead of other scenery.
        if(target.tileObject != null && target.classifiedType == OBJECT
            && filters.categoryOf(target.tileObject) == SceneryCategory.TREE){
            score += 5;
        }

        return score;
    }

    private Actor ownerActor(SpriteTarget target){
        if(target == null) return null;

        if(target.parentActor != null) return target.parentActor;

        return target.renderable instanceof Actor ? (Actor) target.renderable : null;
    }

    private void suppressStackedActors(CollectedCandidates collected){
        if(collected == null) return;

        for(var entry : collected.actorsByTile.entrySet()){
            List<Actor> actors = entry.getValue();
            if(actors == null || actors.size() < 2) continue;

            Actor topActor = collected.topActorsByTile.get(entry.getKey());
            if(topActor == null || !activeTargets.containsKey(topActor) || !visibility.shouldHideRenderable(topActor, true))
                continue;

            for(Actor actor : actors){
                if(actor != null && actor != topActor) visibility.suppressedRenderables.add(actor);
            }
        }
    }

    private void scheduleUpdates(List<SpriteTarget> orderedTargets, int cycle){
        if(orderedTargets.isEmpty()){
            updateQueue.prune(emptySet());
            return;
        }
        var settings = new FrameCaptureSettings();
        Map<TargetKey, SpriteTarget> byKey = new HashMap<>();
        for(var candidate : orderedTargets) byKey.put(candidate.targetKey, candidate);

        updateQueue.prune(byKey.keySet());
        queueNewTargets(orderedTargets, settings);
        reprioritizeQueue(byKey, cycle, settings);

        int maxDraws = settings.maxDraws;
        int baseRefreshInterval = max(1, (int)ceil((double)max(1, orderedTargets.size()) / maxDraws));
        int queueBudget = updateQueue.size();
        int scheduled = 0;
        while(queueBudget-- > 0 && scheduled < maxDraws){
            // Each of the existing keys is considered at most once before the budget runs out.
            var entry = updateQueue.rotateFirst();
            var key = entry.key;
            var target = byKey.get(key);

            var snapshot = snapshots.get(key);
            var updateState = entry.state;
            boolean forceActorResizeRedraw = settings.limitFrames
                && (updateState.resized(snapshot, settings.resizePercent) || compositeResizes.contains(key)
                    || (target.renderable instanceof Actor && shouldForceActorResizeRedraw((Actor) target.renderable)));
            boolean stateChange = updateState.hasCaptureException(snapshot,
                settings.limitFrames ? settings.resizePercent : 0);
            boolean hasCached = isCached(target);
            if(hasCached && target.type == TargetType.ACTOR_SPOT_ANIM && attachedEffects.contains(key)){
                // A cast captured while the owner was held can differ from its scheduled view.
                var effect = cache.get(target.renderable);
                if(effect != null && 31*effect.key.relativeYaw + effect.key.relativePitch != snapshot.viewHash){
                    // Give the last slot to the owner instead of recapturing the same held angles.
                    if(scheduled+1 == maxDraws && waitingForBody(target.parentActor, effect, snapshot.viewHash)) continue;
                    stateChange = true;
                }
            }
            boolean bypassCadence = forceActorResizeRedraw
                || stateChange || !hasCached;
            if(!bypassCadence && !updateState.isReady(cycle, true)) continue;

            double quality = updateState.qualityScale;
            if(!forceActorResizeRedraw
                && !snapshot.animated && !stateChange
                && !needsRedraw(target, quality)){
                updateState.defer(cycle, baseRefreshInterval);
                continue;
            }

            var plan = new FrameUpdatePlan(quality, updateState, snapshot, cycle,
                settings.qualityScale, settings.minimumInterval, forceActorResizeRedraw || stateChange);
            plans.put(key, plan);
            if(forceActorResizeRedraw) plan.redrawReasons.add(RedrawReason.ACTOR_RESIZE);
            if(stateChange) plan.redrawReasons.add(RedrawReason.CAPTURE_STATE_CHANGE);
            scheduled++;
        }
    }

    private void reprioritizeQueue(Map<TargetKey, SpriteTarget> byKey, int cycle,
        FrameCaptureSettings settings){
        Actor localPlayer = client.getLocalPlayer();
        var priorityActor = interaction.priorityTarget();
        updateQueue.prioritize((entry, queueIndex) -> {
            var key = entry.key;
            var target = byKey.get(key);

            var state = entry.state;
            boolean hasCached = isCached(target);
            var snapshot = updateSnapshot(target, settings, hasCached);
            entry.score = updateScore(target, state, snapshot, cycle, queueIndex,
                hasCached, settings.resizePercent, localPlayer, priorityActor);
            state.observe(snapshot);
        }, config.debugShowFrameRedraws());
    }

    private boolean waitingForBody(Actor actor, CachedBillboard effect, int view){
        var owner = activeTargets.get(actor);
        if(owner == null || plans.containsKey(owner.targetKey)) return false;
        var next = snapshots.get(owner.targetKey);
        var body = cache.get(actor);
        return next != null && next.viewHash == view && body != null
            && body.key.relativeYaw == effect.key.relativeYaw && body.key.relativePitch == effect.key.relativePitch;
    }

    private double updateScore(
        SpriteTarget target, UpdateState state, UpdateSnapshot snapshot, int cycle,
        int queueIndex, boolean hasCached, int resizePercent, Actor localPlayer,
        Renderable priorityActor){
        Actor owner = ownerActor(target);
        return UpdateScore.compute(
            hasCached,
            (state.resized(snapshot, resizePercent) || compositeResizes.contains(target.targetKey)),
            owner == localPlayer,
            owner == priorityActor,
            target.type == TargetType.ACTOR_SPOT_ANIM, state,
            snapshot, cycle,
            queueIndex);
    }

    private void queueNewTargets(List<SpriteTarget> orderedTargets, FrameCaptureSettings settings){
        List<SpriteTarget> newTargets = new ArrayList<>();
        for(var target : orderedTargets){
            if(updateQueue.get(target.targetKey) == null) newTargets.add(target);
        }

        int maxDraws = settings.maxDraws;
        int newTargetCount = newTargets.size();
        for(int i=0; i<newTargetCount; i++){
            var target = newTargets.get(i);
            int nearPriorityIndex = newTargetCount-1 - i;
            double initialQualityScale = UpdateScheduler.initialQualityScale(
                isCached(target), settings.qualityScale,
                nearPriorityIndex, maxDraws);
            updateQueue.addFirst(target.targetKey, initialQualityScale);
        }
    }

    private CollectedCandidates collectCandidates(WorldView view){
        var localPlayer = client.getLocalPlayer();
        var playerPoint = WorldViewCoordinates.toMainWorld(client, localPlayer);
        var viewport = getViewportBounds();
        List<SpriteTarget> candidates = new ArrayList<>();
        Map<OccupiedTileKey, Actor> leaders = new HashMap<>();
        Map<Actor, SpriteTarget> actorTargets = new IdentityHashMap<>();
        Map<OccupiedTileKey, List<Actor>> actorOccupancyByTile = new HashMap<>();
        Set<EffectDedupKey> claimedActorEffects = new HashSet<>();
        Set<OccupiedTileKey> claimedActorEffectTiles = new HashSet<>();

        boolean npcs = config.applyToNpcs();
        boolean players = config.applyToPlayers();
        boolean effects = config.applyToGraphicsObjects();
        boolean retro = config.applyToProjectiles() && (config.useRetroRangeProjectiles() || config.useRetroMageProjectiles());
        Player shooter = retro ? localPlayer : null;
        var shooterTile = shooter == null ? null : actorTile(shooter);
        boolean stackedShooter = false;
        List<Actor> actors = new ArrayList<>();
        if(npcs || effects) appendActors(view, WorldView::npcs, actors);
        if(players || effects) appendActors(view, WorldView::players, actors);

        Map<OccupiedTileKey, List<Actor>> effectOccupancy = effects ? new HashMap<>() : null;
        for(Actor actor : actors){
            var tile = actorTile(actor);
            if(shooterTile != null && actor != shooter && shooterTile.equals(tile)) stackedShooter = true;
            if(effects) noteOccupant(effectOccupancy, tile, actor);
            boolean isNpc = actor instanceof NPC;
            if(isNpc ? !npcs : !players) continue;
            noteOccupant(actorOccupancyByTile, tile, actor);
            if((actor.getWorldView().isTopLevel() && !wasDrawn(actor))
                || !eligibility.actor(playerPoint, actor.getLocalLocation(), actor, viewport))
                continue;
            var resolved = WorldViewCoordinates.resolve(client, actor);
            var point = resolved != null ? resolved.mainPoint : actor.getWorldView().isTopLevel() ? actor.getLocalLocation() : null;
            var target = SpriteTarget.forRenderable(
                isNpc ? TargetType.NPC : TargetType.PLAYER,
                isNpc ? NPC : PLAYER,
                actor, actorDepth(actor, point, resolved), point,
                actor.getWorldView().isTopLevel() ? actor.getWorldView().getPlane() : 0);
            actorTargets.put(actor, target);
            if(tile != null){
                // Use the completed scene draw order, with the local player on top.
                leaders.put(tile, drawOrder.preferred(
                    leaders.get(tile), actor, client.getLocalPlayer()));
            }
            classification.logDecision(actor);
        }

        Map<OccupiedTileKey, List<Actor>> actorsByTile =
            applyActorStacks(leaders, actorOccupancyByTile, actorTargets);
        candidates.addAll(actorTargets.values());

        if(effects){
            for(Actor actor : actors){
                addSpotCandidates(
                    candidates, actor,
                    viewport, claimedActorEffects,
                    claimedActorEffectTiles,
                    !isStackedActorTile(effectOccupancy, actor)
                );
            }
        }

        if(ObjectClassifier.isEnabled(PROJECTILE, config)){
            List<Projectile> activeProjectiles = new ArrayList<>();
            Set<Projectile> includedProjectiles = newSetFromMap(new IdentityHashMap<>());
            for(var projectile : client.getProjectiles()){
                if(projectile != null && includedProjectiles.add(projectile)) activeProjectiles.add(projectile);
            }
            retroProjectiles.addExtendedProjectiles(activeProjectiles, includedProjectiles);
            for(var projectile : activeProjectiles){
                if(retro) retroProjectiles.observe(projectile, stackedShooter);
                var style = retro ? retroProjectiles.resolve(projectile) : null;
                var position = retroProjectiles.updatePosition(projectile, style);
                var point = position == null ? ProjectileGeometry.localPoint(projectile) : position.localPoint();
                boolean inWorld = style != null
                    ? eligibility.hasEligibleLocation(playerPoint, point, projectile.getFloor())
                    : cache.contains(projectile) && eligibility.projectileInWorld(playerPoint, projectile);
                if(inWorld && cache.contains(projectile)){
                    // Keep its 3D model hidden while the sprite is clipped by the viewport.
                    visibility.suppressedRenderables.add(projectile);
                }
                boolean drawn = style == null ? wasDrawn(projectile)
                    : client.getGameCycle() >= projectile.getStartCycle()
                        && client.getGameCycle() <= retroProjectiles.displayEndCycle(projectile, style);
                boolean eligible;
                if(style != null){
                    // Invisible travel graphics may have neither a native model nor a scene draw.
                    var bounds = drawn && inWorld ? projectileBounds(projectile, style.bounds()) : null;
                    eligible = bounds != null && bounds.intersects(viewport);
                    if(drawn && inWorld && !eligible && position != null)
                        visibility.suppressedRenderables.add(projectile);
                } else eligible = drawn && eligibility.projectile(playerPoint, projectile, viewport);
                if(retro) retroProjectiles.trace(projectile, !drawn ? "awaiting scene" : eligible ? "eligible" : "culled");
                if(!eligible) continue;

                candidates.add(SpriteTarget.forRenderable(
                    TargetType.PROJECTILE, PROJECTILE,
                    projectile,
                    position == null ? camera.depth(projectile) : camera.cameraDistance(position.x, position.y, position.z),
                    point,
                    projectile.getFloor()
                ));
                classification.logDecision(projectile);
            }
        }

        if(ObjectClassifier.isEnabled(EFFECT, config)){
            for(var graphic : view.getGraphicsObjects()){
                if(graphic == null
                    || !wasDrawn(graphic)
                    || !eligibility.graphicsObject(playerPoint, graphic, viewport))
                    continue;

                if(claimedActorEffects.contains(EffectDedupKey.of(graphic))) continue;

                var graphicsObjectTile = OccupiedTileKey.of(client.getWorldView(graphic.getLocation().getWorldView()), graphic.getLocation(), graphic.getLevel());
                if(graphicsObjectTile != null && claimedActorEffectTiles.contains(graphicsObjectTile))
                    continue;

                candidates.add(SpriteTarget.forRenderable(
                    TargetType.GRAPHICS_OBJECT, EFFECT,
                    graphic,
                    camera.depth(graphic), graphic.getLocation(),
                    graphic.getLevel()
                ));
                classification.logDecision(graphic);
            }
        }

        if(ObjectClassifier.isEnabled(GROUND_ITEM, config))
            collectGroundPiles(candidates, playerPoint, viewport);

        if(ObjectClassifier.isEnabled(OBJECT, config) || ObjectClassifier.isEnabled(EFFECT, config)){

            if(ObjectClassifier.isEnabled(OBJECT, config)){
                // The filter's answers hold until the ticked categories or a transformed object's form change.
                scenery.addCandidates(visibleObjects,
                    List.of(categories, filters.transformRevision()),
                    object -> categories.contains(filters.categoryOf(object)));
                if(retroModels != null)
                    retroModels.addCandidates(visibleObjects, sceneVisibility::isObjectVisible);
            }
            for(var entry : visibleObjects.entrySet()){
                var object = entry.getKey();
                var observed = observeObject(object, entry.getValue());
                if(observed == null) continue;
                entry.setValue(observed);
                if(visibleViews != null && observed.tileObject.getWorldView() != null && !visibleViews.isVisible(observed.tileObject.getWorldView())) continue;
                if(!eligibility.tileObject(playerPoint, observed, viewport)) continue;

                var classifiedType = classification.resolveObservedTileObjectType(observed);
                if((classifiedType == EFFECT && ObjectClassifier.isEnabled(EFFECT, config))
                    || (classifiedType == OBJECT
                        && categories.contains(filters.categoryOf(observed.tileObject))))
                    candidates.add(SpriteTarget.forTileObject(observed, camera.depth(observed)));
            }
        }

        return new CollectedCandidates(candidates, leaders, actorsByTile);
    }

    private void collectGroundPiles(List<SpriteTarget> candidates, LocalPoint playerPoint, Rectangle viewport){
        Set<Tile> visited = IdentitySets.create();
        for(var trackedItem : groundItems.items()){
            Tile tile = groundItems.tile(trackedItem);
            if(tile == null || !visited.add(tile)) continue;
            var layer = tile.getItemLayer();
            if(layer == null) continue;
            var placement = new TrackedGroundItem(tile.getPlane(), tile.getLocalLocation(), layer.getHeight());
            List<SpriteTarget> members = new ArrayList<>(3);
            for(Renderable part : new Renderable[]{layer.getBottom(), layer.getMiddle(), layer.getTop()}){
                if(part == null) continue;
                if(!(part instanceof TileItem) || groundItems.tile((TileItem) part) != tile){
                    members.clear();
                    break;
                }
                var item = (TileItem) part;
                if(!wasDrawn(item)
                    || !eligibility.groundItem(playerPoint, item, placement, viewport)){
                    members.clear();
                    break;
                }
                double depth = camera.cameraDistance(placement.localPoint, placement.plane, placement.verticalOffset);
                members.add(SpriteTarget.forGroundItem(item, placement, depth));
            }
            if(!members.isEmpty()){
                var pile = new GroundItemPile(members);
                for(var member : members) groundPiles.put(member.renderable, pile);
                candidates.addAll(members);
            }
        }
    }

    private static final class GroundItemPile {
        final List<SpriteTarget> members;

        GroundItemPile(List<SpriteTarget> members){
            this.members = members;
        }

        SpriteTarget top(){ return members.get(members.size() - 1); }
    }

    private void appendActors(WorldView topLevel, Function<WorldView, Iterable<? extends Actor>> actorsInView, List<Actor> actors){
        Set<Actor> seen = IdentitySets.create();
        appendDistinctActors(actorsInView.apply(topLevel), actors, seen);
        if(topLevel.worldViews() != null){
            for(var nested : topLevel.worldViews()){
                if(nested != null && (visibleViews == null || visibleViews.isVisible(nested)))
                    appendDistinctActors(actorsInView.apply(nested), actors, seen);
            }
        }
    }

    private double actorDepth(Actor player, LocalPoint point, WorldViewCoordinates.ResolvedLocation resolved){
        if(resolved != null){
            double dx = resolved.mainPoint.getX() - client.getCameraFpX();
            double dy = resolved.mainPoint.getY() - client.getCameraFpY();
            double dz = resolved.height - player.getAnimationHeightOffset() - player.getModelHeight() / 2d - client.getCameraFpZ();
            return sqrt(dx*dx + dy*dy + dz*dz);
        }
        return point == null ? Double.NEGATIVE_INFINITY : camera.cameraDistance(
            point, player.getWorldView().isTopLevel() ? player.getWorldView().getPlane() : 0,
            player.getAnimationHeightOffset() + player.getModelHeight() / 2.0);
    }

    private <T extends Actor> void appendDistinctActors(
        Iterable<? extends T> source,
        List<T> destination,
        Set<T> seen){
        if(source == null) return;

        for(T value : source){
            if(value != null && isActorWorldViewVisible(value) && seen.add(value)) destination.add(value);
        }
    }

    private boolean isStackedActorTile(Map<OccupiedTileKey, List<Actor>> actorsByTile, Actor actor){
        if(actor == null) return false;

        var tileKey = actorTile(actor);
        if(tileKey == null) return false;

        List<Actor> actors = actorsByTile.get(tileKey);
        return actors != null && actors.size() > 1;
    }

    private Map<OccupiedTileKey, List<Actor>> applyActorStacks(
        Map<OccupiedTileKey, Actor> topActorsByTile,
        Map<OccupiedTileKey, List<Actor>> occupancy,
        Map<Actor, SpriteTarget> actorTargets){
        Set<OccupiedTileKey> confirmed = stacks.confirmedStackedTiles(
            occupancy, topActorsByTile, client.getTickCount());
        Map<OccupiedTileKey, List<Actor>> stacked = new HashMap<>();
        for(var tile : confirmed){
            Actor topActor = topActorsByTile.get(tile);
            if(topActor == null) continue;
            List<Actor> occupants = occupancy.get(tile);
            stacked.put(tile, occupants);
            for(Actor actor : occupants) if(actor != topActor) actorTargets.remove(actor);
        }
        return stacked;
    }

    private static void noteOccupant(Map<OccupiedTileKey, List<Actor>> occupancy, OccupiedTileKey tile, Actor actor){
        if(tile != null) occupancy.computeIfAbsent(tile, ignored -> new ArrayList<>()).add(actor);
    }

    private OccupiedTileKey actorTile(Actor actor){
        var view = actor == null ? null : actor.getWorldView();
        return view == null ? null : OccupiedTileKey.of(view, actor.getLocalLocation(), view.getPlane());
    }

    private SpriteTarget tileTarget(WorldView view, TileObject object){
        if(visibleViews != null && !visibleViews.isVisible(view)) return null;
        var observed = visibleObjects.get(object);
        if(observed == null) return null;

        classification.resolveObservedTileObjectType(observed);
        return SpriteTarget.forTileObject(observed, camera.depth(observed));
    }

    private void addSpotCandidates(
        List<SpriteTarget> candidates, Actor actor, Rectangle viewport,
        Set<EffectDedupKey> claimedActorEffects, Set<OccupiedTileKey> claimedActorEffectTiles,
        boolean claimTileForGraphicsDedup){
        if(actor == null || !ObjectClassifier.isEnabled(EFFECT, config)) return;

        Iterable<ActorSpotAnim> spotAnims = actor.getSpotAnims();
        if(spotAnims == null) return;

        for(var actorSpotAnim : spotAnims){
            if(!wasDrawn(actorSpotAnim) || !eligibility.actorSpotAnimation(actor, actorSpotAnim, viewport))
                continue;

            candidates.add(SpriteTarget.forActorSpotAnim(actorSpotAnim, actor, camera.depth(actorSpotAnim, actor)));
            classification.logDecision(actorSpotAnim, actor);
            claimedActorEffects.add(EffectDedupKey.of(actorSpotAnim, actor));
            if(claimTileForGraphicsDedup)
                claimedActorEffectTiles.add(OccupiedTileKey.of(actor.getWorldView(), actor.getLocalLocation(), actor.getWorldView().getPlane()));
        }
    }

    private static boolean needsCapture(CachedBillboard cached, SpriteCacheKey key, Rectangle bounds, long now){
        return cached == null || cached.bounds.width != bounds.width || cached.bounds.height != bounds.height
            || cached.isRedrawExpired(now) || !cached.key.equals(key);
    }

    private boolean isCached(SpriteTarget target){
        if(target == null) return false;

        if(target.type == TargetType.TILE_OBJECT) return isTileCached(target);

        return cache.contains(target.renderable);
    }

    private boolean isTileCached(SpriteTarget target){
        if(target == null) return false;

        return UpdateScheduler.allTileObjectPartsCached(target.parts(), cache::contains);
    }

    private boolean needsRedraw(SpriteTarget target, double quality){
        if(target.type == TargetType.TILE_OBJECT) return tileNeedsRedraw(target, quality);

        var request = factory.build(target);
        return request != null && needsRedraw(request, quality);
    }

    private boolean tileNeedsRedraw(SpriteTarget target, double quality){
        if(target == null) return false;

        for(var part : target.parts()){
            var request = factory.build(target, part);
            if(request != null && needsRedraw(request, quality)) return true;
        }

        return false;
    }

    private boolean needsRedraw(RenderRequest request, double quality){
        var entity = request.renderable;
        if(entity == null) return false;

        var cached = cache.get(entity);
        if(cached == null) return true;
        if(entity instanceof Projectile){
            var star = retroProjectiles.resolve((Projectile) entity);
            if(star != null) return cached.image != star.image;
            if(cached.image == RetroProjectile.RANGE.image || cached.image == RetroProjectile.MAGE.image) return true;
        }

        long now = System.currentTimeMillis();
        if(cached.isRedrawExpired(now)) return true;

        return !cached.matchesPreviewKey(cacheKey(request, outlinePadding(quality), quality, 0, now));
    }

    private Rectangle projectedBounds(RenderRequest request){
        if(request == null || request.model == null || request.localPoint == null) return null;

        var projection = camera.snapshotCanvasProjection();
        var bounds = new Rectangle(0,0,-1,-1);
        visitVertices(request, (x, y, height) -> {
            long point = projection.project(x, y, height);
            if(point != SceneProjection.INVALID_CAMERA_POINT)
                bounds.add(SceneProjection.screenX(point), SceneProjection.screenY(point));
            return false;
        });
        return bounds.width < 0 ? null : SpriteGeometry.inclusivePixelBounds(
            bounds.x, bounds.y, bounds.x + bounds.width, bounds.y + bounds.height);
    }

    private boolean centerInFront(Renderable entity, RenderRequest request){
        if(!wasDrawn(entity, request)) return false;

        double centerDepth = camera.cameraForwardDepth(
            request.localPoint, request.plane,
            request.verticalOffset + max(0, entity.getModelHeight() / 2d)
        );
        return centerDepth > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH;
    }

    private boolean vertexInFront(Renderable entity, RenderRequest request){
        return wasDrawn(entity, request) && visitVertices(request, (x, y, height) ->
            camera.cameraForwardDepth(x, y, height) > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH);
    }

    private boolean wasDrawn(Renderable entity, RenderRequest request){
        return entity != null && request != null && request.localPoint != null && sceneDraws.containsCurrent(entity);
    }

    private interface WorldVertexVisitor {
        boolean visit(int x, int y, int height);
    }

    private boolean visitVertices(RenderRequest request, WorldVertexVisitor visitor){
        var model = request.model;
        if(model == null || model.getVerticesCount() <= 0) return false;

        float[] verticesX = model.getVerticesX(), verticesY = model.getVerticesY();
        float[] verticesZ = model.getVerticesZ();
        if(verticesX == null || verticesY == null || verticesZ == null) return false;

        int vertices = min(model.getVerticesCount(), min(verticesX.length, min(verticesY.length, verticesZ.length)));
        for(int i=0; i<vertices; i++){
            if(!Float.isFinite(verticesX[i]) || !Float.isFinite(verticesY[i]) || !Float.isFinite(verticesZ[i]))
                continue;

            int localX = (int)round(request.localPoint.getX() + verticesX[i]);
            int localY = (int)round(request.localPoint.getY() + verticesZ[i]);
            int height = vertexHeight(request, localX, localY, verticesY[i]);
            if(visitor.visit(localX, localY, height)) return true;
        }

        return false;
    }

    private UpdateSnapshot updateSnapshot(SpriteTarget target, FrameCaptureSettings settings,
        boolean hasCached){
        return snapshots.computeIfAbsent(target.targetKey, ignored -> {
            if(isTileTarget(target)) return tileSnapshot(target, settings);
            // Schedule against the live pose. Only bind to a held body after the budget is assigned.
            var request = target.type == TargetType.ACTOR_SPOT_ANIM ? factory.build(target) : frameRequest(target);
            if(request != null && request.attachmentOwner != null) attachedEffects.add(target.targetKey);
            return request != null ? captureSnapshot(request, target.getDepth(), settings.limitFrames, settings, hasCached)
                : UpdateSnapshot.forDepth(target.getDepth());
        });
    }

    private UpdateSnapshot captureSnapshot(RenderRequest request, double depth, boolean animated,
        FrameCaptureSettings settings, boolean hasCached){
        int view = 31*(request.renderable instanceof Projectile ? orientation.relativeYaw() : request.relativeYaw)
            + request.relativePitch;
        // World-plane pitch and shadows are presentation transforms of this capture.
        boolean actor = request.renderable instanceof Actor;
        boolean measureBounds = settings.resizePercent > 0;
        var snapshot = UpdateSnapshot.forCapture(request, depth,
            textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, System.currentTimeMillis()),
            view, animated, measureBounds && !actor);
        var geometry = snapshot.geometry;
        if(actor && (measureBounds || hasCached)){
            var measurement = ModelBounds.measureActor(request.model, measureBounds);
            geometry = measurement.bounds;
            if(hasCached){
                // Retain scalars only. A subsequent getModel can overwrite this actor's buffers.
                int surfaceRow = NpcSurfaceClip.firstOccludedRow(client, camera, request);
                actorFrames.put((Actor) request.renderable, new ActorFrameObservation(request.withModel(null),
                    measurement, max(0, request.renderable.getModelHeight()), surfaceRow));
            }
        }
        int style = request.model instanceof OwnedModel ? settings.replacementStyle : settings.nativeStyle;
        return new UpdateSnapshot(depth, snapshot.positionKey, snapshot.animationHash, snapshot.modelStateHash,
            snapshot.textureStateHash, snapshot.viewHash, snapshot.animated, snapshot.animationIdentityHash,
            31*snapshot.appearanceHash + style, geometry);
    }

    private static int captureStyleHash(int hash, int quality, int color, int padding, boolean[] flags){
        hash = 31*hash + quality;
        hash = 31*hash + color;
        hash = 31*hash + padding;
        for(boolean flag : flags) hash = 31*hash + (flag ? 1 : 0);
        return hash;
    }

    private final class FrameCaptureSettings {
        private final int maxDraws = max(1, config.billboardMaxDrawsPerFrame());
        private final int resizePercent = config.redrawOnClickboxResizePercent();
        private final boolean limitFrames = config.enableAnimationFrameSnapping();
        private final double qualityScale = renderQualityScale();
        private final double minimumInterval = limitFrames ? max(1d, 50d/max(1, config.animationFrameCount())) : 1d;
        private final int nativeStyle, replacementStyle;

        private FrameCaptureSettings(){
            var shadowType = config.shadowType();
            int base = shadowType.ordinal() + 31*config.billboardColorBands();
            int quality = RenderQuality.key(qualityScale), color = config.billboardSpriteOutlineColor().getRGB(), padding = outlinePadding();
            boolean[] flags = {config.enableBillboardHighlightOutline(), config.enableBillboardShadowOutline(),
                config.enableBillboardSpriteOutline(), shadowType != SpriteShadowType.OFF,
                config.enableBillboardHighlightInline(), config.enableBillboardShadowInline(), config.enableBillboardSpriteInline()};
            nativeStyle = captureStyleHash(base + config.billboardLightBoostPercent(), quality, color, padding, flags);
            replacementStyle = captureStyleHash(base + config.retroNpcSwapperBrightness(), quality, color, padding, flags);
        }
    }

    @RequiredArgsConstructor
    private static final class ActorFrameObservation {
        private final RenderRequest presentation;
        private final ModelBounds.ActorMeasurement measurement;
        private final int modelHeight, surfaceRow;
    }

    private boolean usesObjectCadence(SpriteTarget target, boolean limitFrames){
        if(!limitFrames) return false;
        if(UpdateScheduler.usesTileObjectAnimationCadence(target.parts(), true)) return true;
        for(var part : target.parts()){
            Model model = part.renderable instanceof Model ? (Model) part.renderable
                : part.renderable != null ? part.renderable.getModel() : null;
            if(model != null && model.getFaceTextures() != null) return true;
        }
        return false;
    }

    private UpdateSnapshot tileSnapshot(SpriteTarget target, FrameCaptureSettings settings){
        if(target.observedTileObject == null) return UpdateSnapshot.empty();
        long position = 0;
        int animation = 1, identity = 1, model = 1, appearance = target.tileObject.getId(), texture = 1, view = 1;
        boolean animated = usesObjectCadence(target, settings.limitFrames);
        for(var part : target.parts()){
            var request = factory.build(target, part);
            if(request == null) continue;
            var snapshot = captureSnapshot(request, target.getDepth(), animated, settings, false);
            position = 31*position + snapshot.positionKey;
            animation = 31*animation + snapshot.animationHash;
            identity = 31*identity + snapshot.animationIdentityHash;
            model = 31*model + snapshot.modelStateHash;
            appearance = 31*appearance + snapshot.appearanceHash;
            texture = 31*texture + snapshot.textureStateHash;
            view = 31*view + snapshot.viewHash;
            var cached = cache.get(part.renderable);
            if(animated && cached != null && snapshot.geometry != null
                && snapshot.geometry.exceeds(cached.modelBounds, settings.resizePercent))
                compositeResizes.add(target.targetKey);
        }
        return new UpdateSnapshot(target.getDepth(), position, animation, model, texture, view,
            animated, identity, appearance, null);
    }

    private SpriteShadowType shadowFor(SpriteTarget target){
        return target.classifiedType == EFFECT || target.classifiedType == PROJECTILE
            ? SpriteShadowType.OFF : config.shadowType();
    }

    private SpriteCapture rasterize(
        List<FaceDraw> faces, Rectangle bounds, double qualityScaleOverride,
        SpriteShadowType shadowType){
        double quality = RenderQuality.clamp(qualityScaleOverride);
        int width = max(1, (int)round(bounds.width*quality));
        int height = max(1, (int)round(bounds.height*quality));
        if(!SpriteGeometry.isUsableDrawSize(width, height)) return null;

        faces.sort(Comparator.comparingDouble(FaceDraw::getDepth).reversed());
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] imagePixels = SpriteColors.pixels(image);
        int bands = config.billboardColorBands();
        for(var face : faces){
            FaceRasterizer.rasterizeFace(imagePixels, width, height,
                bounds, quality, face, bands);
        }

        var projectedShadow = SpriteShadowRenderer.capture(imagePixels, width, height, shadowType, shadowScratch);
        if(hasAnyEdgeEffect()){
            OutlineRenderer.applyOutline(image, outlineScratch,
                config.enableBillboardHighlightOutline(), config.enableBillboardShadowOutline(),
                config.enableBillboardSpriteOutline(), config.enableBillboardHighlightInline(),
                config.enableBillboardShadowInline(), config.enableBillboardSpriteInline(),
                config.billboardSpriteOutlineColor());
        }

        return new SpriteCapture(image,projectedShadow);
    }

    private double renderQualityScale(){ return RenderQuality.fromPercent(config.renderBillboardQuality()); }

    private static final class SpriteVertices {
        private float[] x = new float[0], y = new float[0], depth = new float[0];

        private float transform(Model model, int vertices, int yaw, int pitch, int offsetX, int offsetZ){
            if(x.length < vertices){
                x = new float[vertices];
                y = new float[vertices];
                depth = new float[vertices];
            }
            return SpriteGeometry.transformVertices(model, yaw, pitch, offsetX, offsetZ, x, y, depth);
        }
    }

    private boolean canCullBodyAlone(RenderRequest request, Rectangle bounds){
        if(config.useInteractionHighlight() && highlights != null
            && (interaction.hovered != null || interaction.interacted != null)){
            int margin = highlights.width();
            if(!isOutsideViewport(bounds.x - margin, bounds.y - margin, bounds.width+2*margin,
                bounds.height+2*margin)) return false;
        }
        boolean effect = request.renderable instanceof Projectile || request.renderable instanceof ActorSpotAnim
            || request.renderable instanceof GraphicsObject;
        return (effect || config.shadowType() == SpriteShadowType.OFF || config.maxShadows() == 0)
            && (!config.useRetroOverheads() || !(request.renderable instanceof Actor))
            && !config.debugDrawBillboardOutline() && !config.debugShowFrameRedraws();
    }

    private boolean isOutsideViewport(int x, int y, int width, int height){
        int viewportX = client.getViewportXOffset(), viewportY = client.getViewportYOffset();
        int viewportWidth = client.getViewportWidth(), viewportHeight = client.getViewportHeight();
        return (long)x + width < viewportX
            || x > (long)viewportX + viewportWidth
            || (long)y + height < viewportY
            || y > (long)viewportY + viewportHeight;
    }

    private Rectangle getViewportBounds(){
        return new Rectangle(
            client.getViewportXOffset(), client.getViewportYOffset(), client.getViewportWidth(),
            client.getViewportHeight());
    }

    // Exports resolve the current texture time at each attempt. Live captures
    // reuse the time supplied by the frame for both attempts and the cache key.
    private BuiltFaces buildFaces(RenderRequest request, SpriteVertices vertices, long now, float bodyBottom){
        var built = buildFaces(request, vertices, now, true, bodyBottom);
        if(built == null) built = buildFaces(request, vertices, now, false, bodyBottom);
        return built != null && SpriteGeometry.isUsableSourceBounds(built.bounds) ? built : null;
    }

    private BuiltFaces buildFaces(RenderRequest request, SpriteVertices vertices, long now,
        boolean cullBackFaces, float bodyBottom){
        now = now < 0L ? System.currentTimeMillis() : now;
        var model = request.model;
        byte modelTransparency = model.getTransparency();
        if(modelTransparency == (byte)255) return null;
        float[] spriteX = vertices.x, spriteY = vertices.y, spriteDepth = vertices.depth;
        int faceCount = model.getFaceCount();
        List<FaceDraw> faces = new ArrayList<>(faceCount);
        int[] faceIndices1 = model.getFaceIndices1(), faceIndices2 = model.getFaceIndices2();
        int[] faceIndices3 = model.getFaceIndices3();
        int[] faceColors1 = model.getFaceColors1();
        int[] faceColors2 = model.getFaceColors2(), faceColors3 = model.getFaceColors3();
        short[] unlitFaceColors = model.getUnlitFaceColors();
        byte[] transparencies = model.getFaceTransparencies();
        short[] textures = model.getFaceTextures();
        float[] modelY = Float.isFinite(bodyBottom) ? model.getVerticesY() : null;
        int textureStateHash = 1;
        int lightBoostPercent = SpriteBrightness.effectiveLightBoostPercent(client, config, model);

        for(int face=0; face<faceCount; face++){
            int a = faceIndices1[face], b = faceIndices2[face];
            int c = faceIndices3[face];
            if(SpriteColors.isInvisibleFace(face, faceColors3, transparencies)) continue;
            if(modelY != null && max(modelY[a], max(modelY[b], modelY[c])) > bodyBottom) continue;
            if(cullBackFaces && SpriteGeometry.isBackFace(spriteX, spriteY, spriteDepth, a, b, c)) continue;

            int faceTransparency = SpriteColors.faceTransmittance(face, transparencies);
            int textureId = textures != null && face < textures.length ? Short.toUnsignedInt(textures[face]) : 0xFFFF;
            int rawColor = SpriteColors.resolveFaceArgb(face, faceColors1, faceColors2, faceColors3,
                unlitFaceColors, 255 - faceTransparency, textureId == 0xFFFF ? model : null);
            if(SpriteColors.isSkippedCapeArtifactFaceColor(rawColor)) continue;
            int alpha = 255 - SpriteColors.combineTransmittance(faceTransparency, modelTransparency);
            int color = SpriteColors.applyLightBoost((alpha << 24) | (rawColor & 0xFFFFFF), lightBoostPercent);

            double depth = (spriteDepth[a] + spriteDepth[b] + spriteDepth[c]) / 3.0;
            TextureSample sample = null;
            TextureUvs uvs = null;
            if(textureId != 0xFFFF){
                sample = textureResolver.resolveTextureSample(textureId, now, request.animatedTextureId);
                uvs = textureResolver.computeTextureUvs(model, face);
                if(sample != null && uvs != null){
                    textureStateHash = 31*textureStateHash + sample.stateHash;
                } else {
                    sample = null;
                    uvs = null;
                }
            }
            faces.add(new FaceDraw(
                round(spriteX[a]), round(spriteY[a]),
                round(spriteX[b]), round(spriteY[b]),
                round(spriteX[c]), round(spriteY[c]),
                color, depth, sample, uvs));
        }

        return faces.isEmpty() ? null : new BuiltFaces(faces, SpriteGeometry.computeBounds(faces), textureStateHash);
    }

    private RenderResult renderBillboard(RenderRequest request, FrameUpdatePlan plan, SpriteShadowType shadowType){
        if(request.localPoint == null) return null;
        var entity = request.renderable;
        var model = request.model;
        if(model != null && model.getTransparency() == (byte)255){
            cache.remove(entity);
            return null;
        }
        long now = System.currentTimeMillis();
        var cached = cache.get(entity);
        if(entity instanceof Projectile){
            var star = retroProjectiles.resolve((Projectile) entity);
            if(star != null){
                if(cached == null || cached.image != star.image){
                    var bounds = star.bounds();
                    double quality = plan == null ? renderQualityScale() : plan.qualityScale;
                    var key = cacheKey(request, outlinePadding(quality), quality, 0, now);
                    cached = new CachedBillboard(key, bounds, bounds, new SpriteCapture(star.image, null),
                        now, ModelBounds.sample(model, true), 0);
                    cache.put(entity, cached);
                }
                if(plan != null && !plan.isCompleted()) plan.partSucceeded(entity);
                var result = drawCachedBillboard(request, cached, now, null);
                retroProjectiles.trace((Projectile) entity, result == null ? "star clipped" : star.name());
                return result;
            }
            retroProjectiles.trace((Projectile) entity, "ordinary sprite");
            if(cached != null && (cached.image == RetroProjectile.RANGE.image || cached.image == RetroProjectile.MAGE.image))
                cached = null;
        }
        int vertices = model == null ? 0 : model.getVerticesCount();
        if(vertices <= 0)
            return entity instanceof Actor ? drawCachedBillboard(request, cached, now, null) : null;
        if(plan == null || plan.isCompleted()) return drawCachedBillboard(request, cached, now, null);

        float lowestY = spriteVertices.transform(model, vertices, request.relativeYaw, request.relativePitch, 0,0);
        float bodyBottom = entity instanceof NPC ? SpriteGeometry.airborneBodyBottom(model) : Float.NaN;
        // Let the ground shadow renderer handle the shadow independently of the sprite.
        if(Float.isFinite(bodyBottom)) lowestY = bodyBottom;

        var built = buildFaces(request, spriteVertices, now, bodyBottom);
        if(built == null) return drawCachedBillboard(request, cached, now, null);
        var sourceBounds = built.bounds;

        int padding = outlinePadding(plan.qualityScale);
        var imageBounds = SpriteGeometry.expandedBounds(sourceBounds, padding);
        var preview = buildDrawGeometry(request, entity, imageBounds, sourceBounds, lowestY, request.relativePitch);
        if(preview == null) return drawCachedBillboard(request, cached, now, null);

        var key = cacheKey(request, padding, plan.qualityScale, built.textureStateHash, now);
        if(plan.forced || needsCapture(cached, key, imageBounds, now)){
            plan.redrawReasons.addAll(RedrawReason.cacheChanges(cached, key, imageBounds, now));
            var capture = rasterize(built.faces, imageBounds, plan.qualityScale, shadowType);
            if(capture == null) return drawCachedBillboard(request, cached, now, null);

            var modelBounds = ModelBounds.sample(model, entity instanceof Projectile);
            cached = new CachedBillboard(key, imageBounds, sourceBounds, capture, now, modelBounds, lowestY);
            debug.recordBillboardRedraw(cached, plan.redrawReasons);
            cache.put(entity, cached);
            resizeChecks.remove(entity);
        } else {
            cached.touch(now);
            if(!imageBounds.equals(cached.bounds) || !sourceBounds.equals(cached.contentBounds)
                || (entity instanceof NPC && Float.compare(lowestY, cached.lowestY) != 0))
                preview = null;
        }
        plan.partSucceeded(entity);
        return drawCachedBillboard(request, cached, -1L, preview);
    }

    RenderResult drawCachedBillboard(RenderRequest request, CachedBillboard cached, long touchMillis,
        DrawGeometry reusableGeometry){
        if(cached == null) return null;
        if(touchMillis >= 0L) cached.touch(touchMillis);

        DrawGeometry geometry = reusableGeometry != null ? reusableGeometry
            : buildCachedDrawGeometry(request, cached);
        if(geometry == null) return null;
        var result = new RenderResult(geometry, cached.image, cached.bounds);
        result.rowSpans = cached.rowSpans;
        return result;
    }

    DrawGeometry buildCachedDrawGeometry(RenderRequest request, CachedBillboard cached){
        return buildDrawGeometry(request, request.renderable, cached.bounds, cached.contentBounds,
            cached.lowestY, cached.key.relativePitch);
    }

    private void prepareShadows(List<PreparedDraw> draws, Rectangle viewport){
        int remaining = max(0, min(256, config.maxShadows()));
        Color color = config.shadowColor();
        if(remaining == 0 || color.getAlpha() == 0 || config.shadowType() == SpriteShadowType.OFF){
            casters.clear();
            return;
        }
        var lighting = config.shadowLighting();
        boolean gpu = client.isGpu();
        double cameraX = gpu ? client.getCameraFpX() : client.getCameraX();
        double cameraY = gpu ? client.getCameraFpY() : client.getCameraY();
        sortedCasters.clear();
        for(var draw : draws){
            var entity = draw.request.renderable;
            var pile = groundPiles.get(entity);
            if(pile != null && pile.top().renderable != entity) continue;
            var cached = cache.get(entity);
            if(cached == null || cached.shadow == null) continue;
            var point = draw.request.localPoint;
            if(point == null) continue;
            double dx = point.getX() - cameraX, dy = point.getY() - cameraY;
            draw.shadowDistanceSquared = dx*dx + dy*dy;
            sortedCasters.add(draw);
        }
        if(sortedCasters.size() > remaining){
            sortedCasters.sort(Comparator
                .comparingDouble((PreparedDraw draw) -> draw.shadowDistanceSquared)
                .thenComparing(draw -> !casters.contains(draw.request.renderable))
                .thenComparingLong(draw -> draw.stableCasterOrder)
                .thenComparingInt(draw -> System.identityHashCode(draw.request.renderable)));
        }
        casters.clear();
        for(var draw : sortedCasters){
            var entity = draw.request.renderable;
            draw.shadow = projectShadow(draw, cache.get(entity), lighting, color, viewport);
            if(draw.shadow != null){
                casters.add(entity);
                if(--remaining == 0) break;
            }
        }
        sortedCasters.clear();
    }

    boolean castsShadow(Renderable entity){ return casters.contains(entity); }

    private RenderResult projectShadow(PreparedDraw draw, CachedBillboard cached,
        ShadowLighting lighting, Color color, Rectangle viewport){
        var request = draw.request;
        var actorGround = request.renderable instanceof Actor ? groundAnchor((Actor) request.renderable) : null;
        var mask = cached.shadow;
        DrawGeometry geometry;
        if(lighting == ShadowLighting.DIRECTIONAL_DOWN){
            CanvasPoint ground = actorGround != null ? actorGround.canvas
                : camera.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset);
            if(ground == null) return null;
            geometry = actorGround != null
                ? ShadowProjection.downward(mask, draw.geometry, lighting, ground)
                : ShadowProjection.downward(mask, draw.geometry, lighting, ground.depth);
        } else {
            mask = mask.directionalCaster();
            if(mask == null) return null;
            var light = ShadowLightVector.resolve(lighting);
            var location = actorGround != null ? actorGround.localPoint : request.localPoint;
            if(location == null) return null;
            double groundZ = actorGround != null ? actorGround.height : SceneProjection.worldHeight(
                Perspective.getTileHeight(client, location, request.plane), request.verticalOffset);
            double unit = cached.bounds.width/(double)cached.image.getWidth();
            geometry = ShadowProjection.ground(mask, draw.geometry, camera,
                location.getX(), location.getY(), groundZ, unit, ActorWorldPlane.viewingBearing(client, location),
                light, actorGround != null ? actorGround.canvas : null);
        }
        return geometry != null && viewport.intersects(geometry.bounds)
            ? new RenderResult(geometry, mask.tinted(color), cached.bounds) : null;
    }

    private SpriteCacheKey cacheKey(RenderRequest request, int padding, double scale, int textureHash, long now){
        return SpriteCacheKey.create(request, config, padding, config.billboardColorBands(), RenderQuality.key(scale), textureHash,
            textureResolver.animatedTextureOffsetStateHash(request.model, request.animatedTextureId, now),
            SpriteBrightness.effectiveLightBoostPercent(client, config, request.model));
    }

    private Rectangle projectileBounds(Projectile projectile, Rectangle bounds){
        var position = retroProjectiles.position(projectile);
        if(position == null) return ProjectileGeometry.drawBounds(camera, projectile, bounds, client.getScale());
        return SpriteGeometry.projectedDrawBounds(bounds,
            camera.projectCanvasPoint(position.x, position.y, position.z), client.getScale());
    }

    DrawGeometry buildDrawGeometry(RenderRequest request, Renderable entity,
        Rectangle spriteBounds, Rectangle contentBounds, float lowestY, int capturedPitch){
        boolean actor = entity instanceof Actor;
        Actor owner = actor ? (Actor) entity : request.attachmentOwner;
        boolean worldPlane = owner != null && config.enableActorWorldPlaneProjection();
        double actorHeight = owner != null && request.localPoint != null ? actorWorldHeight(owner, request) : Double.NaN;
        if(request.attachmentOwner != null){
            // Move both bounds in actor space. The world plane supplies its own pitch.
            int lift = worldPlane ? request.attachmentLift : EffectGeometry.projectedLift(request.attachmentLift, capturedPitch);
            if(lift != 0){
                spriteBounds = new Rectangle(spriteBounds);
                contentBounds = new Rectangle(contentBounds);
                spriteBounds.translate(0, -lift);
                contentBounds.translate(0, -lift);
            }
        }
        CanvasPoint flightGround = null;
        if(entity instanceof NPC && Float.isFinite(lowestY)){
            var ground = groundAnchor((NPC) entity);
            // Model Y increases downward. A negative lowest Y can encode flight even
            // when RuneLite reports no animation height offset.
            if(ground != null && ground.localPoint.equals(request.localPoint) && actorHeight + lowestY < ground.height)
                flightGround = ground.canvas;
        }
        if(worldPlane){
            var location = request.localPoint;
            if(location == null) return null;
            var projected = ActorWorldPlane.project(camera, location, actorHeight,
                ActorWorldPlane.viewingBearing(client, location), spriteBounds, contentBounds, flightGround, lowestY);
            return visibleGeometry(request, projected);
        }
        // Scenery and items must keep the cached sprite's scale independent of
        // mutable model height. Effects retain their specialized anchors below.
        boolean modelOrigin = !(entity instanceof Projectile)
            && !(entity instanceof ActorSpotAnim) && !(entity instanceof GraphicsObject);
        CanvasPoint base = owner != null && request.localPoint != null
            ? camera.projectCanvasPoint(request.localPoint.getX(), request.localPoint.getY(), actorHeight)
            : modelOrigin ? camera.projectCanvasPoint(request.localPoint, request.plane, request.verticalOffset) : null;
        double canvasScale = client.getScale();
        Rectangle drawRect = entity instanceof Projectile
            ? projectileBounds((Projectile) entity, spriteBounds)
            : modelOrigin || owner != null
                ? SpriteGeometry.projectedDrawBounds(spriteBounds, base, canvasScale)
                : buildLegacyDrawRect(request, entity, spriteBounds);
        if(drawRect == null) return null;
        if(request.verticalAnchor == VerticalAnchor.GROUND_CONTACT){
            Point groundPoint = base != null
                ? new Point((int)round(base.x), (int)round(base.y))
                : Perspective.localToCanvas(client, request.localPoint, request.plane, request.verticalOffset);
            drawRect = alignGroundContact(drawRect, spriteBounds, contentBounds, groundPoint);
            if(drawRect == null) return null;
        }

        DrawGeometry geometry;
        if(owner != null && base != null){
            double slope = SpriteGeometry.projectionShearSlope(base.verticalRight, base.verticalUp);
            if(flightGround != null){
                // Locate the flight pivot in the held image, then translate the
                // sprite without changing its scale or shear.
                int pitch = floorMod(capturedPitch, BILLBOARD_FULL_CIRCLE);
                double pivotY = lowestY*(Perspective.COSINE14[pitch] / 65536d);
                double scaleY = drawRect.height/(double)spriteBounds.height;
                double scaleX = drawRect.width/(double)spriteBounds.width;
                double flightX = drawRect.x - spriteBounds.x*scaleX - pivotY*scaleY*slope;
                double flightY = drawRect.y + (pivotY - spriteBounds.y) * scaleY;
                double blend = camera.overheadBlend();
                drawRect.translate((int)round((flightGround.x - flightX) * blend),
                    (int)round((flightGround.y - flightY) * blend));
            }
            geometry = DrawGeometry.actorSkew(drawRect, spriteBounds, contentBounds, slope);
        } else {
            geometry = DrawGeometry.rectangular(drawRect);
        }
        return visibleGeometry(request, geometry);
    }

    private DrawGeometry visibleGeometry(RenderRequest request, DrawGeometry geometry){
        if(geometry == null) return null;
        var bounds = geometry.bounds;
        return isOutsideViewport(bounds.x, bounds.y, bounds.width, bounds.height) && canCullBodyAlone(request, bounds)
            ? null : geometry;
    }

    private double actorWorldHeight(Actor actor, RenderRequest request){
        if(Double.isFinite(request.resolvedWorldHeight)) return request.resolvedWorldHeight;
        var ground = groundAnchor(actor);
        double tileHeight;
        if(ground != null && request.localPoint.equals(ground.localPoint)){
            tileHeight = ground.height;
        } else if(actor.getWorldView() != null && actor.getWorldView().isTopLevel()){
            tileHeight = Perspective.getFootprintTileHeight(client, request.localPoint, request.plane,
                max(1, actor.getFootprintSize()));
        } else {
            tileHeight = Perspective.getTileHeight(client, request.localPoint, request.plane);
        }
        return SceneProjection.worldHeight(tileHeight, request.verticalOffset);
    }

    static Rectangle alignGroundContact(
        Rectangle drawRect, Rectangle bounds, Rectangle contentBounds, Point groundPoint){
        if(drawRect == null || bounds == null || bounds.isEmpty()
            || contentBounds == null || contentBounds.isEmpty() || groundPoint == null
            || drawRect.height <= 0)
            return drawRect;

        double scaleY = drawRect.height/(double)bounds.height;
        double contentBottomOffset = (contentBounds.getMaxY() - bounds.y) * scaleY;
        if(!Double.isFinite(contentBottomOffset)) return drawRect;

        return new Rectangle(
            drawRect.x,
            (int)round(groundPoint.getY() - contentBottomOffset), drawRect.width,
            drawRect.height);
    }

    private Rectangle buildLegacyDrawRect(RenderRequest request, Renderable entity, Rectangle spriteBounds){
        var location = request.localPoint;
        int plane = request.plane, offset = request.verticalOffset, height = entity.getModelHeight();
        Point base = Perspective.localToCanvas(client, location, plane, offset);
        Point center = Perspective.localToCanvas(client, location, plane, offset + height/2);
        Point top = Perspective.localToCanvas(client, location, plane, offset + height);
        // Scale by camera-forward depth in model space so effects and occlusion rays agree.
        double depth = camera.cameraForwardDepth(location, plane, offset + height/2.0);
        int drawHeight = SpriteGeometry.isUsableDistance(depth)
            ? SpriteGeometry.scaledSize(spriteBounds.height, client.getScale() / depth) : 0;
        if(drawHeight <= 0) drawHeight = SpriteGeometry.projectedHeight(base, top);

        Point anchor = anchorPoint(request, base, center, top);
        var modelBounds = drawHeight <= 0 || anchor == null ? projectedBounds(request) : null;
        if(drawHeight <= 0) drawHeight = fallbackHeight(modelBounds);
        int drawWidth = SpriteGeometry.aspectWidth(spriteBounds, drawHeight);
        int sourceY = spriteBounds.y;
        if(anchor == null){
            anchor = modelBounds != null && !modelBounds.isEmpty()
                ? new Point(modelBounds.x + modelBounds.width/2, modelBounds.y + modelBounds.height/2)
                : viewportCenterPoint();
            sourceY += spriteBounds.height/2;
        }

        int x = anchor.getX(), y = anchor.getY();
        if(!SpriteGeometry.isUsableCanvasCoordinate(x) || !SpriteGeometry.isUsableCanvasCoordinate(y)
            || !SpriteGeometry.isUsableDrawSize(drawWidth, drawHeight)) return null;
        double originX = -spriteBounds.x*(drawWidth/(double)spriteBounds.width);
        double originY = -sourceY*(drawHeight/(double)spriteBounds.height);
        return new Rectangle((int)round(x - originX), (int)round(y - originY), drawWidth, drawHeight);
    }

    private int fallbackHeight(Rectangle projectedModelBounds){
        if(projectedModelBounds != null && projectedModelBounds.height > 0)
            return min(FALLBACK_MAX_DRAW_SIZE, max(1, projectedModelBounds.height));

        int height = max(1, client.getViewportHeight());
        return min(FALLBACK_MAX_DRAW_SIZE, max(height*2,1));
    }

    private Point viewportCenterPoint(){
        return new Point(
            client.getViewportXOffset() + max(1, client.getViewportWidth()) / 2,
            client.getViewportYOffset() + (max(1, client.getViewportHeight()) / 2)
        );
    }

    private Point anchorPoint(RenderRequest request, Point base, Point center, Point top){
        if(request.verticalAnchor == VerticalAnchor.CENTER){
            if(center != null) return center;
            if(base != null && top != null)
                return new Point((base.getX() + top.getX()) / 2, (base.getY() + top.getY()) / 2);
        } else if(base == null && center != null && top != null){
            return new Point(center.getX() * 2 - top.getX(), center.getY() * 2 - top.getY());
        }
        return base != null ? base : center != null ? center : top;
    }

    private int outlinePadding(){
        return config.enableBillboardHighlightOutline()
            || config.enableBillboardShadowOutline()
            || config.enableBillboardSpriteOutline()
            || (config.shadowType() != SpriteShadowType.OFF)
            ? OUTLINE_PADDING
            : 0;
    }

    private int outlinePadding(double quality){
        return RenderQuality.rasterSafePadding(outlinePadding(), quality);
    }

    private boolean hasAnyEdgeEffect(){
        return outlinePadding() > 0
            || config.enableBillboardHighlightInline()
            || config.enableBillboardShadowInline()
            || config.enableBillboardSpriteInline();
    }

    private ObjectObservation observeObject(TileObject object){ return observeObject(object, null); }

    private ObjectObservation observeObject(TileObject object, ObjectObservation previous){
        var replacement = retroModels == null ? null : retroModels.observed(object);
        if(replacement != null) return replacement;
        var current = previous != null && object instanceof GameObject ? ((GameObject) object).getRenderable() : null;
        return current instanceof Model && previous != null && previous.parts.get(0).renderable == current
            ? previous : ObjectObservationBuilder.build(object);
    }

    private int vertexHeight(RenderRequest request, int localX, int localY, float vertexY){
        if(request == null || !Float.isFinite(vertexY)) return 0;

        // Model Y is signed in RuneLite model space: negative values are above
        // the model origin. Height offsets use the same upward-positive convention
        // as Perspective.localToCanvas, so both are subtracted from world z.
        if(Double.isFinite(request.resolvedWorldHeight)) return (int)round(request.resolvedWorldHeight + vertexY);
        return (int)round(SceneProjection.worldHeight(
            heightAt(localX, localY, request.plane), request.verticalOffset) + vertexY);
    }

    private int heightAt(int localX, int localY, int plane){
        return Perspective.getTileHeight(client, new LocalPoint(localX, localY), plane);
    }
}
