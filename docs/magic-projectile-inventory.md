# Magic spell and player projectile inventory

Research snapshot for expanding player magic projectile classification in 2DScape.
Spell lists come from the OSRS Wiki; graphic and animation symbols below are from
the locally cached RuneLite API `1.13.10` gamevals. The current implementation is
[`RetroProjectile`](../src/main/java/com/kierenboal/npcsnap/features/RetroProjectile.java)
and [`RetroProjectileTracker`](../src/main/java/com/kierenboal/npcsnap/features/RetroProjectileTracker.java).

## Classification key

- **Mapped**: the current `RetroProjectile.travel(int)` switch explicitly maps a
  travel/projectile graphic to `MAGE`.
- **Added**: a player-used travel/projectile graphic was confirmed and added to
  the switch during this change.
- **Utility projectile**: a projectile is confirmed, but it is not an offensive
  spell projectile and the tracker intentionally leaves it native.
- **No projectile expected**: the spell teleports, changes items, self-buffs,
  produces a ground/target effect, or summons something without a confirmed
  airborne phase.
- **Unknown**: the spell exists, but available Wiki text and named gamevals do not
  confirm whether it creates a player `Projectile` or identify the exact travel
  graphic. Do not infer an ID from a cast or impact effect.

`SpotanimID` constants identify graphics. Spell association needs separate
evidence. Where only a cast/hit/miss spotanim exists, the travel ID remains
unknown; absence of a named `*_TRAVEL` symbol alone does not establish flight
behavior.

## Confirmed current coverage and gaps

| Spell or weapon spell | RuneLite gameval(s) | Result |
| --- | --- | --- |
| Standard elemental strikes | `SpotanimID.WINDSTRIKE_TRAVEL` (91), `SpotanimID.WATERSTRIKE_TRAVEL` (94), `SpotanimID.EARTHSTRIKE_TRAVEL` (97), `SpotanimID.FIRESTRIKE_TRAVEL` (100) | Mapped |
| Standard elemental bolts | `SpotanimID.WINDBOLT_TRAVEL` (118), `SpotanimID.WATERBOLT_TRAVEL` (121), `SpotanimID.EARTHBOLT_TRAVEL` (124), `SpotanimID.FIREBOLT_TRAVEL` (127) | Mapped |
| Standard elemental blasts | `SpotanimID.WINDBLAST_TRAVEL` (133), `SpotanimID.WATERBLAST_TRAVEL` (136), `SpotanimID.EARTHBLAST_TRAVEL` (139), `SpotanimID.FIREBLAST_TRAVEL` (130) | Mapped |
| Standard elemental waves | `SpotanimID.WINDWAVE_TRAVEL` (159), `SpotanimID.WATERWAVE_TRAVEL` (162), `SpotanimID.EARTHWAVE_TRAVEL` (165), `SpotanimID.FIREWAVE_TRAVEL` (156) | Mapped |
| Standard elemental surges | `SpotanimID.WINDSURGE_TRAVEL` (1456), `SpotanimID.WATERSURGE_TRAVEL` (1459), `SpotanimID.EARTHSURGE_TRAVEL` (1462), `SpotanimID.FIRESURGE_TRAVEL` (1465) | Mapped |
| Standard curses with identified travel graphics | `SpotanimID.CONFUSE_TRAVEL` (103), `SpotanimID.WEAKEN_TRAVEL` (106), `SpotanimID.CURSE_TRAVEL` (109), `SpotanimID.VULNERABILITY_TRAVEL` (168), `SpotanimID.ENFEEBLE_TRAVEL` (171), `SpotanimID.STUN_TRAVEL` (174), `SpotanimID.ENTANGLE_TRAVEL` (178), `SpotanimID.TELE_BLOCK_TRAVEL_FORFAIL` (1300) | Mapped |
| Crumble Undead | `SpotanimID.CRUMBLEUNDEAD_TRAVEL` (146) | Mapped |
| Iban Blast | `SpotanimID.IBANBLAST_TRAVEL` (88), ornament variant `SpotanimID.IBANBLAST_TRAVEL_ORN` (3718) | Mapped |
| Magic Dart | `SpotanimID.SLAYER_MAGICDART_TRAVEL` (328), `SpotanimID.SLAYER_MAGICDART_ENCHANTED_TRAVEL` (1373) | Mapped |
| Ancient smoke/shadow/blood/ice Rush and Blitz spells | `SpotanimID.SMOKE_RUSH_TRAVEL` (384), `SpotanimID.SHADOW_RUSH_TRAVEL` (378), `SpotanimID.BLOOD_RUSH_TRAVEL` (372), `SpotanimID.ICE_RUSH_TRAVEL` (360), `SpotanimID.SMOKE_BLITZ_TRAVEL` (386), `SpotanimID.SHADOW_BLITZ_TRAVEL` (380), `SpotanimID.BLOOD_BLITZ_TRAVEL` (374), `SpotanimID.ICE_BLITZ_TRAVEL` (362) | Mapped |
| Ancient Smoke Burst and Ice Burst | `SpotanimID.SMOKE_BURST_TRAVEL` (388), `SpotanimID.ICE_BURST_TRAVEL` (366) | Mapped |
| Ancient Barrage spells | `SpotanimID.SMOKE_BARRAGE_TRAVEL` (390), `SpotanimID.ICE_BARRAGE_TRAVEL` (368); no separate named blood/shadow travel constant confirmed | Smoke/Ice mapped; Blood/Shadow unknown |
| Arceuus Dark Lure | `SpotanimID.DARK_LURE_TRAVEL_PROJANIM` (1883) | **Added** |
| Dawnbringer powered attack | `SpotanimID.DAWNBRINGER_PROJECTILE` (1544) | **Added** |
| Dawnbringer Pulsate special attack | `SpotanimID.DAWNBRINGER_PROJECTILE_SPEC` (1547) | **Added** |
| Zorya's tome powered attack and special | `SpotanimID.VFX_ZORYA_TOME_PROJ` (4427), `SpotanimID.VFX_ZORYA_TOME_SPECIAL_PROJ` (4428) | **Added** |
| Eldritch Nightmare staff special (Invocate) | `SpotanimID.ELDRITCH_SMOKE_TRAVEL` (1787) | Unknown; the current special is a direct-target effect, and the local symbol's current association is unconfirmed |
| Telekinetic Grab | `SpotanimID.TELEGRAB_CASTING` (142), `SpotanimID.TELEGRAB_TRAVEL` (143), `SpotanimID.TELEGRAB_IMPACT` (144); casting animation `AnimationID.HUMAN_CASTTELEGRAB` (723) | Utility projectile; intentionally excluded in `RetroProjectileTracker.observe()` |

