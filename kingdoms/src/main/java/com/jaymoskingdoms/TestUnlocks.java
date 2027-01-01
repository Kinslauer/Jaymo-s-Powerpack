package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.forms.Forms;
import com.jaymoskingdoms.forms.Styles;
import com.jaymoskingdoms.player.skills.ClassCasters;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.SkillCommands;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.world.hunters.Bestiary;
import com.jaymoskingdoms.world.hunters.MonsterKinds;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

/**
 * Jaymo's Kingdoms' part of {@code /unlockall} (Jaymo's Powers' {@code core/TestUnlocks}, which calls {@link #unlock},
 * {@link #undo} and {@link #refresh} by name and keeps the player's marks for the undo). Andy, 2026-12-17: "there needs
 * to be a command to unlock everything, as creative isnt a good enough solution."
 * <p>
 * On the player, quietly: the whole skill tree ({@link SkillCommands#unlockAll}), Knowledge 1 to 5 and every world tier
 * open to step into (the tier they stand on unchanged), every earned heritage, every weapon Form at its top rank, every
 * fighting style, the spells of their own classes, Valor woken at its top rank, every tongue, the whole bestiary, ki
 * attunement, and for whoever has the Solmeri's gold all of it they may ever have, and flight fully learned ({@link GravitasPlayers#unlockAll}).
 * On the world, every Bane's marks (world-wide knowledge: put back once everyone who used it has undone it). Feats and paths follow by themselves from the levels.
 * <p>
 * On the world, by the player's UUID ({@link #WHO}): every locked start (road, people, haven) is open to them and every
 * earned heritage is theirs to be born as, for this character and the next ones, until the undo. A new character's
 * other marks start fresh like anyone's.
 */
