package com.jaymospowers.armory;

import com.jaymospowers.gear.WeaponKind;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.power.darktide.DarktideStatus;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * (0.13.32) What JMB's Better Weapons (MIT, by jmb19905; github.com/jmb05/BetterWeapons) gives its weapons, on the
 * ones we already forge (Andy: "can you make these compatible with our tinkers?"; the pack already had seven of its
 * eight weapons, so only what they do came across, in our own code):
 * <ul>
 * <li><b>Stun:</b> a cudgel or a flanged mace now and then stuns what it hits ({@link DarktideStatus#stun}: a mob stops
 * thinking, a player loses their movement keys), with a clang and stars.</li>
 * <li><b>Dismount:</b> a glaive, or WeaponMod's halberd, now and then hooks a rider off its mount and leaves them
 * staggering.</li>
 * <li><b>Mace stagger:</b> any mace blow slows what it hits for a moment.</li>
 * <li><b>Hook:</b> a scythe, bill or gutting hook drags a wall-climber down off the wall.</li>
 * <li><b>Staff block:</b> a quarterstaff held up (right mouse) blocks blows from the front like a shield, over a
 * narrower arc, wearing the staff. A wind sorcerer's right mouse stays the Staff Vault.</li>
 * </ul>
 * All of it rides on the item itself, so a weapon forged at the Tinker Station does the same.
 */
public final class ArmoryHits {
	/** Chance a hit stuns: cudgels, flanged maces; and for how long (ticks). */
	static final float CUDGEL_STUN_CHANCE = 0.2F, MACE_STUN_CHANCE = 0.25F;
	static final int STUN_TICKS = 30;
	/** Chance a hit on a rider knocks them off; then this long (ticks) slowed at this level. */
	static final float DISMOUNT_CHANCE = 0.3F;
	static final int DISMOUNT_SLOW_TICKS = 20, DISMOUNT_SLOW_LEVEL = 1;
	/** A mace blow slows what it hits: for this long (ticks), at this level. */
	static final int MACE_SLOW_TICKS = 30, MACE_SLOW_LEVEL = 0;
	/** A hook (scythe, bill, gutting hook) drags a wall-climber down: how fast it falls (blocks/tick). */
	static final double HOOK_DRAG_DOWN = 0.8;
	/** Staff block: seconds to raise it (the round shield 0.15), and how wide it covers (degrees; the round shield 90). */
	static final float STAFF_RAISE = 0.2F, STAFF_ARC = 70.0F;

	private ArmoryHits() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker
				|| !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			ItemStack held = attacker.getMainHandItem();
			float stun = stunChance(held);
			if (stun > 0.0F && attacker.getRandom().nextFloat() < stun && entity.isAlive()) {
				DarktideStatus.stun(entity, STUN_TICKS);
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.7F);
				level.sendParticles(ParticleTypes.CRIT, entity.getX(), entity.getEyeY() + 0.3, entity.getZ(), 10, 0.3, 0.1, 0.3, 0.05);
			}
			if (WeaponKind.of(held) == WeaponKind.MACE && entity.isAlive()) {
				entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, MACE_SLOW_TICKS, MACE_SLOW_LEVEL), attacker);
			}
			if (hooks(held) && entity.isAlive() && dragsDown(entity)) {
				Vec3 v = entity.getDeltaMovement();
				entity.setDeltaMovement(v.x, -HOOK_DRAG_DOWN, v.z);
				entity.syncVelocity = true;
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
			}
			if (entity.isPassenger() && dismounts(held) && attacker.getRandom().nextFloat() < DISMOUNT_CHANCE) {
				entity.stopRiding();
				entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DISMOUNT_SLOW_TICKS, DISMOUNT_SLOW_LEVEL), attacker);
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 0.8F);
			}
		});
	}

	/** Whether {@code entity} was on a wall: a cling that is let go (Freerun), or a ladder, vine or wall climber's hold. */
	static boolean dragsDown(LivingEntity entity) {
		if (entity instanceof ServerPlayer player && Freerun.dragOff(player)) {
			return true;
		}
		return entity.onClimbable() && !entity.onGround();
	}

	/** The chance {@code held} stuns with a hit (0: never). */
	static float stunChance(ItemStack held) {
		Identifier id = BuiltInRegistries.ITEM.getKey(held.getItem());
		if (!id.getNamespace().equals("jaymospowers")) {
			return 0.0F;
		}
		return id.getPath().endsWith("_cudgel") ? CUDGEL_STUN_CHANCE : id.getPath().endsWith("_flanged_mace") ? MACE_STUN_CHANCE : 0.0F;
	}

	/** Whether {@code held} can hook a rider off: our glaives, WeaponMod's halberds ({@code weaponmod:halberd.iron}). */
	static boolean dismounts(ItemStack held) {
		Identifier id = BuiltInRegistries.ITEM.getKey(held.getItem());
		return id.getNamespace().equals("jaymospowers") && id.getPath().endsWith("_glaive")
			|| id.getNamespace().equals("weaponmod") && id.getPath().startsWith("halberd");
	}

	/** A hooked blade (a scythe, a billhook, a gutting hook): it drags what it strikes down out of the air. */
	static boolean hooks(ItemStack weapon) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath().toLowerCase(java.util.Locale.ROOT);
		return path.contains("scythe") || path.contains("billhook") || path.contains("bill_hook") || path.equals("bill") || path.endsWith("_bill")
			|| path.contains("gutting_hook");
	}
}
