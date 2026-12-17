package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The deep mine under a player's own planned house ({@link HousePlanner.Spec#mine}), dug by the town's own miners
 * ({@link Folk#MINER}, {@link Gatherers}) once its cellar is dug ({@link HouseCellars}), and paid for in the house's fee as
 * their labour ({@link #LABOUR}). One miner at a time, by day, walks out to the house and down into the cellar, and:
 * <ol>
 * <li>digs a shaft straight down from the cellar's corner, a ladder on its wall as he goes (stone set behind it where a
 * cave leaves nothing to hang it on), stopping any water or lava he opens with cobblestone, till he reaches the deep stone
 * (deepslate or tuff), or the world's floor is near;</li>
 * <li>opens a chamber round its foot ({@link #CHAMBER_HALF} each way, {@link #CHAMBER_HIGH} high), floors it where it's
 * hollow, and sets two chests and two lanterns in it;</li>
 * <li>drives two galleries out of it, either side ({@link #GALLERY_LONG} long, two high, torches as he goes), following any
 * ore he uncovers ({@link #VEIN_MOST} blocks at most).</li>
 * </ol>
 * Everything he digs goes in the chamber's chests (what's dug before they're in is kept and put in them then): the stone
 * and ore are the owner's. When the galleries are done the owner is told, next time a builder sees them.
 */
final class HouseMines {
	static final int SHAFT = 1, CHAMBER = 2, GALLERY = 3, DONE = 4;
	/** The mine's work in the house's price, as blocks of builders' work (a shaft, a chamber and two galleries). */
	static final int LABOUR = 180;
	/** The chamber: this far each way from the shaft, this high; the galleries this long; ore followed this far (blocks). */
	static final int CHAMBER_HALF = 2, CHAMBER_HIGH = 3, GALLERY_LONG = 12, VEIN_MOST = 24;
	/** He stops this far above the world's floor; reaches this far; a block takes this long (ticks), and a little more at random. */
	static final int FLOOR_MARGIN = 6;
	static final double REACH = 4.5;
	/** No nearer for this long (ticks) and he's put where he's digging (it's a hole: he can't be far wrong). */
	static final int STUCK_TICKS = 300;
	/** Within this far across of where he stands to dig, but up on the surface or in the cellar: he goes down the ladder. */
	static final double CLIMB_DOWN = 6.0;
	/** A torch every this many blocks of gallery. */
	static final int TORCH_EVERY = 4;

	/** One miner's work on a house's mine. */
	private static final class Work {
		final String order;
		@Nullable BlockPos target;
		long actAt;
		final Gatherers.Trip trip = new Gatherers.Trip();

		Work(String order) {
			this.order = order;
		}
	}

	private static final Map<UUID, Work> WORKING = new HashMap<>();
	/** Who's digging each mine. */
	private static final Map<String, UUID> WORKED = new HashMap<>();

	private HouseMines() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WORKING.clear();
			WORKED.clear();
			HouseCellars.clear();
		});
	}

	/** Whether {@code f} has miners to send (a mine dug, or a lord's quarry). */
	static boolean hasMiners(MinecraftServer server, Faction f) {
		return Mines.dug(server, f) || !Areas.quarries(server, f).isEmpty();
	}

	private static boolean digging(HouseOrders.Order o) {
		return o.mineStage >= SHAFT && o.mineStage < DONE && (o.stage == HouseOrders.AWAITING || o.stage == HouseOrders.HANDED);
	}

	/** From the miners' day ({@link Gatherers}): this miner takes on a house's mine nobody's digging, by day. */
	static boolean claim(ServerLevel level, Faction f, Worker folk) {
		if (!Royals.daytime(level) || WORKING.containsKey(folk.getUUID())) {
			return WORKING.containsKey(folk.getUUID());
		}
		for (HouseOrders.Order o : HouseOrders.all(level.getServer()).values()) {
			if (o.faction != f.id() || !digging(o) || !loaded(level, o)) {
				continue;
			}
			UUID by = WORKED.get(o.id);
			if (by != null && WORKING.containsKey(by)) {
				continue;
			}
			WORKED.put(o.id, folk.getUUID());
			Work w = new Work(o.id);
			w.trip.reset(level.getGameTime());
			WORKING.put(folk.getUUID(), w);
			folk.setTask("digging a house's mine");
			return true;
		}
		return false;
	}

	private static void release(Worker folk) {
		Work w = WORKING.remove(folk.getUUID());
		if (w != null && folk.getUUID().equals(WORKED.get(w.order))) {
			WORKED.remove(w.order);
		}
		folk.setTask("idle");
	}

	/** This miner's tick, if he's digging a house's mine (true: it's taken care of). */
	static boolean tick(ServerLevel level, Worker folk) {
		Work w = WORKING.get(folk.getUUID());
		if (w == null) {
			return false;
		}
		MinecraftServer server = level.getServer();
		HouseOrders.Order o = HouseOrders.all(server).get(w.order);
		if (o == null || !digging(o) || !Royals.daytime(level) || !loaded(level, o)) {
			release(folk);
			return false;
		}
		long now = level.getGameTime();
		if (w.target == null || Mines.clear(level, w.target)) {
			w.target = next(level, o);
			w.actAt = 0;
			w.trip.reset(now);
			if (w.target == null) {
				advance(level, o);
				HouseOrders.save(server);
				if (!digging(o)) {
					release(folk);
				}
				return true;
			}
		}
		BlockPos target = w.target;
		BlockPos stand = stand(o, target);
		if (folk.mob().getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) > REACH * REACH) {
			folk.setTask("digging a house's mine");
			double dx = folk.getX() - (stand.getX() + 0.5), dz = folk.getZ() - (stand.getZ() + 0.5);
			boolean above = folk.getY() > stand.getY() + 2.0 && dx * dx + dz * dz < CLIMB_DOWN * CLIMB_DOWN;
			if (above || now - w.trip.improvedAt > STUCK_TICKS) {
				put(level, folk, stand);
				w.trip.reset(now);
				if (folk.mob().getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) > REACH * REACH) {
					// (out of reach even from there: an ore he can't get at, left be)
					o.vein.remove(target);
					w.target = null;
				}
			} else {
				Gatherers.walk(folk, w.trip, stand, 1.5, Mines.WALK_SPEED, now);
			}
			return true;
		}
		folk.getNavigation().stop();
		folk.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
		if (w.actAt == 0) {
			w.actAt = now + SteamHarnesses.pace(folk.mob(), Mines.DIG_TICKS + level.getRandom().nextInt(Mines.DIG_JITTER));
			folk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			return true;
		}
		if (now < w.actAt) {
			if ((w.actAt - now) % 8 == 0) {
				folk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			return true;
		}
		BlockState was = level.getBlockState(target);
		plug(level, target);
		keep(level, o, Mines.dig(level, target, folk.mob(), false));
		after(level, o, target, was);
		o.vein.remove(target);
		w.target = null;
		HouseOrders.save(server);
		return true;
	}

	/** Whether the land round the whole mine is made and loaded (so digging never makes a chunk). */
	private static boolean loaded(ServerLevel level, HouseOrders.Order o) {
		int r = CHAMBER_HALF + GALLERY_LONG + 2;
		return Loaded.made(level, new BlockPos(o.mineTop.getX() - r, o.mineTop.getY(), o.mineTop.getZ() - r),
			new BlockPos(o.mineTop.getX() + r, o.mineTop.getY(), o.mineTop.getZ() + r));
	}

	/** Puts him at {@code stand}, in a puff, as the builders turn up where they can't walk. */
	private static void put(ServerLevel level, Worker folk, BlockPos stand) {
		level.sendParticles(ParticleTypes.POOF, folk.getX(), folk.getY() + 1.0, folk.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
		folk.getNavigation().stop();
		folk.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
		level.sendParticles(ParticleTypes.POOF, stand.getX() + 0.5, stand.getY() + 1.0, stand.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
	}

	// ---- the mine's shape -------------------------------------------------------------------------------------------

	private static Direction facing(HouseOrders.Order o) {
		return Direction.from2DDataValue(o.mineFacing);
	}

	/** The shaft's column at height {@code y}. */
	private static BlockPos shaft(HouseOrders.Order o, int y) {
		return new BlockPos(o.mineTop.getX(), y, o.mineTop.getZ());
	}

	/** The galleries' way (either side of the ladder's wall). */
	private static Direction side(HouseOrders.Order o) {
		return facing(o).getClockWise();
	}

	/** The chamber's cells, nearest the shaft first (not the shaft, nor the rock the ladder hangs on). */
	private static List<BlockPos> chamber(HouseOrders.Order o) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos foot = shaft(o, o.mineFloor), back = foot.relative(facing(o).getOpposite());
		for (int ring = 1; ring <= CHAMBER_HALF; ring++) {
			for (int dy = 0; dy < CHAMBER_HIGH; dy++) {
				for (int dx = -ring; dx <= ring; dx++) {
					for (int dz = -ring; dz <= ring; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
							continue;
						}
						BlockPos p = foot.offset(dx, dy, dz);
						if (p.getX() == back.getX() && p.getZ() == back.getZ()) {
							continue;
						}
						out.add(p);
					}
				}
			}
		}
		return out;
	}

	/** The galleries' cells, out from the chamber: the first side's, then the other's (two high). */
	private static List<BlockPos> galleries(HouseOrders.Order o) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos foot = shaft(o, o.mineFloor);
		for (Direction d : new Direction[] {side(o), side(o).getOpposite()}) {
			for (int i = CHAMBER_HALF + 1; i <= CHAMBER_HALF + GALLERY_LONG; i++) {
				BlockPos p = foot.relative(d, i);
				out.add(p);
				out.add(p.above());
			}
		}
		return out;
	}

	/** The next block to dig, or null when this part of the mine is done. */
	private static @Nullable BlockPos next(ServerLevel level, HouseOrders.Order o) {
		switch (o.mineStage) {
			case SHAFT -> {
				// (down through any cave it meets, a ladder hung as it goes)
				for (int i = 0; i < 64; i++) {
					BlockPos p = shaft(o, o.mineY - 1);
					if (p.getY() <= level.getMinY() + FLOOR_MARGIN || level.getBlockState(p).getDestroySpeed(level, p) < 0.0F) {
						return null;
					}
					if (!Mines.clear(level, p)) {
						return p;
					}
					after(level, o, p, level.getBlockState(p));
					if (o.mineStage != SHAFT) {
						return next(level, o);
					}
				}
				return null;
			}
			case CHAMBER -> {
				for (BlockPos p : chamber(o)) {
					if (!Mines.clear(level, p) && level.getBlockState(p).getDestroySpeed(level, p) >= 0.0F) {
						return p;
					}
				}
				return null;
			}
			case GALLERY -> {
				while (!o.vein.isEmpty()) {
					BlockPos p = o.vein.getFirst();
					if (level.getBlockState(p).is(BlockTags.ORES)) {
						return p;
					}
					o.vein.removeFirst();
				}
				for (BlockPos p : galleries(o)) {
					if (!Mines.clear(level, p) && level.getBlockState(p).getDestroySpeed(level, p) >= 0.0F) {
						return p;
					}
				}
				return null;
			}
			default -> {
				return null;
			}
		}
	}

	/** Where he stands to dig {@code target}: in the shaft over it, at the shaft's foot, or along the gallery. */
	private static BlockPos stand(HouseOrders.Order o, BlockPos target) {
		if (o.mineStage == SHAFT) {
			return shaft(o, o.mineY);
		}
		BlockPos foot = shaft(o, o.mineFloor);
		if (o.mineStage == CHAMBER) {
			return foot;
		}
		// the open gallery floor nearest it (the chamber's floor to start)
		BlockPos best = foot;
		for (Direction d : new Direction[] {side(o), side(o).getOpposite()}) {
			for (int i = 1; i <= CHAMBER_HALF + GALLERY_LONG; i++) {
				BlockPos p = foot.relative(d, i);
				if (p.distSqr(target) < best.distSqr(target) && !p.equals(target) && !p.above().equals(target) && p.distSqr(target) >= 1) {
					best = p;
				}
			}
		}
		return best;
	}

	/** Stops water or lava he's about to open with cobblestone (cobbled deepslate down deep). */
	private static void plug(ServerLevel level, BlockPos target) {
		for (Direction d : Direction.values()) {
			BlockPos n = target.relative(d);
			if (!level.getFluidState(n).isEmpty()) {
				level.setBlock(n, rock(n), Block.UPDATE_ALL);
			}
		}
	}

	private static BlockState rock(BlockPos at) {
		return at.getY() < 0 ? Blocks.COBBLED_DEEPSLATE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
	}

	private static boolean solid(ServerLevel level, BlockPos at) {
		BlockState st = level.getBlockState(at);
		return !st.isAir() && st.getFluidState().isEmpty() && st.isCollisionShapeFullBlock(level, at);
	}

	/** The deep stone the shaft goes down to. */
	private static boolean deep(BlockState st) {
		return st.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) || st.is(Blocks.COBBLED_DEEPSLATE) || st.is(Blocks.DEEPSLATE_COAL_ORE)
			|| st.is(Blocks.DEEPSLATE_IRON_ORE) || st.is(Blocks.DEEPSLATE_COPPER_ORE);
	}

	/** After a block is dug (or found open): the shaft's ladder; the chamber's and galleries' floors; ore to follow; torches. */
	private static void after(ServerLevel level, HouseOrders.Order o, BlockPos at, BlockState was) {
		switch (o.mineStage) {
			case SHAFT -> {
				BlockPos back = at.relative(facing(o).getOpposite());
				if (!solid(level, back)) {
					level.setBlock(back, rock(back), Block.UPDATE_ALL);
				}
				level.setBlock(at, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing(o)), Block.UPDATE_ALL);
				o.mineY = at.getY();
				if (deep(was) || at.getY() - 1 <= level.getMinY() + FLOOR_MARGIN) {
					o.mineFloor = at.getY();
					o.mineStage = CHAMBER;
				}
			}
			case CHAMBER, GALLERY -> {
				if (at.getY() == o.mineFloor && !solid(level, at.below())) {
					level.setBlock(at.below(), rock(at.below()), Block.UPDATE_ALL);
				}
				if (o.mineStage == GALLERY) {
					for (Direction d : Direction.values()) {
						BlockPos n = at.relative(d);
						if (o.vein.size() < VEIN_MOST && !o.vein.contains(n) && level.getBlockState(n).is(BlockTags.ORES)
							&& n.distManhattan(shaft(o, o.mineFloor)) <= CHAMBER_HALF + GALLERY_LONG + 4) {
							o.vein.add(n);
						}
					}
					BlockPos foot = shaft(o, o.mineFloor);
					if (at.getY() == o.mineFloor && foot.distManhattan(at) % TORCH_EVERY == 0) {
						Gatherers.light(level, at);
					}
				}
			}
			default -> {
			}
		}
	}

	/** Done with a part of the mine: on to the next (the chamber fitted out with chests and lanterns), or done with it all. */
	private static void advance(ServerLevel level, HouseOrders.Order o) {
		switch (o.mineStage) {
			case SHAFT -> {
				o.mineFloor = o.mineY;
				o.mineStage = CHAMBER;
			}
			case CHAMBER -> {
				fitChamber(level, o);
				o.mineStage = GALLERY;
			}
			default -> {
				o.mineStage = DONE;
				o.news |= HouseOrders.MINED;
				JaymosKingdoms.LOGGER.info("{}'s mine is dug, its chests at {}", o.ownerName, o.chests);
			}
		}
	}

	/** The chamber's floor made whole, two chests against its far wall, two lanterns; and what's been dug so far put in. */
	private static void fitChamber(ServerLevel level, HouseOrders.Order o) {
		BlockPos foot = shaft(o, o.mineFloor);
		for (BlockPos p : chamber(o)) {
			if (p.getY() == o.mineFloor && !solid(level, p.below())) {
				level.setBlock(p.below(), rock(p.below()), Block.UPDATE_ALL);
			}
		}
		Direction f = facing(o), s = side(o);
		BlockPos far = foot.relative(f, CHAMBER_HALF);
		BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, f.getOpposite());
		o.chests.clear();
		for (BlockPos p : new BlockPos[] {far.relative(s), far.relative(s.getOpposite())}) {
			if (Mines.clear(level, p)) {
				level.setBlock(p, chest, Block.UPDATE_ALL);
				o.chests.add(p.immutable());
			}
		}
		for (BlockPos p : new BlockPos[] {far.relative(s, CHAMBER_HALF), far.relative(s.getOpposite(), CHAMBER_HALF)}) {
			if (Mines.clear(level, p) && level.getBlockState(p).isAir()) {
				level.setBlock(p, Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		// what was dug before the chests were in
		List<ItemStack> kept = new ArrayList<>();
		for (var e : o.haul.entrySet()) {
			Identifier id = Identifier.tryParse(e.getKey());
			Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
			int n = e.getValue();
			while (item != Items.AIR && n > 0) {
				int take = Math.min(n, item.getDefaultMaxStackSize());
				kept.add(new ItemStack(item, take));
				n -= take;
			}
		}
		o.haul.clear();
		keep(level, o, kept);
	}

	/** Puts what's dug in the chamber's chests, or keeps it till they're in (or when they're full). */
	private static void keep(ServerLevel level, HouseOrders.Order o, List<ItemStack> drops) {
		for (ItemStack stack : drops) {
			ItemStack left = stack.copy();
			for (BlockPos c : o.chests) {
				if (left.isEmpty()) {
					break;
				}
				if (Loaded.made(level, c) && level.getBlockEntity(c) instanceof Container box) {
					left = insert(box, left);
				}
			}
			if (!left.isEmpty()) {
				o.haul.merge(BuiltInRegistries.ITEM.getKey(left.getItem()).toString(), left.getCount(), Integer::sum);
			}
		}
	}

	/** {@code stack} put into {@code box} (on what's like it first, then empty slots); what didn't fit. */
	private static ItemStack insert(Container box, ItemStack stack) {
		for (int i = 0; i < box.getContainerSize() && !stack.isEmpty(); i++) {
			ItemStack in = box.getItem(i);
			if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
				int move = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
				in.grow(move);
				stack.shrink(move);
			}
		}
		for (int i = 0; i < box.getContainerSize() && !stack.isEmpty(); i++) {
			if (box.getItem(i).isEmpty()) {
				box.setItem(i, stack.copy());
				stack.setCount(0);
			}
		}
		box.setChanged();
		return stack;
	}
}
