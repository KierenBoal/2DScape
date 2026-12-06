package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.IdentitySets;
import com.kierenboal.npcsnap.BillboardConstants;
import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.BillboardColorUtils;
import com.kierenboal.npcsnap.rendering.BillboardDepthCalculator;
import com.kierenboal.npcsnap.rendering.BillboardTextureResolver;
import com.kierenboal.npcsnap.rendering.TextureSample;
import com.kierenboal.npcsnap.rendering.TextureUvs;
import com.kierenboal.npcsnap.targeting.ObjectRenderablePart;
import com.kierenboal.npcsnap.targeting.ObservedTileObject;
import com.kierenboal.npcsnap.targeting.ObservedTileObjectBuilder;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.TextureProvider;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.WorldEntity;
import com.kierenboal.npcsnap.targeting.BillboardWorldViewVisibility;
import net.runelite.api.coords.LocalPoint;
import org.slf4j.Logger;

import static com.kierenboal.npcsnap.rendering.BillboardDepthCalculator.INVALID_CAMERA_POINT;
import static com.kierenboal.npcsnap.rendering.BillboardDepthCalculator.screenX;
import static com.kierenboal.npcsnap.rendering.BillboardDepthCalculator.screenY;

@RequiredArgsConstructor
public final class BillboardWorldOcclusionCollector
{
	private static final float TERRAIN_OCCLUSION_DEPTH_BIAS = BillboardConstants.LOCAL_TILE_SIZE * 2.0f;
	private static final double CAMERA_INSIDE_EPSILON = 1.0d;
	private static final int DEBUG_OCCLUSION_SAMPLE_LIMIT = 8;
	private static final int MAX_SCENERY_OBSERVATIONS = 4096;
	private static final int MAX_MODEL_GEOMETRY_CACHE_SIZE = 4096;
	private static final int MAX_FALLBACK_SHAPE_CACHE_SIZE = 4096;
	private static final int MAX_REUSABLE_TRIANGLES = 16_384;
	private static final int MAX_REUSABLE_TILE_CANDIDATES = 4096;
	private static final int NO_MODEL_BOUNDS = -1;
	private static final int OUTSIDE_INTEREST = -2;
	// RuneLite's scene rasterizer sentinel; this is a color value, not a game ID.
	private static final int HIDDEN_TILE_COLOR = 12345678;
	private static final String[] TERRAIN_OCCLUDER_SOURCES =
		{"terrain plane=0", "terrain plane=1", "terrain plane=2", "terrain plane=3"};

	public com.kierenboal.npcsnap.compatibility.RetroModelCompatibility compatibility;
	private final Client client;
	private final NpcSnapConfig config;
	private final BillboardDepthCalculator depthCalculator;
	private final Logger log;
	private final BillboardSceneVisibility sceneVisibility;
	private final BillboardTextureResolver textureResolver;
	private final Map<Integer, TextureSample> frameTextures = new HashMap<>();
	private final SceneryFaceColors sceneryFaceColors = new SceneryFaceColors();
	private final List<BillboardOcclusionMask.Occluder> worldOccluders = new ArrayList<>();
	private final ArrayList<BillboardOcclusionMask.Occluder> trianglePool = new ArrayList<>();
	private int usedTriangles;
	private final BillboardOcclusionRegions interest = new BillboardOcclusionRegions();
	private final BillboardTileVisits tileVisits = new BillboardTileVisits();
	private final Set<TileObject> visitedObjects = IdentitySets.create();
	private final IdentityHashMap<Tile, TileCandidate> tileCandidatesByTile = new IdentityHashMap<>();
	private final List<TileCandidate> tileCandidates = new ArrayList<>();
	private final List<TileCandidate> tileCandidatePool = new ArrayList<>();
	private final TileCandidate nestedCandidate = new TileCandidate();
	private final IdentityHashMap<TileObject, ObservedTileObject> sceneryObservations = new IdentityHashMap<>();
	private final IdentityHashMap<Tile, TerrainGeometry> terrainGeometryCache = new IdentityHashMap<>();
	private Model lastStaticModel;
	private ModelGeometry lastStaticGeometry;
	private final IdentityHashMap<Model, ModelGeometry> modelGeometryCache = new IdentityHashMap<>();
	private final IdentityHashMap<TileObject, CachedFallbackShapes> fallbackShapeCache = new IdentityHashMap<>();
	private Scene cachedTerrainScene;
	private WorldView collectionView;
	private BillboardSceneVisibility.Snapshot collectionSnapshot;
	private boolean nativeGpu;
	private final IdentityHashMap<WorldView, NestedScene> nestedScenes = new IdentityHashMap<>();
	private net.runelite.api.Projection collectionProjection;
	private double parentHeight;
	private final float[] projectionScratch = new float[3];
	private net.runelite.api.Projection lastProjection;
	private int lastProjectionX, lastProjectionY;
	private double lastProjectionHeight;
	private float[] lastProjectedPoint;

	private static final class NestedScene
	{
		private final Scene scene;
		private final Set<Tile> tiles = IdentitySets.create();
		private NestedScene(Scene scene)
		{
			this.scene = scene;
			Tile[][][] sceneTiles = scene.getTiles();
			if (sceneTiles != null)
			{
				for (Tile[][] plane : sceneTiles)
				{
					if (plane == null) continue;
					for (Tile[] row : plane)
					{
						if (row == null) continue;
						for (Tile tile : row) if (tile != null) tiles.add(tile);
					}
				}
			}
		}
	}

	public void observeTileChange(Tile tile, TileObject object)
	{
		sceneryObservations.remove(object);
		observeNestedTile(tile, object.getWorldView());
	}

	public void observeNestedTile(Tile tile, WorldView view)
	{
		NestedScene indexed = nestedScenes.get(view);
		if (indexed != null && tile != null) indexed.tiles.add(tile);
		modelGeometryCache.clear();
	}

	public void unload(WorldView view)
	{
		nestedScenes.remove(view);
		sceneryObservations.clear();
		terrainGeometryCache.clear();
		modelGeometryCache.clear();
		fallbackShapeCache.clear();
	}

	public void clear()
	{
		nestedScenes.clear();
		unload(null);
		cachedTerrainScene = null;
		collectionView = null;
		collectionSnapshot = null;
		collectionProjection = null;
		frameModels.clear();
		frameScenery.clear();
		releaseOccluders();
		dropTrianglePool();
	}

	public void collectNestedOccluders(WorldView top, BillboardWorldViewVisibility visibility,
		BillboardOcclusionQuality quality, Set<Renderable> rendered, Set<TileObject> billboarded)
	{
		lastStaticModel = null;
		lastStaticGeometry = null;
		if (quality == BillboardOcclusionQuality.OFF || interest.bounds() == null || top == null || top.worldEntities() == null) return;
		nativeGpu = depthCalculator.nativeGpuRenderer();
		BillboardSceneVisibility.Snapshot topSnapshot = collectionSnapshot;
		try
		{
			for (WorldEntity boat : top.worldEntities())
			{
				WorldView view = boat != null ? boat.getWorldView() : null;
				if (view == null || boat.isHiddenForOverlap() || boat.getLocalLocation() == null
					|| (visibility != null && !visibility.isVisible(view)) || view.getMainWorldProjection() == null)
				{
					continue;
				}
				Scene scene = view.getScene();
				if (scene == null) continue;
				NestedScene indexed = nestedScenes.get(view);
				if (indexed == null || indexed.scene != scene)
				{
					unload(view);
					indexed = new NestedScene(scene);
					nestedScenes.put(view, indexed);
				}
				collectionView = view;
				collectionSnapshot = sceneVisibility == null ? null : sceneVisibility.snapshot(scene);
				// Static hull/deck geometry uses the entity transform from preSceneDraw.
				// Actor projections take a parent height separately; this transform already has it.
				boolean rendererProjection = collectionSnapshot != null && collectionSnapshot.projection != null;
				collectionProjection = rendererProjection ? collectionSnapshot.projection : view.getMainWorldProjection();
				LocalPoint origin = boat.getLocalLocation();
				if (origin == null) continue;
				parentHeight = rendererProjection ? 0d : top.getTileHeight(origin.getX(), origin.getY(), top.getPlane());
				lastProjection = null;
				visitedObjects.clear();
				for (Tile tile : indexed.tiles)
				{
					nestedCandidate.reset(tile, tile.getPlane(), false, true);
					collectSceneTileObjectOccluders(nestedCandidate, scene, view.getPlane(), quality, visitedObjects, rendered, billboarded);
				}
			}
		}
		finally
		{
			nestedCandidate.clear();
			collectionView = top;
			collectionSnapshot = topSnapshot;
			collectionProjection = null;
		}
	}

	private boolean nested()
	{
		return collectionProjection != null;
	}

	private float[] resolveGeometry(int x, int y, double height)
	{
		double absoluteHeight = height + parentHeight;
		if (lastProjection == collectionProjection && x == lastProjectionX && y == lastProjectionY
			&& absoluteHeight == lastProjectionHeight) return lastProjectedPoint;
		lastProjection = collectionProjection;
		lastProjectionX = x; lastProjectionY = y; lastProjectionHeight = absoluteHeight;
		float[] projected = collectionProjection.project(x, (float) absoluteHeight, y, projectionScratch);
		lastProjectedPoint = projected != null && projected.length >= 3 && Float.isFinite(projected[0])
			&& Float.isFinite(projected[1]) && Float.isFinite(projected[2]) ? projected : null;
		return lastProjectedPoint;
	}

	private double worldDepth(int x, int y, double height)
	{
		if (!nested()) return depthCalculator.cameraForwardDepth(x, y, height);
		float[] point = resolveGeometry(x, y, height);
		return point == null ? Double.NaN : depthCalculator.cameraForwardDepth(Math.round(point[0]), Math.round(point[2]), point[1]);
	}

	private Point worldCanvas(int x, int y, int height)
	{
		if (!nested()) return depthCalculator.localToCanvas(x, y, height);
		float[] point = resolveGeometry(x, y, height);
		return point == null ? null : depthCalculator.localToCanvas(Math.round(point[0]), Math.round(point[2]), Math.round(point[1]));
	}
	private String collectedVisibility = "not-collected";
	private CameraProjectionState fallbackShapeCameraState;
	// Reused per renderable part: shared vertices are projected only once.
	private double[][] cameraModelVertices = new double[0][3];
	private final double[] boundsCamera = new double[3];
	private final double[][] triangleInput = new double[3][];
	private final double[] clipVertex = new double[3];
	private final long[] triangleScreen = new long[4];
	private final double[] triangleDepth = new double[4];
	private final int[] edgeFrom = new int[4], edgeTo = new int[4];
	private final double[] edgeFraction = new double[4];
	private final double[][] triangleUvs = new double[4][2];
	private final double[] faceUvs = new double[6];
	private int triangleCount;
	private long[] modelScreenVertices = new long[0];
	private SceneryPart[] sceneryParts = {new SceneryPart(), new SceneryPart()};
	// Eligible planes share the same camera corridor and candidate plane list.
	private final java.util.Set<LocalPoint> tracedEndpoints = new java.util.HashSet<>();
	private int projectedVertices, cutoutUvFaces;
	private final double[][] terrainCamera = new double[3][3];
	private boolean[] modelVertexProjected = new boolean[0];
	private boolean[] visibleModelFaces = new boolean[0];
	private final IdentityHashMap<Renderable, SceneryModelSnapshot> frameScenery = new IdentityHashMap<>();
	private final IdentityHashMap<Renderable, Model> frameModels = new IdentityHashMap<>();
	private int debugTerrainTilesConsidered;
	private int debugRoofSurfacesHidden;
	private int debugSceneObjectsConsidered;
	private int debugSceneObjectsAccepted;
	private int debugTerrainTilesRejectedByBroadPhase;
	private int debugSceneObjectsRejectedByBroadPhase;
	private int debugLastLoggedCycle = Integer.MIN_VALUE;
	private boolean debugLoggingEnabled;
	private final List<String> debugAcceptedScenerySamples = new ArrayList<>();
	private final List<String> debugRejectedScenerySamples = new ArrayList<>();

	public BillboardWorldOcclusionCollector(Client client, NpcSnapConfig config,
		BillboardDepthCalculator depthCalculator, Logger log)
	{
		this(client, config, depthCalculator, log, null);
	}

	public BillboardWorldOcclusionCollector(Client client, NpcSnapConfig config,
		BillboardDepthCalculator depthCalculator, Logger log, BillboardSceneVisibility sceneVisibility)
	{
		this(client, config, depthCalculator, log, sceneVisibility, new BillboardTextureResolver(client));
	}

