package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.TreeLocks;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * Mid-fight weapon throw (Q in combat mode): any player can hurl their equipped melee weapon out of their hand, leaving
 * them empty-handed until they pick it back up where it sticks ({@link ThrownWeapon}).
 * <p>
 * Players with the {@link TreeLocks#THROWER} perk and higher Strength deal more damage, throw faster and flatter at
 * range, and keep tight accuracy across heavier two-handed and polearm weapons.
 */
public final class WeaponThrow {
	/** Strength's top level in Kingdoms, matching {@code armory.ThrowPower}. */
	static final float TOP_STRENGTH = 25.0F;
	/** Base damage share of a weapon's swing damage (one-handed vs heavy two-handed/polearm) for an untrained thrower. */
	static final float BASE_DAMAGE_LIGHT = 0.60F, BASE_DAMAGE_HEAVY = 0.48F;
	/** Extra damage share added by the Thrower perk (light vs heavy) and by full Strength. */
	static final float PERK_DAMAGE_LIGHT = 0.30F, PERK_DAMAGE_HEAVY = 0.38F, STRENGTH_DAMAGE = 0.25F;
	/** Base throw speed (blocks/tick) for light vs heavy weapons, plus Thrower perk and Strength bonuses. */
	static final float BASE_SPEED_LIGHT = 1.25F, BASE_SPEED_HEAVY = 0.95F;
	static final float PERK_SPEED_LIGHT = 0.50F, PERK_SPEED_HEAVY = 0.60F, STRENGTH_SPEED = 0.30F;
	/** Projectile inaccuracy (degrees): wide when untrained (especially on heavy weapons), tight with Thrower. */
	static final float BASE_SPREAD_LIGHT = 4.5F, BASE_SPREAD_HEAVY = 7.5F;
	static final float PERK_SPREAD_LIGHT = 0.8F, PERK_SPREAD_HEAVY = 1.5F;
	/** Wind-up charge (0..1) scales damage up to +20% and speed up to +25%. */
	static final float CHARGE_DAMAGE = 0.20F, CHARGE_SPEED = 0.25F;

	/** Client to server: Q released in combat mode after winding up {@code charge} (0..1). */
	public record Throw(float charge) implements CustomPacketPayload {
		public static final Type<Throw> TYPE = new Type<>(JaymosPowers.id("weapon_throw"));
		public static final StreamCodec<ByteBuf, Throw> CODEC = ByteBufCodecs.FLOAT.map(Throw::new, Throw::charge);

		@Override
		public Type<Throw> type() {
			return TYPE;
		}
	}

	private WeaponThrow() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Throw.TYPE, Throw.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Throw.TYPE, (payload, ctx) -> {
			if (!ctx.player().isUsingItem()) {
				hurl(ctx.player(), payload.charge());
			}
		});
	}

	/** Whether {@code stack} is a melee weapon that can be hurled mid-fight with Q. */
	public static boolean throwable(ItemStack stack) {
		return !stack.isEmpty() && Armed.kind(stack) != null;
	}

	/**
	 * {@code player} hurls the melee weapon in their main hand, wound up {@code rawCharge} (0..1): the Q throw, and the
	 * Arsenal's Close stance F + left click ({@code ArsenalClose}). The thrown weapon, or null if none went (not in combat
	 * mode, nothing throwable in hand). Whoever calls it says whether it may come back.
	 */
	public static @org.jspecify.annotations.Nullable ThrownWeapon hurl(ServerPlayer player, float rawCharge) {
		if (player.isSpectator() || ComboClashCompat.cantFight(player) || !CombatStance.on(player)) {
			return null;
		}
		ItemStack main = player.getMainHandItem();
		if (!throwable(main) || !(player.level() instanceof ServerLevel level)) {
			return null;
		}
		float charge = Mth.clamp(rawCharge, 0.0F, 1.0F);
		boolean skilled = TreeLocks.has(player, TreeLocks.THROWER);
		float str = Mth.clamp(KingdomsCompat.strengthLevel(player) / TOP_STRENGTH, 0.0F, 1.0F);
		Armed.Kind kind = Armed.kind(main);
		boolean heavy = kind == Armed.Kind.TWO_HAND || kind == Armed.Kind.POLE;

		double swing = main.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.compute(Attributes.ATTACK_DAMAGE, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE), EquipmentSlot.MAINHAND);
		if (swing < 2.0) {
			swing = 4.0;
		}

		float damageShare = (heavy ? BASE_DAMAGE_HEAVY : BASE_DAMAGE_LIGHT)
			+ (skilled ? (heavy ? PERK_DAMAGE_HEAVY : PERK_DAMAGE_LIGHT) : 0.0F)
			+ str * STRENGTH_DAMAGE;
		float damage = (float)swing * damageShare * (1.0F + charge * CHARGE_DAMAGE);

		float speed = ((heavy ? BASE_SPEED_HEAVY : BASE_SPEED_LIGHT)
			+ (skilled ? (heavy ? PERK_SPEED_HEAVY : PERK_SPEED_LIGHT) : 0.0F)
			+ str * STRENGTH_SPEED) * (1.0F + charge * CHARGE_SPEED);

		float baseSpread = skilled ? (heavy ? PERK_SPREAD_HEAVY : PERK_SPREAD_LIGHT) : (heavy ? BASE_SPREAD_HEAVY : BASE_SPREAD_LIGHT);
		float inaccuracy = baseSpread * (1.0F - 0.45F * str);

		if (!player.hasInfiniteMaterials() && main.isDamageableItem() && !main.nextDamageWillBreak()) {
			main.hurtWithoutBreaking(1, player);
		}
		ItemStack weapon = player.hasInfiniteMaterials() ? main.copyWithCount(1) : main.consumeAndReturn(1, player);
		if (weapon.isEmpty()) {
			return null;
		}

		ThrownWeapon thrown = Projectile.spawnProjectileFromRotation((l, owner, stack) -> new ThrownWeapon(l, owner, stack),
			level, weapon, player, 0.0F, speed, inaccuracy);
		thrown.hurled(damage, false);
		if (player.hasInfiniteMaterials()) {
			thrown.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.awardStat(Stats.ITEM_USED.get(weapon.getItem()));
		level.playSound(null, thrown, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, heavy ? 0.78F : 1.0F);
		BladeSounds.swing(level, player.getEyePosition(), heavy ? BladeSounds.HEAVY : BladeSounds.MEDIUM, 0.85F, heavy ? 0.9F : 1.15F);
		return thrown;
	}
}
