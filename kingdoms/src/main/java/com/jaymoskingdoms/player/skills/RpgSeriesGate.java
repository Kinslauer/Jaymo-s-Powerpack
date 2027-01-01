package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SpellParts;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.monsters.MonsterWays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.spell_engine.api.spell.container.SpellContainer;
import net.spell_engine.api.spell.event.SpellEvents;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.container.SpellContainerSource;
import org.jspecify.annotations.Nullable;

/**
 * (RPG Series patch 1) Zsolt Molnar's Wizards, Archers and Rogues &amp; Warriors (shipped unchanged with Spell Engine,
 * Powers' packMods) are our classes' skills: only the matching class casts them. Anyone can still swing the weapons
 * (Better Combat) and wear the armour.
 * <ul>
 * <li>Wizards (every school, and the staffs' and wands' own bolts), and our storm spells
 * ({@link com.jaymoskingdoms.storm.StormSpells}): the Mage.</li>
 * <li>Archers (Power Shot, Barrage, Magic Arrow, Entangling Roots, Rain of Arrows, Spirit Wolf): the Archer and the
 * Marksman.</li>
 * <li>Rogues' rogue book (Slice and Dice, Shock Powder, Shadow Step, Vanish, Mutilate, Bear Trap): the Thief; the
 * Survivalist sets the Bear Trap too.</li>
 * <li>Its warrior book (Shout, Charge, Last Stand, Mortal Strike, Throw, Throw Net): the Warlord, the Brute and the Rider;
 * the Survivalist throws the net too.</li>
 * <li>Paladins &amp; Priests: its paladin book the Paladin's, its priest book the Cleric's, the holy wand's and staff's own
 * spells both (the Lightwell's heal is the well's own).</li>
 * </ul>
 * (0.7.516) A spell must also be learned ({@link Learnables}): its perk on the skill web or a trainer's lesson. Learned
 * spells are handed to Spell Engine as one more spell source, so they show on the spell bar with the right weapon held,
 * and their books, scrolls and binding table teach nothing.
 * Spell Engine asks before every cast on both sides (the class is synced to its player), so the client never even sends
 * a cast it would refuse, and the player is told on the action bar which class casts it. Spells of any other mod are
 * left alone.
 */
public final class RpgSeriesGate {
	private static final String MOD_ID = "spell_engine";
	/** Rogues &amp; Warriors' rogue book; everything else of {@code rogues:} is the warrior book. */
	static final Set<String> ROGUE_SPELLS = Set.of("slice_and_dice", "shock_powder", "shadow_step", "vanish", "mutilate", "bear_trap");
	/** Spells the Survivalist casts besides their own class's: the trapper's two. */
	static final Set<String> SURVIVALIST_SPELLS = Set.of("bear_trap", "throw_net");
	/** (class trees) The warrior book's spells the Warlord casts (Shout, Throw Net); the Brute the rest, both Mortal Strike. */
	static final Set<String> WARLORD_SPELLS = Set.of("shout", "throw_net");
	/** Paladins &amp; Priests' paladin book; the rest is the priest book, but for the holy wand's and staff's own spells. */
	static final Set<String> PALADIN_SPELLS = Set.of("flash_heal", "blessed_strikes", "divine_protection", "judgement", "battle_banner", "immolation");
	static final Set<String> HOLY_WEAPON_SPELLS = Set.of("heal", "holy_shock");
	/** The learned spells' source in Spell Engine's list. */
	static final String SOURCE = "jaymoskingdoms_learned";
	/** Ticks between two "only a ... casts this" lines for the same player. */
	static final int TELL_EVERY = 40;

	private static final Map<Player, Long> TOLD = new WeakHashMap<>();

	private RpgSeriesGate() {
	}

	public static void init() {
		if (FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			Hooks.init();
		}
	}

