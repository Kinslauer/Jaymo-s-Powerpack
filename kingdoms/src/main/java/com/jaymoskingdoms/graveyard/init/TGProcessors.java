// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.platform.RegistryHelper;
import com.jaymoskingdoms.graveyard.world.processors.RemoveWaterloggedCryptProcessor;
import com.jaymoskingdoms.graveyard.world.processors.RemoveWaterloggedProcessor;
import com.jaymoskingdoms.graveyard.world.processors.SwitchSpawnerProcessor;


public class TGProcessors {

    static {
        RegistryHelper.registerStructureProcessor("remove_waterlogged_processor", RemoveWaterloggedProcessor.CODEC);
        RegistryHelper.registerStructureProcessor("switch_spawner_processor", SwitchSpawnerProcessor.CODEC);
        RegistryHelper.registerStructureProcessor("waterlogged_crypt_processor", RemoveWaterloggedCryptProcessor.CODEC);
    }

    public static void init() {}
}
