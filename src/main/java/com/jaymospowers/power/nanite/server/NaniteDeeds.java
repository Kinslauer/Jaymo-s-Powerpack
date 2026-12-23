package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.nest.NaniteNest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Nanites advancement tab ({@code data/jaymosnanites/advancement/nanotech}): the ones the game can't see for itself
 * ("impossible" criteria in their files) are given here, where they happen. They give a little experience, never items.
 */
public final class NaniteDeeds {
	/** The challenges; {@code all_of_it} is every one of them. */
	public static final List<String> CHALLENGES = List.of("three_point_landing", "frequent_flyer", "diamond_sense", "bridge_over_troubled_water", "moo",
		"just_a_block", "full_charge", "hold_the_line", "struck", "unbound");
	/** Blocks fallen for a three-point landing; flown for a frequent flyer; crossed on a bridge; damage held off by one guard. */
	static final double HIGH = 50.0, FAR = 1000.0, OVER_WATER = 12.0;
	static final float HELD = 20.0F;
	/** How long (ticks) after a scan, and how near (blocks) where it went out, diamond ore counts as found by it. */
	static final long SCAN_LASTS = 200L;
	static final int SCAN_REACH = 9;
	/** How long (ticks) two have to fly together, and how much energy has to be shared. */
	static final int TOGETHER = 200;
	static final float PASSED_ON = 100.0F;
	/** How near (blocks) a nest's heart is "found", and a nanite creature "met". */
	static final double FOUND = 24.0, MET = 12.0;

	/** What each player is in the middle of. */
	private static final class Going {
		/** Where they were a tick ago, and how far they've flown since they last touched the ground. */
		@Nullable Vec3 last;
		double flown;
		double overWater;
		long scannedAt = -10000L;
		BlockPos scannedFrom = BlockPos.ZERO;
		/** What this guard has held off, and when it went up. */
		float held;
		long guardUp;
		int together;
		float given;
	}

	private static final Map<UUID, Going> GOING = new HashMap<>();