The Dawnbringer is a powered staff used in Theatre of Blood. Its normal attack
and Pulsate special use separate player magic projectile graphics. Dark Lure is
categorized as a combat spell and has a travel projanim despite being
non-damaging. Zorya's tome is also a powered staff; its normal and special
attacks have separate player projectile graphics. These confirmed graphics are
now mapped.

### God spells and other unresolved travel graphics

The standard spellbook includes Saradomin Strike, Claws of Guthix, and Flames of
Zamorak. The local API has similarly named `SpotanimID.SARADOMIN_LIGHTNING` (76),
`SpotanimID.ZAMORAK_FLAME` (78), `SpotanimID.GUTHIX_CLAW_GREEN` (1511),
`SpotanimID.MA2_GUTHIX_PROJ` (1512), `SpotanimID.MA2_GUTHIX_PROJ_SMALL` (1513),
and `SpotanimID.MA2_ZAMORAK_PROJ` (1514). Their names alone
do not prove which are player travel projectiles versus cast, target, or Mage
Arena II effects. Keep the spell-to-ID association **unknown** pending cache or
other direct confirmation; none is in the current switch.

Standard Bind and Snare have no spell-specific travel symbol confirmed in the
local gameval scan. Their flight classification is **unknown**; do not reuse
`SpotanimID.ENTANGLE_TRAVEL` without evidence.

Ancient Blood Burst and Shadow Burst do not have distinct `*_BURST_TRAVEL`
symbols in the scanned gamevals. Their flight state and whether they share a
lower-tier travel graphic are **unknown**. The presence of impact IDs such as
`SpotanimID.SPELL_BLOOD_BURST_IMPACT` is not evidence of an airborne graphic.

Arceuus Grasp and Demonbane spell families have cast and target effects in the
gamevals, but no confirmed travel association:

