package com.kierenboal.npcsnap.occlusion;

import static java.lang.Double.isFinite;

import com.kierenboal.npcsnap.*;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.targeting.*;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.*;
import lombok.*;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import org.slf4j.Logger;

import static java.lang.Math.*;
import static com.kierenboal.npcsnap.rendering.SceneProjection.*;

@RequiredArgsConstructor
@lombok.experimental.FieldDefaults(level=AccessLevel.PRIVATE)
public final class WorldOcclusionCollector {
    private static final float TERRAIN_OCCLUSION_DEPTH_BIAS = BillboardConstants.LOCAL_TILE_SIZE*2f;
    private static final double CAMERA_INSIDE_EPSILON = 1d;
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
    final Client client;
    final NpcSnapConfig config;
    final SceneProjection camera;
    final Logger log;
    final SceneVisibility sceneVisibility;
    final TextureResolver textureResolver;
    final Map<Integer, TextureSample> frameTextures = new HashMap<>();
    final SceneryFaceColors sceneryFaceColors = new SceneryFaceColors();
    final List<OcclusionMask.Occluder> surfaces = new ArrayList<>();
    final ArrayList<OcclusionMask.Occluder> trianglePool = new ArrayList<>();
    int usedTriangles;
    final OcclusionRegions interest = new OcclusionRegions();
    final TileVisits tileVisits = new TileVisits();
    final Set<TileObject> visitedObjects = IdentitySets.create();
    final IdentityHashMap<Tile, TileCandidate> candidatesByTile = new IdentityHashMap<>();
    final List<TileCandidate> tilesToCheck = new ArrayList<>();
    final List<TileCandidate> candidatePool = new ArrayList<>();
    final TileCandidate nestedCandidate = new TileCandidate();
    final IdentityHashMap<TileObject, ObjectObservation> observations = new IdentityHashMap<>();
    final IdentityHashMap<Tile, TerrainGeometry> terrainCache = new IdentityHashMap<>();
    Model lastModel;
    ModelGeometry lastGeometry;
    final IdentityHashMap<Model, ModelGeometry> geometryCache = new IdentityHashMap<>();
    final IdentityHashMap<TileObject, CachedFallbackShapes> hullCache = new IdentityHashMap<>();
    Scene cachedTerrainScene;
    WorldView sceneView;
    SceneVisibility.Snapshot snapshot;
    boolean nativeGpu;
    final IdentityHashMap<WorldView, NestedScene> nestedScenes = new IdentityHashMap<>();
    Projection projection;
    double parentHeight;
    final float[] projectionScratch = new float[3];
    Projection lastProjection;
    int lastProjectionX, lastProjectionY;
    double lastProjectionHeight;
    float[] lastPoint;

    private static final class NestedScene {
        private final Scene scene;
        private final Set<Tile> tiles = IdentitySets.create();
        private NestedScene(Scene scene){
            this.scene = scene;
            SceneTiles.forEach(scene, tiles::add);
        }
    }

    @RequiredArgsConstructor
    private static final class SceneryCollection {
        private final Scene scene;
        private final int currentPlane;
        private final OcclusionQuality quality;
        private final Set<Renderable> drawnModels;
        private final Set<TileObject> billboardedObjects;
    }

    public void observeTileChange(Tile tile, TileObject object){
        observations.remove(object);
        observeNestedTile(tile, object.getWorldView());
    }

    public void observeNestedTile(Tile tile, WorldView view){
        var indexed = nestedScenes.get(view);
        if(indexed != null && tile != null) indexed.tiles.add(tile);
        geometryCache.clear();
    }

    public void unload(WorldView view){
        nestedScenes.remove(view);
        observations.clear();
        terrainCache.clear();
        geometryCache.clear();
        hullCache.clear();
    }

    public void clear(){
        nestedScenes.clear();
        unload(null);
        cachedTerrainScene = null;
        sceneView = null;
        snapshot = null;
        projection = null;
        frameModels.clear();
        capturedModels.clear();
        releaseOccluders();
        dropTrianglePool();
    }

    public void collectNestedOccluders(WorldView top, WorldViewVisibility visibility,
        OcclusionQuality quality, Set<Renderable> rendered, Set<TileObject> billboarded){
        lastModel = null;
        lastGeometry = null;
        if(quality == OcclusionQuality.OFF || interest.bounds() == null || top == null || top.worldEntities() == null) return;
        nativeGpu = camera.nativeGpuRenderer();
        SceneVisibility.Snapshot topSnapshot = snapshot;
        try {
            for(var boat : top.worldEntities()){
                var view = boat != null ? boat.getWorldView() : null;
                if(view == null || boat.isHiddenForOverlap() || boat.getLocalLocation() == null
                    || (visibility != null && !visibility.isVisible(view)) || view.getMainWorldProjection() == null)
                    continue;
                var scene = view.getScene();
                if(scene == null) continue;
                var indexed = nestedScenes.get(view);
                if(indexed == null || indexed.scene != scene){
                    unload(view);
                    indexed = new NestedScene(scene);
                    nestedScenes.put(view, indexed);
                }
                sceneView = view;
                snapshot = sceneVisibility == null ? null : sceneVisibility.snapshot(scene);
                // Static hull/deck geometry uses the entity transform from preSceneDraw.
                // Actor projections take a parent height separately; this transform already has it.
                boolean rendererProjection = snapshot != null && snapshot.projection != null;
                projection = rendererProjection ? snapshot.projection : view.getMainWorldProjection();
                var origin = boat.getLocalLocation();
                if(origin == null) continue;
                parentHeight = rendererProjection ? 0d : top.getTileHeight(origin.getX(), origin.getY(), top.getPlane());
                lastProjection = null;
                visitedObjects.clear();
                var scenery = new SceneryCollection(scene, view.getPlane(), quality, rendered, billboarded);
                for(Tile tile : indexed.tiles){
                    nestedCandidate.reset(tile, tile.getPlane(), false, true);
                    collectTileObjects(nestedCandidate, scenery);
                }
            }
        } finally {
            nestedCandidate.clear();
            sceneView = top;
            snapshot = topSnapshot;
            projection = null;
        }
    }

    private boolean nested(){ return projection != null; }

    private float[] resolveGeometry(int x, int y, double height){
        double absoluteHeight = height + parentHeight;
        if(lastProjection == projection && x == lastProjectionX && y == lastProjectionY
            && absoluteHeight == lastProjectionHeight) return lastPoint;
        lastProjection = projection;
        lastProjectionX = x; lastProjectionY = y; lastProjectionHeight = absoluteHeight;
        float[] projected = projection.project(x, (float)absoluteHeight, y, projectionScratch);
        lastPoint = projected != null && projected.length >= 3 && Float.isFinite(projected[0])
            && Float.isFinite(projected[1]) && Float.isFinite(projected[2]) ? projected : null;
        return lastPoint;
    }

    private double worldDepth(int x, int y, double height){
        if(!nested()) return camera.cameraForwardDepth(x, y, height);
        float[] point = resolveGeometry(x, y, height);
        return point == null ? Double.NaN : camera.cameraForwardDepth(round(point[0]), round(point[2]), point[1]);
    }

    private Point worldCanvas(int x, int y, int height){
        if(!nested()) return camera.localToCanvas(x, y, height);
        float[] point = resolveGeometry(x, y, height);
        return point == null ? null : camera.localToCanvas(round(point[0]), round(point[2]), round(point[1]));
    }
    String collectedVisibility = "not-collected";
    CameraProjectionState fallbackShapeCameraState;
    // Reused per renderable part: shared vertices are projected only once.
    double[][] cameraVertices = new double[0][3];
    final double[] boundsCamera = new double[3];
    final double[][] triangleInput = new double[3][];
    final double[] clipVertex = new double[3];
    final long[] triangleScreen = new long[4];
    final double[] triangleDepth = new double[4];
    final int[] edgeFrom = new int[4], edgeTo = new int[4];
    final double[] edgeFraction = new double[4];
    final double[][] triangleUvs = new double[4][2];
    final double[] faceUvs = new double[6];
    int triangleCount;
    long[] screenPoints = new long[0];
    SceneryPart[] parts = {new SceneryPart(), new SceneryPart()};
    // Eligible planes share the same camera corridor and candidate plane list.
    final Set<LocalPoint> tracedEndpoints = new HashSet<>();
    int projectedVertices, cutoutUvFaces;
    final double[][] terrainCamera = new double[3][3];
    boolean[] projected = new boolean[0];
    boolean[] visibleFaces = new boolean[0];
    final IdentityHashMap<Renderable, SceneryModelSnapshot> capturedModels = new IdentityHashMap<>();
    final IdentityHashMap<Renderable, Model> frameModels = new IdentityHashMap<>();
    int debugTerrainTilesConsidered, debugRoofSurfacesHidden, debugSceneObjectsConsidered;
    int debugSceneObjectsAccepted, debugTerrainTilesRejectedByBroadPhase;
    int debugSceneObjectsRejectedByBroadPhase;
    int debugLastLoggedCycle = Integer.MIN_VALUE;
    boolean logging;
    final List<String> acceptedSamples = new ArrayList<>();
    final List<String> rejectedSamples = new ArrayList<>();

    public void resetFrame(){
        logging = config.debugLogBillboardOcclusion();
        snapshot = null;
        lastProjection = null;
        lastPoint = null;
        frameModels.clear();
        capturedModels.clear();
        frameTextures.clear();
        collectedVisibility = "not-collected";
        releaseOccluders();
        clearInterest();
        clearDebugStats();
    }

    public boolean isDebugLoggingEnabled(){ return logging; }

    /** Release the triangles after the mask and compositor have finished reading them. */
    public void releaseOccluders(){
        lastModel = null;
        lastGeometry = null;
        surfaces.clear();
        for(int i=0; i<usedTriangles; i++) trianglePool.get(i).releaseTriangle();
        usedTriangles = 0;
        clearTileCandidates();
        for(var part : parts) part.clear();
    }