	public void resetFrame()
	{
		debugLoggingEnabled = config.debugLogBillboardOcclusion();
		collectionSnapshot = null;
		lastProjection = null;
		lastProjectedPoint = null;
		frameModels.clear();
		frameScenery.clear();
		frameTextures.clear();
		collectedVisibility = "not-collected";
		releaseOccluders();
		clearInterest();
		clearDebugStats();
	}

	public boolean isDebugLoggingEnabled()
	{
		return debugLoggingEnabled;
	}

	/** Release the triangles after the mask and compositor have finished reading them. */
	public void releaseOccluders()
	{
		lastStaticModel = null;
		lastStaticGeometry = null;
		worldOccluders.clear();
		for (int i = 0; i < usedTriangles; i++) trianglePool.get(i).releaseTriangle();
		usedTriangles = 0;
		clearTileCandidates();
		for (SceneryPart part : sceneryParts) part.clear();
	}

	private void dropTrianglePool()
	{
		trianglePool.clear();
		trianglePool.trimToSize();
		usedTriangles = 0;
	}

	private BillboardOcclusionMask.Occluder acquireTriangle()
	{
		if (usedTriangles == MAX_REUSABLE_TRIANGLES) return new BillboardOcclusionMask.Occluder();
		if (usedTriangles == trianglePool.size()) trianglePool.add(new BillboardOcclusionMask.Occluder());
		return trianglePool.get(usedTriangles++);
	}

	public void clearInterest()
	{
		interest.clear();
	}

	public BillboardOcclusionRegions interest()
	{
		return interest;
	}

	public boolean addDrawInterest(com.kierenboal.npcsnap.rendering.PreparedBillboardDraw draw, Rectangle viewport)
	{
		return interest.addDraw(draw, viewport, occlusionInterestMargin());
	}

	public boolean addInterest(Rectangle previewBounds, Rectangle viewportBounds)
	{
		return previewBounds != null && viewportBounds != null
			&& interest.add(BillboardOcclusionRegions.expanded(previewBounds, occlusionInterestMargin()), viewportBounds);
	}

	public void collectTerrainOccluders(WorldView worldView, List<TraceTarget> traceTargets, BillboardOcclusionQuality quality)
	{
		collectTerrainOccluders(worldView, traceTargets, quality, Collections.emptySet());
	}

	public void collectTerrainOccluders(WorldView worldView, List<TraceTarget> traceTargets, BillboardOcclusionQuality quality, Set<Renderable> renderedSceneRenderables)
	{
		collectTerrainOccluders(worldView, traceTargets, quality, renderedSceneRenderables, Collections.emptySet());
	}

	public void collectTerrainOccluders(WorldView worldView, List<TraceTarget> traceTargets, BillboardOcclusionQuality quality,
		Set<Renderable> renderedSceneRenderables, Set<TileObject> billboardedObjects)
	{
		lastStaticModel = null;
		lastStaticGeometry = null;
		collectionView = worldView;
		collectionProjection = null;
		collectionSnapshot = null;
		if (quality == BillboardOcclusionQuality.OFF || interest.bounds() == null || worldView == null || traceTargets == null || traceTargets.isEmpty())
		{
			return;
		}

		Scene scene = worldView.getScene();
		Tile[][][] tiles = scene != null ? scene.getTiles() : null;
		if (tiles == null)
		{
			return;
		}
		nativeGpu = depthCalculator.nativeGpuRenderer();
		collectionSnapshot = sceneVisibility == null ? null : sceneVisibility.snapshot(scene);
		if (debugLoggingEnabled)
		{
			collectedVisibility = sceneVisibility == null ? "unavailable" : sceneVisibility.describe(scene);
		}
		if (scene != cachedTerrainScene)
		{
			dropTrianglePool();
			nestedScenes.clear();
			sceneryObservations.clear();
			terrainGeometryCache.clear();
			modelGeometryCache.clear();
			fallbackShapeCache.clear();
			fallbackShapeCameraState = null;
			cachedTerrainScene = scene;
		}
		refreshFallbackShapeCacheCameraState();

		tileVisits.reset(tiles, terrainCorridorRadiusTiles(quality));
		visitedObjects.clear();
		clearTileCandidates();
		int currentPlane = Math.max(0, Math.min(worldView.getPlane(), Constants.MAX_Z - 1));
		int[] candidatePlanes = directCandidatePlanes(currentPlane, tiles.length);
		int cameraX = (int) Math.round(cameraX());
		int cameraY = (int) Math.round(cameraY());
		tracedEndpoints.clear();
		for (TraceTarget traceTarget : traceTargets)
		{
			if (traceTarget == null || !isPlaneEligible(traceTarget.plane) || !tracedEndpoints.add(traceTarget.localPoint))
			{
				continue;
			}

			collectTerrainCorridorTiles(tiles, traceTarget, currentPlane, quality, candidatePlanes, cameraX, cameraY);
		}
		for (TileCandidate candidate : tileCandidates)
		{
			boolean upper = candidate.isUpperDirectPlane(currentPlane);
			if (candidate.bridgeLinked || (!upper && !candidate.terrainEligible)) continue;
			if (upper && collectionSnapshot == null) continue;
			collectTerrainTileOccluder(scene, candidate, currentPlane, upper);
		}
		for (TileCandidate candidate : tileCandidates)
		{
			collectSceneTileObjectOccluders(
				candidate,
				scene,
				currentPlane,
				quality,
				visitedObjects,
				renderedSceneRenderables,
				billboardedObjects);
		}
	}

	/** Frame-local data, valid until the collector releases or resets the frame. */
	public List<BillboardOcclusionMask.Occluder> occluders()
	{
		return worldOccluders;
	}

	public void logDebugStats(BillboardOcclusionMask occlusionMask, List<String> depthSamples)
	{
		if (!debugLoggingEnabled)
		{
			return;
		}

		int gameCycle = client.getGameCycle();
		if (debugLastLoggedCycle != Integer.MIN_VALUE && gameCycle - debugLastLoggedCycle < 30)
		{
			return;
		}

		debugLastLoggedCycle = gameCycle;
		log.debug("Billboard adaptive occlusion {}", occlusionMask.drainDebugStats());
		log.debug("Billboard renderer visibility {} roofSurfacesHidden={}", collectedVisibility, debugRoofSurfacesHidden);
		log.debug("Billboard projection {}", depthCalculator.projectionDebugState());
		log.debug("Billboard occlusion quality={} terrainTiles={} terrainBroadPhaseRejected={} sceneryCandidates={} sceneryAccepted={} sceneryBroadPhaseRejected={} cells={} activeRegions={} projectedVertices={} cutoutUvFaces={} acceptedScenery={} rejectedScenery={} depthSamples={}",
			BillboardOcclusionQuality.normalize(config.billboardOcclusionQuality()), debugTerrainTilesConsidered,
			debugTerrainTilesRejectedByBroadPhase, debugSceneObjectsConsidered, debugSceneObjectsAccepted,
			debugSceneObjectsRejectedByBroadPhase, occlusionMask.coveredCellCount(), interest.rectangles().size(),
			projectedVertices, cutoutUvFaces, debugAcceptedScenerySamples, debugRejectedScenerySamples, depthSamples);
	}

	private void clearDebugStats()
	{
		projectedVertices = cutoutUvFaces = 0;
		debugTerrainTilesConsidered = 0;
		debugRoofSurfacesHidden = 0;
		debugSceneObjectsConsidered = 0;
		debugSceneObjectsAccepted = 0;
		debugTerrainTilesRejectedByBroadPhase = 0;
		debugSceneObjectsRejectedByBroadPhase = 0;
		debugAcceptedScenerySamples.clear();
		debugRejectedScenerySamples.clear();
	}

	private void collectTerrainCorridorTiles(
		Tile[][][] tiles,
		TraceTarget target,
		int currentPlane,
		BillboardOcclusionQuality quality,
		int[] candidatePlanes,
		int cameraX,
		int cameraY)
	{
		int tileSize = BillboardConstants.LOCAL_TILE_SIZE;
		int targetX = target.localPoint.getX();
		int targetY = target.localPoint.getY();
		int dx = targetX - cameraX;
		int dy = targetY - cameraY;
		int steps = Math.max(Math.abs(dx), Math.abs(dy)) / tileSize;
		if (steps <= 0)
		{
			steps = 1;
		}

		int radiusTiles = terrainCorridorRadiusTiles(quality);
		for (int step = 0; step <= steps; step++)
		{
			int x = cameraX + (int) Math.round((double) dx * step / steps);
			int y = cameraY + (int) Math.round((double) dy * step / steps);
			int centerTileX = Math.floorDiv(x, tileSize);
			int centerTileY = Math.floorDiv(y, tileSize);
			if (!tileVisits.addCenter(centerTileX, centerTileY))
			{
				continue;
			}
			for (int offsetX = -radiusTiles; offsetX <= radiusTiles; offsetX++)
			{
				for (int offsetY = -radiusTiles; offsetY <= radiusTiles; offsetY++)
				{
					int tileX = centerTileX + offsetX;
					int tileY = centerTileY + offsetY;
					if (!tileVisits.addCoordinate(tileX, tileY)) continue;
					for (int plane : candidatePlanes)
					{
						collectTerrainTile(tiles, plane, currentPlane, tileX, tileY);
					}
				}
			}
		}
	}

	private int terrainCorridorRadiusTiles(BillboardOcclusionQuality quality)
	{
		switch (quality)
		{
			case HIGH:
				return 6;
			case MEDIUM:
				return 4;
			case LOW:
			default:
				return 2;
		}
	}

	private void collectTerrainTile(
		Tile[][][] tiles,
		int plane,
		int currentPlane,
		int tileX,
		int tileY)
	{
		if (plane < 0 || plane >= tiles.length || tiles[plane] == null || tileX < 0 || tileX >= tiles[plane].length)
		{
			return;
		}

		Tile[] row = tiles[plane][tileX];
		if (row == null || tileY < 0 || tileY >= row.length)
		{
			return;
		}

		Tile tile = row[tileY];
		if (tile == null) return;
		TileCandidate existing = tileCandidatesByTile.get(tile);
		if (existing == null)
		{
			addCandidate(tile, plane, false, plane == currentPlane);
		}
		else
		{
			existing.markDirect(plane, plane == currentPlane);
		}
		for (Tile bridge = tile.getBridge(); bridge != null && !tileCandidatesByTile.containsKey(bridge); bridge = bridge.getBridge())
		{
			addCandidate(bridge, plane, true, false);
		}
	}

	private void addCandidate(Tile tile, int plane, boolean bridgeLinked, boolean terrainEligible)
	{
		int index = tileCandidates.size();
		TileCandidate candidate;
		if (index < tileCandidatePool.size())
		{
			candidate = tileCandidatePool.get(index);
		}
		else
		{
			candidate = new TileCandidate();
			if (index < MAX_REUSABLE_TILE_CANDIDATES) tileCandidatePool.add(candidate);
		}
		candidate.reset(tile, plane, bridgeLinked, terrainEligible);
		tileCandidatesByTile.put(tile, candidate);
		tileCandidates.add(candidate);
	}

	private void clearTileCandidates()
	{
		if (tileCandidates.isEmpty()) return;
		int pooled = Math.min(tileCandidates.size(), tileCandidatePool.size());
		for (int i = 0; i < pooled; i++) tileCandidates.get(i).clear();
		tileCandidatesByTile.clear();
		tileCandidates.clear();
	}

	private void collectTerrainTileOccluder(Scene scene, TileCandidate candidate, int currentPlane, boolean upper)
	{
		Tile tile = candidate.tile;
		debugTerrainTilesConsidered++;
		TerrainGeometry geometry = terrainGeometry(tile);
		// Level ground on this floor contributes no terrain triangles to the mask.
		if (geometry == null || !geometry.hasBounds || (!upper && geometry.minHeight == geometry.maxHeight)) return;
		if (!collectionVisibility(scene, candidate, currentPlane, false).accepted)
		{
			if (upper) debugRoofSurfacesHidden++;
			return;
		}
		if (geometry.triangles.size() >= 4 && !terrainBroadPhaseIntersectsInterest(geometry))
		{
			debugTerrainTilesRejectedByBroadPhase++;
			return;
		}
		TerrainSurface surface = null;
		String source = null;
		for (WorldTriangle triangle : geometry.triangles)
		{
			if (!upper && !isUnevenTerrainTriangle(triangle.z0, triangle.z1, triangle.z2)) continue;
			if (surface == null)
			{
				Point location = tile.getSceneLocation();
				if (location == null) return;
				surface = new TerrainSurface(collectionView.getId(), tile.getPlane(), location.getX(), location.getY(), upper);
				source = debugLoggingEnabled ? "terrain " + surface : terrainOccluderSource(tile.getPlane());
			}
			addTerrainTriangleOccluder(triangle, surface, source);
		}
	}

