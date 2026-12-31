package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.export.ExportUpscale;
import com.kierenboal.npcsnap.occlusion.OcclusionQuality;
import java.awt.Color;
import net.runelite.client.config.*;

@ConfigGroup("npc-snap")
public interface NpcSnapConfig extends Config {
    @ConfigItem(keyName="enableAnimationFrameSnapping", name="Limit frame rate", description="Limit how often sprite animations update. Set Frame rate in Rendering config. This does not cap the client FPS.", position=0)
    default boolean enableAnimationFrameSnapping(){ return true; }

    @ConfigItem(keyName="enableActorWorldPlaneProjection", name="Improved click accuracy mode", description="Align player and NPC sprites more closely with their 3D models as the camera moves. Clickboxes stay unchanged.", position=1)
    default boolean enableActorWorldPlaneProjection(){ return false; }

    @ConfigItem(keyName="renderUpscale", name="Filter", description="Choose how enlarged sprites, shadows, chatheads, item icons and exported PNGs look. Nearest neighbor keeps sharp pixels.", position=2)
    default RenderUpscale renderUpscale(){ return RenderUpscale.NEAREST_NEIGHBOR; }

    @ConfigItem(keyName="showChangelogs", name="Show changelogs", description="Show unread 2DScape release notes in chat after you log in.", position=3)
    default boolean showChangelogs(){ return false; }

    @ConfigSection(name="Render Targets", description="Choose what 2DScape renders and where it runs.", position=4, closedByDefault=false)
    String targetsSection = "targetsSection";

    @ConfigItem(keyName="applyToNpcs", name="Apply to NPCs", description="Draw NPCs, including pets, as 2D sprites. Apply to chatheads controls dialogue portraits separately.", section=targetsSection, position=0)
    default boolean applyToNpcs(){ return true; }

    @ConfigItem(keyName="applyToPlayers", name="Apply to players", description="Draw your character, other players and the equipment preview as sprites. Apply to chatheads controls dialogue portraits separately.", section=targetsSection, position=1)
    default boolean applyToPlayers(){ return true; }

    @ConfigItem(keyName="applyToChatheads", name="Apply to chatheads", description="Render NPC and player dialogue portraits in 2D, independently of Apply to NPCs and Apply to players.", section=targetsSection, position=2)
    default boolean applyToChatheads(){ return true; }

    @ConfigItem(keyName="retroItemIcons", name="Apply to inventory items", description="Use retro icons in the inventory, bank, equipment, clue rewards and other supported interfaces. Adjust them in Retro Inventory.", section=targetsSection, position=3)
    default boolean retroItemIcons(){ return true; }

    @ConfigItem(keyName="applyToGroundItems", name="Apply to ground items", description="Draw items on the ground as sprites. Apply to inventory items controls item icons in interfaces.", section=targetsSection, position=4)
    default boolean applyToGroundItems(){ return true; }

    @ConfigItem(keyName="applyToGraphicsObjects", name="Apply to effects", description="Draw effects such as spell impacts and splashes as sprites.", section=targetsSection, position=5)
    default boolean applyToGraphicsObjects(){ return true; }

    @ConfigItem(keyName="applyToProjectiles", name="Apply to projectiles", description="Draw moving arrows, spells and other projectiles as sprites. Retro has extra options for Magic and Ranged attacks.", section=targetsSection, position=6)
    default boolean applyToProjectiles(){ return true; }

    @ConfigItem(keyName="applyToObjects", name="Apply to world objects", description="Draw the scenery selected in World Object Render Targets as sprites.", section=targetsSection, position=7)
    default boolean applyToObjects(){ return false; }

    @ConfigItem(keyName="disableInWilderness", name="Disable in Wilderness", description="Pause 2DScape while you are in the Wilderness.", section=targetsSection, position=8)
    default boolean disableInWilderness(){ return false; }

    @ConfigItem(keyName="disableInPvpWorlds", name="Disable in PvP worlds", description="Pause 2DScape while you are on a PvP world.", section=targetsSection, position=9)
    default boolean disableInPvpWorlds(){ return false; }

    @ConfigSection(name="Rendering config", description="Adjust sprite resolution, animation speed, colours, rotation and visibility.", position=5, closedByDefault=false)
    String renderingSection = "renderingSection";

