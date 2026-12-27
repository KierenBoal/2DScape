package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.features.*;
import com.kierenboal.npcsnap.occlusion.SceneVisibility;
import com.kierenboal.npcsnap.export.*;
import com.kierenboal.npcsnap.compatibility.InteractHighlightCompatibility;
import com.kierenboal.npcsnap.rendering.ScreenFade;
import com.kierenboal.npcsnap.targeting.*;

import com.google.inject.Provides;
import java.util.*;
import java.awt.Color;
import javax.inject.Inject;
import javax.inject.Named;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.events.*;
import net.runelite.client.callback.*;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.*;
import net.runelite.client.plugins.*;
import net.runelite.client.plugins.gpu.GpuPlugin;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ColorUtil;
import static net.runelite.api.GameState.*;

@lombok.extern.slf4j.Slf4j
@PluginDescriptor(
    name = "2DScape",
    description = "Janky RuneScape Classic inspired graphics",
    internalName = "2dscape"
)
public class NpcSnapPlugin extends Plugin
    implements RenderCallback {
    private static final String CONFIG_GROUP = "npc-snap";
    private static final String RETRO_OVERHEADS_KEY = "useRetroOverheads";
    private static final String OVERRIDE_INTERACT_HIGHLIGHT_KEY = "overrideInteractHighlightOutlines";
    private static final int CHANGELOG_LOGIN_DELAY_TICKS = 20;
    private final LoginXpDropGuard xpGuard = new LoginXpDropGuard();
    private final RendererAvailabilityWarning warning = new RendererAvailabilityWarning();
    private final NpcSnapChangelog changelog = new NpcSnapChangelog();
    private boolean seedPending;
    private Scene itemScene;
    private volatile SceneDrawCallbacks callbacks;
    private ConfigChangeHandler configChanges;
    private final Set<String> exportTargets = new HashSet<>();
    private volatile boolean active;
    private volatile boolean started;
    private volatile long lifecycleGeneration;
    private Plugin gpuPlugin;
    private int changelogTicks;

    @Inject private Client client;

    @Inject private net.runelite.client.eventbus.EventBus eventBus;
    @Inject private com.kierenboal.npcsnap.compatibility.RetroModelCompatibility retroModels;
    @Inject private InteractHighlightCompatibility highlights;

    @Subscribe public void onPluginChanged(net.runelite.client.events.PluginChanged event){
        if(event.getPlugin() == this && event.isLoaded()){
            whenStarted(() -> {
                applySafetyState();
                applyHighlights();
            });
            if(active) eventBus.post(retroModels.request());
        } else if(highlights.isInteractHighlightPlugin(event.getPlugin())){
            syncHighlights();
        }
    }

    @Subscribe public void onPluginMessage(net.runelite.client.events.PluginMessage event){
        if(active) clientThread.invoke(() -> { if(active && retroModels.accept(event)) billboards.invalidateModelCompatibility(); });
    }

    @Inject private ClientThread clientThread;

    @Inject private PluginManager pluginManager;

    @Inject
    @Named("developerMode")
    private boolean developerMode;

    @Inject private SceneVisibility sceneVisibility;

    @Inject private NpcSnapConfig config;

    @Inject private ConfigManager configManager;

    @Inject private OverlayManager overlayManager;

    @Inject private ScreenFade screenFade;

    @Inject private NpcBillboardOverlay billboards;

    @Inject private SkillingActivityTracker skills;

    @Inject private RenderCallbackManager renderCallbackManager;

    @Inject private SpritePngExporter exporter;

    @Override protected void startUp(){
        migrateQuality();
        SpriteShadowMigration.migrate(configManager);
        warning.reset();
        gpuPlugin = pluginManager.getPlugins().stream().filter(GpuPlugin.class::isInstance).findFirst().orElse(null);
        active = false;
        changelog.requestCheck();
        changelogTicks = client.getGameState() == LOGGED_IN
            ? CHANGELOG_LOGIN_DELAY_TICKS : 0;
        migrateOverheads();
        exporter.start();
        lifecycleGeneration++;
        started = true;
        whenStarted(() -> {
            highlights.restoreStaleStash();
            applySafetyState();
        });
        log.debug("2DScape started");
    }

    private boolean shouldSuspend(){
        if(client.getGameState() != LOGGED_IN) return false;

        if(config.disableInWilderness()
            && client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 1)
            return true;

        return config.disableInPvpWorlds()
            && client.getWorldType() != null
            && WorldType.isPvpWorld(client.getWorldType());
    }

    private void syncSafety(){ whenStarted(this::applySafetyState); }

    private void applySafetyState(){
        boolean shouldBeActive = !shouldSuspend();
        if(active == shouldBeActive) return;

        if(shouldBeActive){
            resumeAfterSafetySuspend();
        } else {
            deactivateFeatures();
        }
    }

    private void resumeAfterSafetySuspend(){
        active = true;
        syncHighlights();
        warning.reset();
        billboards.setActive(true);
        seedPending = client.getGameState() == LOGGED_IN;
        if(seedPending) xpGuard.onLoggedIn();
        changelog.requestCheck();
        changelogTicks = client.getGameState() == LOGGED_IN
            ? CHANGELOG_LOGIN_DELAY_TICKS : 0;
        overlayManager.add(billboards);
        screenFade.observers().forEach(overlayManager::add);
        renderCallbackManager.register(this);
        if(client.getGameState() == LOGGED_IN) eventBus.post(retroModels.request());
    }

    private void deactivateFeatures(){
        active = false;
        cleanupStep("Interaction Highlight compatibility", highlights::restore);
        exportTargets.clear();
        cleanupStep("model compatibility", () -> clientThread.invoke(retroModels::clear));
        cleanupStep("static scenery", () -> clientThread.invoke(billboards::restoreStaticScenery));
        cleanupStep("billboard overlay activity", () -> billboards.setActive(false));
        cleanupStep("scene visibility", sceneVisibility::stop);
        cleanupStep("render callback", () -> renderCallbackManager.unregister(this));
        cleanupStep("billboard overlay", () -> overlayManager.remove(billboards));
        cleanupStep("screen fade", () -> {
            screenFade.reset();
            screenFade.observers().forEach(overlayManager::remove);
        });
        cleanupStep("ground item state", this::clearGroundItems);
        cleanupStep("tile object state", billboards::clearTileObjects);
        cleanupStep("billboard cache", billboards::clearBillboardCache);
        cleanupStep("texture cache", billboards::clearTextureCache);
        cleanupStep("interaction state", billboards::clearInteractionState);
        cleanupStep("skilling state", skills::clear);
        callbacks = null;
        seedPending = false;
        xpGuard.onLoggedOut();
        changelogTicks = 0;
        warning.reset();
    }

    private void migrateQuality(){
        String value = configManager.getConfiguration(CONFIG_GROUP, "billboardOcclusionQuality");
        String replacement = com.kierenboal.npcsnap.occlusion.OcclusionQuality.replacementForSavedValue(value);
        if(replacement != null)
            configManager.setConfiguration(CONFIG_GROUP, "billboardOcclusionQuality", replacement);
    }

    private void migrateOverheads(){
        if(configManager.getConfiguration(CONFIG_GROUP, RETRO_OVERHEADS_KEY) != null) return;

        String legacyHpBar = configManager.getConfiguration(CONFIG_GROUP, "useRetroHpBar");
        String legacyHitsplats = configManager.getConfiguration(CONFIG_GROUP, "useRetroHitsplats");
        String legacyChatEffects = configManager.getConfiguration(CONFIG_GROUP, "useRetroChatEffects");
        if(legacyHpBar == null && legacyHitsplats == null && legacyChatEffects == null) return;

        boolean enabled = !isFalse(legacyHpBar) && !isFalse(legacyHitsplats) && !isFalse(legacyChatEffects);
        configManager.setConfiguration(CONFIG_GROUP, RETRO_OVERHEADS_KEY, enabled);
    }

    private static boolean isFalse(String value){ return "false".equalsIgnoreCase(value); }

    @Override protected void shutDown(){
        // Invalidate work queued by listeners before removing the render hooks.
        started = false;
        lifecycleGeneration++;
        deactivateFeatures();
        cleanupStep("PNG exporter", exporter::shutDown);
        log.debug("2DScape stopped");
    }

    private void cleanupStep(String name, Runnable cleanup){
        try {
            cleanup.run();
        } catch(RuntimeException ex){
            // A broken client-side object should not prevent later hooks from being removed.
            log.debug("2DScape cleanup step failed: " + name, ex);
        }
    }

    @Subscribe public void onBeforeRender(BeforeRender beforeRender){
        if(client.isClientThread()) syncSafety();
        if(!active) return;

        sceneVisibility.beginFrame();
        billboards.beginFrame();
        ensureCallbacks().beginFrame();

        if(client.getGameState() != LOGGED_IN){
            screenFade.reset();
            retroModels.beginFrame(null);
            return;
        }

        screenFade.beginFrame();
        var worldView = client.getTopLevelWorldView();
        retroModels.beginFrame(worldView == null ? null : worldView.getScene());
        billboards.prepareStaticScenery(gpuPlugin != null && pluginManager.isPluginActive(gpuPlugin), worldView);
        ensureGroundItemsSeeded(worldView);
        if(worldView == null) return;

        billboards.prepareFrame(worldView);
    }

    @Provides
    NpcSnapConfig provideConfig(ConfigManager configManager){
        return configManager.getConfig(NpcSnapConfig.class);
    }

    @Subscribe public void onItemSpawned(ItemSpawned itemSpawned){
        if(!active) return;
        billboards.trackGroundItem(itemSpawned.getItem(), itemSpawned.getTile());
    }

    @Subscribe public void onItemDespawned(ItemDespawned itemDespawned){
        if(!active) return;
        billboards.untrackGroundItem(itemDespawned.getItem());
    }

    @Subscribe public void onItemQuantityChanged(ItemQuantityChanged itemQuantityChanged){
        if(!active) return;
        billboards.trackGroundItem(itemQuantityChanged.getItem(), itemQuantityChanged.getTile());
    }

    @Subscribe public void onStatChanged(StatChanged statChanged){
        if(!active) return;
        if(xpGuard.shouldIgnore(statChanged, client.getGameState(), skills)){
            skills.seedXp(statChanged.getSkill(), statChanged.getXp());
            return;
        }

        long timeoutMillis = Math.max(1, config.skillingTimeoutSeconds()) * 1000L;
        skills.recordXp(statChanged.getSkill(), statChanged.getXp(), System.currentTimeMillis(), timeoutMillis);
    }

    @Subscribe public void onProjectileMoved(ProjectileMoved event){
        if(active) billboards.retroProjectiles.moved(event.getProjectile());
    }

    @Subscribe public void onAnimationChanged(AnimationChanged event){
        if(active && event.getActor() == client.getLocalPlayer())
            billboards.retroProjectiles.onLocalAnimation();
    }

    @Subscribe public void onGameTick(GameTick gameTick){
        syncSafety();
        if(!active) return;

        billboards.retroProjectiles.tick();
        boolean loggedIn = client.getGameState() == LOGGED_IN;
        if(loggedIn && changelogTicks > 0) changelogTicks--;
        if(loggedIn && changelogTicks == 0){
            changelog.check(config.showChangelogs(), developerMode,
                () -> configManager.getConfiguration(CONFIG_GROUP, NpcSnapChangelog.LAST_SEEN_VERSION_KEY),
                message -> client.addChatMessage(ChatMessageType.GAMEMESSAGE,
                    ColorUtil.wrapWithColorTag("2DScape", Color.RED), ColorUtil.wrapWithColorTag(message, Color.RED), null),
                version -> configManager.setConfiguration(CONFIG_GROUP, NpcSnapChangelog.LAST_SEEN_VERSION_KEY, version));
        }
        xpGuard.advanceTick();
        if(warning.shouldWarn(
            client.getGameState() == LOGGED_IN,
            client.getDrawCallbacks() != null)){
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "2DScape",
                "ERROR: Enable RuneLite's GPU plugin or 117 HD. 2DScape needs a GPU renderer to hide the original 3D models.", null);
        }
        billboards.clearStaleInteraction();
        if(!seedPending || client.getGameState() != LOGGED_IN) return;

        seedCurrentSkillXp();
        seedPending = false;
    }

    @Subscribe public void onGameStateChanged(GameStateChanged gameStateChanged){
        billboards.retroProjectiles.clear();
        screenFade.reset();
        clearGroundItems();
        if(gameStateChanged.getGameState() == LOGGED_IN){
            changelog.requestCheck();
            changelogTicks = CHANGELOG_LOGIN_DELAY_TICKS;
            skills.clear();
            seedPending = true;
            xpGuard.onLoggedIn();
            billboards.clearTextureCache();
        } else {
            retroModels.resetScene(null);
            changelogTicks = 0;
            skills.clear();
            seedPending = false;
            xpGuard.onLoggedOut();
            billboards.clearInteractionState();
        }
        syncSafety();
    }

    @Subscribe public void onVarbitChanged(VarbitChanged varbitChanged){
        if(varbitChanged.getVarbitId() == VarbitID.INSIDE_WILDERNESS) syncSafety();
        if(active) billboards.invalidateSceneryTransforms();
    }

    @Subscribe public void onWorldChanged(WorldChanged worldChanged){
        screenFade.reset();
        syncSafety();
    }

    @Subscribe public void onProfileChanged(ProfileChanged profileChanged){
        migrateQuality();
        SpriteShadowMigration.migrate(configManager);
        changelog.requestCheck();
        whenStarted(() -> {
            highlights.onProfileChanged(
                active && !shouldSuspend() && config.useInteractionHighlight() && config.overrideInteractHighlightOutlines(),
                config.applyToNpcs(), config.applyToPlayers(), config.applyToGroundItems(), config.applyToObjects());
            applySafetyState();
        });
    }

    @Subscribe public void onClientTick(ClientTick clientTick){ exportTargets.clear(); }

    @Subscribe public void onMenuEntryAdded(MenuEntryAdded event){
        if(!active || !config.enableShiftRightClickExportPng()) return;

        var source = event.getMenuEntry();
        if(!client.isKeyPressed(KeyCode.KC_SHIFT)) return;
        if(isEquipmentTab(source)){
            addLocalPlayerExportMenuEntry();
            return;
        }
        if(!isExportableMenuEntry(source)) return;

        String key = exportMenuKey(source);
        if(!exportTargets.add(key)) return;
        var objectTarget = source.getActor() == null
            && !HoverTargets.isGroundItemAction(source.getType())
            ? ObjectExportTarget.snapshot(client, source) : null;
        exportEntry(source.getTarget()).onClick(ignored -> exportBillboard(source, objectTarget));
    }

    private void addLocalPlayerExportMenuEntry(){
        var player = client.getLocalPlayer();
        if(player == null || !exportTargets.add("local-player-equipment")) return;
        String target = ColorUtil.wrapWithColorTag(
            ExportPaths.sanitizeName(player.getName(), "Player").replace('_', ' '), Color.WHITE);
        exportEntry(target).onClick(ignored -> exportLocalPlayer());
    }

    private MenuEntry exportEntry(String target){
        return client.getMenu().createMenuEntry(-1)
            .setOption("Export sprite")
            .setTarget(target)
            .setType(MenuAction.RUNELITE);
    }

    private void exportLocalPlayer(){
        if(!active) return;
        submitSpriteExport(billboards.captureExport(client.getLocalPlayer()),
            "The local player is no longer available for export.");
    }

    private static boolean isEquipmentTab(MenuEntry entry){
        if(entry == null || entry.getWidget() == null) return false;
        int widgetId = entry.getWidget().getId();
        return widgetId == InterfaceID.Toplevel.STONE4
            || widgetId == InterfaceID.ToplevelOsrsStretch.STONE4
            || widgetId == InterfaceID.ToplevelPreEoc.STONE4;
    }

    private static String exportMenuKey(MenuEntry entry){
        if(entry.getActor() != null) return "actor:" + System.identityHashCode(entry.getActor());
        return entry.getWorldViewId() + ":" + entry.getIdentifier() + ":" + entry.getParam0() + ":" + entry.getParam1()
            + ":" + (HoverTargets.isGroundItemAction(entry.getType()) ? "item" : "object");
    }

    private void exportBillboard(MenuEntry source, ObjectExportTarget objectTarget){
        if(!active) return;
        ExportBatch batch = objectTarget != null
            ? billboards.captureExport(objectTarget) : billboards.captureExport(source);
        submitSpriteExport(batch, "That render target is no longer available for export.");
    }

    private void submitSpriteExport(ExportBatch batch, String unavailableMessage){
        if(batch == null){
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "2DScape", unavailableMessage, null);
            return;
        }
        exporter.export(batch, this::getPluginDirectory);
    }

    private static boolean isExportableMenuEntry(MenuEntry entry){
        if(entry == null) return false;
        if(entry.getActor() != null || HoverTargets.isGroundItemAction(entry.getType())) return true;
        return HoverTargets.isObjectAction(entry.getType())
            || entry.getType() == MenuAction.EXAMINE_OBJECT;
    }

    @Subscribe public void onMenuOptionClicked(MenuOptionClicked menuOptionClicked){
        if(!active) return;
        var entry = menuOptionClicked.getMenuEntry();
        billboards.noteInteraction(entry, menuOptionClicked.isItemOp());
    }

    @Subscribe public void onMenuOpened(MenuOpened menuOpened){
        if(!active) return;
        client.getMenu().setMenuEntries(java.util.Arrays.stream(menuOpened.getMenuEntries())
            .filter(entry -> !"Copy to clipboard".equals(entry.getOption())
                || !"2DScape".equals(ExportPaths.stripTags(entry.getTarget())))
            .toArray(MenuEntry[]::new));
    }

    @Subscribe public void onInteractingChanged(InteractingChanged interactingChanged){
        if(!active || interactingChanged.getSource() != client.getLocalPlayer()) return;

        billboards.onLocalPlayerInteractionChanged(interactingChanged.getTarget(), client.getTickCount());
    }

    @Subscribe public void onNpcSpawned(NpcSpawned event){ onActorSpawned(event.getNpc()); }

    @Subscribe public void onPlayerSpawned(PlayerSpawned event){ onActorSpawned(event.getPlayer()); }

    private void onActorSpawned(Actor actor){
        if(active && client.getLocalPlayer() != null && client.getLocalPlayer().getInteracting() == actor)
            billboards.onLocalPlayerInteractionChanged(actor, client.getTickCount());
    }

    @Subscribe public void onNpcDespawned(NpcDespawned npcDespawned){
        if(!active) return;
        billboards.clearInteractionIfMatches(npcDespawned.getNpc());
    }

    @Subscribe public void onWorldViewUnloaded(WorldViewUnloaded event){
        if(!active) return;
        sceneVisibility.unload(event.getWorldView().getScene());
        billboards.unloadOcclusionWorldView(event.getWorldView());
    }

    @Subscribe public void onGameObjectSpawned(GameObjectSpawned event){
        objectAdded(event.getTile(), event.getGameObject());
    }

    @Subscribe public void onGameObjectDespawned(GameObjectDespawned event){
        objectRemoved(event.getTile(), event.getGameObject());
    }

    @Subscribe public void onGroundObjectSpawned(GroundObjectSpawned event){
        objectAdded(event.getTile(), event.getGroundObject());
    }

    @Subscribe public void onGroundObjectDespawned(GroundObjectDespawned event){
        objectRemoved(event.getTile(), event.getGroundObject());
    }

    @Subscribe public void onWallObjectSpawned(WallObjectSpawned event){
        objectAdded(event.getTile(), event.getWallObject());
    }

    @Subscribe public void onWallObjectDespawned(WallObjectDespawned event){
        objectRemoved(event.getTile(), event.getWallObject());
    }

    @Subscribe public void onDecorativeObjectSpawned(DecorativeObjectSpawned event){
        objectAdded(event.getTile(), event.getDecorativeObject());
    }

    @Subscribe public void onDecorativeObjectDespawned(DecorativeObjectDespawned event){
        objectRemoved(event.getTile(), event.getDecorativeObject());
    }

    private void objectAdded(Tile tile, TileObject object){
        if(!active) return;
        if(object instanceof GameObject || object instanceof DecorativeObject) retroModels.track(object);
        if(object instanceof GameObject) billboards.addStaticScenery((GameObject) object);
        billboards.observeSpawnedTile(tile, object);
    }

    private void objectRemoved(Tile tile, TileObject object){
        if(!active) return;
        billboards.clearObjectInteraction(object);
        if(object instanceof GameObject || object instanceof DecorativeObject) retroModels.untrack(object);
        if(object instanceof GameObject) billboards.removeStaticScenery((GameObject) object);
        billboards.observeOcclusionTile(tile, object);
    }

    @Subscribe public void onPlayerDespawned(PlayerDespawned playerDespawned){
        if(!active) return;
        billboards.clearInteractionIfMatches(playerDespawned.getPlayer());
    }

    @Subscribe public void onConfigChanged(ConfigChanged configChanged){
        if(highlights.isHighlightSetting(configChanged)){
            whenStarted(() -> handleInteractHighlightSettings(configChanged));
            return;
        }
        String group = configChanged.getGroup();
        if(!CONFIG_GROUP.equals(group)) return;
        String key = configChanged.getKey();
        if("showChangelogs".equals(key)){
            changelog.requestCheck();
            return;
        }
        if(OVERRIDE_INTERACT_HIGHLIGHT_KEY.equals(key) || "applyToNpcs".equals(key) || "applyToPlayers".equals(key)
            || "applyToGroundItems".equals(key) || "applyToObjects".equals(key) || "useInteractionHighlight".equals(key))
            syncHighlights();
        if("disableInWilderness".equals(key) || "disableInPvpWorlds".equals(key)){
            syncSafety();
            return;
        }
        if(!active) return;
        if("enableSkillingBubbles".equals(key) && !config.enableSkillingBubbles()){
            skills.clear();
            seedPending = true;
        }
        if("billboardOcclusionQuality".equals(key)) migrateQuality();
        ensureConfigChangeHandler().handle(group, key);
    }

    private void handleInteractHighlightSettings(ConfigChanged event){
        if(!highlights.isUserOverride(event)){
            highlights.settingsChanged(event);
            return;
        }

        highlights.optOut(event.getKey());
        configManager.setConfiguration(CONFIG_GROUP, OVERRIDE_INTERACT_HIGHLIGHT_KEY, false);
    }

    private void syncHighlights(){ whenStarted(this::applyHighlights); }

    private void applyHighlights(){
        highlights.synchronize(
            active && !shouldSuspend() && config.useInteractionHighlight() && config.overrideInteractHighlightOutlines(),
            config.applyToNpcs(),
            config.applyToPlayers(), config.applyToGroundItems(),
            config.applyToObjects());
    }

    private void whenStarted(Runnable action){
        long generation = lifecycleGeneration;
        Runnable guarded = () -> {
            if(started && lifecycleGeneration == generation) action.run();
        };
        if(client.isClientThread()){
            guarded.run();
        } else {
            clientThread.invoke(guarded);
        }
    }

    private ConfigChangeHandler ensureConfigChangeHandler(){
        if(configChanges == null){
            configChanges = new ConfigChangeHandler(
                billboards::clearBillboardCache);
        }
        return configChanges;
    }

    @Override public boolean addEntity(Renderable entity, boolean drawingUi){
        if(!active) return true;

        return ensureCallbacks().addEntity(entity, drawingUi);
    }

    @Subscribe public void onHitsplatApplied(HitsplatApplied hitsplatApplied){
        if(!active) return;
        billboards.recordHitsplat(hitsplatApplied.getActor(), hitsplatApplied.getHitsplat());
    }

    @Override public boolean drawObject(Scene scene, TileObject object){
        if(!active) return true;

        Boolean staticDecision = billboards.drawStaticScenery(scene, object);
        if(staticDecision != null) return staticDecision;
        boolean draw = ensureCallbacks().drawObject(object);
        if(!draw) billboards.noteSuppressedTileObject(object);
        return draw;
    }

    private SceneDrawCallbacks ensureCallbacks(){
        if(callbacks == null) callbacks = new SceneDrawCallbacks(config, billboards);
        return callbacks;
    }

    private void ensureGroundItemsSeeded(WorldView view){
        Scene scene = view == null ? null : view.getScene();
        if(scene == itemScene) return;

        clearGroundItems();
        itemScene = scene;
        if(scene == null) return;

        billboards.seedGroundItems(view);
    }

    private void clearGroundItems(){
        try {
            billboards.clearGroundItems();
        } finally {
            itemScene = null;
        }
    }

    private void seedCurrentSkillXp(){
        for(Skill skill : skills.getTrackedSkills()) skills.seedXp(skill, client.getSkillExperience(skill));
    }
}
