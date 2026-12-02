package com.jaymoskitchen.mythos;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * The boldness effect: a short resistance to being overcome, drunk on wine before a fight.
 *
 * <p>Golden colour (0xDAA520, goldenrod) — fitting for wine courage. While active,
 * the entity gains brief resistance (1-second Resistance I refreshed each second),
 * making it tougher to bring down in the first moments of a fight.
 */
final class BoldnessEffect extends MobEffect {
	/** The holder for the boldness effect (set by {@link #register}). */
	public static Holder<MobEffect> BOLDNESS;

	private BoldnessEffect() {
		super(MobEffectCategory.BENEFICIAL, 0xDAA520);
	}

	static void register() {
		BOLDNESS = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
				ResourceKey.create(Registries.MOB_EFFECT, JaymosKitchen.id("boldness")),
				new BoldnessEffect());
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int tickCount, int amplifier) {
		// Tick every 20th tick (once per second)
		return tickCount % 20 == 0;
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		// Give brief resistance: 20 ticks (1 second) of Resistance I, refreshed each second.
		// This makes the player briefly tougher while the boldness is active.
		entity.addEffect(new MobEffectInstance(
				net.minecraft.world.effect.MobEffects.RESISTANCE, 20, amplifier));
		return true;
	}
}