    @Range(min=1, max=100)
    @ConfigItem(keyName="renderBillboardQuality", name="Render quality", description="Set the resolution of sprites and chatheads as a percentage. Lower values give larger pixels. For icons, use Item render quality in Retro Inventory.", section=renderingSection, position=0)
    default double renderBillboardQuality(){ return 33d; }

    @Range(min=1, max=120)
    @ConfigItem(keyName="animationFrameCount", name="Frame rate", description="Set animation updates per second when Limit frame rate is on. Lower values make movement look choppier.", section=renderingSection, position=1)
    default int animationFrameCount(){ return 4; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="BillboardColorBands", name="Color bands", description="Choose how many brightness levels sprites and chatheads use. Fewer levels give flatter shading.", section=renderingSection, position=2)
    default int billboardColorBands(){ return 16; }

    @Range(min=0, max=512)
    @ConfigItem(keyName="billboardLightBoostPercent", name="Light boost", description="Adjust sprite brightness as a percentage. Higher values brighten colours. RetroNPC Swapper models have a separate setting in Retro.", section=renderingSection, position=3)
    default int billboardLightBoostPercent(){ return 96; }

    @ConfigItem(keyName="enableRotationSnapping", name="Limit rotation angles", description="Limit the directions sprites can face. Use Yaw rotation angles and Pitch rotation angles to adjust the steps.", section=renderingSection, position=4)
    default boolean enableRotationSnapping(){ return true; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="numberOfRotationAngles", name="Yaw rotation angles", description="Choose how many horizontal directions are available when Limit rotation angles is on. Fewer directions make turns more noticeable.", section=renderingSection, position=5)
    default int numberOfYawRotationAngles(){ return 4; }

    @Range(min=1, max=32)
    @ConfigItem(keyName="numberOfPitchRotationAngles", name="Pitch rotation angles", description="Choose how many vertical angles are available when Limit rotation angles is on. One keeps a fixed tilt.", section=renderingSection, position=6)
    default int numberOfPitchRotationAngles(){ return 1; }

    @ConfigItem(keyName="renderBillboardsOnAllPlanes", name="Render billboards on all planes", description="Also draw sprites on visible floors above and below your current floor.", section=renderingSection, position=7)
    default boolean renderBillboardsOnAllPlanes(){ return false; }