| Spells | Named local effects | Travel status |
| --- | --- | --- |
| Ghostly Grasp | `SpotanimID.GHOSTLY_GRASP_CAST_SPOTANIM`, `SpotanimID.GHOSTLY_GRASP_HIT_SPOTANIM`, `SpotanimID.GHOSTLY_GRASP_MISS_SPOTANIM` | Unknown |
| Skeletal Grasp | `SpotanimID.SKELETAL_GRASP_CAST_SPOTANIM`, `SpotanimID.SKELETAL_GRASP_HIT_SPOTANIM`, `SpotanimID.SKELETAL_GRASP_MISS_SPOTANIM` | Unknown |
| Undead Grasp | `SpotanimID.UNDEAD_GRASP_CAST_SPOTANIM`, `SpotanimID.UNDEAD_GRASP_HIT_SPOTANIM`, `SpotanimID.UNDEAD_GRASP_MISS_SPOTANIM` | Unknown |
| Inferior, Superior, and Dark Demonbane | `SpotanimID.INFERIOR_DEMONBANE_CAST_SPOTANIM` / `SpotanimID.INFERIOR_DEMONBANE_HIT_SPOTANIM`, `SpotanimID.SUPERIOR_DEMONBANE_CAST_SPOTANIM` / `SpotanimID.SUPERIOR_DEMONBANE_HIT_SPOTANIM`, `SpotanimID.DARK_DEMONBANE_CAST_SPOTANIM` / `SpotanimID.DARK_DEMONBANE_HIT_SPOTANIM` | Unknown |

## Spellbook inventory

These lists cover the current OSRS Wiki spellbook inventory, including newer
standard spells surfaced in the current Wiki search results. `Minigame Teleport`
is a spellbook interface feature rather than an entry in the Wiki spell tables;
it has no airborne projectile.

### Standard spellbook

**Offensive spells with mapped travel graphics:**

- Strikes: Wind, Water, Earth, Fire.
- Bolts: Wind, Water, Earth, Fire.
- Blasts: Wind, Water, Earth, Fire.
- Waves: Wind, Water, Earth, Fire.
- Surges: Wind, Water, Earth, Fire.
- Crumble Undead; Iban Blast; Magic Dart.

**Combat spells needing confirmation:**

- God spells: Saradomin Strike, Claws of Guthix, Flames of Zamorak.
- Curses: Bind, Snare.

Other curses with mapped travel graphics are Confuse, Weaken, Curse,
Vulnerability, Enfeeble, Entangle, Stun, and Tele Block.

Charge is the Standard support spell that buffs god spells. It is a self-effect
with no airborne projectile.

**Teleports (no airborne projectile expected):** Lumbridge Home Teleport,
Varrock Teleport, Lumbridge Teleport, Falador Teleport, Teleport to House,
Camelot Teleport, Kourend Castle Teleport, Ardougne Teleport, Civitas illa Fortis
Teleport, Watchtower Teleport, Trollheim Teleport, Ape Atoll Teleport,
Teleother Lumbridge, Teleother Falador, Teleother Camelot, Teleport to Target,
Summon Boat, and Teleport to Boat. Summon Boat moves the player's boat;
Teleport to Boat moves the caster to a docked boat. Both are Standard spellbook
teleports with no player projectile expected.

**Utility spells (no airborne projectile expected except where stated):**

- Telekinetic Grab — confirmed utility projectile; intentionally left native.
- Monster Inspect.
- Low Level Alchemy, High Level Alchemy, Superheat Item.
- Bones to Bananas, Bones to Peaches.
- Jewellery enchantments: Lvl-1 through Lvl-7 Enchant.
- Enchant Crossbow Bolt: Opal, Sapphire, Jade, Pearl, Emerald, Red Topaz, Ruby,
  Diamond, Dragonstone, and Onyx.
- Charge Water Orb, Charge Earth Orb, Charge Fire Orb, Charge Air Orb.

### Ancient Magicks

**Combat spells:** Smoke Rush, Shadow Rush, Blood Rush, Ice Rush; Smoke Burst,
Shadow Burst, Blood Burst, Ice Burst; Smoke Blitz, Shadow Blitz, Blood Blitz,
Ice Blitz; Smoke Barrage, Shadow Barrage, Blood Barrage, Ice Barrage.

Rush/Blitz spells and Smoke/Ice Burst/Barrage have mapped travel IDs as listed
above. Blood/Shadow Burst and Blood/Shadow Barrage travel IDs remain unknown.

**Teleports (no airborne projectile expected):** Edgeville Home Teleport,
Paddewwa Teleport, Senntisten Teleport, Kharyrll Teleport, Lassar Teleport,
Dareeyak Teleport, Carrallanger Teleport, Teleport to Target, Annakarl
Teleport, and Ghorrock Teleport.

### Lunar spellbook

No confirmed player travel projectile was found in the local gameval/code review.
Self effects, inventory transforms, and teleports are not projectile candidates.
Targeted support spells are marked **unknown** where a travel graphic was not
confirmed.

