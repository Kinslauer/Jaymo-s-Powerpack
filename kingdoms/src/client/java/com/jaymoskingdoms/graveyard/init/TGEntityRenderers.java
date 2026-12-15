// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.entities.renders.*;
import com.jaymoskingdoms.graveyard.platform.ClientRegistryHelper;

public class TGEntityRenderers {

    public static void postInit() {
        ClientRegistryHelper.registerEntityRenderer(TGEntities.SKELETON_CREEPER, SkeletonCreeperRender::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.RAVEN, CorvidRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.MAGPIE, CorvidRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.CROW, CorvidRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.ACOLYTE, AcolyteRender::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.GHOUL, GhoulRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.REAPER, ReaperRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.REVENANT, RevenantRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.TORMENTED_VILLAGER, com.jaymoskingdoms.graveyard.entities.renders.TormentedVillagerRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.NIGHTMARE, NightmareRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.CORRUPTED_PILLAGER, CorruptedIllagerGeoRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.CORRUPTED_VINDICATOR, CorruptedIllagerGeoRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.CORRUPTED_EVOKER, CorruptedIllagerGeoRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.WRAITH, WraithRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.LICH, LichRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.FALLING_CORPSE, FallingCorpseRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.SKULL, SkullEntityRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.GHOULING, GhoulingRenderer::new);
        ClientRegistryHelper.registerEntityRenderer(TGEntities.NAMELESS_HANGED, NamelessHangedRenderer::new);
    }
}
