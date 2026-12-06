# 2DScape JFR Performance Review

- Recording: `build/profiling/20261204-174603-1b4c76183d514ccea3d1be38a8368705/2dscape.jfr`
- Capture window: 2026-12-04 17:46:51–18:00:28 Australia/Brisbane (13m 37s)
- Scope: read-only review; no code changed.

## Executive summary

The clearest 2DScape cost is billboard occlusion-mask preparation and world-occluder projection. The JFR also captured five roughly 10 ms waits on the game/render thread while the mask path joined its worker. Those waits are credible causes of individual long frames, especially under high system load. The recording does not include frame-time or dropped-frame events, so it cannot support a measured FPS gain.

The machine itself was busy: whole-machine CPU averaged 68.1% (90th percentile 82.1%, peak 99.6%), while the RuneLite JVM averaged about 6.2% of system CPU. This strongly supports the note that other PC activity affected the run, though JFR cannot identify which other processes used the CPU.

## Ranked findings

### 1. Occlusion-mask work is the main 2DScape CPU hotspot

**Evidence**

- `BillboardOcclusionMask.prepare(...Rectangle...)`: 2,906 Java execution samples, 9.59% of the recording’s Java execution samples.
- Its row work is also prominent: `Occluder.scanSpan` 4.32% and `Occluder.coverageRow` 3.03%.
- World-occluder projection and collection add more: `projectModelVertex` 3.21%, `collectSceneObjectPartOccluders` 1.21%, `ModelGeometry.from` 1.18%, and `emitTriangles` 1.12%.
- The 12 visible 2DScape methods in the top-25 hot-method list sum to about 29.3% of Java execution samples. This is a sampled share, not a per-frame duration or wall-clock percentage.
- The mask is prepared from the overlay render path: [NpcBillboardOverlay.java:1559](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java#L1559), with the main mask work in [BillboardOcclusionMask.java:177](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L177).

**Estimated gain**

- Scenario, not a prediction: cutting the mask’s `prepare`/`scanSpan`/`coverageRow` work by 50% would reduce sampled Java execution work by roughly 8.5 percentage points. Halving all visible 2DScape top-25 hot methods would reduce it by about 14.7 points.
- These are gains within sampled JVM Java work, not FPS gains. The impact on whole-machine CPU would be much smaller because the JVM averaged 6.2% of system CPU.

### 2. The worker join can block a render frame

**Evidence**

- JFR recorded five `Thread-2` parks in `CompletableFuture.join()` inside `BillboardOcclusionMask.prepare`, lasting 10.0–10.4 ms each. They clustered between 17:50:40.703 and 17:50:43.272.
- The wait is at [BillboardOcclusionMask.java:112](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L112). It occurs in the render callback before compositing.
- The split-worker path is gated on a large workload, including at least 256 occluders and a sufficiently large clip. The waits were not recorded throughout the run.

**Estimated gain**

- On frames with a captured wait, fully removing or overlapping that wait could free up to about 10 ms of critical-path time. At 60 Hz, that is most of a 16.7 ms frame budget.
- Only five waits were captured, so this does not imply a comparable average-FPS improvement. JFR does not show how many frames missed their deadline.

### 3. Billboard generation and shadow capture create allocation churn

**Evidence**

- `NpcBillboardOverlay.buildFaces` and the `FaceDraw` class each account for about 3% of sampled allocation pressure.
- A sampled billboard-render stack goes through `SpriteShadowRenderer.SourceAlpha`, which copies image pixels with `getDataElements` for images outside the direct `TYPE_INT_ARGB` path: [NpcBillboardOverlay.java:3035](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java#L3035), [SpriteShadowRenderer.java:253](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteShadowRenderer.java#L253).
- `IntegerInterleavedRaster.getDataElements` is the top allocation site overall at 15.19%, but its stacks include other plugins and overlays too. That percentage cannot be assigned to 2DScape.

**Estimated gain**

- Halving `FaceDraw` allocations would reduce total sampled allocation pressure by about 1.5 percentage points. The pixel-copy path’s 2DScape share is not measurable from this capture because the same allocation site is shared across overlays.
- Lower allocation could reduce heap churn, but the measured GC pauses occupied only about 0.13% of the capture. Expect a modest average-frame benefit unless the allocation change also removes work from the render callback.

### 4. GC causes occasional pauses, but is not the sustained bottleneck

**Evidence**

- 198 GC pauses totaled 1.08 seconds. Median pause was 4.37 ms, 95th percentile 13.5 ms, and maximum 17.1 ms.
- The `Thread-2` allocation statistic was 20.9 GB (87.0% of JFR-recorded thread allocation). That thread runs shared client and plugin paths, so this is not a 2DScape-only total.

**Estimated gain**

- Even eliminating every recorded GC pause would save only about 0.13% of capture wall time on average. It could avoid individual pause-sized hitches, but GC tuning is lower priority than the render-thread mask work.

## Attribution and limits

- An identifiable non-2DScape Java hotspot is RuneLite GPU `ModelUploader.uploadSortedModel` at 3.71%; obfuscated game-client methods also appear in the top list, including one at 4.57%. Native-method samples are dominated by `Net.poll`, the AWT event loop, and `WEPoll.wait`, which are mostly waits rather than GPU computation.
- Some high allocation sites are from other plugins: regex compilation samples include Odablock and Konar Reminder paths; raster-copy samples include Radius Markers and Shortest Path as well as NpcSnap.
- The machine CPU figures corroborate external load, but the recording cannot name the responsible processes.
- JFR has CPU samples, allocation samples, GC pauses, and thread parks, but no rendered-frame durations or dropped-frame counter. The wait measurements are direct evidence of blocking; estimated CPU/allocation gains are scenarios based on sample shares, not benchmark results.