- **Teleports:** Lunar Home Teleport, Moonclan Teleport, Tele Group Moonclan,
  Ourania Teleport, Waterbirth Teleport, Tele Group Waterbirth, Barbarian
  Teleport, Tele Group Barbarian, Khazard Teleport, Tele Group Khazard, Fishing
  Guild Teleport, Tele Group Fishing Guild, Catherby Teleport, Tele Group
  Catherby, Ice Plateau Teleport, Tele Group Ice Plateau, Teleport to Target.
- **Utility:** Bake Pie, Geomancy, Cure Plant, Astral Contact, Humidify, Hunter Kit,
  Spin Flax, Superglass Make, Tan Leather, String Jewellery, Magic Imbue,
  Fertile Soil, Plank Make, Recharge Dragonstone, Spellbook Swap.
- **Combat/support:** Monster Examine, Cure Other, Cure Me, Cure Group, Stat Spy,
  Dream, Stat Restore Pot Share, Boost Potion Share, Energy Transfer, Heal Other,
  Vengeance Other, Vengeance, Heal Group.
- Cure Other, Energy Transfer, Heal Other, and Vengeance Other target another
  player; their travel/projectile status remains **unknown** until directly
  confirmed. Do not treat their target effects as proof of a projectile.

### Arceuus spellbook

**Named player travel projectile:** Dark Lure —
`SpotanimID.DARK_LURE_TRAVEL_PROJANIM`.

**Combat spells with unconfirmed airborne travel:** Ghostly Grasp, Inferior
Demonbane, Skeletal Grasp, Resurrect Lesser Ghost/Skeleton/Zombie, Resurrect
Superior Ghost/Skeleton/Zombie, Superior Demonbane, Lesser Corruption,
Resurrect Greater Ghost/Skeleton/Zombie, Undead Grasp, Dark Demonbane, and
Greater Corruption. The named Grasp/Demonbane
cast/hit/miss effects are listed above; no exact travel mapping is asserted.

**Teleports (no airborne projectile expected):** Arceuus Home Teleport, Arceuus
Library Teleport, Draynor Manor Teleport, Battlefront Teleport, Mind Altar
Teleport, Respawn Teleport, Salve Graveyard Teleport, Fenkenstrain's Castle
Teleport, West Ardougne Teleport, Harmony Island Teleport, Cemetery Teleport,
Barrows Teleport, Ape Atoll Teleport, and Teleport to Target. Arceuus Home
Teleport lands at the Dark Altar; Wiki spell lists show no separate Dark Altar
teleport spell.

**Utility/self/ground spells (no airborne projectile expected):** Basic
Reanimation, Adept Reanimation, Shadow Veil, Vile Vigour, Degrime, Expert
Reanimation, Resurrect Crops, Death Charge, Demonic Offering, Master Reanimation,
and Sinister Offering. Mark of Darkness and Ward of Arceuus are support/defensive
effects with no airborne projectile expected.

## Built-in weapon spells and specials

The Wiki describes powered staves as spellbook-independent weapons whose built-in
attacks fire magic projectiles. The list below includes weapon variants; where
RuneLite exposes a travel symbol but the item-to-symbol association is not
confirmed by a source, it is not asserted as a mapping.

