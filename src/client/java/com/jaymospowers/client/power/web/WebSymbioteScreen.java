package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebLash;
import com.jaymospowers.power.web.WebNet;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteCollect;
import com.jaymospowers.power.web.WebSymbioteCleanse;
import com.jaymospowers.power.web.WebSymbioteState;
import com.jaymospowers.power.web.WebSymbioteSteed;
import com.jaymospowers.power.web.WebSymbioteWings;
import com.jaymospowers.client.UiStyle;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The symbiote's radial menu: hold X, point the mouse toward an ability, let go to use it (or click). Doesn't pause
 * the game. (0.11.0) Styled like the H screen: its dark panel colours for the disc and tiles, its bar, and a small
 * panel under the ring (accent stripe, the pick's name in the accent, what's stopping it in dim) where a tooltip
 * would be. (0.17.172) Reworked, Andy: "It's a bit cluttered, and the living armour can be condensed to a suit button
 * that activates your large suit once you hit max bond." The ring holds six tiles again, 60 degrees apart: the
 * <b>Suit</b> at the top (one button for every form: a pick climbs a form, a sneak-pick comes down one; the little
 * mask that used to sit in the middle and the Living Armor tile are both folded into it), then Tendril Grab, Wall
 * Crawl, Consume, Spike Burst and Shroud clockwise. The three switches that were ring tiles (Mask, Tendrils, Collect)
 * are a row of small chips inside the ring under the bond line, with the Mind chip under them.
 */
