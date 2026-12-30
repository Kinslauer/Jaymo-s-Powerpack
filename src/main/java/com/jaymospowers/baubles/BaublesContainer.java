package com.jaymospowers.baubles;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A player's seven bauble slots while their screen is open: read from what they wear, written back on every change. */
final class BaublesContainer extends SimpleContainer {
	private final ServerPlayer player;

	BaublesContainer(ServerPlayer player) {
		super(Baubles.SIZE);
		this.player = player;
		for (int i = 0; i < Baubles.SIZE; i++) {
			this.getItems().set(i, Baubles.worn(player).get(i));
		}
	}

	// The hands' slot is a view of HandPlace, never this container's own list.

	@Override
	public ItemStack getItem(int slot) {
		return slot == HandPlace.SLOT ? HandPlace.get(this.player) : super.getItem(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		return slot == HandPlace.SLOT ? count <= 0 ? ItemStack.EMPTY : this.removeItemNoUpdate(slot) : super.removeItem(slot, count);
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		if (slot != HandPlace.SLOT) {
			return super.removeItemNoUpdate(slot);
		}
		ItemStack stack = HandPlace.get(this.player).copy();
		HandPlace.set(this.player, ItemStack.EMPTY);
		return stack;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (slot == HandPlace.SLOT) {
			HandPlace.set(this.player, stack);
		} else {
			if (!super.getItem(slot).is(stack.getItem())) {
				com.jaymospowers.wreaths.SigilWreaths.putOn(this.player, stack);
			}
			super.setItem(slot, stack);
		}
	}

	private void save() {
		java.util.List<ItemStack> worn = new java.util.ArrayList<>(this.getItems());
		worn.set(HandPlace.SLOT, Baubles.worn(this.player).get(HandPlace.SLOT));
		Baubles.setWorn(this.player, worn);
	}

	@Override
	public void setChanged() {
		super.setChanged();
		save();
	}

	@Override
	public boolean stillValid(Player player) {
		return player == this.player && player.isAlive();
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		return Baubles.fits(slot, stack);
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}

	@Override
	public void stopOpen(ContainerUser user) {
		super.stopOpen(user);
		save();
	}
}
