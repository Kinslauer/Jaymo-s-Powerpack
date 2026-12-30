package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.outer.OuterShips.Ship;
import com.jaymospowers.power.zfighter.outer.OuterShips.Where;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Coming alongside the {@link OuterShips}: one that sees somebody near waits for them, its trader out on the board. Fly up and talk to them, or,
 * from a ship of your own, slow beside theirs and hold sneak, and they come over on a line. It goes on once you've left it, or has
 * waited long enough.
 */
public final class OuterCrews {
	// ---- tuning ----
	/** It waits for somebody this near (blocks), and goes on with nobody nearer than this. */
	private static final double WAITS = 95.0, LEAVES = 140.0;
	/** The trader comes out with somebody this near, and can be asked over from this near (blocks). */
	private static final double OUT = 70.0;
	public static final double ASKED = 48.0;
	/** It waits this long at the most since anybody last talked with them (ticks), and then won't wait again for so long. */
	private static final int PATIENCE = 2400, AWAY = 3600;
	/** How far in front of whoever asked them over they hang (blocks). */
	private static final double BEFORE = 2.4;

	/** A trader out of their ship: who, whom they've come over to and where from them, and since when. */
	private static final class Out {
		final OuterFolk folk;
		@Nullable UUID to;
		Vec3 off = Vec3.ZERO;

		Out(OuterFolk folk) {
			this.folk = folk;
		}
	}

	private static final Map<Integer, Out> CREWS = new HashMap<>();
	/** When each ship was last talked with, and till when it won't wait. */
	private static final long[] TALKED = new long[OuterShips.ALL.size()], WON_T = new long[OuterShips.ALL.size()];
	private static final Set<UUID> TOLD = new HashSet<>();
	/** The ships that outlaws have hold of ({@link OuterTroubles}), and whom each that was freed has to thank. */
	private static final boolean[] HELD = new boolean[OuterShips.ALL.size()];
	private static final Map<Integer, UUID> OWES = new HashMap<>();
	private static boolean changed;

