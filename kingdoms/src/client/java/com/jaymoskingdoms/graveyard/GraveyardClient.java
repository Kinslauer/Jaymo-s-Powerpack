// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard;

import com.jaymoskingdoms.graveyard.chronicle.ChronicleOpener;
import com.jaymoskingdoms.graveyard.chronicle.client.ChronicleScreen;
import com.jaymoskingdoms.graveyard.client.VialChargedProperty;
import com.jaymoskingdoms.graveyard.init.*;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import com.jaymoskingdoms.graveyard.entities.animation.AnimationClockClient;
import com.jaymoskingdoms.graveyard.entities.animation.AnimationPreview;
import com.jaymoskingdoms.graveyard.entities.animation.AnimationTable;
import com.jaymoskingdoms.graveyard.mixin.client.RangeSelectPropertiesAccessor;
import com.jaymoskingdoms.graveyard.sounds.BossMusicPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

public class GraveyardClient {

    @Environment(EnvType.CLIENT)
    public static void init() {
        TGEntityModelLayers.init();
        RangeSelectPropertiesAccessor.graveyard$idMapper().put(Graveyard.id("charged"), VialChargedProperty.MAP_CODEC);
        // Kingdoms: what the shared (main) code can't reach itself, the render state and the sound manager
        AnimationClockClient.install();
        AnimationTable.renderedMoving = state -> state instanceof LivingEntityRenderState living
                && Math.abs(living.walkAnimationSpeed) > AnimationTable.MOVEMENT_THRESHOLD;
        AnimationPreview.renderedAge = state -> state instanceof EntityRenderState render ? render.ageInTicks : Double.NaN;
        LichEntity.music = (lich, play) -> {
            if (play) {
                BossMusicPlayer.playBossMusic(lich);
            } else {
                BossMusicPlayer.stopBossMusic(lich);
            }
        };
        ChronicleOpener.install(page -> {
            Minecraft client = Minecraft.getInstance();
            client.gui.setScreen(new ChronicleScreen(client.gui.screen(), page));
        });
    }

    @Environment(EnvType.CLIENT)
    public static void postInit() {
        TGEntityRenderers.postInit();
        TGBlockEntityRenderers.postInit();
    }
}
