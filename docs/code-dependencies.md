# 2DScape dependency map

145 production Java files · 188,219 tokens using the counter in run.bat · 512 compiled dependencies between files.

Nested classes are grouped with their source file. The map combines jdeps class references with source-only type matches (†), which include imports and inlined constants. It omits third-party dependencies and implicit event dispatch. Per-file counts may differ slightly from the joined total.

## Paths to review

- NpcSnapPlugin manages lifecycle, event handlers and export menus. SceneDrawCallbacks and NpcBillboardOverlay decide which scene renderables are replaced.
- NpcBillboardOverlay uses targeting and state to select and schedule work. SpriteFrameBuffer combines draws using depth and OcclusionMask. WorldOcclusionCollector builds the occluders.
- RetroItemOverlay builds inventory icons with ItemModelRenderer and RetroItemSprite. RetroGridPreview shares the icon cache. SpriteColors and SpriteSampler also serve world rendering.
- SpritePngExporter writes captured frames asynchronously. ExportUpscale and the largest frame determine whether the requested scale fits.

## Refactoring constraints

- Capture model colours, tint and geometry before requesting another animated model. The client can reuse buffers between actors. The occlusion collector caches a snapshot or a missing result per renderable. The snapshot retains the live model only for identity.
- Keep animation identity separate from individual frames. Cache invalidation uses both, while the scheduler can defer a frame update.
- Preserve the distinction between an unresolved projectile and a resolved projectile without a replacement. Launch evidence and extended positions expire at different times.
- Compare shallow viewing angles and fences when changing occlusion. The low-angle benchmark disagreed with its stored hashes before the cleanup, so compare against a baseline build as well.
- Measure mask timings alongside pixel output. Removing the scanline optimisation increased mask time in the shallow scenes tested.

## Package totals

| Package | Files | Tokens | Depends on |
|---|---:|---:|---|
| compatibility | 2 | 4,246 | plugin, rendering, state, targeting |
| export | 9 | 2,396 | plugin, rendering, targeting |
| features | 9 | 18,496 | plugin, rendering, targeting |
| occlusion | 18 | 36,207 | compatibility, plugin, rendering, state, targeting |
| plugin | 19 | 53,827 | compatibility, export, features, occlusion, rendering, state, targeting |
| rendering | 49 | 51,394 | compatibility, features, occlusion, plugin, state, targeting |
| state | 15 | 7,149 | plugin, rendering, targeting |
| targeting | 24 | 14,504 | features, occlusion, plugin, rendering |

## Files by size

