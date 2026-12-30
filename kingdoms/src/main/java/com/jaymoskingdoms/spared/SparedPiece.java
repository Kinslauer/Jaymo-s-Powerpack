package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The piece of the {@link Spared} that goes with the prison's gate when it's broken from inside: a hole where it stood, torn outward, with a few bits of the ground left hanging over it. */
final class SparedPiece {
	// ---- tuning ----
	/** How wide it is from its middle, how deep there, and how high over the ground everything goes with it (blocks). */
	static final double WIDE = 27.0, DEEP = 21.0;
	private static final int HIGH = 16;
	/** How many columns of it go a tick. */
	private static final int COLUMNS = 70;
	/** The bits left hanging: where each is from the middle, how wide, and how far up it's gone. */
	private static final int[][] BITS = {{-9, 6, 3, 18}, {12, -4, 2, 21}, {3, -15, 2, 19}, {-16, -9, 2, 23}, {8, 14, 3, 24}, {-3, -2, 2, 29}};
	private static final int BIT_THICK = 4;

	private static final String GONE = "prison_gone", TORN = "prison_torn";
	private static List<int[]> columns = List.of();
	private static int next;

	private SparedPiece() {
	}

	static void clear() {
		columns = List.of();
		next = 0;
	}

	/** Whether the gate's gone, and the prison with it. */
	static boolean gone(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(GONE, false);
	}

	/** The gate's broken: it goes as soon as there's anybody there. */
	static void goes(ServerLevel level) {
		SparedBook.write(level, book -> book.putBoolean(GONE, true));
	}

	/** How far down the hole goes at (x, z) from its middle; 0 outside it. */
	static int depth(int x, int z) {
		double a = Math.atan2(z, x), wide = WIDE + 2.2 * Math.sin(a * 5.0 + 1.3) + 1.3 * Math.sin(a * 11.0), r = Math.hypot(x, z);
		return r >= wide ? 0 : 3 + (int) Math.round((DEEP - 3.0) * Math.sqrt(1.0 - r * r / (wide * wide)));
	}

	static void tick(ServerLevel level, Country land) {
		if (!gone(level) || SparedBook.read(level).getBooleanOr(TORN, false)) {
			return;
		}
		BlockPos middle = land.at(Place.PRISON).atY(SparedFolk.ground(level, land, Place.PRISON));
		int off = (int) WIDE + 5;
		if (!com.jaymoskingdoms.Loaded.made(level, middle.getX() - off, middle.getZ() - off, middle.getX() + off, middle.getZ() + off)) {
			return;
		}
		if (columns.isEmpty()) {
			// (torn outward from the gate)
			List<int[]> all = new ArrayList<>();
			for (int x = -off; x <= off; x++) {
				for (int z = -off; z <= off; z++) {
					if (depth(x, z) > 0) {
						all.add(new int[] {x, z});
					}
				}
			}
			all.sort(java.util.Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
			columns = all;
			next = 0;
			level.playSound(null, middle, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 6.0F, 0.5F);
			for (ServerPlayer player : level.players()) {
				if (Math.hypot(player.getX() - middle.getX(), player.getZ() - middle.getZ()) < WIDE + 4.0) {
					player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 160, 0));
				}
			}
		}
		for (int i = 0; i < COLUMNS && next < columns.size(); i++) {
			int[] c = columns.get(next++);
			column(level, middle, c[0], c[1]);
		}
		if (level.getGameTime() % 8L == 0L) {
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, middle.getX() + 0.5, middle.getY() + 3.0, middle.getZ() + 0.5, 120, 9.0, 5.0, 9.0, 0.3);
			level.playSound(null, middle, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 5.0F, 0.5F);
		}
		if (next >= columns.size()) {
			clear();
			SparedBook.write(level, book -> book.putBoolean(TORN, true));
		}
	}

	private static void column(ServerLevel level, BlockPos middle, int x, int z) {
		int deep = depth(x, z), lift = 0;
		for (int[] bit : BITS) {
			if (Math.hypot(x - bit[0], z - bit[1]) <= bit[2] + 0.3) {
				lift = bit[3];
			}
		}
		BlockState[] kept = new BlockState[BIT_THICK];
		for (int i = 0; i < BIT_THICK; i++) {
			kept[i] = level.getBlockState(middle.offset(x, -i, z));
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = HIGH; y > -deep; y--) {
			at.setWithOffset(middle, x, y, z);
			if (!level.getBlockState(at).isAir()) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		for (int i = 0; lift > 0 && i < BIT_THICK; i++) {
			if (!kept[i].isAir()) {
				level.setBlock(at.setWithOffset(middle, x, lift - i, z), kept[i], Block.UPDATE_CLIENTS);
			}
		}
	}
}
