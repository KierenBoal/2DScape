package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.features.LoginXpDropGuard;
import com.kierenboal.npcsnap.occlusion.BillboardSceneVisibility;
import com.kierenboal.npcsnap.features.SkillingActivityTracker;
import com.kierenboal.npcsnap.features.SkillingThoughtBubbleOverlay;
import com.kierenboal.npcsnap.export.BillboardExportBatch;
import com.kierenboal.npcsnap.export.BillboardExportPaths;
import com.kierenboal.npcsnap.export.BillboardPngExporter;
import com.kierenboal.npcsnap.export.BillboardObjectExportTarget;
import com.kierenboal.npcsnap.compatibility.InteractHighlightCompatibility;
import com.kierenboal.npcsnap.rendering.ScreenFade;
import com.kierenboal.npcsnap.targeting.BillboardHoverInteractionResolver;
import com.kierenboal.npcsnap.targeting.BillboardSceneDrawCallbacks;

import com.google.inject.Provides;
import java.util.HashSet;
import java.util.Set;
import java.awt.Color;
import javax.inject.Inject;
import javax.inject.Named;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.TileObject;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemQuantityChanged;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.PlayerDespawned;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WorldChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.gpu.GpuPlugin;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ColorUtil;

@Slf4j
@PluginDescriptor(
	name = "2DScape",
	description = "Janky RuneScape Classic inspired graphics",
	internalName = "2dscape"
)
public class NpcSnapPlugin extends Plugin
	implements RenderCallback
{
	private static final String CONFIG_GROUP = "npc-snap";
	private static final String RETRO_OVERHEADS_KEY = "useRetroOverheads";
	private static final String OVERRIDE_INTERACT_HIGHLIGHT_KEY = "overrideInteractHighlightOutlines";
	private static final int CHANGELOG_LOGIN_DELAY_TICKS = 20;
	private final LoginXpDropGuard loginXpDropGuard = new LoginXpDropGuard();
	private final RendererAvailabilityWarning rendererAvailabilityWarning = new RendererAvailabilityWarning();
	private final NpcSnapChangelog changelog = new NpcSnapChangelog();
	private boolean pendingSkillXpSeed;
	private Scene groundItemScene;
	private volatile BillboardSceneDrawCallbacks sceneDrawCallbacks;
	private NpcSnapConfigChangeHandler configChangeHandler;
	private final Set<String> exportMenuTargetsThisTick = new HashSet<>();
	private volatile boolean active;
	private volatile boolean started;
	private volatile long lifecycleGeneration;
	private Plugin gpuPlugin;
	private int changelogLoginTicksRemaining;

	@Inject
	private Client client;

	@Inject private net.runelite.client.eventbus.EventBus eventBus;
	@Inject private com.kierenboal.npcsnap.compatibility.RetroModelCompatibility modelCompatibility;
	@Inject private InteractHighlightCompatibility interactHighlightCompatibility;

	@Subscribe
	public void onPluginChanged(net.runelite.client.events.PluginChanged event)
	{
		if (event.getPlugin() == this && event.isLoaded())
		{
			runWhileStarted(() ->
			{
				reconcileSafetyStateOnClient();
				syncInteractHighlightOverrideOnClient();
			});
			if (active)
			{
				eventBus.post(modelCompatibility.request());
			}
		}
		else if (interactHighlightCompatibility.isInteractHighlightPlugin(event.getPlugin()))
		{
			syncInteractHighlightOverride();
		}
	}

	@Subscribe
	public void onPluginMessage(net.runelite.client.events.PluginMessage event)
	{
		if (active) clientThread.invoke(() -> { if (active && modelCompatibility.accept(event)) billboardOverlay.invalidateModelCompatibility(); });
	}

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	@Named("developerMode")
	private boolean developerMode;

	@Inject
	private BillboardSceneVisibility sceneVisibility;

	@Inject
	private NpcSnapConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ScreenFade screenFade;

	@Inject
	private NpcBillboardOverlay billboardOverlay;

	@Inject
	private SkillingThoughtBubbleOverlay skillingThoughtBubbleOverlay;

	@Inject
	private SkillingActivityTracker skillingActivityTracker;

	@Inject
	private NpcSnapDebug debug;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	@Inject
	private BillboardPngExporter billboardPngExporter;

	@Override
	protected void startUp()
	{
		billboardOverlay.startMaskWorker();
		migrateOcclusionQuality();
		migrateSpriteShadows();
		rendererAvailabilityWarning.reset();
		gpuPlugin = pluginManager.getPlugins().stream().filter(GpuPlugin.class::isInstance).findFirst().orElse(null);
		active = false;
		changelog.requestCheck();
		changelogLoginTicksRemaining = client.getGameState() == GameState.LOGGED_IN
			? CHANGELOG_LOGIN_DELAY_TICKS : 0;
		migrateLegacyRetroOverheadConfig();
		billboardPngExporter.start();
		lifecycleGeneration++;
		started = true;
		runWhileStarted(() ->
		{
			interactHighlightCompatibility.restoreStaleStash();
			reconcileSafetyStateOnClient();
		});
		log.debug("2DScape started");
	}

	private boolean shouldSuspendForSafety()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return false;
		}

		if (config.disableInWilderness()
			&& client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 1)
		{
			return true;
		}

		return config.disableInPvpWorlds()
			&& client.getWorldType() != null
			&& WorldType.isPvpWorld(client.getWorldType());
	}

	private void reconcileSafetyState()
	{
		runWhileStarted(this::reconcileSafetyStateOnClient);
	}

	private void reconcileSafetyStateOnClient()
	{
		boolean shouldBeActive = !shouldSuspendForSafety();
		if (active == shouldBeActive)
		{
			return;
		}

		if (shouldBeActive)
		{
			resumeAfterSafetySuspend();
		}
		else
		{
			suspendForSafety();
		}
	}

	private void resumeAfterSafetySuspend()
	{
		active = true;
		syncInteractHighlightOverride();
		rendererAvailabilityWarning.reset();
		billboardOverlay.setActive(true);
		skillingThoughtBubbleOverlay.setActive(true);
		pendingSkillXpSeed = client.getGameState() == GameState.LOGGED_IN;
		if (pendingSkillXpSeed)
		{
			loginXpDropGuard.onLoggedIn();
		}
		changelog.requestCheck();
		changelogLoginTicksRemaining = client.getGameState() == GameState.LOGGED_IN
			? CHANGELOG_LOGIN_DELAY_TICKS : 0;
		overlayManager.add(billboardOverlay);
		overlayManager.add(skillingThoughtBubbleOverlay);
		screenFade.observers().forEach(overlayManager::add);
		renderCallbackManager.register(this);
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			eventBus.post(modelCompatibility.request());
		}
	}

	private void suspendForSafety()
	{
		deactivateFeatures();
	}

	private void deactivateFeatures()
	{
		active = false;
		cleanupStep("Interaction Highlight compatibility", interactHighlightCompatibility::restore);
		exportMenuTargetsThisTick.clear();
		cleanupStep("model compatibility", () -> clientThread.invoke(modelCompatibility::clear));
		cleanupStep("static scenery", () -> clientThread.invoke(billboardOverlay::restoreStaticScenery));
		cleanupStep("billboard overlay activity", () -> billboardOverlay.setActive(false));
		cleanupStep("thought bubble overlay activity", () -> skillingThoughtBubbleOverlay.setActive(false));
		cleanupStep("scene visibility", sceneVisibility::stop);
		cleanupStep("render callback", () -> renderCallbackManager.unregister(this));
		cleanupStep("thought bubble overlay", () -> overlayManager.remove(skillingThoughtBubbleOverlay));
		cleanupStep("billboard overlay", () -> overlayManager.remove(billboardOverlay));
		cleanupStep("screen fade", () ->
		{
			screenFade.reset();
			screenFade.observers().forEach(overlayManager::remove);
		});
		cleanupStep("ground item state", this::clearGroundItemState);
		cleanupStep("tile object state", billboardOverlay::clearTileObjects);
		cleanupStep("billboard cache", billboardOverlay::clearBillboardCache);
		cleanupStep("texture cache", billboardOverlay::clearTextureCache);
		cleanupStep("interaction state", billboardOverlay::clearInteractionState);
		cleanupStep("skilling state", skillingActivityTracker::clear);
		cleanupStep("debug frame state", debug::clearFrameStates);
		sceneDrawCallbacks = null;
		pendingSkillXpSeed = false;
		loginXpDropGuard.onLoggedOut();
		changelogLoginTicksRemaining = 0;
		rendererAvailabilityWarning.reset();
	}

	private void migrateSpriteShadows()
	{
		SpriteShadowMigration.migrate(configManager);
	}

	private void migrateOcclusionQuality()
	{
		String value = configManager.getConfiguration(CONFIG_GROUP, "billboardOcclusionQuality");
		String replacement = com.kierenboal.npcsnap.occlusion.BillboardOcclusionQuality.replacementForSavedValue(value);
		if (replacement != null)
		{
			configManager.setConfiguration(CONFIG_GROUP, "billboardOcclusionQuality", replacement);
		}
	}

	private void migrateLegacyRetroOverheadConfig()
	{
		if (configManager.getConfiguration(CONFIG_GROUP, RETRO_OVERHEADS_KEY) != null)
		{
			return;
		}

		String legacyHpBar = configManager.getConfiguration(CONFIG_GROUP, "useRetroHpBar");
		String legacyHitsplats = configManager.getConfiguration(CONFIG_GROUP, "useRetroHitsplats");
		String legacyChatEffects = configManager.getConfiguration(CONFIG_GROUP, "useRetroChatEffects");
		if (legacyHpBar == null && legacyHitsplats == null && legacyChatEffects == null)
		{
			return;
		}

		boolean enabled = !isFalse(legacyHpBar) && !isFalse(legacyHitsplats) && !isFalse(legacyChatEffects);
		configManager.setConfiguration(CONFIG_GROUP, RETRO_OVERHEADS_KEY, enabled);
	}

	private static boolean isFalse(String value)
	{
		return "false".equalsIgnoreCase(value);
	}

	@Override
	protected void shutDown()
	{
		// Invalidate work queued by listeners before removing the render hooks.
		started = false;
		lifecycleGeneration++;
		deactivateFeatures();
		cleanupStep("occlusion worker", billboardOverlay::stopMaskWorker);
		cleanupStep("PNG exporter", billboardPngExporter::shutDown);
		log.debug("2DScape stopped");
	}

	private void cleanupStep(String name, Runnable cleanup)
	{
		try
		{
			cleanup.run();
		}
		catch (RuntimeException ex)
		{
			// A broken client-side object should not prevent later hooks from being removed.
			log.debug("2DScape cleanup step failed: " + name, ex);
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender beforeRender)
	{
		if (client.isClientThread())
		{
			reconcileSafetyState();
		}
		if (!active)
		{
			return;
		}

		sceneVisibility.beginFrame();
		debug.clearFrameStates();
		billboardOverlay.beginFrame();
		ensureSceneDrawCallbacks().beginFrame();

		if (client.getGameState() != GameState.LOGGED_IN)
		{
			screenFade.reset();
			modelCompatibility.beginFrame(null);
			return;
		}

		screenFade.beginFrame();
		WorldView worldView = client.getTopLevelWorldView();
		modelCompatibility.beginFrame(worldView == null ? null : worldView.getScene());
		billboardOverlay.prepareStaticScenery(gpuPlugin != null && pluginManager.isPluginActive(gpuPlugin), worldView);
		ensureGroundItemsSeeded(worldView);
		if (worldView == null)
		{
			return;
		}

		billboardOverlay.prepareFrame(worldView);
	}

	@Provides
	NpcSnapConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(NpcSnapConfig.class);
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned itemSpawned)
	{
		if (!active) return;
		billboardOverlay.trackGroundItem(itemSpawned.getItem(), itemSpawned.getTile());
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned itemDespawned)
	{
		if (!active) return;
		billboardOverlay.untrackGroundItem(itemDespawned.getItem());
	}

	@Subscribe
	public void onItemQuantityChanged(ItemQuantityChanged itemQuantityChanged)
	{
		if (!active) return;
		billboardOverlay.trackGroundItem(itemQuantityChanged.getItem(), itemQuantityChanged.getTile());
	}

	@Subscribe
	public void onStatChanged(StatChanged statChanged)
	{
		if (!active) return;
		if (loginXpDropGuard.shouldIgnore(statChanged, client.getGameState(), skillingActivityTracker))
		{
			skillingActivityTracker.seedXp(statChanged.getSkill(), statChanged.getXp());
			return;
		}

		long timeoutMillis = Math.max(1, config.skillingTimeoutSeconds()) * 1000L;
		skillingActivityTracker.recordXp(statChanged.getSkill(), statChanged.getXp(), System.currentTimeMillis(), timeoutMillis);
	}

	@Subscribe
	public void onGameTick(GameTick gameTick)
	{
		reconcileSafetyState();
		if (!active)
		{
			return;
		}

		boolean loggedIn = client.getGameState() == GameState.LOGGED_IN;
		if (loggedIn && changelogLoginTicksRemaining > 0)
		{
			changelogLoginTicksRemaining--;
		}
		if (!loggedIn || changelogLoginTicksRemaining == 0)
		{
			changelog.check(loggedIn, developerMode,
				() -> configManager.getConfiguration(CONFIG_GROUP, NpcSnapChangelog.LAST_SEEN_VERSION_KEY),
				message -> client.addChatMessage(net.runelite.api.ChatMessageType.GAMEMESSAGE,
					ColorUtil.wrapWithColorTag("2DScape", Color.RED), ColorUtil.wrapWithColorTag(message, Color.RED), null),
				version -> configManager.setConfiguration(CONFIG_GROUP, NpcSnapChangelog.LAST_SEEN_VERSION_KEY, version));
		}
		loginXpDropGuard.advanceTick();
		if (rendererAvailabilityWarning.shouldWarn(
			client.getGameState() == GameState.LOGGED_IN,
			client.getDrawCallbacks() != null))
		{
			client.addChatMessage(net.runelite.api.ChatMessageType.GAMEMESSAGE, "2DScape",
				"ERROR: Enable RuneLite's GPU plugin or 117 HD. 2DScape needs a GPU renderer to hide the original 3D models.", null);
		}
		billboardOverlay.clearStaleInteraction();
		if (!pendingSkillXpSeed || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		seedCurrentSkillXp();
		pendingSkillXpSeed = false;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		screenFade.reset();
		clearGroundItemState();
		if (gameStateChanged.getGameState() == GameState.LOGGED_IN)
		{
			changelog.requestCheck();
			changelogLoginTicksRemaining = CHANGELOG_LOGIN_DELAY_TICKS;
			skillingActivityTracker.clear();
			pendingSkillXpSeed = true;
			loginXpDropGuard.onLoggedIn();
			billboardOverlay.clearTextureCache();
		}
		else
		{
			modelCompatibility.resetScene(null);
			changelogLoginTicksRemaining = 0;
			skillingActivityTracker.clear();
			pendingSkillXpSeed = false;
			loginXpDropGuard.onLoggedOut();
			billboardOverlay.clearInteractionState();
		}
		reconcileSafetyState();
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged varbitChanged)
	{
		if (varbitChanged.getVarbitId() == VarbitID.INSIDE_WILDERNESS)
		{
			reconcileSafetyState();
		}
		if (active)
		{
			billboardOverlay.invalidateSceneryTransforms();
		}
	}

	@Subscribe
	public void onWorldChanged(WorldChanged worldChanged)
	{
		screenFade.reset();
		reconcileSafetyState();
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged profileChanged)
	{
		migrateOcclusionQuality();
		migrateSpriteShadows();
		changelog.requestCheck();
		runWhileStarted(() ->
		{
			interactHighlightCompatibility.onProfileChanged(
				active && !shouldSuspendForSafety() && config.useInteractionHighlight() && config.overrideInteractHighlightOutlines(),
				config.applyToNpcs(), config.applyToPlayers(), config.applyToGroundItems(), config.applyToObjects());
			reconcileSafetyStateOnClient();
		});
	}

	@Subscribe
	public void onClientTick(ClientTick clientTick)
	{
		exportMenuTargetsThisTick.clear();
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!active || !config.enableShiftRightClickExportPng())
		{
			return;
		}

		MenuEntry source = event.getMenuEntry();
		if (!client.isKeyPressed(KeyCode.KC_SHIFT))
		{
			return;
		}
		if (isEquipmentTab(source))
		{
			addLocalPlayerExportMenuEntry();
			return;
		}
		if (!isExportableMenuEntry(source))
		{
			return;
		}

		String key = exportMenuKey(source);
		if (!exportMenuTargetsThisTick.add(key))
		{
			return;
		}
		BillboardObjectExportTarget objectTarget = source.getActor() == null
			&& !BillboardHoverInteractionResolver.isGroundItemAction(source.getType())
			? BillboardObjectExportTarget.snapshot(client, source) : null;
		client.getMenu().createMenuEntry(-1)
			.setOption("Export sprite")
			.setTarget(source.getTarget())
			.setType(MenuAction.RUNELITE)
			.onClick(ignored -> exportBillboard(source, objectTarget));
	}

	private void addLocalPlayerExportMenuEntry()
	{
		Player player = client.getLocalPlayer();
		if (player == null || !exportMenuTargetsThisTick.add("local-player-equipment"))
		{
			return;
		}
		String target = ColorUtil.wrapWithColorTag(
			BillboardExportPaths.sanitizeName(player.getName(), "Player").replace('_', ' '),
			Color.WHITE);
		client.getMenu().createMenuEntry(-1)
			.setOption("Export sprite")
			.setTarget(target)
			.setType(MenuAction.RUNELITE)
			.onClick(ignored -> exportLocalPlayer());
	}

	private void exportLocalPlayer()
	{
		if (!active) return;
		BillboardExportBatch batch = billboardOverlay.captureExport(client.getLocalPlayer());
		if (batch == null)
		{
			client.addChatMessage(net.runelite.api.ChatMessageType.GAMEMESSAGE, "2DScape",
				"The local player is no longer available for export.", null);
			return;
		}
		billboardPngExporter.export(batch, this::getPluginDirectory);
	}

	private static boolean isEquipmentTab(MenuEntry entry)
	{
		if (entry == null || entry.getWidget() == null)
		{
			return false;
		}
		int widgetId = entry.getWidget().getId();
		return widgetId == InterfaceID.Toplevel.STONE4
			|| widgetId == InterfaceID.ToplevelOsrsStretch.STONE4
			|| widgetId == InterfaceID.ToplevelPreEoc.STONE4;
	}

	private static String exportMenuKey(MenuEntry entry)
	{
		if (entry.getActor() != null)
		{
			return "actor:" + System.identityHashCode(entry.getActor());
		}
		return entry.getWorldViewId() + ":" + entry.getIdentifier() + ":" + entry.getParam0() + ":" + entry.getParam1()
			+ ":" + (BillboardHoverInteractionResolver.isGroundItemAction(entry.getType()) ? "item" : "object");
	}

	private void exportBillboard(MenuEntry source, BillboardObjectExportTarget objectTarget)
	{
		if (!active) return;
		BillboardExportBatch batch = objectTarget != null
			? billboardOverlay.captureExport(objectTarget) : billboardOverlay.captureExport(source);
		if (batch == null)
		{
			client.addChatMessage(net.runelite.api.ChatMessageType.GAMEMESSAGE, "2DScape",
				"That render target is no longer available for export.", null);
			return;
		}
		billboardPngExporter.export(batch, this::getPluginDirectory);
	}

	private static boolean isExportableMenuEntry(MenuEntry entry)
	{
		if (entry == null)
		{
			return false;
		}
		if (entry.getActor() != null || BillboardHoverInteractionResolver.isGroundItemAction(entry.getType()))
		{
			return true;
		}
		return BillboardHoverInteractionResolver.isObjectAction(entry.getType())
			|| entry.getType() == MenuAction.EXAMINE_OBJECT;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked menuOptionClicked)
	{
		if (!active) return;
		MenuEntry entry = menuOptionClicked.getMenuEntry();
		billboardOverlay.noteInteraction(entry, menuOptionClicked.isItemOp());
	}

	@Subscribe
	public void onMenuOpened(MenuOpened menuOpened)
	{
		if (!active) return;
		client.getMenu().setMenuEntries(java.util.Arrays.stream(menuOpened.getMenuEntries())
			.filter(entry -> !"Copy to clipboard".equals(entry.getOption())
				|| !"2DScape".equals(BillboardExportPaths.stripTags(entry.getTarget())))
			.toArray(MenuEntry[]::new));
	}

	@Subscribe
	public void onInteractingChanged(InteractingChanged interactingChanged)
	{
		if (!active || interactingChanged.getSource() != client.getLocalPlayer())
		{
			return;
		}

		billboardOverlay.onLocalPlayerInteractionChanged(interactingChanged.getTarget(), client.getTickCount());
	}

	@Subscribe
	public void onNpcSpawned(net.runelite.api.events.NpcSpawned event)
	{
		onActorSpawned(event.getNpc());
	}

	@Subscribe
	public void onPlayerSpawned(net.runelite.api.events.PlayerSpawned event)
	{
		onActorSpawned(event.getPlayer());
	}

	private void onActorSpawned(net.runelite.api.Actor actor)
	{
		if (active && client.getLocalPlayer() != null && client.getLocalPlayer().getInteracting() == actor)
			billboardOverlay.onLocalPlayerInteractionChanged(actor, client.getTickCount());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned npcDespawned)
	{
		if (!active) return;
		billboardOverlay.clearInteractionIfMatches(npcDespawned.getNpc());
	}

	@Subscribe
	public void onWorldViewUnloaded(net.runelite.api.events.WorldViewUnloaded event)
	{
		if (!active) return;
		sceneVisibility.unload(event.getWorldView().getScene());
		billboardOverlay.unloadOcclusionWorldView(event.getWorldView());
	}

	@Subscribe
	public void onGameObjectSpawned(net.runelite.api.events.GameObjectSpawned event)
	{
		if (!active) return;
        modelCompatibility.track(event.getGameObject());
		billboardOverlay.addStaticScenery(event.getGameObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(net.runelite.api.events.GameObjectDespawned event)
	{
		if (!active) return;
		billboardOverlay.clearObjectInteraction(event.getGameObject());
        modelCompatibility.untrack(event.getGameObject());
		billboardOverlay.removeStaticScenery(event.getGameObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getGameObject());
	}

	@Subscribe
	public void onGroundObjectSpawned(net.runelite.api.events.GroundObjectSpawned event)
	{
		if (!active) return;
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getGroundObject());
	}

	@Subscribe
	public void onGroundObjectDespawned(net.runelite.api.events.GroundObjectDespawned event)
	{
		if (!active) return;
		billboardOverlay.clearObjectInteraction(event.getGroundObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getGroundObject());
	}

	@Subscribe
	public void onWallObjectSpawned(net.runelite.api.events.WallObjectSpawned event)
	{
		if (!active) return;
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getWallObject());
	}

	@Subscribe
	public void onWallObjectDespawned(net.runelite.api.events.WallObjectDespawned event)
	{
		if (!active) return;
		billboardOverlay.clearObjectInteraction(event.getWallObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getWallObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(net.runelite.api.events.DecorativeObjectSpawned event)
	{
		if (!active) return;
        modelCompatibility.track(event.getDecorativeObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(net.runelite.api.events.DecorativeObjectDespawned event)
	{
		if (!active) return;
		billboardOverlay.clearObjectInteraction(event.getDecorativeObject());
        modelCompatibility.untrack(event.getDecorativeObject());
		billboardOverlay.observeOcclusionTile(event.getTile(), event.getDecorativeObject());
	}


	@Subscribe
	public void onPlayerDespawned(PlayerDespawned playerDespawned)
	{
		if (!active) return;
		billboardOverlay.clearInteractionIfMatches(playerDespawned.getPlayer());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged configChanged)
	{
		if (interactHighlightCompatibility.isHighlightSetting(configChanged))
		{
			runWhileStarted(() -> handleInteractHighlightSettings(configChanged));
			return;
		}
		if (CONFIG_GROUP.equals(configChanged.getGroup())
			&& (OVERRIDE_INTERACT_HIGHLIGHT_KEY.equals(configChanged.getKey())
				|| "applyToNpcs".equals(configChanged.getKey())
				|| "applyToPlayers".equals(configChanged.getKey())
				|| "applyToGroundItems".equals(configChanged.getKey())
				|| "applyToObjects".equals(configChanged.getKey())
				|| "useInteractionHighlight".equals(configChanged.getKey())))
		{
			syncInteractHighlightOverride();
		}
		if (CONFIG_GROUP.equals(configChanged.getGroup())
			&& ("disableInWilderness".equals(configChanged.getKey())
				|| "disableInPvpWorlds".equals(configChanged.getKey())))
		{
			reconcileSafetyState();
			return;
		}
		if (!active) return;

		if (CONFIG_GROUP.equals(configChanged.getGroup()) && "enableSkillingBubbles".equals(configChanged.getKey()) && !config.enableSkillingBubbles())
		{
			skillingActivityTracker.clear();
			pendingSkillXpSeed = true;
		}
		if (CONFIG_GROUP.equals(configChanged.getGroup()) && "billboardOcclusionQuality".equals(configChanged.getKey()))
		{
			migrateOcclusionQuality();
		}
		ensureConfigChangeHandler().handle(configChanged.getGroup(), configChanged.getKey());
	}

	private void handleInteractHighlightSettings(ConfigChanged event)
	{
		if (!interactHighlightCompatibility.isUserOverride(event))
		{
			interactHighlightCompatibility.settingsChanged(event);
			return;
		}

		interactHighlightCompatibility.optOut(event.getKey());
		configManager.setConfiguration(CONFIG_GROUP, OVERRIDE_INTERACT_HIGHLIGHT_KEY, false);
	}

	private void syncInteractHighlightOverride()
	{
		runWhileStarted(this::syncInteractHighlightOverrideOnClient);
	}

	private void syncInteractHighlightOverrideOnClient()
	{
		interactHighlightCompatibility.synchronize(
			active && !shouldSuspendForSafety() && config.useInteractionHighlight() && config.overrideInteractHighlightOutlines(),
			config.applyToNpcs(),
			config.applyToPlayers(),
			config.applyToGroundItems(),
			config.applyToObjects());
	}

	private void runWhileStarted(Runnable action)
	{
		long generation = lifecycleGeneration;
		Runnable guarded = () ->
		{
			if (started && lifecycleGeneration == generation)
			{
				action.run();
			}
		};
		if (client.isClientThread())
		{
			guarded.run();
		}
		else
		{
			clientThread.invoke(guarded);
		}
	}

	private NpcSnapConfigChangeHandler ensureConfigChangeHandler()
	{
		if (configChangeHandler == null)
		{
			configChangeHandler = new NpcSnapConfigChangeHandler(
				billboardOverlay::clearBillboardCache);
		}
		return configChangeHandler;
	}

	@Override
	public boolean addEntity(Renderable renderable, boolean drawingUi)
	{
		if (!active)
		{
			return true;
		}

		return ensureSceneDrawCallbacks().addEntity(renderable, drawingUi);
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied hitsplatApplied)
	{
		if (!active) return;
		billboardOverlay.recordHitsplat(hitsplatApplied.getActor(), hitsplatApplied.getHitsplat());
	}

	@Override
	public boolean drawObject(Scene scene, TileObject tileObject)
	{
		if (!active)
		{
			return true;
		}

		Boolean staticDecision = billboardOverlay.drawStaticScenery(scene, tileObject);
		if (staticDecision != null)
		{
			return staticDecision;
		}
		boolean draw = ensureSceneDrawCallbacks().drawObject(tileObject);
		if (!draw)
		{
			billboardOverlay.noteSuppressedTileObject(tileObject);
		}
		return draw;
	}

	private BillboardSceneDrawCallbacks ensureSceneDrawCallbacks()
	{
		if (sceneDrawCallbacks == null)
		{
			sceneDrawCallbacks = new BillboardSceneDrawCallbacks(config, new BillboardSceneDrawCallbacks.OverlayAccess()
			{
				@Override
				public void noteSceneRenderable(Renderable renderable)
				{
					billboardOverlay.noteSceneRenderable(renderable);
				}

				@Override
				public void noteSceneActorDraw(Actor actor)
				{
					billboardOverlay.noteSceneActorDraw(actor);
				}

				@Override
				public void observeTileObject(TileObject tileObject)
				{
					billboardOverlay.observeTileObject(tileObject);
				}

				@Override
				public boolean shouldHideRenderable(Renderable renderable)
				{
					return billboardOverlay.shouldHideRenderable(renderable);
				}

				@Override
				public boolean shouldHideActor2d(Renderable renderable)
				{
					return billboardOverlay.shouldHideActor2d(renderable);
				}

				@Override
				public boolean shouldHideTileObject(TileObject tileObject)
				{
					return billboardOverlay.shouldHideTileObject(tileObject);
				}
			});
		}
		return sceneDrawCallbacks;
	}

	private void ensureGroundItemsSeeded(WorldView worldView)
	{
		Scene scene = worldView == null ? null : worldView.getScene();
		if (scene == groundItemScene)
		{
			return;
		}

		clearGroundItemState();
		groundItemScene = scene;
		if (scene == null)
		{
			return;
		}

		billboardOverlay.seedGroundItems(worldView);
	}

	private void clearGroundItemState()
	{
		try
		{
			billboardOverlay.clearGroundItems();
		}
		finally
		{
			groundItemScene = null;
		}
	}

	private void seedCurrentSkillXp()
	{
		for (net.runelite.api.Skill skill : skillingActivityTracker.getTrackedSkills())
		{
			skillingActivityTracker.seedXp(skill, client.getSkillExperience(skill));
		}
	}

}
