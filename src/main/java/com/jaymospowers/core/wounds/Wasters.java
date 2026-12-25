package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Andy's Kingdom Come pick m4 (2026-12-17): <b>wasters</b>, practice weapons (wooden swords, staves and blunted blades;
 * Kingdoms makes them, {@link #TAG} names them). His answer: "their blows take posture and feathers and leave bruises,
 * never cuts, bleeds or lost limbs; spars with them need no health floor; partners hand you one if you ask".
 * <ul>
 * <li>A waster's blow takes posture as any blow does, and {@link #FEATHERS} of a player's feathers besides
 * ({@link #landed}).</li>
 * <li>It's no blade ({@code Dismember#blade}): it bruises, never cuts or bleeds, and nothing comes off. It takes only
 * {@link #SHARE} of a blow's health, always leaving at least {@link #LEAST_LEFT} ({@link #soften}): it can't down or kill,
 * and what it takes is bruising, which mends by itself ({@code Wounds}).</li>
 * </ul>
 */
public final class Wasters {
	/** The practice weapons. */
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, JaymosPowers.id("wasters"));
	/** A waster blow's share of the health a blow would take, and the health it always leaves. */
	static final float SHARE = 0.5F, LEAST_LEFT = 1.0F;
	/** Feathers a waster blow knocks out of a player (half-feathers: one whole one). */
	static final float FEATHERS = 2.0F;

	private Wasters() {
	}

	public static boolean is(ItemStack stack) {
		return !stack.isEmpty() && stack.is(TAG);
	}

	/** Whether {@code source} is a blow struck with a waster. */
	public static boolean blow(DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return false;
		}
		ItemStack weapon = source.getWeaponItem();
		return is(weapon != null && !weapon.isEmpty() ? weapon : attacker.getMainHandItem());
	}

	/** What of {@code amount} a waster's blow takes from {@code victim}'s health: a share, and never the last of it. */
	public static float soften(LivingEntity victim, float amount) {
		return Math.max(0.0F, Math.min(amount * SHARE, victim.getHealth() - LEAST_LEFT));
	}

	/** A waster's blow landed on {@code victim}: a player's feathers are knocked out of them. */
	public static void landed(LivingEntity victim) {
		if (victim instanceof ServerPlayer player) {
			Feathers.drain(player, FEATHERS);
		}
	}
}
