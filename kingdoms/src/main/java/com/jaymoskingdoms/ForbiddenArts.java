package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.player.faith.CastOut;
import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.GraveKnight;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * (0.7.231) Death and blood magic, the forbidden arts ({@link Necromancy}, {@link Hemomancy}). Andy (2026-10-26): "death
 * magic, and blood magic, is there a way you can work that concept in?", and chose them as two new Sorcerer elements. What
 * they cost besides mana and blood:
 * <ul>
 * <li><b>Corruption:</b> every cast leaves lingering alchemical corruption on the caster (Jaymo's Powers' alchemy), death
 * magic a little ({@link #DEATH_CORRUPTION}), blood magic more ({@link #BLOOD_CORRUPTION}).</li>
 * <li><b>The law:</b> cast in a kingdom's land where its people see, it's a heavy crime ({@link Theft#forbidden}), even
 * where the realm holds with magic. Barbarian camps and the wilds don't care.</li>
 * <li><b>The healers:</b> a court wizard or a cleric won't mend a known necromancer or blood mage, nor sell them a
 * scroll ({@link Restoration#services}).</li>
 * </ul>
 */
public final class ForbiddenArts {
	/** Lingering corruption each cast leaves: death magic, blood magic, and raising the dead (on top). */
	public static final int DEATH_CORRUPTION = 1, BLOOD_CORRUPTION = 2, RAISING_CORRUPTION = 2;

	/** The forbidden spells a scroll or a staff can hold. */
	static final List<String> DEATH_SPELLS = List.of("raising", "draining", "blight", "whispers", "speak_with_dead", "deaths_door", "dominion", "reap_a_soul");
	static final List<String> BLOOD_SPELLS = List.of("hemorrhage", "blood_grip", "frenzy");
	/** Forbidden, and neither death's nor blood's: the flame that does not go out ({@link ElementSpells}). */
	static final List<String> FLAME_SPELLS = List.of("black_flame");

	private ForbiddenArts() {
	}

	public static boolean death(String spellOrElement) {
		// (and death's four arts, SevenArts)
		return "death".equals(spellOrElement) || DEATH_SPELLS.contains(spellOrElement) || SevenArts.death(spellOrElement);
	}

	public static boolean blood(String spellOrElement) {
		// (and blood's four arts, SevenArts)
		return "blood".equals(spellOrElement) || BLOOD_SPELLS.contains(spellOrElement) || SevenArts.blood(spellOrElement);
	}

	public static boolean forbidden(String spellOrElement) {
		return death(spellOrElement) || blood(spellOrElement) || FLAME_SPELLS.contains(spellOrElement);
	}

	/** A known practitioner: a Death or Blood Sorcerer, or a caster who has learned a forbidden spell (raising and draining excepted: old, common scrolls). */
	public static boolean known(Player player) {
		// rpg-classes-6: a grave knight is a known practitioner
		if (GraveKnight.sworn(player)) {
			return true;
		}
		Classes.Chosen c = Classes.of(player);
		if (Classes.is(player, PlayerClass.SORCERER)) {
			return forbidden(Classes.optionOf(player, PlayerClass.SORCERER));
		}
		for (String spell : c.spells()) {
			if (forbidden(spell) && !spell.equals("raising") && !spell.equals("draining")) {
				return true;
			}
		}
		return false;
	}

	/** A forbidden cast by {@code player}: its corruption ({@code extra} on top), and the crime if a realm's people see it. */
	public static void cast(ServerPlayer player, ServerLevel level, boolean blood, int extra) {
		// (the Reaper's keeper is the Grue's already: his magic leaves no mark on them)
		if (!Reaper.has(player)) {
			PowersCompat.corrupt(player, (blood ? BLOOD_CORRUPTION : DEATH_CORRUPTION) + extra);
		}
		Theft.forbidden(player, level, player.blockPosition(), blood);
		// (0.7.581) The Truth's followers who saw it turn on them
		CastOut.forbiddenSeen(player, level);
		// (0.7.465) the spirit warns of it; the Grue draws nearer
		com.jaymoskingdoms.spirits.Grue.darkAct(player);
	}

	/**
	 * A power of the blood or death sigil wreath used by {@code player} (Jaymo's Powers' {@code wreaths/SigilWreaths} calls it): the crime if a
	 * realm's people see it. The magic is the wreath's own, so it leaves no corruption on them.
	 */
	public static void wreath(ServerPlayer player, boolean blood) {
		Theft.forbidden(player, player.level(), player.blockPosition(), blood);
	}

	/** (0.7.465) {@code player}'s spirit stops a forbidden cast before it's made (the Grue is near): true if it did, and the cast mustn't happen. */
	public static boolean stayed(Player player) {
		// (or a pact that forbids it, the Lantern Warden's: refused, unless it's broken on purpose, {@link Vows})
		return player instanceof ServerPlayer sp && (PowersCompat.snuffed(sp) || !Vows.allows(sp, "dark_arts") || com.jaymoskingdoms.spirits.Grue.stayHand(sp));
	}
}
