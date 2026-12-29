package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.Temperaments;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The Hush (Jaymo's Powers, {@code power.zfighter.others.Others}): our own land, where people never came. So nobody is there, and none of
 * their dead either: nothing undead and nothing that lives as people do comes out of its dark by itself. Its deer have never seen
 * anyone, and don't run until one of them is hurt ({@code ShyDeer.trusts}). Whatever is brought there through a door is let be.
 */
public final class Hush {
	private static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "hush"));

	private Hush() {
	}

	public static boolean in(Level level) {
		return level.dimension() == LEVEL;
	}

	/** From {@code NaturalSpawnerMixin}: true if {@code entity}, about to come out by itself in the Hush, has no business there. */
	public static boolean turnsAway(Level level, Entity entity) {
		return in(level) && stranger(entity);
	}

	/** Whether {@code entity} was a person once, or is one, or lives as they do. */
	static boolean stranger(Entity entity) {
		return entity.is(EntityTypeTags.UNDEAD) || entity instanceof LivingEntity living && Temperaments.humanoid(living);
	}
}
