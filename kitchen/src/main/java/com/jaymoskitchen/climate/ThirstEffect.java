package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Random;

/**
 * Thirst, the water bar's Hunger (Andy, 2026-12-08: "make thirst a hunger like effect goten from bad water"). Bad water
 * dries you out as rotten flesh starves you: a drink of pond, swamp or foul water ({@link WaterQuality.Kind#foul}) gives
 * {@link #FOUL_TICKS} of it, of salty sea water {@link #SEA_TICKS}; clearer water never does. Drinks of the same water in a
 * row are one drink ({@link Thirst#drinkWater}). More bad water adds to what's left, up to {@link #MOST_TICKS}. While it
 * lasts you lose a point of water every ten seconds ({@link #DRAIN}, in {@link Thirst#second}), so a dirty bottle still
 * leaves you a little ahead; it wears off, or a drink of clean water ends it at once ({@link Thirst#quench}). The water
 * drops on the HUD go murky while it lasts ({@code ClimateHud}) and now and then you give a dry cough that anyone near
 * hears ({@link #COUGH_EVERY}). Iron Stomach never gets it; fire drinkers and the unthirsting never drink water at all.
 */
public final class ThirstEffect extends MobEffect {
	/** How long a drink of sea water, and of pond, swamp or foul water, makes you thirsty (ticks); the most it adds up to. */
	public static final int SEA_TICKS = 20 * 30, FOUL_TICKS = 20 * 45, MOST_TICKS = 20 * 120;
	/** Water lost a second while it lasts: a point every ten seconds. */
	static final float DRAIN = 0.1F;
	/** A dry cough rolls once in this many ticks on average: about once every 20 seconds. */
	static final int COUGH_EVERY = 20 * 20;

	public static Holder<MobEffect> THIRST;
	/** The dry cough: jaymoskitchen:climate.dry_cough ({@code tools/gen_cold_thirst_sounds.py}). */
	public static SoundEvent DRY_COUGH;

	private static final Random RANDOM = new Random();

	private ThirstEffect() {
		super(MobEffectCategory.HARMFUL, 0x8C7A4B);
	}

	static void register() {
		THIRST = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
				ResourceKey.create(Registries.MOB_EFFECT, JaymosKitchen.id("thirst")), new ThirstEffect());
		Identifier cough = JaymosKitchen.id("climate.dry_cough");
		DRY_COUGH = Registry.register(BuiltInRegistries.SOUND_EVENT, cough, SoundEvent.createVariableRangeEvent(cough));
	}

	/** How long a drink of water whose own chance is {@code base} ({@link WaterQuality.Kind}) makes you thirsty (ticks); 0 for none. */
	static int ticksFor(float base) {
		if (base >= WaterQuality.FOUL_FROM) {
			return FOUL_TICKS;
		}
		return base == WaterQuality.Kind.SEA.chance ? SEA_TICKS : 0;
	}

	/** A drink of untreated water whose own chance is {@code base}: thirst on top of what's left of it, if it's bad water. */
	static void give(ServerPlayer player, float base) {
		int ticks = ticksFor(base);
		if (ticks <= 0 || Thirst.ironGut(player) || Thirst.fireDrinker(player)) {
			return;
		}
		MobEffectInstance now = player.getEffect(THIRST);
		int left = now == null ? 0 : now.getDuration();
		player.addEffect(new MobEffectInstance(THIRST, Math.min(MOST_TICKS, left + ticks), 0));
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int tickCount, int amplifier) {
		return true;
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		if (entity instanceof Player && !entity.isUnderWater() && RANDOM.nextInt(COUGH_EVERY) == 0) {
			// a dry, hacking cough from a parched throat, heard by anyone near
			level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), DRY_COUGH, SoundSource.PLAYERS,
				0.8F, 0.92F + RANDOM.nextFloat() * 0.16F);
		}
		return true;
	}
}