    private void dropTrianglePool(){
        trianglePool.clear();
        trianglePool.trimToSize();
        usedTriangles = 0;
    }

    private OcclusionMask.Occluder acquireTriangle(){
        if(usedTriangles == MAX_REUSABLE_TRIANGLES) return new OcclusionMask.Occluder();
        if(usedTriangles == trianglePool.size()) trianglePool.add(new OcclusionMask.Occluder());
        return trianglePool.get(usedTriangles++);
    }

    public void clearInterest(){ interest.clear(); }

    public OcclusionRegions interest(){ return interest; }

    public boolean addDrawInterest(PreparedDraw draw, Rectangle viewport){
        return interest.addDraw(draw, viewport, occlusionInterestMargin());
    }

    public void collectTerrainOccluders(WorldView view, List<TraceTarget> traceTargets, OcclusionQuality quality,
        Set<Renderable> drawnModels, Set<TileObject> billboardedObjects){
        lastModel = null;
        lastGeometry = null;
        sceneView = view;
        projection = null;
        snapshot = null;
        if(quality == OcclusionQuality.OFF || interest.bounds() == null || view == null || traceTargets == null || traceTargets.isEmpty())
            return;

        var scene = view.getScene();
        Tile[][][] tiles = scene != null ? scene.getTiles() : null;
        if(tiles == null) return;
        nativeGpu = camera.nativeGpuRenderer();
        snapshot = sceneVisibility == null ? null : sceneVisibility.snapshot(scene);
        if(logging)
            collectedVisibility = sceneVisibility == null ? "unavailable" : sceneVisibility.describe(scene);
        if(scene != cachedTerrainScene){
            dropTrianglePool();
            nestedScenes.clear();
            observations.clear();
            terrainCache.clear();
            geometryCache.clear();
            hullCache.clear();
            fallbackShapeCameraState = null;
            cachedTerrainScene = scene;
        }
        refreshFallbackShapeCacheCameraState();

        tileVisits.reset(tiles, corridorRadius(quality));
        visitedObjects.clear();
        clearTileCandidates();
        int plane = max(0, min(view.getPlane(), Constants.MAX_Z-1));
        int[] candidatePlanes = directCandidatePlanes(plane, tiles.length);
        int cameraX = (int)round(cameraX()), cameraY = (int)round(cameraY());
        tracedEndpoints.clear();
        for(var traceTarget : traceTargets){
            if(traceTarget == null || !eligiblePlane(traceTarget.plane) || !tracedEndpoints.add(traceTarget.localPoint))
                continue;

            collectTerrainCorridorTiles(tiles, traceTarget, plane, quality, candidatePlanes, cameraX, cameraY);
        }
        for(var candidate : tilesToCheck){
            boolean upper = candidate.isUpperDirectPlane(plane);
            if(candidate.bridgeLinked || (!upper && !candidate.includeTerrain)) continue;
            if(upper && snapshot == null) continue;
            collectTerrain(scene, candidate, plane, upper);
        }
        var scenery = new SceneryCollection(scene, plane, quality,
            drawnModels, billboardedObjects);
        for(var candidate : tilesToCheck) collectTileObjects(candidate, scenery);
    }

    /** Frame-local data, valid until the collector releases or resets the frame. */
    public List<OcclusionMask.Occluder> occluders(){ return surfaces; }

    public void logDebugStats(OcclusionMask occlusionMask, List<String> depthSamples){
        if(!logging) return;

        int cycle = client.getGameCycle();
        if(debugLastLoggedCycle != Integer.MIN_VALUE && cycle - debugLastLoggedCycle < 30) return;

        debugLastLoggedCycle = cycle;
        log.debug("Billboard adaptive occlusion {}", occlusionMask.drainDebugStats());
        log.debug("Billboard renderer visibility {} roofSurfacesHidden={}", collectedVisibility, debugRoofSurfacesHidden);
        log.debug("Billboard projection {}", camera.projectionDebugState());
        log.debug("Billboard occlusion quality={} terrainTiles={} terrainBroadPhaseRejected={} sceneryCandidates={} sceneryAccepted={} sceneryBroadPhaseRejected={} cells={} activeRegions={} projectedVertices={} cutoutUvFaces={} acceptedScenery={} rejectedScenery={} depthSamples={}",
            OcclusionQuality.normalize(config.billboardOcclusionQuality()), debugTerrainTilesConsidered,
            debugTerrainTilesRejectedByBroadPhase, debugSceneObjectsConsidered, debugSceneObjectsAccepted,
            debugSceneObjectsRejectedByBroadPhase, occlusionMask.coveredCellCount(), interest.rectangles().size(),
            projectedVertices, cutoutUvFaces, acceptedSamples, rejectedSamples, depthSamples);
    }

    private void clearDebugStats(){
        projectedVertices = cutoutUvFaces = 0;
        debugTerrainTilesConsidered = 0;
        debugRoofSurfacesHidden = 0;
        debugSceneObjectsConsidered = 0;
        debugSceneObjectsAccepted = 0;
        debugTerrainTilesRejectedByBroadPhase = 0;
        debugSceneObjectsRejectedByBroadPhase = 0;
        acceptedSamples.clear();
        rejectedSamples.clear();
    }

    private void collectTerrainCorridorTiles(
        Tile[][][] tiles, TraceTarget target, int currentPlane, OcclusionQuality quality,
        int[] candidatePlanes, int cameraX, int cameraY){
        int tileSize = BillboardConstants.LOCAL_TILE_SIZE;
        int targetX = target.localPoint.getX();
        int targetY = target.localPoint.getY();
        int dx = targetX - cameraX;
        int dy = targetY - cameraY;
        int steps = max(abs(dx), abs(dy)) / tileSize;
        if(steps <= 0) steps = 1;

        int radiusTiles = corridorRadius(quality);
        for(int step=0; step<=steps; step++){
            int x = cameraX + (int)round((double)dx*step/steps);
            int y = cameraY + (int)round((double)dy*step/steps);
            int centerTileX = floorDiv(x, tileSize), centerTileY = floorDiv(y, tileSize);
            if(!tileVisits.addCenter(centerTileX, centerTileY)) continue;
            for(int offsetX=-radiusTiles; offsetX<=radiusTiles; offsetX++){
                for(int offsetY=-radiusTiles; offsetY<=radiusTiles; offsetY++){
                    int tileX = centerTileX + offsetX, tileY = centerTileY + offsetY;
                    if(!tileVisits.addCoordinate(tileX, tileY)) continue;
                    for(int plane : candidatePlanes)
                        collectTerrainTile(tiles, plane, currentPlane, tileX, tileY);
                }
            }
        }
    }

    private int corridorRadius(OcclusionQuality quality){
        switch(quality){
            case HIGH: return 6;
            case MEDIUM: return 4;
            case LOW:
            default: return 2;
        }
    }

    private void collectTerrainTile(
        Tile[][][] tiles, int plane, int currentPlane, int tileX,
        int tileY){
        Tile tile = SceneTiles.at(tiles, plane, tileX, tileY);
        if(tile == null) return;
        var existing = candidatesByTile.get(tile);
        if(existing == null){
            addCandidate(tile, plane, false, plane == currentPlane);
        } else {
            existing.markDirect(plane, plane == currentPlane);
        }
        for(Tile bridge = tile.getBridge(); bridge != null && !candidatesByTile.containsKey(bridge); bridge = bridge.getBridge())
            addCandidate(bridge, plane, true, false);
    }

    private void addCandidate(Tile tile, int plane, boolean bridgeLinked, boolean includeTerrain){
        int index = tilesToCheck.size();
        TileCandidate candidate;
        if(index < candidatePool.size()){
            candidate = candidatePool.get(index);
        } else {
            candidate = new TileCandidate();
            if(index < MAX_REUSABLE_TILE_CANDIDATES) candidatePool.add(candidate);
        }
        candidate.reset(tile, plane, bridgeLinked, includeTerrain);
        candidatesByTile.put(tile, candidate);
        tilesToCheck.add(candidate);
    }

    private void clearTileCandidates(){
        if(tilesToCheck.isEmpty()) return;
        int pooled = min(tilesToCheck.size(), candidatePool.size());
        for(int i=0; i<pooled; i++) tilesToCheck.get(i).clear();
        candidatesByTile.clear();
        tilesToCheck.clear();
    }

    private void collectTerrain(Scene scene, TileCandidate candidate, int plane, boolean upper){
        var tile = candidate.tile;
        debugTerrainTilesConsidered++;
        var geometry = terrainGeometry(tile);
        // Level ground on this floor contributes no terrain triangles to the mask.
        if(geometry == null || !geometry.hasBounds || (!upper && geometry.minHeight == geometry.maxHeight)) return;
        if(!collectionVisibility(scene, candidate, plane, false).accepted){
            if(upper) debugRoofSurfacesHidden++;
            return;
        }
        if(geometry.triangles.size() >= 4 && !terrainBoundsVisible(geometry)){
            debugTerrainTilesRejectedByBroadPhase++;
            return;
        }
        TerrainSurface surface = null;
        String source = null;
        for(var triangle : geometry.triangles){
            if(!upper && !isUnevenTerrainTriangle(triangle.z0, triangle.z1, triangle.z2)) continue;
            if(surface == null){
                Point location = tile.getSceneLocation();
                if(location == null) return;
                surface = new TerrainSurface(sceneView.getId(), tile.getPlane(), location.getX(), location.getY(), upper);
                source = logging ? "terrain " + surface : terrainSource(tile.getPlane());
            }
            addTerrainFace(triangle, surface, source);
        }
    }

