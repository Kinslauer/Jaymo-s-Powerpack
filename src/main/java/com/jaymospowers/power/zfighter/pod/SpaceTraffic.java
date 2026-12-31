package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Other people's ships (Andy's pick: "raiders in tusked hunters, the Patrol in cutters with lights, and the Solmeri's copper raid
 * ship crossing space instead of just appearing"). All of them the Tinkerer's designs, handed about over his thousands of years.
 * <ul>
 * <li><b>The Patrol's cutters</b> come when raiders are at somebody: always near one of their posts or for one of their own, now
 * and then elsewhere. They fight the raiders, fly beside you a while and go. For somebody with a Patrol warrant on them they come
 * for that somebody.</li>
 * <li><b>The Solmeri's raid ship</b> is out here for the last of the days before she hangs over a kingdom ({@code SolmereConquests}
 * decides when), going from Solmere to home with two outriders. Come near and she shoots, unless you hold their throne. Break her
 * and that kingdom is let be.</li>
 * </ul>
 */
final class SpaceTraffic {
	// ---- tuning ----
	/** How likely cutters answer raiders at somebody away from their posts; near one or for one of their own they always do. */
	static final float ANSWERS = 0.35F;
	static final double BY_POST = 1100.0;
	/** How long after the raiders they come (ticks), from how far (blocks), and how many. */
	static final int COMES_AFTER = 200, CUTTERS = 2;
	static final double FROM = 380.0;
	static final double CUTTER_HP = 12.0, CUTTER_R = 6.0, CUTTER_SPEED = 2.4, CUTTER_SEES = 700.0;
	/** With nothing left to fight they fly beside you this long (ticks) and go. */
	static final int STAYS = 500;
	/** Between looks for a wanted pilot, and how likely each finds one (ticks). */
	static final int WANTED_EVERY = 1200;
	static final float WANTED_FOUND = 0.4F;
	/** The raid ship: how big and how tough, how near she shoots, how often and how hard, and what hers has. */
	static final double LINER_R = 26.0, LINER_HP = 60.0, LINER_SHOOTS = 230.0;
	static final int LINER_WAIT = 34, OUTRIDERS = 2, LINER_HEARD = 700;
	/** What a flying ship is drawn as ({@code SpaceFlyer#packed}): a raider's hunter, a chief's, a Solmeri outrider. */
	static final int LOOK_HUNTER = 0, LOOK_CHIEF = 1, LOOK_OUTRIDER = 2;

	private final SpaceField field;
	private int comesIn = -1, wantedIn = WANTED_EVERY;
	private @Nullable PodSpace helped;
	private @Nullable SpaceBody liner;

	SpaceTraffic(SpaceField field) {
		this.field = field;
	}

	void clear() {
		this.comesIn = -1;
		this.helped = null;
		this.liner = null;
	}

	/** Raiders are at {@code ship}: the Patrol may hear of it. */
	void raided(PodSpace ship, ServerPlayer pilot) {
		if (this.comesIn >= 0 || ZFighterPatrol.wanted(pilot)) {
			return;
		}
		boolean near = false;
		for (int world : PodSpace.POST_WORLDS) {
			near |= ship.postAt(world).distanceTo(ship.shipPos()) < BY_POST;
		}
		if (near || ZFighterPatrol.member(pilot) || this.field.random.nextFloat() < ANSWERS) {
			this.comesIn = COMES_AFTER;
			this.helped = ship;
		}
	}

	private SpaceBody cutter(Vec3 at) {
		SpaceBody cutter = this.field.add(PodFlight.CUTTER, at.x, at.y, at.z, CUTTER_R);
		cutter.maxHp = cutter.hp = CUTTER_HP;
		cutter.wait = 20;
		cutter.life = STAYS;
		return cutter;
	}

	private Vec3 off(Vec3 from, double far) {
		double a = this.field.random.nextDouble() * Math.PI * 2.0;
		return from.add(Math.cos(a) * far, (this.field.random.nextDouble() - 0.5) * far * 0.5, Math.sin(a) * far);
	}

