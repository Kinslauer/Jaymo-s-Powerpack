package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.Monsters;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Telling news (Andy's pick C1, after Fable's gossip). What you've seen and done is news you carry: a monster of legend
 * seen, a tale you saw to its end, a ruler fallen, a killing you saw, a war declared. Tell it on the hail wheel
 * ({@link Hails.Act#TELL_NEWS}). Andy's answer: it counts only fresh (under {@link #FRESH} ticks, three days) and not yet
 * known in that town; then it's worth hearts, and the whole town knows it from then. You can make something up instead:
 * a lie (malice, Karma), a heart now and three gone when it's found out a day or two later.
 */
public final class News {
	/** News stays fresh this long (ticks: three days). */
	static final long FRESH = 24000L * 3;
	/** How many pieces of news a player carries (the oldest go). */
	static final int CARRIED = 16;
	/** Hearts for fresh news, for a made-up tale now, and lost when it's found out. */
	static final int NEW_HEARTS = 2, LIE_HEARTS = 1, FOUND_OUT_HEARTS = 3;
	/** A lie is found out this long after, at the soonest, and up to this much later (ticks). */
	static final int FOUND_OUT_AFTER = 24000, FOUND_OUT_SPREAD = 24000;
	/** How far a monster of legend is seen, a ruler's fall and a killing (blocks). */
	static final double MONSTER_SEEN = 48.0, RULER_SEEN = 128.0, KILLING_SEEN = 24.0;
	/** How many pieces of news are offered at once. */
	static final int OFFERED = 4;
	static final int LINES = 3;

	/** A piece of news: what it is (the same for everyone who has it), its words, and when it happened. */
	record Item(String id, String key, String a, String b, long at) {
		static final Codec<Item> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Item::id),
			Codec.STRING.fieldOf("key").forGetter(Item::key),
			Codec.STRING.optionalFieldOf("a", "").forGetter(Item::a),
			Codec.STRING.optionalFieldOf("b", "").forGetter(Item::b),
			Codec.LONG.fieldOf("at").forGetter(Item::at)).apply(i, Item::new));

		Component words() {
			return Component.translatable("news.jaymoskingdoms.item." + this.key, part(this.a), part(this.b));
		}

		/** A name kept as text, or a translation key kept as {@code #key}. */
		private static Component part(String s) {
			return s.startsWith("#") ? Component.translatable(s.substring(1)) : Component.literal(s);
		}
	}

	/** On a player: the news they carry, newest last. Saved, kept through death. */
	static final AttachmentType<List<Item>> CARRYING = AttachmentRegistry.create(JaymosKingdoms.id("news"),
		builder -> builder.persistent(Item.CODEC.listOf()).copyOnDeath());

	/** A realm's id → the news its people know. Not kept (a restart forgets; news goes stale in three days anyway). */
	private static final Map<Integer, Set<String>> KNOWN = new HashMap<>();

	/** A lie told: to whom, by whom, when it comes out. */
	private record Lie(UUID who, UUID player, long outAt) {
	}

	private static final List<Lie> LIES = new ArrayList<>();
	/** Monster type + player → the day they last carried news of it. */
	private static final Map<String, Long> SEEN = new HashMap<>();

	private News() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(News::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			if (Rulers.is(entity)) {
				// a ruler fallen
				Faction f = Theft.lawAt(level, entity.blockPosition());
				String id = "ruler:" + entity.getUUID();
				for (ServerPlayer p : level.getPlayers(p -> p.distanceTo(entity) <= RULER_SEEN)) {
					carry(p, new Item(id, "ruler", named(entity), f == null ? "" : f.name(), level.getGameTime()));
				}
				known(f, id);
			} else if ((entity instanceof Villager || entity instanceof Folk) && !entity.isBaby() && source.getEntity() instanceof LivingEntity killer
				&& killer != entity) {
				// a killing seen (your own isn't news you'd tell)
				Faction f = Theft.lawAt(level, entity.blockPosition());
				String id = "killing:" + entity.getUUID();
				for (ServerPlayer p : level.getPlayers(p -> p != killer && p.distanceTo(entity) <= KILLING_SEEN && p.hasLineOfSight(entity))) {
					carry(p, new Item(id, "killing", named(entity), named(killer), level.getGameTime()));
				}
				known(f, id);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KNOWN.clear();
			LIES.clear();
			SEEN.clear();
		});
	}

	/** What {@code e} goes by in the telling: a player's character name, anyone else's name. */
	private static String named(net.minecraft.world.entity.Entity e) {
		return (e instanceof ServerPlayer p ? Post.nameOf(p) : e.getName()).getString();
	}

	/** {@code player} carries {@code item} now (once). */
	private static void carry(ServerPlayer player, Item item) {
		List<Item> list = new ArrayList<>(player.getAttachedOrElse(CARRYING, List.of()));
		for (Item i : list) {
			if (i.id.equals(item.id)) {
				return;
			}
		}
		list.add(item);
		while (list.size() > CARRIED) {
			list.removeFirst();
		}
		player.setAttached(CARRYING, list);
	}

	private static void known(@Nullable Faction f, String id) {
		if (f != null) {
			KNOWN.computeIfAbsent(f.id(), k -> new HashSet<>()).add(id);
		}
	}

	// ---- where news comes from ------------------------------------------------------------------------------------------

	/** (From {@link Wars#declare}) war declared: everyone hears, and the two realms know it already. */
	static void war(MinecraftServer server, Faction a, Faction d) {
		long now = server.overworld().getGameTime();
		String id = "war:" + a.id() + ":" + d.id() + ":" + now / 24000L;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			carry(p, new Item(id, "war", a.name(), d.name(), now));
		}
		known(a, id);
		known(d, id);
	}

	/** (From {@link RealmLaws#set}) {@code realm} has taken up {@code law}. */
	static void law(MinecraftServer server, Faction realm, RealmLaws.Law law) {
		long now = server.overworld().getGameTime();
		String id = "law:" + realm.id() + ":" + law.key() + ":" + now / 24000L;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			carry(p, new Item(id, "law_" + law.key(), realm.name(), "", now));
		}
		known(realm, id);
	}

	/** (From {@link Tales}' ending) {@code player} saw tale {@code title} to its end. */
	static void tale(ServerPlayer player, String title, String id) {
		carry(player, new Item("tale:" + player.getUUID() + ":" + id, "tale", title, "", player.level().getGameTime()));
	}

	/** Monsters of legend seen. */
	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 40L == 0L) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isSpectator()) {
					continue;
				}
				ServerLevel level = player.level();
				for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(MONSTER_SEEN),
					m -> m.isAlive() && Monsters.legend(m.getType()))) {
					String type = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString();
					long day = now / 24000L;
					String key = type + "|" + player.getUUID();
					Long was = SEEN.get(key);
					if (was != null && was == day || !player.hasLineOfSight(m)) {
						continue;
					}
					SEEN.put(key, day);
					String id = "monster:" + type + ":" + day;
					carry(player, new Item(id, "monster", "#" + m.getType().getDescriptionId(), "", now));
					known(Theft.lawAt(level, m.blockPosition()), id);
				}
			}
		}
		if (now % 100L != 0L || LIES.isEmpty()) {
			return;
		}
		// lies found out, when the liar is next near
		for (Iterator<Lie> it = LIES.iterator(); it.hasNext();) {
			Lie l = it.next();
			if (now < l.outAt) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(l.player);
			if (player == null || !(player.level().getEntity(l.who) instanceof Villager v)) {
				if (now - l.outAt > FRESH) {
					it.remove();
				}
				continue;
			}
			if (!v.isAlive()) {
				it.remove();
				continue;
			}
			if (v.distanceTo(player) > 16.0F || !v.hasLineOfSight(player) || v.isSleeping()) {
				continue;
			}
			it.remove();
			ServerLevel level = player.level();
			Speech.sayTo(level, v, player, Component.translatable("news.jaymoskingdoms.found_out." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
			McaCompat.hearts(v, player, -FOUND_OUT_HEARTS);
			Hails.nudge(v, player, 1.5F);
			if (Recollections.rememberer(v)) {
				Recollections.remember(v, player, Recollections.Kind.LIED, Component.empty());
			}
		}
	}

	// ---- telling it -------------------------------------------------------------------------------------------------------

	/** Tell news is offered: to a grown villager of MCA's in a realm's town. */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		return who instanceof Villager v && !v.isBaby() && McaCompat.isMca(v) && Theft.lawAt(player.level(), v.blockPosition()) != null;
	}

	/** The hail wheel's Tell news: what you carry, freshest first, or something made up. */
	static void tell(ServerLevel level, ServerPlayer player, Villager v) {
		long now = level.getGameTime();
		List<Item> carried = new ArrayList<>(player.getAttachedOrElse(CARRYING, List.of()));
		carried.sort(Comparator.comparingLong(Item::at).reversed());
		List<Menus.Choice> choices = new ArrayList<>();
		for (Item item : carried) {
			if (choices.size() >= OFFERED) {
				break;
			}
			choices.add(Menus.Choice.of(SaidLines.as(item.words(), Component.translatable("news.jaymoskingdoms.tell", item.words())), p -> told(p, v, item)));
		}
		choices.add(Menus.Choice.of(Component.translatable("news.jaymoskingdoms.make_up"), p -> lie(p, v)));
		choices.add(Menus.Choice.of(Component.translatable("news.jaymoskingdoms.never_mind"), p -> {
		}));
		Menus.ask(player, v, Component.translatable("news.jaymoskingdoms.what." + level.getRandom().nextInt(LINES)), choices);
	}

	/** {@code player} told {@code v} {@code item}. */
	private static void told(ServerPlayer player, Villager v, Item item) {
		ServerLevel level = player.level();
		if (!v.isAlive() || v.distanceTo(player) > Hails.RANGE + Hails.SLACK) {
			return;
		}
		Faction f = Theft.lawAt(level, v.blockPosition());
		int n = level.getRandom().nextInt(LINES);
		if (level.getGameTime() - item.at > FRESH) {
			Speech.sayTo(level, v, player, Component.translatable("news.jaymoskingdoms.stale." + n), Speech.WHITE);
			return;
		}
		if (f != null && KNOWN.getOrDefault(f.id(), Set.of()).contains(item.id)) {
			Speech.sayTo(level, v, player, Component.translatable("news.jaymoskingdoms.heard." + n), Speech.WHITE);
			return;
		}
		known(f, item.id);
		Speech.sayTo(level, v, player, Component.translatable("news.jaymoskingdoms.new." + item.key + "." + n), Speech.WHITE);
		McaCompat.hearts(v, player, NEW_HEARTS);
	}

	/** {@code player} made something up for {@code v}: a lie, which will come out. */
	private static void lie(ServerPlayer player, Villager v) {
		ServerLevel level = player.level();
		if (!v.isAlive()) {
			return;
		}
		Speech.say(level, player, Component.translatable("news.jaymoskingdoms.made_up." + level.getRandom().nextInt(LINES)), Speech.WHITE, 8.0);
		Speech.sayTo(level, v, player, Component.translatable("news.jaymoskingdoms.believed." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		McaCompat.hearts(v, player, LIE_HEARTS);
		Karma.malice(player, Karma.LIE, "news_lie");
		LIES.add(new Lie(v.getUUID(), player.getUUID(), level.getGameTime() + FOUND_OUT_AFTER + level.getRandom().nextInt(FOUND_OUT_SPREAD)));
	}

	/** (Client words) what {@code player} carries, for nothing but its count: whether there's anything to tell. */
	static boolean carries(Player player) {
		return !player.getAttachedOrElse(CARRYING, List.of()).isEmpty();
	}
}
