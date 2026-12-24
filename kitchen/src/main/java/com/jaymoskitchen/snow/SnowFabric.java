package com.jaymoskitchen.snow;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.registry.ModEntities;

/** Snow play (ported from Snownanigans, MIT, by Anteryo Mods): registers and starts it from {@code JaymosKitchen}. */
public final class SnowFabric {
    private SnowFabric() {
    }

    public static void init() {
        Snow.registerContent();
        FabricDefaultAttributeRegistry.register(ModEntities.SNOWMAN, (AttributeSupplier.Builder)SnowmanEntity.createAttributes());
        Snow.init();
    }
}

