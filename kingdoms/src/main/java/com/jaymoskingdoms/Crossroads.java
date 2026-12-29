package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Crossroads (Andy's pick, 2026-12-27: stage the big choices there are, "and write new ones ... whose people turn up again
 * later because of what you did"). Six people come up to you on the road, once each, with something only you can settle, in
 * a {@link StoryScenes scene} of its own: a farmer whose debt is called in, a soldier who ran, a parent whose child's
 * medicine you've been sold, two old enemies and one blade, a family held at a toll, a gravedigger with a dead man's ring.
 * You can do right by them, walk on, or do well out of it; the replies that weigh are tinted ({@link Weighs}).
 *
 * <p>If you chose, somebody comes back about it some days later ({@link #BACK}): the same person, looking as they did (the
 * body is kept, {@link Due#body}), or whoever they left behind. One you helped has something for you. One you wronged only
 * has something to say, and the town they say it in thinks the less of you. A new life ({@link #bornAnew}) owes nobody.
 */
final class Crossroads {
	/** One of the six: who comes, what you get for the cruel way (whole coins) and its weight, and what a grateful one brings. */
	enum Road {
		DEBT(VillagerProfession.FARMER, 2, 5.0F, false, false, Items.GOLDEN_CARROT, 4),
		DESERTER(VillagerProfession.NONE, 3, 5.0F, false, true, Items.SPYGLASS, 1),
		DOSE(VillagerProfession.SHEPHERD, 4, 5.0F, false, false, Items.POPPY, 1),
		GRUDGE(VillagerProfession.NITWIT, 3, 8.0F, false, true, Items.PUMPKIN_PIE, 6),
		TOLL(VillagerProfession.MASON, 2, 5.0F, false, false, Items.HONEY_BOTTLE, 3),
		RING(VillagerProfession.NITWIT, 3, 5.0F, true, true, Items.GOLD_NUGGET, 9);

		final ResourceKey<VillagerProfession> trade;
		final int coins;
		final float cruel;
		/** Whether somebody else comes back about it: after the kind way, after the cruel one. */
		final boolean kinKind, kinCruel;
		final Item gift;
		final int gifts;

		Road(ResourceKey<VillagerProfession> trade, int coins, float cruel, boolean kinKind, boolean kinCruel, Item gift, int gifts) {
			this.trade = trade;
			this.coins = coins;
			this.cruel = cruel;
			this.kinKind = kinKind;
			this.kinCruel = kinCruel;
			this.gift = gift;
			this.gifts = gifts;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		static @Nullable Road of(String key) {
			for (Road r : values()) {
				if (r.key().equals(key)) {
					return r;
				}
			}
			return null;
		}
	}

	/** What the debt and the toll cost to settle (whole coins), as their scenes' replies say ({@code coins}). */
	static final int DEBT = 3, TOLL = 2;
	/** Karma for the kind way. */
	static final float KIND = 4.0F;
	/** The first comes this long after you join, the rest this far apart (ticks), up to as much again. */
	private static final int FIRST = 20 * 60 * 25, EVERY = 20 * 60 * 45;
	/** Somebody comes back this long after (ticks), up to as much again. */
	static final long BACK = 72000L;
	/** They set out this far from you, give up after this long, are gone this long after it's over, and try again after this long (ticks). */
	private static final int FROM = 16;
	private static final long WAIT = 20L * 90, LEAVE = 20L * 25;
	private static final long AGAIN = 6000L;
	private static final double TALK = 4.0;
	/** They stop this far ahead of you (blocks), and give up getting round in front of you after this many steps (half seconds) beside you. */
	private static final double AHEAD = 2.5;
	private static final int ROUND = 8;
	private static final int REPUTATION = -3;
	static final String TAG = "jaymoskingdoms.crossroads";

	/** Someone who'll be back about {@code road}: how it went, when, and their body ({@code body} empty: somebody else comes). */
	record Due(String road, boolean kind, long at, CompoundTag body) {
		static final Codec<Due> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("road").forGetter(Due::road),
				Codec.BOOL.fieldOf("kind").forGetter(Due::kind),
				Codec.LONG.fieldOf("at").forGetter(Due::at),
				CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Due::body))
			.apply(i, Due::new));
	}

	/** The roads a player has met, and who's still to come back. */
	record Past(List<String> met, List<Due> due) {
		static final Past NONE = new Past(List.of(), List.of());
		static final Codec<Past> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().optionalFieldOf("met", List.of()).forGetter(Past::met),
				Due.CODEC.listOf().optionalFieldOf("due", List.of()).forGetter(Past::due))
			.apply(i, Past::new));
	}

	static final AttachmentType<Past> PAST = AttachmentRegistry.create(JaymosKingdoms.id("crossroads"), b -> b.persistent(Past.CODEC).copyOnDeath());

	/** Somebody on their way to a player, or in their scene. */
	private static final class Live {
		final Road road;
		final @Nullable Due due;
		final ServerLevel level;
		final UUID who;
		final long until;
		boolean met, chosen;
		/** Steps spent near the player but not yet in front of them. */
		int beside;

		Live(Road road, @Nullable Due due, ServerLevel level, UUID who, long until) {
			this.road = road;
			this.due = due;
			this.level = level;
			this.who = who;
			this.until = until;
		}
	}

	private record Leaving(ServerLevel level, UUID who, long at) {
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final List<Leaving> LEAVING = new ArrayList<>();
	/** The one being brought in just now, before they're in {@link #LIVE}. */
	private static @Nullable Entity coming;

	private Crossroads() {
	}

	static void register() {
		for (Road r : Road.values()) {
			StoryScenes.outcome("cross." + r.key() + ".kind", (player, playing) -> chose(player, r, true));
			StoryScenes.outcome("cross." + r.key() + ".cruel", (player, playing) -> chose(player, r, false));
			StoryScenes.outcome("cross." + r.key() + ".back", (player, playing) -> back(player, r));
		}
		ServerTickEvents.END_SERVER_TICK.register(Crossroads::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.values().forEach(l -> discard(l.level, l.who));
			LEAVING.forEach(l -> discard(l.level, l.who));
			LIVE.clear();
			LEAVING.clear();
			NEXT.clear();
		});
		// (one left from before a crash: nobody's now)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && entity != coming && LIVE.values().stream().noneMatch(l -> l.who.equals(entity.getUUID()))
				&& LEAVING.stream().noneMatch(l -> l.who.equals(entity.getUUID()))) {
				entity.discard();
			}
		});
	}

	/** (from {@link Recollections#bornAnew}) {@code player} starts a new life: nobody comes back about the old one. */
	static void bornAnew(ServerPlayer player) {
		player.removeAttached(PAST);
	}

	private static void discard(ServerLevel level, UUID who) {
		Entity e = level.getEntity(who);
		if (e != null) {
			e.discard();
		}
	}

	// ---- coming up to you ---------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		for (Map.Entry<UUID, Live> e : LIVE.entrySet()) {
			// (their own mind would walk them off again: they stand and face you till the scene is over)
			ServerPlayer player = e.getValue().met ? server.getPlayerList().getPlayer(e.getKey()) : null;
			if (player != null && player.level() == e.getValue().level && e.getValue().level.getEntity(e.getValue().who) instanceof Villager v) {
				Conversations.still(v, player);
			}
		}
		if (tick % 10 == 0 && !LIVE.isEmpty()) {
			for (UUID id : List.copyOf(LIVE.keySet())) {
				step(server.getPlayerList().getPlayer(id), id, LIVE.get(id));
			}
		}
		if (tick % 40 == 0) {
			LEAVING.removeIf(l -> {
				if (l.level.getGameTime() < l.at) {
					return false;
				}
				discard(l.level, l.who);
				return true;
			});
		}
		if (tick % 200 == 100) {
			server.getPlayerList().getPlayers().forEach(Crossroads::maybe);
		}
	}

	private static void step(@Nullable ServerPlayer player, UUID id, Live live) {
		Entity e = live.level.getEntity(live.who);
		if (player == null || player.level() != live.level || !(e instanceof Villager v) || !v.isAlive() || Downed.isDowned(v)) {
			LIVE.remove(id);
			if (e instanceof Villager v) {
				Conversations.hold(v, false);
			}
			LEAVING.add(new Leaving(live.level, live.who, live.level.getGameTime() + LEAVE));
			return;
		}
		if (live.met) {
			if (!StoryScenes.playing(player)) {
				leave(player, live, v);
			}
			return;
		}
		if (live.level.getGameTime() > live.until || Crowd.fighting(player)) {
			leave(player, live, v);
			return;
		}
		if (v.distanceTo(player) > TALK || !v.hasLineOfSight(player)) {
			live.beside = 0;
			TaleScenes.walkTo(v, ahead(player), 0.75F);
			return;
		}
		if (!before(player, v) && live.beside++ < ROUND) {
			TaleScenes.walkTo(v, ahead(player), 0.75F);
			return;
		}
		Conversations.still(v, player);
		String scene = "cross_" + live.road.key() + (live.due == null ? "" : live.due.kind() ? "_back_kind" : "_back_cruel");
		if (StoryScenes.play(player, scene, v.getEyePosition())) {
			live.met = true;
			Conversations.hold(v, true);
			Past past = player.getAttachedOrElse(PAST, Past.NONE);
			List<String> met = new ArrayList<>(past.met());
			if (live.due == null) {
				met.add(live.road.key());
			}
			player.setAttached(PAST, new Past(List.copyOf(met), past.due().stream().filter(d -> !d.equals(live.due)).toList()));
		}
	}

	/** Which way {@code player} faces, level. */
	private static Vec3 facing(ServerPlayer player) {
		return Vec3.directionFromRotation(0.0F, player.getYRot());
	}

	/** The spot in front of {@code player} to come and stand on, or theirs if something is in the way of it. */
	private static Vec3 ahead(ServerPlayer player) {
		Vec3 to = facing(player).scale(AHEAD);
		return player.level().noCollision(player, player.getBoundingBox().move(to.x, 0.5, to.z)) ? player.position().add(to) : player.position();
	}

	/** Whether {@code v} is in front of {@code player}, where they'd see them. */
	static boolean before(ServerPlayer player, Entity v) {
		Vec3 to = v.position().subtract(player.position()).horizontal();
		return to.lengthSqr() < 0.01 || to.normalize().dot(facing(player)) > 0.5;
	}

	/** They walk off, and are gone a little after. */
	private static void leave(ServerPlayer player, Live live, Villager v) {
		LIVE.remove(player.getUUID());
		Conversations.hold(v, false);
		LEAVING.add(new Leaving(live.level, live.who, live.level.getGameTime() + LEAVE));
		if (!live.met && live.due != null) {
			// (never got to say it: tried again a while later)
			Past past = player.getAttachedOrElse(PAST, Past.NONE);
			Due later = new Due(live.due.road(), live.due.kind(), live.level.getGameTime() + AGAIN, live.due.body());
			player.setAttached(PAST, new Past(past.met(), past.due().stream().map(d -> d.equals(live.due) ? later : d).toList()));
		}
		Vec3 off = v.position().subtract(player.position());
		off = off.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
		TaleScenes.walkTo(v, v.position().add(off.x * 32.0, 0.0, off.z * 32.0), 0.65F);
	}

	private static void maybe(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long next = NEXT.get(player.getUUID());
		if (next == null) {
			NEXT.put(player.getUUID(), now + FIRST + level.getRandom().nextInt(FIRST));
			return;
		}
		if (level.dimension() != Level.OVERWORLD || LIVE.containsKey(player.getUUID()) || !level.isBrightOutside() || !level.canSeeSky(player.blockPosition())
			|| player.isSpectator() || player.isSleeping() || player.isPassenger() || Downed.isDowned(player) || StoryScenes.playing(player) || Menus.asking(player)
			|| Crowd.fighting(player)) {
			return;
		}
		Past past = player.getAttachedOrElse(PAST, Past.NONE);
		Due due = past.due().stream().filter(d -> d.at() <= now && Road.of(d.road()) != null).findFirst().orElse(null);
		Road road = due != null ? Road.of(due.road()) : now >= next ? fresh(past, level.getRandom()) : null;
		if (road == null) {
			return;
		}
		if (come(player, road, due)) {
			NEXT.put(player.getUUID(), now + EVERY + level.getRandom().nextInt(EVERY));
		}
	}

	/** A road {@code past} hasn't met, or null. */
	private static @Nullable Road fresh(Past past, RandomSource random) {
		List<Road> left = new ArrayList<>(List.of(Road.values()));
		left.removeIf(r -> past.met().contains(r.key()));
		return left.isEmpty() ? null : left.get(random.nextInt(left.size()));
	}

	private static boolean come(ServerPlayer player, Road road, @Nullable Due due) {
		ServerLevel level = player.level();
		BlockPos at = place(level, player);
		if (at == null) {
			return false;
		}
		Villager v = due != null && !due.body().isEmpty() ? again(level, due.body(), at) : null;
		if (v == null) {
			v = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(due == null ? road.trade : VillagerProfession.NONE).value(), false);
			if (v == null) {
				return false;
			}
			v.addTag(TAG);
			v.setPersistenceRequired();
		}
		LIVE.put(player.getUUID(), new Live(road, due, level, v.getUUID(), level.getGameTime() + WAIT));
		Speech.say(level, v, Component.translatable("crossroads.jaymoskingdoms.call." + level.getRandom().nextInt(3)), Speech.WHITE, FROM * 2.0);
		return true;
	}

	/** The one kept in {@code body}, back in the world at {@code at}. */
	private static @Nullable Villager again(ServerLevel level, CompoundTag body, BlockPos at) {
		Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level, EntitySpawnReason.LOAD, e -> {
			e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, e.getYRot(), e.getXRot());
			return e;
		});
		if (!(loaded instanceof Villager v)) {
			return null;
		}
		v.setHealth(v.getMaxHealth());
		coming = v;
		try {
			return level.addFreshEntity(v) ? v : null;
		} finally {
			coming = null;
		}
	}

	private static @Nullable CompoundTag keep(ServerLevel level, Villager v) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		return v.saveAsPassenger(out) ? out.buildResult() : null;
	}

	/** Open ground {@link #FROM} blocks or so from {@code player}, about as high as they stand; null if there's none. */
	private static @Nullable BlockPos place(ServerLevel level, ServerPlayer player) {
		float first = level.getRandom().nextFloat() * Mth.TWO_PI;
		for (int i = 0; i < 12; i++) {
			float a = first + i * Mth.TWO_PI / 12;
			BlockPos column = BlockPos.containing(player.getX() + Mth.cos(a) * FROM, player.getY(), player.getZ() + Mth.sin(a) * FROM);
			if (!Loaded.made(level, column) || !level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(at.getY() - player.getBlockY()) <= 4 && level.getFluidState(at).isEmpty() && level.getFluidState(at.below()).isEmpty()
				&& level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
				&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				return at;
			}
		}
		return null;
	}

	// ---- what you chose -----------------------------------------------------------------------------------------------

	private static List<Component> chose(ServerPlayer player, Road road, boolean kind) {
		Live live = LIVE.get(player.getUUID());
		if (live == null || live.road != road || live.due != null || live.chosen) {
			return List.of();
		}
		live.chosen = true;
		List<Component> got = List.of();
		if (kind) {
			int costs = road == Road.DEBT ? DEBT : road == Road.TOLL ? TOLL : 0;
			if (costs > 0) {
				Money.charge(player, Money.worth(costs));
			}
			Karma.light(player, KIND, "cross_" + road.key());
		} else {
			long coin = Money.worth(road.coins);
			Money.pay(player, coin);
			got = List.of(Money.text(player, coin));
			if (road == Road.GRUDGE) {
				Karma.blood(player, road.cruel, "cross_" + road.key());
			} else {
				Karma.malice(player, road.cruel, "cross_" + road.key());
			}
		}
		CompoundTag body = (kind ? road.kinKind : road.kinCruel) || !(live.level.getEntity(live.who) instanceof Villager v) ? null : keep(live.level, v);
		owe(player, new Due(road.key(), kind, live.level.getGameTime() + BACK + live.level.getRandom().nextInt((int)BACK), body == null ? new CompoundTag() : body));
		return got;
	}

	static void owe(ServerPlayer player, Due due) {
		Past past = player.getAttachedOrElse(PAST, Past.NONE);
		List<Due> all = new ArrayList<>(past.due());
		all.add(due);
		player.setAttached(PAST, new Past(past.met(), List.copyOf(all)));
	}

	/** They've come back, and said it: something for one who did right by them; for one who didn't, the town hears. */
	private static List<Component> back(ServerPlayer player, Road road) {
		Live live = LIVE.get(player.getUUID());
		if (live == null || live.road != road || live.due == null || live.chosen) {
			return List.of();
		}
		live.chosen = true;
		if (!live.due.kind()) {
			Faction town = Factions.around(live.level.getServer(), live.level, player.blockPosition(), 128.0);
			if (town != null) {
				Reputation.change(player, town, REPUTATION);
			}
			return List.of();
		}
		List<Component> got = new ArrayList<>();
		if (road == Road.DEBT) {
			long coin = Money.worth(DEBT + 1);
			Money.pay(player, coin);
			got.add(Money.text(player, coin));
		}
		ItemStack gift = new ItemStack(road.gift, road.gifts);
		got.add(Component.translatable("crossroads.jaymoskingdoms.gift", gift.getCount(), gift.getHoverName()));
		if (!player.getInventory().add(gift)) {
			player.spawnAtLocation(live.level, gift);
		}
		return got;
	}
}
