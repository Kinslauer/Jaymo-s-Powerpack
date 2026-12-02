# RPG classes 8: the Sorcerer's fire, ice, lightning, restoration, death, blood and wild arts, their spirits, and the element robes
- **Twenty-eight element arts** (`SevenArts`, `ArtShapes`, `FireArts`, `IceArts`, `LightningArts`, `RestorationArts`, `DeathArts`, `BloodArts`, `WildArts`): each of the seven other Sorcerer elements gets four (a wave, a held beam or cone, a held field and a held summon), cast exactly as water's, earth's and air's are: on the skill bar (`jaymoskingdoms:sorc_<spell>`, in `#jaymoskingdoms:weapon_forms`) for a Sorcerer of the element as they grow (wave at Sorcerer level 3, beam or cone at 6, field at 10, lightning's at 11, summon at 15), a scroll a Mage learns and casts from a staff (anyone may read it once), only a Sorcerer of the element casts it bare. Held ones go through Concentration, as water's, earth's and air's do: another held spell or a hard enough blow ends them, and so does leaving, dying, going to another world, or being held fast, netted, bound or downed. Waits: wave 12 s, beam 14 s, field 30 s, summon 75 s; mana 20 / 22 / 30 / 45. A spell of theirs that lands can wake the Avatar's echo, the spirits' blows too.

  | Element | Art | What it does | Held | Numbers (at strength 1) |
  |---|---|---|---|---|
  | Fire | Fire Wave | a wall of flame rolls out: strikes, sets alight, throws back, lights a few real fires on its way | no | 10 blocks, 5 harm, 4 s alight, at most 4 fires |
  | Fire | Flame Breath | a cone of flame from the hand | 4 s | 6 blocks, 1.5 harm and 3 s alight every 1/4 s, 35% a second to light where it plays |
  | Fire | Ember Field | smouldering ground where you look; a few fires catch at its edge | 10 s | radius 3.5, 1.5 harm and alight every 1/2 s, at most 3 fires |
  | Fire | Fire Spirit | a spirit of flame throws embers | 45 s | an ember a second, 4 harm, 3 s alight |
  | Ice | Frost Wave | a wave of frost: strikes, freezes through, slows; still water it crosses skins over | no | 10 blocks, 4 harm, 8 s of frost, Slowness II 3 s |
  | Ice | Rime Breath | a cone of frost; each breath lays more cold | 4 s | 7 blocks, 1 harm and frost every 1/4 s, slower once frozen through |
  | Ice | Ice Field | frosted ground; foes freeze and slow; still water under it skins over (melts back as frost-walking ice does) | 10 s | radius 4, 0.75 harm and frost every 1/2 s |
  | Ice | Frost Wraith | a wraith of ice throws frost shards | 45 s | a shard every 1.25 s, 3.5 harm, 6 s of frost |
  | Lightning | Thunder Roll | thunder rolls out: strikes, may shock, throws back, stuns a moment | no | 9 blocks, 4 harm, 25% shock, 1/2 s stun |
  | Lightning | Arc Beam | a beam on the first foe that leaps to two more | 4 s | 14 blocks, 2.5 harm twice a second (leaps 60%), 10% shock |
  | Lightning | Chain Storm | a small storm where you look; a bolt a second on a foe under it, leaping on to another; sets nothing alight | 10 s | radius 5, 5 harm, 20% shock |
  | Lightning | Storm Hawk | a hawk of lightning stoops on foes | 45 s | a stoop every 1.5 s, 5 harm (and 60% on one more), 25% shock |
  | Restoration | Dawn Wave | a wave of light: heals friends it passes, sears and throws back the undead (a living foe it only stings) | no | 10 blocks, 4 heal, 6 harm to the undead |
  | Restoration | Dawn Ray | a ray that mends the friend it plays on, or sears the foe | 5 s | 14 blocks, 1.5 heal or 3 harm to the undead twice a second |
  | Restoration | Mending Rain | golden rain: heals friends, washes one ill off them every 3 s, sears the undead, puts out fires | 12 s | radius 4.5, 1.5 heal a second |
  | Restoration | Dawn Wisp | a wisp mends the most hurt friend near, or sears an undead foe | 45 s | every 2 s, 3 heal (or 6 harm to the undead) |
  | Death | Dread Wave | grave-cold rolls out: withers, weakens, slows | no | 10 blocks, 4 harm, Wither and Weakness 3 s |
  | Death | Soul Siphon | a thread of death drains the first foe into you | 5 s | 12 blocks, 2 harm twice a second, half back to you |
  | Death | Grave Field | grave-mist: foes wither and slow, a little comes to you | 10 s | radius 4, 1.5 harm a second, 0.5 back a foe (at most 2) |
  | Death | Grave Shade | a shade drains foes and feeds you | 45 s | every second, 3 harm, half back |
  | Blood | Blood Tide | a red tide: strikes, opens wounds, some runs back to you | no | 10 blocks, 4 harm, 4 s bleeding, 1 back a foe (at most 4); costs 4 health |
  | Blood | Blood Draw | a red thread opens the first foe and draws its blood | 4 s | 10 blocks, 2 harm twice a second, 3 s bleeding on the first touch, 40% back; costs 3 health |
  | Blood | Blood Mire | a pool of blood: foes mired, struck, opened every 2 s, you drink | 10 s | radius 3.5, 1 harm a second, Slowness II, 0.5 back a foe (at most 2); costs 5 health |
  | Blood | Blood Fiend | a fiend rakes foes close up and feeds you | 45 s | a rake a second, 4 harm, 3 s bleeding, 1 back; costs 8 health |
  | Wild | Wild Wave | a wave of every colour: each foe struck by an element of its own at a whim | no | 10 blocks, 4 harm |
  | Wild | Wild Surge | a cone that changes element every pulse | 4 s | 6 blocks, 1.2 harm every 0.3 s |
  | Wild | Wild Bloom | wild growth: grass flowers (bone meal, where you may build), friends get a boon and foes a bane at a whim | 12 s | radius 4.5, every 1.5 s, 3 s each; up to 4 grass blocks flower |
  | Wild | Wild Sprite | a sprite of shifting colour throws a mote of a different element each time | 45 s | a mote a second, 3 harm |

  - **Fire** sets real fire only where the caster may build, where the game lets fire spread, and never within 64 blocks of a realm's settlement; the forest fires take it from there. **Ice** skins only still water (never round someone standing in it) and only where the caster may build; the skin is frost-walking ice and melts back as that does (the chunk keeps its melting through a stop or a crash; in the dark, as frost-walking ice, it waits for light).
  - **Death and blood stay forbidden arts**: each cast lays corruption and is a crime where a realm's people see; a forbidden staff spell or scroll may be stayed by the spirit as the old ones are. **Blood is paid in blood** (the Hemomancer's pool first, then the body), from a staff too. What has no blood (the undead, golems) takes the blow but never bleeds.
  - **Summons** (`ArtSpirit`): one per caster at a time (calling another sends the last away), 45 s, held (another held spell or a hard blow on the caster ends it), never saved with the world, drops nothing. It picks its foes only among the caster's foes that aren't players, villagers, or the caster's own beasts and thralls (nor do its blows land on those), its caster's own blows pass through it, and it is their friend to their healing. It flies like a spirit at the caster's shoulder or at its distance from its foe (the fiend close up).
