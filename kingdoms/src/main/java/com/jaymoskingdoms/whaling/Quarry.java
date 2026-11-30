package com.jaymoskingdoms.whaling;

import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The whales of the sea a whaling crew goes after (Andy, 2026-11-29: "make the whalers hunt all 4, excluding the aerwhale,
 * (airships can hunt those)"): our {@link GreatWhale}, and, when their mods are in, Alex's Mobs' cachalot and orca and
 * Naturalist's whale (by id; Kingdoms doesn't compile against either). The Aether's aerwhale is the sky's quarry
 * ({@link Harpoon#skyWhale}), not the sea's.
 * <p>
 * The other mods' whales take irons as ours do ({@link Harpoon}): a line run out while it still has fight in it (above
 * {@link #SPENT_SHARE} of its health), held back where it's taut. Killed at sea, each becomes a {@link WhaleCarcass} like
 * ours, in the look nearest its own and at its own size, with a yield to match ({@link Kind}), to be towed, cut in and tried
 * out; Jaymo's Kitchen leaves no body of its own for it then.
 */
public final class Quarry {
	/** Below this share of its health one of the other mods' whales is spent: no more line is run out. */
	static final float SPENT_SHARE = 0.25F;
	/** Jaymo's Kitchen leaves no corpse for a creature with this tag ({@code Corpses.NO_CORPSE_TAG}). */
	static final String NO_KITCHEN_CORPSE = "jaymoskitchen.no_corpse";

	/**
	 * Another mod's whale: the carcass's look ({@link GreatWhale}'s variants), its size beside a great whale, and whether it
	 * can carry ambergris (the toothed sperm whale's).
	 */
	record Kind(int look, float size, boolean ambergris) {
	}

	/** By entity id. */
	static final Map<String, Kind> OTHERS = Map.of(
		"alexsmobs:cachalot_whale", new Kind(GreatWhale.SPERM, 0.9F, true),
		"naturalist:whale", new Kind(0, 0.75F, false),
		"alexsmobs:orca", new Kind(GreatWhale.SPERM, 0.35F, false));

	private Quarry() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (other(entity) != null && entity.isInWater()) {
				// (it becomes a whale's carcass, not one of the Kitchen's bodies)
				entity.addTag(NO_KITCHEN_CORPSE);
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Kind kind = other(entity);
			if (kind != null && entity.isInWater() && entity.level() instanceof ServerLevel level && !entity.isRemoved()) {
				WhaleCarcass carcass = WhaleCarcass.of(level, entity, kind);
				level.addFreshEntity(carcass);
				for (Harpoon h : Harpoon.in(level, entity)) {
					h.lodgeIn(carcass);
				}
				entity.discard();
			}
		});
	}

	/** Whether {@code e} is a whale of the sea (ours, or one of the other mods'). */
	public static boolean whale(Entity e) {
		return e instanceof GreatWhale || other(e) != null;
	}

	/** Another mod's whale's kind, or null. */
	static @Nullable Kind other(Entity e) {
		return e instanceof GreatWhale ? null : OTHERS.get(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
	}

	/** Whether a harpooned whale still has fight in it, and runs out the line. */
	static boolean running(Entity e) {
		if (e instanceof GreatWhale whale) {
			return !whale.spent();
		}
		return e instanceof LivingEntity living && other(e) != null && living.getHealth() > living.getMaxHealth() * SPENT_SHARE;
	}
}
