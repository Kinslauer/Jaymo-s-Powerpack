package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Promises come due when you rise (Andy's pick A5, after Fable III, and his answer q44, 2026-12-03). On the way to power
 * (made a lord of a realm, or with its people ready to rise against their tyrant, {@link Uprisings}), three of its leaders
 * each ask your word in return for their backing: the lord of one of its fiefs, a master of the capital's guilds (its most
 * skilled tradesman), and its priest, or the chief of a camp near it when it has no priest. Each comes up to you when you're
 * next near them (by day) and asks one thing that a court will one day judge ({@link Courts.Matter}): never double the
 * levy, never tax the guilds, never take the temple's plate. The asks are noted in your journal's People page.
 * <ul>
 * <li>Give your word and they back you (their hearts, and a fief's loyalty). Refuse and they cool.</li>
 * <li>Kept while you rule (the matter judged their way at your court): they're loyal, and warmer still.</li>
 * <li>Broken (judged the way you swore you wouldn't): it is malice, and they turn. A fief lord's fief rebels and goes its
 * own way; a guild master or priest packs up and leaves the realm (a priest denouncing you on the way, which sours
 * everyone); a camp chief's camp becomes the realm's rival.</li>
 * </ul>
 * Asks not made within {@link #ASK_DAYS} days lapse.
 */
final class RulePledges {
	static final int EVERY = 40;
	/** An ask is made this near (blocks), and lapses after this many days unmade. */
	static final double ASK_NEAR = 6.0;
	static final long ASK_DAYS = 10L;
	/** Hearts given and taken; a fief's loyalty (tension off) for a word given and a word kept; a broken word's malice. */
	static final int GIVEN_HEARTS = 10, REFUSED_HEARTS = -10, KEPT_HEARTS = 10;
	static final float GIVEN_LOYALTY = 15.0F, KEPT_LOYALTY = 10.0F, REBEL_TENSION = 60.0F, BROKEN_MALICE = 3.0F;
	/** What a priest's denouncing takes off everyone's mood. */
	static final int DENOUNCED_GLOOM = 2;
	/** A guild master is the capital's tradesman of at least this level. */
	static final int MASTER_LEVEL = 3;

	static final String OPEN = "open", ASKING = "asking", ASKED = "asked", KEPT = "kept", BROKEN = "broken", REFUSED = "refused";
	static final String FIEF = "fief", GUILD = "guild", PRIEST = "priest", CHIEF = "chief";

	/** What each kind of leader may ask: a matter and the way it must never go (0 kind, 1 hard). */
	private record Ask(String matter, int forbid) {
	}

	private static final List<Ask> FIEF_ASKS = List.of(new Ask("levy", 1), new Ask("militia", 0), new Ask("tolls", 1));
	private static final List<Ask> GUILD_ASKS = List.of(new Ask("guild_tax", 0), new Ask("tolls", 1), new Ask("roads", 1));
	private static final List<Ask> PRIEST_ASKS = List.of(new Ask("temple", 1), new Ask("orphans", 1), new Ask("gibbet", 1));
	private static final List<Ask> CHIEF_ASKS = List.of(new Ask("militia", 0), new Ask("levy", 1));

	/**
	 * A word asked or given: the realm, who (and as you know them), what kind of leader, their fief or camp (-1 for none),
	 * the matter and the way it mustn't go, its state ({@link #ASKING} until they've asked), and the day.
	 */
	record Pledge(int realm, UUID who, String name, String role, int home, String matter, int forbid, String status, long day) {
		static final Codec<Pledge> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Pledge::realm),
			UUIDUtil.STRING_CODEC.fieldOf("who").forGetter(Pledge::who),
			Codec.STRING.fieldOf("name").forGetter(Pledge::name),
			Codec.STRING.fieldOf("role").forGetter(Pledge::role),
			Codec.INT.optionalFieldOf("home", -1).forGetter(Pledge::home),
			Codec.STRING.fieldOf("matter").forGetter(Pledge::matter),
			Codec.INT.fieldOf("forbid").forGetter(Pledge::forbid),
			Codec.STRING.fieldOf("status").forGetter(Pledge::status),
			Codec.LONG.fieldOf("day").forGetter(Pledge::day)
		).apply(i, Pledge::new));

		Pledge with(String status, long day) {
			return new Pledge(realm, who, name, role, home, matter, forbid, status, day);
		}
	}

	static final AttachmentType<List<Pledge>> PLEDGES = AttachmentRegistry.create(JaymosKingdoms.id("rule_pledges"),
		builder -> builder.persistent(Pledge.CODEC.listOf()).copyOnDeath());

	private RulePledges() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					tick(player);
				}
			}
		});
	}

	private static List<Pledge> of(ServerPlayer player) {
		return player.getAttachedOrElse(PLEDGES, List.of());
	}

	private static void put(ServerPlayer player, List<Pledge> pledges) {
		player.setAttached(PLEDGES, List.copyOf(pledges));
	}

	/**
	 * {@code player} is on the way up in {@code realm} ({@code why}: {@code lord} or {@code rising}): its three leaders will
	 * each ask their word. Nothing if they've already been asked there.
	 */
	static void rising(MinecraftServer server, ServerPlayer player, Faction realm) {
		ServerLevel level = Factions.level(server);
		if (of(player).stream().anyMatch(p -> p.realm() == realm.id())) {
			return;
		}
		RandomSource random = level.getRandom();
		long day = Quests.day(level);
		List<Pledge> pledges = new ArrayList<>(of(player));
		// the lord of one of its fiefs
		for (Faction fief : Factions.all(server, FactionType.FIEFDOM)) {
			if (!fief.fallen() && fief.overlord() == realm.id() && fief.leader().isPresent()) {
				Ask a = FIEF_ASKS.get(random.nextInt(FIEF_ASKS.size()));
				pledges.add(new Pledge(realm.id(), fief.leader().get(), fief.name(), FIEF, fief.id(), a.matter(), a.forbid(), ASKING, day));
				break;
			}
		}
		// a master of its guilds: the most skilled tradesman of the capital
		Villager master = null, priest = null;
		for (Villager v : Villages.people(level, realm)) {
			if (v.isBaby() || Rulers.is(v) || McaCompat.isGuard(v)) {
				continue;
			}
			if (v.getVillagerData().profession().is(VillagerProfession.CLERIC) && priest == null) {
				priest = v;
			} else if (!v.getVillagerData().profession().is(VillagerProfession.NONE) && !v.getVillagerData().profession().is(VillagerProfession.NITWIT)
				&& v.getVillagerData().level() >= MASTER_LEVEL && (master == null || v.getVillagerData().level() > master.getVillagerData().level())) {
				master = v;
			}
		}
		if (master != null) {
			Ask a = GUILD_ASKS.get(random.nextInt(GUILD_ASKS.size()));
			pledges.add(new Pledge(realm.id(), master.getUUID(), master.getName().getString(), GUILD, -1, a.matter(), a.forbid(), ASKING, day));
		}
		// its priest, or else the chief of a camp near it
		if (priest != null) {
			Ask a = PRIEST_ASKS.get(random.nextInt(PRIEST_ASKS.size()));
			pledges.add(new Pledge(realm.id(), priest.getUUID(), priest.getName().getString(), PRIEST, -1, a.matter(), a.forbid(), ASKING, day));
		} else {
			Faction camp = null;
			double near = 600.0 * 600.0;
			for (Faction c : Factions.all(server, FactionType.BARBARIAN)) {
				double d = c.seat().distSqr(realm.seat());
				if (!c.fallen() && c.leader().isPresent() && d < near) {
					camp = c;
					near = d;
				}
			}
			if (camp != null) {
				Ask a = CHIEF_ASKS.get(random.nextInt(CHIEF_ASKS.size()));
				pledges.add(new Pledge(realm.id(), camp.leader().get(), camp.name(), CHIEF, camp.id(), a.matter(), a.forbid(), ASKING, day));
			}
		}
		put(player, pledges);
		for (Pledge p : pledges) {
			if (p.realm() == realm.id() && p.status().equals(ASKING)) {
				Crumbs.note(player, Crumbs.PEOPLE, "pledge:" + p.who(), who(p), Component.translatable("pledge.jaymoskingdoms.wants." + p.role(), realm.name()),
					null);
			}
		}
	}

	/** How the journal and the lines name {@code p}'s leader. */
	private static Component who(Pledge p) {
		return switch (p.role()) {
			case FIEF -> Component.translatable("pledge.jaymoskingdoms.who.fief", p.name());
			case CHIEF -> Component.translatable("pledge.jaymoskingdoms.who.chief", p.name());
			default -> Component.literal(p.name());
		};
	}

	/** Each leader with an ask still to make comes up to the player when they're near, by day. */
	private static void tick(ServerPlayer player) {
		List<Pledge> pledges = of(player);
		if (pledges.isEmpty() || !(player.level() instanceof ServerLevel level) || !Royals.daytime(level)) {
			return;
		}
		long day = Quests.day(level);
		boolean changed = false;
		List<Pledge> out = new ArrayList<>(pledges);
		for (int i = 0; i < out.size(); i++) {
			Pledge p = out.get(i);
			if (!p.status().equals(ASKING) && !p.status().equals(ASKED)) {
				continue;
			}
			if (day - p.day() > ASK_DAYS) {
				out.remove(i--);
				changed = true;
				continue;
			}
			if (p.status().equals(ASKED)) {
				continue;
			}
			if (level.getEntity(p.who()) instanceof LivingEntity leader && leader.isAlive() && leader.distanceTo(player) <= ASK_NEAR
				&& leader.hasLineOfSight(player) && (!(leader instanceof net.minecraft.world.entity.Mob m) || m.getTarget() == null)) {
				ask(level, player, leader, p);
				break;
			}
		}
		if (changed) {
			put(player, out);
		}
	}

	private static void ask(ServerLevel level, ServerPlayer player, LivingEntity leader, Pledge p) {
		Faction realm = Factions.get(level.getServer(), p.realm());
		if (realm == null) {
			return;
		}
		if (leader instanceof net.minecraft.world.entity.Mob m) {
			m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		Component words = Component.translatable("pledge.jaymoskingdoms.ask." + p.role() + "." + p.matter(), realm.name());
		Menus.ask(player, leader, words, List.of(
			Menus.Choice.of(Component.translatable("pledge.jaymoskingdoms.give"), pl -> answered(pl, leader, p, true)),
			Menus.Choice.of(Component.translatable("pledge.jaymoskingdoms.refuse"), pl -> answered(pl, leader, p, false))));
		// (asked once; a card never answered lapses with the rest)
		replace(player, p, p.with(ASKED, p.day()));
	}

	private static void answered(ServerPlayer player, LivingEntity leader, Pledge p, boolean given) {
		ServerLevel level = (ServerLevel) player.level();
		Pledge now = find(player, p);
		if (now == null || !now.status().equals(ASKED)) {
			return;
		}
		replace(player, now, now.with(given ? OPEN : REFUSED, Quests.day(level)));
		if (leader instanceof Villager v) {
			McaCompat.hearts(v, player, given ? GIVEN_HEARTS : REFUSED_HEARTS);
		}
		if (given && p.role().equals(FIEF)) {
			GreatWars.setTension(level.getServer(), p.home(), p.realm(),
				Math.max(0.0F, GreatWars.tension(level.getServer(), p.home(), p.realm()) - GIVEN_LOYALTY));
		}
		Speech.tell(level, leader, player, Component.translatable("pledge.jaymoskingdoms." + (given ? "thanks." : "cold.") + level.getRandom().nextInt(2)),
			Speech.GOLD);
		Crumbs.note(player, Crumbs.PEOPLE, "pledge:" + p.who(), who(p), Component.translatable("pledge.jaymoskingdoms." + (given ? "sworn." : "refused.")
			+ p.matter() + "." + p.forbid()), null);
	}

	/** The asked pledge as it stands (asked, not yet answered). */
	private static @Nullable Pledge find(ServerPlayer player, Pledge p) {
		for (Pledge x : of(player)) {
			if (x.realm() == p.realm() && x.who().equals(p.who()) && x.matter().equals(p.matter())) {
				return x;
			}
		}
		return null;
	}

	private static void replace(ServerPlayer player, Pledge was, Pledge now) {
		List<Pledge> out = new ArrayList<>(of(player));
		for (int i = 0; i < out.size(); i++) {
			Pledge x = out.get(i);
			if (x.realm() == was.realm() && x.who().equals(was.who()) && x.matter().equals(was.matter())) {
				out.set(i, now);
			}
		}
		put(player, out);
	}

	/** At their court ({@link Courts}), {@code player} judged {@code matter} the {@code choice} way: any word given on it is kept or broken. */
	static void judged(ServerPlayer player, int realm, String matter, int choice) {
		ServerLevel level = Factions.level(player.level().getServer());
		for (Pledge p : of(player)) {
			if (p.realm() != realm || !p.status().equals(OPEN) || !p.matter().equals(matter)) {
				continue;
			}
			boolean broken = choice == p.forbid();
			replace(player, p, p.with(broken ? BROKEN : KEPT, Quests.day(level)));
			Crumbs.note(player, Crumbs.PEOPLE, "pledge:" + p.who(), who(p), Component.translatable("pledge.jaymoskingdoms." + (broken ? "broke" : "kept")),
				null);
			if (broken) {
				broke(level, player, p);
			} else {
				kept(level, player, p);
			}
		}
	}

	private static void kept(ServerLevel level, ServerPlayer player, Pledge p) {
		if (level.getEntity(p.who()) instanceof Villager v) {
			McaCompat.hearts(v, player, KEPT_HEARTS);
		}
		if (p.role().equals(FIEF)) {
			GreatWars.setTension(level.getServer(), p.home(), p.realm(), Math.max(0.0F, GreatWars.tension(level.getServer(), p.home(), p.realm()) - KEPT_LOYALTY));
		}
	}

	/** A broken word: malice, and the leader turns. */
	private static void broke(ServerLevel level, ServerPlayer player, Pledge p) {
		MinecraftServer server = level.getServer();
		Karma.malice(player, BROKEN_MALICE, "broken_pledge");
		Faction realm = Factions.get(server, p.realm());
		if (realm == null) {
			return;
		}
		switch (p.role()) {
			case FIEF -> {
				Faction fief = Factions.get(server, p.home());
				if (fief != null && !fief.fallen() && fief.overlord() == realm.id()) {
					// (the fief rises and goes its own way)
					Factions.update(server, fief.id(), f -> f.withType(FactionType.KINGDOM).withOverlord(-1));
					Relations.set(server, fief.id(), realm.id(), Relation.RIVAL);
					GreatWars.setTension(server, fief.id(), realm.id(), REBEL_TENSION);
					Wars.syncRelations(server);
					KingdomEvents.announce(server, Component.translatable("pledge.jaymoskingdoms.rebelled", fief.name(), realm.name()).withStyle(ChatFormatting.RED));
				}
			}
			case CHIEF -> {
				Faction camp = Factions.get(server, p.home());
				if (camp != null && !camp.fallen()) {
					Relations.set(server, camp.id(), realm.id(), Relation.RIVAL);
					Wars.syncRelations(server);
				}
			}
			default -> {
				// (a guild master or priest packs up and goes; a priest denounces you first)
				if (level.getEntity(p.who()) instanceof Villager v && v.isAlive()) {
					Speech.say(level, v, Component.translatable("pledge.jaymoskingdoms.leaving." + p.role(), player.getDisplayName()), Speech.WHITE, 24.0);
					Faction to = elsewhere(server, realm);
					if (to != null) {
						Emigrants.sendTo(level, v, to, realm.name());
					}
				}
				if (p.role().equals(PRIEST)) {
					for (Villager v : Villages.people(level, realm)) {
						if (!v.isBaby()) {
							McaCompat.cheer(v, -DENOUNCED_GLOOM);
						}
					}
				}
			}
		}
	}

	/** The nearest other standing realm, for one leaving {@code realm}. */
	private static @Nullable Faction elsewhere(MinecraftServer server, Faction realm) {
		Faction best = null;
		double near = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			double d = f.seat().distSqr(realm.seat());
			if (f.id() != realm.id() && f.type().isRealm() && !f.fallen() && d < near) {
				best = f;
				near = d;
			}
		}
		return best;
	}
}
