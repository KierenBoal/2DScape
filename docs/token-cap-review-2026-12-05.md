# 2DScape source token-cap review

**Audit date:** 2026-12-05  
**Plugin version:** 1.3.8  
**Scope:** read-only review of source-token usage; no source, test, or build files changed.

## Result

The current working-tree snapshot contains **208,457 tokens** under the same source-selection, comment-stripping, and `cl100k_base` encoding used by [run.bat](../run.bat). That is **8,457 tokens (4.2%) above 200,000**.

The three largest files account for **69,475 tokens**, exactly one third of the measured total:

- [NpcBillboardOverlay.java](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java#L283): 32,356
- [BillboardWorldOcclusionCollector.java](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java#L362): 22,891
- [BillboardOcclusionMask.java](../src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java#L205): 14,228

These files contain the render coordinator, scene-geometry collection, and per-pixel occlusion mask. They are large because they implement the plugin’s core 3D-to-2D rendering and visibility behavior. Removing them is a major feature redesign, not a cleanup pass.

The smallest clearly separable feature found that crosses the threshold is retro actor overhead replacement. Its three renderer files total **10,663 tokens**. Removing those files alone would leave **197,794 tokens**, before removing the overlay, event, and config wiring. The setting defaults off, so this is an optional feature for new users, though existing users may rely on it.

## What the counter measures

`run.bat` sorts and counts only `src/main/java/**/*.java`. It applies a regular expression that recognizes Java string and character literals before line and block comments, replaces comments with one space, joins the files with newlines, and tokenizes the result with `tiktoken` `cl100k_base`.

Consequences for reduction work:

- Comments and Javadocs are already removed from the measured source.
- String literals, annotations, identifiers, punctuation, and formatting whitespace still count. Config labels and descriptions are real source cost.
- Tests, test resources, README, images, Gradle files, docs, and `src/retroNpcCompat/java` do not count.
- Moving code between files under `src/main/java` does not reduce the total. Disabling a config setting at runtime does not reduce it either; the implementation must be removed or shortened.
- The batch file warns at 150,000, asks for Enter at 200,000, and hard-fails at 250,000. The 200,000 target in this review is the requested review cap, not the script’s hard-stop threshold.

The count was reproduced without running the rest of `run.bat` (which would build, test, and launch the client). The Python counter matched the batch file’s source scope and stripping expression. Per-file counts in the checklist sum to the combined count.

## Token distribution by component

| Component | Main Java files | Tokens | Share |
|---|---:|---:|---:|
| Core package | 12 | 51,550 | 24.7% |
| Rendering | 43 | 51,162 | 24.6% |
| Occlusion | 18 | 49,192 | 23.6% |
| Targeting | 24 | 19,600 | 9.4% |
| Features | 9 | 17,323 | 8.3% |
| State | 17 | 11,368 | 5.5% |
| Compatibility | 2 | 5,502 | 2.6% |
| Export | 8 | 2,760 | 1.3% |
| **Total** | **133** | **208,457** | **100%** |

“Core package” is the root package: it includes the overlay, plugin, config, debug renderer, changelog, and small shared types. Rendering and occlusion together use **100,354 tokens (48.2%)**. Targeting and state code support the same shared billboard pipeline, so their package totals are not standalone optional-feature costs.

## Largest individual files

Counts below are exact after the batch file’s comment stripping. The checklist contains all 133 per-file counts.

| Rank | File | Tokens | Review |
|---:|---|---:|---|
| 1 | `NpcBillboardOverlay.java` | 32,356 | Coordinator for target collection, caching, draw preparation, occlusion, compositing, shadows, export, and overhead/bubble overlays. Largest file; much of it is shared pipeline code. |
| 2 | `occlusion/BillboardWorldOcclusionCollector.java` | 22,891 | Collects terrain, scene objects, nested scenes/boats, and projected occluder geometry. Large, but it covers several distinct geometry sources and visibility cases. |
| 3 | `occlusion/BillboardOcclusionMask.java` | 14,228 | Rasterizes occluder coverage and transparency into the mask used by compositing. Core behavior and hot pixel loops. |
| 4 | `NpcSnapPlugin.java` | 7,137 | RuneLite event hooks, lifecycle, config migration, menu/export integration, and target tracking. Many small handlers are framework entry points. |
| 5 | `rendering/BillboardFrameBuffer.java` | 6,172 | Draws/composites prepared billboards against depth, mask, and paint-order data. Core renderer. |
| 6 | `NpcSnapDebug.java` | 4,922 | Optional debug visuals and performance display; removing only metrics does not remove the rest of this class. |
| 7 | `features/RetroHitsplatRenderer.java` | 4,559 | Retro hitsplat vector rendering. Part of the optional retro overhead feature. |
| 8 | `NpcSnapConfig.java` | 4,499 | 59 config items, their annotations, labels, descriptions, and defaults. |
| 9 | `features/SkillingThoughtBubbleOverlay.java` | 4,415 | Skill icon bubble drawing and animation presentation. |
| 10 | `rendering/BillboardDepthCalculator.java` | 4,152 | Shared depth and projection calculations. |
| 11 | `compatibility/RetroModelCompatibility.java` | 3,346 | RetroNPC Swapper integration and model replacement handling. |
| 12 | `rendering/SpriteShadowRenderer.java` | 3,303 | Shadow mask/projection presentation and reusable shadow work. |
| 13 | `features/ActorOverheadRenderer.java` | 3,181 | Replaces native actor overhead drawing when enabled. |
| 14 | `features/RetroChatRenderer.java` | 2,923 | Retro chat colors/effects. |
| 15 | `occlusion/BillboardSceneVisibility.java` | 2,905 | Scene visibility tracking and filtering. |
| 16 | `rendering/ShadowProjection.java` | 2,560 | Shadow projection geometry. |
| 17 | `targeting/BillboardClassificationDebug.java` | 2,442 | Classification decisions and their diagnostics; it also participates in observed-target resolution. |
| 18 | `rendering/BillboardGeometryUtils.java` | 2,421 | Shared geometry operations. |
| 19 | `rendering/BillboardRenderRequestFactory.java` | 2,302 | Builds shared render requests for targets. |
| 20 | `targeting/BillboardTargetEligibility.java` | 2,201 | Decides which targets are eligible for billboard rendering. |
| 21 | `rendering/BillboardColorUtils.java` | 2,185 | Shared color and shading helpers. |
| 22 | `compatibility/InteractHighlightCompatibility.java` | 2,156 | Integrates sprite outlines with RuneLite’s Interact Highlight settings. |
| 23 | `rendering/BillboardOutlineRenderer.java` | 2,150 | Optional outline/inline drawing. |
| 24 | `state/BillboardPerformanceMetrics.java` | 1,990 | Timing and counter storage for the debug performance display. |
| 25 | `rendering/ActorWorldPlane.java` | 1,860 | Optional actor-plane projection for improved click accuracy. |

## Candidate feature cuts

The figures in the first two columns are exact token counts for the listed files. “Remainder” is the current total minus those direct files; it is **not** a compileable hypothetical build, because shared references and feature wiring remain. Complete feature removal also removes some wiring from the overlay, plugin, and config, so the final count should be re-run after a proposed cut.

| Candidate | Direct files / known spans | Remainder before wiring cleanup | Assessment |
|---|---:|---:|---|
| Retro actor overhead replacement | 10,663 tokens in `ActorOverheadRenderer`, `RetroChatRenderer`, `RetroHitsplatRenderer` | 197,794 | Best single-feature boundary found for crossing 200k. Removes custom HP/overhead chat/hitsplat/prayer rendering; native overheads return. Config defaults off. Also remove its overlay/event wiring and handle the legacy config keys deliberately. |
| Custom shadows | 8,359 tokens in seven shadow files | 200,098 | Very close, but direct files alone miss by 98. Removing config/overlay shadow selection and projection code should add savings. Changes the default visual result (`shadowType` defaults to `FLAT`). |
| Debug drawing and metrics | 6,912 tokens in `NpcSnapDebug` and `BillboardPerformanceMetrics` | 201,545 | Misses by 1,545 before removing instrumentation and config hooks. The debug renderer also owns non-metric visuals; identify exactly which debug features to retain. |
| Skilling bubbles | 5,862 tokens in four dedicated feature files | 202,595 | Misses by 2,595 before removing plugin/config/overlay hooks. The bubble is enabled by default. |
| Compatibility package | 5,502 tokens in both compatibility files | 202,955 | Misses by 2,955 before removing integration hooks. This removes both RetroNPC Swapper support and Interact Highlight integration; these can be considered separately. |
| Export package | 2,760 tokens in eight `export/` files | 205,697 | Package-only cut is insufficient. Export also has at least 3,029 tokens in identified overlay/plugin/config spans, plus its 980-token `ShadowExportImage`; setup, event dispatch, and other references remain. Removing the full opt-in export path may be viable, but its complete savings require deleting those embedded spans too. |

The dedicated retro overhead renderers alone are enough to clear the measured gap with about 2,200 tokens of headroom before wiring cleanup. That is the cleanest one-feature option found while retaining the core billboard renderer. Another direct-file combination—skilling bubbles plus the export package—is 8,622 tokens and would leave 199,835 before removing integration code; the 165-token margin is too small to rely on until the wiring is also removed and recounted.

If retaining all current features is mandatory, the measured direct modules do not reveal a safe, behavior-preserving 8,457-token reduction. A 190,000 target would require 18,457 tokens of reduction. For scale, removing the retro overhead files and all seven shadow files is 19,022 direct tokens, but would remove two visible feature sets and still needs a recount after integration cleanup.

## Where the source appears wasteful

### High-cost code that is not safe to compress casually

- **Overlay orchestration** is exceptionally large, but it combines several systems. Removing all of `NpcBillboardOverlay` is not a reasonable size cut. Its export capture/render methods contribute a distinct optional block, while target selection, cache, render, occlusion, compositing, and shadows are shared.
- **Occlusion collection and masking** account for 37,119 tokens across the two largest occlusion files. The collector handles terrain, objects, nested scenes, and boat/world-view cases; the mask performs per-pixel sampling and transparency composition. Broad loop merging or callback abstraction can obscure correctness and add hot-path indirection.
- **Frame buffer and depth math** are large but central to drawing and sorting sprites. They are not optional features merely because they appear as separate files.
- **Plugin event handlers** repeat RuneLite API entry points. Replacing these with a generic dispatcher is unlikely to remove much source and makes lifecycle/event paths less direct.

### Small, lower-return opportunities

- `NpcSnapConfig.java` is 4,499 tokens for 59 independent settings. Its annotations and user-facing labels/descriptions account for part of that. Removing options is a product/config migration decision; shortening descriptions would save far less than the 8,457-token gap and reduce clarity.
- `NpcSnapChangelog.java` is 1,699 tokens. It stores 17 releases, while `announce` only reports the latest five missed releases. The 12 older release constructor entries encode to about 368 tokens before surrounding line whitespace, so pruning them is low-return and only makes sense if the long local history is not needed.
- Several repeated patterns are already consolidated in the current source: preview keys reuse `BillboardCacheKey`, state comparisons use `knownChanged`, plugin export-menu filtering delegates to the shared object-action check, and value keys already use Lombok equality. These should not be counted as pending savings.
- Splitting a large class into more Java files has zero effect on the gate. Compressing identifiers or minifying formatting could reduce tokens but harms the code’s reviewability; it is not a good first response for a plugin already going through review.

## Feature coverage checked

The config has **59 `@ConfigItem` entries** across frame/rotation, target selection, world-object categories, rendering/occlusion, shadows, interaction outlines, retro effects, and debug/logging. The README also describes sprite export, crowd behavior, spells/projectiles, transparent scenery, Sailing limitations, click accuracy, skilling bubbles, and RetroNPC Swapper compatibility. Each config item and README feature claim is checked in the [complete checklist](token-cap-review-checklist-2026-12-05.md).

Important config details for any future reduction:

- A feature’s default-off setting still costs the full source implementation.
- Hidden legacy retro-overhead settings are part of a migration path. Do not simply delete or rename those keys.
- World-object classification, targeting, scenery occlusion, and click handling share classes. Removing only one world-object category will save much less than removing the broader target/scene pipeline.
- “Sailing partially works” is a README limitation, not a dedicated source-only feature that can be removed without affecting the shared nested-scene/boat occlusion path.

## Audit coverage and limits

- Counted and classified all **133** files under the batch gate, including exact per-file counts in the checklist.
- Checked all **59** config items and the README’s feature claims.
- Inventory lists all **282** non-generated, non-ignored repository inputs before the two audit deliverables. The **149** files outside the gate are individually listed as excluded; test sources are scope-checked only and were not behavior-reviewed.
- The working tree already contained unrelated modified source files before this review. This count is a snapshot of that current tree; re-run the counter after any further edits.
- No build or tests were run. Only the two requested Markdown review documents were added.
