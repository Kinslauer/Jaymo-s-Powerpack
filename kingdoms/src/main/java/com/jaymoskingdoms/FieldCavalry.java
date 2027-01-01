package com.jaymoskingdoms;

import com.jaymoskingdoms.FieldBattles.Battle;
import com.jaymoskingdoms.FieldBattles.Live;
import com.jaymoskingdoms.FieldBattles.Slot;
import com.jaymoskingdoms.FieldBattles.Unit;
import com.jaymoskingdoms.equestrian.Mounted;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's field-battle picks c1-c4, 2026-12-19) The horse in a field battle ({@link FieldBattles}). Each wing waits in
 * line; when the lines meet, the other side's horse go, or it has waited long enough, it charges: round the end of the
 * enemy's line (riders go round a set line, never into its face) in a wedge at its archers, else its horse, its
 * commander or its flank, building the same charge a player's horse builds at the gallop ({@link Mounted}) and riding
 * down whoever is in the way, the spearmen among them couching their lances ({@code SpearForms.charge}); it rides on
 * through, wheels round back to its place, re-forms, and goes again. A rider unhorsed fights on foot in the line.
 * <p>
 * Spearmen set their spears when horse come at their block: they stand braced, and a horse that runs onto a set spear is
 * hurt and stopped dead, its charge gone. The archers' stakes break a charge too (a horse can't get between them).
 * <p>
 * Horses can be hurt and killed. One whose rider falls bolts from the fight and runs loose, still in its realm's tack
 * and colours, for anyone to catch (or its realm's own riders, when it's near their seat).
 */
final class FieldCavalry {
	/** A rider's part: waiting in line, charging, riding on through, wheeling back to re-form. */
	static final int FORM = 0, CHARGE = 1, THROUGH = 2, WHEEL = 3;
	/** The pace of a charge, and of wheeling back (navigation speed). */
	static final double CHARGE_SPEED = 1.8, WHEEL_SPEED = 1.3;
	/** Round the enemy's line: this far beyond its end; at the mark this near, they ride on this far through; back in place this near. */
	static final double ROUND = 8.0, AT_MARK = 5.0, RIDE_THROUGH = 16.0, IN_PLACE = 6.0;
	/** A charge goes on at most this long, and a wing waits this long re-formed before it goes again (ticks). */
	static final long CHARGE_MOST = 400L, REFORM = 200L;
	/** Spearmen set their spears when enemy horse charging are this near their block, and stay set this long after (ticks). */
	static final double SET_RANGE = 22.0;
	static final long SET_FOR = 60L;
	/** A horse that runs onto a set spear takes this, and stops. */
	static final float SPEAR_HURT = 8.0F;
	/** The charge meter, looked at this often (ticks): built over {@link Mounted#CHARGE_SECONDS} at the gallop (half at a canter). */
	static final int STEP = 2;
	static final double GALLOP = 0.28, CANTER = 0.16;
	/** A loose horse bolts this far from where its rider fell. */
	static final double BOLT = 28.0;
	/** Tag on a battle's horses (not lent: a loose one stays in the world, its realm's). */
	static final String HORSE_TAG = "jaymoskingdoms.field_horse";

	private FieldCavalry() {
	}

	/** {@code w} up on a horse of {@code f}'s for the field ({@code breed} null: the breed for him), kept by the world if he falls. */
	static void mount(ServerLevel level, Worker w, Faction f, com.jaymoskingdoms.equestrian.@Nullable Breed breed) {
		AbstractHorse horse = breed == null ? Cavalry.mount(level, w, f, false) : Cavalry.mount(level, w, f, false, breed);
		if (horse != null) {
			horse.addTag(HORSE_TAG);
		}
	}

	/** {@code rider} leaves the world: his battle horse with him, if he's still on it. */
	static void dismiss(Entity rider) {
		AbstractHorse horse = Cavalry.horse(rider);
		if (horse != null && horse.entityTags().contains(HORSE_TAG)) {
			horse.ejectPassengers();
			horse.discard();
		}
	}