public final class TestUnlocks {
	/** On the Overworld: who has used {@code /unlockall} (UUIDs), for the starts and heritages a new character may take. Saved. */
	static final AttachmentType<List<String>> WHO = AttachmentRegistry.create(JaymosKingdoms.id("test_unlocked"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/**
	 * On the Overworld: what the Bane marks known held before {@code /unlockall} revealed them ({@link BaneMarks#revealAll}),
	 * put back when the last one on {@link #WHO} undoes it. Saved.
	 */
	static final AttachmentType<Map<String, Integer>> BANES_BEFORE = AttachmentRegistry.create(JaymosKingdoms.id("test_unlocked_banes"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private TestUnlocks() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("unlockall attachments: {}, {}", WHO, BANES_BEFORE);
	}

	/** Whether {@code player} has every start and earned heritage open through {@code /unlockall}. Server only (false on the client). */
	public static boolean everything(Player player) {
		if (!(player instanceof ServerPlayer sp)) {
			return false;
		}
		MinecraftServer server = sp.level().getServer();
		return server != null && Factions.level(server).getAttachedOrElse(WHO, List.of()).contains(sp.getUUID().toString());
	}

	public static void unlock(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		List<String> who = new ArrayList<>(Factions.level(server).getAttachedOrElse(WHO, List.of()));
		if (!who.contains(player.getUUID().toString())) {
			who.add(player.getUUID().toString());
			Factions.level(server).setAttached(WHO, List.copyOf(who));
		}
		// the skill tree: every pillar and class at its top, every perk and node, free
		SkillCommands.unlockAll(player);
		// Knowledge 1-5, and every tier open to step into (the one they're on stays)
		WorldTiers.Progress was = WorldTiers.progress(player);
		player.setAttached(WorldTiers.PROGRESS, new WorldTiers.Progress(was.foes(), was.feats() | Knowledge.ALL,
			Math.max(was.unlocked(), WorldTiers.Tier.LEGEND.ordinal())));
		heritages(player);
		// every Form at its top rank (the belt as it was)
		Forms.Book book = Forms.book(player);
		Map<String, Integer> practice = new HashMap<>(book.practice());
		for (String id : Forms.ids()) {
			practice.merge(id, Forms.get(id).practice() * Forms.RANK_THREE_FACTOR, Math::max);
		}
		player.setAttached(Forms.BOOK, new Forms.Book(Map.copyOf(practice), book.belt()));
		// every fighting style
		Set<String> styles = new LinkedHashSet<>(player.getAttachedOrElse(Styles.LEARNED, List.of()));
		for (Styles.Style style : Styles.Style.values()) {
			styles.add(style.key());
		}
		player.setAttached(Styles.LEARNED, List.copyOf(styles));
		spells(player);
		valor(player);
		// every tongue, as one's own
		Map<String, Integer> tongues = new HashMap<>(player.getAttachedOrElse(Languages.LEARNED, Map.of()));
		for (Languages.Tongue t : Languages.Tongue.values()) {
			tongues.put(t.id(), Languages.NATIVE);
		}
		player.setAttached(Languages.LEARNED, Map.copyOf(tongues));
		bestiary(player);
		// every Bane's marks (known world-wide, as anyone's learning is): kept for the undo, first value wins
		Map<String, Integer> banes = new HashMap<>(BaneMarks.revealAll(server));
		banes.putAll(Factions.level(server).getAttachedOrElse(BANES_BEFORE, Map.of()));
		Factions.level(server).setAttached(BANES_BEFORE, Map.copyOf(banes));
		if (!Mana.attuned(player)) {
			// (quietly: the unlock's own fanfare says it)
			Mana.attune(player, "");
		}
		// (Andy, 2026-12-26: a Solmeri who had used it still "wasnt able to fly for an extended period")
		GravitasPlayers.unlockAll(player);
	}

	/** {@code /unlockall}'s pick of a Legendary Warrior-born Z Fighter: the heritage made Warrior-born first, quietly. */
	public static void warriorborn(ServerPlayer player) {
		if (Heritage.of(player) != Heritage.Kind.WARRIORBORN) {
			Heritage.set(player, Heritage.Kind.WARRIORBORN, true);
		}
	}

	/** The world forgets {@code player} had everything open (their own marks are put back by Powers, the heritage's tag here). */
	public static void undo(ServerPlayer player) {
		Heritage.retag(player);
		MinecraftServer server = player.level().getServer();
		List<String> who = new ArrayList<>(Factions.level(server).getAttachedOrElse(WHO, List.of()));
		if (who.remove(player.getUUID().toString())) {
			Factions.level(server).setAttached(WHO, List.copyOf(who));
		}
		if (who.isEmpty()) {
			// the last one out: the Bane marks go back to what was learnt by hand
			BaneMarks.putBack(server, Factions.level(server).getAttachedOrElse(BANES_BEFORE, Map.of()));
			Factions.level(server).removeAttached(BANES_BEFORE);
		}
	}

	/** What hangs off the marks: the skill tree's stats and the tiers' caps. */
	public static void refresh(ServerPlayer player) {
		Skills.refresh(player);
		Stats.attributes(player);
	}

	/** Every earned heritage woken, as if earned (no toast: none is owed). Also run now and then for a new character ({@link Heritage#unlockChecks}). */
	static void heritages(ServerPlayer player) {
		List<String> keys = new ArrayList<>(player.getAttachedOrElse(Heritage.UNLOCKED, List.of()));
		boolean more = false;
		for (Heritage.Kind kind : Heritage.Kind.values()) {
			if (kind.earned && !kind.brood && !keys.contains(kind.key())) {
				keys.add(kind.key());
				more = true;
			}
		}
		if (more) {
			player.setAttached(Heritage.UNLOCKED, List.copyOf(keys));
		}
	}

	/** The spells of {@code player}'s own classes: a staff caster's every scroll spell they may learn, a Sorcerer's every one of their element. */
	private static void spells(ServerPlayer player) {
		if (Spellcraft.staffCaster(player)) {
			Classes.Chosen c = Classes.of(player);
			Set<String> spells = new LinkedHashSet<>(c.spells());
			for (String spell : Arcana.SPELLS) {
				if (ClassCasters.mayLearn(player, spell)) {
					spells.add(spell);
				}
			}
			player.setAttached(Classes.CLASS, new Classes.Chosen(c.cls(), c.option(), List.copyOf(spells), c.selected()));
		}
		if (Classes.is(player, Classes.PlayerClass.SORCERER)) {
			String element = Classes.optionOf(player, Classes.PlayerClass.SORCERER);
			Set<String> learned = new LinkedHashSet<>(player.getAttachedOrElse(ElementSpells.LEARNED, List.of()));
			for (String spell : ElementSpells.IDS) {
				if (ElementSpells.fits(element, spell)) {
					learned.add(spell);
				}
			}
			player.setAttached(ElementSpells.LEARNED, List.copyOf(learned));
		}
	}

	/** Valor woken (as an op's wake does, a duelist's) and grown to its top rank. */
	private static void valor(ServerPlayer player) {
		if (!Valor.has(player)) {
			Valor.wake(player, Valor.Origin.DUELIST);
		}
		Valor.Data data = Valor.of(player);
		if (data == null) {
			return;
		}
		Valor.Data next = data.withExp(Math.max(data.exp(), Valor.RANKS[Valor.RANKS.length - 1]));
		if (next.bent() < 0) {
			next = next.withBent(Valor.mostDone(next).ordinal());
		}
		player.setAttached(Valor.VALOR, next);
	}

	/** The whole bestiary: every goblin and orc kind slain and talked, every monster kind's member met, slain and its fear told. */
	private static void bestiary(ServerPlayer player) {
		Map<String, Integer> notes = new HashMap<>(player.getAttachedOrElse(Bestiary.NOTES, Map.of()));
		for (String kind : Bestiary.KINDS) {
			notes.merge(kind, Bestiary.SLAIN | Bestiary.TOLD, (a, b) -> a | b);
		}
		int all = Bestiary.MET | Bestiary.SLAIN | Bestiary.FEARED;
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (type != net.minecraft.world.entity.EntityTypes.PLAYER && !MonsterKinds.of(type).isEmpty()) {
				notes.merge(Bestiary.MEMBER + BuiltInRegistries.ENTITY_TYPE.getKey(type), all, (a, b) -> a | b);
			}
		}
		notes.merge(Bestiary.MEMBER + Bestiary.VAMPIRE, all, (a, b) -> a | b);
		player.setAttached(Bestiary.NOTES, Map.copyOf(notes));
	}
}
