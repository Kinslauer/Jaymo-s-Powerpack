// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard;

import com.jaymoskingdoms.graveyard.config.ConfigFiles;
import com.jaymoskingdoms.graveyard.config.GraveyardConfig;
import com.jaymoskingdoms.graveyard.config.Slf4jConfigLog;
import com.jaymoskingdoms.graveyard.init.*;
import com.jaymoskingdoms.graveyard.platform.ConfigDirectory;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Graveyard {

    public static final String MOD_ID = "graveyard";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final GraveyardConfig CONFIG = new GraveyardConfig(ConfigFiles.load(ConfigDirectory.getConfigDirectory().resolve("graveyard"), new Slf4jConfigLog(LOGGER)));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    public static GraveyardConfig getConfig() {
        return CONFIG;
    }

    public static Logger getLogger() {
        return LOGGER;
    }

    public static void init() {
        TGAdvancements.init();
        TGItems.init();
        TGBlocks.init();
        TGEntities.init();
        TGItemGroups.init();
        TGBlockEntities.init();
        TGParticles.init();
        TGProcessors.init();
        TGScreens.init();
        TGSounds.init();
        TGStructures.init();
        TGRecipeTypes.init();
        TGLootConditions.init();
        TGOverrunVillage.init();
    }

    public static void postInit() {
        TGBlocks.postInit();
        TGEntities.postInit();
        TGItems.addItemsToGroup();
        TGOverrunVillage.addItemsToGroup();
    }

    public static String createStringID(String name) {
        return MOD_ID + ":" + name;
    }
}