	/**
	 * The classes that cast {@code spell}, or null when it isn't one of the RPG Series' (anyone may cast it). Empty for a
	 * namespace of theirs no class takes.
	 */
	static @Nullable Set<PlayerClass> casters(Identifier spell) {
		String path = spell.getPath();
		return switch (spell.getNamespace()) {
			case "wizards" -> EnumSet.of(PlayerClass.MAGE);
			// the storm spells (Stormcaller's) are the Mage's too; the rest of ours (forms, moves) anyone's
			case JaymosKingdoms.MOD_ID -> com.jaymoskingdoms.storm.StormSpells.MAGE_SPELLS.contains(path) ? EnumSet.of(PlayerClass.MAGE) : null;
			// (class trees) Archery is the Ranger's alone, and Warfare is shared out between the two warriors
			case "archers" -> EnumSet.of(PlayerClass.RANGER);
			case "rogues" -> {
				EnumSet<PlayerClass> classes = ROGUE_SPELLS.contains(path) ? EnumSet.of(PlayerClass.THIEF)
					: WARLORD_SPELLS.contains(path) ? EnumSet.of(PlayerClass.WARLORD)
					: path.equals("mortal_strike") ? EnumSet.of(PlayerClass.WARLORD, PlayerClass.BRUTE) : EnumSet.of(PlayerClass.BRUTE);
				if (SURVIVALIST_SPELLS.contains(path)) {
					classes.add(PlayerClass.RANGER);
				}
				yield classes;
			}
			// Paladins & Priests: the paladin book the Paladin's, the priest book the Cleric's, the holy wand and staff both
			case "paladins" -> PALADIN_SPELLS.contains(path) ? EnumSet.of(PlayerClass.PALADIN)
				: HOLY_WEAPON_SPELLS.contains(path) ? EnumSet.of(PlayerClass.PALADIN, PlayerClass.CLERIC)
				: path.equals("lightwell_heal") ? null : EnumSet.of(PlayerClass.CLERIC);
			default -> null;
		};
	}

	/** Whether {@code player} may cast {@code spell}: creative players always may. */
	static boolean mayCast(Player player, Identifier spell) {
		Set<PlayerClass> casters = casters(spell);
		if (casters == null || player.isCreative()) {
			return true;
		}
		PlayerClass cls = Classes.classOf(player);
		// (0.7.516) and only once it's learned on the skill web or taught by a trainer (Learnables)
		return cls != null && casters.contains(cls) && Learnables.knowsSpell(player, spell);
	}

	/** Tells the player (client side, where they pressed) which class casts it, at most every {@link #TELL_EVERY} ticks. */
	private static void tell(Player player, Identifier spell) {
		if (!player.level().isClientSide()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = TOLD.get(player);
		if (last != null && now - last < TELL_EVERY) {
			return;
		}
		TOLD.put(player, now);
		Set<PlayerClass> casters = casters(spell);
		if (casters == null || casters.isEmpty()) {
			return;
		}
		PlayerClass cls = Classes.classOf(player);
		if (cls != null && casters.contains(cls)) {
			// (0.7.516) the right class, but not learned yet
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rpg_gate.unlearned").withStyle(ChatFormatting.GRAY));
			return;
		}
		Component names = null;
		for (PlayerClass caster : casters) {
			Component name = Component.translatable("class.jaymoskingdoms." + caster.key());
			names = names == null ? name : Component.translatable("message.jaymoskingdoms.rpg_gate.or", names, name);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rpg_gate.only", names).withStyle(ChatFormatting.GRAY));
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			// the status effects the class trees' spell upgrades lay
			SpellUpgradeEffects.init();
			// (0.7.516) what a player has learned goes on their spell bar, as a spell book's spells would
			SpellContainerSource.addSource(new SpellContainerSource.Entry(SOURCE, (player, name) -> {
				List<String> spells = Learnables.spells(player);
				return spells.isEmpty() ? List.of() : List.of(new SpellContainerSource.SourcedContainer(name, null,
					new SpellContainer(SpellContainer.ContentType.NONE, "", "", "", 0, spells, 0)));
			}, Learnables::spells), SpellContainerSource.MAIN_HAND.name());
			// (Andy's monster pick a6) a spell cast is magic witches feel (MonsterWays)
			SpellEvents.SPELL_CAST.register(args -> {
				if (args.caster() != null && args.caster().level() instanceof net.minecraft.server.level.ServerLevel level) {
					MonsterWays.magic(level, args.caster().position(), args.caster().getUUID());
				}
			});
			SpellEvents.CASTING_ATTEMPT.PRE.register(args -> {
				Identifier spell = args.spell().unwrapKey().map(key -> key.identifier()).orElse(null);
				if (spell == null || mayCast(args.caster(), spell)) {
					// ears ringing from a blast: the words go wrong
					return Deafened.spoils(args.caster()) || SpellParts.engineBlocked(args.caster(), spell) ? SpellCast.Attempt.none() : null;
				}
				tell(args.caster(), spell);
				return SpellCast.Attempt.none();
			});
		}
	}
}
