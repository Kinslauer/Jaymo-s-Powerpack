package com.jaymoskingdoms.storm;

import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.spell.event.SpellHandlers;

/**
 * The shock impacts, custom Spell Engine impacts that carry a spell's base shock chance. Put one after a spell's
 * {@code DAMAGE} impact:
 * <pre>{"action": {"type": "CUSTOM", "custom": {"intent": "HARMFUL", "handler": "jaymoskingdoms:shock/15"}}}</pre>
 * The number is the base chance in percent (whole percents, 0 to 100). Each hit rolls once ({@link StormShock}).
 * {@code jaymoskingdoms:nova_shock} always shocks, with the Nova's longer stun, even in the stun pause.
 * <p>
 * The chance sits in the handler's id because Spell Engine hands a custom handler nothing else of its impact. Ported from
 * Stormcaller's ShockImpacts (MIT, Drehverschluss), without its skill-tree reroll and modifiers (a later patch).
 * Loaded only with Spell Engine.
 */
final class ShockImpacts {
	static final String PREFIX = "shock/";
	static final String NOVA = "nova_shock";
	private static final SpellHandlers.ImpactResult NO_EFFECT = new SpellHandlers.ImpactResult(false, false);

	private ShockImpacts() {
	}

	static void register() {
		for (int percent = 0; percent <= 100; percent++) {
			double base = percent / 100.0;
			SpellHandlers.registerCustomImpact(StormSpells.id(PREFIX + percent), (spell, power, caster, target, context) ->
				target instanceof LivingEntity living && !living.level().isClientSide()
					? result(StormShock.onShockImpact(living, caster, base, StormShock.ticks(StormShock.STUN_SECONDS), false)) : NO_EFFECT);
		}
		SpellHandlers.registerCustomImpact(StormSpells.id(NOVA), (spell, power, caster, target, context) ->
			target instanceof LivingEntity living && !living.level().isClientSide()
				? result(StormShock.onShockImpact(living, caster, 1.0, StormShock.ticks(StormShock.NOVA_STUN_SECONDS), true)) : NO_EFFECT);
	}

	private static SpellHandlers.ImpactResult result(StormShock.Result result) {
		return new SpellHandlers.ImpactResult(result != StormShock.Result.NONE, false);
	}
}
