# Ranged projectile inventory

Research snapshot: 24 December 2026. This inventory supports the retro ranged
projectile classifier in `RetroProjectile.java` and its player animation
fallbacks in `RetroProjectileTracker.java`.

## How to read the IDs

`Projectile.getId()` is the live projectile graphic ID. In the current RuneLite
API, the relevant named constants are in `net.runelite.api.gameval.SpotanimID`;
the projectile interface documents `getId()` as the projectile ID but there is
no generated gameval `ProjectileID.java`. The fallback animation IDs are in
`AnimationID`. These IDs describe rendered assets, not the equipped item or the
ammunition item ID. One weapon can therefore use different projectile IDs for
its ammo, special attack, or cosmetic variant.

The Wiki establishes which weapon/ammo families and mechanics exist. RuneLite
gameval establishes the constant spelling and integer. A name alone does not
prove which weapon emits a generic or reused graphic. The only weapon-to-graphic
claims below that rely on client observation are labelled as such.

## Equipment and ammunition roster

Item numbers here are RuneLite `ItemID` values, included to make each family
searchable in the cache. They are not the projectile graphic ID. Tier names
group related weapons where the inventory would otherwise repeat every arrow
compatible bow.

| Family | Named weapons and cache item IDs | Ammo / ordinary visual |
| --- | --- | --- |
| Shortbows and longbows | Shortbow 841; longbow 839; oak shortbow 843 / longbow 845; willow shortbow 849 / longbow 847; maple shortbow 853 / longbow 851; yew shortbow 857 / longbow 855; magic shortbow 861 / longbow 859. Composite examples: willow 10280, yew 10282, magic 10284. Ogre bow 2883 is separate. | Arrows: bronze ItemID 882 → travel 10; iron 884 → 9; steel 886 → 11; mithril 888 → 12; adamant 890 → 13; rune 892 → 15; broad `SLAYER_BROAD_ARROWS=4160` → 326; ogre `OGRE_ARROW=2866` → 242; ice 78 → 16; amethyst 21326 → 1384; dragon 11212 → dragon-arrow family. Black-arrow travel is 14 and fire-arrow travel is 17; item associations are not listed here. Generic player animation fallback `HUMAN_BOW=426`. |
| Signature bows | Dark bow 11235; Twisted bow 20997; Craw's bow uncharged/charged 22547/22550; Webweaver bow uncharged/charged 27652/27655; crystal bow 23983 (inactive 23985); Bow of Faerdhinen 25865 (inactive 25862); Scorching bow 29591; Venator bow 27610 (uncharged 27612); Echo Venator ornamented bow 30434 (uncharged 30436). | Most fire arrows; crystal bow and Bowfa use charge-based weapon shots. Darkbow and Bowfa special flight graphics are listed below. Venator and Echo have separate normal and ricochet visuals. Craw's observed projectile ID 1574 is `WILD_CAVE_BOW_ARROW_TRAVEL` and is already mapped. |
| Standard crossbows | Crossbow 837; Phoenix crossbow 767; rune crossbow `XBOWS_CROSSBOW_RUNITE=9185`; Dorgeshuun/bone crossbow 8880. | Crossbow bolts; Dorgeshuun uses bone bolts. Standard bolt item examples: bronze `BOLT=877`; blurite 9139; iron 9140; steel 9141; mithril 9142; adamantite 9143; runite 9144; silver 9145. Generic player animation fallback `HUMAN_CROSSBOW=427`; common bolt travel is 27. Dorgeshuun bone bolt travel/special IDs are 696/698. |
| Armadyl, dragon-hunter, and Zaryte crossbows | Armadyl `ACB=11785`; dragon hunter crossbow 21012; Zaryte `ZARYTE_XBOW=26374`. | These use crossbow bolts. Dedicated flight graphics in the switch include Armadyl 1181 and dragon crossbow 1468. Enchanted bolt effects do not establish a separate flight graphic by themselves. |
| Karil's crossbow | `BARROWS_KARIL_WEAPON=4734`; degraded weapon variants 4934–4938. | Wiki confirms bolt racks only; ammo stack IDs `BARROWS_KARIL_AMMO=4740` through 4744. Player fire fallback `BARROWS_REPEATING_CROSSBOW_FIRE=2075`. `BARROWS_REPEATING_CROSSBOW_FIRE_SPOTANIM=993` exists, but its role as a traveling graphic is unverified; no direct projectile mapping is claimed. |
| Hunter's crossbows | Hunter's crossbow 10156; hunters' sunlight crossbow 28869. | Hunter's crossbow uses kebbit bolts `HUNTINGBOW_BOLTS=10158` and long kebbit bolts `HUNTINGBOW_BIGBOLTS=10159`. Sunlight crossbow uses sunlight antelope bolts 28872 and moonlight antelope bolts 28878. Do not assign standard crossbow bolts to either hunter weapon. Their emitted projectile graphic IDs remain unverified. |
| Ascension crossbows | `ASCENSION_CROSSBOWS=34681`. | The Wiki says these accept Ascension, diamond, and onyx bolts only. Base item IDs: Ascension 34684; diamond unenchanted/enchanted 34690/34696; onyx unenchanted/enchanted 34702/34708. Travel graphics are `ASCENSION_CROSSBOWBOLT_TRAVEL=4437`, onyx 4438, diamond 4439. Left/right player firing animation variants are 15113–15116 (see animation table). |
| Ballistae | Light ballista 19478; heavy ballista 19481; quest silvthrill ballista `MYQ6_BALLISTA=33800`. | Javelins: bronze 825, iron 826, steel 827, mithril 828, adamant 829, rune 830, amethyst 21318, dragon 19484, Morrigan's 22636, quest silvthrill `MYQ6_JAVELIN=33801`. Standard ballista travel 182 and special 344 are mapped; silvthrill travel 3806 is mapped. |
| Darts and blowpipes | Toxic blowpipe 12924 (loaded 12926); Drygore blowpipe 30373/30374 loaded; Camphor 31575 (empty 31577); Ironwood 31579 (empty 31581); Rosewood 31583 (empty 31585). | Bronze dart 806, iron 807, steel 808, mithril 809, adamant 810, rune 811, black 3093, dragon 11230, amethyst 25849. Main travel graphics are mapped; player fallback animations cover themed blowpipes. |
| Knives and thrownaxes | Knives: bronze 864, iron 863, steel 865, mithril 866, adamant 867, rune 868, black 869; dragon knives 22804. | Knife flights are mapped by tier, including dragon poisoned and special variants. Thrownaxes use their own tier graphics; dragon normal/special are 1319/1318. Morrigan's thrownaxe and javelin graphics are mapped. |
| Other standalone ranged weapons | Eclipse atlatl 29000; blisterwood stake 33716; chinchompas are ammunition rather than a separate equipped weapon. | Atlatl darts 28991; normal atlatl projectile 2795; blisterwood stake travel 3987; chinchompa grenades 908/909/1272. Direct mappings exist. |

