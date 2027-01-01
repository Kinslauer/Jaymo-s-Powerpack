package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.gear.GearSalvage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A town smith takes a stack apart for a few coppers (Andy's salvage picks, 2026-12-23, after the Salvage Workbench: the idea
 * only). Sneak and use an armourer, weaponsmith or toolsmith ({@link GearSalvage#smithy}) with anything Jaymo's Powers'
 * Deconstruct takes apart in the main hand: the smith takes the whole stack apart at {@link #SMITH_SHARE} of what went in and
 * keeps {@link #CUT} of the parts, so you get back more than an untrained hand (half) and less than a seasoned Tinkerer or a
 * Salvager. The work costs {@link #BITS_FIRST} copper bits and one more for every {@link #PER_BIT} in the stack. Enchantments
 * go onto a plain book from your pack, as with Deconstruct; named, enchanted or found-quality pieces ask first. Worn-out
 * metal gear still melts down and found gear is still reforged ({@link GearSalvage}). Nothing without Powers.
 */
public final class SmithTakesApart {
	/** The share of what went in that a smith gets out of a thing, before their cut. */
	static final float SMITH_SHARE = 0.9F;
	/** The share of the parts the smith keeps. */
	static final float CUT = 0.2F;
	/** Copper bits for the work: a few for any stack, one more for every {@link #PER_BIT} things in it. */
	static final int BITS_FIRST = 2, PER_BIT = 16;

	private static boolean looked;
	/** Powers' {@code Deconstruct.can(ItemStack, boolean)} and {@code Deconstruct.takeApart(ServerPlayer, ItemStack, float)}. */
	private static @Nullable MethodHandle can, takeApart;

	private SmithTakesApart() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> deconstruct = Class.forName("com.jaymospowers.bits.Deconstruct");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			can = lookup.findStatic(deconstruct, "can", MethodType.methodType(boolean.class, ItemStack.class, boolean.class));
			takeApart = lookup.findStatic(deconstruct, "takeApart", MethodType.methodType(List.class, ServerPlayer.class, ItemStack.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			can = null;
			takeApart = null;
		}
	}

	/** Whether a smith can take {@code stack} apart (Powers' Deconstruct knows it). */
	public static boolean can(ItemStack stack) {
		look();
		if (can == null || takeApart == null || stack.isEmpty()) {
			return false;
		}
		try {
			return (boolean)can.invoke(stack, false);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Copper bits the smith asks to take apart {@code count} things. */
	static int bits(int count) {
		return BITS_FIRST + count / PER_BIT;
	}

	/** The smith takes apart the stack in {@code player}'s main hand, if they can pay (the caller has checked {@link #can}). */
	@SuppressWarnings("unchecked")
	public static void serve(ServerPlayer player, Villager smith) {
		ItemStack held = player.getMainHandItem();
		long milli = (long)bits(held.getCount()) * Currency.BIT.base;
		Component price = Currencies.amount(Currencies.owe(Currencies.at(player.level(), smith.blockPosition()), milli));
		if (!Money.canPay(player, milli)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.take_apart_cost", held.getHoverName(), price));
			return;
		}
		if (GearSalvage.precious(held) && !GearSalvage.confirmed(player, held)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.take_apart_confirm", held.getHoverName()));
			return;
		}
		List<ItemStack> back;
		ItemStack taken = held.copy();
		try {
			back = (List<ItemStack>)takeApart.invoke(player, taken, SMITH_SHARE * (1.0F - CUT));
		} catch (Throwable e) {
			return;
		}
		if (!Money.charge(player, milli)) {
			return;
		}
		held.setCount(0);
		for (ItemStack part : back) {
			if (!player.getInventory().add(part)) {
				player.drop(part, false, Prediction.SERVER_ONLY);
			}
		}
		player.level().playSound(null, smith.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.NEUTRAL, 0.7F, 1.0F);
		player.sendOverlayMessage(back.isEmpty() ? Component.translatable("message.jaymoskingdoms.salvage.nothing")
			: Component.translatable("message.jaymoskingdoms.salvage.taken_apart", taken.getCount(), taken.getHoverName(), price));
	}
}