	private OuterCrews() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(OuterShips.Late.TYPE, OuterShips.Late.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
			if (space != null) {
				tick(space);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CREWS.clear();
			TOLD.clear();
			OWES.clear();
			java.util.Arrays.fill(HELD, false);
			OuterShips.SERVER.clear();
			java.util.Arrays.fill(TALKED, 0L);
			java.util.Arrays.fill(WON_T, 0L);
		});
	}

	/** Where {@code ship} is now, as the server has it. */
	static Where where(ServerLevel level, Ship ship) {
		return OuterShips.SERVER.at(ship, level.getGameTime());
	}

	private static void tick(ServerLevel space) {
		TOLD.removeIf(id -> !(space.getPlayerByUUID(id) instanceof ServerPlayer));
		long now = space.getGameTime();
		if (now % 5 == 0 && (!space.players().isEmpty() || !CREWS.isEmpty())) {
			for (Ship ship : OuterShips.ALL) {
				changed |= waits(space, ship, now);
			}
		}
		for (Map.Entry<Integer, Out> one : CREWS.entrySet()) {
			keeps(space, OuterShips.ALL.get(one.getKey()), one.getValue());
		}
		OuterShips.Late late = null;
		for (ServerPlayer player : space.players()) {
			if ((TOLD.add(player.getUUID()) || changed) && ServerPlayNetworking.canSend(player, OuterShips.Late.TYPE)) {
				late = late == null ? new OuterShips.Late(OuterShips.SERVER.late.clone(), OuterShips.SERVER.since.clone()) : late;
				ServerPlayNetworking.send(player, late);
			}
		}
		changed = false;
	}

	private static @Nullable ServerPlayer nearest(ServerLevel space, Vec3 at, double range) {
		ServerPlayer found = null;
		double best = range;
		for (ServerPlayer player : space.players()) {
			double d = player.isSpectator() ? Double.MAX_VALUE : player.position().distanceTo(at);
			if (d < best) {
				best = d;
				found = player;
			}
		}
		return found;
	}

	/** Whether {@code ship} has begun to wait or gone on. */
	private static boolean waits(ServerLevel space, Ship ship, long now) {
		OuterShips.Timetable times = OuterShips.SERVER;
		int n = ship.number();
		if (HELD[n]) {
			return false;
		}
		Where where = times.at(ship, now);
		if (times.since[n] < 0L) {
			if (!where.there() || now < WON_T[n] || nearest(space, where.at(), WAITS) == null) {
				return false;
			}
			times.since[n] = now;
			TALKED[n] = now;
			space.playSound(null, where.at().x, where.at().y, where.at().z, SoundEvents.BELL_RESONATE, SoundSource.NEUTRAL, 3.0F, 1.3F);
			return true;
		}
		ServerPlayer near = nearest(space, where.at(), LEAVES);
		if (near != null && now - TALKED[n] < PATIENCE) {
			if (!CREWS.containsKey(n) && nearest(space, where.at(), OUT) != null) {
				comes(space, ship, where);
			}
			return false;
		}
		// (gone, or tired of waiting)
		if (near != null) {
			WON_T[n] = now + AWAY;
		}
		times.late[n] += now - times.since[n];
		times.since[n] = -1L;
		Out out = CREWS.remove(n);
		if (out != null) {
			out.folk.discard();
		}
		return true;
	}

	private static void comes(ServerLevel space, Ship ship, Where where) {
		Vec3 at = where.board(ship.kind());
		BlockPos spot = BlockPos.containing(at);
		if (!space.isLoaded(spot)) {
			return;
		}
		OuterFolk folk = OuterFolk.TYPE.create(space, EntitySpawnReason.EVENT);
		if (folk == null) {
			return;
		}
		OuterPeople people = ship.people();
		int who = ship.number() * 5 + 3;
		folk.be(people, who, ship.kind().key(), "ship." + ship.number(), Component.literal(people.name(who)));
		// (one of a crew, not somebody out there on their own: nothing in the dark can hurt them, and they don't drift)
		folk.setNoGravity(true);
		folk.setPermanentlyInvulnerable(true);
		folk.setNoAi(true);
		folk.snapTo(at, (float) Math.toDegrees(Math.atan2(-where.way().z, -where.way().x)), 0.0F);
		if (space.addFreshEntity(folk)) {
			CREWS.put(ship.number(), new Out(folk));
		}
	}

	/** A trader stays on their board, or by whoever asked them over for as long as they're near. */
	private static void keeps(ServerLevel space, Ship ship, Out out) {
		OuterFolk folk = out.folk;
		if (folk.isRemoved()) {
			return;
		}
		Where where = where(space, ship);
		Vec3 spot = where.board(ship.kind());
		ServerPlayer to = out.to != null && space.getPlayerByUUID(out.to) instanceof ServerPlayer player && player.isAlive() ? player : null;
		if (to != null && to.position().distanceTo(where.at()) < OUT) {
			spot = to.position().add(out.off);
		} else {
			out.to = null;
		}
		if (folk.position().distanceToSqr(spot) > 1.0E-4) {
			folk.setPos(spot);
		}
		ServerPlayer near = to != null ? to : nearest(space, spot, 24.0);
		if (near != null) {
			Vec3 look = near.getEyePosition().subtract(folk.getEyePosition());
			float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
			folk.setYRot(yaw);
			folk.setYBodyRot(yaw);
			folk.setYHeadRot(yaw);
			folk.setXRot((float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance())));
		}
	}

	// ---------------------------------------------------------------- from a ship of your own

	/** The ship waiting near enough {@code at} to ask its trader over, or null. */
	public static @Nullable Ship by(ServerLevel space, Vec3 at) {
		for (int n : CREWS.keySet()) {
			Ship ship = OuterShips.ALL.get(n);
			if (OuterShips.SERVER.waits(ship) && where(space, ship).at().distanceTo(at) < ASKED) {
				return ship;
			}
		}
		return null;
	}

	/** {@code player} asks {@code ship}'s trader over, and they talk. */
	public static void ask(ServerPlayer player, Ship ship) {
		Out out = CREWS.get(ship.number());
		if (out == null || out.folk.isRemoved()) {
			return;
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		out.off = (look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize()).scale(BEFORE).add(0.0, player.getEyeHeight() - out.folk.getEyeHeight(), 0.0);
		out.to = player.getUUID();
		out.folk.setPos(player.position().add(out.off));
		player.level().playSound(null, player.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 1.0F, 1.0F);
		OuterFolkTalk.talk(player, out.folk);
	}

	/** Outlaws have hold of {@code ship}, or have it no longer: it stays where it is meanwhile, with nobody on the board. */
	static void held(Ship ship, boolean held, long now) {
		int n = ship.number();
		if (HELD[n] == held) {
			return;
		}
		HELD[n] = held;
		TALKED[n] = now;
		if (OuterShips.SERVER.since[n] < 0L) {
			OuterShips.SERVER.since[n] = now;
		}
		Out out = held ? CREWS.remove(n) : null;
		if (out != null) {
			out.folk.discard();
		}
		changed = true;
	}

	/** {@code ship} has {@code player} to thank. */
	static void owes(Ship ship, ServerPlayer player) {
		OWES.put(ship.number(), player.getUUID());
	}

	/** Whether {@code ship} had {@code player} to thank, and now has. */
	static boolean thanks(Ship ship, ServerPlayer player) {
		return OWES.remove(ship.number(), player.getUUID());
	}

	/** Which ship {@code folk} is off, or null for somebody of a town. */
	static @Nullable Ship ship(OuterFolk folk) {
		return folk.place().startsWith("ship.") ? OuterShips.ALL.get(Integer.parseInt(folk.place().substring(5))) : null;
	}

	/** Somebody's talking with {@code ship}: it isn't off just yet. */
	static void talked(Ship ship, long now) {
		TALKED[ship.number()] = now;
	}
}
