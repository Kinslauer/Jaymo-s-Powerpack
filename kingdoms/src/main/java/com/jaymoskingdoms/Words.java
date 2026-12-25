package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.PeopleLedger.Tie;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Word of a death on its way to the dead one's family (Andy's pick a7): who's to hear, of whom, who did it if anyone saw,
 * and the day it reaches them. Kept in the {@link PeopleLedger} so it gets there whether or not anyone is loaded: someone
 * near takes it to heart as a memory ({@link Recollections.Kind#KILLED_KIN}); someone far off has it written against the
 * killer in their row, made for it if they had none (they've been done a wrong, which is dealings enough). By temperament
 * some become foes at once ({@link #AT_ONCE}).
 */
final class Words {
	/** Who turns on the killer the day they hear, whatever the grudge came to. */
	static final java.util.Set<Temperaments.Temperament> AT_ONCE = java.util.EnumSet.of(Temperaments.Temperament.SPITEFUL,
		Temperaments.Temperament.HOTHEADED, Temperaments.Temperament.PROUD);

	/** One piece of word: to {@code kin}, that {@code dead} is dead, by {@code life} (a player's life) if {@code named}, on {@code due}. */
	record Word(UUID kin, String kinName, String dead, UUID life, UUID player, long due, boolean named, BlockPos at) {
		CompoundTag toNbt() {
			CompoundTag t = new CompoundTag();
			t.putString("kin", kin.toString());
			t.putString("kinName", kinName);
			t.putString("dead", dead);
			t.putString("life", life.toString());
			t.putString("player", player.toString());
			t.putLong("due", due);
			t.putBoolean("named", named);
			t.putLong("at", at.asLong());
			return t;
		}

		static @Nullable Word fromNbt(CompoundTag t) {
			try {
				return new Word(UUID.fromString(t.getStringOr("kin", "")), t.getStringOr("kinName", ""), t.getStringOr("dead", ""),
					UUID.fromString(t.getStringOr("life", "")), UUID.fromString(t.getStringOr("player", "")), t.getLongOr("due", 0L),
					t.getBooleanOr("named", false), BlockPos.of(t.getLongOr("at", 0L)));
			} catch (IllegalArgumentException bad) {
				return null;
			}
		}
	}

	private Words() {
	}

	/** Whatever word is due is delivered. */
	static void deliver(MinecraftServer server, PeopleLedger ledger) {
		List<Word> words = ledger.words();
		if (words.isEmpty()) {
			return;
		}
		long today = Deeds.today(server);
		for (Iterator<Word> it = words.iterator(); it.hasNext();) {
			Word w = it.next();
			if (w.due() > today) {
				continue;
			}
			it.remove();
			ledger.setDirty();
			if (w.named()) {
				heard(server, ledger, w, today);
			}
		}
	}

	private static void heard(MinecraftServer server, PeopleLedger ledger, Word w, long today) {
		Person had = ledger.person(w.kin());
		Tie tie = had == null ? null : had.ties().get(w.life());
		if (tie != null && tie.dealings().stream().anyMatch(d -> d.kind().equals("killed_kin") || d.kind().equals(Foes.HEARD_DEATH))) {
			// (they saw it themselves, or have heard already)
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(w.player());
		LivingEntity kin = null;
		for (ServerLevel level : server.getAllLevels()) {
			Entity e = level.getEntity(w.kin());
			if (e instanceof LivingEntity l && l.isAlive()) {
				kin = l;
				break;
			}
		}
		if (kin != null && player != null && Recollections.rememberer(kin) && Recollections.life(player).equals(w.life())) {
			Recollections.remember(kin, player, Recollections.Kind.KILLED_KIN, Component.literal(w.dead()));
		} else {
			if (had == null) {
				had = new Person(w.kinName(), "", w.at(), "minecraft:overworld", 0, today, -1L, Map.of(), "", List.of());
			}
			Tie t = had.ties().getOrDefault(w.life(), Tie.fresh(today, w.at(), "minecraft:overworld"));
			t = Foes.weighed(t.dealt(Foes.HEARD_DEATH, today, w.at(), "minecraft:overworld"), Foes.WEIGH.get(Foes.HEARD_DEATH), Foes.breaking(Foes.temper(had)));
			ledger.put(w.kin(), PeopleLedger.foeMarked(had.withTie(w.life(), t)));
		}
		// (by temperament some become foes at once)
		Person now = ledger.person(w.kin());
		Temperaments.Temperament temper = kin != null ? Temperaments.of(kin) : now == null ? null : Foes.temper(now);
		if (now != null && temper != null && AT_ONCE.contains(temper)) {
			int breaking = Foes.breaking(temper);
			ledger.change(w.kin(), w.life(), t -> t.grudge() >= breaking ? t : Foes.weighed(t, breaking - t.grudge(), breaking));
		}
	}
}