### Player animation fallbacks

These `AnimationID` values are used to infer ranged style when a projectile has
no directly recognized travel graphic and its launch is matched to a player
shot. They do not identify ammunition by themselves.

| Weapon family | Constant and numeric animation ID |
| --- | --- |
| General bow / crossbow / thrown | `HUMAN_BOW=426`; `HUMAN_CROSSBOW=427`; `HUMAN_THROW=385` |
| Karil's crossbow | `BARROWS_REPEATING_CROSSBOW_FIRE=2075` |
| Crossbow family | `XBOWS_HUMAN_FIRE_AND_RELOAD=4230`; `_PVN=7552`. The community beta list gives 7552 for a standard crossbow attack and calls 4230 the dragon hunter crossbow special animation; the RuneLite names are used here as cache constants, not proof of a particular equipped item. |
| Venator bow | `HUMAN_WEAPON_BOW_VENATOR01_SHOOT=9858` |
| Eclipse atlatl normal attack | `HUMAN_ATLATL_ATTACK_RANGED_01=11057` |
| Scorching bow special | `HUMAN_WEAPON_BOW_SCORCHED_01_SPEC=11133` |
| Ascension crossbows | `TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT=15113`; `_LEFT_PVN=15114`; `_RIGHT=15115`; `_RIGHT_PVN=15116` |

The Eclipse atlatl special animation `HUMAN_SPECIAL_ATLATL_01=11060` is
excluded from ranged classification: the Wiki describes it as Magic damage and
requires melee distance for its effect.

## Seeker arrows

The Blood Moon Rises update adds seeking arrow item families: bronze 33553,
iron 33559, steel 33565, mithril 33571, adamant 33577, rune 33583, amethyst
33589, dragon 33595, and broad 33601 (the numbers shown are the base stack
variants; additional stack variants have their own item IDs). The OSRS Wiki
describes these as stronger versions of standard arrows. RuneLite's current
gameval has no `SEEKING_*_TRAVEL` `SpotanimID` names. The emitted flight ID and
whether each tier reuses its ordinary arrow graphic remain unresolved; do not
assume distinct or shared visuals from item names alone.

The families above are organized by weapon because ammo determines many
projectile visuals. For a standard bow, the equipped bow alone cannot identify
the arrow model.

