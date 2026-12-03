package moth.tempestra.client.lightning;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelReader;

final class LightningVisualGeometry {
    private static final double LIGHTNING_ROD_STRIKE_EPSILON = 1.0E-6D;

    private LightningVisualGeometry() {
    }

    static boolean canCreateVisualSplits(LightningBolt entity, LevelReader world) {
        return entity.getCause() == null && !strikesLightningRod(world, entity.position());
    }

    static long seed(LightningBolt entity, Vec3 contact, long worldTime) {
        long seed = entity.getUUID().getMostSignificantBits() ^ Long.rotateLeft(entity.getUUID().getLeastSignificantBits(), 17);
        seed ^= ((long) entity.getId()) * 0x9E3779B97F4A7C15L;
        seed ^= Double.doubleToLongBits(contact.x * 31.0D);
        seed ^= Long.rotateLeft(Double.doubleToLongBits(contact.y * 17.0D), 21);
        seed ^= Long.rotateLeft(Double.doubleToLongBits(contact.z * 13.0D), 42);
        seed ^= worldTime * 0xD1B54A32D192ED03L;
        return seed;
    }

    private static boolean strikesLightningRod(LevelReader world, Vec3 pos) {
        if (world == null) {
            return false;
        }

        BlockPos affectedPos = BlockPos.containing(pos.x, pos.y - LIGHTNING_ROD_STRIKE_EPSILON, pos.z);
        return world.hasChunkAt(affectedPos) && world.getBlockState(affectedPos).is(BlockTags.LIGHTNING_RODS);
    }
}
