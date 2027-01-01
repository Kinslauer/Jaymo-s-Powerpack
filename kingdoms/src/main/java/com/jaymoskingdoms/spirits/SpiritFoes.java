package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.Worker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.245) Who a spirit's blows may land on, and the little things Grimsby's blades and Varro's javelins share. A spirit
 * never harms its keeper's friends: no tamed animals, no workers or folk of the keeper's own faction, no villagers or golems
 * it was not pointed at, no players. Of the rest, a blow lands on the hostile ({@link Enemy}), on anything already hunting the
 * keeper, and (when the keeper looked straight at it) on the thing they chose.
 */
final class SpiritFoes {
	private SpiritFoes() {
	}

	/** Whether {@code e} is on {@code caster}'s side and must never be struck. */
	static boolean ally(LivingEntity caster, LivingEntity e) {
		if (e instanceof OwnableEntity pet && pet.getOwnerReference() != null) {
			return true;
		}
		if (e instanceof Folk other && caster instanceof Folk folk && folk.sameSide(other)) {
			return true;
		}
		if (e instanceof Worker worker) {
			if (caster instanceof Worker mine) {
				return mine.factionId() == worker.factionId() && worker.factionId() >= 0;
			}
			if (caster instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
				var faction = Factions.of(level.getServer(), player.getUUID());
				return faction != null && faction.id() == worker.factionId();
			}
		}
		return false;
	}

	/** Whether a blow of {@code caster}'s may land on {@code e}; {@code explicit} when the caster picked it out (looked at it). */
	static boolean foe(LivingEntity caster, LivingEntity e, boolean explicit) {
		if (e == caster || !e.isAlive() || e.isSpectator() || ally(caster, e)) {
			return false;
		}
		if (e instanceof Player p) {
			return caster instanceof Mob m && m.getTarget() == p && !p.isCreative();
		}
		if (e instanceof Enemy || e instanceof Mob m && m.getTarget() == caster || caster instanceof Mob c && c.getTarget() == e) {
			return true;
		}
		return explicit && !(e instanceof Villager || e instanceof IronGolem || e instanceof Folk);
	}

