package fp.mixin;
import net.minecraft.core.Registry;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Pseudo
@Mixin(targets = "net.frozenblock.lib.levelgen.structure.impl.status.StructureStatusUpdater", remap = false)
abstract class StatusHold {
	@Inject(method = "updatePlayerStructureStatus", at = @At("HEAD"), cancellable = true, require = 1)
	private static void fp$hold(Registry<Structure> registry, StructureManager structures, ServerPlayer player, CallbackInfo ci) {
		var cs = player.level().getChunkSource(); var here = cs.getChunkNow(player.blockPosition().getX() >> 4, player.blockPosition().getZ() >> 4);
		if (here == null) { ci.cancel(); return; }
		for (var refs : here.getAllReferences().values()) for (long ref : refs) if (cs.getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref)) == null) { ci.cancel(); return; }
	}
}
