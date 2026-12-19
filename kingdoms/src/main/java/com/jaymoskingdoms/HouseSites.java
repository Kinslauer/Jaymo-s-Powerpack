package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * A commissioned house's site ({@link HouseOrders}): the crate by the stakes the crew take materials from (any wood or
 * stone does: logs or planks, cobblestone, stone or bricks; the crew cut and shape it), materials bought from the town
 * carted to it, the trees in the way felled (their logs into the crate), the crew's camp at a far site (tents, beds, a
 * fire, where they sleep), the chunks kept loaded while the crew work away from their town, and the groundwork once the
 * house stands (the yard banked into the land round it, a path to the nearest road), or the taking down of a house called
 * off.
 */
final class HouseSites {
	/** How far round the house the yard is banked into the land, a block's rise or fall a ring. */
	static final int YARD = 3;
	/** The furthest a road is looked for from the door; with none, the path runs this far out. */
	static final int ROAD_SEARCH = 48, SHORT_PATH = 6;
	/** A camp's tents (at most), how far out from the house they're pitched, and how near the site a builder sleeps in them. */
	static final int TENTS = 3, CAMP_NEAR = 4, CAMP_FAR = 9;
	static final double CAMP_REACH = 96.0;
	/** Out of materials: how long before the crate is looked in again (ticks). */
	static final long WAIT_TICKS = Construction.WAIT_TICKS;
	/** Most carted to the crate a round, each kind. */
	static final int CART = 32;
	/** The biggest tree felled at once (blocks). */
	static final int TREE_MOST = 320;
	/**
	 * Chunks kept loaded round the site, the storehouse and each builder (radius: the chunks within it less two are the
	 * ones whose folk move, so 2 keeps just a builder's own).
	 */
	static final int SITE_RADIUS = 4, DEPOT_RADIUS = 3, BUILDER_RADIUS = 2;
	private static final TicketType KEEP = new TicketType(60L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/**
	 * (Andy's audit pick 1) The land is kept loaded only while a player is this near (blocks, sideways): with nobody about,
	 * the tickets lapse and the town and site rest like any other land, and the work goes on when someone comes back.
	 */
	static final double KEEP_NEAR = 128.0;

	private static final Map<String, Long> WAITING = new HashMap<>();
	private static final Map<UUID, BlockPos> CAMPED = new HashMap<>();
	private static final Map<String, List<BlockPos>> PATHS = new HashMap<>();

	private HouseSites() {
	}

	static void clear() {
		WAITING.clear();
		CAMPED.clear();
		PATHS.clear();
	}

	// ---- waiting on materials -------------------------------------------------------------------------------------

	static boolean waiting(HouseOrders.Order o, long now) {
		return WAITING.getOrDefault(o.id, 0L) > now;
	}

	static void waitFor(HouseOrders.Order o, long now) {
		WAITING.put(o.id, now + WAIT_TICKS);
	}

	static void stopWaiting(HouseOrders.Order o) {
		WAITING.remove(o.id);
	}

	// ---- loaded land ------------------------------------------------------------------------------------------------

	/**
	 * While {@code o} is being built, its town at peace, a player near and it isn't stalled waiting on materials: its site
	 * and the storehouse stay loaded.
	 */
	static void keep(ServerLevel level, Faction f, HouseOrders.Order o) {
		if (!Economy.atPeace(level.getServer(), f) || waiting(o, level.getGameTime())) {
			return;
		}
		BlockPos depot = Builders.depot(f);
		if (!playerNear(level, middle(o)) && !playerNear(level, depot)) {
			return;
		}
		keepSite(level, o);
		level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(depot), DEPOT_RADIUS);
	}

