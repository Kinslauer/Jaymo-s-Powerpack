package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The farmstead beekeeper's own work (Andy's picks b1 and b2, 2026-12-10). Homesteads gives the trade ("bee_keeper") and
 * its Honey Bottling Station; the work is ours.
 * <ul>
 * <li><b>The round of the hives</b> (b1): once of a morning they walk round the hives and wild nests near home. At a full
 * one they set a campfire smoking under it if none does yet (never robbing a hive unsmoked), then take its honey with a
 * bottle from the chests or, with none, its comb with shears. Where a hive has few flowers about it, they plant one from the
 * chests (or bone-meal the grass, which brings flowers up).</li>
 * <li><b>New hives</b> (b2): with fewer than {@link #HIVES_WANTED} hives near home they put up another on open ground near
 * flowers, from a hive in the chests or one made of planks and comb; with neither, one is bought at the next market
 * ({@link SteadingTrips}). The bottling is TownWork's at the station; honey, comb and candles go to market as their make.</li>
 * </ul>
 */
final class Beekeepers {
	static final int RANGE = 32, HIVE_RANGE = 24, HIVES_WANTED = 3;
	static final int FLOWERS_NEAR = 4, FLOWER_RADIUS = 4;
	static final long FROM = 2000L, TO = 7000L;
	static final double REACH = 5.0;
	static final int PLANKS = 6, COMB = 3;
	static final int EVERY = 40;

	/** Day of the last round, by beekeeper. */
	private static final Map<UUID, Long> DONE = new HashMap<>();
	/** Beekeepers short of a hive with nothing to make one from: they buy one at market. */
	private static final Set<UUID> WANTS_HIVE = new HashSet<>();

	private Beekeepers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Beekeepers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DONE.clear();
			WANTS_HIVE.clear();
		});
	}

	/** (SteadingTrips) {@code v} wants a hive bought at market. */
	static boolean wantsHive(Villager v) {
		return WANTS_HIVE.contains(v.getUUID());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t < FROM || t >= TO) {
			return;
		}
		long day = Festivals.day(level);
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (HomesteadTrades.of(v) != HomesteadTrades.BEEKEEPER || DONE.getOrDefault(v.getUUID(), -1L) == day || !SteadingRounds.free(v)) {
					continue;
				}
				DONE.put(v.getUUID(), day);
				round(level, s, v);
			}
		}
	}

	private static void round(ServerLevel level, Steadings.Steading s, Villager v) {
		BlockPos home = SteadingRounds.home(level, s, v);
		List<BlockPos> hives = route(home, find(level, home, RANGE, false));
		BlockPos spot = null;
		if (find(level, home, HIVE_RANGE, true).size() < HIVES_WANTED) {
			if (hasHive(level, s)) {
				WANTS_HIVE.remove(v.getUUID());
				spot = hiveSpot(level, home);
			} else {
				WANTS_HIVE.add(v.getUUID());
			}
		}
		List<BlockPos> todo = new ArrayList<>(hives);
		if (spot != null) {
			todo.add(spot);
		}
		SteadingRounds.start(level, v, s, "hives", todo, home, REACH, Items.SHEARS, (lvl, who, r, at) -> {
			Steadings.Steading home2 = Steadings.get(r.steading);
			if (home2 == null) {
				return;
			}
			if (lvl.getBlockState(at).is(BlockTags.BEEHIVES)) {
				tend(lvl, home2, r, at);
			} else {
				putUp(lvl, home2, at);
			}
		});
	}

	/** The hives (or, with {@code made}, only the made hives, not wild nests) within {@code range} of {@code home}. */
	private static List<BlockPos> find(ServerLevel level, BlockPos home, int range, boolean made) {
		List<BlockPos> out = new ArrayList<>();
		if (!Loaded.made(level, home.offset(-range, 0, -range), home.offset(range, 0, range))) {
			return out;
		}
		for (BlockPos p : BlockPos.betweenClosed(home.offset(-range, -6, -range), home.offset(range, 12, range))) {
			BlockState state = level.getBlockState(p);
			if (made ? state.is(Blocks.BEEHIVE) : state.is(BlockTags.BEEHIVES)) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	/** The spots in a walking order: nearest first from home, then nearest from each. */
	static List<BlockPos> route(BlockPos from, List<BlockPos> spots) {
		List<BlockPos> left = new ArrayList<>(spots), out = new ArrayList<>();
		BlockPos at = from;
		while (!left.isEmpty()) {
			BlockPos best = left.getFirst();
			for (BlockPos p : left) {
				if (p.distSqr(at) < best.distSqr(at)) {
					best = p;
				}
			}
			left.remove(best);
			out.add(best);
			at = best;
		}
		return out;
	}

	/** (b1) At a hive: smoked if it's full and isn't yet, then robbed; a flower planted if there are few about. */
	private static void tend(ServerLevel level, Steadings.Steading s, SteadingRounds.Round r, BlockPos hive) {
		BlockState state = level.getBlockState(hive);
		if (state.getValue(BeehiveBlock.HONEY_LEVEL) >= BeehiveBlock.MAX_HONEY_LEVELS) {
			if (!CampfireBlock.isSmokeyPos(level, hive)) {
				smoke(level, hive);
			}
			if (CampfireBlock.isSmokeyPos(level, hive)) {
				ItemStack bottle = Storage.loaded(level, s.faction()) ? Storage.take(level, s.faction(), Items.GLASS_BOTTLE, 1) : ItemStack.EMPTY;
				if (!bottle.isEmpty()) {
					r.bag.add(new ItemStack(Items.HONEY_BOTTLE));
					level.playSound(null, hive, SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.0F, 1.0F);
				} else {
					r.bag.add(new ItemStack(Items.HONEYCOMB, 3));
					level.playSound(null, hive, SoundEvents.BEEHIVE_SHEAR, SoundSource.NEUTRAL, 1.0F, 1.0F);
				}
				level.setBlock(hive, state.setValue(BeehiveBlock.HONEY_LEVEL, 0), Block.UPDATE_ALL);
			}
		}
		if (flowersNear(level, hive) < FLOWERS_NEAR) {
			plant(level, s, hive);
		}
	}

	/** A campfire set under {@code hive}, on the first open ground within five blocks below it. */
	private static void smoke(ServerLevel level, BlockPos hive) {
		for (int dy = 1; dy <= 5; dy++) {
			BlockPos p = hive.below(dy);
			BlockState there = level.getBlockState(p);
			if (!there.isAir() && !there.canBeReplaced()) {
				return;
			}
			if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && SteadingRounds.wild(level, p)) {
				level.setBlock(p, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, p, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				return;
			}
		}
	}

	private static int flowersNear(ServerLevel level, BlockPos at) {
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FLOWER_RADIUS, -3, -FLOWER_RADIUS), at.offset(FLOWER_RADIUS, 2, FLOWER_RADIUS))) {
			if (level.getBlockState(p).is(BlockTags.FLOWERS)) {
				n++;
			}
		}
		return n;
	}

	/** A flower from the chests planted on grass near {@code at}; with none, bone meal on the grass there. */
	static boolean plant(ServerLevel level, Steadings.Steading s, BlockPos at) {
		if (!Storage.loaded(level, s.faction())) {
			return false;
		}
		BlockPos ground = grassNear(level, at, FLOWER_RADIUS);
		if (ground == null) {
			return false;
		}
		ItemStack flower = Storage.take(level, s.faction(), st -> HomesteadTrades.block(st, BlockTags.SMALL_FLOWERS), 1);
		if (!flower.isEmpty() && flower.getItem() instanceof BlockItem bi) {
			BlockState put = bi.getBlock().defaultBlockState();
			if (put.canSurvive(level, ground.above())) {
				level.setBlock(ground.above(), put, Block.UPDATE_ALL);
				level.playSound(null, ground, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
				return true;
			}
			Storage.put(level, s.faction(), flower);
		}
		ItemStack meal = Storage.take(level, s.faction(), Items.BONE_MEAL, 1);
		if (!meal.isEmpty()) {
			return boneMeal(level, ground);
		}
		return false;
	}

	/** Bone meal on the grass at {@code ground}: grass and the land's flowers come up round it. */
	static boolean boneMeal(ServerLevel level, BlockPos ground) {
		BlockState state = level.getBlockState(ground);
		if (state.getBlock() instanceof net.minecraft.world.level.block.BonemealableBlock b && b.isValidBonemealTarget(level, ground, state, net.minecraft.world.level.block.BonemealSource.INTERACTION)) {
			b.performBonemeal(level, level.getRandom(), ground, state, net.minecraft.world.level.block.BonemealSource.INTERACTION);
			level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, ground, 15);
			return true;
		}
		return false;
	}

	/** Open grass (a grass block with air on it) within {@code radius} of {@code at}, or null. */
	static @Nullable BlockPos grassNear(ServerLevel level, BlockPos at, int radius) {
		var random = level.getRandom();
		for (int tries = 0; tries < 24; tries++) {
			BlockPos column = at.offset(random.nextInt(radius * 2 + 1) - radius, 0, random.nextInt(radius * 2 + 1) - radius);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			if (Math.abs(top.getY() - at.getY()) <= 6 && level.getBlockState(top).is(Blocks.GRASS_BLOCK) && level.getBlockState(top.above()).isAir()
				&& SteadingRounds.wild(level, top)) {
				return top;
			}
		}
		return null;
	}

	/** A hive in the chests, or planks and comb to make one. */
	private static boolean hasHive(ServerLevel level, Steadings.Steading s) {
		return Storage.loaded(level, s.faction()) && (Storage.count(level, s.faction(), Items.BEEHIVE) > 0
			|| Storage.count(level, s.faction(), st -> st.is(ItemTags.PLANKS)) >= PLANKS && Storage.count(level, s.faction(), Items.HONEYCOMB) >= COMB);
	}

	/** Open ground near home for a new hive: flowers about if there are any, never on a realm's land or a homestead. */
	private static @Nullable BlockPos hiveSpot(ServerLevel level, BlockPos home) {
		var random = level.getRandom();
		BlockPos fallback = null;
		for (int tries = 0; tries < 30; tries++) {
			BlockPos column = home.offset(random.nextInt(HIVE_RANGE * 2 + 1) - HIVE_RANGE, 0, random.nextInt(HIVE_RANGE * 2 + 1) - HIVE_RANGE);
			if (column.distSqr(home) < 36 || !Loaded.made(level, column)) {
				continue;
			}
			BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.below()).is(BlockTags.DIRT)
				|| !SteadingRounds.wild(level, p)) {
				continue;
			}
			if (flowersNear(level, p) > 0) {
				return p.immutable();
			}
			if (fallback == null) {
				fallback = p.immutable();
			}
		}
		return fallback;
	}

	/** (b2) A new hive put up at {@code at}, from one in the chests or made there of planks and comb. */
	private static void putUp(ServerLevel level, Steadings.Steading s, BlockPos at) {
		if (!level.getBlockState(at).isAir() || !Storage.loaded(level, s.faction())) {
			return;
		}
		ItemStack hive = Storage.take(level, s.faction(), Items.BEEHIVE, 1);
		if (hive.isEmpty()) {
			if (Storage.count(level, s.faction(), st -> st.is(ItemTags.PLANKS)) < PLANKS || Storage.count(level, s.faction(), Items.HONEYCOMB) < COMB) {
				return;
			}
			Storage.take(level, s.faction(), st -> st.is(ItemTags.PLANKS), PLANKS);
			Storage.take(level, s.faction(), Items.HONEYCOMB, COMB);
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
		level.setBlock(at, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING, facing), Block.UPDATE_ALL);
		level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
	}
}
