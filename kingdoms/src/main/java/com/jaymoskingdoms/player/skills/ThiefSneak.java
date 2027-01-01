package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.CritPower;
import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import com.jaymoskingdoms.fight.stealth.Senses;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sneak attack (fifth edition's Rogue feature, Andy's pick C5). A Thief's light blade or bow blow on a foe who is busy with
 * a friend of theirs (it is after someone else on their side), or caught unaware ({@link Senses#unaware}), does a
 * burst of extra damage: {@code blow x} {@link #MULT} {@code +} {@link #FLAT}. Once a second ({@link #EVERY} ticks).
 * <p>(Scaling audit) It doesn't multiply with the Sneak Attack perk's blow ({@link Senses#dealt}): when both would land on one
 * blow, the bigger of the two is dealt, and {@link #BOTH_SHARE} of what the smaller would have added on its own. On a boss
 * it is held to the same share of its health as any other unaware blow ({@link Senses#unawareBlow}).
 */
public final class ThiefSneak {
	/** The burst: the blow times this, plus this much more. */
	static final float MULT = 1.5F, FLAT = 2.0F;
	/** Once in this many ticks. */
	static final long EVERY = 20L;
	/** With the Sneak Attack perk on the same blow: this share of the smaller one's extra damage is dealt on top of the bigger one. */
	static final float BOTH_SHARE = 0.25F;

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private ThiefSneak() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	/** {@code target} taking {@code amount} from {@code source}: a Thief's sneak attack, if it is one. */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F || !(source.getEntity() instanceof ServerPlayer thief) || target == thief || !Classes.is(thief, PlayerClass.THIEF)
			|| !(target.level() instanceof ServerLevel level) || Senses.cooling(target, source)) {
			return amount;
		}
		boolean blade = source.getDirectEntity() == thief && HiddenBlade.weapon(thief).is(ClassPerks.LIGHT_BLADES);
		boolean bow = source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getWeaponItem() != null && arrow.getWeaponItem().getItem() instanceof BowItem;
		// (class trees) Ghost: the first blow out of Vanish counts as one on a foe that never knew
		boolean ghost = target instanceof Mob && RogueExtras.ghostBlow(thief);
		boolean unaware = target instanceof Mob && Senses.unaware(target, thief) || ghost;
		if (!blade && !bow || !busy(target, thief) && !unaware) {
			return amount;
		}
		long now = level.getGameTime();
		Long last = LAST.get(thief.getUUID());
		if (last != null && now - last < EVERY) {
			return amount;
		}
		// (class trees) an Assassin's on a foe that never knew they were there
		float burst = unaware && ClassTrees.has(thief, ClassForks.ASSASSIN) > 0 ? amount * ClassForks.ASSASSIN_MULT + ClassForks.ASSASSIN_FLAT : amount * MULT + FLAT;
		// (hs_attrs) Jaymo's Powers' sneak attack power multiplies the burst
		burst *= CritPower.sneak(thief);
		// (scaling audit) with the Sneak Attack perk on the same blow the two don't multiply: the bigger one is dealt, and a share of the smaller one's extra
		float perk = stabbed(target, thief, source) ? 0.0F : Senses.sneakAttack(target, source);
		LAST.put(thief.getUUID(), now);
		if (ghost) {
			RogueExtras.ghostStruck(thief);
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, 1.3F);
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 12, 0.25, 0.3, 0.25, 0.3);
		PowersCompat.critCue(level, target.position().add(0.0, target.getBbHeight() * 0.6, 0.0), thief);
		if (perk > 0.0F) {
			float sneak = amount * perk;
			float both = Math.max(burst, sneak) + BOTH_SHARE * Math.max(0.0F, Math.min(burst, sneak) - amount);
			// the perk multiplies what is left of the blow afterwards (and holds it to a boss's share): together they come to this
			return both / perk;
		}
		return Senses.unawareBlow(target, amount, burst);
	}

	/**
	 * Whether the hidden blade takes this blow as its own stab ({@link HiddenBlade#dealt}): the Sneak Attack perk never sees
	 * such a blow, so the burst has nothing to give way to.
	 */
	private static boolean stabbed(LivingEntity target, ServerPlayer thief, DamageSource source) {
		return source.getDirectEntity() == thief && source.is(DamageTypes.PLAYER_ATTACK) && !CombatArts.striking() && HiddenBlade.bladeOut(thief)
			&& (HiddenBlade.crippled(target) || Senses.assassinable(target, thief))
			&& CombatArts.fullStrength(thief, thief.level().getGameTime());
	}

	/** {@code target} is busy with a friend of {@code thief}'s: it is after another player, their pet, or one of the town's. */
	static boolean busy(LivingEntity target, ServerPlayer thief) {
		if (!(target instanceof Mob mob) || !(mob.getTarget() instanceof LivingEntity prey) || prey == thief) {
			return false;
		}
		return prey instanceof Player || prey instanceof Villager || prey instanceof Folk
			|| prey instanceof TamableAnimal pet && pet.getOwnerReference() != null && thief.getUUID().equals(pet.getOwnerReference().getUUID())
			|| prey instanceof net.minecraft.world.entity.animal.golem.IronGolem;
	}
}
