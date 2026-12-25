package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * A shulker box inside your nanites is a pocket you carry: opened (from the power wheel's Inside page),
 * its 27 slots show above your inventory the way a shulker box's do, shift-click both ways. What's in it lives in the
 * box inside you, so it comes out with the box (taken out, the nanites out, dying), and a box can't go in a box.
 *
 * The pocket works on a copy of the box's slots and writes every change straight back into the box inside. It's good
 * only while that box is still inside, just as it was left: taken out, swapped, or changed any other way, the pocket
 * closes (and anything not yet written back is not written anywhere: the game refuses a click on a pocket no longer
 * good before it moves anything).
 */
public final class PocketServer {
	private PocketServer() {
	}

	/** Each player's open pocket. */
	private static final Map<UUID, Pocket> OPEN = new HashMap<>();

	public static void open(final ServerPlayer player) {
		if (player.isSpectator() || !NanoAttachments.get(player).absorbed()) {
			return;
		}
		final ItemStack box = Inside.of(player).get(InsideKind.SHULKER_BOX);
		if (box.isEmpty()) {
			player.sendOverlayMessage(Txt.t("pocket.none", "No shulker box inside you: take one in first"));
			return;
		}
		closeIfOpen(player);
		final Pocket pocket = new Pocket(player, box);
		final Component title = Txt.t("pocket.title", "Pocket: %s", box.getHoverName());
		player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new ShulkerBoxMenu(id, inventory, pocket), title));
	}

	/** Before the box inside changes hands: an open pocket closes first. */
	public static void closeIfOpen(final ServerPlayer player) {
		if (OPEN.containsKey(player.getUUID()) && player.containerMenu != player.inventoryMenu) {
			player.closeContainer();
		}
		OPEN.remove(player.getUUID());
	}

	/** Gone (logged out). */
	public static void forget(final ServerPlayer player) {
		OPEN.remove(player.getUUID());
	}

	/** Is this player's pocket open (for the tests)? */
	public static boolean isOpen(final ServerPlayer player) {
		return OPEN.containsKey(player.getUUID()) && player.containerMenu != player.inventoryMenu;
	}

	/** What can go in a pocket: what a shulker box takes, and not a Nanites item carrying things (no boxes in boxes). */
	public static boolean fits(final ItemStack stack) {
		return stack.getItem().canFitInsideContainerItems() && !InsideServer.carries(stack);
	}

	private static final class Pocket extends SimpleContainer {
		private final ServerPlayer player;
		/** The box inside as this pocket last saw it (or left it). */
		private ItemStack seen;

		Pocket(final ServerPlayer player, final ItemStack box) {
			super(27);
			this.player = player;
			box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(this.getItems());
			this.seen = box.copy();
		}

		/** Still the same box inside, as left? */
		private boolean good() {
			if (this.player.isRemoved() || !NanoAttachments.get(this.player).absorbed() || this.player.isSpectator()) {
				return false;
			}
			final ItemStack box = Inside.of(this.player).get(InsideKind.SHULKER_BOX);
			return !box.isEmpty() && ItemStack.isSameItemSameComponents(box, this.seen);
		}

		@Override
		public boolean stillValid(final Player who) {
			return who == this.player && this.good();
		}

		@Override
		public void setChanged() {
			super.setChanged();
			if (!this.good()) {
				return;
			}
			final ItemStack box = Inside.of(this.player).get(InsideKind.SHULKER_BOX);
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(this.getItems()));
			this.seen = box.copy();
			InsideServer.touched(this.player);
		}

		@Override
		public boolean canPlaceItem(final int slot, final ItemStack stack) {
			return fits(stack);
		}

		@Override
		public void startOpen(final ContainerUser user) {
			OPEN.put(this.player.getUUID(), this);
			this.player.level().playSound(null, this.player.getX(), this.player.getY(), this.player.getZ(), SoundEvents.SHULKER_BOX_OPEN, SoundSource.PLAYERS,
				0.5F, 1.2F);
		}

		@Override
		public void stopOpen(final ContainerUser user) {
			if (OPEN.get(this.player.getUUID()) == this) {
				OPEN.remove(this.player.getUUID());
			}
			this.player.level().playSound(null, this.player.getX(), this.player.getY(), this.player.getZ(), SoundEvents.SHULKER_BOX_CLOSE, SoundSource.PLAYERS,
				0.5F, 1.2F);
		}
	}
}
