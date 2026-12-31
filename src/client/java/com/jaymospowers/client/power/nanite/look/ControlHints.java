package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.hud.HudStyle;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.DecoyRules;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.nanite.form.SizeRules;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;

/**
 * Control hints: while you're in a form, a short list in the top-left corner of what your keys do in it right now,
 * powers that work on top of it included (dig with an empty hand on a wall, send a decoy from the glider, and so on),
 * the way superhero mods show a suit's keys. Only powers that are switched on are listed, with your own key bindings.
 * In your own body it only shows something worth knowing: a decoy out, a charge ready, a giant or tiny you.
 * Switched off with "Control hints" on the powers screen (or /nano hints off).
 */
public final class ControlHints {
	private ControlHints() {
	}

	private static final int TITLE = 0xFFD27FFF;
	private static final int KEY = 0xFFFFFFFF;
	private static final int TEXT = 0xFFB8C4CC;

	/** One line: what to press, and what it does. */
	private record Line(String keys, String does) {
	}

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "control_hints"),
			ControlHints::draw);
	}

	private static String key(final KeyMapping mapping) {
		return mapping.getTranslatedKeyMessage().getString();
	}

	/** How to start a power: its gesture if that's on, else its own key if one is set (null: no way right now). */
	private static String starter(final int gesture, final String gestureKeys, final KeyMapping own) {
		if (NanoSettings.gesture(gesture)) {
			return gestureKeys;
		}
		return own.isUnbound() ? null : key(own);
	}

	/** The title and lines for this player right now (no lines: nothing to show). */
	static List<Line> lines(final LocalPlayer player, final NanoState state, final Options keys, final StringBuilder title) {
		final List<Line> lines = new ArrayList<>();
		final String jump = key(keys.keyJump);
		final String crouch = key(keys.keyShift);
		final boolean tools = NanoTools.on(player);
		final boolean decoy = state.feature(NanoFeatures.DECOY) && DecoyRules.sendsFrom(state.form()) || DecoyRules.out(player);
		// the size key makes you tiny in the forms that keep your size (the server's own test, SizePower); in your own
		// body it goes unsaid
		final boolean grow = state.feature(NanoFeatures.SIZE) && state.form() != NanoForm.HUMAN && SizeRules.keepsSize(state.form());
		final boolean landing = state.feature(NanoFeatures.LANDING);
		final boolean blast = state.feature(NanoFeatures.KINETIC) && KineticRules.releasesFrom(state.form())
			&& NanoAttachments.charge(player) >= KineticRules.MIN_RELEASE;
		switch (state.form()) {
			case LEGS -> {
				title.append(Txt.s("hint.title.nanite_legs", "Nanite legs"));
				// (Andy 2026-12-11) crouch + jump pulls the six legs out, anywhere; the rise key, if set, does too
				// (Andy's nanite suit pick f1) the six only once a second crisis has opened them
				final boolean six = state.feature(NanoFeatures.SIX_LEGS) && com.jaymospowers.power.nanite.form.NanoOpening.open(player, NanoFeatures.SIX_LEGS);
				if (six) {
					final String rise = crouch + " + " + jump + (NanoInput.RISE_KEY.isUnbound() ? "" : " / " + key(NanoInput.RISE_KEY));
					lines.add(new Line(rise, Txt.s("hint.does.rise_up", "rise up on six legs")));
					if (NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.CLIMB)) {
						lines.add(new Line(Txt.s("hint.keys.walk_into_wall", "Walk into a tall wall"), Txt.s("hint.does.climb_it", "climb it")));
					}
				}
				// (picks x1, x7, r2) the four out of your back
				if (state.feature(NanoFeatures.FOUR_LEGS) && com.jaymospowers.power.nanite.form.NanoOpening.open(player, NanoFeatures.FOUR_LEGS)) {
					final boolean four = com.jaymospowers.power.nanite.form.BackLegs.four(player);
					lines.add(new Line(NanoInput.BACK_LEGS_KEY.isUnbound() ? Txt.s("hint.keys.wheel", "Power wheel") : key(NanoInput.BACK_LEGS_KEY),
						four ? Txt.s("hint.does.back_legs_in", "four legs in") : Txt.s("hint.does.back_legs_out", "four legs out")));
					if (four) {
						lines.add(new Line(Txt.s("hint.keys.sneak_at_wall", "%s at a wall or ceiling", crouch), Txt.s("hint.does.hang_on", "hang on, hands free")));
						lines.add(new Line(Txt.s("hint.keys.hold_attack_foe", "Hold attack on a foe"), Txt.s("hint.does.tug", "legs grab and pull")));
					}
				}
				if (tools) {
					lines.add(new Line(Txt.s("hint.keys.empty_hand", "Empty hand"), Txt.s("hint.does.dig", "dig")));
				}
			}
			case RISEN -> {
				title.append(Txt.s("hint.title.six_legs", "Six legs"));
				lines.add(new Line(Txt.s("hint.keys.move_keys", "Move keys"), Txt.s("hint.does.walk_anywhere", "walk anywhere: walls, ceilings")));
				lines.add(new Line(jump + " / " + crouch, Txt.s("hint.does.up_down_wall", "up / down a wall")));
				lines.add(new Line(crouch, Txt.s("hint.does.get_lower", "get lower")));
				final String settle = crouch + " + " + jump + (NanoInput.RISE_KEY.isUnbound() ? "" : " / " + key(NanoInput.RISE_KEY));
				lines.add(new Line(settle, Txt.s("hint.does.settle_down", "settle down")));
				if (state.feature(NanoFeatures.CHAMELEON)) {
					lines.add(new Line(Txt.s("hint.keys.hold_still", "Hold still"), Txt.s("hint.does.blend_into_the_wall", "blend into the wall")));
				}
				if (tools) {
					lines.add(new Line(Txt.s("hint.keys.empty_hand", "Empty hand"), Txt.s("hint.does.dig", "dig")));
				}
			}
			case GLIDER -> {
				final boolean elytra = !com.jaymospowers.power.nanite.form.FormRules.elytraInside(player).isEmpty();
				title.append(elytra ? Txt.s("hint.title.glider_elytra", "Glider (elytra)") : Txt.s("hint.title.glider", "Glider"));
				if (elytra) {
					lines.add(new Line(key(keys.keySprint), Txt.s("hint.does.boost", "boost")));
				}
				lines.add(new Line(Txt.s("hint.keys.look_down_up", "Look down / up"), Txt.s("hint.does.dive_float", "dive / float")));
				if (com.jaymospowers.power.nanite.form.ThrustRules.usable(player, state)) {
					final String start = starter(com.jaymospowers.power.nanite.form.Gestures.THRUST, jump, NanoInput.THRUST_KEY);
					if (start != null) {
						lines.add(new Line(start, com.jaymospowers.power.nanite.form.EnergyRules.affords(player, com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START)
							? Txt.s("hint.does.thrusters", "thrusters") : Txt.s("hint.does.thrusters_no_energy", "thrusters (not enough energy)")));
					}
				}
				if (landing) {
					lines.add(new Line(Txt.s("hint.keys.hold_as_you_land", "Hold %s as you land", crouch), Txt.s("hint.does.superhero_landing", "superhero landing")));
				}
				if (state.feature(NanoFeatures.LEGS) && NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.CLIMB)) {
					lines.add(new Line(Txt.s("hint.keys.fly_into_wall", "Fly into a wall holding %s", key(keys.keyUp)), Txt.s("hint.does.grab_it_legs", "six legs grab it")));
				}
			}
			case THRUST -> {
				title.append(com.jaymospowers.power.nanite.form.ThrustRules.limbs(state) ? Txt.s("hint.title.limb_thrusters", "Limb thrusters")
					: Txt.s("hint.title.thrusters", "Thrusters"));
				lines.add(new Line(jump + " / " + crouch, Txt.s("hint.does.up_down", "up / down")));
				lines.add(new Line(key(keys.keySprint), Txt.s("hint.does.boost", "boost")));
				lines.add(new Line(Txt.s("hint.keys.twice", "%s twice", jump), Txt.s("hint.does.thrusters_off", "thrusters off")));
				if (landing) {
					lines.add(new Line(Txt.s("hint.keys.hold_as_you_land", "Hold %s as you land", crouch), Txt.s("hint.does.superhero_landing", "superhero landing")));
				}
				if (tools) {
					lines.add(new Line(Txt.s("hint.keys.empty_hand", "Empty hand"), Txt.s("hint.does.dig", "dig")));
				}
			}
			case SWARM -> {
				final boolean unbound = com.jaymospowers.power.nanite.unbound.Unbound.on(player);
				final String ultimate = key(com.jaymospowers.client.JaymosPowersClient.ultimateKey());
				if (unbound) {
					title.append(Txt.s("hint.title.unbound", "The Unbound"));
					lines.add(new Line(key(keys.keyAttack), Txt.s("hint.does.unbound.stream", "stream cubes")));
					lines.add(new Line(key(keys.keyUse), Txt.s("hint.does.unbound.dive", "dive (tap), spear (hold)")));
					lines.add(new Line(ultimate, Txt.s("hint.does.unbound.split", "split in three / join")));
					lines.add(new Line(crouch + " + " + jump, Txt.s("hint.does.unbound.end", "end it")));
					break;
				}
				if (LatticeRide.riding()) {
					title.append(Txt.s("hint.title.lattice", "Riding the Lattice"));
					lines.add(new Line(Txt.s("hint.keys.look", "Look"), Txt.s("hint.does.lattice_way", "which way at a fork")));
					lines.add(new Line(crouch, Txt.s("hint.does.lattice_off", "off the Lattice")));
					break;
				}
				if (com.jaymospowers.power.nanite.form.LatticeRideRules.touching(player, 0.25) != null) {
					lines.add(new Line(jump, Txt.s("hint.does.lattice_ride", "ride the Lattice")));
				}
				if (com.jaymospowers.power.nanite.unbound.Unbound.opened(player) && com.jaymospowers.power.nanite.unbound.Unbound.rest(player) <= 0L) {
					lines.add(new Line(key(keys.keyDown) + " + " + ultimate, Txt.s("hint.does.unbound", "go Unbound")));
				}
				title.append(Txt.s("hint.title.scout_swarm", "Scout swarm"));
				lines.add(new Line(jump + " / " + crouch, Txt.s("hint.does.up_down", "up / down")));
				lines.add(new Line(crouch + " + " + jump, Txt.s("hint.does.pull_back_together", "pull back together")));
			}
			case BLOCK -> {
				title.append(Txt.s("hint.title.block_disguise", "Block disguise"));
				lines.add(new Line(Txt.s("hint.keys.tap", "Tap %s", crouch), Txt.s("hint.does.lock_to_the_block_grid", "lock to the block grid")));
				lines.add(new Line(Txt.s("hint.keys.double_tap", "Double-tap %s", crouch), Txt.s("hint.does.change_back", "change back")));
			}
			case SQUEEZE -> {
				title.append(Txt.s("hint.title.squeeze", "Squeeze"));
				lines.add(new Line(Txt.s("hint.keys.let_go_of", "Let go of %s", crouch), Txt.s("hint.does.stand_up_with_room", "stand up (with room)")));
				if (tools) {
					lines.add(new Line(Txt.s("hint.keys.empty_hand", "Empty hand"), Txt.s("hint.does.dig_on_ahead", "dig on ahead")));
				}
			}
			case BOAT -> {
				title.append(Txt.s("hint.title.boat", "Boat"));
				lines.add(new Line(jump, Txt.s("hint.does.get_out_and_swim", "get out and swim")));
				lines.add(new Line(crouch, Txt.s("hint.does.dive_under_and_swim", "dive under and swim")));
				if (player.isVehicle()) {
					lines.add(new Line(Txt.s("hint.keys.movement", "Movement keys"), Txt.s("hint.does.you_steer", "you steer for you both")));
				}
			}
			case MOB -> {
				title.append(Txt.s("hint.title.mob_copy", "Mob copy"));
				lines.add(new Line(Txt.s("hint.keys.double_tap_away", "Double-tap %s looking away", crouch), Txt.s("hint.does.change_back", "change back")));
				if (tools) {
					lines.add(new Line(Txt.s("hint.keys.empty_hand", "Empty hand"), Txt.s("hint.does.dig", "dig")));
				}
			}
			case BRIDGE -> {
				title.append(Txt.s("hint.title.bridge", "Bridge"));
				lines.add(new Line(Txt.s("hint.keys.walk_across", "Walk across"), Txt.s("hint.does.it_pulls_in_behind_you", "it pulls in behind you")));
			}
			case PLATFORM -> {
				title.append(Txt.s("hint.title.platform", "Building platform"));
				lines.add(new Line(Txt.s("hint.keys.hold", "Hold %s", jump), Txt.s("hint.does.platform_up", "raise it (a block a second)")));
				lines.add(new Line(Txt.s("hint.keys.hold", "Hold %s", crouch), Txt.s("hint.does.platform_down", "lower it")));
				lines.add(new Line(Txt.s("hint.keys.direction_twice", "A direction twice"), Txt.s("hint.does.platform_slide", "slide it a block")));
				lines.add(new Line(Txt.s("hint.keys.twice", "%s twice", jump), Txt.s("hint.does.platform_in", "take it in")));
			}
			case GRAPPLE -> {
				title.append(Txt.s("hint.title.grapple_arm", "Grapple arm"));
				lines.add(new Line(Txt.s("hint.keys.hold", "Hold %s", jump), Txt.s("hint.does.reel_in", "pull yourself in")));
				lines.add(new Line(Txt.s("hint.keys.hold", "Hold %s", crouch), Txt.s("hint.does.let_out", "let out more strand")));
				lines.add(new Line(Txt.s("hint.keys.movement", "Movement keys"), Txt.s("hint.does.swing", "swing")));
				lines.add(new Line(NanoInput.grappleLatched() ? key(keys.keyUse) : Txt.s("hint.keys.let_go_of", "Let go of %s", key(keys.keyUse)),
					Txt.s("hint.does.let_go", "let go")));
			}
			default -> {
				if (NanoInput.grappleGrip()) {
					// a mob in the grapple arm's grip
					title.append(Txt.s("hint.title.grapple_arm", "Grapple arm"));
					lines.add(new Line(NanoInput.grappleLatched() ? key(keys.keyUse) : Txt.s("hint.keys.let_go_of", "Let go of %s", key(keys.keyUse)),
						Txt.s("hint.does.let_go", "let go")));
				}
				if (com.jaymospowers.power.nanite.server.SuitSkin.ready(player)) {
					var guard = com.jaymospowers.client.fight.GuardKeyClient.key();
					if (state.feature(NanoFeatures.WALL)) lines.add(new Line(guard == null ? "F" : key(guard), Txt.s("hint.arm_shield", "arm shield")));
					lines.add(new Line(key(keys.keyUse), Txt.s("hint.dart", "wrist dart")));
				}
				// your own body: only what's worth knowing right now
			}
		}
		if (blast) {
			final String start = starter(com.jaymospowers.power.nanite.form.Gestures.BLAST, Txt.s("hint.keys.punch", "%s + punch", crouch), NanoInput.BLAST_KEY);
			if (start != null) {
				lines.add(new Line(start, Txt.s("hint.does.kinetic_blast", "kinetic blast")));
			}
		}
		final boolean own = state.form() == NanoForm.HUMAN;
		if (!NanoInput.DECOY_KEY.isUnbound()) {
			if (DecoyRules.out(player)) {
				lines.add(new Line(key(NanoInput.DECOY_KEY), Txt.s("hint.does.call_your_decoy_back", "call your decoy back")));
			} else if (decoy && !own) {
				lines.add(new Line(key(NanoInput.DECOY_KEY), Txt.s("hint.does.send_out_a_decoy", "send out a decoy")));
			}
		}
		if (!NanoInput.SIZE_KEY.isUnbound()) {
			if (SizeRules.size(player) != SizeRules.NORMAL) {
				lines.add(new Line(key(NanoInput.SIZE_KEY), Txt.s("hint.does.back_to_your_own_size", "back to your own size")));
			} else if (grow) {
				// (the size key only makes you tiny: no giant, Andy's nanite pick Q5)
				lines.add(new Line(key(NanoInput.SIZE_KEY), Txt.s("hint.does.tiny", "tiny")));
			}
		}
		// nanite-ed blocks or water: carrying some, or looking at your own (first, and named, in your own body)
		final com.jaymospowers.client.power.nanite.seed.SeedClient.Hint seeds = com.jaymospowers.client.power.nanite.seed.SeedClient.hint(Minecraft.getInstance());
		if (seeds != null) {
			final List<Line> seedLines = new ArrayList<>();
			for (String[] line : seeds.lines()) {
				seedLines.add(new Line(line[0], line[1]));
			}
			if (own) {
				lines.addAll(0, seedLines);
				title.append(seeds.title());
			} else {
				lines.addAll(seedLines);
			}
		}
		// an enchanted book in hand with something the suit can take: the suit key soaks it in
		Line book = null;
		if (state.absorbed() && !NanoInput.SUIT_KEY.isUnbound()) {
			final net.minecraft.world.item.ItemStack held = com.jaymospowers.power.nanite.server.SuitEnchanting.isBook(player.getMainHandItem()) ? player.getMainHandItem()
				: com.jaymospowers.power.nanite.server.SuitEnchanting.isBook(player.getOffhandItem()) ? player.getOffhandItem() : null;
			if (held != null && com.jaymospowers.power.nanite.form.SuitEnchants.merge(com.jaymospowers.power.nanite.form.SuitEnchants.of(player),
				held.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,
					net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY)).any()) {
				book = new Line(key(NanoInput.SUIT_KEY), Txt.s("hint.does.soak_this_book_into_your", "soak this book into your suit"));
			}
		}
		if (own && !lines.isEmpty() && seeds == null) {
			title.append(SizeRules.size(player) != SizeRules.NORMAL ? SizeRules.label(SizeRules.size(player))
				: DecoyRules.out(player) ? Txt.s("hint.title.decoy_out", "Decoy out") : Txt.s("hint.title.charged", "Charged up"));
		}
		if (book != null) {
			if (title.isEmpty()) {
				title.append(Txt.s("hint.title.enchanted_book", "Enchanted book"));
			}
			lines.add(0, book);
		}
		// sharing energy, empty-handed: giving now (how to stop), or crouched at a friend with nanites (how to start)
		if (state.absorbed() && !NanoInput.SUIT_KEY.isUnbound() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
			final String how = Txt.s("wheel.inside.gesture", "crouch + %s", key(NanoInput.SUIT_KEY));
			Line share = null;
			if (NanoAttachments.sharing(player) != 0) {
				share = new Line(how, Txt.s("hint.does.share_stop", "stop sharing energy"));
			} else if (player.isShiftKeyDown() && ShareStream.aimed(player) instanceof net.minecraft.world.entity.player.Player friend) {
				share = new Line(how, Txt.s("hint.does.share", "share your energy with %s", com.jaymospowers.core.Names.of(friend).getString()));
			}
			if (share != null) {
				if (title.isEmpty()) {
					title.append(Txt.s("hint.title.share", "Suit to suit"));
				}
				lines.add(0, share);
			}
		}
		if (own && lines.isEmpty() && !NanoSettings.wheelUsed && !NanoInput.WHEEL_KEY.isUnbound()) {
			// new to the powers: where to find them all (until the wheel's been opened once)
			title.append(Txt.s("hint.title.nanotech_body", "Nanites"));
			lines.add(new Line(key(NanoInput.MENU_KEY), Txt.s("hint.does.your_powers_and_how_to", "your powers, and how to use them")));
		}
		if (!lines.isEmpty() && !NanoInput.WHEEL_KEY.isUnbound()) {
			lines.add(new Line(Txt.s("hint.keys.hold", "Hold %s", key(NanoInput.WHEEL_KEY)), Txt.s("hint.does.power_wheel", "power wheel")));
		}
		return lines;
	}

	/** The hint box as text, for the tests: "title: keys does; keys does" (empty: none). */
	public static String describe(final LocalPlayer player) {
		final StringBuilder title = new StringBuilder();
		final List<Line> lines = lines(player, NanoAttachments.get(player), Minecraft.getInstance().options, title);
		final StringBuilder text = new StringBuilder(title).append(':');
		for (Line line : lines) {
			text.append(' ').append(line.keys()).append(' ').append(line.does()).append(';');
		}
		return lines.isEmpty() ? "nothing" : text.toString();
	}

	private static void draw(final GuiGraphicsExtractor graphics, final DeltaTracker delta) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		// (the whole HUD, this included, is left out when it's hidden with F1)
		// (nor while the power wheel is open: it shows everything itself)
		if (player == null || !NanoSettings.hints || !NanoInput.worldHasMod() || minecraft.debugEntries.isOverlayVisible()
			|| minecraft.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || !state.feature(NanoFeatures.MASTER)) {
			return;
		}
		final StringBuilder title = new StringBuilder();
		final List<Line> lines = lines(player, state, minecraft.options, title);
		if (lines.isEmpty()) {
			return;
		}
		final Font font = minecraft.font;
		int width = font.width(title.toString());
		for (Line line : lines) {
			width = Math.max(width, font.width(line.keys() + "  " + line.does()));
		}
		final int height = 11 + lines.size() * 10;
		// (on the top-left rail, under the power badge and the power's own controls, so the three stack instead of
		// overlapping; below the suit's visor corner when you're suited up)
		final int[] at = com.jaymospowers.client.hud.HudZones.place(com.jaymospowers.client.hud.HudZones.RAIL, "jaymosnanites:control_hints", 13,
			width + 6, height + 3);
		if (at == null) {
			return;
		}
		final int x = at[0] + 3;
		final int y = state.suited() ? Math.max(30, at[1] + 3) : at[1] + 3;
		graphics.fill(x - 3, y - 3, x + width + 3, y + height, HudStyle.PLATE_SOFT);
		graphics.text(font, title.toString(), x, y, TITLE, true);
		int row = y + 12;
		for (Line line : lines) {
			graphics.text(font, line.keys(), x, row, KEY, true);
			graphics.text(font, line.does(), x + font.width(line.keys() + "  "), row, TEXT, true);
			row += 10;
		}
	}
}
