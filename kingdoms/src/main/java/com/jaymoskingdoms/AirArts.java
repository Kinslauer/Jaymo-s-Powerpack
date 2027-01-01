package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Air's four arts ({@link ElementArts}, RPG classes patch 7, E15 to E18):
 * <ul>
 * <li><b>Updraft</b> (E15): a column of wind where you look throws up everything in it and holds it aloft a moment (foes are
 * struck; friends, and the caster standing in it, ride it up). It feeds the air Sorcerer's combo: an air blade lifts on every
 * {@link Spellcraft#AIR_EVERY}th blow ({@link Spellcraft#AIR_LIFT}), and after an updraft the very next imbued blow lifts
 * ({@link Spellcraft#primeAir}), so a foe thrown up is kept up.</li>
 * <li><b>Twister and windfield</b> (E16): a small twister runs out ahead, pulling in, lifting and buffeting the foes it passes;
 * where it dies down it leaves a windfield a while: foes in it are slowed, shots flying into it are blown aside, friends in it
 * move quicker.</li>
 * <li><b>Cyclone</b> (E17, held): a small tornado of the caster's own that follows where they look while they hold it, pulling
 * foes in, whirling up those at its heart and flinging them out. It is the caster's, not the weather's: nothing of the storm
 * tornadoes ({@code disasters/Tornadoes}) knows of it, it breaks no blocks and it ends with the spell.</li>
 * <li><b>Air Blades</b> (E18): three blades of air in a fan that cut the first foe each meets and burst there, stunning whoever
 * is close; a blade that meets nothing bursts at the end of its flight.</li>
 * <li><b>Guiding Winds</b> (held, from GlitchyTurtle's Avatar Addon, GPL-3.0; Andy's pick 2026-12-09): for
 * {@link #GUIDING_TICKS} the wind bends the caster's shots (arrows, thrown weapons) gently toward what they aim near. The
 * steering is Jaymo's Powers' ({@code WindGuidance}); this says whose shots it bends ({@link #GUIDED_SHARE}), and the
 * Ranger's Guiding Winds perk ({@link #RANGER_GUIDANCE}) does the same for good.</li>
 * </ul>
 */
public final class AirArts {
	static final int COLOUR = ElementArts.AIR;

	/** Updraft: how far it is set, its width and height, the lift (at most), the blow, and how long the lifted float (ticks). */
	static final double UPDRAFT_REACH = 16.0, UPDRAFT_RADIUS = 2.5, UPDRAFT_HEIGHT = 5.0, UPDRAFT_LIFT = 0.9, UPDRAFT_LIFT_MOST = 1.2;
	static final float UPDRAFT_DAMAGE = 2.0F;
	static final int UPDRAFT_FLOAT = 50;

	/** Twister: its pace (blocks a tick) and run (ticks), its reach, its pull and lift, its blow and how often a foe takes it (ticks). */
	static final double TWISTER_SPEED = 0.3, TWISTER_RADIUS = 1.8, TWISTER_PULL = 0.15, TWISTER_LIFT = 0.35;
	static final int TWISTER_TICKS = 40, TWISTER_EVERY = 10;
	static final float TWISTER_DAMAGE = 2.0F;
	/** Windfield: how wide, how long at power 1 (ticks), the slow on foes and the haste on friends (ticks each refresh), how hard shots are turned. */
	static final double FIELD_RADIUS = 4.0, FIELD_TURN = 0.5;
	static final int FIELD_TICKS = 20 * 8, FIELD_EFFECT = 30;

	/** Cyclone: how long it is held, how far it may be steered, its pace, its pull reach and pull, its heart, the whirl, the fling, the blow. */
	static final int CYCLONE_TICKS = 20 * 10, CYCLONE_EVERY = 10;
	static final double CYCLONE_REACH = 20.0, CYCLONE_SPEED = 0.2, CYCLONE_PULL_RADIUS = 5.0, CYCLONE_PULL = 0.12, CYCLONE_CORE = 1.6,
		CYCLONE_WHIRL = 0.45, CYCLONE_FLING = 0.9, CYCLONE_HEIGHT = 3.5;
	static final float CYCLONE_DAMAGE = 1.5F;

	/** Air Blades: how many, the angle between them, their speed and flight, the cut, the burst's reach and its stun (ticks). */
	static final int BLADES = 3, BLADE_FLIGHT = 12, BLADE_STUN = 30;
	static final double BLADE_SPREAD = 0.2, BLADE_SPEED = 1.4, BURST_RADIUS = 1.8, BURST_PUSH = 0.5;
	static final float BLADE_DAMAGE = 4.0F;

	/** Guiding Winds: how long it is held (ticks). */
	static final int GUIDING_TICKS = 20 * 20;
	/** The Ranger perk that guides every shot (a node on the Ranger's tree). */
	public static final String RANGER_GUIDANCE = "ranger_guiding_winds";
	/** Where Jaymo's Powers asks whose shots the wind bends: a {@code Predicate<ServerPlayer>}. */
	static final String GUIDED_SHARE = "jaymos:guided_shooter";

	private static final class Twister {
		final ServerLevel level;
		final UUID caster;
		Vec3 at;
		final Vec3 way;
		final long start;
		final float power;
		final Map<UUID, Long> struck = new HashMap<>();

		Twister(ServerLevel level, UUID caster, Vec3 at, Vec3 way, long start, float power) {
			this.level = level;
			this.caster = caster;
			this.at = at;
			this.way = way;
			this.start = start;
			this.power = power;
		}
	}

	private record Field(ServerLevel level, UUID caster, Vec3 at, long until) {
	}

	private static final class Cyclone {
		final ServerLevel level;
		Vec3 at;
		final long until;
		final float power;

		Cyclone(ServerLevel level, Vec3 at, long until, float power) {
			this.level = level;
			this.at = at;
			this.until = until;
			this.power = power;
		}
	}

	private static final List<Twister> TWISTERS = new ArrayList<>();
	private static final List<Field> FIELDS = new ArrayList<>();
	private static final Map<UUID, Cyclone> CYCLONES = new HashMap<>();
	/** Casters holding Guiding Winds, and the game time it ends. */
	private static final Map<UUID, Long> GUIDING = new HashMap<>();

	private AirArts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AirArts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(GUIDED_SHARE,
			(java.util.function.Predicate<ServerPlayer>) AirArts::guided);
	}

	/** Whether the wind bends {@code shooter}'s shots: a Ranger with the perk, or someone holding Guiding Winds. */
	static boolean guided(ServerPlayer shooter) {
		if (ClassTrees.has(shooter, RANGER_GUIDANCE) > 0) {
			return true;
		}
		Long until = GUIDING.get(shooter.getUUID());
		return until != null && shooter.level().getGameTime() < until && ElementArts.GUIDING_WINDS.equals(Concentration.holding(shooter));
	}

	static void clear() {
		TWISTERS.clear();
		FIELDS.clear();
		CYCLONES.clear();
		GUIDING.clear();
	}

	static boolean ours(String spell) {
		return switch (spell) {
			case ElementArts.UPDRAFT, ElementArts.TWISTER, ElementArts.CYCLONE, ElementArts.AIR_BLADES, ElementArts.GUIDING_WINDS -> true;
			default -> false;
		};
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case ElementArts.UPDRAFT -> updraft(level, caster, power);
			case ElementArts.TWISTER -> twister(level, caster, power);
			case ElementArts.CYCLONE -> cyclone(level, caster, power);
			case ElementArts.AIR_BLADES -> blades(level, caster, power);
			case ElementArts.GUIDING_WINDS -> guiding(level, caster, power);
			default -> false;
		};
	}

	/** The wind's swirl at {@code at}: a few motes turning about it. */
	private static void swirl(ServerLevel level, Vec3 at, double radius, double height, long now) {
		for (int i = 0; i < 4; i++) {
			double a = now * 0.5 + i * Math.PI * 0.5, h = (i + (now % 4) * 0.25) / 4.0 * height;
			double r = radius * (0.4 + 0.6 * h / Math.max(0.1, height));
			level.sendParticles(Fx.mote(COLOUR, 0.8F), at.x + Math.cos(a) * r, at.y + h, at.z + Math.sin(a) * r, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	// ---- updraft -------------------------------------------------------------------------------------------------------------

	private static boolean updraft(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, UPDRAFT_REACH);
		double lift = Math.min(UPDRAFT_LIFT_MOST, UPDRAFT_LIFT * power);
		AABB column = new AABB(at.x - UPDRAFT_RADIUS, at.y - 1.0, at.z - UPDRAFT_RADIUS, at.x + UPDRAFT_RADIUS, at.y + UPDRAFT_HEIGHT, at.z + UPDRAFT_RADIUS);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, column, LivingEntity::isAlive)) {
			boolean foe = ElementArts.foe(caster, e);
			if (!foe && !ElementArts.friend(caster, e)) {
				continue;
			}
			e.setDeltaMovement(e.getDeltaMovement().x * 0.3, lift, e.getDeltaMovement().z * 0.3);
			e.syncVelocity = true;
			e.fallDistance = 0.0;
			e.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, UPDRAFT_FLOAT, 0, false, false, true), caster);
			if (foe) {
				e.damageCooldownTime = 0;
				ElementArts.harm(level, caster, e, UPDRAFT_DAMAGE * power);
			}
		}
		if (caster instanceof ServerPlayer sp) {
			// the next imbued blow lifts at once: the combo goes on in the air
			Spellcraft.primeAir(sp.getUUID());
		}
		Fx.spectacle("D1", level, at.add(0.0, 0.2, 0.0), "nextsoft01/magictornade", 0.4F, COLOUR, 20, Fx.RING, Vec3.ZERO, (float) UPDRAFT_RADIUS);
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) UPDRAFT_RADIUS, COLOUR);
		for (int i = 0; i < 12; i++) {
			level.sendParticles(Fx.mote(COLOUR, 0.9F), at.x, at.y + i * 0.4, at.z, 2, UPDRAFT_RADIUS * 0.3, 0.1, UPDRAFT_RADIUS * 0.3, 0.05);
		}
		level.sendParticles(ParticleTypes.GUST, at.x, at.y + 0.5, at.z, 3, 0.6, 0.3, 0.6, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	// ---- twister and windfield -----------------------------------------------------------------------------------------------

	private static boolean twister(ServerLevel level, Player caster, float power) {
		Vec3 look = caster.getLookAngle();
		Vec3 way = new Vec3(look.x, 0.0, look.z);
		way = way.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, caster.getYRot()) : way.normalize();
		TWISTERS.add(new Twister(level, caster.getUUID(), caster.position().add(way.scale(1.5)), way, level.getGameTime(), power));
		// (Avatar Addon air look) the air kicked out from under the twister as it sets off
		Fx.ring(level, caster.position().add(way.scale(1.5)).add(0.0, 0.05, 0.0), 1.4F, COLOUR);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.7F);
		return true;
	}

	/** One tick of a twister: false once it has died down (and left its windfield). */
	private static boolean spin(Twister t, Player caster, long now) {
		long age = now - t.start;
		if (age >= TWISTER_TICKS) {
			long lasts = Math.round(FIELD_TICKS * Math.max(0.5F, t.power));
			FIELDS.add(new Field(t.level, t.caster, t.at, now + lasts));
			Fx.sigil(t.level, t.at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR, (int) lasts);
			t.level.playSound(null, t.at.x, t.at.y, t.at.z, SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 1.0F, 0.8F);
			return false;
		}
		Vec3 next = t.at.add(t.way.scale(TWISTER_SPEED));
		Vec3 ground = SorceryPicks.landing(t.level, caster, next.x, next.y, next.z, 1);
		t.at = ground != null ? new Vec3(next.x, ground.y, next.z) : next;
		swirl(t.level, t.at, TWISTER_RADIUS, 2.5, now);
		if (age % 10 == 0) {
			Fx.spectacle("D1", t.level, t.at, "nextsoft01/magictornade", 0.35F, COLOUR, 12, Fx.BLAST, Vec3.ZERO, 0.8F);
		}
		AABB box = new AABB(t.at, t.at).inflate(TWISTER_RADIUS + 1.0, 2.5, TWISTER_RADIUS + 1.0);
		for (LivingEntity e : t.level.getEntitiesOfClass(LivingEntity.class, box, e -> ElementArts.foe(caster, e))) {
			Vec3 in = t.at.subtract(e.position()).multiply(1.0, 0.0, 1.0);
			if (in.length() > TWISTER_RADIUS + 1.0) {
				continue;
			}
			Vec3 pull = in.lengthSqr() < 1.0E-4 ? Vec3.ZERO : in.normalize().scale(TWISTER_PULL);
			e.setDeltaMovement(e.getDeltaMovement().add(pull.x + t.way.x * 0.1, in.length() < TWISTER_RADIUS ? TWISTER_LIFT * 0.3 : 0.0, pull.z + t.way.z * 0.1));
			e.syncVelocity = true;
			Long last = t.struck.get(e.getUUID());
			if (in.length() < TWISTER_RADIUS && (last == null || now - last >= TWISTER_EVERY)) {
				t.struck.put(e.getUUID(), now);
				e.damageCooldownTime = 0;
				ElementArts.harm(t.level, caster, e, TWISTER_DAMAGE * t.power);
				e.setDeltaMovement(e.getDeltaMovement().add(0.0, TWISTER_LIFT, 0.0));
			}
		}
		return true;
	}

	/** One tick of a windfield: false once it has blown out. */
	private static boolean blow(Field f, Player caster, long now) {
		if (now >= f.until()) {
			return false;
		}
		ServerLevel level = f.level();
		swirl(level, f.at(), FIELD_RADIUS, 0.6, now);
		AABB box = new AABB(f.at(), f.at()).inflate(FIELD_RADIUS + 1.0, 3.0, FIELD_RADIUS + 1.0);
		for (Projectile shot : level.getEntitiesOfClass(Projectile.class, box, p -> !(p instanceof FishingHook) && p.isAlive())) {
			Entity owner = shot.getOwner();
			if (owner == caster || owner instanceof LivingEntity l && ElementArts.friend(caster, l) || shot.entityTags().contains("jaymoskingdoms_windfield")) {
				continue;
			}
			if (shot.position().subtract(f.at()).multiply(1.0, 0.0, 1.0).length() > FIELD_RADIUS) {
				continue;
			}
			// blown aside, once
			Vec3 v = shot.getDeltaMovement();
			Vec3 side = new Vec3(-v.z, 0.0, v.x).normalize().scale(v.length() * FIELD_TURN * (level.getRandom().nextBoolean() ? 1 : -1));
			shot.setDeltaMovement(v.scale(0.5).add(side));
			shot.syncVelocity = true;
			shot.addTag("jaymoskingdoms_windfield");
			level.sendParticles(ParticleTypes.GUST, shot.getX(), shot.getY(), shot.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (now % 10 != 0) {
			return true;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
			if (e.position().subtract(f.at()).multiply(1.0, 0.0, 1.0).length() > FIELD_RADIUS) {
				continue;
			}
			if (ElementArts.foe(caster, e)) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FIELD_EFFECT, 1), caster);
			} else if (ElementArts.friend(caster, e)) {
				e.addEffect(new MobEffectInstance(MobEffects.SPEED, FIELD_EFFECT, 0, false, false, true), caster);
			}
		}
		if (now % 20 == 0) {
			Fx.ring(level, f.at().add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR);
		}
		return true;
	}

	// ---- cyclone -------------------------------------------------------------------------------------------------------------

	private static boolean cyclone(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, CYCLONE_REACH);
		UUID id = caster.getUUID();
		int lasts = Math.round(CYCLONE_TICKS * Math.max(0.5F, power));
		Cyclone c = new Cyclone(level, at, level.getGameTime() + lasts, power);
		CYCLONES.put(id, c);
		Concentration.hold(caster, ElementArts.CYCLONE, lasts, () -> {
			if (CYCLONES.get(id) == c) {
				CYCLONES.remove(id);
			}
		});
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) CYCLONE_PULL_RADIUS, COLOUR);
		Fx.tornado(level, at, (float) CYCLONE_CORE * 1.1F, (float) CYCLONE_HEIGHT * 1.4F, COLOUR, lasts);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.2F, 0.5F);
		return true;
	}

	/** One tick of a cyclone: false once it is let go. */
	private static boolean whirl(Cyclone c, Player caster, long now) {
		if (now >= c.until) {
			return false;
		}
		ServerLevel level = c.level;
		// it follows where its caster looks
		Vec3 aim = NewSpells.aim(level, caster, CYCLONE_REACH);
		Vec3 toward = aim.subtract(c.at);
		if (toward.length() > 0.3) {
			Vec3 step = toward.normalize().scale(CYCLONE_SPEED);
			Vec3 next = c.at.add(step);
			Vec3 ground = SorceryPicks.landing(level, caster, next.x, next.y, next.z, 2);
			c.at = ground != null ? new Vec3(next.x, ground.y, next.z) : new Vec3(next.x, c.at.y, next.z);
		}
		swirl(level, c.at, CYCLONE_CORE, CYCLONE_HEIGHT, now);
		swirl(level, c.at, CYCLONE_CORE * 0.6, CYCLONE_HEIGHT * 0.5, now + 2);
		if (now % 20 == 0) {
			Fx.spectacle("D1", level, c.at, "nextsoft01/magictornade", 0.6F, COLOUR, 22, Fx.BLAST, Vec3.ZERO, 1.2F);
			level.playSound(null, c.at.x, c.at.y, c.at.z, SoundEvents.BREEZE_IDLE_AIR, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
		level.sendParticles(ParticleTypes.CLOUD, c.at.x, c.at.y + 0.2, c.at.z, 2, 0.6, 0.1, 0.6, 0.02);
		AABB box = new AABB(c.at, c.at).inflate(CYCLONE_PULL_RADIUS, CYCLONE_HEIGHT, CYCLONE_PULL_RADIUS);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> ElementArts.foe(caster, e))) {
			Vec3 in = c.at.subtract(e.position()).multiply(1.0, 0.0, 1.0);
			double far = in.length();
			if (far > CYCLONE_PULL_RADIUS) {
				continue;
			}
			if (far > CYCLONE_CORE) {
				Vec3 pull = in.normalize().scale(CYCLONE_PULL);
				e.setDeltaMovement(e.getDeltaMovement().add(pull.x, 0.0, pull.z));
			} else if (e.getY() < c.at.y + CYCLONE_HEIGHT) {
				// whirled up round the heart
				Vec3 round = new Vec3(-in.z, 0.0, in.x);
				round = round.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : round.normalize();
				e.setDeltaMovement(round.x * CYCLONE_WHIRL, CYCLONE_WHIRL, round.z * CYCLONE_WHIRL);
				e.fallDistance = 0.0;
			} else {
				// and flung out from the top
				Vec3 out = in.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : in.normalize().scale(-1.0);
				e.setDeltaMovement(out.x * CYCLONE_FLING, 0.3, out.z * CYCLONE_FLING);
			}
			e.syncVelocity = true;
			if (far <= CYCLONE_CORE + 1.0 && now % CYCLONE_EVERY == 0) {
				e.damageCooldownTime = 0;
				ElementArts.harm(level, caster, e, CYCLONE_DAMAGE * c.power);
			}
		}
		return true;
	}

	// ---- air blades ----------------------------------------------------------------------------------------------------------

	private static boolean blades(ServerLevel level, Player caster, float power) {
		Vec3 from = caster.getEyePosition().add(caster.getLookAngle().scale(0.8)).add(0.0, -0.3, 0.0);
		for (int i = 0; i < BLADES; i++) {
			Vec3 way = caster.getLookAngle().yRot((float) ((i - (BLADES - 1) / 2.0) * BLADE_SPREAD)).normalize();
			Vec3 side = new Vec3(-way.z, 0.0, way.x);
			Vec3 edge = side.lengthSqr() < 1.0E-4 ? new Vec3(0.6, 0.0, 0.0) : side.normalize().scale(0.6);
			ArtFlights.fly(level, caster, from, way.scale(BLADE_SPEED), 0.0, BLADE_FLIGHT,
				at -> Fx.stroke(level, at.subtract(edge), at.add(edge), 0.3F, COLOUR),
				(target, at) -> {
					target.damageCooldownTime = 0;
					ElementArts.harm(level, caster, target, BLADE_DAMAGE * power);
					PowersCompat.cut(target);
					burst(level, caster, at);
				},
				at -> burst(level, caster, at));
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.6F);
		return true;
	}

	/** A blade's burst at {@code at}: whoever is close is stunned and thrown back. */
	private static void burst(ServerLevel level, Player caster, Vec3 at) {
		Fx.blast(level, at, (float) BURST_RADIUS, COLOUR);
		// (Avatar Addon air look) a ring of pushed air round the burst
		Fx.ring(level, at, (float) BURST_RADIUS * 1.1F, COLOUR);
		level.sendParticles(Fx.mote(COLOUR, 0.9F), at.x, at.y, at.z, 8, 0.4, 0.4, 0.4, 0.09);
		level.sendParticles(ParticleTypes.GUST, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_RADIUS), e -> ElementArts.foe(caster, e))) {
			if (e.distanceToSqr(at) > BURST_RADIUS * BURST_RADIUS) {
				continue;
			}
			ElementArts.hold(e, caster, "spell_engine:stun", BLADE_STUN);
			Vec3 away = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? caster.getLookAngle() : away.normalize();
			e.setDeltaMovement(e.getDeltaMovement().add(away.x * BURST_PUSH, 0.2, away.z * BURST_PUSH));
			e.syncVelocity = true;
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.7F, 1.4F);
	}

	// ---- guiding winds ---------------------------------------------------------------------------------------------------------

	private static boolean guiding(ServerLevel level, Player caster, float power) {
		UUID id = caster.getUUID();
		int lasts = Math.round(GUIDING_TICKS * Math.max(0.5F, power));
		long until = level.getGameTime() + lasts;
		GUIDING.put(id, until);
		Concentration.hold(caster, ElementArts.GUIDING_WINDS, lasts, () -> {
			Long now = GUIDING.get(id);
			if (now != null && now == until) {
				GUIDING.remove(id);
			}
		});
		Vec3 at = caster.position();
		Fx.ring(level, at.add(0.0, 0.05, 0.0), 1.6F, COLOUR);
		Fx.blast(level, at.add(0.0, 1.0, 0.0), 0.9F, COLOUR);
		level.sendParticles(Fx.mote(COLOUR, 0.8F), at.x, at.y + 1.2, at.z, 12, 0.4, 0.5, 0.4, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 1.0F, 1.3F);
		return true;
	}

	/** While it's held: the wind wound loosely about the caster's arms. */
	private static void guidingTick(ServerLevel level, Player caster, long now) {
		if (now % 4 != 0) {
			return;
		}
		swirl(level, caster.position().add(0.0, 0.6, 0.0), 0.7, 1.4, now);
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Iterator<Twister> it = TWISTERS.iterator(); it.hasNext();) {
			Twister t = it.next();
			Player caster = t.level.getPlayerByUUID(t.caster);
			if (caster == null || !spin(t, caster, t.level.getGameTime())) {
				it.remove();
			}
		}
		for (Iterator<Field> it = FIELDS.iterator(); it.hasNext();) {
			Field f = it.next();
			Player caster = f.level().getPlayerByUUID(f.caster());
			if (caster == null || !blow(f, caster, f.level().getGameTime())) {
				it.remove();
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = GUIDING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer caster = server.getPlayerList().getPlayer(e.getKey());
			if (caster == null || !caster.isAlive() || caster.level().getGameTime() >= e.getValue()
				|| !ElementArts.GUIDING_WINDS.equals(Concentration.holding(caster))) {
				it.remove();
				continue;
			}
			guidingTick(caster.level(), caster, caster.level().getGameTime());
		}
		for (Iterator<Map.Entry<UUID, Cyclone>> it = CYCLONES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Cyclone> e = it.next();
			Player caster = e.getValue().level.getPlayerByUUID(e.getKey());
			if (caster == null || !caster.isAlive() || caster.level() != e.getValue().level || !whirl(e.getValue(), caster, e.getValue().level.getGameTime())) {
				it.remove();
			}
		}
	}
}
