// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.blockentities.renders.BrazierBlockEntityRenderer;
import com.jaymoskingdoms.graveyard.blockentities.renders.GravestoneBlockEntityRenderer;
import com.jaymoskingdoms.graveyard.blockentities.renders.OssuaryBlockEntityRenderer;
import com.jaymoskingdoms.graveyard.blockentities.renders.SarcophagusBlockEntityRenderer;
import com.jaymoskingdoms.graveyard.platform.ClientRegistryHelper;

public class TGBlockEntityRenderers {

    public static void postInit() {
        ClientRegistryHelper.registerBlockEntityRenderer(TGBlockEntities.GRAVESTONE_BLOCK_ENTITY, GravestoneBlockEntityRenderer::new);
        ClientRegistryHelper.registerBlockEntityRenderer(TGBlockEntities.SARCOPHAGUS_BLOCK_ENTITY, SarcophagusBlockEntityRenderer::new);
        ClientRegistryHelper.registerBlockEntityRenderer(TGBlockEntities.BRAZIER_BLOCK_ENTITY, BrazierBlockEntityRenderer::new);
        ClientRegistryHelper.registerBlockEntityRenderer(TGBlockEntities.OSSUARY_BLOCK_ENTITY, OssuaryBlockEntityRenderer::new);
    }
}
