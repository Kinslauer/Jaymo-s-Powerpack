package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterRealism;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Players are twice as hard to bring down. Andy (2026-12-18): "all players should be able to take double the damage they do
 * now. last encounter i was way too squishy and it's what people most complain about." His picks:
 * <ul>
 * <li>Every hit on a player lands at a share of itself: divided by the server setting {@code player_toughness} in
 * {@code config/jaymospowers-server.properties} (2.0, the default: twice as tough; 1.0: as before). The hearts look the same and
 * heal the same; it takes that many times the hits to bring a player down.</li>
 * <li>It comes last, on top of everything that already protects them (the Hearth tier's cap, Kingdoms' Toughness, armour and
 * protection): {@code PlayerToughnessMixin} divides the hit once armour and enchantments have taken their share, just before
 * absorption and the health. Player against player too.</li>
 * <li>The whole body: the divided hit is what lands on the part it strikes ({@link Wounds#takeHit}), so breaks, the head or
 * body blacking out and severing come from blows that many times as hard as before; a cut opens ({@link Bleeding#onHit})
 * and a body is halved or blown apart ({@code Dismember.halvable}, {@code BlastGore.gibs}) on the blow as {@link #felt}.</li>
 * <li>Harm on its own clock keeps its pace ({@link #KEEPS_PACE}: bleeding, hunger, thirst, drowning, cold, heat, parasites,
 * old age, being crushed in a wall) or takes a share of the whole life by itself (the Gatekeeper's ray), as does anything that passes invulnerability (the void, {@code /kill}) and Wounds'
 * own finishing step. Falls, fire, lava, poison, blasts, powers and every blow are divided.</li>
 * <li>Once a player is down, nothing changes ({@link Downed}): the downed health, the killing blow, the third blow,
 * executions and burning are as they were.</li>
 * </ul>
 */
public final class PlayerToughness {
	/** Harm that runs on its own clock and keeps its pace on a player ({@code data/jaymospowers/tags/damage_type/keeps_pace.json}). */
	public static final TagKey<DamageType> KEEPS_PACE = TagKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("keeps_pace"));

	private PlayerToughness() {
	}

	/** How many times as hard to bring down a player is ({@code player_toughness}). */
	public static float toughness() {
		return ZFighterRealism.playerToughness();
	}

	/** Whether {@code source}'s harm on {@code entity} is divided: a player on their feet, by anything not on its own clock. */
	public static boolean counts(LivingEntity entity, DamageSource source) {
		return entity instanceof Player && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(KEEPS_PACE)
			&& !source.is(Wounds.WOUNDS_DAMAGE) && !Downed.isDowned(entity);
	}

	/** {@code amount} of harm from {@code source} as {@code entity} takes it: divided by {@link #toughness} where it {@link #counts}. */
	public static float felt(LivingEntity entity, DamageSource source, float amount) {
		float toughness = toughness();
		return amount > 0.0F && toughness != 1.0F && counts(entity, source) ? amount / toughness : amount;
	}
}
