package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.BuriedRooms;
import com.jaymoskingdoms.CityWalls;
import com.jaymoskingdoms.Foundations;
import com.jaymoskingdoms.GolemLairs;
import com.jaymoskingdoms.Hearths;
import com.jaymoskingdoms.Overgrowth;
import com.jaymoskingdoms.PenRoofs;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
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
 * After a structure's pieces are placed in a chunk, rooms left full of earth are dug out ({@link BuriedRooms}), the gaps under any that float are filled ({@link Foundations}), and a
 * village's fires get stone hearths and chimneys ({@link Hearths}), and every roofed cooking fire in a surface structure an
 * Advanced Chimneys chimney ({@code Flues}), and (0.7.333) dungeons may get a rogue clockwork golem
 * ({@link GolemLairs}), and a village's rooms are cleared of the leaves and cobwebs in folk's way ({@link Overgrowth#tidy}), and pens under the peak harpies' heights get roofs ({@link PenRoofs}).
 * <p>
 * A town's city wall ({@link CityWalls}), its last piece, is left out of the pieces everything else reads (its buildings,
 * rooms and streets, and all the above): only {@link CityWalls#wallOf} gives it. The start still places it.
 */
@Mixin(StructureStart.class)
abstract class StructureStartMixin implements CityWalls.Walled {
	@Shadow
	@Final
	private PiecesContainer pieceContainer;

	@Unique
	private @Nullable List<StructurePiece> jaymoskingdoms$shown;

	@Inject(method = "getPieces", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hideCityWall(CallbackInfoReturnable<List<StructurePiece>> cir) {
		List<StructurePiece> all = this.pieceContainer.pieces();
		if (!all.isEmpty() && all.get(all.size() - 1) instanceof CityWalls.Wall) {
			List<StructurePiece> shown = this.jaymoskingdoms$shown;
			if (shown == null) {
				shown = List.copyOf(all.subList(0, all.size() - 1));
				this.jaymoskingdoms$shown = shown;
			}
			cir.setReturnValue(shown);
		}
	}

	@Override
	public CityWalls.@Nullable Wall jaymoskingdoms$cityWall() {
		List<StructurePiece> all = this.pieceContainer.pieces();
		return !all.isEmpty() && all.get(all.size() - 1) instanceof CityWalls.Wall wall ? wall : null;
	}

	@Inject(method = "placeInChunk", at = @At("RETURN"))
	private void jaymoskingdoms$foundations(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator, RandomSource random,
		BoundingBox chunkBB, ChunkPos chunkPos, CallbackInfo ci) {
		StructureStart self = (StructureStart)(Object)this;
		BuriedRooms.clear(level, self.getStructure(), self.getPieces(), chunkBB);
		Foundations.fill(level, self.getStructure(), self.getPieces(), chunkBB);
		Hearths.build(level, self.getStructure(), self.getPieces(), chunkBB);
		com.jaymoskingdoms.Flues.build(level, self.getStructure(), self.getPieces(), chunkBB);
		GolemLairs.place(level, self, chunkBB);
		Overgrowth.tidy(level, self.getStructure(), self.getPieces(), chunkBB);
		PenRoofs.build(level, self.getStructure(), self.getPieces(), chunkBB);
	}
}
