package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.384, Andy's SevTech picks: "Reading the sky") Star charts, in Kingdoms' hands. Jaymo's Powers' pod flies only to worlds
 * whose chart the pilot has read. The floating islands' hermits ({@link Hermits}) and the stargazers (about one villager in
 * {@link GiftedFolk#STARGAZER_ODDS}, tagged {@link #STARGAZER}) sell the charts a player hasn't read, for silver coins: "Ask about
 * the stars" in MCA's menu ({@link #ANSWER}) opens a talk screen ({@link ZFighterFolk#ask}) with a few words about the sky and
 * the charts for sale, cheapest trip first (a hermit sells {@link Hermits#CHARTS_OFFERED}, a stargazer {@link #STARGAZER_OFFERED}).
 * A stargazer's words also go into the player's next Tidings ({@link Post#tidings}).
 * <p>
 * <b>Lights in the sky</b> ({@link #lights}): before a player has flown a pod of his own, a band of raiders' pods or a patrolman's
 * pod coming down near a town he is near is written up in his Tidings as a light that fell, or a stranger seen at dusk. Powers is
 * read by reflection only ({@code SkyApi}); without it nobody sells a chart and no light is seen.
 */
public final class StarFolk {
	/** MCA's {@code main} menu answer (our dialogue data): "Ask about the stars". */
	public static final String ANSWER = "jaymoskingdoms_stars";
	/** A stargazing villager's tag (rolled once, in {@link GiftedFolk#stargaze}). */
	public static final String STARGAZER = "jaymoskingdoms_stargazer";
	/** How many charts a stargazer has for sale at once (a hermit's is {@link Hermits#CHARTS_OFFERED}). */
	public static final int STARGAZER_OFFERED = 2;
	/** A chart's price in silver coins: the base, plus this much for each place down the cost order (the Pale Moon is first). */
	static final int PRICE_BASE = 6, PRICE_STEP = 4;
	/** Variants of each line in the lang file ({@code talk.jaymoskingdoms.stars.<hermit|stargazer>.<n>}, {@code news.jaymoskingdoms.sky.*}). */
	static final int TALK_LINES = 4, NEWS_LINES = 4;
	/** A stargazer's words go into a player's Tidings at most once in this long (ticks: a day). */
	static final long TELL_TICKS = 24000L;
	/** How often (ticks) the sky is watched for pods coming down; how near a town (blocks, from its seat) a pod is "near", and how near the player. */
	static final int WATCH_TICKS = 100;
	static final double POD_NEAR = 96.0, TOWN_NEAR = 160.0;
	/** Pods seen per player are remembered up to this many. */
	static final int REMEMBERED = 64;
	/** Powers' tags on pods: a raiders' band, and a patrolman's visit. */
	static final String RAIDER_TAG = "jaymospowers.raider", PATROL_TAG = "jaymospowers.patrol_pod";
	/** (0.7.387) A hermit trades Maw dust, the grit off the Maw's rim: this many pieces for this many silver coins (Powers' item, looked up by id). */
	static final int DUST_COUNT = 2, DUST_PRICE = 10;
	static final Identifier MAW_DUST = Identifier.fromNamespaceAndPath("jaymospowers", "maw_dust");
	/** A talk's colour (the stars' pale blue). */
	static final int COLOR = 0xB8C8FF;

	/** Who was told what, and when (game time): "villager/player" → when. */
	private static final Map<String, Long> TOLD = new HashMap<>();
	/** The pods each player has been told of. */
	private static final Map<UUID, Set<UUID>> SEEN = new HashMap<>();

	private static boolean looked;
	private static @Nullable MethodHandle unread, rank, sell, name, flights, hasStardust, hint;

	private StarFolk() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % WATCH_TICKS == 0) {
				lights(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TOLD.clear();
			SEEN.clear();
		});
	}

	// ---- Powers, by reflection ----------------------------------------------------------------------------------------

	private static boolean ready() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> api = Class.forName("com.jaymospowers.power.zfighter.sky.SkyApi");
					MethodHandles.Lookup lookup = MethodHandles.publicLookup();
					unread = lookup.findStatic(api, "unread", MethodType.methodType(List.class, ServerPlayer.class, int.class));
					rank = lookup.findStatic(api, "rank", MethodType.methodType(int.class, int.class));
					sell = lookup.findStatic(api, "sell", MethodType.methodType(boolean.class, ServerPlayer.class, int.class));
					name = lookup.findStatic(api, "name", MethodType.methodType(Component.class, int.class));
					flights = lookup.findStatic(api, "flights", MethodType.methodType(int.class, ServerPlayer.class));
					try {
						// (older Powers have no stardust: a stargazer then trades no hints)
						hasStardust = lookup.findStatic(api, "hasStardust", MethodType.methodType(boolean.class, ServerPlayer.class));
						hint = lookup.findStatic(api, "hint", MethodType.methodType(Component.class, ServerPlayer.class));
					} catch (ReflectiveOperationException | LinkageError e) {
						hasStardust = null;
						hint = null;
					}
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' star charts (older Powers?)", e);
					unread = null;
				}
			}
		}
		return unread != null;
	}

	@SuppressWarnings("unchecked")
	private static List<Integer> unread(ServerPlayer player, int count) {
		try {
			return ready() ? (List<Integer>)unread.invoke(player, count) : List.of();
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the star charts of {}", player.getName().getString(), e);
			return List.of();
		}
	}

	/** Whether {@code player} has a pinch of stardust to trade for a hint of the sky. */
	private static boolean hasStardust(ServerPlayer player) {
		try {
			return ready() && hasStardust != null && (boolean)hasStardust.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** One line of hint about the sky for a pinch of stardust, or null. */
	private static @Nullable Component hint(ServerPlayer player) {
		try {
			return ready() && hint != null ? (Component)hint.invoke(player) : null;
		} catch (Throwable e) {
			return null;
		}
	}

	private static int rank(int world) {
		try {
			return ready() ? (int)rank.invoke(world) : 0;
		} catch (Throwable e) {
			return 0;
		}
	}

	private static boolean sell(ServerPlayer player, int world) {
		try {
			return ready() && (boolean)sell.invoke(player, world);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't sell a star chart to {}", player.getName().getString(), e);
			return false;
		}
	}

	private static Component name(int world) {
		try {
			return ready() ? (Component)name.invoke(world) : Component.empty();
		} catch (Throwable e) {
			return Component.empty();
		}
	}

	private static int flights(ServerPlayer player) {
		try {
			return ready() ? (int)flights.invoke(player) : Integer.MAX_VALUE;
		} catch (Throwable e) {
			return Integer.MAX_VALUE;
		}
	}

	// ---- selling ------------------------------------------------------------------------------------------------------

	/** A chart's price in silver coins. */
	static int price(int world) {
		return PRICE_BASE + PRICE_STEP * rank(world);
	}

	/** Whether {@code e} is one who talks of the stars: a floating island's hermit, a stargazer, or an observatory's cartographer. */
	public static boolean is(@Nullable Entity e) {
		return SkyWatchers.who(e) != null;
	}

	/** "Ask about the stars" shows only on one who talks of them, and only with Powers' charts to talk of. */
	public static boolean canAsk(@Nullable Entity e) {
		return is(e) && ready();
	}

	/** (0.7.498) Whether the player can pay {@code count} of the unit in coin where they stand (foreign coin at its going rate less the cut). */
	private static boolean canPay(ServerPlayer player, int count) {
		return Money.canPay(player, Money.worth(count));
	}

	/** (0.7.498) Takes {@code count} of the unit in coin, all or nothing; true if it was paid. */
	private static boolean take(ServerPlayer player, int count) {
		return Money.charge(player, Money.worth(count));
	}

	/**
	 * "Ask about the stars": a few words about the sky, what they've seen up there ({@link SkyWatchers}), and the charts for sale on the talk
	 * screen. An observatory's cartographer sells none: they have the sky to talk of, and that's all.
	 */
	public static void talk(ServerPlayer player, LivingEntity speaker) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		boolean seen = SkyWord.ready();
		if (seen && SkyWatchers.who(speaker) == SkyWatchers.Who.SUMS) {
			SkyWatchers.open(player, speaker);
			return;
		}
		boolean hermit = Hermits.is(speaker);
		List<Integer> worlds = unread(player, hermit ? Hermits.CHARTS_OFFERED : STARGAZER_OFFERED);
		String kind = hermit ? "hermit" : "stargazer";
		Component words = Component.translatable("talk.jaymoskingdoms.stars." + kind + "." + level.getRandom().nextInt(TALK_LINES));
		if (!hermit) {
			tell(level, speaker, player);
		}
		Item dust = hermit ? dust() : Items.AIR;
		boolean hints = !hermit && hasStardust(player);
		if (worlds.isEmpty() && dust == Items.AIR && !hints && !seen) {
			ZFighterFolk.ask(player, speaker, Component.translatable("talk.jaymoskingdoms.stars.none"), List.of(Component.translatable("talk.jaymoskingdoms.stars.leave")),
				List.of(true), pick -> {
				});
			return;
		}
		if (worlds.isEmpty()) {
			words = Component.translatable("talk.jaymoskingdoms.stars.none");
		}
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		if (seen) {
			options.add(Component.translatable("talk.jaymoskingdoms.watch.q.up"));
			enabled.add(true);
		}
		for (int world : worlds) {
			options.add(Component.translatable("talk.jaymoskingdoms.stars.buy", name(world), Money.text(player, Money.worth(price(world)))));
			enabled.add(canPay(player, price(world)));
		}
		boolean sellsDust = dust != Items.AIR;
		if (sellsDust) {
			options.add(Component.translatable("talk.jaymoskingdoms.stars.dust", DUST_COUNT, Money.text(player, Money.worth(DUST_PRICE))));
			enabled.add(canPay(player, DUST_PRICE));
		}
		if (hints) {
			options.add(Component.translatable("talk.jaymoskingdoms.stars.hint"));
			enabled.add(true);
		}
		options.add(Component.translatable("talk.jaymoskingdoms.stars.leave"));
		enabled.add(true);
		ZFighterFolk.ask(player, speaker, words, options, enabled, picked -> {
			if (seen && picked == 0) {
				SkyWatchers.open(player, speaker);
				return;
			}
			int pick = seen ? picked - 1 : picked;
			if (hints && pick == worlds.size() + (sellsDust ? 1 : 0)) {
				// a pinch of stardust for a line of the sky
				Component line = hint(player);
				Speech.tell(level, speaker, player, line == null ? Component.translatable("talk.jaymoskingdoms.stars.hint_none") : line, COLOR);
				return;
			}
			if (sellsDust && pick == worlds.size()) {
				// (0.7.498) the dust is handed over only once the coin is taken
				if (!take(player, DUST_PRICE)) {
					Speech.tell(level, speaker, player, Component.translatable("talk.jaymoskingdoms.stars.short"), COLOR);
					return;
				}
				player.getInventory().placeItemBackInInventory(new ItemStack(dust, DUST_COUNT), net.minecraft.util.Prediction.SERVER_ONLY);
				level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
				Speech.tell(level, speaker, player, Component.translatable("talk.jaymoskingdoms.stars.dust_sold"), COLOR);
				return;
			}
			if (pick < 0 || pick >= worlds.size()) {
				return;
			}
			int world = worlds.get(pick);
			// (0.7.498) the coin is taken first (all or nothing) and given back if the chart can't be sold
			if (!take(player, price(world))) {
				Speech.tell(level, speaker, player, Component.translatable("talk.jaymoskingdoms.stars.short"), COLOR);
				return;
			}
			if (!sell(player, world)) {
				if (!player.hasInfiniteMaterials()) {
					Money.pay(player, Money.worth(price(world)));
				}
				Speech.tell(level, speaker, player, Component.translatable("talk.jaymoskingdoms.stars.known"), COLOR);
				return;
			}
			level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
			Speech.tell(level, speaker, player, Component.translatable("talk.jaymoskingdoms.stars.sold", name(world)), COLOR);
		});
	}

	/** Powers' Maw dust, or air without Powers. */
	private static Item dust() {
		return FabricLoader.getInstance().isModLoaded("jaymospowers") ? BuiltInRegistries.ITEM.getValue(MAW_DUST) : Items.AIR;
	}

	/** A stargazer's words about the sky go into {@code player}'s next Tidings (once a day for each of them). */
	private static void tell(ServerLevel level, LivingEntity speaker, ServerPlayer player) {
		String key = speaker.getUUID() + "/" + player.getUUID();
		long now = level.getGameTime();
		Long told = TOLD.get(key);
		if (told != null && now - told < TELL_TICKS) {
			return;
		}
		TOLD.put(key, now);
		Post.aside(player.getUUID(), Component.translatable("news.jaymoskingdoms.sky.gazer." + level.getRandom().nextInt(NEWS_LINES), speaker.getDisplayName()));
	}

	// ---- lights in the sky --------------------------------------------------------------------------------------------

	/**
	 * Every {@link #WATCH_TICKS}: a pod of raiders or of a patrolman that has come down within {@link #POD_NEAR} of the seat of a
	 * town a player is near ({@link #TOWN_NEAR}) is written into his Tidings, once for each pod, as long as he has never flown one.
	 */
	private static void lights(MinecraftServer server) {
		if (!ready()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		List<ServerPlayer> players = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && flights(player) == 0) {
				players.add(player);
			}
		}
		if (players.isEmpty()) {
			return;
		}
		for (Faction town : Factions.all(server)) {
			if (town.fallen() || town.type() == FactionType.BARBARIAN) {
				continue;
			}
			BlockPos seat = town.seat();
			List<ServerPlayer> near = new ArrayList<>();
			for (ServerPlayer player : players) {
				if (player.blockPosition().distSqr(seat) <= TOWN_NEAR * TOWN_NEAR) {
					near.add(player);
				}
			}
			if (near.isEmpty()) {
				continue;
			}
			for (Entity pod : level.getEntities((Entity)null, new AABB(seat).inflate(POD_NEAR, 64.0, POD_NEAR), e -> isPod(e))) {
				boolean raiders = pod.entityTags().contains(RAIDER_TAG);
				for (ServerPlayer player : near) {
					Set<UUID> seen = SEEN.computeIfAbsent(player.getUUID(), id -> new HashSet<>());
					if (seen.size() >= REMEMBERED) {
						seen.clear();
					}
					if (seen.add(pod.getUUID())) {
						// ((0.7.494) raiders falling on a town are great news, for a roost-keeper; a patrolman setting down is a passing sight)
						Component line = Component.translatable("news.jaymoskingdoms.sky." + (raiders ? "raiders." : "patrol.")
							+ level.getRandom().nextInt(NEWS_LINES), town.name());
						if (raiders) {
							Post.tidings(player.getUUID(), line);
						} else {
							Post.aside(player.getUUID(), line);
						}
					}
				}
			}
		}
	}

	/** One of Powers' space pods, of a raiders' band or a patrolman's visit. */
	private static boolean isPod(Entity e) {
		return (e.entityTags().contains(RAIDER_TAG) || e.entityTags().contains(PATROL_TAG))
			&& BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("space_pod");
	}
}
