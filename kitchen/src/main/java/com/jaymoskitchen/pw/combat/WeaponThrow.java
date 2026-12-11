package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.armory.ThrownWeapon;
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
 * Mid-fight weapon throw (Q in combat mode), Kitchen's port of Powers' (Andy's Vanilla+ pick, 2026-12-11: "add it"): any
 * player can hurl the melee weapon in their hand, leaving them empty-handed until they pick it back up where it lies or
 * pull it out of whoever it stuck in ({@link ThrownWeapon}). Holding Q winds it back further: harder and faster.
 * <p>
 * Vanilla+ has no Thrower perk and no Strength levels (Kingdoms), so every throw is Powers' untrained one: wider and
 * weaker with a heavy two-handed weapon or a polearm.
 */
public final class WeaponThrow {
	/** Damage share of a weapon's swing damage (one-handed vs heavy two-handed/polearm). */
	static final float DAMAGE_LIGHT = 0.60F, DAMAGE_HEAVY = 0.48F;
	/** Throw speed (blocks/tick), light vs heavy weapons. */
	static final float SPEED_LIGHT = 1.25F, SPEED_HEAVY = 0.95F;
	/** Projectile inaccuracy (degrees), light vs heavy weapons. */
	static final float SPREAD_LIGHT = 4.5F, SPREAD_HEAVY = 7.5F;
	/** A full wind-up (0..1) adds up to this share of damage and of speed. */
	static final float CHARGE_DAMAGE = 0.20F, CHARGE_SPEED = 0.25F;

	/** Client to server: Q let go in combat mode after winding up {@code charge} (0..1). */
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
		ServerPlayNetworking.registerGlobalReceiver(Throw.TYPE, (payload, ctx) -> hurl(ctx.player(), payload.charge()));
	}

	/** Whether {@code stack} is a melee weapon that can be hurled mid-fight with Q. */
	public static boolean throwable(ItemStack stack) {
		return !stack.isEmpty() && Armed.kind(stack) != null;
	}

	private static void hurl(ServerPlayer player, float rawCharge) {
		if (player.isSpectator() || CombatMode.cantFight(player) || !CombatStance.on(player) || player.isUsingItem()) {
			return;
		}
		ItemStack main = player.getMainHandItem();
		if (!throwable(main) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		float charge = KMth.clamp(rawCharge, 0.0F, 1.0F);
		Armed.Kind kind = Armed.kind(main);
		boolean heavy = kind == Armed.Kind.TWO_HAND || kind == Armed.Kind.POLE;

		double swing = main.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.compute(Attributes.ATTACK_DAMAGE, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE), EquipmentSlot.MAINHAND);
		if (swing < 2.0) {
			swing = 4.0;
		}
		float damage = (float) swing * (heavy ? DAMAGE_HEAVY : DAMAGE_LIGHT) * (1.0F + charge * CHARGE_DAMAGE);
		float speed = (heavy ? SPEED_HEAVY : SPEED_LIGHT) * (1.0F + charge * CHARGE_SPEED);
		float inaccuracy = heavy ? SPREAD_HEAVY : SPREAD_LIGHT;

		if (!player.hasInfiniteMaterials() && main.isDamageableItem() && !main.nextDamageWillBreak()) {
			main.hurtWithoutBreaking(1, player);
		}
		ItemStack weapon = player.hasInfiniteMaterials() ? main.copyWithCount(1) : main.consumeAndReturn(1, player);
		if (weapon.isEmpty()) {
			return;
		}

		ThrownWeapon thrown = Projectile.spawnProjectileFromRotation((l, owner, stack) -> new ThrownWeapon(l, owner, stack),
			level, weapon, player, 0.0F, speed, inaccuracy);
		thrown.hurled(damage);
		if (player.hasInfiniteMaterials()) {
			thrown.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.awardStat(Stats.ITEM_USED.get(weapon.getItem()));
		level.playSound(null, thrown, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, heavy ? 0.78F : 1.0F);
		BladeSounds.swing(level, player.getEyePosition(), heavy ? BladeSounds.HEAVY : BladeSounds.MEDIUM, 0.85F, heavy ? 0.9F : 1.15F);
	}
}
