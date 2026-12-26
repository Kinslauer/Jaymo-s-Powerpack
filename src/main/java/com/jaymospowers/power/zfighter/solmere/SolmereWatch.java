package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Two Solmeri scouts over a grounders' camp (Andy's picks m2 and m4, 2026-12-25). They won't fight it for anyone: they hang high over
 * it and watch.
 * <ul>
 * <li><b>Sent back down</b> ({@link SolmereScouts#sendBack}): one of the blood told someone on Solmere of the camp that chained them,
 * and was flown back down out of its sight. The two stand by them a moment and go up over the camp. If that player goes down near
 * it, they come down, take them over a shoulder and set them down well out of its sight.</li>
 * <li><b>Over a raid</b> ({@link #overRaid}): now and then over a raid on a camp led by one of the blood (Jaymo's Kingdoms rolls
 * it). They step in only if the raid breaks ({@link #raidOver}), to carry that player off.</li>
 * <li><b>What Solmere hears</b> ({@link #WORD}): a camp beaten while they watched, and that player's standing there rises; run
 * from it, and the two tell everyone. It is in how the Solmeri speak to them ({@link #said}).</li>
 * </ul>
 * They go once the camp is beaten, the player has run or died, or after {@link #MOST}.
 */
public final class SolmereWatch {
	/** How high over the camp they hang, how wide they circle it (blocks), and how fast (radians a tick). */
	static final double OVER = 30.0, CIRCLE = 8.0, TURN = 0.012;
	/** A player is at the camp within this (blocks), and has run from it past this. */
	static final double REACH = 80.0, RAN = 200.0;
	/** Standing by after the flight; going up; coming down; carrying someone out; on the ground after (ticks). */
	static final int BY = 80, RISE = 80, SWOOP = 50, CARRY = 180, STAYS = 100;
	/** How long they watch at most (ticks: two days). */
	static final long MOST = 48000L;
	/** Carried out: set down this far from the camp (blocks), from this high over the way. */
	static final double OUT = 110.0, CARRY_HIGH = 26.0;

	/** On a player of the blood: how Solmere speaks of them (up for a camp beaten under its scouts' eyes, down for one run from). Saved, kept through death. */
	static final AttachmentType<Integer> WORD = AttachmentRegistry.create(JaymosPowers.id("solmere_word"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** On a player of the blood: the camp (Kingdoms' id) they told of on Solmere, so it is told once. Saved, kept through death. */
	static final AttachmentType<Integer> TOLD = AttachmentRegistry.create(JaymosPowers.id("solmere_told_camp"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	private enum Phase {
		/** On the ground by the player; going up; hanging over the camp; coming down for them; carrying them out; coming down to them; on the ground after. */
		BY, RISES, WATCHES, SWOOPS, CARRIES, LANDS, THERE
	}

	/** The two over one player's camp. The first carries, the second leads. */
	private static final class Watch {
		final PathfinderMob[] mobs;
		final BlockPos camp;
		final int campId;
		final boolean raid;
		Phase phase;
		long since, began;
		/** The player has been at the camp; the line said when it is over. */
		boolean near;
		String said = "";
		final Vec3[] from = {Vec3.ZERO, Vec3.ZERO};
		List<Vec3> way = List.of();

		Watch(PathfinderMob[] mobs, BlockPos camp, int campId, boolean raid, Phase phase, long now) {
			this.mobs = mobs;
			this.camp = camp;
			this.campId = campId;
			this.raid = raid;
			this.phase = phase;
			this.since = now;
			this.began = now;
		}
	}

	private static final Map<UUID, Watch> WATCHING = new HashMap<>();

	private SolmereWatch() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereWatch::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && carried(player)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Watch w = WATCHING.remove(handler.getPlayer().getUUID());
			if (w != null) {
				discard(w);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WATCHING.clear());
	}

	/** Whether {@code mob} is one of a pair watching a camp: they go by this class alone. */
	static boolean has(Entity mob) {
		for (Watch w : WATCHING.values()) {
			if (w.mobs[0] == mob || w.mobs[1] == mob) {
				return true;
			}
		}
		return false;
	}

	/** Whether two are watching over a camp for {@code player}. */
	static boolean watching(ServerPlayer player) {
		return WATCHING.containsKey(player.getUUID());
	}

	/** Whether {@code player} is over a scout's shoulder, being carried out: nothing hurts them. */
	private static boolean carried(ServerPlayer player) {
		Watch w = WATCHING.get(player.getUUID());
		return w != null && w.phase == Phase.CARRIES;
	}

	// ---- who watches ---------------------------------------------------------------------------------------------------------

	/** The two who flew {@code player} back down stand by a moment, then go up over the camp {@code campId} (its middle {@code camp}). */
	static void watch(ServerPlayer player, PathfinderMob[] mobs, BlockPos camp, int campId) {
		Watch old = WATCHING.put(player.getUUID(), new Watch(mobs.clone(), camp.immutable(), campId, false, Phase.BY, player.level().getGameTime()));
		if (old != null) {
			discard(old);
		}
	}

	/**
	 * Called by Kingdoms (reflection) as a raid led by {@code player}, of the blood, comes up on camp {@code camp} (its middle at
	 * {@code x}, {@code y}, {@code z}): the two already hang over it. Whether they are there.
	 */
	public static boolean overRaid(ServerPlayer player, int x, int y, int z, int camp) {
		ServerLevel level = player.level();
		if (!player.entityTags().contains(SolmereVisitors.BLOOD_TAG) || WATCHING.containsKey(player.getUUID()) || SolmereScouts.busy(player)
			|| level.dimension() != Level.OVERWORLD || Solmere.closed(level.getServer()) != null) {
			return false;
		}
		BlockPos at = new BlockPos(x, y, z);
		long now = level.getGameTime();
		PathfinderMob[] mobs = new PathfinderMob[2];
		for (int i = 0; i < 2; i++) {
			Vec3 over = over(at, i, now);
			mobs[i] = SolmereScouts.guest(level, over, 0.0F, level.getRandom().nextBoolean());
			if (mobs[i] == null) {
				if (mobs[0] != null) {
					mobs[0].discard();
				}
				return false;
			}
			mobs[i].setAttached(SolmereScouts.ALOFT, true);
		}
		WATCHING.put(player.getUUID(), new Watch(mobs, at, camp, true, Phase.WATCHES, now));
		return true;
	}

	/**
	 * Called by Kingdoms (reflection) as {@code player}'s raid ends: won, the two come down to them; broken ({@code broke}), they
	 * carry them off; otherwise (bought off) they only go.
	 */
	public static void raidOver(ServerPlayer player, boolean won, boolean broke) {
		Watch w = WATCHING.get(player.getUUID());
		if (w == null || !w.raid || w.phase != Phase.WATCHES) {
			return;
		}
		if (won) {
			beaten(player, w);
		} else if (broke && player.isAlive() && player.level() == w.mobs[0].level() && far(player, w) <= REACH) {
			swoop(player, w);
		} else {
			go(w);
			WATCHING.remove(player.getUUID());
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (WATCHING.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Watch> e : new ArrayList<>(WATCHING.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Watch w = e.getValue();
			if (player == null) {
				WATCHING.remove(e.getKey());
				discard(w);
			} else if (!step(player, w)) {
				WATCHING.remove(e.getKey());
			}
		}
	}

	/** One tick of {@code w}; false once it is over. */
	private static boolean step(ServerPlayer player, Watch w) {
		boolean watching = w.phase == Phase.BY || w.phase == Phase.RISES || w.phase == Phase.WATCHES;
		boolean here = player.isAlive() && player.level() == w.mobs[0].level();
		if (watching && (!player.isAlive() || !here || far(player, w) > RAN)) {
			if (player.isAlive() && !w.raid) {
				// (they ran from it, and Solmere will hear)
				word(player, -1);
			}
			if (w.mobs[0].isRemoved() || w.mobs[1].isRemoved()) {
				discard(w);
			} else {
				go(w);
			}
			return false;
		}
		if (w.mobs[0].isRemoved() || w.mobs[1].isRemoved()) {
			discard(w);
			return false;
		}
		ServerLevel level = (ServerLevel)w.mobs[0].level();
		long now = level.getGameTime();
		if (here && far(player, w) <= REACH) {
			w.near = true;
		}
		if (watching) {
			if (now % 20L == 0L && !stands(player, w.campId)) {
				if (w.near && here) {
					beaten(player, w);
					return true;
				}
				go(w);
				return false;
			}
			if (now - w.began > MOST) {
				go(w);
				return false;
			}
			if (!w.raid && w.phase == Phase.WATCHES && far(player, w) <= REACH && (Downed.isDowned(player) || player.hasAttached(Downed.KNOCKED))) {
				swoop(player, w);
				return true;
			}
		}
		switch (w.phase) {
			case BY -> {
				for (PathfinderMob mob : w.mobs) {
					SolmereScouts.face(mob, SolmereScouts.yaw(player.position().subtract(mob.position())));
				}
				if (now - w.since >= BY) {
					for (int i = 0; i < 2; i++) {
						w.from[i] = w.mobs[i].position();
						w.mobs[i].setAttached(SolmereScouts.ALOFT, true);
					}
					level.sendParticles(ParticleTypes.CLOUD, w.mobs[0].getX(), w.mobs[0].getY() + 0.1, w.mobs[0].getZ(), 30, 0.8, 0.1, 0.8, 0.1);
					SolmereScouts.sound(level, w.mobs[0].position(), "solmeri_flight.takeoff", 1.4F);
					w.phase = Phase.RISES;
					w.since = now;
				}
			}
			case RISES -> {
				double u = ease((double)(now - w.since) / RISE);
				for (int i = 0; i < 2; i++) {
					put(w.mobs[i], w.from[i].lerp(over(w.camp, i, now), u));
				}
				if (u >= 1.0) {
					w.phase = Phase.WATCHES;
				}
			}
			case WATCHES -> {
				for (int i = 0; i < 2; i++) {
					put(w.mobs[i], over(w.camp, i, now));
				}
			}
			case SWOOPS -> {
				double u = ease((double)(now - w.since) / SWOOP);
				put(w.mobs[0], w.from[0].lerp(player.position().add(0.0, 0.2, 0.0), u));
				put(w.mobs[1], w.from[1].lerp(player.position().add(0.0, 7.0, 0.0), u));
				if (u >= 1.0) {
					pickUp(level, player, w);
				}
			}
			case CARRIES -> {
				double u = Mth.clamp((double)(now - w.since) / CARRY, 0.0, 1.0);
				Vec3 at = ScoutFlight.at(w.way, u);
				put(w.mobs[0], at);
				put(w.mobs[1], ScoutFlight.lead(w.way, u, CARRY));
				player.setPos(at.x, at.y, at.z);
				player.setDeltaMovement(Vec3.ZERO);
				player.resetFallDistance();
				player.connection.resetPosition();
				level.getChunkSource().move(player);
				if (u >= 1.0) {
					setDown(level, player, w);
				}
			}
			case LANDS -> {
				double u = ease((double)(now - w.since) / SWOOP);
				for (int i = 0; i < 2; i++) {
					Vec3 by = SolmereScouts.beside(level, player.position(), player.getYRot() + (i == 0 ? 50.0F : -45.0F), i == 0 ? 2.2 : 3.0);
					put(w.mobs[i], w.from[i].lerp(by, u));
				}
				if (u >= 1.0) {
					ground(w);
					Solmeri.say(w.mobs[0], SolmereScouts.words("watch." + w.said));
					w.phase = Phase.THERE;
					w.since = now;
				}
			}
			default -> {
				for (PathfinderMob mob : w.mobs) {
					SolmereScouts.face(mob, SolmereScouts.yaw(player.position().subtract(mob.position())));
				}
				if (now - w.since >= STAYS) {
					go(w);
					return false;
				}
			}
		}
		return true;
	}

	// ---- how it goes -------------------------------------------------------------------------------------------------------

	/** The camp is beaten with {@code player} there: Solmere will hear, and the two come down to say so. */
	private static void beaten(ServerPlayer player, Watch w) {
		word(player, 1);
		w.said = "won";
		if (player.level() != w.mobs[0].level()) {
			go(w);
			WATCHING.remove(player.getUUID());
			return;
		}
		down(w, Phase.LANDS, w.mobs[0].level().getGameTime());
	}

	/** {@code player} is down by the camp (or the raid broke): the one who carries comes for them. */
	private static void swoop(ServerPlayer player, Watch w) {
		w.said = w.raid ? "broke" : "carried";
		down(w, Phase.SWOOPS, w.mobs[0].level().getGameTime());
	}

	private static void down(Watch w, Phase phase, long now) {
		for (int i = 0; i < 2; i++) {
			w.from[i] = w.mobs[i].position();
			w.mobs[i].setAttached(SolmereScouts.ALOFT, true);
		}
		w.phase = phase;
		w.since = now;
	}

	/** Over a shoulder, and up and away from the camp. */
	private static void pickUp(ServerLevel level, ServerPlayer player, Watch w) {
		player.stopRiding();
		Integer by = player.getAttached(Carry.CARRIED_BY);
		if (by != null && level.getEntity(by) instanceof net.minecraft.world.entity.LivingEntity other && other != w.mobs[0]) {
			// (whoever of the camp had them over a shoulder doesn't any more)
			other.removeAttached(Carry.CARRYING);
		}
		Vec3 at = player.position();
		Vec3 camp = Vec3.atBottomCenterOf(w.camp);
		Vec3 out = at.subtract(camp).horizontal();
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		Vec3 to = safe(level, camp, out);
		double high = Math.max(at.y, to.y) + CARRY_HIGH;
		Vec3 mid = at.lerp(to, 0.5);
		w.way = List.of(at, new Vec3(at.x, high, at.z), new Vec3(mid.x, high + 6.0, mid.z), new Vec3(to.x, high, to.z), to);
		w.mobs[0].setAttached(Carry.CARRYING, new Carry.Carrying(player.getId(), Carry.FIREMAN));
		player.setAttached(Carry.CARRIED_BY, w.mobs[0].getId());
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.1, at.z, 30, 0.6, 0.1, 0.6, 0.12);
		SolmereScouts.sound(level, at, "solmeri_flight.takeoff", 1.6F);
		w.phase = Phase.CARRIES;
		w.since = level.getGameTime();
	}

	/** Open ground {@link #OUT} from the camp the way {@code out} (or round from it); where it is as near as can be found else. */
	private static Vec3 safe(ServerLevel level, Vec3 camp, Vec3 out) {
		float yaw = SolmereScouts.yaw(out);
		for (int i = 0; i < 9; i++) {
			Vec3 way = Vec3.directionFromRotation(0.0F, yaw + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 35.0F);
			int x = Mth.floor(camp.x + way.x * OUT), z = Mth.floor(camp.z + way.z * OUT);
			level.getChunk(x >> 4, z >> 4);
			BlockPos feet = Mortality.ground(level, x, z, false);
			if (feet != null) {
				return Vec3.atBottomCenterOf(feet);
			}
		}
		Vec3 far = camp.add(out.scale(OUT));
		BlockPos column = BlockPos.containing(far);
		level.getChunk(column.getX() >> 4, column.getZ() >> 4);
		return new Vec3(far.x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()), far.z);
	}

	/** Off the shoulder, out of the camp's sight. */
	private static void setDown(ServerLevel level, ServerPlayer player, Watch w) {
		w.mobs[0].removeAttached(Carry.CARRYING);
		player.removeAttached(Carry.CARRIED_BY);
		Vec3 at = w.way.getLast();
		player.setPos(at.x, at.y, at.z);
		player.resetFallDistance();
		player.connection.resetPosition();
		for (int i = 0; i < 2; i++) {
			Vec3 by = SolmereScouts.beside(level, at, player.getYRot() + (i == 0 ? 50.0F : -45.0F), i == 0 ? 1.8 : 3.0);
			w.mobs[i].setPos(by.x, by.y, by.z);
		}
		ground(w);
		Solmeri.say(w.mobs[0], SolmereScouts.words("watch." + w.said));
		w.phase = Phase.THERE;
		w.since = level.getGameTime();
	}

	private static void ground(Watch w) {
		for (PathfinderMob mob : w.mobs) {
			mob.removeAttached(SolmereScouts.ALOFT);
			mob.setDeltaMovement(Vec3.ZERO);
		}
	}

	/** They go, up and out of sight. */
	private static void go(Watch w) {
		for (PathfinderMob mob : w.mobs) {
			if (!mob.isRemoved()) {
				mob.removeAttached(SolmereScouts.ALOFT);
				mob.removeAttached(Carry.CARRYING);
				mob.setNoAi(false);
				SolmereThrone.go(mob, mob.level().getGameTime());
			}
		}
	}

	private static void discard(Watch w) {
		for (PathfinderMob mob : w.mobs) {
			if (mob != null) {
				mob.discard();
			}
		}
	}

	// ---- bits --------------------------------------------------------------------------------------------------------------

	/** Where scout {@code i} hangs over the camp at {@code camp} at {@code now}: the two opposite each other, circling slowly. */
	private static Vec3 over(BlockPos camp, int i, long now) {
		double turn = now * TURN + i * Math.PI;
		return new Vec3(camp.getX() + 0.5 + Math.cos(turn) * CIRCLE, camp.getY() + OVER + Math.sin(now * 0.05 + i) * 0.6, camp.getZ() + 0.5 + Math.sin(turn) * CIRCLE);
	}

	private static void put(PathfinderMob mob, Vec3 at) {
		Vec3 was = mob.position();
		mob.setPos(at.x, at.y, at.z);
		mob.setDeltaMovement(Vec3.ZERO);
		mob.resetFallDistance();
		Vec3 way = at.subtract(was);
		if (way.horizontalDistanceSqr() > 1.0E-4) {
			SolmereScouts.face(mob, SolmereScouts.yaw(way));
		}
	}

	private static double ease(double u) {
		double t = Mth.clamp(u, 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	/** How far (level with the ground) {@code player} is from the middle of {@code w}'s camp. */
	private static double far(ServerPlayer player, Watch w) {
		double dx = player.getX() - (w.camp.getX() + 0.5), dz = player.getZ() - (w.camp.getZ() + 0.5);
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Whether Kingdoms' camp {@code camp} (the one watched for {@code player}) still stands. */
	private static boolean stands(ServerPlayer player, int camp) {
		return !Boolean.FALSE.equals(KingdomsCompat.call("SolmeriScouts", "campStands", new Class<?>[] {ServerPlayer.class, int.class}, true, player, camp));
	}

	private static void word(ServerPlayer player, int by) {
		player.setAttached(WORD, player.getAttachedOrElse(WORD, 0) + by);
	}

	// ---- on Solmere --------------------------------------------------------------------------------------------------------

	/**
	 * (Andy's pick m2) {@code player}, of the blood, has a grounders' camp still to tell of: "They chained me." Anyone on Solmere
	 * believes it (the gold is proof), scoffs, and the ruler sends two ({@link SolmereScouts#sendBack}).
	 */
	static void taken(ServerPlayer player, PathfinderMob npc, List<Option> options) {
		if (camp(player) == null) {
			return;
		}
		options.add(Option.of("talk.jaymospowers.solmeri.ask.taken", true, () -> {
			int[] c = camp(player);
			if (c == null) {
				return;
			}
			boolean sent = SolmereScouts.sendBack(player, new BlockPos(c[1], c[2], c[3]), c[0]);
			if (sent) {
				player.setAttached(TOLD, c[0]);
			}
			ZFighterNpcs.ask(player, npc, Solmeri.line(npc, sent ? "answer.taken" : "answer.taken_later", 3), List.of());
		}));
	}

	/** Kingdoms' camp {@code player} got loose of and has still to tell of ({id, x, y, z}), unless it was told here already; null if none. */
	private static int @Nullable [] camp(ServerPlayer player) {
		if (!player.entityTags().contains(SolmereVisitors.BLOOD_TAG) || player.level().dimension() != Solmere.LEVEL || watching(player) || SolmereScouts.busy(player)) {
			return null;
		}
		if (!(KingdomsCompat.call("SolmeriScouts", "camp", new Class<?>[] {ServerPlayer.class}, null, player) instanceof int[] c) || c.length < 4) {
			return null;
		}
		Integer told = player.getAttached(TOLD);
		return told != null && told == c[0] ? null : c;
	}

	/** What one of them (not a child) has on their mind about {@code player}, half the time: a camp beaten, or one run from; null for neither. */
	static @Nullable String said(ServerPlayer player, PathfinderMob npc) {
		int word = player.getAttachedOrElse(WORD, 0);
		if (word == 0 || npc.getRandom().nextBoolean()) {
			return null;
		}
		return word > 0 ? "talk.watched_won" : "talk.watched_ran";
	}
}
