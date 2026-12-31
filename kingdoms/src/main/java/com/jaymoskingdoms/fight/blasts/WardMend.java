package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.CreeperWard;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.HeritageKits;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Warded ground mends itself (Andy, 2026-11-30: "craters caused within wards should repair themselves too, faster than the
 * wild regrow"). Ordinary blasts leave their holes (mending is only for the great ultimates), but inside a ward, the court
 * wizard's over a kingdom's plot ({@link CreeperWard}) or an Obsidian-born's Rune of Warding ({@link HeritageKits}), what a
 * blast breaks comes back as it was: TNT's, a cannon's, a mangonel's, a mortar's. The blocks are taken without dropping
 * anything (so nothing is doubled), and after {@link #DELAY} they come back one by one from the bottom of the hole up, a few
 * a second, each with a shimmer of the ward's blue. A spot someone has filled meanwhile is left as they made it.
 * <p>A creeper's blast in a court wizard's ward keeps that ward's own quick rewind. Saved, so a crater half mended when the
 * server stops goes on mending.
 */
public final class WardMend {
	/** How long a warded hole waits before it starts to mend (ticks: half a minute). */
	static final long DELAY = 20L * 30L;
	/** How often blocks come back (ticks), how many each time on a level, and the most waiting on a level. */
	static final int EVERY = 5, EACH = 2, MOST = 6000;
	/** The ward's shimmer (CreeperWard's blue). */
	static final int COLOUR = 0x4488FF;

	/** A block to put back: where, what stood there, and from when. */
	record Piece(long pos, BlockState state, long due) {
		static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("pos").forGetter(Piece::pos),
			BlockState.CODEC.fieldOf("state").forGetter(Piece::state),
			Codec.LONG.fieldOf("due").forGetter(Piece::due)).apply(i, Piece::new));
	}

	/** On each level: the warded blocks waiting to come back. Saved. */
	static final AttachmentType<List<Piece>> PIECES = AttachmentRegistry.create(JaymosKingdoms.id("ward_mend"),
		builder -> builder.persistent(Piece.CODEC.listOf()));

	private WardMend() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WardMend::tick);
	}

	/** Whether {@code pos} lies inside a ward: a court wizard's warded plot, or a live Rune of Warding's circle. */
	public static boolean warded(ServerLevel level, BlockPos pos) {
		return plot(level, pos) || HeritageKits.obsidianWarded(level, pos);
	}

	/** Whether {@code pos} lies inside a court wizard's warded plot. */
	static boolean plot(ServerLevel level, BlockPos pos) {
		MinecraftServer server = level.getServer();
		return level == Factions.level(server) && CreeperWard.isWarded(server, pos);
	}

	/**
	 * A blast is breaking {@code state} at {@code pos}, inside a ward: it's taken without a drop (left as air, or the water
	 * it held) and noted to come back. Whether it could be taken (not a block that holds things, not unbreakable).
	 */
	public static boolean take(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0.0F
			|| state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return false;
		}
		List<Piece> pieces = new ArrayList<>(level.getAttachedOrElse(PIECES, List.of()));
		if (pieces.size() >= MOST) {
			return false;
		}
		long key = pos.asLong();
		pieces.removeIf(p -> p.pos() == key);
		pieces.add(new Piece(key, state, level.getGameTime() + DELAY));
		level.setAttached(PIECES, List.copyOf(pieces));
		BlockState left = state.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : state.getFluidState().createLegacyBlock();
		level.setBlock(pos, left, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		return true;
	}

	/**
	 * A vanilla blast is about to break {@code targets}: those inside a court wizard's warded plot are taken out of the list
	 * and noted to come back. Not a creeper's (that ward rewinds those itself, quickly), and not inside a Rune of Warding
	 * (it rewinds a vanilla blast at once, {@link HeritageKits}).
	 */
	public static void explosion(ServerLevel level, List<BlockPos> targets) {
		for (Iterator<BlockPos> it = targets.iterator(); it.hasNext(); ) {
			BlockPos pos = it.next();
			if (plot(level, pos) && take(level, pos.immutable(), level.getBlockState(pos))) {
				it.remove();
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			List<Piece> pieces = level.getAttached(PIECES);
			if (pieces == null || pieces.isEmpty()) {
				continue;
			}
			long now = level.getGameTime();
			List<Piece> due = new ArrayList<>();
			for (Piece p : pieces) {
				if (p.due() <= now && Loaded.made(level, BlockPos.of(p.pos()))) {
					due.add(p);
				}
			}
			if (due.isEmpty()) {
				continue;
			}
			// the bottom of the hole first
			due.sort(Comparator.comparingInt(p -> BlockPos.getY(p.pos())));
			List<Piece> left = new ArrayList<>(pieces);
			for (int i = 0; i < Math.min(EACH, due.size()); i++) {
				Piece p = due.get(i);
				left.remove(p);
				BlockPos pos = BlockPos.of(p.pos());
				if (!level.getBlockState(pos).canBeReplaced()) {
					// someone filled it: theirs it stays
					continue;
				}
				level.setBlock(pos, p.state(), Block.UPDATE_ALL);
				Fx.burst(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, COLOUR, 0.6F, 6, 0.3, 0.3, 0.3);
				level.playSound(null, pos, p.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.4F, 1.2F);
			}
			level.setAttached(PIECES, List.copyOf(left));
		}
	}
}
