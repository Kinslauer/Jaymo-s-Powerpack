// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.loot.PagesInLootCondition;
import com.jaymoskingdoms.graveyard.platform.RegistryHelper;

/// Loot conditions of the mod. They have to exist before the first data pack is read, so this runs
/// with the rest of the registration and not on world load.
public final class TGLootConditions {

    private TGLootConditions() {}

    public static void init() {
        RegistryHelper.registerLootCondition("pages_in_loot", PagesInLootCondition.MAP_CODEC);
    }
}
