package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.HairGrowth;
import java.util.UUID;
import net.conczin.mca.network.c2s.VillagerEditorSyncRequest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MCA's editors (the comb, the tailor's chair and wardrobe, MCA's creator) send their data here: our cut hair goes back to
 * its uncut style before MCA reads it, and afterwards the hair is cut to its length again ({@link HairGrowth#beforeEdit},
 * {@link HairGrowth#afterEdit}).
 */
@Mixin(VillagerEditorSyncRequest.class)
abstract class McaEditorHairMixin {
	@Shadow
	@Final
	private UUID uuid;

	@Shadow
	@Final
	private CompoundTag data;

	@Inject(method = "handleServer", at = @At("HEAD"))
	private void jaymoskingdoms$uncutHair(ServerPlayer player, CallbackInfo ci) {
		HairGrowth.beforeEdit(player, player.level().getEntity(this.uuid), this.data);
	}

	@Inject(method = "handleServer", at = @At("RETURN"))
	private void jaymoskingdoms$cutHair(ServerPlayer player, CallbackInfo ci) {
		HairGrowth.afterEdit(player, player.level().getEntity(this.uuid));
	}
}
