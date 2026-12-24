package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;

/**
 * Potions against the weather (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's Warmth and Ice Resistance, by Mikul,
 * written afresh on our body heat):
 * <ul>
 * <li>Ice Resistance keeps the cold off as Fire Resistance keeps the heat off ({@link BodyHeat#heatProof}): the air
 * can't push you colder than {@link BodyHeat#PROOF} below comfortable. Brewed from an awkward potion and packed ice.</li>
 * <li>Warmth takes {@link #WARMTH} of the cold off, never past comfortable, like a good coat. Brewed from an awkward
 * potion and a fire charge.</li>
 * </ul>
 * Both lengthen with redstone and go splash and lingering the usual ways; the recipes are data
 * ({@code recipe/brewing/}). Art: {@code tools/gen_cold_sweat.py}.
 */
public final class WeatherPotions {
	/** The potions' lengths (ticks): three minutes, eight with redstone. */
	static final int TICKS = 3 * 60 * 20, LONG_TICKS = 8 * 60 * 20;
	/** What Warmth takes off the cold, in body heat. */
	static final float WARMTH = 15.0F;

	public static Holder<MobEffect> ICE_RESISTANCE, WARMTH_EFFECT;
	public static Holder<Potion> ICE_RESISTANCE_POTION, LONG_ICE_RESISTANCE_POTION, WARMTH_POTION, LONG_WARMTH_POTION;

	private WeatherPotions() {
	}

	static void register() {
		ICE_RESISTANCE = effect("ice_resistance", new Effect(0x9FD9F2));
		WARMTH_EFFECT = effect("warmth", new Effect(0xF09A4A));
		ICE_RESISTANCE_POTION = potion("ice_resistance", "ice_resistance", new MobEffectInstance(ICE_RESISTANCE, TICKS));
		LONG_ICE_RESISTANCE_POTION = potion("long_ice_resistance", "ice_resistance", new MobEffectInstance(ICE_RESISTANCE, LONG_TICKS));
		WARMTH_POTION = potion("warmth", "warmth", new MobEffectInstance(WARMTH_EFFECT, TICKS));
		LONG_WARMTH_POTION = potion("long_warmth", "warmth", new MobEffectInstance(WARMTH_EFFECT, LONG_TICKS));
	}

	private static Holder<MobEffect> effect(String id, MobEffect effect) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosKitchen.id(id)), effect);
	}

	private static Holder<Potion> potion(String id, String name, MobEffectInstance effect) {
		return Registry.registerForHolder(BuiltInRegistries.POTION, JaymosKitchen.id(id), new Potion(name, effect));
	}

	/** {@code air} (the world's push on a body, in body heat) as these potions leave it on someone. */
	static float apply(net.minecraft.world.entity.player.Player player, float air) {
		if (WARMTH_EFFECT != null && air < 0.0F && player.hasEffect(WARMTH_EFFECT)) {
			air = Math.min(0.0F, air + WARMTH);
		}
		if (ICE_RESISTANCE != null && player.hasEffect(ICE_RESISTANCE)) {
			air = Math.max(air, -BodyHeat.PROOF);
		}
		return air;
	}

	/** The effects themselves do nothing each tick: {@link BodyHeat} reads them. */
	private static final class Effect extends MobEffect {
		Effect(int colour) {
			super(MobEffectCategory.BENEFICIAL, colour);
		}
	}
}
