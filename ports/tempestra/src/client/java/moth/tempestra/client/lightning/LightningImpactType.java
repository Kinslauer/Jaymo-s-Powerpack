package moth.tempestra.client.lightning;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public enum LightningImpactType {
    NORMAL,
    SOUL_FIRE,
    COPPER;

    public static LightningImpactType at(ClientLevel world, Vec3 contact) {
        BlockPos impactPos = BlockPos.containing(contact.x, contact.y - 1.0E-6D, contact.z);
        if (!world.hasChunkAt(impactPos)) {
            return NORMAL;
        }

        BlockState state = world.getBlockState(impactPos);
        if (isCopper(state)) {
            return COPPER;
        }
        if (state.is(Blocks.SOUL_FIRE)
                || state.is(BlockTags.SOUL_FIRE_BASE_BLOCKS)
                || world.getBlockState(impactPos.above()).is(Blocks.SOUL_FIRE)) {
            return SOUL_FIRE;
        }
        return NORMAL;
    }

    private static boolean isCopper(BlockState state) {
        return state.is(BlockTags.COPPER);
    }
}
