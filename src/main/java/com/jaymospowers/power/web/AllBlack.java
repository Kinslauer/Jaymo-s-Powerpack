package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The All-Black: the plate suit won by beating Xanu ({@link ReefKing}), and worn by nobody else (Andy, 2026-12-31: "should be a
 * reward for beating xanu"). Whoever drew his blood has it for good when he goes down. From then on their Living Armor is the
 * All-Black, wherever they are, as long as their symbiote is black or red (Andy, 2026-12-04), and it leaves the wearer's head bare.
 * It can be put away in the symbiote's Settings ({@link WebSymbioteSettings.Setting#ALL_BLACK}), and the armour changes with
 * the place again.
 */
public final class AllBlack {
	/** On a player who has won it: worn (true) or put away. Saved, kept through death; everyone sees it. */
	private static final AttachmentType<Boolean> WON = AttachmentRegistry.create(JaymosPowers.id("all_black_won"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private AllBlack() {
	}

	/** Loads this class, so what's saved on players is known from the start. */
	static void register() {
	}

	public static boolean won(Player player) {
		return player.hasAttached(WON);
	}

	/** Their Living Armor is the All-Black now: won, not put away, and the armour is on over a black or red symbiote. */
	public static boolean worn(Player player) {
		return player.getAttachedOrElse(WON, false) && WebSymbiote.armored(player) && !WebSymbiote.bulked(player)
			&& WebSymbioteStrains.of(player) != WebSymbioteStrain.WHITE;
	}

	/** Xanu is down, and they had a hand in it. */
	static void win(ServerPlayer player) {
		if (won(player)) {
			return;
		}
		player.setAttached(WON, !WebSymbioteSettings.off(player, WebSymbioteSettings.Setting.ALL_BLACK));
		player.sendSystemMessage(Component.translatable("message.jaymospowers.reef_king.all_black").withStyle(ChatFormatting.DARK_PURPLE));
	}

	static void lose(ServerPlayer player) {
		player.removeAttached(WON);
	}

	/** Their settings changed: put it on or away, if it's theirs. */
	static void settle(ServerPlayer player) {
		if (won(player)) {
			player.setAttached(WON, !WebSymbioteSettings.off(player, WebSymbioteSettings.Setting.ALL_BLACK));
		}
	}
}
