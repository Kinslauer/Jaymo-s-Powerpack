package com.jaymoskingdoms;

import com.jaymoskingdoms.world.woodland.ChoppedLog;
import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.world.woodland.Felling;
import com.jaymoskingdoms.world.woodland.LogHauls;
import com.jaymoskingdoms.world.woodland.TreeStump;
import com.jaymoskingdoms.world.woodland.Trees;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The farmstead lumberjack's own work (Andy's picks l1 and l2, 2026-12-10). Homesteads gives the trade and its Wood Work
 * Log; the work is ours.
 * <ul>
 * <li><b>Fells and replants</b> (l1): of a morning, {@link #PER_DAY} wild trees a day near the farmstead, felled the way a
 * town's woodcutter fells (notch, warning shout, back-cut: {@link Trees#chop}, {@link Felling}), the stump grubbed out and
 * a sapling planted where it stood, the logs carried home in an armful. Never a tree on a realm's land
 * ({@link Theft#lawAt}) or a player's homestead ({@link Homesteads#ownerAt}), never a druid grove's ({@link Groves#isGrove}),
 * never one with a hive or nest on it, never a young one or a building's beams (only trees with living leaves).</li>
 * <li><b>The woodpile</b> (l2): what the lumberjack brings home is stacked as real logs on their sides beside the work log
 * ({@link #PILE_CELLS} of them), where it can be seen; the rest goes in the farmstead's chests. A neighbour fetching
 * firewood ({@link Routines}' FIREWOOD) takes a log off the nearest pile and pays the lumberjack for it out of their own purse
 * ({@link #buy}); with no coin, or the lumberjack not about, they go to the woods as before. The bench work (cutting planks and
 * sticks) is TownWork's.</li>
 * </ul>
 */
public final class Lumberjacks {
	/** Trees felled a day; only of a morning. */
	static final int PER_DAY = 2;
	static final long FELL_FROM = 1000L, FELL_TO = 6000L;
	/** Trees sought this far round the farmstead's middle. */
	static final int RANGE = 32;
	static final int EVERY = 4;
	static final double REACH = 3.2, ARRIVE = 2.0, WALK = 0.6;
	static final int CHOP_TICKS = 12, FELL_WAIT = 40, WARN_TICKS = 30, WARNINGS = 3, GIVE_UP = 1200;
	static final double WARN_RANGE = 24.0;
	/** The pile: this many logs, three along and two high. */
	static final int PILE_CELLS = 6;
	/** What a neighbour pays for a log off the pile (thousandths of an emerald). */
	static final long LOG_PRICE = 100L;
	static final int LINES = 3;

	private static final int FIND = 0, WALK_TO = 1, CHOP = 2, FALLEN = 3, HOME = 4, HAUL = 5;

	private static final class Job {
		int phase = FIND;
		BlockPos base;
		@Nullable Direction notch;
		boolean backCut, warned;
		@Nullable BlockState sapling;
		long next, started;
		final List<ItemStack> bag = new ArrayList<>();
		final Set<BlockPos> skip = new HashSet<>();
		/** The tree they've felled, lying whole, and their carrying it home ({@link LogHauls}). */
		@Nullable FallingTree felled;
		LogHauls.@Nullable Haul haul;
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();
	/** Trees felled today, by lumberjack: [day, count]. */
	private static final Map<UUID, long[]> FELLED = new HashMap<>();

	/** On the Overworld: each lumberjack's woodpile (its first cell), by their id. Saved. */
	static final AttachmentType<Map<String, BlockPos>> PILES = AttachmentRegistry.create(JaymosKingdoms.id("woodpiles"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	private Lumberjacks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Lumberjacks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			FELLED.clear();
		});
	}

	/** {@code v} is out felling or carrying logs home. */
	public static boolean busy(Villager v) {
		Job j = JOBS.get(v.getUUID());
		return j != null && j.phase != FIND;
	}

	/** (Hails) What {@code v} says while felling, else null. */
	static @Nullable Component line(ServerLevel level, Villager v) {
		return busy(v) ? Component.translatable("hail.jaymoskingdoms.doing.fell." + level.getRandom().nextInt(LINES)) : null;
	}

	// ---- the day ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		long day = Festivals.day(level);
		Set<UUID> seen = new HashSet<>();
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (v.isBaby() || HomesteadTrades.of(v) != HomesteadTrades.LUMBERJACK) {
					continue;
				}
				seen.add(v.getUUID());
				Job j = JOBS.get(v.getUUID());
				if (j == null) {
					long[] done = FELLED.get(v.getUUID());
					int today = done != null && done[0] == day ? (int) done[1] : 0;
					if (t < FELL_FROM || t >= FELL_TO || today >= PER_DAY || !free(v) || now % 100 != 0) {
						continue;
					}
					j = new Job();
					j.started = now;
					JOBS.put(v.getUUID(), j);
				}
				if (!step(level, s, v, j, now, day) || j.phase != HAUL && now - j.started > GIVE_UP * 4L) {
					end(level, s, v, j);
				}
			}
		}
		JOBS.keySet().removeIf(id -> !seen.contains(id));
	}

	private static boolean free(Villager v) {
		return Routines.idle(v) && !Routines.busy(v) && !Meals.eating(v) && !SteadingTrips.away(v) && !v.isSleeping() && !Downed.isDowned(v);
	}

	/** One think at it: false once the job is over. */
	private static boolean step(ServerLevel level, Steadings.Steading s, Villager v, Job j, long now, long day) {
		if (j.phase == HAUL) {
			LogHauls.Haul haul = j.haul;
			if (haul != null && LogHauls.going(haul)) {
				return true;
			}
			j.haul = null;
			if (haul != null && haul.end() == LogHauls.End.HOME) {
				// (sawn up by the woodpile: stacked)
				unload(level, s, v, j);
				return false;
			}
			if (j.bag.isEmpty()) {
				return false;
			}
			// (sawn up where it lay: the armful home as ever)
			ErrandWork.hold(v, firstLog(j.bag));
			j.phase = HOME;
			j.started = now;
			walk(v, home(level, s, v));
			return true;
		}
		if (Downed.isDowned(v) || v.isSleeping() || v.hurtTime > 0 && j.phase != HOME) {
			return j.phase == HOME;
		}
		switch (j.phase) {
			case FIND -> {
				j.base = tree(level, s.faction().seat(), j.skip);
				if (j.base == null) {
					// (none fit to fell today: none tomorrow either till one grows)
					FELLED.put(v.getUUID(), new long[] {day, PER_DAY});
					return false;
				}
				ErrandWork.hold(v, HomesteadTrades.LUMBERJACK.tool());
				j.phase = WALK_TO;
				j.next = now;
				walk(v, j.base);
				return true;
			}
			case WALK_TO -> {
				if (!level.getBlockState(j.base).is(BlockTags.LOGS)) {
					j.phase = FIND;
					return true;
				}
				if (v.getEyePosition().distanceToSqr(Vec3.atCenterOf(j.base)) <= REACH * REACH) {
					v.getNavigation().stop();
					v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					j.sapling = Gatherers.sapling(ChoppedLog.real(level, j.base, level.getBlockState(j.base)));
					j.notch = Felling.clearSide(level, j.base, 8);
					j.backCut = Felling.share(level, j.base) >= Gatherers.NOTCH_SHARE;
					j.phase = CHOP;
					j.next = now + CHOP_TICKS;
					return true;
				}
				if (now - j.started > GIVE_UP) {
					j.skip.add(j.base);
					j.started = now;
					j.phase = FIND;
					return true;
				}
				if (now % 20 == 0 || v.getNavigation().isDone()) {
					walk(v, j.base);
				}
				return true;
			}
			case CHOP -> {
				v.getLookControl().setLookAt(j.base.getX() + 0.5, j.base.getY() + 1.0, j.base.getZ() + 0.5);
				if (now < j.next) {
					return true;
				}
				if (!j.warned && Felling.nextFells(level, j.base, 1)) {
					j.warned = true;
					Speech.say(level, v, Component.translatable("felling.jaymoskingdoms.warn." + level.getRandom().nextInt(WARNINGS)), Speech.YELLOW, WARN_RANGE);
					j.next = now + WARN_TICKS;
					return true;
				}
				Direction side = j.notch == null ? null : j.backCut ? j.notch.getOpposite() : j.notch;
				// (it comes down whole, to be carried home: LogHauls)
				int logs = Trees.chop(level, j.base, v, new ItemStack(Items.IRON_AXE), null, side);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (logs > 0) {
					j.felled = LogHauls.felled(level, j.base, v);
				}
				if (logs < 0) {
					j.skip.add(j.base);
					j.phase = FIND;
					return true;
				}
				if (logs == 0) {
					if (!j.backCut && j.notch != null && Felling.share(level, j.base) >= Gatherers.NOTCH_SHARE) {
						j.backCut = true;
					}
					j.next = now + CHOP_TICKS;
					return true;
				}
				j.phase = FALLEN;
				j.next = now + FELL_WAIT;
				return true;
			}
			case FALLEN -> {
				if (now < j.next) {
					return true;
				}
				// (the stump grubbed out, its sticks taken, and a sapling where the tree stood)
				if (level.getBlockState(j.base).is(TreeStump.BLOCK)) {
					level.destroyBlock(j.base, false, v);
					j.bag.add(new ItemStack(Items.STICK, TreeStump.STICKS));
				}
				if (j.sapling != null && level.getBlockState(j.base).isAir() && j.sapling.canSurvive(level, j.base)) {
					level.setBlock(j.base, j.sapling, Block.UPDATE_ALL);
					level.playSound(null, j.base, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
				}
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				long[] done = FELLED.computeIfAbsent(v.getUUID(), id -> new long[] {day, 0});
				if (done[0] != day) {
					done[0] = day;
					done[1] = 0;
				}
				done[1]++;
				FallingTree felled = j.felled;
				j.felled = null;
				if (felled != null && felled.isAlive()) {
					// (Andy's log-carry pick n1) the tree home whole, on the shoulder, with a neighbour, or dragged; sawn up by the woodpile
					ErrandWork.letGo(v);
					j.haul = LogHauls.haul(level, v, felled, () -> home(level, s, v), j.bag::add);
					j.phase = HAUL;
					j.started = now;
					return true;
				}
				// (an armful, home)
				ErrandWork.hold(v, firstLog(j.bag));
				j.phase = HOME;
				j.started = now;
				walk(v, home(level, s, v));
				return true;
			}
			case HOME -> {
				BlockPos to = home(level, s, v);
				if (v.position().distanceToSqr(Vec3.atBottomCenterOf(to)) <= ARRIVE * ARRIVE * 4 || now - j.started > GIVE_UP) {
					unload(level, s, v, j);
					return false;
				}
				if (now % 20 == 0 || v.getNavigation().isDone()) {
					walk(v, to);
				}
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	private static void end(ServerLevel level, Steadings.Steading s, Villager v, Job j) {
		JOBS.remove(v.getUUID());
		LogHauls.cancel(j.haul);
		if (!j.bag.isEmpty()) {
			unload(level, s, v, j);
		}
		ErrandWork.letGo(v);
	}

	/** Home with an armful: the pile topped up, the rest in the chests (or their pockets, with no room). */
	private static void unload(ServerLevel level, Steadings.Steading s, Villager v, Job j) {
		BlockPos pile = pile(level, v);
		for (ItemStack stack : j.bag) {
			ItemStack left = stack.copy();
			while (pile != null && !left.isEmpty() && left.is(ItemTags.LOGS) && stack(level, pile, left.getItem())) {
				left.shrink(1);
			}
			if (!left.isEmpty() && Storage.loaded(level, s.faction())) {
				left = Storage.put(level, s.faction(), SolmereConquests.share(level, s.faction(), left));
			}
			if (!left.isEmpty()) {
				NpcPockets.give(level, v, left);
			}
		}
		j.bag.clear();
		ErrandWork.letGo(v);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	private static @Nullable Item firstLog(List<ItemStack> bag) {
		for (ItemStack s : bag) {
			if (s.is(ItemTags.LOGS)) {
				return s.getItem();
			}
		}
		return Items.OAK_LOG;
	}

	/** Where it goes: their pile, else their work log, else the farmstead's middle. */
	private static BlockPos home(ServerLevel level, Steadings.Steading s, Villager v) {
		BlockPos pile = pile(level, v);
		if (pile != null) {
			return pile;
		}
		return v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE).filter(g -> g.dimension() == level.dimension())
			.map(GlobalPos::pos).orElse(s.faction().seat());
	}

	private static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, (float) WALK, 1);
	}

	// ---- which trees ----------------------------------------------------------------------------------------------------

	/** The nearest wild tree round {@code centre} that they may fell (see the class notes), or null. */
	private static @Nullable BlockPos tree(ServerLevel level, BlockPos centre, Set<BlockPos> skip) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -RANGE; dx <= RANGE; dx += 2) {
			for (int dz = -RANGE; dz <= RANGE; dz += 2) {
				BlockPos column = centre.offset(dx, 0, dz);
				if (!Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
				if (!level.getBlockState(top).is(BlockTags.LOGS)) {
					continue;
				}
				BlockPos base = top;
				while (level.getBlockState(base.below()).is(BlockTags.LOGS) && top.getY() - base.getY() < 40) {
					base = base.below();
				}
				double d = base.distSqr(centre);
				if (d >= bestD || skip.contains(base) || !level.getBlockState(base.below()).is(BlockTags.DIRT) || !wild(level, top)
					|| !mayFell(level, base)) {
					continue;
				}
				bestD = d;
				best = base;
			}
		}
		return best;
	}

	/** No realm's land, no player's homestead, no druid's grove, not young, and no hive or nest on it. */
	static boolean mayFell(ServerLevel level, BlockPos base) {
		if (Theft.lawAt(level, base) != null || Homesteads.ownerAt(level, base) != null || Groves.isGrove(level, base)
			|| Trees.young(level.getServer(), base)) {
			return false;
		}
		for (BlockPos log : Gatherers.trunk(level, base)) {
			for (Direction d : Direction.values()) {
				BlockState there = level.getBlockState(log.relative(d));
				if (there.is(BlockTags.BEEHIVES) || nest(there)) {
					return false;
				}
			}
		}
		return true;
	}

	/** A bird's or a beast's nest (another mod's, by name: a nest, an egg). */
	private static boolean nest(BlockState state) {
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.contains("nest") || path.endsWith("_egg") || state.is(Blocks.TURTLE_EGG);
	}

	/** Living leaves round the top of a trunk (grown, not placed: a building's logs aren't a tree). */
	private static boolean wild(ServerLevel level, BlockPos top) {
		for (BlockPos q : BlockPos.betweenClosed(top.offset(-2, -2, -2), top.offset(2, 2, 2))) {
			BlockState state = level.getBlockState(q);
			if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
				return true;
			}
		}
		return false;
	}

	// ---- the woodpile -----------------------------------------------------------------------------------------------------

	private static Map<String, BlockPos> piles(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(PILES, Map.of());
	}

	/** {@code v}'s woodpile, set out beside their work log the first time it's wanted; null if there's nowhere for one. */
	static @Nullable BlockPos pile(ServerLevel level, Villager v) {
		BlockPos at = piles(level.getServer()).get(v.getUUID().toString());
		if (at != null) {
			return at;
		}
		BlockPos site = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE).filter(g -> g.dimension() == level.dimension())
			.map(GlobalPos::pos).orElse(null);
		if (site == null || !Loaded.made(level, site.offset(-4, 0, -4), site.offset(4, 0, 4))) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-3, -1, -3), site.offset(3, 1, 3))) {
			if (room(level, p)) {
				Map<String, BlockPos> all = new HashMap<>(piles(level.getServer()));
				all.put(v.getUUID().toString(), p.immutable());
				Factions.level(level.getServer()).setAttached(PILES, Map.copyOf(all));
				return p.immutable();
			}
		}
		return null;
	}

	/** Three cells along x from {@code p}, two high, all open, on firm ground, none of them the work log's. */
	private static boolean room(ServerLevel level, BlockPos p) {
		for (int i = 0; i < 3; i++) {
			BlockPos c = p.east(i);
			if (!level.getBlockState(c).isAir() || !level.getBlockState(c.above()).isAir()
				|| !level.getBlockState(c.below()).isFaceSturdy(level, c.below(), Direction.UP)) {
				return false;
			}
		}
		return true;
	}

	/** The pile's cells, bottom row first. */
	private static List<BlockPos> cells(BlockPos pile) {
		List<BlockPos> out = new ArrayList<>(PILE_CELLS);
		for (int y = 0; y < 2; y++) {
			for (int i = 0; i < 3; i++) {
				out.add(pile.offset(i, y, 0));
			}
		}
		return out;
	}

	/** A log laid on the pile (on its side), if there's an open cell. */
	private static boolean stack(ServerLevel level, BlockPos pile, Item log) {
		if (!(log instanceof net.minecraft.world.item.BlockItem bi) || !(bi.getBlock() instanceof RotatedPillarBlock)) {
			return false;
		}
		for (BlockPos c : cells(pile)) {
			if (level.getBlockState(c).isAir() && (c.getY() == pile.getY() || level.getBlockState(c.below()).is(BlockTags.LOGS))) {
				level.setBlock(c, bi.getBlock().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), Block.UPDATE_ALL);
				level.playSound(null, c, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.7F, 0.9F);
				return true;
			}
		}
		return false;
	}

	/** The nearest pile within {@code reach} of {@code from} with a log on it, not {@code buyer}'s own; its owner's id and cell. */
	static Map.@Nullable Entry<UUID, BlockPos> pileNear(ServerLevel level, BlockPos from, double reach, Villager buyer) {
		Map.Entry<UUID, BlockPos> best = null;
		double bestD = reach * reach;
		for (Map.Entry<String, BlockPos> e : piles(level.getServer()).entrySet()) {
			UUID owner = UUID.fromString(e.getKey());
			double d = e.getValue().distSqr(from);
			if (owner.equals(buyer.getUUID()) || d >= bestD || !Loaded.made(level, e.getValue()) || top(level, e.getValue()) == null) {
				continue;
			}
			best = Map.entry(owner, e.getValue());
			bestD = d;
		}
		return best;
	}

	/** The highest log on the pile at {@code pile}, or null if it's bare. */
	private static @Nullable BlockPos top(ServerLevel level, BlockPos pile) {
		List<BlockPos> cells = cells(pile);
		for (int i = cells.size() - 1; i >= 0; i--) {
			if (level.getBlockState(cells.get(i)).is(BlockTags.LOGS)) {
				return cells.get(i);
			}
		}
		return null;
	}

	/** Whether {@code at} is one of the piles' cells. */
	static boolean isPile(ServerLevel level, @Nullable BlockPos at) {
		if (at == null) {
			return false;
		}
		for (BlockPos p : piles(level.getServer()).values()) {
			if (cells(p).contains(at)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (l2) {@code buyer} takes a log off the pile at {@code pile} and pays its lumberjack for it from their own purse; the log,
	 * or empty if they can't pay or the lumberjack isn't about to be paid.
	 */
	static ItemStack buy(ServerLevel level, Villager buyer, BlockPos pile) {
		UUID owner = null;
		BlockPos origin = null;
		for (Map.Entry<String, BlockPos> e : piles(level.getServer()).entrySet()) {
			if (cells(e.getValue()).contains(pile) || e.getValue().equals(pile)) {
				owner = UUID.fromString(e.getKey());
				origin = e.getValue();
			}
		}
		if (owner == null || !(level.getEntity(owner) instanceof Villager seller) || !seller.isAlive()) {
			return ItemStack.EMPTY;
		}
		BlockPos log = top(level, origin);
		if (log == null || NpcPockets.purse(level, buyer) < LOG_PRICE) {
			return ItemStack.EMPTY;
		}
		ItemStack got = new ItemStack(level.getBlockState(log).getBlock().asItem());
		if (NpcPockets.pay(level, buyer, seller, LOG_PRICE) <= 0) {
			return ItemStack.EMPTY;
		}
		level.setBlock(log, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		level.playSound(null, log, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 0.6F, 1.1F);
		return got;
	}

	/** The first cell of the pile at {@code origin} with a log on top, for a buyer to walk to. */
	static @Nullable BlockPos takeFrom(ServerLevel level, BlockPos origin) {
		return top(level, origin);
	}
}
