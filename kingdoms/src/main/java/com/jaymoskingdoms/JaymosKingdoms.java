package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.bosses.BossTurns;
import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.bosses.Rematches;
import com.jaymoskingdoms.fight.blasts.BlastMend;
import com.jaymoskingdoms.fight.blasts.BlastSmoke;
import com.jaymoskingdoms.fight.blasts.Collapse;
import com.jaymoskingdoms.fight.blasts.Craters;
import com.jaymoskingdoms.fight.blasts.FallSounds;
import com.jaymoskingdoms.fight.blasts.FarHeard;
import com.jaymoskingdoms.fight.blasts.GlassMend;
import com.jaymoskingdoms.fight.blasts.Strikes;
import com.jaymoskingdoms.fight.blasts.ThrownBlock;
import com.jaymoskingdoms.fight.blasts.WardMend;
import com.jaymoskingdoms.fight.combat.Afflictions;
import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.fight.combat.Charm;
import com.jaymoskingdoms.fight.combat.CripplingBlows;
import com.jaymoskingdoms.fight.combat.CritPower;
import com.jaymoskingdoms.fight.combat.DamageKinds;
import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.fight.combat.Disciplines;
import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.combat.Fear;
import com.jaymoskingdoms.fight.combat.FieldWeather;
import com.jaymoskingdoms.fight.combat.HammerSounds;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.combat.LendAHand;
import com.jaymoskingdoms.fight.combat.Menace;
import com.jaymoskingdoms.fight.combat.Nets;
import com.jaymoskingdoms.fight.combat.Opportunity;
import com.jaymoskingdoms.fight.combat.Poisons;
import com.jaymoskingdoms.fight.combat.RecklessBlows;
import com.jaymoskingdoms.fight.combat.Shoves;
import com.jaymoskingdoms.fight.combat.Stakes;
import com.jaymoskingdoms.fight.combat.Struggles;
import com.jaymoskingdoms.fight.combat.Surprise;
import com.jaymoskingdoms.fight.combat.UnderWater;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.fight.combat.WillClash;
import com.jaymoskingdoms.fight.combat.Yielding;
import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Detours;
import com.jaymoskingdoms.fight.pathing.Disembark;
import com.jaymoskingdoms.fight.pathing.Doorways;
import com.jaymoskingdoms.fight.pathing.Elbowroom;
import com.jaymoskingdoms.fight.pathing.MakeWay;
import com.jaymoskingdoms.fight.pathing.NpcPace;
import com.jaymoskingdoms.fight.pathing.OffRoofs;
import com.jaymoskingdoms.fight.pathing.Pace;
import com.jaymoskingdoms.fight.pathing.Passages;
import com.jaymoskingdoms.fight.pathing.PathProbes;
import com.jaymoskingdoms.fight.pathing.ReachCheck;
import com.jaymoskingdoms.fight.pathing.RoadPace;
import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.fight.pathing.Stranded;
import com.jaymoskingdoms.fight.pathing.Unstick;
import com.jaymoskingdoms.fight.pathing.WalkSearches;
import com.jaymoskingdoms.fight.stealth.BodyFound;
import com.jaymoskingdoms.fight.stealth.ChestNoise;
import com.jaymoskingdoms.fight.stealth.Farsight;
import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import com.jaymoskingdoms.fight.stealth.Lean;
import com.jaymoskingdoms.fight.stealth.LightsOut;
import com.jaymoskingdoms.fight.stealth.LookUps;
import com.jaymoskingdoms.fight.stealth.Looks;
import com.jaymoskingdoms.fight.stealth.Notice;
import com.jaymoskingdoms.fight.stealth.Noticers;
import com.jaymoskingdoms.fight.stealth.OnEdge;
import com.jaymoskingdoms.fight.stealth.ScentTrails;
import com.jaymoskingdoms.fight.stealth.SearchPlans;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.stealth.SpottedWord;
import com.jaymoskingdoms.fight.stealth.Wariness;
import com.jaymoskingdoms.fight.stealth.Watchfulness;
import com.jaymoskingdoms.fight.tactics.Ambushes;
import com.jaymoskingdoms.fight.tactics.BandLeaders;
import com.jaymoskingdoms.fight.tactics.BandStyles;
import com.jaymoskingdoms.fight.tactics.BandTallies;
import com.jaymoskingdoms.fight.tactics.BreakOff;
import com.jaymoskingdoms.fight.tactics.Callouts;
import com.jaymoskingdoms.fight.tactics.CloseBows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.DangerSense;
import com.jaymoskingdoms.fight.tactics.FightFoes;
import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.fight.tactics.FighterPosture;
import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.jaymoskingdoms.fight.tactics.FoeLore;
import com.jaymoskingdoms.fight.tactics.FoeStudy;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.fight.tactics.Grapples;
import com.jaymoskingdoms.fight.tactics.Hiding;
import com.jaymoskingdoms.fight.tactics.LegUps;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobGearTables;
import com.jaymoskingdoms.fight.tactics.MobParry;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.NpcArts;
import com.jaymoskingdoms.fight.tactics.NpcKits;
import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.fight.tactics.PackUse;
import com.jaymoskingdoms.fight.tactics.Parleys;
import com.jaymoskingdoms.fight.tactics.RangedTactics;
import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.fight.tactics.Scavengers;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import com.jaymoskingdoms.fight.tactics.Turns;
import com.jaymoskingdoms.monsters.BeastLairs;
import com.jaymoskingdoms.monsters.Feuds;
import com.jaymoskingdoms.monsters.MarkedMonsters;
import com.jaymoskingdoms.monsters.MobTweaks;
import com.jaymoskingdoms.monsters.MonsterWays;
import com.jaymoskingdoms.monsters.MutantRampage;
import com.jaymoskingdoms.monsters.MutantTears;
import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.monsters.Stalkers;
import com.jaymoskingdoms.monsters.StarTouched;
import com.jaymoskingdoms.monsters.TurnedVillagers;
import com.jaymoskingdoms.monsters.VillagerHunters;
import com.jaymoskingdoms.monsters.WetCreepers;
import com.jaymoskingdoms.monsters.WitchRaids;
import com.jaymoskingdoms.night.changelings.Takers;
import com.jaymoskingdoms.night.undead.Awareness;
import com.jaymoskingdoms.night.undead.BoneBodies;
import com.jaymoskingdoms.night.undead.CryptMaze;
import com.jaymoskingdoms.night.undead.DoorPounding;
import com.jaymoskingdoms.night.undead.HollowBlight;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.jaymoskingdoms.night.undead.HollowSighting;
import com.jaymoskingdoms.night.undead.Hollows;
import com.jaymoskingdoms.night.undead.HordeDays;
import com.jaymoskingdoms.night.undead.HordeLure;
import com.jaymoskingdoms.night.undead.LivingNightmare;
import com.jaymoskingdoms.night.undead.Necropolis;
import com.jaymoskingdoms.night.undead.PallidHollows;
import com.jaymoskingdoms.night.undead.ReapedHolds;
import com.jaymoskingdoms.night.undead.RisenBodies;
import com.jaymoskingdoms.night.undead.RisenLooks;
import com.jaymoskingdoms.night.undead.RisenSelves;
import com.jaymoskingdoms.night.undead.SkeletonBodies;
import com.jaymoskingdoms.night.undead.SkeletonCurse;
import com.jaymoskingdoms.night.undead.SkeletonLord;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.undead.Unlit;
import com.jaymoskingdoms.night.undead.UnlitCrypts;
import com.jaymoskingdoms.night.undead.UnlitPlaces;
import com.jaymoskingdoms.night.undead.UnlitProcessions;
import com.jaymoskingdoms.night.undead.UnlitRite;
import com.jaymoskingdoms.night.undead.UnlitTalk;
import com.jaymoskingdoms.night.undead.ZombieHordes;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.jaymoskingdoms.night.vampires.BatCloud;
import com.jaymoskingdoms.night.vampires.BloodBottling;
import com.jaymoskingdoms.night.vampires.BloodFever;
import com.jaymoskingdoms.night.vampires.BloodGrab;
import com.jaymoskingdoms.night.vampires.BloodLeap;
import com.jaymoskingdoms.night.vampires.BloodPage;
import com.jaymoskingdoms.night.vampires.BloodRequests;
import com.jaymoskingdoms.night.vampires.BloodTaste;
import com.jaymoskingdoms.night.vampires.BloodTemptation;
import com.jaymoskingdoms.night.vampires.BloodThralls;
import com.jaymoskingdoms.night.vampires.CoffinKit;
import com.jaymoskingdoms.night.vampires.CoffinRest;
import com.jaymoskingdoms.night.vampires.Favourites;
import com.jaymoskingdoms.night.vampires.Fledglings;
import com.jaymoskingdoms.night.vampires.Garlic;
import com.jaymoskingdoms.night.vampires.GarlicWreath;
import com.jaymoskingdoms.night.vampires.HolyDread;
import com.jaymoskingdoms.night.vampires.Kinship;
import com.jaymoskingdoms.night.vampires.LairHunts;
import com.jaymoskingdoms.night.vampires.LeechKit;
import com.jaymoskingdoms.night.vampires.NewMoon;
import com.jaymoskingdoms.night.vampires.NightFlow;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.jaymoskingdoms.night.vampires.NpcVampires;
import com.jaymoskingdoms.night.vampires.OldBlood;
import com.jaymoskingdoms.night.vampires.Seizures;
import com.jaymoskingdoms.night.vampires.Servants;
import com.jaymoskingdoms.night.vampires.ShutSky;
import com.jaymoskingdoms.night.vampires.Sires;
import com.jaymoskingdoms.night.vampires.SleepingPrey;
import com.jaymoskingdoms.night.vampires.Suspicion;
import com.jaymoskingdoms.night.vampires.ThrallRide;
import com.jaymoskingdoms.night.vampires.VampireBlood;
import com.jaymoskingdoms.night.vampires.VampireMask;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.vampires.VampireTells;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.night.vampires.VictimMemory;
import com.jaymoskingdoms.night.werewolves.Caging;
import com.jaymoskingdoms.night.werewolves.ClawMarks;
import com.jaymoskingdoms.night.werewolves.CurseRequests;
import com.jaymoskingdoms.night.werewolves.Devouring;
import com.jaymoskingdoms.night.werewolves.FeralCurse;
import com.jaymoskingdoms.night.werewolves.HiddenChange;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.night.werewolves.MoonCurse;
import com.jaymoskingdoms.night.werewolves.MoonPull;
import com.jaymoskingdoms.night.werewolves.MorningAfter;
import com.jaymoskingdoms.night.werewolves.TornCloth;
import com.jaymoskingdoms.night.werewolves.WerewolfPlayers;
import com.jaymoskingdoms.player.faith.Alms;
import com.jaymoskingdoms.player.faith.CastOut;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.faith.Confessions;
import com.jaymoskingdoms.player.faith.Cordon;
import com.jaymoskingdoms.player.faith.CordonMen;
import com.jaymoskingdoms.player.faith.DarkAltars;
import com.jaymoskingdoms.player.faith.FaithMutters;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.MedallionBoard;
import com.jaymoskingdoms.player.faith.PatronBooks;
import com.jaymoskingdoms.player.faith.PatronChampions;
import com.jaymoskingdoms.player.faith.PatronWrath;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.Pilgrims;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import com.jaymoskingdoms.player.faith.Rites;
import com.jaymoskingdoms.player.faith.Sermons;
import com.jaymoskingdoms.player.faith.Services;
import com.jaymoskingdoms.player.faith.Temples;
import com.jaymoskingdoms.player.faith.VowBook;
import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.gear.BondRest;
import com.jaymoskingdoms.player.gear.Crude;
import com.jaymoskingdoms.player.gear.FoundQuality;
import com.jaymoskingdoms.player.gear.Gadgets;
import com.jaymoskingdoms.player.gear.GearDemands;
import com.jaymoskingdoms.player.gear.GearSalvage;
import com.jaymoskingdoms.player.gear.GhostlyCrossbow;
import com.jaymoskingdoms.player.gear.Heirlooms;
import com.jaymoskingdoms.player.gear.Javelins;
import com.jaymoskingdoms.player.gear.NamedGear;
import com.jaymoskingdoms.player.gear.Provenance;
import com.jaymoskingdoms.player.gear.RelicCurses;
import com.jaymoskingdoms.player.gear.SentientBlades;
import com.jaymoskingdoms.player.gear.SightedShard;
import com.jaymoskingdoms.player.gear.SpiltLoot;
import com.jaymoskingdoms.player.gear.TwinbladeSmiths;
import com.jaymoskingdoms.player.gear.Unknowns;
import com.jaymoskingdoms.player.gear.WeaponDeeds;
import com.jaymoskingdoms.player.gear.WornRelics;
import com.jaymoskingdoms.player.skills.ArcherGarb;
import com.jaymoskingdoms.player.skills.ArcherKit;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.BarAbilities;
import com.jaymoskingdoms.player.skills.Berserker;
import com.jaymoskingdoms.player.skills.BruteRage;
import com.jaymoskingdoms.player.skills.BruteSkills;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.ClassesSeen;
import com.jaymoskingdoms.player.skills.Feats;
import com.jaymoskingdoms.player.skills.FeatsBody;
import com.jaymoskingdoms.player.skills.FeatsFight;
import com.jaymoskingdoms.player.skills.FeatsMagic;
import com.jaymoskingdoms.player.skills.FeatsTrade;
import com.jaymoskingdoms.player.skills.FightersGarb;
import com.jaymoskingdoms.player.skills.ForgettingOrb;
import com.jaymoskingdoms.player.skills.GraveArms;
import com.jaymoskingdoms.player.skills.Knuckles;
import com.jaymoskingdoms.player.skills.NorthmanFurs;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.player.skills.Presence;
import com.jaymoskingdoms.player.skills.RaidingAxes;
import com.jaymoskingdoms.player.skills.Renown;
import com.jaymoskingdoms.player.skills.RogueGambits;
import com.jaymoskingdoms.player.skills.RpgSeriesGate;
import com.jaymoskingdoms.player.skills.SecondClass;
import com.jaymoskingdoms.player.skills.SiegeMark;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.SmokeScreen;
import com.jaymoskingdoms.player.skills.Sparks;
import com.jaymoskingdoms.player.skills.StorageEnchanting;
import com.jaymoskingdoms.player.skills.StrongBodies;
import com.jaymoskingdoms.player.skills.SurvivalSkill;
import com.jaymoskingdoms.player.skills.ThiefSneak;
import com.jaymoskingdoms.player.skills.TreeLocks;
import com.jaymoskingdoms.player.skills.TreePerks;
import com.jaymoskingdoms.player.training.ExpressionLessons;
import com.jaymoskingdoms.player.training.LessonSteps;
import com.jaymoskingdoms.player.training.Lessons;
import com.jaymoskingdoms.player.training.SchoolHalls;
import com.jaymoskingdoms.player.training.Watching;
import com.jaymoskingdoms.world.animals.Allays;
import com.jaymoskingdoms.world.animals.AnimalFright;
import com.jaymoskingdoms.world.animals.AnimalHails;
import com.jaymoskingdoms.world.animals.Breeds;
import com.jaymoskingdoms.world.animals.CrocWatch;
import com.jaymoskingdoms.world.animals.DogTricks;
import com.jaymoskingdoms.world.animals.Encounters;
import com.jaymoskingdoms.world.animals.FairyWonder;
import com.jaymoskingdoms.world.animals.FieldCrows;
import com.jaymoskingdoms.world.animals.Herds;
import com.jaymoskingdoms.world.animals.Hounds;
import com.jaymoskingdoms.world.animals.Mice;
import com.jaymoskingdoms.world.animals.Pets;
import com.jaymoskingdoms.world.animals.RarePets;
import com.jaymoskingdoms.world.animals.ShyDeer;
import com.jaymoskingdoms.world.animals.StrayLeading;
import com.jaymoskingdoms.world.animals.Strays;
import com.jaymoskingdoms.world.animals.WeatherShelter;
import com.jaymoskingdoms.world.hunters.AlchemistJournal;
import com.jaymoskingdoms.world.hunters.Bestiary;
import com.jaymoskingdoms.world.hunters.ChangedHunters;
import com.jaymoskingdoms.world.hunters.Contracts;
import com.jaymoskingdoms.world.hunters.DeadWord;
import com.jaymoskingdoms.world.hunters.GlyphStones;
import com.jaymoskingdoms.world.hunters.GuildHall;
import com.jaymoskingdoms.world.hunters.HerbalistWares;
import com.jaymoskingdoms.world.hunters.Herbalists;
import com.jaymoskingdoms.world.hunters.HunterBow;
import com.jaymoskingdoms.world.hunters.HunterDread;
import com.jaymoskingdoms.world.hunters.HunterKit;
import com.jaymoskingdoms.world.hunters.HunterLodges;
import com.jaymoskingdoms.world.hunters.HunterPack;
import com.jaymoskingdoms.world.hunters.HunterSigns;
import com.jaymoskingdoms.world.hunters.LodgeArmour;
import com.jaymoskingdoms.world.hunters.Mutagens;
import com.jaymoskingdoms.world.woodland.CharredLog;
import com.jaymoskingdoms.world.woodland.ChoppedLog;
import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.world.woodland.Felling;
import com.jaymoskingdoms.world.woodland.LogHook;
import com.jaymoskingdoms.world.woodland.LooseWood;
import com.jaymoskingdoms.world.woodland.TreeDeeds;
import com.jaymoskingdoms.world.woodland.TreeStump;
import com.jaymoskingdoms.world.woodland.Trees;
import com.jaymoskingdoms.world.woodland.TrunkRot;
import com.jaymoskingdoms.world.woodland.Windfall;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jaymoskingdoms.dungeon.NoBuildDungeons;
import com.jaymoskingdoms.dungeon.StormbornTomb;

