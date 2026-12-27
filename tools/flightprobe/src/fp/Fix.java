package fp;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
public final class Fix {
	public static final boolean ON = Boolean.getBoolean("fp.fix");
	public static int skipped, held, tele;
	public static boolean made(ServerLevel level, AABB box) {
		for (int x = Mth.floor(box.minX - 1) >> 4; x <= Mth.floor(box.maxX + 1) >> 4; x++) for (int z = Mth.floor(box.minZ - 1) >> 4; z <= Mth.floor(box.maxZ + 1) >> 4; z++)
			if (level.getChunkSource().getChunkNow(x, z) == null) return false;
		return true;
	}
}
