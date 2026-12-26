package com.jaymospowers.power.zfighter.pod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The pod's cargo hold (the {@link PodModules.Kind#HOLD} module): a chest's screen over the pod's own container, one row of nine
 * slots, two or three with a better class ({@link PodClass#holdRows}). Opened from the pod's bay; what is in it travels with the
 * pod on every trip ({@link PodEntity.Extras}).
 */
public final class PodHold {
	private PodHold() {
	}

	/** Opens the hold of {@code pod} for {@code player}. */
	static void open(ServerPlayer player, PodEntity pod) {
		int rows = pod.holdRows();
		MenuType<ChestMenu> type = switch (rows) {
			case 1 -> MenuType.GENERIC_9x1;
			case 2 -> MenuType.GENERIC_9x2;
			case 3 -> MenuType.GENERIC_9x3;
			default -> MenuType.GENERIC_9x4;
		};
		player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new ChestMenu(type, id, inventory, pod.holdContainer(), rows),
			Component.translatable("container.jaymospowers.pod_hold")));
	}

	/** A Mule's cargo comes off as crates: the last row with something in it is set down beside the ship as a barrel. False when the hold is empty. */
	static boolean crateOff(ServerPlayer player, PodEntity pod) {
		SimpleContainer hold = pod.holdContainer();
		int row = hold.getContainerSize() / 9 - 1;
		while (row >= 0 && empty(hold, row)) {
			row--;
		}
		if (row < 0) {
			return false;
		}
		ServerLevel level = player.level();
		BlockPos spot = PodParts.freeSpot(level, pod, player);
		if (spot == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.crate_no_room").withStyle(ChatFormatting.GRAY));
			return true;
		}
		level.setBlock(spot, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), Block.UPDATE_ALL);
		if (!(level.getBlockEntity(spot) instanceof Container crate)) {
			return true;
		}
		for (int i = 0; i < 9; i++) {
			crate.setItem(i, hold.removeItemNoUpdate(row * 9 + i));
		}
		hold.setChanged();
		level.playSound(null, spot, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);
		level.playSound(null, spot, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.7F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.crate_off").withStyle(ChatFormatting.GOLD));
		return true;
	}

	private static boolean empty(SimpleContainer hold, int row) {
		for (int i = 0; i < 9; i++) {
			if (!hold.getItem(row * 9 + i).isEmpty()) {
				return false;
			}
		}
		return true;
	}
}