/**
 * Jaymo's Kingdoms: kingdoms rise at the world's villages, each under a king who is a boss in his own right; players
 * pledge to one, climb its ranks and fill its treasury; and every kingdom keeps its own opinion of every player.
 */
public final class JaymosKingdoms implements ModInitializer {
	public static final String MOD_ID = "jaymoskingdoms";
	public static final Logger LOGGER = LoggerFactory.getLogger("Jaymo's Kingdoms");

	public static EntityType<Folk> FOLK;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id("folk"));
		FOLK = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Folk>of(Folk::new, MobCategory.MISC)
			.sized(0.6F, 1.95F)
			// 0.5.32: sits down into a saddle or seat like a zombie (without it his feet rested on the saddle: he floated)
			.ridingOffset(-0.7F)
			.clientTrackingRange(10)
			.build(key));
		FabricDefaultAttributeRegistry.register(FOLK, Folk.guardAttributes());
		// (0.7.281) first, so a use or hit another listener answers still counts: villagers just dealt with don't teleport
		Attention.register();
		ChunkReads.register();
		Factions.register();
		PregenPacing.register();
		com.jaymoskingdoms.speed.SpreadSave.register();
		FantasyArmorCompat.register();
		Headsmen.register();
		SetSigns.register();
		// 0.5.21: the workers' villager professions (with MCA, a settlement's workers are its villagers), MCA told of them
		Professions.register();
		// (0.7.498) the copper bit and the coin purse (the realms' coins are Currencies')
		com.jaymoskingdoms.money.MoneyItems.register();
		// banks: accounts, loans and letters of credit at a realm's counting house (Banks)
		LetterOfCredit.register();
		Banks.register();
		PlacementReasons.register();
		EpicHuts.register();
		// Hearthstead's villages and Epic towns' interiors (Andy's picks, 2026-12-02)
		VillagePieces.register();
		ReachCheck.register();
		HearthFurniture.register();
		HearthWork.register();
		Spots.register();
		SpotLife.register();
		HearthDays.register();
		StructuresModSites.register();
		McaCompat.register();
		// offline accounts sign in (EasyAuth, server only) before their character creation starts
		SignIn.register();
		// lock-on aim: Finesse steadies head shots (Powers' LockOnRegions)
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> PowersCompat.shareFinesse());
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> PowersCompat.shareExtras());
		// and the harness: what a blow meets in its layers, a shut visor's glance, who may have plate gilded
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> PowersCompat.shareHarness());
		// and, on both sides, its tab of Powers' worn panel
		PowersCompat.shareHarnessWing();
		PowersCompat.shareHandPlace();
		// (0.7.162) OmniCrossbow's Omni enchantment never turns up: Make Do is the only way to it
		OmniCrossbows.register();
		// (0.7.251) spoken lines: the narrator and the spirits
		Voices.register();
		// recorded lines townsfolk say at moments of play
		SpokenLines.register();
		// the attachments (registered as their classes load)
		LOGGER.debug("kingdom attachments: {} {} {}", Factions.ALL, Factions.KEEPS, Reputation.REPUTATION);
		// (saved or synced, but held by classes nothing loads before a world or a joining player needs them: captains' tempers
		// were dropped as unknown on every restart, and joining clients didn't know the farmhand family or lesson course)
		LOGGER.debug("late attachments: {} {} {} {}", Rivals.TEMPERS, FarmhandHome.FARMHAND_FAMILY, Lessons.COURSE, Legendary.SPENT);
		KingdomEvents.register();
		// barbarian camps, their raiders and raids (and their attachment)
		LOGGER.debug("camp attachment: {}", Camps.CAMPS);
		// (0.7.475) greenskin camps' tiers
		LOGGER.debug("horde attachment: {}", Hordes.HORDES);
		LOGGER.debug("illager attachment: {}", Illagers.TAG);
		Camps.register();
		// (Andy 2026-12-16) orc camps, goblin villages, barbarian camps and pirate coves placed by the seed
		WildCamps.register();
		// 0.7.148: outlaws spared by the barbarian camps
		Barbarians.register();
		// 0.5.27: goblin villages' masks, and passing for a goblin in one
		Disguise.register();
		// 0.7.250: Blossom villages rising among the cherry trees, and the Blossom land's guards in the ronin harness
		BlossomVillages.register();
		TowerWatch.register();
		BlossomClans.register();
		HouseCrests.register();
		HouseBlades.register();
		NamedWeapons.register();
		VillageStyles.register();
		RoadOutposts.register();
		Outliers.register();
		// (Andy's Legacy of Iberia pick v2) country villa estates: their people and the landowner's word
		VillaEstates.register();
		Contracts.register();
		HunterDread.register();
		GuildHall.register();
		ChangedHunters.register();
		Mutagens.register();
		CampExtras.register();
		// 0.7.101: the hidden blade (Stealth 5), its leap and the Crippled status
		HiddenBlade.register();
		// (0.7.111) mob senses (light, sneaking, view cone; losing track; the awareness gauge) and unaware blows
		Senses.register();
		Stench.register();
		// (Andy's Kingdom Come pick w4) the lord's deer and boar: their meat is stolen goods
		Poaching.register();
		SmogFolk.register();
		// (0.7.155) zombie awareness (Zombie Awareness, remade): zombies hear noise, see lights and smell blood, and call the horde
		Awareness.register();
		// (medieval picks) every monster hears, through walls, under cover; decoys, guns and voices (Hearing)
		Hearing.register();
		// 0.5.29: loot goblins (a port of SkylorBeck's Loot Goblins, LGPL-3.0)
		com.jaymoskingdoms.lootgoblins.LootGoblins.register();
		// (0.7.498) the emeralds in chests, mob drops and hero gifts become silver coins
		LootSwap.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> KingdomCommands.register(dispatcher));
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> com.jaymoskingdoms.forms.FormsCommands.register(dispatcher));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			KingdomEvents.forget(handler.player);
			McaCompat.forget(handler.player);
		});
		// 0.3, builders and theft: the building catalogue, real-time construction, plots and the plot stake, crime
		LOGGER.debug("builder and theft attachments: {} {} {}", Works.WORKS, Theft.WANTED, Placed.MARKS);
		Plots.register();
		RoomMarks.register();
		Reseats.register();
		NightRest.register();
		// (batch 4) building: dirt, grass and path slabs; wind chimes; the rope lift (rope, anchor, pulley, platform)
		EarthSlabs.register();
		WindChimes.register();
		RopeLift.register();
		// (0.7.116) the surveyor's rod, players' own designs and work areas
		Surveyor.register();
		// (Andy's pick c2) the marshal's staff: orders for your soldiers by pointing, at a distance
		MarshalStaff.register();
		Designs.register();
		// (0.7.521) towns' trade buildings from ChoiceTheorem's Overhauled Village
		CtovHalls.register();
		Library.register();
		// the adventurers' guild's taverns in towns, and its lodges in the wild
		GuildTaverns.register();
		GuildHouses.register();
		GuildRank.register();
		GuildSeals.register();
		GuildFurniture.register();
		GuildStores.register();
		TavernLodges.register();
		// (0.7.488) schematic files: uploads from players' computers, the mason's table, plans given to settlements
		LOGGER.debug("commission attachment: {}", Commissions.COMMISSIONS);
		DesignUploads.register();
		MasonNet.register();
		HouseView.register();
		MasonTable.register();
		// a realm's town plan: its land as a map, its plots marked and chosen, land claimed (Villager Legion pick p1)
		TownPlanNet.register();
		TownPlan.register();
		Streets.register();
		// towns lay out their own streets (Villager Legion pick p2)
		TownStreets.register();
		// players' houses ordered from a town's builders: the plan, the orders
		HousePlan.register();
		HouseOrders.register();
		HouseMines.register();
		SitePlans.register();
		// (0.7.578) the cafe: menu boards, customers, the innkeeper's trade
		CafeBoard.register();
		// a ruler vaporized by Jaymo's Powers: their ashes in an urn, fetched home and buried
		AshUrns.register();
		// the armillary sphere: an observatory instrument that reads the discovered sky
		com.jaymoskingdoms.astronomy.ArmillarySphereBlock.register();
		// the telescope on its stand, and the pair of them in every village observatory's yard
		com.jaymoskingdoms.astronomy.TelescopeBlock.register();
		Observatory.register();
		// the scrying orb: a crystal orb on a stand for place-scrying
		ScryingOrbBlock.register();
		// its packets, and the watchings it keeps (refreshed each second, ended when the time or the spell runs out)
		ScryingOrb.register();
		// the sighted shard: marks a place for the scrying orb
		SightedShard.register();
		// the stars each player has discovered, kept on the server (the sky, armillary and journal read them)
		com.jaymoskingdoms.astronomy.StarDiscovery.register();
		// the Astronomer's Journal: the armillary's readings, the Scholar pillar's points, the study pages
		com.jaymoskingdoms.astronomy.AstronomersJournal.register();
		// the Moon's orbit and phases, observing them, and the Sun's glare
		com.jaymoskingdoms.astronomy.SunMoon.register();
		Cafe.register();
		// (0.7.579) our part of the "Jaymo's Powerpack" advancement tab
		PackAdvancements.register();
		Retaking.register();
		// the field of The Long Defence: the keep above the ford (Act II of the Retaking)
		Ford.register();
		SecondDefence.register();
		com.jaymoskingdoms.longdefence.LongDefence.register();
		com.jaymoskingdoms.spared.Spared.register();
		StoryRoads.register();
		// (0.7.580) mice that raid pantries, chased by cats
		Mice.register();
		Commissions.register();
		PlanSites.register();
		Armory.register();
		FrontierArmour.register();
		OfficerArmour.register();
		// the future's people's helmets, carriers, masks and vests (FutureWear dresses them)
		FutureGear.register();
		FrontierWear.register();
		FrontierPerks.register();
		// the late-medieval harness: its pieces, the slots they go in, visors, and who wears and sells it
		HeraldryArmour.register();
		Harness.register();
		Visors.register();
		HeraldryWear.register();
		// an armourer fits a harness to its wearer
		Fitting.register();
		// knitted wool clothes: light armour that keeps the cold off an Emberborn
		WoolClothes.register();
		// qiviut, the muskox's underwool, and the clothes knitted from it
		QiviutClothes.register();
		// clothes for the sun, the ranger's leaf cloak, and the herbalist's belt charms
		LeafCloak.register();
		MageMantle.register();
		// the mountain sanctum's relic (Black Panther k4)
		WayRing.register();
		ClimateWear.register();
		com.jaymoskingdoms.seas.ShipHats.register();
		ClimateVisits.register();
		WeatherWise.register();
		Notices.register();
		HearthFolk.register();
		HerbalistWares.register();
		Buildings.register();
		Construction.register();
		// 0.7.202: the world weathers (moss, cracks, mud, leaf litter, tufts); a settlement's builders keep up its upkeep
				Upkeep.register();
				// (0.7.x) Court wizard creeper ward: prevents, rewinds, weakens and repels creepers over a kingdom's plot
				CreeperWard.register();
		Weathering.register();
		// 0.5.58: a builder of every crew levels the settlement's ground (pits, ledges, gaps) before anything else
		Groundwork.register();
		// 0.5.11: lost buildings put up again; the settlement's people answer fires
		Rebuilds.register();
		Firefighting.register();
		// Psithurism (when it's in the pack): a soak in its onsen water lifts the winter cold
		PsithurismCompat.register();
		// 0.7.31: disasters strike settlements: news, repairs, tempers, relief quests
		DisasterRelief.register();
		// 0.5.23: guards burn monsters' corpses (with Jaymo's Kitchen), or throw them into a fire pit or lava
		Undertakers.register();
		Gravediggers.register();
		RunForHelp.register();
		TownWork.register();
		Slaughter.register();
		Kitchens.register();
		// 0.7.132: townsfolk bury their dead in a graveyard (burn the enemy's), and mourn; looters and the poor rob the dead
		LOGGER.debug("grave attachment: {}", Bearers.GRAVES);
		Bearers.register();
		// (Z Fighter beat sheet Y6) one back from the afterlife was mourned: their grave, and the one who kept it
		Mourners.register();
		// Hunter's Road 3: the word passed when a body is found, and the hurry to bury the dead before dark
		DeadWord.register();
		// the dead's gear goes into the stores, and guards brag about the spoils they wear
		Salvage.register();
		GuardKit.register();
		GraveGhost.register();
		RoyalRemains.register();
		Looters.register();
		// (2026-12-17) what's taken off a player is marked theirs, and whoever has it can be met again; robbed where you fell
		TakenGear.register();
		Muggings.register();
		DownedFoes.register();
		HandProps.register();
		Allegiances.register();
		DevCommands.register();
		// 0.5.2: the mine the builders dig first (it wraps their brain; Debris wraps it in turn) and its attachment
		LOGGER.debug("mine attachment: {}", Mines.MINES);
		Mines.register();
		// 0.5.4: living trees (saplings grow up by stages, trees fell whole, the woods seed themselves) and their attachment
		LOGGER.debug("growing tree attachment: {}", Trees.GROWING);
		// 0.5.9: felled trees topple over whole (and their attachments)
		FallingTree.register();
		// blocks a blast throws, landing as blocks where they come down (ported from Incoming, GPL v3)
		ThrownBlock.register();
		// a blast's fireball, cloud and dust (ported from Incoming, GPL v3)
		BlastSmoke.register();
		LOGGER.debug("falling tree attachments: {} {}", FallingTree.PIECES, FallingTree.HEADING);
		// 0.5.25: trees take chops to fell (TreeChop's way), the chopped logs narrowing
		ChoppedLog.register();
		CharredLog.register();
		// what a tree cut through leaves: a carved stump to sit on, dig out or leave to rot
		TreeStump.register();
		TreeDeeds.register();
		TrunkRot.register();
		LogHook.register();
		Trees.register();
		// felling: cut through the trunk, cracks and creaks, the ground's thump, half-cut trees that give way
		Felling.register();
		ClawMarks.register();
		// blasts that undercut a building bring down what's over the hole (chests ride down whole)
		Collapse.register();
		LooseWood.register();
		// falling blocks strike with their material's sound, by how hard and far they came down
		FallSounds.register();
		FarHeard.register();
		// Spirit of Fight's hammer swing and impact, for Powers' hammer set (Andy's pick b3, 2026-12-18)
		HammerSounds.register();
		// a wood's sticks, saplings and apples nobody threw go after a minute (a burning wood drops hundreds)
		Windfall.register();
		// 0.7.588: mob griefing always on (Andy)
		PackRules.register();
		// 0.5.5: the working folk sleep in beds at night; villagers take a trade at the settlement's job sites and work it
		Homes.register();
		Jobs.register();
		// 0.7.220: players' jobs (orders, wages, ranks and perks)
		Careers.register();
		// 0.5.12: javelins for guards; rulers' tempers
		Javelins.register();
		RangedTactics.register();
		Lean.register();
		MobAmmo.register();
		Tempers.register();
		// (Andy, 2026-12-03) the noble tyrant's law: no women at arms, only proven crimes, no lies
		NobleTyrants.register();
		// (0.7.184) before Retinue, Pickpocket and Quests: sneak-using your own child with an earned blood waiting
		Lineage.register();
		Elders.register();
		Board.register();
		Bands.register();
		LyingInWait.register();
		ClanPatrols.register();
		Meetings.register();
		Aftermaths.register();
		FieldBattles.register();
		FieldHeralds.register();
		FieldChallenges.register();
		FieldRansoms.register();
		FieldLegacy.register();
		RoadWord.register();
		NamedParties.register();
		BoardLairs.register();
		BoardLand.register();
		TownCatchUp.register();
		RideAlong.register();
		Retinue.register();
		Audiences.register();
		Doorways.register();
		Knocking.register();
		// (0.7.138) with MCA, rulers are the town's own villagers
		LOGGER.debug("reign attachment: {}", Rulers.REIGNS);
		// (0.7.175) a ruler's or guard's standing, shown on MCA's screen (synced: registered on both sides)
		LOGGER.debug("standing attachment: {}", Standing.LINES);
		// (0.7.405) a Z Fighter character's part, shown on MCA's screen (synced: registered on both sides)
		LOGGER.debug("zfighter part attachment: {}", ZFighterFolk.PART);
		Rulers.register();
		// 0.7.242: ship crews as MCA villagers
		Crewmen.register();
		ShipLife.register();
		// (0.7.292) goblins and orcs as MCA villagers
		CampChiefs.register();
		// (0.7.490) orc brawls, chief challenges, camp feuds and goblin slaves
		Brutality.register();
		Slaves.register();
		StoryTalk.register();
		ShipTalk.register();
		Helmsmen.register();
		BlossomTraders.register();
		Ferries.register();
		BlossomSteel.register();
		ZFighterFolk.register();
		// 0.7.130: the purist ruler's townsfolk mind a stranger's blood
		Purists.register();
		Prejudice.register();
		IllagerBlood.register();
		Havens.register();
		Peoples.register();
		// 0.7.562: everyone has a word for the orcs they meet (friendly, wary, fighting)
		OrcSightings.register();
		LOGGER.debug("peoples attachment: {}", Peoples.MET);
		Emigrants.register();
		// 0.7.299: meals cooked at home or bought at a cookhouse or tavern, and visitors for the day
		Meals.register();
		// smiths sharpen the guards' dull blades at a grindstone
		Whetting.register();
		WorkScenes.register();
		// village mods 3: guards that fight and mend
		ClericHeals.register();
		SmithMending.register();
		GuardMeals.register();
		HandedFood.register();
		GuardKicks.register();
		// (before AlarmBells: a sneaking lord's ring is a call to arms, not an alarm)
		CallToArms.register();
		AlarmBells.register();
		com.jaymoskingdoms.deep.Deeps.register();
		RaidBeasts.register();
		WitchRaids.register();
		GolemPathing.register();
		VillagerFixes.register();
		Visitors.register();
		// (after Andy's Legacy of Iberia pick s2) a plague doctor comes to a sick town
		PlagueDoctors.register();
		// 0.7.483: every settlement keeps a butcher and a healer
		TownTrades.register();
		TownNeeds.register();
		Mills.register();
		Millers.register();
		MillHorses.register();
		MillHands.register();
		Bakers.register();
		StormCellars.register();
		TornadoMissing.register();
		StormChasers.register();
		TownFitting.register();
		LOGGER.debug("visitor attachment: {}", Visitors.VISIT);
		Reforms.register();
		LOGGER.debug("reform attachment: {}", Reforms.GRIEVANCES);
		LOGGER.debug("emigrant attachments: {} {} {} {}", Emigrants.MOVE, Emigrants.STORY, Emigrants.ROADS, Emigrants.EMPTIED);
		LOGGER.debug("haven attachment: {}", Havens.HAVENS);
		Frights.register();
		Emergencies.register();
		Parasols.register();
		TakeCover.register();
		WalkSearches.register();
		ArmedFright.register();
		// the Family farmhand's family: wary of monsters, indoors at night, at work on the farm
		FarmFamily.register();
		FarmhandWake.register();
		StoryScenes.register();
		MidnightBargain.register();
		SolmeriScouts.register();
		// 0.7.576: monsters keep off a lit campfire near a player
		CampfireWard.register();
		Clearing.register();
		Herds.register();
		WeatherShelter.register();
		LOGGER.debug("dealings attachment: {}", Dealings.DEALINGS);
		Strays.register();
		BloodChores.register();
		// a town's sexton: the lych lantern, the dead and what's left lying, the golems, blood and grime (Sextons)
		Sextons.register();
		// a town's herbalist: the table, the tonics (Herbalists)
		Herbalists.register();
		ToolGrades.register();
		Crude.register();
		SteelRealms.register();
		// 0.7.84: villagers shut in somewhere with no way out turn up on open ground
		ShutIn.register();
		// 0.6.4: Jaymo's Powers' aliens (the Xeno-Band) are monsters to folk who haven't seen you change (and its attachment)
		LOGGER.debug("alien attachment: {}", Aliens.KNOWN);
		LOGGER.debug("tail attachment: {}", Tails.EXPLAINED);
		Aliens.register();
		// 0.7.62: Jaymo's Powers' costumes: a masked player is a stranger, the costume someone of its own (and its attachments)
		LOGGER.debug("identity attachments: {} {} {}", Identities.ALL, Identities.SIGHTINGS, Identities.MASKED_AS);
		Identities.register();
		MaskedFaces.register();
		Celebrations.register();
		// 0.7.149: the name picked in MCA's creator shows in place of the username (and its attachment)
		CharacterNames.register();
		// 0.7.180: names over heads only once you've been told them (and its attachments)
		Introductions.register();
		FutureLabels.register();
		FightFoes.register();
		DeadNames.register();
		// (0.7.184) handshakes between players, and the groups they make
		Groups.register();
		Handshakes.register();
		// (0.7.449) strangers come over only for a reason, and say why when asked
		ComingOver.register();
		// (0.7.264, Andy's NOEA picks) parties: invites, no friendly fire, shared slay quests, members' stats (and its attachment)
		LOGGER.debug("party attachment: {}", Parties.META);
		Parties.register();
		Oddities.register();
		// 0.5.21: monsters hunt the settlements' folk as they do villagers
		Prey.register();
		// zombies of every kind beat on and break the doors between them and their prey
		DoorPounding.register();
		// 0.7.56: monsters see farther (Farsighted Mobs) and creepers stalk you (Stalker Creepers), both remade
		Farsight.register();
		Stalkers.register();
		// Clouds and Bits mobs: golems hunt creepers, phantoms carry players off
		com.jaymoskingdoms.mobs.GolemHunt.register();
		com.jaymoskingdoms.mobs.PhantomCarry.register();
		CreeperFlight.register();
		// 0.7.103: baby zombies weaker, endermen stand by each other (and teleport with thunder)
		MobTweaks.register();
		// (Andy, 2026-11-19) humanoid NPCs move at a person's pace, slow enough to answer
		NpcPace.register();
		// (Andy, 2026-12-04) ...and sprint when it counts, on stamina they have to manage
		NpcStamina.register();
		GearDemands.register();
		StrongBodies.register();
		SkeletonBodies.register();
		FightStances.register();
		BetterCombatBridge.register();
		Pondering.register();
		WallLean.register();
		DayPlans.register();
		Outings.register();
		VillagerHunters.register();
		// (ahead of Theft: a refused chest or fire never reaches its record of what was opened)
		Vows.register();
		// (the Awakening's rule writer, as Andy meant it) Paladin oaths and Warlock pacts written in a book of vows
		VowBook.register();
		Theft.register();
		ForestRangers.register();
		Retaliation.register();
		SelfDefence.register();
		// (Andy, 2026-12-01) greeting, complimenting and antagonizing whoever the social lock holds, and the tension it makes
		Hails.register();
		// (Andy, 2026-12-31) whoever is hailed stops and faces you, and right click gets their attention
		HailAttention.register();
		HolsterCalm.register();
		AnimalHails.register();
		// (Andy, 2026-12-07) a remark made to you unasked waits for your answer before anyone moves on to something else
		Mentions.register();
		// (Andy, 2026-12-25) each player's story, and what folk say of it in passing
		PlayerStory.register();
		StoryRemarks.register();
		PassingLines.register();
		RopeMarks.register();
		TakenHome.register();
		CampRaids.register();
		CampRaidEnds.register();
		RaidNotices.register();
		WoreTheRope.register();
		OwnWord.register();
		SkyTalk.register();
		SkyBells.register();
		SkyCouncil.register();
		ForgottenAdviser.register();
		LastHour.register();
		FirstSkyScene.register();
		RaisedHands.register();
		PastLives.register();
		LastWords.register();
		// (Andy 2026-12-09) an NPC's open topic with you: the talk follows it
		OpenTopics.register();
		IntroTones.register();
		Withholding.register();
		// a questioning whose talk was shut lets them go (the hold ends with the talk)
		Questioning.register();
		// (Andy, 2026-12-07) asking where to sleep, and a host's leave to sleep under their roof
		Lodging.register();
		// (Andy's Fable picks, wave 2: social life) what people like, the crowd at an expression, admirers, a hand held,
		// a friend's asks, news, bumps, crier titles, and who teaches expressions
		Likes.register();
		Crowd.register();
		Admirers.register();
		HandInHand.register();
		FriendAsks.register();
		News.register();
		Bumps.register();
		ExpressionLessons.register();
		LOGGER.debug("crier titles attachment: {}", CrierTitles.OWNED);
		// (Andy's picks B2, B3, B4, B7, B8: crumbs) scraps on the dead, named gear, private papers, the journal's people,
		// places and secrets, outlaws' habits
		Crumbs.register();
		Scraps.register();
		NamedGear.register();
		PrivatePapers.register();
		Habits.register();
		// (Andy's pick B1) echoes, for a soul fire lantern
		Echoes.register();
		RumourChains.register();
		WaylaidPost.register();
		StagedScenes.register();
		Courts.register();
		CourtLife.register();
		RulePledges.register();
		Uprisings.register();
		PairedWork.register();
		Boasts.register();
		Confessions.register();
		WeaponDeeds.register();
		Hounds.register();
		DogTricks.register();
		Hostages.register();
		PowerTouch.register();
		Moments.register();
		Crossroads.register();
		TwoStrangers.register();
		// (spirit-stands f6) keepers met on the road
		RoadKeepers.register();
		CrowdSides.register();
		DarkAltars.register();
		Alms.register();
		Landlord.register();
		ChildTempers.register();
		Household.register();
		LOGGER.debug("two strangers attachment: {}", TwoStrangers.PACT);
		LOGGER.debug("moments seen attachment: {}", Moments.SEEN);
		LOGGER.debug("moves watched attachment: {}", Watching.SEEN);
		LOGGER.debug("named gear attachment: {}", NamedGear.KNOWN);
		HeartPops.register();
		Customs.register();
		// (gb-tent) the tent, and the homestead it claims
		Homesteads.register();
		LOGGER.debug("homestead attachment: {}", Homesteads.HOMESTEADS);
		// (medieval patch 7, sieges and war) sieges in waves and the sides taken; raids on homesteads; hunting parties;
		// the white flag; enemy colours; the speakeasy's fixer; the monster families' feuds
		Sieges.register();
		HomeRaids.register();
		Hunts.register();
		LOGGER.debug("siege and war attachments: {} {} {} {} {}", Hunts.HUNTED_AT, SiegeScars.BOOK, HomeRaids.RAIDED_AT, WhiteFlags.WAITS,
			Fixers.FIXED);
		SiegeScars.register();
		WhiteFlags.register();
		Colours.register();
		Feuds.register();
		MutantRampage.register();
		// (a mutant zombie now and then tears a person's head off, spine and all; an orc too, executing: Powers' MobExecutions)
		MutantTears.register();
		// (gb-haggle) the jobs haggled over
		LOGGER.debug("haggle attachments: {} {}", Haggle.HAGGLED, Haggle.OFFER_HAGGLED);
		HeldBack.register();
		// 0.7.73: guards are downed, not killed: they crawl or lie there, can be disarmed, never looted (before
		// Pickpocket and the villager screens, whose right-click on them it takes); 0.7.130: the downed state itself is
		// Jaymo's Powers' now (read by its scoreboard tag), this keeps the tending and the disarming
		Downed.register();
		// (0.7.473) guards unmask the downed and strip costumed bodies in their towns
		Unmasking.register();
		// 0.7.102: clerics are barber-surgeons, taverns and festivals sell drink (Powers' and Kitchen's wares by id, before
		// the villager screens open, so the trades are there when they do)
		Remedies.register();
		OwnWants.register();
		// (0.7.383) what is beyond a player's world tier isn't offered to them (before the smiths grade what is left)
		TierGate.register();
		// (Andy, 2026-11-06) what is beyond a player's tier is hidden from JEI and the recipe book until reached or found
		TierHiding.register();
		// a realm's smiths sell better-forged gear to those it thinks well of (with Jaymo's Powers)
		GradedTrades.register();
		// (Andy, 2026-12-18) and a rich kingdom's armourers sell siege engine plans
		SiegePlanSales.register();
		// 0.7.85: a disarmed guard draws a sidearm or goes for a weapon on the ground
		Rearm.register();
		// ranged NPCs' sidearms, and what they carry shown on their bodies
		Sidearms.register();
		// (Andy, 2026-12-17) an archer up close swipes with the bow once or twice, then draws its sidearm
		CloseBows.register();
		Holsters.register();
		// NPCs' pockets: a search screen on the downed, dropped when they die
		NpcPockets.register();
		PocketSearchMenu.register();
		BodySearch.register();
		// 0.5.50: pickpocketing (before Quests, whose sneak-use on a villager it takes from behind)
		Pickpocket.register();
		Casting.register();
		GunAim.register();
		DeepbornSigns.register();
		RogueGambits.register();
		ChestNoise.register();
		// footsteps wolves and guards hear: louder running, on gravel or metal, in plate; quieter sneaking, crouched or crawling
		Footsteps.register();
		// echoes for the layered sounds (Soundscape)
		Soundscape.register();
		// 0.7.234: locked loot chests and the Pin and Rotary lockpicking games (and its attachment)
		LOGGER.debug("lock attachment: {}", Lockpicking.LOCK);
		Lockpicking.register();
		// a broken Lootr chest spills its shares as a random roll instead of losing them
		SpiltLoot.register();
		// (0.7.497) locks and keys: fitted locks, night locks on townsfolk's homes and shops, the key ring (and their attachments)
		LOGGER.debug("locks attachments: {} {} {}", Locks.LOCKS, Locks.WORN_KEYS, NightLocks.INDEX);
		LOGGER.debug("home traps attachment: {}", HomeTraps.LAID);
		Locks.register();
		// (where things came from, stolen marks, heirlooms, the strongbox)
		Provenance.register();
		StolenGoods.register();
		Banishments.register();
		GuardSearches.register();
		// Andy's realm cells: a cell block under every realm's seat, its jailer and key; villages keep their pit (and its attachments)
		LOGGER.debug("gaol attachments: {} {}", Gaols.GAOLS, Gaols.KEY_GONE);
		Gaols.register();
		GaolStair.register();
		CourtWhips.register();
		GuardDuty.register();
		// held before the punishment: the charge sheet, the walk in, the evidence chest, the hearing and its paper, lashes, stocks
		LOGGER.debug("hearing attachments: {} {} {} {} {} {} {} {} {}", Hearings.SHEET, Hearings.SAW, Hearings.GONE, Hearings.HUSHED,
			Hearings.HELD, Hearings.WELTS, Hearings.KEPT, Hearings.ESCAPES, Hearings.CROOKS);
		LOGGER.debug("brand attachments: {}", Brands.BRANDED);
		Hearings.register();
		// broken out: escapes found on the rounds, freeing others, the law's ways out, cell talk, and the work that asks for it
		LOGGER.debug("breakout attachments: {} {} {} {} {} {} {}", Breakouts.SLIPS, Breakouts.FREED, Breakouts.SPOKEN_FOR, Breakouts.CROOKS_SPOKEN,
			Breakouts.BEGGED, JailQuests.WRONGED_HELD, JailQuests.KIN_ASKED);
		Breakouts.register();
		CellTalk.register();
		JailQuests.register();
		// works of art: the painter and their studio, works on rich walls, lifting them, selling them (and their attachments)
		Artworks.register();
		Easel.register();
		Painters.register();
		// statues and the sculptor who carves them (Andy's Legacy of Iberia pick m1)
		Statues.register();
		Sculptors.register();
		HungWorks.register();
		PaintingTheft.register();
		EaselPainting.register();
		LOGGER.debug("art attachments: {} {} {} {} {} {} {} {}", Artworks.HANG, Artworks.FAME, Painters.LAST, Painters.COMMISSIONS, HungWorks.DONE,
			ArtDealing.NEXT, ArtDealing.JOBS, PaintingTheft.SWAPS);
		LOGGER.debug("sculptor attachments: {}", Sculptors.LAST);
		Heirlooms.register();
		Strongbox.register();
		NightLocks.register();
		ShopWindow.register();
		Storefronts.register();
		CityStalls.register();
		CaravanHall.register();
		NameCards.register();
		HomeTraps.register();
		// 0.7.126: crooks among the villagers (theft, muggings, arson, pickpockets, scams) and their attachments
		LOGGER.debug("crook attachments: {} {} {}", Crooks.CROOK, Crooks.NOTORIETY, Crooks.HOME);
		Crooks.register();
		// a villager who cried out tells you why if you ask, or brings it up first
		Outcry.register();
		NightTrouble.register();
		NightBurglars.register();
		SignalBrazier.register();
		Sketches.register();
		HotRuns.register();
		SkyCrown.register();
		VigilanteTrials.register();
		// 0.7.126: the guards arrest crooks and march them to the ruler for judgment
		Arrests.register();
		OldAge.register();
		GuardCries.register();
		TownCrier.register();
		BuildNews.register();
		CrierGrudges.register();
		// 0.7.211: the underworld: Pmeh and Shash bricks, speakeasies, dice, busts and the cells (their attachments)
		LOGGER.debug("underworld attachments: {} {} {} {} {}", Underworld.DENS, Underworld.FOUND, Busts.OFFENCES, Busts.CHARGES, Busts.JAILED);
		Underworld.register();
		// 0.7.224: the den's bookie (wars and pit fights) and its fight pit (and its attachment)
		LOGGER.debug("fight pit attachments: {} {} {} {} {}", FightPit.PITS, FightPit.RECORD, FightPit.HELD, FightPit.BOXER, FightPit.LAST_BOUT);
		Bookies.register();
		FightPit.register();
		// 0.5.52: the skill tree (Survival, Stealth, Strength), alignment and renown, and their attachments
		Skills.register();
		// (0.7.353) Might and Packhorse ease hauling bodies in Kitchen
		KitchenCompat.registerBrawn();
		KitchenCompat.registerBloodWriting();
		KitchenCompat.registerButcherLiking();
		// Kitchen's water quality: fouler with the world tier, townsfolk warn you off foul water, Rangers read it
		FoulWater.register();
		// (Andy's water picks: clean wells and fouling them, springs; water spared, sold and given; water in the townsfolk's days)
		Wells.register();
		WaterAsks.register();
		WaterChores.register();
		// (Andy's leather picks: tanners and hide trade, a tanner's round)
		LeatherTrade.register();
		TannerWork.register();
		// (0.7.381) Weapon Forms: forms learned by practice, the forms loadout (once the Five-Art Belt), the Battle Stance (and its attachment)
		com.jaymoskingdoms.forms.Forms.register();
		LOGGER.debug("forms attachment: {}", com.jaymoskingdoms.forms.Forms.BOOK);
		LOGGER.debug("skill attachments: {} {} {} {}", Skills.PROGRESS, SurvivalSkill.LAST_STAND, Renown.TITLE, Renown.KNOWN);
		LOGGER.debug("will attachments: {} {} {}", Will.ROAR_READY, Will.REFUSE_READY, WillClash.READY);
		// the Solmeri's golden arms, and their kin
		SolmeriKin.register();
		GoldenHand.register();
		DobsWall.register();
		HayYard.register();
		Steading.register();
		Gravitas.register();
		GravitasPlayers.register();
		// the plague that eats the Solmeri's strength, its blood samples and its brewing
		Scourge.register();
		SolmeriFlight.register();
		WhatHere.register();
		LOGGER.debug("gravitas attachments: {} {} {} {} {}", GravitasPlayers.GROWTH, Gravitas.GRAVITAS, Gravitas.BROKEN, Gravitas.STATE, Gravitas.LODESTONE);
		LOGGER.debug("valor attachments: {} {} {} {} {} {}", Valor.VALOR, Valor.STATE, ValorFolk.SEEN, ValorFolk.TOLD, ValorFolk.LED, ValorFolk.AWED);
		// 0.6.0: player classes (picked on first joining; a Writ of Rebirth unmakes the pick) and their attachments
		Classes.register();
		// (Andy's Skill Tree picks) the Orb of Forgetting, which gives every point back
		ForgettingOrb.register();
		ClassTrees.register();
		TreePerks.register();
		// (RPG Series patch 1) Wizards', Archers' and Rogues & Warriors' spells only for their classes
		RpgSeriesGate.init();
		// (Andy's picks, 2026-12-13) talking is Kitchen's interact key too
		ContextLines.registerInteract();
		// (0.7.550) Weapon Forms on the RPG Series skill bar
		com.jaymoskingdoms.forms.FormSkills.init();
		// the Mage's storm (Stormcaller's spells, wands and staves, the shock), and the shock without Spell Engine too
		com.jaymoskingdoms.storm.StormSpells.init();
		LOGGER.debug("class attachments: {} {} {} {}", Classes.CLASS, Classes.WRIT_BOUGHT, ClassesSeen.SEEN, ClassesSeen.TOLD);
		// 0.7.57: heritage (Origins remade: picked between MCA's destiny and the class) and its attachment
		Heritage.register();
		// (heritage faces, 2026-12-11) a Stoneborn's stones grow back and are trimmed with a pickaxe
		StoneGrowth.register();
		StoneSense.register();
		// (Mythos c2) the Thief's Smoke Screen, the Tinkerer's Siege Mark, the fire Sorcerer's volley and flame shot
		ScreenGlow.register();
		SmokeScreen.register();
		SiegeMark.register();
		FireVolleys.register();
		// 0.7.82: world tiers (after Apotheosis's): each player's chosen difficulty, foes near them take it (its attachments)
		LOGGER.debug("world tier attachments: {} {} {} {} {}", WorldTiers.TIER, WorldTiers.PROGRESS, WorldTiers.CHANGED, WorldTiers.MOB_TIER,
			WorldTiers.FLOOR);
		WorldTiers.register();
		// /maxworld: the world at its top tier with nothing held back, for testing (its attachments)
		LOGGER.debug("max world attachments: {} {}", MaxWorld.ON, MaxWorld.BEFORE);
		MaxWorld.register();
		Rematches.register();
		HarshLands.register();
		// Hostile Mobs Improve Over Time's levels follow the world tier, not play time
		HostileMobsTiers.register();
		// (0.7.386) star-touched foes on Jaymo's Powers' far worlds (its attachment)
		LOGGER.debug("star-touched attachment: {}", StarTouched.STAR);
		StarTouched.register();
		RustStorms.register();
				// (0.7.381) the ground changes under each rung, and the Rung Journal hints at them (their attachments)
		GroundChanges.register();
		com.jaymoskingdoms.journal.RungJournal.register();
		// (0.7.425) Havens patch 1: the tribes and their grudge, the pedlar, the bestiary
		Tribes.register();
		Pedlars.register();
		Bestiary.register();
		// Field Guide (in Powers' pack): our chapters, and the guide tied to Rangers, Druids and everyone
		com.jaymoskingdoms.fieldguide.FieldGuide.init();
		AlchemistJournal.register();
		// (0.7.490) Hordes, Orc war journals: the journals orcs and goblins leave, the data books, the Lore Codex that keeps them
		WarJournal.register();
		LoreCodex.register();
		LoreBooks.register();
		com.jaymoskingdoms.films.LoreFilms.register();
		com.jaymoskingdoms.films.BossIntros.register();
		com.jaymoskingdoms.films.PlaceIntros.register();
		// great foes' themes (stems mixed on the player's own side) and the trophy stand
		com.jaymoskingdoms.music.FoeThemes.register();
		com.jaymoskingdoms.music.Skirmishes.register();
		// the music of the places (Medieval Music pack tracks, played on the player's own side) and a tavern's bard
		PlaceThemes.register();
		Bards.register();
		com.jaymoskingdoms.trophies.Trophies.register();
		// (0.7.426) Havens patch 2: the ogre outposts and holds, bog iron, crippling blows
		OgreHolds.register();
		BogIron.register();
		// the Mohknee tribes' red ironstone and its iron (structures-4-mohknee)
		RedIronstone.register();
		MohkneeGear.register();
		CripplingBlows.register();
		Trials.register();
		Captains.register();
		SwornCaptains.register();
		InBalming.register();
		Spoils.register();
		HavenGates.register();
		HavenWares.register();
		// the glow-woods: giant fungi, fungal woods and fairy rings (ported from Spore & Stem), and the Sylvan havens' share
		com.jaymoskingdoms.glowwood.GlowWoods.register();
		GlowWoodHavens.register();
		// their creatures: sporelings, trufflers, glowmoths, the old woods' mimicaps and bloatshrooms, the spore-rot's shamblers and the Myceliarch
		com.jaymoskingdoms.glowwood.creatures.GlowCreatures.register();
		GlowHavenLife.register();
		Allays.register();
		// (0.7.490) Havens expand: their works, land and sworn order
		HavenGrowth.register();
		// (0.7.490) Hordes patch 3: bent ingots, the camps' jobs, food and hoards, their market
		BentIngots.register();
		// (0.7.490) Currencies: the realms' coins and their money-changers
		Currencies.register();
		HordeEconomy.register();
		// (0.7.491) Hordes patch 4: the greenskin king city (warpath, tribute pacts, the horde oath)
		HordeCity.register();
		GreenMarket.register();
		// village mods patch 8: the swamp goblins' blocks, their stilt villages, and the goblin band
		SwampBlocks.register();
		GoblinBands.register();
		SwampGoblins.register();
		BorderClashes.register();
		TribePacts.register();
		Tails.register();
		GreenskinLife.register();
		RaisedPeoples.register();
		FrostPrison.register();
		HeritageWheel.register();
		SorcererJump.register();
		FrostTech.register();
		LOGGER.debug("heritage attachments: {} {} {}", Heritage.HERITAGE, FrostPrison.LAST, FrostTech.FITTED);
		// (0.7.262, Andy's NOEA picks) the Divine-born, the Bio-built (its forms), the Rubber-folk and the held heritage key
		LOGGER.debug("bio-built and rubber-folk attachments: {} {} {} {} {} {} {} {} {} {} {}", BioBuilt.FORM, BioBuilt.WORTH, HeritageHold.ABSORBING, RubberFolk.ADOPTED,
			RubberStomach.STOMACH, RubberStomach.MASS, RubberStomach.INSIDE, RubberStomach.HOLDING, RubberStomach.SAFE, RubberNewborns.BOUND_FOR, RubberNewborns.ESCORT);
		HeritageHold.register();
		DivineBorn.register();
		Swarms.register();
		BioBuilt.register();
		RubberFolk.register();
		RubberStomach.register();
		// 0.7.214: heritage variants, three looks to every heritage (and its attachment)
		LOGGER.debug("heritage variant attachment: {}", HeritageVariants.VARIANT);
		HeritageVariants.register();
		// (Andy's heritage paths picks) what a blood grows into as you live it
		HeritagePaths.register();
		// (0.7.486) sea-blooded Tideborn whose heads or backs are their own shape wear no helmet or chestplate
		SeaBodies.register();
		// 0.7.216: the life story, a newcomer's heritage, class, power and start told as their past (and its attachment)
		LOGGER.debug("life story attachment: {}", LifeStory.STORY);
		LifeStory.register();
		Doppelgangers.register();
		// 0.7.381: the village start's village takes you in, whatever your blood (and its attachments)
		LOGGER.debug("story home attachments: {} {}", StoryHomes.HOME, StoryHomes.PENDING);
		StoryHomes.register();
		// 0.7.412: the hard roads (still in chains, sentenced, evicted, cast out) and their attachments
		LOGGER.debug("story hard attachments: {} {} {}", StoryHard.SHACKLE, StoryHard.EVICTED, StoryHard.CAST_OUT);
		StoryHard.register();
		// (Andy, 2026-12-23) the Cast Out road empties Ember's Atlas too: a hidden effect its rules read (Unmapped)
		Unmapped.register();
		// (0.7.524) left for dead by thinking killers: taken captive, gear worn or buried (Powers' death by cause)
		Captors.register();
		CaptiveConduct.register();
		// (Andy, 2026-11-19) downed near barbarians: bound and taken to their camp, not finished
		TakenAlive.register();
		Shackles.register();
		CaptiveTips.register();
		// (Andy, 2026-12-03) more to do while held: the camp's rounds away, talk with fellow captives, bare hands at the bonds
		CaptorRounds.register();
		CampNights.register();
		CampLoot.register();
		HuntingParties.register();
		// (Andy's camp posts picks) a barbarian camp's lookouts, gate, pickets and palisade walk, and its wider patrols
		CampPosts.register();
		CampLayouts.register();
		CampPatrols.register();
		// (Andy's camp raid picks) raids with the camp's own band, raids nobody sees, and the band's outings for wood, food and water
		CampRaiders.register();
		CampOutings.register();
		// (Andy, 2026-12-03) a tracking party on a loose captive's trail, led by the watch beast
		CampChase.register();
		CaptorTalk.register();
		FeignSick.register();
		CaptiveOutings.register();
		PrisonTalk.register();
		// (Andy, 2026-12-03) a captive calling for help, and the road patrols that might hear it
		CallForHelp.register();
		CaptiveHands.register();
		// (Andy, 2026-12-06) a captive keeping their place is brought food and water by their captors
		CaptiveRations.register();
		CaptiveCare.register();
		// (Andy, 2026-11-08) tombs and other #jaymoskingdoms:no_build_dungeons structures: no digging or building inside
		NoBuildDungeons.register();
		// the Stormborn Tomb (MIT port): a barrow over a tomb, laid out by its own structure type
		StormbornTomb.register();
		com.jaymoskingdoms.dungeon.TombHall.register();
		com.jaymoskingdoms.traps.Runes.register();
		// (0.7.573) or taken in by a village that thinks well enough of them
		Shelter.register();
		// (Andy, 2026-12-18: "more wakeup variety in overworld") who else finds one left for dead or out cold
		Wakeups.register();
		Hollows.register();
		// (0.7.643) and the blight that turns one slowly, and the death mid-turn that finishes it
		HollowBlight.register();
		// (2026-11-14) and townsfolk who see one risen Hollow react to it, once each (and its attachment)
		LOGGER.debug("hollow sighting attachment: {}", HollowSighting.RISEN);
		HollowSighting.register();
		LOGGER.debug("pallid seen attachment: {}", PallidHollows.SEEN);
		PallidHollows.register();
		HollowCaptains.register();
		// the Skeleton Lord's curse: the only way to rise a skeleton (and its attachment)
		LOGGER.debug("skeleton curse attachment: {}", SkeletonCurse.CURSED);
		SkeletonCurse.register();
		// 0.7.414: the kit roads (the heirloom blade, the pup) and the watch recruit's manacles
		LOGGER.debug("story kit attachments: {} {}", StoryKit.HEIRLOOM_DUE, StoryKit.PUP);
		StoryKit.register();
		// 0.7.420: flaws for points, hard-road options, starting from nothing (and their attachments)
		LOGGER.debug("flaw attachments: {} {} {}", Flaws.TAKEN, Flaws.GIVEN_UP, Flaws.PENDING);
		Flaws.register();
		// 0.7.418: a life's aim for every road, and the road deeds record
		LifeAims.register();
		// 0.7.419: roads earned by deeds (and the roads a player took)
		RoadLocks.register();
		Manacles.register();
		StoryGround.register();
		// 0.7.452: the land round a new arrival made ahead in the background
		ArrivalGround.register();
		// 0.5.19: a boss's bar shows only to the players who've hit it
		BossBars.register();
		// 0.7.492: a boss's posture: worn by blows, broken to a kneel and a riposte
		BossPosture.register();
		FighterPosture.register();
		CritPower.register();
		BossTurns.register();
		BeastLairs.register();
		BloodWakes.register();
		// 0.7.492: knowledge: the boss ladder that opens anvils, smithing, enchanting, the higher arts and the End
		Knowledge.register();
		TreeLocks.register();
		// 0.3, war: declarations, war parties, banners, peace (and its attachment)
		LOGGER.debug("war attachment: {}", WarData.WARS);
		LOGGER.debug("great wars attachment: {}", GreatWars.LEDGER);
		Wars.register();
		// (0.7.519) treaties, envoys, the ruler's desk, elections and regencies
		Treaties.register();
		RealmLaws.register();
		Envoys.register();
		DiplomacyNet.register();
		Elections.register();
		// 0.7.65: a realm at war is on alert: bells, sandbags round the seat, civilians hiding from a war party (and its attachment)
		Sandbags.register();
		// carpentry (after Better With Mods): timber trim, benches and tables, wattle panels
		com.jaymoskingdoms.carpentry.Carpentry.register();
		// trade signs over a town's workplaces, the firsts the song stones cut and the journey book that keeps yours
		TradeSigns.register();
		Firsts.register();
		// the blossom land's building blocks: shoji, tatami, plaster, lacquer, lanterns, thatch, the ward rope
		com.jaymoskingdoms.blossomland.BlossomBlocks.register();
		// 0.7.440: props: scarecrow, gravestone, lamp post, candle stand, plushies, planters
		com.jaymoskingdoms.props.Props.register();
		LOGGER.debug("war alert attachment: {}", WarAlert.RAISED);
		WarAlert.register();
		// 0.4, combat: Better Combat's weapon moves for humanoid mobs, and folk's sidestep (only with Better Combat)
		MobCombat.register();
		com.jaymoskingdoms.fight.tactics.FightRules.register();
		Duellists.register();
		com.jaymoskingdoms.fight.tactics.ClosingLunge.register();
		// (0.7.105) Just-In COMBAT's ideas, our own way: shields raised, blades that clash
		MobShields.register();
		MobParry.register();
		BladeClash.register();
		Speech.register();
		// (0.7.454) the Interact page's actions, sent ahead of MCA's screen
		InteractActions.register();
		// 0.7.332: proximity chat (typed chat heard only nearby) and voice-changer masks (payload before any receiver)
		ProximityChat.register();
		VoiceMasks.register();
		// 0.4.1: ATi Structures' above-ground buildings in compounds (only with ATi loaded)
		AtiCompounds.register();
		// underground rivers' lanterns, jungle pillar crowns, volcanic islands and lit lava tunnels
		TerrainFeatures.register();
		// (climate track E) the steam valley, ashlands, salt pans and steppe: their blocks, features and the cold steppe night
		com.jaymoskingdoms.lands.Lands.register();
		com.jaymoskingdoms.volcanic.Volcanic.register();
		com.jaymoskingdoms.savage.Savage.register();
		// kingdoms' seats the world generates whole: a castle with its square, garden, barracks and homes round it
		SeatCompounds.register();
		// a city wall round each seat compound and big Epic town as the world makes it
		CityWalls.register();
		CityGates.register();
		CitySallies.register();
		SiegeCamps.register();
		FallenCities.register();
		FreeCities.register();
		Isles.register();
		LostCastles.register();
		ReadySteadings.register();
		MapBuilds.register();
		HauntedManors.register();
		JungleCities.register();
		HighCitadels.register();
		CastleCourts.register();
		ShutSky.register();
		ShellWreck.register();
		ShellPrisoners.register();
		ShellDeep.register();
		ShellHunters.register();
		CourtWitch.register();
		PinkCastle.register();
		// the far places: their people, the seven realms in them, the rulers' meeting, and the ways there
		FarFolk.register();
		FarSites.register();
		FarRealms.register();
		HonorCity.register();
		HonorHints.register();
		Council.register();
		SwordSchool.register();
		QuietPlaces.register();
		FarTowns.register();
		WonHolds.register();
		Academy.register();
		Agnoia.register();
		// who lives in the castles cut from downloaded maps, and in Castle Shift's
		MapHolds.register();
		com.jaymoskingdoms.nether.NetherHolds.register();
		SteelWorks.register();
		CastleSeizures.register();
		// village mods 6, small structures: the tree sites (the hollow oak's hermit, the lookout's bandits, the hanging
		// tree's crows) and the changing maze under a necromancer's crypt (their attachments load with them)
		TreeSites.register();
		FieldCrows.register();
		com.jaymoskingdoms.harvest.WickedHarvest.register();
		CryptMaze.register();
		Catacombs.register();
		// and the druids' cave gardens, tended while their druid lives
		CaveGardens.register();
		EpicTowns.register();
		TownWakes.register();
		// 0.5: seats in the world's buildings (and their attachment); fiefdoms and camps in Grim Kingdoms' ruins (only with
		// Grim loaded), their builders clearing its rubble first (after Construction, whose brain it wraps)
		LOGGER.debug("hold attachment: {}", Holds.HOLDS);
		GrimSites.register();
		// Illager Structures' places (GPL v3, carried in this mod) and Andy's picks of who lives in them
		IllagerSites.register();
		ReapedHolds.register();
		RaiderGear.register();
		// (Immersive Pillagers picks) the illager caches' Reinforced Chest
		ReinforcedChest.register();
		// 0.5.1: a night slept through made up at once (building, fields), farmers, rulers' days out
		LOGGER.debug("warden attachment: {}", Wardens.WARDENS);
		// (0.7.225) players on the throne: usurpers, heirs by marriage, conquerors, founders (and their attachment)
		LOGGER.debug("crown attachment: {}", Crowns.CROWNS);
		Crowns.register();
		Nights.register();
		// (0.7.5) the night as a timelapse, and resting in bed awake (our own take on Sleeping Overhaul 2)
		Timelapse.register();
		BedRest.register();
		SharedBeds.register();
		FloorSleep.register();
		// (0.7.462) more healing: the infirmary cot, the shrine, and a healer's full treatment (and the shrine's attachment)
		Healing.register();
		Roost.register();
		// (0.7.17) placed torches burn down and go out (our own take on Realistic Torches)
		Torches.register();
		// coins tossed from the hand draw the villagers near to scramble for them
		CoinToss.register();
		Curiosity.register();
		StreetFolk.register();
		StreetSense.register();
		WeatherLife.register();
		StreetScenes.register();
		InnerLives.register();
		FestivalGames.register();
		SnowFights.register();
		SnowYards.register();
		SnowHands.register();
		MidwinterGames.register();
		Hush.register();
		Manners.register();
		Lanterns.register();
		Lamplight.register();
		// NPCs need light to see by: they fetch a torch or lantern for the dark, and the night watch always carries one
		NightLights.register();
		MoonWatch.register();
		BioFarmhand.register();
		// guards grow suspicious of a player they half make out or hear, and go to look (lit up in the dark)
		GuardWatch.register();
		// (Andy's stealth picks u1, u3, u4) who is noticing you and why you were seen; people show their wariness
		Noticers.register();
		Wariness.register();
		// (Andy's stealth picks s1, s3, s4, s5) looking up, lights going out, bodies thudding, each one's watchfulness
		LookUps.register();
		LightsOut.register();
		Watchfulness.register();
		KitchenCompat.hearLandings();
		// (Andy's stealth picks b1-b6, m1-m4, h1) bodies and blood found, a town's alert, searches like people's, on edge
		// after, looks remembered, the word of a trespasser passed on
		BodyFound.register();
		BodySuspects.register();
		TownAlert.register();
		SearchPlans.register();
		OnEdge.register();
		Looks.register();
		SpottedWord.register();
		MonsterWays.register();
		// medieval picks: lamps gutter in abandoned places, and the court wizards' everburning mote lantern
		GutteringLamps.register();
		MoteLanterns.register();
		// (0.7.17) spiders take after their biome (our own take on Spider Overhaul)
		// medieval picks: spider nests (the silk deeps, their egg sacs and the brood queen)
		com.jaymoskingdoms.wild.nest.SpiderNests.register();
		com.jaymoskingdoms.wild.SpiderKinds.register();
		// (0.7.97) every spider small (More Babies' sizes) and hunting with Yuka-style steering on Stormie's climbing
		com.jaymoskingdoms.wild.SpiderMinds.register();
		// small spiders squashed underfoot, bigger ones by a landing jump, and any of them dead to one blow
		com.jaymoskingdoms.wild.SpiderSquash.register();
		// spiders live where the webs are: they come out in dark cobwebbed places and cling in the webs
		com.jaymoskingdoms.wild.WebDwellers.register();
		com.jaymoskingdoms.wild.SnailSlime.register();
		// medieval picks: one a spider killed (or who died among spiders underground) wakes webbed up in their lair
		com.jaymoskingdoms.wild.SpiderLairs.register();
		com.jaymoskingdoms.wild.DevilsPalm.register();
		// spiders leave anyone webbed up, or kept in their lair, be till they're struck
		com.jaymoskingdoms.wild.SpiderKeep.register();
		// medieval picks: the old age's peoples (their ruined cities, sleeping rulers, temples and descendants)
		com.jaymoskingdoms.oldage.OldAge.register();
		// medieval picks: the mineshafts (Moog's Mineshafts Reimagined's, and the game's) worked, looted, shaken and haunted
		com.jaymoskingdoms.mineshafts.Mineshafts.register();
		com.jaymoskingdoms.deeptowns.DeepTowns.register();
		// GTNH patch 6: marked monsters (and captains' marked traits), and MCA's turned villagers who remember their trade (and their attachments)
		MarkedMonsters.register();
		// CC0 picks (MobGear): a datapack's mobgear/<mob> loot table dresses that mob as it spawns
		MobGearTables.register();
		TurnedVillagers.register();
		LOGGER.debug("marked and turned attachments: {} {}", MarkedMonsters.MARKS, TurnedVillagers.TRADE);
		com.jaymoskingdoms.wild.WolfStalkers.register();
		com.jaymoskingdoms.wild.StalkWays.register();
		com.jaymoskingdoms.wild.PredatorRanges.register();
		com.jaymoskingdoms.wild.Thinning.register();
		// 0.5.14: horses and wagons: mounted guards and archers for prosperous realms, a wealthy king's carriage, and the
		// fiefdoms' caravans to their kingdoms (and their attachment)
		Wagon.register();
		// 0.5.64: the richest kingdoms' cannons (their musketeers are Muskets, ticked by each guard)
		Cannon.register();
		ClockworkGolem.register();
		// (goblin extras) the engineer's hammer and its robot, the decoy, the mushroom ale
		GoblinRobot.init();
		GoblinDecoy.register();
		// a realm at war sends a scout drone after a stranger over its border
		ScoutDrones.register();
		DrunkGoblins.register();
		Golemworks.register();
		// (0.7.351) the Skeleton Lord, asleep in some of the rogue golems' lairs
		SkeletonLord.register();
		// (0.7.339) friendly war barrels, built through Golemancy (the goblin villages' own are hired by WarBarrel.hire)
		WarBarrel.register();
		// (0.7.333) rogue clockwork golems as dungeon mini-bosses (and their attachment)
		GolemLairs.register();
		Cannonball.register();
		com.jaymoskingdoms.sailing.ImpactFx.register();
		// the caravan guards' hand gun, firing the same ball
		Musketoon.register();
		// the guns before the musket (handgonne, arquebus) and the realms' gunners, by their purse
		GunBall.register();
		EarlyGuns.register();
		TaczPerks.register();
		// guns and airships a tuning key jams (Jaymo's Powers' implants)
		GunJams.register();
		// worn old armour under the ruins' sand, and the old battlefields
		WornRelics.register();
		// the siege engines a war party brings (SiegeTrain): the mangonel and its stone
		Mangonel.register();
		SiegeStone.register();
		// the field mortar a gun-keeping realm's war party brings beside its gun, and a player's own
		FieldMortar.register();
		// (Andy, 2026-12-18: Siegeworks' engines, our own) the siege engines players build: the trebuchet first
		SiegeEngines.register();
		SiegeBuilders.register();
		CityMending.register();
		com.jaymoskingdoms.powder.Explosives.register();
		// the Flame Avatars' Tinkerers' gun (nether/AvatarClasses)
		FireCannon.register();
		// (0.7.107) the pirate bombardiers' dynamite (the thrown stick and the item)
		Dynamite.register();
		Cannons.register();
		// (siege-wall-bolts) prosperous kingdoms' bolt throwers on their walls
		WallEngines.register();
		LOGGER.debug("caravan attachments: {} {}", Caravans.CARAVANS, Carriages.BOUGHT);
		Caravans.register();
		// (0.7.13) roaming pillager and merchant caravans (our own take on Pillager Caravans) and their attachment
		LOGGER.debug("roaming caravan attachment: {}", RoamingCaravans.LEDGER);
		RoamingCaravans.register();
		RoadTraders.register();
		com.jaymoskingdoms.tinker.TinkererWares.register();
		TinkererTower.register();
		TinkererLab.register();
		// (Andy, 2026-12-03) a downed legendary Warrior-born, spoken with, answers by temperament
		LegendaryParley.register();
		WonChampions.register();
		// plated carts and ambushes on the road (Black Panther k5); a saved settlement's thanks
		Convoys.register();
		SettlementThanks.register();
		// (0.7.9) King's Roads between settlements, kept to by cabs, rickshaws, rulers and caravans
		LOGGER.debug("road attachment: {}", Roads.ROADS);
		Roads.register();
		// village mods 6: an inn halfway along each long King's Road (and its attachment)
		LOGGER.debug("wayside inn attachment: {}", WaysideInns.INNS);
		WaysideInns.register();
		// (Andy 2026-11-25) starts built by hand, as an adventure map is (and their attachment)
		LOGGER.debug("written start attachment: {}", WrittenStarts.PLACED);
		WrittenStarts.register();
		LessonSteps.init();
		// 0.7.103: roads are quicker going, sand, snow and leaves slower
		RoadPace.register();
		LOGGER.debug("charted road attachment: {}", Milestones.CHARTED);
		Milestones.register();
		GhostlyCrossbow.register();
		Cavalry.register();
		Hitching.register();
		MakeWay.register();
		// people standing in one block are given room (Elbowroom)
		Elbowroom.register();
		OffRoofs.register();
		// 0.5.34: Jaymo's Equestrian, stage 1 (breeds, stats, gaits, stamina, courage, coats, war elephants) and its attachments
		com.jaymoskingdoms.equestrian.Equestrian.register();
		com.jaymoskingdoms.equestrian.MythicMounts.register();
		com.jaymoskingdoms.equestrian.WonderHorses.register();
		com.jaymoskingdoms.equestrian.Pegasi.register();
		// 0.5.46: Jaymo's Equestrian, stage 2 (bond and tack: trust, disciplines, tricks, needs, tack) and its attachments
		com.jaymoskingdoms.equestrian.Bonding.register();
		// 0.7.305: Jaymo's Equestrian, stage 3 (the herd: mares and stallions, orders, defending, the roster; riding extras; breed gifts)
		com.jaymoskingdoms.equestrian.Herding.register();
		com.jaymoskingdoms.equestrian.Mounted.register();
		com.jaymoskingdoms.equestrian.Riders.register();
		com.jaymoskingdoms.equestrian.BreedGifts.register();
		// (0.5.47) stables at work: boarding, the horse market, the farrier
		Stables.register();
		Races.register();
		Carriages.register();
		Rickshaws.register();
		Cabs.register();
		// (0.7.266) players' rides go by on the road screen
		Journeys.register();
		// 0.5.29: quests from villagers and kings, their caches and champions, relics (and their attachments)
		LOGGER.debug("quest attachments: {} {} {} {}", Quests.LOG, Quests.OFFER, Quests.MARK, QuestFoes.FOE);
		// 0.5.38: where newcomers and immigrants are from (skin tone by climate)
		LOGGER.debug("origin attachment: {}", SkinTones.ORIGIN);
		// 0.7.23: the Verdant World's villagers are Verdants (green skin, antennae; and its attachment)
		LOGGER.debug("verdant attachment: {}", Verdants.SHADE);
		Verdants.register();
		// villagers born into heritages (MCA's and the settlements' own folk), a Warrior-born's tail wrapped or cut
		VillagerHeritage.register();
		// (Andy 2026-12-03) folk out of their land's climate remark and are remarked on
		OutOfPlace.register();
		Fallen.register();
		// (Z Fighter beat sheet V1) a demon village's people and those who left it: ashen
		DemonFolk.register();
		// (Andy 2026-12-13) one who has just spoken in a story scene keeps its mood: no everyday line breaks it
		SceneMood.register();
		NpcKits.register();
		// (0.7.509) every villager and townsperson holds a faith (patron gods, patch 11a)
		LOGGER.debug("faith attachment: {}", Faiths.FAITH);
		Faiths.register();
		// (before Quests: using one of a tale's people is the tale's talk first)
		Tales.register();
		// (the journal's Past page and the town boards' finished work keep attachments of their own)
		LOGGER.debug("quest past and board work attachments: {} {}", QuestPast.PAST, BoardWork.DONE);
		QuestJobs.register();
		// (cutting captives free, and the wanted lying tied: what they say, by temper)
		LOGGER.debug("capture mood attachment: {}", Captures.MOOD);
		Captures.register();
		Overheard.register();
		Quests.register();
		// (0.7.530) a town's troubles ask for help; its shared projects are built by whoever gives (and their attachments)
		LOGGER.debug("town trouble and project attachments: {} {} {}", TownTroubles.TROUBLES, TownTroubles.DRY, TownProjects.PROJECTS);
		TownTroubles.register();
		TownProjects.register();
		// 0.5.50: the traveller's journal (book + map): quests, a map, reputations, on M
		Journal.register();
		JournalLog.register();
		// 0.7.649: what Jaymo's Powers' character menu asks for (the Faction tab, the Map tab's settlements)
		MenuNet.register();
		// the H menu's daily task, titles you wear and rewards held until claimed
		LOGGER.debug("daily task, worn title and held reward attachments: {} {} {}", DailyTasks.STATE, TitleChoice.WORN, Rewards.HELD);
		DailyTasks.register();
		TitleChoice.register();
		Rewards.register();
		Papers.register();
		// 0.7.55: tailors change your clothes for a fee (MCA's editor, clothing page only)
		Tailors.register();
		// hair grows, and a tailor cuts and dyes it (Andy's hair growth and salon picks)
		HairGrowth.register();
		HairSalon.register();
		BarberChair.register();
		HairStyling.register();
		HairErrands.register();
		HairBasket.register();
		// 0.5.39: the townsfolk come over to you: questions, quests, requests, bargains, news
		Approaches.register();
		PrivateWords.register();
		Witnesses.register();
		Shadowers.register();
		Suppers.register();
		TaleRumours.register();
		TaleWorries.register();
		TaleBooks.register();
		FireAsks.register();
		ErrandScenes.register();
		ErrandsAfield.register();
		BoardScenes.register();
		TaleScenes.register();
		NightPlay.register();
		TaleBeats.register();
		Glimpses.register();
		// 0.7.61: villagers react to your deeds (fires put out, lives saved, captives brought home)
		Deeds.register();
		Captives.register();
		StolenCrowns.register();
		// 0.7.381: veteran guards set drills that teach or rank up a Weapon Form (and its attachment)
		LOGGER.debug("guard drills attachment: {}", com.jaymoskingdoms.forms.GuardDrills.DRILLS);
		com.jaymoskingdoms.forms.GuardDrills.register();
		// 0.7.384: the fighting schools (joined, standing, mastery; their masks), their masters in the realms' halls, and the wizards' trials
		LOGGER.debug("school attachments: {} {}", com.jaymoskingdoms.forms.Schools.SCHOOLS, com.jaymoskingdoms.forms.WizardTrials.TRIALS);
		Stacked.register();
		com.jaymoskingdoms.forms.Schools.register();
		// who teaches Jaymo's Powers' boxing styles, and the kills their tasks ask for
		com.jaymoskingdoms.player.training.BoxingTeachers.register();
		// (Andy's Within picks) monks and fist teachers teach the Within; others mutter about it
		com.jaymoskingdoms.player.training.WithinTalk.register();
		// (Andy's Within picks) a guard or a monk trains with you, by hail
		com.jaymoskingdoms.player.training.TrainingPartners.register();
		com.jaymoskingdoms.forms.KneelCall.register();
		com.jaymoskingdoms.forms.Coaches.register();
		com.jaymoskingdoms.forms.Wasters.register();
		Yielding.register();
		YardLife.register();
		com.jaymoskingdoms.forms.FightManuals.register();
		Bathhouses.register();
		LOGGER.debug("manual attachment: {}", com.jaymoskingdoms.forms.FightManuals.LETTERED);
		com.jaymoskingdoms.forms.WizardTrials.register();
		SchoolHalls.register();
		// 0.7.385: schooled guards, honour duels, rival schools, festival bouts (Weapon Forms, patch 5; and the duel days' attachment)
		LOGGER.debug("duel days attachment: {}", com.jaymoskingdoms.forms.Duels.DAYS);
		LOGGER.debug("lesson ladders attachment: {}", com.jaymoskingdoms.forms.LessonLadder.LADDERS);
		com.jaymoskingdoms.forms.SchooledGuards.register();
		// (Andy's pick m5, 2026-12-16) veterans and masters use the Combat Arts and finishers now and then
		NpcArts.register();
		com.jaymoskingdoms.forms.Duels.register();
		com.jaymoskingdoms.forms.Styles.register();
		Levelled.register();
		Followers.register();
		CompanionRoster.register();
		Characters.register();
		// village mods patch 9: your own company
		Company.register();
		CompanyGroups.register();
		// the shared fighting brain, friend and foe (docs/Pawn-Plan.md)
		Comrades.register();
		Callouts.register();
		FieldMedics.register();
		BandLeaders.register();
		LeaderRule.register();
		// no knots of fighters: a fight among people takes turns, the rest hold off on a ring
		Turns.register();
		BreakOff.register();
		DangerSense.register();
		Passages.register();
		Detours.register();
		Hiding.register();
		PathProbes.register();
		Disembark.register();
		// (fighting AI patch 7) band styles: heavy blows and leaps, shield walls, a second arrow, rolls and two blades
		BandStyles.register();
		QuickOrders.register();
		// (Villager Legion pick c3) the recall horn: everyone of yours far and wide comes to you
		RecallHorn.register();
		GuildHorn.register();
		// (Villager Legion pick c4) patrols that see a camp, a raid or a great foe send word back
		ScoutReports.register();
		// (pawn picks patch 2) holding a foe or pinning you, a leg up, readying and ambushes, grabbing loot mid-fight
		Grapples.register();
		LegUps.register();
		Ambushes.register();
		Scavengers.register();
		// (pawn picks patch 3) foe knowledge both ways, leanings that drift
		FoeLore.register();
		LeaningDrift.register();
		CatchingUp.register();
		Bonds.register();
		Specialties.register();
		Powderheads.register();
		Remarks.register();
		// easter-egg quips in an old knight's voice
		Quips.register();
		OldKnights.register();
		TableTalk.register();
		CampSuppers.register();
		// life round a camp's fire outside supper: sitting, talk, the spit
		Firesides.register();
		Hunters.register();
		TownHunger.register();
		Gestures.register();
		GroundSeats.register();
		Loans.register();
		Veterans.register();
		// (medieval picks) the troop ladder, formations and the shield wall, keeps in their holders' colours, the realms' map
		LOGGER.debug("troop attachments: {} {} {} {} {}", Ranks.RANK, Ranks.REALM, Ranks.CREST, KeepColours.FLOWN, GuardKit.KIT);
		LOGGER.debug("the Wroth's own: {}", WrothSoul.SOUL);
		Ranks.register();
		Formations.register();
		Sorties.register();
		KeepColours.register();
		RealmMap.register();
		// which life each player is on, so a new one starts with a blank map (the client's EmbersLives)
		LifeMarks.register();
		QuestMarks.register();
		BandTallies.register();
		Wayfinding.register();
		RivalParties.register();
		PackUse.register();
		// the water and medicine people carry (and drink), and what chests hold of it
		PackWater.register();
		SurvivalLoot.register();
		Parleys.register();
		Possession.register();
		Murmur.register();
		Masterless.register();
		Menace.register();
		TwinbladeSmiths.register();
		ChromedFolk.register();
		// (Cogtail picks) the Frostborn who built themselves a tail
		Cogtails.register();
		IronVeins.register();
		Mourning.register();
		com.jaymoskingdoms.forms.Rivals.register();
		com.jaymoskingdoms.forms.Bouts.register();
		// 0.7.109: each villager remembers each player (gifts, trades, crimes, rescues...), and the chat AI is told (and its attachment)
		LOGGER.debug("memory attachment: {}", Recollections.MEMORIES);
		Recollections.register();
		PeopleLedger.register();
		Foes.register();
		SparedMemory.register();
		Funerals.register();
		FoeHabits.register();
		Truces.register();
		Sides.register();
		Missed.register();
		ForgottenLives.register();
		SharedHistory.register();
		Offers.register();
		BubbleTalk.register();
		CutTalks.register();
		// 0.7.523: hidden trust, respect and warmth; talks that matter; promises villagers hold you to
		LOGGER.debug("promise attachment: {}", Promises.PROMISES);
		Bearings.register();
		Talks.register();
		GearTalk.register();
		Promises.register();
		// (0.7.454) asking the way in town
		Directions.register();
		// (Andy 2026-12-18, picks h1-h4) Ask the Way: Your Home, and freed captives who've lost their way
		HomeWay.register();
		// (0.7.498) emeralds or coin: asked, and said unasked
		MoneyTalk.register();
		Rescues.register();
		// (Andy 2026-12-15) conversations on their mind, and why the downed went down
		DownCauses.register();
		TalkThreads.register();
		CauseErrands.register();
		Swoons.register();
		WarRearguard.register();
		// (0.7.594) villagers come to a player passed out from hunger or thirst
		FaintWakers.register();
		// 0.7.186: every humanoid's own temperament (and its attachment)
		LOGGER.debug("temperament attachment: {}", Temperaments.TEMPERAMENT);
		Temperaments.register();
		TemperamentWays.register();
		// (0.7.622, Rivals patch 7) brutal kills scare the rest
		Dread.register();
		UnburiedReactions.register();
		Bloodshed.register();
		PlayerTemperaments.register();
		// (0.7.509) the eight patrons, favour and blessings
		LOGGER.debug("patron attachment: {}", Patrons.STATE);
		LOGGER.debug("castle court attachments: {} {} {}", CastleCourts.COURTS, CastleCourts.COURTIER, CourtWitch.HERE);
		LOGGER.debug("far places' attachments: {} {} {} {} {} {} {} {} {} {} {}", FarFolk.ROLE, FarFolk.STOCKED, FarSites.SITES, FarPlaces.KNOWN, Council.STATE,
			SkyCouncil.STATE, SwordSchool.BESTED, QuietPlaces.VISITED, QuietPlaces.BATHED, Academy.STUDY, Agnoia.SHUT);
		LOGGER.debug("honor city attachments: {} {} {} {}", HonorCity.STATE, HonorCity.SQUIRE, HonorCity.KNIGHT, HonorHints.HEARD);
		LOGGER.debug("pink castle attachments: {} {} {} {}", PinkCastle.HOMES, PinkCastle.PERSON, PinkCastle.GRUDGE, PinkCastle.TAKER);
		Patrons.register();
		// (0.7.535) every patron's ten commandments, and the Truth's folk keeping its own
		Commandments.register();
		// (Andy, 2026-12-12) the patrons' books: on their followers and in the world's chests
		PatronBooks.register();
		// the hidden karma meter under spirits, patrons and vampires
		Karma.register();
		DeedWords.register();
		// (Andy's picks A1, A2, E3, E13) Karma's marks on you, purity, and two more opinions of you
		KarmaMarks.register();
		Purity.register();
		Opinions.register();
		// (0.7.581) patron wrath and grace, the cast-out
		PatronWrath.register();
		CastOut.register();
		// (Andy, 2026-12-27) what folk make of a player who drinks from the dead or eats them
		DeadEaters.register();
		Rites.register();
		Sermons.register();
		Services.register();
		FaithMutters.register();
		RealmFaiths.register();
		RealmGifts.register();
		Names.register();
		// (0.7.518) patron gods, part (c): the champions and their temples
		PatronChampions.register();
		Temples.register();
		// the patrons' colossi: the three sworn callings' strike, and the hunt for commandment breakers
		com.jaymoskingdoms.colossus.Colossi.register();
		// 0.7.218: villagers who awaken to a power (Jaymo's Powers fights with it)
		GiftedFolk.register();
		CostumedFolk.register();
		GiftTales.register();
		// 0.7.20: tongues by region; only simple dealings with folk whose tongue you don't speak (and its attachments)
		LOGGER.debug("tongue attachments: {} {}", Languages.HOME, Languages.LEARNED);
		Languages.register();
		// the illager tongue, learned from their writings, banners, paintings and holds, and talking with illagers once you know it
		IllagerTongue.register();
		// Alex's Caves: its cave biomes mostly under Mohknee, and cave maps that reach that far
		AlexsCavesCompat.register();
		// the wild Tideborn: in Alex's Abyssal Chasm and in Underwater Village's drowned villages
		ChasmTideborn.register();
		IllagerHolds.register();
		BlastMend.register();
		// (Andy's destruction picks) a player's blasts on a town answered, and a seat's own plan
		Strikes.register();
		SeatPlans.register();
		GlassMend.register();
		Craters.register();
		WardMend.register();
		WetCreepers.register();
		AnimalFright.register();
		PowderMakers.register();
		CivicHalls.register();
		RecruitingHalls.register();
		IllagerTalk.register();
		// (0.6.9) tag, little ones, daily routines, suspicion in their homes
		Tag.register();
		Families.register();
		Routines.register();
		BellTime.register();
		GuardBeats.register();
		HomelessNights.register();
		Newcomers.register();
		Panics.register();
		Vigils.register();
		SelfPreservation.register();
		FightToSafety.register();
		// (Andy's Homesteads picks, 2026-12-10) farmstead households get a day of their own, and go to market
		Steadings.register();
		SteadingTrips.register();
		Lumberjacks.register();
		Trappers.register();
		SteadingRounds.register();
		Beekeepers.register();
		Prospectors.register();
		Foragers.register();
		Seams.register();
		Courses.register();
		ErrandWork.register();
		HomeErrands.register();
		Chimneys.register();
		KitchenHands.register();
		SitDownTalks.register();
		Overhearing.register();
		// villagers' hunger, thirst and boredom, which pick what they do next
		Needs.register();
		// what villagers see round them that they could do something with, scored by their nature and needs (and its dev view)
		Surroundings.register();
		// villagers making their rooms work: clearing what boxes them in, setting up the job block their trade lacks in an empty shop
		Homemaking.register();
		// talk between people readable: one colour per talk for every side's box, arms acting out the words
		Chats.register();
		// a villager that can't pay for its job block pleads to its ruler, at court or in the street
		Pleas.register();
		// villagers left standing still for minutes: written to the log, then sent on their way
		Unstick.register();
		// humanoids stranded on a roof or a ledge climb down
		Stranded.register();
		// 0.7.19: villagers' regard for one another, and the meetings it makes (fights to hugs) (and its attachment)
		LOGGER.debug("regard attachment: {}", Neighbours.REGARD);
		Neighbours.register();
		// 0.7.21: grudges: villagers who hate another set you on them (a beating, or a lure into an ambush)
		Grudges.register();
		Trespass.register();
		// 0.7.46: after Village Life: festival days, village cats and dogs, couriers, hunger and weariness (their attachments)
		LOGGER.debug("village life attachments: {} {}", Festivals.CALLED, Pets.VILLAGE_PET);
		Feasts.register();
		Festivals.register();
		MoonFestival.register();
		// the blossom folk's fields, dug up by boar and planted again
		Paddies.register();
		Pets.register();
		// the hunter's pack and bow (their attachments)
		LOGGER.debug("hunter attachments: {} {}", HunterPack.PACK, HunterBow.CREDITS);
		HunterPack.register();
		HunterBow.register();
		// the settler's kit (farmer and smith perks, the field forge, the lord's rally) and the crews of the camps (their attachments)
		LOGGER.debug("crew attachments: {} {}", Crews.CREW, Crews.BOSSES);
		SettlerKit.register();
		FieldForge.register();
		Rally.register();
		Crews.register();
		// 0.7.436: now and then a villager keeps a rare animal from far off, and brags about it
		RarePets.register();
		FairyWonder.register();
		// 0.7.201: letters, messenger pigeons and couriers across the land; the news by letter, not chat (and their attachments)
		LOGGER.debug("post attachments: {} {} {} {}", Couriers.ERRANDS, PigeonPost.FLIGHTS, Post.NAMES, Post.WAITING);
		Letters.register();
		Pigeon.register();
		PigeonPost.register();
		Post.register();
		Couriers.register();
		Spirits.register();
		// 0.5.37: sorcery: camps' shamans and necromancers, courts' wizards, the risen dead, spell scrolls (and the thralls' attachment)
		Arcana.register();
		SoulJars.register();
		// the elemental spell tomes: left-click bolts, a loaded page on right click
		Tomes.register();
		// (casters who fight with a tome)
		TomeCasters.register();
		// a forbidden rite of blood magic: a captive made into a great foe (and its attachment)
		BruteRite.register();
		LOGGER.debug("thrall attachment: {}", Thralls.TAG);
		Thralls.register();
		Sorcery.register();
		// 0.5.62: the villager on a floating island is a hermit wizard with a story
		Hermits.register();
		// 0.7.384: star charts for sale, and lights in the sky in the Tidings
		StarFolk.register();
		SkyLetters.register();
		HermitCaller.register();
		HermitFire.register();
		SkyCriers.register();
		SkyBelief.register();
		PatrolLetters.register();
		HermitGunner.register();
		SkyWatchCommand.register();
		// (Solar day 8) the almanac's tides and the Tideborn elders' tide tables
		TideTables.register();
		// 0.7.547: some villagers know of the heavens overhead, and some try to get there
		Heavens.register();
		SkyFolk.register();
		SkyCourt.register();
		SkyUsurpers.register();
		SkyFerries.register();
		// the steam towns, their stalls and their airships (after SkyFerries: the airships chain its sky helm)
		SteamTowns.register();
		// the steam towns' gas lamps, lit at dusk
		GasLamps.register();
		SteamTrades.register();
		AircraftCompat.register();
		MachineryCompat.register();
		SteamHarnesses.register();
		SteamAirships.register();
		// (medieval picks) the sky: sky pirates' coves, realms' patrol airships, the bands' war drums, downed airships
		SkyPirates.register();
		AirPatrols.register();
		SkyFleets.register();
		SolmereShips.register();
		SolmereConquests.register();
		WarDrums.register();
		SkyWrecks.register();
		SkyTrades.register();
		Starfall.register();
		// the wild beasts after Better Animals Plus (0.5.55), spawning on their own since 0.7.526 (Encounters)
		com.jaymoskingdoms.wild.Wild.register();
		// monsters of legend after Fangs 'n Claws' list (0.5.56)
		com.jaymoskingdoms.monsters.Monsters.register();
		// (0.7.329) the second batch of Blockbench Workshop creatures
		com.jaymoskingdoms.beasts.Beasts.register();
		// the gritshell of the swamp mud pans and its extras (ported from Gritshell, MIT)
		com.jaymoskingdoms.gritshell.Gritshells.register();
		// Primal's deer, their antlers and the dreamcatcher (ported from Primal, MIT)
		com.jaymoskingdoms.primal.PrimalDeer.register();
		com.jaymoskingdoms.primal.PrimalEagles.register();
		com.jaymoskingdoms.primal.PrimalCassowary.register();
		com.jaymoskingdoms.primal.PrimalSnake.register();
		// Kingdoms' GeckoLib mobs: the barrow beetle (the example to copy) and the Stormborn Tomb's draugr
		com.jaymoskingdoms.inhabitants.Inhabitants.register();
		// Soulslike Weaponry's Decaying Kingdom in the Nether: its king, the Withered Demon and the kingdom's stone
		com.jaymoskingdoms.soulslike.Souls.register();
		com.jaymoskingdoms.bomd.Bomd.register();
		// the demon master's trial chambers under his hall (Powers' "Raised by a demon master" start)
		com.jaymoskingdoms.demontrials.NetherTrials.register();
		// Eternal Starlight's dimension: its stone, soil and lunar wood, the Starlight Forest, and the portal and orb that lead there
		com.jaymoskingdoms.starlight.Starlight.register();
		// The Graveyard (GPL-3.0, by finallion), folded in: its graveyards, crypts and haunted places, its undead and the
		// Corrupted Champion (com.jaymoskingdoms.graveyard; ids stay graveyard:*)
		new com.jaymoskingdoms.graveyard.fabric.GraveyardFabric().onInitialize();
		// the Elemental Titans (ported from Celestial Ascent): storm, frost, tide and magma, their sigils, shrine altars, drops, shrine maps and constellations
		com.jaymoskingdoms.titans.Titans.register();
		// the trade cities (ported from Celestial Ascent): their bank, market stalls, order boards, relic dealer and Titansmith
		TradeCities.register();
		// herald patterns for the loom (court, field, town, pilgrim), sold by cartographers and market stewards, borne in realms' arms
		HeraldPatterns.register();
		// the Lost Ender Empire (ported from Celestial Ascent): the Ruined Capital's sentinels and pylons, the Throne Colossus, the Ender Dragon's hearts
		com.jaymoskingdoms.empire.Empire.register();
		// the great foes above and beyond (ported from Celestial Ascent): the Aether's sanctums and the Void Sovereign's island over the End
		com.jaymoskingdoms.stars.Stars.register();
		// 0.7.137: the wind dragons (Notus first)
		com.jaymoskingdoms.dragons.Dragons.register();
		// 0.7.145: the Aether's remnants: monoliths and their four Giants, the first Giant's fall raising the world tier
		com.jaymoskingdoms.remnants.Monoliths.register();
		Encounters.register();
		Sightings.register();
		// 0.5.59: assassins: contracts on rulers and marked players, whispers, the attempt (and the contracts' attachment)
		LOGGER.debug("contract attachment: {}", Assassins.CONTRACTS);
		Assassins.register();
		// 0.6.6: lunar events (blood, harvest, blue moons) and Bad Omen grudges (their attachments)
		LOGGER.debug("moon and grudge attachments: {} {}", Moons.ROLL, Omens.GRUDGES);
		Moons.register();
		// zombie hordes: growing with the world's age and danger, biggest under a blood moon
		LOGGER.debug("horde day attachment: {}", HordeDays.ROLL);
		HordeDays.register();
		HordeLure.register();
		ZombieHordes.register();
		// mobs with no way to their target build, dig or smash one (hostile humanoids build)
		FindAWay.register();
		Omens.register();
		// 0.6.12: natural disasters, stage 1: storm fronts, tornadoes, the storm bell, weathervane and barometer
		com.jaymoskingdoms.disasters.Disasters.register();
		// 0.7.103: sinkholes: sand and gravel over nothing gives way under a player
		com.jaymoskingdoms.disasters.LooseGround.register();
		// 0.7.0: vampires: the Elder, the bite and the turned (their attachments)
		LOGGER.debug("vampire attachments: {} {} {}", Vampires.VAMPIRE, Vampires.BITTEN, Vampires.ELDER);
		Vampires.register();
		// the night's shapes for vampire villagers, and the Night Bleeder as one of them (Andy, 2026-12-01)
		NpcVampires.register();
		VampireAlarm.register();
		CrocWatch.register();
		// a taker hides among a village's people; its cellar; a night when anger spills over; a rope lead tied off on a post
		Takers.register();
		Unrest.register();
		CaptiveLeads.register();
		// a camp struck sends a runner to its fire to blow the horn, then patrols and defends until it's safe
		CampAlarm.register();
		Drummers.register();
		SquadCalls.register();
		CampRacket.register();
		// (the wild goose, its roast and its calls: Andy's migration picks)
		com.jaymoskingdoms.geese.Geese.register();
		Stakes.register();
		// 0.7.0: lycanthropy: the cursed change under the full moon (their attachments)
		LOGGER.debug("lycan attachments: {} {}", Lycans.CURSE, Lycans.FORCED);
		Lycans.register();
		// 0.7.0: players as vampires (by a bite) and werewolves (by ritual)
		VampirePlayers.register();
		VampireBlood.register();
		NightFlow.register();
		BloodPage.register();
		WerewolfPlayers.register();
		Devouring.register();
		// 0.7.66: the night's gifts for vampire and werewolf players (dash, groundpound, leap, howl, kin-sense, wings...;
		// their attachments)
		LOGGER.debug("night gift attachments: {} {}", NightGifts.GIFT, VampirePlayers.HALF_TURN);
		NightGifts.register();
		com.jaymoskingdoms.nightforms.NightForms.register();
		// the held dodge's bat cloud, for a vampire with a bat gift (its attachment)
		BatCloud.register();
		// a vampire villager knows the player its bite turned (its attachment)
		LOGGER.debug("sire attachment: {}", Sires.SIRE);
		Sires.register();
		LOGGER.debug("blood grab attachment: {}", BloodGrab.GRABBING);
		BloodGrab.register();
		BloodTaste.register();
		BloodBottling.register();
		BloodLeap.register();
		HolyDread.register();
		// 0.7.88: Nightborn and vampires (the cure's trace, an attachment)
		LOGGER.debug("nightborn blood attachment: {}", NightbornBlood.TRACE);
		NightbornBlood.register();
		// 0.7.332: deception and temptation: favourite scent, whispers, thralls, sleeping prey, the Mask, tells, garlic and silver,
		// the blood's requests (their attachments)
		LOGGER.debug("vampire deception attachments: {} {} {} {} {} {} {} {} {} {}", Favourites.TIME, Favourites.FAVOURITE, Favourites.SEEN,
			BloodThralls.NIGHTS, BloodThralls.MASTER, BloodThralls.BEAT, SleepingPrey.BITE_MARKS, VampireMask.MASK, BloodRequests.STATE, Garlic.class);
		BloodTemptation.register();
		BloodThralls.register();
		SleepingPrey.register();
		VampireMask.register();
		NewMoon.register();
		CoffinRest.register();
		Servants.register();
		ThrallRide.register();
		Fledglings.register();
		LairHunts.register();
		CoffinKit.register();
		OldBlood.register();
		VampireTells.register();
		Garlic.register();
		GarlicWreath.register();
		HunterKit.register();
		// 0.7.185: losing yourself to the blood or the curse: the blood fever's urges, the wolf's hunts, and the holds that
		// drive you (their attachments)
		LOGGER.debug("takeover attachments: {} {} {} {} {} {} {}", BloodFever.FEVER, BloodFever.SURRENDER, BloodFever.HEARTBEAT, FeralCurse.FERAL,
			MoonPull.HEARTBEAT, HiddenChange.TELLS, CurseRequests.ASK);
		Seizures.register();
		BloodFever.register();
		FeralCurse.register();
		// 0.7.415: the moon's curse (a life story road): feral under a blood moon
		LOGGER.debug("moon curse attachment: {}", MoonCurse.CURSED);
		MoonCurse.register();
		// the sick light round the Irradiated monolith: its sickness and the wolves it changes
		LOGGER.debug("blight attachments: {} {} {}", com.jaymoskingdoms.remnants.Blight.DOSE, com.jaymoskingdoms.remnants.Blight.DENNED,
			com.jaymoskingdoms.remnants.Blight.BLIGHTED);
		com.jaymoskingdoms.remnants.Blight.register();
		// 0.7.332: the werewolf's deception: the moon's pull among friends, scent trails, the tells of a hidden change, a locked
		// room, the morning after, torn cloth as evidence, and what the curse asks for
		MoonPull.register();
		BruteRage.register();
		// the Brute as berserker (RPG classes patch 3): twin axes and the newer Fury perks, the bar skills, raiding axes, Northman furs
		Berserker.register();
		BruteSkills.register();
		RaidingAxes.register();
		NorthmanFurs.register();
		// the Hunter's lodges (RPG classes patch 2): their armour, manuals and medallions, and the glyph stones
		LodgeArmour.register();
		HunterLodges.registerItems();
		GlyphStones.register();
		// the Monk's Way of Force (RPG classes patch 4): fighting knuckles and the light fighter's garb (the road itself is TreePerks')
		Knuckles.register();
		FightersGarb.register();
		// the grave knight (RPG classes patch 6): the grave altar, the carving stone, carved blades and grave plate (the road is TreePerks')
		GraveArms.register();
		// the Ranger's archer crossroads (RPG classes patch 5): gas and crystal arrows, the venom flask, the decoy, three archer sets
		ArcherKit.register();
		ArcherGarb.register();
		StorageEnchanting.register();
		ScentTrails.register();
		HiddenChange.register();
		Caging.register();
		MorningAfter.register();
		TornCloth.register();
		ClothesColour.register();
		CurseRequests.register();
		// 0.7.332: paranoia and deception: rumours with names, accusing at the priest, victim memory, monster kinship (their attachments)
		LOGGER.debug("paranoia attachments: {} {} {} {}", Suspicion.MARKS, Accusations.DEAF_UNTIL, VictimMemory.BITER, Kinship.HEARD);
		Suspicion.register();
		Accusations.register();
		VictimMemory.register();
		Kinship.register();
		// 0.7.129: the Nightfall Plague (our own after the Forge mod): the plague and its cure, Night Bleeders, vampire bats,
		// the vampires' callings, nightmares and the Nightfall (and their attachments)
		com.jaymoskingdoms.nightfall.Nightfall.register();
		// the From the Shadows potions, one of which carries Nightfall's plague
		com.jaymoskingdoms.inhabitants.fts.FtsEffects.registerPotions();
		com.jaymoskingdoms.reaped.Reaped.register();
		// 0.7.131: the Nether's faction, stage 1: the Hornkin and their gold feud with the piglins (our own after Just-In NETHER)
		com.jaymoskingdoms.nether.Nether.register();
		// 0.7.92: an Earthling near death: the ki round the fists flares, with a buff (its attachment)
		LOGGER.debug("earthling surge attachment: {}", EarthlingSurge.UNTIL);
		EarthlingSurge.register();
		// 0.7.95: a Warrior-born back from the brink: an attribute point (its attachments)
		LOGGER.debug("warrior zenkai attachments: {} {}", WarriorZenkai.POINTS, WarriorZenkai.NEXT);
		WarriorZenkai.register();
		// 0.7.7: sailing, stage 1: ships built from blocks (the helm, sails, the ship and its attachment)
		com.jaymoskingdoms.sailing.Sailing.register();
		// (0.7.206) whaling: great whales, roped harpoons, carcasses to tow and flense
		com.jaymoskingdoms.whaling.Whaling.register();
		com.jaymoskingdoms.whaling.Quarry.register();
		// the Nethermaw: a lava leviathan you can ride across the Nether's lava seas (ported from The Nethermaw, MIT)
		com.jaymoskingdoms.nethermaw.Nethermaws.register();
		// 0.7.633: shy deer (fewer, in herds, bolt from players, keep off a home once scared from it)
		ShyDeer.register();
		// 0.7.42: sailing, stage 3: ships with crews of their own (pirates, warships, merchantmen), pirate coves, harbours,
		// treasure wrecks (and their attachments)
		Corsairs.register();
		Navies.register();
		Fishers.register();
		ShipRounds.register();
		TraderRafts.register();
		TidalTowns.register();
		// Towns and Towers' ships get helms (TownsTowersShips)
		TownsTowersShips.register();
		Anglers.register();
		GolemLivery.register();
		GolemGear.register();
		GolemOrders.register();
		PillagerShips.register();
		SeaPassers.register();
		SeaTrade.register();
		Whalers.register();
		// the harbours' yards: ships built block by block by their shipwrights (and their attachments)
		Shipyards.register();
		LOGGER.debug("shipyard attachments: {} {}", Shipyards.YARDS, Shipyards.WHALERS);
		// (Andy, 2026-12-12) Powers' freerunners can cling to a ship's side under sail
		PowersCompat.shipWalls();
		// (Dege, 2026-12-17) soldiers and knights dig a blade in against a push now and then (Powers' ground stab)
		PowersCompat.groundStabbers();
		SeaPrisoners.register();
		LOGGER.debug("sea prisoner attachments: {}", SeaPrisoners.HELD);
		// 0.7.437: the far grounds: whalers go further out with every voyage home with whales (and their attachments)
		LOGGER.debug("far ground attachments: {} {}", FarGrounds.REACH, FarGrounds.ROVERS);
		TreasureWrecks.register();
		LOGGER.debug("sailing crew attachments: {} {} {} {} {}", com.jaymoskingdoms.sailing.Ship.SEAT, PirateCoves.COVES, Navies.HARBOURS,
			TreasureWrecks.CHARTED, TreasureWrecks.LAID);
		LOGGER.debug("ship attachment: {}", com.jaymoskingdoms.sailing.Ship.PIECES);
		// 0.7.126: bandit masks and bandanas; the bounty board, bounties on crooks and players (their attachments)
		Bandits.register();
		// 0.7.171: rulers' crowns
		Regalia.register();
		RoyalDress.register();
		LOGGER.debug("bounty attachments: {} {} {} {}", Bounties.ALL, Bounties.BOARDS, Bounties.BOARDS_AT, Bounties.ARMED);
		Bounties.register();
		BoardTerms.register(); // (village mods 4) notice terms, the held notice, hand-in at the board
		// (village mods 5) a town's gift of a house, what the town is doing, each land's known goods, the wandering pilgrim
		LOGGER.debug("town life attachments: {} {}", GiftHouses.GIFTS, KnownGoods.TRADES);
		GiftHouses.register();
		TownDoings.register();
		Pilgrims.register();
		Scholars.register();
		// (Andy's Traveller NPC picks) landmarks a player names, and the wayfarers who come to them
		LOGGER.debug("wayfarer attachments: {} {} {} {} {} {}", Landmarks.MARKS, Wayfarers.STAYS, Wayfarers.NEXT, WayfarerDays.DOING, WayfarerHelp.PINS, WayfarerHelp.NAMED);
		Landmarks.register();
		Wayfarers.register();
		WayfarerFeasts.register();
		Breeds.register();
		WayfarerBreeds.register();
		WayfarerBonds.register();
		// (patch 8: the musician, cook, gardener, mender, storyteller and hunter, and their attachments)
		LOGGER.debug("wayfarer calling attachments: {} {} {}", WayfarerCallings.COOKED, WayfarerCallings.HUNTED, WayfarerCallings.TOLD);
		RisenSelves.register();
		MerchantOrders.register();
		// BWM batch 5: the gloom of the dark (and its attachment)
		Gloom.register();
		LOGGER.debug("gloom attachment: {}", Gloom.GLOOM);
		// 0.7.326: villagers drawn as a Blockbench body of their own (the warchief)
		LOGGER.debug("body attachment: {}", Bodies.BODY);
		// BWM batch 5: iron and emerald beacons keep watch (and its attachment)
		BeaconWatch.register();
		// fifth edition picks: free blows on breaking off, noticing without looking, one held spell
		Opportunity.register();
		Notice.register();
		Concentration.register();
		SecondClass.register();
		Feats.register();
		Paths.register();
		FeatsBody.register();
		FeatsFight.register();
		FeatsTrade.register();
		FeatsMagic.register();
		// reference mods patch 16: titles, worn gear that asks for skill, found gear's quality, salvage, named followers, monster-born
		DeedTitles.register();
		FoundQuality.register();
		GearSalvage.register();
		NamedFollowers.register();
		MonsterBorn.register();
		Feasting.register();
		DemonThrone.register();
		Shades.register();
		// patch 8, magic items: bonds, curses, unknown properties, wills, wands, gadgets, the deck, potion clashes
		Gadgets.register();
		RelicCurses.register();
		Unknowns.register();
		SentientBlades.register();
		BondRest.register();
		Nemesis.register();
		PotionClash.register();
		// the magic rules and the first spells (patch 6): parts, gags, rituals, counterspell, dispel, cantrips, fields, the new scrolls
		NewSpells.register();
		com.jaymoskingdoms.traps.Traps.register();
		HiddenSwitches.register();
		com.jaymoskingdoms.illagers.ModEntityTypes.register();
		DeathRites.register();
		// the gone-before: remains in the wild, their last camps, the ruins' traps, the headless rider
		Remains.register();
		com.jaymoskingdoms.creatures.Creatures.register();
		com.jaymoskingdoms.wild.SolmereBeasts.register();
		Necropolis.register();
		Presence.register();
		AttributePractice.register();
		Disciplines.register();
		Sparks.register();
		StartPerks.register();
		FoeStudy.register();
		Carousing.register();
		Tables.register();
		ForgedPapers.register();
		EstateCharters.register();
		LegendLarder.register();
		ChalkMarks.register();
		Lifestyle.register();
		Research.register();
		// fifth edition picks, patch 2: conditions and fight moves
		Afflictions.register();
		DialogueCue.register();
		HeldFast.register();
		Fear.register();
		// occult exposure, the living nightmare, and being overcome at the sight of the other side
		Exposure.register();
		LivingNightmare.register();
		Overcome.register();
		Charm.register();
		Deafened.register();
		Struggles.register();
		Nets.register();
		Poisons.register();
		LeechKit.register();
		HedgeWitches.register();
		Surprise.register();
		ThiefSneak.register();
		RecklessBlows.register();
		Shoves.register();
		// fifth edition picks, the field: sight in the dark, a helping hand, kinds of damage, cover, water, breath, watch, pace, weather
		Darkvision.register();
		BloodTraits.register();
		HeritagePhysiology.register();
		LendAHand.register();
		DamageKinds.register();
		UnderWater.register();
		CatchBreath.register();
		NightWatch.register();
		Pace.register();
		FieldWeather.register();
		// where the old dead rose (dried, bloated, pale, frostbitten) and whose villagers they were (and its attachment)
		LOGGER.debug("risen look attachment: {}", RisenLooks.ROSE);
		LOGGER.debug("drowned crew attachment: {}", com.jaymoskingdoms.night.undead.DrownedCrews.WORE);
		RisenLooks.register();
		com.jaymoskingdoms.night.undead.DrownedCrews.register();
		// the Hind's men, up out of the sea on the dark of the moon, and their bosun's anchor
		com.jaymoskingdoms.seas.BosunAnchor.register();
		HindsMen.register();
		Lighthouses.register();
		// the big bell in its timber frame by the graves and the temples
		RingersBell.register();
		// and the bodies some of them rose in (the Gravebound, the Starveling, the Fallen Soldier), with their eggs
		RisenBodies.register();
		BoneBodies.register();
		// the Awakening picks: the Warding Hush (the Lantern Warden's, and a scroll) and Rot (the Ash Whisperer's)
		HushWard.register();
		// chat, toasts and advancement lines wait till a joining player can see the world
		JoinHush.register();
		AshRot.register();
		ArtKeys.register();
		// each ability by itself on the skill bar (after everything it calls)
		BarAbilities.register();
		// Hunter's Road 10: the Hunter's signs
		HunterSigns.register();
		// the Cleric's medallion board (the medallion key and the number keys as its marks)
		MedallionBoard.register();
		// (Awakening picks) the Cordon, who hunt the awakened (and its courts' attachment), and awakened strangers on the road
		Cordon.register();
		CordonMen.register();
		Unlit.register();
		UnlitCrypts.register();
		UnlitProcessions.register();
		UnlitTalk.register();
		UnlitRite.register();
		UnlitPlaces.register();
		AwakenedStrangers.register();
		// the Wither's coming: the sky stays dark while one lives, it wrecks what was built first, and its fight
		com.jaymoskingdoms.wither.WitherFight.register();
		// villager daily life: evening routines, town firesides, child lessons, diaries, food variety and thought bubbles
		DailyLife.register();
		// worker routines, storage stock orders, drills, magic rounds, bell runner & kidnapper raids
		StockOrders.register();
		SupplyFetch.register();
		FarmerWash.register();
		StrayLeading.register();
		ArcherPractice.register();
		BarracksDrills.register();
		ClericRounds.register();
		DruidHandoff.register();
		MageLights.register();
		EnchanterOrders.register();
		SmithRecycling.register();
		// (Andy's smeltery picks) town smelteries beside the smithies, and the smiths and masons at them
		TownSmelteries.register();
		SmelteryWork.register();
		BellRunner.register();
		KidnapRaids.register();
		ChildSnatching.register();
		// frontier road parleys, warrant-hunters, tavern specialists & brawls, patrol triage, home envoys & work orders
		LOGGER.debug("frontier attachments: {} {} {} {} {} {} {} {} {} {} {}",
			TavernLife.SPECIALIST, TavernLife.CONTRACT, TavernLife.FOR_HIRE_CAPTAIN,
			Frontierfolk.TRIAGE_DEBT, Frontierfolk.BARRED_CUSTOMERS, Frontierfolk.HOME_VISITS, Frontierfolk.TAX_ARREARS,
			OutpostRule.OUTPOSTS, OutpostRule.WORK_ORDERS, FrontierCast.PART, Manhunters.BOUGHT_OFF);
		FrontierCast.register();
		RoadParleys.register();
		Manhunters.register();
		TavernLife.register();
		Frontierfolk.register();
		OutpostRule.register();
		// (0.7.289) a villager's first meeting with you is a handshake (last, so every other use of a villager goes first)
		Handshakes.registerGreetings();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Farmers.clear();
			Gatherers.clear();
			Royals.clear();
			Wardens.clear();
			Crowns.clear();
			Focus.clear();
			Replies.clear();
			Persuasion.clear();
		});
	}
}
