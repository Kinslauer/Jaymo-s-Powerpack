package com.jaymoskingdoms.mixin.signpost;

import com.jaymoskingdoms.Stacked;
import gollorum.signpost.WaystoneHandle;
import gollorum.signpost.WaystoneLibrary;
import gollorum.signpost.utils.WaystoneData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Signpost (Gollorum, GPL-3.0-only; shipped unchanged) hands a player every village waystone in their own chunk or the
 * eight round it, and tells them in chat they can now travel there. It looks only at the chunk, never at the height. In a
 * One Dimension world the Nether lies under the Overworld in the same level, so a player passing high over the sea was
 * handed a Nether village's waystone hundreds of blocks below, with a teleport link to it (Andy's clip, 2026-12-17:
 * Rovkerlia, a crimson village, found from the sky over the ocean).
 * <p>
 * A village's waystone is found only by someone who is really there: in the same band of the world as the waystone
 * ({@link Stacked#realm}) and no more than {@link #HEIGHT_REACH} blocks above or below it. Waystones a player places and
 * names keep Signpost's own rules.
 */
@Mixin(targets = "gollorum.signpost.registry.WaystoneDiscoveryEventListener", remap = false)
abstract class VillageWaystoneNearMixin {
	/** How far above or below a village's waystone a player may be and still find it (blocks): a village's own height. */
	@Unique
	private static final int HEIGHT_REACH = 32;

	@Inject(method = "lambda$onTick$0", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$onlyThere(WaystoneLibrary library, ServerPlayer player, WaystoneHandle.Vanilla handle, WaystoneData data,
		CallbackInfo ci) {
		BlockPos stone = data.location().block().blockPos();
		if (Math.abs(player.getBlockY() - stone.getY()) > HEIGHT_REACH
			|| Stacked.realm(player.level(), player.getY()) != Stacked.realm(player.level(), stone.getY())) {
			ci.cancel();
		}
	}
}