	static int[] directCandidatePlanes(int currentPlane, int planeCount)
	{
		int firstPlane = Math.max(0, currentPlane);
		int lastExclusive = Math.min(planeCount, Constants.MAX_Z);
		if (firstPlane >= lastExclusive)
		{
			return new int[0];
		}

		int[] planes = new int[lastExclusive - firstPlane];
		for (int i = 0; i < planes.length; i++)
		{
			planes[i] = firstPlane + i;
		}
		return planes;
	}

	private void collectSceneTileObjectOccluders(
		TileCandidate candidate,
		Scene scene,
		int currentPlane,
		BillboardOcclusionQuality quality,
		Set<TileObject> visitedObjects,
		Set<Renderable> renderedSceneRenderables,
		Set<TileObject> billboardedObjects)
	{
		Tile tile = candidate != null ? candidate.tile : null;
		if (tile == null)
		{
			return;
		}

		collectSceneTileObjectOccluder(tile.getWallObject(), candidate, scene, currentPlane, quality, visitedObjects, renderedSceneRenderables, billboardedObjects);
		collectSceneTileObjectOccluder(tile.getDecorativeObject(), candidate, scene, currentPlane, quality, visitedObjects, renderedSceneRenderables, billboardedObjects);
		if (nested() || nativeGpu)
		{
			collectSceneTileObjectOccluder(tile.getGroundObject(), candidate, scene, currentPlane, quality,
				visitedObjects, renderedSceneRenderables, billboardedObjects);
		}
		GameObject[] gameObjects = tile.getGameObjects();
		if (gameObjects == null)
		{
			return;
		}

		for (GameObject gameObject : gameObjects)
		{
			collectSceneTileObjectOccluder(gameObject, candidate, scene, currentPlane, quality, visitedObjects, renderedSceneRenderables, billboardedObjects);
		}
	}

	private void collectSceneTileObjectOccluder(
		TileObject tileObject,
		TileCandidate candidate,
		Scene scene,
		int currentPlane,
		BillboardOcclusionQuality quality,
		Set<TileObject> visitedObjects,
		Set<Renderable> renderedSceneRenderables,
		Set<TileObject> billboardedObjects)
	{
		if (tileObject == null || candidate == null || !visitedObjects.add(tileObject))
		{
			return;
		}
		// The sprite replaces this object's 3D geometry for every billboard,
		// not just for its own pixels. Skip model and fallback hull checks alike.
		if (billboardedObjects.contains(tileObject))
		{
			return;
		}

		debugSceneObjectsConsidered++;
		boolean allowsFallback = nested() ? BoatOcclusionFilter.shouldCollect(tileObject.getId())
			: BillboardSceneryOcclusionFilter.isOccluder(tileObject);
		if (!allowsFallback && !hasAdditionalGpuMesh(tileObject, nativeGpu && !nested()))
		{
			addDebugScenerySample(debugRejectedScenerySamples, tileObject, candidate, "filter");
			return;
		}

		ObservedTileObject observed = compatibility == null ? null : compatibility.observed(tileObject);
		if (observed == null) observed = observeScenery(tileObject);
		if (observed == null || observed.parts.isEmpty())
		{
			addDebugScenerySample(debugRejectedScenerySamples, tileObject, candidate, "without-parts");
			return;
		}
		boolean hasRenderEvidence = collectionSnapshot == null && candidate.isUpperDirectPlane(currentPlane)
			&& hasRenderedPart(observed, renderedSceneRenderables);

		UpperPlaneVisibility visibility = collectionVisibility(scene, candidate, currentPlane, hasRenderEvidence);
		if (!visibility.accepted)
		{

			addDebugScenerySample(debugRejectedScenerySamples, tileObject, candidate, visibility.reason);
			return;
		}
		int partCount = observed.parts.size();
		if (sceneryParts.length < partCount)
		{
			int previousCount = sceneryParts.length;
			sceneryParts = Arrays.copyOf(sceneryParts, partCount);
			for (int i = previousCount; i < partCount; i++) sceneryParts[i] = new SceneryPart();
		}
		int acceptedPart = sceneryBroadPhase(observed);
		if (acceptedPart == OUTSIDE_INTEREST)
		{
			debugSceneObjectsRejectedByBroadPhase++;
			addDebugScenerySample(debugRejectedScenerySamples, tileObject, candidate, "broad-phase");
			return;
		}

		int occludersBefore = worldOccluders.size();
		boolean hasModelGeometry = false;
		String source = debugOccluderSource(tileObject, "model");
		for (int i = 0; i < partCount; i++)
		{
			hasModelGeometry |= collectSceneObjectPartOccluders(observed.parts.get(i),
				sceneryParts[i], source, tileObject, i == acceptedPart);
		}

		boolean acceptedModelOccluder = worldOccluders.size() > occludersBefore;
		boolean acceptedFallback = false;
		// Readable model geometry is authoritative, even when all faces are hidden or
		// outside the interest region. A hull would reintroduce excluded surfaces.
		if (allowsFallback && !acceptedModelOccluder && !hasModelGeometry)
		{
			acceptedFallback = collectSceneObjectFallbackOccluder(tileObject, observed, quality);
		}
		if (acceptedModelOccluder || acceptedFallback)
		{
			debugSceneObjectsAccepted++;
			addDebugScenerySample(debugAcceptedScenerySamples, tileObject, candidate, "accepted");
		}
	}

	ObservedTileObject observeScenery(TileObject object)
	{
		if (nested()) return ObservedTileObjectBuilder.build(object);

		ObservedTileObject previous = sceneryObservations.get(object);
		ObservedTileObject current = ObservedTileObjectBuilder.buildOrReuse(object, previous);
		if (current == previous) return current;

		if (current == null)
		{
			sceneryObservations.remove(object);
		}
		else if (previous != null || sceneryObservations.size() < MAX_SCENERY_OBSERVATIONS)
		{
			sceneryObservations.put(object, current);
		}
		return current;
	}

	private static boolean hasAdditionalGpuMesh(TileObject object, boolean nativeGpu)
	{
		if (!nativeGpu)
		{
			return false;
		}
		Renderable renderable = object instanceof GroundObject ? ((GroundObject) object).getRenderable()
			: object instanceof GameObject ? ((GameObject) object).getRenderable() : null;
		return renderable instanceof Model || renderable instanceof DynamicObject;
	}

	public static boolean hasRenderedPart(ObservedTileObject observed, Set<Renderable> renderedSceneRenderables)
	{
		if (observed == null || observed.parts == null || renderedSceneRenderables == null || renderedSceneRenderables.isEmpty())
		{
			return false;
		}

		for (ObjectRenderablePart part : observed.parts)
		{
			if (part != null && part.renderable != null && renderedSceneRenderables.contains(part.renderable))
			{
				return true;
			}
		}
		return false;
	}


	UpperPlaneVisibility upperPlaneVisibility(Scene scene, TileCandidate candidate, int currentPlane, boolean hasRenderEvidence)
	{
		return upperPlaneVisibility(candidate, currentPlane, hasRenderEvidence,
			sceneVisibility == null ? null : sceneVisibility.snapshot(scene),
			candidate == null ? null : classifyRoof(scene, candidate.tile, candidate.sourcePlane));
	}

	private UpperPlaneVisibility collectionVisibility(Scene scene, TileCandidate candidate, int currentPlane, boolean hasRenderEvidence)
	{
		// Linked tiles use their containing scene slot. Direct and linked candidates are
		// merged before either terrain or scenery checks this frame's roof metadata.
		if (candidate.roof == null && (collectionSnapshot != null || candidate.isUpperDirectPlane(currentPlane)))
		{
			candidate.roof = classifyRoof(scene, candidate.tile, candidate.sourcePlane);
		}
		return upperPlaneVisibility(candidate, currentPlane, hasRenderEvidence, collectionSnapshot, candidate.roof);
	}

	private UpperPlaneVisibility upperPlaneVisibility(TileCandidate candidate, int currentPlane,
		boolean hasRenderEvidence, BillboardSceneVisibility.Snapshot snapshot, RoofClassification roof)
	{
		if (candidate == null || candidate.tile == null)
		{
			return UpperPlaneVisibility.UNKNOWN_METADATA;
		}
		if (snapshot != null)
		{
			int drawLevel = roof.visibleBelow ? 0 : candidate.sourcePlane;
			if (!snapshot.visible(drawLevel, roof.roofId))
			{
				return UpperPlaneVisibility.RENDERER_HIDDEN;
			}
			return candidate.bridgeLinked ? UpperPlaneVisibility.BRIDGE
				: roof.kind == RoofClassificationKind.ROOF ? UpperPlaneVisibility.RENDERED_ROOF : UpperPlaneVisibility.NON_ROOF;
		}
		if (candidate.bridgeLinked)
		{
			return UpperPlaneVisibility.BRIDGE;
		}
		if (!candidate.isUpperDirectPlane(currentPlane))
		{
			return UpperPlaneVisibility.CURRENT_PLANE;
		}
		if (roof.kind == RoofClassificationKind.NON_ROOF)
		{
			return UpperPlaneVisibility.NON_ROOF;
		}
		if (roof.kind == RoofClassificationKind.UNKNOWN)
		{
			return UpperPlaneVisibility.UNKNOWN_METADATA;
		}
		boolean gpuRenderer = client.isGpu();
		if (gpuRenderer)
		{
			// Missing GPU callbacks do not establish that an object was hidden.
			return UpperPlaneVisibility.UNKNOWN_RENDERER_VISIBILITY;
		}
		return canUseRenderedRoofEvidence(gpuRenderer, hasRenderEvidence)
			? UpperPlaneVisibility.RENDERED_ROOF
			: UpperPlaneVisibility.UNRENDERED_ROOF;
	}

	static boolean canUseRenderedRoofEvidence(boolean gpuRenderer, boolean hasRenderEvidence)
	{
		return !gpuRenderer && hasRenderEvidence;
	}

	static RoofClassification classifyRoof(Scene scene, Tile tile)
	{
		return classifyRoof(scene, tile, tile == null ? 0 : tile.getPlane());
	}

	static RoofClassification classifyRoof(Scene scene, Tile tile, int sourcePlane)
	{
		if (scene == null || tile == null)
		{
			return RoofClassification.unknown();
		}

		byte[][][] settings = scene.getExtendedTileSettings();
		int[][][] roofs = scene.getRoofs();
		Point sceneLocation = tile.getSceneLocation();
		if (settings == null || roofs == null || sceneLocation == null || settings.length <= 1)
		{
			return RoofClassification.unknown();
		}

		boolean topLevel = scene.getWorldViewId() == WorldView.TOPLEVEL;
		int extendedX = extendedSceneCoordinate(sceneLocation.getX(), settings[0] == null ? -1 : settings[0].length, topLevel);
		int extendedY = extendedSceneCoordinate(
			sceneLocation.getY(),
			settings[0] == null || extendedX < 0 || extendedX >= settings[0].length || settings[0][extendedX] == null
				? -1
				: settings[0][extendedX].length, topLevel);
		if (extendedX < 0 || extendedY < 0 || !hasTileSetting(settings, 1, extendedX, extendedY))
		{
			return RoofClassification.unknown();
		}

		int supportingPlaneFlags = settings[1][extendedX][extendedY] & 0xFF;
		int mapLevel = sourcePlane + ((supportingPlaneFlags & Constants.TILE_FLAG_BRIDGE) != 0 ? 1 : 0);
		if (mapLevel < 0 || mapLevel > Constants.MAX_Z
			|| (mapLevel < Constants.MAX_Z && !hasTileSetting(settings, mapLevel, extendedX, extendedY)))
		{
			return RoofClassification.unknown();
		}

		int tileFlags = mapLevel < Constants.MAX_Z ? settings[mapLevel][extendedX][extendedY] & 0xFF : 0;
		boolean visibleBelow = (tileFlags & Constants.TILE_FLAG_VIS_BELOW) != 0;
		if (visibleBelow || mapLevel == 0)
		{
			return RoofClassification.nonRoof(0, supportingPlaneFlags, tileFlags, visibleBelow);
		}

		int roofLevel = mapLevel - 1;
		if (!hasRoof(roofs, roofLevel, extendedX, extendedY))
		{
			return RoofClassification.unknown();
		}
		int roofId = roofs[roofLevel][extendedX][extendedY];
		// Match SceneUploader: UNDER_ROOF is map metadata, not a hidden group ID.
		return roofId == 0
			? RoofClassification.nonRoof(roofId, supportingPlaneFlags, tileFlags, visibleBelow)
			: RoofClassification.roof(roofId, supportingPlaneFlags, tileFlags, visibleBelow);
	}

