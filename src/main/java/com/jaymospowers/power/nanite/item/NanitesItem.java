package com.jaymospowers.power.nanite.item;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A handful of nanites. Right-click once to absorb them: they flow into you and your body
 * becomes nanite cubes, with every power that comes with it. (/nano expel gives them back.)
 */
public class NanitesItem extends Item {
	public NanitesItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final NanoState state = NanoAttachments.get(player);
		if (state.absorbed()) {
			if (player instanceof ServerPlayer serverPlayer) {
				serverPlayer.sendOverlayMessage(Txt.t("nanites_item.your_nanites_are_already_part", "Your nanites are already part of you"));
			}
			return InteractionResult.FAIL;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			NanoServer.setForm(serverPlayer, state.withAbsorbed(true));
			final ItemStack stack = player.getItemInHand(hand);
			// what's enchanted onto them goes into the suit
			com.jaymospowers.power.nanite.server.SuitEnchanting.absorbed(serverPlayer, stack);
			stack.consume(1, player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.PLAYERS, 1.0F, 1.0F);
			serverPlayer.sendOverlayMessage(Txt.t("nanites_item.the_nanites_are_part_of", "The nanites are part of you now"));
			// (the key shows as whatever the player has it bound to)
			serverPlayer.sendSystemMessage(Txt.t("nanites_item.welcome", "Hold %s for the power wheel: everything you can do right now, around your crosshair. Press %s (or Nanites on the"
				+ " pause menu) to see your powers, how to use each one, and switch them on or off. /nano help lists them in chat.",
				Component.keybind("key.jaymosnanites.wheel"), Component.keybind("key.jaymosnanites.menu"))
				.withStyle(ChatFormatting.AQUA));
			if (com.jaymospowers.power.nanite.form.EnergyRules.fair(serverPlayer)) {
				serverPlayer.sendSystemMessage(Txt.t("nanites_item.energy_tip", "In survival your powers run on nanite energy (your cubes' light dims as it runs down): it refills when you stop and stand on something.").withStyle(ChatFormatting.AQUA));
			}
		}
		return InteractionResult.SUCCESS;
	}
}
