package com.jaymospowers.core.wounds;

import com.jaymospowers.core.BladeBlood;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Visceral pick (2026-12-01): "a brain shot kills outright". A bullet, or a crossbow's bolt, through a head with no
 * helmet over it (a headshot as {@link HitRouting#headshot} has it), or a blunt blow that breaks the skull
 * ({@code Fractures}), kills on the spot. A player isn't killed outright: the blow takes the rest of their health and
 * the downed state answers it as it answers any death. A mob isn't downed by it.
 */
public final class BrainShot {
	/** Body → game time it was shot through the brain (the death that follows this tick is never answered by downing it). */
	private static final Map<LivingEntity, Long> SHOT = new WeakHashMap<>();

	private BrainShot() {
	}

	/** Whether {@code source}'s hit on {@code victim}, landed on {@code landed}, goes through the brain. */
	static boolean through(LivingEntity victim, DamageSource source, @Nullable BodyPart landed) {
		if (!HitRouting.headshot(victim, source, landed)) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		boolean bolt = direct instanceof AbstractArrow arrow && crossbow(arrow.getWeaponItem());
		return bolt || direct instanceof Projectile shot && !(direct instanceof AbstractArrow) && BladeBlood.bullet(shot);
	}

	private static boolean crossbow(@Nullable ItemStack weapon) {
		return weapon != null && weapon.getItem() instanceof CrossbowItem;
	}

	/** Notes {@code victim} was shot or struck through the brain now. */
	static void mark(LivingEntity victim) {
		SHOT.put(victim, victim.level().getGameTime());
	}

	/** Whether {@code entity} (not a player) was put down through the brain this tick, so it dies and isn't downed. */
	public static boolean killed(LivingEntity entity) {
		Long at = SHOT.get(entity);
		return !(entity instanceof Player) && at != null && at == entity.level().getGameTime();
	}

	/** A blunt blow of {@code by}'s broke {@code target}'s skull: it dies of it (a player is downed by it). */
	public static void skull(LivingEntity target, LivingEntity by) {
		if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || Downed.isDowned(target)) {
			return;
		}
		mark(target);
		DamageSource source = by instanceof ServerPlayer player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(by);
		target.setInvulnerableTime(0);
		target.hurtServer(level, source, target.getHealth() + target.getAbsorptionAmount() + 1.0F);
	}
}
