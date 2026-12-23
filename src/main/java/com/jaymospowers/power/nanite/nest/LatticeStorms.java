package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.server.NaniteDeeds;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Storms on Lattice: lightning that comes down on or beside it charges it for a minute, and the lattice joined to it (see
 * LatticeBlock), and nanites in anyone standing beside charged lattice drink from it ({@link #chargedNear}). Any bolt does it,
 * a storm's or one someone calls down.
 */
public final class LatticeStorms {
	private LatticeStorms() {
	}

	/** Lattice this close to a strike charges (blocks, each way)... */
	public static final int STRUCK = 6;
	/** ...and the lattice joined to it, this far from the strike, up to this many blocks. */
	public static final int SPREAD = 24;
	/** How near (blocks) someone sees it happen. */
	private static final double WATCHED = 48.0;
	public static final int MOST = 256;
	/** Charged Lattice within this many blocks feeds you energy... */
	public static final double NEAR = 2.5;
	/** ...this much a tick (10 a second), even while a power runs. */
	public static final float FEED = 0.5F;

	public static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LightningBolt bolt) {
				struck(level, bolt.blockPosition());
			}
		});
	}

	private static boolean lattice(final BlockState state) {
		return state.is(NestBlocks.LATTICE);
	}

	/**
	 * Every lattice block in this box, on land that's loaded. Whole sections without any are passed over at a glance (by what
	 * kinds of block they hold), so with no lattice about this reads next to nothing. Stops when {@code each} says so.
	 */
	private static boolean each(final Level level, final BlockPos from, final BlockPos to, final BiPredicate<BlockPos, BlockState> each) {
		for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) {
			for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
				if (!(level.getChunkSource().getChunkNow(cx, cz) instanceof LevelChunk chunk)) {
					continue;
				}
				for (int cy = SectionPos.blockToSectionCoord(Math.max(from.getY(), level.getMinY())); cy <= SectionPos.blockToSectionCoord(Math.min(to.getY(), level.getMaxY())); cy++) {
					final LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(cy));
					if (section.hasOnlyAir() || !section.maybeHas(LatticeStorms::lattice)) {
						continue;
					}
					for (BlockPos p : BlockPos.betweenClosed(Math.max(from.getX(), cx << 4), Math.max(from.getY(), cy << 4), Math.max(from.getZ(), cz << 4),
						Math.min(to.getX(), (cx << 4) + 15), Math.min(to.getY(), (cy << 4) + 15), Math.min(to.getZ(), (cz << 4) + 15))) {
						final BlockState state = section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
						if (lattice(state) && each.test(p, state)) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/** Lightning came down here: the lattice near it charges, and the lattice joined to that. Returns how many blocks. */
	public static int struck(final ServerLevel level, final BlockPos at) {
		final ArrayDeque<BlockPos> open = new ArrayDeque<>();
		final Set<BlockPos> seen = new HashSet<>();
		each(level, at.offset(-STRUCK, -STRUCK, -STRUCK), at.offset(STRUCK, STRUCK, STRUCK), (p, state) -> {
			final BlockPos q = p.immutable();
			seen.add(q);
			open.add(q);
			return false;
		});
		int charged = 0;
		while (!open.isEmpty() && charged < MOST) {
			final BlockPos p = open.poll();
			LatticeBlock.charge(level, p);
			charged++;
			for (Direction d : Direction.values()) {
				final BlockPos q = p.relative(d);
				if (!seen.contains(q) && q.closerThan(at, SPREAD) && level.isLoaded(q) && lattice(level.getBlockState(q))) {
					seen.add(q);
					open.add(q);
				}
			}
		}
		if (charged > 0) {
			level.playSound(null, at, NanoSounds.LATTICE_CHARGE, SoundSource.BLOCKS, 2.0F, 1.0F);
			for (ServerPlayer player : level.players()) {
				if (player.blockPosition().closerThan(at, WATCHED)) {
					NaniteDeeds.award(player, "caught_lightning");
				}
			}
		}
		return charged;
	}

	/** Is there charged lattice within reach of this player? */
	public static boolean chargedNear(final Player player) {
		return each(player.level(), BlockPos.containing(player.getX() - NEAR, player.getY() - NEAR, player.getZ() - NEAR),
			BlockPos.containing(player.getX() + NEAR, player.getY() + player.getBbHeight() + NEAR, player.getZ() + NEAR),
			(p, state) -> state.getValue(LatticeBlock.CHARGED));
	}
}