public final class WebSymbioteScreen extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	/** Ring radius and segment tile size; the inner ring, and the dead zone inside it (no pick but the chips). */
	private static final int RADIUS = 66;
	private static final int TILE = 26;
	private static final int INNER = RADIUS - TILE / 2 - 6;
	private static final int DEAD_ZONE = INNER - 3;
	/** The switch chips in the middle: size, gap, and their row's top (offset from the centre). */
	private static final int CHIP = 18;
	private static final int CHIP_GAP = 6;
	private static final int CHIP_Y = 8;
	/** The middle's text: the pick's name above, the hunger bar and the bond under it (offsets from the centre). */
	private static final int NAME_Y = -25;
	private static final int BAR_Y = -11;
	private static final int BOND_Y = -6;
	private static final int ACCENT = 0xFF8A5AB0;
	/** The panel under the ring that names the pick and says what's stopping it. */
	private static final int INFO_W = 190;
	private static final int INFO_H = 30;
	/**
	 * The ring's tiles clockwise from the top, each an ability index ({@link WebSymbiote#ARMOR} is the Suit: see
	 * {@link WebSymbiote#suitPress}), and the abilities' icons and names by ability index.
	 */
	private static final int[] RING = {WebSymbiote.ARMOR, WebSymbiote.TENDRIL, WebSymbiote.CRAWL, WebSymbiote.CONSUME, WebSymbiote.SPIKES, WebSymbiote.SHROUD};
	private static final double SLOT_DEGREES = 360.0 / RING.length;
	private static final Item[] ICONS = {Items.TRIPWIRE_HOOK, Items.NETHERITE_CHESTPLATE, Items.SPIDER_EYE, Items.ROTTEN_FLESH,
		Items.POINTED_DRIPSTONE, Items.INK_SAC};
	private static final String[] NAMES = {"tendril", "suit", "crawl", "consume", "spikes", "shroud"};
	/** The switch chips left to right: the Mask, the Tendrils, Collect (their pick values, icons and names). */
	private static final int[] CHIPS = {WebSymbiote.MASK_TOGGLE, WebSymbiote.TENDRILS_TOGGLE, WebSymbiote.COLLECT_TOGGLE};
	private static final Item[] CHIP_ICONS = {Items.PLAYER_HEAD, Items.WEEPING_VINES, Items.BUNDLE};
	private static final String[] CHIP_NAMES = {"mask", "tendrils", "collect"};
	private static final String[] FORMS = {"skin", "suit", "armor", "bulk"};
	/**
	 * The extra chips along the top inside the ring, shown only while they can be used: Wings (a whole bond), Burst (the
	 * anti strain) and Steed (on a horse). Their pick values, lang names, and the row's top (offset from the centre).
	 */
	private static final int[] EXTRAS = {WebSymbiote.WINGS_TOGGLE, WebSymbiote.CLEANSE, WebSymbiote.STEED_TOGGLE, WebSymbiote.LASH};
	private static final String[] EXTRA_NAMES = {"wings", "cleanse", "steed", "lash"};
	private static final int EXTRA_Y = -50, EXTRA_H = 11, EXTRA_GAP = 3;

	private int selected = -1;
	private boolean chosen;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): it then picks on a click. Null when its own key did. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();
	/** The pick was a right-click. */
	private boolean down;

	WebSymbioteScreen() {
		super(Component.translatable("screen.jaymospowers.web_symbiote"));
	}

	/** Whether the ] wheel's Utility ring offers this wheel: bonded to a symbiote. */
	public static boolean available(LocalPlayer player) {
		return WebSymbiote.isBonded(player);
	}

	/** Opened from the ] wheel ({@link com.jaymospowers.client.WheelMenu}): it waits for a click. */
	public static void openFromWheel() {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (minecraft.gui.screen() == null && player != null && !player.isSpectator() && available(player)) {
			minecraft.gui.setScreen(new WebSymbioteScreen());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the world stays in view
	}

	@Override
	public InputConstants.@org.jspecify.annotations.Nullable Key wheelKey() {
		return fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(WebSymbioteClient.menuKey);
	}

	@Override
	public void tick() {
		// let go of the key: use what's picked (polled, in case the release went elsewhere)
		InputConstants.Key key = fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(WebSymbioteClient.menuKey);
		if (key != null && com.jaymospowers.client.WheelMode.letGo(key)) {
			choose();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !WebSymbiote.isBonded(player) || !player.isAlive()) {
			onClose();
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (fromWheel == null && WebSymbioteClient.menuKey.matches(event)) {
			choose();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (selected < 0 && com.jaymospowers.client.WheelMenu.back(fromWheel, event)) {
			// opened from the ] wheel: a right click steps back out to it
			chosen = true;
			onClose();
			return true;
		}
		// (a right-click on the Suit comes down one form, the same as a sneak-pick)
		down = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		choose();
		return true;
	}

	/**
	 * Sneak held as you pick. Opening the menu lets go of every key binding (the player stops sneaking a tick later, so
	 * {@code isShiftKeyDown} alone never saw the sneak-pick), so the Sneak key itself is read off the keyboard.
	 */
	private boolean sneaking(final LocalPlayer player) {
		if (down || player.isShiftKeyDown()) {
			return true;
		}
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(minecraft.options.keyShift);
		return com.jaymospowers.client.HeldKeys.down(key);
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		if (selected == WebSymbioteMindUi.PICK) {
			// (0.17.150) the Mind chip: its status page and your standing orders
			WebSymbioteMindUi.open();
			return;
		}
		if (selected >= 0) {
			LocalPlayer player = minecraft.player;
			// (0.19.69) the Suit picked while sneaking (or right-clicked): one form down
			int use = selected == WebSymbiote.ARMOR && player != null && sneaking(player) ? WebSymbiote.SUIT_TOGGLE : selected;
			ClientPlayNetworking.send(new WebNet.SymbioteUse(use));
		}
		onClose();
	}

	/** The left edge of switch chip {@code i} (0-2), centred as a row on {@code cx}. */
	private static int chipX(final int cx, final int i) {
		int row = CHIPS.length * CHIP + (CHIPS.length - 1) * CHIP_GAP;
		return cx - row / 2 + i * (CHIP + CHIP_GAP);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		int chipY = cy + CHIP_Y;
		int overChip = -1;
		for (int i = 0; i < CHIPS.length; i++) {
			if (UiStyle.over(mouseX, mouseY, chipX(cx, i) - 1, chipY - 1, CHIP + 2, CHIP + 2)) {
				overChip = i;
			}
		}
		int[][] extras = extras(player, cx, cy);
		int overExtra = -1;
		for (int[] extra : extras) {
			if (UiStyle.over(mouseX, mouseY, extra[1] - 1, extra[2] - 1, extra[3] + 2, EXTRA_H + 2)) {
				overExtra = extra[0];
			}
		}
		if (overChip >= 0) {
			selected = CHIPS[overChip];
		} else if (overExtra >= 0) {
			selected = overExtra;
		} else if (WebSymbioteMindUi.overChip(mouseX, mouseY, cx, cy)) {
			selected = WebSymbioteMindUi.PICK;
		} else if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = RING[Math.floorMod((int)Math.round(angle / SLOT_DEGREES), RING.length)];
		}
		if (selected != before && (selected >= 0 || selected == WebSymbioteMindUi.PICK)) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS,
				0.3F, 1.4F + selected * 0.05F, false);
		}

		// a dark disc behind the ring
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		// pointer: dots from the inner ring toward the picked tile
		if (selected >= 0 && selected < WebSymbiote.ABILITIES) {
			double t = Math.atan2(dy, dx);
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, t, ACCENT);
		}

		WebSymbioteState state = WebSymbiote.state(player);
		WebSymbioteState.Cooldowns cooldowns = player.getAttached(WebSymbiote.COOLDOWNS);
		if (cooldowns == null) {
			cooldowns = WebSymbioteState.Cooldowns.NONE;
		}
		long now = player.level().getGameTime();
		boolean dormant = com.jaymospowers.power.web.WebSymbioteBond.dormant(player);
		int form = WebSymbiote.form(player);
		int top = WebSymbiote.topForm(player);
		for (int slot = 0; slot < RING.length; slot++) {
			int i = RING[slot];
			double t = Math.toRadians(slot * SLOT_DEGREES - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean suit = i == WebSymbiote.ARMOR;
			long left = cooldowns.end(i) - now;
			// (the Suit only cools while its next pick is Living Armor going on)
			boolean ready = left <= 0 || suit && !(form == WebSymbiote.FORM_SUIT && top >= WebSymbiote.FORM_ARMOR);
			boolean affordable = state.satiety() >= WebSymbiote.COST[i] || player.isCreative();
			boolean on = suit ? form > WebSymbiote.FORM_SKIN : i == WebSymbiote.CRAWL && state.has(WebSymbioteState.CRAWL);
			boolean picked = i == selected;
			UiStyle.wheelTile(graphics, x, y, TILE, slot, picked, picked ? ACCENT : ready && affordable ? 0x60FFFFFF : UiStyle.ROW_ALT);
			graphics.item(new ItemStack(i == WebSymbiote.SHROUD ? shroudIcon(player) : ICONS[i]), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (!ready) {
				int shade = (int)Math.ceil((TILE - 2) * Math.min(1.0, left / (double)WebSymbiote.COOLDOWN[i]));
				graphics.fill(x + 1, y + 1 + (TILE - 2) - shade, x + TILE - 1, y + TILE - 1, 0xB0000000);
				String seconds = left >= 200 ? Long.toString((left + 19) / 20) : String.format(Locale.ROOT, "%.1f", left / 20.0);
				graphics.text(font, seconds, x + TILE / 2 - font.width(seconds) / 2, y + TILE / 2 - 4, 0xFFFFFFFF);
			} else if (!affordable) {
				graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0x90000000);
			}
			if (suit) {
				if (form == WebSymbiote.FORM_SKIN && top == WebSymbiote.FORM_SKIN) {
					// it won't come yet: shaded, with how many abilities it has given you of the ones it takes
					graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xD8000000);
					String need = WebSymbiote.unlockedCount(player) + "/" + WebSymbiote.SUIT_ABILITIES;
					graphics.text(font, need, x + TILE / 2 - font.width(need) / 2, y + TILE / 2 - 4, 0xFF8070A0);
				} else {
					// the forms as pips up the right edge: lit up to the one worn, dim up to the one it will give you now,
					// dark for the ones the bond hasn't earned
					for (int f = WebSymbiote.FORM_SUIT; f <= WebSymbiote.FORM_BULK; f++) {
						int py = y + TILE - 4 - (f - WebSymbiote.FORM_SUIT) * 4;
						int color = f <= form ? ACCENT : f <= top ? 0x80FFFFFF : 0x40000000;
						graphics.fill(x + TILE - 4, py, x + TILE - 2, py + 2, color);
					}
				}
			} else if (!WebSymbiote.unlocked(player, i)) {
				// not given to you yet: nearly black, with the bond it takes
				graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xD8000000);
				String need = Integer.toString(WebSymbiote.unlockBond(player, i));
				graphics.text(font, need, x + TILE / 2 - font.width(need) / 2, y + TILE / 2 - 4, 0xFF8070A0);
			}
			if (dormant) {
				// still settling in after the first bond: nothing answers yet
				graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xB0000000);
			}
			if (on) {
				// a toggle that's on: a lit strip along the bottom
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, ACCENT);
			}
		}

		// the switch chips: the Mask (lit while off), the Tendrils (lit while out), Collect (lit while on); dim until usable
		for (int c = 0; c < CHIPS.length; c++) {
			int x = chipX(cx, c);
			int y = chipY;
			boolean picked = selected == CHIPS[c];
			boolean usable = switch (c) {
				case 0 -> WebSymbiote.suitShown(player) && !WebSymbiote.bulked(player);
				case 1 -> WebSymbiote.tendrilsUnlocked(player);
				default -> WebSymbioteCollect.unlocked(player);
			};
			boolean lit = switch (c) {
				case 0 -> WebSymbiote.unmasked(player);
				case 1 -> WebSymbiote.armored(player);
				default -> usable && state.has(WebSymbioteState.COLLECT);
			};
			graphics.fill(x, y, x + CHIP, y + CHIP, UiStyle.CHIP);
			graphics.fill(x, y, x + CHIP, y + CHIP, picked ? UiStyle.ROW_HOVER : UiStyle.ROW_ALT);
			graphics.outline(x, y, CHIP, CHIP, picked ? ACCENT : usable ? 0x60FFFFFF : UiStyle.ROW_ALT);
			graphics.item(new ItemStack(CHIP_ICONS[c]), x + (CHIP - 16) / 2, y + (CHIP - 16) / 2);
			if (!usable) {
				graphics.fill(x + 1, y + 1, x + CHIP - 1, y + CHIP - 1, 0x90000000);
			}
			if (lit) {
				graphics.fill(x + 2, y + CHIP - 3, x + CHIP - 2, y + CHIP - 1, ACCENT);
			}
		}
		WebSymbioteMindUi.drawChip(graphics, font, cx, cy, selected == WebSymbioteMindUi.PICK);
		for (int[] extra : extras) {
			boolean picked = selected == extra[0];
			boolean lit = switch (extra[0]) {
				case WebSymbiote.WINGS_TOGGLE -> WebSymbioteWings.out(player);
				case WebSymbiote.STEED_TOGGLE -> WebSymbioteSteed.riding(player);
				default -> false;
			};
			Component label = Component.translatable("gui.jaymospowers.web_symbiote.chip." + extraName(extra[0]));
			graphics.fill(extra[1], extra[2], extra[1] + extra[3], extra[2] + EXTRA_H, picked ? UiStyle.ROW_HOVER : 0xFF1A1620);
			graphics.outline(extra[1] - 1, extra[2] - 1, extra[3] + 2, EXTRA_H + 2, picked ? ACCENT : 0x60FFFFFF);
			graphics.text(font, label, extra[1] + extra[3] / 2 - font.width(label) / 2, extra[2] + 2, lit ? ACCENT : UiStyle.TEXT);
		}

		// the middle: the pick's name, and how fed it is
		Component name = null;
		if (selected == WebSymbioteMindUi.PICK) {
			name = Component.translatable("screen.jaymospowers.web_symbiote_status");
		} else if (selected >= 0) {
			// in the big body, the Spike Burst is a roar
			String key = selected >= WebSymbiote.ABILITIES ? chipName(selected)
				: selected == WebSymbiote.SPIKES && WebSymbiote.bulked(player) ? "roar" : selected == WebSymbiote.SHROUD ? shroudName(player) : NAMES[selected];
			name = Component.translatable("ability.jaymospowers.web_symbiote." + key);
			UiStyle.lineCentred(graphics, font, name, cx, cy + NAME_Y, 2 * INNER - 24, UiStyle.TEXT);
		}
		int barWidth = 34;
		float fed = Mth.clamp(state.satiety() / (float)WebSymbiote.SATIETY_MAX, 0.0F, 1.0F);
		boolean starving = state.satiety() <= WebSymbiote.STARVING;
		int barColor = starving && (now / 6) % 2 == 0 ? 0xFFB02030 : ACCENT;
		UiStyle.bar(graphics, cx - barWidth / 2, cy + BAR_Y, barWidth, 2, fed, barColor);
		// the bond, under the hunger
		Component bond = Component.translatable("gui.jaymospowers.web_symbiote.bond", state.bond(), WebSymbiote.BOND_MAX);
		graphics.centeredText(font, bond, cx, cy + BOND_Y, UiStyle.DIM);

		// under the ring: the pick's name and what's stopping it (or what this is)
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, font, name != null ? name : WebSymbioteMindUi.heading(player, title), ix + 8, iy + 6, INFO_W - 16, ACCENT);
		UiStyle.line(graphics, font, status(player, state, cooldowns, now, form, top), ix + 8, iy + 17, INFO_W - 16, name != null ? UiStyle.DIM : UiStyle.HINT);
	}

	/** The extra chips that can be used now, each {pick, x, y, width}, centred as a row along the top of the ring. */
	private int[][] extras(final LocalPlayer player, final int cx, final int cy) {
		boolean[] shown = {WebSymbioteWings.available(player) || WebSymbioteWings.out(player), WebSymbioteCleanse.available(player),
			WebSymbioteSteed.available(player), WebSymbiote.tendrilsUnlocked(player)};
		int[] widths = new int[EXTRAS.length];
		int total = -EXTRA_GAP, count = 0;
		for (int i = 0; i < EXTRAS.length; i++) {
			if (shown[i]) {
				widths[i] = font.width(Component.translatable("gui.jaymospowers.web_symbiote.chip." + EXTRA_NAMES[i])) + 8;
				total += widths[i] + EXTRA_GAP;
				count++;
			}
		}
		int[][] out = new int[count][];
		int x = cx - total / 2, n = 0;
		for (int i = 0; i < EXTRAS.length; i++) {
			if (shown[i]) {
				out[n++] = new int[] {EXTRAS[i], x, cy + EXTRA_Y, widths[i]};
				x += widths[i] + EXTRA_GAP;
			}
		}
		return out;
	}

	/** The Shroud tile's icon by strain: the black one's Carapace (a scute), the white one's Aegis (a shield), the red one's Shroud (ink). */
	private static Item shroudIcon(final LocalPlayer player) {
		return switch (WebSymbiote.state(player).kind()) {
			case BLACK -> Items.TURTLE_SCUTE;
			case WHITE -> Items.SHIELD;
			default -> ICONS[WebSymbiote.SHROUD];
		};
	}

	/** The Shroud tile's name key by strain ({@code carapace}, {@code aegis}, {@code shroud}). */
	private static String shroudName(final LocalPlayer player) {
		return switch (WebSymbiote.state(player).kind()) {
			case BLACK -> "carapace";
			case WHITE -> "aegis";
			default -> "shroud";
		};
	}

	private static String extraName(final int pick) {
		for (int i = 0; i < EXTRAS.length; i++) {
			if (EXTRAS[i] == pick) {
				return EXTRA_NAMES[i];
			}
		}
		return "suit";
	}

	/** The lang key of a switch chip's name, by its pick value. */
	private static String chipName(final int pick) {
		if (pick >= WebSymbiote.WINGS_TOGGLE) {
			return extraName(pick);
		}
		for (int c = 0; c < CHIPS.length; c++) {
			if (CHIPS[c] == pick) {
				return CHIP_NAMES[c];
			}
		}
		return "suit";
	}

	private static Component form(final int form) {
		return Component.translatable("gui.jaymospowers.web_symbiote.form." + FORMS[Mth.clamp(form, 0, FORMS.length - 1)]);
	}

	/** One dim line on the pick: ready, on, cooling, too hungry, or the bond it takes; with nothing picked, how to pick. */
	private Component status(final LocalPlayer player, final WebSymbioteState state, final WebSymbioteState.Cooldowns cooldowns, final long now,
		final int form, final int top) {
		if (com.jaymospowers.power.web.WebSymbioteStrains.asleep(player)) {
			// the white one, spent from mending: asleep until it's fed (WebSymbioteStrains.sleep)
			return Component.translatable("gui.jaymospowers.web_symbiote.asleep");
		}
		if (com.jaymospowers.power.web.WebSymbioteBond.dormant(player)) {
			// dormant after the first bond: how long it has left settling in (minutes, rounded up)
			int ticks = com.jaymospowers.power.web.WebSymbioteBond.dormantTicks(player);
			return Component.translatable("gui.jaymospowers.web_symbiote.dormant", (ticks + 1199) / 1200);
		}
		if (selected == WebSymbioteMindUi.PICK) {
			return Component.translatable("gui.jaymospowers.web_symbiote.status_hint");
		}
		if (selected < 0) {
			return Component.translatable("gui.jaymospowers.web_symbiote.hint");
		}
		if (selected == WebSymbiote.WINGS_TOGGLE) {
			return Component.translatable(WebSymbioteWings.out(player) ? "gui.jaymospowers.web_symbiote.wings_out"
				: WebSymbioteWings.available(player) ? "gui.jaymospowers.web_symbiote.wings_in" : "gui.jaymospowers.web_symbiote.wings_locked");
		}
		if (selected == WebSymbiote.CLEANSE) {
			long left = cooldowns.end(WebSymbioteCleanse.ABILITY) - now;
			if (left > 0) {
				return Component.translatable("gui.jaymospowers.web_symbiote.cooling", String.format(Locale.ROOT, "%.1f", left / 20.0));
			}
			return Component.translatable(state.satiety() < WebSymbioteCleanse.COST && !player.isCreative() ? "gui.jaymospowers.web_symbiote.hungry"
				: "gui.jaymospowers.web_symbiote.cleanse_ready", WebSymbioteCleanse.COST);
		}
		if (selected == WebSymbiote.LASH) {
			if (!WebSymbiote.tendrilsUnlocked(player)) {
				return Component.translatable("gui.jaymospowers.web_symbiote.tendrils_locked");
			}
			long left = cooldowns.end(WebSymbiote.LASH) - now;
			if (left > 0) {
				return Component.translatable("gui.jaymospowers.web_symbiote.cooling", String.format(Locale.ROOT, "%.1f", left / 20.0));
			}
			return Component.translatable(state.satiety() < WebLash.COST && !player.isCreative() ? "gui.jaymospowers.web_symbiote.hungry"
				: "gui.jaymospowers.web_symbiote.lash_ready", WebLash.COST);
		}
		if (selected == WebSymbiote.STEED_TOGGLE) {
			return Component.translatable(WebSymbioteSteed.riding(player) ? "gui.jaymospowers.web_symbiote.steed_out" : "gui.jaymospowers.web_symbiote.steed_in");
		}
		if (selected == WebSymbiote.MASK_TOGGLE) {
			if (!WebSymbiote.suitShown(player) || WebSymbiote.bulked(player)) {
				return Component.translatable("gui.jaymospowers.web_symbiote.mask_no_suit");
			}
			return Component.translatable(WebSymbiote.unmasked(player) ? "gui.jaymospowers.web_symbiote.mask_off" : "gui.jaymospowers.web_symbiote.mask_on");
		}
		if (selected == WebSymbiote.COLLECT_TOGGLE) {
			if (!WebSymbioteCollect.unlocked(player)) {
				return Component.translatable("gui.jaymospowers.web_symbiote.collect_locked", WebSymbioteCollect.collectBond(player));
			}
			return Component.translatable(WebSymbiote.state(player).has(WebSymbioteState.COLLECT) ? "gui.jaymospowers.web_symbiote.collect_on"
				: "gui.jaymospowers.web_symbiote.collect_off");
		}
		if (selected == WebSymbiote.TENDRILS_TOGGLE) {
			if (!WebSymbiote.tendrilsUnlocked(player)) {
				return Component.translatable("gui.jaymospowers.web_symbiote.tendrils_locked");
			}
			return Component.translatable(WebSymbiote.armored(player) ? "gui.jaymospowers.web_symbiote.tendrils_out" : "gui.jaymospowers.web_symbiote.tendrils_in");
		}
		if (selected == WebSymbiote.ARMOR) {
			// (0.17.172) the Suit: what a pick gives (a form up, or down from the top), what a sneak-pick takes off
			if (form == WebSymbiote.FORM_SKIN) {
				if (top == WebSymbiote.FORM_SKIN) {
					return Component.translatable("gui.jaymospowers.web_symbiote.suit_wait", WebSymbiote.unlockedCount(player), WebSymbiote.SUIT_ABILITIES);
				}
				return Component.translatable("gui.jaymospowers.web_symbiote.suit_pick", form(WebSymbiote.FORM_SUIT));
			}
			if (WebSymbiote.clings(player) && form == WebSymbiote.FORM_SUIT && form >= top) {
				// (Andy, 2026-11-25) without the Web nothing comes off by your choice: coming down is a fight
				return Component.translatable("gui.jaymospowers.web_symbiote.suit_held");
			}
			if (form >= top) {
				int next = top == WebSymbiote.FORM_SUIT ? WebSymbiote.FORM_ARMOR : top == WebSymbiote.FORM_ARMOR ? WebSymbiote.FORM_BULK : -1;
				return next < 0 ? Component.translatable("gui.jaymospowers.web_symbiote.suit_top", form(form - 1))
					: Component.translatable("gui.jaymospowers.web_symbiote.suit_top_bond", form(form - 1), form(next),
						next == WebSymbiote.FORM_BULK ? WebSymbiote.bulkBond(player) : WebSymbiote.unlockBond(player, WebSymbiote.ARMOR));
			}
			long left = cooldowns.end(WebSymbiote.ARMOR) - now;
			if (form == WebSymbiote.FORM_SUIT && left > 0) {
				return Component.translatable("gui.jaymospowers.web_symbiote.cooling", String.format(Locale.ROOT, "%.1f", left / 20.0));
			}
			if (WebSymbiote.clings(player) && form == WebSymbiote.FORM_SUIT) {
				// (taking the suit off is a fight, so the tile says so)
				return Component.translatable("gui.jaymospowers.web_symbiote.suit_pick_held", form(form + 1));
			}
			return Component.translatable("gui.jaymospowers.web_symbiote.suit_climb", form(form + 1), form(form - 1));
		}
		int i = selected;
		if (!WebSymbiote.unlocked(player, i)) {
			return Component.translatable("gui.jaymospowers.web_symbiote.unlock", WebSymbiote.unlockBond(player, i));
		}
		long left = cooldowns.end(i) - now;
		boolean on = i == WebSymbiote.CRAWL && state.has(WebSymbioteState.CRAWL);
		Component status;
		if (left > 0) {
			status = Component.translatable("gui.jaymospowers.web_symbiote.cooling", String.format(Locale.ROOT, "%.1f", left / 20.0));
		} else if (state.satiety() < WebSymbiote.COST[i] && !player.isCreative()) {
			status = Component.translatable("gui.jaymospowers.web_symbiote.hungry");
		} else {
			status = Component.translatable(on ? "gui.jaymospowers.web_symbiote.on" : "gui.jaymospowers.web_symbiote.ready");
		}
		return WebSymbiote.COST[i] > 0 ? Component.translatable("gui.jaymospowers.web_symbiote.cost", status, WebSymbiote.COST[i]) : status;
	}
}
