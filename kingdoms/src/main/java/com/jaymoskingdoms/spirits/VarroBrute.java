package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Varro the brute (Andy, 2026-12-08, spirit-stands pick f2: "All four: Uplift, Skull-break, Earthfall, and Pummel"). The
 * gauntlet as tall as you, used close. The Grue fights with Pummel and Earthfall too (f4: in Grue Form, and through a host it
 * has taken, {@link Grue}), so each is cast for any {@link LivingEntity} at a {@code scale}.
 * <ul>
 * <li><b>Uplift</b> (level {@value #UPLIFT_LEVEL}): an uppercut that launches the foe in front.</li>
 * <li><b>Skull-break</b> (level {@value #SKULL_LEVEL}): a crushing overhand blow that throws the foe and stuns it
 * {@link #SKULL_STUN} ticks.</li>
 * <li><b>Earthfall</b> (level {@value #EARTHFALL_LEVEL}): the gauntlet hurls its keeper at a spot {@link #FALL_AHEAD} blocks
 * ahead; where they land a wave throws up everything within {@link #FALL_WAVE} blocks. No fall hurt on the way down.</li>
 * <li><b>Pummel</b> (level {@value #PUMMEL_LEVEL}): the foe in front is held, takes {@link #PUMMEL_BLOWS} blows, and is
 * thrown.</li>
 * </ul>
 */
public final class VarroBrute {
	static final int UPLIFT_LEVEL = 4, SKULL_LEVEL = 6, EARTHFALL_LEVEL = 8, PUMMEL_LEVEL = 10;
	/** How near the foe must be for the close blows (blocks), and the cone (degrees either side). */
	static final double CLOSE = 3.5, CONE = 40.0;
	/** Uplift: hurt, and the launch upward. */
	static final float UPLIFT_DAMAGE = 8.0F;
	static final double UPLIFT_LAUNCH = 1.1;
	/** Skull-break: hurt, the throw (blocks), the stun (ticks). */
	static final float SKULL_DAMAGE = 12.0F;
	static final double SKULL_THROW = 1.6;
	static final int SKULL_STUN = 30;
	/** Earthfall: how far ahead it lands, the wave's reach, its hurt and launch; the longest the dive may take (ticks). */
	static final double FALL_AHEAD = 8.0, FALL_WAVE = 7.5, FALL_LAUNCH = 0.9;
	static final float FALL_DAMAGE = 8.0F;
	static final int FALL_MAX = 40, FALL_MIN = 5;
	/** Pummel: blows, ticks between, each one's hurt, the throw's hurt and power, how far ahead the foe is held. */
	static final int PUMMEL_BLOWS = 8, PUMMEL_GAP = 4;
	static final float PUMMEL_DAMAGE = 3.0F, PUMMEL_THROW_DAMAGE = 6.0F;
	static final double PUMMEL_THROW = 2.2, PUMMEL_HOLD = 1.3;

	private static final int COLOR = 0xFFB347;

	/** A dive under way. */
	private record Dive(LivingEntity caster, long start, float scale, int color) {
	}

	/** A pummelling under way. */
	private static final class Pummel {
		final LivingEntity caster;
		final UUID foe;
		final float scale;
		final int color;
		int left = PUMMEL_BLOWS;
		long next;

		Pummel(LivingEntity caster, LivingEntity foe, float scale, int color, long now) {
			this.caster = caster;
			this.foe = foe.getUUID();
			this.scale = scale;
			this.color = color;
			this.next = now + PUMMEL_GAP;
		}
	}

	private static final Map<UUID, Dive> DIVES = new HashMap<>();
	private static final Map<UUID, Pummel> PUMMELS = new HashMap<>();

	static final Move UPLIFT = new Ambrose.Def("uplift", 12.0F, 100, UPLIFT_LEVEL, Poses.PUNCH, Mana.HARM,
		(p, s, c) -> close(p, Poses.PUNCH, foe -> uplift(p, foe, Spirits.damageScale(s))));
	static final Move SKULL_BREAK = new Ambrose.Def("skull_break", 16.0F, 180, SKULL_LEVEL, Poses.SLAM, Mana.HARM,
		(p, s, c) -> close(p, Poses.SLAM, foe -> skullBreak(p, foe, Spirits.damageScale(s))));
	static final Move EARTHFALL = new Ambrose.Def("earthfall", 22.0F, 260, EARTHFALL_LEVEL, Poses.SLAM, Mana.HARM,
		(p, s, c) -> earthfall(p, ahead(p), Spirits.damageScale(s), colour(s)));
	static final Move PUMMEL = new Ambrose.Def("pummel", 24.0F, 300, PUMMEL_LEVEL, Poses.BARRAGE, Mana.HARM,
		(p, s, c) -> close(p, Poses.BARRAGE, foe -> pummel(p, foe, Spirits.damageScale(s), colour(s))));

	private VarroBrute() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(VarroBrute::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DIVES.clear();
			PUMMELS.clear();
		});
	}

	static void forget(UUID id) {
		DIVES.remove(id);
		PUMMELS.remove(id);
	}

	/** The Grue's red when the spirit wears its form, else Varro's amber. */
	private static int colour(SpiritState state) {
		return state.toggled(SpiritState.GRUE_FORM) ? Grue.COLOR & 0xFFFFFF : COLOR;
	}

	private interface Blow {
		boolean land(LivingEntity foe);
	}

	/** The nearest foe in front, close: the blow lands on it (with the arm out to it). */
	private static boolean close(ServerPlayer player, int pose, Blow blow) {
		List<LivingEntity> foes = SpiritFoes.cone(player, CLOSE, CONE, true);
		if (foes.isEmpty()) {
			return false;
		}
		LivingEntity foe = foes.get(0);
		Spirits.show(player, pose, player.distanceTo(foe));
		return blow.land(foe);
	}

	/** Uplift from {@code caster} on {@code foe}. */
	static boolean uplift(LivingEntity caster, LivingEntity foe, float scale) {
		if (!(caster.level() instanceof ServerLevel level)) {
			return false;
		}
		foe.setInvulnerableTime(0);
		SpiritFoes.strike(level, caster, foe, UPLIFT_DAMAGE * scale);
		launch(foe, 0.0, UPLIFT_LAUNCH, 0.0);
		Vec3 c = foe.position();
		Fx.stroke(level, c.add(0.0, 0.2, 0.0), c.add(0.0, 2.4, 0.0), 0.3F, COLOR);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		said(caster);
		return true;
	}

	/** Skull-break from {@code caster} on {@code foe}. */
	static boolean skullBreak(LivingEntity caster, LivingEntity foe, float scale) {
		if (!(caster.level() instanceof ServerLevel level)) {
			return false;
		}
		foe.setInvulnerableTime(0);
		SpiritFoes.strike(level, caster, foe, SKULL_DAMAGE * scale);
		Vec3 away = flat(foe.position().subtract(caster.position()), caster);
		launch(foe, away.x * SKULL_THROW * 0.5, 0.4, away.z * SKULL_THROW * 0.5);
		Staggered.stagger(caster, foe, SKULL_STUN);
		if (foe instanceof Mob mob) {
			mob.setTarget(null);
		}
		Vec3 c = foe.getEyePosition();
		level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
		Fx.blast(level, c, 0.8F, COLOR);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.9F, 0.6F);
		if (caster instanceof ServerPlayer player) {
			PowersCompat.shake(player, 0.4F);
		}
		said(caster);
		return true;
	}

	/** The spot {@link #FALL_AHEAD} blocks ahead of {@code player}'s look, on the ground. */
	static Vec3 ahead(LivingEntity caster) {
		Vec3 look = flat(caster.getLookAngle(), caster);
		return ground((ServerLevel)caster.level(), caster.position().add(look.scale(FALL_AHEAD)));
	}

	/** The ground at or below {@code at} (up to a few blocks either way). */
	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at.x, at.y + 3.0, at.z);
		for (int i = 0; i < 10; i++) {
			BlockPos below = pos.below();
			if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return Vec3.atBottomCenterOf(pos);
			}
			pos = below;
		}
		return at;
	}

	/** Earthfall: {@code caster} is hurled at {@code spot}; the wave comes where they land. */
	static boolean earthfall(LivingEntity caster, Vec3 spot, float scale, int color) {
		if (!(caster.level() instanceof ServerLevel level) || DIVES.containsKey(caster.getUUID()) || !caster.onGround() && caster.getDeltaMovement().y < -0.6) {
			return false;
		}
		Vec3 to = spot.subtract(caster.position());
		// (about fourteen ticks in the air: up, then down onto the spot)
		double t = 14.0;
		Vec3 v = new Vec3(to.x / t, 0.85 + Math.clamp(to.y, -2.0, 4.0) * 0.08, to.z / t);
		launch(caster, v.x, v.y, v.z, true);
		DIVES.put(caster.getUUID(), new Dive(caster, level.getGameTime(), scale, color));
		Mana.sendSeen(level, Mana.MOTE, caster.getX(), caster.getY() + 0.2, caster.getZ(), 16, 0.4, 0.1, 0.4, 0.1);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.9F, 0.7F);
		said(caster);
		return true;
	}

	/** Where a dive comes down: the wave. */
	private static void land(ServerLevel level, Dive d) {
		LivingEntity caster = d.caster();
		Vec3 at = caster.position();
		caster.fallDistance = 0.0;
		Fx.wave(level, at.add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), FALL_WAVE, 1.0F, d.color(), 14);
		Fx.ring(level, at.add(0.0, 0.1, 0.0), (float)FALL_WAVE, d.color());
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 2, 0.4, 0.0, 0.4, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.2F, 0.8F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(FALL_WAVE),
			e -> e != caster && e.isAlive() && e.distanceTo(caster) <= FALL_WAVE && SpiritFoes.foe(caster, e, false))) {
			e.setInvulnerableTime(0);
			SpiritFoes.strike(level, caster, e, FALL_DAMAGE * d.scale());
			Vec3 out = flat(e.position().subtract(at), e).scale(0.4);
			launch(e, out.x, FALL_LAUNCH, out.z);
		}
		if (caster instanceof ServerPlayer player) {
			PowersCompat.shake(player, 0.7F);
			Spirits.show(player, Poses.SLAM);
		}
	}

	/** Pummel: {@code caster} holds {@code foe} and lays into it. */
	static boolean pummel(LivingEntity caster, LivingEntity foe, float scale, int color) {
		if (!(caster.level() instanceof ServerLevel level) || PUMMELS.containsKey(caster.getUUID()) || !foe.isAlive()) {
			return false;
		}
		PUMMELS.put(caster.getUUID(), new Pummel(caster, foe, scale, color, level.getGameTime()));
		Staggered.stagger(caster, foe, PUMMEL_BLOWS * PUMMEL_GAP + 10);
		if (foe instanceof Mob mob) {
			mob.setTarget(null);
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.7F);
		said(caster);
		return true;
	}

	/** Whether {@code caster} is mid-pummel (the arms keep pounding). */
	static boolean pummelling(LivingEntity caster) {
		return PUMMELS.containsKey(caster.getUUID());
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Dive> it = DIVES.values().iterator(); it.hasNext();) {
			Dive d = it.next();
			if (!(d.caster().level() instanceof ServerLevel level) || !d.caster().isAlive()) {
				it.remove();
				continue;
			}
			long t = level.getGameTime() - d.start();
			d.caster().fallDistance = 0.0;
			if (t >= FALL_MIN && (d.caster().onGround() || d.caster().isInWater()) || t >= FALL_MAX) {
				it.remove();
				land(level, d);
			}
		}
		for (Iterator<Pummel> it = PUMMELS.values().iterator(); it.hasNext();) {
			Pummel p = it.next();
			if (!(p.caster.level() instanceof ServerLevel level) || !p.caster.isAlive()) {
				it.remove();
				continue;
			}
			if (!(level.getEntity(p.foe) instanceof LivingEntity foe) || !foe.isAlive() || foe.distanceTo(p.caster) > CLOSE + 2.0) {
				it.remove();
				continue;
			}
			// held up in front of the gauntlet
			Vec3 hold = p.caster.position().add(flat(p.caster.getLookAngle(), p.caster).scale(PUMMEL_HOLD + foe.getBbWidth() * 0.5));
			foe.setDeltaMovement(Vec3.ZERO);
			if (foe.position().distanceToSqr(hold) > 0.09) {
				foe.teleportTo(hold.x, foe.getY(), hold.z);
			}
			long now = level.getGameTime();
			if (now < p.next) {
				continue;
			}
			p.next = now + PUMMEL_GAP;
			p.left--;
			Vec3 c = foe.getBoundingBox().getCenter();
			foe.setInvulnerableTime(0);
			if (p.left > 0) {
				SpiritFoes.strike(level, p.caster, foe, PUMMEL_DAMAGE * p.scale);
				level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 4, 0.2, 0.2, 0.2, 0.2);
				level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.8F + 0.1F * (p.left & 3));
				if (p.caster instanceof ServerPlayer player) {
					Spirits.show(player, Poses.BARRAGE, player.distanceTo(foe));
				}
				continue;
			}
			// the last: thrown
			it.remove();
			SpiritFoes.strike(level, p.caster, foe, PUMMEL_THROW_DAMAGE * p.scale);
			Vec3 away = flat(foe.position().subtract(p.caster.position()), p.caster);
			launch(foe, away.x * PUMMEL_THROW * 0.5, 0.5, away.z * PUMMEL_THROW * 0.5);
			Fx.blast(level, c, 0.7F, p.color);
			level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
			if (p.caster instanceof ServerPlayer player) {
				Spirits.show(player, Poses.THROW, player.distanceTo(foe));
				PowersCompat.shake(player, 0.4F);
			}
		}
	}

	// ---- helpers --------------------------------------------------------------------------------------------------------

	/** {@code v} flattened and made one long; {@code e}'s facing when it is too short. */
	private static Vec3 flat(Vec3 v, LivingEntity e) {
		Vec3 f = new Vec3(v.x, 0.0, v.z);
		return f.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, e.getYRot()) : f.normalize();
	}

	private static void launch(LivingEntity e, double x, double y, double z) {
		launch(e, x, y, z, false);
	}

	/** Sets {@code e} flying ({@code set}: this exact speed; else added to what it has). */
	private static void launch(LivingEntity e, double x, double y, double z, boolean set) {
		Vec3 v = set ? new Vec3(x, y, z) : e.getDeltaMovement().add(x, 0.0, z);
		e.setDeltaMovement(v.x, set ? y : Math.max(v.y, 0.0) + y, v.z);
		e.needsSync = true;
		if (e instanceof ServerPlayer player) {
			player.syncVelocity = true;
		}
	}

	private static void said(LivingEntity caster) {
		if (caster instanceof ServerPlayer player && player.getRandom().nextFloat() < 0.15F) {
			SpiritVoice.say(player, "move");
		}
	}
}
