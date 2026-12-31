package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.export.ExportUpscale;
import com.kierenboal.npcsnap.occlusion.OcclusionQuality;
import java.awt.Color;
import net.runelite.client.config.*;

@ConfigGroup("npc-snap")
public interface NpcSnapConfig extends Config {
    @ConfigSection(name="Rendering", description="Configure sprite motion, rotation, and PNG export size.", position=5, closedByDefault=false)
    String snappingSection = "snappingSection";

    @ConfigSection(name="Render Targets", description="Choose which things use the sprite look.", position=6, closedByDefault=true)
    String targetsSection = "targetsSection";

    @ConfigSection(name="World Object Render Targets", description="Choose which kinds of world object use the sprite look. Needs Apply to world objects.", position=7, closedByDefault=true)
    String worldObjectsSection = "worldObjectsSection";

    @ConfigSection(name="Rendering config", description="Choose how the sprite look is drawn.", position=8, closedByDefault=true)
    String renderingSection = "renderingSection";

    @ConfigSection(name="Shadow and highlights", description="Change the edges, shadows, and highlights on sprites.", position=9, closedByDefault=true)
    String spriteSection = "spriteSection";

    @ConfigSection(name="Interaction outline", description="Configure hover and interaction outlines for sprites.", position=10, closedByDefault=true)
    String spriteInteractionOutlineSection = "spriteInteractionOutlineSection";

    @ConfigSection(name="Retro", description="Add extra old-school visual effects to the game and interface.", position=11, closedByDefault=true)
    String retroSection = "retroSection";

    @ConfigSection(name="Retro Inventory", description="Change item icons in your inventory, bank and equipment.", position=12, closedByDefault=true)
    String retroInventorySection = "retroInventorySection";

    @ConfigSection(name="Debug visuals", description="Visual information for finding problems with the plugin.", position=13, closedByDefault=true)
    String debugSection = "debugSection";

    @ConfigSection(name="Debug logging", description="Log extra information for finding problems with the plugin.", position=14, closedByDefault=true)
    String debugLoggingSection = "debugLoggingSection";

    @Range(min=0, max=100)
    @ConfigItem(keyName="redrawOnClickboxResizePercent", name="Redraw on clickbox resize", description="Redraw animated billboards immediately when their model width or height changes by more than this percentage. 0 disables the check.", section=renderingSection, position=0)
    default int redrawOnClickboxResizePercent(){ return 50; }

    @Range(min=1, max=120)
    @ConfigItem(keyName="animationFrameCount", name="Frame rate", description="How many animation updates to show each second. Lower numbers look choppier.", section=snappingSection, position=2)
    default int animationFrameCount(){ return 4; }

    @ConfigItem(keyName="enableRotationSnapping", name="Limit rotation angles", description="Make sprites turn through a small number of set directions.", section=snappingSection, position=3)
    default boolean enableRotationSnapping(){ return true; }

    @Range(min=1, max=32)
    @ConfigItem(keyName="numberOfPitchRotationAngles", name="Number of pitch rotation angles", description="How many up-and-down directions a sprite can face.", section=snappingSection, position=4)
    default int numberOfPitchRotationAngles(){ return 1; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="numberOfRotationAngles", name="Number of yaw rotation angles", description="How many left-and-right directions a sprite can face.", section=snappingSection, position=5)
    default int numberOfYawRotationAngles(){ return 4; }

    @ConfigItem(keyName="exportUpscale", name="Export upscale", description="Multiply the width and height of exported PNGs by this amount.", section=snappingSection, position=6)
    default ExportUpscale exportUpscale(){ return ExportUpscale.X16; }

    @ConfigItem(keyName="applyToNpcs", name="Apply to NPCs", description="Use sprites for NPCs.", section=targetsSection, position=0)
    default boolean applyToNpcs(){ return true; }

    @ConfigItem(keyName="applyToPlayers", name="Apply to players", description="Use sprites for other players and your character.", section=targetsSection, position=1)
    default boolean applyToPlayers(){ return true; }

