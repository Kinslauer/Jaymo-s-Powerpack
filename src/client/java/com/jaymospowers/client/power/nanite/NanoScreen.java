package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.Looks;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Nanotech Body screen: every power with an on/off switch (point at one to see how to use it), and the
 * look settings that only change what you see. Opened with its key (I unless you change it), from the H menu's
 * tab, or with {@code /nano menu}. Everything here can also be done with the {@code /nano} chat command.
 */
public final class NanoScreen extends OptionsSubScreen {
	/** The power switches on screen, to keep them showing what the world says (it has the last word). */
	private final List<Switch> switches = new ArrayList<>();
	/** Ticks since the screen opened. */
	private int ticks;

	/** A power switch, and when you last clicked it (it's left alone a moment, until the world has answered). */
	private static final class Switch {
		final long bit;
		@Nullable CycleButton<Boolean> button;
		int clickedAt = -100;

		Switch(final long bit) {
			this.bit = bit;
		}
	}

	private CycleButton<Boolean> switchFor(final long bit, final Component name, final Component tip, final boolean live) {
		final Switch entry = new Switch(bit);
		// switched off for everyone in this world by whoever runs it: shown, but not yours to switch
		final boolean worldOff = !com.jaymospowers.power.nanite.form.WorldPowers.allows(bit);
		// (Andy's nanite pick B5) a power that hasn't opened to you yet: shown, but not yet yours to switch on
		final var self = Minecraft.getInstance().player;
		final boolean notYet = self != null && !com.jaymospowers.power.nanite.form.NanoOpening.open(self, bit);
		final CycleButton<Boolean> button = CycleButton.onOffBuilder(on(bit))
			.withTooltip(value -> Tooltip.create(worldOff
				? Txt.t("screen.world_off", "Switched off for everyone in this world by whoever runs it (/nanoworld).")
				: notYet ? Txt.t("screen.not_yet", "Not open to you yet: the powers open one by one as you use your nanites.") : tip))
			.create(worldOff ? Txt.t("screen.world_off_name", "%s (world)", name) : notYet ? Txt.t("screen.not_yet_name", "%s (not yet)", name) : name, (b, value) -> {
				entry.clickedAt = this.ticks;
				NanoInput.send(new NanoPayloads.Toggle(bit, value));
			});
		button.active = live && !worldOff && !notYet;
		entry.button = button;
		this.switches.add(entry);
		return button;
	}

