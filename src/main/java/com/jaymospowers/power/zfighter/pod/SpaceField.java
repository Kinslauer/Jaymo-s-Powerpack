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
	/** Whoever is out there with no ship, on a wreath. */
	final List<SpaceSolo> solos = new ArrayList<>();
	final RandomSource random = RandomSource.create();
	final SpaceSignals signals = new SpaceSignals(this);
	final SpaceTraffic traffic = new SpaceTraffic(this);
	final RaidShips raidShips = new RaidShips(this);
	private final boolean[] out = new boolean[SpacePlaces.ALL.size()], raised = new boolean[SpacePlaces.ALL.size()];
	private int nextId = 1;

	private SpaceField() {
	}

	static void init() {
		SpacePlaces.init();
		SpaceStops.init();
		SpaceLine.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> FIELD.tick(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FIELD.clear());
	}

	private void clear() {
		this.raidShips.clear();
		this.bodies.clear();
		this.ships.clear();
		this.solos.clear();
		this.signals.clear();
		this.traffic.clear();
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
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		boolean some = !this.solos.isEmpty();
		if (space != null && (some || !space.players().isEmpty())) {
			SpaceSolo.gather(space, this);
		}
		if (this.ships.isEmpty() && this.solos.isEmpty()) {
			if (some) {
				clear();
			}
			return;
		}
		int now = server.getTickCount();
		this.ships.removeIf(ship -> now - ship.seen > 2);
		if (this.ships.isEmpty() && this.solos.isEmpty() || space == null) {
			clear();
			return;
		}
		if (now % LOOK_EVERY == 0) {
			places(space);
			this.bodies.removeIf(b -> b.place < 0 && b.kind != PodFlight.BOLT && b.kind != PodFlight.LINER && b.kind != PodFlight.RAID_SHIP && (b.with == null || b.with.done) && foe(b.pos(), FORGET) == null);
		}
		for (SpaceSolo solo : this.solos) {
			solo.begin(this);
		}
		this.signals.tick(space, now);
		this.traffic.tick(space, now);
		this.raidShips.tick(space);
		// (a bolt shot now is added as they go)
		for (int i = 0; i < this.bodies.size(); i++) {
			SpaceBody b = this.bodies.get(i);
			if (b.done) {
				continue;
			}
			switch (b.kind) {
				case PodFlight.RAIDER -> raider(space, b);
				case PodFlight.CUTTER -> this.traffic.cutter(space, b);
				case PodFlight.BREACHER -> this.raidShips.breacher(space, b);
				case PodFlight.BOLT -> {
					if (b.by != null) {
						SpaceSolo.flies(space, this, b);
						break;
					}
					if (b.seeks != null) {
						SpaceSolo.turn(b, b.seeks.shipPos().add(b.seeks.velocity()), SpaceSolo.SEEKER_TURN);
					}
					move(b);
					if (--b.life <= 0) {
						b.done = true;
					} else {
						if (!b.friend) {
							this.signals.struck(space, b);
							for (SpaceSolo solo : this.solos) {
								if (!b.done) {
									solo.struck(space, b);
								}
							}
						}
						if (!b.done) {
							this.traffic.struck(space, b);
						}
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
		for (SpaceSolo solo : this.solos) {
			solo.end(space, this);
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
			if (at.decked() && !this.raised[i] && foe(centre, SpaceStops.RAISES) != null) {
				this.raised[i] = true;
				SpaceStops.ensure(space, at);
			}
			if (!this.out[i] && foe(centre, PUT_OUT) != null) {
				this.out[i] = true;
				SpacePlaces.fill(this, space, i);
			} else if (this.out[i] && foe(centre, TAKE_IN) == null) {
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

	/** Whoever is nearest {@code at} within {@code range}, in a ship or out on a wreath, or null. */
	@Nullable Afloat foe(Vec3 at, double range) {
		Afloat found = nearest(at, range);
		double best = found == null ? range : found.shipPos().distanceTo(at);
		for (SpaceSolo solo : this.solos) {
			double d = solo.shipPos().distanceTo(at);
			if (d < best) {
				best = d;
				found = solo;
			}
		}
		return found;
	}

	/** Whether {@code who} is still out there. */
	boolean out(Afloat who) {
		return who instanceof SpaceSolo solo ? this.solos.contains(solo) : this.ships.contains(who);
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

	/** One raider's tick: at a ship (or a hauler, or a cutter that's at it); round what it keeps when there's nobody; gone once it has lost them. */
	private void raider(ServerLevel space, SpaceBody b) {
		if (this.traffic.riding(b)) {
			return;
		}
		Vec3 at = b.pos(), aimed, going, nose = Vec3.ZERO;
		SpaceBody haul = b.haul != null && !b.haul.done ? b.haul : null;
		Afloat ship = b.keeps == null ? foe(at, Double.MAX_VALUE) : foe(b.keeps, b.lost > 0 ? GUARDS_TO : GUARDS_FROM);
		SpaceBody cutter = cutter(at, ship == null ? PodSpace.STANDOFF * 2.0 : ship.shipPos().distanceTo(at) * 0.6);
		if (cutter != null && b.id % 2 == 0) {
			// (half of them turn on the Patrol)
			aimed = cutter.pos();
			going = new Vec3(cutter.vx, cutter.vy, cutter.vz);
			nose = SpaceFlyer.nose(cutter);
		} else if (haul != null && (ship == null || ship.shipPos().distanceTo(at) > PodSpace.STANDOFF * 2.0)) {
			aimed = haul.pos();
			going = new Vec3(haul.vx, haul.vy, haul.vz);
		} else if (ship != null) {
			aimed = ship.shipPos();
			going = ship.velocity();
			nose = ship.nose();
		} else {
			if (b.keeps != null) {
				keep(b);
				b.lost = 0;
			}
			return;
		}
		// (a guard with somebody to go for remembers it a while, by this)
		b.lost = b.keeps != null ? 1 : b.lost;
		double d = aimed.distanceTo(at);
		boolean on = SpaceFlyer.chase(this, b, aimed, going, nose, PodSpace.RAIDER_SPEED);
		if (on && ship instanceof SpaceSolo solo && aimed.equals(solo.shipPos()) && d < PodSpace.FIRE_RANGE) {
			solo.marked(b);
		}
		if (b.wait > 0) {
			b.wait--;
		}
		if (on && b.wait <= 0 && d < PodSpace.FIRE_RANGE) {
			shoot(space, b, aimed, going, d, false);
		}
		if (b.keeps == null && haul == null) {
			b.lost = d < PodSpace.LOSE_RANGE ? 0 : b.lost + 1;
			if (b.lost >= PodSpace.LOSE_TICKS) {
				b.done = true;
			}
		}
	}

	private @Nullable SpaceBody cutter(Vec3 at, double range) {
		SpaceBody found = null;
		double best = range;
		for (SpaceBody b : this.bodies) {
			if (b.kind == PodFlight.CUTTER && !b.done && b.after == null && b.pos().distanceTo(at) < best) {
				best = b.pos().distanceTo(at);
				found = b;
			}
		}
		return found;
	}

	/** Round and round what it keeps. */
	private void keep(SpaceBody b) {
		Vec3 off = b.pos().subtract(b.keeps);
		double d = Math.max(1.0, off.horizontalDistance());
		Vec3 out = new Vec3(off.x / d, 0.0, off.z / d);
		Vec3 want = new Vec3(-out.z, 0.0, out.x).add(out.scale((SpacePlaces.GUARD_OFF - d) / 40.0)).add(0.0, -off.y / 60.0, 0.0);
		SpaceFlyer.go(b, want, PodSpace.RAIDER_SPEED * 0.3);
	}

	/** A bolt from {@code b} at what is at {@code aimed}; {@code friend}: the Patrol's, at a raider. */
	void shoot(ServerLevel space, SpaceBody b, Vec3 aimed, Vec3 going, double d, boolean friend) {
		b.wait = PodSpace.FIRE_BASE / 2 + this.random.nextInt(PodSpace.FIRE_SPREAD);
		double lead = d / PodSpace.BOLT_SPEED;
		Vec3 aim = aimed.add(going.scale(lead)).add((this.random.nextDouble() - 0.5) * 10.0, (this.random.nextDouble() - 0.5) * 10.0,
			(this.random.nextDouble() - 0.5) * 10.0).subtract(b.pos());
		SpaceBody bolt = add(PodFlight.BOLT, b.x, b.y, b.z, 1.5);
		bolt.drift(aim.normalize().scale(PodSpace.BOLT_SPEED));
		bolt.life = PodSpace.BOLT_LIFE;
		bolt.friend = friend;
		space.playSound(null, b.x, b.y, b.z, SoundEvents.BLAZE_SHOOT, friend ? SoundSource.NEUTRAL : SoundSource.HOSTILE, 1.2F, friend ? 1.3F : 0.7F);
	}

	/** {@code hit} takes {@code amount} from {@code by}, and what comes of it if that was the last of it: whether it was. */
	boolean wounded(ServerLevel space, SpaceBody hit, double amount, net.minecraft.server.level.ServerPlayer by) {
		hit.hp -= amount;
		if (hit.hp > 0.0 || hit.done) {
			return false;
		}
		if (hit.kind == PodFlight.RAID_SHIP) {
			this.raidShips.battered(space, hit, by);
			return true;
		}
		shotDown(space, hit);
		if (hit.kind == PodFlight.LINER) {
			this.traffic.broken(space, hit, by);
		} else if (hit.kind == PodFlight.CUTTER) {
			// (one more on the warrant)
			com.jaymospowers.power.zfighter.ZFighterPatrol.shotOneDown(by);
		} else if (hit.kind != PodFlight.BREACHER) {
			PodLoot.raider(by, hit.chief);
		}
		return true;
	}

	/** {@code b} shot down. */
	void shotDown(ServerLevel space, SpaceBody b) {
		b.done = b.beaten = true;
		MagicFx.blast(space, b.pos(), (float) b.r * 1.6F, MagicFx.EMBER_COLOR);
		space.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.8F);
	}
}
