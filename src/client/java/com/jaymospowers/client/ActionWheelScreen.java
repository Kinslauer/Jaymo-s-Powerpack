package com.jaymospowers.client;

import com.jaymospowers.alchemy.hunter.Draught;
import com.jaymospowers.alchemy.hunter.QuickDraughts;
import com.jaymospowers.api.Power;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.power.arsenal.ArsenalPlacesScreen;
import com.jaymospowers.client.power.zfighter.ZFighterScouterModesClient;
import com.jaymospowers.core.Emotes;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Sitting;
import com.jaymospowers.power.arsenal.ArsenalPlaces;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalSurface;
import com.jaymospowers.power.arsenal.ArsenalTravel;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The ] wheel (Andy, 2026-12-01: "] should give you a wheel, for now it can have two sides, the heritage ability, and
 * emotes, for sitting and a wave"). Hold ] to open it, point the mouse and let go (or click); a tap of ] does whatever
 * was picked last ({@link #tap}). It doesn't pause, and the world stays in view.
 *
 * <p>(Andy, 2026-12-08, with a sketch: "the wheel split three ways, down the middle like pictured, with sections, skills
 * gestures, utility, then they open into their specific options from there. the powers tab should still be accessed with
 * tab, and also contain all the power's moves once unlocked") The first ring is three slices: Skills (heritage, class
 * ability, combat mode, grip, string), Gestures (sit, the emotes, expressions) and Utility (horse, scouter, Darkvision, tie hair, or untie hair while it's tied).
 * Clicking a slice opens its own ring in its place (Andy, 2026-12-09: "should require a click on the initial page, instead
 * of the push and activate. and remove the icons on that page": a click or letting go of ] opens one, pointing alone doesn't,
 * and the first ring shows names only); right click or Backspace goes back. Tab or the mouse wheel goes to the Powers ring: a slot for each of
 * the power's keys that does something yet (R, G, V, B, Z, C, X, named for their abilities) and the power's menus
 * (Arsenal's Places, Mark here, Surface). Picking a key readies it for the Use readied move key ({@link ReadyMove}),
 * which then works as that key, holds and combos too. Only what the player can use is shown, and a slice with nothing in
 * it is left out. It opens on the first ring or the Powers ring, whichever was used last.
 *
 * <p>(Andy, 2026-12-09: "add a window to the ] menu for hunters, so they can quick select any of their crafted draughts and they
 * refill at a fire or with at a stand or alembic like witcher 3"; his answers took every suggestion) A Hunter gets a fourth
 * slice, Draughts: a slot for each hunter's brew they have crafted ({@code QuickDraughts}), showing how many they carry (bottles
 * and flask sips) and the best grade, greyed with "needs refilling" when none are left. Picking one drinks it at once (a flask's
 * sip first), and a tap of ] drinks it again. Its box says the toxin it adds; with a toxin gauge carried, a brew that would pass
 * the harm line is tinted red.
 *
 * <p>The look follows the texture look ({@link UiStyle#GREY}): vanilla grey on the vanilla look (charcoal with white words
 * on the dark UI, {@link UiStyle#NIGHT}), the dark wheel on the Reason look. All pop open with a staggered spring, lift what's pointed at, pull the pointer onto it, and answer a pick
 * with a short hitstop and a ripple; the Reason look adds the light: glow, gradient rims, a lit slice.
 */
public final class ActionWheelScreen extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	/** Jaymo's Kingdoms' share: the player's heritage ability's name (null: no heritage), and what pressing it does. */
	static final String HERITAGE_NAME = "jaymoskingdoms:heritage_wheel_name", HERITAGE_CAST = "jaymoskingdoms:heritage_wheel_cast";
	/**
	 * (Andy 2026-12-13) The Heritage slice's tiles, from Jaymo's Kingdoms (its HeritageWheelClient): every tile id there can
	 * be ({@code List<String>}, fixed order), the player's now ({@code Supplier<List<String>>}), a tile's name, words and icon
	 * ({@code Function<String, ...>}), using one ({@code Consumer<String>}), its wait ({@code Function<String, float[]>}:
	 * seconds left, share left) and a fresh look from the server ({@code Runnable}).
	 */
	static final String HW_IDS = "jaymoskingdoms:heritage_wheel_ids", HW_TILES = "jaymoskingdoms:heritage_wheel_tiles",
		HW_NAME = "jaymoskingdoms:heritage_wheel_tile_name", HW_DESC = "jaymoskingdoms:heritage_wheel_tile_desc",
		HW_ICON = "jaymoskingdoms:heritage_wheel_tile_icon", HW_USE = "jaymoskingdoms:heritage_wheel_tile_use",
		HW_WAIT = "jaymoskingdoms:heritage_wheel_tile_wait", HW_ASK = "jaymoskingdoms:heritage_wheel_ask";
	/** Kingdoms' share: whether the player has a horse that knows them (a {@code Predicate<Player>}), and opening its wheel (a {@code Runnable}). */
	static final String HORSE_KNOWN = "jaymoskingdoms:horse_wheel_known", HORSE_OPEN = "jaymoskingdoms:horse_wheel_open";
	/** Kingdoms' share: whether the player has a dog of theirs near (a {@code Predicate<Player>}), and opening its whistle wheel (a {@code Runnable}). */
	static final String DOG_KNOWN = "jaymoskingdoms:dog_wheel_known", DOG_OPEN = "jaymoskingdoms:dog_wheel_open";
	/** Kingdoms' share: whether the player has any magic (a {@code Predicate<Player>}), and opening its Magic screen as the Magic ring (a {@code Runnable}). */
	static final String MAGIC_KNOWN = "jaymoskingdoms:magic_known", MAGIC_OPEN = "jaymoskingdoms:magic_open";
	/** Kingdoms' share: whether the player has a class (a {@code Predicate<Player>}), and a tap of its ability key, J (a {@code Runnable}). */
	static final String CLASS_HAS = "jaymoskingdoms:class_wheel_has", CLASS_USE = "jaymoskingdoms:class_wheel_use";
	/** Kingdoms' share: the class key (J) held down or let go by ] (a {@code Consumer<Boolean>}), for its holds and Sneak. */
	static final String CLASS_HOLD = "jaymoskingdoms:class_wheel_hold";
	/** Kingdoms' share: lying down on the floor where you stand (a {@code Runnable}): asleep at night, resting by day. */
	static final String LIE_DOWN_USE = "jaymoskingdoms:floor_wheel_lie";
	/** Kingdoms' share: whether the player is illager-born (a {@code Predicate<Player>}) and the arms-folded gesture (a {@code Runnable}). */
	static final String FOLD_ARMS_HAS = "jaymoskingdoms:fold_arms_has", FOLD_ARMS_USE = "jaymoskingdoms:fold_arms_use";
	/** Kingdoms' leaning on walls: whether the server has it (a {@code Predicate<Player>}), and the walk to the nearest one (a {@code Runnable}). */
	static final String WALL_LEAN_HAS = "jaymoskingdoms:wall_lean_has", WALL_LEAN_USE = "jaymoskingdoms:wall_lean_use";
	/** Kingdoms' share: whether the player is in a camp's shackle (a {@code Predicate<Player>}), and setting to work at it (a {@code Runnable}). */
	static final String SLIP_SHACKLE_HAS = "jaymoskingdoms:slip_shackle_has", SLIP_SHACKLE_USE = "jaymoskingdoms:slip_shackle_use";
	/**
	 * Kingdoms' share: whether the player's blood sees in the dark (a {@code Predicate<Player>}), switching its grey screen on
	 * or off (a {@code Runnable}), and what the switch says now (a {@code Supplier<Component>}).
	 */
	static final String DARKVISION_HAS = "jaymoskingdoms:darkvision_wheel_has", DARKVISION_FLIP = "jaymoskingdoms:darkvision_wheel_flip",
		DARKVISION_LABEL = "jaymoskingdoms:darkvision_wheel_label";
	/** The slots, by the number kept for a tap (so old picks still mean the same). */
	private static final int HERITAGE = 0, SIT = 1, WAVE = 2, TAUNT = 3, CLAP = 4, WHISTLE = 5, HORSE = 6, SNAP = 7, SHUSH = 8, CHEER = 9, BOW = 10,
		LAUGH = 11, BIRD_CALL = 12, STOMP = 13, EXPRESSIONS = 14, SCOUTER = 15,
		ARSENAL_PLACES = 16, ARSENAL_MARK = 17, ARSENAL_SURFACE = 18, COMBAT = 19, GRIP = 20, WEAPON_STRING = 21, CLASS_ABILITY = 22,
		DARKVISION = 23, DOG = 24, PULL_OUT = 25, STRANGER_GIFT = 26,
		// (Andy, 2026-12-08, spirit-stands b2/b4: "add this to the ] powers menu when you unlock a spirit") a mana spirit's stances
		SPIRIT_COMMAND = 27, SPIRIT_GUARD = 28, SPIRIT_READY = 29,
		// (spirit-stands r6, "use the ] menu for any keys we dont have") the Reaper's Death's ground
		REAPER_GROUND = 30,
		// (spirit-stands t7) Thessaly's alarm thread
		THESSALY_THREAD = 31,
		// (spirit-stands b2, w1-w3) the spirit's fourth stance: it works instead of fighting
		SPIRIT_WORK = 32,
		// (Andy, 2026-12-09: "a gesture to lay and sleep on the floor") Kingdoms' FloorSleep
		LIE_DOWN = 33,
		// (Andy's nanite pick Q11: "nanite powers also show the way rigs do, and on the powers ] wheel") the nanites' own wheel
		NANITES = 34,
		// the illager-born's folded arms
		FOLD_ARMS = 35,
		// (Andy's Vanilla+ pick, 2026-12-12, for both packs) the execution camera's switch
		EXEC_VIEW = 36,
		// (Andy, 2026-12-12: "there should be a gesture to tie your hair up like this villager did")
		TIE_HAIR = 37,
		// (Andy, 2026-12-12: "a new stance skill on the wheel that you save strings to... in the ] menu allows for it to swap
		// mid fight") saved strings, worn and swapped from a small wheel of their own (client.combat.StanceWheelScreen)
		STANCES = 38,
		// (Andy, 2026-12-12: the toolbelt "should also be accessible from the utility menu when you have the power. same for any
		// power's wheels") the toolbelt and each power's own wheel, on the Utility slice; each waits for a click (WheelMenu)
		TOOLBELT = 39, ARSENAL_STANCES = 40, TIDE_FORMS = 41, ARSENAL_TRAVEL = 42, ARSENAL_WING = 43, GRAVITY_ROCKS = 44,
		WEB_MOVES = 45, SYMBIOTE = 46, ZFIGHTER_FORMS = 47, ZFIGHTER_TECHNIQUES = 48,
		// (Andy, 2026-12-12: "put the soul menu in utility too") Darktide's soul menu, which the server opens
		SOUL_MENU = 49,
		// (Dege, 2026-12-12: "you can also hold the wound at anytime with ]") press on your cuts, or let go (core.wounds.WoundHold)
		HOLD_WOUND = 50,
		// (Andy, 2026-12-13: the H menu's magic "should go to the wheel as well, under a new tab called Magic") Jaymo's Kingdoms'
		// Magic screen as the Magic ring, after Powers on Tab; on no slice of its own
		MAGIC = 51,
		// (Andy's Within picks, 2026-12-14: "while meditating, the ] wheel shows ONLY the meditation options") the
		// Meditation ring, the only one while you sit: Go within (once taught), Come back (in the Within), change how you
		// sit, stand up (core.within.Within)
		GO_WITHIN = 52, COME_BACK = 53, SIT_POSE = 54, STAND_UP = 55, RIG_MENU = 56,
		// (Andy, 2026-12-17: "meditate should be strictly that once unlocked and in the utility tree, it changes to shadowbox
		// for those that have it") Meditate on the Utility slice, with the Meditation perk; Shadowbox for a shadowboxer
		// (core.Meditate#shadowboxer). A press starts it, the next ends it, as the Meditate key (I) does.
		MEDITATE = 58,
		// (Andy's weapon animation pick, 2026-12-17) look over the weapon in hand, out of a fight (combat.WeaponShow)
		INSPECT = 59,
		// (Andy, 2026-12-17, the stealth picks: "is there a ] option to move/remove the hood? add one if not to utility please")
		// lowers a cloak's hood onto the back or takes a costume's hood off, and back again, as the mask key does
		HOOD = 60,
		// (Andy, 2026-12-18: "there should be an option for slipping the shackle in utility when you are locked up") shown only
		// while you're in one; picked, the next ] sets you to work at it standing still (Kingdoms' StoryHard)
		SLIP_SHACKLE = 61,
		// (Andy, 2026-12-18: "also put reload on the ] wheel") with a gun in hand, as its reload key does (GunKeys)
		RELOAD = 62,
		// (Andy's survival picks, 2026-12-21: "Tear a rag from your clothes ... It should be in the utility wheel") with an
		// open cut and no dressing on you, a dirty rag torn from what you wear (core.wounds.TearRag)
		TEAR_RAG = 63,
		// the boxing style you fight in, of those you know (BoxingStyleScreen)
		BOXING_STYLE = 64,
		// (Andy, 2026-12-27: "knocking should be enabled with a gesture or interacting with a locked door") Kingdoms' Knocking
		KNOCK = 65,
		// (Andy: "You can gain the ... world breaking/creating power by killing him") for whoever killed the Gatekeeper (WorldPower)
		WORLD_BREAK = 66, WORLD_MAKE = 67,
		// (Andy's divided land pick, 2026-12-29: "A last shot hidden on you") shown only while one is hidden on you (gear.LastShot)
		LAST_SHOT = 68,
		// (Andy's Hind's men film pick: leaning on walls "should also be within gestures") Kingdoms' WallLean
		WALL_LEAN = 69,
		// (Andy, 2027-01-01) the moves the Reaper takes from what its keeper kills (Kingdoms' ReaperGifts), in this order in IDS too
		REAPER_RUSH = 70, REAPER_THROW = 71, REAPER_SHADE = 72, REAPER_HANDS = 73, REAPER_RISEN = 74, REAPER_GIANT = 75, REAPER_HOUR = 76;
	// (the Takedowns window's slot, 57, is gone: Andy, 2026-12-17, kill and spare are Shift + left and right click,
	// client.finisher.TakedownsClient; a remembered 57 is read as nothing, and its place in IDS is only a gap)
	private static final int TAKEDOWNS_GONE = 57;
	private static final String[] IDS = {"heritage", "sit", "wave", "taunt", "clap", "whistle", "horse", "snap", "shush", "cheer", "bow", "laugh",
		"bird_call", "stomp", "expressions", "scouter", "arsenal_places", "arsenal_mark", "arsenal_surface",
		"combat", "grip", "weapon_string", "class_ability", "darkvision", "dog", "pull_out", "stranger_gift", "spirit_command", "spirit_guard", "spirit_ready",
		"reaper_ground", "thessaly_thread", "spirit_work", "lie_down", "nanites", "fold_arms", "exec_camera", "tie_hair", "stances",
		"toolbelt", "arsenal_stances", "tide_forms", "arsenal_travel", "arsenal_wing", "gravity_rocks", "web_moves", "symbiote",
		"zfighter_forms", "zfighter_techniques", "soul_menu", "hold_wound", "magic", "go_within", "come_back", "sit_pose", "stand_up", "rig_menu",
		"takedowns_gone", "meditate", "inspect", "hood", "slip_shackle", "reload", "tear_rag", "boxing_style", "knock", "world_break", "world_make", "last_shot", "wall_lean",
		"reaper_rush", "reaper_throw", "reaper_shade", "reaper_hands", "reaper_risen", "reaper_giant", "reaper_hour"};
	/**
	 * The Powers ring's key slots, numbered after the slots above (they're readied, not repeated by a tap): the four
	 * abilities, Power Mode (Z), the ascended ability (C) and the special key (X), as {@link KeyGuide} names them.
	 */
	private static final int KEY_BASE = 100;
	private static final String[] KEY_SLOTS = ReadyMove.SLOTS;

	/** The three slices, clockwise from the top (Andy, 2026-12-08), each with its colour: gold, green, sky blue. */
	private static final int SKILLS = 0, GESTURES = 1, UTILITY = 2, DRAUGHTS = 3, POWERS = 4, HERITAGE_RING = 5, MEDITATION = 6, DOWNED = 7;
	private static final String[] SECTION_IDS = {"skills", "gestures", "utility", "draughts", "powers", "heritage", "meditation", "downed"};
	/**
	 * The slices' colours: gold, green, sky blue, the draughts' copper red, the Powers ring's violet, the Heritage slice's
	 * amber and the Meditation ring's pale white-blue.
	 */
	private static final int[] ACCENT = {0xFFD8A040, 0xFF7CC46A, 0xFF6CB8E8, 0xFFD86A4A, 0xFFB38CFF, 0xFFE8873A, 0xFFC8E4F4, 0xFFC84848};
	/** The Magic ring's colour, an enchanted rose: the Tab sign's key cap when Tab leads there next ({@link #tabSign}). */
	private static final int MAGIC_ACCENT = 0xFFE07AC8;
	/** The Meditation ring's slots, clockwise from the top: all there is on the wheel while you sit in meditation. */
	private static final int[] MEDITATION_SLOTS = {GO_WITHIN, COME_BACK, STAND_UP};
	/**
	 * (Andy's survival picks, 2026-12-21: "The hold wound ability and any other downed options abilities should be all thats
	 * available when you are downed") the Downed ring's slots, clockwise from the top: all there is on the wheel while you lie
	 * there awake.
	 */
	private static final int[] DOWNED_SLOTS = {HOLD_WOUND, TEAR_RAG, PULL_OUT};
	/** The Draughts ring's slots: this plus the brew's {@link Draught#ordinal}. */
	private static final int DRAUGHT_BASE = 200;
	/** The Heritage slice's own tiles: this plus the tile's place in Kingdoms' list of them ({@link #HW_IDS}). */
	private static final int HERITAGE_BASE = 300, HERITAGE_MAX = 32;
	/**
	 * The Heritage slice's tiles from Powers' own slots, after the heritage's own: (Andy's pick) Darkvision moves here off
	 * Utility, and Fold arms (Illager-born) and the nanite wheel (the Swarm) get a second way in.
	 */
	private static final int[] HERITAGE_SLOTS = {DARKVISION, FOLD_ARMS, NANITES, WORLD_BREAK, WORLD_MAKE};
	/** A brew the pick would take past the harm line: the red its tile and box are tinted. */
	private static final int HARM_RED = 0xFFE04848;
	/** The pointer's dots without the light effects: vanilla's label grey on the light grey, near-white on the dark UI. */
	private static final int POINTER = UiStyle.NIGHT ? 0xFFE0E0E0 : 0xFF404040;
	/** Every slot of a slice, clockwise from the top, before what the player can't use is left out. */
	private static final int[][] SECTION_SLOTS = {
		// (Andy, 2026-12-10: strings and styles "only as a tab in the H character menu", so the String slot is gone)
		{HERITAGE, CLASS_ABILITY, STRANGER_GIFT, COMBAT, GRIP, BOXING_STYLE, STANCES, EXEC_VIEW, HOLD_WOUND},
		{SIT, LIE_DOWN, WALL_LEAN, FOLD_ARMS, WAVE, KNOCK, TAUNT, CLAP, WHISTLE, SNAP, SHUSH, CHEER, BOW, LAUGH, BIRD_CALL, STOMP, EXPRESSIONS},
		// (Andy, 2026-12-12, of Tie hair: "put it in the utility section")
		// (Andy's heritage wheel pick, 2026-12-13: Darkvision moves to the Heritage slice)
		{MEDITATE, SLIP_SHACKLE, LAST_SHOT, RELOAD, TEAR_RAG, HORSE, DOG, SCOUTER, PULL_OUT, TIE_HAIR, HOOD, INSPECT, TOOLBELT, RIG_MENU, GO_WITHIN, COME_BACK, ARSENAL_STANCES, ARSENAL_TRAVEL, ARSENAL_WING, ARSENAL_PLACES,
			TIDE_FORMS, SOUL_MENU, GRAVITY_ROCKS, WEB_MOVES, SYMBIOTE, ZFIGHTER_FORMS, ZFIGHTER_TECHNIQUES, NANITES}};
	/** The Powers ring's menus (after its keys). */
	private static final int[] POWER_MENUS = {NANITES, ARSENAL_PLACES, ARSENAL_MARK, ARSENAL_SURFACE, SPIRIT_COMMAND, SPIRIT_GUARD, SPIRIT_READY, SPIRIT_WORK, REAPER_GROUND, THESSALY_THREAD,
		REAPER_RUSH, REAPER_THROW, REAPER_SHADE, REAPER_HANDS, REAPER_RISEN, REAPER_GIANT, REAPER_HOUR};

	/** The first ring's radius; a ring of slots' radius for many slots and for few ({@link #FEW} or less). */
	private static final int MAIN_RADIUS = 80, RADIUS = 86, SMALL_RADIUS = 62, FEW = 8;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int INFO_W = 240;
	/** How long a ring takes to spring open, the stagger between its tiles, and a pick's hitstop and ripple (ms). */
	private static final long OPEN_MS = 220L, STAGGER_MS = 18L, HITSTOP_MS = 45L, PICK_MS = 120L, REVEAL_MS = 150L;
	/** The first ring (-1), a slice's ring ({@link #SKILLS}...), or the Powers ring. */
	private static final int MAIN = -1;

	/**
	 * (Andy: "it should remember what you selected last, then a quick tap would activate it") The last slot picked, which a
	 * tap of ] or a press of the Wheel pick key uses; {@link #NONE} until anything is picked, or once it's cleared. Kept in
	 * {@code config/jaymospowers/action_wheel.txt}; -1 until read.
	 *
	 * <p>(Andy, 2026-12-17: "When selecting anything from the ] wheel, it should tell you what is selected, then your next
	 * press of ] or control activates it... letting go in the center of the ] wheel or clicking it, should unbind any action
	 * from your ] and control, so it goes back to sprint until you rebind") A pick readies its slot here and says so; it's
	 * only used on the next tap of ] or press of the Wheel pick key. With {@link #NONE}, ] does nothing on a tap and the Wheel
	 * pick key sprints ({@link MeditateClient}).
	 */
	private static int last = -1;
	/** {@link #last}: nothing on ] or the Wheel pick key. Written to the file as {@code none}. */
	private static final int NONE = -3;
	/**
	 * The ring the wheel last closed on (Andy, 2026-12-11: ] "should go back to the radial menu you were just in"): the first
	 * ring, a slice's ring or the Powers ring; it opens there next. Kept in {@code action_wheel_tab.txt}.
	 */
	private static int lastView = -2;
	/**
	 * The menu last opened from the wheel (the nanites' power wheel, Expressions, Scouter, Arsenal's Places, the horse and dog
	 * wheels, the toolbelt and each power's own wheel), or -1: holding ] opens that menu again, until a right click in it steps
	 * back out to the ring it sits on. (Andy, 2026-12-12: "reopening a ] wheel should take you to the deepest menu you were at
	 * before clicking the ability") Kept in {@code action_wheel_menu.txt}, so a restart keeps it too; -2 until read.
	 */
	private static int lastMenu = -2;
	/** The slots that open a menu of their own. */
	private static final java.util.Set<Integer> MENUS = java.util.Set.of(NANITES, EXPRESSIONS, SCOUTER, ARSENAL_PLACES, HORSE, DOG, STANCES,
		TOOLBELT, ARSENAL_STANCES, TIDE_FORMS, ARSENAL_TRAVEL, ARSENAL_WING, GRAVITY_ROCKS, WEB_MOVES, SYMBIOTE, ZFIGHTER_FORMS, ZFIGHTER_TECHNIQUES, SOUL_MENU, MAGIC, RIG_MENU, BOXING_STYLE);

	private final KeyMapping key;
	/** {@link #MAIN}, a slice, or {@link #POWERS}. */
	private int view;
	/** When the current ring started opening (ms). */
	private long openedAt;
	/** The slot (or slice, on the first ring) under the pointer, -1 for none, and since when. */
	private int selected = -1;
	private long selectedAt;
	/** The slot picked, and when: the hitstop and ripple play out before the wheel closes and it's used. */
	private int picked = -1;
	private long pickedAt;
	/** ] let go: from then on a click picks. */
	private boolean released;
	private boolean done;
	/** The pointer is in the wheel's middle (as last drawn): letting go of ] or clicking there clears ] ({@link #clear}). */
	private boolean centre;
	/** The pointer's angle as drawn (radians): it slides onto the slot pointed at (a magnetic pointer). */
	private double pointer = Double.NaN;
	/** Each slice's light on the first ring (0 to 1), eased toward lit while pointed at. */
	private final float[] lit = new float[ACCENT.length];

	private ActionWheelScreen(KeyMapping key) {
		super(Component.translatable("screen.jaymospowers.action_wheel"));
		this.key = key;
		Player player = Minecraft.getInstance().player;
		// (the Heritage slice: a fresh look at its tiles and their waits)
		if (FabricLoader.getInstance().getObjectShare().get(HW_ASK) instanceof Runnable ask) {
			ask.run();
		}
		// back on the ring you were last in, if there's still anything on it
		int ring = lastView();
		view = player != null && lone(player) >= 0 ? lone(player) : ring != MAIN && player != null && !slots(player, ring).isEmpty() ? ring : MAIN;
		openedAt = Util.getMillis();
	}

	static void open(KeyMapping key) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null) {
			if (lastMenu() >= 0 && lone(minecraft.player) < 0 && usable(minecraft.player, lastMenu())) {
				// (Andy, 2026-12-11) the menu you were just in, straight away
				use(minecraft.player, lastMenu());
				return;
			}
			setLastMenu(-1);
			minecraft.gui.setScreen(new ActionWheelScreen(key));
		}
	}

	/**
	 * A right click in a menu ({@code id}, its ] wheel slot's name: "nanites", "horse"...): if the wheel opened it, out of it
	 * and back to the wheel on the ring that menu sits on (true; the menu closes itself), else false. Kingdoms' menus reach
	 * this by {@link #BACK_SHARE}.
	 */
	public static boolean stepBack(String id) {
		Minecraft minecraft = Minecraft.getInstance();
		int slot = java.util.Arrays.asList(IDS).indexOf(id);
		if (minecraft.player == null || slot < 0 || slot != lastMenu()) {
			return false;
		}
		setLastMenu(-1);
		int ring = MAIN;
		for (int menu : POWER_MENUS) {
			if (menu == slot) {
				ring = POWERS;
			}
		}
		for (int s = 0; s < SECTION_SLOTS.length; s++) {
			for (int at : SECTION_SLOTS[s]) {
				if (at == slot && ring == MAIN) {
					ring = s;
				}
			}
		}
		// (a menu on two rings, the nanites' on Powers and Utility: back to the one it was opened from)
		int was = lastView();
		if (was == POWERS) {
			for (int menu : POWER_MENUS) {
				if (menu == slot) {
					ring = POWERS;
				}
			}
		} else if (was >= 0 && was < SECTION_SLOTS.length) {
			for (int at : SECTION_SLOTS[was]) {
				if (at == slot) {
					ring = was;
				}
			}
		} else if (was == HERITAGE_RING) {
			for (int at : HERITAGE_SLOTS) {
				if (at == slot) {
					ring = HERITAGE_RING;
				}
			}
		}
		if (ring == MAIN) {
			// (a menu only on the Heritage slice)
			for (int at : HERITAGE_SLOTS) {
				if (at == slot) {
					ring = HERITAGE_RING;
				}
			}
		}
		lastView = ring;
		write(viewFile(), ring);
		KeyMapping opener = MeditateClient.sitKey();
		minecraft.schedule(() -> {
			if (minecraft.gui.screen() == null && minecraft.player != null) {
				ActionWheelScreen wheel = new ActionWheelScreen(opener);
				// (opened by a click, not by holding ]: it waits for a click)
				wheel.released = true;
				minecraft.gui.setScreen(wheel);
			}
		});
		return true;
	}

	/** Kingdoms' way back out of its menus: a {@code Predicate<String>} taking the ] wheel slot's name ({@link #stepBack}). */
	public static final String BACK_SHARE = "jaymospowers:wheel_back";

	static void registerBack() {
		FabricLoader.getInstance().getObjectShare().put(BACK_SHARE, (java.util.function.Predicate<String>)ActionWheelScreen::stepBack);
	}

	/** The player's heritage ability's name, from Jaymo's Kingdoms; null without one (or without Kingdoms). */
	@SuppressWarnings("unchecked")
	private static @Nullable Component heritage(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(HERITAGE_NAME);
		return shared instanceof Function<?, ?> f ? ((Function<Player, Component>)f).apply(player) : null;
	}

	/** Whether the player has a horse that knows them, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean horse(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(HORSE_KNOWN);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** Whether the player has any magic, from Jaymo's Kingdoms (false without it): the Magic ring is there. */
	@SuppressWarnings("unchecked")
	private static boolean magic(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(MAGIC_KNOWN);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player)
			&& FabricLoader.getInstance().getObjectShare().get(MAGIC_OPEN) instanceof Runnable;
	}

	/** Whether the player has a dog of theirs near, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean dog(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DOG_KNOWN);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** Whether the player has a class, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean hasClass(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(CLASS_HAS);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** Whether the player's blood sees in the dark, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean darkvision(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DARKVISION_HAS);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** What the Darkvision switch says now ("Darkvision: On"), from Jaymo's Kingdoms. */
	@SuppressWarnings("unchecked")
	private static Component darkvisionLabel() {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DARKVISION_LABEL);
		return shared instanceof java.util.function.Supplier<?> s ? ((java.util.function.Supplier<Component>)s).get()
			: Component.translatable("screen.jaymospowers.action_wheel.darkvision");
	}

	/** Whether the player can use this slot now (Andy, 2026-12-08: what can't be used is hidden, not greyed out). */
	private static boolean usable(Player player, int slot) {
		return switch (slot) {
			case HERITAGE -> heritage(player) != null;
			case CLASS_ABILITY -> hasClass(player);
			case LIE_DOWN -> FabricLoader.getInstance().getObjectShare().get(LIE_DOWN_USE) instanceof Runnable;
			case SLIP_SHACKLE -> FabricLoader.getInstance().getObjectShare().get(SLIP_SHACKLE_HAS) instanceof java.util.function.Predicate<?> has
				&& FabricLoader.getInstance().getObjectShare().get(SLIP_SHACKLE_USE) instanceof Runnable
				&& ((java.util.function.Predicate<Object>) has).test(player);
			case FOLD_ARMS -> FabricLoader.getInstance().getObjectShare().get(FOLD_ARMS_HAS) instanceof java.util.function.Predicate<?> has
				&& FabricLoader.getInstance().getObjectShare().get(FOLD_ARMS_USE) instanceof Runnable
				&& ((java.util.function.Predicate<Object>) has).test(player);
			case WALL_LEAN -> FabricLoader.getInstance().getObjectShare().get(WALL_LEAN_HAS) instanceof java.util.function.Predicate<?> has
				&& FabricLoader.getInstance().getObjectShare().get(WALL_LEAN_USE) instanceof Runnable
				&& ((java.util.function.Predicate<Object>) has).test(player);
			case COMBAT -> true;
			case GRIP -> com.jaymospowers.fight.FightModules.GRIPS && (com.jaymospowers.fight.Style.of(player.getMainHandItem()) != null
				|| com.jaymospowers.fight.BowStance.bow(player.getMainHandItem()));
			case BOXING_STYLE -> com.jaymospowers.fight.FightModules.BOXING && BoxingStyleScreen.available(player);
			// (the strings, the saved stances, the weapon inspect and the execution camera went with the old
			// fight, 2026-12-25: hidden till the new one brings them back)
			case WEAPON_STRING, STANCES, INSPECT, EXEC_VIEW -> false;
			case TOOLBELT -> player instanceof net.minecraft.client.player.LocalPlayer;
			case ARSENAL_STANCES -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.armory.ToolbeltScreen.stancesAvailable(local);
			case TIDE_FORMS -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.armory.ToolbeltScreen.formsAvailable(local);
			case SOUL_MENU -> com.jaymospowers.power.darktide.DarktidePower.has(player) && com.jaymospowers.power.darktide.DarktidePower.corrupted(player);
			// (Andy's pick, 2026-12-18: only while something is stuck in you)
			case PULL_OUT -> player.getArrowCount() > 0 || !com.jaymospowers.armory.Lodged.stuck(player).isEmpty();
			case HOLD_WOUND -> com.jaymospowers.core.wounds.Bleeding.bleeding(player) != 0 || com.jaymospowers.core.wounds.WoundHold.holding(player);
			case TEAR_RAG -> com.jaymospowers.core.wounds.TearRag.wanted(player);
			case LAST_SHOT -> com.jaymospowers.gear.LastShot.hidden(player);
			case ARSENAL_TRAVEL -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.arsenal.ArsenalTravelScreen.available(local);
			case ARSENAL_WING -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.arsenal.ArsenalWingScreen.available(local);
			case GRAVITY_ROCKS -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.gravity.GravityRocksScreen.available(local);
			case WEB_MOVES -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.web.WebWheelScreen.available(local);
			case SYMBIOTE -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.web.WebSymbioteScreen.available(local);
			case ZFIGHTER_FORMS -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.zfighter.ZFighterFormMenu.available(local);
			case ZFIGHTER_TECHNIQUES -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.power.zfighter.ZFighterWheelScreen.available(local);
			case HORSE -> horse(player);
			case DOG -> dog(player);
			case MAGIC -> magic(player);
			case RIG_MENU -> com.jaymospowers.client.rig.RigMenuScreen.available(player);
			case GO_WITHIN -> com.jaymospowers.core.within.Within.taught(player) && !com.jaymospowers.core.within.Within.inside(player);
			case COME_BACK -> com.jaymospowers.core.within.Within.inside(player);
			// (2026-12-17) meditation has its one pose: no changing it from the ring
			case SIT_POSE, TAKEDOWNS_GONE -> false;
			case STAND_UP -> meditating(player);
			case MEDITATE -> com.jaymospowers.core.TreeLocks.has(player, com.jaymospowers.core.TreeLocks.MEDITATE);
			case RELOAD -> player instanceof net.minecraft.client.player.LocalPlayer local && com.jaymospowers.client.armory.GunKeys.gunInHand(local);
			case HOOD -> hooded(player) != null;
			case STRANGER_GIFT -> com.jaymospowers.core.StrangerGift.has(player);
			case SCOUTER -> ZFighterScouter.wearing(player);
			case DARKVISION -> darkvision(player);
			case WORLD_BREAK, WORLD_MAKE -> com.jaymospowers.power.zfighter.incursion.WorldPower.has(player);
			// (with your swarm resting out of you, its pod page: Andy's nanite suit pick a1)
			case NANITES -> com.jaymospowers.power.nanite.form.NanoAttachments.get(player).absorbed()
				|| com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) != com.jaymospowers.power.nanite.chamber.NaniteChamber.NONE;
			case ARSENAL_PLACES, ARSENAL_MARK -> Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player);
			case ARSENAL_SURFACE -> Powers.has(player, ArsenalPower.INSTANCE) && ArsenalSurface.unlocked(player);
			case SPIRIT_COMMAND, SPIRIT_GUARD, SPIRIT_READY, SPIRIT_WORK -> Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("spirits.SpiritStance", "offered",
				new Class<?>[] {Player.class, int.class}, false, player, stanceOf(slot)));
			case REAPER_GROUND -> Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("spirits.ReaperStand", "groundOffered",
				new Class<?>[] {Player.class}, false, player));
			case THESSALY_THREAD -> Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "threadOffered",
				new Class<?>[0], false));
			case REAPER_RUSH, REAPER_THROW, REAPER_SHADE, REAPER_HANDS, REAPER_RISEN, REAPER_GIANT, REAPER_HOUR -> Boolean.TRUE.equals(
				com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "barOffered", new Class<?>[] {String.class}, false, IDS[slot]));
			default -> true;
		};
	}

	/** The power's keys that do something yet, named as the powers screen's key guide has them (one line each). */
	static List<KeyGuide.Line> keyLines(Player player) {
		List<KeyGuide.Line> out = new ArrayList<>();
		Power power = Powers.of(player);
		if (power != null) {
			boolean[] seen = new boolean[KEY_SLOTS.length];
			for (KeyGuide.Line line : KeyGuide.lines(power, player)) {
				int i = ReadyMove.index(line.slot());
				if (i >= 0 && !line.locked() && !seen[i]) {
					seen[i] = true;
					out.add(line);
				}
			}
		}
		// (Andy, 2026-12-09) a Flame Avatar beside a power: their Combustion Beam, Magma Surge and Dragon of the West live here
		if (com.jaymospowers.power.ember.FlameAvatar.is(player)) {
			for (String move : new String[] {"avatar_beam", "avatar_surge", "avatar_dragon"}) {
				String base = "screen.jaymospowers.action_wheel." + move;
				out.add(new KeyGuide.Line(Component.translatable(base + ".key"), Component.translatable(base),
					Component.translatable(base + ".desc"), 0xFF8A1E, false, move));
			}
		}
		// (Andy, 2026-12-09) every Emberborn's Cinderfall, power or none, lives here too
		if (com.jaymospowers.power.ember.Cinderfall.known(player)) {
			String base = "screen.jaymospowers.action_wheel.cinderfall";
			out.add(new KeyGuide.Line(Component.translatable(base + ".key"), Component.translatable(base),
				Component.translatable(base + ".desc"), 0xFF8A1E, false, "cinderfall"));
		}
		return out;
	}

	private static KeyGuide.@Nullable Line keyLine(Player player, int slot) {
		for (KeyGuide.Line line : keyLines(player)) {
			if (KEY_BASE + ReadyMove.index(line.slot()) == slot) {
				return line;
			}
		}
		return null;
	}

	/** The Powers ring: the power's keys, then its menus. */
	private static List<Integer> powerSlots(Player player) {
		List<Integer> list = new ArrayList<>();
		for (KeyGuide.Line line : keyLines(player)) {
			list.add(KEY_BASE + ReadyMove.index(line.slot()));
		}
		for (int slot : POWER_MENUS) {
			if (usable(player, slot)) {
				list.add(slot);
			}
		}
		return list;
	}

	/** A ring's slots the player can use now, clockwise from the top. */
	private static List<Integer> slots(Player player, int ring) {
		if (ring == POWERS) {
			return powerSlots(player);
		}
		if (ring == DRAUGHTS) {
			return draughtSlots(player);
		}
		if (ring == HERITAGE_RING) {
			return heritageSlots(player);
		}
		List<Integer> list = new ArrayList<>();
		if (ring == MEDITATION || ring == DOWNED) {
			for (int slot : ring == DOWNED ? DOWNED_SLOTS : MEDITATION_SLOTS) {
				if (usable(player, slot)) {
					list.add(slot);
				}
			}
			return list;
		}
		for (int slot : SECTION_SLOTS[ring]) {
			if (usable(player, slot)) {
				list.add(slot);
			}
		}
		return list;
	}

	/** The first ring's slices with anything in them, clockwise from the top (Gestures always has); sat in meditation, only that. */
	private static List<Integer> sections(Player player) {
		List<Integer> list = new ArrayList<>();
		if (lone(player) >= 0) {
			list.add(lone(player));
			return list;
		}
		for (int s = 0; s < SECTION_SLOTS.length; s++) {
			if (s == GESTURES || !slots(player, s).isEmpty()) {
				list.add(s);
			}
		}
		if (!heritageSlots(player).isEmpty()) {
			list.add(HERITAGE_RING);
		}
		if (!draughtSlots(player).isEmpty()) {
			list.add(DRAUGHTS);
		}
		return list;
	}

	private static boolean keySlot(int slot) {
		return slot >= KEY_BASE && slot < DRAUGHT_BASE;
	}

	/** Whether the player sits in meditation: the wheel is then the Meditation ring alone ({@link #MEDITATION_SLOTS}). */
	private static boolean meditating(Player player) {
		return com.jaymospowers.core.within.Within.meditating(player);
	}

	/**
	 * The ring that is all the wheel offers now, or -1: sat in meditation, the Meditation ring; (Andy's survival picks,
	 * 2026-12-21) awake and downed, the Downed ring.
	 */
	private static int lone(Player player) {
		if (meditating(player)) {
			return MEDITATION;
		}
		return com.jaymospowers.core.wounds.Downed.isDowned(player) && com.jaymospowers.core.wounds.Downed.awake(player) ? DOWNED : -1;
	}

	private static boolean downedSlot(int slot) {
		for (int at : DOWNED_SLOTS) {
			if (at == slot) {
				return true;
			}
		}
		return false;
	}

	private static boolean meditationSlot(int slot) {
		for (int at : MEDITATION_SLOTS) {
			if (at == slot) {
				return true;
			}
		}
		return false;
	}

	// ---- (Andy 2026-12-13) the Heritage slice --------------------------------------------------------------------------

	/** The heritage tile a Heritage slot stands for (its id in Kingdoms' list), or null if it isn't one. */
	@SuppressWarnings("unchecked")
	private static @Nullable String heritageOf(int slot) {
		int i = slot - HERITAGE_BASE;
		if (i < 0 || i >= HERITAGE_MAX || !(FabricLoader.getInstance().getObjectShare().get(HW_IDS) instanceof List<?> ids) || i >= ids.size()) {
			return null;
		}
		return ids.get(i) instanceof String id ? id : null;
	}

	/** The player's heritage tiles now (Kingdoms), as slots. */
	@SuppressWarnings("unchecked")
	private static List<Integer> heritageTiles() {
		List<Integer> list = new ArrayList<>();
		var share = FabricLoader.getInstance().getObjectShare();
		if (share.get(HW_IDS) instanceof List<?> ids && share.get(HW_TILES) instanceof java.util.function.Supplier<?> tiles) {
			for (Object id : ((java.util.function.Supplier<List<?>>)tiles).get()) {
				int i = ids.indexOf(id);
				if (i >= 0 && i < HERITAGE_MAX) {
					list.add(HERITAGE_BASE + i);
				}
			}
		}
		return list;
	}

	/** The Heritage ring: the blood's own tiles, then Darkvision, Fold arms and the nanite wheel for those who have them. */
	private static List<Integer> heritageSlots(Player player) {
		List<Integer> list = heritageTiles();
		for (int slot : HERITAGE_SLOTS) {
			if (usable(player, slot)) {
				list.add(slot);
			}
		}
		return list;
	}

	@SuppressWarnings("unchecked")
	private static <T> T heritageAsk(String share, String id, T fallback) {
		return FabricLoader.getInstance().getObjectShare().get(share) instanceof Function<?, ?> f ? ((Function<String, T>)f).apply(id) : fallback;
	}

	/** A heritage tile's wait: {@code {seconds left, share left}}, {@code {0, 0}} when ready. */
	private static float[] heritageWait(String id) {
		float[] wait = heritageAsk(HW_WAIT, id, null);
		return wait == null || wait.length < 2 ? new float[] {0.0F, 0.0F} : wait;
	}

	// ---- the Draughts slice -----------------------------------------------------------------------------------------

	/** The brew a Draughts slot stands for, or null if it isn't one. */
	private static @Nullable Draught draughtOf(int slot) {
		int i = slot - DRAUGHT_BASE;
		return i >= 0 && i < Draught.values().length ? Draught.values()[i] : null;
	}

	/** The Draughts ring: a Hunter's crafted brews, in the order the brews are listed (none for anyone else). */
	private static List<Integer> draughtSlots(Player player) {
		List<Integer> list = new ArrayList<>();
		if (!QuickDraughts.hunter(player)) {
			return list;
		}
		for (Draught d : Draught.values()) {
			if (d.item != null && QuickDraughts.crafted(player, d)) {
				list.add(DRAUGHT_BASE + d.ordinal());
			}
		}
		return list;
	}

	/** How many of {@code d} the pack holds to drink: bottles and flask sips. */
	private static int left(Player player, Draught d) {
		return QuickDraughts.bottles(player, d) + QuickDraughts.sips(player, d);
	}

	/** Whether drinking {@code d} would take {@code player} past their harm line, shown only to one who carries a toxin gauge. */
	private static boolean harms(Player player, Draught d) {
		if (!com.jaymospowers.alchemy.toxic.ToxinGaugeItem.reads(player) || left(player, d) <= 0) {
			return false;
		}
		int load = QuickDraughts.load(player, d, QuickDraughts.bestTier(player, d));
		return com.jaymospowers.alchemy.toxic.Toxicity.total(player) + load > com.jaymospowers.alchemy.toxic.Toxicity.harmLine(player);
	}

	/** A Draughts slot's box: what the brew does, what you carry (or that it needs refilling), and the toxin it adds. */
	private static Component draughtText(Player player, Draught d) {
		net.minecraft.network.chat.MutableComponent text = Component.translatable("tooltip.jaymospowers.hunter." + d.id).copy();
		int bottles = QuickDraughts.bottles(player, d), sips = QuickDraughts.sips(player, d);
		String base = "screen.jaymospowers.action_wheel.draught.";
		if (bottles + sips <= 0) {
			int spent = QuickDraughts.spent(player, d);
			text.append(" ").append(spent > 0 ? Component.translatable(base + "spent", spent) : Component.translatable(base + "gone"));
			return text;
		}
		if (bottles > 0) {
			text.append(" ").append(d.monster() ? Component.translatable(base + "carried_heavy", bottles)
				: Component.translatable(base + "carried", bottles, QuickDraughts.bestTier(player, d)));
		}
		if (sips > 0) {
			text.append(" ").append(Component.translatable(base + "sips", sips));
		}
		if (d.monster()) {
			text.append(" ").append(Component.translatable("tooltip.jaymospowers.hunter.heavy"));
		}
		int load = QuickDraughts.load(player, d, QuickDraughts.bestTier(player, d));
		text.append(" ").append(Component.translatable(base + (harms(player, d) ? "harm" : "load"), load));
		return text;
	}

	private Component slotName(Player player, int slot) {
		String tile = heritageOf(slot);
		if (tile != null) {
			return heritageAsk(HW_NAME, tile, Component.empty());
		}
		Draught draught = draughtOf(slot);
		if (draught != null) {
			return draught.item.getName(new ItemStack(draught.item));
		}
		if (keySlot(slot)) {
			KeyGuide.Line line = keyLine(player, slot);
			return line == null ? Component.empty() : line.name() != null ? line.name() : line.key();
		}
		Component heritage = slot == HERITAGE ? heritage(player) : null;
		return heritage != null ? heritage : slot == DARKVISION ? darkvisionLabel()
			// (Andy, 2026-12-13: "While your hair is tied, the option should say untie, and vice versa")
			: slot == TIE_HAIR && Emotes.hairTied(player) ? Component.translatable("screen.jaymospowers.action_wheel.untie_hair")
			// (what the hood would do now: down, or up again)
			: slot == HOOD ? Component.translatable("screen.jaymospowers.action_wheel." + hoodWord(player))
			: slot == MEDITATE && com.jaymospowers.core.Meditate.shadowboxer(player) ? Component.translatable("screen.jaymospowers.action_wheel.shadowbox")
			: Component.translatable("screen.jaymospowers.action_wheel." + IDS[slot]);
	}

	private Component slotText(Player player, int slot) {
		String tile = heritageOf(slot);
		if (tile != null) {
			Component text = heritageAsk(HW_DESC, tile, Component.empty());
			float[] wait = heritageWait(tile);
			return wait[0] > 0.0F ? text.copy().append(" ").append(Component.translatable("screen.jaymospowers.action_wheel.heritage.wait", (int)wait[0])) : text;
		}
		Draught draught = draughtOf(slot);
		if (draught != null) {
			return draughtText(player, draught);
		}
		if (keySlot(slot)) {
			KeyGuide.Line line = keyLine(player, slot);
			Component what = line == null ? Component.empty() : line.text();
			String say = ReadyMove.unbound() ? "key.unbound" : ReadyMove.readied() == slot - KEY_BASE ? "key.readied" : "key.desc";
			return Component.translatable("screen.jaymospowers.action_wheel." + say, ReadyMove.keyName(), what,
				MeditateClient.pickKey().getTranslatedKeyMessage());
		}
		String desc = slot == COMBAT && com.jaymospowers.client.fight.FightModeClient.active() ? "combat.on"
			: slot == EXEC_VIEW && !com.jaymospowers.client.finisher.ExecutionCamera.enabled() ? "exec_camera.off"
			: slot == GRIP && com.jaymospowers.fight.BowStance.bow(player.getMainHandItem()) ? com.jaymospowers.fight.BowStance.aimed(player) ? "grip.bow_out" : "grip.bow"
			: slot == GRIP && com.jaymospowers.fight.Wield.pair(player) ? "grip.pair"
			: slot == GRIP && com.jaymospowers.fight.KatanaSheath.sheathed(player) ? "grip.home"
			: slot == GRIP && com.jaymospowers.fight.Wield.swapped(player) ? "grip.on"
			: slot == HOLD_WOUND && com.jaymospowers.core.wounds.WoundHold.holding(player) ? "hold_wound.on"
			: slot == TIE_HAIR && Emotes.hairTied(player) ? "untie_hair.desc"
			: slot == HOOD ? hoodWord(player) + ".desc"
			: slot == MEDITATE && com.jaymospowers.core.Meditate.shadowboxer(player) ? "shadowbox.desc" : IDS[slot] + ".desc";
		return Component.translatable("screen.jaymospowers.action_wheel." + desc);
	}

	/**
	 * The hood {@code player} could lower or raise from the wheel: {@code "cloak"} (a hood joined to a cloak, lowered onto the
	 * back), {@code "costume"} (a costume whose head piece is a hood, taken off), or null with neither. The mask key picks the
	 * same way ({@code Costume.toggleMask}): a costume's head piece first, a cloak's hood only with no costume on.
	 */
	private static @org.jspecify.annotations.Nullable String hooded(Player player) {
		com.jaymospowers.costume.CostumeDesign worn = com.jaymospowers.costume.Costume.worn(player);
		if (worn != null && worn.mask().isHood()) {
			return "costume";
		}
		return worn == null && com.jaymospowers.costume.HoodedCloak.wears(player) ? "cloak" : null;
	}

	/** The word for the hood slot now: the hood goes down (or off), or back up. */
	private static String hoodWord(Player player) {
		boolean down = "costume".equals(hooded(player)) ? com.jaymospowers.costume.Costume.unmasked(player)
			: com.jaymospowers.costume.HoodedCloak.down(player);
		return down ? "hood_up" : "hood_down";
	}

	private static Item icon(int slot) {
		return switch (slot) {
			case HERITAGE -> Items.BLAZE_POWDER;
			case COMBAT -> Items.IRON_SWORD;
			case GRIP -> Items.IRON_AXE;
			case BOXING_STYLE -> Items.LEATHER;
			case INSPECT -> Items.IRON_SWORD;
			case RELOAD -> Items.GUNPOWDER;
			case WEAPON_STRING -> Items.WRITABLE_BOOK;
			case STANCES -> Items.ARMOR_STAND;
			case TOOLBELT -> Items.LEATHER_LEGGINGS;
			case ARSENAL_STANCES -> Items.IRON_SWORD;
			case TIDE_FORMS -> Items.NETHERITE_SWORD;
			case SOUL_MENU -> Items.SOUL_LANTERN;
			case HOLD_WOUND -> Items.PAPER;
			case TEAR_RAG -> Items.STRING;
			case LAST_SHOT -> com.jaymospowers.gear.LastShot.ITEM;
			case MAGIC -> Items.ENCHANTED_BOOK;
			case ARSENAL_TRAVEL -> Items.ENDER_PEARL;
			case ARSENAL_WING -> Items.ELYTRA;
			case GRAVITY_ROCKS -> Items.COBBLESTONE;
			case WEB_MOVES -> Items.COBWEB;
			case SYMBIOTE -> Items.INK_SAC;
			case ZFIGHTER_FORMS -> Items.GLOWSTONE_DUST;
			case ZFIGHTER_TECHNIQUES -> Items.BLAZE_ROD;
			case PULL_OUT -> Items.ARROW;
			case SIT, SIT_POSE -> Items.OAK_STAIRS;
			case MEDITATE -> Items.AMETHYST_SHARD;
			case RIG_MENU -> Items.IRON_CHESTPLATE;
			case GO_WITHIN -> Items.QUARTZ;
			case COME_BACK -> Items.OAK_DOOR;
			case STAND_UP -> Items.LEATHER_BOOTS;
			case LIE_DOWN -> Items.CAMPFIRE;
			case FOLD_ARMS -> Items.CROSSBOW;
			case WALL_LEAN -> Items.BRICKS;
			case SLIP_SHACKLE -> Items.IRON_CHAIN;
			case TAUNT -> Items.GOAT_HORN;
			case CLAP -> Items.NOTE_BLOCK;
			case WHISTLE -> Items.BELL;
			case HORSE -> Items.SADDLE;
			case DOG -> Items.BONE;
			case STRANGER_GIFT -> Items.AMETHYST_SHARD;
			case SNAP -> Items.STRING;
			case SHUSH -> Items.FEATHER;
			case CHEER -> Items.FIREWORK_ROCKET;
			case BOW -> Items.GOLDEN_HELMET;
			case LAUGH -> Items.SLIME_BALL;
			case BIRD_CALL -> Items.EGG;
			case STOMP -> Items.LEATHER_BOOTS;
			case KNOCK -> Items.SPRUCE_DOOR;
			case TIE_HAIR -> Items.LEAD;
			case HOOD -> Items.LEATHER_HELMET;
			case EXPRESSIONS -> Items.CARVED_PUMPKIN;
			case SCOUTER -> ZFighterScouter.SCOUTER_EYEPIECE != null ? ZFighterScouter.SCOUTER_EYEPIECE : Items.SPYGLASS;
			case NANITES -> com.jaymospowers.power.nanite.item.NanoItems.NANITES;
			case ARSENAL_PLACES -> Items.ENDER_EYE;
			case ARSENAL_MARK -> Items.LODESTONE;
			case ARSENAL_SURFACE -> Items.FEATHER;
			case CLASS_ABILITY -> Items.BOOK;
			case DARKVISION -> Items.ENDER_EYE;
			case EXEC_VIEW -> Items.PAINTING;
			case WORLD_BREAK -> Items.MACE;
			case WORLD_MAKE -> Items.GRASS_BLOCK;
			case SPIRIT_COMMAND -> Items.AMETHYST_CLUSTER;
			case SPIRIT_GUARD -> Items.SHIELD;
			case SPIRIT_READY -> Items.ECHO_SHARD;
			case SPIRIT_WORK -> Items.IRON_PICKAXE;
			case REAPER_GROUND -> Items.WITHER_ROSE;
			case THESSALY_THREAD -> Items.STRING;
			case REAPER_RUSH -> Items.FEATHER;
			case REAPER_THROW -> Items.NETHERITE_HOE;
			case REAPER_SHADE -> Items.INK_SAC;
			case REAPER_HANDS -> Items.BONE;
			case REAPER_RISEN -> Items.SKELETON_SKULL;
			case REAPER_GIANT -> Items.BONE_BLOCK;
			case REAPER_HOUR -> Items.CLOCK;
			default -> Items.OAK_STAIRS;
		};
	}

	/** What a slot shows: an item for most, the power's own icon for its keys. */
	private static ItemStack stack(Player player, int slot) {
		String tile = heritageOf(slot);
		if (tile != null) {
			return heritageAsk(HW_ICON, tile, new ItemStack(Items.BLAZE_POWDER));
		}
		Draught draught = draughtOf(slot);
		if (draught != null) {
			return new ItemStack(draught.item);
		}
		if (keySlot(slot)) {
			switch (slot - KEY_BASE - ReadyMove.AVATAR) {
				case 0 -> {
					return new ItemStack(Items.FIRE_CHARGE);
				}
				case 1 -> {
					return new ItemStack(Items.MAGMA_BLOCK);
				}
				case 2 -> {
					return new ItemStack(Items.DRAGON_HEAD);
				}
				case ReadyMove.CINDERFALL - ReadyMove.AVATAR -> {
					return new ItemStack(Items.BLAZE_POWDER);
				}
				default -> {
				}
			}
			Power power = Powers.of(player);
			return power == null ? new ItemStack(Items.NETHER_STAR) : power.icon();
		}
		return new ItemStack(icon(slot));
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
		return released ? null : KeyMappingHelper.getBoundKeyOf(key);
	}

	@Override
	public void tick() {
		// let go of ]: open what's pointed at, or take it (polled, in case the release went elsewhere)
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		if (!released && com.jaymospowers.client.WheelMode.letGo(bound)) {
			letGo();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		} else if (picked >= 0 && Util.getMillis() - pickedAt >= PICK_MS) {
			finish();
		} else if (picked < 0 && !done && lone(player) != (view == MEDITATION || view == DOWNED ? view : -1)) {
			// sat down in meditation (or downed) with the wheel open: only its ring; up again: the wheel closes
			if (view == MEDITATION || view == DOWNED) {
				onClose();
			} else {
				enter(lone(player));
			}
		}
	}

	private void letGo() {
		released = true;
		// (Andy, 2026-12-09: letting go of ] over a slice still opens it, like a click)
		if (view == MAIN && selected >= 0) {
			enter(selected);
		} else if (view != MAIN && selected >= 0) {
			pick(selected);
		} else if (picked < 0) {
			clearIfCentre();
			onClose();
		}
	}

	/** Let go or clicked with nothing pointed at: in the middle, ] and the Wheel pick key are cleared ({@link #clear}). */
	private void clearIfCentre() {
		if (centre && !done && minecraft.player != null) {
			done = true;
			clear(minecraft.player);
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_TAB) {
			swapPowers();
			return true;
		}
		if (event.key() == InputConstants.KEY_BACKSPACE) {
			back();
			return true;
		}
		if (key.matches(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (key.matches(event) && !released) {
			letGo();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		swapPowers();
		return true;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			back();
		} else if (view == MAIN && selected >= 0) {
			enter(selected);
		} else if (view != MAIN && selected >= 0) {
			pick(selected);
		} else if (centre && picked < 0) {
			clearIfCentre();
			onClose();
		}
		return true;
	}

	/**
	 * Tab: from the first ring (or a slice's) to the Powers ring, then the Magic ring, then the first ring again (Andy's pick,
	 * 2026-12-13); a ring the player has nothing on is passed over. The Magic ring is Kingdoms' own screen, so Tab there comes
	 * back by {@link #stepBack}.
	 */
	private void swapPowers() {
		LocalPlayer player = minecraft.player;
		if (player == null || picked >= 0 || done || lone(player) >= 0) {
			return;
		}
		if (view != POWERS && !powerSlots(player).isEmpty()) {
			enter(POWERS);
		} else if (usable(player, MAGIC)) {
			openMagic(player);
		} else if (view == POWERS) {
			enter(MAIN);
		}
	}

	/**
	 * The Magic ring: this wheel closes and Kingdoms' Magic screen opens in its place. Like a menu picked on the wheel, holding
	 * ] opens it again till a right click (or Tab) in it steps back out; what's cast there is the last pick a tap repeats
	 * ({@link #magicCast}), opening it alone isn't.
	 */
	private void openMagic(LocalPlayer player) {
		done = true;
		setLastMenu(MAGIC);
		// (back out of it, the wheel opens on its first ring)
		view = MAIN;
		onClose();
		use(player, MAGIC);
	}

	/** The Magic ring's slot name, which Kingdoms hands its casts under ({@link WheelRepeat#remember}). */
	static final String MAGIC_ID = "magic";

	/**
	 * A spell was cast on the Magic ring (Andy's pick: "a tap of ] casts the last spell again"): the ring is the last pick, so a
	 * tap of ] casts it again ({@link WheelRepeat}). Opening the ring alone, by Tab, isn't a pick.
	 */
	static void magicCast() {
		if (last() != MAGIC) {
			last = MAGIC;
			save();
		}
	}

	/** Right click or Backspace: a ring goes back to the first ring; the first ring closes. */
	private void back() {
		if (picked >= 0) {
			return;
		}
		if (view == MAIN || view == MEDITATION || view == DOWNED) {
			// (the Meditation and Downed rings have no first ring behind them)
			onClose();
		} else {
			enter(MAIN);
		}
	}

	/** Opens a ring (a slice's, the Powers ring, or the first ring again), springing in. */
	private void enter(int ring) {
		view = ring;
		openedAt = Util.getMillis();
		selected = -1;
		pointer = Double.NaN;
		LocalPlayer player = minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
				0.2F, ring == MAIN ? 0.85F : 1.0F, false);
		}
	}

	/** A slot is picked: the hitstop and ripple play, then the wheel closes and it's used ({@link #finish}). */
	private void pick(int slot) {
		if (picked >= 0 || done) {
			return;
		}
		picked = slot;
		pickedAt = Util.getMillis();
		LocalPlayer player = minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
				0.3F, 0.75F, false);
		}
	}

	private void finish() {
		if (done) {
			return;
		}
		done = true;
		int slot = picked;
		onClose();
		LocalPlayer player = minecraft.player;
		if (player == null || slot < 0) {
			return;
		}
		if (keySlot(slot)) {
			// (Andy, 2026-12-08: "ready it for a key") the Use readied move key works as this key from now on
			ReadyMove.ready(slot - KEY_BASE);
			// (Andy, 2026-12-16) the Wheel pick key works it now, holds and Sneak too ({@link MeditateClient}), and a tap of ]
			// uses it ({@link #tap}): say so
			ready(player, slot);
			setLastMenu(-1);
			return;
		}
		if (meditationSlot(slot)) {
			// (sat in meditation, ] is the Meditation ring's: its picks go at once, and a tap only changes how you sit)
			use(player, slot);
			return;
		}
		if (view == DOWNED && downedSlot(slot)) {
			// (downed, ] is the Downed ring's: its picks go at once, and a tap of ] does it again)
			if (slot != last()) {
				last = slot;
				save();
			}
			setLastMenu(-1);
			use(player, slot);
			return;
		}
		if (MENUS.contains(slot)) {
			// a menu opens at once (] opens it again next time, till a right click in it steps back out); what's picked in it
			// waits for ] or the Wheel pick key, where it can ({@link WheelRepeat#arm})
			ready(player, slot);
			setLastMenu(slot);
			use(player, slot);
			return;
		}
		setLastMenu(-1);
		ready(player, slot);
		if (slot == PULL_OUT) {
			// (Andy, 2026-12-08: "pick it, then hold or tap use") Pull out already waits for use, so it readies at once
			use(player, slot);
		}
	}

	/**
	 * (Andy, 2026-12-17) Slot {@code slot} picked: it goes on ] and the Wheel pick key, and the overlay says so; it's used on
	 * their next press ({@link #tap}, {@link MeditateClient}), not now.
	 */
	private void ready(LocalPlayer player, int slot) {
		if (slot != last()) {
			last = slot;
			save();
		}
		told(player, slotName(player, slot));
	}

	/**
	 * (Andy, 2026-12-17) A pick made inside a menu the ] wheel opened, readied by {@link WheelRepeat#arm}: the menu's slot is
	 * the last pick, so ] and the Wheel pick key make the pick ({@code name}) on their next press.
	 */
	static void readyInner(String id, Component name) {
		int slot = java.util.Arrays.asList(IDS).indexOf(id);
		LocalPlayer player = Minecraft.getInstance().player;
		if (slot < 0 || player == null) {
			return;
		}
		if (slot != last()) {
			last = slot;
			save();
		}
		told(player, name);
	}

	/**
	 * (Andy, 2026-12-17: "letting go in the center of the ] wheel or clicking it, should unbind any action from your ] and
	 * control, so it goes back to sprint until you rebind") Nothing on ] or the Wheel pick key, nor on the Use readied move
	 * key, till something is picked again.
	 */
	private void clear(LocalPlayer player) {
		boolean had = last() != NONE || ReadyMove.readied() >= 0;
		last = NONE;
		save();
		ReadyMove.ready(-1);
		WheelRepeat.forget();
		setLastMenu(-1);
		player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
			0.25F, 0.6F, false);
		KeyMapping pick = MeditateClient.pickKey();
		player.sendOverlayMessage(Component.translatable(had ? "message.jaymospowers.wheel_pick.cleared" : "message.jaymospowers.wheel_pick.empty",
			pick.getTranslatedKeyMessage()));
	}

	/** Whether nothing is on ] and the Wheel pick key ({@link #clear}, or nothing picked yet): the Wheel pick key then sprints. */
	static boolean empty() {
		return last() == NONE;
	}

	/**
	 * (Andy, 2026-12-16: "Yes, one line") Where a pick went: ] and the Wheel pick key work it from now on ("Wave readied:
	 * press ] or Left Control"). Unbound, it says so and where to bind it.
	 */
	private static void told(LocalPlayer player, Component name) {
		KeyMapping pick = MeditateClient.pickKey();
		player.sendOverlayMessage(pick.isUnbound()
			? Component.translatable("message.jaymospowers.wheel_pick.unbound", name, MeditateClient.sitKey().getTranslatedKeyMessage())
			: Component.translatable("message.jaymospowers.wheel_pick.on", name, MeditateClient.sitKey().getTranslatedKeyMessage(),
				pick.getTranslatedKeyMessage()));
	}

	@Override
	public void removed() {
		int kept = view;
		if (kept != lastView() && kept != MEDITATION && kept != DOWNED) {
			lastView = kept;
			write(viewFile(), kept);
		}
		super.removed();
	}

	/** {@link #armed}: ] works nothing of its own (it taps the last pick, and held opens the wheel), or the class key (J). */
	static final int ARMED_NONE = -1, ARMED_CLASS = -2;

	/**
	 * (Andy, 2026-12-13: "i need a way to use abilities with their shift and hold modifiers with the ] wheel") What ] works as
	 * its own key while it's the wheel's last pick: a power key picked on the Powers ring (its {@link ReadyMove#SLOTS} slot)
	 * the power still has, or the Class ability ({@link #ARMED_CLASS}), with a Jaymo's Kingdoms that takes the hold; else
	 * {@link #ARMED_NONE}. {@link MeditateClient} then holds that key down while ] is held.
	 */
	static int armed(Player player) {
		if (lone(player) >= 0) {
			// (sat in meditation, ] is the Meditation ring's: no ability rides on it)
			return ARMED_NONE;
		}
		int slot = last();
		if (keySlot(slot) && keyLine(player, slot) != null) {
			return slot - KEY_BASE;
		}
		if (slot == CLASS_ABILITY && hasClass(player) && FabricLoader.getInstance().getObjectShare().get(CLASS_HOLD) instanceof java.util.function.Consumer<?>) {
			return ARMED_CLASS;
		}
		return ARMED_NONE;
	}

	/** The key {@link #armed} gave, held down by ] or let go. */
	@SuppressWarnings("unchecked")
	static void drive(int armed, boolean down) {
		if (armed == ARMED_CLASS) {
			if (FabricLoader.getInstance().getObjectShare().get(CLASS_HOLD) instanceof java.util.function.Consumer<?> hold) {
				((java.util.function.Consumer<Boolean>)hold).accept(down);
			}
		} else if (armed >= 0) {
			ReadyMove.drive(armed, down);
		}
	}

	/**
	 * A tap of ]: whatever was picked last on the wheel (nothing at first), on the ground or in the air; with an expression being
	 * built, lets it go. (Andy, 2026-12-10: "a tap should always get you the last action") A power move picked on the Powers
	 * ring is used, as a tap of its key ({@link ReadyMove#tap}); a slot that opens a menu repeats what was picked inside it
	 * this session ({@link WheelRepeat}), and opens the menu only until something has been. With nothing readied ({@link #NONE})
	 * it does nothing ({@code quiet}: not even say so, for the Wheel pick key, which sprints then).
	 */
	static void tap(Player player, boolean quiet) {
		if (ExpressionBuild.building()) {
			ExpressionBuild.letGo();
			return;
		}
		if (lone(player) == DOWNED) {
			// (downed: a tap does the last pick again only if it's one of the Downed ring's)
			if (downedSlot(last()) && usable(player, last())) {
				use(player, last());
			}
			return;
		}
		if (meditating(player)) {
			// (2026-12-17: sat in meditation, its one pose; a tap of a Meditate pick ends it, as Sneak or the Meditate key do)
			if (last() == MEDITATE) {
				use(player, MEDITATE);
			}
			return;
		}
		if (last() == NONE) {
			// (Andy, 2026-12-17) nothing on ] till something is picked; the Wheel pick key sprints instead, so it says nothing
			if (!quiet) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.wheel_pick.none"));
			}
			return;
		}
		if (keySlot(last())) {
			ReadyMove.tap(last() - KEY_BASE);
			return;
		}
		Runnable inner = last() >= 0 && last() < IDS.length ? WheelRepeat.of(IDS[last()]) : null;
		if (inner != null) {
			inner.run();
			return;
		}
		if (last() == EXPRESSIONS) {
			// (the expression picked last, built again: the next tap lets it go)
			ExpressionBuild.start(player, ExpressionWheelScreen.last(), false);
			return;
		}
		if (last() == SCOUTER) {
			ZFighterScouterModesClient.toggleLast(player);
			return;
		}
		use(player, last());
	}

	/** Whether the wheel's slot {@code id} is there for {@code player} now, for the skill bar ({@link BarKeysClient}). */
	static boolean barUsable(Player player, String id) {
		int slot = java.util.Arrays.asList(IDS).indexOf(id);
		return slot >= 0 && usable(player, slot);
	}

	/**
	 * The wheel's slot {@code id} from the skill bar ({@link BarKeysClient}): done as a pick on the wheel does it, but a menu
	 * it opens is the bar's, so what's picked in it is made at once and not readied for ].
	 */
	static void bar(Player player, String id) {
		int slot = java.util.Arrays.asList(IDS).indexOf(id);
		if (slot >= 0 && usable(player, slot)) {
			make(player, slot);
		}
	}

	private static void use(Player player, int slot) {
		if (MENUS.contains(slot)) {
			// (Andy, 2026-12-17) the ] wheel opens this menu: what's picked in it is readied, not made ({@link WheelRepeat#arm})
			WheelRepeat.opening(IDS[slot]);
		}
		make(player, slot);
	}

	@SuppressWarnings("unchecked")
	private static void make(Player player, int slot) {
		String tile = heritageOf(slot);
		if (tile != null) {
			// (a tap of ] after the blood changed: only a tile the player still has)
			if (heritageTiles().contains(slot) && FabricLoader.getInstance().getObjectShare().get(HW_USE) instanceof java.util.function.Consumer<?> use) {
				((java.util.function.Consumer<String>)use).accept(tile);
			}
			return;
		}
		Draught draught = draughtOf(slot);
		if (draught != null) {
			// drink it now: the server takes a flask's sip first, else the best bottle (QuickDraughts.drink)
			if (QuickDraughts.hunter(player) && QuickDraughts.crafted(player, draught) && left(player, draught) > 0
				&& ClientPlayNetworking.canSend(QuickDraughts.Drink.TYPE)) {
				ClientPlayNetworking.send(new QuickDraughts.Drink(draught.id));
			} else {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.quick_draught.none", slotNameOf(draught)));
			}
			return;
		}
		switch (slot) {
			// (Andy, 2026-12-07) combat mode on and off, off Tab
			case COMBAT -> com.jaymospowers.client.fight.FightModeClient.toggle();
			case GRIP -> ClientPlayNetworking.send(new com.jaymospowers.fight.Wield.Switch());
			case RELOAD -> com.jaymospowers.client.armory.GunKeys.reloadFromWheel();
			// (Dege) hold your cuts shut, or let go: you bleed half as much while you hold them
			case HOLD_WOUND -> ClientPlayNetworking.send(new com.jaymospowers.core.wounds.WoundHold.Toggle());
			// (Andy's survival picks, 2026-12-21) a dirty rag torn from your clothes
			case TEAR_RAG -> ClientPlayNetworking.send(new com.jaymospowers.core.wounds.TearRag.Tear());
			case LAST_SHOT -> ClientPlayNetworking.send(new com.jaymospowers.gear.LastShot.Fire());
			// (Andy, 2026-12-08) pull what's stuck in you out: then hold use to draw it, tap to snap an arrow (PullOutClient)
			case PULL_OUT -> PullOutClient.arm();
			// (Andy's pick D7) the gentle or the ruthless stranger's move
			case STRANGER_GIFT -> {
				if (com.jaymospowers.core.StrangerGift.has(player)) {
					ClientPlayNetworking.send(new com.jaymospowers.core.StrangerGift.Use());
				}
			}
			// the spirit's stance (Kingdoms' SpiritKey tells the server; its sneak and hold of L goes round them too)
			case SPIRIT_COMMAND, SPIRIT_GUARD, SPIRIT_READY, SPIRIT_WORK -> com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "stance",
				new Class<?>[] {int.class}, null, stanceOf(slot));
			// the Reaper's ring of grave-mist where you look (Kingdoms' SpiritKey tells the server)
			case REAPER_GROUND -> com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "ground", new Class<?>[0], null);
			// Thessaly's alarm thread where you look (Kingdoms' SpiritKey tells the server)
			case THESSALY_THREAD -> com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "thread", new Class<?>[0], null);
			// what the Reaper has taken from the dead, done as from the skill bar
			case REAPER_RUSH, REAPER_THROW, REAPER_SHADE, REAPER_HANDS, REAPER_RISEN, REAPER_GIANT, REAPER_HOUR ->
				com.jaymospowers.compat.KingdomsCompat.call("client.spirits.SpiritKey", "bar", new Class<?>[] {String.class}, null, IDS[slot]);
			// (Andy, 2026-12-07: "remove the class ability button and put it on the wheel") a tap of J
			case CLASS_ABILITY -> {
				if (hasClass(player) && FabricLoader.getInstance().getObjectShare().get(CLASS_USE) instanceof Runnable press) {
					press.run();
				}
			}
			// (Andy, 2026-12-07: "same with the vision") the grey screen on or off, as the Character page's button does
			case EXEC_VIEW -> player.sendOverlayMessage(Component.translatable("message.jaymospowers.view.exec_camera."
				+ (com.jaymospowers.client.finisher.ExecutionCamera.toggle() ? "on" : "off")));
			case DARKVISION -> {
				if (darkvision(player) && FabricLoader.getInstance().getObjectShare().get(DARKVISION_FLIP) instanceof Runnable flip) {
					flip.run();
				}
			}
			case WORLD_BREAK, WORLD_MAKE -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
				new com.jaymospowers.power.zfighter.incursion.WorldPower.Use(slot == WORLD_MAKE));
			case HERITAGE -> {
				if (heritage(player) != null && FabricLoader.getInstance().getObjectShare().get(HERITAGE_CAST) instanceof Runnable cast) {
					cast.run();
				}
			}
			case LIE_DOWN -> {
				if (FabricLoader.getInstance().getObjectShare().get(LIE_DOWN_USE) instanceof Runnable lie) {
					lie.run();
				}
			}
			case FOLD_ARMS -> {
				if (FabricLoader.getInstance().getObjectShare().get(FOLD_ARMS_USE) instanceof Runnable fold) {
					fold.run();
				}
			}
			case WALL_LEAN -> {
				if (FabricLoader.getInstance().getObjectShare().get(WALL_LEAN_USE) instanceof Runnable lean) {
					lean.run();
				}
			}
			case SLIP_SHACKLE -> {
				if (FabricLoader.getInstance().getObjectShare().get(SLIP_SHACKLE_USE) instanceof Runnable slip) {
					slip.run();
				}
			}
			case WAVE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WAVE));
			case TAUNT -> ClientPlayNetworking.send(new Emotes.Play(Emotes.TAUNT));
			case CLAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CLAP));
			case WHISTLE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WHISTLE));
			case HORSE -> {
				if (horse(player) && FabricLoader.getInstance().getObjectShare().get(HORSE_OPEN) instanceof Runnable open) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(open);
				}
			}
			case DOG -> {
				if (dog(player) && FabricLoader.getInstance().getObjectShare().get(DOG_OPEN) instanceof Runnable open) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(open);
				}
			}
			case MAGIC -> {
				if (magic(player) && FabricLoader.getInstance().getObjectShare().get(MAGIC_OPEN) instanceof Runnable open) {
					// (the server sends the screen back; on the next tick, this screen is still closing)
					Minecraft.getInstance().schedule(open);
				}
			}
			// (the Within) the server checks the lesson and seats you if needed, or checks that you are inside
			case GO_WITHIN -> ClientPlayNetworking.send(new com.jaymospowers.core.within.Within.Ask(com.jaymospowers.core.within.Within.GO));
			case COME_BACK -> ClientPlayNetworking.send(new com.jaymospowers.core.within.Within.Ask(com.jaymospowers.core.within.Within.OUT));
			case STAND_UP -> ClientPlayNetworking.send(new com.jaymospowers.core.within.Within.Ask(com.jaymospowers.core.within.Within.STAND));
			case SIT_POSE -> ClientPlayNetworking.send(new Sitting.Key());
			// (2026-12-17) as a press of the Meditate key: starts meditating (or shadowboxing), or ends it
			case MEDITATE -> ClientPlayNetworking.send(new com.jaymospowers.core.Meditate.Key(true));
			case SNAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SNAP));
			case SHUSH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SHUSH));
			case CHEER -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CHEER));
			case BOW -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BOW));
			case LAUGH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.LAUGH));
			case BIRD_CALL -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BIRD_CALL));
			case STOMP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.STOMP));
			case KNOCK -> ClientPlayNetworking.send(new Emotes.Play(Emotes.KNOCK));
			case TIE_HAIR -> ClientPlayNetworking.send(new Emotes.Play(Emotes.hairTied(player) ? Emotes.UNTIE_HAIR : Emotes.TIE_HAIR));
			// (the mask key's own ask: the server lowers or raises whichever hood is worn)
			case HOOD -> com.jaymospowers.client.costume.CostumeClient.toggleMask();
			// (on the next tick: this screen is still closing)
			case EXPRESSIONS -> Minecraft.getInstance().schedule(ExpressionWheelScreen::open);
			case BOXING_STYLE -> Minecraft.getInstance().schedule(BoxingStyleScreen::open);
			case RIG_MENU -> menu(slot, com.jaymospowers.client.rig.RigMenuScreen::openFromWheel);
			case TOOLBELT -> menu(slot, com.jaymospowers.client.armory.ToolbeltScreen::openBelt);
			case ARSENAL_STANCES -> menu(slot, com.jaymospowers.client.armory.ToolbeltScreen::openStances);
			case TIDE_FORMS -> menu(slot, com.jaymospowers.client.armory.ToolbeltScreen::openForms);
			case SOUL_MENU -> {
				// (the server sends the menu back: WheelMenu's claim waits for it)
				WheelMenu.opening(IDS[slot]);
				com.jaymospowers.client.power.darktide.DarktideSoulScreen.request();
			}
			case ARSENAL_TRAVEL -> menu(slot, com.jaymospowers.client.power.arsenal.ArsenalTravelScreen::openFromWheel);
			case ARSENAL_WING -> menu(slot, com.jaymospowers.client.power.arsenal.ArsenalWingScreen::openFromWheel);
			case GRAVITY_ROCKS -> menu(slot, com.jaymospowers.client.power.gravity.GravityRocksScreen::openFromWheel);
			case WEB_MOVES -> menu(slot, com.jaymospowers.client.power.web.WebWheelScreen::openFromWheel);
			case SYMBIOTE -> menu(slot, com.jaymospowers.client.power.web.WebSymbioteScreen::openFromWheel);
			case ZFIGHTER_FORMS -> menu(slot, com.jaymospowers.client.power.zfighter.ZFighterFormMenu::openFromWheel);
			case ZFIGHTER_TECHNIQUES -> menu(slot, com.jaymospowers.client.power.zfighter.ZFighterWheelScreen::openFromWheel);
			case SCOUTER -> {
				if (ZFighterScouter.wearing(player)) {
					Minecraft.getInstance().schedule(ScouterModeWheelScreen::open);
				}
			}
			case NANITES -> {
				if ((com.jaymospowers.power.nanite.form.NanoAttachments.get(player).absorbed()
					|| com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) != com.jaymospowers.power.nanite.chamber.NaniteChamber.NONE)
					&& player instanceof net.minecraft.client.player.LocalPlayer local) {
					// (its hint names ], which opened it: the wheel's own key may be unbound)
					Minecraft.getInstance().schedule(() -> com.jaymospowers.client.power.nanite.PowerWheel.open(Minecraft.getInstance(), local,
						MeditateClient.sitKey()));
				}
			}
			case ARSENAL_PLACES -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player)) {
					Minecraft.getInstance().schedule(ArsenalPlacesScreen::open);
				}
			}
			case ARSENAL_MARK -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player)
					&& ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
					ClientPlayNetworking.send(new ArsenalTravel.Action(ArsenalTravel.MARK));
				}
			}
			case ARSENAL_SURFACE -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalSurface.unlocked(player)
					&& ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
					ClientPlayNetworking.send(new ArsenalTravel.Action(ArsenalTravel.SURFACE));
				}
			}
			default -> ClientPlayNetworking.send(new Sitting.Key());
		}
	}

	/**
	 * Opens a power's own wheel (or the toolbelt) from this one, on the next tick (this screen is still closing). It is told
	 * the ] wheel opened it ({@link WheelMenu}), so it waits for a click and a right click comes back here.
	 */
	private static void menu(int slot, Runnable open) {
		Minecraft.getInstance().schedule(() -> {
			WheelMenu.opening(IDS[slot]);
			open.run();
			// (nothing opened, say the power's gone: Tab's own toolbelt mustn't take the claim)
			WheelMenu.claim();
		});
	}

	private static int last() {
		if (last == -1) {
			// (Andy, 2026-12-17) nothing until something is picked: the Wheel pick key (Left Control) sprints till then
			last = NONE;
			try {
				java.nio.file.Path file = file();
				if (java.nio.file.Files.exists(file)) {
					String text = java.nio.file.Files.readString(file).trim();
					int read = text.equals("none") ? NONE : Integer.parseInt(text);
					if (read >= 0 && read < IDS.length && read != TAKEDOWNS_GONE || draughtOf(read) != null || read >= KEY_BASE && read < KEY_BASE + KEY_SLOTS.length
						|| read >= HERITAGE_BASE && read < HERITAGE_BASE + HERITAGE_MAX) {
						last = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: nothing)
			}
		}
		return last;
	}

	private static void save() {
		if (last == NONE) {
			try {
				java.nio.file.Files.createDirectories(file().getParent());
				java.nio.file.Files.writeString(file(), "none");
			} catch (Exception e) {
				// (not kept past this session)
			}
		} else {
			write(file(), last);
		}
	}

	private static int lastMenu() {
		if (lastMenu < -1) {
			lastMenu = -1;
			try {
				java.nio.file.Path file = menuFile();
				if (java.nio.file.Files.exists(file)) {
					int read = Integer.parseInt(java.nio.file.Files.readString(file).trim());
					if (MENUS.contains(read)) {
						lastMenu = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: no menu)
			}
		}
		return lastMenu;
	}

	private static void setLastMenu(int slot) {
		if (slot != lastMenu()) {
			lastMenu = slot;
			write(menuFile(), slot);
		}
	}

	private static int lastView() {
		if (lastView < -1) {
			lastView = MAIN;
			try {
				java.nio.file.Path file = viewFile();
				if (java.nio.file.Files.exists(file)) {
					int read = Integer.parseInt(java.nio.file.Files.readString(file).trim());
					if (read >= MAIN && read < SECTION_IDS.length) {
						lastView = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: the first ring)
			}
		}
		return lastView;
	}

	private static void write(java.nio.file.Path file, int value) {
		try {
			java.nio.file.Files.createDirectories(file.getParent());
			java.nio.file.Files.writeString(file, Integer.toString(value));
		} catch (Exception e) {
			// (not kept past this session)
		}
	}

	private static java.nio.file.Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel.txt");
	}

	private static java.nio.file.Path menuFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel_menu.txt");
	}

	private static java.nio.file.Path viewFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel_tab.txt");
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		if (picked >= 0 && Util.getMillis() - pickedAt >= PICK_MS) {
			finish();
			return;
		}
		if (view == MAIN) {
			renderMain(graphics, player, mouseX, mouseY);
			return;
		}
		List<Integer> slots = slots(player, view);
		if (slots.isEmpty()) {
			// (what was in this ring can't be used any more)
			enter(MAIN);
			renderMain(graphics, player, mouseX, mouseY);
			return;
		}
		renderRing(graphics, player, slots, mouseX, mouseY);
	}

	/** Text on the wheel itself: light on the dark wheels; on the light grey one, vanilla's label grey (or a darkened accent). */
	private static int ink(int color) {
		return UiStyle.LIGHT ? color == UiStyle.TEXT ? 0xFF404040 : UiStyle.mix(color, 0xFF000000, 0.45F) : color;
	}

	/** The wheel's disc, springing open: a soft shadow under it, the fill, and on the vanilla look a bevelled edge. */
	private void disc(GuiGraphicsExtractor graphics, int cx, int cy, int radius, float open) {
		int r = Math.round(radius * (0.86F + 0.14F * UiStyle.spring(open)));
		UiStyle.shadowDisc(graphics, cx, cy, r, open);
		if (UiStyle.GREY) {
			// (on the dark UI, the window's charcoal inside vanilla's black rim)
			UiStyle.disc(graphics, cx, cy, r + 1, UiStyle.fade(UiStyle.NIGHT ? 0xFF000000 : 0xFF373737, open));
			UiStyle.disc(graphics, cx, cy, r, UiStyle.fade(UiStyle.NIGHT ? 0xE82C2C2C : 0xE8C6C6C6, open));
		} else {
			UiStyle.disc(graphics, cx, cy, r, UiStyle.fade(UiStyle.WHEEL_DISC, open));
		}
	}

	/** The pointer's drawn angle eased toward {@code target} (radians), along the short way round: it's pulled onto the pick. */
	private double magnet(double target, double mouse) {
		double want = Double.isNaN(target) ? mouse : target + Math.IEEEremainder(mouse - target, Math.PI * 2.0) * 0.25;
		if (Double.isNaN(pointer)) {
			pointer = want;
		} else {
			pointer += Math.IEEEremainder(want - pointer, Math.PI * 2.0) * 0.35;
		}
		return pointer;
	}

	private void select(LocalPlayer player, int now, int index) {
		if (now != selected) {
			selected = now;
			selectedAt = Util.getMillis();
			if (now >= 0) {
				player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
					0.12F, 1.0F + index * 0.03F, false);
			}
		}
	}

	/** The first ring: the slices, a slice lit and lifted while pointed at. */
	private void renderMain(GuiGraphicsExtractor graphics, LocalPlayer player, int mouseX, int mouseY) {
		List<Integer> sections = sections(player);
		int n = sections.size();
		double slice = Math.PI * 2.0 / n;
		int cx = width / 2, cy = height / 2, dx = mouseX - cx, dy = mouseY - cy;
		double dist = Math.sqrt(dx * dx + dy * dy), angle = Math.atan2(dy, dx);
		centre = dist < DEAD_ZONE;
		int index = -1;
		if (picked < 0 && dist >= DEAD_ZONE) {
			index = Math.floorMod((int)Math.round((angle + Math.PI / 2.0) / slice), n);
		}
		select(player, index < 0 ? -1 : sections.get(index), Math.max(0, index));

		float open = UiStyle.progress(openedAt, 0L, OPEN_MS);
		int r = Math.round(MAIN_RADIUS * (0.86F + 0.14F * UiStyle.spring(open)));
		disc(graphics, cx, cy, MAIN_RADIUS, open);
		// each slice's light eases in and out
		for (int i = 0; i < n; i++) {
			int s = sections.get(i);
			lit[s] += ((s == selected ? 1.0F : 0.0F) - lit[s]) * 0.3F;
			if (lit[s] > 0.02F) {
				int fill = UiStyle.lit() ? UiStyle.fade(ACCENT[s], 0.32F * lit[s]) : UiStyle.fade(0xFFFFFFFF, (UiStyle.NIGHT ? 0.2F : 0.45F) * lit[s]);
				wedge(graphics, cx, cy, DEAD_ZONE, r, -Math.PI / 2.0 + i * slice, slice, fill);
				if (UiStyle.lit()) {
					// a gradient rim along the lit slice's edge
					arc(graphics, cx, cy, r - 1, -Math.PI / 2.0 + i * slice, slice, UiStyle.fade(ACCENT[s], lit[s]));
					arc(graphics, cx, cy, r - 2, -Math.PI / 2.0 + i * slice, slice, UiStyle.fade(ACCENT[s], 0.45F * lit[s]));
				}
			}
		}
		// the dividers, down the middle like Andy's sketch
		if (n > 1) {
			int line = UiStyle.LIGHT ? UiStyle.fade(0xFF555555, open) : UiStyle.fade(0x70FFFFFF, open);
			for (int i = 0; i < n; i++) {
				double t = -Math.PI / 2.0 + (i + 0.5) * slice;
				for (int d = DEAD_ZONE + 2; d < r - 2; d += 2) {
					int x = cx + (int)Math.round(Math.cos(t) * d), y = cy + (int)Math.round(Math.sin(t) * d);
					graphics.fill(x, y, x + 1, y + 1, line);
				}
			}
		}
		ring(graphics, cx, cy, DEAD_ZONE, UiStyle.LIGHT ? 0x80555555 : 0x30FFFFFF);
		if (selected >= 0) {
			double target = -Math.PI / 2.0 + index * slice;
			UiStyle.wheelPointer(graphics, cx, cy, r - 8, TILE, magnet(target, angle), UiStyle.lit() ? ACCENT[selected] : POINTER);
		}
		// each slice's name, lifted outward while lit
		for (int i = 0; i < n; i++) {
			int s = sections.get(i);
			float pop = UiStyle.spring(UiStyle.progress(openedAt, i * STAGGER_MS * 2, OPEN_MS));
			double t = -Math.PI / 2.0 + i * slice;
			double d = r * 0.55 + 3.0 * lit[s];
			int lx = cx + (int)Math.round(Math.cos(t) * d), ly = cy + (int)Math.round(Math.sin(t) * d);
			graphics.pose().pushMatrix();
			graphics.pose().translate(lx, ly);
			graphics.pose().scale(Math.max(0.01F, pop * (1.0F + 0.1F * lit[s])));
			Component name = Component.translatable("screen.jaymospowers.action_wheel.section." + SECTION_IDS[s]);
			int color = ink(UiStyle.lit() ? UiStyle.mix(ACCENT[s], 0xFFFFFFFF, 0.3F * lit[s]) : ACCENT[s]);
			graphics.text(font, name, -font.width(name) / 2, -4, color, !UiStyle.LIGHT);
			graphics.pose().popMatrix();
		}
		int outer = r + 6;
		tabSign(graphics, player, cx, cy - outer - 16, open);
		Component name = selected < 0 ? Component.translatable("screen.jaymospowers.action_wheel.main")
			: Component.translatable("screen.jaymospowers.action_wheel.section." + SECTION_IDS[selected]);
		Component text = selected < 0
			? Component.translatable("screen.jaymospowers.action_wheel.main.hint" + (powerSlots(player).isEmpty() ? "" : "_powers")
				+ (usable(player, MAGIC) ? "_magic" : "")).copy().append(" ").append(readiedNow(player))
			: Component.translatable("screen.jaymospowers.action_wheel.section." + SECTION_IDS[selected] + ".desc");
		if (centreSign(graphics, player, cx, cy)) {
			name = Component.translatable("screen.jaymospowers.action_wheel.clear");
			text = clearText(player);
		}
		info(graphics, cx, cy + outer + 4, name, text, selected < 0 ? UiStyle.GOLD : ACCENT[selected]);
	}

	/** What's on ] and the Wheel pick key now, for the info box: "On ] and Left Control: Wave." or that nothing is. */
	private Component readiedNow(LocalPlayer player) {
		Component name = readiedName(player);
		return name == null ? Component.translatable("screen.jaymospowers.action_wheel.readied.none", MeditateClient.pickKey().getTranslatedKeyMessage())
			: Component.translatable("screen.jaymospowers.action_wheel.readied", MeditateClient.sitKey().getTranslatedKeyMessage(),
				MeditateClient.pickKey().getTranslatedKeyMessage(), name);
	}

	/** The name of what's on ] and the Wheel pick key now (a menu's own pick, if one was made in it), or null for nothing. */
	private @Nullable Component readiedName(LocalPlayer player) {
		int slot = last();
		if (slot == NONE) {
			return null;
		}
		Component inner = slot >= 0 && slot < IDS.length ? WheelRepeat.nameOf(IDS[slot]) : null;
		return inner != null ? inner : slotName(player, slot);
	}

	/** The info box's words with the pointer in the middle: letting go or a click there clears what's readied. */
	private Component clearText(LocalPlayer player) {
		Component name = readiedName(player);
		KeyMapping pick = MeditateClient.pickKey();
		return name == null ? Component.translatable("screen.jaymospowers.action_wheel.clear.none", pick.getTranslatedKeyMessage())
			: Component.translatable("screen.jaymospowers.action_wheel.clear.desc", name, MeditateClient.sitKey().getTranslatedKeyMessage(),
				pick.getTranslatedKeyMessage());
	}

	/** With the pointer in the middle (and nothing being picked), "Clear" there: true, and the info box says what it does. */
	private boolean centreSign(GuiGraphicsExtractor graphics, LocalPlayer player, int cx, int cy) {
		if (!centre || picked >= 0 || done) {
			return false;
		}
		Component clear = Component.translatable("screen.jaymospowers.action_wheel.clear.short");
		UiStyle.lineCentred(graphics, font, clear, cx, cy - 4, 2 * DEAD_ZONE - 4, ink(last() == NONE ? UiStyle.DIM : 0xFFE07060));
		return true;
	}

	/** A ring of a slice's slots or the Powers ring, springing open tile by tile. */
	private void renderRing(GuiGraphicsExtractor graphics, LocalPlayer player, List<Integer> slots, int mouseX, int mouseY) {
		int n = slots.size();
		int accent = ACCENT[view];
		int radius = n > FEW ? RADIUS : SMALL_RADIUS;
		double slice = Math.PI * 2.0 / n;
		int cx = width / 2, cy = height / 2, dx = mouseX - cx, dy = mouseY - cy;
		double angle = Math.atan2(dy, dx);
		centre = dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE;
		int index = -1;
		if (picked < 0 && !centre && !overHeader(mouseX, mouseY, cy - radius - TILE / 2 - 20)) {
			index = Math.floorMod((int)Math.round((angle + Math.PI / 2.0) / slice), n);
		}
		if (picked < 0) {
			select(player, index < 0 ? -1 : slots.get(index), Math.max(0, index));
		}
		long now = Util.getMillis();
		float open = UiStyle.progress(openedAt, 0L, OPEN_MS);
		int outer = radius + TILE / 2 + 6;
		disc(graphics, cx, cy, outer, open);
		ring(graphics, cx, cy, UiStyle.wheelInner(radius, TILE), UiStyle.LIGHT ? 0x80555555 : 0x30FFFFFF);
		int at = picked >= 0 ? slots.indexOf(picked) : slots.indexOf(selected);
		if (at >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, radius, TILE, magnet(-Math.PI / 2.0 + at * slice, angle), UiStyle.lit() ? accent : POINTER);
		}
		int marked = view == POWERS && ReadyMove.readied() >= 0 ? KEY_BASE + ReadyMove.readied() : last();
		for (int i = 0; i < n; i++) {
			int slot = slots.get(i);
			float t = UiStyle.progress(openedAt, i * STAGGER_MS, OPEN_MS);
			float pop = UiStyle.spring(t);
			boolean over = slot == selected || slot == picked;
			float lift = over ? UiStyle.spring(UiStyle.progress(slot == picked ? pickedAt : selectedAt, 0L, 140L)) : 0.0F;
			double a = -Math.PI / 2.0 + i * slice;
			double d = radius * (0.55F + 0.45F * UiStyle.easeOut(t)) + 3.0 * lift;
			int tx = cx + (int)Math.round(Math.cos(a) * d), ty = cy + (int)Math.round(Math.sin(a) * d);
			float scale = pop * (1.0F + 0.12F * lift);
			boolean hitstop = slot == picked && now - pickedAt < HITSTOP_MS;
			if (hitstop) {
				scale = 1.22F;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(tx, ty);
			graphics.pose().scale(Math.max(0.01F, scale));
			int x = -TILE / 2, y = -TILE / 2;
			if (over) {
				UiStyle.shadow(graphics, x, y, TILE, TILE, 0.9F);
				UiStyle.glow(graphics, x, y, TILE, TILE, accent, lift);
			}
			if (UiStyle.GREY) {
				graphics.fill(x, y, x + TILE, y + TILE, UiStyle.NIGHT ? over ? 0xFF505050 : 0xFF3C3C3C : over ? 0xFFA0A0A0 : 0xFF8B8B8B);
			} else {
				graphics.fill(x, y, x + TILE, y + TILE, 0xA0000000);
				graphics.fill(x, y, x + TILE, y + TILE, over ? 0x50FFFFFF : i % 2 == 0 ? 0x30FFFFFF : 0x18FFFFFF);
			}
			Draught brew = draughtOf(slot);
			boolean harmful = brew != null && harms(player, brew);
			if (harmful) {
				// past the harm line, for one who carries a toxin gauge
				graphics.fill(x, y, x + TILE, y + TILE, UiStyle.fade(HARM_RED, 0.35F));
			}
			UiStyle.innerShadow(graphics, x, y, TILE, TILE);
			int rim = harmful ? HARM_RED : accent;
			UiStyle.gradientRim(graphics, x, y, TILE, TILE, over ? rim : slot == marked ? UiStyle.fade(rim, 0.65F) : harmful ? UiStyle.fade(HARM_RED, 0.7F) : 0x70FFFFFF, over);
			graphics.item(stack(player, slot), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (brew != null) {
				int count = left(player, brew);
				if (count <= 0) {
					// none left: greyed, to be refilled
					graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xA0202020);
				} else {
					String c = Integer.toString(count);
					graphics.text(font, c, x + TILE - 2 - font.width(c), y + TILE - 9, 0xFFFFFFFF, true);
				}
			}
			String tile = heritageOf(slot);
			float[] wait = tile == null ? null : heritageWait(tile);
			if (wait != null && wait[0] > 0.0F) {
				// (Andy's pick) still waiting: dimmed from the top by the share left, and the seconds in the corner
				int dim = Math.round((TILE - 2) * Math.max(0.0F, Math.min(1.0F, wait[1])));
				graphics.fill(x + 1, y + 1, x + TILE - 1, y + 1 + dim, 0xA0202020);
				String sec = wait[0] >= 60.0F ? ((int)wait[0] + 59) / 60 + "m" : Integer.toString((int)wait[0]);
				graphics.text(font, sec, x + TILE - 2 - font.width(sec), y + TILE - 9, 0xFFFFFFFF, true);
			}
			if (keySlot(slot)) {
				// the key it stands for, in the corner
				KeyMapping mapping = ReadyMove.mapping(slot - KEY_BASE);
				String k = mapping == null ? (slot - KEY_BASE >= ReadyMove.AVATAR ? "" : "?") : UiStyle.cut(font, mapping.getTranslatedKeyMessage().getString(), TILE - 4);
				graphics.text(font, k, x + TILE - 2 - font.width(k), y + TILE - 9, 0xFFFFFFFF, true);
			}
			if (slot == marked) {
				// a lit strip under what a tap of ] does (or, on the Powers ring, what's readied)
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, accent);
			}
			if (hitstop) {
				graphics.fill(x, y, x + TILE, y + TILE, 0x90FFFFFF);
			}
			graphics.pose().popMatrix();
			if (slot == picked && !hitstop) {
				UiStyle.ripple(graphics, tx, ty, TILE + 6, (now - pickedAt - HITSTOP_MS) / (float)(PICK_MS - HITSTOP_MS), UiStyle.lit() ? accent : 0xFFFFFFFF);
			}
		}
		// the ring's name above it and the way back beside it, on one line: a screen 270 high has room for no more over the ring
		Component head = Component.translatable("screen.jaymospowers.action_wheel.section." + SECTION_IDS[view]);
		Component back = Component.translatable(view == MEDITATION || view == DOWNED ? "screen.jaymospowers.action_wheel.meditation.close"
			: view != POWERS || usable(player, MAGIC) ? "screen.jaymospowers.action_wheel.back" : "screen.jaymospowers.action_wheel.back_powers");
		int hy = cy - outer - 12;
		tabSign(graphics, player, cx, hy - 17, open);
		int headW = font.width(head) + 10 + font.width(back), hx = cx - headW / 2;
		// (over the world, not the wheel: a plate, and light with a shadow, on either look)
		HudStyle.plate(graphics, hx - 4, hy - 2, headW + 8, 11, HudStyle.alpha(HudStyle.PLATE_SOFT, open), 0);
		graphics.text(font, head, hx, hy, accent, true);
		graphics.text(font, back, hx + headW - font.width(back), hy, UiStyle.DIM, true);

		int shown = picked >= 0 ? picked : selected;
		if (shown >= 0) {
			UiStyle.lineCentred(graphics, font, slotName(player, shown), cx, cy - 4, 2 * DEAD_ZONE + 20, ink(UiStyle.TEXT));
		}
		Component name = shown < 0 ? head : slotName(player, shown);
		Component text = shown < 0 ? Component.translatable(view == POWERS ? "screen.jaymospowers.action_wheel.powers.hint" : "screen.jaymospowers.action_wheel.hint",
				MeditateClient.pickKey().getTranslatedKeyMessage()).copy().append(" ").append(readiedNow(player))
			: slotText(player, shown);
		if (shown < 0 && centreSign(graphics, player, cx, cy)) {
			name = Component.translatable("screen.jaymospowers.action_wheel.clear");
			text = clearText(player);
		}
		Draught shownBrew = shown >= 0 ? draughtOf(shown) : null;
		info(graphics, cx, cy + outer + 4, name, text, shownBrew != null && harms(player, shownBrew) ? HARM_RED : accent);
	}

	private boolean overHeader(int mouseX, int mouseY, int top) {
		return mouseY >= top - 2 && mouseY <= top + 20 && Math.abs(mouseX - width / 2) < 80;
	}

	/**
	 * Where Tab goes from the ring on show, for the sign atop the wheel ({@link #swapPowers}): the Powers ring, then the Magic
	 * ring; null when it goes nowhere new (back to the first ring from Powers, or nothing behind it, or sat in meditation).
	 */
	private @Nullable Component tabNext(LocalPlayer player) {
		if (lone(player) >= 0) {
			return null;
		}
		boolean magic = usable(player, MAGIC);
		if (view == POWERS) {
			return magic ? Component.translatable("screen.jaymospowers.action_wheel.tab_sign.magic") : null;
		}
		boolean powers = !powerSlots(player).isEmpty();
		return powers && magic ? Component.translatable("screen.jaymospowers.action_wheel.tab_sign.powers_magic")
			: powers ? Component.translatable("screen.jaymospowers.action_wheel.tab_sign.powers")
			: magic ? Component.translatable("screen.jaymospowers.action_wheel.tab_sign.magic") : null;
	}

	/**
	 * (Andy, 2026-12-15: magic stays "behind the tab menu, but there should be a signifier atop the wheel saying press tab")
	 * The sign atop the wheel: "Press", a Tab key cap, and where Tab goes ({@link #tabNext}), centred on {@code cx}, its key
	 * cap's top at {@code top}; the cap in the colour of the ring it leads to. Fades in as the wheel springs open.
	 */
	private void tabSign(GuiGraphicsExtractor graphics, LocalPlayer player, int cx, int top, float open) {
		Component next = tabNext(player);
		if (next == null || open <= 0.02F) {
			return;
		}
		Component press = Component.translatable("screen.jaymospowers.action_wheel.tab_sign.press");
		Component key = Component.translatable("screen.jaymospowers.action_wheel.tab_sign.key");
		int pw = font.width(press), kw = font.width(key) + 8, nw = font.width(next), gap = 4;
		int x = cx - (pw + gap + kw + gap + nw) / 2;
		int textY = top + 3;
		// (over the world, not the wheel: light, with a shadow, on either look, like a ring's name)
		graphics.text(font, press, x, textY, UiStyle.fade(UiStyle.DIM, open), true);
		int kx = x + pw + gap;
		int rim = UiStyle.fade(view == POWERS || powerSlots(player).isEmpty() ? MAGIC_ACCENT : ACCENT[POWERS], open);
		// the key cap: a rim in the colour of what's behind Tab, a dark face, a lighter top edge
		graphics.fill(kx - 1, top - 1, kx + kw + 1, top + 13, rim);
		graphics.fill(kx, top, kx + kw, top + 12, UiStyle.fade(0xE0202024, open));
		graphics.fill(kx, top, kx + kw, top + 1, UiStyle.fade(0x40FFFFFF, open));
		graphics.text(font, key, kx + 4, textY, UiStyle.fade(0xFFFFFFFF, open), true);
		graphics.text(font, next, kx + kw + gap, textY, UiStyle.fade(UiStyle.mix(rim | 0xFF000000, 0xFFFFFFFF, 0.35F), open), true);
	}

	/** The box under the wheel: the name (uncovered left to right) and all of what it does, as tall as it needs. */
	private void info(GuiGraphicsExtractor graphics, int cx, int top, Component name, Component text, int accent) {
		float t = UiStyle.progress(selectedAt, 0L, REVEAL_MS);
		int lines = font.split(text, INFO_W - 16).size();
		int room = Math.max(1, (height - 8 - top - 20) / UiStyle.LINE);
		int shown = Math.min(lines, room);
		int h = 20 + shown * UiStyle.LINE + 4;
		int ix = cx - INFO_W / 2, iy = Math.min(top, height - 4 - h);
		UiStyle.shadow(graphics, ix, iy, INFO_W, h, 0.8F);
		UiStyle.panel(graphics, ix, iy, INFO_W, h, accent);
		UiStyle.reveal(graphics, font, name, ix + 8, iy + 7, INFO_W - 16, t, accent);
		UiStyle.wrapped(graphics, font, text, ix + 8 + Math.round(4 * (1.0F - UiStyle.easeOut(t))), iy + 19, INFO_W - 16, shown, UiStyle.LINE,
			UiStyle.fade(UiStyle.DIM, 0.3F + 0.7F * UiStyle.easeOut(t)), false);
	}

	/** A thin dotted circle. */
	private static void ring(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
		for (int k = 0; k < 120; k++) {
			double t = k * Math.PI * 2.0 / 120.0;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** An arc of a circle, centred on {@code mid} and {@code span} wide (radians). */
	private static void arc(GuiGraphicsExtractor graphics, int cx, int cy, int radius, double mid, double span, int color) {
		int steps = Math.max(8, (int)(radius * span * 1.5));
		for (int k = 0; k <= steps; k++) {
			double t = mid - span / 2.0 + span * k / steps;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** A slice of a ring (between radii {@code inner} and {@code outer}), centred on {@code mid}, {@code span} wide: row by row. */
	private static void wedge(GuiGraphicsExtractor graphics, int cx, int cy, int inner, int outer, double mid, double span, int color) {
		for (int y = -outer; y <= outer; y++) {
			int start = Integer.MIN_VALUE;
			for (int x = -outer; x <= outer + 1; x++) {
				int d2 = x * x + y * y;
				boolean in = x <= outer && d2 <= outer * outer && d2 >= inner * inner
					&& Math.abs(Math.IEEEremainder(Math.atan2(y, x) - mid, Math.PI * 2.0)) <= span / 2.0;
				if (in && start == Integer.MIN_VALUE) {
					start = x;
				} else if (!in && start != Integer.MIN_VALUE) {
					graphics.fill(cx + start, cy + y, cx + x, cy + y + 1, color);
					start = Integer.MIN_VALUE;
				}
			}
		}
	}

	/** A brew's name, for the "none left" line. */
	private static Component slotNameOf(Draught draught) {
		return draught.item.getName(new ItemStack(draught.item));
	}

	/** The spirit stance a stance slot picks (Kingdoms' SpiritStance: command 0, guard 1, ready 2, work 3). */
	private static int stanceOf(int slot) {
		return slot == SPIRIT_WORK ? 3 : slot - SPIRIT_COMMAND;
	}
}
