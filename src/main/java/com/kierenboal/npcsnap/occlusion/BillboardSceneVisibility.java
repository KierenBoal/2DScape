package com.kierenboal.npcsnap.occlusion;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.Map;
import java.util.Collections;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.experimental.Delegate;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GameObject;
import net.runelite.api.Projection;
import net.runelite.api.Scene;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.callback.ClientThread;

/** Reads the same floor range and roof groups that the renderer receives. */
@Singleton
public final class BillboardSceneVisibility
{
	private final Supplier<DrawCallbacks> callbackReader;
	private final Consumer<DrawCallbacks> callbackWriter;
	private final Supplier<GameState> gameStateReader;
	private final Consumer<BooleanSupplier> clientThreadInvoker;
	private final Map<Scene, Snapshot> snapshots = Collections.synchronizedMap(new IdentityHashMap<>());
	@Inject private com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
	// Guarded by snapshots so a renderer callback sees whole frame transitions.
	private final Map<Scene, Snapshot> previousSnapshots = new IdentityHashMap<>();
	private Observer observer;
	private boolean enabled;

	@Inject
	public BillboardSceneVisibility(Client client, ClientThread clientThread)
	{
		this(client::getDrawCallbacks, client::setDrawCallbacks, client::getGameState, clientThread::invoke);
	}

	BillboardSceneVisibility(Supplier<DrawCallbacks> reader, Consumer<DrawCallbacks> writer)
	{
		this(reader, writer, () -> GameState.LOGGED_IN, task -> task.getAsBoolean());
	}

	BillboardSceneVisibility(
		Supplier<DrawCallbacks> reader,
		Consumer<DrawCallbacks> writer,
		Supplier<GameState> gameStateReader,
		Consumer<BooleanSupplier> clientThreadInvoker)
	{
		this.callbackReader = reader;
		this.callbackWriter = writer;
		this.gameStateReader = gameStateReader;
		this.clientThreadInvoker = clientThreadInvoker;
	}

	public void beginFrame()
	{
		enabled = true;
		synchronized (snapshots)
		{
			previousSnapshots.clear();
			previousSnapshots.putAll(snapshots);
			snapshots.clear();
		}
		DrawCallbacks active = callbackReader.get();
		if (observer != null && contains(active, observer))
		{
			return;
		}
		for (int depth = 0; depth < 8 && active != null; depth++, active = next(active))
		{
			if (active instanceof BillboardSceneVisibility.Observer) { observer = (Observer) active; return; }
		}
		active = callbackReader.get();
		observer = null;
		// 117 HD and GPU replace their callbacks while loading a scene. Changing
		// them again during LOADING can make the renderer load the scene twice.
		if (active == null || gameStateReader.get() != GameState.LOGGED_IN)
		{
			return;
		}
		Observer installedObserver = new Observer(active);
		callbackWriter.accept(installedObserver);
		observer = installedObserver;
	}

    public boolean isObjectVisible(TileObject object)
    {
        WorldView view = object.getWorldView();
        if (!enabled || view == null || view.getScene() == null) return false;
        Scene scene = view.getScene();
        Snapshot state;
        synchronized (snapshots)
        {
            state = snapshots.get(scene);
            if (state == null) state = previousSnapshots.get(scene);
        }
        if (state == null) return false;
        int offset = view.isTopLevel() ? (net.runelite.api.Constants.EXTENDED_SCENE_SIZE - net.runelite.api.Constants.SCENE_SIZE) / 2 : 0;
        int x = (object.getX() >> net.runelite.api.Perspective.LOCAL_COORD_BITS) + offset;
        int y = (object.getY() >> net.runelite.api.Perspective.LOCAL_COORD_BITS) + offset;
        int plane = object.getPlane();
        int[][][] roofs = scene.getRoofs();
        int roof = roofs != null && plane >= 0 && plane < roofs.length && x >= 0 && x < roofs[plane].length
            && y >= 0 && y < roofs[plane][x].length ? roofs[plane][x][y] : 0;
        return state.visible(plane, roof);
    }

	public void stop()
	{
		clientThreadInvoker.accept(this::stopNow);
	}

	public void unload(Scene scene)
	{
		synchronized (snapshots)
		{
			snapshots.remove(scene);
			previousSnapshots.remove(scene);
		}
	}

