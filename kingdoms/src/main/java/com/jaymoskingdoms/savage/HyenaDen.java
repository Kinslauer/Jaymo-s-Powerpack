package com.jaymoskingdoms.savage;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * The hyena den (Lore.md, "The savage lowlands, more"): an old burrow in the mound veld, a scooped dome of coarse earth with
 * a doorway and a chamber, a bone block on its floor as the heart. A hyena keeps near the den it knows and breeds the
 * likelier for it ({@link Hyena}); a player who leaves it be is welcome, and one who digs into it or hurts a pup there is not.
 * Nothing is done to that player beyond that: the clan's hyenas still fight only if struck, and the favour is only the
 * quicker friendship and the gift at the den mouth when a pup is born.
 */
public final class HyenaDen {
	/** The scoreboard tag put on a player who dug into a den or hurt a pup there; the clan's favour is lost for them. */
	public static final String DISTURBED = "jaymoskingdoms_den_disturbed";
	/** A hyena looks this far for its den's heart (and this far up and down), and how far from a heart a dug block counts as disturbing it. */
	static final int SEEK = 20, SEEK_HEIGHT = 3, DISTURB_REACH = 5;
	/** A pup's birth is a gift to a player this near the den. */
	static final double WELCOME_RANGE = 32.0;

	private HyenaDen() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel && (state.is(Blocks.COARSE_DIRT) || state.is(Blocks.DIRT) || state.is(Blocks.BONE_BLOCK))
				&& find(level, pos, DISTURB_REACH) != null) {
				player.addTag(DISTURBED);
			}
		});
	}

	/** The heart (bone block) of a den within {@code reach} blocks of {@code from}, or null. Never loads a chunk. */
	static @Nullable BlockPos find(Level level, BlockPos from, int reach) {
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (!level.hasChunkAt(from.offset(dx, 0, dz))) {
					continue;
				}
				for (int dy = -SEEK_HEIGHT; dy <= SEEK_HEIGHT; dy++) {
					BlockPos p = from.offset(dx, dy, dz);
					if (level.getBlockState(p).is(Blocks.BONE_BLOCK)) {
						return p;
					}
				}
			}
		}
		return null;
	}

	/** Whether this player has left the den alone. */
	static boolean welcome(Player player) {
		return !player.entityTags().contains(DISTURBED);
	}

	/** A pup is born at the den: a gift at the den mouth for the nearest player who has left it be. */
	static void gift(ServerLevel level, BlockPos den, Hyena mother) {
		Player nearest = level.getNearestPlayer(den.getX() + 0.5, den.getY(), den.getZ() + 0.5, WELCOME_RANGE, e -> e instanceof Player p && welcome(p));
		if (nearest != null) {
			ItemEntity drop = new ItemEntity(level, den.getX() + 0.5, den.getY() + 1.2, den.getZ() + 0.5,
				new ItemStack(Hyena.GIFTS[mother.getRandom().nextInt(Hyena.GIFTS.length)]));
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		}
	}
}
