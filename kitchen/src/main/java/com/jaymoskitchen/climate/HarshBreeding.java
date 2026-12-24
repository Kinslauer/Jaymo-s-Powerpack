package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;

/**
 * Animals left out in the cold or the heat won't breed (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's idea, by Mikul,
 * written afresh): an animal whose air ({@link AirGauge#air}, what a wall gauge there would read: the land, the sky, a
 * barn's roof, a fire or a hearth's warmed room) is at {@link BodyHeat#FREEZING} or colder, or {@link BodyHeat#OVERHEATING}
 * or hotter, won't take to breeding. Beasts made for the cold ({@code jaymoskitchen:cold_hardy}: polar bears, goats, foxes,
 * wolves and the like) don't mind the cold, those made for the heat ({@code heat_hardy}: camels, armadillos) the heat.
 * Checked only when someone feeds one ({@code CrowdedPenMixin}), so it costs nothing in a tick.
 */
public final class HarshBreeding {
	static final TagKey<EntityType<?>> COLD_HARDY = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("cold_hardy")),
		HEAT_HARDY = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("heat_hardy"));

	private HarshBreeding() {
	}

	public static boolean tooHarsh(Animal animal) {
		if (!(animal.level() instanceof ServerLevel level)) {
			return false;
		}
		float air = AirGauge.air(level, animal.blockPosition());
		if (air <= BodyHeat.FREEZING) {
			return !animal.is(COLD_HARDY);
		}
		if (air >= BodyHeat.OVERHEATING) {
			return !animal.is(HEAT_HARDY);
		}
		return false;
	}
}