	void tick(ServerLevel space, int now) {
		if (this.comesIn >= 0 && --this.comesIn < 0 && this.helped != null && this.field.ships.contains(this.helped)) {
			Vec3 by = this.helped.shipPos();
			if (this.field.raidersBy(by, PodSpace.LOSE_RANGE * 1.4)) {
				Vec3 from = off(by, FROM);
				for (int i = 0; i < CUTTERS; i++) {
					cutter(from.add(i * 40.0, 0.0, 0.0));
				}
				this.helped.notice(PodSpace.N_PATROL, 0);
				space.playSound(null, by.x, by.y, by.z, SoundEvents.BELL_RESONATE, SoundSource.NEUTRAL, 1.0F, 1.6F);
			}
			this.helped = null;
		}
		if (--this.wantedIn <= 0) {
			this.wantedIn = WANTED_EVERY;
			for (PodSpace ship : this.field.ships) {
				if (ship.wanted() && this.field.random.nextFloat() < WANTED_FOUND && this.hunting(ship) == 0) {
					Vec3 from = off(ship.shipPos(), FROM);
					for (int i = 0; i < CUTTERS; i++) {
						cutter(from.add(i * 40.0, 0.0, 0.0)).after = ship;
					}
					ship.notice(PodSpace.N_PATROL_AFTER, 0);
				}
			}
			for (SpaceSolo solo : this.field.solos) {
				if (ZFighterPatrol.wanted(solo.player) && this.field.random.nextFloat() < WANTED_FOUND && this.hunting(solo) == 0) {
					Vec3 from = off(solo.shipPos(), FROM);
					for (int i = 0; i < CUTTERS; i++) {
						cutter(from.add(i * 40.0, 0.0, 0.0)).after = solo;
					}
				}
			}
		}
		if (now % 20 == 0) {
			crossing(space);
		}
		SpaceBody ship = this.liner;
		if (ship != null && !ship.done) {
			liner(space, ship);
		}
	}

	private int hunting(Afloat ship) {
		int n = 0;
		for (SpaceBody b : this.field.bodies) {
			n += b.kind == PodFlight.CUTTER && b.after == ship && !b.done ? 1 : 0;
		}
		return n;
	}

	// ---------------------------------------------------------------- the Patrol's cutters

	void cutter(ServerLevel space, SpaceBody b) {
		if (b.after != null) {
			// after somebody they want
			if (!this.field.out(b.after) || b.after.shipPos().distanceTo(b.pos()) > PodSpace.LOSE_RANGE) {
				b.done |= ++b.lost > PodSpace.LOSE_TICKS;
				SpaceFlyer.go(b, SpaceFlyer.nose(b), CUTTER_SPEED);
				return;
			}
			b.lost = 0;
			Vec3 aimed = b.after.shipPos();
			boolean on = SpaceFlyer.chase(this.field, b, aimed, b.after.velocity(), b.after.nose(), CUTTER_SPEED);
			if (on && b.after instanceof SpaceSolo solo && aimed.distanceTo(b.pos()) < PodSpace.FIRE_RANGE) {
				solo.marked(b);
			}
			if (on && --b.wait <= 0) {
				this.field.shoot(space, b, aimed, b.after.velocity(), aimed.distanceTo(b.pos()), false);
			}
			return;
		}
		SpaceBody foe = null;
		double best = CUTTER_SEES;
		for (SpaceBody other : this.field.bodies) {
			if (other.kind == PodFlight.RAIDER && !other.done) {
				double d = other.pos().distanceTo(b.pos());
				if (d < best) {
					best = d;
					foe = other;
				}
			}
		}
		if (foe != null) {
			b.life = STAYS;
			if (SpaceFlyer.chase(this.field, b, foe.pos(), new Vec3(foe.vx, foe.vy, foe.vz), SpaceFlyer.nose(foe), CUTTER_SPEED) && --b.wait <= 0 && best < PodSpace.FIRE_RANGE) {
				this.field.shoot(space, b, foe.pos(), new Vec3(foe.vx, foe.vy, foe.vz), best, true);
			}
			return;
		}
		PodSpace beside = this.field.nearest(b.pos(), CUTTER_SEES);
		if (--b.life <= 0 || beside == null) {
			// home, and out of sight
			SpaceFlyer.go(b, SpaceFlyer.nose(b).add(0.0, 0.02, 0.0), CUTTER_SPEED * 1.6);
			b.done = beside == null || b.life < -400;
			return;
		}
		Vec3 nose = beside.nose(), side = new Vec3(-nose.z, 0.0, nose.x);
		Vec3 spot = beside.shipPos().add(side.scale(b.id % 2 == 0 ? 30.0 : -30.0)).subtract(nose.scale(10.0));
		Vec3 to = spot.subtract(b.pos());
		// (beside you, nose the way yours is)
		SpaceFlyer.go(b, to.length() > 26.0 ? to : nose, Math.min(CUTTER_SPEED * 1.8, beside.velocity().length() + to.length() * 0.02));
	}

	/** A bolt of the raiders' or the Solmeri's that finds a cutter, or one of a cutter's that finds a raider. */
	void struck(ServerLevel space, SpaceBody bolt) {
		for (SpaceBody b : this.field.bodies) {
			if (b.done || b.kind != (bolt.friend ? PodFlight.RAIDER : PodFlight.CUTTER) || !bolt.friend && b.after != null || b.pos().distanceTo(bolt.pos()) > b.r + 2.0) {
				continue;
			}
			bolt.done = true;
			b.hp -= 1.0;
			MagicFx.blast(space, bolt.pos(), 2.0F, bolt.friend ? PodSpace.CANNON_RGB : PodSpace.BOLT_RGB);
			if (b.hp <= 0.0) {
				this.field.shotDown(space, b);
			}
			return;
		}
	}

