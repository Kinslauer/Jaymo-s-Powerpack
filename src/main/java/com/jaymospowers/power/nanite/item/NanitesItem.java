package com.jaymospowers.power.nanite.item;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.server.NanoServer;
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
 * A handful of nanites: a copy of Tock, the Mad Tinkerer's AI, which he gives only to Tinkerers (and only a Tinkerer can take
 * one in). Right-click once to absorb them: they flow into you and your body becomes nanite cubes, with every power that
 * comes with it. (/nano expel gives them back.)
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
			// (Andy's nanite pick B1) only a Tinkerer takes them in: they need hands kept busy at a bench (anyone in creative, and
			// anyone at all when Jaymo's Kingdoms isn't in the pack, since there are no Tinkerers then)
			if (!serverPlayer.isCreative() && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms") && !com.jaymospowers.compat.KingdomsCompat.tinkerer(serverPlayer)
				&& !com.jaymospowers.power.nanite.tock.TockMind.swarmBorn(serverPlayer)) {
				serverPlayer.sendOverlayMessage(Component.translatable("message.jaymosnanites.tock.not_tinkerer"));
				return InteractionResult.FAIL;
			}
			// (Andy's nanite pick B5) the easy powers first; the rest open with days of use
			NanoServer.setForm(serverPlayer, com.jaymospowers.power.nanite.form.NanoOpening.fresh(serverPlayer, state.withAbsorbed(true)));
			final ItemStack stack = player.getItemInHand(hand);
			// what's enchanted onto them goes into the suit
			com.jaymospowers.power.nanite.server.SuitEnchanting.absorbed(serverPlayer, stack);
			stack.consume(1, player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.PLAYERS, 1.0F, 1.0F);
			// Tock wakes in you (no chat text: its own line, heard only by you)
			serverPlayer.sendOverlayMessage(Component.translatable("message.jaymosnanites.tock.wake"));
		}
		return InteractionResult.SUCCESS;
	}
}
