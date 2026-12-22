package com.jaymospowers.power.nanite.form;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What everyone sees of what's inside someone (see {@link Inside#look}): each thing as it looks (one per kind, in kind order,
 * EMPTY for none), without what's in it, and which of them are out right now, formed in a hand or thrown (a bit per kind).
 * Sent to everyone who can see them (NanoAttachments.INSIDE_LOOK), so their body can show it.
 */
public record InsideLook(List<ItemStack> items, int out) {
	public static final InsideLook EMPTY = new InsideLook(List.of(), 0);

	public static final StreamCodec<RegistryFriendlyByteBuf, InsideLook> STREAM_CODEC = StreamCodec.composite(
		ItemStack.OPTIONAL_LIST_STREAM_CODEC, InsideLook::items, ByteBufCodecs.VAR_INT, InsideLook::out, InsideLook::new);

	public ItemStack get(final InsideKind kind) {
		return kind.ordinal() < this.items.size() ? this.items.get(kind.ordinal()) : ItemStack.EMPTY;
	}

	/** Is this one out of the body right now (formed in a hand, or thrown)? */
	public boolean out(final InsideKind kind) {
		return (this.out & 1 << kind.ordinal()) != 0;
	}

	public boolean sameAs(final InsideLook other) {
		return this.out == other.out && ItemStack.listMatches(this.items, other.items);
	}

	public static InsideLook of(final Player player) {
		final InsideLook look = player.getAttached(NanoAttachments.INSIDE_LOOK);
		return look != null ? look : EMPTY;
	}
}