| Powered weapon | Confirmed gameval coverage | Result / note |
| --- | --- | --- |
| Starter staff | `SpotanimID.STARTERSPELL_TRAVEL` (1522) | Mapped; Deadman starter weapon, built-in Fire Strike |
| Trident of the Seas / Swamp | `SpotanimID.SLAYER_TOTS_PROJECTILE` (1252), `SpotanimID.TOXIC_TOTS_PROJECTILE` (1040); League ornament variants `SpotanimID.SLAYER_TOTS_PROJECTILE_ORN_LEAGUES6` (3723), `SpotanimID.TOXIC_TOTS_PROJECTILE_ORN_LEAGUES6` (3724) | Mapped |
| Sanguinesti staff / Holy variant | `SpotanimID.SANGUINESTI_STAFF_TRAVEL` (1539), `SpotanimID.SANGUINESTI_STAFF_TRAVEL_JUSTICIAR` (1899) | Mapped |
| Tumeken's shadow / corrupted variant | `SpotanimID.TUMEKENS_SHADOW_TRAVEL` (2126) | Mapped; variant-specific linkage not separately confirmed |
| Thammaron's sceptre / Accursed sceptre | `SpotanimID.SPELLS_THAMMARON01_TRAVEL01` (2340) | Mapped for this named travel graphic; exact variant aliases not confirmed |
| Warped sceptre | `SpotanimID.VFX_WARPED_SCEPTRE_PROJECTILE_PROJECTILE` (2569) | Mapped |
| Bone staff | `SpotanimID.SPELLS_RATBONE01_TRAVEL01` (2647) | Mapped |
| Crystal staff basic/attuned/perfected; corrupted variants | `SpotanimID.CRYSTAL_STAFF_PROJECTILE` (1720), `SpotanimID.CRYSTAL_STAFF_PROJECTILE_HM` (1723) | Mapped IDs exist; exact form-to-ID aliasing not established here |
| Eye of Ayak | `SpotanimID.VFX_AYAK_NORMAL_PROJECTILE` (3367) | Mapped |
| Lithic sceptre | `SpotanimID.VFX_LITHIC_SCEPTRE_PROJANIM_01` (3751) | Mapped |
| Dawnbringer | `SpotanimID.DAWNBRINGER_PROJECTILE` (1544), `SpotanimID.DAWNBRINGER_PROJECTILE_SPEC` (1547) | **Added**; normal attack and Pulsate special |
| Zorya's tome | `SpotanimID.VFX_ZORYA_TOME_PROJ` (4427), `SpotanimID.VFX_ZORYA_TOME_SPECIAL_PROJ` (4428) | **Added**; powered attack and special |
| Eldritch Nightmare staff special (Eldritch orb / Invocate) | `SpotanimID.ELDRITCH_SMOKE_TRAVEL` (1787) | Unknown; current Wiki describes a direct-target effect, and does not confirm this travel ID is still used |

Other weapon-gated spellbook spells are already represented in their spellbook
rows: Iban Blast requires Iban's staff; Magic Dart is used with a Slayer's staff
or related weapons; god spells require their corresponding god weapon. They are
not separate built-in spell definitions.

Dragon hunter wand and Twinflame are autocast spell staffs, rather than powered
staves with separate built-in spell definitions; their attacks use the relevant
spellbook spell entries above. TFA elemental fragments increase elemental spell
damage, and the reviewed sources do not establish separate projectile IDs for
those fragments.

The local `InterfaceID.MagicSpellbook` class cross-checks important current UI
slots: `CHARGE` (14286919), `BOUNTY_TARGET` (14286924),
`TELEPORT_BOAT_TO_ME` (14286930), `TELEPORT_ME_TO_BOAT` (14286931), and
`TELEPORT_HOME_ARCEUUS` (14287001). These are widget component IDs, not
projectile graphics. The Bounty Target spell is named Teleport to Target in the
current Wiki; it appears on Arceuus as well as the other spellbooks. The Wiki
identifies Arceuus Home Teleport's destination as the Dark Altar, with no
separate Dark Altar spell. The interface also retains `TRANSMUTE_UPGRADE`
(14287047) and `TRANSMUTE_DOWNGRADE` (14287048), which correspond to the
Demonic Pacts League-only Alchemic Divergence and Alchemic Convergence modes;
they are not current standard spellbook entries and have no airborne projectile.

## Casting animation gamevals

The tracker uses player attack animations as a secondary signal when the
projectile's source actor is missing. These symbols are confirmed in the local
RuneLite API; they establish an animation family, not an exact spell-to-projectile
association:

- General magic casts: `AnimationID.HUMAN_CASTSTRIKE` (711),
  `AnimationID.HUMAN_CASTSTRIKE_STAFF` (1162), `AnimationID.HUMAN_CASTWAVE`
  (727), `AnimationID.HUMAN_CASTWAVE_STAFF` (1167),
  `AnimationID.HUMAN_CAST_SURGE` (7855), `AnimationID.HUMAN_CAST_SURGE_FAST`
  (11431), `AnimationID.HUMAN_CAST_SURGE_WALKMERGE` (9145).
