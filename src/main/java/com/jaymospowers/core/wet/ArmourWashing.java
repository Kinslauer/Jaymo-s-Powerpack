package com.jaymospowers.core.wet;

import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.blood.Bloodied;
import com.jaymospowers.core.wounds.RagWashing;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "make it so only shift click equips the armor, otherwise you can use it on water like rags, and there should be
 * splashing animations as the item is dipped in the water while the character kneels or bends over depending on the
 * water's height".
 * <ul>
 * <li><b>Putting it on:</b> using a piece of armour (anything worn on the head, body, legs or feet that goes on with a
 * right click) puts it on only while sneaking. The inventory's armour slots and dispensers are as they were.</li>
 * <li><b>Washing it:</b> without sneaking, standing in water or facing it ({@link RagWashing#canWash}, as rags wash), hold
 * use to wash the piece in your hand. It's dipped into the water every {@link #DIP_TICKS}, a splash each time, and each
 * dip takes {@link #DIP_WASH} grime ({@link ArmourGrime}) and blood ({@link Bloodied}) off, until it's clean. The bar
 * shows how clean it is; let go and the piece keeps what was washed off.</li>
 * <li><b>How it looks</b> (the client's {@code WashPose}): with the water's top low (at the feet, or below them from the
 * bank) you go down on one knee and reach down into it; deeper, wading, you bend over from the hips; at the chest you
 * stay upright. {@link #surfaceAbove} is that height, worked out the same on both sides.</li>
 * </ul>
 * A dirty piece used on a water cauldron is still rinsed clean at once ({@link ArmourGrime}).
 */
public final class ArmourWashing {
	/** Washing is a held use this long (ticks); it ends when you let go, sneak, leave the water or the piece is clean. */
	public static final int USE_TICKS = 72000;
	/** One dip into the water every this many ticks, at the bottom of it halfway through each ({@link #dipping}). */
	public static final int DIP_TICKS = 20, DIP_BOTTOM = DIP_TICKS / 2;
	/** Grime and blood each dip washes off ({@link ArmourGrime#MAX} is filthy: five dips). */
	static final int DIP_WASH = 20;
	/** Water in front of you, wading: how far ahead of your feet the dip goes in (blocks). */
	static final double AHEAD = 0.7;
	/** How far up from a water block we look for its top. */
	static final int MOST_DEPTH = 4;

	private ArmourWashing() {
	}

	/** Whether {@code stack} is armour that goes on with a right click (head, body, legs or feet). */
	public static boolean washable(ItemStack stack) {
		Equippable equippable = stack.isEmpty() ? null : stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.swappable() && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
	}

	/** Whether {@code stack} has grime or blood on it to wash off. */
	public static boolean dirty(ItemStack stack) {
		return ArmourGrime.grime(stack) != null || Charred.of(stack) > 0 || Bloodied.blood(stack) != null;
	}

	/** Whether {@code body} is washing a piece of armour just now (seen the same on every side: the held use is synced). */
	public static boolean washing(LivingEntity body) {
		return body instanceof Player && body.isUsingItem() && washable(body.getUseItem());
	}

	/**
	 * A right click with armour ({@code Equippable#swapWithEquipmentSlot}, both sides): sneaking, null (put it on, as
	 * vanilla does). Otherwise it doesn't go on: in or facing water a dirty piece starts washing; anything else is a pass,
	 * with a word on the server saying how to put it on.
	 */
	public static @Nullable InteractionResult rightClick(ItemStack stack, Player player) {
		if (player.isShiftKeyDown() || player.isSpectator()) {
			return null;
		}
		InteractionHand hand = player.getItemInHand(InteractionHand.MAIN_HAND) == stack ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		if (RagWashing.canWash(player) && dirty(stack)) {
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (player instanceof ServerPlayer server) {
			server.sendOverlayMessage(Component.translatable(RagWashing.canWash(player) ? "message.jaymospowers.armour_wash.clean"
				: "message.jaymospowers.armour_wash.sneak_to_wear").withStyle(ChatFormatting.GRAY));
		}
		return InteractionResult.PASS;
	}

	/** How far into the current dip a body washing {@code ticks} ticks is: 0 lifted out, 1 at the bottom, in the water. */
	public static float dipping(float ticks) {
		return 0.5F - 0.5F * Mth.cos(ticks * Mth.TWO_PI / DIP_TICKS);
	}

	/** Each tick of a held piece being washed (the {@code Item} mixin's {@code onUseTick}). */
	public static void washTick(Level level, LivingEntity entity, ItemStack stack) {
		if (level.isClientSide() || !(entity instanceof ServerPlayer player) || !(level instanceof ServerLevel server)) {
			return;
		}
		if (!RagWashing.canWash(player) || player.isShiftKeyDown() || stack.isEmpty()) {
			player.stopUsingItem();
			return;
		}
		int used = player.getTicksUsingItem();
		Vec3 spot = spot(player);
		if (used % DIP_TICKS == DIP_BOTTOM) {
			// the bottom of the dip: in it goes, a splash, and some of the dirt comes off
			ArmourGrime.Grime grime = ArmourGrime.grime(stack);
			boolean muddy = grime != null && grime.muddiness() >= 0.5F;
			ArmourGrime.clean(stack, DIP_WASH);
			if (spot != null) {
				server.sendParticles(ParticleTypes.SPLASH, spot.x, spot.y + 0.05, spot.z, 10, 0.25, 0.05, 0.25, 0.08);
				server.sendParticles(ParticleTypes.BUBBLE, spot.x, spot.y - 0.15, spot.z, 3, 0.15, 0.05, 0.15, 0.02);
				if (muddy) {
					server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState()), spot.x, spot.y, spot.z, 3,
						0.2, 0.05, 0.2, 0.02);
				}
			}
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.3F,
				1.1F + server.getRandom().nextFloat() * 0.4F);
		} else if (used % DIP_TICKS == 0 && used > 0 && spot != null) {
			// lifted out: water running off it
			server.sendParticles(ParticleTypes.FALLING_WATER, spot.x, spot.y + 0.45, spot.z, 4, 0.15, 0.1, 0.15, 0.0);
		}
		if (!dirty(stack)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.armour_wash.washed", stack.getHoverName())
				.withStyle(ChatFormatting.GREEN));
			player.stopUsingItem();
			return;
		}
		if (used % 2 == 0) {
			// how clean it is, eased toward the next dip's share
			int left = Math.max(Math.max(amount(ArmourGrime.grime(stack)), Charred.of(stack)), blood(stack));
			float toward = ((used - DIP_BOTTOM) % DIP_TICKS + DIP_TICKS) % DIP_TICKS / (float) DIP_TICKS;
			float fill = 1.0F - Math.max(0.0F, left - DIP_WASH * toward) / ArmourGrime.MAX;
			HudBar.hold(player, "armour_wash", Mth.clamp(fill, 0.0F, 1.0F), HudBar.AQUA, Component.translatable("bar.jaymospowers.armour_wash"), true);
		}
	}

	private static int amount(ArmourGrime.@Nullable Grime grime) {
		return grime == null ? 0 : grime.amount();
	}

	private static int blood(ItemStack stack) {
		Bloodied.Blood blood = Bloodied.blood(stack);
		return blood == null ? 0 : blood.amount();
	}

	/**
	 * Where {@code player} dips what they wash: the top of the water just ahead of them when they stand in it, or of the
	 * water they face (within {@link RagWashing#WASH_REACH}). Null if there's none. The same on both sides.
	 */
	public static @Nullable Vec3 spot(Player player) {
		Level level = player.level();
		double x, z;
		BlockPos at;
		if (player.isInWater()) {
			Vec3 look = player.getLookAngle();
			double flat = Math.sqrt(look.x * look.x + look.z * look.z);
			x = player.getX() + (flat < 1.0E-4 ? 0.0 : look.x / flat * AHEAD);
			z = player.getZ() + (flat < 1.0E-4 ? 0.0 : look.z / flat * AHEAD);
			at = BlockPos.containing(x, player.getY() + 0.1, z);
			if (!level.getFluidState(at).is(FluidTags.WATER)) {
				x = player.getX();
				z = player.getZ();
				at = BlockPos.containing(x, player.getY() + 0.1, z);
			}
		} else {
			HitResult hit = player.pick(RagWashing.WASH_REACH, 0.0F, true);
			if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
				return null;
			}
			x = hit.getLocation().x;
			z = hit.getLocation().z;
			at = block.getBlockPos();
		}
		if (!level.getFluidState(at).is(FluidTags.WATER)) {
			return null;
		}
		for (int i = 0; i < MOST_DEPTH && level.getFluidState(at.above()).is(FluidTags.WATER); i++) {
			at = at.above();
		}
		FluidState top = level.getFluidState(at);
		return new Vec3(x, at.getY() + top.getHeight(level, at), z);
	}

	/** How high the water's top is over {@code player}'s feet (blocks; below them from a bank), or NaN with no water. */
	public static float surfaceAbove(Player player) {
		Vec3 spot = spot(player);
		return spot == null ? Float.NaN : (float) (spot.y - player.getY());
	}
}
