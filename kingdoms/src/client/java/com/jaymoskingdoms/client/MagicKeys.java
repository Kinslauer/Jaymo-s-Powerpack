package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Cantrips;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.MagicMenu;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

/**
 * The Magic key (default Page Up): answers a spell being cast in sight if the player knows counterspell, otherwise asks the
 * server to open the Magic screen (the everyday spells and the rituals). The server decides who may; the replies open the
 * screens. Also marks a warmed or chilled dish in its tooltip.
 *
 * <p>(Andy, 2026-12-13: the H menu's magic "should go to the wheel as well, under a new tab called Magic") With Jaymo's Powers
 * the same screen is the ] wheel's Magic ring, after Powers on Tab: Powers asks {@link #KNOWN_SHARE} whether there's any magic
 * (the server's {@link MagicMenu.Known}) and opens it by {@link #OPEN_SHARE}.
 */
public final class MagicKeys {
	private static KeyMapping magic;
	/** Powers' ] wheel asks these: a {@code Predicate<Player>} (any magic?) and a {@code Runnable} (open the Magic ring). */
	public static final String KNOWN_SHARE = "jaymoskingdoms:magic_known", OPEN_SHARE = "jaymoskingdoms:magic_open";
	/** How long after asking for the Magic ring the server's screen still opens as the ring (ms). */
	private static final long WHEEL_MS = 1500L;
	/** What the server last said ({@link MagicMenu.Known}). */
	private static boolean known, counter;
	/** When the ] wheel last asked for the Magic ring (ms), or 0. */
	private static long wheelAt;

	private MagicKeys() {
	}

	public static void register() {
		magic = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.magic", InputConstants.KEY_PAGEUP,
			ClassKeys.category()));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (magic.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					ClientPlayNetworking.send(new MagicMenu.Pick("key", ""));
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MagicMenu.Open.TYPE, (payload, context) -> context.client().execute(() -> {
			boolean wheel = wheelAt != 0 && net.minecraft.util.Util.getMillis() - wheelAt <= WHEEL_MS;
			wheelAt = 0;
			context.client().gui.setScreen(new MagicScreen(payload.cantrips(), payload.rituals(), payload.choices(), payload.spells(), wheel));
		}));
		ClientPlayNetworking.registerGlobalReceiver(MagicMenu.Known.TYPE, (payload, context) -> context.client().execute(() -> {
			known = payload.magic();
			counter = payload.counter();
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			known = false;
			counter = false;
			wheelAt = 0;
		});
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(KNOWN_SHARE,
			(java.util.function.Predicate<net.minecraft.world.entity.player.Player>)player -> known);
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(OPEN_SHARE, (Runnable)MagicKeys::openRing);
		ClientPlayNetworking.registerGlobalReceiver(MagicMenu.Page.TYPE, (payload, context) ->
			context.client().execute(() -> context.client().gui.setScreen(new MagicPageScreen(payload.title(), payload.lines()))));
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			String temp = Cantrips.dishTemp(stack);
			if (temp != null) {
				lines.add(Math.min(1, lines.size()), Component.translatable("tooltip.jaymoskingdoms.dish." + temp).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
		});
	}

	/** Whether the player has any magic the Magic screen would show, as the server last said: the H menu lists its Magic page only then. */
	static boolean known() {
		return known;
	}

	/** Whether the player knows Counterspell (the Magic ring's slot for it), as the server last said. */
	static boolean counter() {
		return counter;
	}

	/** The Magic ring, asked for from the ] wheel: the server sends the screen, which then opens as the ring. */
	static void openRing() {
		if (ClientPlayNetworking.canSend(MagicMenu.Pick.TYPE)) {
			wheelAt = net.minecraft.util.Util.getMillis();
			ClientPlayNetworking.send(new MagicMenu.Pick("key", MagicMenu.FROM_WHEEL));
		}
	}

	/** A changed choice on the Magic ring: the server's fresh screen opens as the ring again. */
	static void choose(String id) {
		wheelAt = net.minecraft.util.Util.getMillis();
		ClientPlayNetworking.send(new MagicMenu.Pick(id, MagicMenu.FROM_WHEEL));
	}
}
