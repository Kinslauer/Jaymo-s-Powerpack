package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** What {@code farwatch.OskarsWay} needs of the joined land to put it back as it was: its middle, whose lands are in it, and the turning itself. */
public final class PangaeaWay {
	private PangaeaWay() {
	}

	/** Whether there's a joined land in the Overworld's place, and nothing's changing it just now. */
	public static boolean open() {
		return Pangaea.joined() && !PangaeaSwitch.busy();
	}

	/** The middle of the joined land ({x, z}). */
	public static int @Nullable [] middle(MinecraftServer server) {
		PangaeaLand land = Pangaea.land(server.overworld());
		return land == null ? null : new int[] {land.plan().middleX(), land.plan().middleZ()};
	}

	/** Every world with a lord whose word can be asked for: all that are in it but the Overworld itself and the Wroth. */
	public static List<String> askable(MinecraftServer server) {
		PangaeaLand land = Pangaea.land(server.overworld());
		List<String> out = new ArrayList<>();
		if (land != null) {
			for (World world : World.values()) {
				if (world != World.OVERWORLD && world != World.WROTH && land.plan().pieces().containsValue(world)) {
					out.add(world.name());
				}
			}
		}
		return out;
	}

	public static Component name(String world) {
		return PangaeaHolds.name(World.valueOf(world));
	}

	/** Where the nearest piece of {@code world} is from {@code from}: which way (eighths from north round by east), and how far (blocks). Null if there's none. */
	public static int @Nullable [] nearest(ServerLevel level, BlockPos from, String world) {
		PangaeaLand land = Pangaea.land(level);
		int[] best = null;
		for (Map.Entry<Long, World> piece : land == null ? List.<Map.Entry<Long, World>>of() : land.plan().pieces().entrySet()) {
			if (!piece.getValue().name().equals(world)) {
				continue;
			}
			double[] at = land.plan().heart((int) (piece.getKey() >> 32), piece.getKey().intValue());
			double x = at[0] - from.getX(), z = at[1] - from.getZ();
			int far = (int) Math.hypot(x, z);
			if (best == null || far < best[1]) {
				best = new int[] {Math.floorMod((int) Math.round(Mth.atan2(x, -z) / (Math.PI / 4.0)), 8), far};
			}
		}
		return best;
	}

	/** Bare level ground for a workshop near (x, z), or null while there's none that's loaded. */
	public static @Nullable BlockPos ground(ServerLevel level, int x, int z) {
		for (int i = 0; i < 6; i++) {
			BlockPos at = PangaeaCamps.find(level, new BlockPos(x + level.getRandom().nextInt(120) - 60, 0, z + level.getRandom().nextInt(120) - 60), "coils", 0, List.of());
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** Oskar's coils go up at {@code at}. */
	public static void raise(ServerLevel level, BlockPos at) {
		PangaeaCamps.raise(level, at, World.OVERWORLD, "coils", at, 0);
	}

	/** The old land comes back, watched from space as the joining was; the lords and their people go with the joined one. */
	public static void back(MinecraftServer server) {
		server.overworld().removeAttached(PangaeaHolds.HOLDS);
		PangaeaHolds.clear();
		PangaeaSwitch.undo(true);
	}
}
