# 2DScape token review checklist — 2026-12-05

**Review basis:** current working tree at this snapshot. run.bat counts only src/main/java/**/*.java;
comments are stripped with its exact expression before cl100k_base tokenization. Each included source
row has an individual file count. Other rows are checked for path inclusion/exclusion, not represented
as behaviorally reviewed. The check mark means the count/scope check is complete.

**Input inventory:** 282 non-generated, non-ignored repository files before these two audit
deliverables; 133 main Java files counted; 59 ConfigItem entries inspected.

## Included source files — 133 / 133

| Checked | Source path | Tokens | Component |
|---|---|---:|---|
| ✓ | `src/main/java/com/kierenboal/npcsnap/BillboardConstants.java` | 80 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/compatibility/InteractHighlightCompatibility.java` | 2,156 | `compatibility` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/compatibility/RetroModelCompatibility.java` | 3,346 | `compatibility` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardExportAngles.java` | 298 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardExportAnimationFrames.java` | 145 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardExportBatch.java` | 50 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardExportFrame.java` | 57 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardExportPaths.java` | 432 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardObjectExportResolver.java` | 750 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardObjectExportTarget.java` | 151 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/export/BillboardPngExporter.java` | 877 | `export` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/ActorOverheadRenderer.java` | 3,181 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/GroundItemBillboard.java` | 124 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/GroundItemBillboardTracker.java` | 674 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/LoginXpDropGuard.java` | 269 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/RetroChatRenderer.java` | 2,923 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/RetroHitsplatRenderer.java` | 4,559 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/SkillingActivityTracker.java` | 563 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/SkillingBubbleAnimation.java` | 615 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/features/SkillingThoughtBubbleOverlay.java` | 4,415 | `features` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/IdentitySets.java` | 111 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcBillboardOverlay.java` | 32,356 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcSnapChangelog.java` | 1,700 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcSnapConfig.java` | 4,499 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcSnapConfigChangeHandler.java` | 157 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcSnapDebug.java` | 4,922 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/NpcSnapPlugin.java` | 7,137 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardNpcSurfaceOcclusion.java` | 617 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionDebugSampler.java` | 1,290 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMask.java` | 14,228 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionQuality.java` | 213 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionRegions.java` | 1,287 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardPlaneUtils.java` | 56 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardSceneryOcclusionFilter.java` | 273 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardSceneVisibility.java` | 2,905 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardTileVisits.java` | 349 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollector.java` | 22,891 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/BoatOcclusionFilter.java` | 596 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SceneProjectionSnapshot.java` | 256 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SceneryFaceBoundsTree.java` | 1,210 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SceneryFaceColors.java` | 1,072 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SceneryModelRotation.java` | 281 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SceneryModelSnapshot.java` | 979 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/SupportingFootprint.java` | 604 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/occlusion/TerrainSurface.java` | 85 | `occlusion` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/RendererAvailabilityWarning.java` | 156 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ActorGroundAnchor.java` | 388 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ActorWorldPlane.java` | 1,860 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardAngleUtils.java` | 787 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardAnimatedTextures.java` | 666 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardBrightness.java` | 320 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardCanvasPoint.java` | 58 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardColorUtils.java` | 2,185 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardDepthCalculator.java` | 4,152 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardDepthSurface.java` | 1,732 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardDrawGeometry.java` | 1,758 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardEffectGeometry.java` | 323 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardFaceRasterizer.java` | 464 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardFrameBuffer.java` | 6,172 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardGeometryUtils.java` | 2,421 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardModelBounds.java` | 1,095 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardModelProfile.java` | 232 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardModelStateHash.java` | 491 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardOrientationCalculator.java` | 912 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardOutlineRenderer.java` | 2,150 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardPaintOrder.java` | 1,274 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardProjectedQuad.java` | 1,585 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardProjectileGeometry.java` | 240 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardRenderQuality.java` | 348 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardRenderRequest.java` | 616 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardRenderRequestFactory.java` | 2,302 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardRenderResult.java` | 205 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardTextureResolver.java` | 1,784 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BillboardTriangleRasterizer.java` | 1,383 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/BuiltFaces.java` | 50 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/FaceDraw.java` | 273 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/NpcSnapColorBanding.java` | 671 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/OwnedModel.java` | 1,031 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/PreparedBillboardDraw.java` | 938 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ScreenFade.java` | 1,744 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ShadowExportImage.java` | 980 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ShadowLightVector.java` | 548 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/ShadowProjection.java` | 2,560 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/SpriteCapture.java` | 49 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/SpriteShadowMask.java` | 812 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/SpriteShadowRenderer.java` | 3,303 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/TextureSample.java` | 206 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/TextureUvs.java` | 65 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/rendering/VerticalAnchor.java` | 29 | `rendering` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/ShadowLighting.java` | 80 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/SpriteShadowMigration.java` | 276 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/SpriteShadowType.java` | 76 | `core` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardCacheKey.java` | 948 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardCacheStore.java` | 330 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardPerformanceMetrics.java` | 1,990 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardRedrawReason.java` | 751 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardUpdatePriority.java` | 257 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardUpdateQueue.java` | 690 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardUpdateScheduler.java` | 399 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardUpdateScore.java` | 331 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardUpdateState.java` | 1,242 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/BillboardVisibilityState.java` | 604 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/CachedBillboard.java` | 1,144 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/FrameRenderableTracker.java` | 283 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/FrameUpdatePlan.java` | 517 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/QueuedBillboardTarget.java` | 97 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/TextureCacheEntry.java` | 213 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/TimedCacheEntry.java` | 26 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/state/UpdateHeuristicSnapshot.java` | 1,546 | `state` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ActorDrawOrderTracker.java` | 289 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ActorStackTracker.java` | 905 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardClassificationDebug.java` | 2,442 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardHoverInteractionResolver.java` | 1,727 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardInteractionState.java` | 741 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardSceneDrawCallbacks.java` | 1,036 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardTarget.java` | 1,024 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardTargetEligibility.java` | 2,201 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardTargetKey.java` | 960 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardTargetType.java` | 51 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/BillboardWorldViewVisibility.java` | 436 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ClassifiedObjectType.java` | 42 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/CollectedCandidates.java` | 91 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/EffectDedupKey.java` | 320 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ObjectClassifier.java` | 1,223 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ObjectRenderablePart.java` | 157 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ObservedTileObject.java` | 139 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/ObservedTileObjectBuilder.java` | 992 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/OccupiedTileKey.java` | 458 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/PriorityTileKey.java` | 242 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/SceneryCategories.java` | 1,769 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/SceneryCategory.java` | 49 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/StaticScenerySprites.java` | 1,316 | `targeting` |
| ✓ | `src/main/java/com/kierenboal/npcsnap/targeting/WorldViewLocationResolver.java` | 990 | `targeting` |

**Counter check:** 208,457 tokens total; per-file values sum to the combined gate count.

## Feature settings — 59 / 59

| Checked | Config section | Key | Setting |
|---|---|---|---|
| ✓ | Rendering config | `redrawOnClickboxResizePercent` | Redraw on clickbox resize |
| ✓ | Frame rate & rotation | `animationFrameCount` | Frame rate |
| ✓ | Frame rate & rotation | `enableRotationSnapping` | Limit rotation angles |
| ✓ | Frame rate & rotation | `numberOfPitchRotationAngles` | Number of pitch rotation angles |
| ✓ | Frame rate & rotation | `numberOfRotationAngles` | Number of yaw rotation angles |
| ✓ | Render Targets | `applyToNpcs` | Apply to NPCs |
| ✓ | Render Targets | `applyToPlayers` | Apply to players |
| ✓ | Render Targets | `applyToGroundItems` | Apply to ground items |
| ✓ | Render Targets | `applyToGraphicsObjects` | Apply to effects |
| ✓ | Render Targets | `applyToProjectiles` | Apply to projectiles |
| ✓ | World Object Render Targets | `applyToTrees` | Trees |
| ✓ | Render Targets | `applyToObjects` | Apply to world objects |
| ✓ | World Object Render Targets | `worldObjectRocks` | Rocks and Ores |
| ✓ | World Object Render Targets | `worldObjectPlants` | Plants |
| ✓ | World Object Render Targets | `worldObjectFarming` | Farming |
| ✓ | World Object Render Targets | `worldObjectFires` | Fires |
| ✓ | World Object Render Targets | `worldObjectLogs` | Logs |
| ✓ | World Object Render Targets | `worldObjectOther` | Everything else |
| ✓ | Render Targets | `disableInWilderness` | Disable in Wilderness |
| ✓ | Render Targets | `disableInPvpWorlds` | Disable in PvP worlds |
| ✓ | General | `enableShiftRightClickExportPng` | Enable shift right-click export PNG |
| ✓ | Rendering config | `BillboardColorBands` | Color bands |
| ✓ | Rendering config | `billboardLightBoostPercent` | Light boost |
| ✓ | Rendering config | `billboardOcclusionQuality` | Occlusion quality |
| ✓ | Rendering config | `billboardRadiusTiles` | Render distance tiles |
| ✓ | Rendering config | `billboardMaxEntities` | Max render count |
| ✓ | Rendering config | `billboardMaxDrawsPerFrame` | Max updates per frame |
| ✓ | Rendering config | `adaptiveCrowdAnimation` | Adaptive crowd animation |
| ✓ | Rendering config | `renderBillboardQuality` | Render quality |
| ✓ | Rendering config | `renderBillboardsOnAllPlanes` | Render billboards on all planes |
| ✓ | General | `enableAnimationFrameSnapping` | Limit frame rate |
| ✓ | General | `enableActorWorldPlaneProjection` | Improved click accuracy mode |
| ✓ | Shadow and highlights | `shadowType` | Shadow type |
| ✓ | Shadow and highlights | `shadowLighting` | Lighting |
| ✓ | Shadow and highlights | `shadowColor` | Shadow color |
| ✓ | Shadow and highlights | `maxShadows` | Max shadows |
| ✓ | Interaction outline | `useInteractionHighlight` | Use interaction highlight |
| ✓ | Interaction outline | `overrideInteractHighlightOutlines` | Override Interaction Highlight |
| ✓ | Shadow and highlights | `enableBillboardSpriteOutline` | Enable sprite outline |
| ✓ | Shadow and highlights | `enableBillboardSpriteInline` | Enable sprite inline |
| ✓ | Shadow and highlights | `billboardSpriteOutlineColor` | Sprite outline color |
| ✓ | Shadow and highlights | `enableBillboardHighlightOutline` | Enable highlight outlines |
| ✓ | Shadow and highlights | `enableBillboardHighlightInline` | Enable highlight inline |
| ✓ | Shadow and highlights | `enableBillboardShadowOutline` | Enable shadow outline |
| ✓ | Shadow and highlights | `enableBillboardShadowInline` | Enable shadow inline |
| ✓ | Retro | `enableSkillingBubbles` | Enable skilling bubbles |
| ✓ | Retro | `skillingTimeoutSeconds` | Skilling bubble timeout seconds |
| ✓ | Retro | `enableBillboardCombatSnapping` | Enable combat rotation snapping |
| ✓ | Retro | `useRetroOverheads` | Use retro HP bar, overhead chat, hitsplats and prayers |
| ✓ | Retro | `useRetroHpBar` | Use retro HP bar |
| ✓ | Retro | `useRetroHitsplats` | Use retro hitsplats |
| ✓ | Retro | `useRetroChatEffects` | Use retro chat effects |
| ✓ | Retro | `retroNpcSwapperBrightness` | RetroNPC Swapper brightness |
| ✓ | Debug visuals | `debugDrawBillboardOutline` | Draw sprite bounds |
| ✓ | Debug visuals | `debugShowCacheInvalidations` | Show sprite redraws |
| ✓ | Debug visuals | `debugDrawBillboardOcclusionMask` | Highlight occluded sprite pixels |
| ✓ | Debug visuals | `debugPerformanceMetrics` | Show performance timings |
| ✓ | Debug logging | `debugLogBillboardOcclusion` | Log scenery blocking |
| ✓ | Debug logging | `debugLogClassifications` | Log target choices |

Hidden legacy settings are included and were checked against the migration path. Do not treat
them as disposable dead settings without a config migration decision.

## README feature claims

| Checked | Feature claim reviewed |
|---|---|
| ✓ | Core 3D model to 2D sprite rendering; NPCs, players, pets and thralls |
| ✓ | Projectiles and graphics/effect objects as sprites |
| ✓ | Ground item sprites and their higher-angle presentation |
| ✓ | Optional world-object sprites |
| ✓ | PNG sprite export for target angles and animation frames |
| ✓ | Scene z-buffer/occlusion behind scenery, including transparent geometry |
| ✓ | Crowd rendering and configurable update/occlusion budgets |
| ✓ | Special attack graphics |
| ✓ | Spell graphics, including Ice Barrage blocks |
| ✓ | Partial Sailing support and its occlusion limitation |
| ✓ | Custom sprite shadows and shadow configuration |
| ✓ | Improved click accuracy projection |
| ✓ | Skilling XP thought bubbles |
| ✓ | Retro overhead pass: HP bars, overhead chat, hitsplats and prayers |
| ✓ | Retro chat color codes |
| ✓ | RetroNPC Swapper model compatibility |

## Other repository files — checked for gate scope

Every row below is outside src/main/java/**/*.java, so it contributes zero tokens to run.bat.
Test sources are listed individually to make this decision auditable; this token review did not assess
their behavioral correctness.

| Checked | File | Gate status |
|---|---|---|
| ✓ | `.gitignore` | Excluded by run.bat; non-main-Java input |
| ✓ | `AGENTS.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `CLAUDE.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `LICENSE` | Excluded by run.bat; non-main-Java input |
| ✓ | `README.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `build.gradle` | Excluded by run.bat; non-main-Java input |
| ✓ | `docs/2dscape-jfr-review-2026-12-04.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `docs/2dscape-jfr-review-2026-12-05.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `docs/retro-hitsplats/README.md` | Excluded by run.bat; non-main-Java input |
| ✓ | `gradle/wrapper/gradle-wrapper.jar` | Excluded by run.bat; non-main-Java input |
| ✓ | `gradle/wrapper/gradle-wrapper.properties` | Excluded by run.bat; non-main-Java input |
| ✓ | `gradlew` | Excluded by run.bat; non-main-Java input |
| ✓ | `gradlew.bat` | Excluded by run.bat; non-main-Java input |
| ✓ | `icon.png` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/chat.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/click_accuracy.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/first_set.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/hero.png` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/retro.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/retro_chat_config.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/second_set.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/shadow_subtle.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/skilling_bubbles.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `md_imgs/sprite_export.jpg` | Excluded by run.bat; non-main-Java input |
| ✓ | `run with profiling.bat` | Excluded by run.bat; non-main-Java input |
| ✓ | `run with retronpcswapper.bat` | Excluded by run.bat; non-main-Java input |
| ✓ | `run without GPU acceleration.bat` | Excluded by run.bat; non-main-Java input |
| ✓ | `run.bat` | Excluded by run.bat; non-main-Java input |
| ✓ | `runelite-plugin.properties` | Excluded by run.bat; non-main-Java input |
| ✓ | `settings.gradle` | Excluded by run.bat; non-main-Java input |
| ✓ | `src/retroNpcCompat/java/com/kierenboal/npcsnap/RetroNpcCompatLauncher.java` | Excluded by run.bat; optional compat source set |
| ✓ | `src/test/java/com/kierenboal/npcsnap/ActorCrowdRenderBenchmark.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/AdaptiveCrowdTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardActorSortTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardBoatVisibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardCadenceTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardExportTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardFlightTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardObjectCadenceTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardOverlayOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardResizeTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardStaticSceneryTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardWorldPlaneTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcBillboardWorldScaleTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcSnapChangelogTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcSnapConfigChangeHandlerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcSnapDebugTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/NpcSnapPluginLauncher.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/RendererAvailabilityWarningTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/SpriteShadowMigrationTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/TestProxies.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/compatibility/InteractHighlightCompatibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/compatibility/RetroModelCompatibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/export/BillboardExportAnglesTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/export/BillboardExportAnimationFramesTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/export/BillboardExportPathsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/export/BillboardObjectExportResolverTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/ActorOverheadRendererTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/GroundItemBillboardTrackerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/LoginXpDropGuardTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/RetroChatRendererTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/RetroHitsplatPreview.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/RetroHitsplatRendererTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/SkillingActivityTrackerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/SkillingBubbleAnimationTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/features/SkillingThoughtBubbleOverlayTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/AnimatedSceneryOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardNpcSurfaceOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionDebugSamplerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionMaskTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionQualityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardOcclusionRegionsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardProjectionRegressionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardRoofOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardSceneVisibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardSceneryOcclusionFilterTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardTileVisitsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardWorldOcclusionCollectorTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/BillboardedSceneryOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/CrowdRenderBenchmark.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/GroundItemOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/MaskFixture.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SailingOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SceneMeshClippingTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SceneryFaceColorsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SceneryFaceCullingTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SceneryModelRotationTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/SupportingTerrainTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/occlusion/WorldObjectSpriteOcclusionTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ActorGroundAnchorTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ActorWorldPlaneTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/AirborneShadowTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardAngleUtilsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardAnimatedTexturesTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardAppearanceStateTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardColorUtilsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardDepthCalculatorTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardDepthSurfaceTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardDrawGeometryTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardFaceRasterizerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardFrameBufferTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardGeometryUtilsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardModelBoundsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardModelProfileTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardModelStateHashTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardOrientationCalculatorTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardOutlineRendererTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardPaintOrderTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardProjectileGeometryTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardRenderQualityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardRenderRequestFactoryTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardTextureResolverTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/BillboardTriangleRasterizerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/FullSilhouetteShadowTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/NpcSnapColorBandingTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ScreenFadeTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ShadowBlurBoundsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ShadowPresentationTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/ShadowRotationTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/rendering/SpriteShadowRendererTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardCacheModelsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardCacheStoreTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardCaptureStateTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardPerformanceMetricsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardRedrawReasonTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardUpdateModelsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardUpdateQueueTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardUpdateScoreTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/BillboardVisibilityStateTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/CachedBillboardShadowTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/state/FrameRenderableTrackerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/ActorDrawOrderTrackerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/ActorStackTrackerTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardHoverInteractionResolverTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardInteractionStateTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardSceneDrawCallbacksTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardTargetEligibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardTargetKeyTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardTargetModelsTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/BillboardWorldViewVisibilityTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/ObjectClassifierTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/ObservedTileObjectBuilderTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/SceneryCategoriesTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/StaticScenerySpritesTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/java/com/kierenboal/npcsnap/targeting/WorldViewLocationResolverTest.java` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/resources/logback-test.xml` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/resources/shadows/flat.png` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/resources/shadows/radial.png` | Excluded by run.bat (src/test/**); scope checked only |
| ✓ | `src/test/resources/shadows/sprite.png` | Excluded by run.bat (src/test/**); scope checked only |

## Review completion

- [x] Reproduced run.bat comment stripping and cl100k_base count: **208,457**.
- [x] Counted and classified every main Java file: **133/133**.
- [x] Inspected all 59 config settings and grouped README feature claims.
- [x] Checked every other repository input path against the batch inclusion rule: **149/149 excluded**.
- [x] No Java source, config, test, or build file was changed during this review.
