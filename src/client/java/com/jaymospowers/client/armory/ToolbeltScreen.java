package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.Toolbelt;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.compat.ToolBeltCompat;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * The toolbelt key, Tab, and its menu (the server side is {@link Toolbelt}). Andy (2026-12-04): "make a tap of tab auto equip
 * the last item in the belt, so you can quickly swap between two. hold should now open the window, and letting go with
 * something selected should pull it out."
 * <p><b>A tap</b> (let go within {@link #HOLD_TICKS}) is the quick swap ({@link Toolbelt#TAP}): the belt slot last drawn from
 * or hung on comes to hand and what's held goes in its place, so tap after tap swaps between the two
 * ({@link Toolbelt#tapSlot}). <b>Held</b>, the menu opens: a ring of bare hands and every belt slot, clockwise from the top:
 * everyone's two base slots, then a worn belt's. Point at one and let go (or click): a slot's thing comes to hand (a shield
 * to the off hand) and what's held goes in its place; an empty slot takes what's held; bare hands put what's held away.
 * Let go in the middle and nothing changes; Escape shuts it too. It doesn't pause. Darktide's forms and an Arsenal's
 * stances share the key ({@link #modeFor}).
 * <p>Tab is what ends combat mode now (Andy, 2026-12-20: "they stay in combat mode, until sheathing back to fist with tab,
 * so even if you fight unarmed tab can end it"; a hit puts it on, {@code FightingClient}): in combat mode a tap sheathes
 * what's held and leaves you bare-handed, out of combat mode ({@link FightingClient#sheathed}); with fists already bare, the
 * tap only ends combat mode. Bare hands picked from the menu end it too. A weapon picked from the menu in combat mode is
 * drawn and the fight goes on. Out of combat mode a tap is the quick swap as before, and drawing a weapon doesn't put combat
 * mode on. (2026-12-07 to 2026-12-20 Tab left combat mode alone: it "constantly switches and the input gets lost" while Tab
 * toggled it; then, for a day, drawing a weapon put it on.) The key was Caps Lock (tapped),
 * which Kingdoms' slow pace holds; Tab was the game's player list, which comes off it once per install
 * ({@code KeyConflicts}), as does the Traveler Tool Belt's own menu key.
 */
public final class ToolbeltScreen extends Screen {
	private static final int TILE = 28;
	private static final int DEAD_ZONE = 22;
	private static final int ACCENT = UiStyle.ACCENT;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;
	/** A press let go within this many ticks (a fifth of a second) is a tap, the quick swap; held this long, the menu opens. */
	private static final int HOLD_TICKS = 4;

	private static KeyMapping key;
	/** How long the key has been down (ticks), -1 when it isn't. */
	private static int downTicks = -1;
	/** The menu shut (a click, Escape) with the key still down: nothing more until it's let go, so it doesn't open again. */
	private static boolean spent;

	private enum Mode { BELT, DARKTIDE, ARSENAL }

	private static final int[] DARKTIDE_FORMS = {
		com.jaymospowers.power.darktide.DarktideState.ARMS_KATANA,
		com.jaymospowers.power.darktide.DarktideState.ARMS_DAGGERS,
		com.jaymospowers.power.darktide.DarktideState.ARMS_FISTS,
		com.jaymospowers.power.darktide.DarktideState.ARMS_BARE
	};
	private static final String[] DARKTIDE_KEYS = {"katana", "daggers", "fists", "dismiss"};
	/** Clockwise from top: Up = Footwork, Right = Close, Down = Guard, Left = Far. */
	private static final int[] ARSENAL_STANCES = {
		com.jaymospowers.power.arsenal.ArsenalLeaning.FOOTWORK,
		com.jaymospowers.power.arsenal.ArsenalLeaning.CLOSE,
		com.jaymospowers.power.arsenal.ArsenalLeaning.GUARD,
		com.jaymospowers.power.arsenal.ArsenalLeaning.FAR
	};
	private static final String[] ARSENAL_KEYS = {"footwork", "close", "guard", "far"};

	/** Index 0 bare hands, then the belt's slots ({@link Toolbelt#all}): copies taken as it opened. */
	private List<ItemStack> slots = List.of();
	private final Mode mode;
	private int selected = -1;
	private boolean chosen;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): it then picks on a click. Null when Tab did. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();

	private ToolbeltScreen(Mode mode) {
		super(Component.translatable(switch (mode) {
			case DARKTIDE -> "screen.jaymospowers.toolbelt.darktide";
			case ARSENAL -> "screen.jaymospowers.toolbelt.arsenal";
			default -> "screen.jaymospowers.toolbelt";
		}));
		this.mode = mode;
	}

	/**
	 * Which wheel Tab gives this player. A Darktide user with a form out gets the forms and Sneak + Tab the belt. An Arsenal
	 * gets the stance wheel on Tab and the belt on Sneak + Tab (Andy, 2026-12-12: "sneak tab should be toolbelt, and tab should
	 * be stances. it should be quick to swap in combat"); the stances are on the arrow keys too.
	 */
	private static Mode modeFor(LocalPlayer player) {
		boolean sneak = player.isShiftKeyDown();
		if (com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.arsenal.ArsenalPower.INSTANCE)
			&& !com.jaymospowers.power.darktide.DarktidePower.has(player)) {
			return sneak ? Mode.BELT : Mode.ARSENAL;
		}
		if (sneak) {
			return Mode.BELT;
		}
		if (com.jaymospowers.power.darktide.DarktidePower.has(player)) {
			ItemStack main = player.getMainHandItem();
			boolean hasForm = com.jaymospowers.power.darktide.DarktideState.hud(player).arms() != com.jaymospowers.power.darktide.DarktideState.ARMS_BARE
				|| com.jaymospowers.power.darktide.DarktideBlade.is(main)
				|| com.jaymospowers.power.darktide.DarktideWeapons.isKatana(main)
				|| com.jaymospowers.power.darktide.DarktideWeapons.isKnife(main);
			if (hasForm) {
				return Mode.DARKTIDE;
			}
		}
		return Mode.BELT;
	}

	/** The ] wheel's Utility ring offers the stance wheel to an Arsenal. */
	public static boolean stancesAvailable(LocalPlayer player) {
		return com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.arsenal.ArsenalPower.INSTANCE);
	}

	/** The ] wheel's Utility ring offers the forms wheel to a Darktide user. */
	public static boolean formsAvailable(LocalPlayer player) {
		return com.jaymospowers.power.darktide.DarktidePower.has(player);
	}

	/** Opened from the ] wheel's Utility ring: the belt. It waits for a click; a right click steps back to the ] wheel. */
	public static void openBelt() {
		openFromWheel(Mode.BELT);
	}

	/** Opened from the ] wheel's Utility ring: an Arsenal's stance wheel. */
	public static void openStances() {
		openFromWheel(Mode.ARSENAL);
	}

	/** Opened from the ] wheel's Utility ring: Darktide's forms. */
	public static void openForms() {
		openFromWheel(Mode.DARKTIDE);
	}

	private static void openFromWheel(Mode mode) {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (minecraft.gui.screen() != null || player == null || player.isSpectator()
			|| mode == Mode.ARSENAL && !stancesAvailable(player) || mode == Mode.DARKTIDE && !formsAvailable(player)) {
			return;
		}
		minecraft.gui.setScreen(new ToolbeltScreen(mode));
	}

	/** Called once from {@code JaymosPowersClient}: the toolbelt key, Tab. */
	public static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.toolbelt", InputConstants.KEY_TAB, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player != null) {
				watchStance(minecraft.player);
			}
			if (spent) {
				spent = minecraft.gui.screen() == null && held(minecraft);
				while (key.consumeClick()) {
					// still the press the menu used
				}
				return;
			}
			while (key.consumeClick()) {
				if (minecraft.gui.screen() == null) {
					downTicks = 0;
				}
			}
			if (downTicks < 0) {
				return;
			}
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.gui.screen() != null || player.isSpectator() || !player.isAlive()
				|| com.jaymospowers.core.wounds.Downed.isDowned(player) || !ClientPlayNetworking.canSend(Toolbelt.Pick.TYPE)) {
				// a menu opened, the player went down or is gone: the press is dropped
				downTicks = -1;
				return;
			}
			if (key.isDown()) {
				if (++downTicks >= HOLD_TICKS) {
					downTicks = -1;
					minecraft.gui.setScreen(new ToolbeltScreen(modeFor(player)));
				}
				return;
			}
			downTicks = -1;
			tap(player);
		});
	}

	/**
	 * An Arsenal's stance before the one it's in now, however it changed (Tab, the arrow keys, the ] wheel), and the one seen
	 * last: a tap of Tab swaps back to it, so two stances trade at a tap mid fight. -1 until there's been a change.
	 */
	private static int previousStance = -1, seenStance = -1;

	/** Each tick: notes an Arsenal's stance changing, for the tap's swap back. */
	private static void watchStance(LocalPlayer player) {
		if (!com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.arsenal.ArsenalPower.INSTANCE)) {
			previousStance = seenStance = -1;
			return;
		}
		int now = com.jaymospowers.power.arsenal.ArsenalLeaning.of(player);
		if (now != seenStance) {
			if (seenStance >= 0) {
				previousStance = seenStance;
			}
			seenStance = now;
		}
	}

	/**
	 * The quick swap: Darktide swaps forms, an Arsenal swaps back to the stance it was in before (or flashes the current one
	 * when there's none yet), the rest swap the last belt slot.
	 */
	private static void tap(LocalPlayer player) {
		Mode m = modeFor(player);
		if (m == Mode.DARKTIDE) {
			if (ClientPlayNetworking.canSend(com.jaymospowers.power.darktide.DarktideNet.Form.TYPE)) {
				ClientPlayNetworking.send(new com.jaymospowers.power.darktide.DarktideNet.Form(-1));
			}
			return;
		}
		if (m == Mode.ARSENAL) {
			if (ClientPlayNetworking.canSend(com.jaymospowers.power.arsenal.ArsenalLeaning.Pick.TYPE)) {
				int now = com.jaymospowers.power.arsenal.ArsenalLeaning.of(player);
				ClientPlayNetworking.send(new com.jaymospowers.power.arsenal.ArsenalLeaning.Pick(
					previousStance >= 0 && previousStance != now ? previousStance : now));
			}
			return;
		}
		if (com.jaymospowers.client.fight.FightModeClient.engaged()) {
			// (Andy, 2026-12-20) in combat mode a tap sheathes to bare fists and ends it; already bare, it only ends it
			if (!player.getMainHandItem().isEmpty() || BodyWeapons.kind(player.getOffhandItem()) != null) {
				ClientPlayNetworking.send(new Toolbelt.Pick(Toolbelt.HANDS));
			}
			com.jaymospowers.client.fight.FightModeClient.sheathed();
			return;
		}
		ClientPlayNetworking.send(new Toolbelt.Pick(Toolbelt.TAP));
	}

	@Override
	protected void init() {
		LocalPlayer player = minecraft.player;
		slots = player == null ? List.of() : Toolbelt.all(player).stream().map(ItemStack::copy).toList();
	}

	private int tiles() {
		return mode == Mode.BELT ? 1 + slots.size() : 4;
	}

	private ItemStack modeIcon(int i) {
		if (mode == Mode.DARKTIDE) {
			return switch (i) {
				case 0 -> new ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
				case 1 -> new ItemStack(net.minecraft.world.item.Items.PRISMARINE_SHARD);
				case 2 -> new ItemStack(com.jaymospowers.boxing.BoxingGear.IRON_CESTUS);
				default -> ItemStack.EMPTY;
			};
		}
		if (mode == Mode.ARSENAL) {
			return switch (i) {
				case 0 -> new ItemStack(net.minecraft.world.item.Items.FEATHER);
				case 1 -> new ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
				case 2 -> new ItemStack(net.minecraft.world.item.Items.SHIELD);
				default -> new ItemStack(net.minecraft.world.item.Items.BOW);
			};
		}
		return stack(i);
	}

	private Component modeLabel(int i) {
		if (mode == Mode.DARKTIDE && i >= 0 && i < DARKTIDE_KEYS.length) {
			return Component.translatable("screen.jaymospowers.toolbelt.darktide." + DARKTIDE_KEYS[i]);
		}
		if (mode == Mode.ARSENAL && i >= 0 && i < ARSENAL_KEYS.length) {
			return Component.translatable("arsenal.jaymospowers.leaning." + ARSENAL_KEYS[i]);
		}
		return title;
	}

	private int accent(LocalPlayer player) {
		if (mode == Mode.DARKTIDE) {
			return 0xFF2F6FB5;
		}
		if (mode == Mode.ARSENAL) {
			return com.jaymospowers.power.arsenal.ArsenalVoid.isVoid(player) ? 0xFFA77BE0 : 0xFF9B5CFF;
		}
		return ACCENT;
	}

	/** Tile {@code i}'s thing: empty for bare hands (tile 0) and an empty slot. */
	private ItemStack stack(int i) {
		return i <= 0 || i > slots.size() ? ItemStack.EMPTY : slots.get(i - 1);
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
	public void tick() {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || player.isSpectator()) {
			onClose();
			return;
		}
		// polled too, in case the key was let go where this screen didn't hear it (another window, say); opened from the
		// ] wheel, Tab isn't down: a click picks
		if (fromWheel == null && !held(minecraft)) {
			choose();
		}
	}

	/**
	 * Whether the toolbelt key is still held down, read from the keyboard itself. Bound to a mouse button, only its
	 * release in this screen tells ({@link #mouseReleased}), so it counts as held.
	 */
	private static boolean held(net.minecraft.client.Minecraft minecraft) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		return switch (bound.getType()) {
			case KEYBOARD -> InputConstants.isKeyDown(bound.getValue());
			case MOUSE -> minecraft.gui.screen() instanceof ToolbeltScreen;
			default -> false;
		};
	}

	@Override
	public boolean mouseReleased(final MouseButtonEvent event) {
		if (fromWheel == null && key.matchesMouse(event)) {
			choose();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (key.matches(event)) {
			// the key's own repeats while it's held
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (fromWheel == null && key.matches(event)) {
			choose();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public void removed() {
		if (!chosen) {
			// shut by Escape with the key still down
			spent = held(minecraft);
		}
		super.removed();
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (com.jaymospowers.client.WheelMenu.back(fromWheel, event)) {
			// back out to the ] wheel, picking nothing
			chosen = true;
			onClose();
			return true;
		}
		choose();
		return true;
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		spent = held(minecraft);
		LocalPlayer player = minecraft.player;
		if (player != null && selected >= 0) {
			if (mode == Mode.DARKTIDE && selected < DARKTIDE_FORMS.length) {
				int form = DARKTIDE_FORMS[selected];
				if (ClientPlayNetworking.canSend(com.jaymospowers.power.darktide.DarktideNet.Form.TYPE)) {
					ClientPlayNetworking.send(new com.jaymospowers.power.darktide.DarktideNet.Form(form));
				}
				onClose();
				return;
			}
			if (mode == Mode.ARSENAL && selected < ARSENAL_STANCES.length) {
				int stance = ARSENAL_STANCES[selected];
				if (ClientPlayNetworking.canSend(com.jaymospowers.power.arsenal.ArsenalLeaning.Pick.TYPE)) {
					ClientPlayNetworking.send(new com.jaymospowers.power.arsenal.ArsenalLeaning.Pick(stance));
				}
				onClose();
				return;
			}
			ItemStack stack = stack(selected);
			boolean hands = selected == 0;
			boolean acts = hands ? !player.getMainHandItem().isEmpty() || BodyWeapons.kind(player.getOffhandItem()) != null
				: !stack.isEmpty() || storable(player, selected) != null;
			if (hands && com.jaymospowers.client.fight.FightModeClient.sheathed()) {
				// (Andy, 2026-12-20) bare hands picked in combat mode end it, armed or not
				if (acts) {
					ClientPlayNetworking.send(new Toolbelt.Pick(Toolbelt.HANDS));
				}
			} else if (acts) {
				ClientPlayNetworking.send(new Toolbelt.Pick(hands ? Toolbelt.HANDS : selected - 1));
				if (hands && !com.jaymospowers.client.fight.FightModeClient.active()) {
					// (Andy, 2026-12-17) holstered by bare hands with combat mode off: you stand down (combat.StandDown), and a
					// lock on one of the people fighting you lowers your guard to talk, as putting combat mode off does
					com.jaymospowers.client.fight.FightModeClient.sheathed();
					com.jaymospowers.client.LockOnClient.lowerGuard();
				}
			}
		}
		onClose();
	}

	/** What picking the empty slot {@code tile} would put in it (the main hand's, else an off-hand shield), or null when nothing fits. */
	private ItemStack storable(LocalPlayer player, int tile) {
		ItemStack held = !player.getMainHandItem().isEmpty() ? player.getMainHandItem()
			: Toolbelt.offHand(player.getOffhandItem()) ? player.getOffhandItem() : ItemStack.EMPTY;
		if (held.isEmpty()) {
			return null;
		}
		boolean base = tile - 1 < Toolbelt.BASE;
		return (base ? Toolbelt.fits(held) : ToolBeltCompat.holds(held) && !com.jaymospowers.baubles.Baubles.hipItem(held)) ? held : null;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int count = tiles();
		int radius = Math.max(52, count * (TILE + 8) / 6);
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		double step = 360.0 / count;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = Math.floorMod((int)Math.round(angle / step), count);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + selected * 0.04F, false);
		}

		int outer = radius + TILE / 2 + 6;
		int accentColor = accent(player);
		UiStyle.wheel(graphics, cx, cy, radius, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, radius, TILE, Math.atan2(dy, dx), accentColor);
		}
		for (int i = 0; i < count; i++) {
			double t = Math.toRadians(i * step - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * radius) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * radius) - TILE / 2;
			boolean picked = i == selected;
			if (mode != Mode.BELT) {
				boolean active = mode == Mode.DARKTIDE
					? com.jaymospowers.power.darktide.DarktideState.hud(player).arms() == DARKTIDE_FORMS[i]
					: com.jaymospowers.power.arsenal.ArsenalLeaning.of(player) == ARSENAL_STANCES[i];
				int rim = picked ? accentColor : active ? 0xCCFFFFFF : 0x60FFFFFF;
				UiStyle.wheelTile(graphics, x, y, TILE, i, picked, rim);
				ItemStack icon = modeIcon(i);
				if (icon.isEmpty()) {
					UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.toolbelt.hands_short"), x + TILE / 2, y + TILE / 2 - 4,
						TILE - 2, UiStyle.DIM);
				} else {
					graphics.item(icon, x + (TILE - 16) / 2, y + (TILE - 16) / 2);
				}
				continue;
			}
			ItemStack stack = stack(i);
			boolean worn = i - 1 >= Toolbelt.BASE;
			int rim = picked ? accentColor : i == 0 ? 0x60FFFFFF : stack.isEmpty() ? UiStyle.ROW_ALT : worn ? 0x60FFD27F : 0x60FFFFFF;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, rim);
			if (i == 0) {
				UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.toolbelt.hands_short"), x + TILE / 2, y + TILE / 2 - 4,
					TILE - 2, UiStyle.DIM);
			} else if (!stack.isEmpty()) {
				graphics.item(stack, x + (TILE - 16) / 2, y + (TILE - 16) / 2);
				graphics.itemDecorations(font, stack, x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			}
		}

		// the middle: what's pointed at
		int room = 2 * UiStyle.wheelInner(radius, TILE) - 8;
		Component name;
		if (selected < 0) {
			name = title;
		} else if (mode != Mode.BELT) {
			name = modeLabel(selected);
		} else {
			ItemStack stack = stack(selected);
			name = selected == 0 ? Component.translatable("screen.jaymospowers.toolbelt.hands")
				: stack.isEmpty() ? Component.translatable("screen.jaymospowers.toolbelt.empty") : stack.getHoverName();
		}
		UiStyle.lineCentred(graphics, font, name, cx, cy - 4, room, selected < 0 ? UiStyle.HINT : UiStyle.TEXT);

		// under the ring: what the pick does
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accentColor);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accentColor);
		UiStyle.line(graphics, font, status(player), ix + 8, iy + 17, INFO_W - 16, selected >= 0 ? UiStyle.DIM : UiStyle.HINT);
	}

	private Component status(LocalPlayer player) {
		if (fromWheel != null && selected < 0) {
			// (opened from the ] wheel: no key to let go of)
			return Component.translatable("screen.jaymospowers.toolbelt.hint.click");
		}
		if (mode == Mode.DARKTIDE) {
			return Component.translatable(selected < 0 ? "screen.jaymospowers.toolbelt.darktide.hint"
				: "screen.jaymospowers.toolbelt.darktide.pick");
		}
		if (mode == Mode.ARSENAL) {
			return Component.translatable(selected < 0 ? "screen.jaymospowers.toolbelt.arsenal.hint"
				: "screen.jaymospowers.toolbelt.arsenal.pick");
		}
		if (selected < 0) {
			boolean arsenal = com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.arsenal.ArsenalPower.INSTANCE)
				&& !com.jaymospowers.power.darktide.DarktidePower.has(player);
			return Component.translatable(arsenal ? "screen.jaymospowers.toolbelt.hint.arsenal" : "screen.jaymospowers.toolbelt.hint");
		}
		if (selected == 0) {
			boolean free = player.getMainHandItem().isEmpty() && BodyWeapons.kind(player.getOffhandItem()) == null;
			return Component.translatable(free ? "screen.jaymospowers.toolbelt.hands_free" : "screen.jaymospowers.toolbelt.put_away");
		}
		ItemStack stack = stack(selected);
		boolean worn = selected - 1 >= Toolbelt.BASE;
		String where = worn ? ".worn" : "";
		if (stack.isEmpty()) {
			ItemStack held = storable(player, selected);
			if (held != null) {
				return Component.translatable("screen.jaymospowers.toolbelt.stow", held.getHoverName());
			}
			return Component.translatable(player.getMainHandItem().isEmpty() ? "screen.jaymospowers.toolbelt.empty_slot" + where
				: "screen.jaymospowers.toolbelt.no_fit");
		}
		return Component.translatable(Toolbelt.offHand(stack) ? "screen.jaymospowers.toolbelt.draw_off_hand" : "screen.jaymospowers.toolbelt.draw");
	}
}
