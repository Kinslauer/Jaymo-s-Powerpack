package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * What a player overhears of the quiet talks ({@link SitDownTalks}), and what comes of listening in (Andy's kitchen and
 * table-talk picks w2, w3, a4, 2026-12-09).
 * <ul>
 * <li>(w2) Real things said low: who's sweet on whom (their regard, {@link Neighbours}), two sweethearts keeping it quiet,
 * a grudge against someone in town, a crime going round ({@link Overheard#GOSSIP}), a hoard or ruin a rumour points at
 * ({@link Rumours}), a plan to meet somewhere at dusk (kept: {@link SitDownTalks}). Read (near enough, or sneaking) it's
 * remembered for {@link #KEEP_DAYS} days, and the hail wheel then has "What I overheard" for either of the two: they tell
 * you more, or deny it, by their temper. Asked about a hoard, a willing one tells you where it is ({@link Rumours#tell}).</li>
 * <li>(w3) Caught listening close up: the town has it going round that you snoop ({@link Overheard#gossip}), and for
 * {@link #SNOOP_DAYS} days every talk there goes quiet when you come near, and asking about what you heard gets you
 * nowhere.</li>
 * <li>(a4) Shoved away from a talk: the hail wheel has Sorry (they calm down) and Push back (a scuffle, the same as hitting
 * a villager: {@link Retaliation#struck}) for {@link #SHOVE_TICKS}.</li>
 * </ul>
 */
final class Overhearing {
	/** What's overheard is remembered this long (days), at most this many; a snoop's name lasts this long (days). */
	static final long KEEP_DAYS = 3L, SNOOP_DAYS = 3L;
	static final int KEEP_MOST = 16;
	/** After a shove, Sorry and Push back are there this long (ticks). */
	static final long SHOVE_TICKS = 600L;
	/** Lines of each answer. */
	static final int LINES = 4;

	/**
	 * A thing overheard: its kind (sweethearts, fancy, grudge, crime, plan, stash), the two who said it, names it named (or
	 * the words), a place (a long; 0 none), the day, the town.
	 */
	record Heard(String kind, UUID speaker, UUID partner, String a, String b, long spot, long day, int faction) {
		static final Codec<Heard> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Heard::kind),
			UUIDUtil.STRING_CODEC.fieldOf("speaker").forGetter(Heard::speaker),
			UUIDUtil.STRING_CODEC.fieldOf("partner").forGetter(Heard::partner),
			Codec.STRING.optionalFieldOf("a", "").forGetter(Heard::a),
			Codec.STRING.optionalFieldOf("b", "").forGetter(Heard::b),
			Codec.LONG.optionalFieldOf("spot", 0L).forGetter(Heard::spot),
			Codec.LONG.fieldOf("day").forGetter(Heard::day),
			Codec.INT.fieldOf("faction").forGetter(Heard::faction)).apply(i, Heard::new));

		boolean of(LivingEntity who) {
			return speaker.equals(who.getUUID()) || partner.equals(who.getUUID());
		}
	}

	/** On a player: what they've overheard. Saved. */
	static final AttachmentType<List<Heard>> HEARD = AttachmentRegistry.create(JaymosKingdoms.id("overheard_talk"),
		builder -> builder.persistent(Heard.CODEC.listOf()).copyOnDeath());
	/** On a player: the towns (ids) where word has it they snoop, and the day it's forgotten. Saved. */
	static final AttachmentType<Map<String, Long>> SNOOP = AttachmentRegistry.create(JaymosKingdoms.id("snoop_known"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** Who shoved a player away from a talk, and until when Sorry and Push back are there. */
	private record Shove(UUID by, long until) {
	}

	private static final Map<UUID, Shove> SHOVED = new HashMap<>();

	private Overhearing() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SHOVED.clear());
	}

	// ---- what's heard ---------------------------------------------------------------------------------------------

	/** {@code player} read {@code heard} said low. */
	static void heard(ServerPlayer player, Heard heard) {
		List<Heard> all = new ArrayList<>(player.getAttachedOrElse(HEARD, List.of()));
		all.removeIf(h -> h.kind().equals(heard.kind()) && h.speaker().equals(heard.speaker()) && h.day() == heard.day());
		all.add(heard);
		while (all.size() > KEEP_MOST) {
			all.remove(0);
		}
		player.setAttached(HEARD, List.copyOf(all));
	}

	/** The latest thing {@code player} overheard of {@code who}, still fresh; or null. */
	private static @Nullable Heard of(ServerPlayer player, LivingEntity who) {
		long today = Festivals.day(player.level());
		Heard best = null;
		for (Heard h : player.getAttachedOrElse(HEARD, List.<Heard>of())) {
			if (h.of(who) && today - h.day() <= KEEP_DAYS) {
				best = h;
			}
		}
		return best;
	}

	/** The crime talk going round town {@code faction} just now: each the lines two of its folk say of it. */
	static List<List<Component>> gossipOf(ServerLevel level, int faction) {
		ServerLevel overworld = level.getServer().overworld();
		long today = Tales.day(overworld);
		List<List<Component>> out = new ArrayList<>();
		for (Overheard.Gossip g : overworld.getAttachedOrElse(Overheard.GOSSIP, List.<Overheard.Gossip>of())) {
			if (g.faction() == faction && g.from() <= today && g.until() >= today && !g.said().isEmpty()) {
				out.add(g.said());
			}
		}
		return out;
	}

	// ---- snooping -----------------------------------------------------------------------------------------------------

	/** Word has it in town {@code faction} that {@code player} snoops. */
	static boolean snoop(ServerPlayer player, int faction) {
		Long until = player.getAttachedOrElse(SNOOP, Map.<String, Long>of()).get(Integer.toString(faction));
		return until != null && until >= Festivals.day(player.level());
	}

	/** (w3) {@code player} caught listening close up in town {@code faction}: it goes round. */
	static void caught(ServerLevel level, ServerPlayer player, int faction) {
		Map<String, Long> marks = new HashMap<>(player.getAttachedOrElse(SNOOP, Map.<String, Long>of()));
		long today = Festivals.day(level);
		marks.values().removeIf(until -> until < today);
		boolean known = marks.containsKey(Integer.toString(faction));
		marks.put(Integer.toString(faction), today + SNOOP_DAYS);
		player.setAttached(SNOOP, Map.copyOf(marks));
		if (!known) {
			RandomSource random = level.getRandom();
			int n = random.nextInt(LINES);
			Overheard.gossip(level.getServer(), faction, List.of(
				Component.translatable("sitdown.jaymoskingdoms.snoop." + n, Identities.nameTo(player, faction)),
				Component.translatable("sitdown.jaymoskingdoms.snoop.reply." + n, Identities.nameTo(player, faction))));
		}
	}

	// ---- shoves ---------------------------------------------------------------------------------------------------------

	/** (a3) {@code by} shoved {@code player} away from a talk. */
	static void shoved(ServerPlayer player, Villager by, long now) {
		SHOVED.put(player.getUUID(), new Shove(by.getUUID(), now + SHOVE_TICKS));
	}

	private static boolean shovedBy(ServerPlayer player, LivingEntity who) {
		Shove s = SHOVED.get(player.getUUID());
		return s != null && s.by().equals(who.getUUID()) && player.level().getGameTime() < s.until();
	}

	// ---- the hail wheel ----------------------------------------------------------------------------------------------

	/** The acts past the 64th ({@link Hails.Act#hiBit}) these offer {@code player} toward {@code who}. */
	static long more(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager)) {
			return 0L;
		}
		long more = 0L;
		if (shovedBy(player, who)) {
			more |= Hails.Act.SAY_SORRY.hiBit() | Hails.Act.PUSH_BACK.hiBit();
		}
		if (of(player, who) != null) {
			more |= Hails.Act.ASK_OVERHEARD.hiBit();
		}
		return more;
	}

	/** (a4) Sorry, or Push back, to the one who shoved you. */
	static void shoveAnswered(ServerLevel level, ServerPlayer player, Mob mob, boolean push) {
		SHOVED.remove(player.getUUID());
		RandomSource random = level.getRandom();
		if (!push) {
			mob.getLookControl().setLookAt(player);
			Speech.tell(level, mob, player, Component.translatable("overheard.jaymoskingdoms.sorry." + random.nextInt(LINES)), Speech.WHITE);
			Chats.emote(level, mob, Chats.Emote.NOD);
			Hails.nudge(mob, player, -1.0F);
			return;
		}
		// (a shove back: the same as a blow, a scuffle and all)
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		mob.knockback(0.5, player.getX() - mob.getX(), player.getZ() - mob.getZ(), level.damageSources().playerAttack(player), 0.0F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.9F);
		Speech.say(level, mob, Component.translatable("overheard.jaymoskingdoms.pushed." + random.nextInt(LINES)), Speech.RED, Hails.SPEECH_RANGE);
		Hails.nudge(mob, player, 2.0F);
		Retaliation.struck(player, level, mob);
	}

	/** (w2) "What I overheard": they tell you more, or deny it, by their temper; a snoop gets nowhere. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		Heard h = of(player, mob);
		if (h == null) {
			return;
		}
		RandomSource random = level.getRandom();
		String k = "overheard.jaymoskingdoms.";
		if (snoop(player, h.faction())) {
			Speech.tell(level, mob, player, Component.translatable(k + "snoop." + random.nextInt(LINES)), Speech.YELLOW);
			Hails.nudge(mob, player, 0.5F);
			return;
		}
		List<Heard> all = new ArrayList<>(player.getAttachedOrElse(HEARD, List.<Heard>of()));
		all.remove(h);
		player.setAttached(HEARD, List.copyOf(all));
		Temperaments.Temperament t = Temperaments.of(mob);
		boolean close = t == Temperaments.Temperament.SUSPICIOUS || t == Temperaments.Temperament.SPITEFUL || t == Temperaments.Temperament.PROUD
			|| t == Temperaments.Temperament.HOTHEADED;
		boolean open = t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.KINDHEARTED || t == Temperaments.Temperament.GREEDY;
		boolean tells = !close && (open || random.nextFloat() < 0.6F);
		int n = random.nextInt(LINES);
		String other = h.speaker().equals(mob.getUUID()) ? partnerName(level, h) : nameOf(level, h.speaker());
		mob.getLookControl().setLookAt(player);
		if (!tells) {
			Speech.tell(level, mob, player, Component.translatable(k + h.kind() + ".deny." + n, h.a(), h.b(), other), close ? Speech.YELLOW : Speech.WHITE);
			Chats.emote(level, mob, Chats.Emote.SHAKE);
			if (close) {
				Hails.nudge(mob, player, 0.5F);
			}
			return;
		}
		Speech.tell(level, mob, player, Component.translatable(k + h.kind() + ".tell." + n, h.a(), h.b(), other), Speech.WHITE);
		Chats.emote(level, mob, Chats.Emote.LOOK_AROUND);
		if (h.kind().equals("crime") && !h.a().isEmpty()) {
			// (what was going round, said to you)
			Chats.later(level, mob, Component.literal(h.a()), Speech.NO_TINT, 50, Chats.Emote.GESTURE);
		} else if (h.kind().equals("stash") && mob instanceof Villager) {
			// (where the hoard is: the rumour told you straight)
			Rumours.tell(level, mob, player);
		}
	}

	private static String partnerName(ServerLevel level, Heard h) {
		return nameOf(level, h.partner());
	}

	private static String nameOf(ServerLevel level, UUID id) {
		return level.getEntity(id) instanceof LivingEntity e ? CharacterNames.nameOf(e).getString() : "";
	}
}
