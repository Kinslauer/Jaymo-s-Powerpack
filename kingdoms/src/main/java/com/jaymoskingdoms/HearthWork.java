package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Villagers at Hearthstead's furniture (Andy's picks, 2026-12-02: work spots, seats). Through the working day a villager
 * whose trade has a work spot near them goes to it and works there, hands moving, with its sound: a cook at a cooking
 * pot, bread oven or kitchen counter, a dairy hand at the butter churn and cheese press, a weaver at the spinning wheel
 * and weaving frame, the tailor at the sewing table, the potter at the wheel, a cooper or fletcher at the carpenter's
 * bench, a smith at the anvil stump, the dyer at the dye vats, the cider maker at the cider barrel, the cartographer at
 * the map table, the glassblower at a furnace ({@link #SPOTS}). Out of work hours, folk with nothing else to do sit down:
 * at a table for supper, the old in a rocking chair or armchair of an afternoon, and now and then someone idle on a
 * bench in the square or a garden. Each lets go when something else needs them (a fight, a hurt, a talk). Players sit
 * on the same seats ({@link HearthFurniture}).
 */
public final class HearthWork {
	static final int EVERY = 20;
	/** Villagers this near a player are minded; a spot or seat is looked for this far round them. */
	static final double AROUND = 40.0;
	static final int SPOT_REACH = 16, SUPPER_REACH = 8, BENCH_REACH = 20;
	/** A spot is reached within this (blocks). */
	static final double AT = 2.2;
	/** The hours (time of day): work, the afternoon, supper. */
	static final long WORK_FROM = 2000L, WORK_TO = 9000L, AFTERNOON_TO = 11000L, SUPPER_FROM = 11000L, SUPPER_TO = 12300L;
	/** An idle villager sits on a bench one time in this many it's asked; for this long. */
	static final int BENCH_CHANCE = 6, BENCH_TICKS = 1600;
	/** A walk to a spot that hasn't got there by now is given up. */
	static final long WALK_TICKS = 600L;

	/** Each trade's work spots (Hearthstead's furniture by name; a furnace for the glassblower). */
	static final Map<String, List<String>> SPOTS = Map.ofEntries(
		Map.entry("jaymoskingdoms:cook", List.of("cooking_pot", "bread_oven", "kitchen_counter")),
		Map.entry("jaymoskingdoms:dairy_hand", List.of("butter_churn", "cheese_press")),
		Map.entry("jaymoskingdoms:weaver", List.of("spinning_wheel", "weaving_frame")),
		Map.entry("minecraft:shepherd", List.of("sewing_table", "spinning_wheel")),
		Map.entry("jaymoskingdoms:potter", List.of("potters_wheel")),
		Map.entry("jaymoskingdoms:cooper", List.of("carpenter_bench")),
		Map.entry("minecraft:fletcher", List.of("carpenter_bench")),
		Map.entry("minecraft:toolsmith", List.of("anvil_stump")),
		Map.entry("minecraft:weaponsmith", List.of("anvil_stump")),
		Map.entry("minecraft:armorer", List.of("anvil_stump")),
		Map.entry("jaymoskingdoms:dyer", List.of("dye_vats")),
		Map.entry("jaymoskingdoms:cider_maker", List.of("cider_barrel")),
		Map.entry("minecraft:cartographer", List.of("map_table")),
		Map.entry("jaymoskingdoms:glassblower", List.of("furnace")));

	enum Kind { WORK, SIT }

	private static final class Doing {
		final Kind kind;
		final BlockPos spot;
		final double height;
		final float yaw;
		final long until;
		final long started;

		Doing(Kind kind, BlockPos spot, double height, float yaw, long until, long started) {
			this.kind = kind;
			this.spot = spot;
			this.height = height;
			this.yaw = yaw;
			this.until = until;
			this.started = started;
		}
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();

	private HearthWork() {
	}

	static void register() {
		if (!Hearthstead.LOADED) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(HearthWork::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DOING.clear());
	}

	/** {@code v} is at a work spot or a seat of ours. */
	public static boolean busy(Villager v) {
		return DOING.containsKey(v.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			long t = Royals.timeOfDay(level);
			long now = level.getGameTime();
			Set<UUID> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(AROUND), Villager::isAlive)) {
					if (!seen.add(v.getUUID())) {
						continue;
					}
					Doing d = DOING.get(v.getUUID());
					if (d != null) {
						carryOn(level, v, d, t, now);
					} else if (!HearthDays.busy(v)) {
						begin(level, v, t, now);
					}
				}
			}
		}
		if (DOING.size() > 1024) {
			DOING.clear();
		}
	}

	private static void begin(ServerLevel level, Villager v, long t, long now) {
		if (!Routines.idle(v) || Routines.busy(v) || Meals.eating(v) || Festivals.going(v)) {
			return;
		}
		String trade = String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()));
		List<String> spots = SPOTS.get(trade);
		if (t >= WORK_FROM && t < WORK_TO && spots != null && !v.isBaby()) {
			BlockPos spot = nearest(level, v.blockPosition(), SPOT_REACH, spots::contains);
			if (spot != null) {
				DOING.put(v.getUUID(), new Doing(Kind.WORK, spot, 0, 0, WORK_TO, now));
			}
			return;
		}
		if (!Routines.freeOf(v, t)) {
			return;
		}
		if (t >= SUPPER_FROM && t < SUPPER_TO) {
			sitAtTable(level, v, now);
		} else if (t >= WORK_TO && t < AFTERNOON_TO && v instanceof Aging a && CourtWizards.isElder(level, a)) {
			sitOn(level, v, SPOT_REACH, s -> s.equals("rocking_chair") || s.equals("armchair"), AFTERNOON_TO, now, t);
		} else if (t >= WORK_FROM && t < AFTERNOON_TO && !v.isBaby() && !SeatLife.full(v) && v.getRandom().nextInt(BENCH_CHANCE) == 0) {
			sitOn(level, v, BENCH_REACH, s -> s.endsWith("_bench") || s.equals("hay_seat"), t + BENCH_TICKS, now, t);
		}
	}

	/** A seat beside a table near {@code v}, facing the table, till supper's over. */
	private static void sitAtTable(ServerLevel level, Villager v, long now) {
		Map<BlockPos, Double> seats = HearthFurniture.seatsNear(level, v.blockPosition(), SUPPER_REACH, s -> true);
		BlockPos best = null;
		Direction toTable = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos seat : seats.keySet()) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				String n = Hearthstead.name(level.getBlockState(seat.relative(d)));
				if (n != null && Hearthstead.TABLES.contains(n) && free(level, seat) && seat.distSqr(v.blockPosition()) < bestD) {
					best = seat;
					toTable = d;
					bestD = seat.distSqr(v.blockPosition());
				}
			}
		}
		if (best != null) {
			DOING.put(v.getUUID(), new Doing(Kind.SIT, best, seats.get(best), toTable.toYRot(), SUPPER_TO, now));
		}
	}

	private static void sitOn(ServerLevel level, Villager v, int reach, Predicate<String> which, long until, long now, long t) {
		Map<BlockPos, Double> seats = HearthFurniture.seatsNear(level, v.blockPosition(), reach, which);
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos seat : seats.keySet()) {
			double d = seat.distSqr(v.blockPosition());
			if (d < bestD && free(level, seat)) {
				best = seat;
				bestD = d;
			}
		}
		if (best != null) {
			float yaw = Hearthstead.facingOf(level.getBlockState(best)).toYRot();
			DOING.put(v.getUUID(), new Doing(Kind.SIT, best, seats.get(best), yaw, until, now));
		}
	}

	/** Nobody sits on (or is headed for) the seat at {@code seat}. */
	private static boolean free(ServerLevel level, BlockPos seat) {
		for (Doing d : DOING.values()) {
			if (d.spot.equals(seat)) {
				return false;
			}
		}
		return level.getEntitiesOfClass(net.minecraft.world.entity.decoration.Cushion.class, new AABB(seat).inflate(0.2), c -> c.isVehicle()).isEmpty();
	}

	private static void carryOn(ServerLevel level, Villager v, Doing d, long t, long now) {
		boolean over = t >= d.until || t < (d.kind == Kind.WORK ? WORK_FROM : 0) || v.getTarget() != null || v.hurtTime > 0 || v.isSleeping()
			|| Approaches.talking(v) || McaCompat.panicking(v) || HearthDays.busy(v) || !Loaded.made(level, d.spot)
			|| Hearthstead.name(level.getBlockState(d.spot)) == null && !level.getBlockState(d.spot).is(Blocks.FURNACE);
		boolean far = v.position().distanceToSqr(Vec3.atBottomCenterOf(d.spot)) > AT * AT;
		if (!over && far && now - d.started > WALK_TICKS) {
			over = true;
		}
		if (over) {
			stop(v, d);
			return;
		}
		if (far) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, d.spot, 0.5F, 1);
			return;
		}
		if (d.kind == Kind.SIT) {
			if (!GroundSeats.sitting(v) && !GroundSeats.sitOn(v, d.spot, d.height, d.yaw)) {
				stop(v, d);
			}
			return;
		}
		work(level, v, d.spot);
	}

	private static void stop(Villager v, Doing d) {
		DOING.remove(v.getUUID());
		if (d.kind == Kind.SIT) {
			GroundSeats.standUp(v);
		}
	}

	/** A stroke of work at the spot: hands moving, its sound, and what flies off it. */
	private static void work(ServerLevel level, Villager v, BlockPos spot) {
		v.getNavigation().stop();
		v.getLookControl().setLookAt(spot.getX() + 0.5, spot.getY() + 0.8, spot.getZ() + 0.5);
		if (v.getRandom().nextInt(3) == 0) {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		String name = Hearthstead.name(level.getBlockState(spot));
		Holder<VillagerProfession> trade = v.getVillagerData().profession();
		SoundEvent sound = sound(name, trade);
		if (sound != null) {
			level.playSound(null, spot, sound, SoundSource.NEUTRAL, 0.5F, 0.9F + v.getRandom().nextFloat() * 0.2F);
		}
		ParticleOptions bits = bits(name);
		if (bits != null) {
			level.sendParticles(bits, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.02);
		}
	}

	private static @Nullable SoundEvent sound(@Nullable String spot, Holder<VillagerProfession> trade) {
		if (spot == null) {
			return SoundEvents.FURNACE_FIRE_CRACKLE;
		}
		return switch (spot) {
			case "cooking_pot" -> SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT;
			case "bread_oven" -> SoundEvents.FURNACE_FIRE_CRACKLE;
			case "kitchen_counter", "carpenter_bench" -> SoundEvents.WOOD_HIT;
			case "butter_churn", "cider_barrel", "dye_vats" -> SoundEvents.BUCKET_EMPTY;
			case "cheese_press" -> SoundEvents.WOOD_PLACE;
			case "spinning_wheel", "weaving_frame", "sewing_table" -> SoundEvents.WOOL_HIT;
			case "potters_wheel" -> SoundEvents.MUD_HIT;
			case "anvil_stump" -> SoundEvents.ANVIL_USE;
			case "map_table" -> SoundEvents.BOOK_PAGE_TURN;
			default -> trade.value().workSound();
		};
	}

	private static @Nullable ParticleOptions bits(@Nullable String spot) {
		if (spot == null) {
			return ParticleTypes.SMOKE;
		}
		return switch (spot) {
			case "cooking_pot", "bread_oven" -> ParticleTypes.SMOKE;
			case "butter_churn", "cider_barrel", "dye_vats" -> ParticleTypes.SPLASH;
			case "potters_wheel" -> new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState());
			case "spinning_wheel", "weaving_frame", "sewing_table" -> new ItemParticleOption(ParticleTypes.ITEM, Items.STRING);
			case "carpenter_bench" -> new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState());
			case "anvil_stump" -> ParticleTypes.CRIT;
			default -> null;
		};
	}

	/** The nearest of Hearthstead's furniture within {@code reach} of {@code at} whose name {@code which} takes (or a furnace, by "furnace"). */
	static @Nullable BlockPos nearest(ServerLevel level, BlockPos at, int reach, Predicate<String> which) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -3, -reach), at.offset(reach, 3, reach))) {
			if (!Loaded.made(level, p)) {
				continue;
			}
			var st = level.getBlockState(p);
			String n = st.is(Blocks.FURNACE) ? "furnace" : Hearthstead.name(st);
			if (n == null || !which.test(n)) {
				continue;
			}
			double d = p.distSqr(at);
			if (d < bestD) {
				bestD = d;
				best = p.immutable();
			}
		}
		return best;
	}
}
