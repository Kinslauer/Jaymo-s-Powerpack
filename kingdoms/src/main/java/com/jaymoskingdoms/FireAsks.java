package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A close companion's own trouble is asked at a night fire, not on the road (Andy's beat sheet, 2026-12-02, a companion
 * asks: "They ask it at a night fire, not on the road. They sit apart first, and you go over to them. If you don't go
 * over, they ask again another night, or never."). With a companion's ask waiting ({@code Tales.State#ask}), on a night
 * you're both by a lit fire, they get up, go and sit a little way off in the dark, facing out, and glance back now and
 * then. Go over to them and they ask. Leave them there till morning, or walk off, and they let it lie: another night,
 * maybe, or never.
 */
final class FireAsks {
	/** How often it's seen to (ticks); how near a lit fire must be to you both, and how far from it they go to sit (blocks). */
	static final int EVERY = 20;
	static final int FIRE_NEAR = 10;
	static final double APART = 7.0, SAT_NEAR = 2.5, ASK_NEAR = 3.0, WANDERED = 40.0;
	/** Night (time of day, ticks): from dusk to before dawn. */
	static final long NIGHT_FROM = 13000L, NIGHT_TO = 23000L;
	/** How long they sit waiting before they give it up for the night (ticks); the chance it's never asked after a night missed. */
	static final int WAIT_TICKS = 20 * 60 * 4;
	static final float NEVER_CHANCE = 0.4F;
	/** How often they glance back at you while they wait (ticks). */
	static final int GLANCE_TICKS = 20 * 6;

	/** A companion sat apart: who, by which fire, where they sit, since when. */
	private static final class Apart {
		final Mob companion;
		final BlockPos fire;
		final Vec3 seat;
		final long since;
		boolean sat;

		Apart(Mob companion, BlockPos fire, Vec3 seat, long since) {
			this.companion = companion;
			this.fire = fire;
			this.seat = seat;
			this.since = since;
		}
	}

	private static final Map<UUID, Apart> APART_FROM = new HashMap<>();

	private FireAsks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FireAsks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> APART_FROM.clear());
	}

	/** {@code mob} is sat apart by the fire to ask {@code player} something (so nothing else takes them up). */
	static boolean waiting(Mob mob) {
		for (Apart a : APART_FROM.values()) {
			if (a.companion == mob) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long time = level.getOverworldClockTime() % 24000L;
		boolean night = time >= NIGHT_FROM && time < NIGHT_TO;
		for (ServerPlayer player : level.players()) {
			Apart a = APART_FROM.get(player.getUUID());
			if (a != null) {
				if (!wait(level, player, a, now, night)) {
					GroundSeats.standUp(a.companion);
					APART_FROM.remove(player.getUUID());
				}
				continue;
			}
			if (!night || !player.isAlive() || player.isSpectator() || player.isSleeping() || PrivateWords.busy(player.getUUID())) {
				continue;
			}
			Mob companion = Tales.askingCompanion(level, player);
			if (companion == null || companion.distanceTo(player) > FIRE_NEAR * 2 || GroundSeats.sitting(companion) && !nearFire(level, companion)) {
				continue;
			}
			BlockPos fire = fire(level, player.blockPosition());
			if (fire == null || companion.distanceToSqr(Vec3.atCenterOf(fire)) > FIRE_NEAR * FIRE_NEAR * 2) {
				continue;
			}
			// (they get up and go and sit a little way off, on the far side from you, facing out into the dark)
			Vec3 out = Vec3.atCenterOf(fire).subtract(player.position()).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			Vec3 seat = Vec3.atBottomCenterOf(fire).add(out.scale(APART));
			BlockPos ground = Construction.standable(level, BlockPos.containing(seat), 3);
			if (ground == null) {
				continue;
			}
			GroundSeats.standUp(companion);
			APART_FROM.put(player.getUUID(), new Apart(companion, fire.immutable(), Vec3.atBottomCenterOf(ground), now));
		}
	}

	/** One beat of them sat apart; false when it's over (asked, or let lie). */
	private static boolean wait(ServerLevel level, ServerPlayer player, Apart a, long now, boolean night) {
		Mob c = a.companion;
		if (!c.isAlive() || c.isRemoved() || !player.isAlive() || player.level() != level) {
			return false;
		}
		if (!night || now - a.since > WAIT_TICKS || player.distanceTo(c) > WANDERED || player.isSleeping()) {
			// (you never came over: they let it lie, for another night, or for good)
			Tales.askPassed(level, player, level.getRandom().nextFloat() < NEVER_CHANCE);
			return false;
		}
		if (!a.sat) {
			if (c.position().distanceTo(a.seat) <= SAT_NEAR) {
				a.sat = GroundSeats.sitDown(c, a.seat.add(a.seat.subtract(Vec3.atBottomCenterOf(a.fire))));
			} else if (level.getServer().getTickCount() % 40 == 0) {
				c.getNavigation().moveTo(a.seat.x, a.seat.y, a.seat.z, 0.7);
			}
			return true;
		}
		if (player.distanceTo(c) <= ASK_NEAR) {
			// (you went over: now they ask)
			GroundSeats.standUp(c);
			c.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Quests.open(player, c);
			return false;
		}
		if ((now - a.since) % GLANCE_TICKS == 0) {
			c.getLookControl().setLookAt(player, 20.0F, 20.0F);
		}
		return true;
	}

	private static boolean nearFire(ServerLevel level, Mob m) {
		return fire(level, m.blockPosition()) != null;
	}

	/** A lit fire near {@code at}, or null. */
	private static @Nullable BlockPos fire(ServerLevel level, BlockPos at) {
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FIRE_NEAR, -3, -FIRE_NEAR), at.offset(FIRE_NEAR, 3, FIRE_NEAR))) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
				return p.immutable();
			}
		}
		return null;
	}
}
