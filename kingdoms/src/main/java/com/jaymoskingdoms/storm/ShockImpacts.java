package com.jaymoskingdoms.storm;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.internals.SpellModifiers;

/**
 * The shock impacts, custom Spell Engine impacts that carry a spell's base shock chance. Put one after a spell's
 * {@code DAMAGE} impact:
 * <pre>{"action": {"type": "CUSTOM", "custom": {"intent": "HARMFUL", "handler": "jaymoskingdoms:shock/15"}}}</pre>
 * The number is the base chance in percent (whole percents, 0 to 100). Each hit rolls once ({@link StormShock}).
 * {@code jaymoskingdoms:nova_shock} always shocks, with the Nova's longer stun, even in the stun pause; the Mage's
 * Lingering Shock (a modifier's {@code effect_duration_add}) stuns longer still. {@code jaymoskingdoms:shock_reroll}
 * (Conductive Chain) rolls a second time with the spell's own base chance when the first roll didn't shock.
 * <p>
 * A discharging bolt of the Amber Lightning Staff ({@link StoredCharge}) shocks with at least its own chance.
 * <p>
 * The chance sits in the handler's id because Spell Engine hands a custom handler nothing else of its impact. Ported from
 * Stormcaller's ShockImpacts (MIT, Drehverschluss). Loaded only with Spell Engine.
 */
final class ShockImpacts {
	static final String PREFIX = "shock/";
	static final String NOVA = "nova_shock", REROLL = "shock_reroll";
	private static final SpellHandlers.ImpactResult NO_EFFECT = new SpellHandlers.ImpactResult(false, false);

	private ShockImpacts() {
	}

	static void register() {
		for (int percent = 0; percent <= 100; percent++) {
			double base = percent / 100.0;
			SpellHandlers.registerCustomImpact(StormSpells.id(PREFIX + percent), (spell, power, caster, target, context) ->
				target instanceof LivingEntity living && !living.level().isClientSide()
					? result(StormShock.onShockImpact(living, caster, StoredCharge.shockBase(base), StormShock.ticks(StormShock.STUN_SECONDS), false))
					: NO_EFFECT);
		}
		SpellHandlers.registerCustomImpact(StormSpells.id(NOVA), (spell, power, caster, target, context) ->
			target instanceof LivingEntity living && !living.level().isClientSide()
				? result(StormShock.onShockImpact(living, caster, 1.0, StormShock.ticks(StormShock.NOVA_STUN_SECONDS) + extraTicks(spell, caster), true))
				: NO_EFFECT);
		SpellHandlers.registerCustomImpact(StormSpells.id(REROLL), (spell, power, caster, target, context) ->
			target instanceof LivingEntity living && !living.level().isClientSide()
				? result(StormShock.reroll(living, caster, StoredCharge.shockBase(baseChance(spell.value())), StormShock.ticks(StormShock.STUN_SECONDS)))
				: NO_EFFECT);
	}

	/** The stun added by the caster's modifiers of {@code spell} ({@code effect_duration_add}, seconds), in ticks. */
	private static int extraTicks(Holder<Spell> spell, LivingEntity caster) {
		if (!(caster instanceof Player player)) {
			return 0;
		}
		float seconds = 0.0F;
		for (Spell.Modifier modifier : SpellModifiers.of(player, spell)) {
			seconds += modifier.effect_duration_add;
		}
		return Math.max(0, StormShock.ticks(seconds));
	}

	/** {@code spell}'s own base chance: the number in its first shock impact (1 for the Nova's), or 0. */
	static double baseChance(Spell spell) {
		if (spell.impacts == null) {
			return 0.0;
		}
		String prefix = StormSpells.id(PREFIX).toString();
		for (Spell.Impact impact : spell.impacts) {
			String handler = impact == null || impact.action == null || impact.action.custom == null ? null : impact.action.custom.handler;
			if (handler == null) {
				continue;
			}
			if (handler.equals(StormSpells.id(NOVA).toString())) {
				return 1.0;
			}
			if (handler.startsWith(prefix)) {
				try {
					return Math.min(1.0, Integer.parseInt(handler.substring(prefix.length())) / 100.0);
				} catch (NumberFormatException e) {
					return 0.0;
				}
			}
		}
		return 0.0;
	}

	private static SpellHandlers.ImpactResult result(StormShock.Result result) {
		return new SpellHandlers.ImpactResult(result != StormShock.Result.NONE, false);
	}
}
