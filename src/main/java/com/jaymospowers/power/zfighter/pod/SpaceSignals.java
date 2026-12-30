package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Strange signals (Andy's pick: "strange signals far off: a wreck, a cry for help, a convoy, an ambush"). Every few minutes one is
 * heard some way off from a ship, a mark that says only how far. Go there and it turns out to be ({@link What}) a derelict pod to
 * strip; somebody adrift, to be taken aboard by slowing beside them; haulers with raiders at them, whose owners pay for each
 * one saved; or raiders, waiting for whoever is kind enough to come. One left alone fades.
 * <p>
 * While the {@link Parthenon} has hold of a world, a cry for help from there is heard on every ship ({@link What#CRY}), till somebody
 * goes and finds who sent it: the only word anybody gets of it.
 */
final class SpaceSignals {
	// ---- tuning ----
	/** How long between signals (ticks, a base and a spread), how long one lasts, and how many there may be at once. */
	static final int EVERY = 2200, SPREAD = 2200, LASTS = 7200, MOST = 2;
	/** How far off a ship one is heard, least and most, how clear of any world it is, and how near it shows what it is (blocks). */
	static final double FROM = 700.0, TO = 1500.0, CLEAR = 220.0, SHOWS = 270.0;
	/** Haulers in a convoy, how tough each is, how fast they plod, and the raiders at them. */
	static final int HAULERS = 3, AT_THEM = 3, WAITING = 3;
	static final double HAULER_HP = 14.0, HAULER_SPEED = 0.35, HAULER_R = 9.0, HAULER_FAR = 1200.0;
	/** How far off the Parthenon's side the cry for help comes from (blocks). */
	private static final double CRY_OFF = 330.0;
	/** Seconds after the last raider goes before a convoy's owners pay (ticks). */
	static final int THANKS_AFTER = 40;
	/** What a wreck is drawn as ({@code SpaceBody.look}): a derelict pod, an old hulk, somebody adrift, the raiders' hoard. */
	static final int LOOK_POD = 0, LOOK_HULK = 1, LOOK_ADRIFT = 2, LOOK_HOARD = 3;

	enum What {
		WRECK, ADRIFT, CONVOY, AMBUSH,
		/** From a world the {@link Parthenon} has hold of. Never heard by chance. */
		CRY
	}

	private final SpaceField field;
	private int next = -1;
	private final List<SpaceBody> haulers = new ArrayList<>(), robbers = new ArrayList<>();
	private int thanksIn;
	/** Which of the Parthenon's holds has been heard of, by which ships. */
	private int cried = -1;
	private final Set<PodSpace> told = Collections.newSetFromMap(new WeakHashMap<>());
	/** The raiders' rock whose guard has just been beaten: their hoard is put out by it. */
	SpacePlaces.@Nullable Place hoard;

	SpaceSignals(SpaceField field) {
		this.field = field;
	}

	void clear() {
		this.next = -1;
		this.haulers.clear();
		this.robbers.clear();
		this.thanksIn = 0;
		this.hoard = null;
		this.cried = -1;
		this.told.clear();
	}

	void tick(ServerLevel space, int now) {
		if (this.next < 0) {
			this.next = now + EVERY / 2 + this.field.random.nextInt(SPREAD);
		} else if (now >= this.next) {
			this.next = now + EVERY + this.field.random.nextInt(SPREAD);
			hear(space);
		}
		if (now % 20 == 0) {
			cry(space);
		}
		if (this.hoard != null) {
			Vec3 at = this.hoard.centre().add(0.0, this.hoard.r() + 16.0, 0.0);
			SpaceBody hoarded = this.field.add(PodFlight.WRECK, at.x, at.y, at.z, 5.0);
			hoarded.look = LOOK_HOARD;
			hoarded.maxHp = hoarded.hp = 1.0;
			this.hoard = null;
		}
		for (int i = 0; i < this.field.bodies.size(); i++) {
			SpaceBody b = this.field.bodies.get(i);
			if (b.kind != PodFlight.SIGNAL || b.done) {
				continue;
			}
			if (--b.life <= 0) {
				b.done = true;
				continue;
			}
			PodSpace ship = this.field.nearest(b.pos(), SHOWS);
			if (ship != null) {
				b.done = true;
				show(space, What.values()[b.ore], b.pos(), ship);
			}
		}
		convoy(space);
	}

	/** One more signal, some way off from one of the ships. */
	private void hear(ServerLevel space) {
		int now = 0;
		for (SpaceBody b : this.field.bodies) {
			now += b.kind == PodFlight.SIGNAL ? 1 : 0;
		}
		if (now >= MOST || this.field.ships.isEmpty()) {
			return;
		}
		PodSpace ship = this.field.ships.get(this.field.random.nextInt(this.field.ships.size()));
		if (Hollow.over(ship.shipPos())) {
			// (nobody is out in the Reef's dark to call)
			return;
		}
		for (int tries = 0; tries < 12; tries++) {
			double a = this.field.random.nextDouble() * Math.PI * 2.0, off = FROM + this.field.random.nextDouble() * (TO - FROM);
			Vec3 at = ship.shipPos().add(Math.cos(a) * off, (this.field.random.nextDouble() - 0.5) * 300.0, Math.sin(a) * off);
			if (!ship.clear(at.x, at.y, at.z, CLEAR) || at.distanceTo(FarShore.sun(at)) - FarShore.sunRadius(at) < PodSpace.SUN_DRINK * 1.3 - SpaceFlight.SUN_RADIUS) {
				continue;
			}
			SpaceBody signal = this.field.add(PodFlight.SIGNAL, at.x, at.y, at.z, 4.0);
			signal.life = LASTS;
			// (only one convoy at a time)
			What what = What.values()[this.field.random.nextInt(What.CRY.ordinal())];
			signal.ore = (what == What.CONVOY && !this.haulers.isEmpty() ? What.WRECK : what).ordinal();
			for (PodSpace each : this.field.ships) {
				Vec3 by = each.shipPos();
				space.playSound(null, by.x, by.y, by.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1.4F, 0.6F);
			}
			return;
		}
	}

	/** The cry for help from the world the Parthenon has: told to each ship out by our own sun once, and put out where it came from till somebody has been there. */
	private void cry(ServerLevel space) {
		Parthenon.Star star = Parthenon.at(space.getServer());
		Vec3 hull = Parthenon.centre(star);
		if (hull == null || !star.holds() || star.found()) {
			return;
		}
		if (this.cried != star.hold()) {
			this.cried = star.hold();
			this.told.clear();
		}
		boolean ours = false;
		for (PodSpace ship : this.field.ships) {
			Vec3 by = ship.shipPos();
			if (FarShore.over(by) || com.jaymospowers.power.zfighter.others.OtherSun.at(by) != null || com.jaymospowers.power.zfighter.galaxy.Galaxy.at(by).fresh()) {
				continue;
			}
			ours = true;
			if (this.told.add(ship)) {
				ship.notice(PodSpace.N_CRY, star.world() + 1);
				space.playSound(null, by.x, by.y, by.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1.6F, 0.5F);
			}
		}
		if (ours && this.field.bodies.stream().noneMatch(b -> b.kind == PodFlight.SIGNAL && b.ore == What.CRY.ordinal() && !b.done)) {
			Vec3 world = SpaceFlight.centre(star.world()), out = hull.subtract(world).normalize(), side = new Vec3(-out.z, 0.0, out.x).normalize();
			Vec3 at = hull.add(side.scale(star.radius() + CRY_OFF)).add(0.0, 60.0, 0.0);
			SpaceBody signal = this.field.add(PodFlight.SIGNAL, at.x, at.y, at.z, 4.0);
			signal.life = LASTS;
			signal.ore = What.CRY.ordinal();
		}
	}

	private Vec3 stray(double much) {
		return new Vec3(this.field.random.nextDouble() - 0.5, this.field.random.nextDouble() - 0.5, this.field.random.nextDouble() - 0.5).scale(much * 2.0);
	}

	/** Somebody has come near enough to see what it is. */
	private void show(ServerLevel space, What what, Vec3 at, PodSpace ship) {
		switch (what) {
			case WRECK, ADRIFT -> {
				SpaceBody wreck = this.field.add(PodFlight.WRECK, at.x, at.y, at.z, PodSpace.WRECK_R);
				wreck.look = what == What.ADRIFT ? LOOK_ADRIFT : LOOK_POD;
				wreck.maxHp = wreck.hp = 1.0;
				wreck.drift(stray(PodSpace.WRECK_DRIFT * 0.5));
				if (what == What.ADRIFT) {
					ship.notice(PodSpace.N_ADRIFT, 0);
				}
			}
			case CRY -> {
				// (whoever got a ship off, drifting: brought aboard as anyone adrift is)
				SpaceBody wreck = this.field.add(PodFlight.WRECK, at.x, at.y, at.z, PodSpace.WRECK_R);
				wreck.look = LOOK_ADRIFT;
				wreck.maxHp = wreck.hp = 1.0;
				wreck.drift(stray(PodSpace.WRECK_DRIFT * 0.5));
				Parthenon.found(space.getServer());
				ship.notice(PodSpace.N_CRY_FOUND, Parthenon.at(space.getServer()).world() + 1);
			}
			case CONVOY -> {
				Vec3 way = stray(1.0).multiply(1.0, 0.1, 1.0).normalize().scale(HAULER_SPEED), side = new Vec3(-way.z, 0.0, way.x).normalize();
				this.haulers.clear();
				this.robbers.clear();
				for (int i = 0; i < HAULERS; i++) {
					Vec3 spot = at.add(way.scale(-i * 34.0 / HAULER_SPEED)).add(side.scale((i % 2 * 2 - 1) * 12.0));
					SpaceBody hauler = this.field.add(PodFlight.HAULER, spot.x, spot.y, spot.z, HAULER_R);
					hauler.hp = hauler.maxHp = HAULER_HP;
					hauler.drift(way);
					this.haulers.add(hauler);
				}
				for (int i = 0; i < AT_THEM; i++) {
					SpaceBody raider = this.field.raider(at.add(stray(70.0)), i == 0);
					raider.haul = this.haulers.get(i % HAULERS);
					this.robbers.add(raider);
				}
				this.thanksIn = THANKS_AFTER;
				ship.notice(PodSpace.N_CONVOY, HAULERS);
			}
			case AMBUSH -> {
				for (int i = 0; i < WAITING; i++) {
					this.field.raider(at.add(stray(60.0)), i == 0);
				}
				ship.notice(PodSpace.N_AMBUSH, WAITING);
			}
		}
	}

	/** A raider's bolt that finds a hauler. */
	void struck(ServerLevel space, SpaceBody bolt) {
		for (SpaceBody hauler : this.haulers) {
			if (!hauler.done && hauler.pos().distanceTo(bolt.pos()) < hauler.r + 2.0) {
				bolt.done = true;
				hauler.hp -= 1.0;
				MagicFx.blast(space, bolt.pos(), 2.5F, PodSpace.BOLT_RGB);
				if (hauler.hp <= 0.0) {
					hauler.done = true;
					MagicFx.blast(space, hauler.pos(), (float) hauler.r * 1.6F, MagicFx.EMBER_COLOR);
					space.playSound(null, hauler.x, hauler.y, hauler.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.6F);
				}
				return;
			}
		}
	}

	/** A convoy under attack: a raider whose hauler is gone goes for the next; with the raiders beaten the haulers left pay; with the haulers gone the raiders go for you. */
	private void convoy(ServerLevel space) {
		if (this.haulers.isEmpty()) {
			return;
		}
		int left = 0, against = 0;
		SpaceBody alive = null;
		for (SpaceBody hauler : this.haulers) {
			if (!hauler.done && this.field.bodies.contains(hauler)) {
				left++;
				alive = hauler;
			}
		}
		for (SpaceBody robber : this.robbers) {
			if (!robber.done) {
				against++;
				if (robber.haul == null || robber.haul.done) {
					robber.haul = alive;
				}
			}
		}
		if (alive == null) {
			PodSpace ship = this.haulers.isEmpty() ? null : this.field.nearest(this.haulers.get(0).pos(), HAULER_FAR);
			if (ship != null) {
				ship.notice(PodSpace.N_CONVOY_LOST, 0);
			}
			this.haulers.clear();
			this.robbers.clear();
			return;
		}
		if (against == 0 && --this.thanksIn <= 0) {
			for (PodSpace ship : this.field.ships) {
				if (ship.shipPos().distanceTo(alive.pos()) < HAULER_FAR) {
					ship.thanked(left);
				}
			}
			this.haulers.clear();
			this.robbers.clear();
		}
	}
}
