package com.jaymoskingdoms.savage;

import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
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
	/** The tag put on a player the clan has noted passing its den quietly, so the hint shows once. */
	public static final String GREETED = "jaymoskingdoms_den_greeted";
	/** A player this near a den is watched by its clan; a corpse that died within this many ticks, lying this near the heart, is a fresh one. */
	static final double WATCH_RANGE = 12.0;
	static final int FRESH_TICKS = 3600, CORPSE_REACH = 5;
	/** A pup's birth is a gift to a player this near the den. */
	static final double WELCOME_RANGE = 32.0;

	private HyenaDen() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (player instanceof ServerPlayer sp && (state.is(Blocks.COARSE_DIRT) || state.is(Blocks.DIRT) || state.is(Blocks.BONE_BLOCK))
				&& find(level, pos, DISTURB_REACH) != null) {
				disturb(sp);
			}
		});
	}

	/** The heart (bone block) of a den within {@code reach} blocks of {@code from}, or null. Never loads a chunk. */
	static @Nullable BlockPos find(Level level, BlockPos from, int reach) {
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (!Loaded.made(level, from.getX() + dx, from.getZ() + dz)) {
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

	/** The player has dug into a den or hurt a pup: the clan's favour is lost (said once). */
	static void disturb(ServerPlayer player) {
		if (player.entityTags().add(DISTURBED)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hyena_den.lost").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}

	/** Meat brought to the clan (fed by hand or left for it to eat at the den) or a fresh body left at the den earns the favour back. */
	static void forgive(Player player) {
		if (player instanceof ServerPlayer sp && sp.entityTags().remove(DISTURBED)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hyena_den.forgiven").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}

	/**
	 * Run now and then by a hyena of the den: a player who has passed it quietly is told once that the clan watches them
	 * (the favour is theirs), and one who dug into it is forgiven if a fresh Kitchen corpse (a kill, not a person's and not
	 * a hyena's) lies at the den.
	 */
	static void watch(ServerLevel level, BlockPos den) {
		boolean fresh = false, looked = false;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.distanceToSqr(den.getX() + 0.5, den.getY(), den.getZ() + 0.5) > WATCH_RANGE * WATCH_RANGE) {
				continue;
			}
			if (welcome(player)) {
				if (player.entityTags().add(GREETED)) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hyena_den.welcome").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
				}
				continue;
			}
			if (!looked) {
				looked = true;
				fresh = !level.getEntities((Entity) null, new AABB(den).inflate(CORPSE_REACH), HyenaDen::freshBody).isEmpty();
			}
			if (fresh) {
				forgive(player);
			}
		}
	}

	/** A body that fell lately and lies free at the den: not a player's, not a hyena's. */
	private static boolean freshBody(Entity e) {
		return KitchenCompat.isFreeCorpse(e) && !KitchenCompat.isPlayerCorpse(e) && KitchenCompat.sinceDeath(e) < FRESH_TICKS
			&& KitchenCompat.sourceType(e) != Savage.HYENA;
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
