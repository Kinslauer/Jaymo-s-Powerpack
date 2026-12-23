package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.KitchenCompat;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Collections;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What becomes of a deer's antlers. In the autumn rut two stags' heads meet ({@code WildYear}) and each of their antlers
 * has {@link #SNAP} to break off ({@link #clash}); in the last week of winter they fall on their own ({@link #shed}), and lie
 * where the stag stood. Grazing grows them back once spring is in ({@link BreedDeer}).
 */
public final class DeerAntlers {
	/** The chance of each antler breaking in a clash (Primal's). */
	static final float SNAP = 0.15F;
	/** Late winter: a stag is asked this often (ticks), and one in this many asks sheds one antler. */
	static final int SHED_EVERY = 100, SHED_ODDS = 90;

	private static final Set<BreedDeer> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

	private DeerAntlers() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof BreedDeer deer && deer.breed.antlered) {
				LOADED.add(deer);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof BreedDeer deer) {
				LOADED.remove(deer);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(DeerAntlers::tick);
	}

	/** Winter's last week, by Jaymo's Kitchen's seasons; never without them. */
	static boolean shedding(Level level) {
		return KitchenCompat.lateWinter(level);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SHED_EVERY != 0 || LOADED.isEmpty() || !shedding(server.overworld())) {
			return;
		}
		for (BreedDeer deer : List.copyOf(LOADED)) {
			if (deer.isAlive() && !deer.isBaby() && deer.onGround() && deer.level() instanceof ServerLevel level && deer.getRandom().nextInt(SHED_ODDS) == 0) {
				boolean left = deer.leftAntler() && (!deer.rightAntler() || deer.getRandom().nextBoolean());
				if (deer.loseAntler(left)) {
					shed(level, deer);
				}
			}
		}
	}

	/** The antler lies where it fell (as an item if there's no room for it). */
	private static void shed(ServerLevel level, BreedDeer deer) {
		RandomSource random = deer.getRandom();
		AntlerBlock block = PrimalDeer.antler(deer.breed);
		BlockPos at = deer.blockPosition();
		BlockState there = level.getBlockState(at);
		BlockState lying = block.defaultBlockState().setValue(AntlerBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random))
			.setValue(AntlerBlock.RIGHT, random.nextBoolean());
		if ((there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) && lying.canSurvive(level, at)) {
			level.setBlock(at, lying, Block.UPDATE_ALL);
			level.playSound(null, at, block.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.NEUTRAL, 0.5F, 1.2F);
		} else {
			deer.spawnAtLocation(level, new ItemStack(block));
		}
	}

	/** (From the rut) {@code a}'s and {@code b}'s heads have met. */
	public static void clash(ServerLevel level, Mob a, LivingEntity b) {
		if (a instanceof BreedDeer one && b instanceof BreedDeer) {
			// (each of them charges, so each blow risks the one who strikes)
			boolean broke = false;
			for (boolean left : new boolean[] {true, false}) {
				if (one.getRandom().nextFloat() < SNAP && one.loseAntler(left)) {
					one.spawnAtLocation(level, new ItemStack(PrimalDeer.antler(one.breed)), one.getBbHeight());
					broke = true;
				}
			}
			level.playSound(null, one.getX(), one.getY(), one.getZ(), broke ? PrimalDeer.ANTLER_BREAK : PrimalDeer.RAM, SoundSource.NEUTRAL, 1.0F, 1.0F);
			if (broke) {
				one.snapped();
			}
		}
	}

	/** Whether {@code m} may go head to head: any rutting beast, but one of these deer only with both its antlers. */
	public static boolean canClash(Mob m) {
		return !(m instanceof BreedDeer deer) || deer.canClash();
	}
}
