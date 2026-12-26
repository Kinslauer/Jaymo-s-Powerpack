package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What is out in deep space, one for the whole game, so both players see the same rocks, wrecks and fights. A ship out there
 * ({@link PodSpace}) signs in with {@link #ship} each tick and flies among {@link #bodies}; this moves them, flies the raiders and
 * their bolts, puts out what is at the places that stay put ({@link SpacePlaces}) as somebody nears them, and the strange signals
 * ({@link SpaceSignals}). With nobody out there it is empty and costs nothing.
 */
final class SpaceField {
	// ---- tuning ----
	/** A place's things are put out with a ship this near, and taken in with none this near (blocks). */
	static final double PUT_OUT = 1300.0, TAKE_IN = 1700.0;
	/** Anything else is forgotten with every ship farther than this (blocks), looked at this often (ticks). */
	static final double FORGET = 2400.0;
	static final int LOOK_EVERY = 20;
	/** A guard goes for a ship this near what it keeps, and lets it go past this (blocks). */
	static final double GUARDS_FROM = 420.0, GUARDS_TO = 640.0;

	static final SpaceField FIELD = new SpaceField();

	final List<SpaceBody> bodies = new ArrayList<>();
	/** The ships out there this tick or the last. */
	final List<PodSpace> ships = new ArrayList<>();
	final RandomSource random = RandomSource.create();
	final SpaceSignals signals = new SpaceSignals(this);
	private final boolean[] out = new boolean[SpacePlaces.ALL.size()], raised = new boolean[SpacePlaces.ALL.size()];
	private int nextId = 1;

	private SpaceField() {
	}

	static void init() {
		SpacePlaces.init();
		SpaceStops.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> FIELD.tick(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FIELD.clear());
	}

	private void clear() {
		this.bodies.clear();
		this.ships.clear();
		this.signals.clear();
		java.util.Arrays.fill(this.out, false);
		java.util.Arrays.fill(this.raised, false);
	}

	// ---------------------------------------------------------------- putting things out

	SpaceBody add(int kind, double x, double y, double z, double r) {
		SpaceBody body = new SpaceBody(this.nextId++, kind, x, y, z, r);
		this.bodies.add(body);
		return body;
	}

	/** An id for a body kept elsewhere (a ship's own marks). */
	int id() {
		return this.nextId++;
	}

	SpaceBody rock(Vec3 at, double r, int ore) {
		SpaceBody rock = add(PodFlight.ROCK, at.x, at.y, at.z, r);
		rock.ore = ore;
		rock.maxHp = rock.hp = r * PodSpace.ROCK_HP;
		return rock;
	}

	SpaceBody raider(Vec3 at, boolean chief) {
		SpaceBody raider = add(PodFlight.RAIDER, at.x, at.y, at.z, PodSpace.RAIDER_R);
		raider.chief = chief;
		raider.maxHp = raider.hp = chief ? PodSpace.CHIEF_HP : PodSpace.RAIDER_HP;
		raider.wait = PodSpace.FIRE_BASE + this.random.nextInt(PodSpace.FIRE_SPREAD);
		return raider;
	}

	/** {@code ship} is out there this tick. */
	void ship(PodSpace ship, int now) {
		ship.seen = now;
		if (!this.ships.contains(ship)) {
			this.ships.add(ship);
		}
	}

	// ---------------------------------------------------------------- every tick

	private void tick(MinecraftServer server) {
		if (this.ships.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		this.ships.removeIf(ship -> now - ship.seen > 2);
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (this.ships.isEmpty() || space == null) {
			clear();
			return;
		}
		if (now % LOOK_EVERY == 0) {
			places(space);
			this.bodies.removeIf(b -> b.place < 0 && b.kind != PodFlight.BOLT && nearest(b.pos(), FORGET) == null);
		}
		this.signals.tick(space, now);
		// (a bolt shot now is added as they go)
		for (int i = 0; i < this.bodies.size(); i++) {
			SpaceBody b = this.bodies.get(i);
			if (b.done) {
				continue;
			}
			switch (b.kind) {
				case PodFlight.RAIDER -> raider(space, b);
				case PodFlight.BOLT -> {
					move(b);
					if (--b.life <= 0) {
						b.done = true;
					} else {
						this.signals.struck(space, b);
					}
				}
				case PodFlight.WRECK, PodFlight.HAULER -> move(b);
				default -> {
				}
			}
		}
		for (SpaceBody b : this.bodies) {
			// (a place's rock mined or broken, a hulk stripped, its guard beaten)
			if (b.done && b.place >= 0 && b.slot >= 0) {
				taken(space, b);
			}
		}
		this.bodies.removeIf(b -> b.done && b.kind != PodFlight.WRECK);
	}

	private static void move(SpaceBody b) {
		b.x += b.vx;
		b.y += b.vy;
		b.z += b.vz;
	}

	private void taken(ServerLevel space, SpaceBody b) {
		if (b.kind == PodFlight.RAIDER) {
			for (SpaceBody other : this.bodies) {
				if (other.kind == PodFlight.RAIDER && other.place == b.place && !other.done) {
					b.slot = -1;
					return;
				}
			}
			// the last of the guard: the hideout is broken for a while, and what they had is there to take
			SpacePlaces.spend(space, b.place, 0);
			b.slot = -1;
			this.signals.hoard = SpacePlaces.ALL.get(b.place);
			return;
		}
		SpacePlaces.spend(space, b.place, b.slot);
		b.slot = -1;
	}

	/** What is at a place is put out as somebody nears it, and taken in once everyone has gone. */
	private void places(ServerLevel space) {
		for (int i = 0; i < this.out.length; i++) {
			SpacePlaces.Place at = SpacePlaces.ALL.get(i);
			Vec3 centre = at.centre();
			if (at.kind() == SpacePlaces.Kind.STOP && !this.raised[i] && nearest(centre, SpaceStops.RAISES) != null) {
				this.raised[i] = true;
				SpaceStops.ensure(space, at);
			}
			if (!this.out[i] && nearest(centre, PUT_OUT) != null) {
				this.out[i] = true;
				SpacePlaces.fill(this, space, i);
			} else if (this.out[i] && nearest(centre, TAKE_IN) == null) {
				this.out[i] = false;
				int place = i;
				this.bodies.removeIf(b -> b.place == place);
			}
		}
	}

	/** The ship nearest {@code at} within {@code range}, or null. */
	@Nullable PodSpace nearest(Vec3 at, double range) {
		PodSpace found = null;
		double best = range;
		for (PodSpace ship : this.ships) {
			double d = ship.shipPos().distanceTo(at);
			if (d < best) {
				best = d;
				found = ship;
			}
		}
		return found;
	}

	/** Whether a living raider is within {@code range} of {@code at}. */
	boolean raidersBy(Vec3 at, double range) {
		for (SpaceBody b : this.bodies) {
			if (b.kind == PodFlight.RAIDER && !b.done && b.pos().distanceTo(at) < range) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- the raiders

	/** One raider's tick: after a ship (or a hauler), holding off and circling as it shoots; round what it keeps when there's nobody; gone once it has lost them. */
	private void raider(ServerLevel space, SpaceBody b) {
		Vec3 at = b.pos(), aimed, going = Vec3.ZERO;
		SpaceBody haul = b.haul != null && !b.haul.done ? b.haul : null;
		PodSpace ship = b.keeps == null ? nearest(at, Double.MAX_VALUE) : nearest(b.keeps, b.lost > 0 ? GUARDS_TO : GUARDS_FROM);
		if (haul != null && (ship == null || ship.shipPos().distanceTo(at) > PodSpace.STANDOFF * 2.0)) {
			aimed = haul.pos();
			going = new Vec3(haul.vx, haul.vy, haul.vz);
		} else if (ship != null) {
			aimed = ship.shipPos();
			going = ship.velocity();
		} else {
			if (b.keeps != null) {
				keep(b);
				b.lost = 0;
			}
			return;
		}
		// (a guard with somebody to go for remembers it a while, by this)
		b.lost = b.keeps != null ? 1 : b.lost;
		Vec3 rel = aimed.subtract(at);
		double d = rel.length();
		Vec3 out = d < 0.01 ? new Vec3(0.0, 0.0, -1.0) : rel.scale(-1.0 / d);
		// hold a standoff, circling a little; the chase is as fast as their pod goes
		Vec3 tangent = new Vec3(-out.z, 0.0, out.x).scale(b.id % 2 == 0 ? 0.8 : -0.8);
		Vec3 want = d > PodSpace.STANDOFF ? rel.scale(1.0 / d)
			: tangent.add(rel.scale(1.0 / Math.max(d, 1.0)).scale(Math.min(1.0, (d - PodSpace.STANDOFF * 0.6) / PodSpace.STANDOFF)));
		// they keep out of each other's way
		for (SpaceBody other : this.bodies) {
			if (other != b && other.kind == PodFlight.RAIDER && !other.done) {
				Vec3 off = at.subtract(other.pos());
				double gap = off.length();
				if (gap > 0.01 && gap < 30.0) {
					want = want.add(off.scale((1.0 - gap / 30.0) / gap));
				}
			}
		}
		step(b, want, d > PodSpace.STANDOFF ? PodSpace.RAIDER_SPEED : PodSpace.RAIDER_SPEED * 0.5);
		if (--b.wait <= 0 && d < PodSpace.FIRE_RANGE) {
			shoot(space, b, aimed, going, d);
		}
		if (b.keeps == null && haul == null) {
			b.lost = d < PodSpace.LOSE_RANGE ? 0 : b.lost + 1;
			if (b.lost >= PodSpace.LOSE_TICKS) {
				b.done = true;
			}
		}
	}

	private static void step(SpaceBody b, Vec3 want, double pace) {
		Vec3 go = want.lengthSqr() < 1.0E-6 ? Vec3.ZERO : want.normalize().scale(pace);
		// (it comes round to a new way over a few ticks)
		b.drift(new Vec3(b.vx, b.vy, b.vz).lerp(go, 0.2));
		move(b);
	}

	/** Round and round what it keeps. */
	private void keep(SpaceBody b) {
		Vec3 off = b.pos().subtract(b.keeps);
		double d = Math.max(1.0, off.horizontalDistance());
		Vec3 out = new Vec3(off.x / d, 0.0, off.z / d);
		Vec3 want = new Vec3(-out.z, 0.0, out.x).add(out.scale((SpacePlaces.GUARD_OFF - d) / 40.0)).add(0.0, -off.y / 60.0, 0.0);
		step(b, want, PodSpace.RAIDER_SPEED * 0.3);
	}

	private void shoot(ServerLevel space, SpaceBody b, Vec3 aimed, Vec3 going, double d) {
		b.wait = PodSpace.FIRE_BASE + this.random.nextInt(PodSpace.FIRE_SPREAD);
		double lead = d / PodSpace.BOLT_SPEED;
		Vec3 aim = aimed.add(going.scale(lead)).add((this.random.nextDouble() - 0.5) * 14.0, (this.random.nextDouble() - 0.5) * 14.0,
			(this.random.nextDouble() - 0.5) * 14.0).subtract(b.pos());
		SpaceBody bolt = add(PodFlight.BOLT, b.x, b.y, b.z, 1.5);
		bolt.drift(aim.normalize().scale(PodSpace.BOLT_SPEED));
		bolt.life = PodSpace.BOLT_LIFE;
		space.playSound(null, b.x, b.y, b.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.2F, 0.7F);
	}

	/** {@code b} shot down. */
	void shotDown(ServerLevel space, SpaceBody b) {
		b.done = b.beaten = true;
		MagicFx.blast(space, b.pos(), (float) b.r * 1.6F, MagicFx.EMBER_COLOR);
		space.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.8F);
	}
}
