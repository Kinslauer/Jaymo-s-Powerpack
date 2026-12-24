package com.jaymospowers.backpack;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * One more row of nine for a player with the Solmeri's Gravitas (Andy's pick, 2026-12-24: carrying more is "both", no weight in
 * the arms and more room in the pack). It is the player's own and not the backpack's, so taking that off or setting it down
 * leaves it be. The backpack key opens it. It drops where they die.
 */
public final class StrongRow extends SimpleContainer {
	static final AttachmentType<ItemContainerContents> HELD = AttachmentRegistry.create(JaymosPowers.id("strong_row"),
		builder -> builder.persistent(ItemContainerContents.CODEC).copyOnDeath());

	private final ServerPlayer player;

	StrongRow(ServerPlayer player) {
		super(9);
		this.player = player;
		player.getAttachedOrElse(HELD, ItemContainerContents.EMPTY).copyInto(this.getItems());
	}

	@Override
	public void setChanged() {
		super.setChanged();
		this.player.setAttached(HELD, ItemContainerContents.fromItems(this.getItems()));
	}

	@Override
	public boolean stillValid(Player player) {
		return player == this.player && player.isAlive() && SolmereArms.strong(player);
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		return BackpackMenu.fits(stack);
	}

	/** What {@code player} has in it (weighed with the rest of the pack). */
	public static List<ItemStack> held(Player player) {
		ItemContainerContents held = player.getAttached(HELD);
		return held == null ? List.of() : held.nonEmptyItemCopyStream().toList();
	}

	/** What {@code player} had in it falls where they did. */
	static void drop(ServerPlayer player) {
		if (player.hasAttached(HELD)) {
			player.closeContainer();
			StrongRow row = new StrongRow(player);
			player.removeAttached(HELD);
			for (ItemStack stack : row.getItems()) {
				Containers.dropItemStack(player.level(), player.getX(), player.getY(), player.getZ(), stack);
			}
		}
	}
}