    static int[] directCandidatePlanes(int plane, int planeCount){
        int firstPlane = max(0, plane);
        int lastExclusive = min(planeCount, Constants.MAX_Z);
        if(firstPlane >= lastExclusive) return new int[0];

        int[] planes = new int[lastExclusive - firstPlane];
        for(int i=0; i<planes.length; i++) planes[i] = firstPlane + i;
        return planes;
    }

    private void collectTileObjects(TileCandidate candidate, SceneryCollection scenery){
        Tile tile = candidate != null ? candidate.tile : null;
        if(tile == null) return;

        collectObject(tile.getWallObject(), candidate, scenery);
        collectObject(tile.getDecorativeObject(), candidate, scenery);
        if(nested() || nativeGpu)
            collectObject(tile.getGroundObject(), candidate, scenery);
        var gameObjects = tile.getGameObjects();
        if(gameObjects == null) return;

        for(var gameObject : gameObjects)
            collectObject(gameObject, candidate, scenery);
    }

    private void collectObject(TileObject tileObject, TileCandidate candidate, SceneryCollection scenery){
        if(tileObject == null || candidate == null || !visitedObjects.add(tileObject)) return;
        // The sprite replaces this object's 3D geometry for every billboard,
        // not just for its own pixels. Skip model and fallback hull checks alike.
        if(scenery.billboardedObjects.contains(tileObject)) return;

        debugSceneObjectsConsidered++;
        boolean allowsFallback = nested() ? BoatOcclusionFilter.shouldCollect(tileObject.getId())
            : SceneryOcclusionFilter.isOccluder(tileObject);
        if(!allowsFallback && !hasAdditionalGpuMesh(tileObject, nativeGpu && !nested())){
            recordSample(rejectedSamples, tileObject, candidate, "filter");
            return;
        }

        var observed = compatibility == null ? null : compatibility.observed(tileObject);
        if(observed == null) observed = observeScenery(tileObject);
        if(observed == null || observed.parts.isEmpty()){
            recordSample(rejectedSamples, tileObject, candidate, "without-parts");
            return;
        }
        boolean renderedPart = snapshot == null && candidate.isUpperDirectPlane(scenery.currentPlane)
            && hasRenderedPart(observed, scenery.drawnModels);

        var visibility = collectionVisibility(scenery.scene, candidate, scenery.currentPlane, renderedPart);
        if(!visibility.accepted){

            recordSample(rejectedSamples, tileObject, candidate, visibility.reason);
            return;
        }
        int partCount = observed.parts.size();
        if(parts.length < partCount){
            int previousCount = parts.length;
            parts = Arrays.copyOf(parts, partCount);
            for(int i=previousCount; i<partCount; i++) parts[i] = new SceneryPart();
        }
        int acceptedPart = sceneryBroadPhase(observed);
        if(acceptedPart == OUTSIDE_INTEREST){
            debugSceneObjectsRejectedByBroadPhase++;
            recordSample(rejectedSamples, tileObject, candidate, "broad-phase");
            return;
        }

        int occludersBefore = surfaces.size();
        boolean hasModelGeometry = false;
        String source = debugSource(tileObject, "model");
        for(int i=0; i<partCount; i++){
            hasModelGeometry |= collectPart(observed.parts.get(i),
                parts[i], source, tileObject, i == acceptedPart);
        }

        boolean acceptedModelOccluder = surfaces.size() > occludersBefore;
        boolean acceptedFallback = false;
        // Readable model geometry is authoritative, even when all faces are hidden or
        // outside the interest region. A hull would reintroduce excluded surfaces.
        if(allowsFallback && !acceptedModelOccluder && !hasModelGeometry)
            acceptedFallback = collectFallback(tileObject, observed, scenery.quality);
        if(acceptedModelOccluder || acceptedFallback){
            debugSceneObjectsAccepted++;
            recordSample(acceptedSamples, tileObject, candidate, "accepted");
        }
    }

    ObjectObservation observeScenery(TileObject object){
        if(nested()) return ObjectObservationBuilder.build(object);

        var previous = observations.get(object);
        var current = ObjectObservationBuilder.buildOrReuse(object, previous);
        if(current == previous) return current;

        if(current == null){
            observations.remove(object);
        } else if(previous != null || observations.size() < MAX_SCENERY_OBSERVATIONS){
            observations.put(object, current);
        }
        return current;
    }

    private static boolean hasAdditionalGpuMesh(TileObject object, boolean nativeGpu){
        if(!nativeGpu) return false;
        var entity = object instanceof GroundObject ? ((GroundObject) object).getRenderable()
            : object instanceof GameObject ? ((GameObject) object).getRenderable() : null;
        return entity instanceof Model || entity instanceof DynamicObject;
    }

    public static boolean hasRenderedPart(ObjectObservation observed, Set<Renderable> drawnModels){
        if(observed == null || observed.parts == null || drawnModels == null || drawnModels.isEmpty())
            return false;

        for(var part : observed.parts){
            if(part != null && part.renderable != null && drawnModels.contains(part.renderable))
                return true;
        }
        return false;
    }

    UpperPlaneVisibility upperPlaneVisibility(Scene scene, TileCandidate candidate, int plane, boolean renderedPart){
        return upperPlaneVisibility(candidate, plane, renderedPart,
            sceneVisibility == null ? null : sceneVisibility.snapshot(scene),
            candidate == null ? null : classifyRoof(scene, candidate.tile, candidate.sourcePlane));
    }

    private UpperPlaneVisibility collectionVisibility(Scene scene, TileCandidate candidate, int plane, boolean renderedPart){
        // Linked tiles use their containing scene slot. Direct and linked candidates are
        // merged before either terrain or scenery checks this frame's roof metadata.
        if(candidate.roof == null && (snapshot != null || candidate.isUpperDirectPlane(plane)))
            candidate.roof = classifyRoof(scene, candidate.tile, candidate.sourcePlane);
        return upperPlaneVisibility(candidate, plane, renderedPart, snapshot, candidate.roof);
    }

    private UpperPlaneVisibility upperPlaneVisibility(TileCandidate candidate, int plane,
        boolean renderedPart, SceneVisibility.Snapshot snapshot, RoofClassification roof){
        if(candidate == null || candidate.tile == null) return UpperPlaneVisibility.UNKNOWN_METADATA;
        if(snapshot != null){
            int drawLevel = roof.visibleBelow ? 0 : candidate.sourcePlane;
            if(!snapshot.visible(drawLevel, roof.roofId)) return UpperPlaneVisibility.RENDERER_HIDDEN;
            return candidate.bridgeLinked ? UpperPlaneVisibility.BRIDGE
                : roof.kind == RoofClassificationKind.ROOF ? UpperPlaneVisibility.RENDERED_ROOF : UpperPlaneVisibility.NON_ROOF;
        }
        if(candidate.bridgeLinked) return UpperPlaneVisibility.BRIDGE;
        if(!candidate.isUpperDirectPlane(plane)) return UpperPlaneVisibility.CURRENT_PLANE;
        if(roof.kind == RoofClassificationKind.NON_ROOF) return UpperPlaneVisibility.NON_ROOF;
        if(roof.kind == RoofClassificationKind.UNKNOWN) return UpperPlaneVisibility.UNKNOWN_METADATA;
        boolean gpuRenderer = client.isGpu();
        if(gpuRenderer){
            // Missing GPU callbacks do not establish that an object was hidden.
            return UpperPlaneVisibility.UNKNOWN_RENDERER_VISIBILITY;
        }
        return canUseRenderedRoofEvidence(gpuRenderer, renderedPart)
            ? UpperPlaneVisibility.RENDERED_ROOF
            : UpperPlaneVisibility.UNRENDERED_ROOF;
    }

    static boolean canUseRenderedRoofEvidence(boolean gpuRenderer, boolean renderedPart){
        return !gpuRenderer && renderedPart;
    }

    static RoofClassification classifyRoof(Scene scene, Tile tile, int sourcePlane){
        if(scene == null || tile == null) return RoofClassification.unknown();

        byte[][][] settings = scene.getExtendedTileSettings();
        int[][][] roofs = scene.getRoofs();
        Point sceneLocation = tile.getSceneLocation();
        if(settings == null || roofs == null || sceneLocation == null || settings.length <= 1)
            return RoofClassification.unknown();

        boolean topLevel = scene.getWorldViewId() == WorldView.TOPLEVEL;
        int extendedX = sceneIndex(sceneLocation.getX(), settings[0] == null ? -1 : settings[0].length, topLevel);
        int extendedY = sceneIndex(
            sceneLocation.getY(),
            settings[0] == null || extendedX < 0 || extendedX >= settings[0].length || settings[0][extendedX] == null
                ? -1
                : settings[0][extendedX].length, topLevel);
        if(extendedX < 0 || extendedY < 0 || !hasTileSetting(settings, 1, extendedX, extendedY))
            return RoofClassification.unknown();

        int planeFlags = settings[1][extendedX][extendedY] & 0xFF;
        int mapLevel = sourcePlane + ((planeFlags & Constants.TILE_FLAG_BRIDGE) != 0 ? 1 : 0);
        if(mapLevel < 0 || mapLevel > Constants.MAX_Z
            || (mapLevel < Constants.MAX_Z && !hasTileSetting(settings, mapLevel, extendedX, extendedY)))
            return RoofClassification.unknown();

        int tileFlags = mapLevel < Constants.MAX_Z ? settings[mapLevel][extendedX][extendedY] & 0xFF : 0;
        boolean visibleBelow = (tileFlags & Constants.TILE_FLAG_VIS_BELOW) != 0;
        if(visibleBelow || mapLevel == 0)
            return new RoofClassification(RoofClassificationKind.NON_ROOF, 0, planeFlags, visibleBelow);

        int roofLevel = mapLevel-1;
        if(!hasRoof(roofs, roofLevel, extendedX, extendedY)) return RoofClassification.unknown();
        int roofId = roofs[roofLevel][extendedX][extendedY];
        // Match SceneUploader: UNDER_ROOF is map metadata, not a hidden group ID.
        var kind = roofId == 0 ? RoofClassificationKind.NON_ROOF : RoofClassificationKind.ROOF;
        return new RoofClassification(kind, roofId, planeFlags, visibleBelow);
    }