	public NanoScreen(final @Nullable Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Txt.t("screen.title", "Nanites"));
	}

	/**
	 * A page of the H character menu (Andy's nanite pick I4), in the Powers group after the power's own page: open to
	 * whoever has nanites in them. The nanites' menu key (unbound at first, Q11) still opens it too.
	 */
	public static void registerTab() {
		com.jaymospowers.client.menu.MenuTabs.register("nanites", com.jaymospowers.client.menu.MenuTabs.ORDER_POWERS + 1,
			() -> new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES), Txt.t("screen.title", "Nanites"),
			() -> Minecraft.getInstance().gui.setScreen(new NanoScreen(null)), s -> s instanceof NanoScreen, s -> new int[] {0, 0},
			() -> Minecraft.getInstance().player != null && NanoAttachments.get(Minecraft.getInstance().player).absorbed());
		com.jaymospowers.client.menu.MenuTabs.group("nanites", "powers");
	}

	@Override
	protected void addTitle() {
		// room at the top for the character menu's bar: the title is centred in what's left under it
		final int bar = com.jaymospowers.client.menu.MenuTabs.ROOM;
		this.layout.setHeaderHeight(this.layout.getHeaderHeight() + bar);
		this.layout.addToHeader(new net.minecraft.client.gui.components.StringWidget(this.title, this.font), settings -> settings.paddingTop(bar));
	}

	private static boolean on(final long bit) {
		final var player = Minecraft.getInstance().player;
		return player != null && NanoAttachments.get(player).switchedOn(bit);
	}

	/** Can powers be switched here (a world with the mod, and you in it)? */
	private static boolean live() {
		return Minecraft.getInstance().player != null && NanoInput.worldHasMod();
	}

	@Override
	protected void addOptions() {
		final boolean live = live();
		this.list.addHeader(Txt.t("screen.powers", "Powers").withStyle(ChatFormatting.AQUA));
		if (!live) {
			this.list.addHeader(Txt.t("screen.this_world_doesnt_have_nanotech", "This world doesn't have Nanites, so powers are off here").withStyle(ChatFormatting.GRAY));
		} else if (!NanoAttachments.get(this.minecraft.player).absorbed()) {
			this.list.addHeader(Txt.t("screen.you_havent_absorbed_any_nanites", "You haven't absorbed any nanites yet (right-click the item)").withStyle(ChatFormatting.GRAY));
		}
		final var me = this.minecraft.player;
		if (me == null || com.jaymospowers.power.nanite.form.EnergyRules.fair(me)) {
			this.list.addHeader(Txt.t("screen.in_survival_powers_run_on", "In survival, powers run on energy: your cubes' light dims as it runs down.").withStyle(ChatFormatting.GRAY));
			this.list.addHeader(Txt.t("screen.it_refills_from_minerals", "It refills from the minerals you eat. Point at a power to see its cost.").withStyle(ChatFormatting.GRAY));
			this.list.addHeader(Txt.t("screen.cold", "Cold (a snowball, powder snow) chills them: the big reshaping powers stop a moment.").withStyle(ChatFormatting.GRAY));
		}
		this.list.addBig(switchFor(NanoFeatures.MASTER, Txt.t("screen.all_powers", "All powers"),
			Txt.t("screen.every_power_at_once_off", "Every power at once. Off: you keep the cube look, but no forms or powers."), live));

		final List<PowerGuide.Power> powers = PowerGuide.powers();
		for (int i = 0; i < powers.size(); i += 2) {
			final AbstractWidget left = powerSwitch(powers.get(i), live);
			final AbstractWidget right = i + 1 < powers.size() ? powerSwitch(powers.get(i + 1), live) : null;
			this.list.addSmall(left, right);
		}

		this.list.addHeader(Txt.t("screen.gestures", "Gestures").withStyle(ChatFormatting.AQUA));
		this.list.addHeader(Txt.t("screen.off_its_power_only_starts", "Off: its power only starts from its own key").withStyle(ChatFormatting.GRAY));
		this.list.addSmall(
			gestureSwitch("taps", "Double-tap crouch", "Copy or disguise as what you're looking at.", "Changing back still takes a double tap.",
				com.jaymospowers.power.nanite.form.Gestures.TAPS, NanoInput.COPY_KEY),
			gestureSwitch("climb", "Walk into a wall", "In the legs form: rise on six legs and climb a tall wall.", "",
				com.jaymospowers.power.nanite.form.Gestures.CLIMB, NanoInput.RISE_KEY));
		this.list.addSmall(
			gestureSwitch("swarm", "Crouch + jump", "Come apart into the scout swarm.", "Crouch + jump still pulls you back together.",
				com.jaymospowers.power.nanite.form.Gestures.SWARM, NanoInput.SWARM_KEY),
			gestureSwitch("thrust", "Jump twice in the air", "Thrusters on (just above the ground, hold the second jump a moment).", "Jumping twice still turns them off.",
				com.jaymospowers.power.nanite.form.Gestures.THRUST, NanoInput.THRUST_KEY));
		this.list.addSmall(
			gestureSwitch("glide", "Jump while falling", "Open the glider.", "", com.jaymospowers.power.nanite.form.Gestures.GLIDE, NanoInput.GLIDE_KEY),
			gestureSwitch("blast", "Crouch + punch", "Let the kinetic charge out.", "", com.jaymospowers.power.nanite.form.Gestures.BLAST, NanoInput.BLAST_KEY));
		this.list.addSmall(
			gestureSwitch("bridge", "Crouch at an edge", "Keep pushing forward: a bridge out the way you look.", "",
				com.jaymospowers.power.nanite.form.Gestures.BRIDGE, NanoInput.BRIDGE_KEY), null);
		this.list.addBig(net.minecraft.client.gui.components.Button.builder(Txt.t("screen.keys_for_every_power", "Keys for every power..."),
				button -> this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, this.options)))
			.tooltip(Tooltip.create(Txt.t("screen.keys_tip", "Every power has a key in Controls, under Nanites. The ones for gestures are"
				+ " empty until you set them: handy with a gesture switched off, or with a controller. Or hold %s for the power wheel:"
				+ " everything you can do right now, around your crosshair.", NanoInput.WHEEL_KEY.getTranslatedKeyMessage().getString())))
			.build());
		final AbstractWidget pickup = net.minecraft.client.gui.components.Button.builder(Txt.t("screen.pickup", "What your nanites pick up..."),
			button -> this.minecraft.gui.setScreen(new com.jaymospowers.client.power.nanite.pickup.PickupScreen(this))).build();
		pickup.active = live;
		this.list.addBig(pickup);


		this.list.addHeader(Txt.t("screen.suit_colors", "Suit colors (everyone sees them)").withStyle(ChatFormatting.AQUA));
		this.list.addSmall(
			suitColor(true, NanoSettings.suitPlates, Txt.t("screen.suit_plates", "Plates"),
				Txt.t("screen.suit_plates.about", "The color of your suit's armor plates, mask and gauntlets.")),
			suitColor(false, NanoSettings.suitLights, Txt.t("screen.suit_lights", "Lights"),
				Txt.t("screen.suit_lights.about", "The color of your suit's light lines, eye slits and glow, and of its heads-up display.")));
		this.list.addSmall(anyColor(true), anyColor(false));
		this.list.addSmall(suitSteps(), null);

		this.list.addHeader(Txt.t("screen.suit_looks", "Suit look (everyone sees it)").withStyle(ChatFormatting.AQUA));
		this.list.addSmall(look(Looks.Part.STYLE, STYLES), look(Looks.Part.PATTERN, PATTERNS));
		this.list.addSmall(look(Looks.Part.CHEST, CHESTS), look(Looks.Part.EYES, EYES));
		this.list.addSmall(look(Looks.Part.CAPE, CAPES), look(Looks.Part.COMPANION, COMPANIONS));
		this.list.addSmall(look(Looks.Part.WINGS, WINGS), null);

		this.list.addHeader(Txt.t("screen.visor", "Visor (with the suit's helmet on)").withStyle(ChatFormatting.AQUA));
		this.list.addSmall(
			lookSwitch("skyview", "Sky view", "Up in the air, creatures out in the open below you are marked, and villages and nests named."
				+ " Gliding or falling, a ring shows where you'll come down.", NanoSettings.skyView, value -> NanoSettings.skyView = value),
			lookSwitch("clock", "Clock and place names", "The time under ARM, and the name of a land as you come into it.",
				NanoSettings.visorClock, value -> NanoSettings.visorClock = value));
		this.list.addSmall(
			lookSwitch("threats", "Threat arrows", "A red arrow round your crosshair to each creature after you that you can't see, within 24 blocks.",
				NanoSettings.threats, NanoSettings::setThreats), null);

		this.list.addHeader(Txt.t("screen.look_only_on_your_screen", "Look (only on your screen)").withStyle(ChatFormatting.AQUA));
		this.list.addSmall(
			lookSwitch("body", "Cube body", "Your body and other players' drawn as cubes. Off: the normal look (powers still work).",
				NanoSettings.enabled, value -> NanoSettings.enabled = value),
			lookSwitch("labels", "Form names", "Show a form's name for a moment when you change into it.", NanoSettings.labels,
				value -> NanoSettings.labels = value));
		this.list.addSmall(
			lookSwitch("shimmer", "Shimmer", "Cubes catch the light as you move.", NanoSettings.shimmer, value -> NanoSettings.shimmer = value),
			lookSwitch("glow", "Glow", "The nanites' light: between the cubes, sweeps, sparks, shockwaves and trails.", NanoSettings.glow,
				value -> NanoSettings.glow = value));
		this.list.addSmall(
			lookSwitch("detail", "Close-up detail", "The machined look of each cube up close.", NanoSettings.detail, value -> {
				NanoSettings.detail = value;
				TileTextures.clear();
			}),
			lookSwitch("climbview", "Climbing view", "While climbing in first person, the view eases back off the wall so you can see yourself.",
				NanoSettings.climbView, value -> NanoSettings.climbView = value));
		this.list.addSmall(
			lookSwitch("swarmview", "Swarm view", "As a scout swarm in first person, the view drops back behind your cloud of cubes so you can see"
				+ " yourself fly.", NanoSettings.swarmView, value -> NanoSettings.swarmView = value),
			null);
		this.list.addSmall(
			lookSwitch("hands", "Cube hands", "Your first-person hands made of cubes too.", NanoSettings.cubeHands, value -> NanoSettings.cubeHands = value),
			lookSwitch("armor", "Cube armor", "Armor drawn as cubes over the body.", NanoSettings.cubeArmor, value -> NanoSettings.cubeArmor = value));
		final CycleButton<Integer> quality = CycleButton.<Integer>builder(level -> switch (level) {
				case VoxelLevels.HIGH -> Txt.t("screen.quality.high", "High");
				case VoxelLevels.LOW -> Txt.t("screen.quality.low", "Low");
				default -> Txt.t("screen.quality.normal", "Normal");
			}, NanoSettings.quality)
			.withValues(List.of(VoxelLevels.LOW, VoxelLevels.NORMAL, VoxelLevels.HIGH))
			.withTooltip(value -> Tooltip.create(Txt.t("screen.quality.about", "How many cubes far-away players are drawn with. Low is easiest on"
				+ " slower computers.")))
			.create(Txt.t("screen.quality", "Quality"), (button, value) -> NanoSettings.quality = value);
		this.list.addSmall(new FillSlider(), quality);
		this.list.addSmall(
			lookSwitch("mannequins", "Cube mannequins", "Mannequins drawn as cubes too.", NanoSettings.cubeMannequins,
				value -> NanoSettings.cubeMannequins = value),
			lookSwitch("hints", "Control hints", "While you're in a form, a short list in the top-left corner of what your keys do in it,"
				+ " powers that work on top of it included.", NanoSettings.hints, value -> NanoSettings.hints = value));
	}

	private AbstractWidget powerSwitch(final PowerGuide.Power power, final boolean live) {
		final net.minecraft.network.chat.MutableComponent tip = Txt.t("screen.power_how", "%s.", cap(power.how())).withStyle(ChatFormatting.YELLOW)
			.append(Component.literal("\n" + power.more()).withStyle(ChatFormatting.WHITE));
		final net.minecraft.client.player.LocalPlayer self = net.minecraft.client.Minecraft.getInstance().player;
		if (power.bit() == NanoFeatures.SUIT && self != null && !com.jaymospowers.power.nanite.form.SuitEnchants.of(self).isEmpty()) {
			// what's soaked into your suit, by the pieces it works on
			tip.append(Txt.t("screen.your_suits_enchantments_switch_them", "\nYour suit's enchantments (switch them in the power wheel):").withStyle(ChatFormatting.LIGHT_PURPLE));
			for (Component line : com.jaymospowers.power.nanite.form.SuitEnchants.describe(com.jaymospowers.power.nanite.form.SuitEnchants.of(self), com.jaymospowers.power.nanite.form.SuitEnchants.off(self))) {
				tip.append(Component.literal("\n")).append(line);
			}
		}
		return switchFor(power.bit(), Component.literal(power.name()), tip, live);
	}

	private static AbstractWidget gestureSwitch(final String id, final String name, final String does, final String still, final int bit,
		final net.minecraft.client.KeyMapping key) {
		final String keyName = key.isUnbound() ? Txt.s("screen.key_not_set", "not set yet (Keys for every power...)") : key.getTranslatedKeyMessage().getString();
		final String stillText = still.isEmpty() ? "" : Txt.s("screen.gesture." + id + ".still", still);
		final Component tip = Txt.t("screen.gesture." + id + ".does", does).withStyle(ChatFormatting.YELLOW)
			.append((stillText.isEmpty() ? Txt.t("screen.gesture.off", "\nOff: it only starts from its own key.")
				: Txt.t("screen.gesture.off_still", "\nOff: it only starts from its own key. %s", stillText))
				.append(Txt.t("screen.gesture.its_key", "\nIts key: %s", keyName)).withStyle(ChatFormatting.WHITE));
		return CycleButton.onOffBuilder(NanoSettings.gesture(bit))
			.withTooltip(value -> Tooltip.create(tip))
			.create(Txt.t("screen.gesture." + id, name), (button, value) -> NanoSettings.setGesture(bit, value));
	}

	private static String cap(final String text) {
		return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

	/** One choice for a part of the suit's look: its id (for its words in other languages), its name, and what it's like. */
	private record Choice(String id, String name, String about) {
	}

	/** A part of the suit's look and its choices, in the order Looks numbers them. */
	private record LookChoices(String id, String name, Choice... choices) {
	}

	private static final LookChoices STYLES = new LookChoices("style", "Plates",
		new Choice("layered", "Layered", "Plates that pour out from your chest and lock over one another: the usual."),
		new Choice("sleek", "Sleek", "Close to the body and smooth, a cube thin."),
		new Choice("heavy", "Heavy", "Thick slabs with wide seams, a little darker."),
		new Choice("scales", "Scales", "Row over row of small overlapping scales."),
		new Choice("symbiote", "Symbiote", "Glossy black with white eyes, only a hint of your plates' color in it."));
	private static final LookChoices PATTERNS = new LookChoices("pattern", "Pattern",
		new Choice("none", "None", "No pattern: the usual."),
		new Choice("circuits", "Circuits", "Faint lines of the suit's light across its plates, like a circuit board's."),
		new Choice("stripes", "Stripes", "Faint bands of the suit's light round its plates."),
		new Choice("chevrons", "Chevrons", "Faint chevrons of the suit's light down its plates."));
	private static final LookChoices CHESTS = new LookChoices("chest", "Chest light",
		new Choice("core", "Core", "A small core of light: the usual."),
		new Choice("ring", "Ring", "A ring of light round a dark middle."),
		new Choice("triangle", "Triangle", "A triangle of light, point up."),
		new Choice("star", "Star", "A four-pointed star."),
		new Choice("bar", "Bar", "A short bar of light across the chest."),
		new Choice("none", "None", "No light on the chest."));
	private static final LookChoices EYES = new LookChoices("eyes", "Eyes",
		new Choice("slits", "Slits", "The narrow visor (a Symbiote's big white eyes): the usual."),
		new Choice("round", "Big", "Two big glowing eyes."),
		new Choice("band", "Band", "One band of light across the mask."),
		new Choice("angry", "Angry", "Slanted slits, the inner corners low."),
		new Choice("t", "T-visor", "A band across with a line down the middle."));
	private static final LookChoices CAPES = new LookChoices("cape", "Cape",
		new Choice("none", "None", "No cape: the usual."),
		new Choice("short", "Short", "A cape of the suit's cubes to your hips, edged with its lights."),
		new Choice("long", "Long", "A cape of the suit's cubes to your calves, edged with its lights."),
		new Choice("split", "Split", "A long cape split up the middle into two tails."));
	private static final LookChoices COMPANIONS = new LookChoices("companion", "Companion",
		new Choice("none", "None", "Nothing floating beside you: the usual."),
		new Choice("orb", "Orb", "A small orb of the suit's cubes floats by your shoulder."),
		new Choice("ring", "Ring", "A turning ring of the suit's cubes floats by your shoulder."),
		new Choice("cube", "Cube", "A turning cube of the suit's cubes floats by your shoulder."));
	private static final LookChoices WINGS = new LookChoices("wings", "Glider wings",
		new Choice("swept", "Swept", "Your cubes' usual swept wings, or with an elytra inside you, the elytra's own."),
		new Choice("bat", "Bat", "A bat's wings, ribbed and scalloped."),
		new Choice("bird", "Bird", "A bird's wings, feather by feather."),
		new Choice("jet", "Jet", "A jet's straight wings and tail."));

	/** A button for one part of the suit's look (Andy's nanite pick l1): each click the next choice, seen by everyone. */
	private static AbstractWidget look(final Looks.Part part, final LookChoices of) {
		final List<Integer> values = new java.util.ArrayList<>();
		for (int i = 0; i < of.choices().length; i++) {
			values.add(i);
		}
		final String key = "screen.suit_look." + of.id();
		return CycleButton.<Integer>builder(v -> Txt.t(key + "." + of.choices()[v].id(), of.choices()[v].name()), part.in(NanoSettings.looks))
			.withValues(values)
			.withTooltip(v -> Tooltip.create(Txt.t(key + "." + of.choices()[v].id() + ".about", of.choices()[v].about())))
			.create(Txt.t(key, of.name()), (button, v) -> NanoSettings.setLook(part, v));
	}

	/** Opens the grid of 216 colors more, for the plates or the lights. */
	private AbstractWidget anyColor(final boolean plates) {
		return net.minecraft.client.gui.components.Button.builder(plates ? Txt.t("screen.any_color.plates", "Any plate color...")
				: Txt.t("screen.any_color.lights", "Any light color..."),
				button -> this.minecraft.gui.setScreen(new ColorPickerScreen(this, plates)))
			.tooltip(Tooltip.create(Txt.t("screen.any_color.about", "216 colors more, beside the dyes: pick one from a grid.")))
			.build();
	}

	/**
	 * A suit color button: the suit's own color, then the sixteen dyes (named the way the game names them), and the one you
	 * picked from the grid, if it's on.
	 */
	private static AbstractWidget suitColor(final boolean plates, final int value, final Component name, final Component about) {
		final List<Integer> values = new java.util.ArrayList<>();
		for (int i = 0; i < com.jaymospowers.power.nanite.form.SuitColors.COUNT; i++) {
			values.add(i);
		}
		if (com.jaymospowers.power.nanite.form.SuitColors.palette(value)) {
			values.add(value);
		}
		return CycleButton.<Integer>builder(index -> {
				final net.minecraft.world.item.DyeColor dye = com.jaymospowers.power.nanite.form.SuitColors.dye(index);
				final int rgb = plates ? com.jaymospowers.power.nanite.form.SuitColors.plateTint(index) : com.jaymospowers.power.nanite.form.SuitColors.lightColor(index);
				final Component word = com.jaymospowers.power.nanite.form.SuitColors.palette(index) ? Txt.t("screen.suit_color.any", "Any color")
					: dye != null ? Component.translatable("color.minecraft." + dye.getName())
					: plates ? Txt.t("screen.suit_color.graphite", "Graphite") : Txt.t("screen.suit_color.own_lights", "Amethyst");
				// a little square of the color, then its name in the button's own white
				return Component.empty().append(Component.literal("\u25A0").withStyle(style -> style.withColor(rgb))).append(" ").append(word);
			}, value)
			.withValues(values)
			.withTooltip(v -> Tooltip.create(about))
			.create(name, (button, v) -> {
				if (plates) {
					NanoSettings.setSuitColors(v, NanoSettings.suitLights);
				} else {
					NanoSettings.setSuitColors(NanoSettings.suitPlates, v);
				}
			});
	}

	/** The footsteps your suit leaves while you walk in it (Andy's nanite mob pick f5): none, or one of the three, in its lights' color. */
	private static AbstractWidget suitSteps() {
		return CycleButton.<Integer>builder(steps -> switch (steps) {
				case com.jaymospowers.power.nanite.form.SuitColors.STEPS_PRINTS -> Txt.t("screen.suit_steps.prints", "Glowing prints");
				case com.jaymospowers.power.nanite.form.SuitColors.STEPS_SPARKS -> Txt.t("screen.suit_steps.sparks", "Sparks");
				case com.jaymospowers.power.nanite.form.SuitColors.STEPS_RIPPLES -> Txt.t("screen.suit_steps.ripples", "Ripples");
				default -> Txt.t("screen.suit_steps.none", "None");
			}, NanoSettings.suitSteps)
			.withValues(List.of(com.jaymospowers.power.nanite.form.SuitColors.STEPS_NONE, com.jaymospowers.power.nanite.form.SuitColors.STEPS_PRINTS,
				com.jaymospowers.power.nanite.form.SuitColors.STEPS_SPARKS, com.jaymospowers.power.nanite.form.SuitColors.STEPS_RIPPLES))
			.withTooltip(v -> Tooltip.create(Txt.t("screen.suit_steps.about",
				"What your steps leave behind while you walk suited up, in your lights' color: glowing prints that fade, a few sparks kicked up,"
				+ " or a ring spreading across the ground like a step on water. Not while crouching.")))
			.create(Txt.t("screen.suit_steps", "Footsteps"), (button, v) -> NanoSettings.setSuitSteps(v));
	}

	private static AbstractWidget lookSwitch(final String id, final String name, final String about, final boolean value,
		final java.util.function.Consumer<Boolean> setter) {
		return CycleButton.onOffBuilder(value)
			.withTooltip(v -> Tooltip.create(Txt.t("screen.look." + id + ".about", about)))
			.create(Txt.t("screen.look." + id, name), (button, v) -> setter.accept(v));
	}

	@Override
	public void tick() {
		super.tick();
		this.ticks++;
		// the world has the last word: show what it says (a switch it didn't take flips back)
		if (this.minecraft.player == null || this.ticks % 5 != 0) {
			return;
		}
		final NanoState state = NanoAttachments.get(this.minecraft.player);
		for (Switch entry : this.switches) {
			if (entry.button != null && this.ticks - entry.clickedAt > 20 && entry.button.getValue() != state.switchedOn(entry.bit)) {
				entry.button.setValue(state.switchedOn(entry.bit));
			}
		}
	}

	@Override
	public void removed() {
		NanoSettings.save();
		super.removed();
	}

	/** How much of each slot a cube fills: 50% (gaps between the cubes) to 100% (none). */
	private static final class FillSlider extends AbstractSliderButton {
		FillSlider() {
			super(0, 0, 150, 20, Component.empty(), (NanoSettings.cubeFill - 0.5) / 0.5);
			this.setTooltip(Tooltip.create(Txt.t("screen.how_much_of_its_space", "How much of its space each cube fills: smaller cubes leave gaps between them.")));
			this.updateMessage();
		}

		private float fill() {
			return (float) (0.5 + this.value * 0.5);
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Txt.t("screen.cube_size", "Cube size: %s%%", Math.round(this.fill() * 100.0F)));
		}

		@Override
		protected void applyValue() {
			NanoSettings.cubeFill = this.fill();
		}
	}
}