	private static int extendedSceneCoordinate(int sceneCoordinate, int axisLength, boolean topLevel)
	{
		return axisLength < 0 ? -1 : sceneCoordinate + (topLevel ? (axisLength - Constants.SCENE_SIZE) / 2 : 0);
	}

	private static boolean hasTileSetting(byte[][][] settings, int plane, int x, int y)
	{
		return plane >= 0 && plane < settings.length && settings[plane] != null
			&& x >= 0 && x < settings[plane].length && settings[plane][x] != null
			&& y >= 0 && y < settings[plane][x].length;
	}

	private static boolean hasRoof(int[][][] roofs, int plane, int x, int y)
	{
		return plane >= 0 && plane < roofs.length && roofs[plane] != null
			&& x >= 0 && x < roofs[plane].length && roofs[plane][x] != null
			&& y >= 0 && y < roofs[plane][x].length;
	}

	private void addDebugScenerySample(List<String> samples, TileObject object, TileCandidate candidate, String reason)
	{
		if (debugLoggingEnabled && samples.size() < DEBUG_OCCLUSION_SAMPLE_LIMIT)
		{
			samples.add(object.getId() + " plane=" + candidate.sourcePlane + " scene=" + candidate.tile.getSceneLocation()
				+ " bridge=" + candidate.bridgeLinked + " reason=" + reason);
		}
	}

	private boolean collectSceneObjectFallbackOccluder(TileObject tileObject, ObservedTileObject observed, BillboardOcclusionQuality quality)
	{
		FallbackDepths depths;
		depths = fallbackDepths(tileObject, observed, quality);
		if (!Double.isFinite(depths.fallbackDepth))
		{
			return false;
		}

		ShapeFallbackResult shapeResult = addSceneryShapeFallbackOccluder(tileObject, observed, depths);
		if (shapeResult.handled)
		{
			return shapeResult.added;
		}

		Shape clickbox;
		clickbox = tileObject.getClickbox();
		return addFallbackWorldOccluder(clickbox, part(observed, 0), sceneryParts[0].baseHeight, depths.fallbackDepth,
			debugOccluderSource(tileObject, "fallback-clickbox"), tileObject);
	}

	private ShapeFallbackResult addSceneryShapeFallbackOccluder(
		TileObject tileObject,
		ObservedTileObject observed,
		FallbackDepths depths)
	{
		if (tileObject instanceof GameObject)
		{
			Shape hull = fallbackShapes(tileObject, observed).first;
			if (!isUsableFallbackShape(hull))
			{
				// The model-face path has already had the opportunity to represent this
				// object. RuneLite's clickbox construction is dramatically more expensive
				// than hull lookup and is not a suitable per-frame occlusion fallback.
				return ShapeFallbackResult.handled(false);
			}
			return ShapeFallbackResult.handled(
				addFallbackWorldOccluder(hull, part(observed, 0), sceneryParts[0].baseHeight, depths.partDepth(0),
					debugOccluderSource(tileObject, "fallback-hull"), tileObject));
		}

		if (tileObject instanceof WallObject)
		{
			CachedFallbackShapes shapes = fallbackShapes(tileObject, observed);
			Shape firstHull = shapes.first;
			Shape secondHull = shapes.second;
			boolean hasFirstHull = isUsableFallbackShape(firstHull);
			boolean hasSecondHull = isUsableFallbackShape(secondHull);
			if (!hasFirstHull && !hasSecondHull)
			{
				return ShapeFallbackResult.handled(false);
			}
			boolean addedFirst = hasFirstHull
				&& addFallbackWorldOccluder(firstHull, part(observed, 0), sceneryParts[0].baseHeight, depths.partDepth(0),
					debugOccluderSource(tileObject, "fallback-hull-1"), tileObject);
			boolean addedSecond = hasSecondHull
				&& addFallbackWorldOccluder(secondHull, part(observed, 1), sceneryParts[1].baseHeight, depths.partDepth(1),
					debugOccluderSource(tileObject, "fallback-hull-2"), tileObject);
			return ShapeFallbackResult.handled(addedFirst || addedSecond);
		}

		return ShapeFallbackResult.unhandled();
	}

	private CachedFallbackShapes fallbackShapes(TileObject tileObject, ObservedTileObject observed)
	{
		int modelSignature = fallbackModelSignature(observed);
		CachedFallbackShapes cached = fallbackShapeCache.get(tileObject);
		if (!nested() && cached != null && cached.modelSignature == modelSignature)
		{
			return cached;
		}

		Shape first = null;
		Shape second = null;
		if (tileObject instanceof GameObject)
		{
			first = ((GameObject) tileObject).getConvexHull();
		}
		else if (tileObject instanceof WallObject)
		{
			WallObject wallObject = (WallObject) tileObject;
			first = wallObject.getConvexHull();
			second = wallObject.getConvexHull2();
		}

		CachedFallbackShapes shapes = new CachedFallbackShapes(modelSignature,
			BillboardOcclusionMask.filledFallbackShape(first),
			BillboardOcclusionMask.filledFallbackShape(second));
		if (fallbackShapeCache.size() >= MAX_FALLBACK_SHAPE_CACHE_SIZE)
		{
			fallbackShapeCache.clear();
		}
		// Boat projection can change with a stationary camera, independently of the model.
		if (!nested()) fallbackShapeCache.put(tileObject, shapes);
		return shapes;
	}

	private int fallbackModelSignature(ObservedTileObject observed)
	{
		int signature = 1;
		if (observed == null)
		{
			return signature;
		}
		for (ObjectRenderablePart part : observed.parts)
		{
			Model model = part != null && part.renderable != null ? sceneryModel(part.renderable) : null;
			SceneryModelSnapshot captured = part == null ? null : frameScenery.get(part.renderable);
			signature = (31 * signature) + System.identityHashCode(captured != null ? captured : model);
		}
		return signature;
	}

	private void refreshFallbackShapeCacheCameraState()
	{
		CameraProjectionState current = new CameraProjectionState(
			Float.floatToIntBits((float) cameraX()),
			Float.floatToIntBits((float) cameraY()),
			Float.floatToIntBits((float) cameraZ()),
			client.getCameraPitch(),
			client.getCameraYaw(),
			client.get3dZoom(),
			client.getViewportXOffset(),
			client.getViewportYOffset(),
			client.getViewportWidth(),
			client.getViewportHeight());
		if (!current.equals(fallbackShapeCameraState))
		{
			fallbackShapeCache.clear();
			fallbackShapeCameraState = current;
		}
	}

	static boolean isUsableFallbackShape(Shape shape)
	{
		return shape != null && !shape.getBounds().isEmpty();
	}

	private ObjectRenderablePart part(ObservedTileObject observed, int partIndex)
	{
		return observed != null && partIndex >= 0 && partIndex < observed.parts.size()
			? observed.parts.get(partIndex)
			: null;
	}

	private boolean addWorldOccluder(Shape shape, double depth, String source, TileObject owner)
	{
		if (shape == null || shape.getBounds().isEmpty())
		{
			return false;
		}
		if (!Double.isFinite(depth) || depth < depthCalculator.sceneNearDepth())
		{
			return false;
		}

		if (interest.bounds() != null && !interest.intersects(shape.getBounds()))
		{
			return false;
		}

		worldOccluders.add(new BillboardOcclusionMask.Occluder(shape, (float) depth, source, 0, 0xFFFFFF, owner));
		return true;
	}

	private String debugOccluderSource(TileObject tileObject, String sourceType)
	{
		if (tileObject == null || !debugLoggingEnabled)
		{
			return sourceType;
		}

		LocalPoint localPoint = tileObject.getLocalLocation();
		return sourceType + " id=" + tileObject.getId() + " plane=" + tileObject.getPlane() + " height=" + tileObject.getZ()
			+ " local=" + (localPoint == null ? "-" : localPoint.getX() + "," + localPoint.getY());
	}

	private int sceneryBroadPhase(ObservedTileObject observed)
	{
		int acceptedPart = NO_MODEL_BOUNDS;
		for (int i = 0; i < observed.parts.size(); i++)
		{
			ObjectRenderablePart part = observed.parts.get(i);
			if (part == null || part.renderable == null || part.localPoint == null)
			{
				continue;
			}

			SceneryPart resolved = sceneryParts[i];
			resolved.baseHeight = partBaseHeight(part);
			resolved.rotation.set(part.modelOrientation, nativeGpu && part.renderable instanceof Model);
			resolved.model = sceneryModel(part.renderable);
			resolved.captured = part.renderable instanceof Model ? null : frameScenery.get(part.renderable);
			resolved.geometry = part.renderable instanceof Model ? staticModelGeometry((Model) part.renderable)
				: resolved.captured != null ? resolved.captured.geometry : modelGeometry(resolved.model);
			ModelGeometry geometry = resolved.geometry;
			if (acceptedPart >= 0 || geometry == null || !geometry.hasBounds)
			{
				continue;
			}
			acceptedPart = projectedModelBoundsIntersectsInterest(part, resolved,
				geometry.minX, geometry.maxX, geometry.minY, geometry.maxY, geometry.minZ, geometry.maxZ)
				? i : OUTSIDE_INTEREST;
		}

		// Unknown or unavailable model bounds must remain eligible so fallbacks preserve
		// the old behavior.
		return acceptedPart;
	}

	private boolean terrainBroadPhaseIntersectsInterest(TerrainGeometry geometry)
	{
		if (!geometry.hasBounds)
		{
			return true;
		}

		int minScreenX = Integer.MAX_VALUE;
		int minScreenY = Integer.MAX_VALUE;
		int maxScreenX = Integer.MIN_VALUE;
		int maxScreenY = Integer.MIN_VALUE;
		for (int xIndex = 0; xIndex < 2; xIndex++)
		{
			int localX = xIndex == 0 ? geometry.minX : geometry.maxX;
			for (int yIndex = 0; yIndex < 2; yIndex++)
			{
				int localY = yIndex == 0 ? geometry.minY : geometry.maxY;
				int heights = geometry.minHeight == geometry.maxHeight ? 1 : 2;
				for (int zIndex = 0; zIndex < heights; zIndex++)
				{
					int height = zIndex == 0 ? geometry.minHeight : geometry.maxHeight;
					long point = projectBoundsCorner(localX, localY, height);
					if (point == INVALID_CAMERA_POINT)
					{
						return true;
					}
					int x = screenX(point);
					int y = screenY(point);
					if (interest.contains(x, y)) return true;
					minScreenX = Math.min(minScreenX, x);
					minScreenY = Math.min(minScreenY, y);
					maxScreenX = Math.max(maxScreenX, x);
					maxScreenY = Math.max(maxScreenY, y);
				}
			}
		}
		return intersectsProjectedBounds(minScreenX, minScreenY, maxScreenX, maxScreenY);
	}

	private boolean projectedModelBoundsIntersectsInterest(ObjectRenderablePart part, SceneryPart resolved,
		float minX, float maxX, float minY, float maxY, float minZ, float maxZ)
	{
		int baseX = part.localPoint.getX();
		int baseY = part.localPoint.getY();
		int minScreenX = Integer.MAX_VALUE;
		int minScreenY = Integer.MAX_VALUE;
		int maxScreenX = Integer.MIN_VALUE;
		int maxScreenY = Integer.MIN_VALUE;

		for (int xIndex = 0; xIndex < (minX == maxX ? 1 : 2); xIndex++)
		{
			float vertexX = xIndex == 0 ? minX : maxX;
			for (int zIndex = 0; zIndex < (minZ == maxZ ? 1 : 2); zIndex++)
			{
				float vertexZ = zIndex == 0 ? minZ : maxZ;
				int localX = baseX + resolved.rotation.x(vertexX, vertexZ);
				int localY = baseY + resolved.rotation.z(vertexX, vertexZ);
				for (int yIndex = 0; yIndex < (minY == maxY ? 1 : 2); yIndex++)
				{
					float vertexY = yIndex == 0 ? minY : maxY;
					int height = resolved.rotation.height(resolved.baseHeight, vertexY);
					long point = projectBoundsCorner(localX, localY, height);
					if (point == INVALID_CAMERA_POINT)
					{
						return true;
					}
					int x = screenX(point);
					int y = screenY(point);
					if (interest.contains(x, y)) return true;
					minScreenX = Math.min(minScreenX, x);
					minScreenY = Math.min(minScreenY, y);
					maxScreenX = Math.max(maxScreenX, x);
					maxScreenY = Math.max(maxScreenY, y);
				}
			}
		}

		return intersectsProjectedBounds(minScreenX, minScreenY, maxScreenX, maxScreenY);
	}