## Notable variants and special attacks

| Weapon / behavior | Verified IDs and notes |
| --- | --- |
| Venator bow | `ItemID.VENATOR_BOW=27610`, uncharged `27612`. Bow-specific player shoot animation is `AnimationID.HUMAN_WEAPON_BOW_VENATOR01_SHOOT=9858`; launch graphics are `ARROW_VENATOR01_LAUNCH01=2289` / `_NOGLOW=2290`, and travel graphics are `ARROW_VENATOR01_TRAVEL01=2291` / `_NOGLOW=2292`. The passive ricochet is documented by the Wiki. Public capture-derived fixtures report plain Venator hops using ID 2007 (49 observed hops); in gameval that number is reused as `NEX_FINALE_ATTACK_PROJ`. The tracker therefore accepts 2007 only when it chains from a previously player-attributed Venator flight, begins on the previous target tile in its landing cycle, has a 15-cycle duration, and targets an NPC. It is not a global ranged travel ID. |
| Echo Venator bow | Echo ornament items are `VENATOR_BOW_ORNAMENT_KIT=30432`, charged bow `VENATOR_BOW_ORNAMENT=30434`, and uncharged bow `VENATOR_BOW_ORNAMENT_UNCHARGED=30436`. The Wiki's 22 Jan 2025 change note says the Echo bow received a unique projectile animation. RuneLite names its flight graphic `LEAGUE_5_VENTATOR_PROJ=3201` (spelled `VENTATOR` in the constant). Public capture-derived fixtures report Echo's 3201 initial projectile and 114/114 first ricochet hops. The tracker maps 3201 directly and accepts chained 3201 hops under the same source, timing, continuity, and NPC-target checks described above. |
| Bow of Faerdhinen special | `SP_ATTACK_ARROW_TRAVEL_FAERDHINEN=1887`, plus color variants `1922`, `1924`, `1926`, `1928`, `1930`, `1932`, and `1934`; mapped. These are special-attack arrow visuals, not regular arrows. |
| Dark bow | Dark/broad smoke-arrow flights are `DARKBOW_GENERIC_SMOKE_ARROW_FLIGHT=1101` and `DARKBOW_BROADARROW_SMOKE_ARROW_FLIGHT=1102`; mapped. The dragon-head special flight is mapped by `DARKBOW_DRAGON_HEAD_FLYING_PROJANIM`. |
| Dragon thrownaxe | `DRAGON_TAXE_TRAVEL_SPEC=1318` is mapped alongside its normal flight. Special/normal player animations are not needed when the projectile ID is known. |
| Toxic / themed blowpipe | `TOXIC_BLOWPIPE_SPECIALATTACK=1043` exists in gameval but is not mapped. The name alone does not establish that it is a flying projectile rather than an impact/effect, so it remains unclassified pending evidence. |
| Scorching bow | Normal fire uses arrows; its special projectile is `SpotanimID.VFX_SCORCHING_BOW_PROJECTILE=2807`, already mapped. Do not confuse it with the same-named `AnimationID` constant 11134. Special player animation `HUMAN_WEAPON_BOW_SCORCHED_01_SPEC=11133` is a ranged fallback. |
| Silvthrill javelin / ballista | Quest-only ammo is `ItemID.MYQ6_JAVELIN=33801`, with `MYQ6_BALLISTA=33800`; its flight `SILVTHRILL_JAVELIN_TRAVEL=3806` is mapped. Wiki says this ammo/ballista appears in The Blood Moon Rises quest segment and is removed after it. |
| Blisterwood stake | `ItemID.BLISTERWOOD_STAKE=33716` is a one-handed ranged weapon with no separate ammo; its `BLISTERWOOD_STAKE_TRAVEL=3987` is now mapped. Keep launch `BLISTERWOOD_STAKE_LAUNCH=3989` distinct from the in-flight ID. |
| Ralos glaives | Regular and charged/un-charged special projectile graphics `PROJANIM_GLAIVE_01_REGULAR=2729`, `_02_REGULAR=2730`, `_01_SPECIAL=2727`, and `_02_SPECIAL=2728` are mapped. Charged/un-charged player throw and special animations are already recognized. |

## Coverage gaps and unknowns