	/** The foes of {@code caster} within {@code reach} (from the body's edge) and {@code halfDeg} of where they look, nearest first. */
	static List<LivingEntity> cone(LivingEntity caster, double reach, double halfDeg, boolean sight) {
		Vec3 eye = caster.getEyePosition();
		Vec3 look = caster.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		boolean aimed = flat.lengthSqr() > 1.0E-3;
		flat = aimed ? flat.normalize() : flat;
		double cos = Math.cos(Math.toRadians(halfDeg));
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : caster.level().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(reach + 1.5), e -> foe(caster, e, false))) {
			if (reaches(caster, e, eye, flat, aimed, reach, cos)) {
				out.add(e);
			}
		}
		if (sight && caster instanceof Player player) {
			LivingEntity seen = Arcana.sighted(player);
			if (seen != null && !out.contains(seen) && foe(caster, seen, true) && reaches(caster, seen, eye, flat, aimed, reach, 0.0)) {
				out.add(seen);
			}
		}
		out.sort(Comparator.comparingDouble(caster::distanceToSqr));
		return out;
	}

	private static boolean reaches(LivingEntity caster, LivingEntity e, Vec3 eye, Vec3 flat, boolean aimed, double reach, double cos) {
		Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
		if (Math.abs(to.y) > 2.5 + e.getBbHeight() * 0.5 || to.length() - e.getBbWidth() * 0.5 > reach) {
			return false;
		}
		Vec3 across = new Vec3(to.x, 0.0, to.z);
		if (!aimed || across.lengthSqr() < 0.25) {
			return true;
		}
		return across.normalize().dot(flat) >= cos;
	}

	/** One blow of {@code damage} from {@code caster}'s spirit (magic, so the keeper has the kill). */
	static boolean strike(ServerLevel level, LivingEntity caster, LivingEntity target, float damage) {
		// (the instincts: close-in force, the guard-breaker; and what its striking has grown to)
		float dealt = SpiritInstincts.dealt(level, caster, target, damage);
		boolean hit = target.hurtServer(level, level.damageSources().indirectMagic(caster, caster), dealt * GrueDark.formTimes(caster));
		if (hit) {
			landed(caster);
			crack(level, caster, target);
		}
		return hit;
	}

	/** The crack of light: its width (blocks) and how long it flickers (ticks); the stagger (ticks) and how long a foe is spared another. */
	static final float CRACK_WIDTH = 0.07F;
	static final int CRACK_TICKS = 6, CRACK_STAGGER = 6, CRACK_SPARED = 30;
	/** When each foe was last staggered by a crack (game time), so a barrage doesn't hold it down. */
	private static final java.util.Map<LivingEntity, Long> CRACKED = new java.util.WeakHashMap<>();

	/**
	 * Where a spirit's blow goes through (Andy's pick, 2026-12-17): a crack of light in the spirit's own colour slanted across
	 * the foe, seen by everyone, and a short stagger (no more than once in {@link #CRACK_SPARED} ticks for one foe).
	 */
	static void crack(ServerLevel level, LivingEntity caster, LivingEntity target) {
		SpiritState spirit = caster.getAttached(Spirits.SPIRIT);
		int color = spirit != null && spirit.kind() >= 0 && spirit.kind() <= Spirits.QUIET ? Spirits.of(spirit.kind()).color() & 0xFFFFFF : CRACK_COLOR;
		Vec3 mid = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
		Vec3 along = target.position().subtract(caster.position());
		along = new Vec3(along.x, 0.0, along.z);
		Vec3 across = along.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-along.z, 0.0, along.x).normalize();
		// a slant from high on one side to low on the other, as a blade goes through
		double half = Math.max(0.5, target.getBbWidth() * 0.9);
		double tilt = target.getBbHeight() * 0.3;
		Vec3 from = mid.add(across.scale(half)).add(0.0, tilt, 0.0);
		Vec3 to = mid.subtract(across.scale(half)).subtract(0.0, tilt, 0.0);
		com.jaymoskingdoms.Fx.bolt(level, from, to, CRACK_WIDTH, color, CRACK_TICKS);
		level.playSound(null, mid.x, mid.y, mid.z, net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_HIT, net.minecraft.sounds.SoundSource.PLAYERS,
			0.6F, 1.5F);
		long now = level.getGameTime();
		Long last = CRACKED.get(target);
		if (target.isAlive() && (last == null || now - last >= CRACK_SPARED)) {
			CRACKED.put(target, now);
			Staggered.stagger(caster, target, CRACK_STAGGER);
		}
	}

	/** A crack's colour where its spirit has none of the five's (the Reaper's, the folk's): the clips' cyan. */
	static final int CRACK_COLOR = 0x7FEAFF;

	/** A blow of {@code caster}'s spirit landed: it grows its striking and gives a little mana back (spirit-stands picks g1, b7). */
	static void landed(LivingEntity caster) {
		if (caster instanceof ServerPlayer player && (Spirits.state(player) != null || ReaperStand.out(player))) {
			SpiritGrowth.deed(player, SpiritGrowth.STRIKE, SpiritGrowth.BLOW);
			SpiritStance.refill(player, SpiritStance.REFUND);
		}
	}

	/** Knocks {@code target} away from {@code from}, harder the lighter it is. */
	static void shove(ServerLevel level, LivingEntity caster, LivingEntity target, double power) {
		target.knockback(power, caster.getX() - target.getX(), caster.getZ() - target.getZ(), level.damageSources().indirectMagic(caster, caster), 0.0F);
	}

	/** Knocks {@code target}'s raised shield aside for {@code seconds}; whether it had one up. */
	static boolean breakShield(ServerLevel level, LivingEntity target, float seconds) {
		if (target instanceof Mob mob) {
			return MobShields.disable(level, mob, seconds);
		}
		ItemStack shield = target.getUseItem();
		BlocksAttacks blocks = shield.get(DataComponents.BLOCKS_ATTACKS);
		if (blocks == null || !target.isBlocking()) {
			return false;
		}
		blocks.disable(level, target, seconds, shield);
		target.stopUsingItem();
		return true;
	}

	/** A short line of motes from {@code from} to {@code to}, for the attuned, and a faint sparkle for everyone. */
	static void line(ServerLevel level, net.minecraft.core.particles.ParticleOptions sparkle, Vec3 from, Vec3 to, int steps) {
		for (int i = 0; i <= steps; i++) {
			Vec3 p = from.lerp(to, i / (double)steps);
			Mana.sendSeen(level, Mana.MOTE, p.x, p.y, p.z, 1, 0.03, 0.03, 0.03, 0.0);
			level.sendParticles(sparkle, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
	}

	/** The damage source a spirit's cut carries (for callers that need to compare). */
	static DamageSource source(ServerLevel level, LivingEntity caster) {
		return level.damageSources().indirectMagic(caster, caster);
	}
}
