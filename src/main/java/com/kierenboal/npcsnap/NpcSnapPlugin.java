package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.features.*;
import com.kierenboal.npcsnap.occlusion.*;
import com.kierenboal.npcsnap.export.*;
import com.kierenboal.npcsnap.compatibility.*;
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
import net.runelite.client.plugins.inventorygrid.InventoryGridPlugin;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.util.ColorUtil;
import static net.runelite.api.GameState.*;
import static com.kierenboal.npcsnap.ConfigChangeHandler.CONFIG_GROUP;

@lombok.extern.slf4j.Slf4j
@PluginDescriptor(
    name = "2DScape",
    description = "Janky RuneScape Classic inspired graphics",
    internalName = "2dscape"
)
public class NpcSnapPlugin extends Plugin
    implements RenderCallback {
    private static final String RETRO_OVERHEADS_KEY = "useRetroOverheads";
    private static final String OVERRIDE_INTERACT_HIGHLIGHT_KEY = "overrideInteractHighlightOutlines";
    private static final Set<String> HIGHLIGHT_KEYS = Set.of(OVERRIDE_INTERACT_HIGHLIGHT_KEY,
        "applyToNpcs", "applyToPlayers", "applyToGroundItems", "applyToObjects", "useInteractionHighlight");
    private static final int CHANGELOG_LOGIN_DELAY_TICKS = 20;
    private final RendererAvailabilityWarning warning = new RendererAvailabilityWarning();
    private final NpcSnapChangelog changelog = new NpcSnapChangelog();
    private boolean seedPending;
    private Scene itemScene;
    private volatile SceneDrawCallbacks callbacks;
    private final Set<String> exportTargets = new HashSet<>();
    private volatile boolean active;
    private volatile boolean started;
    private volatile long lifecycleGeneration;
    private Plugin gpuPlugin;
    private int changelogTicks;

    @Inject private Client client;

    @Inject private net.runelite.client.eventbus.EventBus eventBus;
    @Inject private RetroModelCompatibility retroModels;
    @Inject private InteractHighlightCompatibility highlights;

    @Subscribe public void onPluginChanged(PluginChanged event){
        uiSprites.invalidate();
        var plugin = event.getPlugin();
        if(plugin == this && event.isLoaded()){
            whenStarted(() -> {
                applySafetyState();
                applyHighlights(false);
            });
            if(active) eventBus.post(retroModels.request());
        } else if(plugin instanceof InventoryGridPlugin){
            retroItems.grid.enabled = event.isLoaded();
        } else if(highlights.isInteractHighlightPlugin(plugin)){
            syncHighlights();
        }
    }

    @Subscribe public void onPluginMessage(PluginMessage event){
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
    @Inject private RetroItemOverlay retroItems;
    @Inject private ClassicInventory classicInventory;
    @Inject private RetroUiSprites uiSprites;
    @Inject private EquipmentPreview equipmentPreview;
    @Inject private DialoguePortraits portraits;

    @Inject private ScreenFade screenFade;

    @Inject private NpcBillboardOverlay billboards;
    private final ConfigChangeHandler configChanges = new ConfigChangeHandler(() -> billboards.clearBillboardCache());

    @Inject private SkillingActivityTracker skills;

    @Inject private RenderCallbackManager renderCallbackManager;

    @Inject private SpritePngExporter exporter;

    @Override protected void startUp(){
        migrateSettings();
        warning.reset();
        gpuPlugin = pluginManager.getPlugins().stream().filter(GpuPlugin.class::isInstance).findFirst().orElse(null);
        active = false;
        migrateOverheads();
        exporter.start();
        retroItems.grid.enabled = pluginManager.getPlugins().stream().filter(InventoryGridPlugin.class::isInstance)
            .anyMatch(pluginManager::isPluginActive);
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

        if(config.disableInWilderness() && client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 1)
            return true;

        return config.disableInPvpWorlds() && client.getWorldType() != null
            && WorldType.isPvpWorld(client.getWorldType());
    }

    private void syncSafety(){ whenStarted(this::applySafetyState); }

    private void applySafetyState(){
        boolean shouldBeActive = !shouldSuspend();
        if(active == shouldBeActive) return;

        if(shouldBeActive) resumeAfterSafetySuspend();
        else deactivateFeatures();
    }

    private void resumeAfterSafetySuspend(){
        callbacks = new SceneDrawCallbacks(config, billboards);
        active = true;
        syncHighlights();
        warning.reset();
        billboards.setActive(true);
        seedPending = client.getGameState() == LOGGED_IN;
        if(seedPending) skills.onLoggedIn();
        scheduleChangelog(seedPending);
        overlayManager.add(billboards);
        overlayManager.add(billboards.getPerformanceOverlay());
        itemOverlays().forEach(overlayManager::add);
        overlayManager.add(screenFade);
        renderCallbackManager.register(this);
        if(client.getGameState() == LOGGED_IN) eventBus.post(retroModels.request());
    }

    private List<Overlay> itemOverlays(){
        return List.of(retroItems.beforeTags, retroItems, retroItems.dragOverlay, retroItems.grid.before, retroItems.grid.after,
            retroItems.bankTabOverlay, equipmentPreview, portraits, classicInventory.inventory, classicInventory.equipment);
    }

    private void deactivateFeatures(){
        active = false;
        cleanup("UI sprites", () -> clientThread.invoke(uiSprites::clear));
        cleanup("Classic inventory", () -> clientThread.invoke(classicInventory::clear));
        cleanup("Interaction Highlight compatibility", highlights::restore);
        exportTargets.clear();
        cleanup("model compatibility", () -> clientThread.invoke(retroModels::clear));
        cleanup("static scenery", () -> clientThread.invoke(billboards::restoreStaticScenery));
        cleanup("billboard overlay activity", () -> billboards.setActive(false));
        cleanup("scene visibility", sceneVisibility::stop);
        cleanup("render callback", () -> renderCallbackManager.unregister(this));
        cleanup("billboard overlay", () -> overlayManager.remove(billboards));
        cleanup("performance overlay", () -> overlayManager.remove(billboards.getPerformanceOverlay()));
        cleanup("retro item icons", () -> {
            itemOverlays().forEach(overlayManager::remove);
            clientThread.invoke(equipmentPreview::clear);
            clientThread.invoke(portraits::clear);
            clientThread.invoke(retroItems::clear);
        });
        cleanup("screen fade", () -> {
            screenFade.reset();
            overlayManager.remove(screenFade);
        });
        cleanup("ground item state", this::clearGroundItems);
        cleanup("tile object state", billboards::clearTileObjects);
        cleanup("billboard cache", billboards::clearBillboardCache);
        cleanup("texture cache", billboards::clearTextureCache);
        cleanup("interaction state", billboards::clearInteractionState);
        cleanup("skilling state", skills::clear);
        seedPending = false;
        skills.onLoggedOut();
        changelogTicks = 0;
        warning.reset();
    }

    private void scheduleChangelog(boolean loggedIn){
        changelog.requestCheck();
        changelogTicks = loggedIn ? CHANGELOG_LOGIN_DELAY_TICKS : 0;
    }

    private String saved(String key){ return configManager.getConfiguration(CONFIG_GROUP, key); }

    private void migrateSettings(){
        migrateQuality();
        // Discard obsolete experimental enum names and boolean outlines once.
        String rotation = saved("retroItemRotation");
        if(rotation != null && !rotation.equals("ORIGINAL") && !rotation.equals("ADAPTIVE"))
            configManager.unsetConfiguration(CONFIG_GROUP, "retroItemRotation");
        String outline = saved("retroItemOutline");
        if(outline != null && !outline.matches("-?[0-9]+"))
            configManager.unsetConfiguration(CONFIG_GROUP, "retroItemOutline");
        SpriteShadowMigration.migrate(configManager);
    }

    private void migrateQuality(){
        String value = saved("billboardOcclusionQuality");
        String replacement = OcclusionQuality.replacementForSavedValue(value);
        if(replacement != null)
            configManager.setConfiguration(CONFIG_GROUP, "billboardOcclusionQuality", replacement);
    }

    private void migrateOverheads(){
        if(saved(RETRO_OVERHEADS_KEY) != null) return;

        boolean found = false, enabled = true;
        for(String key : List.of("useRetroHpBar", "useRetroHitsplats", "useRetroChatEffects")){
            String value = saved(key);
            found |= value != null;
            enabled &= !"false".equalsIgnoreCase(value);
        }
        if(found) configManager.setConfiguration(CONFIG_GROUP, RETRO_OVERHEADS_KEY, enabled);
    }

    @Override protected void shutDown(){
        // Invalidate work queued by listeners before removing the render hooks.
        started = false;
        lifecycleGeneration++;
        deactivateFeatures();
        cleanup("PNG exporter", exporter::shutDown);
        log.debug("2DScape stopped");
    }

    private void cleanup(String name, Runnable action){
        try {
            action.run();
        } catch(RuntimeException ex){
            // A broken client-side object should not prevent later hooks from being removed.
            log.debug("2DScape cleanup step failed: " + name, ex);
        }
    }

    @Subscribe public void onBeforeRender(BeforeRender event){
        if(client.isClientThread()) syncSafety();
        if(!active) return;

        uiSprites.prepare();
        classicInventory.prepare();
        sceneVisibility.beginFrame();
        billboards.beginFrame();
        retroItems.beginFrame(billboards.getMetrics());
        equipmentPreview.prepare(billboards);
        portraits.prepare();
        callbacks.beginFrame();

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

    @Subscribe public void onItemSpawned(ItemSpawned event){
        if(!active) return;
        billboards.trackGroundItem(event.getItem(), event.getTile());
    }

    @Subscribe public void onItemDespawned(ItemDespawned event){
        if(!active) return;
        billboards.untrackGroundItem(event.getItem());
    }

    @Subscribe public void onItemQuantityChanged(ItemQuantityChanged event){
        if(!active) return;
        billboards.trackGroundItem(event.getItem(), event.getTile());
    }

    @Subscribe public void onStatChanged(StatChanged event){
        if(!active) return;
        if(skills.ignoreLoginDrop(event, client.getGameState())){
            skills.seedXp(event.getSkill(), event.getXp());
            return;
        }

        long timeoutMillis = Math.max(1, config.skillingTimeoutSeconds())*1000L;
        skills.recordXp(event.getSkill(), event.getXp(), System.currentTimeMillis(), timeoutMillis);
    }

    @Subscribe public void onProjectileMoved(ProjectileMoved event){
        if(active) billboards.retroProjectiles.moved(event.getProjectile());
    }

    @Subscribe public void onAnimationChanged(AnimationChanged event){
        if(active && event.getActor() == client.getLocalPlayer())
            billboards.retroProjectiles.onLocalAnimation();
    }

    @Subscribe public void onGameTick(GameTick event){
        syncSafety();
        if(!active) return;
        uiSprites.invalidate();

        billboards.retroProjectiles.tick();
        boolean loggedIn = client.getGameState() == LOGGED_IN;
        if(loggedIn && changelogTicks > 0) changelogTicks--;
        if(loggedIn && changelogTicks == 0){
            changelog.check(config.showChangelogs(), developerMode,
                () -> saved(NpcSnapChangelog.LAST_SEEN_VERSION_KEY),
                message -> client.addChatMessage(ChatMessageType.GAMEMESSAGE,
                    ColorUtil.wrapWithColorTag("2DScape", Color.RED), ColorUtil.wrapWithColorTag(message, Color.RED), null),
                version -> configManager.setConfiguration(CONFIG_GROUP, NpcSnapChangelog.LAST_SEEN_VERSION_KEY, version));
        }
        skills.advanceTick();
        if(warning.shouldWarn(
            client.getGameState() == LOGGED_IN, client.getDrawCallbacks() != null)){
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "2DScape",
                "ERROR: Enable RuneLite's GPU plugin or 117 HD. 2DScape needs a GPU renderer to hide the original 3D models.", null);
        }
        billboards.interaction.clearOnArrival(client);
        if(!seedPending || client.getGameState() != LOGGED_IN) return;

        seedCurrentSkillXp();
        seedPending = false;
    }

    @Subscribe public void onGameStateChanged(GameStateChanged event){
        uiSprites.invalidate();
        billboards.retroProjectiles.clear();
        screenFade.reset();
        clearGroundItems();
        skills.clear();
        if(event.getGameState() == LOGGED_IN){
            scheduleChangelog(true);
            seedPending = true;
            skills.onLoggedIn();
            billboards.clearTextureCache();
        } else {
            retroModels.resetScene(null);
            changelogTicks = 0;
            seedPending = false;
            skills.onLoggedOut();
            billboards.clearInteractionState();
        }
        syncSafety();
    }

    @Subscribe public void onVarbitChanged(VarbitChanged event){
        if(event.getVarbitId() == VarbitID.INSIDE_WILDERNESS) syncSafety();
        if(active) billboards.invalidateSceneryTransforms();
    }

    @Subscribe public void onWorldChanged(WorldChanged event){
        screenFade.reset();
        syncSafety();
    }

    @Subscribe public void onProfileChanged(ProfileChanged event){
        migrateSettings();
        changelog.requestCheck();
        whenStarted(() -> {
            applyHighlights(true);
            applySafetyState();
        });
    }

    @Subscribe public void onScriptPostFired(ScriptPostFired event){
        if(event.getScriptId() == ScriptID.BANKMAIN_FINISHBUILDING) retroItems.invalidateBankRows();
    }

    @Subscribe public void onWidgetLoaded(WidgetLoaded event){
        uiSprites.invalidate();
    }

    @Subscribe public void onWidgetClosed(WidgetClosed event){
        uiSprites.invalidate();
        if(event.getGroupId() == InterfaceID.BANKMAIN || event.getGroupId() == InterfaceID.SHARED_BANK)
            retroItems.invalidateBankRows();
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
        if(source == null) return;
        var action = source.getType();
        if(action == MenuAction.CC_OP || action == MenuAction.CC_OP_LOW_PRIORITY || action == MenuAction.WIDGET_TARGET){
            var icon = retroItems.exportKey(source.getWidget());
            if(icon != null && exportTargets.add("icon:" + source.getParam1() + ":" + source.getParam0()))
                exportEntry(source.getTarget(), "That item icon is no longer available for export.",
                    () -> retroItems.captureExport(icon));
            return;
        }
        var actor = source.getActor();
        boolean item = HoverTargets.isGroundItemAction(action);
        if(actor == null && !item && !HoverTargets.isObjectAction(action) && action != MenuAction.EXAMINE_OBJECT) return;

        String key = actor != null ? "actor:" + System.identityHashCode(actor)
            : source.getWorldViewId() + ":" + source.getIdentifier() + ":" + source.getParam0() + ":"
                + source.getParam1() + (item ? ":item" : ":object");
        if(!exportTargets.add(key)) return;
        var object = actor == null && !item ? ObjectExportTarget.snapshot(client, source) : null;
        exportEntry(source.getTarget(), "That render target is no longer available for export.",
            () -> object == null ? billboards.captureExport(source) : billboards.captureExport(object));
    }

    private void addLocalPlayerExportMenuEntry(){
        var player = client.getLocalPlayer();
        if(player == null || !exportTargets.add("local-player-equipment")) return;
        String name = ExportPaths.sanitizeName(player.getName(), "Player").replace('_', ' ');
        exportEntry(ColorUtil.wrapWithColorTag(name, Color.WHITE), "The local player is no longer available for export.",
            () -> billboards.captureExport(client.getLocalPlayer()));
    }

    private void exportEntry(String target, String unavailable, java.util.function.Supplier<ExportBatch> capture){
        client.getMenu().createMenuEntry(-1).setOption("Export sprite").setTarget(target)
            .setType(MenuAction.RUNELITE).onClick(ignored -> {
                if(!active) return;
                var batch = capture.get();
                if(batch == null) client.addChatMessage(ChatMessageType.GAMEMESSAGE, "2DScape", unavailable, null);
                else exporter.export(batch, this::getPluginDirectory);
            });
    }

    private static boolean isEquipmentTab(MenuEntry entry){
        var widget = entry == null ? null : entry.getWidget();
        if(widget == null) return false;
        int id = widget.getId();
        return id == InterfaceID.Toplevel.STONE4 || id == InterfaceID.ToplevelOsrsStretch.STONE4
            || id == InterfaceID.ToplevelPreEoc.STONE4;
    }

    @Subscribe public void onMenuOptionClicked(MenuOptionClicked event){
        if(!active) return;
        var entry = event.getMenuEntry();
        billboards.noteInteraction(entry, event.isItemOp());
    }

    @Subscribe public void onMenuOpened(MenuOpened event){
        if(!active) return;
        client.getMenu().setMenuEntries(java.util.Arrays.stream(event.getMenuEntries())
            .filter(entry -> !"Copy to clipboard".equals(entry.getOption())
                || !"2DScape".equals(ExportPaths.stripTags(entry.getTarget())))
            .toArray(MenuEntry[]::new));
    }

    @Subscribe public void onInteractingChanged(InteractingChanged event){
        if(!active || event.getSource() != client.getLocalPlayer()) return;

        billboards.interaction.onLocalPlayerInteractionChanged(event.getTarget(), client.getTickCount());
    }

    @Subscribe public void onNpcSpawned(NpcSpawned event){ onActorSpawned(event.getNpc()); }

    @Subscribe public void onPlayerSpawned(PlayerSpawned event){ onActorSpawned(event.getPlayer()); }

    private void onActorSpawned(Actor actor){
        if(active && client.getLocalPlayer() != null && client.getLocalPlayer().getInteracting() == actor)
            billboards.interaction.onLocalPlayerInteractionChanged(actor, client.getTickCount());
    }

    @Subscribe public void onNpcDespawned(NpcDespawned event){
        if(active) billboards.clearInteractionIfMatches(event.getNpc());
    }

    @Subscribe public void onWorldViewUnloaded(WorldViewUnloaded event){
        if(!active) return;
        var view = event.getWorldView();
        sceneVisibility.unload(view.getScene());
        billboards.unloadOcclusionWorldView(view);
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
        billboards.interaction.clearIfMatches(object);
        if(object instanceof GameObject || object instanceof DecorativeObject) retroModels.untrack(object);
        if(object instanceof GameObject) billboards.removeStaticScenery((GameObject) object);
        billboards.observeOcclusionTile(tile, object);
    }

    @Subscribe public void onPlayerDespawned(PlayerDespawned event){
        if(active) billboards.clearInteractionIfMatches(event.getPlayer());
    }

    @Subscribe public void onConfigChanged(ConfigChanged event){
        String group = event.getGroup();
        if("interfaceStyles".equals(group)) uiSprites.invalidate();
        if(net.runelite.client.plugins.inventorytags.InventoryTagsConfig.GROUP.equals(group)){
            if(active) clientThread.invoke(retroItems::clear);
            return;
        }
        if(highlights.isHighlightSetting(event)){
            whenStarted(() -> handleInteractHighlightSettings(event));
            return;
        }
        if(!CONFIG_GROUP.equals(group)) return;
        String key = event.getKey();
        if("showChangelogs".equals(key)){
            changelog.requestCheck();
            return;
        }
        if(key != null && HIGHLIGHT_KEYS.contains(key)) syncHighlights();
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
        configChanges.handle(group, key);
    }

    private void handleInteractHighlightSettings(ConfigChanged event){
        if(!highlights.isUserOverride(event)){
            highlights.settingsChanged(event);
            return;
        }

        highlights.optOut(event.getKey());
        configManager.setConfiguration(CONFIG_GROUP, OVERRIDE_INTERACT_HIGHLIGHT_KEY, false);
    }

    private void syncHighlights(){ whenStarted(() -> applyHighlights(false)); }

    private void applyHighlights(boolean profileChanged){
        boolean requested = active && !shouldSuspend() && config.useInteractionHighlight()
            && config.overrideInteractHighlightOutlines();
        highlights.synchronize(profileChanged, requested, config.applyToNpcs(), config.applyToPlayers(),
            config.applyToGroundItems(), config.applyToObjects());
    }

    private void whenStarted(Runnable action){
        long generation = lifecycleGeneration;
        Runnable guarded = () -> {
            if(started && lifecycleGeneration == generation) action.run();
        };
        if(client.isClientThread()) guarded.run();
        else clientThread.invoke(guarded);
    }

    @Override public boolean addEntity(Renderable entity, boolean drawingUi){
        return !active || callbacks.addEntity(entity, drawingUi);
    }

    @Subscribe public void onHitsplatApplied(HitsplatApplied event){
        if(!active) return;
        billboards.recordHitsplat(event.getActor(), event.getHitsplat());
    }

    @Override public boolean drawObject(Scene scene, TileObject object){
        if(!active) return true;

        Boolean staticDecision = billboards.drawStaticScenery(scene, object);
        if(staticDecision != null) return staticDecision;
        boolean draw = callbacks.drawObject(object);
        if(!draw) billboards.noteSuppressedTileObject(object);
        return draw;
    }

    private void ensureGroundItemsSeeded(WorldView view){
        Scene scene = view == null ? null : view.getScene();
        if(scene == itemScene) return;

        clearGroundItems();
        itemScene = scene;
        if(scene != null) billboards.seedGroundItems(view);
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