    @ConfigItem(keyName="applyToGroundItems", name="Apply to ground items", description="Use sprites for items lying on the ground.", section=targetsSection, position=2)
    default boolean applyToGroundItems(){ return true; }

    @ConfigItem(keyName="applyToGraphicsObjects", name="Apply to effects", description="Use sprites for spell hits, splashes, and other visual effects.", section=targetsSection, position=3)
    default boolean applyToGraphicsObjects(){ return true; }

    @ConfigItem(keyName="applyToProjectiles", name="Apply to projectiles", description="Use sprites for arrows, spells, and other things flying through the air.", section=targetsSection, position=4)
    default boolean applyToProjectiles(){ return true; }

    @ConfigItem(keyName="applyToChatheads", name="Apply to chatheads", description="Use 2D portraits for NPC and player dialogue.", section=targetsSection, position=5)
    default boolean applyToChatheads(){ return true; }

    @ConfigItem(keyName="applyToTrees", name="Trees", description="Trees and their stumps. Needs Apply to world objects.", section=worldObjectsSection, position=0)
    default boolean applyToTrees(){ return true; }

    @ConfigItem(keyName="applyToObjects", name="Apply to world objects", description="Use sprites for the kinds of world object ticked in World Object Render Targets.", section=targetsSection, position=6)
    default boolean applyToObjects(){ return false; }

    @ConfigItem(keyName="worldObjectRocks", name="Rocks and Ores", description="Rocks, ore rocks, and boulders. Needs Apply to world objects.", section=worldObjectsSection, position=1)
    default boolean worldObjectRocks(){ return true; }

    @ConfigItem(keyName="worldObjectPlants", name="Plants", description="Named bushes, ferns, flowers, and similar non-farming plants. Needs Apply to world objects.", section=worldObjectsSection, position=2)
    default boolean worldObjectPlants(){ return true; }

    @ConfigItem(keyName="worldObjectFarming", name="Farming", description="Herbs, crops, allotments, and bush, flower, or tree patches. Needs Apply to world objects.", section=worldObjectsSection, position=3)
    default boolean worldObjectFarming(){ return false; }

    @ConfigItem(keyName="worldObjectFires", name="Fires", description="Fires, campfires, and bonfires. Needs Apply to world objects.", section=worldObjectsSection, position=4)
    default boolean worldObjectFires(){ return true; }

    @ConfigItem(keyName="worldObjectLogs", name="Logs", description="Hollow logs, log piles, and other objects named as logs. Needs Apply to world objects.", section=worldObjectsSection, position=5)
    default boolean worldObjectLogs(){ return true; }

    @ConfigItem(keyName="worldObjectOther", name="Everything else", description="Other objects with an Examine option. Some, such as fences and stairs, may look odd.", section=worldObjectsSection, position=6)
    default boolean worldObjectOther(){ return false; }

    @ConfigItem(keyName="disableInWilderness", name="Disable in Wilderness", description="Suspend 2DScape while you are in the Wilderness.", section=targetsSection, position=7)
    default boolean disableInWilderness(){ return false; }

    @ConfigItem(keyName="disableInPvpWorlds", name="Disable in PvP worlds", description="Suspend 2DScape while you are logged into a PvP world.", section=targetsSection, position=8)
    default boolean disableInPvpWorlds(){ return false; }

    @ConfigItem(keyName="enableShiftRightClickExportPng", name="Enable shift right-click export PNG", description="Hold Shift while opening a menu to export billboard angles or a native or retro item icon as transparent PNGs.", position=2)
    default boolean enableShiftRightClickExportPng(){ return false; }

    @ConfigItem(keyName="showChangelogs", name="Show changelogs", description="Show unread 2DScape release notes in chat after login.", position=3)
    default boolean showChangelogs(){ return false; }

