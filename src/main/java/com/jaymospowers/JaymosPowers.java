package com.jaymospowers;

import com.jaymospowers.core.PowerEvents;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.chrono.ChronoPower;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.wind.WindPower;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class JaymosPowers implements ModInitializer {
	public static final String MOD_ID = "jaymospowers";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		// Tinkers' things (tinkering/) come first: ours are made from them, and Fabric may load this mod before it
		com.jaymostinkering.JaymosTinkering.start();
		PowerEvents.register();
		// short retro cues for menus, lock-ons and power alerts
		com.jaymospowers.core.RetroSounds.init();
		// the nanite body, ported from Adam's Nanotech Body (MIT, licenses/nanotech-body)
		new com.jaymospowers.power.nanite.NaniteBody().onInitialize();
		com.jaymospowers.core.BlockCluster.register();
		// (the sling's use on a horse comes before Carry's, which would otherwise lift a horse a Gravity user can carry)
		com.jaymospowers.core.RoadAhead.init();
		com.jaymospowers.farland.FarLand.init();
		com.jaymospowers.past.PastDays.init();
		com.jaymospowers.core.Sling.init();
		com.jaymospowers.core.Carry.init();
		// (Andy, 2026-12-13) a small animal hung by the tail: a click shakes loose what it holds, a hold kills it
		com.jaymospowers.core.TailHold.init();
		// grab and take down (or throw) a standing mob by hand: sneak + hold use, empty hands
		com.jaymospowers.core.Wrestle.init();
		// (Andy, 2026-11-20) the body menu: what can be done to someone downed or tied (Andy's picks, 2026-12-13: the interact key opens it)
		com.jaymospowers.core.BodyMenu.init();
		com.jaymospowers.core.InteractShare.init();
		// (Andy, 2026-12-27) drinking from the dead's wounds, and eating what's cut off them
		com.jaymospowers.core.FeedOnDead.init();
		com.jaymospowers.core.Perch.init();
		// (Andy, 2026-12-16) tendril, Octo arm and nanite leg users hoisted up off the ground on them (Kitchen's get-up asks)
		com.jaymospowers.core.limbs.LimbLift.init();
		// (Visceral track 8) the ops-only reader of how mobs and weapons are read, and its overrides file
		com.jaymospowers.core.reader.GoreReader.init();
		com.jaymospowers.core.Kneel.init();
		com.jaymospowers.core.Crawl.init();
		// (0.18.57) Sneak + the wheel steps through the stances
		com.jaymospowers.core.Stance.init();
		com.jaymospowers.core.Ledge.init();
		// a stretching arm (nanite long punch, Verdant stretch, Rubber-folk) pulling you up a ledge
		com.jaymospowers.core.LedgePull.init();
		com.jaymospowers.core.ProneHaul.init();
		com.jaymospowers.core.PowerRoads.init();
		// (0.14.3) freerunning, Kingdoms' Stealth tree's second page
		com.jaymospowers.freerun.Freerun.init();
		// (ParCool track B part 2) traceur gloves and boots: gloves guard the hands on a wall slide,
		// boots soften landings and help the parkour moves (#1118)
		com.jaymospowers.freerun.gear.TraceurGloves.init();
		com.jaymospowers.freerun.gear.TraceurBoots.init();
		// (ParCool track B) long jump, charge jump, trick jump, safety tap, sky dive, fast swim, hiding in leaves or hay
		com.jaymospowers.freerun.moves.RunMoves.init();
		// NPCs climb as players do: two-block pull-ups and over fences
		com.jaymospowers.freerun.moves.NpcClimb.init();
		com.jaymospowers.water.Dives.init();
		com.jaymospowers.water.Currents.init();
		com.jaymospowers.water.RiverIce.init();
		com.jaymospowers.water.Floods.init();
		// (Solar day plan T6) the sea really rising and falling, behind /tides on (off by default)
		com.jaymospowers.water.SeaTides.init();
		// (0.15.5) feathers (stamina) and the dodge, in place of Combat Roll
		com.jaymospowers.stamina.Feathers.init();
		// (pb-jump) a second jump in the air for every power
		com.jaymospowers.core.jump.PowerJump.init();
		// the Divine-born's feather sense, Alight and hover (after the dodge: a dodge misses first)
		com.jaymospowers.divine.DivineSense.init();
		// (pb-shell, pb-ward) the Divine-born's golden shell and healing ward
		com.jaymospowers.divine.DivineShell.init();
		// (pb-darkcorrupt) hits, kills and full darkness feed a corruption meter that has begun
		com.jaymospowers.core.DarkFeed.init();
		// (Andy's pick D1) Kingdoms' Karma pushes the meter too, short of the top
		com.jaymospowers.core.KarmaFeed.init();
		com.jaymospowers.divine.DivineWard.init();
		com.jaymospowers.core.Meditate.init();
		com.jaymospowers.core.Sitting.init();
		// (Andy's Within picks) the Within: a realm of your own, gone into from meditation
		com.jaymospowers.core.within.Within.init();
		com.jaymospowers.core.FreefallDive.init();
		com.jaymospowers.core.Emotes.init();
		com.jaymospowers.core.Expressions.init();
		com.jaymospowers.core.StrangerGift.register();
		// (0.19.29) training gear and the Mastery ranks
		com.jaymospowers.core.Training.init();
		com.jaymospowers.core.Rested.init();
		com.jaymospowers.core.Mastery.init();
		// (2026-12-17) /unlockall, for testing without op
		com.jaymospowers.core.TestUnlocks.init();
		com.jaymospowers.core.SwallowedPower.init();
		com.jaymospowers.core.FlightRoll.init();
		com.jaymospowers.core.LockOn.init();
		// locked on, a swing hits only the locked foe (flails and the chain axe aside)
		// (0.17.67) the guard and the parry, for everyone
		// (the Within) moves learnt by seeing them land and stopping them
		// (Hellish Quart picks) the step blows, the feint step and the close blows inside arm's length
		com.jaymospowers.core.wounds.WoundHold.init();
		com.jaymospowers.core.wounds.TearRag.init();
		// (0.20.3) a weapon banged on a raised shield: hostiles come, animals bolt
		// a shove for everyone, and each kind of weapon's small on-hit effect
		com.jaymospowers.core.wounds.DownedFight.init();
		// switching weapons keeps the string; Darktide's and Arsenal's jump cancel
		// the Flourish meter and the taunt (on the ] wheel)
		// Fiery Combat's short melee clashes replace the older player-only blade lock.
		com.jaymospowers.core.wounds.WoundFeathers.init();
		// (Hellish Quart picks) the beat, the hand check, the leg slip, the leap-back thrust and afterblows
		com.jaymospowers.tinkering.WeaponProcs.init();
		// sparks off meeting steel, shards off wooden shields, and the shields that break
		// sparks off a blow, a strike or an arrow that lands on metal armour, a metal body or a metal block
		// hit and break sounds by what a body is made of: bone, metal, slime, flesh
		// blades keep an edge: dulled by use, put right at a grindstone
		// silver blades sear the dead, the moon-cursed and the other monsters: more harm, a short stun, a hot cut
		// hot blades (Fire Aspect, or fresh from a fire) cauterise as they cut and leave a seared cut
		// every magic effect's type: beam, blast, ring, orb, sigil, mote, miasma
		com.jaymospowers.core.fx.MagicFx.init();
		com.jaymospowers.core.fx.LandingFx.init();
		com.jaymospowers.core.SafeFall.init();
		com.jaymospowers.core.HeldAloft.init();
		// (Andy's accessibility pick i5) whoever has drawn on you shows on your screen's edge
		// (0.21.22, Rivals patch 8) the hit streak's quick kill, and vaulting a shield
		// (2026-12-25) the old fight came out to be rebuilt from the ground up; what stays: combat mode, the fist gear and the
		// Crushing enchantment, the netherite shield
		com.jaymospowers.fight.FightMode.init();
		// putting your weapon away calms those who can be; who holds the guard key, for Kingdoms' spirits
		com.jaymospowers.fight.StandDown.init();
		com.jaymospowers.fight.GuardKey.init();
		com.jaymospowers.gear.Greatsword.init();
		com.jaymospowers.fight.Swing.init();
		com.jaymospowers.fight.GrabPick.init();
		com.jaymospowers.fight.FrontKick.init();
		// (after the swings: a perfect dodge is settled once the tick's blades have swept)
		com.jaymospowers.fight.Dodge.init();
		com.jaymospowers.fight.Dodge.onDodge((player, way) -> com.jaymospowers.compat.KingdomsCompat.call("SorcererElements", "dodged",
			new Class<?>[] {net.minecraft.server.level.ServerPlayer.class}, null, player));
		com.jaymospowers.core.Lessons.init();
		com.jaymospowers.fight.AirFight.init();
		com.jaymospowers.boxing.BoxingKit.init();
		com.jaymospowers.gear.shield.NetheriteShield.init();
		// what a blow sounds like by what it hit (bone, metal, slime, flesh), and a limb breaking
		com.jaymospowers.core.wounds.WoundSounds.init();
		com.jaymospowers.core.damage.SilverSear.init();
		com.jaymospowers.core.damage.FireSear.init();
		com.jaymospowers.core.mobs.HuskBurrow.init();
		// (0.21.23, Rivals patch 9) Chrono's and Web's takedowns, and the streak Web's are paid from
		com.jaymospowers.combat.HitStreak.init();
		com.jaymospowers.combat.Flourish.init();
		com.jaymospowers.combat.MoveView.init();
		com.jaymospowers.combat.Takedowns.init();
		com.jaymospowers.core.HiddenArmor.init();
		// (0.20.68) armour wears fast, absorbs more, breaks without vanishing
		com.jaymospowers.core.ArmourWear.init();
		com.jaymospowers.core.Dismember.init();
		com.jaymospowers.core.UndeadLeaps.init();
		com.jaymospowers.core.wounds.Wounds.init();
		// fighting and running in armour wear the feathers down; run dry and the next blow knocks the weapon away
		// (after the wounds: the blow that starts adrenaline finds the hand already closed)
		com.jaymospowers.stamina.Exertion.init();
		com.jaymospowers.core.PackWeight.init();
		com.jaymospowers.core.mobs.BlightMobs.init();
		com.jaymospowers.core.Oddities.init();
		com.jaymospowers.core.OffhandLanterns.init();
		com.jaymospowers.core.Shakes.register();
		// blasts, falling trees and collapses heard far off
		com.jaymospowers.core.FarSounds.register();
		// a server tick of a second or more writes what the server was doing to the log ([stall])
		com.jaymospowers.core.StallWatch.register();
		com.jaymospowers.core.FunctionTimes.register();
		com.jaymospowers.core.HitReactions.register();
		com.jaymospowers.core.KillMoment.register();
		com.jaymospowers.core.GroundCracks.register();
		com.jaymospowers.core.UltimateFilm.register();
		com.jaymospowers.core.Soundscape.register();
		// (0.20.88) the "Jaymo's Powerpack" advancement tab
		com.jaymospowers.core.PackAdvancements.init();
		// (0.20.89) blunt and large arrow heads
		com.jaymospowers.tinkering.ranged.ArrowHeads.init();
		com.jaymospowers.core.BeamClash.init();
		com.jaymospowers.core.AirClash.init();
		com.jaymospowers.core.SpellBeam.init();
		com.jaymospowers.core.Lens.init();
		com.jaymospowers.core.DreamCall.init();
		// the ancestral dream, called by a spirit bloom
		com.jaymospowers.core.AncestralDream.init();
		com.jaymospowers.core.BeamScars.init();
		com.jaymospowers.core.BlowClash.init();
		com.jaymospowers.core.Impacts.init();
		// a hungry stomach growls, a thirsty throat swallows dry, and those near hear it
		com.jaymospowers.core.StomachSounds.init();
		com.jaymospowers.core.LeafSpiders.init();
		com.jaymospowers.core.LimbEaters.init();
		com.jaymospowers.core.PortalSpreadQuiet.init();
		com.jaymospowers.core.InfernoPreset.init();
		// Flowing Fluids' water moves only near players
		com.jaymospowers.compat.FlowingFluidsCompat.init();
		com.jaymospowers.core.TreeFire.init();
		// (0.15.143) giants (the Great Ape, a Behemoth...) reach as far as they've grown
		com.jaymospowers.core.GiantReach.init();
		// (0.17.3) gifted villagers: powers held by those who aren't players (who awakens is Kingdoms')
		com.jaymospowers.core.gifted.GiftedAI.init();
		// the fighter brain every powered NPC runs: flight, dashes, vanish dodge, guard and parry
		com.jaymospowers.core.brawl.Brawl.init();
		// each power registers itself (and its items, entities, packets) from its own package
		WindPower.init();
		ArsenalPower.init();
		WebPower.init();
		ChronoPower.init();
		GravityPower.init();
		com.jaymospowers.power.resonance.ResonancePower.init();
		com.jaymospowers.power.darktide.DarktidePower.init();
		com.jaymospowers.power.xenoform.XenoformPower.init();
		com.jaymospowers.power.zfighter.ZFighterPower.init();
		com.jaymospowers.power.smoke.SmokePower.init();
		// (Awakening picks) the Reactor Heart, the Blinker and the Lawgiver are folded into other kits: their old holders are moved over
		com.jaymospowers.core.RetiredPowers.init();
		// (Awakening picks) each power's ladder of trials
		com.jaymospowers.core.trials.PowerTrials.init();
		// (Awakening picks) trading powers through the Bonding Earrings
		com.jaymospowers.core.PowerTrade.init();
		// (Awakening picks) the relic belt, and boneiron bonded to bone
		com.jaymospowers.relics.Relics.init();
		com.jaymospowers.bonebond.Boneiron.init();
		// (Awakening picks) who did what when a boss falls, and the threat tracker sold on the Lookout
		com.jaymospowers.core.BossShare.init();
		com.jaymospowers.core.StaleTags.init();
		com.jaymospowers.tracker.ThreatTracker.init();
		// Blindness, the condition (lost eyes), and the Unseeing
		com.jaymospowers.power.blindness.Blind.init();
		// Elemental Corruption: the gods of the elements answer a corrupted elemental user's murders (each element registers its part)
		com.jaymospowers.elemental.ElementalCorruption.init();
		// (0.14.0) Cryokinesis, the ice power
		com.jaymospowers.power.cryo.CryoPower.init();
		// fire users: the fight gauge, soak and return, the fire kit's gaps
		com.jaymospowers.power.ember.RunningHot.init();
		com.jaymospowers.power.ember.EmberSoak.init();
		// (pb-firecrash, pb-cook) the Emberborn's rise and crash, and cooking in the hands
		com.jaymospowers.power.ember.EmberCrash.init();
		com.jaymospowers.power.ember.EmberCook.init();
		com.jaymospowers.power.ember.FireKit.init();
		// the storm of fire: Kingdoms' Rain of Fire (through its share) and the Emberborn's Cinderfall
		com.jaymospowers.power.ember.Cinderfall.init();
		// weapons from the Stone Age to the pirates (after Age of Weapons), not a power
		com.jaymospowers.armory.Armory.init();
		// Soulslike Weaponry's arms, armour and spoils (its bosses and places are Kingdoms')
		com.jaymospowers.soulslike.Soulslike.init();
		com.jaymospowers.armory.hunters.HuntersGear.init();
		com.jaymospowers.armory.TaczGuns.init();
		com.jaymospowers.armory.LeadShot.init();
		com.jaymospowers.armory.TaczFlintlocks.init();
		com.jaymospowers.armory.RetiredGear.init();
		com.jaymospowers.core.ImmersiveArmorsRules.init();
		com.jaymospowers.armory.GunLasers.init();
		com.jaymospowers.armory.FlintlockDraw.init();
		com.jaymospowers.armory.FlintlockString.init();
		com.jaymospowers.armory.DualFlintlocks.init();
		com.jaymospowers.armory.TwinGuns.init();
		com.jaymospowers.armory.BodyWeapons.init();
		com.jaymospowers.armory.WeaponWheel.init();
		com.jaymospowers.armory.Toolbelt.init();
		com.jaymospowers.armory.GunBlast.init();
		// (0.21.53) realistic fishing: a bite hooks a live fish and the player reels it in tug-of-war style
		com.jaymospowers.breeding.Breeding.init();
		com.jaymospowers.fishing.FishingReal.init();
		com.jaymospowers.fishing.FishRun.init(); // (Track A) the rod's drag and fish runs
		com.jaymospowers.tinkering.Tinkering.init();
		// what the dragons leave: dragon bone (a Tinkering material a breath), dragon hide and its shield
		com.jaymospowers.tinkering.GreatParts.init();
		// fighting without a power: anyone's four moves, falling attacks, air combos, the chain axe; and the hidden fight meter
		com.jaymospowers.mortal.Mortal.init();
		com.jaymospowers.core.Brink.init();
		com.jaymospowers.core.StationHints.init();
		// (0.21.29) GregTech's hand route: hammer raw ore into crushed ore, wash it in a cauldron or running water
		com.jaymospowers.tinkering.ore.OreWashing.init();
		// (0.16.3) loose rocks and flint on the ground, and RLCraft's start: knapped flint, plant string, no crafted planks
		com.jaymospowers.ground.GroundRocks.init();
		com.jaymospowers.ground.BigVeins.init();
		com.jaymospowers.ground.BedrockSheet.init();
		// ores in andesite, diorite, granite and tuff, big coal veins, Nether gold and quartz veins
		com.jaymospowers.stoneores.StoneOres.init();
		// an empty bottle takes a bottle of cloud out of the cloud and sky; the bottle lays a short-lived puff
		com.jaymospowers.cloudbottle.CloudBottle.init();
		// the Verdant World's strange growth: mycotic and pulse forests, the stone garden
		com.jaymospowers.eden.Eden.init();
		// Amber Age's dinosaurs, living in the Verdant World's countries
		com.jaymospowers.dino.Dino.init();
		com.jaymospowers.ground.Panning.init();
		com.jaymospowers.rough.SleepingBag.init();
		com.jaymospowers.rough.ParagliderItem.init();
		com.jaymospowers.rough.Hammock.init();
		com.jaymospowers.rough.HotAirBalloon.init();
		// Andy's TFC Hardrock picks: tamed dogs learn skills
		com.jaymospowers.dogs.Dogs.init();
		// how bad you smell (Kingdoms' mob senses read it)
		com.jaymospowers.core.wet.Smell.init();
		// (0.21.53) sticks on the ground so starting out doesn't need a tree
		com.jaymospowers.ground.GroundSticks.init();
		// (0.20.89) seamed stone and rocky dirt round ore veins
		com.jaymospowers.ground.OreTells.init();
		// sulphur and saltpetre: ores, loose crust, and the true black powder
		com.jaymospowers.ground.PowderMinerals.init();
		com.jaymospowers.ground.FirstTools.init();
		com.jaymospowers.ground.Kindling.init();
		// flint struck on iron lights as flint and steel did (which has no recipe now and is in no loot)
		com.jaymospowers.ground.FlintAndIron.init();
		// the chopping block: logs stood on it split into planks under an axe
		com.jaymospowers.ground.Chopping.init();
		// Andy's GT New Horizons picks, patch 1: the Stone Age recipes (the sieve, the mortar's grinds, brick forms, clay buckets, glass)
		com.jaymospowers.ground.StoneAge.init();
		// Andy's GT New Horizons picks, patch 7: mixed veins and their tiny dusts, small ores, the dowsing rod
		com.jaymospowers.ground.Ores.init();
		// Andy's GT New Horizons picks, patch 4: the coke oven, creosote, the charcoal pit and the brick blast furnace
		com.jaymospowers.tinkering.coke.CokeAndSteel.init();
		// Andy's GT New Horizons picks, patch 5: the forge's dangers (hot walls, rain on the fire, cracked bricks, hot to hold)
		com.jaymospowers.tinkering.dangers.ForgeDangers.init();
		// (0.21.29) punching a log drives splinters into the hand
		com.jaymospowers.ground.Splinters.init();
		com.jaymospowers.core.collide.Collisions.init();
		// non-lethal blunt knockouts and sleep Z particle
		com.jaymospowers.core.wounds.Knockout.init();
		// (0.17.14) players throw rocks, as Kingdoms' poor guards and barbarians do
		com.jaymospowers.ground.ThrownRocks.init();
		// (0.18.55) far worlds restart the stone age: veiled ore, first metals, the field anvil, the patrol's skip writ
		com.jaymospowers.power.zfighter.farworld.FarWorlds.init();
		// sneak + use a rock to knap a stone head on a 3x3 grid
		com.jaymospowers.ground.knapping.Knapping.init();
		// a stick with a rock or flint in the off hand whittles two crude lockpicks on a 3x3 grid
		com.jaymospowers.ground.whittling.Whittling.init();
		// the fletching table opens a station: iron and steel arrows, Tinkers arrows, lingering arrows
		com.jaymospowers.tinkering.fletching.Fletching.init();
		// Enchanting System Overhaul (MIT) ported: learn from books, pay items at the table
		com.jaymospowers.enchanting.Enchanting.init();
		com.jaymospowers.alchemy.Alchemy.init();
		// (0.11.66) costumes: design and sew them at the Costume Table
		com.jaymospowers.costume.Costume.init();
		// (0.11.82) the Rig: an AI armour suit, salvaged and forged
		com.jaymospowers.rig.Rig.init();
		// brass implants (Dege's picks, 2026-12-13): six slots, five parts, fitted at the fitting chair, in a bed or on the downed
		com.jaymospowers.implant.Implants.init();
		// (0.11.89) the Backpack: worn on the back, set down on the ground, torn apart only by strong blasts
		com.jaymospowers.backpack.Backpack.init();
		// (0.17.184) Baubles-style accessory slots (amulet, two rings, belt, head, body, charm) and seven baubles to wear
		com.jaymospowers.baubles.Baubles.init();
		// a Totem of Undying works worn in the charm slot; now and then a villager or illager carries one
		com.jaymospowers.baubles.WornTotems.init();
		// arrowheads and fitted arrows, the belt of throwables, shield moves
		com.jaymospowers.gear.GearPicks.init();
		// (Clouds and Bits patch 6) pick your arrow by scrolling while drawing; keep some XP on death
		com.jaymospowers.fighting.ArrowPick.init();
		com.jaymospowers.fighting.KeepXp.init();
		// (0.17.188) Friends & Foes' totems work from the charm slot
		com.jaymospowers.compat.FriendsAndFoesCompat.init();
		com.jaymospowers.compat.ChunkyCompat.init();
		// Alex's Mobs' Animal Dictionary isn't handed out on first join
		com.jaymospowers.compat.AlexsMobsCompat.init();
		// (RPG Series) Spell Engine's spell books, scrolls and quivers work worn in bauble slots
		com.jaymospowers.compat.SpellEngineCompat.init();
		// Butterfingers is the future survivors': out of every creative tab (and JEI), faction-only recipes dropped
		com.jaymospowers.compat.ButterfingersFuture.init();
		// (0.20.30) One Dimension's default stack: the Aether over the Overworld over the Nether (compat.Stacked)
		com.jaymospowers.compat.OneDimensionDefaults.init();
		// Ember's Atlas is the map: its minimap only in creative or with the brass eyepiece (its rules file, compat.EmbersAtlasRules)
		com.jaymospowers.compat.EmbersAtlasRules.init();
		// each joining player is told which world this is (seed and when it was made), so their map starts afresh on a new one
		com.jaymospowers.compat.WorldStamp.init();
		// (0.20.51) Subtle Effects' bone sprites on hurt skeletons off; our splinters instead
		com.jaymospowers.compat.SubtleEffectsCompat.init();
		// (0.20.104) Homesteads' workstation advancements only for placing the workstation (not any block)
		com.jaymospowers.compat.HomesteadsCompat.init();
		// (0.15.58) the Aether's blocks and items (its dimension and the way in are Wind's, power/wind/aether)
		com.jaymospowers.aether.Aether.init();
		// (Evenfall patch 2) falling in the sky's bands eases into a slow drift with no fall damage
		com.jaymospowers.aether.cloudsea.SkyDrift.init();
		// Evenfall: Halcyon, the oldest whale, and Malgrin on her back
		com.jaymospowers.aether.halcyon.HalcyonRegistry.init();
		// Alex's Caves: its Magnetic Caves in the Aether's magnetic stone (needs the Aether's blocks)
		com.jaymospowers.compat.AlexsCavesCompat.init();
		// our own fight (combat mode, the string, dashes, stuns): no blows for someone downed, carried, fainting, tied or crippled
		// (0.19.87) jewellery: the lapidary wheel, the jeweller's bench, forged frames and gem baubles
		com.jaymospowers.jewellery.Jewellery.init();
		// (0.17.115) the 26.4 snapshots' ice: Freezing and its potion, ice balls, the Frostbite, icicles and the ice blocks
		com.jaymospowers.frost.Frost.init();
		// the Ice Caves: the cave biome under the cold lands, its crevasses and large icicles
		com.jaymospowers.frost.IceCaves.init();
		// the tundra's blocks and plants, and the glow lichen that eats rock
		com.jaymospowers.tundra.Tundra.init();
		com.jaymospowers.tundra.world.TundraWorld.init();
		// (0.17.116) snow-style layer blocks of every wooden and stone block, cut with the saw or at the stonecutter
		com.jaymospowers.layers.Layers.init();
		// vertical slabs and quarter steps of the same blocks, and slabs of two kinds sharing a block
		com.jaymospowers.buildblocks.BuildBlocks.init();
		com.jaymospowers.buildblocks.TrapdoorUse.init();
		// (0.18.115) young for spiders, parrots and our wild beasts, whales and sky creatures
		com.jaymospowers.young.Younglings.init();
		// (0.18.118) weapons stuck in bodies: zombies rising with one, thrown daggers, a finisher's blade left in
		com.jaymospowers.armory.Lodged.init();
		com.jaymospowers.armory.Splats.init();
		// Kitchen's ragdolls (a crash, a blast...) leave alone anyone a power has hold of
		// (0.19.63) armour gets dirty and washes clean; wet weather's puddles and underwater light (client/wet)
		com.jaymospowers.core.wet.WetParticles.init();
		com.jaymospowers.core.air.AirParticles.init();
		com.jaymospowers.bits.FireLooks.init();
		com.jaymospowers.core.wet.ArmourGrime.init();
		com.jaymospowers.core.wet.Charred.init();
		// wet and soaked, rust on metal armour, scrubbing with a straw wisp or sand
		com.jaymospowers.core.wet.Wet.init();
		// where rain puddles lie (drawn by client/wet/PuddlesClient), and lightning running through them
		com.jaymospowers.core.wet.Puddles.init();
		com.jaymospowers.core.wet.Rust.init();
		com.jaymospowers.core.wet.RustingIron.init();
		// holes worn into armour by hard blows (core/ArmourHoles), wiped by a repair
		com.jaymospowers.core.ArmourHoles.init();
		com.jaymospowers.core.wet.ArmourOil.init();
		com.jaymospowers.core.wet.Scrubbing.init();
		com.jaymospowers.moving.PullRiders.init();
		com.jaymospowers.moving.PetSafe.init();
		com.jaymospowers.power.web.KitchenCompat.registerRagdollVetoes();
		com.jaymospowers.power.web.KitchenCompat.registerRagdollHolds();
		com.jaymospowers.power.web.KitchenCompat.registerCorpseBlood();
		com.jaymospowers.core.blood.CorpseArteries.register();
		com.jaymospowers.power.web.KitchenCompat.registerBrawn();
		com.jaymospowers.power.web.KitchenCompat.registerFooting();
		com.jaymospowers.power.web.KitchenCompat.registerTemperate();
		com.jaymospowers.power.web.KitchenCompat.registerNoCorpseZone();
		com.jaymospowers.core.wounds.HeartCrystals.register();
		// progress bars drawn like the execution bars, not as text on the action bar
		com.jaymospowers.core.HudBar.register();
		// Shift+T shares the hovered item in chat; soul fire burns blue (bits.SoulBurn)
		com.jaymospowers.bits.ItemShare.register();
		// Ctrl + right-click pulls wool, cobblestone, leather... apart into their parts
		com.jaymospowers.bits.PullApart.register();
		// sneak + use picks a lantern straight up (bits.LanternPickup)
		// ground that powers tear out comes back (terrain return)
		com.jaymospowers.core.TerrainReturn.init();
		// how the god-tier ultimates first come to someone: nearly dead, in a fight, with a world falling
		com.jaymospowers.core.GodTier.init();
		com.jaymospowers.core.CutStorm.init();
		com.jaymospowers.core.EarthDrill.init();
		// a meteor's crater keeps burning on smouldering ground (BurningGround)
		com.jaymospowers.core.SmoulderingGroundBlock.init();
		// umbrellas, parasols and the umbrella stand
		com.jaymospowers.umbrella.Umbrellas.init();
		com.jaymospowers.mutation.TwoHeads.register();
		registerAttachments();
	}

	/**
	 * Attachment types register when their class first loads, which on a dedicated server can be long after the client
	 * has told the server which synced attachments it knows: any it hadn't loaded yet were never sent (no ascension,
	 * mastery or modes on the client). Loading every class that declares one at startup registers them all, both sides.
	 */
	private static void registerAttachments() {
		String[] holders = {
			"core.finisher.scene.Stage", "breeding.Breeding", "past.PastVisits", "past.PastLuggage", "past.Cases", "past.CaseRoom", "past.Guttering", "gear.LastShot", "power.zfighter.farwatch.FarwatchRecovers", "power.zfighter.farwatch.hold.HoldCrowd", "power.zfighter.farwatch.hold.HoldDesks", "power.zfighter.farwatch.hold.HoldFile", "power.zfighter.farwatch.hold.HoldHearing", "power.zfighter.farwatch.hold.HoldRooms",
			"boxing.Wrists", "combat.Flourish", "power.arsenal.ArsenalFarMoves", "power.arsenal.ArsenalCloseMoves", "power.darktide.DarktideStillness", "fight.FightMode", "fight.StandDown", "fight.ReflexBlock", "fight.GrabPick", "fight.Seize", "fight.SpecialCut", "fight.Hampered", "fight.Dodge", "fight.AirFight", "core.FreefallDive", "mortal.gravitas.GravitasKit", "mortal.gravitas.ChargedPunch", "mortal.gravitas.Pursuit", "mortal.gravitas.Hands", "mortal.gravitas.NeckGrab", "core.wounds.LastHold", "core.wounds.BrittleArrows", "mutation.ConjoinedTwins", "mutation.TwoHeads", "fishing.LureDepth", "fishing.SalmonRun", "fishing.life.FedSpots", "water.SeaTides",
			"implant.ImplantMoves", "core.OneHolder", "core.PickupChoice", "costume.MaskMotion", "core.TerrainReturn", "core.LastAnswer", "core.GodTier", "core.FeedOnDead",
			"core.Affinity", "divine.DivineSense", "dogs.Dogs", "core.wet.Smell", "core.wet.Charred", "compat.HomesteadsCompat", "core.BeamClash", "core.BlockCluster", "core.Callings", "core.Carry", "core.TailHold", "core.PackWeight", "core.Sling", "core.CarryBlock", "core.Perch", "core.Crawl", "core.Dismember", "core.Vaporize", "core.HangingLimbs", "core.Prosthetics", "core.FlightRoll", "core.Fate", "core.HiddenArmor", "core.Ledge", "core.ProneHaul", "core.LockOn", "core.Mastery", "core.Rested", "core.TestUnlocks", "core.Meditate", "core.within.Within", "fight.Strings", "core.Emotes", "core.Expressions", "core.StrangerGift", "core.Roads", "core.Powers", "core.Stance", "core.SwallowedPower", "core.wounds.Wounds", "core.MobHurtStances", "core.wounds.Downed", "core.wounds.Knockout", "core.wounds.Stubborn", "core.wounds.DownedLie", "core.wounds.DownedFight", "core.wounds.DownedStruggle", "core.wounds.BleedComa", "core.wounds.Mortality", "core.wounds.Straps", "core.wounds.Revival", "core.wounds.Limbo", "core.wounds.OutOfBody", "core.wounds.Karma", "core.wounds.Afflictions", "core.wounds.Scars", "core.wounds.DeathToll", "core.wounds.Breaks", "core.wounds.ToughBones", "core.wounds.Adrenaline", "core.wounds.Fainting", "core.wounds.Exhaustion", "core.wounds.SpinDizzy", "core.wounds.Bleeding", "core.wounds.WoundHold", "core.wounds.Treatment", "core.wounds.WoundMarks", "core.wounds.Pain", "core.wounds.SelfRevive", "core.wounds.Battered", "core.wounds.Tripped", "core.wounds.LegFell", "core.wounds.Tending", "core.wounds.HeartCrystals", "core.blood.Bloodied", "core.blood.CorpseArteries", "core.wet.ArmourGrime", "core.wet.Wet", "core.blood.BleedOut", "core.gifted.Gifted", "core.gifted.GiftedCostume", "core.mobs.BlightMobs", "armory.Twinblade", "armory.TwinBatons",
												"power.arsenal.ArsenalArmory", "power.arsenal.GlassGauntlet", "power.arsenal.ArsenalAnywhere", "power.arsenal.ArsenalPower", "power.arsenal.ArsenalReach", "power.arsenal.ArsenalRelics",
			"power.arsenal.ArsenalStash", "power.arsenal.ArsenalPocket", "power.arsenal.ArsenalEmber", "power.arsenal.HundredBlades", "power.arsenal.HeavensArmoury", "power.arsenal.ArsenalGates", "power.arsenal.ArsenalVoid",
			"power.arsenal.ArsenalFlintlock", "power.arsenal.ArsenalDamocles", "power.arsenal.ArsenalCannons", "power.arsenal.ArsenalWing", "power.arsenal.ArsenalWingMoves", "power.arsenal.ArsenalGift", "power.arsenal.ArsenalStorm", "power.arsenal.ArsenalRide", "power.arsenal.ArsenalChains", "power.arsenal.ArsenalPlaces", "power.arsenal.ArsenalStanding", "power.arsenal.ArsenalLeaning", "power.arsenal.ArsenalGuard", "power.arsenal.ArsenalRack", "power.arsenal.ArsenalFar", "power.arsenal.ArsenalFootwork",
			"power.chrono.ChronoEchoes", "power.chrono.ChronoDirectives", "power.chrono.ChronoSpeed", "power.chrono.ChronoGears", "power.chrono.ChronoPhase", "power.chrono.ChronoSlowTime", "power.chrono.ChronoSkip", "power.chrono.ChronoMeters", "power.chrono.ChronoMomentum", "power.chrono.ChronoTunnel", "power.chrono.SpeedPrism","power.chrono.ChronoMemory", "power.chrono.ChronoFlow", "power.chrono.ChronoWindDay", "power.chrono.future.Future", "power.chrono.future.FutureGuns", "power.chrono.future.FutureRuins", "power.chrono.future.FutureOmenPilots", "power.chrono.future.FutureSurvivors", "power.chrono.future.FutureHoldouts", "power.chrono.future.MawHoldouts", "power.chrono.future.MawWalker", "power.chrono.future.TinkererWorkshop", "power.chrono.future.FutureHives", "power.chrono.future.FutureCrews", "power.chrono.future.FutureRoofs", "power.chrono.future.FrostDens", "power.chrono.future.FutureFlashlights", "power.chrono.future.FutureCampLife", "power.chrono.future.FutureWakeups", "power.chrono.future.FutureStrangers", "power.chrono.ChronoRoad", "core.PowerRoads", "power.wind.WindKick",
			"power.gravity.GravityPower", "power.gravity.GravityDyingStar", "power.gravity.GravityStonewings", "power.cryo.CryoStillwinter", "core.CutStorm", "core.EarthDrill", "power.wind.WindWholeSky", "power.smoke.SmokeCinderwing", "power.zfighter.divine.EightfoldGate", "power.zfighter.ZFighterTwinSuns", "power.gravity.GravityRocks", "power.gravity.GravityRockOrders", "power.gravity.GravityForward", "power.gravity.GravityFallKick", "power.gravity.GravityWalk", "power.gravity.GravityOverturn",
			"power.web.WebAscension", "power.web.WebSenseCue", "power.web.CraterSpider", "power.web.WebCounter", "power.web.WebMorph", "power.web.WebBehemoth", "power.web.WebInhabit", "power.web.WebHive", "power.web.WebHiveBoss", "power.web.ReefWorld", "power.web.Taken", "power.web.reef.ReefHunger", "power.web.ReefKing", "power.web.BlackShell", "power.web.ShellNights", "power.web.ShellThings", "power.web.ShellSpire", "power.web.ShellShadow", "power.web.ShellNest", "power.web.WhiteCapsule", "power.web.PaleHound", "power.web.StarHost", "power.web.HollowSapling", "power.web.ShellTomb", "power.web.ShellNether", "power.web.KingSeized", "power.web.Unburied", "power.web.BestDay", "power.web.InsideBlack", "power.web.BlackDead", "power.web.ReefCrown", "power.zfighter.dimmet.Dimmet", "power.web.WebSlam", "power.web.WebBrute", "power.web.WebBridges", "power.web.WebSeals", "power.web.SpiderBite", "power.web.WebSymbioteTrace", "power.web.WebLineRide", "power.web.WebPower", "power.web.WebSymbiote", "power.web.WebSymbioteHunger", "power.web.WebSymbioteBond", "power.web.WebSymbioteCushion", "power.web.WebSymbioteMend", "power.web.WebTendrils", "power.web.WebHeldGrab", "power.web.WebStilts", "power.web.WebFury", "power.web.WebLatch", "power.web.WebPuddle", "power.web.WebWallRun", "power.web.WebParkour", "power.web.WebStrength", "power.web.WebDarkSense", "power.web.WebShield", "power.web.WebShooters", "power.web.WebSymbioteStrains", "power.web.WebSymbioteCollect", "power.web.WebSymbioteBody",
			"power.web.WebSymbioteMind", "power.web.WebSymbioteMemory", "power.web.WebStamina", "power.web.WebSymbioteSettings", "power.web.WebSkim", "power.web.WebSymbioteWings", "power.web.WebSymbioteSteed", "power.web.WebNanoGear", "power.web.WebSymbioteArm", "power.web.WebSymbioteMolt", "power.web.WebSymbioteBloom",
			"power.web.WebGrudges", "power.web.WebMeeting", "power.web.Webbed", "power.web.WebDown", "power.web.WebHanging", "power.web.WebMuzzle", "power.web.SuitFinishers", "power.web.WebWheel",
			"power.wind.WindModes", "power.wind.WindElectro", "power.wind.WindPower", "power.wind.StormRecall", "power.wind.StormRoad", "power.wind.SorasStone", "power.wind.SorasLineage", "power.wind.WindStorm", "power.wind.WindTempest",
			"power.wind.WindCyclone", "power.wind.WindJet", "power.wind.WindSpirit", "power.wind.aether.WindAether",
			"power.resonance.ResonancePower", "power.resonance.ResonanceHush", "power.resonance.ResonanceSight",
			"power.darktide.DarktideState", "power.darktide.DarktideSouls",
			"power.xenoform.TailSweep", "power.xenoform.HowlNose", "power.xenoform.LurkBlend",
			"power.xenoform.XenoformState", "power.xenoform.XenoBands", "power.xenoform.StarReaders", "power.xenoform.BandUpgrades", "power.xenoform.BandForge", "power.xenoform.RivalHunter", "power.xenoform.BandStyle", "power.xenoform.nadir.NadirRules", "power.xenoform.nadir.NadirStash",
			"power.xenoform.forms.BulwarkFury",
			"power.xenoform.forms.FuseStore",
			"power.ember.RunningHot", "power.ember.EmberSoak", "power.smoke.SmokeBanish",
			"power.xenoform.XenoMinds",
			"power.nanite.form.NanoAttachments", "power.nanite.form.PunchRules", "power.nanite.server.NanoNpcs", "core.LedgePull", "power.nanite.tock.TockMind", "power.nanite.form.NanoOpening", "power.nanite.form.BackLegs", "power.nanite.server.BackLegsServer", "power.nanite.form.Minerals", "power.nanite.form.HeldRules", "power.nanite.chamber.NaniteChamber", "power.nanite.chamber.LentSuit", "power.nanite.TockGift", "power.nanite.mob.NaniteMobs", "power.nanite.mob.NaniteMobTricks", "power.nanite.mob.NaniteAbilities", "power.nanite.wild.WildNanites", "power.nanite.wild.NaniteCold", "power.nanite.nest.NaniteNest", "power.nanite.unbound.Unbound", "power.nanite.pickup.Belongings", "power.zfighter.TinkererTock", "power.zfighter.ZFighterPower", "power.zfighter.ZFighterTraining", "power.zfighter.ZFighterGrowth", "power.zfighter.ZFighterLineage", "power.zfighter.ApeRage", "power.zfighter.ApeSmash", "power.zfighter.ApeGrab", "power.zfighter.ApeMoves", "power.zfighter.VillagerApe", "power.zfighter.UndeadBlood", "power.zfighter.UndeadGiant","power.zfighter.RaceMoves", "power.zfighter.FrostBeam", "power.zfighter.ZFighterGuard", "power.zfighter.ZFighterCombo", "power.zfighter.ZFighterStretchCombo", "power.zfighter.ZFighterDisc", "power.zfighter.ZFighterWaveBeam", "power.zfighter.ZFighterHands", "power.zfighter.ZFighterKiSense", "power.zfighter.ZFighterOverburn",
			"power.zfighter.ZFighterTeleport", "power.zfighter.ZFighterScan",
			"power.zfighter.ZFighterAerialCharge",
			"power.zfighter.ZFighterPatrolRelief", "power.zfighter.ZFighterBranchForms", "power.zfighter.ZFighterEgo", "power.zfighter.ZFighterAndroid", "power.zfighter.TinkererVisits", "power.zfighter.TinkererLabs", "power.zfighter.TinkererKeepsakes", "power.zfighter.ZFighterFrostForms",
			"power.zfighter.ZFighterSites", "power.zfighter.ZFighterFusion", "power.zfighter.ZFighterMasters", "power.zfighter.ZFighterRaids", "power.zfighter.ZFighterTournaments", "power.zfighter.ZFighterCorruption",
			"power.zfighter.ZFighterAura", "power.zfighter.ZFighterSlots", "power.zfighter.ZFighterKiWeapon","power.zfighter.ZFighterGrab", "power.zfighter.ZFighterStickyBind", "power.zfighter.ZFighterRiftMoves", "power.zfighter.ZFighterKiDrinkingBarrier",
			"power.zfighter.ZFighterFusionItems", "power.zfighter.ZFighterPartner", "power.zfighter.ZFighterFiveFusion", "power.zfighter.ZFighterMasterFusion", "power.zfighter.ZFighterFalseSuper", "power.zfighter.ZFighterGoldenApe", "power.zfighter.ZFighterGod", "power.zfighter.ZFighterGodRitual", "power.zfighter.ZFighterInstinct", "power.zfighter.ZFighterLegendary",
			"power.zfighter.ZFighterEarthlingRace", "power.zfighter.ZFighterVerdantMerge", "power.zfighter.ZFighterFrostReserve", "power.zfighter.ZFighterWarriorComeback", "power.zfighter.ZFighterSonicSway", "power.zfighter.ZFighterSelfDestruct", "power.zfighter.ZFighterCreator",
			"power.zfighter.ZFighterLookout", "power.zfighter.ZFighterChamberWorn", "power.zfighter.ZFighterStyles", "power.zfighter.ZFighterPotential", "power.zfighter.PatrolLaw", "power.zfighter.ZFighterWishExtras", "power.zfighter.ZFighterSagas", "power.zfighter.ZFighterMemory", "power.zfighter.ZFighterSideQuests", "power.zfighter.ZFighterJobs", "power.zfighter.ZFighterPupils", "power.zfighter.ZFighterTricks", "power.zfighter.ZFighterMasterWays", "power.zfighter.ZFighterBlessing", "power.zfighter.ZFighterOrbHunt", "power.zfighter.ZFighterPlanetBeats", "power.zfighter.ZFighterPatrolBeats", "power.zfighter.ZFighterSiegeBeats", "power.zfighter.ZFighterGapBeats", "power.zfighter.ZFighterTourneyBeats", "power.zfighter.ZFighterOtherWorldBeats", "power.zfighter.ZFighterTrialBeats", "power.zfighter.ZFighterEscorts", "power.zfighter.ZFighterAfterlife", "power.zfighter.ZFighterDemonRealm", "power.zfighter.ZFighterDemonThrone", "power.zfighter.ZFighterDemonBeats",
			"power.zfighter.pod.PodWrecks", "power.zfighter.pod.PodLog", "power.zfighter.pod.PodBeacons", "power.zfighter.pod.PodStardust", "power.zfighter.PodMarks", "power.zfighter.solmere.Solmere", "power.zfighter.perrito.Perrito", "power.zfighter.solmere.Solmeri", "power.zfighter.solmere.SolmereVisitors", "power.zfighter.solmere.SolmereDuel", "power.zfighter.solmere.SolmereTesters", "power.zfighter.solmere.SolmereScouts", "power.zfighter.solmere.SolmereWatch", "power.zfighter.solmere.SolmereThrone", "power.zfighter.solmere.SolmereLetter", "power.zfighter.solmere.SolmereHearing", "power.zfighter.solmere.SolmereCameDown", "power.zfighter.solmere.SolmereChild", "power.zfighter.solmere.SolmereCampaign", "power.zfighter.sky.Charts", "power.zfighter.parthenon.Parthenon", "power.zfighter.parthenon.GreyLand", "power.zfighter.parthenon.Roots", "power.zfighter.parthenon.Copies", "power.zfighter.parthenon.Inside", "power.zfighter.incursion.Falls", "power.zfighter.incursion.Clump", "power.zfighter.incursion.LostWorlds", "power.zfighter.incursion.Orchestrator", "power.zfighter.incursion.WorldPower", "power.zfighter.incursion.Aftermath", "power.zfighter.incursion.Landing", "power.zfighter.incursion.StarGun", "power.zfighter.incursion.Answer", "power.zfighter.incursion.Lifts", "power.zfighter.incursion.Comings", "power.zfighter.incursion.Pace", "power.zfighter.incursion.Parley", "power.zfighter.incursion.Unmarked", "power.zfighter.pangaea.PangaeaSwitch", "power.zfighter.pangaea.PangaeaHolds", "power.zfighter.farwatch.Farwatch", "power.zfighter.farwatch.OskarsWay", "power.zfighter.farwatch.FarwatchMeetings", "power.zfighter.wroth.Wroth", "power.zfighter.others.WorldDoors", "power.zfighter.wroth.WrothLand", "power.zfighter.wroth.WrothHolds", "power.zfighter.wroth.WrothLord", "power.zfighter.wroth.WrothBlood", "power.zfighter.wroth.WrothThings", "power.zfighter.wroth.WrothUrge", "power.zfighter.wroth.WrothTwin", "power.zfighter.wroth.WrothWorlds", "power.zfighter.wroth.WrothHunted", "power.zfighter.farwatch.FarwatchJoining", "power.zfighter.farwatch.FarwatchStation", "power.zfighter.farwatch.OldRock", "power.zfighter.farwatch.hold.Fold", "power.zfighter.farworld.FarWorlds", "power.zfighter.farworld.PatrolWrit", "power.zfighter.incursion.Survivor",
			"power.zfighter.ZFighterSpace", "power.zfighter.ZFighterPodTrip", "power.zfighter.ZFighterPatrol", "power.zfighter.ZFighterRaiders", "power.zfighter.ZFighterSpaceMissions", "power.zfighter.ZFighterAtlas", "power.zfighter.ZFighterStarts", "power.zfighter.ZFighterMoonStart", "power.zfighter.ZFighterVerdantStart", "power.zfighter.ZFighterRustfallStart", "power.zfighter.ZFighterDemonHome", "power.chrono.future.MawCrew", "power.blindness.BlindnessDevotion",
			"power.ember.EmberKindle", "power.ember.FlameAvatar", "power.ember.AvatarMoves", "power.ember.BurningSteed", "power.heritage.HeritageMoves",
			"elemental.ElementalCorruption", "power.cryo.CryoPower", "power.cryo.CryoSlide", "power.cryo.CryoBlizzard", "power.cryo.CryoMoves",
			"power.smoke.SmokePower", "power.smoke.SmokeDouble", "power.smoke.SmokeSmother", "power.smoke.SmokeJet", "power.smoke.SmokeVapour", "power.smoke.SmokeSight", "power.smoke.SmokeSmog", "power.smoke.SmokeAshStorm", "power.smoke.SmokeMoves",
			"enchanting.Enchanting", "costume.Costume", "freerun.Freerun", "freerun.CoreMotion", "freerun.FastRun", "freerun.Slide", "freerun.moves.RunMoves", "freerun.moves.NpcClimb", "freerun.moves.SkyDive", "freerun.moves.FastSwim", "freerun.moves.Hiding", "stamina.Feathers", "rig.RigWrecks", "rig.RigSentry", "rig.RigCall", "rig.RigSuitUp", "rig.RigFinish", "rig.RigMoves", "rig.RigOcto", "rig.RigOctoArms", "rig.RigImplant", "implant.Implants", "implant.GearFever", "rig.RigOctoWork", "rig.SteamHarness", "rig.RigOctoCable", "rig.RigHelm", "rig.RigSenses", "rig.RigHex", "rig.RigHeavy", "rig.RigArmory", "rig.RigStudy", "backpack.Backpack", "backpack.StrongRow", "baubles.Baubles", "baubles.WornSpyglass", "baubles.WornTotems", "baubles.Bonds", "baubles.rings.PowerRings", "baubles.rings.RingEffects", "wreaths.SigilWreaths", "wreaths.WreathRanks", "wreaths.WreathSuit", "wreaths.WreathBeam", "wreaths.WreathDeeds", "wreaths.WreathCalls", "wreaths.WreathKeepers", "baubles.Fairies", "young.Younglings", "armory.Lodged", "armory.Splats", "armory.Lash", "armory.FlintlockDraw", "armory.FlintlockString", "armory.BodyWeapons", "armory.NpcHolster", "armory.Toolbelt", "armory.GunBlast", "armory.Cyclebow", "armory.HammerSlam", "armory.KnifeGuard", "aether.structure.OutpostTracker", "aether.halcyon.HalcyonDirector", "aether.dungeon.RuinBoss", "fishing.FishingReal", "wreaths.WreathFlight", "foundrelics.FoundRelics",
			"water.Dives", "core.MagicMoves", "core.DreamCall", "core.AncestralDream", "core.RetiredPowers", "core.trials.PowerTrials", "bonebond.Boneiron",
			"bits.SoulBurn", "alchemy.picks.SkinDraughts", "alchemy.picks.GivingUp", "alchemy.picks.MettleDraught", "alchemy.picks.SizeDraughts", "alchemy.picks.Pacts",
			"ground.Kindling", "alchemy.Flux", "alchemy.Corruption", "alchemy.toxic.Toxicity", "alchemy.toxic.HunterEyes", "alchemy.hunter.Draughts", "alchemy.hunter.QuickDraughts", "alchemy.oil.Oils", "alchemy.hunter.Leans", "alchemy.Knowledge", "alchemy.codex.Scans", "alchemy.flux.Cures", "alchemy.cauldron.CauldronBrewing", "alchemy.healing.HealingBrews", "alchemy.LabEscape", "ground.ThrownRocks",
		};
		for (String holder : holders) {
			try {
				Class.forName("com.jaymospowers." + holder, true, JaymosPowers.class.getClassLoader());
			} catch (ClassNotFoundException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
