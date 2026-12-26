package com.jaymospowers.power.zfighter.wroth;

import com.jaymoskitchen.butchery.Butchery;
import com.jaymoskitchen.climate.Thirst;
import com.jaymoskitchen.tanning.DryingRackEntity;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The other ways a hold of the {@link Wroth} lives, seen and robbed (Andy's picks: all eight; "they can choose from any of those, so
 * not everyone eats the dead or lives by night"). Each hold has a few of them ({@link WrothLife#ways}):
 * a deep well with a winch; a cellar of glowing caps; monster meat on racks; nets for the mist; sleeping through the day; ice
 * hauled in by a band; roots and cactus cut for the wet in them (anybody can: {@link #tap}); and eating the dead ({@link WrothBlood}).
 * What stands in the larder is the hold's: whoever takes any takes it out of its stores.
 */
public final class WrothWays {
	// ---- tuning ----
	/** What one thing out of each larder is worth to the hold (a day's food or drink for one). */
	private static final Map<String, float[]> WORTH = Map.of("well", new float[] {1.0F, 0.0F}, "cellar", new float[] {0.2F, 0.6F}, "racks", new float[] {0.0F, 0.8F},
		"nets", new float[] {1.0F, 0.0F}, "icehouse", new float[] {2.0F, 0.0F});
	/** By day the ones who live by night see only this far (blocks), or half that when somebody creeps, and wake for this long (ticks). */
	private static final double ASLEEP_SEES = 7.0;
	private static final int WAKES = 1200;
	/** What a dead bush and a cactus have in them (points of thirst). */
	private static final int BUSH = 2, CACTUS = 4;
	/** Those who go for ice: how many, how far (blocks), how long they're at it (ticks), what they bring (days' drink), and how long till they go again (ticks). */
	private static final int BAND = 3, CUTS = 160, GOES_AGAIN = 24000;
	private static final double FAR = 62.0;
	private static final float BRINGS = 8.0F;
	/** One idle hold in so many looks (each two seconds) sends its band; how near a guard has to stay (blocks), how often there's an ambush (one in so many), and what guarding pays. */
	private static final int SENDS = 200, AMBUSH = 2, PAY = 4;
	private static final double GUARDS = 28.0;

	/** By a hold and what it's put up: how much was in it when last looked at. */
	private static final Map<String, Integer> HAD = new HashMap<>();
	/** Holds that have been woken by day, and till when; when each last sent for ice; and who's walking with it. */
	private static final Map<BlockPos, Long> AWAKE = new HashMap<>(), SENT = new HashMap<>();
	private static final Map<BlockPos, ServerPlayer> GUARD = new HashMap<>();

	private WrothWays() {
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.dimension() != Wroth.LEVEL || player.isSpectator() || !cuts(player.getMainHandItem())) {
				return InteractionResult.PASS;
			}
			BlockState state = level.getBlockState(hit.getBlockPos());
			if (!state.is(Blocks.DEAD_BUSH) && !state.is(Blocks.CACTUS)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer drinker && level instanceof ServerLevel there) {
				tap(there, hit.getBlockPos(), drinker);
			}
			return InteractionResult.SUCCESS;
		});
	}

	static void clear() {
		HAD.clear();
		AWAKE.clear();
		SENT.clear();
		GUARD.clear();
	}

	// ---------------------------------------------------------------- roots

	private static boolean cuts(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(Items.SHEARS) || stack.is(Butchery.SKINNING_KNIVES) || stack.is(Butchery.CLEAVERS);
	}

	/** {@code drinker} cuts what's at {@code at} open and sucks out what wet there is. */
	static void tap(ServerLevel level, BlockPos at, ServerPlayer drinker) {
		int wet = level.getBlockState(at).is(Blocks.CACTUS) ? CACTUS : BUSH;
		level.destroyBlock(at, false);
		level.playSound(null, at, SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 1.3F);
		Thirst.drink(drinker, wet, true, 0.0F);
		drinker.getMainHandItem().hurtAndBreak(1, drinker, InteractionHand.MAIN_HAND);
	}

	// ---------------------------------------------------------------- larders

	/** What {@code life}'s hold puts up for the ways it lives by, in the order it's wanted. */
	static List<String> builds(WrothHolds.Life life) {
		List<String> out = new ArrayList<>();
		if (life.has(WrothLife.Way.WELL)) {
			out.add("well");
		}
		if (life.has(WrothLife.Way.NETS)) {
			out.add("nets");
		}
		if (life.has(WrothLife.Way.JERKY)) {
			out.add("racks");
		}
		if (life.has(WrothLife.Way.CELLAR)) {
			out.add("cellar");
		}
		if (life.has(WrothLife.Way.ICE)) {
			out.add("icehouse");
		}
		return out;
	}

	/** The places in {@code what}, about its middle, where there's something to take, and how each is when it's there (racks and cauldrons apart). */
	private static final Map<String, Map<BlockPos, String>> SHELVES = Map.of(
		"well", Map.of(new BlockPos(2, 0, 0), "water"),
		"nets", Map.of(new BlockPos(-1, 0, 0), "water", new BlockPos(1, 0, 0), "water"),
		"racks", Map.of(new BlockPos(-1, 0, -1), "rack", new BlockPos(1, 0, -1), "rack", new BlockPos(0, 0, 1), "rack"),
		"icehouse", Map.of(new BlockPos(0, 0, 0), "packed_ice", new BlockPos(-1, 0, 0), "packed_ice", new BlockPos(0, 0, -1), "packed_ice", new BlockPos(0, 1, 0), "packed_ice"),
		"cellar", Map.of(new BlockPos(0, -5, -2), "jaymoskingdoms:glowcap", new BlockPos(1, -5, -1), "brown_mushroom", new BlockPos(2, -5, 0), "jaymoskingdoms:glowcap",
			new BlockPos(1, -5, 1), "red_mushroom", new BlockPos(0, -5, 2), "jaymoskingdoms:glowcap", new BlockPos(2, -5, 2), "brown_mushroom",
			new BlockPos(2, -5, -2), "jaymoskingdoms:glowcap", new BlockPos(-1, -5, 2), "red_mushroom"));

	static Map<BlockPos, String> shelves(String what) {
		return SHELVES.getOrDefault(what, Map.of());
	}

	private static BlockPos at(WrothBuilds.Built built, BlockPos shelf) {
		return built.at().offset(shelf.rotate(Rotation.values()[built.turn() & 3]));
	}

	private static int has(ServerLevel level, BlockPos at, String kind) {
		BlockState state = level.getBlockState(at);
		return switch (kind) {
			case "water" -> state.is(Blocks.WATER_CAULDRON) ? state.getValue(LayeredCauldronBlock.LEVEL) : 0;
			case "rack" -> level.getBlockEntity(at) instanceof DryingRackEntity rack ? rack.held().getCount() : 0;
			default -> state.is(WrothPlan.state(kind).getBlock()) ? 1 : 0;
		};
	}

	/** One more at {@code at} (or, if {@code !more}, one less). False if there's no room, or nothing there. */
	private static boolean change(ServerLevel level, BlockPos at, String kind, boolean more) {
		BlockState state = level.getBlockState(at);
		switch (kind) {
			case "water" -> {
				int now = has(level, at, kind);
				if (!state.is(Blocks.CAULDRON) && now == 0 || more && now >= LayeredCauldronBlock.MAX_FILL_LEVEL || !more && now == 0) {
					return false;
				}
				int then = now + (more ? 1 : -1);
				level.setBlockAndUpdate(at, then == 0 ? Blocks.CAULDRON.defaultBlockState() : Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, then));
				return true;
			}
			case "rack" -> {
				return level.getBlockEntity(at) instanceof DryingRackEntity rack && KitchenCompat.stock(rack, new ItemStack(WrothThings.MONSTER_JERKY), more ? 1 : -1);
			}
			default -> {
				BlockState full = WrothPlan.state(kind);
				if (full.isAir() || more != state.isAir() || !more && !state.is(full.getBlock())) {
					return false;
				}
				level.setBlock(at, more ? full : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				return true;
			}
		}
	}

	/** Every couple of seconds for a hold with a player near: what's gone from its larders is out of its stores, and now and then its band goes for ice. */
	static WrothHolds.Hold mind(ServerLevel level, WrothHolds.Hold hold, long time) {
		if (!WrothBuilds.done(hold)) {
			return hold;
		}
		for (WrothBuilds.Built built : hold.life().built()) {
			float[] worth = WORTH.get(built.what());
			if (worth == null || !level.isLoaded(built.at())) {
				continue;
			}
			int has = count(level, built);
			if (has == 0 && !HAD.containsKey(key(hold, built))) {
				// (what they've had time to put by already)
				List<Map.Entry<BlockPos, String>> shelves = List.copyOf(shelves(built.what()).entrySet());
				for (int i = 0; i <= shelves.size() / 2; i++) {
					change(level, at(built, shelves.get(i).getKey()), shelves.get(i).getValue(), true);
				}
				has = count(level, built);
			}
			Integer had = HAD.put(key(hold, built), has);
			if (had != null && has < had) {
				WrothHolds.Life life = hold.life();
				hold = hold.living(life.day(life.step(), Math.max(0.0F, life.drink() - worth[0] * (had - has)), Math.max(0.0F, life.food() - worth[1] * (had - has)), life.herd()));
			}
		}
		if (hold.life().has(WrothLife.Way.ICE) && time - SENT.getOrDefault(hold.at(), -GOES_AGAIN * 1L) >= GOES_AGAIN && level.getRandom().nextInt(SENDS) == 0) {
			send(level, hold, null);
		}
		return hold;
	}

	private static String key(WrothHolds.Hold hold, WrothBuilds.Built built) {
		return hold.at().asLong() + built.what() + built.at().asLong();
	}

	private static int count(ServerLevel level, WrothBuilds.Built built) {
		int has = 0;
		for (Map.Entry<BlockPos, String> shelf : shelves(built.what()).entrySet()) {
			has += has(level, at(built, shelf.getKey()), shelf.getValue());
		}
		return has;
	}

	/** Something of this for {@code mob} to be getting on with, or null: one of the larders filled or eaten from, or a root cut. */
	static WrothChores.@Nullable Chore chore(ServerLevel level, WrothHolds.Hold hold, PathfinderMob mob) {
		RandomSource random = level.getRandom();
		if (hold.life().has(WrothLife.Way.ROOTS) && random.nextInt(4) == 0) {
			BlockPos root = root(level, mob.blockPosition(), random);
			if (root != null) {
				return new WrothChores.Chore(List.of(new WrothChores.Stop(() -> root, 2.0, 25, "", "iron_sword", m -> {
					if (level.getBlockState(root).is(Blocks.DEAD_BUSH) || level.getBlockState(root).is(Blocks.CACTUS)) {
						level.destroyBlock(root, false);
						level.playSound(null, root, SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.7F, 1.2F);
					}
				})));
			}
		}
		List<WrothBuilds.Built> larders = hold.life().built().stream().filter(b -> WORTH.containsKey(b.what()) && !b.what().equals("icehouse")).toList();
		if (larders.isEmpty()) {
			return null;
		}
		WrothBuilds.Built built = larders.get(random.nextInt(larders.size()));
		List<Map.Entry<BlockPos, String>> shelves = List.copyOf(shelves(built.what()).entrySet());
		Map.Entry<BlockPos, String> shelf = shelves.get(random.nextInt(shelves.size()));
		BlockPos at = at(built, shelf.getKey());
		// (with little put by, more's eaten than there is to put out)
		boolean more = random.nextFloat() < Mth.clamp(WrothLife.days(hold.life(), hold.people()) / 4.0F, 0.15F, 0.85F);
		if (built.what().equals("nets") && more) {
			return null;
		}
		String tool = switch (built.what()) {
			case "well" -> "bucket";
			case "racks" -> "monster_jerky";
			default -> "bowl";
		};
		SoundEvent sound = switch (built.what()) {
			case "well", "nets" -> more ? SoundEvents.BUCKET_EMPTY : SoundEvents.GENERIC_DRINK.value();
			case "racks" -> more ? SoundEvents.ARMOR_EQUIP_LEATHER.value() : SoundEvents.GENERIC_EAT.value();
			default -> more ? SoundEvents.FUNGUS_PLACE : SoundEvents.GENERIC_EAT.value();
		};
		// (down in a cellar they're reached from the hatch)
		BlockPos stand = built.what().equals("cellar") ? built.at().offset(new BlockPos(-2, 0, 2).rotate(Rotation.values()[built.turn() & 3])) : at;
		String item = tool.equals("monster_jerky") ? JaymosPowers.id(tool).toString() : tool;
		return new WrothChores.Chore(List.of(new WrothChores.Stop(() -> stand, 2.2, 40, "", item, m -> {
			if (change(level, at, shelf.getValue(), more)) {
				HAD.put(key(hold, built), count(level, built));
				level.playSound(null, at, sound, SoundSource.NEUTRAL, 0.7F, 0.9F);
			}
		})));
	}

	private static @Nullable BlockPos root(ServerLevel level, BlockPos from, RandomSource random) {
		for (int i = 0; i < 60; i++) {
			int x = from.getX() + random.nextInt(33) - 16, z = from.getZ() + random.nextInt(33) - 16;
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
			if (level.getBlockState(at).is(Blocks.DEAD_BUSH) || level.getBlockState(at).is(Blocks.CACTUS)) {
				return at;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- by night

	/** Whether {@code hold} sleeps now: it lives by night, it's day, and nobody's woken it. */
	static boolean sleeps(ServerLevel level, WrothHolds.Hold hold) {
		return hold.life().has(WrothLife.Way.NIGHT) && level.isBrightOutside() && AWAKE.getOrDefault(hold.at(), 0L) < level.getGameTime();
	}

	/** Somebody in {@code hold}'s been struck, or has seen somebody: everyone's up. */
	static void wakes(ServerLevel level, WrothHolds.Hold hold) {
		AWAKE.put(hold.at(), level.getGameTime() + WAKES);
	}

	/** How far one of {@code hold} sees {@code other} just now: hardly at all asleep. */
	static double sees(ServerLevel level, WrothHolds.Hold hold, Entity other, double sees) {
		return !sleeps(level, hold) ? sees : other instanceof Player player && player.isCrouching() ? ASLEEP_SEES / 2.0 : ASLEEP_SEES;
	}

	/** One of a hold that sleeps by day: to a bed of straw, and down on it. True while they're at that. */
	static boolean rests(ServerLevel level, WrothHolds.Hold hold, PathfinderMob mob) {
		if (!sleeps(level, hold)) {
			if (mob.getPose() == Pose.SLEEPING) {
				mob.setPose(Pose.STANDING);
			}
			return false;
		}
		if (mob.hurtTime > 0) {
			wakes(level, hold);
			mob.setPose(Pose.STANDING);
			return false;
		}
		if (mob.getPose() == Pose.SLEEPING) {
			mob.getNavigation().stop();
			return true;
		}
		List<WrothBuilds.Built> beds = hold.life().built().stream().filter(b -> b.what().equals("tent") || b.what().equals("hut")).toList();
		if (!beds.isEmpty()) {
			BlockPos bed = beds.get(Math.floorMod(mob.getUUID().hashCode(), beds.size())).at();
			if (!mob.blockPosition().closerThan(bed, 4.0) && mob.tickCount % 1200 > 200) {
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, 0.6);
				}
				return true;
			}
		}
		mob.getNavigation().stop();
		mob.setPose(Pose.SLEEPING);
		return true;
	}

	// ---------------------------------------------------------------- ice

	/** Whether {@code hold} has a band it could send for ice now. */
	static boolean ready(ServerLevel level, WrothHolds.Hold hold) {
		return hold.life().has(WrothLife.Way.ICE) && hold.life().built().stream().anyMatch(b -> b.what().equals("icehouse")) && !GUARD.containsKey(hold.at())
			&& WrothHolds.out(hold).size() >= BAND;
	}

	/** Some of {@code hold} go for ice, {@code guard} walking with them if there is one. False if there's nobody to send. */
	static boolean send(ServerLevel level, WrothHolds.Hold hold, @Nullable ServerPlayer guard) {
		WrothBuilds.Built house = hold.life().built().stream().filter(b -> b.what().equals("icehouse")).findFirst().orElse(null);
		if (house == null || !ready(level, hold) || guard == null && sleeps(level, hold)) {
			return false;
		}
		RandomSource random = level.getRandom();
		double a = random.nextDouble() * Math.PI * 2.0;
		BlockPos far = null;
		// (the highest ground there is round about: that's where the last of it lies)
		for (int i = 0; i < 12; i++, a += Math.PI / 6.0) {
			int x = Mth.floor(hold.at().getX() + Math.cos(a) * FAR), z = Mth.floor(hold.at().getZ() + Math.sin(a) * FAR);
			int y = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : Integer.MIN_VALUE;
			if (y != Integer.MIN_VALUE && (far == null || y > far.getY())) {
				far = new BlockPos(x, y, z);
			}
		}
		if (far == null) {
			return false;
		}
		BlockPos face = far, home = house.at().offset(new BlockPos(0, 0, 2).rotate(Rotation.values()[house.turn() & 3]));
		SENT.put(hold.at(), level.getGameTime());
		if (guard != null) {
			GUARD.put(hold.at(), guard);
		}
		boolean[] once = new boolean[2];
		List<PathfinderMob> band = WrothHolds.out(hold);
		for (PathfinderMob mob : band.subList(band.size() - BAND, band.size())) {
			WrothChores.drop(mob);
			WrothChores.give(mob, new WrothChores.Chore(List.of(
				new WrothChores.Stop(() -> face, 5.0, CUTS, "iron_pickaxe", "iron_pickaxe", m -> {
					level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 0.8F, 0.7F);
					if (!once[0]) {
						once[0] = true;
						if (random.nextInt(AMBUSH) == 0) {
							ambush(level, m);
						}
					}
				}),
				new WrothChores.Stop(() -> home, 4.0, 20, "packed_ice", "packed_ice", m -> {
					for (Map.Entry<BlockPos, String> shelf : shelves("icehouse").entrySet()) {
						if (change(level, at(house, shelf.getKey()), shelf.getValue(), true)) {
							break;
						}
					}
					HAD.put(key(hold, house), count(level, house));
					WrothHolds.Hold now = WrothHolds.at(level, hold.at());
					if (now != null) {
						WrothHolds.put(level, now.living(now.life().drink(Math.min(WrothLife.keeps(now.people()), now.life().drink() + BRINGS / BAND))));
					}
					if (!once[1]) {
						once[1] = true;
						paid(level, hold.at(), m);
					}
				})), null, true));
		}
		return true;
	}

	/** Monsters that have smelled the wet. */
	private static void ambush(ServerLevel level, PathfinderMob near) {
		RandomSource random = level.getRandom();
		EntityType<?>[] kinds = {EntityTypes.HUSK, EntityTypes.HUSK, EntityTypes.SPIDER};
		double a = random.nextDouble() * Math.PI * 2.0;
		for (EntityType<?> kind : kinds) {
			int x = Mth.floor(near.getX() + Math.cos(a) * 22.0) + random.nextInt(5) - 2, z = Mth.floor(near.getZ() + Math.sin(a) * 22.0) + random.nextInt(5) - 2;
			if (level.hasChunk(x >> 4, z >> 4)) {
				kind.spawn(level, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), EntitySpawnReason.EVENT);
			}
		}
	}

	/** The ice is in: whoever walked with it has their pay, if they stayed by it. */
	private static void paid(ServerLevel level, BlockPos hold, PathfinderMob mob) {
		ServerPlayer guard = GUARD.remove(hold);
		if (guard == null || guard.isRemoved() || guard.level() != level) {
			return;
		}
		if (guard.distanceTo(mob) > GUARDS) {
			WrothTalk.say(mob, "ice.gone");
			return;
		}
		WrothTalk.say(mob, "ice.paid");
		guard.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, PAY + level.getRandom().nextInt(4)), Prediction.SERVER_ONLY);
		guard.getInventory().placeItemBackInInventory(new ItemStack(Items.PACKED_ICE), Prediction.SERVER_ONLY);
	}
}