    private static int sceneIndex(int sceneCoordinate, int axisLength, boolean topLevel){
        return axisLength < 0 ? -1 : sceneCoordinate + (topLevel ? (axisLength - Constants.SCENE_SIZE) / 2 : 0);
    }

    private static boolean hasTileSetting(byte[][][] settings, int plane, int x, int y){
        return plane >= 0 && plane < settings.length && settings[plane] != null
            && x >= 0 && x < settings[plane].length && settings[plane][x] != null
            && y >= 0 && y < settings[plane][x].length;
    }

    private static boolean hasRoof(int[][][] roofs, int plane, int x, int y){
        return plane >= 0 && plane < roofs.length && roofs[plane] != null
            && x >= 0 && x < roofs[plane].length && roofs[plane][x] != null
            && y >= 0 && y < roofs[plane][x].length;
    }

    private void recordSample(List<String> samples, TileObject object, TileCandidate candidate, String reason){
        if(logging && samples.size() < DEBUG_OCCLUSION_SAMPLE_LIMIT){
            samples.add(object.getId() + " plane=" + candidate.sourcePlane + " scene=" + candidate.tile.getSceneLocation()
                + " bridge=" + candidate.bridgeLinked + " reason=" + reason);
        }
    }

    private boolean collectFallback(TileObject object, ObjectObservation observed, OcclusionQuality quality){
        double depth = measureFallbackDepth(object, observed, quality.vertexStride());
        if(!isFinite(depth)) return false;

        boolean wall = object instanceof WallObject;
        if(object instanceof GameObject || wall){
            var hulls = fallbackShapes(object, observed);
            // A missing hull must not trigger the expensive clickbox path.
            boolean added = addFallbackHull(hulls.first, observed, depth, 0, wall ? "fallback-hull-1" : "fallback-hull", object);
            if(wall) added |= addFallbackHull(hulls.second, observed, depth, 1, "fallback-hull-2", object);
            return added;
        }
        return addFallback(object.getClickbox(), part(observed, 0), parts[0],
            depth, debugSource(object, "fallback-clickbox"), object);
    }

    private boolean addFallbackHull(Shape shape, ObjectObservation observed, double fallbackDepth,
        int index, String source, TileObject owner){
        if(!isUsableFallbackShape(shape)) return false;
        SceneryPart resolved = parts[index];
        double depth = index < observed.parts.size() && isFinite(resolved.fallbackDepth)
            ? resolved.fallbackDepth : fallbackDepth;
        return addFallback(shape, part(observed, index), resolved,
            depth, debugSource(owner, source), owner);
    }

    private CachedFallbackShapes fallbackShapes(TileObject object, ObjectObservation observed){
        int modelSignature = fallbackModelSignature(observed);
        var cached = hullCache.get(object);
        if(!nested() && cached != null && cached.modelSignature == modelSignature) return cached;

        Shape first = null;
        Shape second = null;
        if(object instanceof GameObject){
            first = ((GameObject) object).getConvexHull();
        } else if(object instanceof WallObject){
            var wallObject = (WallObject) object;
            first = wallObject.getConvexHull();
            second = wallObject.getConvexHull2();
        }

        var shapes = new CachedFallbackShapes(modelSignature,
            OcclusionMask.filledFallbackShape(first),
            OcclusionMask.filledFallbackShape(second));
        if(hullCache.size() >= MAX_FALLBACK_SHAPE_CACHE_SIZE) hullCache.clear();
        // Boat projection can change with a stationary camera, independently of the model.
        if(!nested()) hullCache.put(object, shapes);
        return shapes;
    }

    private int fallbackModelSignature(ObjectObservation observed){
        int signature = 1;
        if(observed == null) return signature;
        for(var part : observed.parts){
            Model model = part != null && part.renderable != null ? sceneryModel(part.renderable) : null;
            var captured = part == null ? null : capturedModels.get(part.renderable);
            signature = 31*signature + System.identityHashCode(captured != null ? captured : model);
        }
        return signature;
    }

    private void refreshFallbackShapeCacheCameraState(){
        var current = new CameraProjectionState(
            Float.floatToIntBits((float)cameraX()),
            Float.floatToIntBits((float)cameraY()),
            Float.floatToIntBits((float)cameraZ()), client.getCameraPitch(),
            client.getCameraYaw(), client.get3dZoom(),
            client.getViewportXOffset(), client.getViewportYOffset(),
            client.getViewportWidth(), client.getViewportHeight());
        if(!current.equals(fallbackShapeCameraState)){
            hullCache.clear();
            fallbackShapeCameraState = current;
        }
    }

    static boolean isUsableFallbackShape(Shape shape){ return shape != null && !shape.getBounds().isEmpty(); }

    private RenderablePart part(ObjectObservation observed, int partIndex){
        return observed != null && partIndex >= 0 && partIndex < observed.parts.size()
            ? observed.parts.get(partIndex)
            : null;
    }

    private boolean addOccluder(Shape shape, double depth, String source, TileObject owner){
        if(shape == null || shape.getBounds().isEmpty()) return false;
        if(!isFinite(depth) || depth < camera.sceneNearDepth()) return false;

        if(interest.bounds() != null && !interest.intersects(shape.getBounds())) return false;

        surfaces.add(new OcclusionMask.Occluder(shape, (float)depth, source, 0,0xFFFFFF, owner));
        return true;
    }

    private String debugSource(TileObject object, String sourceType){
        if(object == null || !logging) return sourceType;

        var point = object.getLocalLocation();
        return sourceType + " id=" + object.getId() + " plane=" + object.getPlane() + " height=" + object.getZ()
            + " local=" + (point == null ? "-" : point.getX() + "," + point.getY());
    }

    private int sceneryBroadPhase(ObjectObservation observed){
        int acceptedPart = NO_MODEL_BOUNDS;
        for(int i=0; i < observed.parts.size(); i++){
            var part = observed.parts.get(i);
            if(part == null || part.renderable == null || part.localPoint == null) continue;

            SceneryPart resolved = parts[i];
            resolved.baseHeight = partBaseHeight(part);
            resolved.rotation.set(part.modelOrientation, nativeGpu && part.renderable instanceof Model);
            resolved.model = sceneryModel(part.renderable);
            resolved.captured = part.renderable instanceof Model ? null : capturedModels.get(part.renderable);
            resolved.geometry = part.renderable instanceof Model ? staticModelGeometry((Model) part.renderable)
                : resolved.captured != null ? resolved.captured.geometry : modelGeometry(resolved.model);
            var geometry = resolved.geometry;
            if(acceptedPart >= 0 || geometry == null || !geometry.hasBounds()) continue;
            acceptedPart = modelBoundsVisible(part, resolved, geometry)
                ? i : OUTSIDE_INTEREST;
        }

        // Unknown or unavailable model bounds must remain eligible so fallbacks preserve
        // the old behavior.
        return acceptedPart;
    }

    private boolean terrainBoundsVisible(TerrainGeometry geometry){
        return !geometry.hasBounds || projectBounds(
            geometry.minX, geometry.maxX, geometry.minY, geometry.maxY, geometry.minHeight, geometry.maxHeight, 0,0, null);
    }

    private boolean modelBoundsVisible(RenderablePart part, SceneryPart resolved, SceneryBounds bounds){
        return projectBounds(bounds.minX, bounds.maxX, bounds.minZ, bounds.maxZ,
            bounds.minY, bounds.maxY, part.localPoint.getX(), part.localPoint.getY(), resolved);
    }

    // Terrain uses scene X/Y/height; scenery uses model X/Z/Y.
    private boolean projectBounds(double minX, double maxX, double minY, double maxY,
        double minHeight, double maxHeight, int baseX, int baseY, SceneryPart scenery){
        resetBounds();
        for(int xi=0; xi < (minX == maxX ? 1 : 2); xi++){
            double x = xi == 0 ? minX : maxX;
            for(int yi=0; yi < (minY == maxY ? 1 : 2); yi++){
                double y = yi == 0 ? minY : maxY;
                int localX = scenery == null ? (int)x : baseX + scenery.rotation.x((float)x, (float)y);
                int localY = scenery == null ? (int)y : baseY + scenery.rotation.z((float)x, (float)y);
                for(int hi=0; hi < (minHeight == maxHeight ? 1 : 2); hi++){
                    double h = hi == 0 ? minHeight : maxHeight;
                    int height = scenery == null ? (int)h : scenery.rotation.height(scenery.baseHeight, (float)h);
                    if(addCorner(projectBoundsCorner(localX, localY, height))) return true;
                }
            }
        }
        return boundsIntersect(projectedMinX, projectedMinY, projectedMaxX, projectedMaxY);
    }

    // Scratch bounds for the sequential terrain and scenery corner loops.
    int projectedMinX, projectedMinY, projectedMaxX, projectedMaxY;

    private void resetBounds(){
        projectedMinX = projectedMinY = Integer.MAX_VALUE;
        projectedMaxX = projectedMaxY = Integer.MIN_VALUE;
    }

    private boolean addCorner(long point){
        if(point == INVALID_CAMERA_POINT) return true;
        int x = screenX(point), y = screenY(point);
        if(interest.contains(x, y)) return true;
        projectedMinX = min(projectedMinX, x);
        projectedMinY = min(projectedMinY, y);
        projectedMaxX = max(projectedMaxX, x);
        projectedMaxY = max(projectedMaxY, y);
        return false;
    }

