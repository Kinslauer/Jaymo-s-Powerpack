package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The household errands Andy picked on 2026-12-09 (n1 to n7), each walked to and done as one of {@link Routines}' own, with
 * its thing in hand ({@link ErrandWork}):
 * <ul>
 * <li>(n1) Firewood: off to a tree to gather sticks (or split a log from the town's wood), carried home and stacked in the
 * stove's fuel ({@link #tree}, {@link #firewood}, {@link #stove}).</li>
 * <li>(n2) Washing: knelt at the water scrubbing, then hung on a fence by the house to dry a while ({@link #scrub},
 * {@link #line}, {@link #hang}).</li>
 * <li>(n3) Something taken to a friend's door: a loaf, a tool or a note. They're thanked, and like each other a little
 * more ({@link #gift}, {@link #deliver}).</li>
 * <li>(n4) A call on someone hurt, ill or old in town, with food, and a while sat with them ({@link #ailing}, {@link #call}).</li>
 * <li>(n5) A small repair by the house: a gap in a fence filled from the storehouse, a worn spot in a path dug back to path,
 * a door missing its other half made whole ({@link #broken}, {@link #mend}).</li>
 * <li>(n6) Children helping: one tags after a parent on an errand with the basket, scatters seed for the hens, or fetches
 * a half bucket of water ({@link #busyParent}, {@link #scatter}; {@link WaterChores#fetchHome}).</li>
 * <li>(n7) The dusk round: the lamp by the door lit, the children called in, the animals' gate shut ({@link #round}).</li>
 * </ul>
 */
final class HomeErrands {
	/** How far a tree is looked for; a washing line, a repair and the animals' gate from the bed; the lamp from the door. */
	static final int TREE_REACH = 24, LINE_REACH = 8, MEND_REACH = 10, GATE_REACH = 12, LAMP_REACH = 3;
	/** How far children are called in from (blocks). */
	static final double CALL_REACH = 32.0;
	/** Washing hangs this long (ticks) before it's taken in. */
	static final long HANG_TICKS = 6000L;
	/** The dusk round is from this time of day. */
	static final long DUSK_FROM = 10500L;
	/** Hurt is under this share of health. */
	static final float HURT = 0.6F;
	/** How much a call or a gift warms two to each other. */
	static final int WARMS = 3;
	static final int LINES = 4;

	private record Hung(BlockState carpet, long until) {
	}

	/** (n5) A repair: {@code put} at {@code at}, costing one of {@code cost} from the storehouse (null: nothing), done with {@code tool} in hand. */
	record Mend(BlockPos at, BlockState put, @Nullable Item cost, Item tool) {
	}

	private static final Map<BlockPos, Hung> HUNG = new HashMap<>();
	/** Who did their dusk round, which day; who was called on, which day. */
	private static final Map<UUID, Long> ROUND = new HashMap<>(), VISITED = new HashMap<>();
	/** (n2) Knelt at the water. */
	private static final Map<UUID, Villager> KNEELING = new HashMap<>();

	private HomeErrands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HomeErrands::tick);
		// (washing never left on a line for good)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerLevel level = Factions.level(server);
			for (Map.Entry<BlockPos, Hung> e : HUNG.entrySet()) {
				takeIn(level, e.getKey(), e.getValue());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HUNG.clear();
			ROUND.clear();
			VISITED.clear();
			KNEELING.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		HUNG.entrySet().removeIf(e -> {
			if (e.getValue().until() > now) {
				return false;
			}
			takeIn(level, e.getKey(), e.getValue());
			return true;
		});
		KNEELING.values().removeIf(v -> {
			if (v.isAlive() && !v.isRemoved() && Routines.kindOf(v) == Routines.Kind.WASH) {
				return false;
			}
			v.setShiftKeyDown(false);
			return true;
		});
		if (server.getTickCount() % 24000 == 0) {
			long day = now / 24000L;
			ROUND.values().removeIf(d -> d < day);
			VISITED.values().removeIf(d -> d < day);
		}
	}

	private static long day(ServerLevel level) {
		return level.getGameTime() / 24000L;
	}

	private static @Nullable BlockPos home(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		return home != null && home.dimension() == level.dimension() ? home.pos() : null;
	}

	private static void say(ServerLevel level, Villager v, String family) {
		Speech.say(level, v, Component.translatable("errand.jaymoskingdoms." + family + "." + level.getRandom().nextInt(LINES)), Speech.WHITE,
			Routines.SPEECH_RANGE);
	}

	// ---- firewood (n1) ---------------------------------------------------------------------------------------------------

	/** (n1) The nearest tree to {@code from}: a log with leaves over it. Null if none near. */
	static @Nullable BlockPos tree(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -TREE_REACH; dx <= TREE_REACH; dx += 2) {
			for (int dz = -TREE_REACH; dz <= TREE_REACH; dz += 2) {
				int x = from.getX() + dx, z = from.getZ() + dz;
				if (!Loaded.made(level, p.set(x, from.getY(), z))) {
					continue;
				}
				int trunk = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
				if (Math.abs(trunk - from.getY()) > 8 || level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) <= trunk + 1
					|| !level.getBlockState(p.set(x, trunk, z)).is(BlockTags.LOGS)) {
					continue;
				}
				// (down the trunk to the ground, where it's cut at)
				int y = trunk;
				while (y > trunk - 8 && level.getBlockState(p.set(x, y - 1, z)).is(BlockTags.LOGS)) {
					y--;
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

	/** (n1) What they bring back from the wood: a log split from the town's wood when the storehouse has one, else sticks. */
	static ItemStack firewood(ServerLevel level, Faction f, RandomSource random) {
		if (random.nextBoolean()) {
			ItemStack log = Storage.take(level, f, s -> s.is(ItemTags.LOGS_THAT_BURN), 1);
			if (!log.isEmpty()) {
				return log;
			}
		}
		return new ItemStack(Items.STICK, 2 + random.nextInt(3));
	}

	/** (n1) A swing at the wood: the thunk of it, chips. */
	static void chop(ServerLevel level, Villager v, @Nullable BlockPos at) {
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (at != null) {
			level.playSound(null, at, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(at)), at.getX() + 0.5,
				at.getY() + 0.6, at.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.05);
		}
	}

	/** (n1) The stove by {@code v}'s bed (furnace or smoker) to stack firewood in, or null. */
	static @Nullable BlockPos stove(ServerLevel level, Villager v) {
		BlockPos bed = home(level, v);
		if (bed == null || !Loaded.made(level, bed.offset(-Routines.CHORE_REACH, 0, -Routines.CHORE_REACH), bed.offset(Routines.CHORE_REACH, 0, Routines.CHORE_REACH))) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-Routines.CHORE_REACH, -2, -Routines.CHORE_REACH), bed.offset(Routines.CHORE_REACH, 2, Routines.CHORE_REACH))) {
			if (level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity) {
				return p.immutable();
			}
		}
		return null;
	}

	// ---- washing (n2) ----------------------------------------------------------------------------------------------------

	/** (n2) Knelt at the water, scrubbing: splashes and the slap of wet cloth. */
	static void scrub(ServerLevel level, Villager v, @Nullable BlockPos water) {
		if (!v.isShiftKeyDown()) {
			v.setShiftKeyDown(true);
			KNEELING.put(v.getUUID(), v);
		}
		v.swing(level.getRandom().nextBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		if (water != null) {
			level.sendParticles(ParticleTypes.SPLASH, water.getX() + 0.5, water.getY() + 1.0, water.getZ() + 0.5, 10, 0.4, 0.1, 0.4, 0.0);
			level.playSound(null, water, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.4F, 1.2F);
		}
	}

	/** (n2) Up off their knees. */
	static void rise(Villager v) {
		if (KNEELING.remove(v.getUUID()) != null) {
			v.setShiftKeyDown(false);
		}
	}

	/** (n2) A fence by {@code v}'s house, open to the sky with room on top, to hang the washing on; null if none. */
	static @Nullable BlockPos line(ServerLevel level, Villager v) {
		BlockPos bed = home(level, v);
		if (bed == null || !Loaded.made(level, bed.offset(-LINE_REACH, 0, -LINE_REACH), bed.offset(LINE_REACH, 0, LINE_REACH))) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-LINE_REACH, -3, -LINE_REACH), bed.offset(LINE_REACH, 3, LINE_REACH))) {
			if (level.getBlockState(p).is(BlockTags.WOODEN_FENCES) && level.getBlockState(p.above()).isAir() && level.canSeeSky(p.above())
				&& !HUNG.containsKey(p.above())) {
				double d = p.distSqr(bed);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	/** (n2) The washing, a cloth of {@code colour}, hung on the fence at {@code fence} to dry; taken in after {@link #HANG_TICKS}. */
	static void hang(ServerLevel level, Villager v, BlockPos fence, DyeColor colour) {
		BlockPos at = fence.above();
		if (!level.getBlockState(fence).is(BlockTags.FENCES) || !level.getBlockState(at).isAir()) {
			return;
		}
		BlockState cloth = Blocks.CARPET.pick(colour).defaultBlockState();
		level.setBlock(at, cloth, Block.UPDATE_ALL);
		level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.7F, 1.0F);
		level.sendParticles(ParticleTypes.FALLING_WATER, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, 6, 0.3, 0.0, 0.3, 0.0);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		HUNG.put(at, new Hung(cloth, level.getGameTime() + HANG_TICKS));
	}

	/** Dry washing taken in (only if it's still the cloth that was hung). */
	private static void takeIn(ServerLevel level, BlockPos at, Hung h) {
		if (level.isLoaded(at) && level.getBlockState(at) == h.carpet()) {
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	// ---- taking something over (n3) --------------------------------------------------------------------------------------

	/** (n3) Something to take a friend: a loaf, a tool from the stores, else a note. */
	static ItemStack gift(ServerLevel level, Faction f, RandomSource random) {
		int roll = random.nextInt(3);
		ItemStack got = roll == 0 ? Storage.take(level, f, Items.BREAD, 1)
			: roll == 1 ? Storage.take(level, f, s -> s.is(ItemTags.HOES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.AXES) || s.is(Items.SHEARS), 1)
			: ItemStack.EMPTY;
		return got.isEmpty() ? new ItemStack(Items.PAPER) : got;
	}

	/** (n3) A friend of {@code v}'s about town to take something to: the day plan's, else the one they like best. Null if none. */
	static @Nullable Villager friend(Villager v, List<Villager> folk) {
		Villager planned = DayPlans.friend(v, folk);
		if (planned != null && !planned.isBaby()) {
			return planned;
		}
		Villager best = null;
		int bestR = Neighbours.LIKE - 1;
		for (Villager o : folk) {
			if (o != v && o.isAlive() && !o.isBaby() && o.distanceToSqr(v) <= Routines.CALL_RANGE * Routines.CALL_RANGE * 4) {
				int r = Neighbours.regard(v, o);
				if (r > bestR) {
					best = o;
					bestR = r;
				}
			}
		}
		return best;
	}

	/** (n3) Where {@code friend} lives: their door (by their bed), or null. */
	static @Nullable BlockPos door(ServerLevel level, Villager friend) {
		return home(level, friend);
	}

	/**
	 * (n3) {@code gift} handed to {@code friend} if they're home (thanks, and the two like each other more), else left in the
	 * chest by their bed.
	 */
	static void deliver(ServerLevel level, Villager v, @Nullable Villager friend, ItemStack gift) {
		ErrandWork.letGo(v);
		if (gift.isEmpty() || friend == null) {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (friend.isAlive() && friend.distanceToSqr(v) <= 64.0) {
			friend.getLookControl().setLookAt(v);
			v.getLookControl().setLookAt(friend);
			// ((f2) a potted flower is set out by their door)
			if (!Foragers.setOut(level, friend, gift) && !NpcPockets.give(level, friend, gift)) {
				ErrandWork.stow(level, friend, ErrandWork.homeChest(level, friend), gift);
			}
			say(level, friend, "thanks");
			Neighbours.shift(v, friend, WARMS);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, friend.getX(), friend.getEyeY() + 0.3, friend.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
		} else {
			// (nobody home: left for them, with a little less warmth than a thank-you face to face)
			if (!Foragers.setOut(level, friend, gift)) {
				ErrandWork.stow(level, v, ErrandWork.homeChest(level, friend), gift);
			}
			Neighbours.shift(v, friend, 1);
		}
	}

	// ---- calling on the sick and the old (n4) ----------------------------------------------------------------------------

	/** (n4) Someone hurt, ill or old in town (not one {@code v} can't stand, nor one called on today) for {@code v} to call on. */
	static @Nullable Villager ailing(ServerLevel level, Villager v, List<Villager> folk) {
		long today = day(level);
		Villager best = null;
		double bestD = Routines.CALL_RANGE * Routines.CALL_RANGE * 4;
		for (Villager o : folk) {
			if (o == v || !o.isAlive() || o.isBaby() || VISITED.getOrDefault(o.getUUID(), -1L) == today || Neighbours.regard(v, o) <= Neighbours.DISLIKE) {
				continue;
			}
			if (!(Murmur.sick(o) || OldAge.elder(o) || o.getHealth() < o.getMaxHealth() * HURT)) {
				continue;
			}
			double d = o.distanceToSqr(v);
			if (d < bestD) {
				best = o;
				bestD = d;
			}
		}
		return best;
	}

	/** (n4) {@code v} sits with {@code them} awhile: the food they brought, a little mended, warmed to each other. */
	static void call(ServerLevel level, Villager v, Villager them, ItemStack food) {
		ErrandWork.letGo(v);
		VISITED.put(them.getUUID(), day(level));
		v.getLookControl().setLookAt(them);
		them.getLookControl().setLookAt(v);
		them.getNavigation().stop();
		if (!food.isEmpty()) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food.getItem()), them.getX(), them.getEyeY() - 0.2, them.getZ(), 5, 0.1, 0.1, 0.1, 0.05);
			level.playSound(null, them.getX(), them.getY(), them.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
			them.heal(2.0F);
		}
		McaCompat.cheer(them, 1);
		Neighbours.shift(v, them, WARMS);
		say(level, them, "visited");
		level.sendParticles(ParticleTypes.HEART, them.getX(), them.getEyeY() + 0.4, them.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
	}

	// ---- small repairs (n5) ----------------------------------------------------------------------------------------------

	/** (n5) Something broken by {@code v}'s house the storehouse can mend: a gap in a fence, a worn spot in a path, half a door. */
	static @Nullable Mend broken(ServerLevel level, Faction f, Villager v) {
		BlockPos bed = home(level, v);
		if (bed == null || !Loaded.made(level, bed.offset(-MEND_REACH, 0, -MEND_REACH), bed.offset(MEND_REACH, 0, MEND_REACH))) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-MEND_REACH, -3, -MEND_REACH), bed.offset(MEND_REACH, 3, MEND_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.isAir()) {
				// (a gap in a fence: the same fence either side, ground under it)
				BlockState fence = sides(level, p, BlockTags.FENCES);
				if (fence != null && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
					&& Storage.count(level, f, fence.getBlock().asItem()) > 0) {
					return new Mend(p.immutable(), fence.getBlock().defaultBlockState(), fence.getBlock().asItem(), fence.getBlock().asItem());
				}
			} else if ((s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.COARSE_DIRT)) && level.getBlockState(p.above()).isAir()
				&& sidesAre(level, p, Blocks.DIRT_PATH)) {
				// (a worn spot in a path, path either side)
				return new Mend(p.immutable(), Blocks.DIRT_PATH.defaultBlockState(), null, Items.WOODEN_SHOVEL);
			} else if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && level.getBlockState(p.above()).isAir()) {
				// (a door missing its upper half)
				return new Mend(p.above().immutable(), s.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), null, Items.WOODEN_AXE);
			}
		}
		return null;
	}

	/** The block either side of {@code p} (east and west, or north and south) when both are the same one of {@code tag}. */
	private static @Nullable BlockState sides(ServerLevel level, BlockPos p, net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag) {
		for (Direction d : new Direction[] {Direction.EAST, Direction.NORTH}) {
			BlockState a = level.getBlockState(p.relative(d)), b = level.getBlockState(p.relative(d.getOpposite()));
			if (a.is(tag) && b.is(a.getBlock())) {
				return a;
			}
		}
		return null;
	}

	private static boolean sidesAre(ServerLevel level, BlockPos p, Block block) {
		return level.getBlockState(p.east()).is(block) && level.getBlockState(p.west()).is(block)
			|| level.getBlockState(p.north()).is(block) && level.getBlockState(p.south()).is(block);
	}

	/** (n5) {@code m} mended, if it still wants it and the storehouse still has what it takes. */
	static void mend(ServerLevel level, Faction f, Villager v, @Nullable Mend m) {
		if (m == null) {
			return;
		}
		BlockState now = level.getBlockState(m.at());
		boolean wants = m.put().is(Blocks.DIRT_PATH) ? now.is(Blocks.DIRT) || now.is(Blocks.GRASS_BLOCK) || now.is(Blocks.COARSE_DIRT) : now.isAir();
		if (!wants || m.cost() != null && Storage.take(level, f, m.cost(), 1).isEmpty()) {
			return;
		}
		BlockState put = Block.updateFromNeighbourShapes(m.put(), level, m.at());
		level.setBlock(m.at(), put, Block.UPDATE_ALL);
		level.playSound(null, m.at(), put.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1.0F);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		v.getLookControl().setLookAt(m.at().getX() + 0.5, m.at().getY() + 0.5, m.at().getZ() + 0.5);
		McaCompat.cheer(v, 1);
	}

	// ---- children helping (n6) -------------------------------------------------------------------------------------------

	/** (n6) {@code child}'s mother or father, about town and on an errand just now, to help; null if neither. */
	static @Nullable Villager busyParent(Villager child, List<Villager> folk) {
		List<UUID> parents = McaCompat.parents(child);
		if (parents.isEmpty()) {
			return null;
		}
		for (Villager o : folk) {
			if (parents.contains(o.getUUID()) && o.isAlive() && !o.isBaby() && Routines.busy(o) && o.distanceToSqr(child) <= Routines.CALL_RANGE * Routines.CALL_RANGE) {
				return o;
			}
		}
		return null;
	}

	/** (n6) Seed scattered for the hens: a handful flung, and the hens near come running. */
	static void scatter(ServerLevel level, Villager child) {
		child.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.WHEAT_SEEDS), child.getX(), child.getY() + 0.8, child.getZ(), 8, 0.6, 0.1, 0.6, 0.05);
		for (Chicken hen : level.getEntitiesOfClass(Chicken.class, child.getBoundingBox().inflate(8.0), Chicken::isAlive)) {
			hen.getNavigation().moveTo(child, 1.2);
		}
	}

	// ---- the dusk round (n7) ---------------------------------------------------------------------------------------------

	/** (n7) {@code v} hasn't done the round today. */
	static boolean roundDue(ServerLevel level, Villager v) {
		return ROUND.getOrDefault(v.getUUID(), -1L) != day(level) && home(level, v) != null;
	}

	/** (n7) The round, at the door {@code door}: the lamp lit, the children called in, the animals' gate shut. */
	static void round(ServerLevel level, Faction f, Villager v, @Nullable BlockPos door) {
		ROUND.put(v.getUUID(), day(level));
		BlockPos bed = home(level, v);
		if (door != null) {
			lamp(level, f, v, door);
		}
		// (their children, out playing: called in)
		boolean called = false;
		for (Villager child : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(CALL_REACH), c -> c.isAlive() && c.isBaby()
			&& McaCompat.parents(c).contains(v.getUUID()))) {
			if (!called) {
				say(level, v, "call_in");
				called = true;
			}
			Routines.callHome(level, child);
		}
		if (bed != null) {
			for (BlockPos p : BlockPos.betweenClosed(bed.offset(-GATE_REACH, -3, -GATE_REACH), bed.offset(GATE_REACH, 3, GATE_REACH))) {
				BlockState s = level.getBlockState(p);
				if (s.getBlock() instanceof FenceGateBlock && s.getValue(FenceGateBlock.OPEN)) {
					level.setBlock(p, s.setValue(FenceGateBlock.OPEN, false), Block.UPDATE_ALL);
					level.playSound(null, p, SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 0.8F, 1.0F);
				}
			}
		}
	}

	/** (n7) The lamp by the door: candles there lit; with no light at all by it, a lantern (else a torch) from the stores set down. */
	private static void lamp(ServerLevel level, Faction f, Villager v, BlockPos door) {
		boolean lit = false, light = false;
		BlockPos spot = null;
		for (BlockPos p : BlockPos.betweenClosed(door.offset(-LAMP_REACH, -1, -LAMP_REACH), door.offset(LAMP_REACH, 2, LAMP_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.is(BlockTags.CANDLES) && CandleBlock.canLight(s)) {
				level.setBlock(p, s.setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
				lit = true;
			} else if (s.getLightEmission() > 0) {
				light = true;
			} else if (spot == null && s.isAir() && Math.abs(p.getY() - door.getY()) <= 0 && p.distManhattan(door) == 2
				&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && level.canSeeSky(p)) {
				spot = p.immutable();
			}
		}
		if (lit) {
			level.playSound(null, door, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.6F, 1.0F);
		} else if (!light && spot != null) {
			ItemStack lamp = Storage.take(level, f, Items.LANTERN, 1);
			Block block = Blocks.LANTERN;
			if (lamp.isEmpty()) {
				lamp = Storage.take(level, f, Items.TORCH, 1);
				block = Blocks.TORCH;
			}
			if (lamp.isEmpty()) {
				return;
			}
			level.setBlock(spot, block.defaultBlockState(), Block.UPDATE_ALL);
			level.playSound(null, spot, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.7F, 1.0F);
			lit = true;
		}
		if (lit) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
	}
}
