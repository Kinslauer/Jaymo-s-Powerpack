package com.jaymoskingdoms.mixin.sailing;

import com.jaymoskingdoms.sailing.Bombardment;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Water soaks up a blast, but doesn't swallow it whole: vanilla's TNT or creeper going off under water breaks nothing (the
 * water round it eats every ray), so here it breaks the blocks within {@link Bombardment#UNDERWATER_REACH} of its reach
 * whose blast resistance it still beats, nearest first, at most {@link Bombardment#UNDERWATER_MOST} of them: the same rule
 * {@link Bombardment}'s cannon craters keep under water. They go through the blast's own breaking, so their drops, the
 * mending ({@code BlastMend}, Powers' {@code TerrainReturn}) and a no-grief rule ({@code mobGriefing} off: a creeper keeps
 * the blocks) all still hold.
 */
@Mixin(ServerExplosion.class)
abstract class UnderwaterBlastMixin {
	/** How hard the blast is at its middle for each block of radius (TNT's 4 beats stone's 6 near the middle, as on land). */
	@Unique
	private static final float STRENGTH_PER_RADIUS = 1.8F;
	/** Nothing this tough (as obsidian) breaks. */
	@Unique
	private static final float TOUGHEST = 1200.0F;

	@Shadow
	@Final
	private ServerLevel level;
	@Shadow
	@Final
	private Vec3 center;
	@Shadow
	@Final
	private float radius;
	@Shadow
	@Final
	private ExplosionDamageCalculator damageCalculator;

	@Shadow
	private boolean interactsWithBlocks() {
		throw new AssertionError();
	}

	@Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$underwater(CallbackInfoReturnable<List<BlockPos>> cir) {
		BlockPos middle = BlockPos.containing(this.center);
		if (!this.interactsWithBlocks() || !this.level.getFluidState(middle).is(net.minecraft.tags.FluidTags.WATER)) {
			return;
		}
		double reach = this.radius * Bombardment.UNDERWATER_REACH;
		int r = (int) Math.ceil(reach);
		List<BlockPos> near = new ArrayList<>();
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					if (dx * dx + dy * dy + dz * dz <= reach * reach) {
						near.add(middle.offset(dx, dy, dz));
					}
				}
			}
		}
		near.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(this.center)));
		ServerExplosion self = (ServerExplosion) (Object) this;
		Set<BlockPos> blown = new LinkedHashSet<>(cir.getReturnValue());
		int added = 0;
		for (BlockPos pos : near) {
			if (added >= Bombardment.UNDERWATER_MOST) {
				break;
			}
			BlockState state = this.level.getBlockState(pos);
			if (state.isAir() || state.getBlock() instanceof LiquidBlock || blown.contains(pos) || !this.level.isInWorldBounds(pos)) {
				continue;
			}
			float resistance = state.getBlock().getExplosionResistance();
			if (resistance >= TOUGHEST || state.getDestroySpeed(this.level, pos) < 0.0F) {
				continue;
			}
			// weaker toward the edge of its (shrunken) reach
			float strength = (float) (this.radius * STRENGTH_PER_RADIUS * (1.0 - Math.sqrt(pos.distToCenterSqr(this.center)) / (reach + 0.5)));
			if (strength > resistance && this.damageCalculator.shouldBlockExplode(self, this.level, pos, state, strength)) {
				blown.add(pos);
				added++;
			}
		}
		if (added > 0) {
			cir.setReturnValue(new it.unimi.dsi.fastutil.objects.ObjectArrayList<>(blown));
		}
	}
}
