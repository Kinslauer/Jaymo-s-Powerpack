// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.gui.OssuaryScreenHandler;
import com.jaymoskingdoms.graveyard.platform.RegistryHelper;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public class TGScreens {

    public static void init() {}

    public static final MenuType<OssuaryScreenHandler> OSSUARY_SCREEN_HANDLER = new MenuType<>(OssuaryScreenHandler::new, FeatureFlags.VANILLA_SET);

    static {
        RegistryHelper.registerScreenHandlerType("ossuary_screen_handler", OSSUARY_SCREEN_HANDLER);
    }

}