- **Sneak and a tap of J** for fire, ice and lightning (where it only threw the sigil again): Fire Wave, Frost Wave, Thunder Roll once open (lightning's Bolt Step still takes it when no one is in sight). Restoration's, death's, blood's and the wild bloodline's tap keep their own keys.
- **Element staves and wands**: the six that held the interim burst and bolt now hold two of their element's arts: fire Fire Wave / Flame Breath, ice Frost Wave / Rime Breath, lightning Thunder Roll / Arc Beam, restoration Mending Rain / Dawn Ray, death Dread Wave / Soul Siphon, blood Blood Tide / Blood Draw (staff / wand). The twelve burst and bolt spells are gone. A wild Sorcerer's staff (any element's) is a focus for the wild arts too.
- **Element robes** (`SorcererRobes`): a light set of four (hood, robe, trousers, shoes) for each of the nine elements with a staff: Tideweave, Loamweave, Windweave, Emberweave, Rimeweave, Thunderweave, Dawnweave, Graveweave and Bloodweave. Light armour, about leather's (1/3/2/1), mended with string or wool. Sewn at a crafting table from wool and the element's token (the same token as its wooden staff); never iron. A Sorcerer in a full set of their own element casts that element's arts 10% harder and they come back 10% sooner (a wild Sorcerer: any one element's full set, for the wild arts). They sit beside the storm's lightning robes (a Mage's, from the tailor) without sharing a name.
- A Cleric may also learn Mending Rain and Dawn Ray, a Druid Wild Bloom. Court wizards and shamans now and then carry one of the new scrolls, never a forbidden one. The scrolls are in the Mage's and Sorcerer's class tags (Cleric's and Druid's: theirs), the robes in the Sorcerer's.
- Three new hints.
- Scroll, skill and robe pictures, the robes' worn layers and the spirits' look (the vex's body tinted the element's colour) are placeholders from `tools/gen_seven_arts.py` until the models pass draws them.
- Built; not played.
