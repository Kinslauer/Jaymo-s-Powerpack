package com.jaymoskitchen.snow;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jaymoskitchen.snow.event.SnowInteractHandler;
import com.jaymoskitchen.snow.item.HeavyCarry;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModEntities;
import com.jaymoskitchen.snow.registry.ModItems;
import com.jaymoskitchen.snow.registry.ModSounds;
import com.jaymoskitchen.snow.util.SnowAngel;
import com.jaymoskitchen.snow.util.SnowAvalanche;
import com.jaymoskitchen.snow.util.SnowClash;
import com.jaymoskitchen.snow.util.SnowClashBot;
import com.jaymoskitchen.snow.util.SnowConfig;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowFrost;
import com.jaymoskitchen.snow.util.SnowStorm;
import com.jaymoskitchen.snow.util.TeamThrow;

public class Snow {
    public static final String MOD_ID = "jaymoskitchen";
    public static final Logger LOGGER = LoggerFactory.getLogger("jaymoskitchen/snow");

    public static void registerContent() {
        ModBlocks.init();
        ModSounds.init();
        ModItems.init();
        ModEntities.init();
    }

    public static void init() {
        SnowInteractHandler.register();
        HeavyCarry.register();
        SnowNetworking.register();
        SnowFrost.register();
        TeamThrow.register();
        SnowClash.register();
        SnowClashBot.register();
        SnowConfig.register();
        SnowEngulf.register();
        SnowStorm.register();
        SnowAvalanche.register();
        SnowAngel.register();
        LOGGER.info("Snownanigans loaded. Time for snowball fights.");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath((String)MOD_ID, (String)path);
    }
}

