package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.spell_engine.api.effect.InstantCast;
import net.spell_engine.api.effect.Protection;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.api.spell.fx.ParticleGroup;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_power.api.SpellPower;
import net.spell_power.api.SpellSchools;
import net.spell_power.api.statuseffects.SpellVulnerabilityStatusEffect;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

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
 * <li>Ranger: Hunter's Rhythm (quicker draw, a stack at a time), Supercharge (a slower draw while the charged shot waits),
 * Tactical Maneuver (half-stamina dodges, Jaymo's Powers reads it) and Deflection (blows parried for you, Powers' guard
 * reads and spends it).</li>
 * <li>Thief: Fracture (armour a third weaker), Sidestep and Smoke Screen (blows glance off: Spell Engine's evasion; Sidestep
 * goes the moment you are hurt), Opportunist and Shadow's Edge (the next blow half again as hard; Shadow's Edge goes with
 * that blow), Fleet Footed, and Cloak of Shadows (Spell Engine's protection: the next blow turned aside).</li>
 * <li>Warrior: Killing Spree, Battle Shout and Recklessness (harder blows; Recklessness also takes more), Vitality (blows
 * glance off), Concussion Blow (a mark the stashed stun reads), Juggernaut (bigger and better armoured a stack at a time)
 * and Revenge (quicker swings).</li>
 * </ul>
 * Paladin and Cleric: Redoubt (armour), Vengeance (harder blows), Healing Focus (heals better), Incanters' Cadence (a
 * Mage's quicker casting), Hysteria (quicker swings, draws and casting), Chastise (takes more); Serenity, Pain Suppression
 * and Celestial Orbs are marks {@link HolyUpgrades} reads.
 * Attributes of other mods (Spell Engine's evasion and damage taken, the bow's haste) are looked up when the effect lands,
 * so it does not matter which mod starts first.
 */
public final class SpellUpgradeEffects {
	/** Each ward level's golden hearts' worth (half-hearts). */
	static final float WARD_PER_LEVEL = 2.0F;
	/** Pin Down: how long a foe nailed to a wall is held, and one held in the open (ticks). */
	static final int PIN_WALL_TICKS = 20 * 4, PIN_TICKS = 20 * 3;

	public static @Nullable Holder<MobEffect> PHASE_SHIFT;
	static @Nullable Holder<MobEffect> SIDE_STEP, AMBUSH;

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
		register("rhythm", new Plain(MobEffectCategory.BENEFICIAL, 0xC8E08C).lazy("ranged_weapon:haste", "rhythm", 0.04,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("tactical_maneuver", new Plain(MobEffectCategory.BENEFICIAL, 0x99CCFF));
		register("supercharge", new Plain(MobEffectCategory.BENEFICIAL, 0xFFD966).lazy("ranged_weapon:haste", "supercharge", -0.25,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("deflection", new Plain(MobEffectCategory.BENEFICIAL, 0xDDDDDD));
		register("fracture", new Plain(MobEffectCategory.HARMFUL, 0xFF6666)
			.addAttributeModifier(Attributes.ARMOR, JaymosKingdoms.id("fracture"), -0.33, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		SIDE_STEP = register("side_step", new Plain(MobEffectCategory.BENEFICIAL, 0x99CCFF).lazy("spell_engine:evasion_chance", "side_step", 6.0,
			AttributeModifier.Operation.ADD_VALUE));
		register("opportunist", new Plain(MobEffectCategory.BENEFICIAL, 0xFFCC66)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("opportunist"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("smoke_screen", new Plain(MobEffectCategory.BENEFICIAL, 0x999999).lazy("spell_engine:evasion_chance", "smoke_screen", 20.0,
			AttributeModifier.Operation.ADD_VALUE));
		register("fleet_footed", new Plain(MobEffectCategory.BENEFICIAL, 0x33CCFF)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("fleet_footed"), 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		Holder<MobEffect> cloak = register("cloak_of_shadows", new Plain(MobEffectCategory.BENEFICIAL, 0x553366));
		AMBUSH = register("ambush", new Plain(MobEffectCategory.BENEFICIAL, 0x99CC66)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("ambush"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("killing_spree", new Plain(MobEffectCategory.BENEFICIAL, 0xFFCC66)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("killing_spree"), 0.10, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("vitality", new Plain(MobEffectCategory.BENEFICIAL, 0x99CCFF).lazy("spell_engine:evasion_chance", "vitality", 5.0,
			AttributeModifier.Operation.ADD_VALUE));
		register("concussion_blow", new Plain(MobEffectCategory.BENEFICIAL, 0xFFCC66));
		register("battle_shout", new Plain(MobEffectCategory.BENEFICIAL, 0xFF9933)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("battle_shout"), 0.20, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("recklessness", new Plain(MobEffectCategory.NEUTRAL, 0xCC0000)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("recklessness"), 0.30, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
			.lazy("spell_engine:damage_taken", "recklessness", 30.0, AttributeModifier.Operation.ADD_VALUE));
		register("juggernaut", new Plain(MobEffectCategory.BENEFICIAL, 0xCC6600)
			.addAttributeModifier(Attributes.SCALE, JaymosKingdoms.id("juggernaut"), 0.04, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)
			.addAttributeModifier(Attributes.ARMOR, JaymosKingdoms.id("juggernaut"), 2.0, AttributeModifier.Operation.ADD_VALUE));
		register("revenge", new Plain(MobEffectCategory.BENEFICIAL, 0xFF6633)
			.addAttributeModifier(Attributes.ATTACK_SPEED, JaymosKingdoms.id("revenge"), 0.10, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		// Paladin and Cleric
		register("redoubt", new Plain(MobEffectCategory.BENEFICIAL, 0xFFE9A0)
			.addAttributeModifier(Attributes.ARMOR, JaymosKingdoms.id("redoubt"), 2.0, AttributeModifier.Operation.ADD_VALUE));
		register("vengeance", new Plain(MobEffectCategory.BENEFICIAL, 0xFFD24D)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("vengeance"), 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("healing_focus", new Plain(MobEffectCategory.BENEFICIAL, 0xFFF2A6).lazy("spell_engine:healing_taken", "healing_focus", 5.0,
			AttributeModifier.Operation.ADD_VALUE));
		register("incanters_cadence", new Plain(MobEffectCategory.BENEFICIAL, 0xD0B8FF).lazy("spell_power:haste", "incanters_cadence", 0.05,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		// Serenity, Pain Suppression and the orbs are read by HolyUpgrades
		register("serenity", new Plain(MobEffectCategory.BENEFICIAL, 0xFFF2A6));
		register("pain_suppression", new Plain(MobEffectCategory.BENEFICIAL, 0xFFFFFF));
		register("celestial_orbs", new Plain(MobEffectCategory.BENEFICIAL, 0xFFF2A6));
		register("hysteria", new Plain(MobEffectCategory.BENEFICIAL, 0xFFB347)
			.addAttributeModifier(Attributes.ATTACK_SPEED, JaymosKingdoms.id("hysteria"), 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)
			.lazy("ranged_weapon:haste", "hysteria", 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)
			.lazy("spell_power:haste", "hysteria", 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		register("chastise", new Plain(MobEffectCategory.HARMFUL, 0xFFE9A0).lazy("spell_engine:damage_taken", "chastise", 5.0,
			AttributeModifier.Operation.ADD_VALUE));
		// Conviction (a smite or some of the hands back) and Fade (foes lose you), on a dodge
		SpellHandlers.registerCustomImpact(JaymosKingdoms.id("conviction"), (spell, power, caster, target, context) ->
			new SpellHandlers.ImpactResult(caster instanceof ServerPlayer player && HolyUpgrades.conviction(player), false));
		SpellHandlers.registerCustomImpact(JaymosKingdoms.id("fade"), (spell, power, caster, target, context) ->
			new SpellHandlers.ImpactResult(caster instanceof ServerPlayer player && HolyUpgrades.fade(player), false));
		// the weapon skills' upgrades
		register("frenzied_strikes", new Plain(MobEffectCategory.BENEFICIAL, 0xFF7744)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("frenzied_strikes"), 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		register("punishment", new Plain(MobEffectCategory.BENEFICIAL, 0xFFCC66)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, JaymosKingdoms.id("punishment"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		// Pin Down: Impale nails its target to a wall behind it, or holds it where it stands
		SpellHandlers.registerCustomImpact(JaymosKingdoms.id("pin_down"), (spell, power, caster, target, context) ->
			new SpellHandlers.ImpactResult(target instanceof LivingEntity body && pinDown(caster, body), false));
		// Cloak of Shadows: the next blow is turned aside in a puff of shadow
		ParticleGroup puff = new ParticleGroup();
		puff.id = "spell_engine:smoke_medium";
		puff.batch(b -> {
			b.shape = ParticleGroup.Shape.SPHERE;
			b.count = 20;
			b.min_speed = 0.05F;
			b.max_speed = 0.2F;
		});
		Protection.register(cloak, new Protection.Pop(List.of(puff), SoundEvents.ILLUSIONER_MIRROR_MOVE));
		InstantCast.register(presence, TagKey.create(SpellRegistry.KEY, Identifier.fromNamespaceAndPath("wizards", "arcane")));
		InstantCast.register(reflex, TagKey.create(SpellRegistry.KEY, Identifier.fromNamespaceAndPath("wizards", "frost")));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(PHASE_SHIFT != null && entity.hasEffect(PHASE_SHIFT)
			&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// Sidestep: being hurt takes every stack away
			if (taken > 0.0F && SIDE_STEP != null && entity.hasEffect(SIDE_STEP)) {
				entity.removeEffect(SIDE_STEP);
			}
			// Shadow's Edge goes with the blow it sharpened
			if (AMBUSH != null && source.getEntity() instanceof LivingEntity hitter && source.getDirectEntity() == hitter && hitter != entity
				&& hitter.hasEffect(AMBUSH)) {
				hitter.removeEffect(AMBUSH);
			}
		});
	}

	/** Pin Down: held fast {@link #PIN_WALL_TICKS} against a wall behind {@code body} (from {@code caster}), else {@link #PIN_TICKS}. */
	private static boolean pinDown(LivingEntity caster, LivingEntity body) {
		Holder<MobEffect> hold = BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("spell_engine", "immobilize"))
			.<Holder<MobEffect>>map(h -> h).orElse(null);
		if (hold == null || !(body.level() instanceof ServerLevel level)) {
			return false;
		}
		net.minecraft.world.phys.Vec3 away = body.position().subtract(caster.position()).multiply(1.0, 0.0, 1.0);
		boolean wall = false;
		if (away.lengthSqr() > 1.0E-4) {
			net.minecraft.world.phys.Vec3 behind = body.getBoundingBox().getCenter().add(away.normalize().scale(body.getBbWidth() * 0.5 + 0.6));
			wall = level.getBlockState(net.minecraft.core.BlockPos.containing(behind)).isSolidRender();
		}
		body.addEffect(new net.minecraft.world.effect.MobEffectInstance(hold, wall ? PIN_WALL_TICKS : PIN_TICKS, 0));
		if (wall) {
			net.minecraft.world.phys.Vec3 at = body.getBoundingBox().getCenter();
			Fx.stroke(level, at.subtract(away.normalize().scale(0.8)), at.add(away.normalize().scale(0.6)), 0.08F, 0xDDDDDD);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.TRIDENT_HIT, net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.7F);
		}
		return true;
	}

	private static Holder<MobEffect> register(String name, MobEffect effect) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id(name), effect);
	}

	/**
	 * An effect that is only its attribute changes (or a mark another hook reads). {@link #lazy} adds a change to another
	 * mod's attribute, found by id when the effect lands; without that mod it does nothing.
	 */
	static class Plain extends MobEffect {
		private record Later(Identifier attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
		}

		private final List<Later> later = new ArrayList<>();

		Plain(MobEffectCategory category, int colour) {
			super(category, colour);
		}

		/** Each level changes {@code attribute} (another mod's, by id) by {@code amount}, as {@link #addAttributeModifier} does. */
		Plain lazy(String attribute, String name, double amount, AttributeModifier.Operation operation) {
			later.add(new Later(Identifier.parse(attribute), JaymosKingdoms.id(name), amount, operation));
			return this;
		}

		@Override
		public Plain addAttributeModifier(Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
			super.addAttributeModifier(attribute, id, amount, operation);
			return this;
		}

		private void eachLater(int amplifier, BiConsumer<Holder<Attribute>, AttributeModifier> out) {
			for (Later l : later) {
				BuiltInRegistries.ATTRIBUTE.get(l.attribute())
					.ifPresent(h -> out.accept(h, new AttributeModifier(l.id(), l.amount() * (amplifier + 1), l.operation())));
			}
		}

		@Override
		public void createModifiers(int amplifier, BiConsumer<Holder<Attribute>, AttributeModifier> out) {
			super.createModifiers(amplifier, out);
			eachLater(amplifier, out);
		}

		@Override
		public void addAttributeModifiers(AttributeMap map, int amplifier) {
			super.addAttributeModifiers(map, amplifier);
			eachLater(amplifier, (attribute, modifier) -> {
				AttributeInstance instance = map.getInstance(attribute);
				if (instance != null) {
					instance.removeModifier(modifier.id());
					instance.addPermanentModifier(modifier);
				}
			});
		}

		@Override
		public void removeAttributeModifiers(AttributeMap map) {
			super.removeAttributeModifiers(map);
			eachLater(0, (attribute, modifier) -> {
				AttributeInstance instance = map.getInstance(attribute);
				if (instance != null) {
					instance.removeModifier(modifier.id());
				}
			});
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