	private boolean intersectsProjectedBounds(int minX, int minY, int maxX, int maxY)
	{
		return interest.intersects(minX, minY, maxX - minX + 1, maxY - minY + 1);
	}

	private long projectBoundsCorner(int localX, int localY, int height)
	{
		// A box crossing the near plane can project beyond its corner bounds.
		worldCamera(localX, localY, height, boundsCamera);
		return depthCalculator.projectCameraSpaceCoordinates(boundsCamera);
	}

	static Model occlusionModel(Renderable renderable)
	{
		return occlusionModel(renderable, false);
	}

	static Model occlusionModel(Renderable renderable, boolean zbufRenderer)
	{
		// Static scenery can already be a Model; do not ask that model to generate another.
		if (zbufRenderer && renderable instanceof DynamicObject)
			return ((DynamicObject) renderable).getModelZbuf();
		return renderable instanceof Model ? (Model) renderable : renderable != null ? renderable.getModel() : null;
	}

	private Model sceneryModel(Renderable renderable)
	{
		if (renderable instanceof Model) return (Model) renderable;
		if (!frameModels.containsKey(renderable))
		{
			SceneryModelSnapshot drawn = collectionSnapshot == null ? null : collectionSnapshot.drawnModels.get(renderable);
			Model model = drawn != null ? drawn.model
				: occlusionModel(renderable, collectionSnapshot != null && collectionSnapshot.zbufRenderer);
			frameModels.put(renderable, model);
			if (model != null)
			{
				// Key by object, not by Model: unrelated animations share Model identities.
				frameScenery.put(renderable, drawn != null ? drawn : SceneryModelSnapshot.capture(model));
			}
		}
		return frameModels.get(renderable);
	}

	private ModelGeometry sceneryGeometry(Renderable renderable)
	{
		if (renderable instanceof Model) return staticModelGeometry((Model) renderable);
		Model model = sceneryModel(renderable);
		SceneryModelSnapshot captured = frameScenery.get(renderable);
		return captured != null ? captured.geometry : modelGeometry(model);
	}

	private boolean collectSceneObjectPartOccluders(ObjectRenderablePart part, SceneryPart resolved, String source,
		TileObject owner, boolean boundsAccepted)
	{
		if (part == null || part.renderable == null || part.localPoint == null)
		{
			return false;
		}

		Model model = resolved.model;
		// An absent ZBUF scene model is authoritative: querying the normal model or
		// falling back to its hull can resurrect an invisible construction hotspot.
		if (model == null && part.renderable instanceof DynamicObject
			&& collectionSnapshot != null && collectionSnapshot.zbufRenderer) return true;
		SceneryModelSnapshot captured = resolved.captured;
		byte modelTransparency = captured != null ? captured.transparency : model != null ? model.getTransparency() : 0;
		if (model != null && modelTransparency == (byte) 255) return true;
		ModelGeometry geometry = resolved.geometry;
		if (geometry == null || geometry.vertexCount <= 0 || geometry.faceCount <= 0)
		{
			return false;
		}
		if (visibleModelFaces.length < geometry.faceCount) visibleModelFaces = new boolean[geometry.faceCount];
		if (part.renderable instanceof Model)
		{
			Arrays.fill(visibleModelFaces, 0, geometry.faceCount, false);
			if (geometry.faceTree == null) geometry.faceTree = new SceneryFaceBoundsTree(geometry.verticesX, geometry.verticesY,
				geometry.verticesZ, geometry.faceIndices1, geometry.faceIndices2, geometry.faceIndices3, geometry.faceCount);
			boolean rootAccepted = boundsAccepted && geometry.faceTree.rootMatches(
				geometry.minX, geometry.maxX, geometry.minY, geometry.maxY, geometry.minZ, geometry.maxZ);
			geometry.faceTree.markVisible(node -> projectedModelBoundsIntersectsInterest(part, resolved,
				node.minX, node.maxX, node.minY, node.maxY, node.minZ, node.maxZ), visibleModelFaces, rootAccepted);
		}
		else Arrays.fill(visibleModelFaces, 0, geometry.faceCount, true);

		if (cameraModelVertices.length < geometry.vertexCount)
		{
			cameraModelVertices = new double[geometry.vertexCount][3];
			modelVertexProjected = new boolean[geometry.vertexCount];
			modelScreenVertices = new long[geometry.vertexCount];
		}
		Arrays.fill(modelVertexProjected, 0, geometry.vertexCount, false);
		// Animated colors/alpha must belong to the same capture as the vertices.
		int[] colors1 = captured != null ? captured.colors1 : model.getFaceColors1();
		int[] colors2 = captured != null ? captured.colors2 : model.getFaceColors2();
		int[] colors3 = captured != null ? captured.colors3 : model.getFaceColors3();
		short[] unlitColors = captured != null ? captured.unlitColors : model.getUnlitFaceColors();
		short[] textures = captured != null ? captured.textures : model.getFaceTextures();
		byte[] transparencies = captured != null ? captured.transparencies : model.getFaceTransparencies();
		TextureProvider textureProvider = client.getTextureProvider();
		sceneryFaceColors.brightness(textureProvider != null ? textureProvider.getBrightness() : 0.8d);
		int overrideHue = captured != null ? captured.overrideHue : model.getOverrideHue();
		int overrideSaturation = captured != null ? captured.overrideSaturation : model.getOverrideSaturation();
		int overrideLuminance = captured != null ? captured.overrideLuminance : model.getOverrideLuminance();
		int overrideAmount = captured != null ? captured.overrideAmount : model.getOverrideAmount();
		double near = depthCalculator.sceneNearDepth();
		int baseX = part.localPoint.getX();
		int baseY = part.localPoint.getY();
		// Skipping arbitrary faces creates holes; quality controls the mask/corridor instead.
		for (int face = 0; face < geometry.faceCount; face++)
		{
			if (!visibleModelFaces[face]) continue;
			int transmittance = faceTransmittance(face, transparencies, modelTransparency);
			if (transmittance == 255 || isInvisibleFace(face, colors3, transparencies))
			{
				continue;
			}
			int a = geometry.faceIndices1[face];
			int b = geometry.faceIndices2[face];
			int c = geometry.faceIndices3[face];
			if (a < 0 || b < 0 || c < 0 || a >= geometry.vertexCount || b >= geometry.vertexCount || c >= geometry.vertexCount)
			{
				continue;
			}
			if (!modelVertexProjected[a]) projectModelVertex(resolved, a, baseX, baseY);
			if (!modelVertexProjected[b]) projectModelVertex(resolved, b, baseX, baseY);
			if (!modelVertexProjected[c]) projectModelVertex(resolved, c, baseX, baseY);
			int visible = prepareTriangle(cameraModelVertices[a], cameraModelVertices[b], cameraModelVertices[c],
				modelScreenVertices[a], modelScreenVertices[b], modelScreenVertices[c], near);
			if (visible == 0) continue;
			boolean textured = textures != null && face < textures.length && textures[face] != -1;
			int tintRgb = transmittance > 0 && transmittance < 255
				? sceneryFaceColors.faceTintRgb(face, colors1, colors2, colors3, unlitColors,
					overrideHue, overrideSaturation, overrideLuminance, textured ? 0 : overrideAmount) : 0xFFFFFF;
			TextureSample sample = textured ? frameTextures.computeIfAbsent(Short.toUnsignedInt(textures[face]),
				id -> textureResolver.resolveTextureSample(id, System.currentTimeMillis(), BillboardTextureResolver.SCENE_TEXTURES)) : null;
			TextureUvs uv = null;
			if (sample != null && sample.entry.hasCutouts())
			{
				cutoutUvFaces++;
				uv = captured == null ? textureResolver.computeTextureUvs(model, face)
					: textureResolver.computeTextureUvs(face, geometry.verticesX, geometry.verticesY, geometry.verticesZ,
						geometry.faceIndices1, geometry.faceIndices2, geometry.faceIndices3, captured.textureFaces,
						captured.texIndices1, captured.texIndices2, captured.texIndices3);
			}
			emitTriangles(visible, source, transmittance, tintRgb, owner, 0f, null, sample, uv);
		}
		return true;
	}

	static boolean isInvisibleFace(int face, int[] colors3, byte[] transparencies)
	{
		return BillboardColorUtils.isInvisibleFace(face, colors3, transparencies);
	}

	static int faceTransmittance(int face, byte[] transparencies)
	{
		return transparencies != null && face >= 0 && face < transparencies.length ? transparencies[face] & 0xFF : 0;
	}

	static int faceTransmittance(int face, byte[] transparencies, byte modelTransparency)
	{
		// Match RuneLite's ModelUploader: model opacity is separate from face opacity.
		if (modelTransparency == (byte) 255) return 255;
		int faceTransparency = faceTransmittance(face, transparencies);
		int modelValue = modelTransparency & 255;
		return modelValue > 0 && faceTransparency < 253
			? faceTransparency + (((253 - faceTransparency) * modelValue) >> 8) : faceTransparency;
	}

	static int modelWorldHeight(int baseHeight, float vertexY)
	{
		// Model Y and absolute scene height both increase downward.
		return baseHeight + Math.round(vertexY);
	}

