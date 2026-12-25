package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.beasts.GreatGoat;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.PeakHarpies;
import com.jaymoskingdoms.equestrian.Pegasi;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * The beasts of Solmere's wild islands (Jaymo's Powers' {@code jaymospowers:solmere}, the Solmeri's world): our own, in the
 * country each likes, and every one of them hardier than its kind at home (Andy, 2026-12-23: "tougher than at home").
 * Their homeland, in the middle of the ring of sea, is kept: no monster comes out of the dark there. Without Powers there
 * is no such world, and none of this does anything.
 */
public final class SolmereBeasts {
	static final ResourceKey<Level> SOLMERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));
	/** What a beast there has over its kind at home: this share more health, and this share more to its blows. */
	static final double MORE_HEALTH = 1.0, MORE_DAMAGE = 0.5;
	private static final Identifier HARDY = JaymosKingdoms.id("solmere_hardy");
	/** The homeland's box: as Powers' {@code Solmere.MIN_X} and the rest. */
	static final int MIN_X = -1136, MAX_X = 911, MIN_Z = -832, MAX_Z = 1007;

	private SolmereBeasts() {
	}

	/** After every beast's own registration. */
	public static void register() {
		lives("grassland", MobCategory.CREATURE, Beasts.WILD_BOAR, 6, 2, 5);
		lives("grassland", MobCategory.CREATURE, Pegasi.PEGASUS, 4, 1, 3);
		lives("giant_pines", MobCategory.CREATURE, Wild.GRIZZLY, 8, 1, 2);
		lives("giant_pines", MobCategory.CREATURE, Wild.MUSKOX, 6, 3, 6);
		lives("giant_pines", MobCategory.MONSTER, Creatures.TROLL, 20, 1, 2);
		lives("wilds", MobCategory.CREATURE, Wild.GRIZZLY, 4, 1, 1);
		lives("wilds", MobCategory.CREATURE, Beasts.WILD_BOAR, 10, 3, 6);
		lives("wilds", MobCategory.MONSTER, Beasts.GORGON, 20, 1, 1);
		lives("wilds", MobCategory.MONSTER, Creatures.TROLL, 20, 1, 1);
		lives("heights", MobCategory.CREATURE, GreatGoat.TYPE, 10, 2, 4);
		lives("heights", MobCategory.CREATURE, Pegasi.PEGASUS, 6, 1, 3);
		lives("heights", MobCategory.MONSTER, PeakHarpies.PEAK_HARPY, 40, 1, 3);
	}

	private static void lives(String country, MobCategory category, EntityType<?> beast, int weight, int least, int most) {
		ResourceKey<Biome> biome = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("jaymospowers", "solmere_" + country));
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(biome), category, beast, weight, least, most);
	}

	/** From {@code NaturalSpawnerMixin}: true if {@code entity} is a monster about to come out in the Solmeri's homeland. */
	public static boolean turnsAway(Level level, Entity entity) {
		if (level.dimension() != SOLMERE || entity.getType().getCategory() != MobCategory.MONSTER) {
			return false;
		}
		BlockPos at = entity.blockPosition();
		return at.getX() >= MIN_X && at.getX() <= MAX_X && at.getZ() >= MIN_Z && at.getZ() <= MAX_Z;
	}

	/** From {@code SolmereSpawnMixin}, once a mob is set up: one born to that world is the hardier for it. */
	public static void spawned(Mob mob, EntitySpawnReason reason) {
		if (mob.level().dimension() != SOLMERE || reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) {
			return;
		}
		more(mob, Attributes.MAX_HEALTH, MORE_HEALTH);
		more(mob, Attributes.ATTACK_DAMAGE, MORE_DAMAGE);
		mob.setHealth(mob.getMaxHealth());
	}

	private static void more(Mob mob, Holder<Attribute> attribute, double share) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(HARDY, share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