    private boolean boundsIntersect(int minX, int minY, int maxX, int maxY){
        return interest.intersects(minX, minY, maxX - minX+1, maxY - minY+1);
    }

    private long projectBoundsCorner(int localX, int localY, int height){
        // A box crossing the near plane can project beyond its corner bounds.
        worldCamera(localX, localY, height, boundsCamera);
        return camera.projectCameraSpaceCoordinates(boundsCamera);
    }

    static Model occlusionModel(Renderable entity, boolean zbufRenderer){
        // Static scenery can already be a Model; do not ask that model to generate another.
        if(zbufRenderer && entity instanceof DynamicObject) return ((DynamicObject) entity).getModelZbuf();
        return entity instanceof Model ? (Model) entity : entity != null ? entity.getModel() : null;
    }

    private Model sceneryModel(Renderable entity){
        if(entity instanceof Model) return (Model) entity;
        if(!frameModels.containsKey(entity)){
            var drawn = snapshot == null ? null : snapshot.drawnModels.get(entity);
            Model model = drawn != null ? drawn.model
                : occlusionModel(entity, snapshot != null && snapshot.zbufRenderer);
            frameModels.put(entity, model);
            if(model != null){
                // Key by object, not by Model: unrelated animations share Model identities.
                capturedModels.put(entity, drawn != null ? drawn : SceneryModelSnapshot.capture(model));
            }
        }
        return frameModels.get(entity);
    }