	private void projectModelVertex(SceneryPart part, int vertex, int baseX, int baseY)
	{
		ModelGeometry geometry = part.geometry;
		modelVertexProjected[vertex] = true;
		cameraModelVertices[vertex][2] = Double.NaN;
		modelScreenVertices[vertex] = INVALID_CAMERA_POINT;
		float x = geometry.verticesX[vertex];
		float y = geometry.verticesY[vertex];
		float z = geometry.verticesZ[vertex];
		if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z))
		{
			return;
		}
		int localX = baseX + part.rotation.x(x, z);
		int localY = baseY + part.rotation.z(x, z);
		int height = part.rotation.height(part.baseHeight, y);
		worldCamera(localX, localY, height, cameraModelVertices[vertex]);
		modelScreenVertices[vertex] = depthCalculator.projectCameraSpaceCoordinates(cameraModelVertices[vertex]);
		projectedVertices++;
	}
	/** Static model arrays can be shared by adjacent scenery in the same client-thread collection. */
	private ModelGeometry staticModelGeometry(Model model)
	{
		if (model != lastStaticModel)
		{
			lastStaticGeometry = modelGeometry(model);
			lastStaticModel = model;
		}
		return lastStaticGeometry;
	}

	private ModelGeometry modelGeometry(Model model)
	{
		if (model == null)
		{
			return null;
		}
		ModelGeometry cached = modelGeometryCache.get(model);
		if (cached != null && cached.matches(model))
		{
			return cached;
		}

		ModelGeometry geometry = ModelGeometry.from(model);
		if (modelGeometryCache.size() >= MAX_MODEL_GEOMETRY_CACHE_SIZE)
		{
			modelGeometryCache.clear();
		}
		modelGeometryCache.put(model, geometry);
		return geometry;
	}

	private void worldCamera(int x, int y, int height, double[] out)
	{
		float[] point = nested() ? resolveGeometry(x, y, height) : null;
		if (nested() && point == null) { Arrays.fill(out, Double.NaN); return; }
		depthCalculator.cameraSpace(point == null ? x : Math.round(point[0]),
			point == null ? y : Math.round(point[2]), point == null ? height : Math.round(point[1]), out);
	}

	void addMeshTriangle(double[] a, double[] b, double[] c, String source,
		int transmittance, int tint, TileObject owner, float bias)
	{
		addMeshTriangle(a, b, c, source, transmittance, tint, owner, bias, null, null, null);
	}

	void addMeshTriangle(double[] a, double[] b, double[] c, String source, int transmittance, int tint,
		TileObject owner, float bias, TerrainSurface surface, TextureSample texture, TextureUvs uv)
	{
		int visible = prepareTriangle(a, b, c, INVALID_CAMERA_POINT, INVALID_CAMERA_POINT, INVALID_CAMERA_POINT,
			depthCalculator.sceneNearDepth());
		emitTriangles(visible, source, transmittance, tint, owner, bias, surface, texture, uv);
	}

	private int prepareTriangle(double[] a, double[] b, double[] c, long pa, long pb, long pc, double near)
	{
		triangleCount = 0;
		if (!finiteVertex(a) || !finiteVertex(b) || !finiteVertex(c)) return 0;
		if (a[2] >= near && b[2] >= near && c[2] >= near)
		{
			if (pa == INVALID_CAMERA_POINT) pa = depthCalculator.projectCameraSpaceCoordinates(a);
			if (pb == INVALID_CAMERA_POINT) pb = depthCalculator.projectCameraSpaceCoordinates(b);
			if (pc == INVALID_CAMERA_POINT) pc = depthCalculator.projectCameraSpaceCoordinates(c);
			if (!visibleTriangle(pa, pb, pc)) return 0;
			addTriangleVertex(a, pa, 0, 0, 0);
			addTriangleVertex(b, pb, 1, 1, 0);
			addTriangleVertex(c, pc, 2, 2, 0);
			return 1 << 1;
		}
		if (a[2] < near && b[2] < near && c[2] < near) return 0;
		triangleInput[0] = a;
		triangleInput[1] = b;
		triangleInput[2] = c;
		for (int i = 0; i < 3; i++)
		{
			int previousIndex = (i + 2) % 3;
			double[] previous = triangleInput[previousIndex], current = triangleInput[i];
			boolean previousInside = previous[2] >= near, inside = current[2] >= near;
			if (previousInside != inside)
			{
				double fraction = (near - previous[2]) / (current[2] - previous[2]);
				for (int axis = 0; axis < 2; axis++)
				{
					clipVertex[axis] = previous[axis] + fraction * (current[axis] - previous[axis]);
				}
				clipVertex[2] = near;
				addTriangleVertex(clipVertex, INVALID_CAMERA_POINT, previousIndex, i, fraction);
			}
			if (inside) addTriangleVertex(current, i == 0 ? pa : i == 1 ? pb : pc, i, i, 0);
		}
		int visible = 0;
		long first = triangleScreen[0];
		if (first == INVALID_CAMERA_POINT) return 0;
		for (int i = 1; i < triangleCount - 1; i++)
		{
			if (visibleTriangle(first, triangleScreen[i], triangleScreen[i + 1]))
			{
				visible |= 1 << i;
			}
		}
		return visible;
	}

	private boolean visibleTriangle(long a, long b, long c)
	{
		if (a == INVALID_CAMERA_POINT || b == INVALID_CAMERA_POINT || c == INVALID_CAMERA_POINT) return false;
		int x0 = screenX(a), y0 = screenY(a);
		int x1 = screenX(b), y1 = screenY(b);
		int x2 = screenX(c), y2 = screenY(c);
		return !isBackFace(x0, y0, x1, y1, x2, y2) && intersectsProjectedBounds(
			Math.min(x0, Math.min(x1, x2)), Math.min(y0, Math.min(y1, y2)),
			Math.max(x0, Math.max(x1, x2)), Math.max(y0, Math.max(y1, y2)));
	}

	private static boolean finiteVertex(double[] vertex)
	{
		return Double.isFinite(vertex[0]) && Double.isFinite(vertex[1]) && Double.isFinite(vertex[2]);
	}

	private void addTriangleVertex(double[] vertex, long projected, int from, int to, double fraction)
	{
		int index = triangleCount++;
		triangleScreen[index] = projected != INVALID_CAMERA_POINT ? projected : depthCalculator.projectCameraSpaceCoordinates(vertex);
		triangleDepth[index] = vertex[2];
		edgeFrom[index] = from;
		edgeTo[index] = to;
		edgeFraction[index] = fraction;
	}

	private void emitTriangles(int visible, String source, int transmittance, int tint, TileObject owner,
		float bias, TerrainSurface surface, TextureSample texture, TextureUvs uv)
	{
		if (visible == 0) return;
		boolean nativeGpuTexture = uv != null && depthCalculator.nativeGpuRenderer();
		if (uv != null)
		{
			faceUvs[0] = uv.u0; faceUvs[1] = uv.v0;
			faceUvs[2] = uv.u1; faceUvs[3] = uv.v1;
			faceUvs[4] = uv.u2; faceUvs[5] = uv.v2;
			// Quantize the original GPU UVs before interpolating any clipped vertices.
			for (int i = 0; i < faceUvs.length; i++)
			{
				if (!Double.isFinite(faceUvs[i])) return;
				if (nativeGpuTexture) faceUvs[i] = (short) (faceUvs[i] * 256) / 256d;
			}
			for (int i = 0; i < triangleCount; i++)
			{
				for (int axis = 0; axis < 2; axis++)
				{
					double from = faceUvs[2 * edgeFrom[i] + axis];
					double to = faceUvs[2 * edgeTo[i] + axis];
					triangleUvs[i][axis] = from + edgeFraction[i] * (to - from);
				}
			}
		}
		for (int remaining = visible; remaining != 0; remaining &= remaining - 1)
		{
			int i = Integer.numberOfTrailingZeros(remaining);
			long p0 = triangleScreen[0], p1 = triangleScreen[i], p2 = triangleScreen[i + 1];
			float d0 = (float) triangleDepth[0], d1 = (float) triangleDepth[i], d2 = (float) triangleDepth[i + 1];
			if (!Float.isFinite(d0) || !Float.isFinite(d1) || !Float.isFinite(d2)) continue;
			BillboardOcclusionMask.Occluder o = acquireTriangle();
			o.setTriangle(screenX(p0), screenY(p0), d0, screenX(p1), screenY(p1), d1,
				screenX(p2), screenY(p2), d2, source, transmittance, tint, owner);
			o.depthOffset = bias;
			o.terrain = surface;
			o.excludeThirdWeightZero = i > 1;
			if (uv != null) o.cutout(texture, triangleUvs[0], triangleUvs[i], triangleUvs[i + 1], nativeGpuTexture);
			worldOccluders.add(o);
		}
	}

	private TerrainGeometry terrainGeometry(Tile tile)
	{
		SceneTileModel model = tile.getSceneTileModel();
		SceneTilePaint paint = tile.getSceneTilePaint();
		if (model == null && (paint == null || paint.getNeColor() == HIDDEN_TILE_COLOR))
		{
			terrainGeometryCache.remove(tile);
			return null;
		}
		LocalPoint point = tile.getLocalLocation();
		if (point == null) return null;

		TerrainGeometry cached = terrainGeometryCache.get(tile);
		if (cached != null && cached.matches(model, paint))
		{
			return cached;
		}

		TerrainGeometry geometry = model != null
			? buildTerrainModelGeometry(model)
			: buildTerrainPaintGeometry(tile, point, paint);
		terrainGeometryCache.put(tile, geometry);
		return geometry;
	}

	private TerrainGeometry buildTerrainPaintGeometry(Tile tile, LocalPoint localPoint, SceneTilePaint paint)
	{
		int size = BillboardConstants.LOCAL_TILE_SIZE;
		int halfSize = size / 2;
		int x = localPoint.getX() - halfSize;
		int y = localPoint.getY() - halfSize;
		// Read the same corners as the uploader; Perspective adds bridge adjustments
		// intended for entities standing on tiles, not the tile's own surface.
		Scene scene = collectionView.getScene();
		if (scene == null) return TerrainGeometry.empty(null, paint);
		Point location = tile.getSceneLocation();
		if (location == null) return TerrainGeometry.empty(null, paint);
		int[][][] heights = scene.getTileHeights();
		int plane = tile.getRenderLevel();
		if (heights == null || plane < 0 || plane >= heights.length || heights[plane] == null)
			return TerrainGeometry.empty(null, paint);
		int tileX = extendedSceneCoordinate(location.getX(), heights[plane].length - 1,
			scene.getWorldViewId() == WorldView.TOPLEVEL);
		if (tileX < 0 || tileX + 1 >= heights[plane].length || heights[plane][tileX] == null
			|| heights[plane][tileX + 1] == null) return TerrainGeometry.empty(null, paint);
		int tileY = extendedSceneCoordinate(location.getY(), heights[plane][tileX].length - 1,
			scene.getWorldViewId() == WorldView.TOPLEVEL);
		if (tileY < 0 || tileY + 1 >= heights[plane][tileX].length
			|| tileY + 1 >= heights[plane][tileX + 1].length) return TerrainGeometry.empty(null, paint);
		int swHeight = heights[plane][tileX][tileY];
		int seHeight = heights[plane][tileX + 1][tileY];
		int neHeight = heights[plane][tileX + 1][tileY + 1];
		int nwHeight = heights[plane][tileX][tileY + 1];
		List<WorldTriangle> triangles = new ArrayList<>(2);
		triangles.add(new WorldTriangle(x + size, y + size, neHeight, x, y + size, nwHeight, x + size, y, seHeight));
		triangles.add(new WorldTriangle(x, y, swHeight, x + size, y, seHeight, x, y + size, nwHeight));
		return new TerrainGeometry(null, paint, triangles);
	}

	private TerrainGeometry buildTerrainModelGeometry(SceneTileModel model)
	{
		int[] vertexX = model.getVertexX();
		int[] vertexY = model.getVertexY();
		int[] vertexZ = model.getVertexZ();
		int[] faceX = model.getFaceX();
		int[] faceY = model.getFaceY();
		int[] faceZ = model.getFaceZ();
		if (vertexX == null || vertexY == null || vertexZ == null || faceX == null || faceY == null || faceZ == null)
		{
			return TerrainGeometry.empty(model, null);
		}

		int faceCount = Math.min(faceX.length, Math.min(faceY.length, faceZ.length));
		int[] triangleColors = model.getTriangleColorA();
		int vertexCount = Math.min(vertexX.length, Math.min(vertexY.length, vertexZ.length));
		List<WorldTriangle> triangles = new ArrayList<>(faceCount);
		for (int face = 0; face < faceCount; face++)
		{
			if (triangleColors != null && face < triangleColors.length && triangleColors[face] == HIDDEN_TILE_COLOR) continue;
			int a = faceX[face];
			int b = faceY[face];
			int c = faceZ[face];
			if (a < 0 || b < 0 || c < 0 || a >= vertexCount || b >= vertexCount || c >= vertexCount)
			{
				continue;
			}

			triangles.add(new WorldTriangle(
				vertexX[a], vertexZ[a], vertexY[a],
				vertexX[b], vertexZ[b], vertexY[b],
				vertexX[c], vertexZ[c], vertexY[c]
			));
		}
		return new TerrainGeometry(model, null, triangles);
	}

	private void addTerrainTriangleOccluder(WorldTriangle triangle, TerrainSurface surface, String source)
	{
		worldCamera(triangle.x0, triangle.y0, triangle.z0, terrainCamera[0]);
		worldCamera(triangle.x1, triangle.y1, triangle.z1, terrainCamera[1]);
		worldCamera(triangle.x2, triangle.y2, triangle.z2, terrainCamera[2]);
		addMeshTriangle(terrainCamera[0], terrainCamera[1], terrainCamera[2], source, 0, 0xFFFFFF, null,
			nested() || surface.upperSurface ? 0f : TERRAIN_OCCLUSION_DEPTH_BIAS, surface, null, null);
	}

	public static boolean isUnevenTerrainTriangle(int height0, int height1, int height2)
	{
		return height0 != height1 || height1 != height2;
	}

	private static String terrainOccluderSource(int plane)
	{
		return plane >= 0 && plane < TERRAIN_OCCLUDER_SOURCES.length
			? TERRAIN_OCCLUDER_SOURCES[plane]
			: "terrain";
	}

	/**
	 * RuneLite's scene rasterizer culls triangles with the opposite screen
	 * winding. Reusing that winding convention here prevents backfaces from
	 * entering the software occlusion mask when the camera is inside scenery.
	 */
	static boolean isBackFace(Point p0, Point p1, Point p2)
	{
		if (p0 == null || p1 == null || p2 == null)
		{
			return true;
		}

		return isBackFace(p0.getX(), p0.getY(), p1.getX(), p1.getY(), p2.getX(), p2.getY());
	}

	private static boolean isBackFace(int x0, int y0, int x1, int y1, int x2, int y2)
	{
		long abx = (long) x1 - x0;
		long aby = (long) y1 - y0;
		long acx = (long) x2 - x0;
		long acy = (long) y2 - y0;
		return (abx * acy) - (aby * acx) >= 0L;
	}

	public static boolean isForwardOccluderDepth(double depth)
	{
		return Double.isFinite(depth) && depth > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH;
	}

	private FallbackDepths fallbackDepths(TileObject tileObject, ObservedTileObject observed, BillboardOcclusionQuality quality)
	{
		LocalPoint localPoint = tileObject.getLocalLocation();
		if (localPoint == null)
		{
			return FallbackDepths.invalid();
		}

		double furthest = Double.NEGATIVE_INFINITY;
		double[] partDepths = observed != null ? new double[observed.parts.size()] : new double[0];
		if (observed != null && !observed.parts.isEmpty())
		{
			for (int partIndex = 0; partIndex < observed.parts.size(); partIndex++)
			{
				double depth = conservativeModelVertexDepth(observed.parts.get(partIndex), sceneryParts[partIndex].baseHeight, quality.vertexStride());
				partDepths[partIndex] = depth;
				if (Double.isFinite(depth))
				{
					furthest = Math.max(furthest, depth);
				}
			}
		}

		double fallbackDepth = Double.isFinite(furthest)
			? furthest
			: worldDepth(localPoint.getX(), localPoint.getY(), tileObject.getZ());
		return new FallbackDepths(fallbackDepth, partDepths);
	}

	private double conservativeModelVertexDepth(ObjectRenderablePart part, int baseHeight, int vertexStride)
	{
		if (part == null || part.renderable == null || part.localPoint == null)
		{
			return Double.NaN;
		}

		ModelGeometry geometry = sceneryGeometry(part.renderable);
		if (geometry == null || geometry.vertexCount <= 0)
		{
			return worldDepth(part.localPoint.getX(), part.localPoint.getY(),
				baseHeight - Math.max(0, part.renderable.getModelHeight() / 2.0d));
		}

		float[] verticesX = geometry.verticesX;
		float[] verticesY = geometry.verticesY;
		float[] verticesZ = geometry.verticesZ;
		if (verticesX == null || verticesY == null || verticesZ == null)
		{
			return worldDepth(part.localPoint.getX(), part.localPoint.getY(),
				baseHeight - Math.max(0, part.renderable.getModelHeight() / 2.0d));
		}

		int vertexCount = geometry.vertexCount;
		int stride = Math.max(1, vertexStride);
		// A fallback hull has screen-space coverage but no per-pixel world position. Using
		// its nearest vertex as a constant depth assigns the closest corner to the whole
		// shape and clips billboards that are actually in front of the wall. Prefer the
		// furthest sampled vertex: ambiguous intersections remain visible, while objects
		// definitely behind the complete hull are still occluded.
		double furthest = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < vertexCount; i += stride)
		{
			double depth = modelVertexDepth(part, baseHeight, verticesX[i], verticesY[i], verticesZ[i]);
			if (Double.isFinite(depth))
			{
				furthest = Math.max(furthest, depth);
			}
		}

		if (stride > 1 && vertexCount > 0)
		{
			double depth = modelVertexDepth(part, baseHeight, verticesX[vertexCount - 1], verticesY[vertexCount - 1], verticesZ[vertexCount - 1]);
			if (Double.isFinite(depth))
			{
				furthest = Math.max(furthest, depth);
			}
		}

		return Double.isFinite(furthest)
			? furthest
			: worldDepth(part.localPoint.getX(), part.localPoint.getY(),
				baseHeight - Math.max(0, part.renderable.getModelHeight() / 2.0d));
	}

	private boolean addFallbackWorldOccluder(Shape shape, ObjectRenderablePart part, int baseHeight, double flatDepth,
		String source, TileObject owner)
	{
		if (shape == null || shape.getBounds().isEmpty() || part == null || part.localPoint == null || part.renderable == null)
		{
			return addWorldOccluder(shape, flatDepth, source, owner);
		}
		if (cameraInsideWorldBounds(part, baseHeight) || fallbackCrossesNearPlane(part, baseHeight))
		{
			return false;
		}

		int modelHeight = Math.max(0, part.renderable.getModelHeight());
		Point basePoint = worldCanvas(part.localPoint.getX(), part.localPoint.getY(), baseHeight);
		Point topPoint = worldCanvas(part.localPoint.getX(), part.localPoint.getY(), baseHeight - modelHeight);
		double baseDepth = worldDepth(part.localPoint.getX(), part.localPoint.getY(), baseHeight);
		double topDepth = worldDepth(part.localPoint.getX(), part.localPoint.getY(), baseHeight - modelHeight);
		String verticalSource = debugLoggingEnabled && basePoint != null && topPoint != null
			? source + " verticalBase=" + basePoint.getY() + ":" + Math.round(baseDepth)
				+ " verticalTop=" + topPoint.getY() + ":" + Math.round(topDepth)
			: source;
		BillboardOcclusionMask.Occluder occluder = basePoint != null && topPoint != null
			? BillboardOcclusionMask.Occluder.vertical(
				shape,
				basePoint.getY(), (float) baseDepth,
				topPoint.getY(), (float) topDepth,
				verticalSource, owner)
			: null;
		if (occluder == null || !isForwardOccluderDepth(baseDepth) || !isForwardOccluderDepth(topDepth))
		{
			return addWorldOccluder(shape, flatDepth, source, owner);
		}
		if (interest.bounds() != null && !interest.intersects(shape.getBounds()))
		{
			return false;
		}

		worldOccluders.add(occluder);
		return true;
	}

	private double modelVertexDepth(ObjectRenderablePart part, int baseHeight, float vertexX, float vertexY, float vertexZ)
	{
		if (!Float.isFinite(vertexX) || !Float.isFinite(vertexY) || !Float.isFinite(vertexZ))
		{
			return Double.NaN;
		}

		LocalPoint base = part.localPoint;
		int x = Math.round(base.getX() + SceneryModelRotation.x(part.modelOrientation, vertexX, vertexZ));
		int y = Math.round(base.getY() + SceneryModelRotation.z(part.modelOrientation, vertexX, vertexZ));
		return worldDepth(x, y, modelWorldHeight(baseHeight, vertexY));
	}

	private int partBaseHeight(ObjectRenderablePart part)
	{
		return part.worldHeight != Integer.MIN_VALUE ? part.worldHeight
			: tileHeightAt(part.localPoint.getX(), part.localPoint.getY(), part.plane);
	}

	private boolean fallbackCrossesNearPlane(ObjectRenderablePart part, int baseHeight)
	{
		ModelGeometry g = sceneryGeometry(part.renderable);
		double[] point = terrainCamera[0];
		for (int i = 0; i < 8; i++)
		{
			float x = g != null && g.hasBounds ? ((i & 1) == 0 ? g.minX : g.maxX) : ((i & 1) == 0 ? -64 : 64);
			float z = g != null && g.hasBounds ? ((i & 2) == 0 ? g.minZ : g.maxZ) : ((i & 2) == 0 ? -64 : 64);
			float y = g != null && g.hasBounds ? ((i & 4) == 0 ? g.minY : g.maxY) : ((i & 4) == 0 ? -Math.max(1, part.renderable.getModelHeight()) : 0);
			worldCamera(part.localPoint.getX() + Math.round(SceneryModelRotation.x(part.modelOrientation, x, z)),
				part.localPoint.getY() + Math.round(SceneryModelRotation.z(part.modelOrientation, x, z)), modelWorldHeight(baseHeight, y), point);
			if (!Double.isFinite(point[2]) || point[2] < depthCalculator.sceneNearDepth()) return true;
		}
		return false;
	}

	private boolean cameraInsideWorldBounds(ObjectRenderablePart part, int baseHeight)
	{
		// Child scenes can be translated and rotated; source coordinates cannot
		// be compared with the main camera. Exact faces remain authoritative.
		if (nested()) return false;
		if (part == null || part.localPoint == null)
		{
			return false;
		}

		double cameraX = cameraX();
		double cameraY = cameraY();
		double cameraZ = cameraZ();
		if (!Double.isFinite(cameraX) || !Double.isFinite(cameraY) || !Double.isFinite(cameraZ))
		{
			return false;
		}

		ModelGeometry geometry = sceneryGeometry(part.renderable);
		double minX = -BillboardConstants.LOCAL_TILE_SIZE / 2.0d;
		double maxX = BillboardConstants.LOCAL_TILE_SIZE / 2.0d;
		double minY = -Math.max(1, part.renderable != null ? part.renderable.getModelHeight() : 0);
		double maxY = 0.0d;
		double minZ = minX;
		double maxZ = maxX;
		if (geometry != null && geometry.hasBounds)
		{
			minX = geometry.minX;
			maxX = geometry.maxX;
			minY = geometry.minY;
			maxY = geometry.maxY;
			minZ = geometry.minZ;
			maxZ = geometry.maxZ;
		}

		return isCameraInsideWorldBounds(
			cameraX, cameraY, cameraZ,
			part.localPoint.getX(), part.localPoint.getY(), baseHeight, part.modelOrientation,
			minX, maxX, minY, maxY, minZ, maxZ);
	}

	static boolean isCameraInsideWorldBounds(
		double cameraX, double cameraY, double cameraZ,
		double baseX, double baseY, double baseHeight, int orientation,
		double minX, double maxX, double minY, double maxY, double minZ, double maxZ)
	{
		if (!Double.isFinite(cameraX) || !Double.isFinite(cameraY) || !Double.isFinite(cameraZ)
			|| !Double.isFinite(baseX) || !Double.isFinite(baseY) || !Double.isFinite(baseHeight)
			|| !Double.isFinite(minX) || !Double.isFinite(maxX) || !Double.isFinite(minY) || !Double.isFinite(maxY)
			|| !Double.isFinite(minZ) || !Double.isFinite(maxZ))
		{
			return false;
		}

		int angle = orientation & 2047;
		double sin = Perspective.SINEF[angle];
		double cos = Perspective.COSINEF[angle];
		double dx = cameraX - baseX;
		double dy = cameraY - baseY;
		double modelX = (dx * cos) - (dy * sin);
		double modelZ = (dx * sin) + (dy * cos);
		double modelY = cameraZ - baseHeight;
		return modelX >= minX - CAMERA_INSIDE_EPSILON && modelX <= maxX + CAMERA_INSIDE_EPSILON
			&& modelZ >= minZ - CAMERA_INSIDE_EPSILON && modelZ <= maxZ + CAMERA_INSIDE_EPSILON
			&& modelY >= minY - CAMERA_INSIDE_EPSILON && modelY <= maxY + CAMERA_INSIDE_EPSILON;
	}

	private int tileHeightAt(int localX, int localY, int plane)
	{
		if (nested()) return collectionView.getTileHeight(localX, localY, plane);
		return Perspective.getTileHeight(client, new LocalPoint(localX, localY), plane);
	}

	private double cameraX()
	{
		// Perspective.localToCanvas uses integer camera coordinates on CPU and
		// fixed-point coordinates on GPU; bounds checks must use the same side.
		return client.isGpu() ? client.getCameraFpX() : client.getCameraX();
	}

	private double cameraY()
	{
		return client.isGpu() ? client.getCameraFpY() : client.getCameraY();
	}

	private double cameraZ()
	{
		return client.isGpu() ? client.getCameraFpZ() : client.getCameraZ();
	}

	private int occlusionInterestMargin()
	{
		BillboardOcclusionQuality quality = BillboardOcclusionQuality.normalize(config.billboardOcclusionQuality());
		return Math.max(0, quality.sampleStep());
	}

	private boolean isPlaneEligible(int targetPlane)
	{
		if (config.renderBillboardsOnAllPlanes())
		{
			return true;
		}

		Player localPlayer = client.getLocalPlayer();
		return localPlayer != null && BillboardPlaneUtils.shouldRenderTargetPlane(localPlayer.getWorldView().getPlane(), targetPlane);
	}

	static final class RoofClassification
	{
		final RoofClassificationKind kind;
		final int roofId;
		final int supportingPlaneFlags;
		final int tileFlags;
		final boolean visibleBelow;
		final boolean underRoof;

		private RoofClassification(RoofClassificationKind kind, int roofId, int supportingPlaneFlags, int tileFlags, boolean visibleBelow)
		{
			this.kind = kind;
			this.roofId = roofId;
			this.supportingPlaneFlags = supportingPlaneFlags;
			this.tileFlags = tileFlags;
			this.visibleBelow = visibleBelow;
			this.underRoof = (supportingPlaneFlags & Constants.TILE_FLAG_UNDER_ROOF) != 0;
		}

		static RoofClassification nonRoof(int roofId, int supportingPlaneFlags, int tileFlags, boolean visibleBelow)
		{
			return new RoofClassification(RoofClassificationKind.NON_ROOF, roofId, supportingPlaneFlags, tileFlags, visibleBelow);
		}

		static RoofClassification roof(int roofId, int supportingPlaneFlags, int tileFlags, boolean visibleBelow)
		{
			return new RoofClassification(RoofClassificationKind.ROOF, roofId, supportingPlaneFlags, tileFlags, visibleBelow);
		}

		static RoofClassification unknown()
		{
			return new RoofClassification(RoofClassificationKind.UNKNOWN, -1, 0, 0, false);
		}

	}

	enum RoofClassificationKind
	{
		NON_ROOF,
		ROOF,
		UNKNOWN
	}

	@RequiredArgsConstructor
	enum UpperPlaneVisibility
	{
		CURRENT_PLANE(true, "current-plane"),
		BRIDGE(true, "bridge-linked"),
		NON_ROOF(true, "upper-non-roof"),
		RENDERED_ROOF(true, "upper-roof-rendered"),
		UNRENDERED_ROOF(false, "upper-roof-not-rendered"),
		UNKNOWN_METADATA(true, "upper-roof-metadata-unknown"),
		UNKNOWN_RENDERER_VISIBILITY(true, "upper-roof-visibility-unavailable"),
		RENDERER_HIDDEN(false, "renderer-hidden-floor-or-roof");

		final boolean accepted;
		private final String reason;
	}

	private static final class ModelRotation
	{
		private boolean gpuStatic, noRotation;
		private int sin, cos;
		private float sinFloat, cosFloat;

		void set(int orientation, boolean gpuStatic)
		{
			int angle = orientation & 2047;
			this.gpuStatic = gpuStatic;
			noRotation = angle == 0;
			if (gpuStatic)
			{
				sin = Perspective.SINE[angle];
				cos = Perspective.COSINE[angle];
			}
			else
			{
				sinFloat = Perspective.SINEF[angle];
				cosFloat = Perspective.COSINEF[angle];
			}
		}

		int x(float x, float z)
		{
			if (noRotation) return gpuStatic ? (int) x : Math.round(x);
			return gpuStatic ? ((int) z * sin + (int) x * cos) >> 16 : Math.round(x * cosFloat + z * sinFloat);
		}

		int z(float x, float z)
		{
			if (noRotation) return gpuStatic ? (int) z : Math.round(z);
			return gpuStatic ? ((int) z * cos - (int) x * sin) >> 16 : Math.round(z * cosFloat - x * sinFloat);
		}

		int height(int base, float y)
		{
			return gpuStatic ? base + (int) y : modelWorldHeight(base, y);
		}
	}

	private static final class SceneryPart
	{
		private final ModelRotation rotation = new ModelRotation();
		private int baseHeight;
		private Model model;
		private SceneryModelSnapshot captured;
		private ModelGeometry geometry;

		private void clear()
		{
			model = null;
			captured = null;
			geometry = null;
		}
	}

	static final class TileCandidate
	{
		private Tile tile;
		private int sourcePlane;
		private boolean bridgeLinked;
		private boolean terrainEligible;
		private RoofClassification roof;

		private void reset(Tile tile, int sourcePlane, boolean bridgeLinked, boolean terrainEligible)
		{
			this.tile = tile;
			this.sourcePlane = sourcePlane;
			this.bridgeLinked = bridgeLinked;
			this.terrainEligible = terrainEligible;
			this.roof = null;
		}

		private void clear()
		{
			tile = null;
			roof = null;
		}

		static TileCandidate direct(Tile tile, int sourcePlane, boolean terrainEligible)
		{
			TileCandidate candidate = new TileCandidate();
			candidate.reset(tile, sourcePlane, false, terrainEligible);
			return candidate;
		}

		static TileCandidate bridge(Tile tile, int sourcePlane)
		{
			TileCandidate candidate = new TileCandidate();
			candidate.reset(tile, sourcePlane, true, false);
			return candidate;
		}

		private void markDirect(int directSourcePlane, boolean directTerrainEligible)
		{
			sourcePlane = directSourcePlane;
			bridgeLinked = false;
			terrainEligible |= directTerrainEligible;
		}

		private boolean isUpperDirectPlane(int currentPlane)
		{
			return !bridgeLinked && sourcePlane > currentPlane;
		}
	}

	private static final class TerrainGeometry
	{
		private final SceneTileModel model;
		private final SceneTilePaint paint;
		private final List<WorldTriangle> triangles;
		private final boolean hasBounds;
		private final int minX;
		private final int maxX;
		private final int minY;
		private final int maxY;
		private final int minHeight;
		private final int maxHeight;

		private TerrainGeometry(SceneTileModel model, SceneTilePaint paint, List<WorldTriangle> triangles)
		{
			this.model = model;
			this.paint = paint;
			this.triangles = triangles;
			int minX = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int minY = Integer.MAX_VALUE;
			int maxY = Integer.MIN_VALUE;
			int minHeight = Integer.MAX_VALUE;
			int maxHeight = Integer.MIN_VALUE;
			for (WorldTriangle triangle : triangles)
			{
				minX = Math.min(minX, Math.min(triangle.x0, Math.min(triangle.x1, triangle.x2)));
				maxX = Math.max(maxX, Math.max(triangle.x0, Math.max(triangle.x1, triangle.x2)));
				minY = Math.min(minY, Math.min(triangle.y0, Math.min(triangle.y1, triangle.y2)));
				maxY = Math.max(maxY, Math.max(triangle.y0, Math.max(triangle.y1, triangle.y2)));
				minHeight = Math.min(minHeight, Math.min(triangle.z0, Math.min(triangle.z1, triangle.z2)));
				maxHeight = Math.max(maxHeight, Math.max(triangle.z0, Math.max(triangle.z1, triangle.z2)));
			}
			this.hasBounds = minX != Integer.MAX_VALUE;
			this.minX = minX;
			this.maxX = maxX;
			this.minY = minY;
			this.maxY = maxY;
			this.minHeight = minHeight;
			this.maxHeight = maxHeight;
		}

		private static TerrainGeometry empty(SceneTileModel model, SceneTilePaint paint)
		{
			return new TerrainGeometry(model, paint, Collections.emptyList());
		}

		private boolean matches(SceneTileModel model, SceneTilePaint paint)
		{
			return this.model == model && this.paint == paint;
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class FallbackDepths
	{
		private final double fallbackDepth;
		private final double[] partDepths;

		private static FallbackDepths invalid()
		{
			return new FallbackDepths(Double.NaN, new double[0]);
		}

		private double partDepth(int partIndex)
		{
			if (partIndex < 0 || partIndex >= partDepths.length || !Double.isFinite(partDepths[partIndex]))
			{
				return fallbackDepth;
			}
			return partDepths[partIndex];
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class ShapeFallbackResult
	{
		private static final ShapeFallbackResult UNHANDLED = new ShapeFallbackResult(false, false);
		private final boolean handled;
		private final boolean added;

		private static ShapeFallbackResult unhandled()
		{
			return UNHANDLED;
		}

		private static ShapeFallbackResult handled(boolean added)
		{
			return new ShapeFallbackResult(true, added);
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class CachedFallbackShapes
	{
		private final int modelSignature;
		private final Shape first;
		private final Shape second;

	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class CameraProjectionState
	{
		private final int cameraX;
		private final int cameraY;
		private final int cameraZ;
		private final int pitch;
		private final int yaw;
		private final int zoom;
		private final int viewportX;
		private final int viewportY;
		private final int viewportWidth;
		private final int viewportHeight;

		@Override
		public boolean equals(Object other)
		{
			if (!(other instanceof CameraProjectionState))
			{
				return false;
			}
			CameraProjectionState state = (CameraProjectionState) other;
			return cameraX == state.cameraX
				&& cameraY == state.cameraY
				&& cameraZ == state.cameraZ
				&& pitch == state.pitch
				&& yaw == state.yaw
				&& zoom == state.zoom
				&& viewportX == state.viewportX
				&& viewportY == state.viewportY
				&& viewportWidth == state.viewportWidth
				&& viewportHeight == state.viewportHeight;
		}

		@Override
		public int hashCode()
		{
			int result = cameraX;
			result = (31 * result) + cameraY;
			result = (31 * result) + cameraZ;
			result = (31 * result) + pitch;
			result = (31 * result) + yaw;
			result = (31 * result) + zoom;
			result = (31 * result) + viewportX;
			result = (31 * result) + viewportY;
			result = (31 * result) + viewportWidth;
			return (31 * result) + viewportHeight;
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	static final class ModelGeometry
	{
		private SceneryFaceBoundsTree faceTree;
		private final float[] verticesX;
		private final float[] verticesY;
		private final float[] verticesZ;
		private final int[] faceIndices1;
		private final int[] faceIndices2;
		private final int[] faceIndices3;
		final int vertexCount;
		final int faceCount;
		final boolean hasBounds;
		final float minX;
		final float maxX;
		final float minY;
		final float maxY;
		final float minZ;
		final float maxZ;

		static ModelGeometry from(Model model)
		{
			return from(model, false, null);
		}

		static ModelGeometry copyOf(Model model, ModelGeometry previous)
		{
			return from(model, true, previous);
		}

		private static ModelGeometry from(Model model, boolean copy, ModelGeometry previous)
		{
			float[] x = model.getVerticesX();
			float[] y = model.getVerticesY();
			float[] z = model.getVerticesZ();
			int[] f1 = model.getFaceIndices1();
			int[] f2 = model.getFaceIndices2();
			int[] f3 = model.getFaceIndices3();
			int vertexCount = x == null || y == null || z == null
				? 0
				: Math.min(model.getVerticesCount(), Math.min(x.length, Math.min(y.length, z.length)));
			int faceCount = f1 == null || f2 == null || f3 == null
				? 0
				: Math.min(model.getFaceCount(), Math.min(f1.length, Math.min(f2.length, f3.length)));
			if (copy)
			{
				x = copyVertices(x, vertexCount, previous == null ? null : previous.verticesX);
				y = copyVertices(y, vertexCount, previous == null ? null : previous.verticesY);
				z = copyVertices(z, vertexCount, previous == null ? null : previous.verticesZ);
				f1 = SceneryModelSnapshot.copy(f1, faceCount, previous == null ? null : previous.faceIndices1);
				f2 = SceneryModelSnapshot.copy(f2, faceCount, previous == null ? null : previous.faceIndices2);
				f3 = SceneryModelSnapshot.copy(f3, faceCount, previous == null ? null : previous.faceIndices3);
				if (previous != null && vertexCount == previous.vertexCount && faceCount == previous.faceCount
					&& x == previous.verticesX && y == previous.verticesY && z == previous.verticesZ
					&& f1 == previous.faceIndices1 && f2 == previous.faceIndices2 && f3 == previous.faceIndices3)
				{
					return previous;
				}
			}
			float minX = Float.POSITIVE_INFINITY;
			float maxX = Float.NEGATIVE_INFINITY;
			float minY = Float.POSITIVE_INFINITY;
			float maxY = Float.NEGATIVE_INFINITY;
			float minZ = Float.POSITIVE_INFINITY;
			float maxZ = Float.NEGATIVE_INFINITY;
			for (int i = 0; i < vertexCount; i++)
			{
				if (!Float.isFinite(x[i]) || !Float.isFinite(y[i]) || !Float.isFinite(z[i]))
				{
					continue;
				}
				minX = Math.min(minX, x[i]);
				maxX = Math.max(maxX, x[i]);
				minY = Math.min(minY, y[i]);
				maxY = Math.max(maxY, y[i]);
				minZ = Math.min(minZ, z[i]);
				maxZ = Math.max(maxZ, z[i]);
			}
			boolean hasBounds = Float.isFinite(minX) && Float.isFinite(maxX)
				&& Float.isFinite(minY) && Float.isFinite(maxY)
				&& Float.isFinite(minZ) && Float.isFinite(maxZ);
			return new ModelGeometry(
				x, y, z, f1, f2, f3, vertexCount, faceCount, hasBounds,
				minX, maxX, minY, maxY, minZ, maxZ);
		}

		private static float[] copyVertices(float[] vertices, int count, float[] previous)
		{
			if (vertices == null) return null;
			return previous != null && previous.length == count && Arrays.equals(vertices, 0, count, previous, 0, count)
				? previous : Arrays.copyOf(vertices, count);
		}

		private boolean matches(Model model)
		{
			return verticesX == model.getVerticesX()
				&& verticesY == model.getVerticesY()
				&& verticesZ == model.getVerticesZ()
				&& faceIndices1 == model.getFaceIndices1()
				&& faceIndices2 == model.getFaceIndices2()
				&& faceIndices3 == model.getFaceIndices3()
				&& vertexCount == model.getVerticesCount()
				&& faceCount == model.getFaceCount();
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class WorldTriangle
	{
		private final int x0;
		private final int y0;
		private final int z0;
		private final int x1;
		private final int y1;
		private final int z1;
		private final int x2;
		private final int y2;
		private final int z2;
	}

	@RequiredArgsConstructor
	public static final class TraceTarget
	{
		final LocalPoint localPoint;
		final int plane;

	}

}
