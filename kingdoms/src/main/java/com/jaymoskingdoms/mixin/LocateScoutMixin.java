package com.jaymoskingdoms.mixin;

import com.google.common.base.Stopwatch;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Scout;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.datafixers.util.Pair;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceOrTagKeyArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.commands.LocateCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code /locate structure} searches with vanilla's findNearestMapStructure, which makes each likely chunk on the server
 * thread to be sure, out to 100 rings of the structure's spacing. On the Deck a village search held the server thread for
 * 129 s and then 89 s (2026-12-16), and everyone on timed out. Here the place is predicted with {@link Scout} instead (no
 * chunk made, the shared village pool's draw checked), nearest first, over the same radius, in the realm the player stands
 * in, and the search stops after {@link #BUDGET_NANOS}: what it hasn't reached by then reads as not found, and the log says
 * so. Structures placed on rings (strongholds) still go to the game's own ring search, which looks at a few hundred spots
 * at most; with others in the same tag, the nearer of the two answers wins, as in vanilla. Structures Scout has nothing
 * to search for in this realm go to the game's search, as before.
 * <p>
 * It runs at the head of the command, not at the search call: Integrated API and Repurposed Structures cancel at that call
 * for their own tags (the Integrated Villages are in {@code #minecraft:village}) and search the vanilla way out to 2000
 * rings. Its priority puts it after Moog's Structure Lib's own head check, which answers for a structure its config turns
 * off or replaces.
 */
@Mixin(value = LocateCommand.class, priority = 1100)
abstract class LocateScoutMixin {
	/** How long a /locate may hold the server thread before it gives up (a client times out after 30 s). */
	@Unique
	private static final long BUDGET_NANOS = 5_000_000_000L;

	@Shadow
	@Final
	private static DynamicCommandExceptionType ERROR_STRUCTURE_INVALID;

	@Shadow
	@Final
	private static DynamicCommandExceptionType ERROR_STRUCTURE_NOT_FOUND;

	@Shadow
	private static Optional<? extends HolderSet.ListBacked<Structure>> getHolders(ResourceOrTagKeyArgument.Result<Structure> resourceOrTag,
		Registry<Structure> registry) {
		throw new AssertionError();
	}

	@Inject(method = "locateStructure", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$scoutNotMake(CommandSourceStack source, ResourceOrTagKeyArgument.Result<Structure> what,
		CallbackInfoReturnable<Integer> cir) throws CommandSyntaxException {
		ServerLevel level = source.getLevel();
		if (!level.getServer().isSameThread()) {
			return;
		}
		HolderSet<Structure> target = getHolders(what, level.registryAccess().lookupOrThrow(Registries.STRUCTURE))
			.orElseThrow(() -> ERROR_STRUCTURE_INVALID.create(what.asPrintable()));
		BlockPos from = BlockPos.containing(source.getPosition());
		Stopwatch watch = Stopwatch.createStarted(Util.TICKER);
		Scout.Located located = Scout.locate(level, target, from, 100, BUDGET_NANOS);
		if (!located.searchable()) {
			return;
		}
		Pair<BlockPos, Holder<Structure>> found = located.found();
		if (!located.onRings().isEmpty()) {
			found = jaymoskingdoms$nearer(from, found, level.getChunkSource().getGenerator()
				.findNearestMapStructure(level, HolderSet.direct(located.onRings()), from, 100, false));
		}
		watch.stop();
		if (found == null) {
			if (located.outOfTime()) {
				JaymosKingdoms.LOGGER.info("/locate {} gave up after {} s without finding one: past that it would hold the server too long",
					what.asPrintable(), BUDGET_NANOS / 1_000_000_000L);
			}
			throw ERROR_STRUCTURE_NOT_FOUND.create(what.asPrintable());
		}
		cir.setReturnValue(LocateCommand.showLocateResult(source, what, from, found, "commands.locate.structure.success", false, watch.elapsed()));
	}

	/** Whichever of {@code a} and {@code b} is nearer {@code from} across the ground (either may be null). */
	@Unique
	private static @Nullable Pair<BlockPos, Holder<Structure>> jaymoskingdoms$nearer(BlockPos from, @Nullable Pair<BlockPos, Holder<Structure>> a,
		@Nullable Pair<BlockPos, Holder<Structure>> b) {
		if (a == null || b == null) {
			return a == null ? b : a;
		}
		return jaymoskingdoms$flat(from, b.getFirst()) < jaymoskingdoms$flat(from, a.getFirst()) ? b : a;
	}

	@Unique
	private static long jaymoskingdoms$flat(BlockPos from, BlockPos to) {
		long dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		return dx * dx + dz * dz;
	}
}