    @ConfigItem(keyName="renderUpscale", name="Render", description="Choose how sprites, shadows, and PNG exports are filtered when enlarged.", position=4)
    default RenderUpscale renderUpscale(){ return RenderUpscale.NEAREST_NEIGHBOR; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="BillboardColorBands", name="Color bands", description="How many shades sprites can use. Lower numbers give a more retro look.", section=renderingSection, position=1)
    default int billboardColorBands(){ return 16; }

    @Range(min=0, max=512)
    @ConfigItem(keyName="billboardLightBoostPercent", name="Light boost", description="Make sprites brighter or darker. 100% keeps their normal brightness.", section=renderingSection, position=2)
    default int billboardLightBoostPercent(){ return 96; }

    @ConfigItem(keyName="billboardOcclusionQuality", name="Occlusion quality", description="Hide parts of sprites behind scenery. Low, Medium, and High use different sampling costs.", section=renderingSection, position=3)
    default OcclusionQuality billboardOcclusionQuality(){ return OcclusionQuality.MEDIUM; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardRadiusTiles", name="Render distance tiles", description="How many tiles away sprites can be drawn. Lower values can improve performance.", section=renderingSection, position=5)
    default int billboardRadiusTiles(){ return 128; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardMaxEntities", name="Max render count", description="The most sprites the plugin can draw at once. Lower values can improve performance in crowded places.", section=renderingSection, position=6)
    default int billboardMaxEntities(){ return 128; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="billboardMaxDrawsPerFrame", name="Max updates per frame", description="The most sprite pictures the plugin can refresh at once. Lower values can improve performance but make changes appear later.", section=renderingSection, position=7)
    default int billboardMaxDrawsPerFrame(){ return 64; }

    @ConfigItem(keyName="adaptiveCrowdAnimation", name="Adaptive crowd animation", description="Spend less time refreshing distant animations in busy crowds. Sprites still move every frame.", section=renderingSection, position=10)
    default boolean adaptiveCrowdAnimation(){ return true; }

    @Range(min=1, max=100)
    @ConfigItem(keyName="renderBillboardQuality", name="Render quality", description="How sharp newly made sprites are. Lower values can improve performance.", section=renderingSection, position=8)
    default double renderBillboardQuality(){ return 33d; }

    @ConfigItem(keyName="renderBillboardsOnAllPlanes", name="Render billboards on all planes", description="Also draw sprites on floors above and below you.", section=renderingSection, position=9)
    default boolean renderBillboardsOnAllPlanes(){ return false; }

    @ConfigItem(keyName="enableAnimationFrameSnapping", name="Limit frame rate", description="Make animations update in visible steps instead of every game frame.", position=0)
    default boolean enableAnimationFrameSnapping(){ return true; }

    @ConfigItem(keyName="enableActorWorldPlaneProjection", name="Improved click accuracy mode", description="Project NPC and player sprites as camera-facing world planes, keeping at least 25% of their upright height near overhead views.", position=1)
    default boolean enableActorWorldPlaneProjection(){ return false; }

    @ConfigItem(keyName="shadowType", name="Shadow type", description="Choose the shadow underneath each sprite.", section=spriteSection, position=0)
    default SpriteShadowType shadowType(){ return SpriteShadowType.FLAT; }

    @ConfigItem(keyName="shadowLighting", name="Lighting", description="Choose how sprite shadows are cast.", section=spriteSection, position=1)
    default ShadowLighting shadowLighting(){ return ShadowLighting.DIRECTIONAL_DOWN; }

    @Alpha
    @ConfigItem(keyName="shadowColor", name="Shadow color", description="Tint shadows; alpha multiplies their natural opacity.", section=spriteSection, position=2)
    default Color shadowColor(){ return new Color(0,0,0,180); }

    @Range(min=0, max=256)
    @ConfigItem(keyName="maxShadows", name="Max shadows", description="Maximum projected shadows per frame.", section=spriteSection, position=3)
    default int maxShadows(){ return 32; }

    @ConfigItem(keyName="useInteractionHighlight", name="Use interaction highlight", description="Draw sprite highlights using RuneLite Interact Highlight settings, even when that plugin is off.", section=spriteInteractionOutlineSection, position=1)
    default boolean useInteractionHighlight(){ return true; }

    @ConfigItem(keyName="overrideInteractHighlightOutlines", name="Override Interaction Highlight", description="Suppress native outlines for sprite categories while sprite interaction highlights are enabled.", section=spriteInteractionOutlineSection, position=2)
    default boolean overrideInteractHighlightOutlines(){ return true; }

    @ConfigItem(keyName="enableBillboardSpriteOutline", name="Enable sprite outline", description="Draw a coloured line around the outside edge of every sprite.", section=spriteSection, position=4)
    default boolean enableBillboardSpriteOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardSpriteInline", name="Enable sprite inline", description="Draw a coloured line just inside the edge of every sprite.", section=spriteSection, position=5)
    default boolean enableBillboardSpriteInline(){ return false; }

    @ConfigItem(keyName="billboardSpriteOutlineColor", name="Sprite outline color", description="Choose the colour used for the normal outline and inline.", section=spriteSection, position=6)
    @Alpha
    default Color billboardSpriteOutlineColor(){ return new Color(0x40000000, true); }

    @ConfigItem(keyName="enableBillboardHighlightOutline", name="Enable highlight outlines", description="Make sprite outlines lighter using nearby sprite colours.", section=spriteSection, position=7)
    default boolean enableBillboardHighlightOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardHighlightInline", name="Enable highlight inline", description="Make sprite inlines lighter using nearby sprite colours.", section=spriteSection, position=8)
    default boolean enableBillboardHighlightInline(){ return false; }

    @ConfigItem(keyName="enableBillboardShadowOutline", name="Enable shadow outline", description="Make sprite outlines darker using nearby sprite colours.", section=spriteSection, position=9)
    default boolean enableBillboardShadowOutline(){ return false; }

    @ConfigItem(keyName="enableBillboardShadowInline", name="Enable shadow inline", description="Make sprite inlines darker using nearby sprite colours.", section=spriteSection, position=10)
    default boolean enableBillboardShadowInline(){ return false; }

    @ConfigItem(keyName="enableSkillingBubbles", name="Enable skilling bubbles", description="Show a skill icon above your character when you gain non-combat XP.", section=retroSection, position=0)
    default boolean enableSkillingBubbles(){ return true; }

    @Range(min=1, max=60)
    @ConfigItem(keyName="skillingTimeoutSeconds", name="Skilling bubble timeout seconds", description="How long the skill icon stays above your character after you gain XP.", section=retroSection, position=1)
    default int skillingTimeoutSeconds(){ return 10; }

    @ConfigItem(keyName="enableBillboardCombatSnapping", name="Enable combat rotation snapping", description="Make fighting NPC and player sprites face each other in set directions.", section=retroSection, position=2)
    default boolean enableBillboardCombatSnapping(){ return false; }

    @ConfigItem(keyName="useRetroOverheads", name="Use retro HP bar, overhead chat, hitsplats and prayers", description="Replace RuneLite's complete actor overhead pass with the retro HP bar, overhead chat, hitsplats, and prayers.", section=retroSection, position=11)
    default boolean useRetroOverheads(){ return false; }

    @ConfigItem(keyName="useRetroMageProjectiles", name="Use retro mage projectiles", description="Show player Magic attacks as blue stars. Requires Apply to projectiles.", section=retroSection, position=12)
    default boolean useRetroMageProjectiles(){ return false; }

    @ConfigItem(keyName="useRetroRangeProjectiles", name="Use retro range projectiles", description="Show player Ranged attacks as green stars. Requires Apply to projectiles.", section=retroSection, position=13)
    default boolean useRetroRangeProjectiles(){ return false; }

    /**
     * Legacy settings retained only so existing saved values can be migrated to useRetroOverheads.
     */
    @ConfigItem(keyName="useRetroHpBar", name="Use retro HP bar", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=90, hidden=true)
    default boolean useRetroHpBar(){ return true; }

    @ConfigItem(keyName="useRetroHitsplats", name="Use retro hitsplats", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=91, hidden=true)
    default boolean useRetroHitsplats(){ return true; }

    @ConfigItem(keyName="useRetroChatEffects", name="Use retro chat effects", description="Legacy setting migrated to useRetroOverheads.", section=retroSection, position=92, hidden=true)
    default boolean useRetroChatEffects(){ return true; }

    @Range(min=0, max=512)
    @ConfigItem(keyName="retroNpcSwapperBrightness", name="RetroNPC Swapper brightness", description="Set the brightness for sprites made from RetroNPC Swapper models. 100% keeps normal brightness, independently of Light boost.", section=retroSection, position=14)
    default int retroNpcSwapperBrightness(){ return 64; }

    @ConfigItem(keyName="retroItemIcons", name="Enable retro item icons", description="Change item graphics in your inventory, bank and equipment.", section=retroInventorySection, position=0)
    default boolean retroItemIcons(){ return false; }

    @ConfigItem(keyName="retroItemRotation", name="Item rotation", description="Original keeps the native artwork. Adaptive chooses an angle based on the item's shape and type.", section=retroInventorySection, position=1)
    default ItemRotation retroItemRotation(){ return ItemRotation.ADAPTIVE; }

    @ConfigItem(keyName="retroItemClassic", name="Use Classic rotations", description="Turn armour, shields and robes sideways after applying the chosen item rotation.", section=retroInventorySection, position=2)
    default boolean retroItemClassic(){ return true; }

    @Range(min=1, max=100)
    @ConfigItem(keyName="retroItemQuality", name="Item render quality", description="Lower values produce larger pixels. Below 100%, the Render filter scales icons back to slot size.", section=retroInventorySection, position=3)
    default double retroItemQuality(){ return 100d; }

    @Range(min=1, max=256)
    @ConfigItem(keyName="retroItemBands", name="Item color bands", description="How many shades item icons can use.", section=retroInventorySection, position=4)
    default int retroItemBands(){ return 8; }

    @Alpha
    @ConfigItem(keyName="retroItemOutline", name="Item outline", description="Opacity sets tint strength against the item color. Set it to zero to hide the outline. Selected items keep a white outline.", section=retroInventorySection, position=5)
    default Color retroItemOutline(){ return Color.BLACK; }

    @ConfigItem(keyName="debugItemIcons", name="Log item icons", description="Log item definition, slot, cache and drag changes at DEBUG level.", section=debugSection, position=9)
    default boolean debugItemIcons(){ return false; }

    @ConfigItem(keyName="debugDrawBillboardOutline", name="Draw sprite bounds", description="Draw sprite and projected shadow bounds, and show sprite draw order.", section=debugSection, position=0)
    default boolean debugDrawBillboardOutline(){ return false; }

    @ConfigItem(keyName="debugShowCacheInvalidations", name="Show sprite redraws", description="Show redraw reasons and delayed sprite updates.", section=debugSection, position=4)
    default boolean debugShowFrameRedraws(){ return false; }

    @ConfigItem(keyName="debugDrawBillboardOcclusionMask", name="Highlight occluded sprite pixels", description="Highlight sprite pixels hidden by scenery. Does not draw the scenery mask.", section=debugSection, position=5)
    default boolean debugDrawBillboardOcclusionMask(){ return false; }

    @ConfigItem(keyName="debugPerformanceMetrics", name="Show performance timings", description="Show scene and retro inventory icon timings above game interfaces.", section=debugSection, position=6)
    default boolean debugPerformanceMetrics(){ return false; }

    @ConfigItem(keyName="debugLogBillboardOcclusion", name="Log scenery blocking", description="Write information about scenery that blocks sprites to the RuneLite log.", section=debugLoggingSection, position=1)
    default boolean debugLogBillboardOcclusion(){ return false; }

    @ConfigItem(keyName="debugLogClassifications", name="Log target choices", description="Write why the plugin did or did not use a sprite for something to the RuneLite log.", section=debugLoggingSection, position=2)
    default boolean debugLogClassifications(){ return false; }
}
