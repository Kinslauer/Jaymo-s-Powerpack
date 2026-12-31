package com.AdamNew.dynamicwaters;

import java.util.Arrays;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;

/** Rivers above the sea stay full beside Flowing Fluids, pour over their steps, and only run out where they are dug into. */
public final class RiverHoldTests {
    private static void check(GameTestHelper helper, boolean ok, String what) {
        if (!ok) throw helper.assertionException(Component.literal(what));
    }

    /** Every column near the test dry, then the river's: x 1-2 at level 4 (bed 1), x 3-5 at level 2 (bed 1), z 1-3. */
    private static void river(GameTestHelper helper) {
        final BlockPos zero = helper.absolutePos(BlockPos.ZERO);
        HydrologyManager.setSeaLevel(zero.getY() - 5);
        final java.util.Map<Long, int[][]> chunks = new java.util.HashMap<>();
        for (int x = -2; x <= 9; x++) {
            for (int z = -2; z <= 9; z++) {
                final BlockPos at = helper.absolutePos(new BlockPos(x, 0, z));
                final int[][] hold = chunks.computeIfAbsent(net.minecraft.world.level.ChunkPos.pack(at.getX() >> 4, at.getZ() >> 4), k -> {
                    final int[] level = new int[256];
                    Arrays.fill(level, RiverHold.NONE);
                    return new int[][] {level, new int[256]};
                });
                if (z < 1 || z > 3 || x < 1 || x > 5) continue;
                final int i = (at.getX() & 15) + (at.getZ() & 15) * 16;
                hold[0][i] = zero.getY() + (x <= 2 ? 4 : 2);
                hold[1][i] = zero.getY() + 1;
            }
        }
        chunks.forEach((key, hold) -> RiverHold.put(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key), hold[0], hold[1]));
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 5; y++) {
                    final boolean wall = x == 0 || x == 6 || z == 0 || z == 4;
                    final boolean wet = !wall && y <= (x <= 2 ? 4 : 2);
                    helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : wet ? Blocks.WATER : Blocks.AIR);
                }
            }
        }
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 2; y <= 4; y++) {
                    helper.getLevel().scheduleTick(helper.absolutePos(new BlockPos(x, y, z)), net.minecraft.world.level.material.Fluids.WATER, 1);
                }
            }
        }
    }

    private static void full(GameTestHelper helper, String when) {
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 2; y <= (x <= 2 ? 4 : 2); y++) {
                    final var fluid = helper.getBlockState(new BlockPos(x, y, z)).getFluidState();
                    check(helper, fluid.isSource(), "the river is full " + when + " at " + x + " " + y + " " + z + ", not " + fluid);
                }
            }
        }
    }

    private static int amount(GameTestHelper helper, int x, int y, int z) {
        return helper.getBlockState(new BlockPos(x, y, z)).getFluidState().getAmount();
    }

    @GameTest(maxTicks = 300)
    public void aRiverStaysFullAndPoursOverItsStep(GameTestHelper helper) {
        river(helper);
        helper.runAfterDelay(200, () -> {
            full(helper, "after 10 seconds");
            for (int z = 1; z <= 3; z++) {
                check(helper, amount(helper, 3, 4, z) == 7, "it pours over the step at z " + z);
                check(helper, amount(helper, 3, 3, z) == 8, "and falls to the water under it at z " + z);
                check(helper, amount(helper, 4, 3, z) == 0, "and doesn't spread over the lower water at z " + z);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void aBucketTakenFillsAgain(GameTestHelper helper) {
        river(helper);
        helper.runAfterDelay(60, () -> helper.setBlock(new BlockPos(1, 4, 2), Blocks.AIR));
        helper.runAfterDelay(200, () -> {
            full(helper, "after a bucket was taken");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void aStepWalledOffStopsPouring(GameTestHelper helper) {
        river(helper);
        helper.runAfterDelay(60, () -> {
            for (int z = 1; z <= 3; z++) helper.setBlock(new BlockPos(2, 4, z), Blocks.STONE);
            for (int z = 1; z <= 3; z++) helper.setBlock(new BlockPos(2, 3, z), Blocks.STONE);
        });
        helper.runAfterDelay(360, () -> {
            for (int z = 1; z <= 3; z++) {
                check(helper, amount(helper, 3, 4, z) == 0, "nothing hangs over the step at z " + z);
                check(helper, amount(helper, 3, 3, z) == 0, "nothing hangs over the lower water at z " + z);
                check(helper, amount(helper, 3, 2, z) == 8, "the lower water is still full at z " + z);
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void aHoleInTheBankLetsWaterOut(GameTestHelper helper) {
        river(helper);
        // a closed trough beside the bank, three blocks long
        for (int x = 0; x <= 4; x++) {
            for (int z = 5; z <= 6; z++) {
                for (int y = 1; y <= 5; y++) {
                    final boolean trough = z == 5 && x >= 1 && x <= 3 && y >= 4;
                    helper.setBlock(new BlockPos(x, y, z), trough ? Blocks.AIR : Blocks.STONE);
                }
            }
        }
        helper.runAfterDelay(60, () -> {
            check(helper, amount(helper, 1, 4, 5) == 0, "the bank holds till it is dug");
            helper.setBlock(new BlockPos(1, 4, 4), Blocks.AIR);
        });
        helper.runAfterDelay(360, () -> {
            for (int x = 1; x <= 3; x++) check(helper, amount(helper, x, 4, 5) >= 7, "the trough filled at " + x + ": " + amount(helper, x, 4, 5));
            full(helper, "after filling the trough");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 500)
    public void waterDroppedInFromAboveRunsOut(GameTestHelper helper) {
        river(helper);
        helper.runAfterDelay(60, () -> {
            for (int y = 6; y <= 7; y++) helper.setBlock(new BlockPos(4, y, 2), Blocks.WATER);
        });
        helper.runAfterDelay(460, () -> {
            for (int x = 1; x <= 5; x++) {
                for (int z = 1; z <= 3; z++) {
                    for (int y = x <= 3 ? 5 : 3; y <= 7; y++) {
                        check(helper, amount(helper, x, y, z) == 0, "the river took it in at " + x + " " + y + " " + z);
                    }
                }
            }
            full(helper, "after taking it in");
            helper.succeed();
        });
    }
}
