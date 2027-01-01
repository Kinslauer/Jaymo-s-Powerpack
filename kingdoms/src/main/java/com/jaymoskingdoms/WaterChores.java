package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Water in the townsfolk's days (Andy's note on the water picks, 2026-12-04: "villagers should be seen drinking eating and
 * gathering water in all these ways as well"; his pick w1, all of it). Each is an errand of a leg or two, walked and done
 * where it can be seen ({@link Errand}):
 * <ul>
 * <li><b>Carrying water</b>: each morning one or two of a town's folk ({@link #CARRIERS}) take a bucket to the well, fill it
 * and carry it to a house, where it goes into the cauldron or the rain barrel by its bed.</li>
 * <li><b>Dew cloths</b>: of an evening one or two households lay a dew cloth (Kitchen's) on open ground by the house; at
 * dawn they wring it out, drink, and take it in.</li>
 * <li><b>Snowmelt</b> ({@link #meltSnow}): in snowy country a thirsty one scoops snow and melts it over a fire.</li>
 * <li><b>Plants</b> ({@link #plant}): in the jungle a thirsty one cuts a vine, bamboo or a big dripleaf for a drink.</li>
 * <li><b>Drinking</b>: a realm's folk drink at their rain barrel and the well ({@link Routines}' thirst); a village's folk,
 * whom Routines doesn't keep, go for a drink at theirs a few times a day here.</li>
 * <li><b>Camps and travellers</b>: a camp's band sends one of theirs to fill a skin at the nearest water and boil it at
 * the camp's fire; a traveller camped on a town's outskirts ({@link Visitors}) does the same at theirs.</li>
 * </ul>
 * Townsfolk don't take parasites (Andy's pick w2: "they know better"): they drink from the well, a barrel, or water that
 * isn't foul, but one parched enough ({@link Needs#GRUMBLE}) will drink from foul water all the same ("sometimes we get
 * desperate"), and doesn't like it ({@link Routines}).
 */
public final class WaterChores {
	/** How often towns and camps are looked at for a chore to start (ticks); errands are stepped this often (ticks). */
	static final int EVERY = 100, STEP = 10;
	/** A town or camp is only looked at with a player this near it (blocks). */
	static final double WATCHED = 96.0;
	/** Folk round a seat this far are its own (blocks). */
	static final double FOLK = 96.0;
	/** Mornings, evenings and night, by the time of day. */
	static final long MORNING_TO = 2000L, EVENING_FROM = 9000L, NIGHT = 12000L, DAY_FROM = 1000L;
	/** Water carriers a morning: one, two once a town has this many folk. */
	static final int CARRIERS = 2, TWO_CARRIERS_FROM = 8;
	/** Dew cloths laid a night, at most. */
	static final int CLOTHS = 2;
	/** The chance each look that a chore due is taken up. */
	static final float START = 0.35F;
	/** A village's folk drink this often at most (ticks), and the chance each look that one due goes. */
	static final long VILLAGE_DRINK_TICKS = 5000L;
	static final float VILLAGE_DRINK = 0.04F;
	/** Arrived this close to a leg's spot (blocks); a leg not reached in this long is given up (ticks). */
	static final double ARRIVE = 2.3;
	static final int LEG_TICKS = 900;
	/** Their pace. */
	static final float WALK = 0.55F;
	static final double MOB_WALK = 0.9;
	/** How long each step takes once there (ticks). */
	static final int FILL = 40, POUR = 30, DRINK = 40, SCOOP = 30, MELT = 100, LAY = 30, WRING = 40, BOIL = 120;
	/** Found this far: a house's cauldron or barrel from its bed, a cloth's ground from a bed, snow, a fire, plants (blocks). */
	static final int HOUSE_REACH = 6, CLOTH_REACH = 6, SNOW_REACH = 12, FIRE_REACH = 16, PLANT_REACH = 12;
	/** A camp or a traveller fetches water from this far at most (blocks), one run per camp this often (ticks). */
	static final int CAMP_WATER = 40, TRAVELLER_WATER = 32;
	static final long CAMP_RUN_TICKS = 6000L;
	/** A snowmelt is taken over a plain drink this often, where there's snow. */
	static final float MELT_SHARE = 0.5F;
	/** Lines each chore's callouts have. */
	static final int LINES = 3;

	private static final Identifier DEW_CLOTH = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "dew_cloth");
	private static final Identifier WATERSKIN = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "waterskin_leather");

	/** On the overworld: each dew cloth townsfolk laid (its {@link BlockPos#asLong}) and the town that laid it. Saved, so none is left out. */
	static final AttachmentType<Map<String, Integer>> DEW_CLOTHS = AttachmentRegistry.create(JaymosKingdoms.id("town_dew_cloths"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** What's done at a leg's end. */
	enum Step {
		FILL_BUCKET, POUR, DRINK, SCOOP_SNOW, MELT, LAY_CLOTH, WRING, FILL_SKIN, BOIL
	}

	/** Walk to {@code to}, then do {@code step} at {@code at} for {@code stay} ticks. */
	record Leg(BlockPos to, BlockPos at, Step step, int stay) {
	}

	/** One errand: who, its legs, how far through, what's in their hand for it. */
	static final class Errand {
		final Mob who;
		final String kind;
		final List<Leg> legs;
		int leg;
		long legFrom, arrived = -1L;
		@Nullable EquipmentSlot slot;
		/** (Courses, g5) How long this leg has to get there (ticks), from the distance. */
		int legTravel = LEG_TICKS;
		/** (Andy's pick b2) Stopped by something (a blow, a fright, a foe), not done: kept to go back to. */
		boolean cut;
		/** (Andy's pick n6) A child's half bucket: half as much poured. */
		boolean half;

		Errand(Mob who, String kind, List<Leg> legs, long now) {
			this.who = who;
			this.kind = kind;
			this.legs = legs;
			this.legFrom = now;
		}

		Leg current() {
			return this.legs.get(this.leg);
		}
	}

	private static final Map<UUID, Errand> ERRANDS = new HashMap<>();
	/** (b2) Errands broken off, and when: gone back to within {@link Routines#CUT_KEEP}. */
	private record Cut(Errand errand, long at) {
	}

	private static final Map<UUID, Cut> CUT = new HashMap<>();
	/** Town → the day and how many carried water that morning; laid dew cloths that evening. */
	private static final Map<Integer, long[]> CARRIED = new HashMap<>(), LAID = new HashMap<>();
	/** A village's folk → when they last went for a drink. Camp → its last water run. Travellers who've fetched theirs, by day. */
	private static final Map<UUID, Long> DRANK = new HashMap<>();
	private static final Map<Integer, Long> CAMP_RUN = new HashMap<>();
	private static final Map<UUID, Long> TRAVELLED = new HashMap<>();
	/** Cloths being seen to just now (so two don't go to one). */
	private static final Set<Long> CLAIMED = new HashSet<>();

	private WaterChores() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WaterChores::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ERRANDS.clear();
			CUT.clear();
			CARRIED.clear();
			LAID.clear();
			DRANK.clear();
			CAMP_RUN.clear();
			TRAVELLED.clear();
			CLAIMED.clear();
		});
	}

	/** {@code e} is about a water errand (everything else leaves them to it: {@link Routines#idle}, {@link Comrades#busy}). */
	public static boolean busy(net.minecraft.world.entity.Entity e) {
		return ERRANDS.containsKey(e.getUUID());
	}

	/** {@link NpcTasks}: the water errand {@code e} is about ({@code npc_task.jaymoskingdoms.water.<kind>}), or null. */
	public static @Nullable String doing(net.minecraft.world.entity.Entity e) {
		Errand errand = ERRANDS.get(e.getUUID());
		return errand == null ? null : errand.kind;
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % STEP == 0 && !ERRANDS.isEmpty()) {
			for (Errand e : new ArrayList<>(ERRANDS.values())) {
				if (!step(level, e, now)) {
					if (e.cut) {
						// ((b2) stopped, not done: kept a while to go back to, what's in their hand still in it)
						ERRANDS.remove(e.who.getUUID());
						CUT.put(e.who.getUUID(), new Cut(e, now));
					} else {
						end(level, e);
					}
				}
			}
		}
		if (now % STEP == 0 && !CUT.isEmpty()) {
			resume(level, now);
		}
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		long day = Deeds.today(server);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Loaded.made(level, f.seat()) || !level.isPositionEntityTicking(f.seat())
				|| !watched(level, f.seat())) {
				continue;
			}
			town(level, f, t, day, now);
		}
		camps(level, t, now);
	}

	private static boolean watched(ServerLevel level, BlockPos at) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(at, WATCHED)) {
				return true;
			}
		}
		return false;
	}

	/** A town's chores for the hour: water carried of a morning, dew cloths laid of an evening and wrung at dawn, drinks. */
	private static void town(ServerLevel level, Faction f, long t, long day, long now) {
		RandomSource random = level.getRandom();
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(FOLK),
			v -> v.isAlive() && !v.isBaby() && !busy(v) && !Routines.busy(v) && Routines.free(v, t) && !Downed.isDowned(v) && !Captives.bound(v));
		if (folk.isEmpty()) {
			return;
		}
		if (t < MORNING_TO) {
			long[] carried = CARRIED.computeIfAbsent(f.id(), k -> new long[] {-1L, 0L});
			if (carried[0] != day) {
				carried[0] = day;
				carried[1] = 0L;
			}
			int most = folk.size() >= TWO_CARRIERS_FROM ? CARRIERS : 1;
			if (carried[1] < most && random.nextFloat() < START && carry(level, f, folk, random, now)) {
				carried[1]++;
			}
			wringCloths(level, f, folk, now);
		} else if (t >= EVENING_FROM && t < NIGHT) {
			long[] laid = LAID.computeIfAbsent(f.id(), k -> new long[] {-1L, 0L});
			if (laid[0] != day) {
				laid[0] = day;
				laid[1] = 0L;
			}
			if (laid[1] < CLOTHS && random.nextFloat() < START && layCloth(level, f, folk, random, now)) {
				laid[1]++;
			}
		}
		if (f.type() == FactionType.VILLAGE && t >= DAY_FROM && t < NIGHT) {
			villageDrinks(level, f, folk, random, now);
		}
	}

	// ---- carrying water ---------------------------------------------------------------------------------------------

	/** One of {@code folk} takes a bucket to the well and carries it to a house. False if there's no well or no house. */
	private static boolean carry(ServerLevel level, Faction f, List<Villager> folk, RandomSource random, long now) {
		Villager carrier = folk.get(random.nextInt(folk.size()));
		Works.Built well = Wells.nearest(level, f, carrier.blockPosition(), true);
		BlockPos water = well == null ? null : Wells.water(level, well);
		if (water == null) {
			return false;
		}
		// (to a house: the cauldron or the barrel by someone's bed, else their door)
		List<BlockPos> homes = new ArrayList<>();
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(FOLK), Villager::isAlive)) {
			McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(GlobalPos::pos).ifPresent(homes::add);
		}
		if (homes.isEmpty()) {
			return false;
		}
		BlockPos home = homes.get(random.nextInt(homes.size()));
		BlockPos vessel = vessel(level, home);
		BlockPos to = vessel != null ? vessel : home;
		start(level, carrier, "carry", List.of(new Leg(Construction.standable(level, water.above(), 2), water, Step.FILL_BUCKET, FILL),
			new Leg(Construction.standable(level, to.above(), 2), to, Step.POUR, POUR)), Items.BUCKET, now);
		say(level, carrier, "carry");
		return true;
	}

	/**
	 * (Andy's pick e1) {@code v}'s own water fetched home: a bucket filled at the well (else the nearest open water) and poured
	 * into the cauldron or rain barrel by their bed, else the rain barrel kept outside their house ({@link RainBarrels#outside},
	 * set there if they've none, so it fills in the rain between fetches). False with no water near or no home.
	 */
	static boolean fetchHome(ServerLevel level, Faction f, Villager v, long now) {
		return fetchHome(level, f, v, now, false);
	}

	/** {@link #fetchHome}; (Andy's pick n6) {@code half}: a child's half bucket. */
	static boolean fetchHome(ServerLevel level, Faction f, Villager v, long now, boolean half) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension() || busy(v)) {
			return false;
		}
		Works.Built well = Wells.nearest(level, f, v.blockPosition(), true);
		BlockPos water = well == null ? null : Wells.water(level, well);
		if (water == null) {
			water = openWater(level, v.blockPosition(), 32);
		}
		if (water == null) {
			return false;
		}
		BlockPos vessel = vessel(level, home.pos());
		if (vessel == null) {
			vessel = RainBarrels.outside(level, home.pos());
		}
		BlockPos to = vessel != null ? vessel : home.pos();
		start(level, v, "carry", List.of(new Leg(Construction.standable(level, water.above(), 2), water, Step.FILL_BUCKET, FILL),
			new Leg(Construction.standable(level, to.above(), 2), to, Step.POUR, POUR)), Items.BUCKET, now);
		ERRANDS.get(v.getUUID()).half = half;
		say(level, v, "carry");
		return true;
	}

	/** A cauldron (empty or not yet full) or a rain barrel near {@code home}'s bed, or null. */
	private static @Nullable BlockPos vessel(ServerLevel level, BlockPos home) {
		if (!Loaded.made(level, home.offset(-HOUSE_REACH, 0, -HOUSE_REACH), home.offset(HOUSE_REACH, 0, HOUSE_REACH))) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(home.offset(-HOUSE_REACH, -2, -HOUSE_REACH), home.offset(HOUSE_REACH, 2, HOUSE_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.CAULDRON) || s.is(Blocks.WATER_CAULDRON) && s.getValue(LayeredCauldronBlock.LEVEL) < LayeredCauldronBlock.MAX_FILL_LEVEL
				|| WaterAsks.isBarrel(s)) {
				return p.immutable();
			}
		}
		return null;
	}

	// ---- dew cloths --------------------------------------------------------------------------------------------------

	private static @Nullable Block dewCloth() {
		return BuiltInRegistries.BLOCK.getOptional(DEW_CLOTH).orElse(null);
	}

	/** One of {@code folk} lays a dew cloth on open ground by their house. */
	private static boolean layCloth(ServerLevel level, Faction f, List<Villager> folk, RandomSource random, long now) {
		if (dewCloth() == null) {
			return false;
		}
		Villager v = folk.get(random.nextInt(folk.size()));
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return false;
		}
		BlockPos spot = clothSpot(level, home.pos(), random);
		if (spot == null) {
			return false;
		}
		start(level, v, "dew_lay", List.of(new Leg(Construction.standable(level, spot, 2), spot, Step.LAY_CLOTH, LAY)), Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), now);
		return true;
	}

	/** Open ground by {@code home}: grass, dirt or sand, the sky over it, nothing on it. */
	private static @Nullable BlockPos clothSpot(ServerLevel level, BlockPos home, RandomSource random) {
		for (int i = 0; i < 16; i++) {
			BlockPos column = home.offset(random.nextInt(CLOTH_REACH * 2 + 1) - CLOTH_REACH, 0, random.nextInt(CLOTH_REACH * 2 + 1) - CLOTH_REACH);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
			BlockState ground = level.getBlockState(top.below());
			if (Math.abs(top.getY() - home.getY()) <= 3 && level.getBlockState(top).isAir() && level.canSeeSky(top)
				&& (ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND)) && !ground.is(Blocks.DIRT_PATH) && !ground.is(Blocks.FARMLAND)) {
				return top;
			}
		}
		return null;
	}

	/** At dawn, the town's cloths are wrung out and taken in, each by whoever's nearest and free. */
	private static void wringCloths(ServerLevel level, Faction f, List<Villager> folk, long now) {
		Map<String, Integer> cloths = level.getServer().overworld().getAttached(DEW_CLOTHS);
		if (cloths == null) {
			return;
		}
		List<Villager> free = new ArrayList<>(folk);
		for (Map.Entry<String, Integer> e : cloths.entrySet()) {
			if (e.getValue() != f.id()) {
				continue;
			}
			long key = Long.parseLong(e.getKey());
			if (CLAIMED.contains(key) || free.isEmpty()) {
				continue;
			}
			BlockPos cloth = BlockPos.of(key);
			Villager best = null;
			double bestD = Double.MAX_VALUE;
			for (Villager v : free) {
				double d = v.blockPosition().distSqr(cloth);
				if (d < bestD) {
					best = v;
					bestD = d;
				}
			}
			free.remove(best);
			CLAIMED.add(key);
			start(level, best, "dew_wring", List.of(new Leg(Construction.standable(level, cloth, 2), cloth, Step.WRING, WRING)), null, now);
		}
	}

	private static void keepCloth(ServerLevel level, BlockPos pos, int faction, boolean keep) {
		Map<String, Integer> cloths = new HashMap<>(level.getServer().overworld().getAttachedOrElse(DEW_CLOTHS, Map.of()));
		if (keep) {
			cloths.put(Long.toString(pos.asLong()), faction);
		} else {
			cloths.remove(Long.toString(pos.asLong()));
		}
		if (cloths.isEmpty()) {
			level.getServer().overworld().removeAttached(DEW_CLOTHS);
		} else {
			level.getServer().overworld().setAttached(DEW_CLOTHS, cloths);
		}
	}

	// ---- drinking ----------------------------------------------------------------------------------------------------

	/** A village's folk (whom Routines doesn't keep) go for a drink at their barrel or the well, a few times a day. */
	private static void villageDrinks(ServerLevel level, Faction f, List<Villager> folk, RandomSource random, long now) {
		for (Villager v : folk) {
			Long last = DRANK.get(v.getUUID());
			if (last != null && now - last < VILLAGE_DRINK_TICKS || random.nextFloat() >= VILLAGE_DRINK) {
				continue;
			}
			DRANK.put(v.getUUID(), now);
			if (meltSnow(level, v, now)) {
				continue;
			}
			BlockPos at = WaterAsks.barrel(level, v);
			if (at == null) {
				Works.Built well = Wells.nearest(level, f, v.blockPosition(), true);
				at = well == null ? null : Wells.water(level, well);
			}
			if (at == null) {
				at = plant(level, v);
			}
			if (at != null) {
				start(level, v, "drink", List.of(new Leg(Construction.standable(level, at.above(), 2), at, Step.DRINK, DRINK)), null, now);
			}
		}
	}

	/**
	 * In snowy country, now and then ({@link #MELT_SHARE}) a thirsty {@code v} scoops snow and melts it over a fire near
	 * (a campfire, a furnace, a smoker): an errand begun. False if there's no snow or no fire, or it isn't the time.
	 */
	static boolean meltSnow(ServerLevel level, Villager v, long now) {
		if (level.getRandom().nextFloat() >= MELT_SHARE || !snowy(level, v.blockPosition())) {
			return false;
		}
		BlockPos snow = near(level, v.blockPosition(), SNOW_REACH, s -> s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW));
		if (snow == null) {
			return false;
		}
		BlockPos fire = near(level, v.blockPosition(), FIRE_REACH, s -> s.is(BlockTags.CAMPFIRES) && s.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)
			|| (s.is(Blocks.FURNACE) || s.is(Blocks.SMOKER)) && s.getValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT));
		if (fire == null) {
			return false;
		}
		start(level, v, "snowmelt", List.of(new Leg(Construction.standable(level, snow.above(), 2), snow, Step.SCOOP_SNOW, SCOOP),
			new Leg(Construction.standable(level, fire.above(), 2), fire, Step.MELT, MELT)), Items.BOWL, now);
		return true;
	}

	/** Snow lies round {@code at}: a quick look at the ground in a few places before any closer search. */
	private static boolean snowy(ServerLevel level, BlockPos at) {
		for (int dx = -SNOW_REACH; dx <= SNOW_REACH; dx += SNOW_REACH / 2) {
			for (int dz = -SNOW_REACH; dz <= SNOW_REACH; dz += SNOW_REACH / 2) {
				BlockPos column = at.offset(dx, 0, dz);
				if (!Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
				BlockState under = level.getBlockState(top.below());
				if (level.getBlockState(top).is(Blocks.SNOW) || under.is(Blocks.SNOW) || under.is(Blocks.SNOW_BLOCK)) {
					return true;
				}
			}
		}
		return false;
	}

	/** In the jungle: a vine, bamboo or big dripleaf near {@code v} to cut for a drink, or null (or not jungle). */
	static @Nullable BlockPos plant(ServerLevel level, Villager v) {
		if (!level.getBiome(v.blockPosition()).is(BiomeTags.IS_JUNGLE)) {
			return null;
		}
		return near(level, v.blockPosition(), PLANT_REACH, WaterChores::juicy);
	}

	/** A plant that gives a drink when cut: a vine, bamboo, a big dripleaf. */
	static boolean juicy(BlockState s) {
		return s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM);
	}

	/** The nearest block within {@code reach} of {@code at} (a few up and down) that {@code which} takes, or null. */
	private static @Nullable BlockPos near(ServerLevel level, BlockPos at, int reach, java.util.function.Predicate<BlockState> which) {
		if (!Loaded.made(level, at.offset(-reach, 0, -reach), at.offset(reach, 0, reach))) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -3, -reach), at.offset(reach, 4, reach))) {
			if (which.test(level.getBlockState(p))) {
				double d = p.distSqr(at);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	// ---- camps and travellers ---------------------------------------------------------------------------------------

	/** By day, now and then, one of a camp's band fills a skin at the nearest water and boils it at the camp's fire. */
	private static void camps(ServerLevel level, long t, long now) {
		if (t < DAY_FROM || t >= EVENING_FROM) {
			return;
		}
		RandomSource random = level.getRandom();
		for (Map.Entry<String, Camps.CampData> e : Camps.all(level.getServer()).entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			BlockPos center = e.getValue().center();
			Long last = CAMP_RUN.get(id);
			if (last != null && now - last < CAMP_RUN_TICKS || !Loaded.made(level, center) || !watched(level, center) || random.nextFloat() >= START) {
				continue;
			}
			CAMP_RUN.put(id, now);
			BlockPos fire = Firesides.findFire(level, center);
			if (fire == null) {
				continue;
			}
			String side = "f:" + id;
			List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(32.0), m -> campFree(m, side));
			if (band.isEmpty()) {
				continue;
			}
			BlockPos water = openWater(level, fire, CAMP_WATER);
			if (water == null) {
				continue;
			}
			Mob m = band.get(random.nextInt(band.size()));
			start(level, m, "boil", List.of(new Leg(Construction.standable(level, water.above(), 2), water, Step.FILL_SKIN, FILL),
				new Leg(Construction.standable(level, fire.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random)), 1), fire, Step.BOIL, BOIL)),
				skin(), now);
		}
	}

	/** One of a camp's band ({@code side}) free for the water: up, unbound, not fighting, sitting or wanted elsewhere. */
	private static boolean campFree(Mob m, String side) {
		return m.isAlive() && !m.isBaby() && !Downed.isDowned(m) && !Captives.bound(m) && Temperaments.humanoid(m) && side.equals(Comrades.side(m))
			&& Comrades.target(m) == null && m.getTarget() == null && !Comrades.busy(m) && !m.isSleeping() && !m.isNoAi() && !m.isPassenger()
			&& !Firesides.sitting(m) && !CampSuppers.eating(m) && !CaptorRounds.busy(m) && !CampNights.claimed(m) && !HuntingParties.out(m) && !CampPosts.away(m);
	}

	/**
	 * ({@link Visitors}) A traveller just camped at {@code fire} on a town's outskirts fetches water first, once a day: fills a
	 * skin at the nearest water and boils it at the fire. True while that's going on (they sit when it's done).
	 */
	static boolean traveller(ServerLevel level, Villager v, BlockPos fire) {
		if (busy(v)) {
			return true;
		}
		long day = Deeds.today(level.getServer());
		Long done = TRAVELLED.get(v.getUUID());
		if (done != null && done == day || v.isBaby()) {
			return false;
		}
		TRAVELLED.put(v.getUUID(), day);
		BlockPos water = openWater(level, fire, TRAVELLER_WATER);
		if (water == null) {
			return false;
		}
		long now = level.getGameTime();
		start(level, v, "boil", List.of(new Leg(Construction.standable(level, water.above(), 2), water, Step.FILL_SKIN, FILL),
			new Leg(Construction.standable(level, fire.relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom())), 1), fire, Step.BOIL, BOIL)),
			skin(), now);
		return true;
	}

	/** The nearest open water on the surface within {@code far} of {@code at}, or null. */
	private static @Nullable BlockPos openWater(ServerLevel level, BlockPos at, int far) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -far; dx <= far; dx += 2) {
			for (int dz = -far; dz <= far; dz += 2) {
				int x = at.getX() + dx, z = at.getZ() + dz;
				if (!Loaded.made(level, p.set(x, at.getY(), z))) {
					continue;
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
				if (Math.abs(y - at.getY()) > 8 || !level.getFluidState(p.set(x, y, z)).is(FluidTags.WATER)) {
					continue;
				}
				double d = (double)dx * dx + (double)dz * dz;
				if (d < bestD) {
					best = new BlockPos(x, y, z);
					bestD = d;
				}
			}
		}
		return best;
	}

	private static Item skin() {
		return BuiltInRegistries.ITEM.getOptional(WATERSKIN).orElse(Items.BUCKET);
	}

	// ---- errands ----------------------------------------------------------------------------------------------------

	private static void start(ServerLevel level, Mob who, String kind, List<Leg> legs, @Nullable Item prop, long now) {
		Errand e = new Errand(who, kind, legs, now);
		e.legTravel = Math.max(LEG_TICKS, Courses.travel(who, legs.getFirst().to()));
		Courses.fresh(who);
		ERRANDS.put(who.getUUID(), e);
		if (prop != null) {
			hold(e, prop);
		}
		walk(who, legs.getFirst().to());
	}

	/**
	 * (b2) Errands stopped a moment ago, gone back to once whoever was stopped is free again: "now, where was I...". One kept
	 * past {@link Routines#CUT_KEEP} is let go.
	 */
	private static void resume(ServerLevel level, long now) {
		for (Cut c : new ArrayList<>(CUT.values())) {
			Errand e = c.errand();
			Mob who = e.who;
			if (!who.isAlive() || who.isRemoved() || now - c.at() > Routines.CUT_KEEP) {
				CUT.remove(who.getUUID());
				end(level, e);
				continue;
			}
			if (who instanceof Villager v && (!Routines.idle(v) || Downed.isDowned(v) || Captives.bound(v) || v.isSleeping() || Routines.busy(v)
				|| Meals.eating(v) || Comrades.target(v) != null) || who.getTarget() != null || who.hurtTime > 0) {
				continue;
			}
			CUT.remove(who.getUUID());
			e.cut = false;
			e.arrived = -1L;
			e.legFrom = now;
			e.legTravel = Math.max(LEG_TICKS, Courses.travel(who, e.current().to()));
			for (int i = e.leg; i < e.legs.size(); i++) {
				if (e.legs.get(i).step() == Step.WRING) {
					CLAIMED.add(e.legs.get(i).at().asLong());
				}
			}
			ERRANDS.put(who.getUUID(), e);
			Courses.fresh(who);
			Chats.emote(level, who, Chats.Emote.LOOK_AROUND);
			Speech.say(level, who, Component.translatable("errand.jaymoskingdoms.resume." + level.getRandom().nextInt(Routines.LINES)), Speech.WHITE,
				Routines.SPEECH_RANGE);
			walk(who, e.current().to());
		}
	}

	/** One step of an errand; false once it's over (done, or given up, or (b2) stopped: {@link Errand#cut}). */
	private static boolean step(ServerLevel level, Errand e, long now) {
		Mob who = e.who;
		if (!who.isAlive() || who.isRemoved() || who.level() != level || Downed.isDowned(who) || Captives.bound(who)) {
			return false;
		}
		if (who.getTarget() != null || who.hurtTime > 0 || who.isSleeping() || who instanceof Villager v && (McaCompat.panicking(v) || Frights.afraid(v.getUUID()))) {
			// ((b2) a foe, a blow, a fright: put off, not given up; a sleep ends it)
			e.cut = !who.isSleeping();
			return false;
		}
		Leg leg = e.current();
		if (e.arrived < 0) {
			// ((g1) there, or as near as a path gets and in sight of what they're about: Courses)
			if (!Courses.there(who, leg.to(), leg.at(), ARRIVE)
				&& who.position().distanceToSqr(Vec3.atCenterOf(leg.at())) > (ARRIVE + 1) * (ARRIVE + 1)) {
				if (now - e.legFrom > e.legTravel) {
					return false;
				}
				if (Courses.noWay(who, leg.to(), leg.at(), ARRIVE)) {
					// ((g2) no way to it: a scratch of the head and a word on it)
					Courses.gaveUp(level, who, "water");
					return false;
				}
				if (who instanceof Villager) {
					// ((g4) kept on course)
					Courses.keep(who, leg.to(), WALK, 1);
				} else {
					walk(who, leg.to());
				}
				return true;
			}
			e.arrived = now;
			who.getNavigation().stop();
			if (!arrive(level, e, leg)) {
				return false;
			}
		}
		who.getLookControl().setLookAt(Vec3.atCenterOf(leg.at()));
		doing(level, e, leg, now);
		if (now - e.arrived < leg.stay()) {
			return true;
		}
		if (!finish(level, e, leg)) {
			return false;
		}
		e.leg++;
		if (e.leg >= e.legs.size()) {
			return false;
		}
		e.legFrom = now;
		e.arrived = -1L;
		e.legTravel = Math.max(LEG_TICKS, Courses.travel(who, e.current().to()));
		Courses.fresh(who);
		walk(who, e.current().to());
		return true;
	}

	private static void end(ServerLevel level, Errand e) {
		ERRANDS.remove(e.who.getUUID());
		for (Leg leg : e.legs) {
			if (leg.step() == Step.WRING) {
				CLAIMED.remove(leg.at().asLong());
			}
		}
		drop(e);
	}

	private static void walk(Mob who, BlockPos to) {
		if (who instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
		} else if (who.getNavigation().isDone()) {
			who.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, MOB_WALK);
		}
	}

	/** {@code item} in their hand for the errand: an empty hand (or one with our own thing in it) only. */
	private static void hold(Errand e, Item item) {
		Mob who = e.who;
		EquipmentSlot slot = e.slot;
		if (slot == null) {
			if (who.getMainHandItem().isEmpty()) {
				slot = EquipmentSlot.MAINHAND;
			} else if (who.getOffhandItem().isEmpty()) {
				slot = EquipmentSlot.OFFHAND;
			} else {
				return;
			}
		}
		ItemStack there = who.getItemBySlot(slot);
		if (!there.isEmpty() && !WorkScenes.isMarked(there)) {
			return;
		}
		who.setItemSlot(slot, WorkScenes.marked(item));
		who.setDropChance(slot, 0.0F);
		e.slot = slot;
	}

	/** What was put in their hand is taken back. */
	private static void drop(Errand e) {
		if (e.slot != null && WorkScenes.isMarked(e.who.getItemBySlot(e.slot))) {
			e.who.setItemSlot(e.slot, ItemStack.EMPTY);
		}
		e.slot = null;
	}

	private static void swing(Errand e) {
		e.who.swing(e.slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	/** There: what's begun. False if there's nothing to do it with any more (the cloth's gone, the well's dry). */
	private static boolean arrive(ServerLevel level, Errand e, Leg leg) {
		BlockPos at = leg.at();
		BlockState state = level.getBlockState(at);
		switch (leg.step()) {
			case FILL_BUCKET, FILL_SKIN -> {
				if (!level.getFluidState(at).is(FluidTags.WATER)) {
					return false;
				}
				swing(e);
				level.playSound(null, at, leg.step() == Step.FILL_BUCKET ? SoundEvents.BUCKET_FILL : SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6F, 1.0F);
				level.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.0);
			}
			case DRINK -> {
				if (!level.getFluidState(at).is(FluidTags.WATER) && !(WaterAsks.isBarrel(state) && WaterAsks.fill(state) > 0) && !juicy(state)) {
					return false;
				}
				swing(e);
				if (juicy(state)) {
					// (cut, and drunk from the cut)
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.0);
					level.playSound(null, at, SoundEvents.GRASS_BREAK, SoundSource.NEUTRAL, 0.6F, 1.2F);
				}
			}
			case SCOOP_SNOW -> {
				if (!state.is(Blocks.SNOW) && !state.is(Blocks.SNOW_BLOCK) && !state.is(Blocks.POWDER_SNOW)) {
					return false;
				}
				swing(e);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 10, 0.3, 0.1, 0.3, 0.0);
				level.playSound(null, at, SoundEvents.SNOW_BREAK, SoundSource.BLOCKS, 0.7F, 1.0F);
				if (state.is(Blocks.SNOW)) {
					int layers = state.getValue(SnowLayerBlock.LAYERS);
					level.setBlockAndUpdate(at, layers > 1 ? state.setValue(SnowLayerBlock.LAYERS, layers - 1) : Blocks.AIR.defaultBlockState());
				}
			}
			case POUR, MELT, BOIL -> swing(e);
			case LAY_CLOTH -> {
				Block cloth = dewCloth();
				if (cloth == null || !state.isAir() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
					return false;
				}
				swing(e);
				level.setBlockAndUpdate(at, cloth.defaultBlockState());
				level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.7F, 1.0F);
				Faction f = Factions.around(level.getServer(), level, at, Wells.TOWN);
				keepCloth(level, at, f == null ? -1 : f.id(), true);
				drop(e);
			}
			case WRING -> {
				if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(DEW_CLOTH)) {
					keepCloth(level, at, -1, false);
					return false;
				}
				swing(e);
			}
		}
		return true;
	}

	/** While there: the work shown. */
	private static void doing(ServerLevel level, Errand e, Leg leg, long now) {
		RandomSource random = level.getRandom();
		BlockPos at = leg.at();
		switch (leg.step()) {
			case MELT, BOIL -> {
				// (held out over the fire: steam, the water coming to the boil)
				if (random.nextBoolean()) {
					level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 1, 0.1, 0.05, 0.1, 0.01);
				}
				if (leg.step() == Step.BOIL && now - e.arrived > leg.stay() / 2) {
					level.sendParticles(ParticleTypes.BUBBLE_POP, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 3, 0.15, 0.05, 0.15, 0.0);
					if (random.nextInt(3) == 0) {
						level.playSound(null, at, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.NEUTRAL, 0.5F, 1.0F);
					}
				}
				if (random.nextInt(4) == 0) {
					swing(e);
				}
			}
			case WRING -> {
				if (random.nextBoolean()) {
					swing(e);
					level.sendParticles(ParticleTypes.DRIPPING_WATER, e.who.getX(), e.who.getY() + 1.2, e.who.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
				}
			}
			case DRINK -> {
				if (random.nextInt(3) == 0) {
					level.playSound(null, e.who.getX(), e.who.getY(), e.who.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
				}
			}
			default -> {
			}
		}
	}

	/** Done there: what changed. False if the errand ends here. */
	private static boolean finish(ServerLevel level, Errand e, Leg leg) {
		BlockPos at = leg.at();
		BlockState state = level.getBlockState(at);
		switch (leg.step()) {
			case FILL_BUCKET -> hold(e, Items.WATER_BUCKET);
			case FILL_SKIN -> {
			}
			case POUR -> {
				level.playSound(null, at, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.6F, 1.0F);
				level.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 10, 0.3, 0.1, 0.3, 0.0);
				if (state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON)) {
					// (a child's half bucket: a third of the cauldron more)
					int was = state.is(Blocks.WATER_CAULDRON) ? state.getValue(LayeredCauldronBlock.LEVEL) : 0;
					int fill = e.half ? Math.min(LayeredCauldronBlock.MAX_FILL_LEVEL, was + 1) : LayeredCauldronBlock.MAX_FILL_LEVEL;
					level.setBlockAndUpdate(at, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, fill));
				} else if (WaterAsks.isBarrel(state) && state.getBlock().getStateDefinition().getProperty("level") instanceof IntegerProperty p) {
					int most = p.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
					level.setBlockAndUpdate(at, state.setValue(p, Math.min(most, state.getValue(p) + (e.half ? 1 : 2))));
				}
				hold(e, Items.BUCKET);
			}
			case DRINK -> {
				if (WaterAsks.isBarrel(state) && level.getRandom().nextInt(3) == 0) {
					WaterAsks.lower(level, at);
				}
				drank(level, e);
			}
			case SCOOP_SNOW -> hold(e, Items.SNOWBALL);
			case MELT -> {
				level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2F, 1.6F);
				hold(e, Items.BOWL);
				drank(level, e);
			}
			case BOIL -> drank(level, e);
			case LAY_CLOTH -> {
			}
			case WRING -> {
				boolean wet = state.getBlock().getStateDefinition().getProperty("wet") instanceof BooleanProperty p && state.getValue(p);
				if (wet) {
					level.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 10, 0.3, 0.1, 0.3, 0.0);
					drank(level, e);
				}
				level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				level.playSound(null, at, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.7F, 1.0F);
				keepCloth(level, at, -1, false);
			}
		}
		return true;
	}

	/** They drink: the sound, and (a villager) their thirst gone. */
	private static void drank(ServerLevel level, Errand e) {
		swing(e);
		level.playSound(null, e.who.getX(), e.who.getY(), e.who.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.6F, 1.0F);
		// (the cup can be gone from their hand by now, as when they wring a cloth: no cup, no drops)
		ItemStack cup = e.slot == null ? ItemStack.EMPTY : e.who.getItemBySlot(e.slot);
		if (!cup.isEmpty()) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, cup.getItem()), e.who.getX(), e.who.getEyeY() - 0.2,
				e.who.getZ(), 3, 0.1, 0.05, 0.1, 0.02);
		}
		if (e.who instanceof Villager v) {
			Needs.drank(v);
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		if (level.getRandom().nextInt(3) == 0) {
			Speech.say(level, v, Component.translatable("water.jaymoskingdoms.chore." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE,
				Routines.SPEECH_RANGE);
		}
	}
}
