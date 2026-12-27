package com.jaymospowers.power.zfighter.pangaea;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Base64;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Scratch, not for merging: writes pictures of the joined land to the log, as heights and map colours. */
public class ScratchPictureTests {
	private static final int WIDE = 26;

	static {
		// (whatever test comes first, a server that never gets done says so and stops, so its log can be read)
		Thread end = new Thread(() -> {
			try {
				Thread.sleep(420000L);
			} catch (InterruptedException e) {
				return;
			}
			Runtime.getRuntime().halt(3);
		}, "picture end");
		end.setDaemon(true);
		end.start();
	}

	@GameTest(maxTicks = 6000)
	public void pictures(GameTestHelper helper) throws Exception {
		ServerLevel level = helper.getLevel().getServer().getLevel(Pangaea.TRIAL);
		PangaeaPlan plan = Pangaea.trial().plan();
		// three places where pieces of different worlds meet, well inland
		java.util.List<int[]> places = new java.util.ArrayList<>();
		java.util.Set<PangaeaPlan.World> seen = java.util.EnumSet.noneOf(PangaeaPlan.World.class);
		for (int k = 0; k < 3; k++) {
			int best = 0;
			int[] at = null;
			for (int x = -2200; x <= 2200; x += 100) {
				for (int z = -2200; z <= 2200; z += 100) {
					java.util.Set<PangaeaPlan.World> has = java.util.EnumSet.noneOf(PangaeaPlan.World.class);
					for (int i = -120; i <= 120; i += 60) {
						for (int j = -120; j <= 120; j += 60) {
							PangaeaPlan.Spot spot = plan.at(x + i, z + j);
							if (spot.land()) {
								has.add(spot.world());
							}
						}
					}
					has.removeAll(seen);
					if (has.size() > best) {
						best = has.size();
						at = new int[] {x, z};
					}
				}
			}
			if (at == null) {
				break;
			}
			for (int i = -120; i <= 120; i += 60) {
				for (int j = -120; j <= 120; j += 60) {
					seen.add(plan.at(at[0] + i, at[1] + j).world());
				}
			}
			places.add(at);
		}
		int[] city = Pangaea.trial().city;
		places.add(new int[] {city[0] * 16, city[1] * 16});
		int[] n = {0, 0};
		Thread watch = new Thread(() -> {
			int last = -1, still = 0;
			for (int t = 0; t < 40; t++) {
				try {
					Thread.sleep(10000L);
				} catch (InterruptedException e) {
					return;
				}
				int now = n[0] * 100000 + n[1];
				System.out.println("PICTURE watch " + n[0] + " " + n[1]);
				still = now == last ? still + 1 : 0;
				last = now;
				if (still == 4) {
					Thread.getAllStackTraces().forEach((thread, stack) -> {
						if (thread.getName().contains("Server thread") || thread.getName().contains("Worker")) {
							System.out.println("PICTURE stack " + thread.getName() + " " + thread.getState());
							for (int i = 0; i < Math.min(28, stack.length); i++) {
								System.out.println("PICTURE    " + stack[i]);
							}
						}
					});
					Runtime.getRuntime().halt(3);
				}
			}
		}, "picture watch");
		watch.setDaemon(true);
		watch.start();
		long[] began = {System.nanoTime()};
		short[][] tall = new short[places.size()][WIDE * 16 * WIDE * 16];
		byte[][] colour = new byte[places.size()][WIDE * 16 * WIDE * 16];
		short[][] foot = new short[places.size()][WIDE * 16 * WIDE * 16];
		short[][] ground = new short[places.size()][WIDE * 16 * WIDE * 16];
		byte[][] under = new byte[places.size()][WIDE * 16 * WIDE * 16];
		helper.onEachTick(() -> {
			for (int k = 0; k < 6; k++) {
				if (n[0] >= places.size()) {
					helper.succeed();
					return;
				}
				int[] at = places.get(n[0]);
				int cx = (at[0] >> 4) - WIDE / 2 + n[1] % WIDE, cz = (at[1] >> 4) - WIDE / 2 + n[1] / WIDE;
				LevelChunk chunk = level.getChunk(cx, cz);
				for (int i = 0; i < 256; i++) {
					int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
					BlockPos pos = new BlockPos((cx << 4) + (i & 15), y, (cz << 4) + (i >> 4));
					BlockState state = chunk.getBlockState(pos);
					int o = ((n[1] / WIDE) * 16 + (i >> 4)) * WIDE * 16 + (n[1] % WIDE) * 16 + (i & 15);
					tall[n[0]][o] = (short) y;
					colour[n[0]][o] = (byte) state.getMapColor(level, pos).id;
					// where what's on top ends, and what lies under it: 12 blocks of air or more is a gap
					int bottom = y, gap = 0, low = y;
					for (int down = y - 1; down > y - 260 && down > level.getMinY(); down--) {
						if (chunk.getBlockState(pos.atY(down)).isAir()) {
							if (++gap == 12) {
								break;
							}
						} else {
							gap = 0;
							bottom = down;
						}
						if (y - bottom > 70) {
							break;
						}
					}
					if (gap == 12) {
						low = bottom - 12;
						while (low > level.getMinY() && chunk.getBlockState(pos.atY(low)).isAir()) {
							low--;
						}
					}
					foot[n[0]][o] = (short) bottom;
					ground[n[0]][o] = (short) low;
					under[n[0]][o] = (byte) chunk.getBlockState(pos.atY(low)).getMapColor(level, pos.atY(low)).id;
				}
				if (++n[1] == WIDE * WIDE) {
					try {
						ByteArrayOutputStream raw = new ByteArrayOutputStream();
						try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
							for (short s : tall[n[0]]) {
								out.writeShort(s);
							}
							out.write(colour[n[0]]);
							for (short s : foot[n[0]]) {
								out.writeShort(s);
							}
							for (short s : ground[n[0]]) {
								out.writeShort(s);
							}
							out.write(under[n[0]]);
						}
						String text = Base64.getEncoder().encodeToString(raw.toByteArray());
						System.out.println("PICTURE place " + n[0] + " " + at[0] + " " + at[1] + " " + WIDE * 16 + " " + (System.nanoTime() - began[0]) / 1000000L / n[1] + "ms/chunk " + plan.at(at[0], at[1]));
						for (int c = 0; c < text.length(); c += 6000) {
							System.out.println("PICTURE data " + n[0] + " " + text.substring(c, Math.min(text.length(), c + 6000)));
						}
					} catch (java.io.IOException e) {
						throw new IllegalStateException(e);
					}
					began[0] = System.nanoTime();
					n[1] = 0;
					n[0]++;
				}
			}
		});
	}
}
