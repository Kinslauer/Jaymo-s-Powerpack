// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.mixin;

import com.jaymoskingdoms.graveyard.blockentities.GravestoneBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.entity.BlockEntity;

@Mixin(ServerGamePacketListenerImpl.class)
public class ServerPlayNetworkHandlerMixin {

    @Shadow
    public ServerPlayer player;

    @Inject(method = "updateSignText(Lnet/minecraft/network/protocol/game/ServerboundSignUpdatePacket;Ljava/util/List;)V", at = @At(value = "HEAD"))
    private void signUpdate(ServerboundSignUpdatePacket packet, List<FilteredText> signText, CallbackInfo info) {
        this.player.resetLastActionTime();
        ServerLevel serverWorld = this.player.level();
        BlockPos blockPos = packet.pos();

        if (com.jaymoskingdoms.Loaded.made(serverWorld, blockPos)) {
            BlockEntity blockEntity = serverWorld.getBlockEntity(blockPos);

            if (!(blockEntity instanceof GravestoneBlockEntity)) {
                return;
            }

            GravestoneBlockEntity signBlockEntity = (GravestoneBlockEntity)blockEntity;
            signBlockEntity.tryChangeText(this.player, signText);
        }
    }
}


