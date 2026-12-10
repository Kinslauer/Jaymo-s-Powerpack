package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.UiStyle;
import com.jaymoskitchen.pw.client.ui.FlatButton;
import com.jaymoskitchen.pw.combat.StringPicks;
import com.jaymoskitchen.pw.combat.CombatMode;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The string picker ({@link StringPicks}), from the ] wheel's String slot: the places of Kitchen's string with the weapon
 * in hand (three or four, by its family's swings), each a button that steps through the family's swings and back to
 * "default", the swing the plain string throws there. The last is the finisher. Picks are the family's: every sword
 * shares one string. The server keeps them; this shows them as the server last said.
 */
public final class StringPickScreen extends Screen {
	static final int W = 230, ROW = 20, PAD = 8, TITLE = 16, LABEL = 70;

	private final CombatMode.Family family;

	private StringPickScreen(ItemStack weapon, CombatMode.Family family) {
		super(weapon.isEmpty() ? Component.translatable("screen.jaymoskitchen.string_pick.title_fists")
			: Component.translatable("screen.jaymoskitchen.string_pick.title", weapon.getHoverName()));
		this.family = family;
	}

	/** Opens it for the weapon in hand, or says why not. */
	public static void open(LocalPlayer player) {
		if (!StringPicks.canPick(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.string_pick.locked"));
			return;
		}
		Minecraft.getInstance().gui.setScreen(new StringPickScreen(player.getMainHandItem().copy(), CombatMode.family(player)));
	}

	private int boxHeight() {
		return PAD * 2 + TITLE + family.blows() * ROW + ROW;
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
		List<Integer> picks = StringPicks.picks(player, family);
		for (int place = 0; place < family.blows(); place++) {
			int at = place;
			int pick = picks.get(place);
			addRenderableWidget(FlatButton.builder(name(pick), b -> step(at, pick, family.blows()))
				.bounds(left() + PAD + LABEL, top() + PAD + TITLE + place * ROW, W - 2 * PAD - LABEL, ROW - 2).build());
		}
	}

	/** A pick's name: "default", or which of the family's swings it is ("swing 2"). */
	private Component name(int pick) {
		if (pick < 0 || pick >= family.blows()) {
			return Component.translatable("screen.jaymoskitchen.string_pick.default");
		}
		return Component.translatable("screen.jaymoskitchen.string_pick.swing", pick + 1);
	}

	/** The next pick at {@code place}: each attack in turn, then back to default. Shown at once; the server's word follows. */
	private void step(int place, int pick, int count) {
		int next = pick + 1 >= count ? StringPicks.DEFAULT : pick + 1;
		ClientPlayNetworking.send(new StringPicks.Pick(place, next));
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			// (shown now, as the server will have it: the synced copy comes a moment later and says the same)
			java.util.Map<String, List<Integer>> all = new java.util.HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, java.util.Map.of()));
			List<Integer> mine = new java.util.ArrayList<>(StringPicks.picks(player, family));
			mine.set(place, next);
			all.put(family.clip, List.copyOf(mine));
			player.setAttached(StringPicks.PICKS, java.util.Map.copyOf(all));
		}
		rebuildWidgets();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
		float a = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int x = left(), y = top();
		UiStyle.panelFramed(graphics, x, y, W, boxHeight(), UiStyle.ACCENT);
		graphics.centeredText(font, title, x + W / 2, y + PAD, UiStyle.ACCENT);
		for (int place = 0; place < family.blows(); place++) {
			String key = place == family.blows() - 1 ? "screen.jaymoskitchen.string_pick.finisher" : "screen.jaymoskitchen.string_pick.blow";
			graphics.text(font, Component.translatable(key, place + 1), x + PAD, y + PAD + TITLE + place * ROW + 5, UiStyle.TEXT, false);
		}
		graphics.text(font, Component.translatable("screen.jaymoskitchen.string_pick.hint"), x + PAD, y + PAD + TITLE + family.blows() * ROW + 4,
			UiStyle.DIM, false);
		super.extractRenderState(graphics);
	}
}
