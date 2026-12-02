package com.jaymoskingdoms.storm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellTarget;
import org.jspecify.annotations.Nullable;

/**
 * How many foes one strike of the Thunderstorm's cloud can hit, as a marker impact in the spell:
 * <pre>{"action": {"type": "CUSTOM", "custom": {"intent": "HARMFUL", "handler": "jaymoskingdoms:max_targets/3"}}}</pre>
 * With more foes under the cloud, that many are picked at random (each at most once a strike); with as many or fewer, all
 * are hit. Allies, pets and the caster never take a place (Spell Engine's own relations). The marker's handler does
 * nothing; the cloud reads the number ({@link StormCloudEntity#columnTargets}). Ported from Stormcaller's MaxTargets (MIT,
 * Drehverschluss), reading the spell's own impacts only (its skill-tree modifiers are a later patch). Spell Engine only.
 */
final class MaxTargets {
	static final String PREFIX = "max_targets/";
	/** Markers up to this many are registered (as handlers that do nothing). */
	static final int MOST = 16;

	private MaxTargets() {
	}

	static void register() {
		SpellHandlers.ImpactResult none = new SpellHandlers.ImpactResult(false, false);
		for (int n = 1; n <= MOST; n++) {
			SpellHandlers.registerCustomImpact(StormSpells.id(PREFIX + n), (spell, power, caster, target, context) -> none);
		}
	}

	/** The limit {@code spell} sets; 0 for none. */
	static int of(@Nullable Holder<Spell> spell) {
		if (spell == null || spell.value().impacts == null) {
			return 0;
		}
		String prefix = StormSpells.id(PREFIX).toString();
		for (Spell.Impact impact : spell.value().impacts) {
			if (impact == null || impact.action == null || impact.action.type != Spell.Impact.Action.Type.CUSTOM || impact.action.custom == null
				|| impact.action.custom.handler == null || !impact.action.custom.handler.startsWith(prefix)) {
				continue;
			}
			try {
				return Math.max(0, Integer.parseInt(impact.action.custom.handler.substring(prefix.length()).trim()));
			} catch (NumberFormatException e) {
				return 0;
			}
		}
		return 0;
	}

	/** At most {@code limit} of the foes in {@code targets}, picked at random, and the rest unchanged; a new list. */
	static List<Entity> limit(List<Entity> targets, @Nullable LivingEntity caster, int limit, RandomSource random) {
		List<Entity> result = new ArrayList<>(targets.size());
		if (limit <= 0 || caster == null) {
			result.addAll(targets);
			return result;
		}
		List<Entity> valid = new ArrayList<>(targets.size());
		for (Entity entity : targets) {
			if (entity != caster && entity instanceof LivingEntity living && living.isAlive() && entity.isAttackable() && !entity.isSpectator()
				&& EntityRelations.actionAllowed(SpellTarget.FocusMode.AREA, SpellTarget.Intent.HARMFUL, caster, entity)) {
				valid.add(entity);
			} else {
				result.add(entity);
			}
		}
		// a partial shuffle: the first picks are a fair random choice
		int picks = Math.min(limit, valid.size());
		for (int i = 0; i < picks; i++) {
			int j = i + random.nextInt(valid.size() - i);
			Entity swap = valid.get(i);
			valid.set(i, valid.get(j));
			valid.set(j, swap);
			result.add(valid.get(i));
		}
		return result;
	}
}
