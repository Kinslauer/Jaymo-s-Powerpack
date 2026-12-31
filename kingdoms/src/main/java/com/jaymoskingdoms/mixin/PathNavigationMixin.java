package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Climbing;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.fight.pathing.GapJumps;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.fight.pathing.Passages;
import com.jaymoskingdoms.fight.pathing.Unstick;
import com.jaymoskingdoms.VillagerFixes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands every mob's walking to {@link Unstick} after each step, so one that makes no headway works itself loose, and
 * (0.7.533) to {@link GapJumps}, so a humanoid whose path stops at the edge of a gap jumps it; and to {@link Climbing} and
 * {@link Passages}, so a fighter climbs the ladders and opens the doors its path goes through. A villager or golem takes
 * a path step as reached only once truly over it ({@link VillagerFixes#reached}), so it doesn't hop for a stair too high.
 */
@Mixin(PathNavigation.class)
abstract class PathNavigationMixin {
	@Shadow
	@Final
	protected Mob mob;
	@Shadow
	protected double speedModifier;
	@Shadow
	private int reachRange;
	@Shadow
	protected float maxDistanceToWaypoint;

	@Unique
	private final Unstick.State jaymoskingdoms$unstick = new Unstick.State();
	@Unique
	private final GapJumps.State jaymoskingdoms$gapJumps = new GapJumps.State();

	/** At the head: the game's tick returns early once a path is walked out, which is when it has given out. */
	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymoskingdoms$shortOf(CallbackInfo ci) {
		if (Downed.isDowned(this.mob)) {
			// a downed body crawling its own path (Jaymo's Powers' DownedCrawl ticks it by hand): none of the walkers' help
			return;
		}
		Unstick.shortOf(this.mob, (PathNavigation) (Object) this, this.jaymoskingdoms$unstick, this.speedModifier, this.reachRange);
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$unstick(CallbackInfo ci) {
		if (Downed.isDowned(this.mob)) {
			// (Andy, 2026-12-18: a downed NPC on the shore "spinning on the ground and goes flying") a crawler is not hopped loose,
			// heaved up out of the water, sent leaping a gap or up a ladder, or through doors: it only crawls
			this.jaymoskingdoms$unstick.reset();
			return;
		}
		Unstick.tick(this.mob, (PathNavigation) (Object) this, this.jaymoskingdoms$unstick, this.speedModifier, this.reachRange);
		GapJumps.tick(this.mob, (PathNavigation) (Object) this, this.jaymoskingdoms$gapJumps, this.speedModifier);
		// a fighter climbs the ladder its path takes, and opens the doors on it
		Climbing.tick(this.mob, (PathNavigation) (Object) this, this.speedModifier);
		Passages.tick(this.mob, (PathNavigation) (Object) this);
	}

	/**
	 * A new path is trimmed by reading the block at every step of it (for cauldrons). Its end can lie in land still being
	 * made, and that read held the whole server up till it was (over 4 s on the Deck): there it's taken for air, untrimmed.
	 */
	@WrapOperation(method = "trimPath",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState jaymoskingdoms$trimLoaded(Level level, BlockPos pos, Operation<BlockState> original) {
		return Loaded.made(level, pos) ? original.call(level, pos) : Blocks.AIR.defaultBlockState();
	}

	@WrapOperation(method = "followThePath", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/pathfinder/Path;advance()V"))
	private void jaymoskingdoms$reached(Path path, Operation<Void> original) {
		if (VillagerFixes.reached(this.mob, path, this.maxDistanceToWaypoint)) {
			original.call(path);
		}
	}
}
