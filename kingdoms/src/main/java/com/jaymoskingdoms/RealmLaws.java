package com.jaymoskingdoms;

import com.jaymoskingdoms.spared.SparedBook;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The two laws of the Spared ({@link com.jaymoskingdoms.spared.SparedLaw}), taken up at home. Somebody who's been there can tell a ruler how
 * either half of it deals with its gifted, and a ruler may like the sound of it (Andy's divided land picks: "a ruler at home can take up
 * either law").
 * <ul>
 * <li><b>Hearing of it</b> ({@link #tell}): a ruler takes up at once the law that suits their temper and their own blood ({@link #lean}), or
 * either of them on the word of somebody they think well enough of ({@link #SWAY}). A realm near one that has a law may take one up by
 * itself ({@link #CATCHES} a day). A player who rules decides for their own ({@link #choose}).</li>
 * <li><b>The Roll at home</b>: the watch asks a gifted stranger's name for the list ({@link #asks}). Its gifted are called up with its army
 * ({@link #army}), and fewer of them care to live there.</li>
 * <li><b>The two rules at home</b>: the gifted live openly and more of them come. A gifted player who kills one of its people who had no
 * gift is thought far less of ({@link #killed}).</li>
 * <li><b>Realms that disagree</b> grow tenser by the day ({@link #tension}, in {@link GreatWars}), and may go to war over it as over
 * anything else. Two with the same law get on a little better.</li>
 * </ul>
 * A law is its head realm's, for every fief under it. Kept with the Overworld.
 */
final class RealmLaws {
	/** The two laws, or neither. */
	enum Law {
		NONE, ROLL, RULES;

		static Law of(int i) {
			return i > 0 && i < values().length ? values()[i] : NONE;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		Component named() {
			return Component.translatable("law.jaymoskingdoms." + this.key());
		}
	}

	// ---- tuning ----
	/** How well a ruler has to think of somebody to take up a law that isn't to their taste, and how many days they won't hear of it again. */
	static final int SWAY = 60, AGAIN_DAYS = 5;
	/** A day's chance that a realm near one with a law takes one up itself, and how near that is (blocks). */
	static final float CATCHES = 0.04F;
	static final double NEAR = 2500.0;
	/** What a day of disagreeing adds between two realms, and what agreeing takes off. */
	static final float APART = 4.0F, ALIKE = 1.0F;
	/** Under the Roll the realm's army is this many hundredths bigger. */
	static final int CALLED_UP = 10;
	/** How much likelier somebody is to be gifted under each law. */
	static final float ROLL_ODDS = 0.7F, RULES_ODDS = 1.8F;
	/** What signing, refusing and killing one of the giftless do to your name, and how many days before a refusal is asked about again. */
	static final int SIGNED = 5, REFUSED = -15, SLEW = -40;
	static final long REFUSED_DAYS = 3L;
	/** How near one of the watch asks, and how often it's looked at (ticks). */
	static final double ASKS_NEAR = 7.0;
	private static final int EVERY = 40;
	private static final double HEARS = 16.0;

	/** Realm → its law; "h" and the realm → the day its ruler last made up their mind. */
	static final AttachmentType<Map<String, Integer>> LAWS = AttachmentRegistry.create(JaymosKingdoms.id("realm_laws"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** Per player: realm → 0 for signed, else the day (from 1) they were last asked. */
	static final AttachmentType<Map<String, Integer>> ROLLS = AttachmentRegistry.create(JaymosKingdoms.id("realm_rolls"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private static long lastDay = -1L;

	private RealmLaws() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RealmLaws::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (source.getEntity() instanceof ServerPlayer killer && dead instanceof Villager) {
				killed(killer, dead);
			}
		});
	}

	// ---- which law -------------------------------------------------------------------------------------------------------

	private static Map<String, Integer> book(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(LAWS, Map.of());
	}

	private static String key(MinecraftServer server, Faction f) {
		return Integer.toString(Treaties.head(server, f).id());
	}

	/** {@code f}'s law (its head realm's). */
	static Law of(MinecraftServer server, @Nullable Faction f) {
		return f == null ? Law.NONE : Law.of(book(server).getOrDefault(key(server, f), 0));
	}

	/** {@code f}'s head realm lives by {@code law} from now on. The word gets about, unless nothing changed. */
	static void set(MinecraftServer server, Faction f, Law law) {
		Faction head = Treaties.head(server, f);
		boolean news = of(server, head) != law;
		Map<String, Integer> now = new HashMap<>(book(server));
		now.put(Integer.toString(head.id()), law.ordinal());
		now.put("h" + head.id(), (int)Production.day(server));
		server.overworld().setAttached(LAWS, Map.copyOf(now));
		if (news && law != Law.NONE) {
			News.law(server, head, law);
			JaymosKingdoms.LOGGER.info("{} lives by {} now", head.name(), law.key());
		}
	}

	/** Which of the two would suit {@code f}'s ruler. The gifted don't put themselves on a list. */
	static Law lean(Faction f, @Nullable LivingEntity ruler) {
		if (ruler != null && PowersCompat.gift(ruler) != null) {
			return Law.RULES;
		}
		Tempers.Temper t = Tempers.of(f);
		return t == Tempers.Temper.TYRANT || t == Tempers.Temper.PARANOID || t == Tempers.Temper.WARLORD || t == Tempers.Temper.PURIST ? Law.ROLL
			: t == null ? (f.id() % 2 == 0 ? Law.ROLL : Law.RULES) : Law.RULES;
	}

	/** Two realms' laws, in a day's {@link GreatWars tension}. */
	static float tension(MinecraftServer server, Faction a, Faction b) {
		Law x = of(server, a), y = of(server, b);
		return x == Law.NONE || y == Law.NONE ? 0.0F : x == y ? -ALIKE : APART;
	}

	/** {@code army} strong, with a realm's gifted called up if it keeps a list of them. */
	static int army(MinecraftServer server, int principal, int army) {
		return of(server, Factions.get(server, principal)) == Law.ROLL ? army + army * CALLED_UP / 100 : army;
	}

	private static Law at(ServerLevel level, LivingEntity mob) {
		return book(level.getServer()).isEmpty() ? Law.NONE : of(level.getServer(), Factions.around(level.getServer(), level, mob.blockPosition(), Villages.VILLAGE_RADIUS));
	}

	/** How much likelier than most {@code mob} is to come of age gifted, where they live. */
	static float odds(ServerLevel level, LivingEntity mob) {
		return switch (at(level, mob)) {
			case ROLL -> ROLL_ODDS;
			case RULES -> RULES_ODDS;
			default -> 1.0F;
		};
	}

	/** Whether nobody where {@code mob} lives has any cause to hide a gift. */
	static boolean openly(ServerLevel level, LivingEntity mob) {
		return at(level, mob) == Law.RULES;
	}

	// ---- talk ------------------------------------------------------------------------------------------------------------

	/** Whether {@code player} can talk to {@code speaker} of {@code f} about it: they rule there, or have been to the Spared and it's the ruler. */
	static boolean canTalk(ServerPlayer player, LivingEntity speaker, @Nullable Faction f) {
		return f != null && !f.fallen() && f.type().isRealm() && (rules(player, f) || Rulers.is(speaker) && SparedBook.been(player));
	}

	private static boolean rules(ServerPlayer player, Faction f) {
		MinecraftServer server = player.level().getServer();
		return Crowns.rules(server, Treaties.head(server, f), player.getUUID());
	}

	static void open(ServerPlayer player, LivingEntity speaker, Faction f) {
		if (rules(player, f)) {
			choose(player, speaker, f);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (Law law : List.of(Law.ROLL, Law.RULES)) {
			choices.add(Menus.Choice.of(Component.translatable("law.jaymoskingdoms.tell." + law.key()), of(player.level().getServer(), f) != law, p -> tell(p, speaker, f, law)));
		}
		choices.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.errands.leave"), p -> {
		}));
		Law now = of(player.level().getServer(), f);
		Menus.ask(player, speaker, Component.translatable("law.jaymoskingdoms.hears." + now.key()), choices);
	}

	/** {@code player}, who rules {@code f}, says what law it lives by. */
	private static void choose(ServerPlayer player, LivingEntity speaker, Faction f) {
		Law now = of(player.level().getServer(), f);
		List<Menus.Choice> choices = new ArrayList<>();
		for (Law law : Law.values()) {
			choices.add(Menus.Choice.of(Component.translatable("law.jaymoskingdoms.choose." + law.key()), law != now, p -> {
				if (rules(p, f)) {
					set(p.level().getServer(), f, law);
					Speech.say(p.level(), speaker, Component.translatable("law.jaymoskingdoms.chosen." + law.key()), Speech.GOLD, HEARS);
				}
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.errands.leave"), p -> {
		}));
		Menus.ask(player, speaker, Component.translatable("law.jaymoskingdoms.choose", now.named()), choices);
	}

	/** {@code player} tells {@code f}'s ruler about {@code law}. Whether they took it up. */
	static boolean tell(ServerPlayer player, LivingEntity ruler, Faction f, Law law) {
		MinecraftServer server = player.level().getServer();
		Integer decided = book(server).get("h" + key(server, f));
		String said;
		boolean takes = false;
		if (decided != null && Production.day(server) - decided < AGAIN_DAYS) {
			said = "decided";
		} else {
			takes = lean(f, ruler) == law || Reputation.get(player, f.id()) >= SWAY;
			said = takes ? "takes." + law.key() : "no." + law.key();
			set(server, f, takes ? law : of(server, f));
		}
		Speech.say(player.level(), ruler, Component.translatable("law.jaymoskingdoms." + said), takes ? Speech.GOLD : Speech.WHITE, HEARS);
		return takes;
	}

	// ---- the day, the watch, the dead ------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || book(server).isEmpty()) {
			return;
		}
		long day = Production.day(server);
		if (day != lastDay) {
			lastDay = day;
			dawn(server);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			asks(player, (int)day + 1);
		}
	}

	/** A realm near one with a law may take one up. */
	private static void dawn(MinecraftServer server) {
		List<Faction> heads = Wars.heads(server);
		for (Faction f : heads) {
			if (f.fallen() || of(server, f) != Law.NONE || book(server).containsKey("h" + f.id()) || Crowns.sovereign(server, f) != null
				|| server.overworld().getRandom().nextFloat() >= CATCHES) {
				continue;
			}
			if (heads.stream().anyMatch(o -> o.id() != f.id() && of(server, o) != Law.NONE && Raids.horizontal(o.seat(), f.seat()) < NEAR * NEAR)) {
				set(server, f, lean(f, null));
			}
		}
	}

	/** One of the watch of a realm that keeps the Roll asks a gifted stranger to put their name on it. */
	private static void asks(ServerPlayer player, int day) {
		if (!player.isAlive() || player.isSpectator() || player.isCreative() || PowersCompat.power(player) == null || PrivateWords.busy(player.getUUID())
			|| Approaches.engaged(player.getUUID()) || Approaches.unreachable(player) || Approaches.fighting(player)) {
			return;
		}
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Faction f = Factions.around(server, level, player.blockPosition(), Villages.VILLAGE_RADIUS);
		if (f == null || f.fallen() || of(server, f) != Law.ROLL || rules(player, f)) {
			return;
		}
		String key = key(server, f);
		Integer asked = player.getAttachedOrElse(ROLLS, Map.of()).get(key);
		if (asked != null && (asked == 0 || day - asked < REFUSED_DAYS)) {
			return;
		}
		PathfinderMob guard = null;
		for (Worker w : Workers.near(level, player.getBoundingBox().inflate(ASKS_NEAR), w -> w.role() == Folk.GUARD && w.factionId() == f.id())) {
			if (w.mob().getTarget() == null && !w.mob().isSleeping() && w.mob().hasLineOfSight(player)) {
				guard = w.mob();
				break;
			}
		}
		if (guard == null) {
			return;
		}
		PathfinderMob asking = guard;
		put(player, key, day);
		asking.getNavigation().stop();
		asking.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Menus.ask(player, asking, Component.translatable("law.jaymoskingdoms.watch.asks", f.name()), List.of(
			Menus.Choice.of(Component.translatable("law.jaymoskingdoms.watch.sign"), p -> answer(p, asking, f, true)),
			Menus.Choice.of(Component.translatable("law.jaymoskingdoms.watch.refuse"), p -> answer(p, asking, f, false))));
	}

	static void answer(ServerPlayer player, LivingEntity guard, Faction f, boolean signs) {
		if (signs) {
			put(player, key(player.level().getServer(), f), 0);
		}
		Reputation.change(player, f, signs ? SIGNED : REFUSED);
		Speech.say(player.level(), guard, Component.translatable("law.jaymoskingdoms.watch." + (signs ? "signed" : "refused")), signs ? Speech.WHITE : Speech.YELLOW, HEARS);
	}

	private static void put(ServerPlayer player, String realm, int what) {
		Map<String, Integer> now = new HashMap<>(player.getAttachedOrElse(ROLLS, Map.of()));
		now.put(realm, what);
		player.setAttached(ROLLS, Map.copyOf(now));
	}

	/** Whether {@code player}'s name is on {@code f}'s list. */
	static boolean signed(ServerPlayer player, Faction f) {
		return Integer.valueOf(0).equals(player.getAttachedOrElse(ROLLS, Map.of()).get(key(player.level().getServer(), f)));
	}

	/** A gifted player has killed {@code dead}: where the two rules hold, that's the first of them broken if the dead had no gift. */
	private static void killed(ServerPlayer killer, LivingEntity dead) {
		ServerLevel level = killer.level();
		if (at(level, dead) != Law.RULES || PowersCompat.power(killer) == null || PowersCompat.gift(dead) != null) {
			return;
		}
		Faction f = Factions.around(level.getServer(), level, dead.blockPosition(), Villages.VILLAGE_RADIUS);
		if (f != null) {
			Reputation.change(killer, f, SLEW);
			killer.sendOverlayMessage(Component.translatable("law.jaymoskingdoms.rules.broken", f.name()).withColor(Speech.RED));
		}
	}
}