    @ConfigSection(name="Performance", description="Adjust draw distance, sprite limits, occlusion and redraws.", position=6, closedByDefault=true)
    String performanceSection = "performanceSection";

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardRadiusTiles", name="Render distance", description="Set how far away sprites can appear, in tiles. Shorter distances reduce rendering work.", section=performanceSection, position=0)
    default int billboardRadiusTiles(){ return 128; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardMaxEntities", name="Max render count", description="Limit how many sprites can appear at once. Lower values reduce work in crowds.", section=performanceSection, position=1)
    default int billboardMaxEntities(){ return 128; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardMaxDrawsPerFrame", name="Max updates per frame", description="Limit how many sprites can refresh in one frame. Lower values reduce work but may delay animation updates.", section=performanceSection, position=2)
    default int billboardMaxDrawsPerFrame(){ return 64; }

    @ConfigItem(keyName="billboardOcclusionQuality", name="Occlusion quality", description="Choose how precisely scenery hides sprites behind it. Higher quality takes more processing time.", section=performanceSection, position=3)
    default OcclusionQuality billboardOcclusionQuality(){ return OcclusionQuality.MEDIUM; }

    @Range(min=0, max=100)
    @ConfigItem(keyName="redrawOnClickboxResizePercent", name="Redraw on clickbox resize", description="Refresh a sprite immediately when its model width or height changes by more than this percentage. Set to 0 to skip this check.", section=performanceSection, position=4)
    default int redrawOnClickboxResizePercent(){ return 50; }

    @ConfigSection(name="Retro", description="Choose retro effects for overheads, projectiles, combat and skilling.", position=7, closedByDefault=true)
    String retroSection = "retroSection";

    @ConfigItem(keyName="useRetroOverheads", name="Retro hitsplats and chat", description="Use retro hitsplats and overhead chat, replace the HP bar and reposition prayer icons above the character.", section=retroSection, position=0)
    default boolean useRetroOverheads(){ return false; }

    @ConfigItem(keyName="useRetroMageProjectiles", name="Retro mage projectiles", description="Show player Magic projectiles as blue stars. Requires Apply to projectiles in Render Targets.", section=retroSection, position=1)
    default boolean useRetroMageProjectiles(){ return false; }

    @ConfigItem(keyName="useRetroRangeProjectiles", name="Retro range projectiles", description="Show player Ranged projectiles as green stars. Requires Apply to projectiles in Render Targets.", section=retroSection, position=2)
    default boolean useRetroRangeProjectiles(){ return false; }

    @ConfigItem(keyName="enableBillboardCombatSnapping", name="Combat rotation snapping", description="Make fighting NPC and player sprites face each other in fixed directions.", section=retroSection, position=3)
    default boolean enableBillboardCombatSnapping(){ return false; }

    @ConfigItem(keyName="enableSkillingBubbles", name="Skilling bubbles", description="Show a skill icon above your character when you gain non-combat XP.", section=retroSection, position=4)
    default boolean enableSkillingBubbles(){ return true; }

    @Range(min=1, max=60)
    @ConfigItem(keyName="skillingTimeoutSeconds", name="Skilling bubble timeout", description="Set how many seconds a Skilling bubble stays visible after you gain XP.", section=retroSection, position=5)
    default int skillingTimeoutSeconds(){ return 10; }

    @Range(min=0, max=512)
    @ConfigItem(keyName="retroNpcSwapperBrightness", name="RetroNPC Swapper brightness", description="Adjust the brightness of RetroNPC Swapper models separately from Light boost in Rendering config.", section=retroSection, position=6)
    default int retroNpcSwapperBrightness(){ return 64; }

    @ConfigItem(keyName="enableUiTextureBanding", name="Reduce UI quality", description="Pixelate interface artwork, including custom styles. Text and item icons stay separate.", section=retroSection, position=7)
    default boolean enableUiTextureBanding(){ return false; }

    @Range(min=1, max=100)
    @Units(Units.PERCENT)
    @ConfigItem(keyName="uiSpriteQuality", name="UI quality", description="Percentage of the original resolution. Lower values give larger pixels.", section=retroSection, position=8)
    default double uiSpriteQuality(){ return 33d; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="uiTextureColorBands", name="UI color bands", description="Brightness levels for reduced interface artwork.", section=retroSection, position=9)
    default int uiTextureColorBands(){ return 8; }

    /**
     * Legacy settings retained only so existing saved values can be migrated to useRetroOverheads.
     */
    @ConfigItem(keyName="useRetroHpBar", name="Use retro HP bar", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=90, hidden=true)
    default boolean useRetroHpBar(){ return true; }

    @ConfigItem(keyName="useRetroHitsplats", name="Use retro hitsplats", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=91, hidden=true)
    default boolean useRetroHitsplats(){ return true; }

    @ConfigItem(keyName="useRetroChatEffects", name="Use retro chat effects", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=92, hidden=true)
    default boolean useRetroChatEffects(){ return true; }

    @ConfigSection(name="Retro Inventory", description="Customize item icons and the independent Classic inventory grid.", position=8, closedByDefault=true)
    String retroInventorySection = "retroInventorySection";

    @Range(min=1, max=100)
    @ConfigItem(keyName="retroItemQuality", name="Item render quality", description="Set icon resolution as a percentage. Below 100%, Filter enlarges the reduced artwork to fit the slot.", section=retroInventorySection, position=0)
    default double retroItemQuality(){ return 100d; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="retroItemBands", name="Item color bands", description="Choose how many brightness levels item icons use. Fewer levels give flatter shading.", section=retroInventorySection, position=1)
    default int retroItemBands(){ return 8; }

    @ConfigItem(keyName="retroItemRotation", name="Item rotation", description="Original keeps the native artwork. Adaptive chooses a viewing angle based on the item's shape and type.", section=retroInventorySection, position=2)
    default ItemRotation retroItemRotation(){ return ItemRotation.ADAPTIVE; }

    @ConfigItem(keyName="retroItemClassic", name="Use Classic rotations", description="Turn selected armour, shields and robes sideways after applying Item rotation.", section=retroInventorySection, position=3)
    default boolean retroItemClassic(){ return true; }

    @Alpha
    @ConfigItem(keyName="retroItemOutline", name="Item outline", description="Set the colour and opacity of item outlines. Zero opacity hides the outline. Selected items keep a white outline.", section=retroInventorySection, position=4)
    default Color retroItemOutline(){ return Color.BLACK; }

    @ConfigItem(keyName="classicInventory", name="Classic inventory", description="Draw a white inventory grid and highlight occupied equipment slots in red.", section=retroInventorySection, position=5)
    default boolean classicInventory(){ return false; }

    @Range(min=0, max=8)
    @ConfigItem(keyName="classicInventoryPadding", name="Classic inventory padding", description="Temporary adjustment in pixels. Increase to expand the outer grid edges.", section=retroInventorySection, position=6)
    default int classicInventoryPadding(){ return 0; }

    @ConfigItem(keyName="keepEquipmentSilhouettes", name="Keep equipment silhouettes", description="Show slot icons under empty Classic equipment squares.", section=retroInventorySection, position=7)
    default boolean keepEquipmentSilhouettes(){ return false; }

    @ConfigSection(name="Shadows", description="Adjust the appearance and number of shadows cast by sprites.", position=9, closedByDefault=true)
    String spriteSection = "spriteSection";

    @ConfigItem(keyName="shadowType", name="Shadow type", description="Choose the shape of the shadow beneath each sprite, or turn shadows off.", section=spriteSection, position=0)
    default SpriteShadowType shadowType(){ return SpriteShadowType.FLAT; }

    @ConfigItem(keyName="shadowLighting", name="Lighting", description="Choose the direction shadows fall relative to the world or directly beneath each sprite.", section=spriteSection, position=1)
    default ShadowLighting shadowLighting(){ return ShadowLighting.DIRECTIONAL_DOWN; }

    @Alpha
    @ConfigItem(keyName="shadowColor", name="Shadow color", description="Set the tint and opacity of cast shadows. Lower opacity makes them more transparent.", section=spriteSection, position=2)
    default Color shadowColor(){ return new Color(0,0,0,180); }

    @Range(min=0, max=256)
    @ConfigItem(keyName="maxShadows", name="Max shadows", description="Limit how many sprites cast shadows at once. Nearby sprites take priority. Set to 0 to hide all shadows.", section=spriteSection, position=3)
    default int maxShadows(){ return 64; }

    @ConfigSection(name="Outlines and highlights", description="Style sprite edges and configure hover and interaction highlights.", position=10, closedByDefault=true)
    String spriteInteractionOutlineSection = "spriteInteractionOutlineSection";

    @ConfigItem(keyName="useInteractionHighlight", name="Use interaction highlight", description="Highlight hovered and interacted sprites using RuneLite's Interact Highlight settings, even if that plugin is off.", section=spriteInteractionOutlineSection, position=0)
    default boolean useInteractionHighlight(){ return true; }

    @ConfigItem(keyName="overrideInteractHighlightOutlines", name="Override Interaction Highlight", description="Suppress the original Interact Highlight outlines for enabled sprite types while Use interaction highlight is on.", section=spriteInteractionOutlineSection, position=1)
    default boolean overrideInteractHighlightOutlines(){ return true; }

    @ConfigItem(keyName="enableBillboardSpriteOutline", name="Sprite outline", description="Draw a line just outside each sprite using Sprite outline color.", section=spriteInteractionOutlineSection, position=2)
    default boolean enableBillboardSpriteOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardSpriteInline", name="Sprite inline", description="Draw a line just inside each sprite using Sprite outline color.", section=spriteInteractionOutlineSection, position=3)
    default boolean enableBillboardSpriteInline(){ return false; }

    @ConfigItem(keyName="billboardSpriteOutlineColor", name="Sprite outline color", description="Set the colour and opacity used by Sprite outline and Sprite inline.", section=spriteInteractionOutlineSection, position=4)
    @Alpha
    default Color billboardSpriteOutlineColor(){ return new Color(0x40000000, true); }

    @ConfigItem(keyName="enableBillboardShadowOutline", name="Darken outline", description="Darken the outside edge of a sprite using nearby sprite colours. This does not change cast shadows.", section=spriteInteractionOutlineSection, position=5)
    default boolean enableBillboardShadowOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardShadowInline", name="Darken inline", description="Darken the inside edge of a sprite using nearby sprite colours. This does not change cast shadows.", section=spriteInteractionOutlineSection, position=6)
    default boolean enableBillboardShadowInline(){ return false; }

    @ConfigItem(keyName="enableBillboardHighlightOutline", name="Highlight outlines", description="Lighten the outside edge of a sprite using nearby sprite colours.", section=spriteInteractionOutlineSection, position=7)
    default boolean enableBillboardHighlightOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardHighlightInline", name="Highlight inline", description="Lighten the inside edge of a sprite using nearby sprite colours.", section=spriteInteractionOutlineSection, position=8)
    default boolean enableBillboardHighlightInline(){ return false; }

    @ConfigSection(name="World Object Render Targets", description="Choose which objects use sprites. Enable Apply to world objects in Render Targets.", position=11, closedByDefault=true)
    String worldObjectsSection = "worldObjectsSection";

    @ConfigItem(keyName="applyToTrees", name="Trees", description="Render trees and stumps as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=0)
    default boolean applyToTrees(){ return true; }

    @ConfigItem(keyName="worldObjectRocks", name="Rocks and Ores", description="Render rocks, ore deposits and boulders as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=1)
    default boolean worldObjectRocks(){ return true; }

    @ConfigItem(keyName="worldObjectPlants", name="Plants", description="Render bushes, ferns, flowers and other plants outside farming patches as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=2)
    default boolean worldObjectPlants(){ return true; }

    @ConfigItem(keyName="worldObjectFarming", name="Farming", description="Render herbs, crops, allotments and other farming patches as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=3)
    default boolean worldObjectFarming(){ return false; }

    @ConfigItem(keyName="worldObjectFires", name="Fires", description="Render fires, campfires and bonfires as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=4)
    default boolean worldObjectFires(){ return true; }

    @ConfigItem(keyName="worldObjectLogs", name="Logs", description="Render hollow logs, log piles and similar scenery as sprites. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=5)
    default boolean worldObjectLogs(){ return true; }

    @ConfigItem(keyName="worldObjectOther", name="Everything else", description="Render other scenery with an Examine option as sprites. Fences and stairs may look unusual. Requires Apply to world objects in Render Targets.", section=worldObjectsSection, position=6)
    default boolean worldObjectOther(){ return false; }

    @ConfigSection(name="Export sprites", description="Export sprites and item icons as transparent PNGs.", position=12, closedByDefault=true)
    String exportSection = "exportSection";

    @ConfigItem(keyName="enableShiftRightClickExportPng", name="Shift-right-click PNG export", description="Hold Shift and right-click a supported target to export transparent PNGs. Right-click the equipment tab with Shift held to export your character.", section=exportSection, position=0)
    default boolean enableShiftRightClickExportPng(){ return false; }

    @ConfigItem(keyName="exportUpscale", name="Export upscale", description="Multiply the width and height of exported PNGs. Filter controls how enlarged images look.", section=exportSection, position=1)
    default ExportUpscale exportUpscale(){ return ExportUpscale.X16; }

    @ConfigSection(name="Debug", description="Inspect rendering performance, sprite updates and occlusion.", position=13, closedByDefault=true)
    String debugSection = "debugSection";

    @ConfigItem(keyName="debugPerformanceMetrics", name="Show performance timings", description="Show time spent rendering the scene and retro item icons above the game interface.", section=debugSection, position=0)
    default boolean debugPerformanceMetrics(){ return false; }

    @ConfigItem(keyName="debugDrawBillboardOutline", name="Draw sprite bounds", description="Draw boxes around sprites and their shadows and show the sprite draw order.", section=debugSection, position=1)
    default boolean debugDrawBillboardOutline(){ return false; }

    @ConfigItem(keyName="debugShowCacheInvalidations", name="Show sprite redraws", description="Mark sprite redraws and delayed updates. A brief border around an item slot means its icon artwork was rebuilt.", section=debugSection, position=2)
    default boolean debugShowFrameRedraws(){ return false; }

    @ConfigItem(keyName="debugDrawBillboardOcclusionMask", name="Highlight occluded sprite pixels", description="Highlight the parts of sprites hidden behind scenery.", section=debugSection, position=3)
    default boolean debugDrawBillboardOcclusionMask(){ return false; }
}