| Source | Tokens | Uses | Used by |
|---|---:|---|---|
| [NpcBillboardOverlay](../src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java) | 22,201 | ActorDrawOrderTracker, ActorGroundAnchor, ActorOverheadRenderer, ActorStackTracker, ActorWorldPlane, BillboardConstants, BillboardTargetEligibility, BuiltFaces, CachedBillboard, CanvasPoint, ClassificationDebug, CollectedCandidates, DepthSurface, DrawGeometry, EffectDedupKey, EffectGeometry, ExportAngles, ExportAnimationFrames, ExportBatch, ExportFrame, ExportPaths, ExportUpscale, FaceDraw, FaceRasterizer, FrameRenderableTracker, FrameUpdatePlan, GroundItemTracker, HoverTargets, IdentitySets, InteractHighlightCompatibility, InteractionState, ModelBounds, ModelFaces, NpcSnapConfig, NpcSnapDebug, NpcSurfaceClip, ObjectClassification, ObjectClassifier, ObjectExportResolver, ObjectExportTarget, ObjectObservation, ObjectObservationBuilder, OcclusionDebugSampler, OcclusionMask, OcclusionQuality, OcclusionRegions, OccupiedTileKey, OutlineRenderer, OwnedModel, PaintOrder, PreparedDraw, ProjectileGeometry, ProjectilePosition, RedrawReason, RenderMetrics, RenderQuality, RenderRequest, RenderRequestFactory, RenderResult, RenderUpscale, RenderablePart, RetroModelCompatibility, RetroProjectile, RetroProjectileTracker, SceneDrawCallbacks, SceneProjection, SceneVisibility, SceneryCategories, SceneryCategory, ScreenFade, ShadowExportImage, ShadowLightVector, ShadowLighting, ShadowProjection, SkillingThoughtBubbleOverlay, SpriteAngles, SpriteBrightness, SpriteCache, SpriteCacheKey, SpriteCapture, SpriteColors, SpriteFrameBuffer, SpriteGeometry, SpriteOrientation, SpriteShadowMask, SpriteShadowRenderer, SpriteShadowType, SpriteTarget, SpriteVisibility, StaticScenerySprites, TargetKey, TargetType, TextureResolver, TextureSample, TextureUvs, TrackedGroundItem, UpdateQueue, UpdateScheduler, UpdateScore, UpdateSnapshot, UpdateState, VerticalAnchor, WorldOcclusionCollector, WorldViewCoordinates, WorldViewVisibility | NpcSnapPlugin |
| [WorldOcclusionCollector](../src/main/java/com/kierenboal/npcsnap/occlusion/WorldOcclusionCollector.java) | 16,513 | BillboardConstants, BoatOcclusionFilter, GamePalette, IdentitySets, ModelFaces, NpcSnapConfig, ObjectObservation, ObjectObservationBuilder, OcclusionMask, OcclusionQuality, OcclusionRegions, PreparedDraw, RenderRequest, RenderablePart, RetroModelCompatibility, ScenePlanes, SceneProjection, SceneTiles, SceneVisibility, SceneryBounds, SceneryFaceBoundsTree, SceneryModelRotation, SceneryModelSnapshot, SceneryOcclusionFilter, SpriteColors, TerrainSurface, TextureCacheEntry, TextureResolver, TextureSample, TextureUvs, TileVisits, WorldViewVisibility | NpcBillboardOverlay, SceneryModelSnapshot |
| [OcclusionMask](../src/main/java/com/kierenboal/npcsnap/occlusion/OcclusionMask.java) | 10,503 | OcclusionQuality, OcclusionRegions, SpriteColors, SupportingFootprint, TerrainSurface, TextureSample | NpcBillboardOverlay, OcclusionDebugSampler, SpriteFrameBuffer, WorldOcclusionCollector |
| [RetroItemSprite](../src/main/java/com/kierenboal/npcsnap/RetroItemSprite.java) | 6,060 | ItemOutline, NpcSnapColorBanding, RenderUpscale, SpriteColors, SpriteSampler | RetroGridPreview, RetroItemOverlay |
| [SpriteFrameBuffer](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteFrameBuffer.java) | 5,477 | DepthSurface, DrawGeometry, OcclusionMask, PreparedDraw, ProjectedQuad, RenderResult, RenderUpscale, ScreenFade, SpriteColors, SpriteSampler, SupportingFootprint, TriangleRasterizer | NpcBillboardOverlay |
| [NpcSnapPlugin](../src/main/java/com/kierenboal/npcsnap/NpcSnapPlugin.java) | 5,317 | ConfigChangeHandler, ExportBatch, ExportPaths, HoverTargets, InteractHighlightCompatibility, ItemOutline, NpcBillboardOverlay, NpcSnapChangelog, NpcSnapConfig, ObjectExportTarget, OcclusionQuality, RendererAvailabilityWarning, RetroGridPreview, RetroItemOverlay, RetroModelCompatibility, RetroProjectileTracker, SceneDrawCallbacks, SceneVisibility, ScreenFade, SkillingActivityTracker, SpritePngExporter, SpriteShadowMigration | — |
| [RetroItemOverlay](../src/main/java/com/kierenboal/npcsnap/RetroItemOverlay.java) | 4,989 | ExportBatch, ExportPaths, ExportUpscale, GamePalette, ItemModelRenderer, ItemOutline, ItemRotation, ItemStackVariants, NpcSnapConfig, RenderUpscale, RetroGridPreview, RetroItemSprite | NpcSnapPlugin, RetroGridPreview |
| [ItemModelRenderer](../src/main/java/com/kierenboal/npcsnap/rendering/ItemModelRenderer.java) | 4,812 | GamePalette, ItemRotation, ModelFaces, SpriteColors, SpriteGeometry, TextureResolver, TextureSample, TextureUvs, TriangleRasterizer | RetroItemOverlay |
| [NpcSnapConfig](../src/main/java/com/kierenboal/npcsnap/NpcSnapConfig.java) | 4,676 | ExportUpscale, ItemOutline, ItemRotation, OcclusionQuality, RenderUpscale, ShadowLighting, SpriteShadowType | ActorOverheadRenderer, BillboardTargetEligibility, ClassificationDebug, ItemRotation, NpcBillboardOverlay, NpcSnapDebug, NpcSnapPlugin, ObjectClassification, ObjectClassifier, OutlineRenderer, RenderRequestFactory, RetroItemOverlay, RetroProjectile, RetroProjectileTracker, SceneDrawCallbacks, SceneryCategories, SkillingThoughtBubbleOverlay, SpriteBrightness, SpriteOrientation, WorldOcclusionCollector |
| [RetroProjectileTracker](../src/main/java/com/kierenboal/npcsnap/features/RetroProjectileTracker.java) | 3,438 | NpcSnapConfig, ProjectilePosition, RetroProjectile | NpcBillboardOverlay, NpcSnapPlugin |
| [RetroHitsplatRenderer](../src/main/java/com/kierenboal/npcsnap/features/RetroHitsplatRenderer.java) | 3,185 | — | ActorOverheadRenderer |
| [SceneProjection](../src/main/java/com/kierenboal/npcsnap/rendering/SceneProjection.java) | 3,135 | CanvasPoint, EffectGeometry, ObjectObservation, RenderablePart, SceneVisibility, WorldViewCoordinates | ActorGroundAnchor, ActorWorldPlane, DepthSurface, EffectGeometry, NpcBillboardOverlay, NpcSurfaceClip, ProjectileGeometry, ShadowProjection, WorldOcclusionCollector |
| [SkillingThoughtBubbleOverlay](../src/main/java/com/kierenboal/npcsnap/features/SkillingThoughtBubbleOverlay.java) | 3,117 | DrawGeometry, NpcSnapConfig, PreparedDraw, RenderRequest, ScreenFade, SkillingActivityTracker, WorldViewVisibility | NpcBillboardOverlay |
| [NpcSnapDebug](../src/main/java/com/kierenboal/npcsnap/NpcSnapDebug.java) | 2,956 | CachedBillboard, DrawGeometry, NpcSnapConfig, PreparedDraw, ProjectedQuad, RedrawReason, RenderMetrics, RenderRequest, RenderResult | NpcBillboardOverlay |
| [ItemRotation](../src/main/java/com/kierenboal/npcsnap/ItemRotation.java) | 2,802 | NpcSnapConfig, SpriteAngles | ItemModelRenderer, NpcSnapConfig, RetroItemOverlay |
| [SpriteShadowRenderer](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteShadowRenderer.java) | 2,697 | SpriteColors, SpriteGeometry, SpriteShadowMask, SpriteShadowType | NpcBillboardOverlay, SpriteShadowMask |
| [ActorOverheadRenderer](../src/main/java/com/kierenboal/npcsnap/features/ActorOverheadRenderer.java) | 2,644 | DrawGeometry, NpcSnapConfig, PreparedDraw, RetroChatRenderer, RetroHitsplatRenderer | NpcBillboardOverlay |
| [RetroModelCompatibility](../src/main/java/com/kierenboal/npcsnap/compatibility/RetroModelCompatibility.java) | 2,605 | IdentitySets, ObjectClassification, ObjectObservation, OwnedModel, RenderablePart, SceneTiles, UpdateScheduler | NpcBillboardOverlay, NpcSnapPlugin, RenderRequestFactory, SceneVisibility, WorldOcclusionCollector |
| [RetroChatRenderer](../src/main/java/com/kierenboal/npcsnap/features/RetroChatRenderer.java) | 2,323 | — | ActorOverheadRenderer |
| [SpriteGeometry](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteGeometry.java) | 2,262 | CanvasPoint, FaceDraw, RenderRequest, SpriteAngles, SpriteColors | AnimatedTextures, ItemModelRenderer, NpcBillboardOverlay, ProjectileGeometry, SpriteShadowRenderer, TextureSample |
| [SceneVisibility](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneVisibility.java) | 2,246 | BoatOcclusionFilter, RetroModelCompatibility, SceneProjectionSnapshot, SceneryModelSnapshot | NpcBillboardOverlay, NpcSnapPlugin, SceneProjection, WorldOcclusionCollector |
| [ShadowProjection](../src/main/java/com/kierenboal/npcsnap/rendering/ShadowProjection.java) | 2,234 | CanvasPoint, DrawGeometry, ProjectedQuad, SceneProjection, ShadowLightVector, ShadowLighting, SpriteShadowMask, SpriteShadowType | NpcBillboardOverlay, ShadowExportImage |
| [RetroProjectile](../src/main/java/com/kierenboal/npcsnap/features/RetroProjectile.java) | 2,162 | NpcSnapConfig | NpcBillboardOverlay, RetroProjectileTracker |
| [RenderRequestFactory](../src/main/java/com/kierenboal/npcsnap/rendering/RenderRequestFactory.java) | 1,846 | AnimatedTextures, EffectGeometry, ModelProfile, ModelStateHash, NpcSnapConfig, ProjectileGeometry, ProjectilePosition, RenderRequest, RenderablePart, RetroModelCompatibility, SpriteAngles, SpriteOrientation, SpriteTarget, TargetType, TextureResolver, TrackedGroundItem, VerticalAnchor, WorldViewCoordinates | BillboardTargetEligibility, NpcBillboardOverlay |
| [SpriteColors](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteColors.java) | 1,786 | NpcSnapColorBanding | CachedBillboard, GamePalette, ItemModelRenderer, ItemOutline, ModelFaces, NpcBillboardOverlay, OcclusionDebugSampler, OcclusionMask, OutlineRenderer, RetroItemSprite, SceneryModelSnapshot, ScreenFade, ShadowExportImage, SpriteFrameBuffer, SpriteGeometry, SpriteSampler, SpriteShadowMask, SpriteShadowRenderer, TriangleRasterizer, WorldOcclusionCollector |
| [InteractHighlightCompatibility](../src/main/java/com/kierenboal/npcsnap/compatibility/InteractHighlightCompatibility.java) | 1,641 | — | NpcBillboardOverlay, NpcSnapPlugin |
| [SpriteSampler](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteSampler.java) | 1,621 | RenderUpscale, SpriteColors, XbrSampler | RetroItemSprite, SpriteFrameBuffer, SpritePngExporter, XbrSampler |
| [ActorWorldPlane](../src/main/java/com/kierenboal/npcsnap/rendering/ActorWorldPlane.java) | 1,529 | CanvasPoint, DrawGeometry, ProjectedQuad, SceneProjection, SpriteAngles | NpcBillboardOverlay, SpriteOrientation |
| [TextureResolver](../src/main/java/com/kierenboal/npcsnap/rendering/TextureResolver.java) | 1,489 | AnimatedTextures, TextureCacheEntry, TextureSample, TextureUvs | ItemModelRenderer, NpcBillboardOverlay, RenderRequestFactory, WorldOcclusionCollector |
| [BillboardTargetEligibility](../src/main/java/com/kierenboal/npcsnap/targeting/BillboardTargetEligibility.java) | 1,487 | BillboardConstants, EffectGeometry, NpcSnapConfig, ObjectObservation, ProjectileGeometry, RenderRequest, RenderRequestFactory, RenderablePart, ScenePlanes, TrackedGroundItem, WorldViewCoordinates | NpcBillboardOverlay |
| [ProjectedQuad](../src/main/java/com/kierenboal/npcsnap/rendering/ProjectedQuad.java) | 1,454 | CanvasPoint | ActorWorldPlane, DepthSurface, DrawGeometry, NpcSnapDebug, ShadowExportImage, ShadowProjection, SpriteFrameBuffer |
| [PaintOrder](../src/main/java/com/kierenboal/npcsnap/rendering/PaintOrder.java) | 1,434 | BillboardConstants | NpcBillboardOverlay, SpriteTarget |
| [OutlineRenderer](../src/main/java/com/kierenboal/npcsnap/rendering/OutlineRenderer.java) | 1,423 | NpcSnapConfig, SpriteColors, SpriteShadowType | NpcBillboardOverlay, SpriteCacheKey |
| [XbrSampler](../src/main/java/com/kierenboal/npcsnap/rendering/XbrSampler.java) | 1,402 | SpriteSampler | SpriteSampler |
| [SceneryCategories](../src/main/java/com/kierenboal/npcsnap/targeting/SceneryCategories.java) | 1,387 | NpcSnapConfig, SceneryCategory | NpcBillboardOverlay, ObjectClassification |
| [RetroGridPreview](../src/main/java/com/kierenboal/npcsnap/RetroGridPreview.java) | 1,377 | RetroItemOverlay, RetroItemSprite | NpcSnapPlugin, RetroItemOverlay |
| [DrawGeometry](../src/main/java/com/kierenboal/npcsnap/rendering/DrawGeometry.java) | 1,361 | ProjectedQuad | ActorOverheadRenderer, ActorWorldPlane, DepthSurface, NpcBillboardOverlay, NpcSnapDebug, OcclusionDebugSampler, PreparedDraw, RenderResult, ShadowExportImage, ShadowProjection, SkillingThoughtBubbleOverlay, SpriteFrameBuffer |
| [ScreenFade](../src/main/java/com/kierenboal/npcsnap/rendering/ScreenFade.java) | 1,349 | SpriteColors | NpcBillboardOverlay, NpcSnapPlugin, SkillingThoughtBubbleOverlay, SpriteFrameBuffer |
| [NpcSnapChangelog](../src/main/java/com/kierenboal/npcsnap/NpcSnapChangelog.java) | 1,336 | — | NpcSnapPlugin |
| [ClassificationDebug](../src/main/java/com/kierenboal/npcsnap/targeting/ClassificationDebug.java) | 1,317 | NpcSnapConfig, ObjectClassification, ObjectClassifier, ObjectObservation, ProjectileGeometry, RenderablePart | NpcBillboardOverlay |
| [RenderMetrics](../src/main/java/com/kierenboal/npcsnap/state/RenderMetrics.java) | 1,281 | — | NpcBillboardOverlay, NpcSnapDebug |
| [SkillingActivityTracker](../src/main/java/com/kierenboal/npcsnap/features/SkillingActivityTracker.java) | 1,163 | — | NpcSnapPlugin, SkillingThoughtBubbleOverlay |
| [OcclusionRegions](../src/main/java/com/kierenboal/npcsnap/occlusion/OcclusionRegions.java) | 1,156 | PreparedDraw, RenderResult | NpcBillboardOverlay, OcclusionMask, WorldOcclusionCollector |
| [TriangleRasterizer](../src/main/java/com/kierenboal/npcsnap/rendering/TriangleRasterizer.java) | 1,153 | SpriteColors, TextureSample, TextureUvs | FaceRasterizer, ItemModelRenderer, SpriteFrameBuffer |
| [HoverTargets](../src/main/java/com/kierenboal/npcsnap/targeting/HoverTargets.java) | 1,078 | SceneTiles, TrackedGroundItem | InteractionState, NpcBillboardOverlay, NpcSnapPlugin |
| [OcclusionDebugSampler](../src/main/java/com/kierenboal/npcsnap/occlusion/OcclusionDebugSampler.java) | 1,015 | DepthSurface, DrawGeometry, OcclusionMask, PreparedDraw, RenderRequest, SpriteColors, SupportingFootprint | NpcBillboardOverlay |
| [ObjectClassifier](../src/main/java/com/kierenboal/npcsnap/targeting/ObjectClassifier.java) | 1,001 | BillboardConstants, NpcSnapConfig, ObjectClassification, ObjectObservation, RenderablePart | ClassificationDebug, NpcBillboardOverlay, ObjectObservation, ObjectObservationBuilder, SceneDrawCallbacks, SpriteTarget |
| [ModelBounds](../src/main/java/com/kierenboal/npcsnap/rendering/ModelBounds.java) | 999 | ModelProfile | CachedBillboard, ModelProfile, NpcBillboardOverlay, PreparedDraw, UpdateSnapshot, UpdateState |
| [SceneryModelSnapshot](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneryModelSnapshot.java) | 983 | ModelFaces, SpriteColors, WorldOcclusionCollector | SceneVisibility, WorldOcclusionCollector |
| [StaticScenerySprites](../src/main/java/com/kierenboal/npcsnap/targeting/StaticScenerySprites.java) | 952 | IdentitySets, ObjectObservation, ObjectObservationBuilder, SceneTiles | NpcBillboardOverlay |
| [SpritePngExporter](../src/main/java/com/kierenboal/npcsnap/export/SpritePngExporter.java) | 951 | ExportBatch, ExportFrame, ExportPaths, ExportUpscale, RenderUpscale, SpriteSampler | NpcSnapPlugin |
| [SceneryFaceBoundsTree](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneryFaceBoundsTree.java) | 951 | SceneryBounds | WorldOcclusionCollector |
| [EffectGeometry](../src/main/java/com/kierenboal/npcsnap/rendering/EffectGeometry.java) | 931 | SceneProjection, SpriteAngles, VerticalAnchor | BillboardTargetEligibility, NpcBillboardOverlay, RenderRequestFactory, SceneProjection |
| [ItemStackVariants](../src/main/java/com/kierenboal/npcsnap/ItemStackVariants.java) | 902 | — | RetroItemOverlay |
| [WorldViewCoordinates](../src/main/java/com/kierenboal/npcsnap/targeting/WorldViewCoordinates.java) | 887 | RenderablePart | ActorGroundAnchor, BillboardTargetEligibility, NpcBillboardOverlay, ProjectilePosition, RenderRequest, RenderRequestFactory, SceneProjection, SupportingFootprint |
| [DepthSurface](../src/main/java/com/kierenboal/npcsnap/rendering/DepthSurface.java) | 852 | DrawGeometry, ModelProfile, PreparedDraw, ProjectedQuad, RenderRequest, SceneProjection | NpcBillboardOverlay, OcclusionDebugSampler, PreparedDraw, SpriteFrameBuffer |
| [UpdateState](../src/main/java/com/kierenboal/npcsnap/state/UpdateState.java) | 852 | ModelBounds, RenderQuality, UpdateSnapshot | FrameUpdatePlan, NpcBillboardOverlay, UpdateQueue, UpdateScore |
| [UpdateSnapshot](../src/main/java/com/kierenboal/npcsnap/state/UpdateSnapshot.java) | 834 | ModelBounds, ModelStateHash, RenderRequest | FrameUpdatePlan, NpcBillboardOverlay, UpdateScore, UpdateState |
| [SpriteTarget](../src/main/java/com/kierenboal/npcsnap/targeting/SpriteTarget.java) | 824 | BillboardConstants, ObjectClassification, ObjectClassifier, ObjectObservation, PaintOrder, RenderablePart, TargetKey, TargetType, TrackedGroundItem | CollectedCandidates, NpcBillboardOverlay, RenderRequestFactory |
| [PreparedDraw](../src/main/java/com/kierenboal/npcsnap/rendering/PreparedDraw.java) | 813 | DepthSurface, DrawGeometry, ModelBounds, RenderRequest, RenderResult, SupportingFootprint | ActorOverheadRenderer, DepthSurface, NpcBillboardOverlay, NpcSnapDebug, OcclusionDebugSampler, OcclusionRegions, SkillingThoughtBubbleOverlay, SpriteFrameBuffer, WorldOcclusionCollector |
| [SpriteShadowMask](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteShadowMask.java) | 797 | SpriteColors, SpriteShadowRenderer, SpriteShadowType | CachedBillboard, NpcBillboardOverlay, ShadowExportImage, ShadowProjection, SpriteCapture, SpriteShadowRenderer |
| [CachedBillboard](../src/main/java/com/kierenboal/npcsnap/state/CachedBillboard.java) | 778 | BillboardConstants, ModelBounds, RedrawReason, SpriteCacheKey, SpriteCapture, SpriteColors, SpriteShadowMask, TimedCacheEntry | NpcBillboardOverlay, NpcSnapDebug, RedrawReason, SpriteCache |
| [ObjectObservationBuilder](../src/main/java/com/kierenboal/npcsnap/targeting/ObjectObservationBuilder.java) | 768 | ObjectClassification, ObjectClassifier, ObjectObservation, RenderablePart | NpcBillboardOverlay, StaticScenerySprites, WorldOcclusionCollector |
| [SpriteOrientation](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteOrientation.java) | 753 | ActorWorldPlane, NpcSnapConfig, SpriteAngles | NpcBillboardOverlay, RenderRequestFactory |
| [SceneDrawCallbacks](../src/main/java/com/kierenboal/npcsnap/targeting/SceneDrawCallbacks.java) | 747 | NpcSnapConfig, ObjectClassification, ObjectClassifier | NpcBillboardOverlay, NpcSnapPlugin |
| [ShadowExportImage](../src/main/java/com/kierenboal/npcsnap/rendering/ShadowExportImage.java) | 723 | CanvasPoint, DrawGeometry, ProjectedQuad, ShadowLightVector, ShadowLighting, ShadowProjection, SpriteCapture, SpriteColors, SpriteShadowMask | NpcBillboardOverlay |
| [InteractionState](../src/main/java/com/kierenboal/npcsnap/targeting/InteractionState.java) | 701 | HoverTargets, TrackedGroundItem | NpcBillboardOverlay |
| [TargetKey](../src/main/java/com/kierenboal/npcsnap/targeting/TargetKey.java) | 694 | BillboardConstants, TargetType, TrackedGroundItem | NpcBillboardOverlay, SpriteTarget, UpdateQueue |
| [OwnedModel](../src/main/java/com/kierenboal/npcsnap/rendering/OwnedModel.java) | 656 | — | ModelStateHash, NpcBillboardOverlay, RetroModelCompatibility, SpriteBrightness |
| [ModelStateHash](../src/main/java/com/kierenboal/npcsnap/rendering/ModelStateHash.java) | 655 | OwnedModel | RenderRequestFactory, SpriteCacheKey, UpdateSnapshot |
| [GamePalette](../src/main/java/com/kierenboal/npcsnap/rendering/GamePalette.java) | 638 | ModelFaces, SpriteColors | ItemModelRenderer, RetroItemOverlay, WorldOcclusionCollector |
| [SpriteAngles](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteAngles.java) | 571 | — | ActorWorldPlane, EffectGeometry, ExportAngles, ItemRotation, NpcBillboardOverlay, RenderRequestFactory, SpriteGeometry, SpriteOrientation |
| [BoatOcclusionFilter](../src/main/java/com/kierenboal/npcsnap/occlusion/BoatOcclusionFilter.java) | 542 | — | SceneVisibility, WorldOcclusionCollector |
| [SupportingFootprint](../src/main/java/com/kierenboal/npcsnap/occlusion/SupportingFootprint.java) | 534 | RenderRequest, TerrainSurface, WorldViewCoordinates | OcclusionDebugSampler, OcclusionMask, PreparedDraw, SpriteFrameBuffer |
| [RenderRequest](../src/main/java/com/kierenboal/npcsnap/rendering/RenderRequest.java) | 521 | VerticalAnchor, WorldViewCoordinates | BillboardTargetEligibility, DepthSurface, NpcBillboardOverlay, NpcSnapDebug, NpcSurfaceClip, OcclusionDebugSampler, PreparedDraw, RenderRequestFactory, SkillingThoughtBubbleOverlay, SpriteCacheKey, SpriteGeometry, SupportingFootprint, UpdateSnapshot, WorldOcclusionCollector |
| [NpcSnapColorBanding](../src/main/java/com/kierenboal/npcsnap/rendering/NpcSnapColorBanding.java) | 519 | — | FaceRasterizer, RetroItemSprite, SpriteColors |
| [ActorStackTracker](../src/main/java/com/kierenboal/npcsnap/targeting/ActorStackTracker.java) | 511 | IdentitySets, OccupiedTileKey | NpcBillboardOverlay |
| [SpriteVisibility](../src/main/java/com/kierenboal/npcsnap/state/SpriteVisibility.java) | 503 | IdentitySets | NpcBillboardOverlay |
| [SceneTiles](../src/main/java/com/kierenboal/npcsnap/targeting/SceneTiles.java) | 485 | — | GroundItemTracker, HoverTargets, NpcSurfaceClip, ObjectExportResolver, RetroModelCompatibility, StaticScenerySprites, WorldOcclusionCollector |
| [RedrawReason](../src/main/java/com/kierenboal/npcsnap/state/RedrawReason.java) | 471 | CachedBillboard, SpriteCacheKey | CachedBillboard, FrameUpdatePlan, NpcBillboardOverlay, NpcSnapDebug |
| [AnimatedTextures](../src/main/java/com/kierenboal/npcsnap/rendering/AnimatedTextures.java) | 455 | SpriteGeometry | RenderRequestFactory, TextureResolver |
| [UpdateQueue](../src/main/java/com/kierenboal/npcsnap/state/UpdateQueue.java) | 432 | TargetKey, UpdateState | NpcBillboardOverlay |
| [ModelFaces](../src/main/java/com/kierenboal/npcsnap/rendering/ModelFaces.java) | 393 | SpriteColors | GamePalette, ItemModelRenderer, NpcBillboardOverlay, SceneryModelSnapshot, WorldOcclusionCollector |
| [NpcSurfaceClip](../src/main/java/com/kierenboal/npcsnap/occlusion/NpcSurfaceClip.java) | 387 | CanvasPoint, RenderRequest, SceneProjection, SceneTiles | NpcBillboardOverlay |
| [GroundItemTracker](../src/main/java/com/kierenboal/npcsnap/features/GroundItemTracker.java) | 368 | SceneTiles, TrackedGroundItem | NpcBillboardOverlay |
| [SpriteCacheKey](../src/main/java/com/kierenboal/npcsnap/state/SpriteCacheKey.java) | 366 | ModelStateHash, OutlineRenderer, RenderRequest | CachedBillboard, NpcBillboardOverlay, RedrawReason |
| [ActorGroundAnchor](../src/main/java/com/kierenboal/npcsnap/rendering/ActorGroundAnchor.java) | 349 | CanvasPoint, SceneProjection, WorldViewCoordinates | NpcBillboardOverlay |
| [ExportPaths](../src/main/java/com/kierenboal/npcsnap/export/ExportPaths.java) | 345 | — | NpcBillboardOverlay, NpcSnapPlugin, RetroItemOverlay, SpritePngExporter |
| [UpdateScheduler](../src/main/java/com/kierenboal/npcsnap/state/UpdateScheduler.java) | 345 | RenderQuality, RenderablePart | NpcBillboardOverlay, RetroModelCompatibility |
| [ObjectExportResolver](../src/main/java/com/kierenboal/npcsnap/export/ObjectExportResolver.java) | 327 | ObjectExportTarget, SceneTiles | NpcBillboardOverlay |
| [WorldViewVisibility](../src/main/java/com/kierenboal/npcsnap/targeting/WorldViewVisibility.java) | 324 | — | NpcBillboardOverlay, SkillingThoughtBubbleOverlay, WorldOcclusionCollector |
| [FrameUpdatePlan](../src/main/java/com/kierenboal/npcsnap/state/FrameUpdatePlan.java) | 301 | IdentitySets, RedrawReason, UpdateSnapshot, UpdateState | NpcBillboardOverlay |
| [TileVisits](../src/main/java/com/kierenboal/npcsnap/occlusion/TileVisits.java) | 293 | — | WorldOcclusionCollector |
| [RenderQuality](../src/main/java/com/kierenboal/npcsnap/rendering/RenderQuality.java) | 290 | — | NpcBillboardOverlay, UpdateScheduler, UpdateState |
| [ProjectilePosition](../src/main/java/com/kierenboal/npcsnap/rendering/ProjectilePosition.java) | 273 | WorldViewCoordinates | NpcBillboardOverlay, RenderRequestFactory, RetroProjectileTracker |
| [SpriteShadowMigration](../src/main/java/com/kierenboal/npcsnap/SpriteShadowMigration.java) | 272 | ShadowLighting, SpriteShadowType | NpcSnapPlugin |
| [UpdateScore](../src/main/java/com/kierenboal/npcsnap/state/UpdateScore.java) | 268 | UpdateSnapshot, UpdateState | NpcBillboardOverlay |
| [SpriteBrightness](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteBrightness.java) | 267 | NpcSnapConfig, OwnedModel | NpcBillboardOverlay |
| [ActorDrawOrderTracker](../src/main/java/com/kierenboal/npcsnap/targeting/ActorDrawOrderTracker.java) | 254 | — | NpcBillboardOverlay |
| [FrameRenderableTracker](../src/main/java/com/kierenboal/npcsnap/state/FrameRenderableTracker.java) | 243 | IdentitySets | NpcBillboardOverlay |
| [FaceRasterizer](../src/main/java/com/kierenboal/npcsnap/rendering/FaceRasterizer.java) | 241 | FaceDraw, NpcSnapColorBanding, TextureSample, TextureUvs, TriangleRasterizer | NpcBillboardOverlay |
| [SceneryBounds](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneryBounds.java) | 240 | — | SceneryFaceBoundsTree, WorldOcclusionCollector |
| [OccupiedTileKey](../src/main/java/com/kierenboal/npcsnap/targeting/OccupiedTileKey.java) | 238 | — | ActorStackTracker, CollectedCandidates, NpcBillboardOverlay |
| [SceneProjectionSnapshot](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneProjectionSnapshot.java) | 235 | — | SceneVisibility |
| [EffectDedupKey](../src/main/java/com/kierenboal/npcsnap/targeting/EffectDedupKey.java) | 225 | BillboardConstants | NpcBillboardOverlay |
| [ItemOutline](../src/main/java/com/kierenboal/npcsnap/ItemOutline.java) | 215 | SpriteColors | NpcSnapConfig, NpcSnapPlugin, RetroItemOverlay, RetroItemSprite |
| [ExportAngles](../src/main/java/com/kierenboal/npcsnap/export/ExportAngles.java) | 213 | SpriteAngles | NpcBillboardOverlay |
| [ModelProfile](../src/main/java/com/kierenboal/npcsnap/rendering/ModelProfile.java) | 208 | BillboardConstants, ModelBounds | DepthSurface, ModelBounds, RenderRequestFactory |
| [SpriteCache](../src/main/java/com/kierenboal/npcsnap/state/SpriteCache.java) | 206 | CachedBillboard | NpcBillboardOverlay |
| [ShadowLightVector](../src/main/java/com/kierenboal/npcsnap/rendering/ShadowLightVector.java) | 193 | ShadowLighting | NpcBillboardOverlay, ShadowExportImage, ShadowProjection |
| [TextureSample](../src/main/java/com/kierenboal/npcsnap/rendering/TextureSample.java) | 191 | SpriteGeometry, TextureCacheEntry | FaceDraw, FaceRasterizer, ItemModelRenderer, NpcBillboardOverlay, OcclusionMask, TextureResolver, TriangleRasterizer, WorldOcclusionCollector |
| [ObjectClassification](../src/main/java/com/kierenboal/npcsnap/targeting/ObjectClassification.java) | 190 | BillboardConstants, NpcSnapConfig, SceneryCategories | ClassificationDebug, NpcBillboardOverlay, ObjectClassifier, ObjectObservation, ObjectObservationBuilder, RetroModelCompatibility, SceneDrawCallbacks, SpriteTarget |
| [SceneryOcclusionFilter](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneryOcclusionFilter.java) | 183 | BillboardConstants | WorldOcclusionCollector |
| [ExportBatch](../src/main/java/com/kierenboal/npcsnap/export/ExportBatch.java) | 179 | ExportFrame, ExportUpscale, RenderUpscale | NpcBillboardOverlay, NpcSnapPlugin, RetroItemOverlay, SpritePngExporter |
| [OcclusionQuality](../src/main/java/com/kierenboal/npcsnap/occlusion/OcclusionQuality.java) | 164 | — | NpcBillboardOverlay, NpcSnapConfig, NpcSnapPlugin, OcclusionMask, WorldOcclusionCollector |
| [RenderResult](../src/main/java/com/kierenboal/npcsnap/rendering/RenderResult.java) | 161 | DrawGeometry | NpcBillboardOverlay, NpcSnapDebug, OcclusionRegions, PreparedDraw, SpriteFrameBuffer |
| [ConfigChangeHandler](../src/main/java/com/kierenboal/npcsnap/ConfigChangeHandler.java) | 145 | — | NpcSnapPlugin |
| [TextureCacheEntry](../src/main/java/com/kierenboal/npcsnap/state/TextureCacheEntry.java) | 145 | TimedCacheEntry | TextureResolver, TextureSample, WorldOcclusionCollector |
| [ProjectileGeometry](../src/main/java/com/kierenboal/npcsnap/rendering/ProjectileGeometry.java) | 143 | CanvasPoint, SceneProjection, SpriteGeometry | BillboardTargetEligibility, ClassificationDebug, NpcBillboardOverlay, RenderRequestFactory |
| [RenderablePart](../src/main/java/com/kierenboal/npcsnap/targeting/RenderablePart.java) | 138 | — | BillboardTargetEligibility, ClassificationDebug, NpcBillboardOverlay, ObjectClassifier, ObjectObservation, ObjectObservationBuilder, RenderRequestFactory, RetroModelCompatibility, SceneProjection, SpriteTarget, UpdateScheduler, WorldOcclusionCollector, WorldViewCoordinates |
| [SceneryModelRotation](../src/main/java/com/kierenboal/npcsnap/occlusion/SceneryModelRotation.java) | 134 | — | WorldOcclusionCollector |
| [RendererAvailabilityWarning](../src/main/java/com/kierenboal/npcsnap/RendererAvailabilityWarning.java) | 134 | — | NpcSnapPlugin |
| [TimedCacheEntry](../src/main/java/com/kierenboal/npcsnap/state/TimedCacheEntry.java) | 124 | BillboardConstants | CachedBillboard, TextureCacheEntry |
| [ExportAnimationFrames](../src/main/java/com/kierenboal/npcsnap/export/ExportAnimationFrames.java) | 118 | — | NpcBillboardOverlay |
| [ObjectObservation](../src/main/java/com/kierenboal/npcsnap/targeting/ObjectObservation.java) | 115 | ObjectClassification, ObjectClassifier, RenderablePart | BillboardTargetEligibility, ClassificationDebug, NpcBillboardOverlay, ObjectClassifier, ObjectObservationBuilder, RetroModelCompatibility, SceneProjection, SpriteTarget, StaticScenerySprites, WorldOcclusionCollector |
| [ObjectExportTarget](../src/main/java/com/kierenboal/npcsnap/export/ObjectExportTarget.java) | 113 | — | NpcBillboardOverlay, NpcSnapPlugin, ObjectExportResolver |
| [RenderUpscale](../src/main/java/com/kierenboal/npcsnap/RenderUpscale.java) | 113 | — | ExportBatch, NpcBillboardOverlay, NpcSnapConfig, RetroItemOverlay, RetroItemSprite, SpriteFrameBuffer, SpritePngExporter, SpriteSampler |
| [BillboardConstants](../src/main/java/com/kierenboal/npcsnap/BillboardConstants.java) | 107 | — | BillboardTargetEligibility, CachedBillboard, EffectDedupKey, ModelProfile, NpcBillboardOverlay, ObjectClassification, ObjectClassifier, PaintOrder, SceneryOcclusionFilter, SpriteTarget, TargetKey, TimedCacheEntry, WorldOcclusionCollector |
| [FaceDraw](../src/main/java/com/kierenboal/npcsnap/rendering/FaceDraw.java) | 104 | TextureSample, TextureUvs | BuiltFaces, FaceRasterizer, NpcBillboardOverlay, SpriteGeometry |
| [ExportUpscale](../src/main/java/com/kierenboal/npcsnap/export/ExportUpscale.java) | 102 | — | ExportBatch, NpcBillboardOverlay, NpcSnapConfig, RetroItemOverlay, SpritePngExporter |
| [TrackedGroundItem](../src/main/java/com/kierenboal/npcsnap/features/TrackedGroundItem.java) | 96 | — | BillboardTargetEligibility, GroundItemTracker, HoverTargets, InteractionState, NpcBillboardOverlay, RenderRequestFactory, SpriteTarget, TargetKey |
| [IdentitySets](../src/main/java/com/kierenboal/npcsnap/IdentitySets.java) | 87 | — | ActorStackTracker, FrameRenderableTracker, FrameUpdatePlan, NpcBillboardOverlay, RetroModelCompatibility, SpriteVisibility, StaticScenerySprites, WorldOcclusionCollector |
| [TerrainSurface](../src/main/java/com/kierenboal/npcsnap/occlusion/TerrainSurface.java) | 82 | — | OcclusionMask, SupportingFootprint, WorldOcclusionCollector |
| [CollectedCandidates](../src/main/java/com/kierenboal/npcsnap/targeting/CollectedCandidates.java) | 82 | OccupiedTileKey, SpriteTarget | NpcBillboardOverlay |
| [SpriteShadowType](../src/main/java/com/kierenboal/npcsnap/SpriteShadowType.java) | 75 | — | NpcBillboardOverlay, NpcSnapConfig, OutlineRenderer, ShadowProjection, SpriteShadowMask, SpriteShadowMigration, SpriteShadowRenderer |
| [ShadowLighting](../src/main/java/com/kierenboal/npcsnap/ShadowLighting.java) | 63 | — | NpcBillboardOverlay, NpcSnapConfig, ShadowExportImage, ShadowLightVector, ShadowProjection, SpriteShadowMigration |
| [BuiltFaces](../src/main/java/com/kierenboal/npcsnap/rendering/BuiltFaces.java) | 59 | FaceDraw | NpcBillboardOverlay |
| [TargetType](../src/main/java/com/kierenboal/npcsnap/targeting/TargetType.java) | 50 | — | NpcBillboardOverlay, RenderRequestFactory, SpriteTarget, TargetKey |
| [SceneryCategory](../src/main/java/com/kierenboal/npcsnap/targeting/SceneryCategory.java) | 49 | — | NpcBillboardOverlay, SceneryCategories |
| [ExportFrame](../src/main/java/com/kierenboal/npcsnap/export/ExportFrame.java) | 48 | — | ExportBatch, NpcBillboardOverlay, SpritePngExporter |
| [SpriteCapture](../src/main/java/com/kierenboal/npcsnap/rendering/SpriteCapture.java) | 47 | SpriteShadowMask | CachedBillboard, NpcBillboardOverlay, ShadowExportImage |
| [TextureUvs](../src/main/java/com/kierenboal/npcsnap/rendering/TextureUvs.java) | 47 | — | FaceDraw, FaceRasterizer, ItemModelRenderer, NpcBillboardOverlay, TextureResolver, TriangleRasterizer, WorldOcclusionCollector |
| [ScenePlanes](../src/main/java/com/kierenboal/npcsnap/occlusion/ScenePlanes.java) | 46 | — | BillboardTargetEligibility, WorldOcclusionCollector |
| [CanvasPoint](../src/main/java/com/kierenboal/npcsnap/rendering/CanvasPoint.java) | 46 | — | ActorGroundAnchor, ActorWorldPlane, NpcBillboardOverlay, NpcSurfaceClip, ProjectedQuad, ProjectileGeometry, SceneProjection, ShadowExportImage, ShadowProjection, SpriteGeometry |
| [VerticalAnchor](../src/main/java/com/kierenboal/npcsnap/rendering/VerticalAnchor.java) | 35 | — | EffectGeometry, NpcBillboardOverlay, RenderRequest, RenderRequestFactory |
