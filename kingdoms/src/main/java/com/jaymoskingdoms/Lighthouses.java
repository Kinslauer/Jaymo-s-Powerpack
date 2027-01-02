package com.jaymoskingdoms;

import com.jaymoskingdoms.graveyard.blocks.BrazierBlock;
import com.jaymoskingdoms.graveyard.init.TGBlocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lighthouses (Andy's picks for the Hind's Men film): every town and village by the sea has one, striped red and white, on a
 * rock of its own {@link #SHORE_LEAST} to {@link #SHORE_MOST} blocks off the shore, with a small jetty and a rowing boat on
 * the side that looks to the town. A keeper lives at the foot of it. At dusk they climb up and light the lamp, stand the
 * night beside it, and put it out at dawn; while it burns its beam sweeps round, drawn by every client from {@link #LIT}
 * ({@code LighthouseBeams}), far past where the tower itself is loaded. Kill the keeper and it stays dark until somebody
 * lights it: flint and steel or a fire charge on the lamp, and that flame burns until it's put out.
 *
 * <p>A town's rock is looked for and raised out of sight of every player ({@link #UNSEEN}), all in one go, once.
 */
public final class Lighthouses {
	/** How far off the shore a rock stands (blocks), and how far from the town's seat one is looked for. */
	static final int SHORE_LEAST = 20, SHORE_MOST = 40, NEAREST = 24, FARTHEST = 150;
	/** How deep the water may be there, how near another lighthouse may stand, and how clear of a harbour's moorings. */
	static final int SHALLOW = 3, DEEP = 14, APART = 200, MOORING_CLEAR = 28;
	/** Nobody within this of a rock when it's raised. */
	static final double UNSEEN = 72.0;
	/** How often (ticks) the towns are looked to, and how long one with no place for it waits to be asked again. */
	static final int LOOK_TICKS = 200, ASK_AGAIN = 20 * 60 * 20;
	/** The tower: how wide it is below and above, where it narrows, and how high over its floor the lamp room's floor is. */
	static final float WIDE = 3.4F, NARROW = 2.5F;
	static final int NARROWS = 9, TOP = 21, STRIPE = 3;
	/** The night watch (time of day, ticks). */
	static final int DUSK = 12300, DAWN = 23200;
	/** How fast the keeper climbs, and walks to the ladder. */
	private static final double CLIMB = 0.18, WALK = 0.6;
	/** A keeper who can't get up (or down) in this long is put there. */
	private static final int STUCK = 20 * 60;
	static final String KEEPER = "jaymoskingdoms.lighthouse_keeper";
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	/** One lighthouse: the middle of its floor, which way the town is, and who keeps it (none: nobody does). */
	record House(BlockPos floor, Direction town, Optional<UUID> keeper) {
		static final Codec<House> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("floor").forGetter(House::floor),
			Direction.CODEC.fieldOf("town").forGetter(House::town),
			UUIDUtil.CODEC.optionalFieldOf("keeper").forGetter(House::keeper)).apply(i, House::new));

		BlockPos lamp() {
			return this.floor.above(TOP + 1);
		}

		/** The keeper's place by the lamp, beside the head of the ladder. */
		BlockPos post() {
			return this.ladder().above(TOP + 1).relative(this.town.getClockWise());
		}

		/** The ladder's column, at the floor's height: behind the post in the middle, away from the door. */
		BlockPos ladder() {
			return this.floor.relative(this.town.getOpposite());
		}
	}

	/** Saved: each town's lighthouse, by its id. */
	static final AttachmentType<Map<String, House>> HOUSES = AttachmentRegistry.create(JaymosKingdoms.id("lighthouses"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, House.CODEC)));
	/** Saved and synced to everyone there: the lamps burning now, loaded or not. */
	public static final AttachmentType<List<Long>> LIT = AttachmentRegistry.create(JaymosKingdoms.id("lighthouses_lit"),
		builder -> builder.persistent(Codec.LONG.listOf()).syncWith(ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	private static final Map<Integer, Long> ASKED = new HashMap<>();
	/** By keeper: when they set out, and which way (1: up). */
	private static final Map<UUID, long[]> SET_OUT = new HashMap<>();
	/** Lighthouses whose ground was loaded at the last look: one that has just come in is put as it should be by now. */
	private static final Set<BlockPos> THERE = new HashSet<>();

	private Lighthouses() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Lighthouses::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKED.clear();
			SET_OUT.clear();
			THERE.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.entityTags().contains(KEEPER) && entity.level() instanceof ServerLevel level) {
				gone(level, entity.getUUID());
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> use(player, level, hand, hit.getBlockPos()));
	}

	static Map<String, House> houses(ServerLevel level) {
		return level.getAttachedOrElse(HOUSES, Map.of());
	}

	private static void put(ServerLevel level, String id, House house) {
		Map<String, House> all = new HashMap<>(houses(level));
		all.put(id, house);
		level.setAttached(HOUSES, Map.copyOf(all));
	}

	/** The keeper of a lighthouse is dead: nobody lights it now. */
	static void gone(ServerLevel level, UUID keeper) {
		houses(level).forEach((id, h) -> {
			if (h.keeper().filter(keeper::equals).isPresent()) {
				put(level, id, new House(h.floor(), h.town(), Optional.empty()));
			}
		});
		SET_OUT.remove(keeper);
	}

	/** Set by the tests, in place of the hour. */
	static @Nullable Boolean nightNow;

	static boolean night(ServerLevel level) {
		if (nightNow != null) {
			return nightNow;
		}
		long time = Royals.timeOfDay(level);
		return time >= DUSK && time < DAWN;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 20 == 7) {
			lamps(level);
		}
		if (now % LOOK_TICKS == 53) {
			look(level);
		}
	}

	// ---- the lamps ---------------------------------------------------------------------------------------------------------

	/** Which lamps burn: as they stand where they're loaded; where they aren't, as their keeper would have them. */
	static void lamps(ServerLevel level) {
		Map<String, House> houses = houses(level);
		if (houses.isEmpty()) {
			return;
		}
		List<Long> was = level.getAttachedOrElse(LIT, List.of()), lit = new ArrayList<>();
		boolean night = night(level);
		for (House h : houses.values()) {
			BlockPos lamp = h.lamp();
			if (level.isPositionEntityTicking(lamp)) {
				if (THERE.add(lamp) && h.keeper().isPresent() && lamp(level, lamp) && lit(level, lamp) != night) {
					// (they've been at it while nobody was by)
					level.setBlock(lamp, level.getBlockState(lamp).setValue(BrazierBlock.LIT, night), Block.UPDATE_ALL);
				}
				if (lamp(level, lamp) && lit(level, lamp)) {
					lit.add(lamp.asLong());
				}
			} else {
				THERE.remove(lamp);
				if (h.keeper().isPresent() ? night : was.contains(lamp.asLong())) {
					lit.add(lamp.asLong());
				}
			}
		}
		lit.sort(null);
		if (!lit.equals(was)) {
			level.setAttached(LIT, List.copyOf(lit));
		}
	}

	private static boolean lamp(Level level, BlockPos at) {
		return level.getBlockState(at).is(TGBlocks.FIRE_BRAZIER.get());
	}

	private static boolean lit(Level level, BlockPos at) {
		return level.getBlockState(at).getValue(BrazierBlock.LIT);
	}

	/** Puts a flame to the lamp, or puts it out. */
	static void light(ServerLevel level, BlockPos lamp, boolean lit, @Nullable LivingEntity by) {
		if (!lamp(level, lamp) || lit(level, lamp) == lit) {
			return;
		}
		level.setBlock(lamp, level.getBlockState(lamp).setValue(BrazierBlock.LIT, lit), Block.UPDATE_ALL);
		level.playSound(null, lamp, lit ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 1.0F);
		if (lit) {
			level.playSound(null, lamp, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.8F, 0.7F);
		}
		if (by != null) {
			by.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
		lamps(level);
	}

	/** Flint and steel, or a fire charge, on a dark lamp lights it. */
	private static InteractionResult use(Player player, Level world, InteractionHand hand, BlockPos at) {
		ItemStack held = player.getItemInHand(hand);
		boolean flint = held.is(Items.FLINT_AND_STEEL);
		if (!flint && !held.is(Items.FIRE_CHARGE) || player.isSpectator() || !lamp(world, at) || lit(world, at)) {
			return InteractionResult.PASS;
		}
		if (!(world instanceof ServerLevel level)) {
			// (only the server knows it for a lighthouse's: it has the last word)
			return InteractionResult.PASS;
		}
		if (houses(level).values().stream().noneMatch(h -> h.lamp().equals(at))) {
			return InteractionResult.PASS;
		}
		light(level, at, true, player);
		if (flint) {
			held.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
		} else {
			held.consume(1, player);
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	// ---- the keeper --------------------------------------------------------------------------------------------------------

	static @Nullable House kept(ServerLevel level, Entity who) {
		UUID id = who.getUUID();
		for (House h : houses(level).values()) {
			if (h.keeper().isPresent() && h.keeper().get().equals(id)) {
				return h;
			}
		}
		return null;
	}

	/** The keeper's round: up the ladder at dusk, the lamp lit, the night beside it, and down again at dawn. True while this has their body. */
	static boolean brainStep(Mob who) {
		if (!who.entityTags().contains(KEEPER) || !(who instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level)
			|| mob.getTarget() != null || Downed.isDowned(mob) || McaCompat.LOADED && McaCompat.busy(mob)) {
			return false;
		}
		House h = kept(level, mob);
		if (h == null) {
			return false;
		}
		return round(level, mob, h, night(level));
	}

	static boolean round(ServerLevel level, PathfinderMob mob, House h, boolean night) {
		BlockPos post = h.post();
		// (up is all the way up; down is down off the ladder's foot, under the floor over their room)
		boolean aloft = mob.getY() > (night ? post.getY() - 0.1 : h.floor().getY() + 2.0);
		long now = level.getGameTime();
		if (night && mob.isSleeping()) {
			// (dusk: up out of bed)
			mob.stopSleeping();
		}
		if (aloft == night) {
			SET_OUT.remove(mob.getUUID());
			TowerWatch.lamp(mob, night);
			if (!night) {
				return false;
			}
			mob.getNavigation().stop();
			BlockPos shaft = h.ladder();
			if (mob.getBlockX() == shaft.getX() && mob.getBlockZ() == shaft.getZ()) {
				// (still over the shaft: held up at the lamp room's floor and swung off onto it)
				mob.resetFallDistance();
				mob.setDeltaMovement((post.getX() - shaft.getX()) * 0.2, 0.08 + (post.getY() + 0.1 - mob.getY()) * 0.5, (post.getZ() - shaft.getZ()) * 0.2);
				return true;
			}
			Vec3 off = Vec3.atBottomCenterOf(post).subtract(mob.position()).multiply(1.0, 0.0, 1.0);
			if (off.lengthSqr() > 0.04) {
				mob.getMoveControl().setWantedPosition(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, WALK);
				return true;
			}
			if (mob.tickCount % 40 == 0) {
				light(level, h.lamp(), true, mob);
			}
			// (out to sea, mostly, and a look at the flame now and then)
			Vec3 sea = mob.tickCount / 200 % 5 == 0 ? Vec3.atCenterOf(h.lamp())
				: mob.getEyePosition().add(Vec3.atLowerCornerOf(h.town().getOpposite().getUnitVec3i()).yRot((mob.tickCount / 200 % 3 - 1) * 0.7F).scale(20.0));
			mob.getLookControl().setLookAt(sea);
			return true;
		}
		long[] out = SET_OUT.computeIfAbsent(mob.getUUID(), id -> new long[] {now, night ? 1 : 0});
		if (out[1] != (night ? 1 : 0)) {
			out[0] = now;
			out[1] = night ? 1 : 0;
		}
		if (!night) {
			light(level, h.lamp(), false, mob);
		}
		BlockPos rungs = h.ladder();
		if (now - out[0] > STUCK) {
			Vec3 to = Vec3.atBottomCenterOf(night ? post : h.floor().relative(h.town().getClockWise()).above());
			mob.snapTo(to.x, to.y, to.z);
			SET_OUT.remove(mob.getUUID());
			return true;
		}
		// (a little out from the rungs: a broad keeper's side catches on the ladder from dead centre)
		Vec3 foot = Vec3.atBottomCenterOf(rungs).add(Vec3.atLowerCornerOf(h.town().getOpposite().getUnitVec3i()).scale(0.1));
		double x = foot.x - mob.getX(), z = foot.z - mob.getZ();
		boolean on = mob.getBlockX() == rungs.getX() && mob.getBlockZ() == rungs.getZ();
		mob.resetFallDistance();
		if (!on && mob.getY() > h.floor().getY() + 4.0) {
			// up in the shaft or the lamp room, off the ladder: over to it
			mob.getNavigation().stop();
			mob.getMoveControl().setWantedPosition(foot.x, mob.getY(), foot.z, WALK);
			return true;
		}
		if (night) {
			if (on && mob.getY() > h.floor().getY()) {
				boolean up = mob.getY() >= post.getY();
				mob.getNavigation().stop();
				mob.setDeltaMovement(up ? (post.getX() - rungs.getX()) * 0.2 : x * 0.2, up ? 0.0 : CLIMB, up ? (post.getZ() - rungs.getZ()) * 0.2 : z * 0.2);
			} else {
				to(mob, foot.add(0.0, 1.0, 0.0));
			}
			return true;
		}
		mob.getNavigation().stop();
		mob.setDeltaMovement(x * 0.2, -CLIMB, z * 0.2);
		return true;
	}

	/** On foot to {@code at}: by the last step straight, and by their own way-finding before it. */
	private static void to(PathfinderMob mob, Vec3 at) {
		if (at.distanceToSqr(mob.position()) < 3.0) {
			mob.getNavigation().stop();
			mob.getMoveControl().setWantedPosition(at.x, at.y, at.z, WALK);
		} else if (mob.getNavigation().isDone() || mob.tickCount % 40 == 0) {
			mob.getNavigation().moveTo(mob.getNavigation().createPath(BlockPos.containing(at), 1), WALK);
		}
	}

	// ---- where one stands --------------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		long now = level.getGameTime();
		Map<String, House> houses = houses(level);
		for (Faction f : Factions.all(level.getServer())) {
			BlockPos seat = f.seat();
			if (f.fallen() || f.is(FactionType.BARBARIAN) || seat == null || houses.containsKey(Integer.toString(f.id()))
				|| now < ASKED.getOrDefault(f.id(), 0L) || !level.isPositionEntityTicking(seat)) {
				continue;
			}
			ASKED.put(f.id(), now + ASK_AGAIN);
			BlockPos rock = site(level, seat, Navies.harbour(level.getServer(), f.id()));
			if (rock != null) {
				raise(level, f.id(), rock, Direction.getApproximateNearest(Vec3.atCenterOf(seat).subtract(Vec3.atCenterOf(rock)).multiply(1.0, 0.0, 1.0)));
			}
			// (one town at a look: a search and a build are work enough for one tick)
			return;
		}
	}

	/** The nearest place to {@code seat} for a lighthouse's rock, at the top of the water; null for none (or none loaded and unwatched). */
	static @Nullable BlockPos site(ServerLevel level, BlockPos seat, Navies.@Nullable Harbour harbour) {
		for (int r = NEAREST; r <= FARTHEST; r += 6) {
			int ways = Math.max(12, r / 3);
			for (int i = 0; i < ways; i++) {
				double a = Math.PI * 2.0 * i / ways;
				BlockPos at = water(level, seat.getX() + Mth.floor(Math.cos(a) * r), seat.getZ() + Mth.floor(Math.sin(a) * r), SHALLOW);
				if (at != null && at.getY() - level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) < DEEP && fits(level, at, harbour)) {
					return at;
				}
			}
		}
		return null;
	}

	/** The top water block of the sea at (x, z), at least {@code deep} over its floor; null for none there. */
	private static @Nullable BlockPos water(ServerLevel level, int x, int z, int deep) {
		if (!Loaded.made(level, x, z)) {
			return null;
		}
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		BlockPos at = new BlockPos(x, top - 1, z);
		return top - level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) >= deep && level.getFluidState(at).is(FluidTags.WATER)
			&& (level.getBiome(at).is(BiomeTags.IS_OCEAN) || level.getBiome(at).is(BiomeTags.IS_BEACH)) ? at : null;
	}

	private static boolean fits(ServerLevel level, BlockPos at, Navies.@Nullable Harbour harbour) {
		if (level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), UNSEEN, false) != null
			|| !Loaded.made(level, at.getX() - 20, at.getZ() - 20, at.getX() + 20, at.getZ() + 20)
			|| harbour != null && (near(at, harbour.mooring(), MOORING_CLEAR) || near(at, harbour.pier(), MOORING_CLEAR))) {
			return false;
		}
		for (House h : houses(level).values()) {
			if (near(at, h.floor(), APART)) {
				return false;
			}
		}
		// open water all round, as far as the shore has to be off; and a shore not too far past that
		for (int r = 6; r < SHORE_LEAST; r += 4) {
			for (int i = 0; i < 16; i++) {
				BlockPos by = water(level, at.getX() + Mth.floor(Math.cos(i * Math.PI / 8.0) * r), at.getZ() + Mth.floor(Math.sin(i * Math.PI / 8.0) * r), 1);
				if (by == null || by.getY() != at.getY()) {
					return false;
				}
			}
		}
		for (int r = SHORE_LEAST; r <= SHORE_MOST; r += 4) {
			for (int i = 0; i < 16; i++) {
				int x = at.getX() + Mth.floor(Math.cos(i * Math.PI / 8.0) * r), z = at.getZ() + Mth.floor(Math.sin(i * Math.PI / 8.0) * r);
				if (Loaded.made(level, x, z) && level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) > at.getY()) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean near(BlockPos a, BlockPos b, int within) {
		double x = a.getX() - b.getX(), z = a.getZ() - b.getZ();
		return x * x + z * z < (double)within * within;
	}

	// ---- building it -------------------------------------------------------------------------------------------------------

	/** The rock, the tower, the jetty, the boat and the keeper, at {@code sea} (the top of the water), looking to {@code town}. */
	static House raise(ServerLevel level, int realm, BlockPos sea, Direction town) {
		RandomSource random = RandomSource.create(sea.asLong());
		BlockPos floor = sea.above(2);
		// (or Flowing Fluids heaps the sea they replace up round them, in a hill)
		StillWater.hold(() -> {
			rock(level, sea, random);
			tower(level, floor, town);
			jetty(level, sea, town);
		});
		LivingEntity keeper = keeper(level, floor, town, random.nextBoolean(), random.nextInt(3) != 0);
		House h = new House(floor, town, Optional.ofNullable(keeper).map(Entity::getUUID));
		put(level, Integer.toString(realm), h);
		JaymosKingdoms.LOGGER.debug("A lighthouse for {} at {}", realm, floor.toShortString());
		return h;
	}

	/** Their keeper, in the room at the foot: the sky's light is still in the tower the moment it's built, which reads as a roof. */
	static @Nullable LivingEntity keeper(ServerLevel level, BlockPos floor, Direction town, boolean female, boolean old) {
		Vec3 in = Vec3.atBottomCenterOf(floor.relative(town.getClockWise()).above());
		LivingEntity keeper = OrbHunt.keeper(level, in, town.toYRot(), female, false, old, floor.above(), KEEPER);
		if (keeper != null) {
			keeper.snapTo(in.x, in.y, in.z, town.toYRot(), 0.0F);
		}
		return keeper;
	}

	private static void set(ServerLevel level, BlockPos at, BlockState state) {
		level.setBlock(at, state, QUIET);
	}

	private static BlockState stone(RandomSource random, boolean wet) {
		int n = random.nextInt(100);
		Block b = n < 44 ? Blocks.STONE : n < 64 ? Blocks.ANDESITE : n < 80 ? Blocks.COBBLESTONE : n < 90 ? Blocks.TUFF : wet ? Blocks.MOSSY_COBBLESTONE : Blocks.STONE;
		return b.defaultBlockState();
	}

	/** A rough rock up from the sea bed: flat on top for the tower, stepping down to the water, and wider below it. */
	private static void rock(ServerLevel level, BlockPos sea, RandomSource random) {
		float[] rough = new float[16];
		for (int i = 0; i < rough.length; i++) {
			rough[i] = random.nextFloat() * 2.4F;
		}
		int most = 19;
		for (int x = -most; x <= most; x++) {
			for (int z = -most; z <= most; z++) {
				float d = Mth.sqrt(x * x + z * z);
				float way = (float)(Mth.atan2(z, x) / (Math.PI * 2.0) + 1.0) * rough.length;
				int i = Mth.floor(way);
				d -= Mth.lerp(way - i, rough[i % rough.length], rough[(i + 1) % rough.length]);
				int top = d <= 4.6F ? 2 : d <= 6.2F ? 1 : d <= 7.4F ? 0 : -Mth.ceil((d - 7.4F) * 1.7F);
				BlockPos column = sea.offset(x, 0, z);
				int bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR, column.getX(), column.getZ()) - sea.getY();
				// (weed and the like standing in the way of a rock or just over it goes with the water it stood in)
				for (int y = Math.max(bed - 1, -DEEP - 6); y <= top; y++) {
					set(level, column.above(y), stone(random, y <= 0));
				}
			}
		}
	}

	/** Whether (a, b) off the middle is inside a round {@code r} across the half, and whether it's the edge of it. */
	private static boolean in(int a, int b, float r) {
		return a * a + b * b <= r * r;
	}

	private static boolean edge(int a, int b, float r) {
		return in(a, b, r) && !(in(a + 1, b, r) && in(a - 1, b, r) && in(a, b + 1, r) && in(a, b - 1, r));
	}

	static void tower(ServerLevel level, BlockPos floor, Direction town) {
		Direction side = town.getClockWise(), back = town.getOpposite();
		BlockState red = Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState(), white = Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState();
		BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), post = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
		for (int y = 0; y <= TOP; y++) {
			float r = y < NARROWS ? WIDE : NARROW;
			BlockState paint = (y / STRIPE) % 2 == 0 ? white : red;
			for (int a = -3; a <= 3; a++) {
				for (int b = -3; b <= 3; b++) {
					BlockPos at = floor.relative(town, a).relative(side, b).above(y);
					boolean wall = edge(a, b, r) || y == NARROWS - 1 && in(a, b, WIDE) && (!in(a, b, NARROW) || edge(a, b, NARROW));
					if (y == 0 && in(a, b, WIDE)) {
						set(level, at, edge(a, b, WIDE) ? Blocks.STONE_BRICKS.defaultBlockState() : planks);
					} else if (y == TOP && in(a, b, WIDE)) {
						// (the walk round the lamp room stands out over the narrow part)
						set(level, at, planks);
					} else if (wall) {
						set(level, at, paint);
					} else if (in(a, b, r)) {
						// (a room to sleep and cook in, and a floor over it)
						set(level, at, y == 5 ? planks : air);
					}
				}
			}
			set(level, floor.above(y), post);
			if (y > 0) {
				set(level, floor.relative(back).above(y), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, back));
			}
		}
		// the door, on the town's side, and small panes up the shaft
		BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, back);
		set(level, floor.relative(town, 3).above(1), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(level, floor.relative(town, 3).above(2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		for (Direction d : new Direction[] {side, side.getOpposite()}) {
			set(level, floor.relative(d, 3).above(2), Blocks.GLASS.defaultBlockState());
		}
		set(level, floor.relative(town, 2).above(10), Blocks.GLASS.defaultBlockState());
		set(level, floor.relative(back, 2).above(13), Blocks.GLASS.defaultBlockState());
		set(level, floor.relative(town, 2).above(16), Blocks.GLASS.defaultBlockState());
		// the keeper's things: a bed, a chest, a barrel of oil, a table, and a lantern over them
		BlockState bed = Blocks.BED.pick(DyeColor.BLUE).defaultBlockState().setValue(BedBlock.FACING, back);
		BlockPos foot = floor.relative(side, 2).above();
		set(level, foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
		set(level, foot.relative(back), bed.setValue(BedBlock.PART, BedPart.HEAD));
		set(level, floor.relative(side, -2).above(), Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, side));
		set(level, floor.relative(side, -2).relative(back).above(), Blocks.BARREL.defaultBlockState());
		set(level, floor.relative(side, -2).relative(town).above(), Blocks.SMOKER.defaultBlockState());
		BlockState lantern = Blocks.LANTERN.defaultBlockState(), hung = lantern.setValue(LanternBlock.HANGING, true);
		set(level, floor.relative(town).above(4), hung);
		set(level, floor.relative(town).above(6), lantern);
		set(level, floor.relative(town).above(TOP - 1), hung);
		// the lamp room: glass all round but for a way out onto the walk, a rail, and the red cap
		for (int a = -4; a <= 4; a++) {
			for (int b = -4; b <= 4; b++) {
				BlockPos at = floor.relative(town, a).relative(side, b);
				for (int y = TOP + 1; y <= TOP + 3; y++) {
					if (edge(a, b, NARROW)) {
						set(level, at.above(y), a == 2 && b == 0 && y < TOP + 3 ? air : Blocks.GLASS.defaultBlockState());
					} else if (y == TOP + 1 && edge(a, b, WIDE)) {
						set(level, at.above(y), Blocks.SPRUCE_FENCE.defaultBlockState());
					} else if (in(a, b, WIDE)) {
						set(level, at.above(y), air);
					}
				}
				if (in(a, b, 3.0F)) {
					set(level, at.above(TOP + 4), red);
				}
				if (in(a, b, 1.5F)) {
					set(level, at.above(TOP + 5), red);
				}
			}
		}
		set(level, floor.above(TOP + 6), red);
		set(level, floor.above(TOP + 7), CampBuildings.named("lightning_rod"));
		level.setBlock(floor.above(TOP + 1), TGBlocks.FIRE_BRAZIER.get().defaultBlockState(), Block.UPDATE_ALL);
		// (fences take their neighbours' hands only when told)
		for (int a = -3; a <= 3; a++) {
			for (int b = -3; b <= 3; b++) {
				if (edge(a, b, WIDE)) {
					BlockPos at = floor.relative(town, a).relative(side, b).above(TOP + 1);
					level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), QUIET);
				}
			}
		}
	}

	/** A short jetty from the door's side of the rock out toward the town, a lantern at its end and a rowing boat beside it. */
	private static void jetty(ServerLevel level, BlockPos sea, Direction town) {
		Direction side = town.getClockWise();
		for (int i = 6; i <= 15; i++) {
			for (int s = 0; s <= 1; s++) {
				BlockPos at = sea.relative(town, i).relative(side, s).above();
				set(level, at, Blocks.SPRUCE_PLANKS.defaultBlockState());
				for (int y = 1; y <= 3; y++) {
					set(level, at.above(y), Blocks.AIR.defaultBlockState());
				}
				for (int y = 1; i % 4 == 3 && y <= DEEP + 4 && level.getFluidState(at.below(y)).is(FluidTags.WATER); y++) {
					set(level, at.below(y), Blocks.SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.WATERLOGGED, true));
				}
			}
		}
		BlockPos end = sea.relative(town, 15).relative(side).above(2);
		set(level, end, Blocks.SPRUCE_FENCE.defaultBlockState());
		level.setBlock(end.above(), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
		Entity boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.STRUCTURE);
		if (boat != null) {
			Vec3 at = Vec3.atBottomCenterOf(sea.relative(town, 13).relative(side.getOpposite(), 2)).add(0.0, 0.8, 0.0);
			boat.snapTo(at.x, at.y, at.z, town.toYRot(), 0.0F);
			level.addFreshEntity(boat);
		}
	}
}
