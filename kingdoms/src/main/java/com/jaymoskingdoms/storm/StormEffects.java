package com.jaymoskingdoms.storm;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.spell_engine.api.effect.CustomStatusEffect;
import net.spell_engine.api.effect.InstantCast;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.registry.SpellRegistry;
import org.jspecify.annotations.Nullable;

/**
 * The storm's status effects beyond the shock: the Mage tree's (Charged Roll, Eye of the Storm, Storm Ward, Static Rain,
 * Galvanic Rush), the Amber Lightning Staff's Stored Charge and the relics' Static Charge and Storm Power. Ported from
 * Stormcaller's StormcallerEffects, StormWardEffect, GalvanicRush and StormcallerTrinkets (MIT, Drehverschluss); the
 * amounts are its config defaults. Spell Engine only.
 * <p>
 * Static Charge and Storm Power raise Spell Power's lightning spell power, which Spell Power registers in its own start:
 * their modifiers are looked up the first time they're used ({@link Boon}), not when they're made, so the order the mods
 * start in doesn't matter.
 */
public final class StormEffects {
	/** Eye of the Storm makes the next of these instant. */
	public static final TagKey<Spell> EYE_OF_THE_STORM_SPELLS = TagKey.create(SpellRegistry.KEY, StormSpells.id("eye_of_the_storm"));
	/** Static Rain's slow and Galvanic Rush's speed, a stage each (amplifier plus one). */
	static final double STATIC_RAIN_SLOW = 0.15, GALVANIC_SPEED = 0.05;
	/** Static Charge's lightning spell power and shock chance; Storm Power's lightning spell power. */
	static final float STATIC_CHARGE_POWER = 0.15F, STATIC_CHARGE_SHOCK = 0.05F, STORM_POWER_BOOST = 0.2F;
	/** Storm Ward's absorption, a stage. */
	static final float WARD_PER_STAGE = 2.0F;

	public static @Nullable Holder<MobEffect> CHARGED_ROLL, EYE_OF_THE_STORM, STORM_WARD, STATIC_RAIN, STORED_CHARGE, GALVANIC_RUSH,
		STATIC_CHARGE, STORM_POWER;

	private StormEffects() {
	}

	static void register() {
		CHARGED_ROLL = effect("charged_roll", new CustomStatusEffect(MobEffectCategory.BENEFICIAL, StormSpells.COLOR));
		EYE_OF_THE_STORM = effect("eye_of_the_storm", new CustomStatusEffect(MobEffectCategory.BENEFICIAL, 0xC8E6FF));
		STORM_WARD = effect("storm_ward", new Ward());
		STATIC_RAIN = effect("static_rain", new CustomStatusEffect(MobEffectCategory.HARMFUL, 0x7A8CB0)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, StormSpells.id("static_rain"), -STATIC_RAIN_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		STORED_CHARGE = effect("stored_charge", new CustomStatusEffect(MobEffectCategory.BENEFICIAL, 0xF2A93B));
		GALVANIC_RUSH = effect("galvanic_rush", new CustomStatusEffect(MobEffectCategory.BENEFICIAL, 0x8FB8FF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, StormSpells.id("galvanic_rush"), GALVANIC_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		STATIC_CHARGE = effect("static_charge", new Boon(STATIC_CHARGE_POWER, STATIC_CHARGE_SHOCK));
		STORM_POWER = effect("storm_power", new Boon(STORM_POWER_BOOST, 0.0F));
		InstantCast.register(EYE_OF_THE_STORM, EYE_OF_THE_STORM_SPELLS);
		StormShock.CHARGED_ROLL = CHARGED_ROLL;
	}

	private static Holder<MobEffect> effect(String name, MobEffect effect) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, StormSpells.id(name), effect);
	}

	/** Whether {@code entity} has {@code effect} (false while it isn't registered). */
	static boolean has(LivingEntity entity, @Nullable Holder<MobEffect> effect) {
		return effect != null && entity.hasEffect(effect);
	}

	/** Storm Ward: absorption, {@link #WARD_PER_STAGE} a stage, gone when the absorption is. Stormcaller's StormWardEffect. */
	private static final class Ward extends MobEffect {
		Ward() {
			super(MobEffectCategory.BENEFICIAL, 0x8FB8FF);
			// absorption is capped by this attribute
			addAttributeModifier(Attributes.MAX_ABSORPTION, StormSpells.id("storm_ward"), WARD_PER_STAGE, AttributeModifier.Operation.ADD_VALUE);
		}

		@Override
		public void onEffectStarted(LivingEntity entity, int amplifier) {
			super.onEffectStarted(entity, amplifier);
			entity.setAbsorptionAmount(Math.max(entity.getAbsorptionAmount(), WARD_PER_STAGE * (amplifier + 1)));
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return true;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
			return entity.getAbsorptionAmount() > 0.0F;
		}
	}

	/** A relic's boon: more lightning spell power (and shock chance), the power's modifier added once Spell Power is there. */
	private static final class Boon extends CustomStatusEffect {
		private final float power, shock;
		private boolean resolved;

		Boon(float power, float shock) {
			super(MobEffectCategory.BENEFICIAL, StormSpells.COLOR);
			this.power = power;
			this.shock = shock;
			if (shock > 0.0F) {
				addAttributeModifier(StormAttributes.SHOCK_CHANCE, StormSpells.id("static_charge_shock"), shock, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			}
		}

		private void resolve() {
			if (this.resolved) {
				return;
			}
			Holder<Attribute> lightning = StormSpells.lightningPower();
			if (lightning != null) {
				this.resolved = true;
				Identifier id = BuiltInRegistries.MOB_EFFECT.getKey(this);
				addAttributeModifier(lightning, id == null ? StormSpells.id("boon_power") : id, this.power, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			}
		}

		@Override
		public void addAttributeModifiers(AttributeMap attributes, int amplifier) {
			resolve();
			super.addAttributeModifiers(attributes, amplifier);
		}

		@Override
		public void createModifiers(int amplifier, java.util.function.BiConsumer<Holder<Attribute>, AttributeModifier> output) {
			resolve();
			super.createModifiers(amplifier, output);
		}
	}
}
