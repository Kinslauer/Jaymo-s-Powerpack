package com.jaymospowers.fight;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A power's own way with a blow thrown straight out of a forward dash or dodge: it's asked as the stroke begins
 * ({@link Art}), and may carry its holder into the foe with it ({@link #carry}). The blow is the core's as ever: the
 * carry only moves the body, timed to bring it there as the blade goes live.
 *
 * <p>Costs nothing till a string's stroke begins; a carry sends one motion packet a tick for the ticks it lasts.
 */
public final class DashBlow {
	/** A stroke begun this many ticks after a dash or step set off is thrown out of it, or while the body is still carried. */
	static final int WINDOW = 8;
	/** How straight ahead that dash went (cosine). */
	static final double AHEAD = 0.5;
	/** How long a carry takes (ticks), and a bare hand's at least: its punch waits for it, and a longer wind-up is carried all through. */
	static final int TICKS = 5, FIST_TICKS = 3;
	/** Of a carry through a foe, the ticks up to it; the blade is at its peak as it gets there, {@link #STOP} short, and cuts on the way past. */
	static final int UP_TO = 3;
	/** The most a carry goes, with a blade, a pole and bare hands, and how far short of the foe it stops (blocks). */
	public static final double REACH = 4.5, POLE_REACH = 6.5, FIST_REACH = 4.0;
	/** How far a blow out of a dash carries anyone, whatever is in hand and with no power to it (blocks). */
	static final double PLAIN = 2.5;
	static final double STOP = 1.3, POLE_STOP = 2.0, FIST_STOP = 1.0;
	/** A foe is ahead within this cosine, and this much past the carry's reach. */
	static final double CONE = 0.82, SEEK_PAST = 2.5;
	/** What's left of its speed as it ends. */
	static final double KEEP = 0.25;

	/** Asked as each stroke of {@code player}'s string begins; {@code dashed}: out of a forward dash. True if it was this art's. */
	@FunctionalInterface
	public interface Art {
		boolean thrown(ServerPlayer player, Vec3 way, boolean dashed);
	}

	/** What a stroke was carried in by, for one that's held and let go later: how far at most, how far past, at whom, and whom not. */
	record Lunge(double most, double past, @Nullable LivingEntity foe, Set<UUID> skip) {
	}

	/** Carries stopped while their stroke waits, with the tick each stopped at. */
	private static final Map<LivingEntity, Run> WAITING = new IdentityHashMap<>();

	/** {@code speed} up to {@code cut}, then {@code after}. */
	private record Run(Swing swing, Move move, Vec3 way, double speed, double after, int from, int cut, int until) {
		double at(int tick) {
			return tick < this.cut ? this.speed : this.after;
		}
	}

	private static final List<Art> ARTS = new ArrayList<>();
	private static final Map<LivingEntity, Run> RUNS = new IdentityHashMap<>();

	private DashBlow() {
	}

	public static void register(Art art) {
		ARTS.add(art);
	}

	static void clear() {
		RUNS.clear();
		WAITING.clear();
	}

	/** {@code swing} waits, held: whatever carried its fighter stops here. */
	static void wait(Swing swing) {
		Run run = RUNS.remove(swing.owner);
		if (run != null && run.swing == swing) {
			WAITING.put(swing.owner, run);
			if (swing.owner.tickCount > run.from) {
				push((ServerPlayer) swing.owner, run.way.scale(run.after * KEEP));
			}
		}
	}

	/** {@code swing} goes on after {@code held} ticks: only a click picks its carry up where it was, a held blow lunges afresh from here. */
	static void go(Swing swing, int held) {
		Run was = WAITING.remove(swing.owner);
		if (held <= Hold.TAP) {
			if (was != null) {
				RUNS.put(swing.owner, new Run(was.swing, was.move, was.way, was.speed, was.after, was.from + held, was.cut + held, was.until + held));
			}
			return;
		}
		Lunge lunge = swing.lunge;
		if (lunge == null || !(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		Vec3 way = Vec3.directionFromRotation(0.0F, player.getYRot());
		double seek = lunge.most + SEEK_PAST;
		LivingEntity foe = lunge.foe != null && lunge.foe.isAlive() && lunge.foe.level() == player.level() && player.distanceToSqr(lunge.foe) < seek * seek
			? lunge.foe : foe(player, way, seek, lunge.skip);
		run(player, swing, way, lunge.most, lunge.past, foe, true);
	}

	/** {@code player}'s stroke has begun, the string's first or a later one. */
	static void thrown(ServerPlayer player, boolean first) {
		boolean dashed = first && Dodge.ahead(player);
		Vec3 way = Vec3.directionFromRotation(0.0F, player.getYRot());
		boolean taken = false;
		for (Art art : ARTS) {
			if (art.thrown(player, way, dashed)) {
				taken = true;
				break;
			}
		}
		Swing swing = Swing.of(player);
		if (dashed && !taken && swing != null && swing.lunge == null) {
			carry(player, way, PLAIN, 0.0, Set.of()); // (no power's own: a dash still carries any blow in a little)
		}
		if (dashed) {
			Dodge.spent(player);
		}
	}

	/** How far {@code player}'s carry goes at most, with what is in hand. */
	public static double reach(ServerPlayer player) {
		Style style = Fists.style(player);
		return style == Style.FIST ? FIST_REACH : pole(style) ? POLE_REACH : REACH;
	}

	private static boolean pole(@Nullable Style style) {
		return style == Style.SPEAR || style == Style.POLEARM;
	}

	/** Whether {@code body} is being carried into a blow now. */
	public static boolean carried(LivingEntity body) {
		Run run = RUNS.get(body);
		return run != null && body.tickCount >= run.from;
	}

	/**
	 * Carries {@code player} into the stroke just begun: at the foe ahead and short of it, or {@code past} blocks out behind
	 * it, {@code most} blocks at most. The foe, or null with none ahead.
	 */
	public static @Nullable LivingEntity carry(ServerPlayer player, Vec3 way, double most, double past, Set<UUID> skip) {
		Swing swing = Swing.of(player);
		if (swing == null || swing.move == null) {
			return null;
		}
		LivingEntity foe = foe(player, way, most + SEEK_PAST, skip);
		swing.lunge = new Lunge(most, past, foe, skip);
		run(player, swing, way, most, past, foe, false);
		return foe;
	}

	private static void run(ServerPlayer player, Swing swing, Vec3 way, double most, double past, @Nullable LivingEntity foe, boolean letGo) {
		double go = most;
		if (foe != null) {
			Vec3 to = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			way = to.lengthSqr() < 1.0E-4 ? way : to.normalize();
			double stop = swing.style == Style.FIST ? FIST_STOP : pole(swing.style) ? POLE_STOP : STOP;
			go = Math.clamp(past > 0.0 ? to.length() + past : to.length() - stop - foe.getBbWidth() * 0.5, 0.0, most);
		}
		if (go > 0.2) {
			boolean fist = swing.style == Style.FIST;
			boolean through = past > 0.0 && foe != null;
			int ticks = fist ? FIST_TICKS : TICKS;
			if (fist && letGo) {
				swing.drawBack(ticks);
			} else if (fist) {
				swing.waitFor(ticks);
				// (a kick winds up longer than that: the dash runs on into it, with no stop between)
				ticks = Math.max(ticks, (int) swing.real(swing.move.liveFrom()) - (player.tickCount - swing.start));
			} else if (letGo && !through) {
				// (drawn back already, the blow is nearer than a fresh one's)
				ticks = Math.clamp((int) Math.ceil(swing.real(swing.move.peak())) - (player.tickCount - swing.start), FIST_TICKS, TICKS);
			}
			int from = Math.max(player.tickCount, swing.start + (int) swing.real(through ? swing.move.peak() : swing.move.liveFrom()) - (through ? UP_TO : ticks));
			double upTo = through ? Math.max(0.0, Math.min(go, foe.position().subtract(player.position()).horizontalDistance() - STOP)) : 0.0;
			Run run = new Run(swing, swing.move, way, through ? upTo / UP_TO : go / ticks, through ? (go - upTo) / (ticks - UP_TO) : go / ticks,
				from, through ? from + UP_TO : from, from + ticks);
			RUNS.put(player, run);
			if (from == player.tickCount) {
				push(player, way.scale(run.at(from)));
			}
		}
	}

	/** {@code then} is told of whoever the stroke {@code player} has just begun hurts. */
	public static void lands(ServerPlayer player, java.util.function.Consumer<LivingEntity> then) {
		Swing swing = Swing.of(player);
		if (swing != null) {
			swing.answered = then;
		}
	}

	static void tickAll() {
		if (RUNS.isEmpty()) {
			return;
		}
		RUNS.entrySet().removeIf(entry -> {
			ServerPlayer player = (ServerPlayer) entry.getKey();
			Run run = entry.getValue();
			if (player.isRemoved() || !player.isAlive() || run.swing.state == Swing.State.IDLE || run.swing.move != run.move) {
				return true;
			}
			if (run.swing.recoil || player.tickCount >= run.until) {
				push(player, run.way.scale(run.after * KEEP));
				return true;
			}
			if (player.tickCount >= run.from) {
				push(player, run.way.scale(run.at(player.tickCount)));
			}
			return false;
		});
	}

	private static void push(ServerPlayer player, Vec3 along) {
		Vec3 motion = new Vec3(along.x, Math.min(0.0, player.getDeltaMovement().y), along.z);
		player.setDeltaMovement(motion);
		if (player.connection != null) {
			player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
		}
	}

	/** The nearest foe ahead of {@code player} within {@code seek} blocks, seen, leaving out {@code skip}. */
	public static @Nullable LivingEntity foe(ServerPlayer player, Vec3 way, double seek, Set<UUID> skip) {
		LivingEntity best = null;
		double nearest = seek * seek;
		for (LivingEntity body : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(seek, 2.0, seek),
			e -> BladeSweep.mayStrike(player, e) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand) && !skip.contains(e.getUUID()))) {
			Vec3 to = body.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double far = to.lengthSqr();
			if (far > 1.0E-4 && far < nearest && to.normalize().dot(way) >= CONE && player.hasLineOfSight(body)) {
				best = body;
				nearest = far;
			}
		}
		return best;
	}
}