	/** {@code o}'s site stays loaded (groundwork, teardown, building), while a player is near. */
	static void keepSite(ServerLevel level, HouseOrders.Order o) {
		BlockPos middle = middle(o);
		if (playerNear(level, middle)) {
			level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(middle), SITE_RADIUS);
		}
	}

	/**
	 * A builder on commission {@code o} (null: abed at home with one on) keeps the land round him loaded, so the walk to a
	 * far site never stops: while he's awake and a player is near him or near the site he's working for.
	 */
	static void keepBuilder(ServerLevel level, Worker b, HouseOrders.@Nullable Order o) {
		if (b.ticksAlive() % 20 == 0 && !b.mob().isSleeping()
			&& (playerNear(level, b.blockPosition()) || o != null && playerNear(level, middle(o)))) {
			level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(b.blockPosition()), BUILDER_RADIUS);
		}
	}

	private static BlockPos middle(HouseOrders.Order o) {
		return new BlockPos((o.min.getX() + o.max.getX()) / 2, o.min.getY(), (o.min.getZ() + o.max.getZ()) / 2);
	}

	/** Whether a player (not a spectator) is within {@link #KEEP_NEAR} of {@code pos} sideways, in {@code level}. */
	private static boolean playerNear(ServerLevel level, BlockPos pos) {
		for (net.minecraft.server.level.ServerPlayer player : level.players()) {
			double dx = player.getX() - (pos.getX() + 0.5), dz = player.getZ() - (pos.getZ() + 0.5);
			if (!player.isSpectator() && dx * dx + dz * dz <= KEEP_NEAR * KEEP_NEAR) {
				return true;
			}
		}
		return false;
	}

	// ---- the crate ----------------------------------------------------------------------------------------------------

	private static @Nullable Container crate(ServerLevel level, HouseOrders.Order o) {
		if (o.crate == null || !Loaded.made(level, o.crate)) {
			return null;
		}
		return level.getBlockEntity(o.crate) instanceof Container c ? c : null;
	}

	/** Eighths of a raw item {@code stack} is worth paying in {@code raw} (0: not of its kind). */
	static int eighths(ItemStack stack, Item raw) {
		if (raw == Items.COBBLESTONE) {
			boolean stone = stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(ItemTags.STONE_CRAFTING_MATERIALS) || stack.is(ItemTags.STONE_BRICKS)
				|| stack.is(Items.STONE) || stack.is(Items.BRICKS) || stack.is(Items.SMOOTH_STONE) || stack.is(Items.MOSSY_COBBLESTONE) || stack.is(Items.DEEPSLATE)
				|| stack.is(Items.ANDESITE) || stack.is(Items.DIORITE) || stack.is(Items.GRANITE) || stack.is(Items.TUFF);
			return stone ? Materials.WHOLE : 0;
		}
		if (stack.is(ItemTags.LOGS)) {
			return Materials.WHOLE;
		}
		return stack.is(ItemTags.PLANKS) ? Materials.WHOLE / 4 : 0;
	}

	/**
	 * Takes up to {@code amount} of {@code raw}'s worth out of {@code o}'s crate, of any block of its kind (four planks a
	 * log); returns it as {@code raw} (empty if there's none).
	 */
	static ItemStack take(ServerLevel level, HouseOrders.Order o, Item raw, int amount) {
		Container c = crate(level, o);
		if (c == null) {
			return ItemStack.EMPTY;
		}
		int want = amount * Materials.WHOLE, got = 0;
		for (int slot = 0; slot < c.getContainerSize() && got < want; slot++) {
			ItemStack stack = c.getItem(slot);
			int per = stack.isEmpty() ? 0 : eighths(stack, raw);
			if (per == 0) {
				continue;
			}
			int n = Math.min(stack.getCount(), (want - got + per - 1) / per);
			c.removeItem(slot, n);
			got += n * per;
		}
		if (got > 0) {
			c.setChanged();
		}
		return got == 0 ? ItemStack.EMPTY : new ItemStack(raw, (got + Materials.WHOLE - 1) / Materials.WHOLE);
	}

	/** How much of {@code raw}'s worth (whole) is in the crate. */
	static int stock(ServerLevel level, HouseOrders.Order o, Item raw) {
		Container c = crate(level, o);
		int eighths = 0;
		if (c != null) {
			for (int slot = 0; slot < c.getContainerSize(); slot++) {
				ItemStack stack = c.getItem(slot);
				eighths += stack.isEmpty() ? 0 : eighths(stack, raw) * stack.getCount();
			}
		}
		return eighths / Materials.WHOLE;
	}

	/** Puts {@code stack} into {@code o}'s crate; what doesn't fit is dropped beside it. */
	static void giveBack(ServerLevel level, HouseOrders.Order o, ItemStack stack) {
		ItemStack left = into(crate(level, o), stack);
		if (!left.isEmpty()) {
			BlockPos at = o.crate != null ? o.crate.above() : o.origin.above();
			Block.popResource(level, at, left);
		}
	}

	/**
	 * A builder's load out of the crate at {@code at} whose order is gone from the book (called off, done, dropped): back
	 * into that crate; if the crate's gone, to its {@code owner} if they're on, else left where it stood. What doesn't fit
	 * in the crate is dropped beside it.
	 */
	static void giveBack(ServerLevel level, BlockPos at, @Nullable UUID owner, ItemStack stack) {
		Container c = Loaded.made(level, at) && level.getBlockEntity(at) instanceof Container x ? x : null;
		ItemStack left = into(c, stack);
		if (left.isEmpty()) {
			return;
		}
		ServerPlayer player = c == null && owner != null ? level.getServer().getPlayerList().getPlayer(owner) : null;
		if (player != null) {
			if (!player.getInventory().add(left)) {
				player.drop(left, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			return;
		}
		Block.popResource(level, at.above(), left);
	}

	/** Puts what it can of {@code stack} into {@code c} (null: nothing); returns what's left. */
	private static ItemStack into(@Nullable Container c, ItemStack stack) {
		ItemStack left = stack.copy();
		if (c != null) {
			for (int slot = 0; slot < c.getContainerSize() && !left.isEmpty(); slot++) {
				ItemStack there = c.getItem(slot);
				if (there.isEmpty()) {
					c.setItem(slot, left.split(Math.min(left.getCount(), left.getMaxStackSize())));
				} else if (ItemStack.isSameItemSameComponents(there, left) && there.getCount() < there.getMaxStackSize()) {
					int n = Math.min(left.getCount(), there.getMaxStackSize() - there.getCount());
					there.grow(n);
					left.shrink(n);
				}
			}
			c.setChanged();
		}
		return left;
	}

	/**
	 * Materials bought from the town go to the crate as they're needed (carted, as the town's own goods are): what's
	 * still to lay, less what's on the pile and in the crate, a cart a round, and never more than was bought: once the
	 * worth carted ({@code delivered}) reaches what was paid ({@code goods}), reckoned at the worth of the raw item the bill
	 * was priced in, the stores send no more (what's taken out of the crate is the owner's to bring back). A gift house's
	 * materials are the town's, without a bill. True if anything changed.
	 */
	static boolean deliver(ServerLevel level, Faction f, HouseOrders.Order o) {
		if (!o.buy || o.crate == null || !Storage.loaded(level, f) || crate(level, o) == null) {
			return false;
		}
		Works.Project p = HouseOrders.project(level.getServer(), o);
		if (p == null) {
			return false;
		}
		Map<Item, Integer> needs = new HashMap<>(Construction.remaining(level, f, p));
		int fill = Construction.fillLeft(level, f, p);
		if (fill > 0) {
			needs.merge(Items.COBBLESTONE, fill, Integer::sum);
		}
		boolean changed = false;
		for (var e : needs.entrySet()) {
			int want = Math.min(CART, e.getValue() - stock(level, o, e.getKey()));
			long worth = Math.max(1L, Economy.worth(level.getServer(), e.getKey()));
			if (!o.gift) {
				// (no more than what's left of the bill buys: a part load if that's all)
				want = (int)Math.min(want, Math.max(0L, o.goods - o.delivered) / worth);
			}
			if (want <= 0) {
				continue;
			}
			ItemStack load = Storage.take(level, f, Materials.accepts(e.getKey()), want);
			if (load.isEmpty()) {
				HouseOrders.outOf(level.getServer(), o, e.getKey());
				continue;
			}
			o.delivered = Math.min(o.goods, o.delivered + worth * load.getCount());
			giveBack(level, o, load);
			changed = true;
		}
		if (changed && o.crate != null) {
			level.playSound(null, o.crate, SoundEvents.BARREL_CLOSE, SoundSource.NEUTRAL, 0.6F, 0.9F);
			stopWaiting(o);
		}
		return changed;
	}

	// ---- staking, the camp ------------------------------------------------------------------------------------------

	/** The foreman staked {@code o}'s site: the crate by the stakes, a camp if it's far, and the owner is told. */
	static void staked(ServerLevel level, Faction f, HouseOrders.Order o, Planner.Layout l) {
		pitch(level, f, o, l);
		HouseOrders.staked(level.getServer(), o);
	}

	/** The crate (and, far from town, the crew's camp) set up by {@code o}'s site. */
	static void pitch(ServerLevel level, Faction f, HouseOrders.Order o, Planner.Layout l) {
		if (crate(level, o) == null) {
			BlockPos at = ring(level, l, 2, Builders.depot(f), Set.of());
			if (at != null) {
				level.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
				// (the crate is the owner's: what's in it is theirs to put in and take out)
				Placed.placed(o.owner, level, at, Blocks.BARREL.defaultBlockState());
				o.crate = at;
			}
		}
		if (o.far && o.camp.isEmpty()) {
			camp(level, f, o, l);
		}
		HouseOrders.save(level.getServer());
	}

	/**
	 * A free spot on the ground {@code dist} blocks out round the layout's footprint, nearest {@code toward} (solid below,
	 * two blocks of air, dry), not one of {@code used}; null if none.
	 */
	private static @Nullable BlockPos ring(ServerLevel level, Planner.Layout l, int dist, BlockPos toward, Set<BlockPos> used) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		int x0 = l.min().getX() - dist, z0 = l.min().getZ() - dist, x1 = l.max().getX() + dist, z1 = l.max().getZ() + dist;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				if (x != x0 && x != x1 && z != z0 && z != z1) {
					continue;
				}
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				if (used.contains(at) || !open(level, at) || Math.abs(at.getY() - l.min().getY()) > 3) {
					continue;
				}
				double d = at.distSqr(toward);
				if (d < bestD) {
					bestD = d;
					best = at;
				}
			}
		}
		return best;
	}

	private static boolean open(ServerLevel level, BlockPos at) {
		BlockState below = level.getBlockState(at.below());
		return level.getBlockState(at).canBeReplaced() && level.getBlockState(at.above()).canBeReplaced() && level.getFluidState(at).isEmpty()
			&& below.isSolid() && below.getFluidState().isEmpty() && !Placed.any(level, at.below());
	}

	/** Tents (one a builder, up to {@link #TENTS}), each with a bed, and a fire, round a far site. */
	private static void camp(ServerLevel level, Faction f, HouseOrders.Order o, Planner.Layout l) {
		int tents = Math.max(1, Math.min(TENTS, Builders.crewCount(f)));
		Set<BlockPos> used = new HashSet<>();
		for (int dist = CAMP_NEAR; dist <= CAMP_FAR && o.beds.size() < tents; dist++) {
			for (int tries = 0; tries < 8 && o.beds.size() < tents; tries++) {
				BlockPos at = ring(level, l, dist, l.center().offset(dist * 7 * (tries % 3 - 1), 0, dist * 7 * (tries / 3 - 1)), used);
				if (at == null) {
					break;
				}
				used.add(at);
				Direction front = Direction.getApproximateNearest(l.center().getX() - at.getX(), 0, l.center().getZ() - at.getZ());
				if (front.getAxis().isVertical()) {
					front = Direction.NORTH;
				}
				Map<BlockPos, BlockState> tent = tent(at.below(), front);
				if (tent.keySet().stream().allMatch(p -> level.getBlockState(p).canBeReplaced() && level.getFluidState(p).isEmpty() && !overlaps(l, p))
					&& firm(level, at.below(), front)) {
					for (var e : tent.entrySet()) {
						level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_ALL);
						o.camp.add(e.getKey().immutable());
					}
					o.beds.add(at.immutable());
					for (int dx = -2; dx <= 2; dx++) {
						for (int dz = -2; dz <= 2; dz++) {
							used.add(at.offset(dx, 0, dz));
						}
					}
				}
			}
		}
		if (!o.beds.isEmpty()) {
			BlockPos first = o.beds.getFirst();
			for (Direction way : Direction.Plane.HORIZONTAL) {
				BlockPos fire = first.relative(way, 3);
				fire = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fire);
				if (open(level, fire) && !overlaps(l, fire) && !o.camp.contains(fire)) {
					level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
					o.camp.add(fire.immutable());
					o.fire = fire.immutable();
					break;
				}
			}
			level.playSound(null, first, SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 1.0F, 0.9F);
		}
	}

	/** The 3 x 3 under a tent is solid ground, nobody's build. */
	private static boolean firm(ServerLevel level, BlockPos ground, Direction front) {
		Direction side = front.getClockWise();
		for (int d = -1; d <= 1; d++) {
			for (int e = -1; e <= 1; e++) {
				BlockPos p = ground.relative(front, d).relative(side, e);
				if (!level.getBlockState(p).isSolid() || Placed.any(level, p)) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean overlaps(Planner.Layout l, BlockPos p) {
		return p.getX() >= l.min().getX() - 1 && p.getX() <= l.max().getX() + 1 && p.getZ() >= l.min().getZ() - 1 && p.getZ() <= l.max().getZ() + 1;
	}

	/** A crew's tent over the ground block {@code ground}, its open end to {@code front}: wool sides and ridge, a closed back, a bed. */
	private static Map<BlockPos, BlockState> tent(BlockPos ground, Direction front) {
		Direction side = front.getClockWise();
		BlockState wall = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState(), ridge = Blocks.WOOL.pick(DyeColor.BROWN).defaultBlockState();
		Map<BlockPos, BlockState> out = new HashMap<>();
		for (int d = -1; d <= 1; d++) {
			BlockPos row = ground.relative(front, d);
			for (int y = 1; y <= 2; y++) {
				out.put(row.relative(side, 1).above(y), wall);
				out.put(row.relative(side, -1).above(y), wall);
			}
			out.put(row.above(3), ridge);
		}
		BlockPos back = ground.relative(front, -1);
		out.put(back.above(1), wall);
		out.put(back.above(2), wall);
		BlockState bed = Blocks.BED.pick(DyeColor.BROWN).defaultBlockState().setValue(BedBlock.FACING, front.getOpposite());
		out.put(ground.above(1), bed.setValue(BedBlock.PART, BedPart.HEAD));
		out.put(ground.relative(front, 1).above(1), bed.setValue(BedBlock.PART, BedPart.FOOT));
		return out;
	}

	/** The camp struck (the crate stays: it's the owner's). */
	static void strike(ServerLevel level, HouseOrders.Order o) {
		// (the bed's foot first, so its head comes away without dropping a bed)
		for (int i = o.camp.size() - 1; i >= 0; i--) {
			BlockPos p = o.camp.get(i);
			if (Loaded.made(level, p)) {
				BlockState s = level.getBlockState(p);
				if (s.is(BlockTags.WOOL) || s.is(BlockTags.BEDS) || s.is(Blocks.CAMPFIRE)) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
				}
			}
		}
		CAMPED.values().removeIf(o.beds::contains);
		o.camp.clear();
		o.beds.clear();
		WAITING.remove(o.id);
	}

	// ---- nights at camp ------------------------------------------------------------------------------------------------

	/** {@code faction}'s builders have a commission under way. */
	private static boolean busy(net.minecraft.server.MinecraftServer server, int faction) {
		for (HouseOrders.Order o : HouseOrders.all(server).values()) {
			if (o.faction == faction && o.stage == HouseOrders.BUILDING) {
				return true;
			}
		}
		return false;
	}

	/** The camp {@code w} sleeps at tonight: a far commission of his town's, being built, near him. */
	private static HouseOrders.@Nullable Order campOf(ServerLevel level, Worker w) {
		for (HouseOrders.Order o : HouseOrders.all(level.getServer()).values()) {
			if (o.faction == w.factionId() && o.stage == HouseOrders.BUILDING && o.far && !o.beds.isEmpty()
				&& o.origin.distSqr(w.blockPosition()) < CAMP_REACH * CAMP_REACH) {
				return o;
			}
		}
		return null;
	}

	/**
	 * A builder's night at a far site ({@link Workers#step}, {@link Homes#tick}): to a free tent bed (or the fire, with
	 * none left) and asleep till dawn, then up. True while it has the builder (his own bedtime waits).
	 */
	static boolean night(ServerLevel level, Worker w) {
		PathfinderMob mob = w.mob();
		if (!Homes.bedtime(level)) {
			if (mob.isSleeping() && CAMPED.remove(mob.getUUID()) != null) {
				mob.stopSleeping();
			}
			return false;
		}
		if (!Folk.isBuilder(w.role())) {
			return false;
		}
		HouseOrders.Order o = campOf(level, w);
		if (o == null) {
			// (abed at home, with a commission on: asleep, he no longer holds his land loaded (Andy's audit pick 1); a player
			// near loads it anyway, and he's up and off to it at dawn)
			if (busy(level.getServer(), w.factionId())) {
				keepBuilder(level, w, null);
			}
			return false;
		}
		if (mob.isSleeping()) {
			return true;
		}
		BlockPos bed = CAMPED.get(mob.getUUID());
		if (bed == null || !o.beds.contains(bed)) {
			bed = null;
			for (BlockPos b : o.beds) {
				BlockState s = level.getBlockState(b);
				if (s.is(BlockTags.BEDS) && !s.getValue(BedBlock.OCCUPIED) && !CAMPED.containsValue(b)) {
					bed = b;
					break;
				}
			}
			if (bed != null) {
				CAMPED.put(mob.getUUID(), bed);
			}
		}
		BlockPos goal = bed != null ? bed : o.fire.equals(BlockPos.ZERO) ? o.beds.getFirst() : o.fire;
		w.setTask(bed != null ? "going to bed" : "camping");
		if (mob.blockPosition().distSqr(goal) > 4.0) {
			if (mob.tickCount % 20 == 0 || mob.getNavigation().isDone()) {
				mob.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, Construction.WALK_SPEED);
			}
			return true;
		}
		mob.getNavigation().stop();
		if (bed != null) {
			BlockState s = level.getBlockState(bed);
			if (s.is(BlockTags.BEDS) && !s.getValue(BedBlock.OCCUPIED)) {
				mob.startSleeping(bed);
				w.setTask("asleep");
			} else {
				CAMPED.remove(mob.getUUID());
			}
		}
		return true;
	}

	// ---- trees ------------------------------------------------------------------------------------------------------

	static boolean tree(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
	}

	/** Fells the tree {@code at} is part of (logs and leaves joined to it): its logs into {@code o}'s crate, the leaves gone. */
	static void fell(ServerLevel level, HouseOrders.Order o, BlockPos at) {
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		open.add(at.immutable());
		seen.add(at.immutable());
		int logs = 0;
		Item log = null;
		int felled = 0;
		while (!open.isEmpty() && felled < TREE_MOST) {
			BlockPos p = open.poll();
			BlockState s = level.getBlockState(p);
			if (!tree(s) || Placed.any(level, p)) {
				continue;
			}
			if (s.is(BlockTags.LOGS)) {
				logs++;
				log = s.getBlock().asItem();
			}
			if (felled < 8) {
				level.levelEvent(2001, p, Block.getId(s));
			}
			level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
			felled++;
			boolean leaf = !s.is(BlockTags.LOGS);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos q = p.offset(dx, dy, dz);
						// (only down a trunk, never into the ground round it, and no further than a tree reaches; from its
						// leaves only to more leaves, so the next tree's trunk is left standing)
						if (q.getY() >= at.getY() - 1 && Math.abs(q.getX() - at.getX()) <= 8 && Math.abs(q.getZ() - at.getZ()) <= 8
							&& (!leaf || level.getBlockState(q).is(BlockTags.LEAVES)) && seen.add(q)) {
							open.add(q);
						}
					}
				}
			}
		}
		if (log != null && logs > 0) {
			while (logs > 0) {
				int n = Math.min(logs, 64);
				giveBack(level, o, new ItemStack(log, n));
				logs -= n;
			}
		}
		level.playSound(null, at, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
	}

	// ---- groundwork ---------------------------------------------------------------------------------------------------

	/** The yard's columns, ring by ring out from the house. */
	private static List<int[]> yard(HouseOrders.Order o) {
		List<int[]> out = new ArrayList<>();
		for (int r = 1; r <= YARD; r++) {
			int x0 = o.min.getX() - r, z0 = o.min.getZ() - r, x1 = o.max.getX() + r, z1 = o.max.getZ() + r;
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (x == x0 || x == x1 || z == z0 || z == z1) {
						out.add(new int[] {x, z, r});
					}
				}
			}
		}
		return out;
	}

	/** Land the crew may shape for {@code o}'s owner: wild land, or the owner's own homestead (and round a house set in its middle). */
	private static boolean shapeable(ServerLevel level, HouseOrders.Order o, BlockPos at) {
		UUID home = Homesteads.ownerAt(level, at);
		if (home != null) {
			return home.equals(o.owner);
		}
		// (a house round the middle of its owner's homestead: its yard is theirs too, as its plan was)
		BlockPos tent = Homesteads.of(level, o.owner);
		int cx = (o.min.getX() + o.max.getX()) / 2, cz = (o.min.getZ() + o.max.getZ()) / 2;
		if (tent != null && Math.abs(tent.getX() - cx) <= Homesteads.RADIUS && Math.abs(tent.getZ() - cz) <= Homesteads.RADIUS) {
			return true;
		}
		return Factions.at(level.getServer(), level, at) == null;
	}

	/**
	 * One step of {@code o}'s groundwork: a column of the yard banked (no more than a block's rise or fall a ring from the
	 * floor), then a block of path from the door to the nearest road. True when it's all done.
	 */
	static boolean groundwork(ServerLevel level, Faction f, HouseOrders.Order o) {
		List<int[]> yard = yard(o);
		if (o.step < yard.size()) {
			int[] c = yard.get(o.step++);
			bank(level, o, c[0], c[1], c[2]);
			return false;
		}
		List<BlockPos> path = PATHS.computeIfAbsent(o.id, id -> path(level, f, o));
		int i = o.step - yard.size();
		if (i < path.size()) {
			o.step++;
			BlockPos at = path.get(i);
			BlockState s = level.getBlockState(at);
			BlockState above = level.getBlockState(at.above());
			if ((s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.ROOTED_DIRT))
				&& (above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty()) && !Placed.any(level, at) && shapeable(level, o, at)) {
				if (!above.isAir()) {
					level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				level.setBlock(at, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.playSound(null, at, SoundEvents.SHOVEL_FLATTEN.value(), SoundSource.BLOCKS, 0.6F, 1.0F);
			}
			return false;
		}
		PATHS.remove(o.id);
		return true;
	}

	/** Banks yard column {@code (x, z)}, {@code ring} out from the house, toward the floor's height. */
	private static void bank(ServerLevel level, HouseOrders.Order o, int x, int z, int ring) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
		BlockPos ground = top.below();
		BlockState g = level.getBlockState(ground);
		// (round a tree, a road, water or anything built: left as it is)
		if (!Storehouse.ground(g) || Placed.any(level, ground) || !level.getFluidState(top).isEmpty() || tree(level.getBlockState(top))
			|| !shapeable(level, o, ground)) {
			return;
		}
		int floor = o.min.getY();
		int want = Math.clamp(ground.getY(), floor - ring, floor + ring);
		if (ground.getY() > want) {
			for (int y = top.getY(); y > want; y--) {
				BlockPos at = new BlockPos(x, y, z);
				BlockState s = level.getBlockState(at);
				if (!s.isAir() && (Storehouse.ground(s) || s.canBeReplaced() && s.getFluidState().isEmpty()) && !Placed.any(level, at)) {
					level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
			BlockPos now = new BlockPos(x, want, z);
			if (level.getBlockState(now).is(Blocks.DIRT)) {
				level.setBlock(now, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			chips(level, now, g);
		} else if (ground.getY() < want) {
			if (g.is(Blocks.GRASS_BLOCK)) {
				level.setBlock(ground, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			for (int y = ground.getY() + 1; y <= want; y++) {
				BlockPos at = new BlockPos(x, y, z);
				if (!level.getBlockState(at).canBeReplaced()) {
					break;
				}
				level.setBlock(at, (y == want ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			chips(level, new BlockPos(x, want, z), Blocks.DIRT.defaultBlockState());
		}
	}

	private static void chips(ServerLevel level, BlockPos at, BlockState state) {
		level.playSound(null, at, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.5F, 0.9F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 4, 0.3, 0.1, 0.3, 0.05);
	}

	/** The path from the house's door to the nearest road (straight out a few blocks, if there's none near). */
	private static List<BlockPos> path(ServerLevel level, Faction f, HouseOrders.Order o) {
		Planner.Layout l = HouseOrders.layout(level, f, o);
		List<BlockPos> out = new ArrayList<>();
		if (l == null) {
			return out;
		}
		BlockPos door = null;
		Direction outward = null;
		for (Planner.Op op : l.ops()) {
			if (op.state().getBlock() instanceof DoorBlock && op.state().getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				for (Direction way : Direction.Plane.HORIZONTAL) {
					BlockPos n = op.pos().relative(way);
					if (n.getX() < l.min().getX() || n.getX() > l.max().getX() || n.getZ() < l.min().getZ() || n.getZ() > l.max().getZ()) {
						door = op.pos();
						outward = way;
						break;
					}
				}
			}
			if (door != null) {
				break;
			}
		}
		if (door == null) {
			return out;
		}
		BlockPos start = door.relative(outward).below();
		Palette palette = Palette.at(level, f.seat());
		BlockPos road = null;
		double best = Double.MAX_VALUE;
		for (int dx = -ROAD_SEARCH; dx <= ROAD_SEARCH; dx += 2) {
			for (int dz = -ROAD_SEARCH; dz <= ROAD_SEARCH; dz += 2) {
				BlockPos c = new BlockPos(start.getX() + dx, 0, start.getZ() + dz);
				if (!Loaded.made(level, c)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c).below();
				if (Planner.road(level.getBlockState(top), palette)) {
					double d = top.distSqr(start);
					if (d < best) {
						best = d;
						road = top;
					}
				}
			}
		}
		int x = start.getX(), z = start.getZ();
		int tx = road != null ? road.getX() : start.getX() + outward.getStepX() * SHORT_PATH;
		int tz = road != null ? road.getZ() : start.getZ() + outward.getStepZ() * SHORT_PATH;
		// first straight out from the door, then across to the road
		for (int i = 0; i < 2 && (x != tx || z != tz); i++) {
			x += outward.getStepX();
			z += outward.getStepZ();
			out.add(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below());
		}
		out.addFirst(start);
		for (int guard = 0; guard < ROAD_SEARCH * 3 && (x != tx || z != tz); guard++) {
			if (Math.abs(tx - x) >= Math.abs(tz - z)) {
				x += Integer.signum(tx - x);
			} else {
				z += Integer.signum(tz - z);
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
			if (x >= o.min.getX() && x <= o.max.getX() && z >= o.min.getZ() && z <= o.max.getZ()) {
				continue;
			}
			out.add(at);
		}
		return out;
	}

	// ---- taking down ------------------------------------------------------------------------------------------------

	/** A step of taking down what the crew laid of {@code o} (top down, a couple of blocks): true when it's all down. */
	static boolean takeDown(ServerLevel level, Faction f, HouseOrders.Order o) {
		Planner.Layout l = HouseOrders.layout(level, f, o);
		if (l == null) {
			return true;
		}
		List<Planner.Op> ops = l.ops();
		int removed = 0;
		while (o.step < ops.size() && removed < 2) {
			Planner.Op op = ops.get(ops.size() - 1 - o.step++);
			if (level.getBlockState(op.pos()) == op.state()) {
				if (removed == 0) {
					level.levelEvent(2001, op.pos(), Block.getId(op.state()));
				}
				level.setBlock(op.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
				Placed.forget(level, op.pos());
				removed++;
			}
		}
		return o.step >= ops.size();
	}
}