	// ---- the wings ---------------------------------------------------------------------------------------------------

	/**
	 * Each host's horse: riders unhorsed go into the foot; a wing waiting goes when its time comes; charging riders steered
	 * round the end of the line to their mark, on through, and back; a host whose flank they reach is flanked; spearmen
	 * set against them.
	 */
	static void wings(ServerLevel level, Battle b, Live live, long now) {
		for (Unit u : live.units) {
			if (u.kind != FieldBattles.RIDER || u.fallen || u.leaving || !(level.getEntity(u.id) instanceof PathfinderMob rider)) {
				continue;
			}
			AbstractHorse horse = u.horse == null ? null : level.getEntity(u.horse) instanceof AbstractHorse h ? h : null;
			if (!rider.isPassenger()) {
				// (Andy's c2) unhorsed: he fights on foot with the line; (c4) his horse bolts
				if (horse != null && horse.isAlive()) {
					bolt(level, horse, rider.position());
				}
				u.kind = FieldBattles.FOOT;
				u.slot = FieldBattles.thinnest(live, u.host);
				u.ride = FORM;
				u.charging = false;
				continue;
			}
			if (u.horse == null && rider.getVehicle() != null) {
				u.horse = rider.getVehicle().getUUID();
			}
		}
		for (int h = 0; h < 2; h++) {
			// ((Andy's p3) a host a player leads: its horse go when ordered, and not before)
			// ((Andy's o6) and never into a horde of the dead)
			boolean ready = live.stage >= FieldBattles.VOLLEYS && live.stage < FieldBattles.ROUT && !b.host(1 - h).has(FieldBattles.H_DEAD) && FieldHeralds.horseGo(live, h,
				live.closed[h] || live.charged[1 - h] || now - live.began >= FieldBattles.HORSE_WAIT && live.stage >= FieldBattles.ADVANCE);
			if (ready && now >= live.nextCharge[h]) {
				charge(level, b, live, h, now);
			}
			steer(level, b, live, h, now);
		}
		flanks(level, b, live);
		set(level, b, live, now);
	}

	/** Host {@code h}'s riders waiting in line go, together: a horn, and they're off. */
	private static void charge(ServerLevel level, Battle b, Live live, int h, long now) {
		boolean any = false;
		for (Unit u : live.units) {
			if (u.host == h && u.kind == FieldBattles.RIDER && !u.fallen && !u.leaving && u.ride == FORM) {
				u.ride = CHARGE;
				u.rideAt = now;
				u.charging = true;
				any = true;
			}
		}
		if (any) {
			live.charged[h] = true;
			live.nextCharge[h] = Long.MAX_VALUE;
			FieldBattles.horn(level, live.front[h], 0.6F);
		}
	}

