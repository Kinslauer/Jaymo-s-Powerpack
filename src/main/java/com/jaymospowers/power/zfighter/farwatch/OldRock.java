package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The hollow rock high over the sun that the Farwatch lived in before they had their hold ({@link FarwatchHold}). On a world where it was raised it
 * goes, once: what was in anybody's chests there waits in crates in the hold's case room ({@link CaseRoom#LEFT}), and whoever's in it finds
 * themselves in the hold's bay. Where it was is still where the way in from the dark is ({@link #centre}).
 */
public final class OldRock {
	/** How high it hung (over every world's way round), and how far off the sun, least and most (blocks). */
	private static final int HIGH = 760, OFF_LEAST = 420, OFF_MOST = 900;
	/** How far from its middle anything of it was, and how much of its height is cleared a tick (blocks). */
	private static final int WIDE = 26, TALL = 16, LAYERS = 1;

	/** On deep space: whether it's there. */
	public static final AttachmentType<Boolean> RAISED = AttachmentRegistry.create(JaymosPowers.id("farwatch_station"), b -> b.persistent(Codec.BOOL));

	/** The next layer to go. */
	private static int next = -TALL;

	private OldRock() {
	}

	static void forget() {
		next = -TALL;
	}

	/** Its middle: one place in each world, by its seed. */
	public static BlockPos centre(MinecraftServer server) {
		RandomSource random = RandomSource.create(server.overworld().getSeed() ^ 0x4641525741544348L);
		double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), OFF_LEAST, OFF_MOST);
		return BlockPos.containing(SpaceFlight.SUN.x + Math.sin(a) * r, HIGH, SpaceFlight.SUN.z - Math.cos(a) * r);
	}

	static void tick(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE), hold = server.getLevel(FarwatchHold.LEVEL);
		if (space == null || hold == null || !space.getAttachedOrElse(RAISED, false)) {
			return;
		}
		BlockPos c = centre(server);
		if (server.getTickCount() % 20 == 0) {
			space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(c), 3);
			for (ServerPlayer player : List.copyOf(space.players())) {
				if (player.position().distanceTo(Vec3.atCenterOf(c)) < WIDE) {
					FarwatchHold.put(player, HoldPlan.door());
				}
			}
		}
		if (!Loaded.made(space, c.getX() - WIDE, c.getZ() - WIDE, c.getX() + WIDE, c.getZ() + WIDE)) {
			return;
		}
		List<ItemStack> left = new ArrayList<>();
		for (int i = 0; i < LAYERS && next <= TALL; i++, next++) {
			clear(space, c, next, left);
		}
		if (!left.isEmpty()) {
			List<ItemStack> all = new ArrayList<>(hold.getAttachedOrElse(CaseRoom.LEFT, List.of()));
			all.addAll(left);
			hold.setAttached(CaseRoom.LEFT, List.copyOf(all));
		}
		if (next > TALL) {
			List<PatrolCells.Held> held = space.getAttached(PatrolCells.HELD);
			if (held != null && !hold.hasAttached(PatrolCells.HELD)) {
				hold.setAttached(PatrolCells.HELD, held);
			}
			space.removeAttached(PatrolCells.HELD);
			space.removeAttached(CaseRoom.DESKS);
			space.removeAttached(RAISED);
			forget();
		}
	}

	/** The layer {@code y} over (or under) {@code c} goes; what's in anything there is added to {@code left}. */
	static void clear(ServerLevel level, BlockPos c, int y, List<ItemStack> left) {
		for (int x = -WIDE; x <= WIDE; x++) {
			for (int z = -WIDE; z <= WIDE; z++) {
				BlockPos at = c.offset(x, y, z);
				BlockState now = level.getBlockState(at);
				if (now.isAir()) {
					continue;
				}
				if (level.getBlockEntity(at) instanceof Container things) {
					for (int i = 0; i < things.getContainerSize(); i++) {
						ItemStack one = things.removeItemNoUpdate(i);
						if (!one.isEmpty()) {
							left.add(one);
						}
					}
				}
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}
}