	private boolean stopNow()
	{
		enabled = false;
		synchronized (snapshots)
		{
			previousSnapshots.clear();
			snapshots.clear();
		}
		Observer installedObserver = observer;
		if (installedObserver == null || callbackReader.get() != installedObserver)
		{
			observer = null;
			return true;
		}
		if (gameStateReader.get() == GameState.LOADING)
		{
			return false;
		}
		callbackWriter.accept(installedObserver.delegate);
		observer = null;
		return true;
	}

	Snapshot snapshot(Scene scene)
	{
		return enabled && observer != null && contains(callbackReader.get(), observer) ? snapshots.get(scene) : null;
	}

	public static DrawCallbacks renderer(DrawCallbacks callbacks)
	{
		for (int i = 0; i < 8; i++)
        {
            DrawCallbacks next = next(callbacks);
            if (next == null) break;
            callbacks = next;
        }
        return callbacks;
	}

	String describe(Scene scene)
	{
		Snapshot snapshot = snapshot(scene);
		if (snapshot != null) return "min=" + snapshot.minLevel + ":current=" + snapshot.level
			+ ":max=" + snapshot.maxLevel + ":hiddenRoofIds=" + snapshot.hiddenRoofIds;
		if (!enabled) return "unavailable:stopped";
		DrawCallbacks active = callbackReader.get();
		if (active == null) return "unavailable:no-renderer-callbacks";
		if (observer != null && active != observer) return "unavailable:callback-replaced";
		if (observer == null) return "unavailable:observer-not-installed:" + gameStateReader.get();
		return "unavailable:no-scene-callback";
	}

	private void capture(Scene scene, Projection projection, int minLevel, int level, int maxLevel, Set<Integer> hidden)
	{
		if (enabled)
		{
			snapshots.put(scene, new Snapshot(projection, minLevel, level, maxLevel, hidden));
		}
	}

	static final class Snapshot
	{
		volatile boolean zbufRenderer;
		final Map<Renderable, SceneryModelSnapshot> drawnModels = Collections.synchronizedMap(new IdentityHashMap<>());
		final Projection projection;
		final int minLevel;
		final int level;
		final int maxLevel;
		final Set<Integer> hiddenRoofIds;

		Snapshot(int minLevel, int level, int maxLevel, Set<Integer> hidden)
		{
			this(null, minLevel, level, maxLevel, hidden);
		}

		Snapshot(Projection projection, int minLevel, int level, int maxLevel, Set<Integer> hidden)
		{
			this.projection = SceneProjectionSnapshot.copy(projection);
			this.minLevel = minLevel;
			this.level = level;
			this.maxLevel = maxLevel;
			this.hiddenRoofIds = hidden == null ? new HashSet<>() : new HashSet<>(hidden);
		}

		boolean visible(int drawLevel, int roofId)
		{
			return drawLevel >= minLevel && drawLevel <= maxLevel
				&& (drawLevel <= level || roofId <= 0 || !hiddenRoofIds.contains(roofId));
		}
	}

	// Lombok emits ordinary forwarding methods for the complete installed API,
	// including overloaded/default methods. No reflection or renderer replacement.
	private static DrawCallbacks next(DrawCallbacks callbacks)
    {
        if (callbacks == null || !(callbacks instanceof Supplier)) return null;
        String name = callbacks.getClass().getName();
        if (!Set.of("com.kierenboal.npcsnap.occlusion.BillboardSceneVisibility$Observer",
            "com.retronpcswapper.RetroDrawCallbacks", "com.customnpcmodels.CustomDrawCallbacks",
            "com.customservants.ServantDrawCallbacks").contains(name)) return null;
        Object next = ((Supplier<?>) callbacks).get();
        return next instanceof DrawCallbacks && next != callbacks ? (DrawCallbacks) next : null;
    }

    private static boolean contains(DrawCallbacks top, DrawCallbacks target)
    {
        for (int i = 0; i < 8 && top != null; i++, top = next(top)) if (top == target) return true;
        return false;
    }

    private final class Observer implements DrawCallbacks, Supplier<DrawCallbacks>
	{
		@Delegate(excludes = SceneStart.class)
		private final DrawCallbacks delegate;

		public DrawCallbacks get() { return delegate; }

		private Observer(DrawCallbacks delegate)
		{
			this.delegate = delegate;
		}

