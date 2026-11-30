package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Andy (2026-11-28): "can you double the distance in which players and npcs take fall damage? it's currently too
 * punishing." Every living thing (players, villagers, MCA people, animals, monsters) drops {@link #SCALE} times as far
 * as its own kind's safe fall before a fall hurts: a player 6 blocks instead of vanilla's 3, a horse 12 instead of 6.
 *
 * <p>It's one modifier on the {@code minecraft:safe_fall_distance} attribute, worth the entity's own base value times
 * {@code SCALE - 1}, so only the base is scaled: perks, boots, baubles, Jump Boost and the like still add their own
 * blocks on top, unscaled, and fall-damage cuts ({@code fall_damage_multiplier}) work as before. Everything that reads
 * the attribute follows by itself: vanilla's fall damage, and our own guesses at a landing's harm (drop attacks, the
 * hidden blade, the symbiote's cushion, leaves, break-off). The modifier is transient, so it is never saved or copied
 * on respawn, and it is put on again (same id, replaced, never stacked) each time the entity enters a server level.
 * Kingdoms and Kitchen read the same attribute and add nothing of their own, so the doubling happens once.
 */
public final class SafeFall {
	/** How many times its kind's safe fall every living thing may drop before it is hurt. */
	static final double SCALE = 2.0;
	private static final Identifier ID = JaymosPowers.id("doubled_safe_fall");

	private SafeFall() {
	}

	public static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living) {
				apply(living);
			}
		});
	}

	/** Puts the scaled safe fall on {@code living} (again), from its base value now. */
	static void apply(LivingEntity living) {
		AttributeInstance safe = living.getAttribute(Attributes.SAFE_FALL_DISTANCE);
		if (safe == null) {
			return;
		}
		double extra = safe.getBaseValue() * (SCALE - 1.0);
		if (extra > 0.0) {
			safe.addOrUpdateTransientModifier(new AttributeModifier(ID, extra, AttributeModifier.Operation.ADD_VALUE));
		} else {
			safe.removeModifier(ID);
		}
	}
}