	/** The charging riders of host {@code h} steered: round the enemy's line, at their mark in a wedge, on through, back. */
	private static void steer(ServerLevel level, Battle b, Live live, int h, long now) {
		float yaw = b.facing(h);
		Vec3 ahead = net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		Vec3 mark = mark(level, live, 1 - h);
		double enemyHalf = FieldBattles.halfWidth(live, 1 - h);
		boolean riding = false;
		for (int side = -1; side <= 1; side += 2) {
			List<PathfinderMob> group = new ArrayList<>();
			List<Unit> units = new ArrayList<>();
			for (Unit u : live.units) {
				if (u.host == h && u.kind == FieldBattles.RIDER && !u.fallen && !u.leaving && u.ride != FORM
					&& Math.signum(live.slots.get(u.slot).right()) == side && level.getEntity(u.id) instanceof PathfinderMob rider) {
					group.add(rider);
					units.add(u);
				}
			}
			if (group.isEmpty()) {
				continue;
			}
			riding = true;
			Vec3 middle = Vec3.ZERO;
			for (PathfinderMob m : group) {
				middle = middle.add(m.position());
			}
			middle = middle.scale(1.0 / group.size());
			// round the end of the enemy's line on this wing's side, then at the mark
			Vec3 enemyFront = live.front[1 - h];
			Vec3 round = enemyFront.add(right.scale(side * (enemyHalf + ROUND)));
			boolean past = middle.subtract(enemyFront).dot(ahead) > -2.0;
			for (int i = 0; i < group.size(); i++) {
				Unit u = units.get(i);
				PathfinderMob rider = group.get(i);
				Vec3 goal;
				switch (u.ride) {
					case CHARGE -> {
						Vec3 at = mark == null ? enemyFront : mark;
						goal = past ? at : round;
						if (past && rider.position().distanceToSqr(at) < AT_MARK * AT_MARK || now - u.rideAt > CHARGE_MOST) {
							u.ride = THROUGH;
							u.rideAt = now;
							u.through = rider.position().add(Vec3.directionFromRotation(0.0F, rider.getYRot()).scale(RIDE_THROUGH));
						}
					}
					case THROUGH -> {
						goal = u.through != null ? u.through : rider.position();
						if (u.through == null || rider.position().distanceToSqr(u.through) < AT_MARK * AT_MARK || now - u.rideAt > CHARGE_MOST / 2) {
							u.ride = WHEEL;
							u.rideAt = now;
						}
					}
					default -> {
						// wheeling back round the same end of the line to its place
						Slot slot = live.slots.get(u.slot);
						goal = FieldBattles.anchor(b, live, slot);
						boolean behind = rider.position().subtract(enemyFront).dot(ahead) > 0.0;
						if (behind) {
							goal = round;
						}
						if (rider.position().distanceToSqr(FieldBattles.anchor(b, live, slot)) < IN_PLACE * IN_PLACE || now - u.rideAt > CHARGE_MOST) {
							u.ride = FORM;
							u.charging = false;
							u.charge = 0.0F;
							live.nextCharge[h] = Math.min(live.nextCharge[h], now + REFORM);
						}
					}
				}
				// a wedge on the way: the first ahead, the rest fanned out behind him
				Vec3 dir = goal.subtract(rider.position());
				Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
				double back = i == 0 ? 0.0 : 1.5 * ((i + 1) / 2);
				double aside = i == 0 ? 0.0 : (i % 2 == 0 ? 1.0 : -1.0) * 1.5 * ((i + 1) / 2);
				Vec3 to = goal;
				if (flat.lengthSqr() > 1.0E-4) {
					Vec3 f = flat.normalize(), r = new Vec3(-f.z, 0.0, f.x);
					to = goal.subtract(f.scale(back)).add(r.scale(aside));
				}
				BlockPos ground = com.jaymoskingdoms.Loaded.made(level, BlockPos.containing(to))
					? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to)) : BlockPos.containing(to);
				if (rider.getNavigation().isDone() || (now + i) % 20 < FieldBattles.TICK) {
					rider.getNavigation().moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, u.ride == WHEEL ? WHEEL_SPEED : CHARGE_SPEED);
				}
				// (the spearmen among them couch their lances at whoever is nearest: SpearForms.charge, from Cavalry)
				if (u.ride == CHARGE || u.ride == THROUGH) {
					LivingEntity near = nearest(level, live, rider, 1 - h, 8.0);
					if (near != null) {
						Comrades.aim(rider, near);
					}
				}
			}
		}
		if (!riding && live.charged[h] && live.nextCharge[h] == Long.MAX_VALUE) {
			live.nextCharge[h] = now + REFORM;
		}
	}

	/** Where host {@code host}'s horse go for: its archers, else its horse, else its commander, else its foot. */
	private static @Nullable Vec3 mark(ServerLevel level, Live live, int host) {
		for (int kind : new int[] {FieldBattles.ARCHER, FieldBattles.RIDER, FieldBattles.COMMANDER, FieldBattles.FOOT}) {
			Vec3 sum = Vec3.ZERO;
			int n = 0;
			for (Unit u : live.units) {
				if (u.host == host && u.kind == kind && !u.fallen && !u.leaving && level.getEntity(u.id) instanceof LivingEntity e) {
					sum = sum.add(e.position());
					n++;
				}
			}
			if (n > 0) {
				return sum.scale(1.0 / n);
			}
		}
		return null;
	}

	private static @Nullable LivingEntity nearest(ServerLevel level, Live live, LivingEntity from, int host, double within) {
		LivingEntity best = null;
		double bestD = within * within;
		for (Unit u : live.units) {
			if (u.host == host && !u.fallen && !u.leaving && level.getEntity(u.id) instanceof LivingEntity e && !Downed.isDowned(e)) {
				double d = e.distanceToSqr(from);
				if (d < bestD) {
					bestD = d;
					best = e;
				}
			}
		}
		return best;
	}

	/** (Andy's f5) A host whose archers or foot the other side's charging horse reach is flanked. */
	private static void flanks(ServerLevel level, Battle b, Live live) {
		for (int h = 0; h < 2; h++) {
			if (b.host(h).has(FieldBattles.H_FLANKED)) {
				continue;
			}
			search:
			for (Unit u : live.units) {
				if (u.host != 1 - h || u.ride != CHARGE && u.ride != THROUGH || u.fallen || !(level.getEntity(u.id) instanceof LivingEntity rider)) {
					continue;
				}
				for (Unit o : live.units) {
					if (o.host == h && !o.fallen && (o.kind == FieldBattles.ARCHER || o.kind == FieldBattles.FOOT) && level.getEntity(o.id) instanceof LivingEntity e
						&& e.distanceToSqr(rider) < FieldBattles.FLANK_NEAR * FieldBattles.FLANK_NEAR) {
						b.host(h).set(FieldBattles.H_FLANKED);
						break search;
					}
				}
			}
		}
	}

	/** (Andy's c3) Spearmen whose block enemy horse are charging at set their spears, and stay set a little after. */
	private static void set(ServerLevel level, Battle b, Live live, long now) {
		for (Unit u : live.units) {
			if (u.ride != CHARGE || u.fallen || u.leaving || !(level.getEntity(u.id) instanceof LivingEntity rider)) {
				continue;
			}
			for (int s = 0; s < live.slots.size(); s++) {
				Slot slot = live.slots.get(s);
				if (slot.host() == u.host || slot.kind() != FieldBattles.FOOT && slot.kind() != FieldBattles.RESERVE) {
					continue;
				}
				if (rider.position().distanceToSqr(FieldBattles.anchor(b, live, slot)) < SET_RANGE * SET_RANGE) {
					live.setUntil.put(s, now + SET_FOR);
				}
			}
		}
	}

	/** Whether {@code u}'s block has its spears set now. */
	static boolean setNow(Live live, Unit u, long now) {
		Long until = live.setUntil.get(u.slot);
		return until != null && until > now;
	}

	// ---- the charge ------------------------------------------------------------------------------------------------------

	/**
	 * (Andy's c2) Every {@link #STEP} ticks: each charging rider's horse builds its charge at the gallop and, once it's past
	 * {@link Mounted#CHARGE_READY}, runs down the other side's men just ahead of it, as a player's horse does; a set spear
	 * it runs onto hurts it and stops it dead.
	 */
	static void runDown(ServerLevel level, Live live, long now) {
		for (Unit u : live.units) {
			if (u.kind != FieldBattles.RIDER || u.fallen || u.leaving || u.ride != CHARGE && u.ride != THROUGH
				|| !(level.getEntity(u.id) instanceof PathfinderMob rider) || !(rider.getVehicle() instanceof AbstractHorse horse)) {
				continue;
			}
			double speed = horse.getDeltaMovement().horizontalDistance();
			float seconds = STEP / 20.0F;
			if (speed > CANTER) {
				u.charge += (speed > GALLOP ? 1.0F : 0.5F) * seconds / Mounted.CHARGE_SECONDS;
			} else {
				u.charge -= Mounted.CHARGE_DRAIN * seconds;
			}
			u.charge = Mth.clamp(u.charge, 0.0F, 1.0F);
			if (u.charge < Mounted.CHARGE_READY) {
				continue;
			}
			Vec3 ahead = Vec3.directionFromRotation(0.0F, horse.getYRot());
			AABB box = horse.getBoundingBox().move(ahead.scale(horse.getBbWidth() * 0.7)).inflate(0.4, 0.0, 0.4);
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, t -> t.isAlive() && t != horse && t != rider && !Downed.isDowned(t))) {
				Unit o = FieldBattles.unitOf(live, target.getUUID());
				if (o == null || o.host == u.host || o.fallen || u.charge < Mounted.CHARGE_READY) {
					continue;
				}
				if (o.kind == FieldBattles.FOOT && setNow(live, o, now) && target instanceof Mob m && m.getMainHandItem().is(com.jaymoskingdoms.forms.Forms.SPEARS)) {
					// onto a set spear: the horse is hurt and stopped dead, its charge spent
					horse.hurtServer(level, level.damageSources().mobAttack(m), SPEAR_HURT);
					horse.setDeltaMovement(Vec3.ZERO);
					horse.needsSync = true;
					rider.getNavigation().stop();
					u.charge = 0.0F;
					u.ride = WHEEL;
					u.rideAt = now;
					level.playSound(null, horse.blockPosition(), SoundEvents.HORSE_HURT, SoundSource.NEUTRAL, 1.2F, 0.8F);
					m.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					break;
				}
				if (u.hitAt.getOrDefault(target.getUUID(), 0L) > now) {
					continue;
				}
				u.hitAt.put(target.getUUID(), now + 20L);
				double top = Math.max(0.05, horse.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
				float damage = Mounted.CHARGE_HIT * u.charge * (float)Mth.clamp(speed / top, 0.4, 1.3) * (1.0F + Mounted.BARDING_HIT * horse.getArmorValue());
				DamageSource source = level.damageSources().mobAttack(horse);
				target.hurtServer(level, source, damage);
				target.knockback(1.2 * u.charge, -ahead.x, -ahead.z, source, damage);
				target.push(0.0, 0.3, 0.0);
				u.charge -= Mounted.CHARGE_COST;
				level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 1.0F, 0.8F);
				level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
			}
		}
	}

	// ---- loose horses ----------------------------------------------------------------------------------------------------

	/** (Andy's c4) A horse whose rider fell bolts from the fight, loose, still in its realm's tack. */
	static void bolt(ServerLevel level, AbstractHorse horse, Vec3 from) {
		Vec3 away = horse.position().subtract(from);
		Vec3 dir = new Vec3(away.x, 0.0, away.z);
		if (dir.lengthSqr() < 1.0E-4) {
			dir = Vec3.directionFromRotation(0.0F, horse.getYRot());
		}
		Vec3 to = horse.position().add(dir.normalize().scale(BOLT));
		horse.getNavigation().moveTo(to.x, to.y, to.z, 2.0);
		level.playSound(null, horse.blockPosition(), SoundEvents.HORSE_ANGRY, SoundSource.NEUTRAL, 1.0F, 1.0F);
	}

	/** Every loose horse of a battle's whose rider is gone, from the units' last-known horses. */
	static void looseHorses(ServerLevel level, Live live) {
		for (Unit u : live.units) {
			if (u.horse == null || u.bolted) {
				continue;
			}
			Entity e = level.getEntity(u.id);
			if (level.getEntity(u.horse) instanceof AbstractHorse horse && horse.isAlive() && !horse.isVehicle()
				&& (e == null || !e.isAlive() || e.getVehicle() != horse)) {
				u.bolted = true;
				bolt(level, horse, e != null ? e.position() : horse.position());
			}
		}
	}

	static @Nullable UUID horseOf(Entity rider) {
		return rider.getVehicle() == null ? null : rider.getVehicle().getUUID();
	}
}