		@Override
		public void drawPass(Projection projection, Scene scene, int pass)
		{
			Snapshot snapshot = snapshots.get(scene);
			if (snapshot != null) snapshot.zbufRenderer = true;
			delegate.drawPass(projection, scene, pass);
		}

		private void recordModel(Scene scene, TileObject object, Renderable renderable, Model model)
		{
			// Preserve detail tracking for rework, while avoiding boat facility/sail
			// bookkeeping in the currently enabled hull-only occlusion mode.
			if (scene.getWorldViewId() != WorldView.TOPLEVEL && object != null
				&& !BoatOcclusionFilter.shouldCollect(object.getId())) return;
			Snapshot snapshot = snapshots.get(scene);
			if (snapshot != null && renderable != null && model != null)
			{
				snapshot.zbufRenderer = true;
				// Static models retain their persistent geometry cache. Actors/effects
				// never become scenery occluders, so do not copy their animation pools.
				if (renderable instanceof Model || renderable instanceof net.runelite.api.Actor
					|| renderable instanceof net.runelite.api.ActorSpotAnim || renderable instanceof net.runelite.api.GraphicsObject
					|| renderable instanceof net.runelite.api.Projectile || renderable instanceof net.runelite.api.TileItem) return;
				Snapshot previous;
				synchronized (snapshots)
				{
					previous = previousSnapshots.get(scene);
				}
				SceneryModelSnapshot priorModel = previous == null ? null : previous.drawnModels.get(renderable);
				snapshot.drawnModels.put(renderable, SceneryModelSnapshot.capture(model, priorModel));
			}
		}

		@Override
		public void drawDynamic(Projection projection, Scene scene, TileObject object, Renderable renderable,
			Model model, int orientation, int x, int y, int z)
		{
			recordModel(scene, object, renderable, model);
			delegate.drawDynamic(projection, scene, object, renderable, model, orientation, x, y, z);
		}

		@Override
		public void drawDynamic(int renderThreadId, Projection projection, Scene scene, TileObject object, Renderable renderable,
			Model model, int orientation, int x, int y, int z)
		{
			recordModel(scene, object, renderable, model);
			delegate.drawDynamic(renderThreadId, projection, scene, object, renderable, model, orientation, x, y, z);
		}

		@Override
		public void drawTemp(Projection projection, Scene scene, GameObject object, Model model,
			int orientation, int x, int y, int z)
		{
			if (enabled && compatibility != null && compatibility.hidden(scene, object, model)) return;
			// Animated locs also use this path. getModelZbuf() cannot reproduce
			// their animated pose later when the overlay gathers occluders.
			recordModel(scene, object, object != null ? object.getRenderable() : null, model);
			delegate.drawTemp(projection, scene, object, model, orientation, x, y, z);
		}

		@Override
		public void preSceneDraw(Scene scene, Projection projection,
			float x, float y, float z, float pitch, float yaw,
			int minLevel, int level, int maxLevel, Set<Integer> hidden)
		{
			delegate.preSceneDraw(scene, projection, x, y, z, pitch, yaw, minLevel, level, maxLevel, hidden);
			capture(scene, projection, minLevel, level, maxLevel, hidden);
		}

		@Override
		@SuppressWarnings("deprecation")
		public void preSceneDraw(Scene scene,
			float x, float y, float z, float pitch, float yaw,
			int minLevel, int level, int maxLevel, Set<Integer> hidden)
		{
			delegate.preSceneDraw(scene, x, y, z, pitch, yaw, minLevel, level, maxLevel, hidden);
			capture(scene, null, minLevel, level, maxLevel, hidden);
		}
	}

	private interface SceneStart
	{
		void drawPass(Projection projection, Scene scene, int pass);
		void drawDynamic(Projection projection, Scene scene, TileObject object, Renderable renderable,
			Model model, int orientation, int x, int y, int z);
		void drawDynamic(int renderThreadId, Projection projection, Scene scene, TileObject object, Renderable renderable,
			Model model, int orientation, int x, int y, int z);
		void drawTemp(Projection projection, Scene scene, GameObject object, Model model, int orientation, int x, int y, int z);
		void preSceneDraw(Scene scene, Projection projection, float x, float y, float z, float pitch, float yaw,
			int minLevel, int level, int maxLevel, Set<Integer> hidden);
		void preSceneDraw(Scene scene, float x, float y, float z, float pitch, float yaw,
			int minLevel, int level, int maxLevel, Set<Integer> hidden);
	}
}
