package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Villagers making their rooms work (Andy, 2026-12-03, of the scanner, {@link Surroundings}: "i'd like it to somehow help
 * them build more useful interiors, if there isnt space to move they should break the path, and place work station items
 * that arent yet tehre"). A villager near a player, free and with a fresh look round it, now and then goes over the room it
 * stands in, and over its home:
 * <ul>
 * <li><b>Clearing the way</b> ({@link #clear}): indoors, the floor it stands on is worked out ({@link #floor}: every spot two
 * high with a floor under it and a roof over it, within {@link #ROOM_REACH} on its own level, doors not crossed) and the part
 * it can walk to. If that's next to nothing (it's boxed in: {@link #BOXED_IN} spots or fewer), or the rest of the floor,
 * its bed or its job block lies beyond a one-high block in the way, it goes to that block and takes it out for good: a
 * block worth keeping (a job block, an empty chest or barrel, a lectern with no book, any of Hearthstead's furniture) is
 * moved against a wall of the room where it cuts no floor off; anything else is broken and drops as it would for anyone.
 * Never touched: walls (anything two high), doors, gates, ladders, trapdoors, beds, stairs, slabs, fences, walls and panes,
 * logs, anything harder than {@link #HARDEST}, anything with something in it, anything near what a player placed. (Unlike
 * {@link WayClear}, which breaks through a wall on a path and puts it back, this is the room rearranged, and it stays.)</li>
 * <li><b>Setting up a job block</b> ({@link #build}): a villager with a trade whose job block it has none of, and none free
 * about for it to take, sets one up against a wall of an empty shop in its village ({@link #emptyShop}; Andy, 2026-12-03:
 * "yes they need their own shop", not their home: a trade building, or a store, with no bed in it and nobody working
 * there), where it cuts no floor off ({@link #jobBlock}: the block its trade works at). Nothing comes out of nowhere: its
 * realm's storehouse gives the materials ({@link #costs}: roughly the block's recipe, in logs, cobblestone, iron and the
 * like) and the villager pays the town for them out of its own purse what it can; without a storehouse that has them, it
 * buys them at market with its own coin ({@link #PRICES}) if it can pay the lot. If it can't, it grumbles about it and
 * takes it to its ruler ({@link Pleas}); with no empty shop, it grumbles about that. Either way it tries again in a day.
 * Priests, healers, court wizards and necromancers work wherever they are ({@link #worksAnywhere}): they never set one up.</li>
 * </ul>
 * Both are walked to and done by hand (a swing, the block's sound, a word said). At most {@link #CHECKS_PER_GO} villagers
 * are looked over each second, each no more often than every {@link #ROOM_EACH} ticks.
 */
final class Homemaking {
	/** How often (ticks) the villagers round players are gone over, and the most looked at each time. */
	static final int EVERY = 20, CHECKS_PER_GO = 3;
	/** A villager's room is looked over at most this often (ticks); its job block thought about this often; tried again after this when it can't pay. */
	static final long ROOM_EACH = 400L, JOB_EACH = 2400L, JOB_RETRY = 24000L;
	/** The longest the walk there may take (ticks), to an empty shop across the village; close enough to do it (blocks). */
	static final long PLAN_TICKS = 600L, SHOP_PLAN_TICKS = 1800L;
	/** An empty shop is looked for this far off (blocks), the nearest few of them looked over at most. */
	static final double SHOP_REACH = 96.0;
	static final int SHOPS_TRIED = 4;
	static final double AT = 2.2;
	/** Villagers this near a player are looked at; its home this near for it to see to it. */
	static final double AROUND = 48.0, HOME_NEAR = 16.0;
	/** The room is looked over this far each way (blocks); no more than this many spots of floor; boxed in at this many or fewer reached. */
	static final int ROOM_REACH = 7, MOST_FLOOR = 225, BOXED_IN = 2;
	/** Shut-off floor this big is worth clearing a way into. */
	static final int WORTH_OPENING = 4;
	/** The hardest block taken out (planks 2, stone 1.5). */
	static final float HARDEST = 3.0F;
	/** Free floor kept after a block is set or moved in (spots). */
	static final int FLOOR_LEFT = Interiors.FLOOR_LEFT;
	/** Speech heard this far; lines each (lang {@code homemaking.jaymoskingdoms.<clear|move|build>.N}). */
	static final double SPEECH_RANGE = 12.0;
	static final int LINES = 3;

	/** What one material costs at market (thousandths of an emerald each; a copper bit is 100). */
	static final Map<String, Long> PRICES = Map.ofEntries(Map.entry("log", 100L), Map.entry("cobblestone", 50L), Map.entry("iron", 500L),
		Map.entry("flint", 50L), Map.entry("string", 50L), Map.entry("paper", 100L), Map.entry("book", 400L), Map.entry("blaze_rod", 1000L),
		Map.entry("axe", 600L), Map.entry("pickaxe", 900L), Map.entry("leather", 300L), Map.entry("planks", 25L), Map.entry("slab", 25L),
		Map.entry("glass", 100L), Map.entry("honey", 300L), Map.entry("vine", 50L), Map.entry("flower", 50L), Map.entry("stone_slab", 50L));

	/** One material of a job block's cost: what will do, how many, and its kind ({@link #PRICES}). */
	record Cost(String kind, Predicate<ItemStack> what, int count) {
	}

	private enum Work { CLEAR, BUILD }

	/** What a villager is on its way to do: where, the block taken out (or set), where it goes (a block moved), where to stand. */
	private static final class Plan {
		final Work work;
		final ServerLevel level;
		final BlockPos at, stand;
		final BlockState block;
		final @Nullable BlockPos moveTo;
		final long due;

		Plan(Work work, ServerLevel level, BlockPos at, BlockPos stand, BlockState block, @Nullable BlockPos moveTo, long due) {
			this.work = work;
			this.level = level;
			this.at = at;
			this.stand = stand;
			this.block = block;
			this.moveTo = moveTo;
			this.due = due;
		}
	}

	private static final Map<UUID, Plan> PLANS = new HashMap<>();
	private static final Map<UUID, Long> NEXT_ROOM = new HashMap<>();
	private static final Map<UUID, Long> NEXT_JOB = new HashMap<>();
	/** Shops somebody has just set out to set up in (their box's middle), left to them until then (game time). */
	private static final Map<Long, Long> SHOPS_TAKEN = new HashMap<>();
	/** Each trade's job block, once worked out. */
	private static final Map<VillagerProfession, Optional<Block>> JOB_BLOCKS = new HashMap<>();

	private Homemaking() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Homemaking::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLANS.clear();
			NEXT_ROOM.clear();
			NEXT_JOB.clear();
			SHOPS_TAKEN.clear();
			JOB_BLOCKS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		carryOn(server);
		int checks = CHECKS_PER_GO;
		for (ServerLevel level : server.getAllLevels()) {
			long now = level.getGameTime();
			long t = Royals.timeOfDay(level);
			if (t >= Routines.NIGHT) {
				continue;
			}
			Set<UUID> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(AROUND), Villager::isAlive)) {
					if (checks <= 0) {
						return;
					}
					UUID id = v.getUUID();
					if (!seen.add(id) || PLANS.containsKey(id) || v.isBaby() || !Routines.idle(v) || Routines.busy(v) || KeepingCells.kept(v)
						|| Surroundings.all(v).isEmpty() || NEXT_ROOM.getOrDefault(id, 0L) > now) {
						continue;
					}
					checks--;
					NEXT_ROOM.put(id, now + ROOM_EACH + v.getRandom().nextInt((int) (ROOM_EACH / 2)));
					Plan plan = clear(level, v, now);
					if (plan == null && NEXT_JOB.getOrDefault(id, 0L) <= now) {
						NEXT_JOB.put(id, now + JOB_EACH);
						plan = build(level, v, now);
					}
					if (plan != null) {
						PLANS.put(id, plan);
						BehaviorUtils.setWalkAndLookTargetMemories(v, plan.stand, Routines.WALK, 0);
					}
				}
			}
		}
		if (NEXT_ROOM.size() > 4096) {
			long now = server.overworld().getGameTime();
			NEXT_ROOM.values().removeIf(at -> at < now);
			NEXT_JOB.values().removeIf(at -> at < now);
			SHOPS_TAKEN.values().removeIf(at -> at < now);
		}
	}

	/** Each villager on its way: walked on, done once there, dropped if it's taken too long or something else has it. */
	private static void carryOn(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Plan>> it = PLANS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Plan> e = it.next();
			Plan plan = e.getValue();
			ServerLevel level = plan.level;
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || level.getGameTime() > plan.due || !Routines.idle(v)
				|| Routines.busy(v)) {
				it.remove();
				continue;
			}
			if (v.position().distanceToSqr(Vec3.atCenterOf(plan.at)) > AT * AT) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, plan.stand, Routines.WALK, 0);
				continue;
			}
			it.remove();
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getLookControl().setLookAt(Vec3.atCenterOf(plan.at));
			if (plan.work == Work.CLEAR) {
				takeOut(level, v, plan);
			} else {
				setUp(level, v, plan);
			}
		}
	}

	// ---- clearing the way --------------------------------------------------------------------------------------------

	/** What {@code v} would clear out of its room, if it's indoors, boxed in or shut off from its floor, bed or job block. */
	private static @Nullable Plan clear(ServerLevel level, Villager v, long now) {
		BlockPos feet = v.blockPosition();
		if (!Overgrowth.roofed(level, feet) || ShutIn.playerBuilt(level, feet)) {
			return null;
		}
		Set<BlockPos> floor = floor(level, feet, ROOM_REACH);
		if (!floor.contains(feet)) {
			return null;
		}
		Set<BlockPos> reached = reach(floor, feet);
		List<BlockPos> wanted = new ArrayList<>();
		home(level, v).ifPresent(wanted::add);
		Optional<GlobalPos> job = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
		if (job != null && job.isPresent() && job.get().dimension() == level.dimension()) {
			wanted.add(job.get().pos());
		}
		boolean boxed = reached.size() <= BOXED_IN;
		BlockPos best = null, stand = null;
		int bestGain = 0;
		Set<BlockPos> tried = new HashSet<>();
		for (BlockPos r : reached) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = r.relative(d);
				if (reached.contains(p) || !tried.add(p) || !inTheWay(level, p)) {
					continue;
				}
				// (the floor beyond it, that taking it out would open up)
				Set<BlockPos> beyond = new HashSet<>();
				for (Direction e : Direction.Plane.HORIZONTAL) {
					BlockPos n = p.relative(e);
					if (floor.contains(n) && !reached.contains(n) && !beyond.contains(n)) {
						beyond.addAll(reach(floor, n));
					}
				}
				boolean opensWanted = false;
				for (BlockPos w : wanted) {
					// (its bed or job block, not reached now, beside the floor this opens up)
					opensWanted |= !Interiors.beside(reached, w) && (Interiors.beside(beyond, w) || beyond.contains(w));
				}
				int gain = beyond.size() + 1 + (opensWanted ? MOST_FLOOR : 0);
				boolean worth = boxed || opensWanted || beyond.size() >= WORTH_OPENING;
				if (worth && gain > bestGain) {
					bestGain = gain;
					best = p.immutable();
					stand = r;
				}
			}
		}
		if (best == null) {
			return null;
		}
		BlockState state = level.getBlockState(best);
		BlockPos moveTo = null;
		if (keeps(level, best, state)) {
			// (somewhere against a wall of the room it opens up, that cuts nothing off)
			Set<BlockPos> after = new HashSet<>(floor);
			after.add(best);
			after = reach(after, feet);
			after.remove(best);
			moveTo = wallSpot(level, after, wanted, best);
			if (moveTo == null) {
				return null;
			}
		}
		return new Plan(Work.CLEAR, level, best, stand, state, moveTo, now + PLAN_TICKS);
	}

	/** One-high, on the floor, under the roof: a thing in the way, not a wall; and one a villager may take out. */
	static boolean inTheWay(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		if (s.getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
			return false;
		}
		BlockState under = level.getBlockState(p.below());
		if (!Overgrowth.floor(level, p.below(), under) || !Overgrowth.roofed(level, p.above())) {
			return false;
		}
		float hard = s.getDestroySpeed(level, p);
		if (hard < 0.0F || hard > HARDEST || !s.getFluidState().isEmpty() || s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock
			|| s.getBlock() instanceof LadderBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof BedBlock
			|| s.getBlock() instanceof SlabBlock || s.getBlock() instanceof IronBarsBlock || s.is(BlockTags.STAIRS) || s.is(BlockTags.FENCES)
			|| s.is(BlockTags.WALLS) || s.is(BlockTags.LOGS) || ShutIn.playerBuilt(level, p)) {
			return false;
		}
		BlockEntity be = level.getBlockEntity(p);
		return be == null || be instanceof Container c && c.isEmpty() || be instanceof LecternBlockEntity lectern && !lectern.hasBook();
	}

	/**
	 * Worth keeping (moved, not broken): a job block, an empty chest or barrel, a lectern, a crafting table or bookshelf, any
	 * of Hearthstead's furniture, anything shaped like furniture (not a whole block). A whole plain block (a stray stone, a
	 * bale, a pile of planks) is clutter.
	 */
	private static boolean keeps(ServerLevel level, BlockPos p, BlockState s) {
		return level.getBlockEntity(p) != null || Hearthstead.name(s) != null || !s.isCollisionShapeFullBlock(level, p)
			|| s.is(Blocks.CRAFTING_TABLE) || s.is(Blocks.BOOKSHELF)
			|| PoiTypes.hasPoi(s) && PoiTypes.forState(s).map(h -> h.is(net.minecraft.tags.PoiTypeTags.ACQUIRABLE_JOB_SITE)).orElse(false);
	}

	/** At it: a block worth keeping is moved to its spot against the wall; anything else broken (it drops as it would). */
	private static void takeOut(ServerLevel level, Villager v, Plan plan) {
		BlockState now = level.getBlockState(plan.at);
		if (!now.is(plan.block.getBlock()) || !inTheWay(level, plan.at)) {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (plan.moveTo == null) {
			level.destroyBlock(plan.at, true, v);
			say(level, v, "clear");
			return;
		}
		if (!level.getBlockState(plan.moveTo).canBeReplaced()) {
			return;
		}
		BlockState moved = now;
		if (moved.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			moved = moved.setValue(BlockStateProperties.HORIZONTAL_FACING, Interiors.awayFromWall(level, plan.moveTo));
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, now), plan.at.getX() + 0.5, plan.at.getY() + 0.5, plan.at.getZ() + 0.5,
			8, 0.3, 0.3, 0.3, 0.05);
		level.removeBlock(plan.at, false);
		level.setBlock(plan.moveTo, moved, Block.UPDATE_ALL);
		level.playSound(null, plan.moveTo, moved.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.9F);
		say(level, v, "move");
	}

	// ---- setting up a job block -------------------------------------------------------------------------------------------

	/** Where {@code v} would set up the job block its trade lacks, against a wall of an empty shop, if it can be paid for. */
	private static @Nullable Plan build(ServerLevel level, Villager v, long now) {
		if (worksAnywhere(v) || hasJobSite(v)) {
			return null;
		}
		VillagerProfession trade = v.getVillagerData().profession().value();
		if (trade.acquirableJobSite() == PoiType.NONE) {
			return null;
		}
		Block block = jobBlock(trade);
		if (block == null) {
			return null;
		}
		// (one about that nobody holds: it'll take that, as villagers always have. Only once the land round it is loaded: the
		// search reads the job sites of a chunk not loaded from disk on the server thread, which waited past the watchdog on
		// the Deck while land was being made; it's thought over again in JOB_EACH)
		if (!Loaded.poiReady(level, v.blockPosition(), 48)) {
			return null;
		}
		if (level.getPoiManager().find(trade.acquirableJobSite(), p -> true, v.blockPosition(), 48, PoiManager.Occupancy.HAS_SPACE).isPresent()) {
			return null;
		}
		Shop shop = emptyShop(level, v, now);
		if (shop == null) {
			NEXT_JOB.put(v.getUUID(), now + JOB_RETRY);
			say(level, v, "noshop");
			return null;
		}
		List<Cost> costs = costs(block);
		if (!canPay(level, v, costs)) {
			NEXT_JOB.put(v.getUUID(), now + JOB_RETRY);
			say(level, v, "broke");
			Pleas.want(level, v, block, price(costs) - NpcPockets.purse(level, v));
			return null;
		}
		SHOPS_TAKEN.put(shop.key, now + JOB_RETRY);
		BlockState state = Hearthstead.facing(block, Interiors.awayFromWall(level, shop.spot));
		return new Plan(Work.BUILD, level, shop.spot, shop.stand, state, null, now + SHOP_PLAN_TICKS);
	}

	/** {@code v} is a priest, a healer, a court wizard or necromancer, or holds some other office: its work is wherever it is. */
	static boolean worksAnywhere(Villager v) {
		return v instanceof Worker w && w.role() >= 0 || CourtWizards.is(v) || TownTrades.healer(v)
			|| v.getVillagerData().profession().is(VillagerProfession.CLERIC);
	}

	/** {@code v} has a job block of its own, or one it's on its way to take. */
	static boolean hasJobSite(Villager v) {
		return v.getBrain().checkMemory(MemoryModuleType.JOB_SITE, MemoryStatus.VALUE_PRESENT)
			|| v.getBrain().checkMemory(MemoryModuleType.POTENTIAL_JOB_SITE, MemoryStatus.VALUE_PRESENT);
	}

	/** Its ruler gave {@code v} what it lacked ({@link Pleas}): it goes over its job block again at once. */
	static void tryAgain(Villager v) {
		NEXT_JOB.remove(v.getUUID());
		NEXT_ROOM.remove(v.getUUID());
	}

	/** A shop for a job block: the spot against its wall, where to stand at it, and its building (its box's middle). */
	private record Shop(BlockPos spot, BlockPos stand, long key) {
	}

	/**
	 * The nearest empty shop in {@code v}'s village, within {@link #SHOP_REACH}: a trade building or a store (never a temple,
	 * a home with beds, or one somebody already works in or another has just set up in), and the spot against a wall of its
	 * main room where a job block would cut no floor off. Null if there's none.
	 */
	private static @Nullable Shop emptyShop(ServerLevel level, Villager v, long now) {
		Seats.Found found = Seats.structureAt(level, v.blockPosition(), Seats::village);
		if (found.status() != Seats.Status.FOUND || found.start() == null) {
			return null;
		}
		List<Seats.Building> shops = new ArrayList<>();
		for (Seats.Building b : Seats.buildings(found.start())) {
			if ((Interiors.trade(b.name()) != null || b.store()) && !b.church()
				&& b.box().getCenter().closerThan(v.blockPosition(), SHOP_REACH)) {
				shops.add(b);
			}
		}
		shops.sort(Comparator.comparingDouble(b -> b.box().getCenter().distSqr(v.blockPosition())));
		int tried = 0;
		for (Seats.Building b : shops) {
			long key = b.box().getCenter().asLong();
			// (its land all loaded, so finding whether somebody works there reads no job sites from disk on the server thread)
			if (SHOPS_TAKEN.getOrDefault(key, 0L) > now || !Loaded.made(level, b.box().getCenter())
				|| !Loaded.poiReady(level, b.box().getCenter(), workedReach(b))) {
				continue;
			}
			if (tried++ >= SHOPS_TRIED) {
				break;
			}
			if (Interiors.hasBed(level, b.box()) || worked(level, b)) {
				continue;
			}
			Seats.Room room = Seats.room(level, b, b.box().getCenter());
			if (room == null) {
				continue;
			}
			Set<BlockPos> floor = Interiors.walkable(room);
			BlockPos spot = Interiors.wallSpot(level, room, floor);
			if (spot == null) {
				continue;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (floor.contains(spot.relative(d))) {
					return new Shop(spot, spot.relative(d), key);
				}
			}
		}
		return null;
	}

	/** Somebody works in {@code b}: a job block in it is held. */
	private static boolean worked(ServerLevel level, Seats.Building b) {
		BlockPos centre = b.box().getCenter();
		return level.getPoiManager().getInSquare(h -> h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE), centre, workedReach(b), PoiManager.Occupancy.IS_OCCUPIED)
			.anyMatch(r -> b.box().isInside(r.getPos()));
	}

	/** How far round its box's middle {@link #worked} looks: far enough to take in the whole of {@code b}. */
	private static int workedReach(Seats.Building b) {
		return Math.max(b.box().getXSpan(), Math.max(b.box().getYSpan(), b.box().getZSpan())) / 2 + 1;
	}

	/** At its spot: paid for, then set against the wall, if the spot's still free and its trade still lacks one. */
	private static void setUp(ServerLevel level, Villager v, Plan plan) {
		if (!level.getBlockState(plan.at).canBeReplaced() || v.getBrain().checkMemory(MemoryModuleType.JOB_SITE, MemoryStatus.VALUE_PRESENT)) {
			return;
		}
		if (!pay(level, v, costs(plan.block.getBlock()))) {
			say(level, v, "broke");
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.setBlock(plan.at, plan.block, Block.UPDATE_ALL);
		level.playSound(null, plan.at, plan.block.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.9F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, plan.at.getX() + 0.5, plan.at.getY() + 1.1, plan.at.getZ() + 0.5, 5, 0.3, 0.2, 0.3, 0.0);
		say(level, v, "build");
	}

	/** The block {@code trade} works at (the first block of the first kind of job site it takes), or null. */
	static @Nullable Block jobBlock(VillagerProfession trade) {
		return JOB_BLOCKS.computeIfAbsent(trade, p -> {
			for (Holder<PoiType> holder : BuiltInRegistries.POINT_OF_INTEREST_TYPE.asHolderIdMap()) {
				if (p.acquirableJobSite().test(holder) && !holder.value().matchingStates().isEmpty()) {
					return Optional.of(holder.value().matchingStates().iterator().next().getBlock());
				}
			}
			return Optional.empty();
		}).orElse(null);
	}

	/** Roughly what {@code block} takes to make (its recipe, in the raw things a town keeps): logs for wood, cobblestone, iron... */
	static List<Cost> costs(Block block) {
		Cost logs1 = log(1), logs2 = log(2);
		if (block == Blocks.COMPOSTER || block == Blocks.BARREL) {
			return List.of(logs2);
		}
		if (block == Blocks.FLETCHING_TABLE) {
			return List.of(logs1, item("flint", Items.FLINT, 2));
		}
		if (block == Blocks.CARTOGRAPHY_TABLE) {
			return List.of(logs1, item("paper", Items.PAPER, 2));
		}
		if (block == Blocks.LOOM) {
			return List.of(logs1, item("string", Items.STRING, 2));
		}
		if (block == Blocks.LECTERN) {
			return List.of(logs2, item("book", Items.BOOK, 3));
		}
		if (block == Blocks.SMITHING_TABLE) {
			return List.of(logs1, item("iron", Items.IRON_INGOT, 2));
		}
		if (block == Blocks.SMOKER) {
			return List.of(cobble(8), logs1);
		}
		if (block == Blocks.BLAST_FURNACE) {
			return List.of(cobble(8), item("iron", Items.IRON_INGOT, 5));
		}
		if (block == Blocks.STONECUTTER) {
			return List.of(cobble(3), item("iron", Items.IRON_INGOT, 1));
		}
		if (block == Blocks.GRINDSTONE) {
			return List.of(cobble(2), logs1);
		}
		if (block == Blocks.CAULDRON) {
			return List.of(item("iron", Items.IRON_INGOT, 7));
		}
		if (block == Blocks.BREWING_STAND) {
			return List.of(cobble(3), item("blaze_rod", Items.BLAZE_ROD, 1));
		}
		// ((Andy's pick w1) Homesteads' benches, from their own recipes: HomesteadTrades)
		HomesteadTrades bench = HomesteadTrades.ofBench(block);
		if (bench != null) {
			return switch (bench) {
				case LUMBERJACK -> List.of(logs1, item("iron", Items.IRON_INGOT, 1), new Cost("axe", stack -> stack.is(ItemTags.AXES), 1));
				case TRAPPER -> List.of(item("string", Items.STRING, 1), item("leather", Items.LEATHER, 1), new Cost("planks", stack -> stack.is(ItemTags.PLANKS), 1));
				case BEEKEEPER -> List.of(item("honey", Items.HONEY_BOTTLE, 1), item("glass", Items.GLASS, 1), item("stone_slab", Items.SMOOTH_STONE_SLAB, 1),
					item("iron", Items.IRON_INGOT, 1));
				case PROSPECTOR -> List.of(item("pickaxe", Items.IRON_PICKAXE, 1), item("iron", Items.IRON_INGOT, 1), new Cost("slab", stack -> HomesteadTrades.block(stack, net.minecraft.tags.BlockTags.SLABS), 1));
				case FORAGER -> List.of(item("vine", Items.VINE, 1), new Cost("flower", stack -> HomesteadTrades.block(stack, net.minecraft.tags.BlockTags.SMALL_FLOWERS), 1),
					new Cost("planks", stack -> stack.is(ItemTags.PLANKS), 1));
			};
		}
		// (another mod's job block: a couple of logs' worth of joinery)
		return List.of(logs2);
	}

	private static Cost log(int n) {
		return new Cost("log", stack -> stack.is(ItemTags.LOGS), n);
	}

	private static Cost cobble(int n) {
		return new Cost("cobblestone", Materials.accepts(Items.COBBLESTONE), n);
	}

	private static Cost item(String kind, net.minecraft.world.item.Item item, int n) {
		return new Cost(kind, stack -> stack.is(item), n);
	}

	private static long price(List<Cost> costs) {
		long total = 0L;
		for (Cost c : costs) {
			total += PRICES.getOrDefault(c.kind(), 100L) * c.count();
		}
		return total;
	}

	/** The realm whose storehouse {@code v} would buy from, if it has every material; null if none does. */
	private static @Nullable Faction store(ServerLevel level, Villager v, List<Cost> costs) {
		Faction realm = Factions.realmNear(level.getServer(), v.blockPosition(), Routines.WATCHED);
		if (realm == null || !Storage.loaded(level, realm)) {
			return null;
		}
		for (Cost c : costs) {
			if (Storage.count(level, realm, c.what()) < c.count()) {
				return null;
			}
		}
		return realm;
	}

	private static boolean canPay(ServerLevel level, Villager v, List<Cost> costs) {
		return store(level, v, costs) != null || NpcPockets.purse(level, v) >= price(costs);
	}

	/**
	 * Pays for {@code costs}: out of the realm's storehouse, the villager putting what it can of the price into it from its
	 * purse; else bought at market with its own coin, if it has the whole price. False if neither.
	 */
	private static boolean pay(ServerLevel level, Villager v, List<Cost> costs) {
		long price = price(costs);
		Faction realm = store(level, v, costs);
		if (realm != null) {
			for (Cost c : costs) {
				int left = c.count();
				while (left > 0) {
					ItemStack got = Storage.take(level, realm, c.what(), left);
					if (got.isEmpty()) {
						break;
					}
					left -= got.getCount();
				}
			}
			long paid = NpcPockets.take(level, v, price).value();
			if (paid > 0L) {
				for (ItemStack coin : com.jaymoskingdoms.money.Money.stacks(level, v.blockPosition(), paid)) {
					Storage.put(level, realm, coin);
				}
			}
			return true;
		}
		if (NpcPockets.purse(level, v) < price) {
			return false;
		}
		NpcPockets.take(level, v, price);
		return true;
	}

	// ---- floors and walls --------------------------------------------------------------------------------------------

	/** Somewhere a body can stand: room for feet and head, a floor under it. */
	private static boolean cell(ServerLevel level, BlockPos p) {
		return Loaded.made(level, p) && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
			&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
			&& Overgrowth.floor(level, p.below(), level.getBlockState(p.below())) && level.getFluidState(p).isEmpty()
			&& !(level.getBlockState(p).getBlock() instanceof DoorBlock);
	}

	/** Every spot of floor under a roof within {@code reach} of {@code from} on its level, flooded out from it (not through doors). */
	private static Set<BlockPos> floor(ServerLevel level, BlockPos from, int reach) {
		Set<BlockPos> out = new HashSet<>();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				BlockPos p = from.offset(dx, 0, dz);
				if (cell(level, p) && Overgrowth.roofed(level, p)) {
					out.add(p);
				}
			}
		}
		return out;
	}

	/** The spots of {@code cells} reached from {@code from} walking across. */
	private static Set<BlockPos> reach(Set<BlockPos> cells, BlockPos from) {
		Set<BlockPos> seen = new HashSet<>();
		if (!cells.contains(from)) {
			return seen;
		}
		Deque<BlockPos> todo = new ArrayDeque<>();
		seen.add(from);
		todo.add(from);
		while (!todo.isEmpty() && seen.size() < MOST_FLOOR) {
			BlockPos p = todo.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = p.relative(d);
				if (cells.contains(n) && seen.add(n)) {
					todo.add(n);
				}
			}
		}
		return seen;
	}

	/**
	 * A spot of {@code floor} against a wall, not by a door, that can take a block and leave the floor whole (and no smaller
	 * than {@link #FLOOR_LEFT}) with each of {@code keepReachable} still beside it; nearest the middle of the room, or null.
	 * {@code notAt}: a spot it mustn't be.
	 */
	private static @Nullable BlockPos wallSpot(ServerLevel level, Set<BlockPos> floor, List<BlockPos> keepReachable, @Nullable BlockPos notAt) {
		if (floor.size() - 1 < FLOOR_LEFT) {
			return null;
		}
		double mx = 0, mz = 0;
		for (BlockPos p : floor) {
			mx += p.getX();
			mz += p.getZ();
		}
		BlockPos middle = BlockPos.containing(mx / floor.size(), floor.iterator().next().getY(), mz / floor.size());
		List<BlockPos> order = new ArrayList<>(floor);
		order.sort(Comparator.comparingDouble((BlockPos p) -> p.distSqr(middle)).thenComparingLong(BlockPos::asLong));
		for (BlockPos c : order) {
			if (c.equals(notAt) || byDoor(level, c) || !Interiors.againstWall(level, c) || !level.getBlockState(c).canBeReplaced()) {
				continue;
			}
			Set<BlockPos> rest = new HashSet<>(floor);
			rest.remove(c);
			if (reach(rest, rest.iterator().next()).size() != rest.size() || !Interiors.beside(rest, c)) {
				continue;
			}
			boolean fine = true;
			for (BlockPos k : keepReachable) {
				fine &= !k.equals(c) && (Interiors.beside(rest, k) || !Interiors.beside(floor, k));
			}
			if (fine) {
				return c;
			}
		}
		return null;
	}

	/** A door beside {@code c}, or in it. */
	private static boolean byDoor(ServerLevel level, BlockPos c) {
		if (level.getBlockState(c).getBlock() instanceof DoorBlock) {
			return true;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(c.relative(d)).getBlock() instanceof DoorBlock || level.getBlockState(c.relative(d)).getBlock() instanceof FenceGateBlock) {
				return true;
			}
		}
		return false;
	}

	/** {@code v}'s bed (MCA's home, else its own), in this level. */
	private static Optional<BlockPos> home(ServerLevel level, Villager v) {
		return McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(GlobalPos::pos);
	}

	/** For the scanner's dev view: what {@code v} is on its way to do to its room, or null. */
	static @Nullable String doing(Villager v) {
		Plan plan = PLANS.get(v.getUUID());
		if (plan == null) {
			return null;
		}
		String block = BuiltInRegistries.BLOCK.getKey(plan.block.getBlock()).getPath();
		return (plan.work == Work.BUILD ? "setting up " : plan.moveTo != null ? "moving " : "clearing ") + block;
	}

	/** {@code v} is on its way to clear its room or set up its job block ({@link Routines} leaves it be). */
	static boolean busy(Villager v) {
		return PLANS.containsKey(v.getUUID());
	}

	private static void say(ServerLevel level, Villager v, String what) {
		Speech.say(level, v, Component.translatable("homemaking.jaymoskingdoms." + what + "." + v.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}
}
