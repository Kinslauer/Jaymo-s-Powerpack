package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/**
 * Popular mods use many of the same letters (a voice chat mod, map mods, a shader mod). When one of Nanotech Body's
 * keys is also another mod's (or the game's) key, pressing it does both, which is confusing the first time it happens.
 * So the first world you join each time you start the game, any shared keys are listed in chat once, with a link to
 * change them.
 */
public final class KeyClash {
	private KeyClash() {
	}

	private static boolean told;

	/** Each of our keys that's also bound to something else, as "V: Scan pulse and Voice chat settings". */
	public static List<String> shared(final Minecraft minecraft) {
		final List<String> shared = new ArrayList<>();
		for (KeyMapping ours : NanoInput.ALL_KEYS) {
			if (ours.isUnbound()) {
				continue;
			}
			for (KeyMapping other : minecraft.options.keyMappings) {
				if (other == ours || other.isUnbound() || other.getCategory() == ours.getCategory() || !ours.same(other)
					// the game's own F3 combinations (F3 + B and so on) and spectator-only keys don't really share
					|| other.getCategory() == KeyMapping.Category.DEBUG || other.getCategory() == KeyMapping.Category.SPECTATOR) {
					continue;
				}
				shared.add(Txt.s("key_clash.line", "%s: %s and %s", ours.getTranslatedKeyMessage().getString(),
					Component.translatable(ours.getName()).getString(), Component.translatable(other.getName()).getString()));
			}
		}
		return shared;
	}

	public static void check(final Minecraft minecraft) {
		if (told || minecraft.player == null) {
			return;
		}
		told = true;
		final List<String> shared = shared(minecraft);
		if (shared.isEmpty()) {
			return;
		}
		minecraft.gui.hud.getChat().addClientSystemMessage(Txt.t("key_clash.title", "Nanites: some keys are also used by something else, so pressing one does both:").withStyle(ChatFormatting.AQUA));
		for (String line : shared) {
			minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal("  " + line).withStyle(ChatFormatting.GRAY));
		}
		minecraft.gui.hud.getChat().addClientSystemMessage(Txt.t("key_clash.change_keys", "[Change keys]").withStyle(style -> style
			.withColor(ChatFormatting.YELLOW).withUnderlined(true)
			.withClickEvent(new ClickEvent.RunCommand("/nano keys"))
			.withHoverEvent(new HoverEvent.ShowText(Txt.t("key_clash.tip", "Opens Controls > Key Binds (Nanites's keys are under their own heading)")))));
	}
}