- Curses/specials: `AnimationID.HUMAN_CASTCONFUSE` (716) /
  `AnimationID.HUMAN_CASTCONFUSE_STAFF` (1163), `AnimationID.HUMAN_CASTCURSE`
  (718) / `AnimationID.HUMAN_CASTCURSE_STAFF` (1165),
  `AnimationID.HUMAN_CASTWEAKEN` (717) /
  `AnimationID.HUMAN_CASTWEAKEN_STAFF` (1164),
  `AnimationID.HUMAN_CASTENFEEBLE` (728) /
  `AnimationID.HUMAN_CASTENFEEBLE_STAFF` (1168), `AnimationID.HUMAN_CASTSTUN`
  (729) / `AnimationID.HUMAN_CASTSTUN_STAFF` (1169),
  `AnimationID.HUMAN_CASTENTANGLE` (710) /
  `AnimationID.HUMAN_CASTENTANGLE_STAFF` (1161),
  `AnimationID.HUMAN_CASTCRUMBLEUNDEAD` (724) /
  `AnimationID.HUMAN_CASTCRUMBLEUNDEAD_STAFF` (1166),
  `AnimationID.HUMAN_CASTIBANBLAST` (708), `AnimationID.HUMAN_CASTING_TELE_BLOCK`
  (1819) / `AnimationID.HUMAN_CASTING_TELE_BLOCK_STAFF` (1820).
- Arceuus: `AnimationID.HUMAN_SPELLCAST_GRASP` (8972),
  `AnimationID.HUMAN_SPELLCAST_DEMONBANE` (8977).
- Zorya's tome: `AnimationID.TFA_HUMAN_ZORYA_TOME_ATTACK` (15139),
  `AnimationID.TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK` (15140),
  `AnimationID.TFA_HUMAN_ZORYA_TOME_ATTACK_FEMALE` (15146),
  `AnimationID.TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK_FEMALE` (15147).
- Utility Telekinetic Grab: `AnimationID.HUMAN_CASTTELEGRAB` (723).

The local `AnimationID` class also has other spell animations such as
`AnimationID.HUMAN_CASTZAP` (707); it is not currently included in
`attackStyle`. Do not map an animation to a spell without confirming the
spell's player projectile behavior.

## Sources

- [OSRS Wiki: List of spells](https://oldschool.runescape.wiki/w/List_of_spells) — base spell lists and spellbook categories.
- [OSRS Wiki: Standard spellbook](https://oldschool.runescape.wiki/w/Standard_spellbook) — standard book categories, including support and utility spells.
- [OSRS Wiki: Ancient Magicks](https://oldschool.runescape.wiki/w/Ancient_Magicks) — ancient spellbook overview.
- [OSRS Wiki: Lunar spellbook](https://oldschool.runescape.wiki/w/Lunar_spellbook) — full Lunar utility, combat/support, and teleport lists.
- [OSRS Wiki: Arceuus spells](https://oldschool.runescape.wiki/w/Arceuus_spells) — Arceuus combat and utility inventory.
- [OSRS Wiki: Powered staves](https://oldschool.runescape.wiki/w/Powered_staves) — built-in spell weapons.
- [OSRS Wiki: Eldritch Nightmare staff](https://oldschool.runescape.wiki/w/Eldritch_Nightmare_staff) — current Invocate special description.
- [OSRS Wiki: Ashihama Rewards Beta and Sire Changes](https://oldschool.runescape.wiki/w/Update%3AAshihama_Rewards_Beta_and_Sire_Changes) — changes to Eldritch and Volatile nightmare staff specials; the old spotanim symbol alone does not confirm a current player projectile.
- [OSRS Wiki: Dawnbringer](https://oldschool.runescape.wiki/w/Dawnbringer) — powered-staff attack and special.
- [OSRS Wiki: Zorya's tome](https://oldschool.runescape.wiki/w/Zorya%27s_tome) — powered-staff normal attack and special.
- [OSRS Wiki: The Fractured Archive](https://oldschool.runescape.wiki/w/Update%3AThe_Fractured_Archive_-_Out_Today) — official release information for the tome and projectile effects.
- [OSRS Wiki: Summon Boat](https://oldschool.runescape.wiki/w/Summon_Boat) — standard teleport added in 2025.
- [OSRS Wiki: Teleport to Target](https://oldschool.runescape.wiki/w/Teleport_to_Target) — current name and all four spellbook variants, including Arceuus.
- [OSRS Wiki: Arceuus Home Teleport](https://oldschool.runescape.wiki/w/Arceuus_Home_Teleport) — destination is the Dark Altar.
- [OSRS Wiki: Wyrmscraig update](https://oldschool.runescape.wiki/w/Update%3AWyrmscraig_Is_Out_Today%21) — NPC Contact renamed Astral Contact and Teleport to Boat added as a Sailing skillcape spell.
- [RuneLite API gamevals](https://github.com/runelite/runelite/tree/master/runelite-api/src/main/java/net/runelite/api/gameval) — local API source of `AnimationID` and `SpotanimID` symbols. Numeric IDs in this document were read from the locally cached `runelite-api-1.13.10.jar`.
