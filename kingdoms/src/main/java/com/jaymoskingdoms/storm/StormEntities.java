package com.jaymoskingdoms.storm;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.spell_engine.api.spell.summon.SummonedEntities;
import net.spell_engine.api.spell.summon.SummonedEntityConfig;
import net.spell_power.api.SpellSchools;

/**
 * The storm's two creatures: the Thunderstorm's cloud and the Storm Elemental, with the elemental's attributes (Spell
 * Engine's summons take theirs from it). Sizes, ranges and the elemental's numbers are Stormcaller's StormcallerEntities
 * (MIT, Drehverschluss); its summon config file is the constants below here. Spell Engine only.
 */
public final class StormEntities {
	/** The elemental's health, speed, blow, how far it looks, and its lightning spell power. */
	static final double ELEMENTAL_HEALTH = 30.0, ELEMENTAL_SPEED = 0.25, ELEMENTAL_DAMAGE = 4.0, ELEMENTAL_FOLLOW = 32.0, ELEMENTAL_POWER = 1.0;

	public static EntityType<StormCloudEntity> STORM_CLOUD;
	public static EntityType<StormElementalEntity> STORM_ELEMENTAL;

	private StormEntities() {
	}

	static void register() {
		ResourceKey<EntityType<?>> cloud = ResourceKey.create(Registries.ENTITY_TYPE, StormSpells.id("storm_cloud"));
		STORM_CLOUD = Registry.register(BuiltInRegistries.ENTITY_TYPE, cloud, EntityType.Builder.<StormCloudEntity>of(StormCloudEntity::new, MobCategory.MISC)
			.sized(6.0F, 0.5F).fireImmune().clientTrackingRange(8).updateInterval(20).build(cloud));
		ResourceKey<EntityType<?>> elemental = ResourceKey.create(Registries.ENTITY_TYPE, StormSpells.id("storm_elemental"));
		STORM_ELEMENTAL = Registry.register(BuiltInRegistries.ENTITY_TYPE, elemental,
			EntityType.Builder.<StormElementalEntity>of(StormElementalEntity::new, MobCategory.MISC)
				.sized(0.8F, 1.9F).clientTrackingRange(4).updateInterval(3).build(elemental));
		SummonedEntities.registerAttributes(StormSpells.id("storm_elemental"), STORM_ELEMENTAL, id -> elementalConfig());
	}

	private static SummonedEntityConfig.Entry elementalConfig() {
		SummonedEntityConfig.Entry entry = new SummonedEntityConfig.Entry();
		entry.common = new SummonedEntityConfig.CommonAttributes(ELEMENTAL_HEALTH, ELEMENTAL_SPEED, ELEMENTAL_DAMAGE);
		entry.common.follow_range = ELEMENTAL_FOLLOW;
		if (entry.custom == null) {
			entry.custom = new java.util.ArrayList<>();
		}
		entry.custom.add(new SummonedEntityConfig.CustomAttribute(SpellSchools.LIGHTNING.id.toString(), ELEMENTAL_POWER));
		return entry;
	}
}
