package com.jaymospowers.power.nanite.unbound;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;

/** The Unbound's own entities: a cube of its streams, and a piece of it when it splits. Neither is saved. */
public final class UnboundKinds {
	private UnboundKinds() {
	}

	public static final EntityType<UnboundPiece> PIECE = register("unbound_piece",
		FabricEntityType.Builder.createMob(UnboundPiece::new, MobCategory.MISC, mob -> mob.defaultAttributes(Mob::createMobAttributes))
			.sized(1.2F, 1.2F).eyeHeight(0.6F).clientTrackingRange(8).noLootTable().noSave().noSummon());
	public static final EntityType<UnboundCube> CUBE = register("unbound_cube",
		EntityType.Builder.<UnboundCube>of(UnboundCube::new, MobCategory.MISC).sized(0.3F, 0.3F).clientTrackingRange(6).updateInterval(2).noLootTable().noSave()
			.noSummon());

	private static <T extends Entity> EntityType<T> register(final String name, final EntityType.Builder<T> builder) {
		final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	static void init() {
		// (the fields above register themselves when this class loads)
	}
}
