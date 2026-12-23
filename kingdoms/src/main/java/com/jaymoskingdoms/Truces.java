package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.PeopleLedger.Tie;
import com.jaymoskingdoms.Temperaments.Temperament;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Truces with the people who hate you (Andy's "Foes for every NPC" picks h1 to h3, after Perpetuity's truces: the idea,
 * our own code and words).
 * <ul>
 * <li><b>Making one</b> (h1): offered on the hail wheel ({@link Hails.Act#OFFER_TRUCE}) to a foe who has just backed off
 * ({@link Foes#backedOff}) or to one lying downed whom you could have finished. Whether they take it is their temperament's
 * and how far their hate had gone. It lasts {@link #DAYS} to {@link #DAYS} + {@link #SPREAD} days, or until you strike
 * them: that's a wrong of its own, makes one escape enough for a rival, and everyone who sees it thinks you forsworn.</li>
 * <li><b>What it gives</b> (h2): they don't come for you ({@link Foes}), and now and then they send word
 * ({@link Post#report}): that a band of their side is out hunting you, that a blade's been paid for on you, or a habit
 * of one of their captains ({@link FoeHabits}).</li>
 * <li><b>After</b> (h3): kept to its end, half of what they held against you is gone. One who's come round to you
 * (nothing held, and fond of you) can be asked to come with you ({@link Hails.Act#ASK_JOIN}, {@link Followers}).</li>
 * </ul>
 * The daily part runs in the ledger's daily pass ({@link PeopleLedger#ON_DAY}), only for people in a truce.
 */
public final class Truces {
	static final int DAYS = 3, SPREAD = 4;
	/** How likely a truce offered is taken: from one who backed off, from one lying downed; less for each step of hate past the first. */
	static final float BACKED = 0.6F, DOWNED = 0.8F, PER_STEP = 0.15F;
	/** How often (each day) one in a truce sends word, if they've any. */
	static final float WORD_CHANCE = 0.25F;
	static final int LINES = 3;
	/** What seeing a truce broken adds to a witness's grudge. */
	static final String FORSWORN = "saw_forsworn";
	static final int FORSWORN_WEIGHT = 3;
	static final double HEARS = 16.0;

	private Truces() {
	}

	static void register() {
		PeopleLedger.ON_DAY.add(Truces::day);
	}

	static boolean in(LivingEntity who, ServerPlayer player) {
		Tie t = PeopleLedger.tie(who, player);
		return t != null && t.truce() > 0L;
	}

	/** Whether {@code player} can offer {@code who} a truce just now (h1). */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Mob mob) || !Recollections.rememberer(who)) {
			return false;
		}
		Tie t = PeopleLedger.tie(who, player);
		return t != null && t.truce() <= 0L && t.grudge() > 0 && (Foes.backedOff(mob, player) || Downed.isDowned(who));
	}

	/** {@code player} offers {@code mob} a truce: they take it or they don't. */
	static void offer(ServerLevel level, ServerPlayer player, Mob mob) {
		Tie t = PeopleLedger.tie(mob, player);
		if (t == null || !offered(player, mob)) {
			return;
		}
		boolean down = Downed.isDowned(mob);
		Temperament temper = Temperaments.of(mob);
		float chance = (down ? DOWNED : BACKED) * Foes.yielding(temper) - PER_STEP * Math.max(0, t.step() - 1) - (t.has(Foes.BROKE_TRUCE) ? 0.4F : 0.0F);
		if (level.getRandom().nextFloat() >= chance) {
			Speech.sayTo(level, mob, player, Component.translatable("truce.jaymoskingdoms.no." + level.getRandom().nextInt(LINES)), Speech.RED);
			return;
		}
		long until = Deeds.today(level.getServer()) + DAYS + level.getRandom().nextInt(SPREAD + 1);
		PeopleLedger.change(mob, player, Foes.TRUCE_MADE, was -> was.withTruce(until));
		Speech.sayTo(level, mob, player, Component.translatable("truce.jaymoskingdoms.yes." + level.getRandom().nextInt(LINES), until), Speech.WHITE);
		Crumbs.person(player, mob.getUUID().toString(), mob.getName().getString(), Component.translatable("journal.jaymoskingdoms.people.truce.made", until));
		if (!down) {
			Hails.settle(mob, player);
		}
		Retaliation.letGo(player, level, mob);
	}

	/** (From {@link Foes}) {@code player} struck {@code who}: if they'd a truce, it's broken, and whoever sees it knows them forsworn (h1). */
	static void struck(ServerLevel level, LivingEntity who, ServerPlayer player) {
		Tie t = PeopleLedger.tie(who, player);
		if (t == null || t.truce() <= 0L) {
			return;
		}
		PeopleLedger.change(who, player, Foes.TRUCE_BROKEN, was -> was.withTruce(0L).marked(Foes.BROKE_TRUCE));
		for (LivingEntity w : level.getEntitiesOfClass(LivingEntity.class, who.getBoundingBox().inflate(HEARS),
			e -> e != who && e.isAlive() && Recollections.rememberer(e) && e.hasLineOfSight(player))) {
			int breaking = Foes.breaking(Temperaments.of(w));
			PeopleLedger.change(w, player, FORSWORN, was -> Foes.weighed(was, FORSWORN_WEIGHT, breaking));
		}
		String side = Rivals.of(who);
		if (side != null) {
			Sides.bitter(level.getServer(), side, player, Sides.TRUCE_BROKEN);
		}
	}

	/** Whether {@code who} can be asked to come with {@code player} (h3): a truce made, nothing held now, and fond of them. */
	static boolean joinOffered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || v.isBaby() || Followers.takesOrders(v, player) || Downed.isDowned(who)) {
			return false;
		}
		Tie t = PeopleLedger.tie(who, player);
		return t != null && t.grudge() <= 0 && Recollections.leaning(who, player) >= Recollections.WARM
			&& (t.truce() > 0L || t.dealings().stream().anyMatch(d -> d.kind().equals(Foes.TRUCE_MADE)) || t.fights() > 0);
	}

	/** {@code mob} comes with {@code player}, as one who follows and fights for them. */
	static void join(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || !joinOffered(player, mob)) {
			return;
		}
		Followers.take(v, player, Followers.FIGHT);
		Speech.sayTo(level, mob, player, Component.translatable("truce.jaymoskingdoms.join." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		PeopleLedger.dealt(mob, player, "joined");
	}

	// ---- each day (h2, h3) ------------------------------------------------------------------------------------------------

	private static void day(MinecraftServer server, PeopleLedger ledger, long today, UUID id, Person p) {
		if (!p.is(PeopleLedger.TRUCE)) {
			return;
		}
		for (Map.Entry<UUID, Tie> e : p.ties().entrySet()) {
			Tie t = e.getValue();
			if (t.truce() <= 0L) {
				continue;
			}
			UUID key = e.getKey();
			if (t.truce() < today) {
				// (kept to its end: half of it is forgiven)
				int breaking = Foes.breaking(Foes.temper(p));
				ledger.change(id, key, was -> Foes.weighed(was.withTruce(0L), -((was.grudge() + 1) / 2), breaking));
				continue;
			}
			ServerPlayer player = playerOf(server, key);
			if (player == null) {
				continue;
			}
			long roll = Math.floorMod((id.getLeastSignificantBits() ^ today * 0x9E3779B97F4A7C15L) >>> 9, 1000L);
			if (roll < WORD_CHANCE * 1000.0F) {
				word(server, ledger, player, p, id);
			}
		}
	}

	/** The online player whose present life is {@code key}. */
	static @Nullable ServerPlayer playerOf(MinecraftServer server, UUID key) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (Recollections.life(player).equals(key)) {
				return player;
			}
		}
		return null;
	}

	/** (h2) Word from {@code p}, in a truce with {@code player}: whatever they really know that's coming, if anything. */
	private static void word(MinecraftServer server, PeopleLedger ledger, ServerPlayer player, Person p, UUID id) {
		Component name = Component.literal(p.name());
		ServerLevel level = (ServerLevel)player.level();
		String side = p.side();
		if (!side.isEmpty() && !side.startsWith("f:")) {
			if (Tribes.grudge(server, player.getUUID(), side) >= Tribes.HUNT_AT) {
				Post.report(player.getUUID(), Component.translatable("truce.jaymoskingdoms.word.hunt", name, Rivals.name(side)));
				return;
			}
			String war = SideWars.warWord(server, side);
			if (war != null) {
				Post.report(player.getUUID(), Component.translatable("truce.jaymoskingdoms.word.war", name, Rivals.name(side), SideWars.name(server, war)));
				return;
			}
			for (Captains.Captain c : Captains.of(server, side)) {
				if (c.body().isPresent() && ledger.person(c.body().get()) != null && FoeHabits.tell(level, player, c.body().get())) {
					Post.report(player.getUUID(), Component.translatable("truce.jaymoskingdoms.word.habit", name, c.name()));
					return;
				}
			}
		}
		if (Assassins.contractedOn(server, player.getUUID())) {
			Post.report(player.getUUID(), Component.translatable("truce.jaymoskingdoms.word.blade", name));
		}
	}
}
