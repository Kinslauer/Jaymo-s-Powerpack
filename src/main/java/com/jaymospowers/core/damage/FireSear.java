package com.jaymospowers.core.damage;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Treatment;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-30): "fire aspect blades should cauterize wounds and leave scorched wounds like silver". A hot blade
 * ({@link Treatment#hot}: Fire Aspect on it, or heated in a fire a moment ago) struck by hand into anything fire burns
 * cauterises as it cuts: the cut it makes doesn't bleed, an open cut on the part it lands on is seared shut
 * ({@code Bleeding#onHit}), a limb it takes off leaves a seared stump ({@code Dismember}), and its cut mark is seared as
 * a silver blade's is ({@code WoundMarks}: charred, glowing hot along the swing's line, never dripping), with a hiss and
 * smoke. No blood sprays from it, on the blow or from a limb it takes off, and the blade isn't bloodied: the wound
 * throws out flames instead ({@link #flare}, Andy: "instead it should be flaming particles, modified with our magic fx").
 * Nothing more: no added damage and no stun, which stay silver's (the fire it sets already burns).
 */
public final class FireSear {
	private FireSear() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			// (silver's own hiss already plays on what silver burns)
			if (damageTaken <= 0.0F || !(entity.level() instanceof ServerLevel level) || !sears(entity, source) || SilverSear.sears(entity, source)) {
				return;
			}
			double y = entity.getY(0.6);
			level.playSound(null, entity.getX(), y, entity.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6F, 1.6F);
			level.sendParticles(ParticleTypes.SMOKE, entity.getX(), y, entity.getZ(), 8, 0.2, 0.3, 0.2, 0.02);
		});
	}

	/** Whether a blow from {@code source} on {@code victim} is a hot blade in a hand, into something fire burns. */
	public static boolean sears(LivingEntity victim, DamageSource source) {
		Entity by = source.getEntity();
		if (!(by instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == victim) {
			return false;
		}
		ItemStack weapon = source.getWeaponItem();
		return hot(victim, attacker, weapon != null ? weapon : attacker.getMainHandItem());
	}

	/** Whether a limb {@code by} cuts off {@code victim} is seared shut as it goes: {@code by}'s hand holds a hot blade. */
	public static boolean searsStump(LivingEntity victim, @Nullable LivingEntity by) {
		return by != null && by != victim && hot(victim, by, by.getMainHandItem());
	}

	/** Flames thrown from a hot blade's wound in place of blood: at least, at most, and more per point of the blow. */
	static final int FLAME_MOTES = 3, FLAME_MOTES_MAX = 12;
	static final float FLAME_MOTES_PER_DAMAGE = 0.5F, FLAME_SIZE = 0.7F;
	/** The flare at the wound: its radius, growing with the blow up to the most. */
	static final float FLARE_RADIUS = 0.3F, FLARE_PER_DAMAGE = 0.03F, FLARE_MAX = 0.8F;
	static final double FLAME_SPEED = 0.08;

	/**
	 * What a hot blade's wound throws out where a blade's would spray blood: a small flare and fire's motes, in fire's own
	 * colour ({@link MagicFx#EMBER_COLOR}, the same motes every fire power, spell and blessing gives off, since all magic
	 * comes from the one place). No blood: the heat closed it.
	 */
	public static void flare(ServerLevel level, Vec3 at, float damage, double spread) {
		MagicFx.blast(level, at, Math.min(FLARE_MAX, FLARE_RADIUS + damage * FLARE_PER_DAMAGE), MagicFx.EMBER_COLOR);
		int motes = Math.max(FLAME_MOTES, Math.min(FLAME_MOTES_MAX, Math.round(FLAME_MOTES + damage * FLAME_MOTES_PER_DAMAGE)));
		level.sendParticles(MagicFx.mote(MagicFx.EMBER_COLOR, FLAME_SIZE), at.x, at.y, at.z, motes, spread, 0.15, spread, FLAME_SPEED);
	}

	/** {@link #flare} at the middle of {@code target}, where a blade's spray of blood would come from. */
	public static void flare(LivingEntity target, float damage) {
		if (target.level() instanceof ServerLevel level) {
			Vec3 at = target.getBoundingBox().getCenter();
			flare(level, at.add(0.0, target.getBbHeight() * 0.25, 0.0), damage, Math.max(target.getBbWidth() * 0.5 - 0.5, 0.0) + 0.05);
		}
	}

	private static boolean hot(LivingEntity victim, LivingEntity attacker, @Nullable ItemStack weapon) {
		return weapon != null && !weapon.isEmpty() && !victim.fireImmune() && Treatment.hot(weapon, attacker.level());
	}
}
