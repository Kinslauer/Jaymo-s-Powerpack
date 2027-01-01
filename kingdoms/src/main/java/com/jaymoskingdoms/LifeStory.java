package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Grounded;
import com.jaymoskingdoms.fight.pathing.OffRoofs;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.money.PurseContents;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.werewolves.MoonCurse;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import com.jaymoskingdoms.player.gear.Crude;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Sparks;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.remnants.Monoliths;
import com.jaymoskingdoms.whaling.Whaling;
import com.jaymoskingdoms.world.hunters.HunterLodges;
import com.jaymoskingdoms.world.hunters.Mutagens;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.216) Andy: "take inspiration from Bannerlord's intro asking about your life into adulthood and use the answers to
 * craft your character's heritage, spawn scenario, power affinity and class". A new player's first steps after MCA's
 * look and name: six questions about the life they led before the game ({@link Question}), every word our own. Where
 * they were born decides their heritage; who raised them and what they did as a child give a point in an attribute each
 * (and the child leans their heritage's look and, if fate is left to choose, their power); what they did growing up is
 * their class; "then one day..." is the power that will awaken in them (Jaymo's Powers' affinity, still after its usual
 * wait); and what sets them on the road now is where they wake ({@link Start}). The story page reads it all back
 * before it's sealed, for life, like the heritage and class it replaces at the start.
 *
 * <p>A start that echoes the power (a caving trip gone wrong and the spider bite, a shipwreck and the deep's song, a
 * monolith and the storm; (0.7.223) a fall from the sky and Gravity, a burned home and Smoke, a frozen pass and Cryo, a
 * captive's escape and Z Fighter) counts as that power's calling: it wakes a day sooner. Lost in time wakes Chrono at once. The heritage and class screens still
 * open for a Writ of Rebirth and for old players who never had a story. MCA's own "where do you start" page is skipped
 * ({@code client/mixin/mca/McaDestinySkipMixin}): the last question is where you start.
 *
 * <p>(0.7.349) Six starts wake you on Jaymo's Powers' other worlds ({@link #OTHER_WORLDS}, made by its {@code ZFighterStarts}):
 * stranded on the Pale Moon, raised under the Verdant World's green sky (the Verdant-born's alone), escaped from Rustfall's
 * mines (+1 Might), a salvager at the Maw, raised by a demon master in the Nether (the Emberborn's alone), and back from the afterlife (which makes
 * you Divine-born). Till they first leave that world they respawn where they landed ({@link #STRANDED}).
 */
public final class LifeStory {
	/** A capital start: how far from the realm's seat (blocks). */
	static final int CITY_MIN = 10, CITY_MAX = 28;
	/** A banished start: how far from the realm's seat you wake (blocks), and what they think of you after. */
	static final int BANISHED_MIN = 320, BANISHED_MAX = 480, BANISHED_REPUTATION = -60, RIVAL_REPUTATION = 40;
	/** A noble family's realm, and a sworn start's: their goodwill to begin with (at least this). */
	static final int NOBLE_REPUTATION = 50, SWORN_REPUTATION = 60;
	/** Alone in the wild: how far from the world's spawn (blocks). */
	static final int WILD_MIN = 600, WILD_MAX = 1200;
	/** Drawn to a monolith: how far from its foot you wake (blocks). */
	static final int MONOLITH_MIN = 36, MONOLITH_MAX = 56;
	/**
	 * How far a village or a wreck is looked for, and how close to it you wake (blocks). findNearestMapStructure counts
	 * the reach in the structure's spacing (rings of possible starts, a few dozen chunks apart), not in chunks, and makes
	 * every candidate chunk on the server thread: 100 meant thousands of chunks and stalled the Steam Deck server past
	 * its 60 s watchdog. 8 rings still reach thousands of blocks out.
	 */
	static final int STRUCTURE_SEARCH = 8, STRUCTURE_NEAR = 14;
	/** Time a start's search may take with its retries (ms); past it, it settles for what it has (or the fallback start). */
	static final long STRUCTURE_BUDGET_MS = 15_000;
	/** A caving trip gone wrong: columns tried, how deep a hollow must lie (at most this Y), and the bite (ticks of Poison). */
	static final int CAVE_TRIES = 64, CAVE_MAX_Y = 40, CAVE_RADIUS = 96, BITE_TICKS = 140;
	/** (Andy: "poisoned, wounded, and barely breathing") the health you wake with, and how long the Slowness and Weakness last (ticks). */
	static final float CAVE_HEALTH = 10.0F;
	static final int CAVE_WOUND_TICKS = 1200;
	/** (0.7.228) Unhurtable this long after a story puts you somewhere (a cave's spiders, a fall carried over). */
	static final int ARRIVAL_GRACE_TICKS = 100;
	/** Spots tried for a dry, open place to stand before giving up on one. */
	static final int GROUND_TRIES = 16;
	/**
	 * Land not made yet that one try at a start asks for, at most (chunks): made in the background while the player waits
	 * behind the loading screen, then the start tries again ({@link Wanted}).
	 */
	static final int NEW_CHUNKS = 6;
	/**
	 * (2026-11-20) Of those, the chunks one search for a place to stand asks for, at most: only where the seed says the ground
	 * will be dry ({@link #foreseenDry}), so one or two nearly always hold a spot, and fewer chunks are waited for.
	 */
	static final int FORESEEN_CHUNKS = 2;
	/**
	 * Tries at the wild taken in a start's stead (after the skip load button), at most; on the last it makes do with the
	 * land there is. (2026-12-03) A start's own place is waited on for as long as it takes ({@link Wanted#waitFor}).
	 */
	static final int LAND_TRIES = 5;
	/**
	 * Andy: "taking far too long, maybe after a minute it should just give the fallback". How long (real time, ms: the
	 * server falls behind while land is made, so ticks run slow) the wild taken in a start's stead waits for its land in all
	 * before it makes do. (2026-12-03, Andy: "the long screens are fine as long as the player gets what they picked") Not the
	 * start's own place, which is waited on till it's made or the player skips.
	 */
	static final long LAND_WAIT_MS = 60_000L;
	/** (0.7.584) How far under a roof (blocks) a spot to stand indoors is looked for. */
	static final int INDOOR_DEPTH = 8;
	/**
	 * Tiv: "Every player should have their own start, it should search for another if they are already taken." A place a
	 * start puts you in (a village, a realm's seat, a camp, a wreck, a milestone, a monolith) is taken once someone else
	 * started within PLACE_APART blocks of it (a settlement's land), and nobody wakes within START_APART blocks of where
	 * someone else woke. Horizontal blocks.
	 */
	static final int PLACE_APART = 96, START_APART = 32;
	/**
	 * (2026-11-14) Andy, reincarnated into the very same area: "is it possible to put the player in a random spawn every time? i
	 * dont want it to be searching for the same spawn scenario when theyre are 12+ people online". Every setting out (a new
	 * player's first start, a reincarnation, a story told again) is worked out from its own random point up to ORIGIN_SPREAD
	 * blocks from the world's spawn (even over the area), not from the spawn itself: the nearest village, camp, wreck, farm,
	 * realm or wild ring is then a different one each time, and players setting out together look in different places rather
	 * than all searching the same land and queueing past each other's taken places. Up to ORIGIN_TRIES points are drawn for
	 * one off the open sea (biome noise only: no land is made to choose) and at least ORIGIN_APART blocks from where the
	 * player last woke.
	 * <p>
	 * (2026-11-17, Andy: "do both fixes") Where Chunky has made the land ahead ({@link Pregen}), the point is drawn inside it, and
	 * a start's search only stands you on ground inside it (a village or wreck found past its edge is passed over for the
	 * start's fallback): the Deck lagged and crashed making land live round players who set out past the 1,000 blocks it had made.
	 */
	static final int ORIGIN_SPREAD = 1500, ORIGIN_TRIES = 8, ORIGIN_APART = 480;
	/**
	 * (2026-11-19, Andy: "starting you in the more temperate area") The point is drawn in the temperate lands ({@link HarshLands}):
	 * up to ORIGIN_TEMPERATE_TRIES times ORIGIN_TRIES points are drawn for one that is (biome noise only, as before), else dry
	 * land past them. A last death out in the harsh lands doesn't hold the point near it: it's drawn round the spawn instead,
	 * and the start's own search keeps to the temperate lands (but where the road's climate is its own: {@code MILD}).
	 */
	static final int ORIGIN_TEMPERATE_TRIES = 4;
	/**
	 * A taken wreck or farmhouse is looked past at most FREE_TRIES times, each from FREE_STEP blocks further off; with no
	 * free spot to wake near a start's place, one is looked for up to FREE_WIDEN blocks further out.
	 */
	static final int FREE_TRIES = 3, FREE_STEP = 480, FREE_WIDEN = 64;
	/**
	 * (2026-11-26, Andy woke on the sea at the world's spawn: "i spawned in the ocean") When the wild's ring has no dry land
	 * by the seed, the nearest that is: read from the seed in rings FAR_LAND_STEP apart out to FAR_LAND blocks from where the
	 * setting out began, a column every FAR_LAND_SPACING blocks round each (at most FAR_LAND_READS columns read, nothing made
	 * to read them), and the spot looked for within
	 * FAR_LAND_NEAR blocks of it. Past that, the nearest standing village, fief or kingdom ({@link #knownLand}): land that's
	 * there for certain, since a settlement was found on it.
	 */
	static final int FAR_LAND = 2048, FAR_LAND_STEP = 64, FAR_LAND_SPACING = 128, FAR_LAND_READS = 1000, FAR_LAND_NEAR = 12;
	/** How far from a settlement's seat the spot by known land is looked for (blocks). */
	static final int KNOWN_LAND_MIN = 8, KNOWN_LAND_MAX = 48;
	/**
	 * (2026-11-18, Andy: respawns were too close to the last death) A start in the wild or open land is never within
	 * DEATH_APART blocks of where the player last died, nor further than DEATH_FAR; with no spot in its own ring, the
	 * start falls back to the DEATH_APART-DEATH_FAR ring round the death. A start that puts them inside a town, kingdom or
	 * fief (the {@code settled} spots) may stay close.
	 */
	static final int DEATH_APART = 500, DEATH_FAR = 1000;
	/** "Let fate decide" on the power: how often the childhood's power gets the affinity anyway. */
	static final float FATE_LEANS = 0.5F;
	/** Every start's kit: bread; a capital's few coins; a merchant's child's purse; a caver's torches. */
	// (0.7.498) the start purses are silver coins in a filled coin purse (1 old emerald = 1 silver)
	static final int KIT_BREAD = 4, CITY_SILVER = 2, MERCHANT_SILVER = 8, CAVE_TORCHES = 8;
	/** The Honor City Squire's purse. */
	static final int HONOR_SILVER = 2;
	/** A new patrolman's: whatever was in their pocket when they said yes. */
	static final int PATROL_SILVER = 1;
	/** (0.7.381) The village start, the easiest: more bread on top of the kit's, and a few silver coins. */
	static final int VILLAGE_BREAD = 4, VILLAGE_SILVER = 4;
	/**
	 * (Andy) the starts that come with their class's gear, armour worn ("it wouldn't make sense to start as an unarmed royal
	 * guardsman"). (0.7.412) The evicted keep the tools of their trade.
	 */
	static final Set<Start> GEARED = Set.of(Start.SWORN, Start.BANISHED, Start.CITY, Start.CAVE, Start.VILLAGE, Start.EVICTED, Start.HONOR_SQUIRE);
	/** The unarmed start's limb, one of these Jaymo's Powers part bits (right arm, left arm, right leg, left leg). */
	static final int[] LIMBS = {2, 4, 8, 16};
	/** The arm rock bottom starts without: the left (its story picture's). */
	static final int ROCK_BOTTOM_LIMB = 4;
	/** (0.7.223) Fell from the sky: how high over the crater you wake (blocks), how long you drift (ticks of Slow Falling), the crater's size. */
	static final int SKYFALL_HEIGHT = 24, SKYFALL_TICKS = 600, CRATER_RADIUS = 4, CRATER_DEPTH = 2, SKYFALL_SHARDS = 3;
	/** (0.7.223) Snowed in on a pass: how far the frozen peaks are looked for (blocks) and in what steps, and the Slowness (ticks). */
	static final int PEAKS_SEARCH = 3200, PEAKS_STEP = 64, SNOWED_SLOW_TICKS = 900;
	/**
	 * (Andy 2026-12-03, after his snowed-in pass woke him in a jungle) Past the peaks: snowy grove, taiga or plains whose
	 * ground stands SNOW_HIGH blocks over the sea within SNOW_HIGH_NEAR of it; and the search's last reach, SNOW_FAR blocks
	 * in steps of SNOW_FAR_STEP. Andy's own land of a heritage (HomeLands) is looked for out to that too, and a wild start
	 * of it wakes within HOME_NEAR of where it was found.
	 */
	static final int SNOW_HIGH = 40, SNOW_HIGH_NEAR = 48, SNOW_FAR = 10_000, SNOW_FAR_STEP = 128, HOME_NEAR = 48;
	/**
	 * (Andy 2026-12-03: "there is nothing worse than waiting a long time then having to restart anyway because the game cut
	 * corners on the start") The starts that set out from the wild, whose place is wherever there's dry land: with none in
	 * their ring they still go to the wild's further fallbacks. Every other start waits for its own place, looked for again
	 * from a new point while none is found (Departure#elsewhere), till it is or they choose to skip the wait (StoryBegin).
	 */
	static final Set<Start> LOOSE_ROADS = java.util.EnumSet.of(Start.WILD, Start.UNARMED, Start.FATE, Start.MONSTERBORN, Start.HEIRLOOM,
		Start.PUP, Start.NOBODIES, Start.SKYFALL, Start.MOON_CURSED, Start.BITTEN, Start.CAST_OUT, Start.BLOODLINE);
	/** (Andy 2026-12-03) The wild starts that wake in their heritage's own land (HomeLands), and keep their road if the wild's fallbacks place them. */
	static final Set<Start> HOME_WILD = java.util.EnumSet.of(Start.WILD, Start.UNARMED, Start.HEIRLOOM, Start.PUP, Start.NOBODIES, Start.BLOODLINE);
	/** (0.7.223) Your village burned: how many saved things you carry out. */
	static final int RUIN_SAVED = 3;
	/**
	 * (0.7.501) The burning village: how deep its jigsaw runs (a vanilla village's is 6),
	 * and how far round its centre cobwebs are looked for and set alight (across, below, above).
	 */
	static final int BURNING_DEPTH = 6, BURNING_REACH = 72, BURNING_BELOW = 12, BURNING_ABOVE = 24;
	/** (0.7.501) How long the smoke's nausea lasts on waking in the burning village (ticks). */
	static final int BURNED_NAUSEA_TICKS = 400;
	/** (0.7.223) Escaped from barbarians: how far from the camp's fire you wake (blocks), how long it hunts you (ticks: a day), and how far it sends its raiders after you (blocks). */
	static final int CAPTIVE_MIN = 24, CAPTIVE_MAX = 40, HUNT_TICKS = 24000, HUNT_RADIUS = 96, HUNT_EVERY = 40;
	/**
	 * (0.7.412) The hard roads. Still in chains: how far from the camp's fire you wake (blocks). Rock bottom: how far from the
	 * outlaw camp you wake (blocks, in sight but past its raiders' eyes), and the food you wake with (of 20). Sentenced: how cold
	 * the realm is to you (at most this). Hideout: how far from a camp's fire you wake (blocks). Cast out: how far outside a
	 * haven's gates you wake (blocks).
	 */
	static final int CHAINED_MIN = 3, CHAINED_MAX = 9;
	static final int ROCK_CAMP_MIN = 34, ROCK_CAMP_MAX = 48, ROCK_BOTTOM_FOOD = 3;
	/** How many standing camps, nearest first, a camp road looks round for a spot before a camp is raised for it ({@link #campSpot}). */
	static final int CAMP_TRIES = 6;
	/** A start on Mohknee ({@link #mohkneeWild}): this many spots are looked at, this far (blocks) from any seat. */
	static final int EAST_TRIES = 64, EAST_CLEAR = 200;
	/** How long a start that found nowhere waits before it looks again from a new point (ms; {@link Departure#elsewhere}). */
	static final long ELSEWHERE_MS = 3000L;
	static final int SENTENCED_REPUTATION = -30;
	static final int HIDEOUT_CAMP_MIN = 2, HIDEOUT_CAMP_MAX = 8;
	static final int CAST_OUT_MIN = 40, CAST_OUT_MAX = 64;
	/** (0.7.412) The purses (silver coins, in a coin purse) the hard roads come with: a sentenced prisoner's few coins, an evicted one's fuller purse, a hideout's cut. */
	static final int SENTENCED_SILVER = 4, EVICTED_SILVER = 6, HIDEOUT_SILVER = 3;
	/** (0.7.414) The kit roads: a trader's pocket money (silver coins), a pup's bones and a sworn recruit's manacles. */
	static final int TRADER_SILVER = 6, PUP_BONES = 4;
	/** (0.7.414) A trader wakes this far from the milestone's post (blocks). */
	static final int TRADER_NEAR_MIN = 2, TRADER_NEAR_MAX = 5;
	/** (0.7.228) A whaler's harpooner: the irons they sign on with. */
	static final int WHALER_HARPOONS = 8;
	/** (0.7.349) The starts on Jaymo's Powers' other worlds: the Pale Moon, the Verdant World, Rustfall, the Maw, the Nether's demon biomes, the afterlife. */
	static final Set<Start> OTHER_WORLDS = Set.of(Start.MOON, Start.VERDANT, Start.RUSTFALL, Start.MAW, Start.DEMON, Start.AFTERLIFE, Start.PATROL);
	/** (0.7.349) Rustfall's escapee grew up under its weight: a point in this. */
	static final Stats.Stat RUSTFALL_STAT = Stats.Stat.MIGHT;
	/**
	 * (0.7.417, Start Together) A party member who chose the same road (and realm) landed within this many ticks (10 minutes) is
	 * the one you wake beside; you wake this far (min, max, blocks) from where they woke.
	 */
	static final long TOGETHER_WINDOW_TICKS = 12000L;
	/** (0.7.417) How near a mate's landing must be to a den's floor for you to wake in that den beside them. */
	static final double DEN_MATE_RANGE = 12.0;
	static final int TOGETHER_MIN = 2, TOGETHER_MAX = 5, TOGETHER_TRIES = 24;
	/** (0.7.417) A moon-cursed road's landing: the wild, or the edge of a village (blocks out from it, min and max). */
	static final int MOON_CURSED_VILLAGE_MIN = 24, MOON_CURSED_VILLAGE_MAX = 40;
	/** (0.7.417, Andy) The heritages that can wake in the alchemist's lab. */
	static final Set<Heritage.Kind> LAB_KINDS = java.util.Collections.unmodifiableSet(java.util.EnumSet.of(Heritage.Kind.BIOBUILT,
		Heritage.Kind.RUBBERFOLK, Heritage.Kind.EMBERBORN, Heritage.Kind.STONEBORN, Heritage.Kind.SYLVAN));
	/** (0.7.443) The heritages that can take the greenskin road: those that pass for human (not the Tideborn, Stoneborn, Warrior-born, Sylvan, Bio-built, (0.7.490) Beastfolk or Hollow). */
	static final Set<Heritage.Kind> GREENSKIN_KINDS = java.util.Collections.unmodifiableSet(java.util.EnumSet.complementOf(java.util.EnumSet.of(
		Heritage.Kind.TIDEBORN, Heritage.Kind.STONEBORN, Heritage.Kind.WARRIORBORN, Heritage.Kind.SYLVAN, Heritage.Kind.ELVEN, Heritage.Kind.BIOBUILT, Heritage.Kind.GOBLIN,
		Heritage.Kind.ORC, Heritage.Kind.BEASTFOLK, Heritage.Kind.HOLLOW, Heritage.Kind.HORNKIN, Heritage.Kind.ILLAGER)));
	/** (Andy 2026-12-11) The Hornkin-born's war fort: the land made round it before they wake (chunks; a fort rising needs its rivals' too). */
	static final int HORNKIN_LAND = 8;
	/** (Andy 2026-12-11) The peoples' kits: a Hornkin's gold nuggets, an illager's crossbow bolts, a Scalebound's arrows. */
	static final int HORNKIN_GOLD = 6, ILLAGER_BOLTS = 12, SCALEBANE_ARROWS = 16;
	/** Honor City's land made round its seat before a squire wakes in it (chunks). */
	static final int HONOR_LAND = 6;
	/** A matching start takes this off the power's wait (ticks): a day. */
	static final int ECHO_TICKS = 24000;
	/** (0.7.451) "Let fate decide": how its pick is shown across the screen on waking (ticks to fade in, to stay, to fade out). */
	static final int FATE_TITLE_IN = 20, FATE_TITLE_STAY = 200, FATE_TITLE_OUT = 40;

	public static final String FATE = "fate";
	/** (Andy 2026-12-11) The goblin's birthplace: the monster-born's warren, waking in a monster's form wherever the road goes (MonsterBorn). */
	public static final String GOBLIN_BIRTH = "warren";

	/** Where a story can start. {@code realm}: you name a realm for it. */
	public enum Start {
		CITY(false), BANISHED(true), CAVE(false), SHIPWRECK(false), SWORN(true), VILLAGE(false), MONOLITH(false), WILD(false), SKYFALL(false),
		TIMELOST(false), BURNED(false), SNOWED(false), CAPTIVE(false), WHALERS(false), UNARMED(false),
		// (0.7.412, Andy's picks from the Kenshi and Streets of Rogue study) the hard roads: chained among a camp's captives, starving and
		// maimed beside an outlaw camp, in a realm's cells, put out of a realm's streets, in an outlaw hideout, turned away by your own kind
		CHAINED(false), ROCK_BOTTOM(false), SENTENCED(true), EVICTED(true), HIDEOUT(false), CAST_OUT(false),
		// (0.7.443, Havens patch 7b) raised in an orc camp or a goblin village (GreenskinLife)
		GREENSKIN(false),
		// (0.7.414, the kit roads) a family blade someone wants back, a pack mule on a King's Road, a pup at heel, three poor hired hands
		HEIRLOOM(false), TRADER(false), PUP(false), NOBODIES(false),
		// (0.7.417, the powered roads) a hermit alchemist's lab (Powers), the Mad Tinkerer's bench (Powers), the moon's curse
		LAB(false), ANDROID(false), MOON_CURSED(false),
		// a vampire's bite already on you: you turn at the first nightfall (the moon-cursed road's sibling)
		BITTEN(false),
		// (0.7.349, Andy: "new starts, involving the other worlds") woken off the overworld by Jaymo's Powers ({@link #OTHER_WORLDS})
		MOON(false), VERDANT(false), RUSTFALL(false), MAW(false), DEMON(false), AFTERLIFE(false), FATE(false),
		// reborn a monster: the goblin people's forms (MonsterBorn), opened by naming a follower
		MONSTERBORN(false),
		// (Andy 2026-11-25, "curate a start like an adventure map") a start built by hand: WrittenStarts
		WRITTEN(false),
		// (Andy 2026-12-11, nonhuman starts h1 to h3) born in a haven of your own blood, taken in by its folk (RaisedPeoples)
		HAVEN(false),
		// (Andy 2026-12-11, round 3 "cards") of another blood: a page after the card picks one of the bloods woken in you
		// (BloodWakes#BLOODLINE), which you're born to, woken where its own wake
		BLOODLINE(false),
		// (Andy 2026-12-12, "vile soul") born a monster, from the harder life's Vile soul tick (Flaws#VILE): a page after the
		// card picks the orc, the goblin, the Hornkin or the illager (RaisedPeoples.People#vile), open to everyone; it sets
		// out as the "Raised by another people" road does, among that people ({@link #setsOutAs})
		VILE_SOUL(false),
		// (Andy 2026-12-24) a squire in the service of Honor City's order, opened by finding the city (HonorCity)
		HONOR_SQUIRE(false),
		// (Andy 2026-12-29) recruited into the Farwatch's Patrol: a bunk in its rock, out in deep space (Powers' PatrolStart)
		PATROL(false);

		public final boolean realm;

		Start(boolean realm) {
			this.realm = realm;
		}

		/** The road it sets out on and lands as: the Vile soul's is the "Raised by another people" road's, among the people picked. */
		public Start setsOutAs() {
			return this == VILE_SOUL ? GREENSKIN : this;
		}
	}

	/** (0.7.412) How hard a start is, shown on its card in the carousel. {@code VARIES}: fate's, which could be any. */
	public enum Mark {
		EASY, FAIR, HARD, VERY_HARD, CRUEL, VARIES;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** (0.7.412) A start's difficulty mark and the silver coins it starts with (not counting a merchant child's extra purse). */
	public record Terms(Mark mark, int purse) {
	}

	/**
	 * (0.7.412, Andy's picks: "difficulty and purse on every road") Every start's difficulty and starting purse, in one
	 * table: the village the easiest, rock bottom the hardest. The purse is what {@link #kit} gives in silver coins.
	 */
	static final java.util.Map<Start, Terms> TERMS = new java.util.EnumMap<>(Start.class);

	/** Whether {@code road} is marked Hard, Very Hard or Cruel. */
	static boolean hard(Start road) {
		Terms terms = TERMS.get(road);
		return terms != null && (terms.mark() == Mark.HARD || terms.mark() == Mark.VERY_HARD || terms.mark() == Mark.CRUEL);
	}

	static {
		TERMS.put(Start.VILLAGE, new Terms(Mark.EASY, VILLAGE_SILVER));
		TERMS.put(Start.SWORN, new Terms(Mark.EASY, 0));
		TERMS.put(Start.HONOR_SQUIRE, new Terms(Mark.FAIR, HONOR_SILVER));
		TERMS.put(Start.PATROL, new Terms(Mark.FAIR, PATROL_SILVER));
		TERMS.put(Start.CITY, new Terms(Mark.FAIR, CITY_SILVER));
		TERMS.put(Start.WILD, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.MONOLITH, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.SHIPWRECK, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.SKYFALL, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.WHALERS, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.VERDANT, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.WRITTEN, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.BANISHED, new Terms(Mark.HARD, 0));
		TERMS.put(Start.CAVE, new Terms(Mark.HARD, 0));
		TERMS.put(Start.BURNED, new Terms(Mark.HARD, 0));
		TERMS.put(Start.SNOWED, new Terms(Mark.HARD, 0));
		TERMS.put(Start.UNARMED, new Terms(Mark.HARD, 0));
		TERMS.put(Start.DEMON, new Terms(Mark.HARD, 0));
		TERMS.put(Start.AFTERLIFE, new Terms(Mark.HARD, 0));
		TERMS.put(Start.MONSTERBORN, new Terms(Mark.HARD, 0));
		TERMS.put(Start.EVICTED, new Terms(Mark.HARD, EVICTED_SILVER));
		TERMS.put(Start.SENTENCED, new Terms(Mark.HARD, SENTENCED_SILVER));
		TERMS.put(Start.HIDEOUT, new Terms(Mark.HARD, HIDEOUT_SILVER));
		TERMS.put(Start.CAPTIVE, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.TIMELOST, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.MOON, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.RUSTFALL, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.MAW, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.CHAINED, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.CAST_OUT, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.GREENSKIN, new Terms(Mark.HARD, 0));
		// (Andy's h3) born in a haven: hard, no coin
		TERMS.put(Start.HAVEN, new Terms(Mark.HARD, 0));
		// (Andy 2026-12-11) of another blood: hard, no coin, as the other blood-made roads
		TERMS.put(Start.BLOODLINE, new Terms(Mark.HARD, 0));
		// (Andy 2026-12-12) a Vile soul: hard, no coin
		TERMS.put(Start.VILE_SOUL, new Terms(Mark.HARD, 0));
		TERMS.put(Start.ROCK_BOTTOM, new Terms(Mark.CRUEL, 0));
		// (0.7.414) the kit roads
		TERMS.put(Start.HEIRLOOM, new Terms(Mark.HARD, 0));
		TERMS.put(Start.TRADER, new Terms(Mark.FAIR, TRADER_SILVER));
		TERMS.put(Start.PUP, new Terms(Mark.FAIR, 0));
		TERMS.put(Start.NOBODIES, new Terms(Mark.FAIR, 0));
		// (0.7.417) the powered roads
		TERMS.put(Start.LAB, new Terms(Mark.VERY_HARD, 0));
		TERMS.put(Start.ANDROID, new Terms(Mark.HARD, 0));
		TERMS.put(Start.MOON_CURSED, new Terms(Mark.HARD, 0));
		TERMS.put(Start.BITTEN, new Terms(Mark.HARD, 0));
		TERMS.put(Start.FATE, new Terms(Mark.VARIES, 0));
	}

	/**
	 * (0.7.605) Andy: "Let fate decide (random even from non unlocked! percentage table)". Fate's odds for every start, in
	 * percent (they add up to 100); a start fate can't give this player is left out and the rest share its odds.
	 */
	static final java.util.Map<Start, Integer> FATE_ODDS = new java.util.EnumMap<>(Start.class);

	static {
		// (Andy's r3: fate gives each new road at 1 in 100; the village gave up the one for the haven's)
		FATE_ODDS.put(Start.VILLAGE, 7);
		FATE_ODDS.put(Start.HAVEN, 1);
		FATE_ODDS.put(Start.CITY, 6);
		FATE_ODDS.put(Start.WILD, 6);
		FATE_ODDS.put(Start.SHIPWRECK, 6);
		FATE_ODDS.put(Start.BANISHED, 5);
		FATE_ODDS.put(Start.SWORN, 4);
		FATE_ODDS.put(Start.CAVE, 3);
		FATE_ODDS.put(Start.MONOLITH, 3);
		FATE_ODDS.put(Start.SKYFALL, 3);
		FATE_ODDS.put(Start.WHALERS, 3);
		FATE_ODDS.put(Start.TRADER, 3);
		FATE_ODDS.put(Start.PUP, 3);
		FATE_ODDS.put(Start.NOBODIES, 3);
		FATE_ODDS.put(Start.BURNED, 3);
		FATE_ODDS.put(Start.SNOWED, 3);
		FATE_ODDS.put(Start.HEIRLOOM, 3);
		FATE_ODDS.put(Start.SENTENCED, 2);
		FATE_ODDS.put(Start.EVICTED, 2);
		FATE_ODDS.put(Start.HIDEOUT, 2);
		FATE_ODDS.put(Start.UNARMED, 2);
		FATE_ODDS.put(Start.ROCK_BOTTOM, 2);
		FATE_ODDS.put(Start.CAPTIVE, 2);
		FATE_ODDS.put(Start.CHAINED, 2);
		FATE_ODDS.put(Start.TIMELOST, 2);
		FATE_ODDS.put(Start.MOON_CURSED, 2);
		FATE_ODDS.put(Start.BITTEN, 2);
		FATE_ODDS.put(Start.ANDROID, 2);
		FATE_ODDS.put(Start.LAB, 2);
		FATE_ODDS.put(Start.GREENSKIN, 2);
		FATE_ODDS.put(Start.CAST_OUT, 2);
		FATE_ODDS.put(Start.VERDANT, 2);
		FATE_ODDS.put(Start.PATROL, 2);
		FATE_ODDS.put(Start.DEMON, 2);
		FATE_ODDS.put(Start.AFTERLIFE, 2);
		FATE_ODDS.put(Start.MONSTERBORN, 2);
		FATE_ODDS.put(Start.MOON, 1);
		FATE_ODDS.put(Start.RUSTFALL, 1);
		FATE_ODDS.put(Start.MAW, 1);
	}

	/** (0.7.412) {@code start}'s difficulty and purse. */
	public static Terms terms(Start start) {
		return TERMS.getOrDefault(start, new Terms(Mark.FAIR, 0));
	}

	/**
	 * One answer: its key, its picture, and what it does. {@code heritage}: question 1's; {@code stat}: a point in it
	 * (null on a "points" answer: a free point instead, the foundling's); {@code cls}: question 4's; {@code power}: an id
	 * path of Jaymo's Powers (question 5's, or the childhood's lean); {@code looks}: the heritage looks it leans to (the
	 * first that is the born heritage's is pre-picked); {@code start}: question 6's; {@code realm}: you name a realm for it.
	 */
	public record Answer(String key, Item icon, Heritage.@Nullable Kind heritage, Stats.@Nullable Stat stat, boolean freePoint,
		Classes.@Nullable PlayerClass cls, String power, List<String> looks, @Nullable Start start, boolean realm,
		Set<Heritage.Kind> only, Set<Heritage.Kind> never) {

		/** What it is shown by. (The family blade's katana is looked up as it's shown: the answers are made before our own items are.) */
		public Item icon() {
			return this.start == Start.HEIRLOOM ? EasternArms.item("iron_katana", this.icon) : this.icon;
		}

		Answer(String key, Item icon, Heritage.@Nullable Kind heritage, Stats.@Nullable Stat stat, boolean freePoint,
			Classes.@Nullable PlayerClass cls, String power, List<String> looks, @Nullable Start start, boolean realm) {
			this(key, icon, heritage, stat, freePoint, cls, power, looks, start, realm, Set.of(), Set.of());
		}

		/**
		 * (0.7.448) Andy: "this screen should recontextualize dependent on which heritage you pick. bio built wouldnt have
		 * anyone who raised them". An answer only those born to {@code kinds} are asked (the vat-born's Tinkerer, the fair's
		 * acrobats).
		 */
		Answer onlyBorn(Heritage.Kind... kinds) {
			return new Answer(this.key, this.icon, this.heritage, this.stat, this.freePoint, this.cls, this.power, this.looks, this.start, this.realm,
				Set.of(kinds), this.never);
		}

		/** (0.7.448) An answer that makes no sense for those born to {@code kinds} (a vat-born's noble family): not asked of them. */
		Answer notBorn(Heritage.Kind... kinds) {
			return new Answer(this.key, this.icon, this.heritage, this.stat, this.freePoint, this.cls, this.power, this.looks, this.start, this.realm,
				this.only, Set.of(kinds));
		}

		static Answer born(Heritage.Kind kind, String key) {
			return new Answer(key, kind.icon, kind, null, false, null, "", List.of(), null, false);
		}

		static Answer raised(String key, Item icon, Stats.@Nullable Stat stat, boolean realm) {
			return new Answer(key, icon, null, stat, stat == null, null, "", List.of(), null, realm);
		}

		static Answer child(String key, Item icon, Stats.Stat stat, String power, String... looks) {
			return new Answer(key, icon, null, stat, false, null, power, List.of(looks), null, false);
		}

		static Answer youth(String key, Item icon, Classes.PlayerClass cls) {
			return new Answer(key, icon, null, null, false, cls, "", List.of(), null, false);
		}

		static Answer turn(String key, Item icon, String power) {
			return new Answer(key, icon, null, null, false, null, power, List.of(), null, false);
		}

		/** (gb-faith) Who you grew up praying to: one of the eight patrons, its key the answer's. */
		static Answer faith(Patron patron, Item icon) {
			return new Answer(patron.key, icon, null, null, false, null, "", List.of(), null, false);
		}

		/** No faith at all (Andy: "there should be an option for none"): sworn to no patron, no sigil, no champion. */
		static Answer noFaith(Item icon) {
			return new Answer(NO_FAITH, icon, null, null, false, null, "", List.of(), null, false);
		}

		/** (gb-faith) The patron a faith answer names, or null for any other answer (and for no faith). */
		public @Nullable Patron patron() {
			return Question.FAITH.answers.contains(this) ? Patron.byKey(this.key) : null;
		}

		static Answer road(Start start, Item icon) {
			return new Answer(start.name().toLowerCase(Locale.ROOT), icon, null, null, false, null, "", List.of(), start, start.realm);
		}

		/**
		 * Whether it can be picked here: the unarmed and lost-in-time starts need Jaymo's Powers (its lost limbs, its
		 * future), and (0.7.349) so do the other worlds' starts. (0.7.354) Only road answers have a start; the others
		 * are always offered (and {@code Set.of} throws on {@code contains(null)}: every life-story page crashed).
		 */
		public boolean offered() {
			// (0.7.414) the Nobodies are MCA's villagers, hired: they need MCA
			if (this.start == Start.NOBODIES) {
				return McaCompat.LOADED;
			}
			return this.start == null || this.start != Start.UNARMED && this.start != Start.TIMELOST && this.start != Start.ROCK_BOTTOM
				&& this.start != Start.LAB && this.start != Start.ANDROID && !OTHER_WORLDS.contains(this.start) || powers();
		}

		/**
		 * (0.7.349, Andy: "Verdant only") The heritages a start is only for: the Verdant World's, the Verdant-born's; (0.7.355,
		 * Andy: "should only be for emberborn") a demon master's hall, the Emberborn's; (0.7.412, Andy: "Only bio built can choose
		 * this") being cast out by your own, the Bio-built's; (0.7.417, Andy) the alchemist's lab, for the Bio-built, Rubber-folk,
		 * Emberborn, Stoneborn or Sylvan. Empty for any.
		 */
		public Set<Heritage.Kind> onlyFor() {
			if (!this.only.isEmpty()) {
				return this.only;
			}
			return switch (this.start) {
				case VERDANT -> Set.of(Heritage.Kind.VERDANT);
				case DEMON -> Set.of(Heritage.Kind.EMBERBORN);
				case CAST_OUT -> Set.of(Heritage.Kind.BIOBUILT);
				// (0.7.443) a half-orc or a goblin-raised human: one who passes for human; (Andy 2026-12-11) now any blood takes
				// the card, and each people on its page says who it is for (RaisedPeoples.People#fits)
				// (Andy's h1) born in a haven: the eight bloods that keep havens
				case HAVEN -> RaisedPeoples.HAVEN_KINDS;
				case LAB -> LAB_KINDS;
				case null, default -> Set.of();
			};
		}

		/** (0.7.417) Whether {@code kind} may take this start: any (the start is for no one heritage alone), or one of {@link #onlyFor}. */
		public boolean fits(Heritage.@Nullable Kind kind) {
			if (kind != null && this.never.contains(kind)) {
				return false;
			}
			Set<Heritage.Kind> only = this.onlyFor();
			return only.isEmpty() || kind != null && only.contains(kind);
		}

		/** (0.7.349, Andy: "you can start as divine born again, but only if you pick that start") The heritage a start makes you, over your birth's; null for none. */
		public Heritage.@Nullable Kind makes() {
			return this.start == Start.AFTERLIFE ? Heritage.Kind.DIVINE : this.start == Start.MONSTERBORN ? Heritage.Kind.GOBLIN : null;
		}
	}

	/**
	 * The questions and their answers. Saved by ordinal in {@link #STORY}, so (gb-faith) the faith, asked second, is last
	 * here and kept apart ({@link #FAITH}); {@link #told} is the order the pages come in.
	 */
	public enum Question {
		BORN, RAISED, CHILDHOOD, YOUTH, TURN, ROAD, FAITH;

		private static final List<Question> TOLD = List.of(BORN, FAITH, RAISED, CHILDHOOD, YOUTH, TURN, ROAD);

		/** (gb-faith) The questions in the order they are asked: the faith straight after the birthplace. */
		public static List<Question> told() {
			return TOLD;
		}

		private final List<Answer> answers = new ArrayList<>();

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public List<Answer> answers() {
			return this.answers;
		}

		/** Question 5 is only asked with Jaymo's Powers there. */
		public boolean asked() {
			return this != TURN || powers();
		}

		static {
			BORN.answers.addAll(List.of(
				Answer.born(Heritage.Kind.HEARTLANDER, "plains"),
				// (Andy 2026-12-16) Earthling straight after Hearthlander, wherever the birthplaces are listed
				Answer.born(Heritage.Kind.EARTHLING, "scholars"),
				Answer.born(Heritage.Kind.STONEBORN, "mountain"),
				Answer.born(Heritage.Kind.TIDEBORN, "coast"),
				Answer.born(Heritage.Kind.SYLVAN, "forest"),
				Answer.born(Heritage.Kind.ELVEN, "archive"),
				Answer.born(Heritage.Kind.VERDANT, "valley"),
				Answer.born(Heritage.Kind.EMBERBORN, "forge"),
				Answer.born(Heritage.Kind.FROSTBORN, "north"),
				Answer.born(Heritage.Kind.NIGHTBORN, "moors"),
				Answer.born(Heritage.Kind.WARRIORBORN, "warband"),
				Answer.born(Heritage.Kind.DAWNBORN, "temple"),
				// (0.7.262, Andy's NOEA picks) the new bloods: a workshop's vats, a travelling fair ((0.7.320) the Divine-born's
				// hilltop shrine is gone: that blood is earned now, by dying again in the afterlife)
				Answer.born(Heritage.Kind.BIOBUILT, "vats"),
				Answer.born(Heritage.Kind.RUBBERFOLK, "fair"),
				// (0.7.490) the beastfolk are picked at the start (a den in the wild); the Hollow are earned and have no birthplace
				Answer.born(Heritage.Kind.BEASTFOLK, "den"),
				// (Andy's nanite pick Q8) the Swarm aren't born anywhere: they're rebuilt from a stack of who they were
				Answer.born(Heritage.Kind.SWARM, "stack"),
				// (Andy 2026-12-11) every blood that is woken in play has a birthplace, shown once it is woken: the high peaks,
				// a house back from the End, a hall on a hoard, the deep dark, a grave that would not keep you
				Answer.born(Heritage.Kind.STORMBORN, "peaks"),
				Answer.born(Heritage.Kind.ENDBORN, "endward"),
				Answer.born(Heritage.Kind.DRAGONBLOOD, "hoard"),
				Answer.born(Heritage.Kind.DEEPBORN, "deep"),
				Answer.born(Heritage.Kind.HOLLOW, "grave"),
				// (Andy 2026-12-11, round 3 "divine") the Divine-born's: an Aether village, shown once woken (the afterlife's road
				// stays its own way in)
				Answer.born(Heritage.Kind.DIVINE, "aether"),
				// (Andy 2026-12-11, round 3 "peoplebirth", "gobbirth2") the peoples' birthplaces, shown once that people is met
				// (RaisedPeoples#birthOpen): an orc camp, a Hornkin war fort, an illager camp; the goblin's is the monster-born's
				// warren, opened as its road is (a follower named), and wakes you in a monster's form (MonsterBorn)
				Answer.born(Heritage.Kind.ORC, "warcamp"),
				Answer.born(Heritage.Kind.GOBLIN, GOBLIN_BIRTH),
				Answer.born(Heritage.Kind.HORNKIN, "warfort"),
				Answer.born(Heritage.Kind.ILLAGER, "outpost"),
				// the Solmeri's, shown once woken: heavier ground than this
				Answer.born(Heritage.Kind.SOLMERI, "heavy")));
			RAISED.answers.addAll(List.of(
				Answer.raised("farmers", Items.WHEAT_SEEDS, Stats.Stat.ENDURANCE, false),
				Answer.raised("smiths", Items.ANVIL, Stats.Stat.MIGHT, false),
				Answer.raised("fisherfolk", Items.FISHING_ROD, Stats.Stat.AGILITY, false),
				Answer.raised("hunters", Items.BOW, Stats.Stat.FINESSE, false),
				Answer.raised("merchants", net.minecraft.world.item.Items.EMERALD, Stats.Stat.WITS, false),
				Answer.raised("soldiers", Items.IRON_SWORD, Stats.Stat.MIGHT, false),
				Answer.raised("healers", Items.GLISTERING_MELON_SLICE, Stats.Stat.WITS, false),
				Answer.raised("wizard", Items.ENCHANTED_BOOK, Stats.Stat.WITS, false),
				Answer.raised("outlaws", Items.TRIPWIRE_HOOK, Stats.Stat.AGILITY, false),
				// (0.7.448) no noble house claims a vat-born, and the warband has no titles to give
				Answer.raised("nobles", Items.GOLDEN_HELMET, Stats.Stat.WITS, true).notBorn(Heritage.Kind.BIOBUILT, Heritage.Kind.WARRIORBORN,
					Heritage.Kind.VERDANT),
				// (0.7.448) who only some bloods could have been raised by (the rest of the answers are told their way: lang
				// story.jaymoskingdoms.as.<heritage>.<question>...)
				Answer.raised("tinkerer", Items.REDSTONE, Stats.Stat.GRIT, false).onlyBorn(Heritage.Kind.BIOBUILT),
				Answer.raised("vatkin", Items.GLASS_BOTTLE, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.BIOBUILT),
				Answer.raised("acrobats", Items.FEATHER, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.RUBBERFOLK),
				Answer.raised("ringmaster", Items.NAME_TAG, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.RUBBERFOLK),
				Answer.raised("keepers", Items.PRISMARINE_SHARD, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.TIDEBORN),
				Answer.raised("grovekeepers", Items.FERN, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.SYLVAN),
				Answer.raised("elders", Items.GLOW_BERRIES, Stats.Stat.ENDURANCE, false).onlyBorn(Heritage.Kind.VERDANT),
				Answer.raised("hornkin", Items.GOLD_INGOT, Stats.Stat.MIGHT, false).onlyBorn(Heritage.Kind.EMBERBORN),
				Answer.raised("wolves", Items.BONE, Stats.Stat.FINESSE, false).onlyBorn(Heritage.Kind.FROSTBORN),
				// kin who still keep the Frostborn's crafts: the one Frostborn start that isn't Overworld-raised (FrostTech)
				Answer.raised("starwrights", Items.SPYGLASS, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.FROSTBORN),
				Answer.raised("barrows", Items.SOUL_LANTERN, Stats.Stat.FINESSE, false).onlyBorn(Heritage.Kind.NIGHTBORN),
				Answer.raised("chieftain", Items.GOAT_HORN, Stats.Stat.MIGHT, false).onlyBorn(Heritage.Kind.WARRIORBORN),
				Answer.raised("master", Items.STICK, Stats.Stat.ENDURANCE, false).onlyBorn(Heritage.Kind.EARTHLING),
				Answer.raised("sunpriests", Items.GLOWSTONE_DUST, Stats.Stat.GRIT, false).onlyBorn(Heritage.Kind.DAWNBORN),
				// (0.7.490) the pack that raised a beastfolk
				Answer.raised("pack", Items.BONE, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.BEASTFOLK),
				// (Andy, 2026-12-24) a Solmeri carried down to light ground: the one who carried them and stayed, or old kin of the blood that stayed
				Answer.raised("carrier", Items.GOLDEN_SWORD, Stats.Stat.MIGHT, false).onlyBorn(Heritage.Kind.SOLMERI),
				Answer.raised("sleeves", Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.SOLMERI),
				Answer.raised("foundling", Items.STRING, null, false),
				Answer.raised("archivists", Items.WRITABLE_BOOK, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.ELVEN),
				// Elven heritage upbringings
				Answer.raised("sentinels", Items.BOW, Stats.Stat.FINESSE, false).onlyBorn(Heritage.Kind.ELVEN),
				Answer.raised("exiledhouse", Items.GOLDEN_HELMET, Stats.Stat.WITS, true).onlyBorn(Heritage.Kind.ELVEN),
				Answer.raised("humanward", Items.LANTERN, Stats.Stat.ENDURANCE, false).onlyBorn(Heritage.Kind.ELVEN),
				// Sylvan heritage upbringings
				Answer.raised("twilightborn", Items.AMETHYST_SHARD, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.SYLVAN),
				Answer.raised("wanderingfae", Items.GLOW_LICHEN, Stats.Stat.FINESSE, false).onlyBorn(Heritage.Kind.SYLVAN),
				Answer.raised("allaykin", Items.NOTE_BLOCK, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.SYLVAN),
				// Hollow, Stoneborn, Tideborn and Beastfolk heritage upbringings
				Answer.raised("remembered", Items.NAME_TAG, Stats.Stat.WITS, false).onlyBorn(Heritage.Kind.HOLLOW),
				Answer.raised("gravewatch", Items.SOUL_LANTERN, Stats.Stat.GRIT, false).onlyBorn(Heritage.Kind.HOLLOW),
				Answer.raised("delvers", Items.IRON_PICKAXE, Stats.Stat.GRIT, false).onlyBorn(Heritage.Kind.STONEBORN),
				Answer.raised("runesmiths", Items.ANVIL, Stats.Stat.MIGHT, false).onlyBorn(Heritage.Kind.STONEBORN),
				Answer.raised("reefdivers", Items.KELP, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.TIDEBORN),
				Answer.raised("canopyroost", Items.FEATHER, Stats.Stat.AGILITY, false).onlyBorn(Heritage.Kind.BEASTFOLK),
				Answer.raised("burrowkin", Items.COBWEB, Stats.Stat.ENDURANCE, false).onlyBorn(Heritage.Kind.BEASTFOLK)));
			CHILDHOOD.answers.addAll(List.of(
				Answer.child("roofs", Items.FEATHER, Stats.Stat.AGILITY, "gravity", "skymarked", "blossomkin", "moonpale", "starlit", "avian", "sprite", "wraith"),
				Answer.child("caves", Items.COBWEB, Stats.Stat.ENDURANCE, "web", "obsidian", "hollow", "arachnid", "changeling", "skeleton"),
				Answer.child("fights", Items.LEATHER, Stats.Stat.MIGHT, "zfighter", "battlescarred", "ironknuckle", "berrygloss", "canine", "bloodelf", "zombie"),
				Answer.child("books", Items.WRITABLE_BOOK, Stats.Stat.WITS, "chrono", "inkmarked", "opaline", "highelf"),
				Answer.child("swimming", Items.KELP, Stats.Stat.AGILITY, "darktide", "abyssal", "reefcrowned", "candystripe", "serpen", "nymph"),
				Answer.child("storms", Items.LIGHTNING_ROD.weathering().unaffected(), Stats.Stat.FINESSE, "wind", "skymarked", "galeborn", "dryad"),
				Answer.child("fire", Items.CAMPFIRE, Stats.Stat.GRIT, "smoke", "magmavein", "soulflame", "ashen", "kitsune", "reaper"),
				Answer.child("snow", Items.SNOW_BLOCK, Stats.Stat.GRIT, "cryo", "rimeglass", "aurora", "moonelf"),
				Answer.child("bells", Items.BELL, Stats.Stat.WITS, "resonance", "umbral", "twilight", "seraphic", "faerie"),
				Answer.child("blades", Items.BUNDLE, Stats.Stat.FINESSE, "arsenal", "warpainted", "brassbound", "feline")));
			YOUTH.answers.addAll(List.of(
				Answer.youth("cutpurses", Items.TRIPWIRE_HOOK, Classes.PlayerClass.THIEF),
				Answer.youth("levy", Items.IRON_AXE, Classes.PlayerClass.WARLORD),
				Answer.youth("apprentice", Items.BOOKSHELF, Classes.PlayerClass.MAGE),
				Answer.youth("hermit", Items.BLAZE_POWDER, Classes.PlayerClass.SORCERER),
				// (Andy, 2026-12-02) the Green Huntsman's folk raise a Hunter; the hard winters, a Ranger
				Answer.youth("hunted", Items.STONE_SWORD, Classes.PlayerClass.HUNTER),
				Answer.youth("winter", Items.BOW, Classes.PlayerClass.RANGER),
				Answer.youth("pits", Items.SHIELD, Classes.PlayerClass.BRUTE),
				Answer.youth("gunsmith", Items.GUNPOWDER, Classes.PlayerClass.MARKSMAN),
				Answer.youth("messenger", Items.SADDLE, Classes.PlayerClass.RIDER),
				// the sworn callings (Lore: "Seven sworn callings"; the Ranger already had its two): the Warrior-born keep none of them
				Answer.youth("acolyte", Items.CANDLE, Classes.PlayerClass.CLERIC).notBorn(Heritage.Kind.WARRIORBORN),
				Answer.youth("squire", Items.IRON_CHESTPLATE, Classes.PlayerClass.PALADIN).notBorn(Heritage.Kind.WARRIORBORN),
				Answer.youth("bargain", Items.ECHO_SHARD, Classes.PlayerClass.WARLOCK).notBorn(Heritage.Kind.WARRIORBORN),
				Answer.youth("sprig", Items.OAK_SAPLING, Classes.PlayerClass.DRUID).notBorn(Heritage.Kind.WARRIORBORN),
				Answer.youth("boxer", Items.BAMBOO, Classes.PlayerClass.MONK).notBorn(Heritage.Kind.WARRIORBORN),
				Answer.youth("bench", Items.PISTON, Classes.PlayerClass.TINKERER).notBorn(Heritage.Kind.WARRIORBORN),
				// (class trees, Andy's page note) no calling yet: a class is learned later from one of its teachers
				Answer.youth("drifted", Items.STRING, null)));
			TURN.answers.addAll(List.of(
				Answer.turn("bite", Items.SPIDER_EYE, "web").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("weapon", Items.IRON_SWORD, "arsenal").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("fall", Items.FEATHER, "gravity").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("storm", Items.WIND_CHARGE, "wind").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("clock", Items.CLOCK, "chrono").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("bell", Items.BELL, "resonance").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("sea", Items.NAUTILUS_SHELL, "darktide").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("fists", Items.LEATHER, "zfighter").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("smoke", Items.CAMPFIRE, "smoke").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn("blizzard", Items.POWDER_SNOW_BUCKET, "cryo").notBorn(Heritage.Kind.SOLMERI),
				Answer.turn(FATE, Items.ENDER_EYE, FATE).notBorn(Heritage.Kind.SOLMERI),
				// (Andy, 2026-12-24) nothing other folk call a power ever comes to the Solmeri blood (Powers' HeavyBlood): their one
				// answer here is that nothing came, and that they never missed it
				Answer.turn("nothing", Items.GOLD_INGOT, "").onlyBorn(Heritage.Kind.SOLMERI)));
			ROAD.answers.addAll(List.of(
				Answer.road(Start.CITY, Items.GOLD_NUGGET),
				Answer.road(Start.BANISHED, Items.BARRIER),
				Answer.road(Start.CAVE, Items.COBWEB),
				Answer.road(Start.SHIPWRECK, Items.OAK_BOAT),
				Answer.road(Start.SWORN, Items.IRON_CHESTPLATE),
				Answer.road(Start.HONOR_SQUIRE, Items.SHIELD),
				Answer.road(Start.PATROL, Items.SPYGLASS),
				Answer.road(Start.VILLAGE, Items.BELL),
				Answer.road(Start.MONOLITH, Items.CHISELED_STONE_BRICKS),
				Answer.road(Start.WILD, Items.COMPASS),
				Answer.road(Start.SKYFALL, Items.AMETHYST_SHARD),
				// (Andy, 2026-12-24) no power comes to the Solmeri blood, so not the roads that wake one: Chrono at once, an android's ki, the
				// moon's ki to breathe by
				Answer.road(Start.TIMELOST, Items.RECOVERY_COMPASS).notBorn(Heritage.Kind.SOLMERI),
				Answer.road(Start.BURNED, Items.CHARCOAL),
				Answer.road(Start.SNOWED, Items.LANTERN),
				Answer.road(Start.CAPTIVE, Items.LEAD),
				Answer.road(Start.WHALERS, Items.TRIDENT),
				Answer.road(Start.UNARMED, Items.BONE),
				Answer.road(Start.CHAINED, Items.IRON_CHAIN),
				Answer.road(Start.ROCK_BOTTOM, Items.DEAD_BUSH),
				Answer.road(Start.SENTENCED, Items.IRON_BARS),
				Answer.road(Start.EVICTED, Items.OAK_DOOR),
				Answer.road(Start.HIDEOUT, Items.BARREL),
				Answer.road(Start.CAST_OUT, Items.SLIME_BALL),
				Answer.road(Start.GREENSKIN, Items.ROTTEN_FLESH),
				Answer.road(Start.HEIRLOOM, Items.IRON_SWORD),
				Answer.road(Start.TRADER, Items.CHEST),
				Answer.road(Start.PUP, Items.BONE),
				Answer.road(Start.NOBODIES, Items.WOODEN_SWORD),
				Answer.road(Start.LAB, Items.BREWING_STAND),
				Answer.road(Start.ANDROID, Items.IRON_INGOT).notBorn(Heritage.Kind.SOLMERI),
				Answer.road(Start.MOON_CURSED, Items.GHAST_TEAR),
				Answer.road(Start.BITTEN, Items.FERMENTED_SPIDER_EYE),
				Answer.road(Start.MOON, Items.END_STONE).notBorn(Heritage.Kind.SOLMERI),
				Answer.road(Start.VERDANT, Items.VINE),
				Answer.road(Start.RUSTFALL, Items.RAW_IRON),
				Answer.road(Start.MAW, Items.CRYING_OBSIDIAN),
				Answer.road(Start.DEMON, Items.SOUL_LANTERN),
				Answer.road(Start.AFTERLIFE, Items.TOTEM_OF_UNDYING),
				Answer.road(Start.FATE, Items.ENDER_EYE),
				Answer.road(Start.MONSTERBORN, Items.BONE),
				Answer.road(Start.WRITTEN, Items.CAMPFIRE),
				// (Andy 2026-12-11) born in a haven of your own blood (RaisedPeoples)
				Answer.road(Start.HAVEN, Items.LANTERN),
				// (Andy 2026-12-11) of another blood (BloodWakes)
				Answer.road(Start.BLOODLINE, Items.NETHER_WART),
				// (Andy 2026-12-12) a Vile soul, born a monster (only with its harder-life tick, Flaws#VILE)
				Answer.road(Start.VILE_SOUL, Items.WITHER_ROSE)));
			// (gb-faith) the eight patrons, each drawn by its own shrine glyph on the page (the item is the fallback picture)
			FAITH.answers.addAll(List.of(
				Answer.faith(Patron.HEARTHKEEPER, Items.CAMPFIRE),
				Answer.faith(Patron.ANVIL_FATHER, Items.ANVIL),
				Answer.faith(Patron.DEEP_MOTHER, Items.NAUTILUS_SHELL),
				Answer.faith(Patron.GREEN_HUNTSMAN, Items.BOW),
				Answer.faith(Patron.LANTERN_WARDEN, Items.LANTERN),
				Answer.faith(Patron.CROWNED_SUN, Items.SUNFLOWER),
				Answer.faith(Patron.ASH_WHISPERER, Items.CHARCOAL),
				Answer.faith(Patron.TRUTH, Items.WRITABLE_BOOK),
				Answer.noFaith(Items.BARRIER)));
		}
	}

	/**
	 * Each player's story: the key of their answer to each question, in order ("" for one not asked), sealed once lived.
	 * Saved, kept through death, synced to its own player (the attribute points it gave show on the stats screen).
	 */
	public static final AttachmentType<List<String>> STORY = AttachmentRegistry.create(JaymosKingdoms.id("life_story"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/**
	 * (gb-faith) The patron a player grew up praying to (its key), from the life story's faith page: they start sworn to it
	 * ({@link Patrons#storyStart}). Kept apart from {@link #STORY}, whose places after the road hold other things. Saved,
	 * kept through death, synced to its own player (the road told after MCA's creator reads it back).
	 */
	/** The faith page's answer for growing up praying to no one. */
	public static final String NO_FAITH = "none";

	public static final AttachmentType<String> FAITH = AttachmentRegistry.create(JaymosKingdoms.id("story_faith"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.targetOnly()));

	/**
	 * (0.7.304) The road a told story still owes its player: "START|realm id|calling", till they're put at that start.
	 * Saved, kept through death, synced to its own player (their screen stays black till they're there).
	 */
	public static final AttachmentType<String> ROAD = AttachmentRegistry.create(JaymosKingdoms.id("story_road"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.targetOnly()));
	/**
	 * (0.7.304) Andy: "The first screen should be choosing your gender". Who the story's first page says you are
	 * ({@link #MALE} or {@link #FEMALE}): MCA's creator after the story starts on it. Saved, kept through death, synced
	 * to its own player.
	 */
	public static final AttachmentType<String> GENDER = AttachmentRegistry.create(JaymosKingdoms.id("story_gender"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.targetOnly()));
	public static final String MALE = "male", FEMALE = "female";
	/**
	 * (0.7.349, Andy: "you respawn on the world, or where you spawned for the start initially") The other world a start set
	 * them down on (its dimension id), till they first leave it: their respawn stays where they landed till then. Saved,
	 * kept through death.
	 */
	public static final AttachmentType<String> STRANDED = AttachmentRegistry.create(JaymosKingdoms.id("story_stranded"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());
	/** (0.7.356) The calling (the power) a story told before MCA's creator keeps for its road. Saved, kept through death. */
	public static final AttachmentType<String> CALLING = AttachmentRegistry.create(JaymosKingdoms.id("story_calling"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());
	/**
	 * Andy: "if they hit skip the story, their start is randomized and ALL creation options are moved to a tab within the
	 * MCA creator". Set when a skipped story is sealed from that tab ({@link Skipped}): once the creator is done no road is
	 * asked, fate picks it ({@link #askRoad}). Saved, kept through death.
	 */
	public static final AttachmentType<Boolean> SKIPPED = AttachmentRegistry.create(JaymosKingdoms.id("story_skipped"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/**
	 * (Andy 2026-12-27: "Id also like a guided first hour start as another option in the second thought window of the life
	 * story") The story skipped for a guided first hour: the road is {@link Start#WRITTEN}'s, to the written start that says
	 * it's guided ({@link WrittenStarts}). Gone once they've woken there, or once they'd sooner have it otherwise.
	 */
	public static final AttachmentType<Boolean> GUIDED = AttachmentRegistry.create(JaymosKingdoms.id("story_guided"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/**
	 * (Andy 2026-12-04: "it should always load your start, and you can skip later") A noble family's story told while no realm
	 * stood: their title is in the first realm to stand, given once one does and they've begun their journey
	 * ({@link #nobleTitles}). Saved, kept through death.
	 */
	public static final AttachmentType<Boolean> NOBLE_OWED = AttachmentRegistry.create(JaymosKingdoms.id("story_noble_owed"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/**
	 * Where a player's start put them: the world, the place it chose ({@link #PLACE_APART}: a settlement's or camp's seat, a
	 * wreck, a farmhouse; else where they woke) and where they woke. Packed positions.
	 */
	record Born(String dimension, long place, long wake) {
		static final Codec<Born> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("dimension").forGetter(Born::dimension),
			Codec.LONG.fieldOf("place").forGetter(Born::place),
			Codec.LONG.fieldOf("wake").forGetter(Born::wake)
		).apply(i, Born::new));
	}

	/** Player (UUID) → their start, saved on the Overworld: one each, a new life's replacing the last ({@link #unmake} frees it). */
	static final AttachmentType<java.util.Map<String, Born>> BORN = AttachmentRegistry.create(JaymosKingdoms.id("story_births"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Born.CODEC)));
	/**
	 * While a road is set out on ({@link #arrive}): everyone else's start, less the party mate's whose road you share, so
	 * the start looks past their places. Empty otherwise, and in single player.
	 */
	private static java.util.Map<String, Born> OTHERS = java.util.Map.of();
	/** While a road is set out on ({@link #arrive}): where the player last died, which the wild keeps {@link #DEATH_APART} from; null otherwise. */
	private static @Nullable BlockPos DEATH;
	/**
	 * Andy, 2026-11-13 ("NONE of the starts should be up there except divine born"): while a road is set out on
	 * ({@link #arrive}), whether it must keep off the Aether (its own world, or the top band of a One Dimension world). True for
	 * every start but a Divine-born one's (and the afterlife's, which makes you Divine-born); false outside a start.
	 */
	private static boolean GROUNDED;
	/**
	 * Andy, 2026-11-19 ("starting you in the more temperate area and increasing difficulty as you go hotter or [colder]"): while
	 * a road is set out on ({@link #arrive}), whether its place and wake must be in the temperate lands ({@link HarshLands}).
	 * True but where the climate is the road's own: the snowed-in peaks, a realm the player named, and a heritage of the cold
	 * or the heat taken in by (the Family farmhand's village, past the farmhouse) or cast out of their own people
	 * ({@link #homeland}), whose land is looked for from the temperate start point, so it's the nearest edge of it. False
	 * outside a start.
	 */
	private static boolean MILD;
	/** While a road is set out on: the player's last death lies outside the temperate lands, so the new life needn't stay near it. */
	private static boolean DEATH_HARSH;
	/** (Tiv) Lost in time, not in Powers' future yet: their start is noted where they arrive there ({@link #leftWorld}). */
	private static final Set<java.util.UUID> TIMELOST_PENDING = new java.util.HashSet<>();
	/** (0.7.356) Players asked for their road since they joined. */
	private static final Set<java.util.UUID> ROAD_ASKED = new java.util.HashSet<>();
	/** The patron state each player had before their story was last told, for {@link #retell}. */
	private static final java.util.Map<java.util.UUID, Patrons.State> BEFORE_STORY = new java.util.HashMap<>();
	/** (0.7.304) Players whose road is being made ready (a capital, a harbour), so it's set out on once. */
	private static final Set<java.util.UUID> DEPARTED = new java.util.HashSet<>();
	/**
	 * (2026-12-03) Each player's road being set out on, the start it's trying, and since when (ms): the one the skip load
	 * button acts on ({@link #skipLoad}). A try left over from a road since skipped
	 * isn't this one, and does nothing.
	 */
	private record Pending(Departure departure, Start start, long since) {
	}

	private static final java.util.Map<java.util.UUID, Pending> PENDING = new java.util.HashMap<>();
	/** While a skipped road is tried: the wild it takes isn't the player's own choice, so it waits no longer than the wild ever did. */
	private static boolean SKIPPING;

	/**
	 * A realm a player can name in their story: its id and name, and (gb-realmcards) one of its people as the realm page
	 * shows them: the land they dress for ({@link Climate} ordinal), the realm's colour (a dye id), and a guard's gear in its
	 * arms and its land's dress (head, chest, legs, feet, main hand, off hand), and the harness over it (its tabard, the
	 * levy's cloth its livery gives, {@link Harness#worn}).
	 */
	public record Realm(int id, String name, int climate, int colour, List<ItemStack> dress, List<ItemStack> harness, String patron, String creed) {
		/** (Andy, 2026-11-26) The same, with the realm's patron and creed as they stand now (RealmGifts): what the page says it gives. */
		Realm keeping(String patron, String creed) {
			return new Realm(this.id, this.name, this.climate, this.colour, this.dress, this.harness, patron, creed);
		}
	}

	/** (gb-realmcards) A realm's person as last dressed, by the realm's look (id, name, colour, kind, overlord): dressed again only when that changes (it draws gear at random). */
	private static final java.util.Map<String, Realm> DRESSED = new java.util.HashMap<>();
	private static final EquipmentSlot[] DRESS_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
		EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

	/** (gb-realmcards) {@code f} as the realm page shows it: one of its guards dressed as its folk are (never put in the world). */
	private static Realm dressed(ServerLevel level, Faction f) {
		int colour = f.styleColor(level.getServer()).getId();
		// (kept by its look: its name, colour, kind and overlord, so a realm restyled is dressed afresh)
		String key = f.id() + "|" + f.name() + "|" + colour + "|" + f.type() + "|" + f.overlord() + "|" + Liveries.of(level.getServer(), f);
		Realm known = DRESSED.get(key);
		if (known != null) {
			return known;
		}
		DRESSED.keySet().removeIf(k -> k.startsWith(f.id() + "|"));
		Climate climate = Climate.at(level, f.seat());
		List<ItemStack> dress = new ArrayList<>(), harness = new ArrayList<>();
		// (kitted as the realm's guards are, but the figure is only shown: the realm pays nothing for it)
		GuardKit.preview(true);
		try {
			Folk folk = JaymosKingdoms.FOLK.create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
			if (folk != null) {
				folk.setup(Folk.GUARD, f, f.seat(), 4);
				for (EquipmentSlot slot : DRESS_SLOTS) {
					dress.add(folk.getItemBySlot(slot).copy());
				}
				for (ItemStack piece : Harness.worn(folk)) {
					harness.add(piece.copy());
				}
				folk.discard();
			}
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("A realm's figure for the life story couldn't be dressed", e);
			dress.clear();
			harness.clear();
		} finally {
			GuardKit.preview(false);
		}
		Realm r = new Realm(f.id(), f.name(), climate.ordinal(), colour, List.copyOf(dress), List.copyOf(harness), "", "");
		DRESSED.put(key, r);
		return r;
	}

	/**
	 * Server → player: tell your story (the screen opens; {@code forced}: it can't be shut), with the realms there are to
	 * name. (0.7.356) {@code creatorAhead}: MCA's creator comes next, so the story stops short of the road ({@link Road}).
	 * (0.7.417) {@code mates}: the party members who took a road lately (Start Together). (0.7.419) {@code unlocked}: the keys of
	 * the locked roads this player can take whatever their past (a deed, ops, a road they took); {@code shut}: those ops have
	 * forced shut ({@link RoadLocks}).
	 */
	public record Open(boolean forced, List<Realm> realms, boolean creatorAhead, List<Mate> mates, List<String> unlocked, List<String> shut)
		implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("story_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBoolean(p.forced);
				buf.writeBoolean(p.creatorAhead);
				buf.writeVarInt(p.realms.size());
				for (Realm r : p.realms) {
					buf.writeVarInt(r.id);
					buf.writeUtf(r.name);
					buf.writeVarInt(r.climate);
					buf.writeInt(r.colour);
					ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(buf, r.dress);
					ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(buf, r.harness);
					buf.writeUtf(r.patron);
					buf.writeUtf(r.creed);
				}
				buf.writeVarInt(p.mates.size());
				for (Mate m : p.mates) {
					buf.writeUtf(m.name());
					buf.writeUtf(m.road());
					buf.writeUtf(m.realm());
				}
				buf.writeVarInt(p.unlocked.size());
				for (String key : p.unlocked) {
					buf.writeUtf(key);
				}
				buf.writeVarInt(p.shut.size());
				for (String key : p.shut) {
					buf.writeUtf(key);
				}
			}, buf -> {
				boolean forced = buf.readBoolean(), creatorAhead = buf.readBoolean();
				int n = buf.readVarInt();
				List<Realm> realms = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					realms.add(new Realm(buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readInt(), List.copyOf(ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(buf)),
						List.copyOf(ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(buf)), buf.readUtf(), buf.readUtf()));
				}
				int m = buf.readVarInt();
				List<Mate> mates = new ArrayList<>(m);
				for (int i = 0; i < m; i++) {
					mates.add(new Mate(buf.readUtf(), buf.readUtf(), buf.readUtf()));
				}
				int u = buf.readVarInt();
				List<String> unlocked = new ArrayList<>(u);
				for (int i = 0; i < u; i++) {
					unlocked.add(buf.readUtf());
				}
				int sh = buf.readVarInt();
				List<String> shut = new ArrayList<>(sh);
				for (int i = 0; i < sh; i++) {
					shut.add(buf.readUtf());
				}
				return new Open(forced, List.copyOf(realms), creatorAhead, List.copyOf(mates), List.copyOf(unlocked), List.copyOf(shut));
			});

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/**
	 * Player → server: live this life. {@code answers}: an index per question (-1 for one not asked); {@code raisedRealm}
	 * and {@code roadRealm}: the realm named for a noble family and for a banished or sworn start (-1: none);
	 * {@code look}: the heritage's look (0: its first); {@code option}: a Mage's first spell or a Sorcerer's element (-1);
	 * {@code heritage} and {@code cls}: (Andy: "allow a player override AFTER the result") a heritage or class ordinal
	 * picked over the story's on its last page (-1: the story's). (0.7.420) {@code flaws}: the flaws taken, a bit each
	 * ({@link Flaws.Flaw#bit}); {@code switches}: the hard-road options and start from nothing ({@link Flaws#WARY} and the rest).
	 * {@code sparks}: the ideal, bond and flaw picked, a position 1-3 in each offered list, 3 bits apiece ({@link Sparks#choose}).
	 */
	public record Live(List<Integer> answers, int raisedRealm, int roadRealm, int look, int option, int heritage, int cls, int gender, int flaws, int switches,
		int sparks, int people) implements CustomPacketPayload {
		public static final Type<Live> TYPE = new Type<>(JaymosKingdoms.id("story_live"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Live> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.answers.size());
				for (int a : p.answers) {
					buf.writeVarInt(a + 1);
				}
				buf.writeVarInt(p.raisedRealm + 1);
				buf.writeVarInt(p.roadRealm + 1);
				buf.writeVarInt(p.look);
				buf.writeVarInt(p.option + 1);
				buf.writeVarInt(p.heritage + 1);
				buf.writeVarInt(p.cls + 1);
				buf.writeVarInt(p.gender + 1);
				buf.writeVarInt(p.flaws);
				buf.writeVarInt(p.switches);
				buf.writeVarInt(p.sparks);
				buf.writeVarInt(p.people + 1);
			}, buf -> {
				int n = Math.min(buf.readVarInt(), Question.values().length);
				List<Integer> answers = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					answers.add(buf.readVarInt() - 1);
				}
				return new Live(List.copyOf(answers), buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readVarInt(), buf.readVarInt() - 1,
					buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt() - 1);
			});

		@Override
		public Type<Live> type() {
			return TYPE;
		}
	}

	/**
	 * Player → server: {@link Live} for a story that was skipped, sent from the tab in MCA's creator as the creator is
	 * finished. It is lived as any other, and the road is then fate's.
	 */
	public record Skipped(Live live) implements CustomPacketPayload {
		public static final Type<Skipped> TYPE = new Type<>(JaymosKingdoms.id("story_skipped"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Skipped> CODEC = CustomPacketPayload.codec(
			(p, buf) -> Live.CODEC.encode(buf, p.live), buf -> new Skipped(Live.CODEC.decode(buf)));

		@Override
		public Type<Skipped> type() {
			return TYPE;
		}
	}

	/**
	 * Player → server: {@link Live} for a story left wholly to fate. Andy: "after choosing gender and skipping, to TRULY
	 * randomize, everything else. then you start. nothing else is told or chosen." Every answer was drawn on the client;
	 * here MCA's look and name are drawn too ({@link McaCompat#fateLook}), its creator is never shown, and the road is
	 * fate's, as a skipped story's is.
	 */
	public record Fated(Live live) implements CustomPacketPayload {
		public static final Type<Fated> TYPE = new Type<>(JaymosKingdoms.id("story_fated"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Fated> CODEC = CustomPacketPayload.codec(
			(p, buf) -> Live.CODEC.encode(buf, p.live), buf -> new Fated(Live.CODEC.decode(buf)));

		@Override
		public Type<Fated> type() {
			return TYPE;
		}
	}

	/** Player → server: the story is skipped for a guided first hour ({@link #GUIDED}), or isn't after all. */
	public record Guide(boolean on) implements CustomPacketPayload {
		public static final Type<Guide> TYPE = new Type<>(JaymosKingdoms.id("story_guide"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Guide> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.on), buf -> new Guide(buf.readBoolean()));

		@Override
		public Type<Guide> type() {
			return TYPE;
		}
	}

	/**
	 * (0.7.356) Player → server: the road, told after MCA's creator ({@link #roadOwed}). {@code road}: the answer's index;
	 * {@code roadRealm}: the realm named for a banished or sworn start (-1: none); {@code look}: the look of a heritage the
	 * road makes you (the afterlife's); {@code tone}: (0.7.474) a half-orc's skin on the greenskin road's slider
	 * ({@link GreenskinLife#TONE}); {@code people}: (Andy 2026-12-11) the people picked on the "Raised by another people"
	 * card's page ({@link RaisedPeoples.People} ordinal, -1: none).
	 */
	public record Road(int road, int roadRealm, int look, float tone, int people) implements CustomPacketPayload {
		public static final Type<Road> TYPE = new Type<>(JaymosKingdoms.id("story_road_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Road> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.road + 1);
				buf.writeVarInt(p.roadRealm + 1);
				buf.writeVarInt(p.look);
				buf.writeFloat(p.tone);
				buf.writeVarInt(p.people + 1);
			}, buf -> new Road(buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readVarInt(), buf.readFloat(), buf.readVarInt() - 1));

		@Override
		public Type<Road> type() {
			return TYPE;
		}
	}

	/**
	 * Player → server: Andy: "You also NEED to be able to go back from every screen". Back from MCA's creator (or from the
	 * road after it) into the story told before it: the story is unmade, MCA's creator is owed again with the look kept, and
	 * the story is asked again. Only while the road is still owed, so a character already set out can't be unmade this way.
	 */
	public record Retell() implements CustomPacketPayload {
		public static final Type<Retell> TYPE = new Type<>(JaymosKingdoms.id("story_retell"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Retell> CODEC = StreamCodec.unit(new Retell());

		@Override
		public Type<Retell> type() {
			return TYPE;
		}
	}

	/**
	 * Server → player: the story sent back was refused, and why ({@code reason}: realm, road, blood, class, flaws or
	 * unanswered). The story screen comes back at once with the reason on it, so a life that can't be lived is never
	 * the same page coming back with no word of what's wrong.
	 */
	public record Refused(String reason) implements CustomPacketPayload {
		public static final Type<Refused> TYPE = new Type<>(JaymosKingdoms.id("story_refused"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Refused> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeUtf(p.reason), buf -> new Refused(buf.readUtf(64)));

		@Override
		public Type<Refused> type() {
			return TYPE;
		}
	}

	/** Tells {@code player}'s story screen why the story it sent was refused ({@link Refused}). */
	private static void refuse(ServerPlayer player, String reason) {
		if (ServerPlayNetworking.canSend(player, Refused.TYPE)) {
			ServerPlayNetworking.send(player, new Refused(reason));
		}
	}

	private static boolean solmereReady(ServerPlayer player, HeritageVariants.@Nullable Variant variant) {
		if (variant == HeritageVariants.Variant.STAYEDBLOOD) {
			return true;
		}
		String problem = PowersCompat.solmereProblem(player.level().getServer());
		if (problem == null) {
			return true;
		}
		refuse(player, problem);
		return false;
	}

	private LifeStory() {
	}

	static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(LifeStory::hunt);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> huntedStill(server, handler.player));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(LifeStory::nobleTitles);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HUNTS.clear();
			DRESSED.clear();
			DEPARTED.clear();
			ROAD_ASKED.clear();
			LANDINGS.clear();
			TIMELOST_PENDING.clear();
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			DEPARTED.remove(handler.player.getUUID());
			PENDING.remove(handler.player.getUUID());
			ROAD_ASKED.remove(handler.player.getUUID());
			LANDINGS.remove(handler.player.getUUID());
			BEFORE_STORY.remove(handler.player.getUUID());
		});
		// (0.7.304) a death before the story was told shut its screen: it opens again on the new body
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			if (owed(newPlayer)) {
				ask(newPlayer, true);
			}
		});
		StoryStasis.register();
		StoryBegin.register();
		// the black screen that types "Who are you?" before a new character's story, and a rebirth's
		StoryIntro.register();
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(LifeStory::leftWorld);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(LifeStory::leftBand);
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Refused.TYPE, Refused.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Live.TYPE, Live.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Live.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			boolean untold = untold(player);
			live(player, payload);
			// (Andy 2026-12-12, "flow=road") a Vile soul skips MCA's creator: its look and name are drawn here, as a story left
			// to fate's are, and the road (the Vile soul's card and its page) is asked straight after
			if (untold && of(player) != null && Flaws.vile(player) && roadOwed(player) && McaCompat.destinyPending(player)) {
				McaCompat.fateLook(player, payload.gender(), Heritage.of(player));
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Skipped.TYPE, Skipped.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Skipped.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			boolean untold = untold(player);
			live(player, payload.live());
			if (untold && roadOwed(player)) {
				player.setAttached(SKIPPED, true);
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Fated.TYPE, Fated.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Fated.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!untold(player)) {
				return;
			}
			live(player, payload.live());
			if (of(player) == null) {
				return;
			}
			if (roadOwed(player)) {
				player.setAttached(SKIPPED, true);
			}
			// MCA's creator is never shown: its look and name are drawn here, and it counts as done
			if (McaCompat.destinyPending(player)) {
				McaCompat.fateLook(player, payload.live().gender(), Heritage.of(player));
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Guide.TYPE, Guide.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Guide.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (payload.on() && (untold(player) || roadOwed(player))) {
				player.setAttached(GUIDED, true);
			} else if (!payload.on()) {
				player.removeAttached(GUIDED);
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Road.TYPE, Road.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Road.TYPE, (payload, context) -> road(context.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(Retell.TYPE, Retell.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Retell.TYPE, (payload, context) -> retell(context.player()));
	}

	/** (gb-faith) The patron {@code player}'s story says they grew up praying to, or null (no faith page in their story). */
	public static @Nullable Patron faithOf(Player player) {
		Answer a = answer(player, Question.FAITH);
		return a == null ? null : a.patron();
	}

	/** Whether Jaymo's Powers is here (question 5 is asked, and its answer is an affinity). */
	public static boolean powers() {
		return FabricLoader.getInstance().isModLoaded("jaymospowers");
	}

	public static @Nullable List<String> of(Player player) {
		return player.getAttached(STORY);
	}

	/** {@code player}'s answer to {@code q}, or null (none, or not asked). */
	public static @Nullable Answer answer(Player player, Question q) {
		if (q == Question.FAITH) {
			String faith = player.getAttached(FAITH);
			for (Answer a : q.answers) {
				if (a.key.equals(faith)) {
					return a;
				}
			}
			return null;
		}
		List<String> story = of(player);
		if (story == null || story.size() <= q.ordinal()) {
			return null;
		}
		String key = story.get(q.ordinal());
		for (Answer a : q.answers) {
			if (a.key.equals(key)) {
				return a;
			}
		}
		return null;
	}

	/** Free points in {@code stat} {@code player}'s story gave (who raised them, what they did as a child). */
	public static int points(Player player, Stats.Stat stat) {
		// (0.7.420) a life from nothing gave the story's up; a finished aim pays them back double
		int n = Flaws.gaveUp(player) ? Flaws.repaid(player, stat.ordinal()) : storyPoints(player, stat);
		// (0.7.418) the free point a finished aim gave
		n += LifeAims.bonus(player, stat);
		return n;
	}

	/** (0.7.420) What the story itself gave in {@code stat} (who raised them, what they did as a child, Rustfall's weight). */
	static int storyPoints(Player player, Stats.Stat stat) {
		int n = 0;
		for (Question q : List.of(Question.RAISED, Question.CHILDHOOD)) {
			Answer a = answer(player, q);
			if (a != null && a.stat == stat) {
				n++;
			}
		}
		// (Andy, 2026-11-26) what the realm named gave: its land's and its creed's points (RealmGifts)
		n += RealmGifts.points(player, stat);
		// (0.7.349) years under Rustfall's weight
		if (stat == RUSTFALL_STAT && startedAs(player, Start.RUSTFALL)) {
			n++;
		}
		return n;
	}

	/** (0.7.349) Whether {@code player}'s story started as {@code start}. */
	static boolean startedAs(Player player, Start start) {
		Answer road = answer(player, Question.ROAD);
		return road != null && road.start == start;
	}

	/** Points to spend as they like that {@code player}'s story gave (a foundling's). */
	public static int freePoints(Player player) {
		// (0.7.420) the flaws taken pay a free point each; a life from nothing gave the foundling's up, to be paid back double
		return (Flaws.gaveUp(player) ? Flaws.repaid(player, Flaws.freeSlot()) : storyFreePoints(player)) + Flaws.points(player);
	}

	/** (0.7.420) The free point the story itself gave (a foundling's): 1 or 0. */
	static int storyFreePoints(Player player) {
		Answer a = answer(player, Question.RAISED);
		return a != null && a.freePoint ? 1 : 0;
	}

	/**
	 * Whether {@code player} still owes their story: a newcomer (no heritage, no class, no story yet) whose client has
	 * this mod. Anyone part-made before stories came finishes on the heritage and class screens instead.
	 */
	public static boolean owed(ServerPlayer player) {
		return untold(player) || roadOwed(player);
	}

	/** (0.7.356) Whether nothing of {@code player}'s story is told yet. */
	static boolean untold(ServerPlayer player) {
		return of(player) == null && Heritage.of(player) == null && Classes.classOf(player) == null && ServerPlayNetworking.canSend(player, Open.TYPE);
	}

	/**
	 * (0.7.356) Andy: "I want this screen to come after the Creator". Whether {@code player} told their story up to the
	 * road before MCA's creator, and still owes the road (its answer "" till then).
	 */
	static boolean roadOwed(ServerPlayer player) {
		return roadOwed(of(player)) && ServerPlayNetworking.canSend(player, Open.TYPE);
	}

	/** (0.7.356) Once MCA's creator is done, the road is asked (once; again on a new body or a rejoin). From {@link StoryStasis}. */
	static void askRoad(ServerPlayer player) {
		if (roadOwed(player) && !McaCompat.destinyPending(player) && !ROAD_ASKED.contains(player.getUUID())) {
			// a skipped story's start is fate's: the "let fate decide" road, taken for them (asked as ever if that can't be)
			if (player.hasAttached(SKIPPED)) {
				player.removeAttached(SKIPPED);
				// (a guided first hour's is the teaching house, and fate's only if that can't be)
				for (Start start : player.hasAttached(GUIDED) ? List.of(Start.WRITTEN, Start.FATE) : List.of(Start.FATE)) {
					for (int i = 0; i < Question.ROAD.answers.size() && roadOwed(player); i++) {
						if (Question.ROAD.answers.get(i).start == start) {
							road(player, new Road(i, -1, 0, GreenskinLife.TONE_DEFAULT, -1));
						}
					}
				}
				if (!roadOwed(player)) {
					return;
				}
			}
			ask(player, true);
		}
	}

	/** (0.7.356) Whether {@code story} is told up to the road, and the road not yet. */
	public static boolean roadOwed(@Nullable List<String> story) {
		return story != null && story.size() > Question.ROAD.ordinal() && story.get(Question.ROAD.ordinal()).isEmpty();
	}

	/**
	 * Opens the story screen for {@code player}, with the realms of the world to name. (0.7.356) With MCA's creator still
	 * to come, the story stops short of the road, which is asked once the creator is done.
	 */
	public static void ask(ServerPlayer player, boolean forced) {
		if (!ServerPlayNetworking.canSend(player, Open.TYPE) || roadOwed(player) && McaCompat.destinyPending(player)) {
			return;
		}
		if (roadOwed(player)) {
			ROAD_ASKED.add(player.getUUID());
		}
		// (0.7.228) a new world has no realm till someone walks up to a bell: one is raised first, so every page has realms to name
		MinecraftServer server = player.level().getServer();
		if (StoryGround.realmless(server) && !StoryGround.noRealm) {
			StoryGround.capital(server, player, () -> {
				if (!player.isRemoved() && owed(player)) {
					ask(player, forced);
				}
			});
			return;
		}
		List<Realm> realms = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen()) {
				Patron patron = RealmFaiths.patron(server, f);
				realms.add(dressed(Factions.level(server), f).keeping(patron == null ? "" : patron.key, GreatWars.creed(server, f).key()));
			}
		}
		// (Andy 2026-12-12) a Vile soul's road still to be told: the screen is told so, and opens on its card (Flaws#VILE)
		List<String> unlocked = new ArrayList<>(RoadLocks.opened(server, player));
		if (roadOwed(player) && Flaws.vile(player)) {
			unlocked.add(Flaws.VILE_KEY);
		}
		ServerPlayNetworking.send(player, new Open(forced, List.copyOf(realms), untold(player) && McaCompat.destinyPending(player), mates(player),
			List.copyOf(unlocked), RoadLocks.shutKeys(server)));
	}

	/** The answer at {@code index} of {@code q}, or null (out of range, or not asked). */
	private static @Nullable Answer at(Question q, List<Integer> answers) {
		if (!q.asked() || q.ordinal() >= answers.size()) {
			return null;
		}
		int i = answers.get(q.ordinal());
		return i >= 0 && i < q.answers.size() ? q.answers.get(i) : null;
	}

	/** A realm to name in a story: there, standing, and a realm. */
	private static @Nullable Faction realm(MinecraftServer server, int id) {
		Faction f = id < 0 ? null : Factions.get(server, id);
		return f != null && f.type().isRealm() && !f.fallen() ? f : null;
	}

	/** The story's look of {@code kind}: the first of the childhood's leanings that is one of its looks (0: its first). */
	public static int lookFor(Heritage.Kind kind, @Nullable Answer childhood) {
		if (childhood == null) {
			return 0;
		}
		for (String key : childhood.looks) {
			HeritageVariants.Variant v = HeritageVariants.Variant.byKey(key);
			if (v != null && v.heritage == kind) {
				return v.index();
			}
		}
		return 0;
	}

	/** The power a story's start echoes (its calling), or "". */
	public static String echo(Start start) {
		return switch (start) {
			case CAVE -> "web";
			case SHIPWRECK -> "darktide";
			case MONOLITH -> "wind";
			case SKYFALL -> "gravity";
			case BURNED -> "smoke";
			case SNOWED -> "cryo";
			case CAPTIVE, CHAINED -> "zfighter";
			// (0.7.417) a bench-made android is a Z Fighter's kind of body, the lab's mark is a thing a bite or a tinker did
			case ANDROID -> "zfighter";
			case WHALERS -> "darktide";
			// (0.7.349) the other worlds: a fall under the moon's light weight, the Verdant World's warriors, years in Rustfall's
			// mines, the black hole's pull, a demon master's hall, the dead's own master
			case MOON, MAW -> "gravity";
			case VERDANT, RUSTFALL, DEMON, AFTERLIFE -> "zfighter";
			default -> "";
		};
	}

	/**
	 * (Andy 2026-12-11, round 3 "gobbirth2") Born in the goblin's warren and still a goblin (no road made them another): they
	 * wake in a monster's form, as the monster-born do.
	 */
	private static boolean goblinBorn(ServerPlayer player) {
		List<String> story = player.getAttached(STORY);
		return story != null && !story.isEmpty() && GOBLIN_BIRTH.equals(story.get(0)) && Heritage.of(player) == Heritage.Kind.GOBLIN;
	}

	/** From the story screen: live this life, all of it at once. */
	private static void live(ServerPlayer player, Live live) {
		if (!untold(player)) {
			return;
		}
		// (kept so going back into the story from MCA's creator can undo the oath the story swore, Retell)
		BEFORE_STORY.put(player.getUUID(), Patrons.state(player));
		MinecraftServer server = player.level().getServer();
		Answer born = at(Question.BORN, live.answers()), raised = at(Question.RAISED, live.answers()), child = at(Question.CHILDHOOD, live.answers()),
			youth = at(Question.YOUTH, live.answers()), turn = at(Question.TURN, live.answers()), road = at(Question.ROAD, live.answers()),
			faith = at(Question.FAITH, live.answers());
		// A road with no realm to name (never named, or the realm has fallen) while MCA's creator is still to come waits for
		// after it like any road does, rather than refusing the whole story (Andy was stuck on the story page over this)
		// (with no realm standing at all, the road is kept: its realm is raised as it loads, in depart)
		boolean realmless = StoryGround.realmless(server);
		if (road != null && road.realm && realm(server, live.roadRealm()) == null && !realmless && McaCompat.destinyPending(player)) {
			road = null;
		}
		// (0.7.356) with MCA's creator still to come, the road is told after it ({@link #road})
		boolean later = road == null && McaCompat.destinyPending(player);
		if (born == null || raised == null || child == null || youth == null || road == null && !later || powers() && turn == null
			|| road != null && !road.offered()) {
			refuse(player, "unanswered");
			return;
		}
		// (0.7.420) at most two flaws, known ids only: the client is not trusted with that
		if (!Flaws.valid(live.flaws(), live.switches())) {
			refuse(player, "flaws");
			return;
		}
		// (0.7.419) a locked road is only for a deed done in this world or a past that opens it: the client is not trusted with that
		if (road != null && !RoadLocks.allowed(server, player, road.start, q -> {
			Answer a = at(q, live.answers());
			return a == null ? null : a.key;
		})) {
			refuse(player, "road");
			return;
		}
		// the heritage and class picked over the story's, if any: a heritage open to them, any class
		Heritage.Kind heritage = born.heritage;
		if (live.heritage() >= 0) {
			Heritage.Kind[] kinds = Heritage.Kind.values();
			if (live.heritage() >= kinds.length || !RaisedPeoples.bornOpen(server, player, kinds[live.heritage()])) {
				refuse(player, "blood");
				return;
			}
			heritage = kinds[live.heritage()];
		}
		// (0.7.448) the questions asked were the birthplace's: an answer for another blood (a vat-born's Tinkerer) is refused
		for (Answer a : new Answer[] {raised, child, youth, turn}) {
			if (a != null && !a.fits(born.heritage)) {
				refuse(player, "blood");
				return;
			}
		}
		// (0.7.349) the Verdant World's start is the Verdant-born's alone (0.7.355: the demon master's, the Emberborn's); the afterlife's makes you Divine-born
		if (road != null && !road.fits(heritage)) {
			refuse(player, "road");
			return;
		}
		// (Andy 2026-12-11) the people picked on the "Raised by another people" card's page, one met and fit for the blood; a
		// haven's card only for a blood whose own have been met (RaisedPeoples)
		RaisedPeoples.People people = null;
		if (road != null && road.start == Start.GREENSKIN) {
			people = RaisedPeoples.pick(server, player, live.people(), heritage);
			if (people == null) {
				refuse(player, "road");
				return;
			}
		}
		if (road != null && road.start == Start.HAVEN && !RaisedPeoples.havenOpen(server, player, heritage)) {
			refuse(player, "road");
			return;
		}
		// (Andy 2026-12-12) the Vile soul's card is the road of one who ticked it, and theirs alone; its page picks the people
		if (road != null && (road.start == Start.VILE_SOUL) != ((live.switches() & Flaws.VILE) != 0)) {
			refuse(player, "road");
			return;
		}
		if (road != null && road.start == Start.VILE_SOUL) {
			people = RaisedPeoples.pickVile(live.people());
			if (people == null) {
				refuse(player, "road");
				return;
			}
		}
		// (Andy 2026-12-11) the blood picked on the "Of another blood" card's page, one woken in them (BloodWakes)
		Heritage.Kind bloodline = null;
		if (road != null && road.start == Start.BLOODLINE) {
			bloodline = BloodWakes.bloodlinePick(player, live.people());
			if (bloodline == Heritage.Kind.SOLMERI && !solmereReady(player, HeritageVariants.at(bloodline, live.look()))) {
				return;
			}
			if (bloodline == null) {
				refuse(player, "road");
				return;
			}
		}
		Heritage.Kind made = road == null ? null : bloodline != null ? bloodline : RaisedPeoples.made(road, people);
		// (0.7.501) an earned blood (the Bio-built's vats) is only born to one it has woken in, unless the road makes another
		if (made == null && !RaisedPeoples.bornOpen(server, player, heritage)) {
			refuse(player, "blood");
			return;
		}
		if (made != null) {
			heritage = made;
			// (no toast: the player picked this road themselves)
			Heritage.unlockQuietly(player, heritage);
		}
		RaisedPeoples.raised(player, people);
		// (Andy, 2026-11-17) a bound blood's faith is its patron's, whatever page came back (Faiths.bound)
		Patron bound = Faiths.bound(heritage);
		if (bound != null) {
			faith = Question.FAITH.answers.stream().filter(a -> a.patron() == bound).findFirst().orElse(faith);
		}
		Faction nobleRealm = raised.realm ? realm(server, live.raisedRealm()) : null;
		Faction roadRealm = road != null && road.realm ? realm(server, live.roadRealm()) : null;
		// (Andy 2026-12-04: "it should always load your start, and you can skip later") with no realm standing yet, an answer
		// that names one names the first to stand: a road's is raised as it loads (depart), a noble family's waits for it
		// (NOBLE_OWED). Only a realm named that has fallen since is refused, and the page asks for another.
		if (!realmless && (raised.realm && nobleRealm == null || road != null && road.realm && roadRealm == null)) {
			refuse(player, "realm");
			return;
		}
		Classes.PlayerClass[] classes = Classes.PlayerClass.values();
		Classes.PlayerClass cls = live.cls() >= 0 && live.cls() < classes.length ? classes[live.cls()] : youth.cls;
		String option = cls != null && live.option() >= 0 && live.option() < cls.options.size() ? cls.options.get(live.option()) : "";
		// (class trees) a youth that drifted makes no class yet
		boolean classless = cls == null && youth.cls == null && live.cls() < 0;
		if (!classless && (cls == null || !cls.options.isEmpty() && option.isEmpty())) {
			refuse(player, "class");
			return;
		}
		// (Andy, 2026-11-17) a Cleric serves the patron they grew up praying to; only one with no faith in their story picks
		// (a Cleric's options lack the Ash Whisperer; a Warlock's pact is with a demon, whatever their faith)
		if (cls == Classes.PlayerClass.CLERIC && faith != null && faith.patron() != null
			&& cls.options.contains(faith.patron().key)) {
			option = faith.patron().key;
		}

		if (live.gender() == 0 || live.gender() == 1) {
			player.setAttached(GENDER, live.gender() == 1 ? FEMALE : MALE);
		}
		// the story first, so the heritage's settling counts its points
		player.setAttached(STORY, List.of(born.key, raised.key, child.key, youth.key, turn == null ? "" : turn.key, road == null ? "" : road.key));
		// (gb-faith) who they grew up praying to: sworn to it from the start (Patrons.storyStart, below)
		if (faith != null) {
			player.setAttached(FAITH, faith.key);
		}
		// (Powers' Motion patch 1) the temperament the story makes, fixed for good; told once the road is chosen too
		PlayerTemperaments.settle(player, road != null);
		// (0.7.420) the harder life they chose: flaws, hard-road options, the points given up (counted off the story just saved)
		Flaws.choose(player, live.flaws(), live.switches());
		// the ideal, bond and flaw they play true to (Sparks)
		Sparks.choose(player, live.sparks(), road == null ? null : road.start);
		Heritage.set(player, heritage);
		// (0.7.509) the patron of their blood is known; a devout upbringing starts sworn
		Patrons.storyStart(player);
		// (the Wroth's is you, so the look you chose is theirs)
		HeritageVariants.choose(player, heritage, road != null && road.start == Start.VILE_SOUL && people != RaisedPeoples.People.WROTH ? RaisedPeoples.anyLook(player, heritage)
			: RaisedPeoples.look(people, heritage, live.look()));
		if (classless) {
			Classes.setNone(player);
		} else {
			Classes.set(player, cls, option);
		}
		Stats.attributes(player);

		RandomSource random = player.getRandom();
		String power = "";
		if (turn != null) {
			power = turn.power;
			if (FATE.equals(power) && random.nextFloat() < FATE_LEANS) {
				power = child.power;
			}
			PowersCompat.affinity(player, power);
		}
		// (Andy, 2026-11-26) the realm a noble family held its title in gives what it gives its own (RealmGifts)
		RealmGifts.clear(player);
		player.removeAttached(NOBLE_OWED);
		if (nobleRealm != null) {
			atLeast(player, nobleRealm, NOBLE_REPUTATION);
			RealmGifts.give(player, nobleRealm, false);
		} else if (raised.realm) {
			player.setAttached(NOBLE_OWED, true);
		}

		if (road == null) {
			// (0.7.356) the calling kept for the road, told after MCA's creator
			player.setAttached(CALLING, power);
			return;
		}
		setOut(player, road, roadRealm, power);
	}

	/**
	 * Back into the story from MCA's creator or the road ({@link Retell}): what the story set is unmade (as {@code /kingdom
	 * story reset} does), the patron state from before it is put back, MCA's creator is owed again (the look made so far is
	 * kept) and the story is asked again. The client keeps its answers, so the story opens as it was left.
	 */
	private static void retell(ServerPlayer player) {
		if (!roadOwed(player)) {
			return;
		}
		unmake(player);
		RealmGifts.clear(player);
		Patrons.State before = BEFORE_STORY.remove(player.getUUID());
		if (before != null) {
			Patrons.restore(player, before);
		}
		McaCompat.destinyAgain(player);
		ask(player, true);
	}

	/** (0.7.304) Sets out once MCA's creator is done: till then they're held in stasis over the world (StoryStasis). */
	private static void setOut(ServerPlayer player, Answer road, @Nullable Faction roadRealm, String power) {
		// (0.7.419) a road taken stays open to them for good, whatever happens to the deeds
		RoadLocks.note(player, road.start);
		BEFORE_STORY.remove(player.getUUID());
		player.setAttached(ROAD, road.start.setsOutAs().name() + "|" + (roadRealm == null ? -1 : roadRealm.id()) + "|" + power);
		if (!McaCompat.destinyPending(player)) {
			depart(player);
		}
	}

	/**
	 * (0.7.356) From the road screen after MCA's creator: where the story starts. The Verdant World's road is still the
	 * Verdant-born's alone, and the afterlife's still makes you Divine-born.
	 */
	private static void road(ServerPlayer player, Road payload) {
		if (!roadOwed(player)) {
			return;
		}
		List<Answer> roads = Question.ROAD.answers;
		Answer road = payload.road() >= 0 && payload.road() < roads.size() ? roads.get(payload.road()) : null;
		Heritage.Kind heritage = Heritage.of(player);
		if (road == null || !road.offered() || !road.fits(heritage)) {
			refuse(player, "road");
			return;
		}
		// (0.7.419) the same lock check as the whole story's: the past is the story told before the creator
		if (!RoadLocks.allowed(player.level().getServer(), player, road.start, q -> {
			Answer a = answer(player, q);
			return a == null ? null : a.key;
		})) {
			refuse(player, "road");
			return;
		}
		Faction roadRealm = road.realm ? realm(player.level().getServer(), payload.roadRealm()) : null;
		// (2026-12-04) with no realm standing, the first is raised as the road loads (depart)
		if (road.realm && roadRealm == null && !StoryGround.realmless(player.level().getServer())) {
			refuse(player, "realm");
			return;
		}
		// (Andy 2026-12-11) the people picked on the "Raised by another people" card's page; a haven's card only for a blood whose
		// own have been met (RaisedPeoples)
		RaisedPeoples.People people = null;
		if (road.start == Start.GREENSKIN) {
			people = RaisedPeoples.pick(player.level().getServer(), player, payload.people(), heritage);
			if (people == null) {
				refuse(player, "road");
				return;
			}
		}
		if (road.start == Start.HAVEN && !RaisedPeoples.havenOpen(player.level().getServer(), player, heritage)) {
			refuse(player, "road");
			return;
		}
		// (Andy 2026-12-12) one who ticked Vile soul takes its card, and only they do; its page picks the people
		if ((road.start == Start.VILE_SOUL) != Flaws.vile(player)) {
			refuse(player, "road");
			return;
		}
		if (road.start == Start.VILE_SOUL) {
			people = RaisedPeoples.pickVile(payload.people());
			if (people == null) {
				refuse(player, "road");
				return;
			}
		}
		// (Andy 2026-12-11) the blood picked on the "Of another blood" card's page, one woken in them (BloodWakes)
		Heritage.Kind bloodline = null;
		if (road.start == Start.BLOODLINE) {
			bloodline = BloodWakes.bloodlinePick(player, payload.people());
			if (bloodline == Heritage.Kind.SOLMERI && !solmereReady(player, heritage == bloodline
				? HeritageVariants.of(player) : HeritageVariants.at(bloodline, payload.look()))) {
				return;
			}
			if (bloodline == null) {
				refuse(player, "road");
				return;
			}
		}
		RaisedPeoples.raised(player, people);
		Heritage.Kind made = bloodline != null ? bloodline : RaisedPeoples.made(road, people);
		if (made != null && heritage != made) {
			Heritage.unlockQuietly(player, made);
			Heritage.set(player, made);
			// (Andy 2026-12-12, "random=look") a Vile soul's look is drawn at random: its looks were never shown
			HeritageVariants.choose(player, made, road.start == Start.VILE_SOUL ? RaisedPeoples.anyLook(player, made)
				: RaisedPeoples.look(people, made, payload.look()));
			Stats.attributes(player);
		} else if (people == RaisedPeoples.People.SCALEBANE) {
			// (a Beastfolk already: the Scalebound's look)
			HeritageVariants.choose(player, made, RaisedPeoples.look(people, made, payload.look()));
			Stats.attributes(player);
		}
		if (road.start == Start.GREENSKIN) {
			// (0.7.474) the skin they'd have as a half-orc (the slider on the greenskin road)
			player.setAttached(GreenskinLife.TONE, Mth.clamp(payload.tone(), 0.0F, 1.0F));
		}
		List<String> story = new ArrayList<>(of(player));
		story.set(Question.ROAD.ordinal(), road.key);
		player.setAttached(STORY, List.copyOf(story));
		PlayerTemperaments.settle(player, true);
		// (0.7.509) a devout road starts sworn; the road may have changed the blood and temperament, so start the story afresh
		Patrons.storyRestart(player);
		// (0.7.420) a road told after the creator may add story points of its own (Rustfall's), which a life from nothing gives up too
		if (road.start == Start.RUSTFALL) {
			Flaws.giveUpMore(player, RUSTFALL_STAT, 1);
		}
		String power = player.getAttached(CALLING);
		player.removeAttached(CALLING);
		setOut(player, road, roadRealm, power == null ? "" : power);
	}

	/** (0.7.304) Whether {@code player} has told their story and not yet been put where it starts. */
	static boolean departing(ServerPlayer player) {
		return player.hasAttached(ROAD);
	}

	/**
	 * (0.7.304) Sets {@code player} on the road their story ends with: what the start needs is made first (they wait in
	 * stasis), then they're put there. Done once; the road stays owed till they're really there, so a death, a
	 * disconnect or a lost start-up on the way can't cost them the start they chose.
	 */
	public static void depart(ServerPlayer player) {
		String road = player.getAttached(ROAD);
		if (road == null || !DEPARTED.add(player.getUUID())) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		String[] parts = road.split("\\|", -1);
		Start chosen;
		try {
			chosen = Start.valueOf(parts[0]);
		} catch (IllegalArgumentException e) {
			chosen = Start.WILD;
		}
		int realmId = -1;
		if (parts.length > 1) {
			try {
				realmId = Integer.parseInt(parts[1]);
			} catch (NumberFormatException ignored) {
				// the wild, then
			}
		}
		String calling = parts.length > 2 ? parts[2] : "";
		Faction roadRealm = realmId >= 0 ? realm(server, realmId) : null;
		Answer raised = answer(player, Question.RAISED);
		Classes.PlayerClass cls = Classes.classOf(player);
		String option = Classes.of(player).option();
		Heritage.Kind bornAs = Heritage.of(player);
		java.util.UUID id = player.getUUID();
		if (raised == null || !Classes.decided(player) || bornAs == null) {
			// unmade since (/kingdom story reset): nothing to set out on
			player.removeAttached(ROAD);
			DEPARTED.remove(id);
			return;
		}
		// (Andy: "it should keep them in the loading screen so they can read the tips for as long as it takes to load,
		// rather than getting teleported") up now, before anything is searched for or made
		StoryGround.holdNow(player, StoryGround.ARRIVING);
		StoryGround.setOut(player);
		RandomSource random = player.getRandom();
		boolean byFate = chosen == Start.FATE;
		Start road0 = byFate ? fated(server, player, random) : chosen;
		// (0.7.605) fate may now give a realm's road (banished, sworn, the cells): a realm of its own choosing
		Faction realmFor = byFate && road0.realm && roadRealm == null ? capital(server, random) : roadRealm;
		Departure departure = new Departure(id, road, realmFor, bornAs, raised, cls, option, calling, byFate, new Wanted(origin(server.overworld(), player, random)), null);
		// (2026-12-03) the wait from here on may be skipped (after a while)
		PENDING.put(id, new Pending(departure, road0, System.currentTimeMillis()));
		StoryBegin.offerSkip(player);
		prepare(server, player, departure, road0);
	}

	/**
	 * What {@code road0} needs and the world hasn't got is made first (a capital, a harbour, a milestone, the land ahead:
	 * they wait behind the loading screen), then {@code departure} is set out on. Done again from a new point when nowhere
	 * was found ({@link Departure#elsewhere}).
	 */
	private static void prepare(MinecraftServer server, ServerPlayer player, Departure departure, Start road0) {
		java.util.UUID id = player.getUUID();
		RandomSource random = player.getRandom();
		Faction realmFor = departure.realmFor();
		Heritage.Kind bornAs = departure.bornAs();
		java.util.function.Consumer<Start> go = start -> departure.go(server, start);
		// (0.7.228) what the start needs and the world hasn't got is made first: a capital, a harbour (they wait a moment)
		if (road0.realm && realmFor == null && StoryGround.realmless(server)) {
			// (Andy 2026-12-04: "it should always load your start, and you can skip later") a realm's road told with no realm
			// standing: the first capital is raised for it now (tried afresh), then the road is taken in it. Should none rise,
			// it's all tried again from a new point, as for any start nowhere could be found for
			Start realmRoad = road0;
			StoryGround.capitalFor(server, player, () -> {
				Pending pending = PENDING.get(id);
				if (pending == null || pending.departure() != departure) {
					return;
				}
				Faction raisedFor = capital(server, random);
				if (raisedFor == null) {
					departure.elsewhere(server, realmRoad);
					return;
				}
				Departure named = departure.inRealm(raisedFor);
				PENDING.put(id, new Pending(named, realmRoad, pending.since()));
				named.go(server, realmRoad);
			});
		} else if (road0 == Start.HONOR_SQUIRE) {
			// (its island lies far out at sea and is made first; the road only opens to one who has found it, so it is there to make)
			BlockPos there = HonorCity.where(server);
			if (there == null) {
				departure.elsewhere(server, road0);
			} else {
				StoryGround.aheadIn(player, server.overworld(), there, HONOR_LAND, () -> go.accept(road0));
			}
		} else if (road0 == Start.CITY && capital(server, random) == null) {
			StoryGround.capital(server, player, () -> go.accept(Start.CITY));
		} else if (road0 == Start.WHALERS) {
			// (0.7.235) always made ready first, even with a berth in port: her sea must be ticking for her to float
			// (Tiv) at a harbour nobody else's whaler story started from (a party mate's on this road is shared)
			Landing crewMate = together(player, Start.WHALERS, null);
			StoryGround.harbour(player, departure.wanted().origin, freeFor(player, crewMate == null ? null : crewMate.who, PLACE_APART), () -> go.accept(Start.WHALERS),
				() -> departure.elsewhere(server, Start.WHALERS));
		} else if (road0 == Start.TRADER) {
			// (0.7.414) a milestone to wake beside: a capital, a second town and the road between them are raised if the world has none
			StoryGround.milestone(player, departure.wanted().origin, () -> go.accept(Start.TRADER), () -> departure.elsewhere(server, Start.TRADER));
		} else if (road0 == Start.GREENSKIN && RaisedPeoples.of(player) == RaisedPeoples.People.HORNKIN && netherAhead(server, departure.wanted().origin) != null) {
			// (Andy 2026-12-11) a Hornkin-born wakes at a war fort in the Nether: its land (and the ground a new fort would need, with
			// its piglin rivals) is made first, behind the loading screen
			ServerLevel nether = Stacked.level(server, net.minecraft.world.level.Level.NETHER);
			StoryGround.aheadIn(player, nether, netherAhead(server, departure.wanted().origin), HORNKIN_LAND, () -> go.accept(road0));
		} else if (road0 == Start.GREENSKIN && RaisedPeoples.of(player) == RaisedPeoples.People.WROTH && WrothSoul.hold(player) instanceof BlockPos hold) {
			// (Andy 2026-12-26) the Wroth's own: the hold they wake in is made first, behind the loading screen
			StoryGround.aheadIn(player, WrothSoul.level(player), hold, WrothSoul.LAND, () -> go.accept(road0));
		} else if (road0 == Start.GREENSKIN && campRaised(RaisedPeoples.of(player)) && noCampFree(server, player, departure.wanted().origin)) {
			// (Andy 2026-12-16) no camp of their people stands free (camps rise in play, so a new world has none): one is
			// raised for them (RaisedCamps), its land made first behind the loading screen; no site found, looked for elsewhere
			ServerLevel overworld = server.overworld();
			BlockPos site = RaisedCamps.plan(overworld, player, RaisedCamps.kind(RaisedPeoples.of(player)), departure.wanted().origin);
			if (site == null) {
				departure.elsewhere(server, road0);
			} else {
				StoryGround.aheadIn(player, overworld, site, RaisedCamps.LAND, () -> go.accept(road0));
			}
		} else if (road0 == Start.VILLAGE || road0 == Start.SHIPWRECK || road0 == Start.HAVEN) {
			// (Deck crash 2026-11-13 07:43) the land where the start will most likely put them is made first, in the
			// background, while they wait behind the loading screen; making it as the start ran held the server thread
			BlockPos there = together(player, road0, null) == null ? landAhead(server, player, road0, bornAs, departure.wanted().origin) : null;
			if (there != null) {
				if (road0 == Start.SHIPWRECK) {
					StoryGround.ahead(player, there, () -> go.accept(road0));
				} else {
					// Load the houses and the neighbouring chunks needed to check their bed claims.
					StoryGround.aheadIn(player, server.overworld(), there, 5, () -> go.accept(road0));
				}
			} else {
				go.accept(road0);
			}
		} else {
			go.accept(road0);
		}
	}

	/** Whether {@code people}'s start wakes by a camp that is raised for it when none stands (not the Hornkin's fort, nor the illagers' outposts). */
	private static boolean campRaised(RaisedPeoples.@Nullable People people) {
		return people != RaisedPeoples.People.HORNKIN && people != RaisedPeoples.People.ILLAGER && people != RaisedPeoples.People.WROTH;
	}

	/** (Andy 2026-12-16) Whether no camp {@code player}'s people would raise them in ({@link #arrive}'s) stands free in the world. */
	private static boolean noCampFree(MinecraftServer server, ServerPlayer player, BlockPos origin) {
		ServerLevel level = server.overworld();
		RaisedPeoples.People people = RaisedPeoples.of(player);
		if (people == RaisedPeoples.People.SCALEBANE) {
			return sellswordCamp(server, origin, f -> freePlace(level, f.seat())) == null;
		}
		return GreenskinLife.home(server, origin, f -> greenskinKind(server, people).test(f) && freePlace(level, f.seat())) == null;
	}

	/** The camps that may raise {@code people}: an orc camp for a half-orc or a born orc, a goblin village for the goblins', any for none. */
	private static java.util.function.Predicate<Faction> greenskinKind(MinecraftServer server, RaisedPeoples.@Nullable People people) {
		return people == null ? f -> true
			: people == RaisedPeoples.People.HALF_ORC || people == RaisedPeoples.People.ORC ? f -> Camps.orc(server, f.id())
			: f -> Camps.goblin(server, f.id());
	}

	/**
	 * A player setting out on their road ({@link #depart}), to be put at {@code start} once what it needs is ready, and
	 * once its land is made ({@link Wanted}): tried again till it is, at most {@link #LAND_TRIES} times.
	 */
	private record Departure(java.util.UUID id, String road, @Nullable Faction realmFor, Heritage.Kind bornAs, Answer raised,
		Classes.PlayerClass cls, String option, String calling, boolean byFate, Wanted wanted, @Nullable Start skippedFrom) {
		void go(MinecraftServer server, Start start) {
			// (2026-12-03) a try left from a road since skipped (a capital or harbour finished late): not this road any more
			Pending pending = PENDING.get(id);
			if (pending != null && pending.departure() != this) {
				return;
			}
			// (0.7.304) whoever they are by the time it's ready: a death on the way makes a new body
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null || !departing(p)) {
				// gone meanwhile: the road is still owed, and set out on again when they're back
				DEPARTED.remove(id);
				PENDING.remove(id);
				return;
			}
			// (0.7.419) the road fate (or a fallback) set them on stays theirs as well
			RoadLocks.note(p, start);
			// (the loading screen up before they're let down out of stasis and moved: a new body may not have it yet)
			StoryGround.holdNow(p, StoryGround.ARRIVING);
			p.removeAttached(ROAD);
			DEPARTED.remove(id);
			StoryStasis.release(p);
			wanted.tries++;
			boolean arrived;
			WANTED = wanted;
			SKIPPING = skippedFrom != null;
			// (2026-12-03, Andy: "Begin Journey") what the start lays on them is set aside till they begin (StoryBegin)
			StoryBegin.trying(p);
			try {
				arrived = arrive(p, start, realmFor, bornAs, raised, cls, option, calling, byFate);
			} finally {
				WANTED = null;
				SKIPPING = false;
			}
			if (arrived) {
				PENDING.remove(id);
				// held where they woke till Begin Journey; not where something else moves them on after (Powers' future, a whaler's deck)
				Start landed = LANDED_AS;
				StoryBegin.landed(p, start != Start.TIMELOST && landed != Start.WHALERS);
				if (skippedFrom != null) {
					StoryBegin.later(p, () -> p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.story.skipped_load",
						Component.translatable("story.jaymoskingdoms.road." + skippedFrom.name().toLowerCase(Locale.ROOT))).withStyle(ChatFormatting.GRAY)));
				}
				return;
			}
			StoryBegin.untried(p);
			// the land isn't made yet: the road stays owed (a disconnect meanwhile keeps it), they're held again behind the
			// loading screen, and it's made in the background before the next try
			p.setAttached(ROAD, road);
			DEPARTED.add(id);
			List<ChunkPos> land = wanted.next();
			if (land.isEmpty()) {
				// (2026-12-03) nowhere for this start round here, and no land left to make for it: looked for again elsewhere
				elsewhere(server, start);
				return;
			}
			PENDING.put(id, new Pending(this, start, pending != null ? pending.since() : System.currentTimeMillis()));
			JaymosKingdoms.LOGGER.info("{}'s start ({}) waits for {} chunks of land to be made first (try {})", p.getName().getString(), start,
				land.size(), wanted.tries);
			// (2026-12-03, Andy: "the long screens are fine as long as the player gets what they picked") the start's own
			// place is waited on for as long as it takes; only the wild taken in its stead gives up after LAND_WAIT_MS
			StoryGround.ahead(p, land, wanted.chosenWait ? Long.MAX_VALUE : wanted.deadline(), () -> go(server, start));
		}

		/**
		 * (2026-12-07, Andy: "this kind of message should never appear, it has no reason to stop a search") Nowhere could be
		 * found for {@code start} round this setting out's point (or made for it): the road stays owed, the player stays held
		 * behind the loading screen, and after {@link #ELSEWHERE_MS} it's all tried again, what it needs made first, from a
		 * new point ({@link #origin}). It goes on till a place turns up; the skip load button comes up after its usual wait.
		 */
		void elsewhere(MinecraftServer server, Start start) {
			Pending pending = PENDING.get(id);
			if (pending != null && pending.departure() != this) {
				return;
			}
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null) {
				DEPARTED.remove(id);
				PENDING.remove(id);
				return;
			}
			p.setAttached(ROAD, road);
			DEPARTED.add(id);
			Departure next = new Departure(id, road, realmFor, bornAs, raised, cls, option, calling, byFate,
				new Wanted(origin(server.overworld(), p, p.getRandom())), skippedFrom);
			PENDING.put(id, new Pending(next, start, pending != null ? pending.since() : System.currentTimeMillis()));
			JaymosKingdoms.LOGGER.info("{}'s start ({}) found nowhere round {}, {}; looking again from {}, {}", p.getName().getString(), start,
				wanted.origin.getX(), wanted.origin.getZ(), next.wanted.origin.getX(), next.wanted.origin.getZ());
			StoryGround.pause(p, next.wanted.origin, ELSEWHERE_MS, () -> {
				Pending now = PENDING.get(id);
				if (now == null || now.departure() != next) {
					return;
				}
				ServerPlayer q = server.getPlayerList().getPlayer(id);
				if (q == null || !departing(q)) {
					// gone meanwhile: the road is still owed, and set out on again when they're back
					DEPARTED.remove(id);
					PENDING.remove(id);
					return;
				}
				prepare(server, q, next, start);
			});
		}

		/** The same road, taken in {@code realm} (the first capital, raised for it). */
		Departure inRealm(Faction realm) {
			return new Departure(id, road, realm, bornAs, raised, cls, option, calling, byFate, wanted, skippedFrom);
		}

		/** The same road, skipped from {@code from}: set out on in the wild, with land of its own to look for. */
		Departure skip(Start from) {
			return new Departure(id, road, realmFor, bornAs, raised, cls, option, calling, byFate, new Wanted(wanted.origin), from);
		}
	}

	/**
	 * (2026-12-03, Andy: "after 2m of wait, a 'skip load' button should appear asking if they want to skip the wait and wild
	 * spawn instead") The skip load button: {@code player}'s road, waited on {@link StoryBegin#SKIP_AFTER_MS}, is set out on in the wild instead; what it was making for them is let go.
	 */
	static void skipLoad(ServerPlayer player) {
		java.util.UUID id = player.getUUID();
		Pending pending = PENDING.get(id);
		if (pending == null || pending.departure().skippedFrom() != null || !departing(player)) {
			return;
		}
		if (System.currentTimeMillis() - pending.since() < StoryBegin.SKIP_AFTER_MS - StoryBegin.SKIP_SLACK_MS) {
			return;
		}
		JaymosKingdoms.LOGGER.info("{} skipped the wait for their start ({}); setting out in the wild", player.getName().getString(), pending.start());
		StoryGround.drop(player);
		RaisedCamps.forget(player);
		Departure skipped = pending.departure().skip(pending.start());
		PENDING.put(id, new Pending(skipped, Start.WILD, pending.since()));
		DEPARTED.add(id);
		skipped.go(player.level().getServer(), Start.WILD);
	}

	/** The start {@link #arrive} last put a player at (server thread only). */
	private static @Nullable Start LANDED_AS;

	/**
	 * Where a village or shipwreck start will most likely put {@code player}: the place {@link #begin} looks at first (a
	 * realm of their own people's seat, else the nearest fitting village; a beached wreck, else any), so its land can be
	 * made ready before they're put there ({@link StoryGround#ahead}). Null: nowhere found (the start makes do as ever).
	 * Looked for from the departure's own random point ({@code spawn}, {@link #origin}), as {@link #begin} will.
	 */
	private static @Nullable BlockPos landAhead(MinecraftServer server, ServerPlayer player, Start start, Heritage.Kind heritage, BlockPos spawn) {
		ServerLevel level = server.overworld();
		if (start == Start.SHIPWRECK) {
			BlockPos beached = structure(level, BuiltinStructures.SHIPWRECK_BEACHED, spawn);
			return beached != null ? beached : Scout.nearest(level, StructureTags.SHIPWRECK, spawn, STRUCTURE_SEARCH);
		}
		Faction standing = StoryHomes.standing(server, player, heritage, spawn, f -> freePlace(level, f.seat()));
		if (standing != null) {
			return standing.seat();
		}
		BlockPos village = Scout.nearest(level, villages(heritage), spawn, STRUCTURE_SEARCH);
		return village != null ? village : Scout.nearest(level, StructureTags.VILLAGE, spawn, STRUCTURE_SEARCH);
	}

	/**
	 * Puts {@code player} at {@code start}, kits them out and tells them where their story has brought them. False: the
	 * land the start needs isn't made yet ({@link #WANTED}), nothing done; it's made and they're put there after.
	 */
	private static boolean arrive(ServerPlayer player, Start start, @Nullable Faction roadRealm, Heritage.Kind bornAs, Answer raised,
		Classes.PlayerClass cls, String option, String calling, boolean fated) {
		RandomSource random = player.getRandom();
		Start landed;
		// (Tiv) everyone else's start, so this one looks past their places
		OTHERS = others(player);
		DEATH = lastDeath(player);
		GROUNDED = bornAs != Heritage.Kind.DIVINE && start != Start.AFTERLIFE;
		DEATH_HARSH = DEATH != null && !HarshLands.temperate(player.level().getServer().overworld(), DEATH);
		Faction asked = null;
		boolean skyRealm = false;
		try {
			ServerLevel factions = Factions.level(player.level().getServer());
			if (start.realm && roadRealm != null && aloft(factions, roadRealm.seat())) {
				// (Andy 2026-11-13) a realm in the Aether is no road for anyone but the Divine-born: the nearest free realm on
				// the ground instead, else none (the start falls back to the wild)
				skyRealm = true;
				asked = roadRealm;
				roadRealm = freeRealm(player.level().getServer(), roadRealm.seat());
			} else if (start.realm && roadRealm != null && together(player, start, roadRealm) == null && !freePlace(factions, roadRealm.seat())) {
				// (Tiv) a realm's road whose seat is already someone else's start goes to the nearest realm whose isn't (a party mate
				// on the same road and realm shares it); with every realm taken, the one named, and a spot of their own there
				Faction free = freeRealm(player.level().getServer(), roadRealm.seat());
				if (free != null) {
					asked = roadRealm;
					roadRealm = free;
				}
			}
			// (2026-11-19) set after the realm is settled: a realm the player named is theirs wherever it lies
			MILD = start != Start.SNOWED && !(start.realm && roadRealm != null)
				&& !(start == Start.CAST_OUT && homeland(bornAs))
				// (Andy 2026-12-03: "yes thats the point") a wild start, and the farmhand, of a heritage of a harsher land wake in it
				&& !((HOME_WILD.contains(start) || start == Start.VILLAGE) && HomeLands.of(bornAs) != null && !SKIPPING);
			landed = begin(player, start, roadRealm, bornAs, random);
			if (landed == null) {
				return false;
			}
			LANDED_AS = landed;
			StartPerks.landed(player, landed);
			// a hard start begins shaggy (HairGrowth)
			HairGrowth.roughStart(player, landed);
			// (Andy 2026-11-23: nobody starts under attack) no enemy to mobs until they move
			PowersCompat.spawnCalm(player);
		} finally {
			OTHERS = java.util.Map.of();
			DEATH = null;
			GROUNDED = false;
			MILD = false;
			DEATH_HARSH = false;
		}
		if (asked != null && landed == start && roadRealm != null) {
			player.sendSystemMessage(Component.translatable(skyRealm ? "message.jaymoskingdoms.story.realm_aloft" : "message.jaymoskingdoms.story.realm_taken",
				asked.name(), roadRealm.name()).withStyle(ChatFormatting.GRAY));
		}
		if (landed == Start.UNARMED || landed == Start.ROCK_BOTTOM) {
			// an old loss, long healed over: one arm or one leg; rock bottom always the left arm, as its picture shows it (Andy,
			// 2026-12-07: "always start you like it shows in the picture, missing the single arm")
			int limb = landed == Start.ROCK_BOTTOM ? ROCK_BOTTOM_LIMB : LIMBS[random.nextInt(LIMBS.length)];
			if (PowersCompat.bornWithout(player, limb)) {
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.story.limb",
					Component.translatable("story.jaymoskingdoms.limb." + limb)).withStyle(ChatFormatting.GRAY));
			}
		}
		// (0.7.420) nothing but rags: no kit lines at all (the aim's Journal page below still comes)
		RAGS_ONLY = Flaws.rags(player);
		try {
			kit(player, start, landed, raised, cls, option, roadRealm, random);
			// (Andy's picks) the journal worn in the charm slot, except on a road marked Hard, Very Hard or Cruel (fate goes by
			// the road it landed on): those start with none and craft their own
			if (hard(landed)) {
				Journal.withhold(player);
			} else {
				Journal.handOut(player);
			}
			// (0.7.503) and the medicine that road would have left them (StoryMeds: a full satchel for the sworn, none at rock bottom)
			for (ItemStack meds : StoryMeds.of(player, start, landed, cls)) {
				give(player, meds);
			}
		} finally {
			RAGS_ONLY = false;
		}
		// (0.7.246) where it set them down, for the folk about it to talk of (StoryTalk)
		Hunt hunt = HUNTS.get(player.getUUID());
		StoryTalk.landed(player, landed, landed == Start.CAPTIVE && hunt != null ? hunt.camp()
			: landed == Start.CHAINED ? StoryHard.shackleCamp(player)
			: (landed == Start.BANISHED || landed == Start.SWORN || landed == Start.SENTENCED || landed == Start.EVICTED) && roadRealm != null ? roadRealm.id()
			: landed == Start.HONOR_SQUIRE && HonorCity.realm(player.level().getServer()) instanceof Faction city ? city.id() : -1);
		if (landed == Start.CAPTIVE) {
			RopeMarks.slipped(player, hunt != null ? hunt.camp() : -1, false);
		}
		// (Andy's pick, 2026-12-08) chained, an escaped captive or in the cells: old wounds, already bandaged and healing
		CaptiveCare.oldWounds(player, landed, landed == Start.CAPTIVE && hunt != null ? hunt.camp()
			: landed == Start.CHAINED ? StoryHard.shackleCamp(player) : -1, roadRealm);
		// (0.7.418) and the one thing they mean to do (a page in their pack, LifeAims)
		LifeAims.begin(player, landed, roadRealm);
		// (Andy) a farmhand wakes in the family's bed, everything they set out with in a chest beside it (FarmhandWake)
		FarmhandWake.stow(player);
		// (0.7.420) everyone is wary, a price on their head: once, as the road lands
		Flaws.landed(player);
		// (0.7.236) behind the loading screen a few seconds more, while the land where they woke loads
		StoryGround.settle(player);
		// (0.7.452) and the land round them made ahead in the background, wherever the start put them (ArrivalGround)
		ArrivalGround.around(player);
		if (start == Start.TIMELOST) {
			// (Andy: "Lost in time starts you with chrono level 1") awake already, whatever the turn was, wherever they woke
			PowersCompat.awaken(player, "chrono");
		} else if (landed == Start.MOON && !spaceborn(Heritage.of(player), cls)) {
			// (0.7.364) Andy: "this should start you as z fighter, sorcerer, or mage, as they can hold their breath / use ki long
			// enough to survive in space without help ... stoneborn too": anyone else wakes on the moon with ki already
			PowersCompat.awaken(player, "zfighter");
		} else if (!calling.isEmpty() && calling.equals(echo(landed))) {
			PowersCompat.call(player, calling, ECHO_TICKS);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
		String road = "story.jaymoskingdoms.road." + landed.name().toLowerCase(Locale.ROOT);
		player.sendSystemMessage(Component.translatable(fated ? "message.jaymoskingdoms.story.fated" : "message.jaymoskingdoms.story.begun",
			Component.translatable(road)).withStyle(ChatFormatting.GOLD));
		if (fated) {
			// (0.7.451) Andy: "there is nothing that tells you the start you got if you choose the random start": fate's pick
			// across the screen as they wake (2026-12-03: once they begin their journey, not behind the loading screen)
			StoryBegin.later(player, () -> {
				player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(FATE_TITLE_IN, FATE_TITLE_STAY, FATE_TITLE_OUT));
				player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
					Component.translatable(road + ".short", "").withStyle(ChatFormatting.GRAY)));
				player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
					Component.translatable("message.jaymoskingdoms.story.fated.title", Component.translatable(road)).withStyle(ChatFormatting.GOLD)));
			});
		}
		return true;
	}

	/**
	 * (0.7.364) Whether one of {@code heritage} and {@code cls} lives on the Pale Moon unaided: a Mage's or Sorcerer's
	 * breath held by magic, a Stoneborn's stone lungs. Anyone else is woken there as a Z Fighter, whose ki keeps them.
	 */
	public static boolean spaceborn(Heritage.@Nullable Kind heritage, Classes.@Nullable PlayerClass cls) {
		return heritage == Heritage.Kind.STONEBORN || cls == Classes.PlayerClass.MAGE || cls == Classes.PlayerClass.SORCERER;
	}

	/** "Let fate decide" on the start (0.7.419: among the roads {@code player} can take): any start that needs no realm named (a capital only if there's one). */
	private static Start fated(MinecraftServer server, ServerPlayer player, RandomSource random) {
		// (0.7.605) Andy: "Let fate decide (random even from non unlocked! percentage table)": any start, locked or not,
		// by FATE_ODDS. Only those that can't be: one their blood can't take, one whose mod isn't loaded, one that remakes
		// their heritage, and a realm's road with no realm in the world.
		Heritage.Kind kind = Heritage.of(player);
		boolean realms = capital(server, random) != null;
		List<Start> starts = new ArrayList<>();
		List<Integer> odds = new ArrayList<>();
		int total = 0;
		for (Answer a : Question.ROAD.answers) {
			Start s = a.start;
			int weight = s == null ? 0 : FATE_ODDS.getOrDefault(s, 0);
			if (weight <= 0 || !a.offered() || !a.fits(kind) || a.makes() != null || s.realm && !realms) {
				continue;
			}
			starts.add(s);
			odds.add(weight);
			total += weight;
		}
		if (total <= 0) {
			return Start.WILD;
		}
		int roll = random.nextInt(total);
		for (int i = 0; i < starts.size(); i++) {
			roll -= odds.get(i);
			if (roll < 0) {
				return starts.get(i);
			}
		}
		return starts.get(starts.size() - 1);
	}

	/**
	 * (2026-12-04) A noble family's title told while no realm stood ({@link #NOBLE_OWED}) is in the first realm to stand,
	 * given (its goodwill, and what it gives its own: RealmGifts) once
	 * they're on their way, not while their start is still loading or waiting on Begin Journey.
	 */
	private static void nobleTitles(MinecraftServer server) {
		if (server.getTickCount() % 40 != 0) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!p.hasAttached(NOBLE_OWED) || untold(p) || departing(p) || StoryBegin.waiting(p)) {
				continue;
			}
			// the first raised of those standing (ids are given in order)
			Faction realm = null;
			for (Faction f : Factions.all(server)) {
				if (f.type().isRealm() && !f.fallen() && (realm == null || f.id() < realm.id())) {
					realm = f;
				}
			}
			if (realm == null) {
				continue;
			}
			p.removeAttached(NOBLE_OWED);
			atLeast(p, realm, NOBLE_REPUTATION);
			RealmGifts.give(p, realm, false);
			p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.story.noble_title", realm.name()).withStyle(ChatFormatting.GRAY));
		}
	}

	/** A realm's capital to wake in: a kingdom's if there is one, else any realm's (null with none). */
	private static @Nullable Faction capital(MinecraftServer server, RandomSource random) {
		return capital(server, random, f -> true);
	}

	/** (Tiv) The standing realm whose seat is nearest {@code from} and nobody else's start ({@link #freePlace}), or null. */
	private static @Nullable Faction freeRealm(MinecraftServer server, BlockPos from) {
		ServerLevel level = Factions.level(server);
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen() && f.seat() != null && freePlace(level, f.seat())) {
				double d = f.seat().distSqr(from);
				if (d < bestD) {
					bestD = d;
					best = f;
				}
			}
		}
		return best;
	}

	/** The same, among the realms that are {@code free} (nobody else's start). */
	private static @Nullable Faction capital(MinecraftServer server, RandomSource random, java.util.function.Predicate<Faction> free) {
		List<Faction> kingdoms = new ArrayList<>(), realms = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen() && free.test(f)) {
				realms.add(f);
				if (f.is(FactionType.KINGDOM)) {
					kingdoms.add(f);
				}
			}
		}
		List<Faction> from = kingdoms.isEmpty() ? realms : kingdoms;
		return from.isEmpty() ? null : from.get(random.nextInt(from.size()));
	}

	/**
	 * Puts {@code player} where their story starts and does what it means to the realms; returns the start that came
	 * to pass (one that can't be found falls back to the wild, and that to where they stand). Null, while {@link #WANTED}
	 * says to wait: the land the start looked at isn't made yet, and it's tried again once it is.
	 */
	private static @Nullable Start begin(ServerPlayer player, Start start, @Nullable Faction named, Heritage.Kind heritage, RandomSource random) {
		ServerLevel overworld = player.level().getServer().overworld();
		int sea = overworld.getSeaLevel();
		if (!GROUNDED || OTHER_WORLDS.contains(start) || Stacked.realm(overworld, sea) != net.minecraft.world.level.Level.OVERWORLD) {
			return beginHere(player, start, named, heritage, random);
		}
		// (Andy 2026-11-13) worked out as if in the Overworld's band of a One Dimension world, so every "top of the ground" the
		// start asks for is the Overworld's, never an Aether island's overhead (an ordinary world: just run)
		Start[] landed = new Start[1];
		Stacked.within(overworld, sea, () -> landed[0] = beginHere(player, start, named, heritage, random));
		return landed[0];
	}

	/** {@link #begin}'s work. */
	private static @Nullable Start beginHere(ServerPlayer player, Start start, @Nullable Faction named, Heritage.Kind heritage, RandomSource random) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = server.overworld();
		// (2026-11-14) not the world's spawn but this setting out's own random point (ORIGIN_SPREAD), the same through its retries
		Wanted setOut = WANTED;
		BlockPos spawn = setOut != null ? setOut.origin : level.getRespawnData().pos();
		BlockPos to = null;
		float wakeYaw = Float.NaN;
		// (0.7.417, Start Together) a party mate who took this road a few minutes ago wakes you beside them, and you share its trouble
		Landing mate = together(player, start, named);
		if (mate != null && !mate.dimension.equals(level.dimension()) && !OTHER_WORLDS.contains(start)) {
			// (a mate woken in another world is only followed where Powers puts you in one itself)
			mate = null;
		}
		if (mate != null && mate.dimension.equals(level.dimension()) && aloft(level, mate.pos)) {
			// (Andy 2026-11-13) nor up into the Aether, unless you're Divine-born yourself
			mate = null;
		}
		if (mate != null) {
			// (the mate's place is shared by choice: it isn't taken from you)
			OTHERS.remove(mate.who.toString());
		}
		// (Tiv) the place the start chose (a seat, a camp, a wreck...), noted as yours once you're there; null: where you woke
		BlockPos place = null;
		// (Andy 2026-12-03) the wild starts and the farmhand of a heritage of a harsher land set out from its own land
		// (Andy 2027-01-01: "you should also start in mohknee with that start from now on") the family blade wakes on Mohknee, whatever
		// your blood, and nowhere else while the world has it
		boolean east = start == Start.HEIRLOOM && !SKIPPING && hasMohknee(level);
		if (east) {
			// (an ocean from wherever you last died: that death holds no new life near it)
			DEATH_HARSH = true;
		}
		BlockPos home = east ? mohkneeWild(level, setOut, random) : (HOME_WILD.contains(start) || start == Start.VILLAGE) && !SKIPPING ? homeLand(level, heritage, spawn, setOut) : null;
		BlockPos wildFrom = home != null && start != Start.VILLAGE ? home : spawn;
		int wildMin = wildFrom == spawn ? WILD_MIN : 0, wildMax = wildFrom == spawn ? WILD_MAX : HOME_NEAR;
		// (a Solmeri of the blood that stayed wakes in an ordinary town, whose people know nothing of it)
		boolean stayed = start == Start.BLOODLINE && GravitasPlayers.stayed(player);
		switch (stayed ? Start.HAVEN : start) {
			case CITY -> {
				// a capital nobody else started in; with every one taken, the wild
				Faction city = capital(server, random, f -> freePlace(level, f.seat()));
				if (city != null) {
					place = city.seat();
					to = spot(level, mate, city.seat(), CITY_MIN, CITY_MAX, random, true);
				}
			}
			case BANISHED -> {
				if (named != null) {
					// (Tiv) the realm you were driven out of is your start's place, as a realm's other roads' is
					place = named.seat();
					to = spot(level, mate, named.seat(), BANISHED_MIN, BANISHED_MAX, random);
					if (to != null) {
						atMost(player, named, BANISHED_REPUTATION);
						for (Faction other : Factions.all(server)) {
							if (other.id() != named.id() && other.type().isRealm() && !other.fallen()
								&& (named.relation(other.id()) == Relation.RIVAL || named.relation(other.id()) == Relation.WAR)) {
								Reputation.change(player, other, RIVAL_REPUTATION);
							}
						}
					}
				}
			}
			case SWORN -> {
				if (named != null) {
					place = named.seat();
					to = spot(level, mate, named.seat(), CITY_MIN, CITY_MAX, random, true);
					if (to != null) {
						atLeast(player, named, SWORN_REPUTATION);
						RealmGifts.give(player, named, true);
						if (Factions.of(server, player.getUUID()) == null) {
							Factions.update(server, named.id(), f -> f.withMember(player.getUUID(), new Faction.Member(Rank.PEASANT.ordinal(), 0)));
						}
					}
				}
			}
			case HONOR_SQUIRE -> {
				// (its seat is everyone's who takes this road: it is one city, and has room)
				BlockPos there = HonorCity.where(server);
				if (there != null) {
					place = there;
					to = spot(level, mate, there, CITY_MIN, CITY_MAX, random, true);
				}
				if (to != null) {
					Faction city = HonorCity.realm(server);
					if (city != null) {
						atLeast(player, city, SWORN_REPUTATION);
					}
					HonorCity.enrol(player);
				}
			}
			case CAVE -> {
				BlockPos by = mate == null ? null : beside(level, mate.pos, random);
				to = by != null ? by : cave(level, spawn, random);
			}
			case SHIPWRECK -> {
				// (Tiv) a wreck nobody else washed up at: a beached one first, else any; looked past a few taken ones
				long wreckDeadline = searchDeadline();
				BlockPos wreck = lookPast(spawn, from -> {
					if (System.nanoTime() >= wreckDeadline) {
						return null;
					}
					BlockPos beached = structure(level, BuiltinStructures.SHIPWRECK_BEACHED, from);
					return beached != null && freePlace(level, beached) ? beached
						: Scout.nearest(level, StructureTags.SHIPWRECK, from, STRUCTURE_SEARCH);
				}, w -> freePlace(level, w), random);
				if (wreck != null) {
					place = wreck;
					to = spot(level, mate, wreck, 0, STRUCTURE_NEAR, random);
				}
			}
			case VILLAGE, HAVEN -> {
				// (Andy 2026-12-11) born in a haven: the haven of your blood below, never a farmhouse (StoryHomes makes one where none stands)
				// (0.7.605, Andy) the Family farmhand: inside a lone farmhouse, taken in by the family there (FarmhandHome).
				// A party mate's farmhouse is yours too; with no farmhouse in reach, the old village start below.
				// (Tiv) one nobody else was taken in at, looked past a few taken ones
				// the hunt has a time limit: it runs on the server thread, and past the watchdog the server shuts down
				long farmDeadline = FarmhandHome.deadline();
				// (Andy 2026-12-03) a heritage of a harsher land in a farmhouse there; the nearest anywhere only if none is found
				FarmhandHome.House house = null;
				if (start == Start.VILLAGE && mate == null && home != null) {
					house = lookPast(home, from -> FarmhandHome.find(level, from, random, farmDeadline), h -> freePlace(level, h.box().getCenter()), random);
				}
				boolean wasMild = MILD;
				if (house == null && home != null) {
					// (the fallback farmhouse, wherever it stands)
					MILD = false;
				}
				if (house == null && start == Start.VILLAGE) {
					house = lookPast(mate != null ? mate.pos : spawn, from -> FarmhandHome.find(level, from, random, farmDeadline),
						h -> freePlace(level, h.box().getCenter()), random);
				}
				MILD = wasMild;
				if (house != null) {
					place = house.box().getCenter();
					to = house.wake();
					FarmhandHome.takeIn(player, level, house, heritage);
					break;
				}
				// (2026-11-19) a heritage of the cold or the heat is taken in by its own people in their own land (MILD)
				boolean mild = MILD;
				MILD = mild && !homeland(heritage);
				// (0.7.381, Andy) a haven of your own people, else one that takes your blood in; never shunned there (StoryHomes)
				Faction standing = StoryHomes.standing(server, player, heritage, spawn, f -> freePlace(level, f.seat()));
				Faction mates = mate == null ? null : Factions.around(server, level, mate.pos, StoryHomes.PENDING_RANGE);
				// (a mate's village that would shun your blood is no home: you go where your own would, as alone)
				BlockPos by = mate == null || mates != null && !StoryHomes.suits(server, mates, heritage, player) ? null : beside(level, mate.pos, random);
				if (by != null) {
					// (0.7.417) beside the mate: the village they woke in takes you in as it is, else it waits for you as it did for them
					to = by;
					if (mates != null) {
						StoryHomes.settleIn(player, mates);
					} else {
						StoryHomes.await(player, mate.pos);
					}
				} else if (standing != null) {
					to = Landlord.freeHouse(player, level, standing, standing.seat());
					if (to == null) {
						to = ground(level, standing.seat(), 0, STRUCTURE_NEAR, random);
					}
					if (to != null) {
						place = standing.seat();
						StoryHomes.settleIn(player, standing);
					}
				}
				if (to == null) {
					BlockPos village = freshVillage(level, heritage, spawn, random);
					if (village != null) {
						Faction there = Factions.around(server, level, village, StoryHomes.PENDING_RANGE);
						to = Landlord.freeHouse(player, level, there, village);
						if (to == null) {
							to = ground(level, village, 0, STRUCTURE_NEAR, random);
						}
						if (to != null) {
							place = village;
							if (there != null) {
								// (no village free of a settlement: the one there takes them in as it is)
								StoryHomes.settleIn(player, there);
							} else {
								StoryHomes.await(player, village);
							}
						}
					}
				}
				MILD = mild;
			}
			case MONOLITH -> {
				// (Tiv) one nobody else was drawn to; with every one taken, a new one is raised as for a world with none
				BlockPos foot = Monoliths.nearestFoot(level, spawn, f -> freePlace(level, f));
				if (foot == null) {
					foot = StoryGround.monolith(level, spawn, random);
				}
				if (foot != null) {
					place = foot;
					to = spot(level, mate, foot, MONOLITH_MIN, MONOLITH_MAX, random);
				}
			}
			case SKYFALL -> {
				to = spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				if (to != null) {
					to = crater(level, to, random);
				}
			}
			case TIMELOST -> {
				// Powers puts them in its future itself (or holds them till it's in place); the wild only without Powers.
				// (Tiv) At an arrival spot nobody else's, noted as theirs once they're there (leftWorld)
				TIMELOST_PENDING.add(player.getUUID());
				if (PowersCompat.strand(player, freeFor(player, mate == null ? null : mate.who, START_APART))) {
					return Start.TIMELOST;
				}
				TIMELOST_PENDING.remove(player.getUUID());
			}
			case BURNED -> {
				if (mate != null && (to = beside(level, mate.pos, random)) != null) {
					break;
				}
				BlockPos near = setOut != null && setOut.burnedNear != null ? setOut.burnedNear : spot(level, null, spawn, WILD_MIN, WILD_MAX, random);
				if (near != null) {
					if (setOut != null) {
						setOut.burnedNear = near;
					}
					BurnedVillage.Wake wake = BurnedVillage.raise(level, near, random, setOut);
					if (wake != null) {
						to = wake.feet();
						wakeYaw = wake.yaw();
					}
				}
			}
			case SNOWED -> {
				BlockPos pass = snowPass(level, spawn, setOut);
				if (pass != null || mate != null) {
					place = pass;
					to = spot(level, mate, pass != null ? pass : mate.pos, 0, STRUCTURE_NEAR, random);
				}
			}
			case CAPTIVE -> {
				Faction mates = mateCamp(server, mate);
				CampSpot by = mates != null ? new CampSpot(mates, spot(level, mate, mates.seat(), CAPTIVE_MIN, CAPTIVE_MAX, random))
					: campSpot(level, null, spawn, CAPTIVE_MIN, CAPTIVE_MAX, random, false);
				if (by != null) {
					Faction camp = by.camp();
					place = camp.seat();
					to = by.to();
					if (to != null) {
						hunted(server, player, camp.id());
						// (Andy's survival picks, 2026-12-21: "The escape is always at night") the camp's sleepers don't join the
						// hunt, and the dark hides one crouched (CampChase#hidden)
						StoryBegin.wakeAtNight(player);
					}
				}
			}
			case CHAINED -> {
				// (0.7.412) shackled in a barbarian camp, among its captives (a camp is raised if the world has none, as for the escaped captive)
				Faction mates = mateCamp(server, mate);
				// (0.7.417) with a mate, in the same camp's row of captives, next to theirs
				CampSpot by = mates != null ? new CampSpot(mates, spot(level, mate, mates.seat(), CHAINED_MIN, CHAINED_MAX, random))
					: campSpot(level, null, spawn, CHAINED_MIN, CHAINED_MAX, random, false);
				if (by != null) {
					Faction camp = by.camp();
					place = camp.seat();
					to = by.to();
					// (Andy's bigger camps pick m3) in the camp's cage pen, where it has one (CampLayouts)
					BlockPos cell = to != null ? CampLayouts.captiveSpot(level, camp.id(), random) : null;
					if (cell != null) {
						to = cell;
					}
					if (to != null) {
						StoryHard.shackle(player, to, camp.id());
					}
				}
			}
			case ROCK_BOTTOM -> {
				// (0.7.412) in sight of an outlaw camp, past its raiders' eyes (a camp is raised if the world has none)
				CampSpot by = campSpot(level, mate, spawn, ROCK_CAMP_MIN, ROCK_CAMP_MAX, random, false);
				if (by != null) {
					place = by.camp().seat();
					to = by.to();
				}
			}
			case SENTENCED -> {
				// (0.7.412) in the cells under the named realm's seat, with days to serve; the realm starts cold
				if (named != null) {
					atMost(player, named, SENTENCED_REPUTATION);
					// (0.7.417) with a mate, in the same cell, a step from where they stand
					StoryHard.imprison(player, named, StoryHard.SENTENCE_DAYS * StoryHard.DAY_TICKS, mate != null ? mate.pos : null);
					// (they respawn by the seat, where they are let out, not down in the pit)
					home(player, level, BlockPos.containing(Speakeasy.release(level, named)));
					landSafely(player);
					landedAt(player, Start.SENTENCED, named.id(), player.blockPosition(), -1, named.seat());
					return Start.SENTENCED;
				}
			}
			case EVICTED -> {
				// (0.7.412) the capital road for the named realm, with a fuller purse and no bed; its watch moves them on at night
				if (named != null) {
					place = named.seat();
					to = spot(level, mate, named.seat(), CITY_MIN, CITY_MAX, random, true);
					if (to != null) {
						StoryHard.evict(player, named);
					}
				}
			}
			case HIDEOUT -> {
				// (0.7.412) a speakeasy's floor (the nearest built den, its realm hates you), else a barbarian camp that spares outlaws
				// (Tiv) a den nobody else woke in, else a camp nobody else did
				Faction denRealm = StoryHard.denRealm(server, spawn, d -> freePlace(level, d.hatch()));
				Underworld.Den den = denRealm == null ? null : Underworld.builtDen(server, denRealm);
				if (den != null) {
					net.minecraft.world.phys.Vec3 in = Speakeasy.wakeSpot(den.hatch());
					atMost(player, denRealm, BANISHED_REPUTATION);
					List<Integer> found = new ArrayList<>(player.getAttachedOrElse(Underworld.FOUND, List.of()));
					if (!found.contains(denRealm.id())) {
						found.add(denRealm.id());
						player.setAttached(Underworld.FOUND, List.copyOf(found));
					}
					// (0.7.417) with a mate in the same den, a step from the middle of the floor
					net.minecraft.world.phys.Vec3 at = in;
					if (mate != null && mate.dimension == level.dimension() && mate.pos.closerThan(BlockPos.containing(in), DEN_MATE_RANGE)) {
						for (int i = 0; i < TOGETHER_TRIES; i++) {
							net.minecraft.world.phys.Vec3 step = in.add(random.nextInt(3) - 1, 0.0, random.nextInt(3) - 1);
							if (!step.equals(in) && standable(level, BlockPos.containing(step))) {
								at = step;
								break;
							}
						}
					}
					player.teleportTo(level, at.x, at.y, at.z, Set.<net.minecraft.world.entity.Relative>of(), random.nextFloat() * 360.0F, 0.0F, false);
					landSafely(player);
					home(player, level, BlockPos.containing(in));
					landedAt(player, Start.HIDEOUT, -1, player.blockPosition(), -1, den.hatch());
					return Start.HIDEOUT;
				}
				CampSpot by = campSpot(level, mate, spawn, HIDEOUT_CAMP_MIN, HIDEOUT_CAMP_MAX, random, true);
				if (by != null) {
					Faction camp = by.camp();
					place = camp.seat();
					to = by.to();
					Faction hates = to == null ? null : StoryHard.nearestSettlement(server, camp.seat());
					if (hates != null) {
						// (an outlaw to the settlement nearest the camp, and the camp spares them: Barbarians.outlaw)
						atMost(player, hates, BANISHED_REPUTATION);
					}
				}
			}
			case HEIRLOOM, PUP, NOBODIES -> {
				// (0.7.414) the kit roads that set out from the wild: a family blade, a pup, three hired hands
				to = east && home == null ? null : spot(level, mate, wildFrom, wildMin, wildMax, random);
			}
			case MOON_CURSED -> {
				// (0.7.417) the wild, or the edge of a village if one stands near (with a mate, beside them)
				BlockPos village = mate == null && random.nextBoolean() ? Scout.nearest(level, StructureTags.VILLAGE, spawn, STRUCTURE_SEARCH) : null;
				to = village != null ? spot(level, null, village, MOON_CURSED_VILLAGE_MIN, MOON_CURSED_VILLAGE_MAX, random, true) : null;
				if (to == null) {
					to = spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				}
				if (to != null) {
					MoonCurse.curse(player);
				}
			}
			case BITTEN -> {
				// the same landing as the moon's mark (the wild, or the edge of a village if one stands near), with the bite laid on
				// them: they turn at the first nightfall like any bitten player ({@link VampirePlayers})
				BlockPos village = mate == null && random.nextBoolean() ? Scout.nearest(level, StructureTags.VILLAGE, spawn, STRUCTURE_SEARCH) : null;
				to = village != null ? spot(level, null, village, MOON_CURSED_VILLAGE_MIN, MOON_CURSED_VILLAGE_MAX, random, true) : null;
				if (to == null) {
					to = spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				}
				if (to != null) {
					VampirePlayers.laidBite(player);
				}
			}
			case LAB, ANDROID -> {
				// (0.7.417) Powers builds the lab or the workshop a walk from where the player stands and wakes them in it: with a mate,
				// stand them by the mate first, so the new one is raised in the same stretch of country (it builds its own room)
				if (mate != null) {
					BlockPos by = beside(level, mate.pos, random);
					if (by != null) {
						player.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, Set.<net.minecraft.world.entity.Relative>of(), player.getYRot(), 0.0F, false);
					}
				}
				// (Tiv) raised where nobody else started
				java.util.function.BiPredicate<ServerLevel, BlockPos> free = freeFor(player, mate == null ? null : mate.who, PLACE_APART);
				if (start == Start.LAB ? PowersCompat.labEscape(player, free) : PowersCompat.androidStart(player, free)) {
					landSafely(player);
					home(player, player.level(), player.blockPosition());
					landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
					return start;
				}
			}
			case TRADER -> {
				// (0.7.414) beside a King's Road milestone (StoryGround made the road if the world had none), by the stone's own road
				Roads.Stone stone = StoryGround.stone(player);
				if (stone != null && !freePlace(level, stone.sign())) {
					// (Tiv) a milestone nobody else set out from; with every one taken, a free spot further along from this one
					Roads.Stone free = Roads.stoneNear(level, spawn, s -> freePlace(level, s));
					if (free != null) {
						stone = free;
					}
				}
				if (stone != null) {
					place = stone.sign();
					to = spot(level, mate, stone.sign(), TRADER_NEAR_MIN, TRADER_NEAR_MAX, random);
					if (to != null) {
						StoryKit.trade(player, stone.next());
					}
				}
			}
			case GREENSKIN -> {
				// (Andy 2026-12-11) raised by another people: where the people picked on the card's page live (RaisedPeoples)
				RaisedPeoples.People people = RaisedPeoples.of(player);
				if (people == RaisedPeoples.People.HORNKIN) {
					// at a Hornkin war fort in the Nether (one raised for them if none stands free), woken among its own
					ServerLevel nether = Stacked.level(server, net.minecraft.world.level.Level.NETHER);
					BlockPos wake = nether == null ? null : hornkinWake(server, nether, spawn);
					if (wake != null) {
						player.teleportTo(nether, wake.getX() + 0.5, wake.getY(), wake.getZ() + 0.5, Set.<net.minecraft.world.entity.Relative>of(),
							random.nextFloat() * 360.0F, 0.0F, false);
						landSafely(player);
						home(player, nether, player.blockPosition());
						landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
						// (its respawn kept in the Nether till they first leave it, as for the other worlds' starts)
						player.setAttached(STRANDED, Stacked.realm(player).identifier().toString());
						return start;
					}
				} else if (people == RaisedPeoples.People.WROTH) {
					// (Andy 2026-12-26) in the Wroth, on the last rung of a hold's crew; they go back there whenever they die
					if (WrothSoul.wake(player, spawn)) {
						landSafely(player);
						home(player, player.level(), player.blockPosition());
						landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
						return start;
					}
					// (no such world, or nothing standing in it: the wild)
					to = spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				} else if (people == RaisedPeoples.People.ILLAGER) {
					// by an illager camp, else a pillager outpost (its own spawn there always); one nobody else woke by
					BlockPos camp = illagerHome(server, level, spawn);
					if (camp != null) {
						place = camp;
						to = spot(level, mate, camp, RaisedPeoples.ILLAGER_WAKE_MIN, RaisedPeoples.ILLAGER_WAKE_MAX, random);
					}
				} else if (people == RaisedPeoples.People.SCALEBANE) {
					// just outside a camp that keeps scalebane sellswords (a barbarian camp, an orc camp or a goblin village)
					Faction camp = sellswordCamp(server, spawn, f -> freePlace(level, f.seat()));
					if (camp == null) {
						// (Andy 2026-12-16) none standing: the camp raised for them as they set out (RaisedCamps)
						camp = RaisedCamps.raise(level, player, Camps.BARBARIAN);
					}
					if (camp != null) {
						place = camp.seat();
						to = spot(level, mate, camp.seat(), RaisedPeoples.SELLSWORD_WAKE_MIN, RaisedPeoples.SELLSWORD_WAKE_MAX, random);
						if (to != null) {
							RaisedPeoples.raisedBy(player, camp);
						}
					}
				} else {
					// (0.7.443) just outside the orc camp or goblin village that raised you (GreenskinLife): (Andy 2026-12-11) the
					// one the page picked, an orc camp for a half-orc or a born orc, a goblin village for the goblins'
					// (Tiv) one nobody else was raised in; with every one taken, the wild
					java.util.function.Predicate<Faction> kind = greenskinKind(server, people);
					Faction camp = GreenskinLife.home(server, spawn, f -> kind.test(f) && freePlace(level, f.seat()));
					if (camp == null) {
						// (Andy 2026-12-16) none standing (camps rise in play, so a new world has none): the camp raised for
						// them as they set out (RaisedCamps)
						camp = RaisedCamps.raise(level, player, RaisedCamps.kind(people));
					}
					if (camp != null) {
						place = camp.seat();
						to = spot(level, mate, camp.seat(), GreenskinLife.WAKE_MIN, GreenskinLife.WAKE_MAX, random);
						if (to != null) {
							GreenskinLife.raise(player, camp);
						}
					}
				}
			}
			case CAST_OUT -> {
				// (0.7.412) outside the gates of a haven that would have taken them in (the wild without one): their own turn them away for three days
				Faction haven = StoryHomes.standing(server, player, heritage, spawn, f -> freePlace(level, f.seat()));
				place = haven != null ? haven.seat() : null;
				to = haven != null ? spot(level, mate, haven.seat(), CAST_OUT_MIN, CAST_OUT_MAX, random) : spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				if (to != null) {
					StoryHard.castOut(player);
				}
			}
			case WHALERS -> {
				// (0.7.228) signed on a realm's whaler fitting out, standing on her deck (she sails when she's fitted out)
				net.minecraft.world.phys.Vec3 deck = Whalers.signOn(player, spawn, freeFor(player, mate == null ? null : mate.who, PLACE_APART));
				if (deck != null) {
					player.teleportTo(level, deck.x, deck.y, deck.z, Set.<net.minecraft.world.entity.Relative>of(), random.nextFloat() * 360.0F, 0.0F, false);
					landSafely(player);
					// (Tiv) her harbour is their start's place: the next whaler's story fits out at another (StoryGround.harbour)
					landedAt(player, Start.WHALERS, -1, player.blockPosition(), -1, player.blockPosition());
					return Start.WHALERS;
				}
			}
			case PATROL -> {
				// a bunk in the Farwatch's rock, and it's where they wake if they die till they've slept in a bed of their own (so not
				// STRANDED). A mate on the same road wakes at the next bunk: Powers sees to that. The town they'll be flown to first
				// is whichever a farmhand would have been put in
				BlockPos town = landAhead(server, player, Start.VILLAGE, heritage, spawn);
				if (town == null) {
					town = spot(level, null, spawn, WILD_MIN, WILD_MAX, random);
				}
				if (PowersCompat.otherWorld(player, "patrol", town == null ? spawn : town, freeFor(player, mate == null ? null : mate.who, PLACE_APART))) {
					landSafely(player);
					landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
					home(player, player.level(), player.blockPosition());
					return start;
				}
			}
			case MOON, VERDANT, RUSTFALL, MAW, DEMON, AFTERLIFE -> {
				// (0.7.349) Powers puts them there and makes what the start needs; the wild if it can't. (Tiv) Where nobody else
				// started there, and the way back (the afterlife's) a spot nobody else woke at
				BlockPos back = spot(level, null, spawn, WILD_MIN, WILD_MAX, random);
				if (back == null) {
					back = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
				}
				// (the Maw and the afterlife are each one small place: a spot of your own there is START_APART from anyone else's)
				int apart = start == Start.MAW || start == Start.AFTERLIFE ? START_APART : PLACE_APART;
				if (PowersCompat.otherWorld(player, start.name().toLowerCase(Locale.ROOT), back, freeFor(player, mate == null ? null : mate.who, apart))) {
					landSafely(player);
					if (mate != null && mate.dimension.equals(player.level().dimension())) {
						// (0.7.417) the same world as the mate, wherever Powers set you down: by them
						BlockPos by = beside(player.level(), mate.pos, random);
						if (by != null) {
							player.teleportTo(player.level(), by.getX() + 0.5, by.getY(), by.getZ() + 0.5, Set.<net.minecraft.world.entity.Relative>of(), player.getYRot(), 0.0F, false);
							landSafely(player);
						}
					}
					landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
					if (start == Start.AFTERLIFE) {
						// among the dead, the afterlife keeps them till it lets them go; then they wake at {@code back}
						home(player, level, back);
					} else {
						ServerLevel there = player.level();
						home(player, there, player.blockPosition());
						// (0.7.528) the realm by height: in a One Dimension world the Nether or Aether is a band of the Overworld
						player.setAttached(STRANDED, Stacked.realm(player).identifier().toString());
					}
					return start;
				}
			}
			case WRITTEN -> {
				// (Written starts) a build of the start's maker, raised for you out in the wild on level ground (its land made
				// behind the loading screen first), woken in where its maker marked. A party mate's: beside them, in theirs.
				if (mate != null) {
					WrittenStarts.share(player, server.getPlayerList().getPlayer(mate.who));
					to = spot(level, mate, spawn, WILD_MIN, WILD_MAX, random);
				} else {
					for (int attempt = 0; attempt < 6; attempt++) {
						// the spot an earlier try drew is kept: the land made since was made round it
						BlockPos near = setOut != null && setOut.writtenNear != null ? setOut.writtenNear : spot(level, null, spawn, WILD_MIN, WILD_MAX, random);
						if (setOut != null) {
							setOut.writtenNear = near;
						}
						WrittenStarts.Raised raised = WrittenStarts.raise(level, player, near, random, setOut);
						if (raised != null) {
							player.teleportTo(level, raised.feet().x, raised.feet().y, raised.feet().z, Set.<net.minecraft.world.entity.Relative>of(), raised.yaw(), 0.0F, false);
							landSafely(player);
							home(player, level, player.blockPosition());
							landedAt(player, Start.WRITTEN, -1, player.blockPosition(), -1, raised.place());
							WrittenStarts.begin(player);
							return Start.WRITTEN;
						}
						if (near == null || setOut != null && !setOut.freshChunks.isEmpty()) {
							break;
						}
						// its land all made and no level site round it: another spot, another build
						if (setOut != null) {
							setOut.forgetWritten();
						}
					}
				}
			}
			case BLOODLINE -> {
				// (Andy 2026-12-11, round 1 "land") woken where the blood's own wake: a Verdant on the Verdant World (as its own
				// road), a Stoneborn in a cave under the mountains (without the cave road's sickness), a Bio-built at the Mad
				// Tinkerer's bench, a Solmeri in the great city on Solmere or, island-born, on the wild islands past it, the rest in the wild of their own land (HomeLands)
				if (heritage == Heritage.Kind.VERDANT || heritage == Heritage.Kind.SOLMERI) {
					BlockPos back = spot(level, null, spawn, WILD_MIN, WILD_MAX, random);
					if (back == null) {
						back = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
					}
					if (PowersCompat.otherWorld(player, heritage != Heritage.Kind.SOLMERI ? "verdant" : SolmeriKin.ringward(player) ? "solmere_isles" : "solmere", back, freeFor(player, mate == null ? null : mate.who, PLACE_APART))) {
						landSafely(player);
						landedAt(player, start, -1, player.blockPosition(), -1, player.blockPosition());
						home(player, player.level(), player.blockPosition());
						player.setAttached(STRANDED, Stacked.realm(player).identifier().toString());
						return start;
					}
				} else if (heritage == Heritage.Kind.STONEBORN) {
					BlockPos by = mate == null ? null : beside(level, mate.pos, random);
					to = by != null ? by : cave(level, wildFrom, random);
				} else if (heritage == Heritage.Kind.BIOBUILT) {
					BlockPos bench = TinkererTower.wake(server);
					if (bench != null) {
						place = bench;
						to = mate != null ? beside(level, mate.pos, random) : bench;
					}
				}
				if (to == null) {
					to = spot(level, mate, wildFrom, wildMin, wildMax, random);
				}
			}
			case WILD, UNARMED, FATE, MONSTERBORN -> {
				// the unarmed start sets out from the wild too, and the monster-born wake in it; (2026-12-03) the wild of your
				// own land, if it's a harsher one, its spot looked for here so its land is waited on as any start's is
				if (start == Start.UNARMED || start == Start.MONSTERBORN || wildFrom != spawn) {
					to = spot(level, mate, wildFrom, wildMin, wildMax, random);
				}
			}
		}
		if (to != null && aloft(level, to)) {
			// (Andy 2026-11-13) never woken in the Aether but by a Divine-born start: the places looked at keep off it
			// (freePlace, ground), so this is only a last guard; the wild instead
			JaymosKingdoms.LOGGER.warn("{}'s start ({}) chose a spot in the Aether at {}; waking them in the wild instead",
				player.getName().getString(), start, to);
			to = null;
			place = null;
			StoryHomes.clear(player);
			endHunt(player);
		}
		Start landed = start;
		// (Deck crash 2026-11-13 10:12) the land the start looked at isn't made yet: it's made in the background while they
		// wait behind the loading screen, then they try again (depart), rather than making it here and holding the server.
		// (2026-12-03, Andy: "the long screens are fine as long as the player gets what they picked") for as long as it takes
		Wanted wanted = WANTED;
		if (to == null && wanted != null && wanted.waitFor(!SKIPPING)) {
			wanted.chosenWait = !SKIPPING;
			return null;
		}
		if (to == null && (east || !LOOSE_ROADS.contains(start))) {
			// (2026-12-03) nowhere for this start round here, nothing left to make for it: never the wild in its stead unless the
			// player chooses it (the skip load button, StoryBegin); looked for again from a new point (Departure#elsewhere)
			JaymosKingdoms.LOGGER.info("{}'s start ({}) found no place: none in reach of {}, {}", player.getName().getString(), start, spawn.getX(), spawn.getZ());
			StoryHomes.clear(player);
			endHunt(player);
			return null;
		}
		if (to == null) {
			// (a wild start keeps its road wherever the wild's fallbacks set it down: it was only ever dry land it wanted)
			landed = HOME_WILD.contains(start) || start == Start.MONSTERBORN ? start : Start.WILD;
			if (wanted != null) {
				// (the wild's own land is what's made next, not the start's that won't be waited for any longer)
				wanted.forget();
			}
			to = spot(level, start == Start.WILD ? mate : null, wildFrom, wildMin, wildMax, random);
			// (2026-11-26, Andy woke on the sea at the world's spawn) a ring with no dry land asked for nothing: the nearest
			// the seed shows past it, else land a settlement stands on, rather than giving up there and then
			if (to == null && (wanted == null || wanted.freshChunks.isEmpty())) {
				to = farWild(level, spawn, random);
			}
			if (to == null && (wanted == null || wanted.freshChunks.isEmpty())) {
				to = knownLand(level, spawn, random, false);
			}
		}
		if (to == null) {
			if (wanted != null && wanted.waitFor(!SKIPPING && LOOSE_ROADS.contains(start))) {
				wanted.chosenWait = !SKIPPING && LOOSE_ROADS.contains(start);
				return null;
			}
			// (Andy 2026-11-14: "yes i want that") given up on: the land made for this start while they waited, rather
			// than wherever stasis let them down (the world's spawn, where the last life may just have ended)
			to = wanted != null ? madeGround(level, wanted) : null;
		}
		if (to == null) {
			// (2026-11-26) nor that: a settlement's own land, loaded now, rather than the world's spawn out on the sea
			to = knownLand(level, spawn, random, true);
		}
		if (to == null) {
			if (!aloft(player.level(), player.blockPosition())) {
				// (Andy 2026-11-14 clip: woke already downed) left where they were let down, at the world's spawn: the
				// arrival's grace all the same, or what roams there has them before the loading screen is even down
				landSafely(player);
				return landed;
			}
			// (Andy 2026-11-13) nowhere found, and where they stand is the Aether: the world's spawn, on the Overworld's ground
			to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
			if (aloft(level, to)) {
				return landed;
			}
		}
		// (fallen from the sky: you drift down into your own crater)
		double y = landed == Start.SKYFALL ? to.getY() + SKYFALL_HEIGHT : to.getY();
		player.teleportTo(level, to.getX() + 0.5, y, to.getZ() + 0.5, Set.<net.minecraft.world.entity.Relative>of(),
			Float.isNaN(wakeYaw) ? random.nextFloat() * 360.0F : wakeYaw, 0.0F, false);
		landSafely(player);
		home(player, level, to);
		// (0.7.417, Start Together) where a party mate who takes this road after you is put (the camp that holds a captive is theirs too)
		Hunt held = HUNTS.get(player.getUUID());
		// (Tiv) and the place that's yours now: the mate's if you woke beside them, the one the start chose, else where you woke
		BlockPos yours = mate != null && flat(to, mate.pos) <= (TOGETHER_MAX + 1) * (TOGETHER_MAX + 1) ? mate.place
			: landed == start && place != null ? place : to;
		landedAt(player, landed, landed.realm && named != null ? named.id() : -1, to,
			landed == Start.CHAINED ? StoryHard.shackleCamp(player) : landed == Start.CAPTIVE && held != null ? held.camp() : -1, yours);
		if (landed == Start.SKYFALL) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SKYFALL_TICKS, 0));
		}
		if (landed == Start.WRITTEN) {
			// (woken beside a party mate in their written start: its tale is yours too)
			WrittenStarts.begin(player);
		}
		if (landed == Start.BURNED) {
			// (0.7.501, Andy) smoke-sick from the fire you woke in
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, BURNED_NAUSEA_TICKS, 0));
		}
		if (landed == Start.SNOWED) {
			// half-frozen
			player.setTicksFrozen(player.getTicksRequiredToFreeze());
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SNOWED_SLOW_TICKS, 0));
		}
		if (landed == Start.ROCK_BOTTOM) {
			// (0.7.412) starving: hardly a bite left in you
			player.getFoodData().setFoodLevel(ROCK_BOTTOM_FOOD);
			player.getFoodData().setSaturation(0.0F);
		}
		if (landed == Start.CAVE) {
			// the bite you shrugged off, as you always do, and the fall that came after: poisoned, wounded, barely breathing
			// (0.7.228: Andy died at once at 2 hearts; now half health, and the poison stops short of killing as poison does)
			player.setHealth(Math.min(player.getHealth(), CAVE_HEALTH));
			player.addEffect(new MobEffectInstance(MobEffects.POISON, BITE_TICKS, 0));
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CAVE_WOUND_TICKS, 0));
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, CAVE_WOUND_TICKS, 0));
		}
		return landed;
	}

	/** (0.7.229) MCA's creator, after the story, is done: the arrival's grace again, if they've a story (it may have run out). */
	public static void arrived(ServerPlayer player) {
		if (of(player) != null) {
			landSafely(player);
		}
	}

	/**
	 * (0.7.253, Andy: "keep the default spawn of your start") Where they wake after dying, till a bed says otherwise:
	 * where their story began. (A whaler's hand is put back aboard her by {@link Whalers}, else wakes at her harbour.)
	 */
	static void home(ServerPlayer player, ServerLevel level, BlockPos at) {
		player.setRespawnPosition(new ServerPlayer.RespawnConfig(
			net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), at, player.getYRot(), 0.0F), true), false);
	}

	/**
	 * (0.7.349) {@code player} went from {@code from} to another world: if a start had set them down on {@code from}, they've
	 * left it now, and their respawn there (if it's still that) goes back to the world's spawn (or a bed they sleep in).
	 */
	private static void leftWorld(ServerPlayer player, ServerLevel from, ServerLevel to) {
		if (from != to && TIMELOST_PENDING.remove(player.getUUID())) {
			// (Tiv) the lost in time arrive in the future: that's their start
			born(player, to, player.blockPosition(), player.blockPosition());
		}
		String stranded = player.getAttached(STRANDED);
		if (stranded == null || from == to || !stranded.equals(from.dimension().identifier().toString())) {
			return;
		}
		player.removeAttached(STRANDED);
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn != null && respawn.respawnData().dimension() == from.dimension()) {
			player.setRespawnPosition(null, false);
		}
	}

	/**
	 * (0.7.528) The same for a One Dimension world, where the Nether (or the Aether) is a band of the stacked Overworld and
	 * climbing out of it changes no level: once a second, a player set down in a band who now stands in another has left it.
	 */
	private static void leftBand(net.minecraft.server.MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel overworld = server.overworld();
		for (ServerPlayer player : overworld.players()) {
			String stranded = player.getAttached(STRANDED);
			if (stranded == null || stranded.equals(overworld.dimension().identifier().toString())) {
				continue;
			}
			net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> realm = Stacked.realm(player);
			if (!Stacked.joined(server, realm) && realm != net.minecraft.world.level.Level.OVERWORLD || realm.identifier().toString().equals(stranded)) {
				continue;
			}
			player.removeAttached(STRANDED);
			ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
			if (respawn != null && respawn.respawnData().dimension() == overworld.dimension()
				&& Stacked.realm(overworld, respawn.respawnData().pos().getY()).identifier().toString().equals(stranded)) {
				player.setRespawnPosition(null, false);
			}
		}
	}

	/** (0.7.228) Arrived: no fall carried over from where they stood, and a few seconds before anything can hurt them. */
	private static void landSafely(ServerPlayer player) {
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, ARRIVAL_GRACE_TICKS, 4, false, false));
	}

	/**
	 * (0.7.381) A village no settlement holds yet near {@code spawn} (one of the land {@code heritage} comes from first),
	 * looked past a few that are taken; else the nearest at all (null with none). (Tiv) One someone else started in is
	 * never chosen.
	 */
	private static @Nullable BlockPos freshVillage(ServerLevel level, Heritage.Kind heritage, BlockPos spawn, RandomSource random) {
		BlockPos first = null, inland = null;
		BlockPos from = spawn;
		// (0.7.486) a Tideborn's is by the shore: a free one inland is kept only if no shore one turns up
		int tries = heritage == Heritage.Kind.TIDEBORN ? StoryHomes.FRESH_TRIES * 2 : StoryHomes.FRESH_TRIES;
		long deadline = searchDeadline();
		for (int i = 0; i <= tries && System.nanoTime() < deadline; i++) {
			BlockPos village = Scout.nearest(level, villages(heritage), from, STRUCTURE_SEARCH);
			if (village == null) {
				village = Scout.nearest(level, StructureTags.VILLAGE, from, STRUCTURE_SEARCH);
			}
			if (village == null) {
				break;
			}
			boolean free = freePlace(level, village);
			if (free && !StoryHomes.taken(level, village)) {
				if (heritage != Heritage.Kind.TIDEBORN || Havens.shore(level, village)) {
					return village;
				}
				if (inland == null) {
					inland = village;
				}
			}
			if (free && first == null) {
				first = village;
			}
			// (look again from further off, away from spawn and the taken one)
			double angle = random.nextDouble() * Math.PI * 2.0;
			from = spawn.offset((int)(Math.cos(angle) * StoryHomes.FRESH_STEP * (i + 1)), 0, (int)(Math.sin(angle) * StoryHomes.FRESH_STEP * (i + 1)));
		}
		return inland != null ? inland : first;
	}

	/** The villages of the land a heritage comes from. */
	private static TagKey<Structure> villages(Heritage.Kind heritage) {
		return switch (heritage) {
			case STONEBORN, SYLVAN, NIGHTBORN, HOLLOW -> StructureTags.ON_TAIGA_VILLAGE_MAPS;
			case BEASTFOLK -> StructureTags.ON_SAVANNA_VILLAGE_MAPS;
			case FROSTBORN -> StructureTags.ON_SNOWY_VILLAGE_MAPS;
			case EMBERBORN, WARRIORBORN -> StructureTags.ON_SAVANNA_VILLAGE_MAPS;
			case DAWNBORN -> StructureTags.ON_DESERT_VILLAGE_MAPS;
			default -> StructureTags.ON_PLAINS_VILLAGE_MAPS;
		};
	}

	/** (2026-11-19) Whether {@code heritage}'s own villages are of a land past the temperate ones ({@link #MILD}). */
	private static boolean homeland(Heritage.Kind heritage) {
		return villages(heritage) != StructureTags.ON_PLAINS_VILLAGE_MAPS;
	}

	/** The deadline (nanoTime) for a start's structure search beginning now ({@link #STRUCTURE_BUDGET_MS}). */
	static long searchDeadline() {
		return System.nanoTime() + STRUCTURE_BUDGET_MS * 1_000_000L;
	}

	/** The nearest {@code key} structure to {@code from}, or null. */
	private static @Nullable BlockPos structure(ServerLevel level, ResourceKey<Structure> key, BlockPos from) {
		java.util.Optional<Holder.Reference<Structure>> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(key);
		return holder.isEmpty() ? null : Scout.nearest(level, HolderSet.direct(holder.get()), from, STRUCTURE_SEARCH);
	}

	/** A dry, open place to stand {@code min}-{@code max} blocks from {@code center} (horizontally), or null. */
	static @Nullable BlockPos ground(ServerLevel level, BlockPos center, int min, int max, RandomSource random) {
		return ground(level, center, min, max, random, at -> true);
	}

	/** The same, only where {@code ok} (a column, its y unused), in land already made ({@link #reach}). */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos center, int min, int max, RandomSource random,
		java.util.function.Predicate<BlockPos> ok) {
		return ground(level, center, min, max, random, ok, true);
	}

	/**
	 * The same; {@code bySeed} false: land known to be there (a settlement's, {@link #knownLand}), so its chunks are asked
	 * for as they are, without the seed's say or Chunky's edge (a settlement's land was made already when it was found).
	 */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos center, int min, int max, RandomSource random,
		java.util.function.Predicate<BlockPos> ok, boolean bySeed) {
		int[] made = {NEW_CHUNKS};
		Wanted wanted = WANTED;
		// (2026-11-20) columns of land not made yet read from the seed, and how many of them came out dry land
		int[] foreseen = {0, 0};
		long since = System.nanoTime();
		try {
			if (wanted != null && bySeed) {
				// (2026-11-17) a start stands you in the land Chunky has made ({@link Pregen}) first, where it's known
				java.util.function.Predicate<BlockPos> given = ok;
				int asked = wanted.freshChunks.size();
				BlockPos found = groundIn(level, center, min, max, random,
					column -> Pregen.inside(level, column) && given.test(column) && worthMaking(level, wanted, column, asked, foreseen), made);
				if (found != null || wanted.freshChunks.size() > asked) {
					return found;
				}
				// (Andy 2026-12-03: "look inside first, and only make new land if there are none") none there: past its edge,
				// the land asked for and made in the background behind the loading screen, as any land not made yet is
				ok = column -> !Pregen.inside(level, column) && given.test(column) && worthMaking(level, wanted, column, asked, foreseen);
			}
			return groundIn(level, center, min, max, random, ok, made);
		} finally {
			if (foreseen[0] > 0) {
				JaymosKingdoms.LOGGER.info("A start's search read {} columns of land not made yet from the seed ({} dry) in {} ms", foreseen[0],
					foreseen[1], (System.nanoTime() - since) / 1_000_000L);
			}
		}
	}

	/**
	 * (2026-11-20, Andy: "when i use /locate how is the game finding locations if the map isnt loaded? ... why cant the game
	 * do that when searching for a new spawn?") Whether a start's search should look at {@code column}, or ask for its land:
	 * land made already is looked at as it is; land not made yet is asked for only where the seed says it will be dry land
	 * ({@link #foreseenDry}), and in at most {@link #FORESEEN_CHUNKS} chunks a search. Before, every column drawn was asked
	 * for blind: a ring that fell half in the sea made chunks of open water, tried again, and ran the minute out.
	 */
	private static boolean worthMaking(ServerLevel level, Wanted wanted, BlockPos column, int asked, int[] foreseen) {
		int cx = column.getX() >> 4, cz = column.getZ() >> 4;
		if (level.getChunkSource().getChunkNow(cx, cz) != null || wanted.freshChunks.contains(new ChunkPos(cx, cz))) {
			return true;
		}
		if (wanted.freshChunks.size() >= NEW_CHUNKS || wanted.freshChunks.size() - asked >= FORESEEN_CHUNKS) {
			// (enough land asked for: what's left isn't read, it wouldn't be made this try)
			return false;
		}
		foreseen[0]++;
		boolean dry = foreseenDry(level, column.getX(), column.getZ());
		if (dry) {
			foreseen[1]++;
		}
		return dry;
	}

	/**
	 * Whether the top of the ground at {@code (x, z)} on {@code level} will be dry once its chunk is made, read from the seed
	 * as /locate reads it, without making or loading anything: the world generator's own column of blocks there (its noise:
	 * land, sea, lakes, rivers; not yet the trees, carvers or buildings), dry when its topmost block holds no water or lava.
	 * Off the Overworld (or if the generator can't say) it's taken as dry, as every column was before.
	 */
	public static boolean foreseenDry(ServerLevel level, int x, int z) {
		if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return true;
		}
		try {
			// (in a One Dimension world, the Overworld band's own generator: the stacked level's reads the clouds as ground)
			Stacked.Ground ground = Stacked.overworldGround(level);
			net.minecraft.world.level.NoiseColumn blocks = ground.generator().getBaseColumn(x, z, ground.heights(), ground.randomState());
			for (int y = ground.heights().getMaxY(); y >= ground.heights().getMinY(); y--) {
				BlockState state = blocks.getBlock(y);
				if (!state.isAir()) {
					return state.getFluidState().isEmpty();
				}
			}
			return false;
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't read the ground at {}, {} from the seed", x, z, e);
			return true;
		}
	}

	private static @Nullable BlockPos groundIn(ServerLevel level, BlockPos center, int min, int max, RandomSource random,
		java.util.function.Predicate<BlockPos> ok, int[] made) {
		// (0.7.584) Andy, woken in chains on a camp hut's roof: open ground first (earth, sand, stone), then anywhere to stand
		for (BlockPos column : columns(center, min, max, random, GROUND_TRIES * 2)) {
			if (!ok.test(column) || !reach(level, column.getX(), column.getZ(), made)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (openTop(level, top)) {
				return top;
			}
		}
		// (0.7.584, Andy: "spawning inside is fine too, as long as they have room") then a floor under a roof, room to stand
		for (BlockPos column : columns(center, min, max, random, GROUND_TRIES)) {
			if (!ok.test(column) || !reach(level, column.getX(), column.getZ(), made)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			for (int y = top.getY() - 2; y >= top.getY() - INDOOR_DEPTH; y--) {
				BlockPos in = new BlockPos(column.getX(), y, column.getZ());
				if (!aloft(level, in) && standable(level, in)) {
					return in;
				}
			}
		}
		// (Andy's pick w1, 2026-12-17, woken in a camp's chains on a granite steeple: "a camp's chains go on the camp's ground,
		// never a hut or tower roof, and if no ground is found near the fire it looks further out (up to 48 blocks) before ever
		// using a roof") any top that isn't a roof, then open ground further out, and a roof only when there's nothing else
		BlockPos roof = null;
		for (BlockPos column : columns(center, min, max, random, GROUND_TRIES)) {
			if (!ok.test(column) || !reach(level, column.getX(), column.getZ(), made)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!aloft(level, top) && standable(level, top)) {
				if (!OffRoofs.onRoof(level, top)) {
					return top;
				}
				if (roof == null) {
					roof = top;
				}
			}
		}
		if (max < OffRoofs.FAR) {
			for (BlockPos column : columns(center, max, OffRoofs.FAR, random, GROUND_TRIES * 2)) {
				if (!ok.test(column) || !reach(level, column.getX(), column.getZ(), made)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (openTop(level, top)) {
					return top;
				}
			}
		}
		return roof;
	}

	/**
	 * Whether {@code top} (the top of a column) is open ground to stand on: earth, sand, natural stone and the like, with solid
	 * ground under it (a granite roof over a room is no ground, Andy's pick w1), not in the sky folk's land.
	 */
	private static boolean openTop(ServerLevel level, BlockPos top) {
		return !aloft(level, top) && standable(level, top) && openGround(level.getBlockState(top.below())) && Grounded.solidUnder(level, top.below());
	}

	/**
	 * The columns (y 0) a search {@code min}-{@code max} blocks from {@code center} looks at: first those an earlier try
	 * asked to be made that fall in that ring ({@link Wanted#primed}, made by now), then {@code tries} at random.
	 */
	static List<BlockPos> columns(BlockPos center, int min, int max, RandomSource random, int tries) {
		List<BlockPos> out = new ArrayList<>();
		Wanted wanted = WANTED;
		if (wanted != null) {
			for (BlockPos column : wanted.primed) {
				double d = Math.sqrt(flat(column, center));
				if (d >= min - 2 && d <= max + 2) {
					out.add(column);
				}
			}
		}
		for (int i = 0; i < tries; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int d = min + random.nextInt(Math.max(1, max - min + 1));
			out.add(new BlockPos(center.getX() + Mth.floor(Math.cos(angle) * d), 0, center.getZ() + Mth.floor(Math.sin(angle) * d)));
		}
		return out;
	}

	/**
	 * Whether {@code (x, z)}'s chunk is made and loaded, to look at. While a start is tried ({@link #WANTED}) one that
	 * isn't is never made here: making a chunk stops the whole server till it's done, and right after a join the world
	 * generation queue is long, so even one could hold the server past its watchdog (Deck crashes 2026-11-05 15:00 and
	 * 2026-11-13 10:12, a road being set out on). It's noted instead, to be made in the background before the next try.
	 * Outside a start try (camps, captors, shelters, a harbour's shore) one is still made now while {@code made[0]} lasts.
	 */
	public static boolean reach(ServerLevel level, int x, int z, int[] made) {
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null) {
			return true;
		}
		Wanted wanted = WANTED;
		if (wanted != null) {
			wanted.want(x, z);
			return false;
		}
		if (made[0] <= 0) {
			return false;
		}
		made[0]--;
		level.getChunk(x >> 4, z >> 4);
		return true;
	}

	/**
	 * The land one player's start asked for and didn't find made. {@code fresh}: this try's (at most {@link #NEW_CHUNKS}
	 * chunks), made in the background ({@link StoryGround#ahead(ServerPlayer, List, long, Runnable)}) before the next try, which
	 * looks at them first ({@code primed}). Server thread only.
	 */
	static final class Wanted {
		/** (2026-11-14) Where this setting out is worked out from ({@link #origin}): kept for every try, so the land made between them is looked at again. */
		final BlockPos origin;
		final List<BlockPos> fresh = new ArrayList<>();
		final java.util.LinkedHashSet<ChunkPos> freshChunks = new java.util.LinkedHashSet<>();
		List<BlockPos> primed = List.of();
		/** Tries made so far (the one running counts). */
		int tries;
		/** When the first wait began (System.nanoTime), or 0: none yet. */
		long waitingSince;
		/** (2026-11-26) The nearest dry land the seed showed past the wild's ring ({@link #farLand}), once read; null: none. */
		@Nullable BlockPos farLand;
		boolean farLandRead;
		/** (2026-12-03) The start's own place read from the seed ({@link #snowPass}, {@link #homeLand}), once read; null: none found. */
		@Nullable BlockPos place;
		boolean placeRead;
		/** Whether the land waited on now is for the start's own place (waited on as long as it takes), not the wild's in its stead. */
		boolean chosenWait;
		/**
		 * A written start's choice, kept for every try ({@link WrittenStarts#raise}): the spot its level site is looked for round,
		 * the build drawn and its turn. Drawn afresh each try, the site search slid onto new land every time and waited for it
		 * for ever (Deck, 300 tries); kept, its land is asked for once and looked at once it's made. Null: not drawn yet.
		 */
		@Nullable BlockPos writtenNear;
		@Nullable BlockPos burnedNear;
		@Nullable String writtenDef;
		net.minecraft.world.level.block.@Nullable Rotation writtenTurn;

		Wanted(BlockPos origin) {
			this.origin = origin.immutable();
		}

		/** Whether the time to wait for land ({@link #LAND_WAIT_MS}) is up. */
		boolean outOfTime() {
			return waitingSince != 0L && System.nanoTime() - waitingSince >= LAND_WAIT_MS * 1_000_000L;
		}

		/** When the wait for land is over (System.nanoTime), starting it now if it hasn't begun. */
		long deadline() {
			if (waitingSince == 0L) {
				waitingSince = System.nanoTime();
			}
			return waitingSince + LAND_WAIT_MS * 1_000_000L;
		}

		void want(int x, int z) {
			ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
			if (freshChunks.contains(chunk) || freshChunks.size() < NEW_CHUNKS) {
				freshChunks.add(chunk);
				fresh.add(new BlockPos(x, 0, z));
			}
		}

		/**
		 * Whether a failed search should wait for its land and try again rather than make do ({@code chosen}: the start's own
		 * place, 2026-12-03: waited on for as long as it takes, Andy: "there is nothing worse than waiting a long time then
		 * having to restart anyway because the game cut corners on the start"; the skip load button is the way out).
		 */
		boolean waitFor(boolean chosen) {
			return !freshChunks.isEmpty() && (chosen || tries < LAND_TRIES && !outOfTime());
		}

		/**
		 * Asks for the chunk of column {@code x, z} however much is asked for already: land one place needs all of before it can
		 * be looked at (a written start's site search), so it's all made in one wait rather than a few chunks a try.
		 */
		void wantAll(int x, int z) {
			if (freshChunks.add(new ChunkPos(x >> 4, z >> 4))) {
				fresh.add(new BlockPos(x, 0, z));
			}
		}

		/** Lets go of a written start's choice ({@link #writtenNear}): the next is drawn afresh. */
		void forgetWritten() {
			writtenNear = null;
			writtenDef = null;
			writtenTurn = null;
		}

		/** Lets go of this try's land so far (not to be made). */
		void forget() {
			fresh.clear();
			freshChunks.clear();
		}

		/** This try's land, to make before the next; it's looked at first then. */
		List<ChunkPos> next() {
			primed = List.copyOf(fresh);
			List<ChunkPos> chunks = List.copyOf(freshChunks);
			fresh.clear();
			freshChunks.clear();
			return chunks;
		}
	}

	/** The start being tried now, if one is (server thread only): what it asked for and didn't find made ({@link #reach}). */
	static @Nullable Wanted WANTED;

	/** A hollow underground near {@code center}, deep and roofed, with room to stand, (Tiv) nowhere near where anyone else woke; or null. */
	private static @Nullable BlockPos cave(ServerLevel level, BlockPos center, RandomSource random) {
		List<BlockPos> columns = new ArrayList<>();
		Wanted wanted = WANTED;
		if (wanted != null) {
			for (BlockPos column : wanted.primed) {
				if (Math.abs(column.getX() - center.getX()) <= CAVE_RADIUS && Math.abs(column.getZ() - center.getZ()) <= CAVE_RADIUS) {
					columns.add(column);
				}
			}
		}
		for (int i = 0; i < CAVE_TRIES; i++) {
			columns.add(new BlockPos(center.getX() + random.nextInt(CAVE_RADIUS * 2 + 1) - CAVE_RADIUS, 0,
				center.getZ() + random.nextInt(CAVE_RADIUS * 2 + 1) - CAVE_RADIUS));
		}
		int[] made = {NEW_CHUNKS};
		// (Andy 2026-12-03, woke at y -176 in the Nether: "why did I spawn here?") the floor is the Overworld's own: in a One
		// Dimension world the level's lowest height is the bottom of the Nether and the Beneath stacked under it, and a
		// column with no hollow above it went on down into the Nether's caverns
		int floor = Stacked.minY(level.getServer(), net.minecraft.world.level.Level.OVERWORLD) + 8;
		for (BlockPos column : columns) {
			int x = column.getX(), z = column.getZ();
			if (!freeSpot(level, column) || !awayFromDeath(column) || !reach(level, x, z, made)) {
				continue;
			}
			int top = Math.min(CAVE_MAX_Y, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 12);
			for (int y = top; y > floor; y--) {
				BlockPos pos = new BlockPos(x, y, z);
				if (standable(level, pos) && !level.canSeeSky(pos) && Stacked.at(level, pos, net.minecraft.world.level.Level.OVERWORLD)) {
					return pos;
				}
			}
		}
		return null;
	}

	/** (0.7.584) A floor that's the land itself, not something built (a roof, a deck, a wall's top). */
	private static boolean openGround(BlockState floor) {
		return floor.is(net.minecraft.tags.BlockTags.DIRT) || floor.is(net.minecraft.tags.BlockTags.SAND)
			|| floor.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || floor.is(net.minecraft.world.level.block.Blocks.GRAVEL)
			|| floor.is(net.minecraft.world.level.block.Blocks.DIRT_PATH) || floor.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
			|| floor.is(net.minecraft.world.level.block.Blocks.CLAY) || floor.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
	}

	/**
	 * Somewhere to stand on the land a start had made for it while they waited ({@link Wanted#primed}, still loaded), open
	 * ground first, then any floor; or the top of its {@link Wanted#origin} if that's loaded. Null if none of it will do.
	 */
	private static @Nullable BlockPos madeGround(ServerLevel level, Wanted wanted) {
		List<BlockPos> columns = new ArrayList<>(wanted.primed);
		columns.add(wanted.origin);
		BlockPos any = null;
		boolean anyRoof = false;
		for (BlockPos column : columns) {
			if (level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null || !freeSpot(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (aloft(level, top) || !standable(level, top)) {
				continue;
			}
			boolean roof = OffRoofs.onRoof(level, top);
			if (!roof && openGround(level.getBlockState(top.below()))) {
				return top;
			}
			// (Andy's pick w1, 2026-12-17: a roof only when there's nothing else)
			if (any == null || anyRoof && !roof) {
				any = top;
				anyRoof = roof;
			}
		}
		return any;
	}

	/** Room to stand at {@code feet}: two clear blocks on a sturdy floor, no water or lava. */
	private static boolean standable(ServerLevel level, BlockPos feet) {
		BlockState floor = level.getBlockState(feet.below());
		BlockState body = level.getBlockState(feet), head = level.getBlockState(feet.above());
		return floor.isFaceSturdy(level, feet.below(), Direction.UP) && floor.getFluidState().isEmpty()
			&& body.isAir() && head.isAir();
	}

	/**
	 * Every start's small kit, and its own few things. {@code start} is the start the story chose (its gear comes even if
	 * the place couldn't be found), {@code landed} where they woke (its place's things).
	 */
	private static void kit(ServerPlayer player, Start start, Start landed, Answer raised, Classes.PlayerClass cls, String option,
		@Nullable Faction realm, RandomSource random) {
		if (landed == Start.WRITTEN && WrittenStarts.bare(player)) {
			// (a written start that says so: only what its maker put in the build, and what its tale hands over)
			return;
		}
		if (start == Start.SWORN) {
			// a realm's sworn guard: an iron sword and a shield, and what that realm puts on those who fight as they do
			ItemStack shield = new ItemStack(Items.SHIELD);
			if (realm != null && !RAGS_ONLY) {
				ServerLevel level = Factions.level(player.level().getServer());
				for (ItemStack piece : GuardKit.recruit(level, player, realm, recruitAs(cls))) {
					if (Harness.slotOf(piece) != null) {
						Harness.give(player, piece);
					} else {
						equip(player, piece);
					}
				}
				shield = Ranks.shield(level, Outfits.heraldry(realm, level.getServer()));
			} else {
				equip(player, new ItemStack(Items.IRON_HELMET));
				equip(player, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
			}
			equip(player, new ItemStack(Items.IRON_SWORD));
			equip(player, shield);
		}
		if (GEARED.contains(start) && cls != null) {
			// (a drifter with no class yet has no class's gear)
			boolean dressed = dressesOwn(start, landed, realm, cls);
			for (ItemStack stack : Classes.gear(cls, option)) {
				if (dressed && worn(stack)) {
					// (Andy 2026-12-11, a sworn Brute with a berserker's chest and a second shield in the pack: "I only get the
					// weapons, the realm gear would be what I have realistically") an easy start's own wear is all they wear
					continue;
				}
				equip(player, stack.copy());
			}
		}
		if (start == Start.BANISHED && !RAGS_ONLY) {
			// turned out in what they stood in: a torn cloak and hood
			HeraldryWear.banished(player);
		}
		if (HARD_MESSAGES.contains(landed)) {
			Component hard = Component.translatable("message.jaymoskingdoms.story." + landed.name().toLowerCase(Locale.ROOT));
			player.sendSystemMessage(hard.copy().withStyle(ChatFormatting.GRAY));
			// (Andy's survival picks, 2026-12-21: "A hard start's warning shows on screen, not only in chat") and on screen as they
			// begin, as a tip card in the top right (Powers' HintCards: its key is in hint_keys.txt), or over the hotbar
			StoryBegin.later(player, () -> player.sendOverlayMessage(hard.copy().withStyle(ChatFormatting.GRAY)));
		}
		if (landed == Start.CAPTIVE || landed == Start.ROCK_BOTTOM) {
			// nothing but your fists (and, at rock bottom, not a crumb), and two rags (StoryMeds#EMPTY_HANDED_RAGS)
			return;
		}
		if (landed == Start.CHAINED) {
			// nothing but what you hid in your sleeve: lockpicks for the shackle
			give(player, new ItemStack(Lockpicking.LOCKPICK, StoryHard.CHAIN_PICKS));
			return;
		}
		if (landed == Start.SENTENCED) {
			// bread through the bars, a few coins they let you keep, a pick in your boot
			give(player, new ItemStack(Items.BREAD, KIT_BREAD / 2));
			give(player, purse(player, SENTENCED_SILVER));
			give(player, new ItemStack(Lockpicking.LOCKPICK, StoryHard.CELL_PICKS));
			return;
		}
		give(player, new ItemStack(Items.BREAD, KIT_BREAD));
		if (landed == Start.SKYFALL) {
			give(player, any(SKYFALL_SHARDS, "aether:ambrosium_shard", "aether_ii:ambrosium_shard", "minecraft:amethyst_shard"));
		}
		if (landed == Start.WHALERS) {
			// her harpooner: irons, a knife for the lines, oilskins
			give(player, new ItemStack(Whaling.HARPOON_ITEM, WHALER_HARPOONS));
			give(player, new ItemStack(Items.SHEARS));
			equip(player, new ItemStack(Items.LEATHER_CHESTPLATE));
			equip(player, new ItemStack(Items.LEATHER_BOOTS));
		}
		if (landed == Start.SNOWED) {
			equip(player, new ItemStack(Items.LEATHER_CHESTPLATE));
			give(player, new ItemStack(Items.LANTERN));
		}
		if (landed == Start.BURNED) {
			List<ItemStack> saved = new ArrayList<>(List.of(new ItemStack(Items.CANDLE, 2), new ItemStack(Items.BOOK), new ItemStack(Items.CLOCK),
				new ItemStack(Items.GOLD_NUGGET, 4), new ItemStack(Items.LEATHER, 3), new ItemStack(Items.STRING, 4), new ItemStack(Items.POTATO, 3),
				new ItemStack(Items.IRON_NUGGET, 6), new ItemStack(Items.BOWL)));
			for (int i = 0; i < RUIN_SAVED && !saved.isEmpty(); i++) {
				give(player, saved.remove(random.nextInt(saved.size())));
			}
		}
		if (landed == Start.CITY) {
			give(player, purse(player, CITY_SILVER));
		}
		if (landed == Start.HONOR_SQUIRE) {
			// (a squire's own: mail and a shield to carry, the steel yet to be earned)
			give(player, purse(player, HONOR_SILVER));
			if (!RAGS_ONLY) {
				equip(player, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
				equip(player, new ItemStack(Items.SHIELD));
			}
		}
		if (landed == Start.PATROL) {
			give(player, purse(player, PATROL_SILVER));
		}
		if (landed == Start.EVICTED) {
			give(player, purse(player, EVICTED_SILVER));
		}
		if (landed == Start.HIDEOUT) {
			give(player, purse(player, HIDEOUT_SILVER));
		}
		if (landed == Start.MONSTERBORN || goblinBorn(player)) {
			MonsterBorn.wake(player);
		}
		if (landed == Start.GREENSKIN) {
			RaisedPeoples.People people = RaisedPeoples.of(player);
			if (people == RaisedPeoples.People.HORNKIN) {
				// (Andy 2026-12-11) what the war fort gave you: hide, an axe, a little gold, and fire's draught for the sickness above
				equip(player, new ItemStack(Items.LEATHER_CHESTPLATE));
				give(player, Crude.stack(Items.STONE_AXE));
				give(player, new ItemStack(Items.GOLD_NUGGET, HORNKIN_GOLD));
				give(player, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.FIRE_RESISTANCE));
				give(player, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.FIRE_RESISTANCE));
			} else if (people == RaisedPeoples.People.WROTH) {
				// (Powers gives them what the hold did: next to nothing)
			} else if (people == RaisedPeoples.People.ILLAGER) {
				// a crossbow and its bolts, a hatchet, the camp's bread
				give(player, new ItemStack(Items.CROSSBOW));
				give(player, new ItemStack(Items.ARROW, ILLAGER_BOLTS));
				give(player, Crude.stack(Items.STONE_AXE));
				give(player, new ItemStack(Items.BREAD, 3));
			} else if (people == RaisedPeoples.People.SCALEBANE) {
				// the sellswords' bow, a quiver, and hide on your back
				equip(player, new ItemStack(Items.LEATHER_CHESTPLATE));
				give(player, new ItemStack(Items.BOW));
				give(player, new ItemStack(Items.ARROW, SCALEBANE_ARROWS));
				give(player, new ItemStack(Items.COOKED_COD, 3));
			} else {
				// (0.7.443) what the camp gave you: hide on your back, a stone axe, and a goblin's mask (theirs know you by it); a born
				// orc's face is their own
				equip(player, new ItemStack(Items.LEATHER_CHESTPLATE));
				give(player, Crude.stack(Items.STONE_AXE));
				give(player, new ItemStack(Items.ROTTEN_FLESH, 3));
				if (!GreenskinLife.halfOrc(player) && people != RaisedPeoples.People.ORC && Disguise.MASK != null) {
					give(player, new ItemStack(Disguise.MASK));
				}
			}
		}
		if (landed == Start.HAVEN) {
			// (Andy's h3) born in a haven: no coin, what its folk give their own, a tool of the blood's trade and a little food
			Heritage.Kind kind = Heritage.of(player);
			for (ItemStack stack : havenKit(kind)) {
				give(player, stack);
			}
		}
		if (landed == Start.CAVE) {
			give(player, new ItemStack(Items.IRON_PICKAXE));
			give(player, new ItemStack(Items.TORCH, CAVE_TORCHES));
		}
		if (landed == Start.VILLAGE) {
			// (0.7.220) a real job now ({@link Careers}); (0.7.605) the Family farmhand's is the farm's
			String job = Careers.Job.FARMER.key;
			List<String> story = new ArrayList<>(of(player) == null ? List.of() : of(player));
			story.add(job);
			player.setAttached(STORY, List.copyOf(story));
			Careers.Job kind = Careers.Job.of(job);
			for (ItemStack stack : kind == null ? List.<ItemStack>of() : Careers.kit(kind)) {
				give(player, stack);
			}
			Careers.storyJob(player, job);
			// the farm's own wear: a straw hat, the settler's coat and trousers
			equip(player, new ItemStack(com.jaymoskingdoms.blossomland.BlossomDress.STRAW_HAT));
			equip(player, FrontierArmour.stack("settler", net.minecraft.world.item.equipment.ArmorType.CHESTPLATE));
			equip(player, FrontierArmour.stack("settler", net.minecraft.world.item.equipment.ArmorType.LEGGINGS));
			// (0.7.381) the easiest start: more to eat, a little to spend (0.7.605: and a bed under the family's roof, not in your pack)
			give(player, new ItemStack(Items.BREAD, VILLAGE_BREAD));
			give(player, purse(player, VILLAGE_SILVER));
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.story.job",
				Component.translatable("story.jaymoskingdoms.job." + job)).withStyle(ChatFormatting.GRAY));
		}
		if (landed == Start.HEIRLOOM) {
			// (0.7.414) a fine blade named for your family, no armour, bread only: and someone will want it back
			StoryKit.heirloom(player);
		}
		if (landed == Start.TRADER) {
			// (0.7.414) a pack mule and its goods (StoryKit), and a little money
			give(player, purse(player, TRADER_SILVER));
			StoryKit.pack(player);
		}
		if (landed == Start.PUP) {
			// (0.7.414) a pup at heel, and bones to feed it
			give(player, new ItemStack(Items.BONE, PUP_BONES));
			StoryKit.pup(player);
		}
		if (landed == Start.NOBODIES) {
			// (0.7.414) three poor hands, hired to you from the first minute
			StoryKit.nobodies(player);
		}
		if (start == Start.SWORN) {
			// (0.7.414) a watch recruit's manacles, for walking a downed outlaw to the cells
			give(player, new ItemStack(Manacles.ITEM, Manacles.RECRUIT_PAIRS));
		}
		if (raised.key.equals("archivists") && Heritage.of(player) == Heritage.Kind.ELVEN) {
			give(player, new ItemStack(Items.COMPASS));
			give(player, new ItemStack(Items.WRITABLE_BOOK));
		}
		if (raised.key.equals("sentinels") && Heritage.of(player) == Heritage.Kind.ELVEN) {
			give(player, new ItemStack(Items.BOW));
			give(player, new ItemStack(Items.ARROW, 12));
			give(player, new ItemStack(Items.SPYGLASS));
		}
		if (raised.key.equals("exiledhouse") && Heritage.of(player) == Heritage.Kind.ELVEN) {
			give(player, new ItemStack(Items.GOLD_NUGGET, 6));
		}
		if (raised.key.equals("humanward") && Heritage.of(player) == Heritage.Kind.ELVEN) {
			give(player, new ItemStack(Items.LANTERN));
		}
		if (raised.key.equals("twilightborn") && Heritage.of(player) == Heritage.Kind.SYLVAN) {
			give(player, new ItemStack(Items.GLOW_BERRIES, 4));
			give(player, new ItemStack(Items.AMETHYST_SHARD));
		}
		if (raised.key.equals("wanderingfae") && Heritage.of(player) == Heritage.Kind.SYLVAN) {
			give(player, new ItemStack(Items.GLOW_LICHEN, 4));
			give(player, new ItemStack(Items.SWEET_BERRIES, 4));
		}
		if (raised.key.equals("allaykin") && Heritage.of(player) == Heritage.Kind.SYLVAN) {
			give(player, new ItemStack(Items.NOTE_BLOCK));
			give(player, new ItemStack(Items.COOKIE, 2));
		}
		if (raised.key.equals("remembered") && Heritage.of(player) == Heritage.Kind.HOLLOW) {
			give(player, new ItemStack(Items.NAME_TAG));
			give(player, new ItemStack(Items.PAPER, 2));
		}
		if (raised.key.equals("gravewatch") && Heritage.of(player) == Heritage.Kind.HOLLOW) {
			give(player, new ItemStack(Items.SOUL_LANTERN));
		}
		if (raised.key.equals("delvers") && Heritage.of(player) == Heritage.Kind.STONEBORN) {
			give(player, new ItemStack(Items.TORCH, 8));
			give(player, new ItemStack(Items.COAL, 4));
		}
		if (raised.key.equals("runesmiths") && Heritage.of(player) == Heritage.Kind.STONEBORN) {
			give(player, new ItemStack(Items.IRON_INGOT, 2));
		}
		if (raised.key.equals("reefdivers") && Heritage.of(player) == Heritage.Kind.TIDEBORN) {
			give(player, new ItemStack(Items.DRIED_KELP, 4));
			give(player, new ItemStack(Items.NAUTILUS_SHELL));
		}
		if (raised.key.equals("canopyroost") && Heritage.of(player) == Heritage.Kind.BEASTFOLK) {
			give(player, new ItemStack(Items.FEATHER, 4));
			give(player, new ItemStack(Items.SWEET_BERRIES, 4));
		}
		if (raised.key.equals("burrowkin") && Heritage.of(player) == Heritage.Kind.BEASTFOLK) {
			give(player, new ItemStack(Items.STRING, 4));
			give(player, new ItemStack(Items.TORCH, 4));
		}
		if (raised.key.equals("merchants")) {
			give(player, purse(player, MERCHANT_SILVER));
		}
		if (!RAGS_ONLY) {
			// raised by the fair's acrobats or its ringmaster: dressed as the fair dresses them, in the fool's motley
			for (ItemStack piece : HeraldryWear.fairWear(raised.key)) {
				Harness.give(player, piece);
			}
		}
		if (raised.key.equals("foundling") && Heritage.of(player) == Heritage.Kind.FROSTBORN) {
			// a Frostborn nobody raised here is a traveller straight from Hail (Andy), and wears their people's glass
			equip(player, FrostTech.scouter());
		}
		if (raised.key.equals("starwrights")) {
			// their people's work goes with them: a scouter on the brow, and a made arm against the day they need one
			equip(player, FrostTech.scouter());
			ItemStack arm = FrostTech.spareArm();
			if (!arm.isEmpty()) {
				give(player, arm);
			}
		}
	}

	/**
	 * Whether an easy start ({@link Mark#EASY}) puts {@code player} in its own wear, so their class's gear adds only its
	 * weapons and tools, no second set of armour or shield: a sworn recruit in the realm's kit, a farmhand in the farm's.
	 * A sworn recruit the realm leaves in their robes ({@link #recruitAs} 0) keeps their class's, and a farmhand who woke
	 * somewhere else has no farm wear to put on.
	 */
	static boolean dressesOwn(Start start, Start landed, @Nullable Faction realm, Classes.@Nullable PlayerClass cls) {
		if (terms(start).mark() != Mark.EASY) {
			return false;
		}
		return switch (start) {
			case SWORN -> realm == null || recruitAs(cls) != 0;
			case VILLAGE -> landed == Start.VILLAGE;
			default -> false;
		};
	}

	/** Whether {@code stack} is something worn: a piece of armour, or a shield. */
	private static boolean worn(ItemStack stack) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.slot().isArmor() || stack.is(Items.SHIELD) || stack.has(DataComponents.BLOCKS_ATTACKS);
	}

	/** Which of a realm's guards a sworn recruit of {@code cls} is dressed as ({@link GuardKit#recruit}); 0, one who keeps their robes. */
	private static int recruitAs(Classes.@Nullable PlayerClass cls) {
		return cls == null ? GuardKit.SOL : switch (cls) {
			case WARLORD, PALADIN, RIDER -> GuardKit.KN;
			case BRUTE, CLERIC, HUNTER -> GuardKit.SOL;
			case THIEF, RANGER -> GuardKit.ARCH;
			case MARKSMAN -> GuardKit.GUN;
			case TINKERER, ARTIFICER -> GuardKit.MIL;
			case MAGE, SORCERER, WARLOCK, DRUID, MONK -> 0;
		};
	}

	/** Puts on armour (and a shield in the off hand) where that slot is free; anything else goes in the pack. */
	private static void equip(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty() || RAGS_ONLY) {
			return;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		EquipmentSlot slot = equippable != null && equippable.slot().isArmor() ? equippable.slot() : stack.is(Items.SHIELD) ? EquipmentSlot.OFFHAND : null;
		if (slot != null && player.getItemBySlot(slot).isEmpty()) {
			player.setItemSlot(slot, stack);
		} else {
			give(player, stack);
		}
	}

	/** {@code n} of the first of {@code ids} that is an item here. */
	private static ItemStack any(int n, String... ids) {
		for (String id : ids) {
			java.util.Optional<Holder.Reference<Item>> item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.Identifier.parse(id));
			if (item.isPresent()) {
				return new ItemStack(item.get().value(), n);
			}
		}
		return ItemStack.EMPTY;
	}

	/** Ground a start may dig or build on: the land's own dirt, stone and sand, or a plant. */
	private static boolean natural(BlockState state) {
		return state.isAir() || state.canBeReplaced() || state.is(net.minecraft.tags.BlockTags.DIRT) || state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
			|| state.is(net.minecraft.tags.BlockTags.SAND) || state.is(net.minecraft.world.level.block.Blocks.GRAVEL);
	}

	/** A fallen-from-the-sky crater round {@code center} (natural ground only): a shallow bowl lined with coarse dirt and gravel. Returns its floor. */
	private static BlockPos crater(ServerLevel level, BlockPos center, RandomSource random) {
		BlockPos floor = center;
		for (int dx = -CRATER_RADIUS; dx <= CRATER_RADIUS; dx++) {
			for (int dz = -CRATER_RADIUS; dz <= CRATER_RADIUS; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > CRATER_RADIUS + 0.3) {
					continue;
				}
				int depth = Math.max(0, (int)Math.round(CRATER_DEPTH * (1.0 - d / (CRATER_RADIUS + 1.0)) + 0.4));
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(dx, 0, dz)).below();
				boolean dug = true;
				for (int k = 0; k < depth; k++) {
					BlockPos at = top.below(k);
					if (!natural(level.getBlockState(at)) || !natural(level.getBlockState(at.above()))) {
						dug = false;
						break;
					}
					level.setBlock(at.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
					level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
				}
				BlockPos bottom = top.below(dug ? depth : 0);
				if (natural(level.getBlockState(bottom)) && !level.getBlockState(bottom).isAir()) {
					level.setBlock(bottom, (random.nextInt(3) == 0 ? net.minecraft.world.level.block.Blocks.GRAVEL : net.minecraft.world.level.block.Blocks.COARSE_DIRT)
						.defaultBlockState(), 3);
				}
				if (dx == 0 && dz == 0) {
					floor = bottom.above();
				}
			}
		}
		return floor;
	}

	/** The abandoned plains village beyond the cottages. Its cobwebs catch as the houses do. */
	static void burningVillage(ServerLevel level, BlockPos at) {
		var pool = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.TEMPLATE_POOL)
			.get(JaymosKingdoms.id("burned_village/town_centers")).orElse(null);
		if (pool == null) {
			return;
		}
		try {
			if (!net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement.generateJigsaw(level, pool,
				net.minecraft.resources.Identifier.withDefaultNamespace("bottom"), BURNING_DEPTH, at, false)) {
				return;
			}
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't raise the burning village at {}", at, e);
			return;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dx = -BURNING_REACH; dx <= BURNING_REACH; dx++) {
			for (int dz = -BURNING_REACH; dz <= BURNING_REACH; dz++) {
				for (int dy = -BURNING_BELOW; dy <= BURNING_ABOVE; dy++) {
					pos.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.COBWEB)) {
						level.setBlock(pos, net.minecraft.world.level.block.BaseFireBlock.getState(level, pos), 3);
					}
				}
			}
		}
	}

	/** A camp road's camp, and the spot by it the player wakes at (null: none there yet). */
	private record CampSpot(Faction camp, @Nullable BlockPos to) {
	}

	/**
	 * (2026-12-07, Andy: "it has no reason to stop a search") Where a camp road wakes {@code min}-{@code max} blocks from a
	 * camp's fire (beside {@code mate}, if one woke there first): the standing camps nearest {@code from} are each looked
	 * round in turn ({@link #CAMP_TRIES} at most), so one ringed by the sea no longer ends the search; with fewer standing
	 * than that, a camp is raised (with that many, the search goes on from a new point: Departure#elsewhere). Stops at the first camp whose land must be made first (that land is waited on, then it's tried again).
	 * {@code sparing}: only camps that take in outlaws ({@link Barbarians#sparingCamp}). (Tiv) Only camps nobody else
	 * started at. Null: no camp stands or could be raised.
	 */
	private static @Nullable CampSpot campSpot(ServerLevel level, @Nullable Landing mate, BlockPos from, int min, int max, RandomSource random,
		boolean sparing) {
		MinecraftServer server = level.getServer();
		Wanted wanted = WANTED;
		int asked = wanted == null ? 0 : wanted.freshChunks.size();
		List<Faction> camps = new ArrayList<>();
		ServerLevel factions = Factions.level(server);
		for (Faction f : Factions.all(server)) {
			if (f.is(FactionType.BARBARIAN) && !f.fallen() && f.seat() != null && (!sparing || Barbarians.sparingCamp(server, f.id()))
				&& freePlace(factions, f.seat())) {
				camps.add(f);
			}
		}
		camps.sort(java.util.Comparator.comparingDouble(f -> f.seat().distSqr(from)));
		Faction first = null;
		for (Faction camp : camps.subList(0, Math.min(CAMP_TRIES, camps.size()))) {
			if (first == null) {
				first = camp;
			}
			BlockPos to = spot(level, mate, camp.seat(), min, max, random);
			if (to != null || wanted != null && wanted.freshChunks.size() > asked) {
				return new CampSpot(camp, to);
			}
		}
		// (only while camps are few: a search looked for again every few seconds mustn't raise one each time)
		Faction raised = camps.size() < CAMP_TRIES ? StoryGround.camp(level, from, random) : null;
		if (raised != null) {
			return new CampSpot(raised, spot(level, mate, raised.seat(), min, max, random));
		}
		return first == null ? null : new CampSpot(first, null);
	}

	/** (0.7.412) The starts that tell you a line on waking (lang {@code message.jaymoskingdoms.story.<start>}). */
	static final Set<Start> HARD_MESSAGES = Set.of(Start.CAPTIVE, Start.TIMELOST, Start.CHAINED, Start.ROCK_BOTTOM, Start.SENTENCED, Start.EVICTED,
		Start.HIDEOUT, Start.CAST_OUT, Start.GREENSKIN, Start.HEIRLOOM, Start.TRADER, Start.PUP, Start.NOBODIES, Start.LAB, Start.ANDROID, Start.MOON_CURSED,
		Start.BITTEN, Start.MONSTERBORN);

	/**
	 * (0.7.417, Start Together) Where a player's road set them down: the start that came to pass, the realm it named (-1: none),
	 * the world and spot, the server tick, and the camp that holds them ({@code camp}, -1: none; a chained player's). (Tiv) Whose
	 * landing it is ({@code who}) and the place it was in ({@code place}, {@link Born#place}), shared with a mate who wakes beside them.
	 */
	private record Landing(Start start, int realm, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, BlockPos pos, long tick, int camp,
		java.util.UUID who, BlockPos place) {
	}

	/** (0.7.417) Player → where their road last set them down (kept only while the server runs: the window is minutes). */
	private static final java.util.Map<java.util.UUID, Landing> LANDINGS = new java.util.HashMap<>();

	/**
	 * (0.7.417, Start Together) The landing of the party mate whose road {@code player} shares: the latest, within
	 * {@link #TOGETHER_WINDOW_TICKS}, of the same start (and the same realm if the road names one), whose world is loaded; null for none.
	 */
	private static @Nullable Landing together(ServerPlayer player, Start start, @Nullable Faction named) {
		MinecraftServer server = player.level().getServer();
		long now = server.getTickCount();
		int realm = named == null ? -1 : named.id();
		Landing best = null;
		for (ServerPlayer other : Parties.members(player)) {
			Landing l = other == player ? null : LANDINGS.get(other.getUUID());
			if (l != null && l.start == start && (!start.realm || l.realm == realm) && l.tick <= now && now - l.tick <= TOGETHER_WINDOW_TICKS
				&& server.getLevel(l.dimension) != null && (best == null || l.tick > best.tick)) {
				best = l;
			}
		}
		return best;
	}

	/**
	 * (0.7.417) Records where {@code player}'s road set them down, for the party mates who choose it after; (Tiv) and, for good,
	 * that {@code place} is theirs ({@link #BORN}).
	 */
	private static void landedAt(ServerPlayer player, Start start, int realm, BlockPos pos, int camp, BlockPos place) {
		LANDINGS.put(player.getUUID(), new Landing(start, realm, player.level().dimension(), pos.immutable(), player.level().getServer().getTickCount(), camp,
			player.getUUID(), place.immutable()));
		born(player, player.level(), place, pos);
	}

	/** (Tiv) Notes for good that {@code player}'s start was {@code place} on {@code level}, where they woke at {@code wake} ({@link #BORN}). */
	private static void born(ServerPlayer player, ServerLevel level, BlockPos place, BlockPos wake) {
		ServerLevel overworld = player.level().getServer().overworld();
		java.util.Map<String, Born> all = new java.util.HashMap<>(overworld.getAttachedOrElse(BORN, java.util.Map.of()));
		all.put(player.getUUID().toString(), new Born(level.dimension().identifier().toString(), place.asLong(), wake.asLong()));
		overworld.setAttached(BORN, java.util.Map.copyOf(all));
	}

	/**
	 * (Tiv) For the starts placed elsewhere (Jaymo's Powers' other worlds, its future, lab and workshop; a whaler's harbour):
	 * whether a place on a level is free of everyone's start but {@code player}'s own and their mate's ({@code mate}, null:
	 * none), none within {@code apart} blocks. It reads the starts each time it's asked, so one placed after a wait (the
	 * future's, a whaler's) sees those made meanwhile.
	 */
	private static java.util.function.BiPredicate<ServerLevel, BlockPos> freeFor(ServerPlayer player, java.util.@Nullable UUID mate, int apart) {
		MinecraftServer server = player.level().getServer();
		String self = player.getUUID().toString(), shared = mate == null ? "" : mate.toString();
		return (level, at) -> {
			if (!HarshLands.temperate(level, at)) {
				// (Andy 2026-11-19) a whaler's harbour or a milestone out in the harsh lands is no start (other worlds have no climate here)
				return false;
			}
			java.util.Map<String, Born> all = server.overworld().getAttachedOrElse(BORN, java.util.Map.of());
			String dimension = level.dimension().identifier().toString();
			for (java.util.Map.Entry<String, Born> e : all.entrySet()) {
				Born b = e.getValue();
				if (!e.getKey().equals(self) && !e.getKey().equals(shared) && b.dimension.equals(dimension)
					&& flat(BlockPos.of(b.place), at) < (double) apart * apart) {
					return false;
				}
			}
			return true;
		};
	}

	/**
	 * Everyone's start but {@code player}'s own (a copy to take a mate's out of). (2026-11-14) Their own last start, from a life
	 * before (a reincarnation, a story told again), stays in under another key: it's looked past like anyone else's, so a new
	 * life never wakes in the place the last one did.
	 */
	private static java.util.Map<String, Born> others(ServerPlayer player) {
		java.util.Map<String, Born> all = new java.util.HashMap<>(player.level().getServer().overworld().getAttachedOrElse(BORN, java.util.Map.of()));
		Born past = all.remove(player.getUUID().toString());
		if (past != null) {
			all.put(PAST + player.getUUID(), past);
		}
		return all;
	}

	/** (2026-11-14) The key {@link #others} keeps a player's own last start under. */
	private static final String PAST = "past:";

	/**
	 * (2026-11-14) Where a setting out on {@code level} is worked out from ({@link #ORIGIN_SPREAD}): a random point round the
	 * world's spawn, off the open sea if one of {@link #ORIGIN_TRIES} is, and never within {@link #ORIGIN_APART} of where
	 * {@code player} last woke; with a last death known the point is {@link #DEATH_APART} to {@link #DEATH_FAR} from it instead
	 * (round the spawn only when none is, or when it was out in the harsh lands). (2026-11-19) In the temperate lands
	 * ({@link #ORIGIN_TEMPERATE_TRIES}). Only biome noise is read, so nothing is made or loaded to choose it.
	 */
	static BlockPos origin(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos spawn = level.getRespawnData().pos();
		BlockPos died = lastDeath(player);
		if (died != null && !HarshLands.temperate(level, died)) {
			// (2026-11-19) a life lost out in the harsh lands starts again round the spawn, in the temperate lands
			died = null;
		}
		Born past = level.getServer().overworld().getAttachedOrElse(BORN, java.util.Map.of()).get(player.getUUID().toString());
		BlockPos woke = past != null && past.dimension.equals(level.dimension().identifier().toString()) ? BlockPos.of(past.wake) : null;
		int sea = net.minecraft.core.QuartPos.fromBlock(level.getSeaLevel());
		BlockPos wet = null, harsh = null;
		// (2026-11-17) inside the land Chunky has made, where it's known
		Pregen.Area made = Pregen.of(level);
		double spread = made == null ? ORIGIN_SPREAD : Math.min(ORIGIN_SPREAD, made.reach());
		for (int i = 0; i < ORIGIN_TRIES * ORIGIN_TEMPERATE_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0, d = spread * Math.sqrt(random.nextDouble());
			BlockPos from = spawn;
			if (died != null) {
				// with a death known, the point is DEATH_APART to DEATH_FAR from it (an even spread over that ring)
				from = died;
				d = Math.sqrt((double) DEATH_APART * DEATH_APART + random.nextDouble() * ((double) DEATH_FAR * DEATH_FAR - (double) DEATH_APART * DEATH_APART));
			}
			BlockPos at = new BlockPos(from.getX() + Mth.floor(Math.cos(angle) * d), spawn.getY(), from.getZ() + Mth.floor(Math.sin(angle) * d));
			if (woke != null && flat(at, woke) < (double) ORIGIN_APART * ORIGIN_APART || !Pregen.inside(level, at)) {
				continue;
			}
			if (!level.getUncachedNoiseBiome(net.minecraft.core.QuartPos.fromBlock(at.getX()), sea, net.minecraft.core.QuartPos.fromBlock(at.getZ()))
				.is(net.minecraft.tags.BiomeTags.IS_OCEAN)) {
				// (Andy 2026-11-19) in the temperate lands (HarshLands); dry land past them only if none turns up
				if (HarshLands.temperate(level, at)) {
					logOrigin(player, at, spawn);
					return at;
				}
				if (harsh == null) {
					harsh = at;
				}
			} else if (wet == null) {
				wet = at;
			}
		}
		BlockPos at = harsh != null ? harsh : wet != null ? wet : spawn;
		logOrigin(player, at, spawn);
		return at;
	}

	/**
	 * (Andy 2026-12-03: "last night i should have been in the snowy mountains and i spawned in the jungle") Where a snowed-in
	 * pass is, from {@code from}: frozen or jagged peaks or snowy slopes, first in the land Chunky has made, then within
	 * {@link #PEAKS_SEARCH}; else a snowy grove, taiga or plains by high ground ({@link #SNOW_HIGH}) the same way; else either
	 * out to {@link #SNOW_FAR}. Read once a setting out ({@link Wanted#place}). Null: none that near.
	 */
	private static @Nullable BlockPos snowPass(ServerLevel level, BlockPos from, @Nullable Wanted wanted) {
		if (wanted != null && wanted.placeRead) {
			return wanted.place;
		}
		long since = System.nanoTime();
		java.util.function.Predicate<Holder<net.minecraft.world.level.biome.Biome>> peaks = b -> b.is(net.minecraft.world.level.biome.Biomes.FROZEN_PEAKS)
			|| b.is(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS) || b.is(net.minecraft.world.level.biome.Biomes.SNOWY_SLOPES);
		java.util.function.Predicate<Holder<net.minecraft.world.level.biome.Biome>> snowy = b -> b.is(net.minecraft.world.level.biome.Biomes.GROVE)
			|| b.is(net.minecraft.world.level.biome.Biomes.SNOWY_TAIGA) || b.is(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS);
		java.util.function.Predicate<BlockPos> high = at -> highGround(level, at);
		BlockPos found = HomeLands.nearest(level, from, SNOW_FAR, PEAKS_STEP, true, peaks, null);
		if (found == null) {
			found = HomeLands.nearest(level, from, PEAKS_SEARCH, PEAKS_STEP, false, peaks, null);
		}
		if (found == null) {
			found = HomeLands.nearest(level, from, SNOW_FAR, PEAKS_STEP, true, snowy, high);
		}
		if (found == null) {
			found = HomeLands.nearest(level, from, PEAKS_SEARCH, PEAKS_STEP, false, snowy, high);
		}
		if (found == null) {
			found = HomeLands.nearest(level, from, SNOW_FAR, SNOW_FAR_STEP, false, peaks.or(snowy), at -> !snowy.test(biomeAt(level, at)) || high.test(at));
		}
		JaymosKingdoms.LOGGER.info("A snowed-in pass from {}, {}: {} ({} ms)", from.getX(), from.getZ(),
			found == null ? "none within " + SNOW_FAR + " blocks" : found.getX() + ", " + found.getZ() + " (" + (int) Math.sqrt(flat(found, from)) + " blocks off)",
			(System.nanoTime() - since) / 1_000_000L);
		if (wanted != null) {
			wanted.placeRead = true;
			wanted.place = found;
		}
		return found;
	}

	/** Whether the seed raises the ground {@link #SNOW_HIGH} over the sea at {@code at} or {@link #SNOW_HIGH_NEAR} from it. */
	private static boolean highGround(ServerLevel level, BlockPos at) {
		int[][] round = {{0, 0}, {SNOW_HIGH_NEAR, 0}, {-SNOW_HIGH_NEAR, 0}, {0, SNOW_HIGH_NEAR}, {0, -SNOW_HIGH_NEAR}};
		for (int[] d : round) {
			if (HomeLands.heightAboveSea(level, at.getX() + d[0], at.getZ() + d[1]) >= SNOW_HIGH) {
				return true;
			}
		}
		return false;
	}

	/** The biome the seed gives the column {@code at} at sea level (nothing made to read it). */
	private static Holder<net.minecraft.world.level.biome.Biome> biomeAt(ServerLevel level, BlockPos at) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		return ground.generator().getBiomeSource().createUncachedResolver(ground.randomState()).getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(at.getX()),
			net.minecraft.core.QuartPos.fromBlock(ground.generator().getSeaLevel()), net.minecraft.core.QuartPos.fromBlock(at.getZ()));
	}

	/**
	 * (Andy 2026-12-03: "yes thats the point") Where a heritage of a harsher land sets out from, from {@code from}: the nearest
	 * of its own land ({@link HomeLands}), first in the land Chunky has made, then out to {@link #SNOW_FAR}; dry land only.
	 * Read once a setting out ({@link Wanted#place}). Null: a heritage of the mild lands, or none of its land that near.
	 */
	private static @Nullable BlockPos homeLand(ServerLevel level, Heritage.@Nullable Kind heritage, BlockPos from, @Nullable Wanted wanted) {
		// (a Dawnborn one in five from the savanna: HomeLands.startLand)
		java.util.function.Predicate<Holder<net.minecraft.world.level.biome.Biome>> land = HomeLands.startLand(heritage, level.getRandom());
		if (land == null) {
			return null;
		}
		if (wanted != null && wanted.placeRead) {
			return wanted.place;
		}
		long since = System.nanoTime();
		java.util.function.Predicate<BlockPos> dry = at -> foreseenDry(level, at.getX(), at.getZ());
		BlockPos found = HomeLands.nearest(level, from, SNOW_FAR, PEAKS_STEP, true, land, dry);
		if (found == null) {
			found = HomeLands.nearest(level, from, SNOW_FAR, SNOW_FAR_STEP, false, land, dry);
		}
		JaymosKingdoms.LOGGER.info("{} land from {}, {}: {} ({} ms)", heritage, from.getX(), from.getZ(),
			found == null ? "none within " + SNOW_FAR + " blocks" : found.getX() + ", " + found.getZ(), (System.nanoTime() - since) / 1_000_000L);
		if (wanted != null) {
			wanted.placeRead = true;
			wanted.place = found;
		}
		return found;
	}

	/** Whether {@code level} has Mohknee: the Overworld's own ground, with the land inside the world's border. */
	static boolean hasMohknee(ServerLevel level) {
		return com.jaymoskingdoms.seas.Mohknee.overworld(Stacked.overworldGround(level).generator())
			&& level.getWorldBorder().isWithinBounds(new BlockPos(com.jaymoskingdoms.seas.Mohknee.CENTRE_X, 0, com.jaymoskingdoms.seas.Mohknee.CENTRE_Z));
	}

	/**
	 * Somewhere in Mohknee's wild: dry by the seed, {@link #EAST_CLEAR} from any seat known there, and as free as any start's place
	 * ({@link #freeSpot}). Read once a setting out ({@link Wanted#place}). Null: none in {@link #EAST_TRIES} looks.
	 */
	static @Nullable BlockPos mohkneeWild(ServerLevel level, @Nullable Wanted wanted, RandomSource random) {
		if (wanted != null && wanted.placeRead) {
			return wanted.place;
		}
		double reach = com.jaymoskingdoms.seas.Mohknee.LAND - com.jaymoskingdoms.seas.Mohknee.WOBBLE;
		BlockPos found = null;
		for (int i = 0; i < EAST_TRIES && found == null; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0, far = Math.sqrt(random.nextDouble()) * reach;
			BlockPos at = new BlockPos(com.jaymoskingdoms.seas.Mohknee.CENTRE_X + Mth.floor(Math.cos(angle) * far), 0,
				com.jaymoskingdoms.seas.Mohknee.CENTRE_Z + Mth.floor(Math.sin(angle) * far));
			if (freeSpot(level, at) && awayFromDeath(at) && foreseenDry(level, at.getX(), at.getZ())
				&& Factions.all(level.getServer()).stream().noneMatch(f -> !f.fallen() && flat(f.seat(), at) < (double) EAST_CLEAR * EAST_CLEAR)) {
				found = at;
			}
		}
		JaymosKingdoms.LOGGER.info("A start on Mohknee: {}", found == null ? "no free dry land in " + EAST_TRIES + " looks" : found.getX() + ", " + found.getZ());
		if (wanted != null) {
			wanted.placeRead = true;
			wanted.place = found;
		}
		return found;
	}

	private static void logOrigin(ServerPlayer player, BlockPos at, BlockPos spawn) {
		JaymosKingdoms.LOGGER.info("{} sets out from {}, {} ({} blocks from spawn)", player.getName().getString(), at.getX(), at.getZ(),
			(int) Math.sqrt(flat(at, spawn)));
	}

	/** (Tiv) Whether a start's place at {@code at} on {@code level} is free: nobody else's start was within {@link #PLACE_APART} of it. */
	/**
	 * (Andy 2026-12-11) Where a Hornkin-born's Nether start looks from {@code origin} (the departure's own point): the war fort
	 * standing free nearest it, else the point itself (a fort rises there as they wake). Null with no Nether.
	 */
	private static @Nullable BlockPos netherAhead(MinecraftServer server, BlockPos origin) {
		ServerLevel nether = Stacked.level(server, net.minecraft.world.level.Level.NETHER);
		if (nether == null) {
			return null;
		}
		BlockPos from = netherFrom(server, nether, origin);
		com.jaymoskingdoms.nether.NetherForts.Fort fort = com.jaymoskingdoms.nether.NetherForts.hornkinNear(nether, from, c -> freePlace(nether, c));
		return fort != null ? fort.center() : from;
	}

	/** The Nether's point under {@code origin}: an eighth of the way out in its own world, straight below in a One Dimension band. */
	private static BlockPos netherFrom(MinecraftServer server, ServerLevel nether, BlockPos origin) {
		int scale = nether == server.overworld() ? 1 : 8;
		return new BlockPos(origin.getX() / scale, Stacked.shift(server, net.minecraft.world.level.Level.NETHER) + NETHER_FLOOR, origin.getZ() / scale);
	}

	/** A height in the Nether's own terms its forts are looked for round. */
	static final int NETHER_FLOOR = 64;

	/**
	 * (Andy 2026-12-11) Where a Hornkin-born wakes: inside the gate of the war fort standing free nearest {@code origin}'s point
	 * in the Nether, or of one raised there now (its land made behind the loading screen first); else on open Nether floor
	 * there. Null if nowhere.
	 */
	private static @Nullable BlockPos hornkinWake(MinecraftServer server, ServerLevel nether, BlockPos origin) {
		BlockPos from = netherFrom(server, nether, origin);
		com.jaymoskingdoms.nether.NetherForts.Fort fort = com.jaymoskingdoms.nether.NetherForts.hornkinNear(nether, from, c -> freePlace(nether, c));
		if (fort == null && Loaded.made(nether, from)) {
			fort = com.jaymoskingdoms.nether.NetherForts.raiseFor(nether, from);
		}
		if (fort != null) {
			return com.jaymoskingdoms.nether.NetherForts.inside(fort);
		}
		return netherFloor(server, nether, from);
	}

	/** Open Nether floor at or round {@code at} (solid, two clear blocks over it, no lava), loaded; null if none. */
	private static @Nullable BlockPos netherFloor(MinecraftServer server, ServerLevel nether, BlockPos at) {
		int top = Stacked.maxY(server, net.minecraft.world.level.Level.NETHER) - 8, bottom = Stacked.minY(server, net.minecraft.world.level.Level.NETHER) + 8;
		for (int r = 0; r <= 48; r += 8) {
			for (int i = 0; i < (r == 0 ? 1 : 8); i++) {
				double a = i * Math.PI / 4.0;
				int x = at.getX() + (int)(Math.cos(a) * r), z = at.getZ() + (int)(Math.sin(a) * r);
				if (!Loaded.made(nether, new BlockPos(x, at.getY(), z))) {
					continue;
				}
				for (int y = Math.min(top, at.getY() + 32); y > bottom; y--) {
					BlockPos feet = new BlockPos(x, y, z);
					if (nether.getBlockState(feet).isAir() && nether.getBlockState(feet.above()).isAir()
						&& nether.getBlockState(feet.below()).isSolidRender() && nether.getFluidState(feet.below()).isEmpty()) {
						return feet;
					}
				}
			}
		}
		return null;
	}

	/** (Andy 2026-12-11) The illager-born's home: the standing illager camp nearest {@code from}, else the nearest pillager outpost. */
	private static @Nullable BlockPos illagerHome(MinecraftServer server, ServerLevel level, BlockPos from) {
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = f.fallen() || !Camps.illager(server, f.id()) ? null : Camps.data(server, f.id());
			if (data == null || data.clearedAt() >= 0 || !freePlace(level, f.seat())) {
				continue;
			}
			double d = f.seat().distSqr(from);
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		if (best != null) {
			return best.seat();
		}
		return structure(level, BuiltinStructures.PILLAGER_OUTPOST, from);
	}

	/**
	 * (Andy 2026-12-11) The camp a Scalebound is raised at: the standing camp nearest {@code from} that keeps scalebane sellswords
	 * (a barbarian camp, an orc camp, a goblin village) and is {@code free}; null if none.
	 */
	private static @Nullable Faction sellswordCamp(MinecraftServer server, BlockPos from, java.util.function.Predicate<Faction> free) {
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = f.fallen() ? null : Camps.data(server, f.id());
			String kind = data == null ? "" : Camps.kind(server, f.id());
			if (data == null || data.clearedAt() >= 0 || !(Camps.BARBARIAN.equals(kind) || Camps.orc(server, f.id()) || Camps.goblin(server, f.id()))
				|| !free.test(f)) {
				continue;
			}
			double d = f.seat().distSqr(from);
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/** (Andy's h3) What a haven gives one of its own born there: a tool of the blood's way of life and a little food. */
	private static List<ItemStack> havenKit(Heritage.@Nullable Kind kind) {
		if (kind == null) {
			return List.of();
		}
		return switch (kind) {
			case TIDEBORN -> List.of(new ItemStack(Items.FISHING_ROD), new ItemStack(Items.COOKED_COD, 4));
			case STONEBORN -> List.of(Crude.stack(Items.STONE_PICKAXE), new ItemStack(Items.BREAD, 3));
			case WARRIORBORN -> List.of(Crude.stack(Items.STONE_SWORD), new ItemStack(Items.COOKED_BEEF, 3));
			case SYLVAN -> List.of(new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 12), new ItemStack(Items.APPLE, 4));
			case BEASTFOLK -> List.of(Crude.stack(Items.STONE_AXE), new ItemStack(Items.COOKED_RABBIT, 3));
			case EMBERBORN -> List.of(new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.BAKED_POTATO, 4));
			case FROSTBORN -> List.of(Crude.stack(Items.STONE_SHOVEL), new ItemStack(Items.COOKED_SALMON, 3));
			case RUBBERFOLK -> List.of(new ItemStack(Items.SHEARS), new ItemStack(Items.MELON_SLICE, 6));
			default -> List.of(new ItemStack(Items.BREAD, 3));
		};
	}

	private static boolean freePlace(ServerLevel level, BlockPos at) {
		return clear(level, at, PLACE_APART, true);
	}

	/** (Tiv) Whether {@code at} on {@code level} is free to wake at: nobody else woke within {@link #START_APART} of it. */
	private static boolean freeSpot(ServerLevel level, BlockPos at) {
		return clear(level, at, START_APART, false);
	}

	/** No one else's start ({@link #OTHERS}) within {@code apart} blocks of {@code at}: their place ({@code place}), else where they woke. */
	private static boolean clear(ServerLevel level, BlockPos at, int apart, boolean place) {
		if (aloft(level, at)) {
			// (Andy 2026-11-13) nor in the Aether, but for a Divine-born start
			return false;
		}
		if (MILD && !HarshLands.temperate(level, at)) {
			// (Andy 2026-11-19) nor out in the harsh lands: a place past the temperate lands is looked past as a taken one is
			return false;
		}
		String dimension = level.dimension().identifier().toString();
		for (Born b : OTHERS.values()) {
			if (b.dimension.equals(dimension) && flat(BlockPos.of(place ? b.place : b.wake), at) < (double) apart * apart) {
				return false;
			}
		}
		return true;
	}

	/** Whether a start being set out on must keep off {@code at}: it's in the Aether, and the start isn't a Divine-born one's ({@link #GROUNDED}). */
	private static boolean aloft(net.minecraft.world.level.Level level, BlockPos at) {
		return GROUNDED && SkyFolk.at(level, at);
	}

	/** The horizontal distance between {@code a} and {@code b}, squared. */
	private static double flat(BlockPos a, BlockPos b) {
		double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	/**
	 * (Tiv) What {@code find} finds nearest {@code from}, if {@code free}; past a taken one, looked for again from
	 * {@link #FREE_STEP} blocks further off each time (a random way), at most {@link #FREE_TRIES} times. Null if none free turned up.
	 */
	private static <T> @Nullable T lookPast(BlockPos from, java.util.function.Function<BlockPos, @Nullable T> find, java.util.function.Predicate<T> free,
		RandomSource random) {
		BlockPos at = from;
		for (int i = 0; i <= FREE_TRIES; i++) {
			T found = find.apply(at);
			if (found == null) {
				return null;
			}
			if (free.test(found)) {
				return found;
			}
			double angle = random.nextDouble() * Math.PI * 2.0;
			at = from.offset(Mth.floor(Math.cos(angle) * FREE_STEP * (i + 1)), 0, Mth.floor(Math.sin(angle) * FREE_STEP * (i + 1)));
		}
		return null;
	}

	/**
	 * (0.7.417) A dry, open place {@link #TOGETHER_MIN}-{@link #TOGETHER_MAX} blocks from where a party mate woke (a few blocks
	 * up and down from their spot, so a cave or a cell works as well as open ground); null if none.
	 */
	private static @Nullable BlockPos beside(ServerLevel level, BlockPos at, RandomSource random) {
		int[] made = {NEW_CHUNKS};
		for (int i = 0; i < TOGETHER_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int d = TOGETHER_MIN + random.nextInt(TOGETHER_MAX - TOGETHER_MIN + 1);
			int x = at.getX() + Mth.floor(Math.cos(angle) * d), z = at.getZ() + Mth.floor(Math.sin(angle) * d);
			if (!reach(level, x, z, made)) {
				continue;
			}
			for (int dy = 2; dy >= -3; dy--) {
				BlockPos feet = new BlockPos(x, at.getY() + dy, z);
				if (standable(level, feet)) {
					return feet;
				}
			}
		}
		return null;
	}

	/**
	 * (0.7.417) Where a start's place is: beside the party mate who woke here first ({@code mate}), else {@link #ground}
	 * {@code min}-{@code max} blocks from {@code center}. (Tiv) Never where someone else woke ({@link #freeSpot}): with no free
	 * spot that near, up to {@link #FREE_WIDEN} blocks further out (from the same few new chunks).
	 */
	private static @Nullable BlockPos spot(ServerLevel level, @Nullable Landing mate, BlockPos center, int min, int max, RandomSource random) {
		return spot(level, mate, center, min, max, random, false);
	}

	/**
	 * The same; {@code settled}: the spot is inside a town, kingdom or fief (Andy's exception), so it may be near the last death.
	 * Otherwise it is {@link #DEATH_APART} to {@link #DEATH_FAR} from it ({@link #awayFromDeath}), and a ring in the open (from
	 * {@link #BANISHED_MIN} out) that has no such spot takes one from the ring round the death itself; a place's own small ring
	 * (a camp, a wreck) fails instead, for the wild to take over.
	 */
	private static @Nullable BlockPos spot(ServerLevel level, @Nullable Landing mate, BlockPos center, int min, int max, RandomSource random,
		boolean settled) {
		BlockPos by = mate == null ? null : beside(level, mate.pos, random);
		if (by != null) {
			return by;
		}
		java.util.function.Predicate<BlockPos> ok = p -> freeSpot(level, p) && (settled || awayFromDeath(p));
		BlockPos at = ground(level, center, min, max, random, ok);
		if (at == null) {
			at = ground(level, center, max, max + FREE_WIDEN, random, ok);
		}
		if (at == null && !settled && DEATH != null && !DEATH_HARSH && min >= BANISHED_MIN) {
			at = ground(level, DEATH, DEATH_APART, DEATH_FAR, random, ok);
		}
		return at;
	}

	/**
	 * (2026-11-26, Andy: "i spawned in the ocean") A spot in the wild by the nearest dry land the seed shows round {@code center}
	 * ({@link #FAR_LAND}), when the wild's own ring had none: the start's ring fell all on the sea. Read once a setting out
	 * ({@link Wanted#farLand}); its chunks are then asked for as any start's are. Null: the seed shows no free dry land that near.
	 */
	private static @Nullable BlockPos farWild(ServerLevel level, BlockPos center, RandomSource random) {
		java.util.function.Predicate<BlockPos> ok = p -> freeSpot(level, p) && awayFromDeath(p);
		Wanted wanted = WANTED;
		BlockPos dry;
		if (wanted != null && wanted.farLandRead) {
			dry = wanted.farLand;
		} else {
			dry = farLand(level, center, p -> Pregen.inside(level, p) && ok.test(p));
			if (wanted != null) {
				wanted.farLandRead = true;
				wanted.farLand = dry;
			}
		}
		if (dry == null) {
			return null;
		}
		if (wanted != null && level.getChunkSource().getChunkNow(dry.getX() >> 4, dry.getZ() >> 4) == null) {
			// (the dry column itself is made for the next try, whatever the few drawn round it come to)
			wanted.want(dry.getX(), dry.getZ());
		}
		BlockPos at = ground(level, dry, 0, FAR_LAND_NEAR, random, ok);
		if (at == null && level.getChunkSource().getChunkNow(dry.getX() >> 4, dry.getZ() >> 4) != null) {
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, dry);
			if (!aloft(level, top) && standable(level, top)) {
				at = top;
			}
		}
		return at;
	}

	/**
	 * The nearest column to {@code center} that the seed says will be dry ground ({@link #foreseenDry}) and {@code ok} takes,
	 * read in rings out to {@link #FAR_LAND} ({@link #FAR_LAND_READS} columns at most); null if none. Nothing is made or loaded.
	 */
	private static @Nullable BlockPos farLand(ServerLevel level, BlockPos center, java.util.function.Predicate<BlockPos> ok) {
		long since = System.nanoTime();
		int reads = 0;
		BlockPos found = null;
		rings:
		for (int r = FAR_LAND_STEP; r <= FAR_LAND; r += FAR_LAND_STEP) {
			int around = Math.max(8, (int) (2.0 * Math.PI * r / FAR_LAND_SPACING));
			// (each ring begins at its own angle, so the columns of one don't line up behind the last's)
			double turn = r * 0.618 * Math.PI;
			for (int i = 0; i < around; i++) {
				double angle = turn + i * 2.0 * Math.PI / around;
				BlockPos column = new BlockPos(center.getX() + Mth.floor(Math.cos(angle) * r), 0, center.getZ() + Mth.floor(Math.sin(angle) * r));
				if (!ok.test(column)) {
					continue;
				}
				if (reads++ >= FAR_LAND_READS) {
					break rings;
				}
				if (foreseenDry(level, column.getX(), column.getZ())) {
					found = column;
					break rings;
				}
			}
		}
		JaymosKingdoms.LOGGER.info("A start's search past the wild's ring read {} columns from the seed in {} ms: {}", reads,
			(System.nanoTime() - since) / 1_000_000L, found == null ? "no dry land" : "dry land at " + found.getX() + ", " + found.getZ());
		return found;
	}

	/**
	 * (2026-11-26) A spot by land known to be there: the nearest standing village, fief or kingdom's seat to {@code center}
	 * ({@link #KNOWN_LAND_MIN}-{@link #KNOWN_LAND_MAX} blocks from it), one nobody else's start took first if any is, for when
	 * neither the wild's ring nor the seed past it held dry land. Its chunks are asked for as a start's are; {@code now}: none
	 * will be waited for any more, so the seat's own chunk is loaded here (made already: the settlement was found on it) and
	 * a spot taken in it. Null: no settlement stands to go by.
	 */
	private static @Nullable BlockPos knownLand(ServerLevel level, BlockPos center, RandomSource random, boolean now) {
		if (level != Factions.level(level.getServer())) {
			return null;
		}
		Faction seat = null;
		boolean seatFree = false;
		for (Faction f : Factions.all(level.getServer())) {
			if (f.seat() == null || f.fallen() || f.type() == FactionType.BARBARIAN || aloft(level, f.seat()) || MILD && !HarshLands.temperate(level, f.seat())) {
				continue;
			}
			boolean free = freePlace(level, f.seat());
			if (seat == null || free && !seatFree || free == seatFree && flat(f.seat(), center) < flat(seat.seat(), center)) {
				seat = f;
				seatFree = free;
			}
		}
		if (seat == null) {
			return null;
		}
		BlockPos at = seat.seat();
		JaymosKingdoms.LOGGER.info("A start found no dry land by the seed; going by {}'s land at {}, {}", seat.name(), at.getX(), at.getZ());
		if (!now) {
			return ground(level, at, KNOWN_LAND_MIN, KNOWN_LAND_MAX, random, p -> freeSpot(level, p), false);
		}
		net.minecraft.world.level.chunk.ChunkAccess chunk = level.getChunk(at.getX() >> 4, at.getZ() >> 4);
		BlockPos any = null;
		for (int dx = 0; dx < 16; dx += 3) {
			for (int dz = 0; dz < 16; dz += 3) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, chunk.getPos().getWorldPosition().offset(dx, 0, dz));
				if (aloft(level, top) || !standable(level, top)) {
					continue;
				}
				if (openGround(level.getBlockState(top.below()))) {
					return top;
				}
				if (any == null) {
					any = top;
				}
			}
		}
		return any;
	}

	/** Where {@code player} last died in the Overworld (the vanilla record, kept through the new life), or null: nowhere known. */
	private static @Nullable BlockPos lastDeath(ServerPlayer player) {
		return player.getLastDeathLocation().filter(d -> d.dimension().equals(player.level().getServer().overworld().dimension()))
			.map(net.minecraft.core.GlobalPos::pos).orElse(null);
	}

	/** Whether {@code at} is {@link #DEATH_APART} to {@link #DEATH_FAR} blocks from where the player last died (always, with no death known). */
	private static boolean awayFromDeath(BlockPos at) {
		// (2026-11-19) a death out in the harsh lands doesn't hold the new life near it: it goes back to the temperate lands
		return DEATH == null || flat(at, DEATH) >= (double) DEATH_APART * DEATH_APART
			&& (DEATH_HARSH || flat(at, DEATH) <= (double) DEATH_FAR * DEATH_FAR);
	}

	/** (0.7.417) The camp a chained mate is held by, if it still stands. */
	private static @Nullable Faction mateCamp(MinecraftServer server, @Nullable Landing mate) {
		Faction camp = mate == null || mate.camp < 0 ? null : Factions.get(server, mate.camp);
		return camp != null && !camp.fallen() ? camp : null;
	}

	/**
	 * (0.7.417) A party mate who took a road lately, as the road page shows it ("took this road; you'll wake beside them"): their
	 * name, the road's key, and the realm's name if it named one ("" for none).
	 */
	public record Mate(String name, String road, String realm) {
	}

	/** (0.7.417) The party mates of {@code player} who landed on a road within the window. */
	static List<Mate> mates(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		long now = server.getTickCount();
		List<Mate> out = new ArrayList<>();
		for (ServerPlayer other : Parties.members(player)) {
			Landing l = other == player ? null : LANDINGS.get(other.getUUID());
			if (l != null && l.tick <= now && now - l.tick <= TOGETHER_WINDOW_TICKS) {
				Faction realm = l.realm >= 0 ? Factions.get(server, l.realm) : null;
				out.add(new Mate(other.getGameProfile().name(), l.start.name().toLowerCase(Locale.ROOT), realm == null ? "" : realm.name()));
			}
		}
		return List.copyOf(out);
	}

	/** (0.7.223) An escaped captive's camp, out to get them back until {@code until} (server tick). */
	private record Hunt(int camp, long until) {
	}

	/** On a hunted player: the camp, and the game time it gives up. Saved, so a restart doesn't call the camp off ({@link #huntedStill}). */
	private static final AttachmentType<List<Long>> HUNTED = AttachmentRegistry.create(JaymosKingdoms.id("story_hunted"),
		builder -> builder.persistent(Codec.LONG.listOf()).copyOnDeath());
	/** Who's being hunted by the camp they escaped, while the server runs. */
	private static final java.util.Map<java.util.UUID, Hunt> HUNTS = new java.util.HashMap<>();

	/** (0.7.412) {@code player} slipped their shackles: camp {@code camp} hunts them from now for the day. */
	static void startHunt(MinecraftServer server, ServerPlayer player, int camp) {
		hunted(server, player, camp);
		// ((Andy, 2026-12-03) and a tracking party sets out on their trail, the watch beast leading: CampChase)
		CampChase.start(player, camp);
	}

	/** {@code player}'s camp gives up hunting them (its trackers went home: {@link CampChase}). */
	static void endHunt(ServerPlayer player) {
		HUNTS.remove(player.getUUID());
		player.removeAttached(HUNTED);
	}

	/** Camp {@code camp} is out to get {@code player} back, from now for the day. */
	private static void hunted(MinecraftServer server, ServerPlayer player, int camp) {
		HUNTS.put(player.getUUID(), new Hunt(camp, server.getTickCount() + HUNT_TICKS));
		player.setAttached(HUNTED, List.of((long)camp, player.level().getGameTime() + HUNT_TICKS));
	}

	/** {@code player} is back (from a restart, or having left): their camp takes up the hunt it hadn't given up. */
	private static void huntedStill(MinecraftServer server, ServerPlayer player) {
		List<Long> hunt = player.getAttached(HUNTED);
		if (hunt == null || hunt.size() != 2 || HUNTS.containsKey(player.getUUID())) {
			return;
		}
		long left = hunt.get(1) - player.level().getGameTime();
		if (left <= 0L || left > HUNT_TICKS) {
			player.removeAttached(HUNTED);
			return;
		}
		HUNTS.put(player.getUUID(), new Hunt(hunt.get(0).intValue(), server.getTickCount() + left));
	}

	/**
	 * The camp's raiders near a hunted captive come after them, till the day is out (or the camp spares them): (Andy,
	 * 2026-12-03) those who see them, as the trackers do ({@link CampChase#spots}), not knowing where they are unseen.
	 */
	private static void hunt(MinecraftServer server) {
		if (HUNTS.isEmpty() || server.getTickCount() % HUNT_EVERY != 0) {
			return;
		}
		long now = server.getTickCount();
		HUNTS.entrySet().removeIf(e -> e.getValue().until <= now);
		for (java.util.Map.Entry<java.util.UUID, Hunt> e : HUNTS.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || !Barbarians.prey(e.getValue().camp, player)) {
				continue;
			}
			if (Downed.isDowned(player)) {
				// (down, they're the camp's to bind and carry back, not to finish: TakenAlive. Up again, they're hunted again)
				continue;
			}
			for (Folk folk : player.level().getEntitiesOfClass(Folk.class, player.getBoundingBox().inflate(HUNT_RADIUS))) {
				if (folk.factionId() == e.getValue().camp && Barbarians.isRaider(folk) && folk.getTarget() == null && !CampNights.asleep(folk) && CampChase.spots(folk, player)) {
					folk.setTarget(player);
				}
			}
		}
	}

	/** (0.7.420) Set while the road's kit is made for someone who chose nothing but rags: nothing is given or put on. */
	private static boolean RAGS_ONLY;

	/** (0.7.498) A start's little purse: {@code worth} emeralds' worth in the coin of the place they woke in (silver in the wild). */
	private static ItemStack purse(ServerPlayer player, int worth) {
		return PurseContents.filled(Currencies.at(player.level(), player.blockPosition()), Money.worth(worth));
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (RAGS_ONLY) {
			return;
		}
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
	}

	/** Raises {@code player}'s reputation with {@code realm} to at least {@code rep}. */
	private static void atLeast(ServerPlayer player, Faction realm, int rep) {
		int now = Reputation.get(player, realm.id());
		if (now < rep) {
			Reputation.change(player, realm, rep - now);
		}
	}

	/** Lowers {@code player}'s reputation with {@code realm} to at most {@code rep}. */
	private static void atMost(ServerPlayer player, Faction realm, int rep) {
		int now = Reputation.get(player, realm.id());
		if (now > rep) {
			Reputation.change(player, realm, rep - now);
		}
	}

	/**
	 * Unmakes {@code player}'s heritage, class and story (not the roads they took: {@link RoadLocks#TOOK}), so the whole life
	 * story can be told again. From {@code /kingdom story reset} and (0.7.419) the Writ of Rebirth.
	 */
	public static void unmake(ServerPlayer p) {
		p.removeAttached(STORY);
		p.removeAttached(FAITH);
		p.removeAttached(ROAD);
		p.removeAttached(GENDER);
		p.removeAttached(CALLING);
		p.removeAttached(STRANDED);
		p.removeAttached(SKIPPED);
		p.removeAttached(GUIDED);
		p.removeAttached(NOBLE_OWED);
		p.removeAttached(RaisedPeoples.PEOPLE);
		StoryHomes.clear(p);
		StoryHard.clear(p);
		StoryKit.clear(p);
		LifeAims.clear(p);
		Flaws.clear(p);
		DEPARTED.remove(p.getUUID());
		ROAD_ASKED.remove(p.getUUID());
		LANDINGS.remove(p.getUUID());
		TIMELOST_PENDING.remove(p.getUUID());
		// (Tiv) the old life's start is free for someone else
		ServerLevel overworld = p.level().getServer().overworld();
		java.util.Map<String, Born> born = overworld.getAttachedOrElse(BORN, java.util.Map.of());
		if (born.containsKey(p.getUUID().toString())) {
			java.util.Map<String, Born> left = new java.util.HashMap<>(born);
			left.remove(p.getUUID().toString());
			overworld.setAttached(BORN, java.util.Map.copyOf(left));
		}
		Classes.clear(p);
		Heritage.clear(p);
		// (a life's mutations are forgotten with the rest: Hunter's Road, mutagens)
		Mutagens.clear(p);
		// (and the hunter's lodge, kept for that life only)
		p.removeAttached(HunterLodges.LODGE);
	}

	/**
	 * An op brought {@code p}'s old character back ({@link KeptLives}): whatever the new life's story was still doing for them
	 * (setting out on its road, landing at its start) is forgotten, as on leaving.
	 */
	static void lifeRestored(ServerPlayer p) {
		DEPARTED.remove(p.getUUID());
		ROAD_ASKED.remove(p.getUUID());
		LANDINGS.remove(p.getUUID());
		TIMELOST_PENDING.remove(p.getUUID());
	}

	/**
	 * (0.7.466) Whether {@code player} can be born again (their client shows the story screen). Called by Jaymo's Powers
	 * (reflection) before the Other World offers it.
	 */
	public static boolean canReincarnate(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Open.TYPE);
	}

	/**
	 * (0.7.466) Andy: "when respawning from heaven or leaving the aether you are given the option to start over, or
	 * reincarnate, giving you access to all the different starts you may have unlocked." Called by Jaymo's Powers
	 * (reflection) when one of the dead chooses to be born again (the Judge, the fortune teller, or the moment they are let
	 * go): as a Writ of Rebirth does, their heritage, class and story are unmade and the whole life story is told again,
	 * with every road they or their group have opened ({@link RoadLocks}). False if their client has no story screen.
	 */
	public static boolean reincarnate(ServerPlayer player) {
		if (!canReincarnate(player)) {
			return false;
		}
		unmake(player);
		// the first rebirth here: "You're back?! Who are you now?" typed on black before the story is asked again
		StoryIntro.reborn(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.story.reborn").withStyle(ChatFormatting.LIGHT_PURPLE));
		Classes.next(player);
		return true;
	}

	/**
	 * (0.7.583) Whether {@code player} is still making their character: the story, MCA's creator, the heritage or the class
	 * still to choose, or still held in stasis. Called by Jaymo's Powers (reflection) to keep a new life's screen black.
	 */
	public static boolean making(ServerPlayer player) {
		return StoryStasis.owed(player) || StoryStasis.holding(player) || Classes.unmade(player);
	}

	/**
	 * (0.7.573) Andy, on the third death: "you should get reprompted completely, like with a new character creator, new
	 * quests skills, etc. EVERYTHING resets." Jaymo's Powers has already wiped the old life's progress (skills, quests,
	 * reputation, tiers...); here MCA's creator is owed anew (a new look and name, single again) and the whole life story is
	 * told again, as {@link #reincarnate} does. False if their client has no story screen.
	 */
	public static boolean reincarnateAnew(ServerPlayer player) {
		if (!canReincarnate(player)) {
			return false;
		}
		// the old life's face, offered to keep as a doppelganger and marked for those who knew it, before anything is unmade
		Doppelgangers.lifeEnds(player);
		// what they did is a tale from now on, with no name to it
		PastLives.lifeOver(player);
		Skills.refresh(player);
		// the old life's companions live on, lost (docs/Pawn-Plan.md H3); before MCA forgets who they followed
		Masterless.forsaken(player);
		// their next of kin, asked of MCA's family tree before it forgets them (the bank pays out to them)
		java.util.UUID heir = McaCompat.heir(player);
		// Tiv: "EVERYTHING should be reset on a reincarnate". MCA's villagers forget the player (hearts, memories,
		// relationships), the player leaves their party, and no captain remembers having met them. This runs before
		// MCA's creator opens, so the reset can't wipe the new character being made in it.
		if (McaCompat.LOADED) {
			McaBridge.forgetPlayer(player);
		}
		Parties.reborn(player);
		Tales.reborn(player);
		// (the written start the last life woke in stays standing in the world; it's no longer theirs)
		player.removeAttached(WrittenStarts.PLACED);
		QuestPast.reborn(player);
		Overheard.reborn(player);
		Banks.reborn(player, heir);
		Captains.forgetPlayer(player.level().getServer(), player);
		// our own villagers and folk forget them too: whatever they remembered, suspected or swore against the old life
		Recollections.bornAnew(player);
		// and their map: the old life's markers and the land it explored go (once the new life is counted, so it has its own id)
		LifeMarks.lifeChanged(player);
		// and their animals: tamed beasts go wild, their horses are no one's and trust them no more
		ForgottenLives.bornAnew(player);
		McaCompat.newDestiny(player);
		// (Andy's nanite picks B2, Q8) one the Swarm woke in: it's open to this life too, and it starts from their stack's look
		Swarms.newLife(player);
		// a brand-new character: Kitchen's first-wake grace from the cold and heat is theirs again
		KitchenCompat.newCharacter(player);
		return reincarnate(player);
	}

	/** {@code /kingdom story reset <players>} (ops): unmakes their heritage, class and story, and asks for their story again. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("story").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("reset").then(Commands.argument("players", EntityArgument.players()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					unmake(p);
					ask(p, true);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.story.reset", count), true);
				return n;
			})));
	}
}
