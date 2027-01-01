package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.PowersCompat;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.550) Andy: "weapon form skills should move to that system too. makes the moves easier to access with less keys".
 * Each Weapon Form is also a Spell Engine spell ({@code data/jaymoskingdoms/spell/form_<id>.json}), so the forms you know
 * for the weapon in hand sit on the RPG Series' skill bar beside its class skills and fire on its keys (1, 2, 3...; the
 * use key stays the weapon's own right-click, the guard). Spell Engine shows the cooldown on the slot.
 * <ul>
 * <li>The forms come from one more spell source ({@link Forms#barForms}: known, fitting the hand, belt order first).</li>
 * <li>A form weapon with no spell container of its own (a vanilla sword, a spear, a claw) is given one that takes only the
 * {@code #jaymoskingdoms:weapon_forms} spells, so the bar shows ({@code SpellContainerSourceMixin}); one that has its
 * own (a Rogues dagger) takes the forms beside its own skills.</li>
 * <li>Casting runs the form's own code ({@link Forms#cast}) through a custom delivery. A form that can't go (no fallen foe
 * for a masterstroke, too hungry, sealed) delivers nothing, so the bar's cooldown doesn't start.</li>
 * </ul>
 * Without Spell Engine nothing here loads and the stance works with weapons as before.
 * <p>
 * (0.7.625) Andy: "chrono in time flow should get the display, but for fist users across the board the menu can show
 * while you have an empty hand and are locked on." Powers' takedowns ({@code combat/Takedowns}) are bar spells too
 * ({@code jaymoskingdoms:move_<move>}): in Time Flow the takedown and the blink, always; with an empty hand and locked
 * on, the takedown your power has. They go at your lock-on foe, else the one in your sights.
 * <p>
 * (0.7.632) Andy: "please place them on the bar" (a vampire's O and P). A vampire's or dhampir's Blood Dash, Groundpound
 * and Blood Gaze (the eye laser) are bar spells too ({@code jaymoskingdoms:night_<move>}, {@link NightGifts#move}), with
 * anything or nothing in hand. (Night's Blood, patch 1) Every other move a vampire has is there too: the four shapes (bat, colony,
 * mist, the stare) and the claw moves (Rake, Rend, Pounce, the frenzy roar), and their old keys are gone (O, P, sneak and O, the Claw key).
 * (0.7.634) And Feed ({@code night_feed}, {@link com.jaymoskingdoms.night.vampires.BloodGrab#feed}), the bite and
 * the grab off right-click.
 * <p>
 * The Chain Axe ({@link Forms#lockOnly}) has no bar until you lock on, so right click stays its whirl and throw; the
 * bar's dirty check counts the lock too, so its own weapon skill comes and goes with it.
 * <p>
 * A Hunter's cuts and battle trance ({@link HunterCuts}) are bar spells too ({@code jaymoskingdoms:hunt_<name>}), with a
 * sword in hand. The bar, not new keys: they are sword moves like the forms, they want a cooldown shown on the slot, and the
 * Ranger already has its class key (tracking, the senses) and Powers has the F guard and the dodge.
 */
public final class FormSkills {
	private static final String MOD_ID = "spell_engine";
	/** A form's spell is {@code jaymoskingdoms:form_<form id>}. */
	static final String PREFIX = "form_";
	/** The source's name in Spell Engine's list. */
	static final String SOURCE = "jaymoskingdoms_forms";
	/** The custom delivery every form spell names. */
	static final Identifier HANDLER = JaymosKingdoms.id("weapon_form");
	/** (0.7.625) A Powers takedown's spell is {@code jaymoskingdoms:move_<move>}, delivered by this. */
	static final String MOVE_PREFIX = "move_";
	static final Identifier MOVE_HANDLER = JaymosKingdoms.id("power_move");
	/** (0.7.632) A vampire's moves on the bar: {@code jaymoskingdoms:night_<move>}, delivered by this; the moves, by NightGifts' index. */
	static final String NIGHT_PREFIX = "night_";
	static final Identifier NIGHT_HANDLER = JaymosKingdoms.id("night_move");
	static final List<String> NIGHT_MOVES = List.of("dash", "pound", "gaze", "feed", "bat", "colony", "mist", "stare", "rake", "rend", "pounce", "roar", "true_shape", "barrier", "batstep", "flechettes");
	/** (Blood) The moves only a full vampire has (a dhampir has no shapes): the indexes in {@link #NIGHT_MOVES} from this one to {@link #LAST_SHAPE}. */
	static final int FIRST_SHAPE = 4, LAST_SHAPE = 7, FIRST_NEW = 12;
	/** A Sorcerer's earth, water or air spell on the bar: {@code jaymoskingdoms:sorc_<spell>} ({@link com.jaymoskingdoms.SorceryPicks}), delivered by this. */
	static final String SORC_PREFIX = "sorc_";
	static final Identifier SORC_HANDLER = JaymosKingdoms.id("sorcerer_spell");
	/** A Hunter's cut or the battle trance on the bar: {@code jaymoskingdoms:hunt_<name>} ({@link HunterCuts}), delivered by this. */
	/**
	 * (picks page "Rebind and takedowns windows") A key on the bar: Powers' power keys, Takedowns window and stances
	 * ({@link PowersCompat#barKeys}), and the class, second class and heritage keys. They start hidden ({@link BarLoadout#addedOnly});
	 * the client works the key itself while its bar key is held ({@code client.forms.BarKeyDrive}), so the cast does nothing.
	 */
	public static final String KEY_PREFIX = "key_";
	static final Identifier KEY_HANDLER = JaymosKingdoms.id("bar_key");
	/** The bar keys that are Kingdoms' own. */
	public static final String CLASS_KEY = "class", SECOND_CLASS_KEY = "second_class", HERITAGE_KEY = "heritage";
	/** The dark sight's switch, on Jaymo's Powers' ] wheel. */
	static final String DARKVISION_KEY = "wheel_darkvision";

	static final String HUNT_PREFIX = "hunt_";
	static final Identifier HUNT_HANDLER = JaymosKingdoms.id("hunter_cut");
	/** The spell tag of every form spell: what a form weapon's own container takes. */
	public static final String TAG = JaymosKingdoms.MOD_ID + ":weapon_forms";

	private FormSkills() {
	}

	public static void init() {
		if (FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			Hooks.init();
		}
	}

	/** The spell id of {@code formId}. */
	public static String spellId(String formId) {
		return JaymosKingdoms.MOD_ID + ":" + PREFIX + formId;
	}

	/** The form a spell id stands for, or null when it isn't a form's. */
	public static @Nullable String formOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String id = spell.getPath().substring(PREFIX.length());
		return Forms.get(id) == null ? null : id;
	}

	/** (0.7.625) The Powers takedown a spell id stands for, or null. */
	public static @Nullable String moveOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(MOVE_PREFIX)) {
			return null;
		}
		return spell.getPath().substring(MOVE_PREFIX.length());
	}

	/** (0.7.632) Which of a vampire's moves a spell id stands for (NightGifts' index), or -1. */
	public static int nightOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(NIGHT_PREFIX)) {
			return -1;
		}
		return NIGHT_MOVES.indexOf(spell.getPath().substring(NIGHT_PREFIX.length()));
	}

	/** The Sorcerer's spell a spell id stands for, or null. */
	public static @Nullable String sorcOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(SORC_PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(SORC_PREFIX.length());
		// the water, earth and air arts and the element staves' spells (ElementArts) ride the same prefix
		return com.jaymoskingdoms.SorceryPicks.ours(name) || com.jaymoskingdoms.ElementArts.ours(name) ? name : null;
	}

	/** The Hunter's cut a spell id stands for, or null. */
	public static @Nullable String huntOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(HUNT_PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(HUNT_PREFIX.length());
		return HunterCuts.NAMES.contains(name) ? name : null;
	}

	/** The key a bar key's spell works ({@code power_r}, {@code takedowns}, {@code class} and so on), or null if it isn't one. */
	public static @Nullable String keyOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(KEY_PREFIX)) {
			return null;
		}
		return spell.getPath().substring(KEY_PREFIX.length());
	}

	/** A form's or a takedown's spell, a vampire's move, a Sorcerer's spell, a Hunter's cut or a key on the bar. */
	public static boolean ours(@Nullable Identifier spell) {
		return formOf(spell) != null || moveOf(spell) != null || nightOf(spell) >= 0 || sorcOf(spell) != null || huntOf(spell) != null
			|| keyOf(spell) != null;
	}

	/** The form spells on {@code player}'s bar now, (0.7.625) its Powers takedowns first. */
	public static List<String> spells(Player player) {
		List<String> out = new ArrayList<>();
		if (Forms.barOff(player)) {
			// the chain axe out and no lock: no bar at all, so right click stays its whirl and throw
			return out;
		}
		// (0.7.632) a vampire's (or dhampir's) moves, whatever's in hand; the shapes only for a full vampire
		NightGifts.Gift gift = NightGifts.gift(player);
		if (gift != null && gift.blood()) {
			for (int i = 0; i < NIGHT_MOVES.size(); i++) {
				if (gift.kind() == NightGifts.DHAMPIR && (i >= FIRST_SHAPE && i <= LAST_SHAPE || i >= FIRST_NEW)) {
					continue;
				}
				// (the Blood page) a full vampire's bar shows only the gifts slotted
				if (!com.jaymoskingdoms.night.vampires.BloodPage.moveOpen(player, i)) {
					continue;
				}
				out.add(JaymosKingdoms.MOD_ID + ":" + NIGHT_PREFIX + NIGHT_MOVES.get(i));
			}
		}
		String sorc = com.jaymoskingdoms.SorceryPicks.barSpell(player);
		if (sorc != null) {
			out.add(JaymosKingdoms.MOD_ID + ":" + SORC_PREFIX + sorc);
		}
		// the water, earth and air arts a Sorcerer has grown into (ElementArts)
		for (String art : com.jaymoskingdoms.ElementArts.barSpells(player)) {
			out.add(JaymosKingdoms.MOD_ID + ":" + SORC_PREFIX + art);
		}
		for (String name : HunterCuts.bar(player)) {
			out.add(JaymosKingdoms.MOD_ID + ":" + HUNT_PREFIX + name);
		}
		for (String move : PowersCompat.barMoves(player)) {
			out.add(JaymosKingdoms.MOD_ID + ":" + MOVE_PREFIX + move);
		}
		for (String id : Forms.barForms(player)) {
			out.add(spellId(id));
		}
		// the keys that can go on the bar too, hidden till added on the Skill Bar page
		for (String key : barKeys(player)) {
			out.add(JaymosKingdoms.MOD_ID + ":" + KEY_PREFIX + key);
		}
		return out;
	}

	/**
	 * The keys {@code player} could put on the bar: Powers' first, then the class keys and the heritage ability's, then every
	 * ability by itself ({@link com.jaymoskingdoms.player.skills.BarAbilities}).
	 */
	public static List<String> barKeys(Player player) {
		List<String> out = new ArrayList<>(PowersCompat.barKeys(player));
		if (com.jaymoskingdoms.player.skills.Classes.classOf(player) != null) {
			out.add(CLASS_KEY);
		}
		if (com.jaymoskingdoms.player.skills.Classes.second(player) != null) {
			out.add(SECOND_CLASS_KEY);
		}
		if (com.jaymoskingdoms.Heritage.of(player) != null) {
			out.add(HERITAGE_KEY);
			// (Powers' ] wheel has the switch: its client leaves this out for blood that sees no better in the dark)
			out.add(DARKVISION_KEY);
		}
		// what those keys hide, and every other ability, each by itself
		out.addAll(com.jaymoskingdoms.player.skills.BarAbilities.of(player));
		return out;
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, player -> List.of(spells(player), Forms.barOff(player), com.jaymoskingdoms.player.gear.GearDemands.shortNow(player))), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String form = formOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return form != null && caster instanceof ServerPlayer player && Forms.cast(player, form);
			});
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(MOVE_HANDLER, (level, spell, caster, targets, context, position) -> {
				String move = moveOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return move != null && caster instanceof ServerPlayer player && PowersCompat.castMove(player, move);
			});
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(NIGHT_HANDLER, (level, spell, caster, targets, context, position) -> {
				int which = nightOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return which >= 0 && caster instanceof ServerPlayer player && NightGifts.move(player, which);
			});
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(SORC_HANDLER, (level, spell, caster, targets, context, position) -> {
				String name = sorcOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				if (name == null || !(caster instanceof ServerPlayer player) || !(player.level() instanceof net.minecraft.server.level.ServerLevel server)) {
					return false;
				}
				// the water, earth and air arts, and an element staff's own spell (ElementArts)
				if (com.jaymoskingdoms.ElementArts.ours(name)) {
					return com.jaymoskingdoms.ElementArts.barCast(player, server, name);
				}
				return name.equals(com.jaymoskingdoms.SorceryPicks.barSpell(player)) && com.jaymoskingdoms.SorceryPicks.castKey(player, server, name);
			});
			// a key on the bar: the client works the key itself while the bar key is held, so nothing is delivered here (and
			// the bar starts no cooldown)
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(KEY_HANDLER, (level, spell, caster, targets, context, position) -> false);
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HUNT_HANDLER, (level, spell, caster, targets, context, position) -> {
				String name = huntOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return name != null && caster instanceof ServerPlayer player && HunterCuts.bar(player).contains(name) && HunterCuts.cast(player, name);
			});
		}
	}
}