    private boolean collectPart(RenderablePart part, SceneryPart resolved, String source,
        TileObject owner, boolean boundsAccepted){
        if(part == null || part.renderable == null || part.localPoint == null) return false;

        var model = resolved.model;
        // An absent ZBUF scene model is authoritative: querying the normal model or
        // falling back to its hull can resurrect an invisible construction hotspot.
        if(model == null && part.renderable instanceof DynamicObject
            && snapshot != null && snapshot.zbufRenderer) return true;
        var captured = resolved.captured;
        byte modelTransparency = captured != null ? captured.transparency : model != null ? model.getTransparency() : 0;
        if(model != null && modelTransparency == (byte)255) return true;
        var geometry = resolved.geometry;
        if(geometry == null || geometry.vertexCount <= 0 || geometry.faceCount <= 0) return false;
        if(visibleFaces.length < geometry.faceCount) visibleFaces = new boolean[geometry.faceCount];
        if(part.renderable instanceof Model){
            Arrays.fill(visibleFaces, 0, geometry.faceCount, false);
            if(geometry.faceTree == null) geometry.faceTree = new SceneryFaceBoundsTree(geometry.verticesX, geometry.verticesY,
                geometry.verticesZ, geometry.faceIndices1, geometry.faceIndices2, geometry.faceIndices3, geometry.faceCount);
            boolean rootAccepted = boundsAccepted && geometry.faceTree.rootMatches(geometry);
            geometry.faceTree.markVisible(node -> modelBoundsVisible(part, resolved, node), visibleFaces, rootAccepted);
        } else Arrays.fill(visibleFaces, 0, geometry.faceCount, true);

        if(cameraVertices.length < geometry.vertexCount){
            cameraVertices = new double[geometry.vertexCount][3];
            projected = new boolean[geometry.vertexCount];
            screenPoints = new long[geometry.vertexCount];
        }
        Arrays.fill(projected, 0, geometry.vertexCount, false);
        // Animated colors/alpha must belong to the same capture as the vertices.
        int[] colors1 = captured != null ? captured.colors1 : model.getFaceColors1();
        int[] colors2 = captured != null ? captured.colors2 : model.getFaceColors2();
        int[] colors3 = captured != null ? captured.colors3 : model.getFaceColors3();
        short[] unlitColors = captured != null ? captured.unlitColors : model.getUnlitFaceColors();
        short[] textures = captured != null ? captured.textures : model.getFaceTextures();
        byte[] transparencies = captured != null ? captured.transparencies : model.getFaceTransparencies();
        var provider = client.getTextureProvider();
        sceneryFaceColors.brightness(provider != null ? provider.getBrightness() : 0.8);
        int overrideHue = captured != null ? captured.overrideHue : model.getOverrideHue();
        int overrideSaturation = captured != null ? captured.overrideSaturation : model.getOverrideSaturation();
        int overrideLuminance = captured != null ? captured.overrideLuminance : model.getOverrideLuminance();
        int overrideAmount = captured != null ? captured.overrideAmount : model.getOverrideAmount();
        double near = camera.sceneNearDepth();
        int baseX = part.localPoint.getX(), baseY = part.localPoint.getY();
        // Skipping arbitrary faces creates holes; quality controls the mask/corridor instead.
        for(int face=0; face<geometry.faceCount; face++){
            if(!visibleFaces[face]) continue;
            int transmittance = faceTransmittance(face, transparencies, modelTransparency);
            if(transmittance == 255 || SpriteColors.isInvisibleFace(face, colors3, transparencies)) continue;
            int a = geometry.faceIndices1[face], b = geometry.faceIndices2[face];
            int c = geometry.faceIndices3[face];
            if(a < 0 || b < 0 || c < 0 || a >= geometry.vertexCount || b >= geometry.vertexCount || c >= geometry.vertexCount)
                continue;
            if(!projected[a]) projectModelVertex(resolved, a, baseX, baseY);
            if(!projected[b]) projectModelVertex(resolved, b, baseX, baseY);
            if(!projected[c]) projectModelVertex(resolved, c, baseX, baseY);
            int visible = prepareTriangle(cameraVertices[a], cameraVertices[b], cameraVertices[c],
                screenPoints[a], screenPoints[b], screenPoints[c], near);
            if(visible == 0) continue;
            boolean textured = textures != null && face < textures.length && textures[face] != -1;
            int tintRgb = transmittance > 0 && transmittance < 255
                ? sceneryFaceColors.faceTintRgb(face, colors1, colors2, colors3, unlitColors,
                    overrideHue, overrideSaturation, overrideLuminance, textured ? 0 : overrideAmount) : 0xFFFFFF;
            var sample = textured ? frameTextures.computeIfAbsent(Short.toUnsignedInt(textures[face]),
                id -> textureResolver.resolveTextureSample(id, System.currentTimeMillis(), TextureResolver.SCENE_TEXTURES)) : null;
            TextureUvs uv = null;
            if(sample != null && sample.entry.hasCutouts()){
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

    static int faceTransmittance(int face, byte[] transparencies){
        return SpriteColors.faceTransmittance(face, transparencies);
    }

    static int faceTransmittance(int face, byte[] transparencies, byte modelTransparency){
        return SpriteColors.combineTransmittance(faceTransmittance(face, transparencies), modelTransparency);
    }

    static int modelWorldHeight(int baseHeight, float vertexY){
        // Model Y and absolute scene height both increase downward.
        return baseHeight + round(vertexY);
    }

    private void projectModelVertex(SceneryPart part, int vertex, int baseX, int baseY){
        var geometry = part.geometry;
        projected[vertex] = true;
        cameraVertices[vertex][2] = Double.NaN;
        screenPoints[vertex] = INVALID_CAMERA_POINT;
        float x = geometry.verticesX[vertex], y = geometry.verticesY[vertex];
        float z = geometry.verticesZ[vertex];
        if(!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        int localX = baseX + part.rotation.x(x, z), localY = baseY + part.rotation.z(x, z);
        int height = part.rotation.height(part.baseHeight, y);
        worldCamera(localX, localY, height, cameraVertices[vertex]);
        screenPoints[vertex] = camera.projectCameraSpaceCoordinates(cameraVertices[vertex]);
        projectedVertices++;
    }
    /** Static model arrays can be shared by adjacent scenery in the same client-thread collection. */
    private ModelGeometry staticModelGeometry(Model model){
        if(model != lastModel){
            lastGeometry = modelGeometry(model);
            lastModel = model;
        }
        return lastGeometry;
    }

    private ModelGeometry modelGeometry(Model model){
        if(model == null) return null;
        var cached = geometryCache.get(model);
        if(cached != null && cached.matches(model)) return cached;

        var geometry = ModelGeometry.from(model);
        if(geometryCache.size() >= MAX_MODEL_GEOMETRY_CACHE_SIZE) geometryCache.clear();
        geometryCache.put(model, geometry);
        return geometry;
    }

    private void worldCamera(int x, int y, int height, double[] out){
        if(!nested()){
            camera.cameraSpace(x, y, height, out);
            return;
        }
        float[] point = resolveGeometry(x, y, height);
        if(point == null) Arrays.fill(out, Double.NaN);
        else camera.cameraSpace(round(point[0]), round(point[2]), round(point[1]), out);
    }

    void addMeshTriangle(double[] a, double[] b, double[] c, String source, int transmittance, int tint,
        TileObject owner, float bias, TerrainSurface surface, TextureSample texture, TextureUvs uv){
        int visible = prepareTriangle(a, b, c, INVALID_CAMERA_POINT, INVALID_CAMERA_POINT, INVALID_CAMERA_POINT,
            camera.sceneNearDepth());
        emitTriangles(visible, source, transmittance, tint, owner, bias, surface, texture, uv);
    }

    private int prepareTriangle(double[] a, double[] b, double[] c, long pa, long pb, long pc, double near){
        triangleCount = 0;
        if(!finiteVertex(a) || !finiteVertex(b) || !finiteVertex(c)) return 0;
        if(a[2] >= near && b[2] >= near && c[2] >= near){
            if(pa == INVALID_CAMERA_POINT) pa = camera.projectCameraSpaceCoordinates(a);
            if(pb == INVALID_CAMERA_POINT) pb = camera.projectCameraSpaceCoordinates(b);
            if(pc == INVALID_CAMERA_POINT) pc = camera.projectCameraSpaceCoordinates(c);
            if(!visibleTriangle(pa, pb, pc)) return 0;
            addVertex(a, pa, 0,0,0);
            addVertex(b, pb, 1,1,0);
            addVertex(c, pc, 2,2,0);
            return 1 << 1;
        }
        if(a[2] < near && b[2] < near && c[2] < near) return 0;
        triangleInput[0] = a;
        triangleInput[1] = b;
        triangleInput[2] = c;
        for(int i=0; i<3; i++){
            int previousIndex = (i+2) % 3;
            double[] previous = triangleInput[previousIndex], current = triangleInput[i];
            boolean previousInside = previous[2] >= near, inside = current[2] >= near;
            if(previousInside != inside){
                double fraction = (near - previous[2]) / (current[2] - previous[2]);
                for(int axis=0; axis<2; axis++)
                    clipVertex[axis] = previous[axis] + fraction*(current[axis] - previous[axis]);
                clipVertex[2] = near;
                addVertex(clipVertex, INVALID_CAMERA_POINT, previousIndex, i, fraction);
            }
            if(inside) addVertex(current, i == 0 ? pa : i == 1 ? pb : pc, i, i, 0);
        }
        int visible = 0;
        long first = triangleScreen[0];
        if(first == INVALID_CAMERA_POINT) return 0;
        for(int i=1; i < triangleCount-1; i++){
            if(visibleTriangle(first, triangleScreen[i], triangleScreen[i+1])) visible |= 1 << i;
        }
        return visible;
    }

    private boolean visibleTriangle(long a, long b, long c){
        if(a == INVALID_CAMERA_POINT || b == INVALID_CAMERA_POINT || c == INVALID_CAMERA_POINT) return false;
        int x0 = screenX(a), y0 = screenY(a), x1 = screenX(b), y1 = screenY(b);
        int x2 = screenX(c), y2 = screenY(c);
        return !isBackFace(x0, y0, x1, y1, x2, y2) && boundsIntersect(
            min(x0, min(x1, x2)), min(y0, min(y1, y2)),
            max(x0, max(x1, x2)), max(y0, max(y1, y2)));
    }

    private static boolean finiteVertex(double[] vertex){
        return isFinite(vertex[0]) && isFinite(vertex[1]) && isFinite(vertex[2]);
    }

    private void addVertex(double[] vertex, long projected, int from, int to, double fraction){
        int index = triangleCount++;
        triangleScreen[index] = projected != INVALID_CAMERA_POINT ? projected : camera.projectCameraSpaceCoordinates(vertex);
        triangleDepth[index] = vertex[2];
        edgeFrom[index] = from;
        edgeTo[index] = to;
        edgeFraction[index] = fraction;
    }

    private void emitTriangles(int visible, String source, int transmittance, int tint, TileObject owner,
        float bias, TerrainSurface surface, TextureSample texture, TextureUvs uv){
        if(visible == 0) return;
        boolean nativeGpuTexture = uv != null && camera.nativeGpuRenderer();
        if(uv != null){
            faceUvs[0] = uv.u0; faceUvs[1] = uv.v0;
            faceUvs[2] = uv.u1; faceUvs[3] = uv.v1;
            faceUvs[4] = uv.u2; faceUvs[5] = uv.v2;
            // Quantize the original GPU UVs before interpolating any clipped vertices.
            for(int i=0; i<faceUvs.length; i++){
                if(!isFinite(faceUvs[i])) return;
                if(nativeGpuTexture) faceUvs[i] = (short)(faceUvs[i] * 256) / 256d;
            }
            for(int i=0; i<triangleCount; i++){
                for(int axis=0; axis<2; axis++){
                    double from = faceUvs[2*edgeFrom[i] + axis];
                    double to = faceUvs[2*edgeTo[i] + axis];
                    triangleUvs[i][axis] = from + edgeFraction[i] * (to - from);
                }
            }
        }
        for(int remaining=visible; remaining != 0; remaining &= remaining-1){
            int i = Integer.numberOfTrailingZeros(remaining);
            long p0 = triangleScreen[0], p1 = triangleScreen[i], p2 = triangleScreen[i+1];
            float d0 = (float)triangleDepth[0], d1 = (float)triangleDepth[i], d2 = (float)triangleDepth[i+1];
            if(!Float.isFinite(d0) || !Float.isFinite(d1) || !Float.isFinite(d2)) continue;
            var o = acquireTriangle();
            o.setTriangle(screenX(p0), screenY(p0), d0, screenX(p1), screenY(p1), d1,
                screenX(p2), screenY(p2), d2, source, transmittance, tint, owner);
            o.depthOffset = bias;
            o.terrain = surface;
            o.excludeThirdWeightZero = i > 1;
            if(uv != null) o.cutout(texture, triangleUvs[0], triangleUvs[i], triangleUvs[i+1], nativeGpuTexture);
            surfaces.add(o);
        }
    }

    private TerrainGeometry terrainGeometry(Tile tile){
        var model = tile.getSceneTileModel();
        var paint = tile.getSceneTilePaint();
        if(model == null && (paint == null || paint.getNeColor() == HIDDEN_TILE_COLOR)){
            terrainCache.remove(tile);
            return null;
        }
        var point = tile.getLocalLocation();
        if(point == null) return null;

        var cached = terrainCache.get(tile);
        if(cached != null && cached.matches(model, paint)) return cached;

        TerrainGeometry geometry = model != null
            ? buildTerrainModelGeometry(model)
            : buildTerrainPaintGeometry(tile, point, paint);
        terrainCache.put(tile, geometry);
        return geometry;
    }

    private TerrainGeometry buildTerrainPaintGeometry(Tile tile, LocalPoint point, SceneTilePaint paint){
        int size = BillboardConstants.LOCAL_TILE_SIZE;
        int halfSize = size/2;
        int x = point.getX() - halfSize, y = point.getY() - halfSize;
        // Read the same corners as the uploader; Perspective adds bridge adjustments
        // intended for entities standing on tiles, not the tile's own surface.
        var scene = sceneView.getScene();
        if(scene == null) return TerrainGeometry.empty(null, paint);
        Point location = tile.getSceneLocation();
        if(location == null) return TerrainGeometry.empty(null, paint);
        int[][][] heights = scene.getTileHeights();
        int plane = tile.getRenderLevel();
        if(heights == null || plane < 0 || plane >= heights.length || heights[plane] == null)
            return TerrainGeometry.empty(null, paint);
        int tileX = sceneIndex(location.getX(), heights[plane].length-1,
            scene.getWorldViewId() == WorldView.TOPLEVEL);
        if(tileX < 0 || tileX+1 >= heights[plane].length || heights[plane][tileX] == null
            || heights[plane][tileX+1] == null) return TerrainGeometry.empty(null, paint);
        int tileY = sceneIndex(location.getY(), heights[plane][tileX].length-1,
            scene.getWorldViewId() == WorldView.TOPLEVEL);
        if(tileY < 0 || tileY+1 >= heights[plane][tileX].length
            || tileY+1 >= heights[plane][tileX+1].length) return TerrainGeometry.empty(null, paint);
        int swHeight = heights[plane][tileX][tileY];
        int seHeight = heights[plane][tileX+1][tileY];
        int neHeight = heights[plane][tileX+1][tileY+1];
        int nwHeight = heights[plane][tileX][tileY+1];
        List<WorldTriangle> triangles = new ArrayList<>(2);
        triangles.add(new WorldTriangle(x + size, y + size, neHeight, x, y + size, nwHeight, x + size, y, seHeight));
        triangles.add(new WorldTriangle(x, y, swHeight, x + size, y, seHeight, x, y + size, nwHeight));
        return new TerrainGeometry(null, paint, triangles);
    }

    private TerrainGeometry buildTerrainModelGeometry(SceneTileModel model){
        int[] vertexX = model.getVertexX(), vertexY = model.getVertexY();
        int[] vertexZ = model.getVertexZ();
        int[] faceX = model.getFaceX();
        int[] faceY = model.getFaceY(), faceZ = model.getFaceZ();
        if(vertexX == null || vertexY == null || vertexZ == null || faceX == null || faceY == null || faceZ == null)
            return TerrainGeometry.empty(model, null);

        int faces = min(faceX.length, min(faceY.length, faceZ.length));
        int[] triangleColors = model.getTriangleColorA();
        int vertices = min(vertexX.length, min(vertexY.length, vertexZ.length));
        List<WorldTriangle> triangles = new ArrayList<>(faces);
        for(int face=0; face<faces; face++){
            if(triangleColors != null && face < triangleColors.length && triangleColors[face] == HIDDEN_TILE_COLOR) continue;
            int a = faceX[face], b = faceY[face];
            int c = faceZ[face];
            if(a < 0 || b < 0 || c < 0 || a >= vertices || b >= vertices || c >= vertices) continue;

            triangles.add(new WorldTriangle(
                vertexX[a], vertexZ[a], vertexY[a],
                vertexX[b], vertexZ[b], vertexY[b],
                vertexX[c], vertexZ[c], vertexY[c]
            ));
        }
        return new TerrainGeometry(model, null, triangles);
    }

    private void addTerrainFace(WorldTriangle triangle, TerrainSurface surface, String source){
        worldCamera(triangle.x0, triangle.y0, triangle.z0, terrainCamera[0]);
        worldCamera(triangle.x1, triangle.y1, triangle.z1, terrainCamera[1]);
        worldCamera(triangle.x2, triangle.y2, triangle.z2, terrainCamera[2]);
        addMeshTriangle(terrainCamera[0], terrainCamera[1], terrainCamera[2], source, 0,0xFFFFFF, null,
            nested() || surface.upperSurface ? 0f : TERRAIN_OCCLUSION_DEPTH_BIAS, surface, null, null);
    }

    public static boolean isUnevenTerrainTriangle(int height0, int height1, int height2){
        return height0 != height1 || height1 != height2;
    }

    private static String terrainSource(int plane){
        return plane >= 0 && plane < TERRAIN_OCCLUDER_SOURCES.length
            ? TERRAIN_OCCLUDER_SOURCES[plane]
            : "terrain";
    }

    /**
     * RuneLite's scene rasterizer culls triangles with the opposite screen
     * winding. Reusing that winding convention here prevents backfaces from
     * entering the software occlusion mask when the camera is inside scenery.
     */
    static boolean isBackFace(Point p0, Point p1, Point p2){
        if(p0 == null || p1 == null || p2 == null) return true;

        return isBackFace(p0.getX(), p0.getY(), p1.getX(), p1.getY(), p2.getX(), p2.getY());
    }

    private static boolean isBackFace(int x0, int y0, int x1, int y1, int x2, int y2){
        long abx = (long)x1 - x0, aby = (long)y1 - y0;
        long acx = (long)x2 - x0, acy = (long)y2 - y0;
        return abx*acy - aby*acx >= 0L;
    }

    public static boolean isForwardOccluderDepth(double depth){
        return isFinite(depth) && depth > BillboardConstants.MIN_FORWARD_VISIBLE_DEPTH;
    }

    private double measureFallbackDepth(TileObject object, ObjectObservation observed, int stride){
        var point = object.getLocalLocation();
        if(point == null) return Double.NaN;
        double furthest = Double.NEGATIVE_INFINITY;
        for(int i=0; i < observed.parts.size(); i++){
            SceneryPart resolved = parts[i];
            double depth = conservativeModelVertexDepth(observed.parts.get(i), resolved, stride);
            resolved.fallbackDepth = depth;
            if(isFinite(depth)) furthest = max(furthest, depth);
        }
        return isFinite(furthest) ? furthest : worldDepth(point.getX(), point.getY(), object.getZ());
    }

    private double conservativeModelVertexDepth(RenderablePart part, SceneryPart resolved, int vertexStride){
        if(part == null || part.renderable == null || part.localPoint == null) return Double.NaN;

        int baseHeight = resolved.baseHeight;
        var geometry = resolved.geometry;
        if(geometry == null || geometry.vertexCount <= 0) return partDepth(part, baseHeight);

        float[] verticesX = geometry.verticesX, verticesY = geometry.verticesY;
        float[] verticesZ = geometry.verticesZ;
        if(verticesX == null || verticesY == null || verticesZ == null)
            return partDepth(part, baseHeight);

        int vertices = geometry.vertexCount;
        int stride = max(1, vertexStride);
        // A fallback hull has screen-space coverage but no per-pixel world position. Using
        // its nearest vertex as a constant depth assigns the closest corner to the whole
        // shape and clips billboards that are actually in front of the wall. Prefer the
        // furthest sampled vertex: ambiguous intersections remain visible, while objects
        // definitely behind the complete hull are still occluded.
        double furthest = Double.NEGATIVE_INFINITY;
        for(int i=0, last = vertices-1; ; i += min(stride, last - i)){
            double depth = modelVertexDepth(part, baseHeight, verticesX[i], verticesY[i], verticesZ[i]);
            if(isFinite(depth)) furthest = max(furthest, depth);
            if(i == last) break;
        }

        return isFinite(furthest)
            ? furthest
            : partDepth(part, baseHeight);
    }

    private double partDepth(RenderablePart part, int baseHeight){
        return worldDepth(part.localPoint.getX(), part.localPoint.getY(),
            baseHeight - max(0, part.renderable.getModelHeight() / 2d));
    }

    private boolean addFallback(Shape shape, RenderablePart part, SceneryPart resolved, double flatDepth,
        String source, TileObject owner){
        if(shape == null || shape.getBounds().isEmpty() || part == null || part.localPoint == null || part.renderable == null)
            return addOccluder(shape, flatDepth, source, owner);
        int baseHeight = resolved.baseHeight;
        if(cameraInsideWorldBounds(part, resolved) || fallbackCrossesNearPlane(part, resolved)) return false;

        int height = max(0, part.renderable.getModelHeight());
        Point basePoint = worldCanvas(part.localPoint.getX(), part.localPoint.getY(), baseHeight);
        Point topPoint = worldCanvas(part.localPoint.getX(), part.localPoint.getY(), baseHeight - height);
        double baseDepth = worldDepth(part.localPoint.getX(), part.localPoint.getY(), baseHeight);
        double topDepth = worldDepth(part.localPoint.getX(), part.localPoint.getY(), baseHeight - height);
        String verticalSource = logging && basePoint != null && topPoint != null
            ? source + " verticalBase=" + basePoint.getY() + ":" + round(baseDepth)
                + " verticalTop=" + topPoint.getY() + ":" + round(topDepth)
            : source;
        OcclusionMask.Occluder occluder = basePoint != null && topPoint != null
            ? OcclusionMask.Occluder.vertical(
                shape,
                basePoint.getY(), (float)baseDepth,
                topPoint.getY(), (float)topDepth,
                verticalSource, owner)
            : null;
        if(occluder == null || !isForwardOccluderDepth(baseDepth) || !isForwardOccluderDepth(topDepth))
            return addOccluder(shape, flatDepth, source, owner);
        if(interest.bounds() != null && !interest.intersects(shape.getBounds())) return false;

        surfaces.add(occluder);
        return true;
    }

    private double modelVertexDepth(RenderablePart part, int baseHeight, float vertexX, float vertexY, float vertexZ){
        if(!Float.isFinite(vertexX) || !Float.isFinite(vertexY) || !Float.isFinite(vertexZ)) return Double.NaN;

        var base = part.localPoint;
        int x = round(base.getX() + SceneryModelRotation.x(part.modelOrientation, vertexX, vertexZ));
        int y = round(base.getY() + SceneryModelRotation.z(part.modelOrientation, vertexX, vertexZ));
        return worldDepth(x, y, modelWorldHeight(baseHeight, vertexY));
    }

    private int partBaseHeight(RenderablePart part){
        return part.worldHeight != Integer.MIN_VALUE ? part.worldHeight
            : tileHeightAt(part.localPoint.getX(), part.localPoint.getY(), part.plane);
    }

    private boolean fallbackCrossesNearPlane(RenderablePart part, SceneryPart resolved){
        var geometry = resolved.geometry;
        boolean hasBounds = geometry != null && geometry.hasBounds();
        float halfTile = BillboardConstants.LOCAL_TILE_SIZE/2f;
        float minX = hasBounds ? geometry.minX : -halfTile, maxX = hasBounds ? geometry.maxX : halfTile;
        float minZ = hasBounds ? geometry.minZ : -halfTile, maxZ = hasBounds ? geometry.maxZ : halfTile;
        float minY = hasBounds ? geometry.minY : -max(1, part.renderable.getModelHeight());
        float maxY = hasBounds ? geometry.maxY : 0;
        int baseX = part.localPoint.getX(), baseY = part.localPoint.getY();
        int orientation = part.modelOrientation;
        double near = camera.sceneNearDepth();
        double[] point = terrainCamera[0];
        for(int i=0; i<8; i++){
            float x = (i & 1) == 0 ? minX : maxX;
            float z = (i & 2) == 0 ? minZ : maxZ;
            float y = (i & 4) == 0 ? minY : maxY;
            worldCamera(baseX + round(SceneryModelRotation.x(orientation, x, z)),
                baseY + round(SceneryModelRotation.z(orientation, x, z)),
                modelWorldHeight(resolved.baseHeight, y), point);
            if(!isFinite(point[2]) || point[2] < near) return true;
        }
        return false;
    }

    private boolean cameraInsideWorldBounds(RenderablePart part, SceneryPart resolved){
        // Child scenes can be translated and rotated; source coordinates cannot
        // be compared with the main camera. Exact faces remain authoritative.
        if(nested()) return false;
        if(part == null || part.localPoint == null) return false;

        double cameraX = cameraX(), cameraY = cameraY();
        double cameraZ = cameraZ();
        if(!isFinite(cameraX) || !isFinite(cameraY) || !isFinite(cameraZ)) return false;

        var geometry = resolved.geometry;
        double minX = -BillboardConstants.LOCAL_TILE_SIZE/2d;
        double maxX = BillboardConstants.LOCAL_TILE_SIZE/2d;
        double minY = -max(1, part.renderable != null ? part.renderable.getModelHeight() : 0);
        double maxY = 0d;
        double minZ = minX, maxZ = maxX;
        if(geometry != null && geometry.hasBounds()){
            minX = geometry.minX;
            maxX = geometry.maxX;
            minY = geometry.minY;
            maxY = geometry.maxY;
            minZ = geometry.minZ;
            maxZ = geometry.maxZ;
        }

        return isCameraInsideWorldBounds(
            cameraX, cameraY, cameraZ,
            part.localPoint.getX(), part.localPoint.getY(), resolved.baseHeight, part.modelOrientation,
            minX, maxX, minY, maxY, minZ, maxZ);
    }

    static boolean isCameraInsideWorldBounds(
        double cameraX, double cameraY, double cameraZ,
        double baseX, double baseY, double baseHeight, int orientation,
        double minX, double maxX, double minY, double maxY, double minZ, double maxZ){
        if(!isFinite(cameraX) || !isFinite(cameraY) || !isFinite(cameraZ)
            || !isFinite(baseX) || !isFinite(baseY) || !isFinite(baseHeight)
            || !isFinite(minX) || !isFinite(maxX) || !isFinite(minY) || !isFinite(maxY)
            || !isFinite(minZ) || !isFinite(maxZ))
            return false;

        int angle = orientation & 2047;
        double sin = Perspective.SINEF[angle], cos = Perspective.COSINEF[angle];
        double dx = cameraX - baseX, dy = cameraY - baseY;
        double modelX = dx*cos - dy*sin, modelZ = dx*sin + dy*cos;
        double modelY = cameraZ - baseHeight;
        return modelX >= minX - CAMERA_INSIDE_EPSILON && modelX <= maxX + CAMERA_INSIDE_EPSILON
            && modelZ >= minZ - CAMERA_INSIDE_EPSILON && modelZ <= maxZ + CAMERA_INSIDE_EPSILON
            && modelY >= minY - CAMERA_INSIDE_EPSILON && modelY <= maxY + CAMERA_INSIDE_EPSILON;
    }

    private int tileHeightAt(int localX, int localY, int plane){
        if(nested()) return sceneView.getTileHeight(localX, localY, plane);
        return Perspective.getTileHeight(client, new LocalPoint(localX, localY), plane);
    }

    private double cameraX(){
        // Perspective.localToCanvas uses integer camera coordinates on CPU and
        // fixed-point coordinates on GPU; bounds checks must use the same side.
        return client.isGpu() ? client.getCameraFpX() : client.getCameraX();
    }

    private double cameraY(){ return client.isGpu() ? client.getCameraFpY() : client.getCameraY(); }

    private double cameraZ(){ return client.isGpu() ? client.getCameraFpZ() : client.getCameraZ(); }

    int occlusionInterestMargin(){
        var quality = OcclusionQuality.normalize(config.billboardOcclusionQuality());
        return max(0, quality.sampleStep());
    }

    private boolean eligiblePlane(int targetPlane){
        if(config.renderBillboardsOnAllPlanes()) return true;

        var localPlayer = client.getLocalPlayer();
        return localPlayer != null && ScenePlanes.shouldRenderTargetPlane(localPlayer.getWorldView().getPlane(), targetPlane);
    }

    static final class RoofClassification {
        final RoofClassificationKind kind;
        final int roofId;
        final boolean visibleBelow, underRoof;

        private RoofClassification(RoofClassificationKind kind, int roofId, int planeFlags, boolean visibleBelow){
            this.kind = kind;
            this.roofId = roofId;
            this.visibleBelow = visibleBelow;
            this.underRoof = (planeFlags & Constants.TILE_FLAG_UNDER_ROOF) != 0;
        }

        static RoofClassification unknown(){
            return new RoofClassification(RoofClassificationKind.UNKNOWN, -1,0, false);
        }

    }

    enum RoofClassificationKind {
        NON_ROOF, ROOF,
        UNKNOWN
    }

    @RequiredArgsConstructor
    enum UpperPlaneVisibility {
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

    static final class ModelRotation {
        private boolean gpuStatic, noRotation;
        private int sin, cos;
        private float sinFloat, cosFloat;

        void set(int orientation, boolean gpuStatic){
            int angle = orientation & 2047;
            this.gpuStatic = gpuStatic;
            noRotation = angle == 0;
            if(gpuStatic){
                sin = Perspective.SINE[angle];
                cos = Perspective.COSINE[angle];
            } else {
                sinFloat = Perspective.SINEF[angle];
                cosFloat = Perspective.COSINEF[angle];
            }
        }

        int x(float x, float z){
            if(noRotation) return gpuStatic ? (int)x : round(x);
            return gpuStatic ? ((int)z*sin + (int)x*cos) >> 16 : round(x*cosFloat + z*sinFloat);
        }

        int z(float x, float z){
            if(noRotation) return gpuStatic ? (int)z : round(z);
            return gpuStatic ? ((int)z*cos - (int)x*sin) >> 16 : round(z*cosFloat - x*sinFloat);
        }

        int height(int base, float y){ return gpuStatic ? base + (int)y : modelWorldHeight(base, y); }
    }

    private static final class SceneryPart {
        private final ModelRotation rotation = new ModelRotation();
        private int baseHeight;
        private double fallbackDepth;
        private Model model;
        private SceneryModelSnapshot captured;
        private ModelGeometry geometry;

        private void clear(){
            model = null;
            captured = null;
            geometry = null;
        }
    }

    static final class TileCandidate {
        private Tile tile;
        private int sourcePlane;
        private boolean bridgeLinked, includeTerrain;
        private RoofClassification roof;

        private void reset(Tile tile, int sourcePlane, boolean bridgeLinked, boolean includeTerrain){
            this.tile = tile;
            this.sourcePlane = sourcePlane;
            this.bridgeLinked = bridgeLinked;
            this.includeTerrain = includeTerrain;
            this.roof = null;
        }

        private void clear(){
            tile = null;
            roof = null;
        }

        static TileCandidate direct(Tile tile, int sourcePlane, boolean includeTerrain){
            var candidate = new TileCandidate();
            candidate.reset(tile, sourcePlane, false, includeTerrain);
            return candidate;
        }

        static TileCandidate bridge(Tile tile, int sourcePlane){
            var candidate = new TileCandidate();
            candidate.reset(tile, sourcePlane, true, false);
            return candidate;
        }

        private void markDirect(int directSourcePlane, boolean directTerrainEligible){
            sourcePlane = directSourcePlane;
            bridgeLinked = false;
            includeTerrain |= directTerrainEligible;
        }

        private boolean isUpperDirectPlane(int plane){ return !bridgeLinked && sourcePlane > plane; }
    }

    private static final class TerrainGeometry {
        private final SceneTileModel model;
        private final SceneTilePaint paint;
        private final List<WorldTriangle> triangles;
        private final boolean hasBounds;
        private final int minX, maxX, minY, maxY, minHeight, maxHeight;

        private TerrainGeometry(SceneTileModel model, SceneTilePaint paint, List<WorldTriangle> triangles){
            this.model = model;
            this.paint = paint;
            this.triangles = triangles;
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            int minHeight = Integer.MAX_VALUE, maxHeight = Integer.MIN_VALUE;
            for(var triangle : triangles){
                minX = min(minX, min(triangle.x0, min(triangle.x1, triangle.x2)));
                maxX = max(maxX, max(triangle.x0, max(triangle.x1, triangle.x2)));
                minY = min(minY, min(triangle.y0, min(triangle.y1, triangle.y2)));
                maxY = max(maxY, max(triangle.y0, max(triangle.y1, triangle.y2)));
                minHeight = min(minHeight, min(triangle.z0, min(triangle.z1, triangle.z2)));
                maxHeight = max(maxHeight, max(triangle.z0, max(triangle.z1, triangle.z2)));
            }
            this.hasBounds = minX != Integer.MAX_VALUE;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.minHeight = minHeight;
            this.maxHeight = maxHeight;
        }

        private static TerrainGeometry empty(SceneTileModel model, SceneTilePaint paint){
            return new TerrainGeometry(model, paint, Collections.emptyList());
        }

        private boolean matches(SceneTileModel model, SceneTilePaint paint){
            return this.model == model && this.paint == paint;
        }
    }

    @RequiredArgsConstructor
    private static final class CachedFallbackShapes {
        private final int modelSignature;
        private final Shape first;
        private final Shape second;

    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    @EqualsAndHashCode
    private static final class CameraProjectionState {
        private final int cameraX, cameraY, cameraZ, pitch, yaw;
        private final int zoom, viewportX, viewportY, viewportWidth, viewportHeight;
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    static final class ModelGeometry extends SceneryBounds {
        private SceneryFaceBoundsTree faceTree;
        private final float[] verticesX, verticesY, verticesZ;
        private final int[] faceIndices1, faceIndices2, faceIndices3;
        final int vertexCount, faceCount;
        static ModelGeometry from(Model model){ return from(model, false, null); }

        static ModelGeometry copyOf(Model model, ModelGeometry previous){
            return from(model, true, previous);
        }

        private static ModelGeometry from(Model model, boolean copy, ModelGeometry previous){
            float[] x = model.getVerticesX(), y = model.getVerticesY();
            float[] z = model.getVerticesZ();
            int[] f1 = model.getFaceIndices1(), f2 = model.getFaceIndices2();
            int[] f3 = model.getFaceIndices3();
            int vertices = x == null || y == null || z == null
                ? 0
                : min(model.getVerticesCount(), min(x.length, min(y.length, z.length)));
            int faces = f1 == null || f2 == null || f3 == null
                ? 0
                : min(model.getFaceCount(), min(f1.length, min(f2.length, f3.length)));
            if(copy){
                x = copyVertices(x, vertices, previous == null ? null : previous.verticesX);
                y = copyVertices(y, vertices, previous == null ? null : previous.verticesY);
                z = copyVertices(z, vertices, previous == null ? null : previous.verticesZ);
                f1 = SceneryModelSnapshot.copy(f1, faces, previous == null ? null : previous.faceIndices1);
                f2 = SceneryModelSnapshot.copy(f2, faces, previous == null ? null : previous.faceIndices2);
                f3 = SceneryModelSnapshot.copy(f3, faces, previous == null ? null : previous.faceIndices3);
                if(previous != null && vertices == previous.vertexCount && faces == previous.faceCount
                    && x == previous.verticesX && y == previous.verticesY && z == previous.verticesZ
                    && f1 == previous.faceIndices1 && f2 == previous.faceIndices2 && f3 == previous.faceIndices3)
                    return previous;
            }
            var geometry = new ModelGeometry(x, y, z, f1, f2, f3, vertices, faces);
            for(int i=0; i<vertices; i++) geometry.include(x[i], y[i], z[i]);
            return geometry;
        }

        private static float[] copyVertices(float[] vertices, int count, float[] previous){
            if(vertices == null) return null;
            return previous != null && previous.length == count && Arrays.equals(vertices, 0, count, previous, 0, count)
                ? previous : Arrays.copyOf(vertices, count);
        }

        private boolean matches(Model model){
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

    @RequiredArgsConstructor
    private static final class WorldTriangle {
        private final int x0, y0, z0, x1, y1;
        private final int z1, x2, y2, z2;
    }

    @RequiredArgsConstructor
    public static final class TraceTarget {
        final LocalPoint localPoint;
        final int plane;

    }
}
