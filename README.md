# 2DScape

![image](https://img.shields.io/endpoint?url=https://api.runelite.net/pluginhub/shields/rank/plugin/2dscape)
![image](https://img.shields.io/endpoint?url=https://api.runelite.net/pluginhub/shields/installs/plugin/2dscape)

2DScape is a 3D-to-2D downsampler which emulates what Old School RuneScape might look like with RuneScape Classics graphics

![2DScape in Old School RuneScape](md_imgs/hero.png)

## Requierments
- GPU renderer (GPU, 117HD, etc) must be enabled
- A decent CPU as the rendering is all done via UI elements

## Doing bossing/raids?
If you are doing content that requiers click precision, I'd suggest enabling "Improved click accuracy mode", it maps the sprite better to the clickbox, it looks a bit goofy, but it's MUCH better for reducing missclicks.

![Improved click accuracy mode](md_imgs/click_accuracy.jpg)

## Custom rendering features
![2D billboards on NPCs, players, pets, and more](md_imgs/first_set.jpg)

- NPCs, Players, Pets and even thralls become flat 2D sprites
- Projectiles and effects are also rendered in 2D
- Even Ground items (stuff on the floor) is rendered in 2D, just at a slightly higher angle for visibility
- You can also enable world objects being converted to 2D, it's really stupid and laggy
- You can export sprites, saving them to your computer

![Occlusion, crowds, combat effects, and Sailing](md_imgs/second_set.jpg)

- Custom z-buffer hides sprites behind scenery including transparency composition with transparent geometry like stained glass windows
- Large crowds render well on average hardware, there are config options to reduce how much occlusion culling and how much billboards can update per frame, so you can configure this for a toaster if performance is ever an issue
- Special attacks work too including their graphics
- All Spells work, so yes, the Ice Barrage blocks show up as 2D.
- Sailing partially works, the fascilities don't perform occlusion culling yet.

There are a LOT of config options to play with, so have a go and find your favourite style.

## Custom shadows

Although RSC didn't have shadows, shadows have been added to make the sprites more readable, there are many config options to enhance or remove the shadows.

![Subtle shadows](md_imgs/shadow_subtle.jpg)

## Retro config features 

Skilling bubbles display whenever you gain non-combat XP, it will fade away after a few seconds. You can even stack them together for multi-skilling!

![Retro skilling bubbles](md_imgs/skilling_bubbles.jpg)

Use old chat color codes like @red@, @blu@, @rand@, etc. (Enable "Use retro HP bar, overhead chat, hitsplats and prayers")

![RSC Chat color codes](md_imgs/chat.jpg)

Compatability with [Retro NPC Swapper](https://runelite.net/plugin-hub/show/retro-npc-swapper)

![Retro NPC Swapper](md_imgs/retro.jpg)


## Retro inventory icons

Open **Retro Inventory** and turn on **Enable retro item icons** to change icons in your inventory, bank and equipment. Icons start at 100% render quality with 8 color bands and a black outline.

| Item rotation | Use Classic rotations off | Use Classic rotations on |
|---|---|---|
| Original | Keeps the original artwork and orientation | Turns selected equipment sideways |
| Adaptive | Chooses a view for each item | Combines adaptive views with Classic turns (default) |

**Use Classic rotations** turns platebodies, chainbodies, platelegs, plateskirts, shields and robes a quarter turn. To keep vanilla icon shapes while changing their colors, choose **Original** and turn off **Use Classic rotations**.

**Item outline** uses the color picker's opacity as tint strength. Black at 50% darkens the item's edge color by half. Set opacity to zero to hide the outline. Selected items still have a white outline.

## Sprite export feature
![Exported sprite frames](md_imgs/sprite_export.jpg)

Want to make a sprite sheet? Turn on **Enable shift right-click export PNG** in the config, then Shift-right-click a player, NPC, pet, or world object and choose **Export sprite**. World objects can be exported even with their billboard setting disabled. Shift-right-click your equipment tab to export yourself. The plugin saves the angles and animation frames as transparent PNGs, ready to put into a 2D sprite sheet for a game lol that'd be so sick if someone used it to make the art for a game.

With **Enable retro item icons** turned on, Shift-right-click an item in your inventory, equipment or bank and choose **Export sprite**. This saves a single transparent PNG of the item with its configured outline, without the stack count, selection highlight or inventory tags. The icon uses the artwork for the stack size you clicked.

For chunkier icons, lower **Item render quality** and choose a **Render** filter such as xBR. The filter enlarges the reduced artwork to fit the original slot. At 100% quality the slot needs no enlargement. **Export upscale** controls PNG size and uses the same filter.

Exports are saved in RuneLite's `plugin-data/2dscape` directory. The in-game message shows and copies the export folder path.

**Note**: These sprites are generated in real time by rasterizing the triangles from Jagex's Old School RuneScapes in-game models. They aren't hand drawn; they're calculated on the fly with 2D rasterization and a bunch of 3D math. So if you export sprites, keep in mind whatever licensing Jaggy Baggy requiers.

---

## Creator: Kieren Boal

I want to acknowledge and disclose usage of AI agentic engineering in creating this plugin, I have several years industry experience as a programmer, and still hand write code to this day as part of my work life, so it's been amazing being able to transfer the skills I have in programming into a programming domain (Java, specifically with RuneLites Plugin system, learning what the hell a gradel was and how it lol) I was unfailiar with, from this whole process I learnt a HEAP of new skills and how to use the RuneLite API, alongside creating this plugin that I once tried to hand code back in 2022, but was unable to figure out the rendering in Java, I could do the rendering in C# with a CPU rasterizer that I'd written but translating that to Java just wasn't gonna happen easily (I'd even considered writing it in C#, then  hosting a C# server locally that does the rasterization in nice familiar C#, and RuneLite would pipe the models, world and camera position back to the server, but yeah that was absoloutely not gonna fly for a real plugin and would've been really bad lmao), so I've been thrilled to use OpenAI's Codex to make this plugin a reality and actually finish the project! I am very proud of how this has come out.

### Usage of OpenAIs Codex:

- **GPT-5.4:** Original draft code with 2D-to-3D work.
- **GPT-5.5:** First implementation of blocky occlusion culling.
- **GPT-5.6:** Code tidy-up and SO many optimisations. Sol handled orchestration, high-level planning, and a lot of cleanup; Terra and Luna handled implementation.
- **GPT-6.0 Astra:** Made the occlusion culling truly shine by getting rid of the blockiness and adding composite transparency, so sprites can be seen behind transparent geometry like stained glass.
- **GPT-6.1 Sol:** Workhorse, new retro hitsplats and new improved clickbox accuracy, boat occlusion culling, unified FPS limiting
- **GPT-6.2 Astra/Sol:** Code cleanup and optimisations, new shadows
