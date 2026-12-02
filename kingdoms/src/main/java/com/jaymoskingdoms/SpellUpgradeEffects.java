package com.jaymoskingdoms;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.spell_engine.api.effect.InstantCast;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_power.api.SpellPower;
import net.spell_power.api.SpellSchools;
import net.spell_power.api.statuseffects.SpellVulnerabilityStatusEffect;
import org.jspecify.annotations.Nullable;

/**
 * The status effects the class trees' spell upgrades lay ({@link SpellUpgrades}; their spells name them by id). Made only
 * when Spell Engine is there ({@link RpgSeriesGate}), as nothing else casts the spells. Our own numbers and names:
 * <ul>
 * <li>Phase Shift: for a breath after a dodge no blow lands (all but what nothing stops, the void).</li>
 * <li>Arcane slow and Blizzard's slow: stacking slows. Arcane speed (Beam Propulsion), Blazing Speed and Nimble Shield
 * (which undoes Frost Shield's half-pace): quicker feet.</li>
 * <li>Arcane Exposure, scorched (fire vulnerability) and Winter's Chill: Spell Power's school vulnerabilities, a stack at a
 * time.</li>
 * <li>Presence of Mind and Arctic Reflex: the next arcane or frost spell casts at once (Spell Engine's instant cast); the
 * stash that lays them is used up by that cast.</li>
 * <li>The wards (arcane, flame, frost): golden hearts that soak blows, gone when they are spent or the ward ends. Hearts
 * from food stay Hearty Meals' to give; these are absorption, as a golden apple's are.</li>
 * </ul>
 */
public final class SpellUpgradeEffects {
	/** Each ward level's golden hearts' worth (half-hearts). */
	static final float WARD_PER_LEVEL = 2.0F;

	public static @Nullable Holder<MobEffect> PHASE_SHIFT;

	private SpellUpgradeEffects() {
	}

	static void init() {
		PHASE_SHIFT = register("phase_shift", new Plain(MobEffectCategory.BENEFICIAL, 0x9C8CFF));
		register("arcane_slow", new Plain(MobEffectCategory.HARMFUL, 0xC890FF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("arcane_slow"), -0.10, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("arcane_exposure", new SpellVulnerabilityStatusEffect(MobEffectCategory.HARMFUL, 0x9C8CFF)
			.setVulnerability(SpellSchools.ARCANE, new SpellPower.Vulnerability(0.02F, 0.0F, 0.0F)));
		register("arcane_speed", new Plain(MobEffectCategory.BENEFICIAL, 0xB0A0FF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("arcane_speed"), 0.08, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)
			.addAttributeModifier(Attributes.JUMP_STRENGTH, JaymosKingdoms.id("arcane_speed"), 0.08, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		Holder<MobEffect> presence = register("presence_of_mind", new Plain(MobEffectCategory.BENEFICIAL, 0xD0B8FF));
		register("arcane_ward", new Ward(0x9C8CFF));
		register("flame_ward", new Ward(0xFF8A33));
		register("frost_ward", new Ward(0x99D6FF));
		register("fire_vulnerability", new SpellVulnerabilityStatusEffect(MobEffectCategory.HARMFUL, 0xFF6A1A)
			.setVulnerability(SpellSchools.FIRE, new SpellPower.Vulnerability(0.05F, 0.0F, 0.0F)));
		register("blazing_speed", new Plain(MobEffectCategory.BENEFICIAL, 0xFFA040)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("blazing_speed"), 0.4, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("winters_chill", new SpellVulnerabilityStatusEffect(MobEffectCategory.HARMFUL, 0x99D6FF)
			.setVulnerability(SpellSchools.FROST, new SpellPower.Vulnerability(0.0F, 0.0F, 0.10F)));
		Holder<MobEffect> reflex = register("arctic_reflex", new Plain(MobEffectCategory.BENEFICIAL, 0xBFE8FF));
		register("nimble_shield", new Plain(MobEffectCategory.BENEFICIAL, 0xBFE8FF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("nimble_shield"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("blizzard_slow", new Plain(MobEffectCategory.HARMFUL, 0x99D6FF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("blizzard_slow"), -0.15, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		InstantCast.register(presence, TagKey.create(SpellRegistry.KEY, Identifier.fromNamespaceAndPath("wizards", "arcane")));
		InstantCast.register(reflex, TagKey.create(SpellRegistry.KEY, Identifier.fromNamespaceAndPath("wizards", "frost")));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(PHASE_SHIFT != null && entity.hasEffect(PHASE_SHIFT)
			&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
	}

	private static Holder<MobEffect> register(String name, MobEffect effect) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id(name), effect);
	}

	/** An effect that is only its attribute changes (or a mark another hook reads). */
	static final class Plain extends MobEffect {
		Plain(MobEffectCategory category, int colour) {
			super(category, colour);
		}
	}

	/** A ward: golden hearts that soak blows, more for a stronger ward (spell power raises its level). */
	static final class Ward extends MobEffect {
		Ward(int colour) {
			super(MobEffectCategory.BENEFICIAL, colour);
			addAttributeModifier(Attributes.MAX_ABSORPTION, JaymosKingdoms.id("spell_ward"), WARD_PER_LEVEL, AttributeModifier.Operation.ADD_VALUE);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return true;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity body, int amplifier) {
			// spent: the ward is gone
			return body.getAbsorptionAmount() > 0.0F;
		}

		@Override
		public void onEffectStarted(LivingEntity body, int amplifier) {
			super.onEffectStarted(body, amplifier);
			body.setAbsorptionAmount(Math.max(body.getAbsorptionAmount(), WARD_PER_LEVEL * (1 + amplifier)));
		}
	}
}
