package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.pangaea.PangaeaDisk;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The joined land's chunks are kept in folders beside the Overworld's own ({@code region_pangaea1}, and so for its creatures and
 * its places of work), so the land that was there before is never written over ({@link PangaeaDisk}). Here because everything
 * that reads or writes a chunk, C2ME's threads too, asks this for the file first.
 */
@Mixin(RegionFileStorage.class)
abstract class PangaeaRegionsMixin {
	@Shadow
	@Final
	private RegionStorageInfo info;
	@Shadow
	@Final
	private Path folder;
	@Shadow
	@Final
	private boolean sync;
	/** The last joining's folder, opened when it's first needed. It's a storage of its own, and never looks further itself. */
	@Unique
	private @Nullable RegionFileStorage jaymospowers$joined;
	@Unique
	private int jaymospowers$round;

	@Shadow
	private RegionFile getRegionFile(ChunkPos pos, boolean onlyIfThere) throws IOException {
		throw new AssertionError();
	}

	@Inject(method = "getRegionFile", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$joinedFile(ChunkPos pos, boolean onlyIfThere, CallbackInfoReturnable<RegionFile> cir) throws IOException {
		if (this.folder.getFileName().toString().contains(PangaeaDisk.FOLDER)) {
			return;
		}
		int round = PangaeaDisk.folder(this.info.dimension(), pos.pack());
		if (round == 0) {
			return;
		}
		if (this.jaymospowers$joined == null || this.jaymospowers$round != round) {
			this.jaymospowers$shut();
			this.jaymospowers$joined = new RegionFileStorage(this.info, this.folder.resolveSibling(this.folder.getFileName() + PangaeaDisk.FOLDER + round), this.sync);
			this.jaymospowers$round = round;
		}
		cir.setReturnValue(((PangaeaRegionsMixin) (Object) this.jaymospowers$joined).getRegionFile(pos, onlyIfThere));
	}

	@Inject(method = "close", at = @At("RETURN"))
	private void jaymospowers$closeJoined(CallbackInfo ci) throws IOException {
		this.jaymospowers$shut();
	}

	@Inject(method = "flush", at = @At("RETURN"))
	private void jaymospowers$flushJoined(CallbackInfo ci) throws IOException {
		if (this.jaymospowers$joined != null) {
			this.jaymospowers$joined.flush();
		}
	}

	@Unique
	private void jaymospowers$shut() throws IOException {
		if (this.jaymospowers$joined != null) {
			this.jaymospowers$joined.close();
			this.jaymospowers$joined = null;
		}
	}
}