	private NaniteDeeds() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NaniteDeeds::tick);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (player instanceof ServerPlayer miner && (state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE))) {
				final Going going = GOING.get(miner.getUUID());
				if (going != null && level.getGameTime() - going.scannedAt <= SCAN_LASTS && pos.distSqr(going.scannedFrom) <= SCAN_REACH * SCAN_REACH) {
					challenge(miner, "diamond_sense");
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GOING.remove(handler.getPlayer().getUUID()));
	}

	private static Going going(final ServerPlayer player) {
		return GOING.computeIfAbsent(player.getUUID(), id -> new Going());
	}

	private static @Nullable AdvancementHolder holder(final ServerPlayer player, final String name) {
		return player.level().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanotech/" + name));
	}

	/** Gives {@code player} that one (all that's left of it), if it isn't done already. */
	public static void award(final ServerPlayer player, final String name) {
		final AdvancementHolder holder = holder(player, name);
		if (holder == null) {
			return;
		}
		final AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
		if (!progress.isDone()) {
			for (String criterion : progress.getRemainingCriteria()) {
				player.getAdvancements().award(holder, criterion);
			}
		}
	}

	/** One of the first steps (scan, thrust, glide, landing) taken: Up and Away once all four are. */
	public static void step(final ServerPlayer player, final String step) {
		final AdvancementHolder holder = holder(player, "up_and_away");
		if (holder != null) {
			player.getAdvancements().award(holder, step);
		}
	}

	public static boolean done(final ServerPlayer player, final String name) {
		final AdvancementHolder holder = holder(player, name);
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	/** A challenge done: and if that was the last of them, All of It too. */
	public static void challenge(final ServerPlayer player, final String name) {
		if (done(player, name)) {
			return;
		}
		award(player, name);
		if (CHALLENGES.stream().allMatch(other -> done(player, other))) {
			award(player, "all_of_it");
		}
	}

	public static void scanned(final ServerPlayer player) {
		final Going going = going(player);
		going.scannedAt = player.level().getGameTime();
		going.scannedFrom = player.blockPosition();
		step(player, "scan");
	}

	/** Their guard, up since {@code since}, held off this much. */
	public static void held(final ServerPlayer player, final float damage) {
		final Going going = going(player);
		final long since = player.getAttachedOrElse(NanoAttachments.GUARD_START, 0L);
		if (going.guardUp != since) {
			going.guardUp = since;
			going.held = 0.0F;
		}
		going.held += damage;
		if (going.held >= HELD) {
			challenge(player, "hold_the_line");
		}
	}

	public static void landed(final ServerPlayer player, final double fallDistance) {
		step(player, "landing");
		if (fallDistance >= HIGH) {
			challenge(player, "three_point_landing");
		}
	}

	public static void blasted(final ServerPlayer player, final int charge) {
		if (charge >= KineticRules.MAX) {
			challenge(player, "full_charge");
		}
	}

	/** A new shape (NanoServer.setForm). */
	public static void became(final ServerPlayer player, final NanoState state) {
		if (state.form() == NanoForm.MOB && state.mob().isPresent() && state.mob().get().type() == EntityTypes.COW) {
			challenge(player, "moo");
		} else if (state.form() == NanoForm.THRUST) {
			step(player, "thrust");
		} else if (state.form() == NanoForm.GLIDER) {
			step(player, "glide");
		}
	}

	/** Looked at every ten ticks: flying with a friend, or not. */
	public static void together(final ServerPlayer player, final boolean now) {
		if (now && (going(player).together += 10) >= TOGETHER) {
			award(player, "birds_of_a_feather");
		}
	}

	public static void gave(final ServerPlayer giver, final float energy) {
		if ((going(giver).given += energy) >= PASSED_ON) {
			award(giver, "pass_it_on");
		}
	}

	/** What a swarm was fed took it to {@code level}. */
	public static void grew(final ServerPlayer player, final int level) {
		award(player, "fed");
		if (level >= 4) {
			award(player, "level_four");
		}
	}

	private static void tick(final MinecraftServer server) {
		final boolean slow = server.getTickCount() % 40 == 0, often = server.getTickCount() % 10 == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			final NanoState state = NanoAttachments.get(player);
			if (slow) {
				look(player, state);
			}
			if (state.absorbed()) {
				follow(player, state, often);
			}
		}
	}

	/** Every two seconds: nanites in them, a nanite creature near, a nest near. */
	public static void look(final ServerPlayer player, final NanoState state) {
		if (state.absorbed()) {
			award(player, "root");
			award(player, "part_of_you");
		} else if (!done(player, "root")
			&& !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(MET), NaniteMobs::is).isEmpty()) {
			award(player, "root");
		}
		if (!done(player, "the_nest") && NaniteNest.near(player.level(), player.blockPosition(), FOUND)) {
			award(player, "root");
			award(player, "the_nest");
		}
	}

	/** Every tick, for a host: how far they've flown, and how much water they've crossed on their own bridge. */
	private static void follow(final ServerPlayer player, final NanoState state, final boolean often) {
		final Going going = going(player);
		final Vec3 now = player.position();
		final boolean moved = going.last != null && going.last.distanceToSqr(now) < 100.0; // (not a teleport)
		if (player.onGround() || player.isInWater() || player.isPassenger()) {
			going.flown = 0.0;
		} else if (moved && (state.form() == NanoForm.THRUST || state.form() == NanoForm.GLIDER)) {
			// (another shape in the air doesn't count, but doesn't start it over either)
			going.flown += going.last.distanceTo(now);
			if (going.flown >= FAR) {
				challenge(player, "frequent_flyer");
			}
		}
		if (state.form() != NanoForm.BRIDGE) {
			going.overWater = 0.0;
		} else if (moved) {
			final BlockPos under = player.blockPosition().below();
			if (player.level().getBlockState(under).is(NanoBlocks.NANITE) && (player.level().getFluidState(under.below()).is(FluidTags.WATER)
				|| player.level().getFluidState(under.below(2)).is(FluidTags.WATER))) {
				going.overWater += going.last.subtract(now).horizontalDistance();
				if (going.overWater >= OVER_WATER) {
					challenge(player, "bridge_over_troubled_water");
				}
			}
		}
		going.last = now;
		if (often && state.form() == NanoForm.BLOCK && !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(3.0),
			mob -> mob instanceof Enemy && mob.isAlive()).isEmpty()) {
			challenge(player, "just_a_block");
		}
	}
}
