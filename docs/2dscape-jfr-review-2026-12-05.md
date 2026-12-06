# 2DScape JFR Performance Review

- **Recording:** `build/profiling/20261205-084115-86f45fa63a1f424ebb11d80566859785/2dscape.jfr`
- **Capture window:** 2026-12-05 08:42:43–09:26:16 Australia/Brisbane (43m 34s)
- **Evidence:** 98,633 Java execution samples, 178,723 allocation samples, 598 garbage collections, plus thread park and monitor events.
- **Scope:** Read-only review. No source code was changed.

## Summary

The strongest 2DScape performance issue is occlusion-mask preparation on the overlay render path. The render thread also waits for the mask worker to finish: 24 recorded waits totaled 2.86 seconds, and 19 of them lasted longer than a 16.7 ms frame budget. The longest was 468 ms. World geometry collection is another sizable CPU hotspot.

Allocation churn is high across the application, but the largest allocation total belongs to the obfuscated game/client thread and cannot be assigned to 2DScape. The largest identifiable allocation sites mostly point to startup font loading, RuneLite item-price JSON parsing, Logback initialization, and Java2D image conversion. GC pauses are small as a share of this recording and do not look like the sustained bottleneck.

## Ranked findings

### 1. Mask-worker join stalls the overlay render path

This is the clearest direct evidence of user-visible frame delays.

- There are **24 `jdk.ThreadPark` events** on `Thread-2` (`javaThreadId=70`) whose stacks pass through `CompletableFuture.join()` in `BillboardOcclusionMask.prepare(..., Executor, ...)` at line 139.
- The caller stack continues through `NpcBillboardOverlay.compositePreparedDraws()` and `NpcBillboardOverlay.render()`, then RuneLite's `OverlayRenderer` and `Hooks.drawScene()`. The parked thread is waiting during scene rendering.
- The waits total **2,856 ms** over the capture: average **119 ms**, p95 **357 ms**, maximum **468 ms**. **19/24 exceed 16.7 ms**, 15 exceed 50 ms, and 11 exceed 100 ms.
- The wait site is [BillboardOcclusionMask.java:139](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L139), called from [NpcBillboardOverlay.java:1559](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java#L1559) and [NpcBillboardOverlay.java:352](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java#L352).

These are measured park durations on the render call stack, so they directly extend those scene draws. They do not establish average FPS loss: the recording contains no frame-duration or missed-frame counter.

### 2. Occlusion-mask preparation is the largest 2DScape CPU hotspot

JFR's `hot-methods` view reports these as shares of all Java execution samples, not elapsed frame time:

| Method | Samples | Share |
| --- | ---: | ---: |
| `BillboardOcclusionMask.prepare(..., int)` | 6,807 | 6.90% |
| `BillboardOcclusionMask.Occluder.scanSpan(...)` | 1,911 | 1.94% |
| `BillboardOcclusionMask.Occluder.coverageRow(...)` | 1,523 | 1.54% |
| `BillboardOcclusionRegions.intersects(...)` | 822 | 0.83% |

The samples land in the mask's row/span rasterization and coverage work: [BillboardOcclusionMask.java:205](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L205), [BillboardOcclusionMask.java:393](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L393), [BillboardOcclusionMask.java:1260](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L1260), and [BillboardOcclusionMask.java:1296](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L1296). Together with the join stalls above, this points to mask construction as both sustained CPU work and a critical-path risk on heavier frames.

### 3. World occluder geometry collection adds substantial CPU work

The following distinct `hot-methods` entries total **6.72%** of execution samples:

| Method | Samples | Share |
| --- | ---: | ---: |
| `BillboardWorldOcclusionCollector.rotatedModelX(...)` | 2,665 | 2.70% |
| `collectSceneObjectPartOccluders(...)` | 1,202 | 1.22% |
| `collectTerrainTile(...)` | 1,181 | 1.20% |
| `ModelGeometry.from(Model)` | 787 | 0.80% |
| `collectSceneTileObjectOccluders(...)` | 787 | 0.80% |

These samples point to repeated model-coordinate transforms and scene/tile geometry collection in [BillboardWorldOcclusionCollector.java:549](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L549), [BillboardWorldOcclusionCollector.java:661](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L661), [BillboardWorldOcclusionCollector.java:1323](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L1323), [BillboardWorldOcclusionCollector.java:1471](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L1471), and [BillboardWorldOcclusionCollector.java:2352](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L2352).

### 4. Application allocation churn is high, but most cannot be attributed to 2DScape

- JFR's thread-allocation view assigns **193.2 GB (92.97%)** of recorded thread allocation to `Thread-2` over 43m 34s, about 4.4 GB per capture minute. Samples on this thread include obfuscated client-loop frames (`uu.run()`, `uu.dv()`, `client.ip(...)`) as well as plugin render frames; this is not a 2DScape-only figure.
- The largest sampled allocation sites are `HashMap.newNode` (15.40%), `JsonReader` construction (11.53%), and `HashMap.resize` (6.56%). Regex compilation/matcher sites together contribute about 16.7% of sampled allocation pressure.
- The inspected `HashMap.newNode` stack includes RuneLite font preloading; `JsonReader` samples run through scheduled `ItemClient.getPrices()` parsing; and an inspected `Pattern.compile` stack is in Logback rolling-file policy initialization. `DataBufferInt` (1.84%) samples point to Java2D Direct3D image-blit conversion. The top-frame summary alone does not attribute every `HashMap.resize` or regex sample.
- The largest directly named 2DScape allocation site in the top-25 allocation view is `NpcBillboardOverlay.buildFaces(...)` at **0.99%**. This is small compared with the generic application-wide sites above; the allocation profile does not show a dominant 2DScape allocation site.

Allocation-site percentages are normalized JFR allocation-sample weights, not exact object counts. The high thread total indicates substantial churn, but the stacks do not support assigning most of it to this plugin.

### 5. Other CPU work in the process

The next-largest hot-method entries include RuneLite GPU `ModelUploader.uploadSortedModel(...)` at **6.43%** and an obfuscated client method, `fq.ud(...)`, at **5.16%**. These are notable overall process costs but are not identified as 2DScape methods. They provide context for the rest of the rendering workload.

## GC and contention context

- The recording contains **598 collections** and **745 pause events**, totaling **3.86 seconds** of GC pause time, about **0.15%** of capture time.
- Pause median: **4.48 ms**; p95: **12.5 ms**; p99: **16.2 ms**; maximum: **29.6 ms**. Late post-collection heap occupancy stays around **468–525 MB**, with no end-of-recording growth pattern suggesting a live-heap leak.
- JFR recorded **34 Java monitor-block events** totaling **2.44 seconds**. The longest was a **1.39 s** `ClientLoader.get()` startup wait. One isolated 11.5 ms contention sample is in `NpcBillboardOverlay.observeTileObject()` while handling `drawObject`; it is worth watching but is not a repeated pattern in this capture.
- The large counts for monitor waits, sleeps, and thread parks include normal idle and asynchronous waiting. The 24 `CompletableFuture.join()` events above are singled out because their stack is on the overlay render path.

## Limits

Execution-sample percentages are statistical shares of sampled Java stacks, not exact CPU percentages or per-frame durations. Allocation percentages are sampled weights. JFR captured direct join wait durations, but it did not capture rendered-frame times, FPS, or dropped-frame counts, so the results cannot be converted into an average FPS impact. The source links refer to the current working-tree line numbers.