1. **League VI echo arrow association:** `LEAGUES_6_ECHO_ARROW=3617` exists in current gameval and is not mapped. Its name does not establish whether this is a player projectile or which weapon/relic emits it. Keep unclassified pending attribution.
2. **Seeker arrows:** item variants exist but current gameval has no named `SpotanimID` for their travel assets. Confirm emitted IDs or prove standard-arrow reuse before changing the classifier.
3. **Toxic blowpipe special:** `TOXIC_BLOWPIPE_SPECIALATTACK=1043` exists in gameval but is not mapped. The name alone does not establish whether it is a flying projectile or an impact/effect; keep unclassified pending evidence.
4. **Karil flight graphic:** its player animation 2075 is verified and used as a fallback, but the role of `BARROWS_REPEATING_CROSSBOW_FIRE_SPOTANIM=993` is unresolved. Do not add 993 as a flight graphic without evidence.
5. **Hunter crossbow flight graphics:** Wiki-confirmed ammunition is recorded above, but exact emitted travel IDs for kebbit and antler bolts are unresolved. Do not borrow an arrow or standard-bolt graphic by analogy.
6. **Venator-named NPC assets:** `VENATOR_RANGED_PROJECTILE=3804` and `VENATOR_TALON_TRAVEL=3988` are not attributed to player weapons here. Their names/context suggest NPC-side assets, but a player association has not been established.

## Evidence

- OSRS Wiki: [Ranged weapons](https://oldschool.runescape.wiki/w/Ranged_weapons), [Ammunition](https://oldschool.runescape.wiki/w/Ammunition), [Crossbows](https://oldschool.runescape.wiki/w/Crossbow_%28weapon%29), [Karil's crossbow](https://oldschool.runescape.wiki/w/Karil%27s_crossbow), [Hunter's crossbow and ammunition](https://oldschool.runescape.wiki/w/Hunter), [hunters' sunlight crossbow](https://oldschool.runescape.wiki/w/Hunters%27_sunlight_crossbow), [Venator bow](https://oldschool.runescape.wiki/w/Venator_bow), [Echo venator bow](https://oldschool.runescape.wiki/w/Echo_venator_bow), [Eclipse atlatl](https://oldschool.runescape.wiki/w/Eclipse_atlatl), [Scorching bow](https://oldschool.runescape.wiki/w/Scorching_bow), [Ascension crossbows](https://oldschool.runescape.wiki/w/Ascension_crossbows), [Ballista](https://oldschool.runescape.wiki/w/Ballista), [Javelins](https://oldschool.runescape.wiki/w/Javelins), [Silvthrill javelin](https://oldschool.runescape.wiki/w/Silvthrill_javelin), and the [Blood Moon Rises update](https://oldschool.runescape.wiki/w/Update%3AThe_Blood_Moon_Rises_-_Out_Today%21).
- RuneLite generated constants: [`SpotanimID.java` Venator and Echo graphics](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/SpotanimID.java#L2294-L2297), [League V Echo candidate](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/SpotanimID.java#L3205-L3207), [Atlatl and Scorching Bow graphics](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/SpotanimID.java#L2794-L2798), [Silvthrill javelin graphic](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/SpotanimID.java#L3804-L3811), [Echo item IDs](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/ItemID.java#L75499-L75512), and [animation IDs](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/AnimationID.java#L9855-L9865).
- RuneLite `ItemID.java` is the source for the representative equipment and ammo item IDs in the roster. Its current constants include the seeking arrow item families and the Blood Moon Rises items (`BLISTERWOOD_STAKE=33716`, `MYQ6_BALLISTA=33800`, `MYQ6_JAVELIN=33801`); the source is [here](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/gameval/ItemID.java).
- Community capture audit for Venator and Echo ricochets: [derived player projectile fixtures and capture rationale](https://github.itlym.cn/scimgg/scimgg/blob/main/docs/research/weapon-wiki-gameval-evidence.md), [Venator capture fixture](https://github.com/scimgg/scimgg/blob/main/src/core/combat/player/__tests__/fixtures/venatorShotsCapture.ts), and [fixture assertions](https://github.com/scimgg/scimgg/blob/main/src/core/combat/player/__tests__/venatorCapture.test.ts). The fixture attributes plain Venator hop 2007 and Echo hop 3201 by observed source/target continuity and cycle timing; raw captures are private. Since gameval also names 2007 as Nex Finale, the implementation requires chained Venator attribution instead of globally recognizing that shared ID.
- Community beta animation evidence for standard crossbow and Karil's crossbow: [OSRS weapon animations and graphics from beta](https://rune-server.org/threads/osrs-weapon-anims-gfx-from-osrs-beta-world.697435/). It reports standard crossbow attack 7552 and Karil attack 2075; current RuneLite gameval names the corresponding animation constants. Treat this as attribution evidence rather than a canonical Jagex asset specification.
- RuneLite API contract: [`Projectile#getId()`](https://github.com/runelite/runelite/blob/master/runelite-api/src/main/java/net/runelite/api/Projectile.java).
