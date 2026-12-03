package com.jaymospowers.rig;

import com.jaymospowers.compat.BetterCombatWeapons;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;

/**
 * The Octo Core's arms with what's in the hold's weapon slot ({@link RigOctoWork#WEAPON}; Andy's picks D1 and D3 from
 * Adventurer's Harness, our own code).
 * <ul>
 * <li><b>Arms wield your weapon</b> (D1): with a weapon there, Arm Watch and the flurry strike with it. Each blow is
 * scaled by how much harder the weapon hits than a bare claw ({@link #CLAW_BLOW}, never softer), its enchantments add
 * to it and take hold as they would from your hand (fire, knockback and the rest), it wears down a point a blow, and a
 * longer weapon lengthens their reach. With nothing there, the claws strike as they always have. The upper left claw
 * carries it (client RigOctoClient).</li>
 * <li><b>Shield arm</b> (D3): with a shield there instead, the lower left arm holds it up over your back, and a blow
 * from behind or beside you ({@link #SHIELD_FRONT}) lands on it instead: it costs a little charge and wears the shield as
 * a block would. Not while the lower arms carry you on the arm walk, and never what gets past shields anyway.</li>
 * </ul>
 */
public final class RigOctoWield {
	/** What a bare claw's blow is worth (Arm Watch's own): a weapon scales the arms' blows by its damage over this. */
	static final float CLAW_BLOW = RigOcto.WATCH_DAMAGE;
	/** The reach a weapon has to pass before it lengthens the arms' (a hand's, blocks). */
	static final double HAND_REACH = 3.0;
	/** The shield arm: blows from where the look (flat) and the way to the blow meet under this (cosine) are its; a block's charge. */
	static final double SHIELD_FRONT = 0.3;
	static final int SHIELD_COST = 3;

	private RigOctoWield() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player) || !shieldBlocks(player, source, amount));
	}

	/** What's in the weapon slot of {@code player}'s worn Octo Core (a copy; empty with none). */
	public static ItemStack held(Player player) {
		ItemStack core = Rig.core(player);
		return RigOcto.is(core) ? RigOctoWork.hold(core).get(RigOctoWork.WEAPON) : ItemStack.EMPTY;
	}

	/** Whether {@code stack} is a shield (it blocks and isn't made to hit with). */
	public static boolean isShield(ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.BLOCKS_ATTACKS) && !stack.has(DataComponents.WEAPON);
	}

	/** Whether the arms wield {@code stack} to strike with: anything in the weapon slot but a shield. */
	public static boolean wields(ItemStack stack) {
		return !stack.isEmpty() && !isShield(stack) && RigOctoWork.isWeapon(stack);
	}

	/** The damage {@code weapon} does in a hand (a bare fist is 1). */
	static float damage(ItemStack weapon) {
		ItemAttributeModifiers modifiers = weapon.get(DataComponents.ATTRIBUTE_MODIFIERS);
		return modifiers == null ? 1.0F : (float)modifiers.compute(Attributes.ATTACK_DAMAGE, 1.0, EquipmentSlot.MAINHAND);
	}

	/** {@code base} (an arm's reach, blocks) lengthened by however much the wielded weapon reaches past a hand. */
	static double reach(Player player, double base) {
		ItemStack weapon = held(player);
		if (!wields(weapon)) {
			return base;
		}
		double reach = BetterCombatWeapons.reach(player, weapon);
		if (reach <= 0.0) {
			AttackRange range = weapon.get(DataComponents.ATTACK_RANGE);
			reach = range != null ? range.effectiveMaxRange(player) : HAND_REACH;
		}
		return base + Math.max(0.0, reach - HAND_REACH);
	}

	/**
	 * An arm's blow of {@code damage} on {@code e}: with a weapon in the hold, struck with it (its damage, enchantments and
	 * wear); without, the bare claw.
	 */
	static void strike(ServerPlayer player, LivingEntity e, float damage) {
		ServerLevel level = player.level();
		DamageSource source = level.damageSources().playerAttack(player);
		// an arm is its own blow, not the one you just landed
		e.setInvulnerableTime(0);
		ItemStack core = Rig.core(player);
		NonNullList<ItemStack> items = RigOcto.is(core) ? RigOctoWork.hold(core) : null;
		ItemStack weapon = items == null ? ItemStack.EMPTY : items.get(RigOctoWork.WEAPON);
		if (!wields(weapon)) {
			e.hurtServer(level, source, damage);
			return;
		}
		float amount = damage * Math.max(1.0F, damage(weapon) / CLAW_BLOW);
		amount = EnchantmentHelper.modifyDamage(level, weapon, e, source, amount);
		if (!e.hurtServer(level, source, amount)) {
			return;
		}
		EnchantmentHelper.doPostAttackEffectsWithItemSource(level, e, source, weapon);
		if (player.isCreative() || player.containerMenu instanceof RigOctoHoldMenu) {
			// (the open hold would write its own copy back over the wear)
			return;
		}
		weapon.hurtAndBreak(1, level, player, broken -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_BREAK.value(),
			SoundSource.PLAYERS, 0.8F, 0.9F));
		items.set(RigOctoWork.WEAPON, weapon);
		RigOctoWork.setHold(core, items);
	}

	/** Whether the shield arm takes this blow on its shield (and so {@code player} takes none of it). */
	private static boolean shieldBlocks(ServerPlayer player, DamageSource source, float amount) {
		if (amount <= 0.0F || !RigOcto.out(player) || RigOcto.walking(player) || player.isSpectator() || source.is(DamageTypeTags.BYPASSES_SHIELD)
			|| player.containerMenu instanceof RigOctoHoldMenu) {
			return false;
		}
		Vec3 from = source.getSourcePosition();
		if (from == null) {
			return false;
		}
		ItemStack core = Rig.core(player);
		NonNullList<ItemStack> items = RigOcto.is(core) ? RigOctoWork.hold(core) : null;
		ItemStack shield = items == null ? ItemStack.EMPTY : items.get(RigOctoWork.WEAPON);
		if (!isShield(shield)) {
			return false;
		}
		// only what comes from behind or beside: in front, you can see it coming
		Vec3 to = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 facing = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		if (to.lengthSqr() < 1.0E-4 || to.normalize().dot(facing) >= SHIELD_FRONT) {
			return false;
		}
		if (!Rig.spend(player, SHIELD_COST)) {
			return false;
		}
		ServerLevel level = player.level();
		if (!player.isCreative()) {
			shield.hurtAndBreak(1 + Mth.floor(amount), level, player, broken -> level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 0.8F, 1.0F));
			items.set(RigOctoWork.WEAPON, shield);
			RigOctoWork.setHold(core, items);
		}
		level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F,
			0.9F + player.getRandom().nextFloat() * 0.2F);
		return true;
	}
}
