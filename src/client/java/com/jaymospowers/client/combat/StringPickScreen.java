package com.jaymospowers.client.combat;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.compat.BetterCombatClash;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The string picker ({@link StringPicks}), from the ] wheel's String slot: the four places of Combo Clash's string with
 * the weapon in hand, each a button that steps through the weapon's own attacks (named from their animations) and back to
 * "default", the blow the plain string throws there. The fourth is the finisher. Picks are the weapon kind's: every
 * sword shares one string. The server keeps them; this shows them as the server last said.
 */
public final class StringPickScreen extends Screen {
	static final int W = 230, ROW = 20, PAD = 8, TITLE = 16, LABEL = 70;

	private final ItemStack weapon;

	private StringPickScreen(ItemStack weapon) {
		super(Component.translatable("screen.jaymospowers.string_pick.title", weapon.getHoverName()));
		this.weapon = weapon;
	}

	/** Opens it for the weapon in hand, or says why not. */
	public static void open(LocalPlayer player) {
		ItemStack held = player.getMainHandItem();
		if (!com.jaymospowers.compat.KingdomsCompat.knowsForms(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.string_pick.locked"));
			return;
		}
		if (BetterCombatClash.attacks(held).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.string_pick.no_weapon"));
			return;
		}
		Minecraft.getInstance().gui.setScreen(new StringPickScreen(held.copy()));
	}

	/** The hint under the blows, wrapped to the panel (it ran past the edge on one line). */
	private List<net.minecraft.util.FormattedCharSequence> hint() {
		return font.split(Component.translatable("screen.jaymospowers.string_pick.hint"), W - 2 * PAD);
	}

	private int boxHeight() {
		return PAD * 2 + TITLE + StringPicks.BLOWS * ROW + 4 + hint().size() * UiStyle.LINE;
	}

	private int left() {
		return width / 2 - W / 2;
	}

	private int top() {
		return Math.max(2, height / 2 - boxHeight() / 2);
	}

	@Override
	protected void init() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		List<String> attacks = BetterCombatClash.attacks(weapon);
		List<Integer> picks = StringPicks.picks(player, weapon);
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			int at = place;
			int pick = picks.get(place);
			addRenderableWidget(FlatButton.builder(name(attacks, pick), b -> step(at, pick, attacks.size()))
				.bounds(left() + PAD + LABEL, top() + PAD + TITLE + place * ROW, W - 2 * PAD - LABEL, ROW - 2).build());
		}
	}

	/** A pick's name: "default", or the attack's animation as words ("bettercombat:one_handed_slash_horizontal_right" is "slash horizontal right"). */
	private static Component name(List<String> attacks, int pick) {
		if (pick < 0 || pick >= attacks.size()) {
			return Component.translatable("screen.jaymospowers.string_pick.default");
		}
		String animation = attacks.get(pick);
		String path = animation.substring(animation.indexOf(':') + 1);
		path = path.substring(path.lastIndexOf('/') + 1).replace("one_handed_", "").replace("two_handed_", "").replace("dual_handed_", "");
		String words = path.replace('_', ' ').trim();
		return Component.literal((pick + 1) + ". " + (words.isEmpty() ? "?" : words.toLowerCase(Locale.ROOT)));
	}

	/** The next pick at {@code place}: each attack in turn, then back to default. Shown at once; the server's word follows. */
	private void step(int place, int pick, int count) {
		int next = pick + 1 >= count ? StringPicks.DEFAULT : pick + 1;
		ClientPlayNetworking.send(new StringPicks.Pick(place, next));
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			// (shown now, as the server will have it: the synced copy comes a moment later and says the same)
			java.util.Map<String, List<Integer>> all = new java.util.HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, java.util.Map.of()));
			List<Integer> mine = new java.util.ArrayList<>(StringPicks.picks(player, weapon));
			mine.set(place, next);
			all.put(StringPicks.kind(weapon), List.copyOf(mine));
			player.setAttached(StringPicks.PICKS, java.util.Map.copyOf(all));
		}
		rebuildWidgets();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		UiStyle.panelFramed(graphics, x, y, W, boxHeight(), UiStyle.ACCENT);
		UiStyle.lineCentred(graphics, font, title, x + W / 2, y + PAD, W - 2 * PAD, UiStyle.ACCENT);
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			String key = place == StringPicks.FINISHER ? "screen.jaymospowers.string_pick.finisher" : "screen.jaymospowers.string_pick.blow";
			graphics.text(font, Component.translatable(key, place + 1), x + PAD, y + PAD + TITLE + place * ROW + 5, UiStyle.TEXT, false);
		}
		List<net.minecraft.util.FormattedCharSequence> hint = hint();
		for (int i = 0; i < hint.size(); i++) {
			graphics.text(font, hint.get(i), x + PAD, y + PAD + TITLE + StringPicks.BLOWS * ROW + 4 + i * UiStyle.LINE, UiStyle.DIM, false);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