	// ---------------------------------------------------------------- the Solmeri's raid ship

	private static float crossed(MinecraftServer server) {
		return KingdomsCompat.call("SolmereConquests", "crossing", new Class<?>[] {MinecraftServer.class}, -1.0F, server) instanceof Float f ? f : -1.0F;
	}

	/** Puts her out here while Kingdoms says she's on her way, where she has got to. */
	private void crossing(ServerLevel space) {
		float done = crossed(space.getServer());
		Vec3 from = SpaceFlight.centre(ZFighterSpace.SOLMERE);
		if (done < 0.0F || from == null) {
			if (this.liner != null) {
				this.liner.done = true;
				this.liner = null;
			}
			return;
		}
		Vec3 to = SpaceFlight.homeCentre(), way = to.subtract(from);
		double length = way.length(), start = SpaceFlight.size(ZFighterSpace.SOLMERE) + 40.0, end = length - SpaceFlight.homeRadius() - 40.0;
		way = way.scale(1.0 / length);
		// (over the sun, if it's in the way)
		Vec3 at = from.add(way.scale(start + (end - start) * done));
		double rise = Math.max(0.0, PodSpace.SUN_DRINK * 1.2 - at.distanceTo(SpaceFlight.SUN));
		at = at.add(0.0, rise, 0.0);
		if (this.liner == null || this.liner.done || !this.field.bodies.contains(this.liner)) {
			if (this.liner != null && this.liner.beaten) {
				return;
			}
			SpaceBody ship = this.field.add(PodFlight.LINER, at.x, at.y, at.z, LINER_R);
			ship.maxHp = ship.hp = LINER_HP;
			for (int i = 0; i < OUTRIDERS; i++) {
				SpaceBody rider = this.field.raider(at.add(i * 60.0 - 30.0, 10.0, 40.0), false);
				rider.look = LOOK_OUTRIDER;
				rider.with = ship;
			}
			this.liner = ship;
		}
		Vec3 step = at.subtract(this.liner.pos()).scale(1.0 / 20.0);
		this.liner.drift(step.length() > 4.0 ? Vec3.ZERO : step);
		if (step.length() > 4.0) {
			this.liner.x = at.x;
			this.liner.y = at.y;
			this.liner.z = at.z;
		}
	}

	private void liner(ServerLevel space, SpaceBody b) {
		b.x += b.vx;
		b.y += b.vy;
		b.z += b.vz;
		Afloat ship = this.field.foe(b.pos(), LINER_HEARD);
		if (ship == null) {
			b.lost = 0;
			return;
		}
		if (b.lost == 0) {
			b.lost = 1;
			if (ship instanceof PodSpace pilot) {
				pilot.notice(PodSpace.N_LINER, 0);
			}
		}
		if (ship.throned()) {
			return;
		}
		double d = ship.shipPos().distanceTo(b.pos());
		if (d < LINER_SHOOTS || b.hp < b.maxHp && d < LINER_SHOOTS * 1.8) {
			b.roused = true;
			if (--b.wait <= 0) {
				this.field.shoot(space, b, ship.shipPos(), ship.velocity(), d, false);
				b.wait = LINER_WAIT;
			}
		}
	}

	/** An outrider keeps by her until she's roused; {@code true} while it does. */
	boolean riding(SpaceBody b) {
		SpaceBody ship = b.with;
		if (ship == null || ship.done || ship.roused || b.hp < b.maxHp) {
			if (ship != null && !ship.done && b.hp < b.maxHp) {
				ship.roused = true;
			}
			return false;
		}
		double a = (b.id % 2) * Math.PI + ship.x * 0.01;
		Vec3 spot = ship.pos().add(Math.cos(a) * 52.0, 6.0, Math.sin(a) * 52.0), to = spot.subtract(b.pos());
		SpaceFlyer.go(b, to, Math.min(PodSpace.RAIDER_SPEED, to.length() * 0.03));
		return true;
	}

	/** {@code player} has broken her: her kingdom is let be, and what she carried is there to take. */
	void broken(ServerLevel space, SpaceBody ship, ServerPlayer player) {
		KingdomsCompat.call("SolmereConquests", "sunk", new Class<?>[] {MinecraftServer.class}, null, space.getServer());
		for (int i = 0; i < 6; i++) {
			Vec3 at = ship.pos().add((this.field.random.nextDouble() - 0.5) * 40.0, (this.field.random.nextDouble() - 0.5) * 16.0, (this.field.random.nextDouble() - 0.5) * 40.0);
			MagicFx.blast(space, at, 14.0F, MagicFx.EMBER_COLOR);
		}
		space.playSound(null, ship.x, ship.y, ship.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 4.0F, 0.4F);
		PodLoot.liner(player, this.field.random);
	}
}
