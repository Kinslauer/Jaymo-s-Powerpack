package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The storefronts of a town (Andy's shop picks, 2026-12-27: "Have the npcs open and close their storefronts, at least 5
 * per city to facilitate the economy and provide players with services"). Eight kinds ({@link StoreKind}), raised about the
 * town by its builders like any other building ({@link Buildings}, {@link Planner#eligible}), so towns already in a world
 * put up what they lack a shop at a time.
 *
 * <p>Each has a front with a hatch over a counter, wooden shutters, an awning, a lantern, its trade's sign over the door
 * and a board that says whether it's open and its hours. Its keeper ({@link TownTrades} finds one) opens it by hand: walks
 * over, unlocks the door, folds the shutters up one by one, lights the lantern, turns the board, goes in behind the counter
 * and sets the goods out; at closing time the same the other way round, the lock last. Nobody else locks or unlocks it.
 * The three things on the counter are for sale, and one that sells out goes off it ({@link StoreStock}).
 *
 * <p>Knock on a shut one ({@link Knocking}) and a keeper who likes you ({@link Knocking#LIKE_HEARTS} hearts) gets up, comes
 * over and opens it for you a while ({@link #LATE_FOR}), {@link #LATE_DEARER} dearer; anyone else is told when it opens.
 *
 * <p>The old workplaces (smithy, mason, butcher and the rest) get a front of their own cut into them and are opened and shut
 * the same way by whoever works there, who then goes about their trade as before ({@link Workfronts}).
 *
 * <p>It shuts early for a raid, a storm or a festival, or when its keeper is hurt. A dead keeper's shop is shut up, and
 * somebody else takes it over after {@link #MOURNED} days. A shop opens or shuts only what the town built: any part of the
 * front a player put there is left as it is.
 */
public final class Storefronts {
	/** Ticks between looks at a shop: about one movement of the keeper's hands. */
	static final int EVERY = 10;
	static final int W = 7, D = 7;
	/** How near (blocks) counts as there, and how fast they walk. */
	private static final double AT = 1.3;
	private static final float WALK = 0.5F;
	/** A keeper who can't get there tries again after this long; one who isn't coming has the shop shut for them after this long. */
	private static final int TRY_AGAIN = 600, SHUT_FOR = 1200;
	/** How long customers have to leave once told it's closing. */
	private static final int LEAVING = 300;
	/** Days a dead keeper's shop stands shut. */
	private static final int MOURNED = 3;
	/** How long a shop opened late for someone stays open, how much more things cost then, and how far off its keeper may be to hear of it. */
	private static final int LATE_FOR = 2400;
	private static final float LATE_DEARER = 0.25F;
	private static final double LATE_FROM = 96.0;
	private static final int LINES = 3;
	private static final double SPEECH = 12.0;
	private static final String GOODS_TAG = "jaymoskingdoms.storefront_goods";
	private static final int LOCK_LEVEL = 2;

	/** "faction:shop" → the game time somebody may take over a dead keeper's shop. On the Overworld. */
	private static final AttachmentType<Map<String, Long>> MOURNING = AttachmentRegistry.create(JaymosKingdoms.id("storefront_mourning"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** The keepers' professions. */
	private static final Map<StoreKind, VillagerProfession> PROFESSIONS = new EnumMap<>(StoreKind.class);

	/** Where everything of a shop's front is: {@code out} is where its keeper stands to work the front, {@code in} behind the counter. */
	record Front(BlockPos door, List<BlockPos> shutters, List<BlockPos> counter, BlockPos board, BlockPos lantern, BlockPos out, BlockPos in, Direction way) {
		static final Codec<Front> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("door").forGetter(Front::door), BlockPos.CODEC.listOf().fieldOf("shutters").forGetter(Front::shutters),
			BlockPos.CODEC.listOf().fieldOf("counter").forGetter(Front::counter), BlockPos.CODEC.fieldOf("board").forGetter(Front::board),
			BlockPos.CODEC.fieldOf("lantern").forGetter(Front::lantern), BlockPos.CODEC.fieldOf("out").forGetter(Front::out),
			BlockPos.CODEC.fieldOf("in").forGetter(Front::in), Direction.CODEC.fieldOf("way").forGetter(Front::way)).apply(i, Front::new));
	}

	/** A shop's name on its board, its hours by the clock, and which of the storefronts it is (null: an old workplace, {@link Workfronts}). */
	record Terms(String id, int opens, int shuts, @Nullable StoreKind store) {
		static Terms of(StoreKind k) {
			return new Terms(k.id, k.opens, k.shuts, k);
		}

		boolean hours(long time) {
			return time >= StoreKind.tick(this.opens) && time < StoreKind.tick(this.shuts);
		}
	}

	/** What a keeper is doing about the front. */
	private enum Doing {
		NOTHING, OPENING, SHUTTING
	}

	private static final class Shop {
		final Front front;
		final Terms terms;
		Doing doing = Doing.NOTHING;
		int step;
		long since, rest, warned;
		/** Opened after hours for someone until this (game time; 0: not). */
		long late;
		boolean dressed, askedToLeave;
		@Nullable UUID keeper;
		final List<Display.ItemDisplay> goods = new ArrayList<>();
		List<ItemStack> out = List.of();

		Shop(Front front, Terms terms) {
			this.front = front;
			this.terms = terms;
		}
	}

	/** By the building's corner. */
	private static final Map<BlockPos, Shop> SHOPS = new HashMap<>();
	/** Keeper → the shop they're busy with just now. */
	private static final Map<UUID, Shop> BUSY = new HashMap<>();

	private Storefronts() {
	}

	static void professions(java.util.function.BiFunction<String, SoundEvent, VillagerProfession> register) {
		for (StoreKind k : StoreKind.values()) {
			PROFESSIONS.put(k, register.apply(k.id, switch (k) {
				case BAKER -> SoundEvents.VILLAGER_WORK_BUTCHER;
				case TAILOR -> SoundEvents.VILLAGER_WORK_SHEPHERD;
				case APOTHECARY -> SoundEvents.VILLAGER_WORK_CLERIC;
				case ARMS -> SoundEvents.VILLAGER_WORK_ARMORER;
				case BOOKS -> SoundEvents.VILLAGER_WORK_LIBRARIAN;
				default -> SoundEvents.VILLAGER_WORK_CARTOGRAPHER;
			}));
		}
	}

	static void register() {
		StoreStock.register();
		Workfronts.register();
		ServerTickEvents.END_SERVER_TICK.register(Storefronts::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && v.level() instanceof ServerLevel level) {
				died(level, v);
			}
		});
		// (goods left out when the game went down without stopping)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Display.ItemDisplay d && d.entityTags().contains(GOODS_TAG) && SHOPS.values().stream().noneMatch(s -> s.goods.contains(d))) {
				d.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SHOPS.values().forEach(Storefronts::takeIn));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOPS.clear();
			BUSY.clear();
			Workfronts.clear();
		});
	}

	// ---- who keeps it -------------------------------------------------------------------------------------------------

	/** The shop {@code v} keeps by trade, or null. */
	static @Nullable StoreKind kind(Villager v) {
		if (v.isBaby()) {
			return null;
		}
		VillagerProfession p = v.getVillagerData().profession().value();
		for (Map.Entry<StoreKind, VillagerProfession> e : PROFESSIONS.entrySet()) {
			if (e.getValue() == p) {
				return e.getKey();
			}
		}
		return null;
	}

	static ResourceKey<VillagerProfession> trade(StoreKind kind) {
		return BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(PROFESSIONS.get(kind)).orElseThrow();
	}

	/** (from {@link TownTrades#needed}) a keeper for each of {@code f}'s storefronts, but for those a keeper has just died of. */
	static void needed(ServerLevel level, Faction f, List<ResourceKey<VillagerProfession>> out) {
		Map<String, Long> mourning = level.getAttachedOrElse(MOURNING, Map.of());
		for (StoreKind k : StoreKind.values()) {
			if (CivicHalls.hasBuilding(level.getServer(), f.id(), k.id) && level.getGameTime() >= mourning.getOrDefault(f.id() + ":" + k.id, Long.MIN_VALUE)) {
				out.add(trade(k));
			}
		}
	}

	private static void died(ServerLevel level, Villager v) {
		StoreKind kind = kind(v);
		Faction f = kind == null ? null : Quests.settlement(level, v);
		if (f == null) {
			return;
		}
		ServerLevel over = Factions.level(level.getServer());
		long now = over.getGameTime();
		Map<String, Long> mourning = new HashMap<>(over.getAttachedOrElse(MOURNING, Map.of()));
		mourning.values().removeIf(until -> until <= now);
		mourning.put(f.id() + ":" + kind.id, now + MOURNED * 24000L);
		over.setAttached(MOURNING, Map.copyOf(mourning));
	}

	/** {@code v} is at work on or in their shop (their walk is its own: {@link Courses#holding}). */
	public static boolean busy(Villager v) {
		return BUSY.containsKey(v.getUUID());
	}

	// ---- the day ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		BUSY.keySet().removeIf(id -> level.getEntity(id) == null);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Villager> keepers = null;
			for (Works.Built b : Works.of(server, f.id()).built()) {
				StoreKind kind = StoreKind.of(b.entry());
				if (kind == null && !Workfronts.is(b.entry()) || b.ruined() != 0L || !level.isPositionEntityTicking(b.min()) || !level.isPositionEntityTicking(b.max())) {
					continue;
				}
				if (kind == null) {
					// (an old workplace, with the front its town's builders gave it)
					Front at = Workfronts.front(level, f, b);
					if (at == null) {
						continue;
					}
					Shop shop = SHOPS.computeIfAbsent(b.min(), x -> new Shop(at, Workfronts.terms(b.entry())));
					step(level, f, shop, Workfronts.keeper(level, b, shop.keeper));
					continue;
				}
				if (keepers == null) {
					keepers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE), v -> v.isAlive() && !Visitors.is(v) && kind(v) != null);
				}
				Shop shop = SHOPS.computeIfAbsent(b.min(), at -> new Shop(front(b), Terms.of(kind)));
				step(level, f, shop, keeper(level, kind, shop, keepers));
			}
		}
	}

	private static @Nullable Villager keeper(ServerLevel level, StoreKind kind, Shop shop, List<Villager> keepers) {
		if (shop.keeper != null && level.getEntity(shop.keeper) instanceof Villager v && v.isAlive() && kind(v) == kind) {
			return v;
		}
		Villager v = keepers.stream().filter(x -> kind(x) == kind).findFirst().orElse(null);
		if (shop.keeper != null) {
			BUSY.remove(shop.keeper);
		}
		shop.keeper = v == null ? null : v.getUUID();
		return v;
	}

	/** Why the shop shuts before its hours are up, or null if there's no reason to. */
	private static @Nullable String early(ServerLevel level, Faction f) {
		return Economy.underAttack(level.getServer(), f) || TownAlert.on(level, f.id()) ? "raid" : level.isThundering() ? "storm" : Festivals.keeping(level, f) ? "festival" : null;
	}

	private static void step(ServerLevel level, Faction f, Shop shop, @Nullable Villager v) {
		Terms kind = shop.terms;
		if (kind.store() == null) {
			shop.keeper = v == null ? null : v.getUUID();
		}
		long now = level.getGameTime();
		boolean open = open(level, shop.front);
		if (!shop.dressed) {
			// (as it was left: the board and the lantern put right, whatever the shop was in the middle of)
			shop.dressed = true;
			lantern(level, shop.front, open);
			board(level, shop.front, kind, open);
		}
		if (v == null || v.isSleeping() || Downed.isDowned(v)) {
			shop.doing = Doing.NOTHING;
			if (v != null) {
				BUSY.remove(v.getUUID());
			}
			shop.late = 0L;
			if (open && (v == null || !kind.hours(Royals.timeOfDay(level)))) {
				shutUp(level, f, shop);
			} else if (!open) {
				lock(level, f, shop.front);
			}
			return;
		}
		String early = early(level, f);
		if (shop.late != 0L && (now >= shop.late && !v.isTrading() || early != null)) {
			shop.late = 0L;
		}
		boolean hours = (kind.hours(Royals.timeOfDay(level)) || shop.late != 0L) && early == null;
		if (shop.doing == Doing.NOTHING) {
			if (hours && !open) {
				if (now >= shop.rest && fit(v)) {
					begin(shop, v, Doing.OPENING, now);
				} else {
					lock(level, f, shop.front);
				}
				return;
			}
			if (!hours && open) {
				if (!shop.askedToLeave) {
					shop.askedToLeave = true;
					shop.warned = now;
					say(level, v, early == null ? "closing" : early);
				}
				if (now - shop.warned > SHUT_FOR) {
					shutUp(level, f, shop);
				} else if (!v.isTrading() && fit(v) && (early != null || now - shop.warned > LEAVING || !customers(level, shop.front))) {
					begin(shop, v, Doing.SHUTTING, now);
				}
				return;
			}
			if (!open) {
				BUSY.remove(v.getUUID());
				lock(level, f, shop.front);
				return;
			}
			keep(level, f, shop, v);
			return;
		}
		if (!fit(v)) {
			// (fighting, fleeing or talking: it waits)
			if (now - shop.since > SHUT_FOR) {
				giveUp(shop, v, now);
			}
			return;
		}
		if (shop.doing == Doing.OPENING) {
			opening(level, f, shop, v, now);
		} else {
			shutting(level, f, shop, v, now);
		}
	}

	/** Free to see to the shop: not talking, fighting, frightened or carried off. */
	private static boolean fit(Villager v) {
		return !Attention.held(v) && !v.isPassenger() && Comrades.target(v) == null && !McaCompat.panicking(v) && !Frights.afraid(v.getUUID());
	}

	private static void begin(Shop shop, Villager v, Doing doing, long now) {
		shop.doing = doing;
		shop.step = 0;
		shop.since = now;
		BUSY.put(v.getUUID(), shop);
	}

	private static void giveUp(Shop shop, Villager v, long now) {
		shop.doing = Doing.NOTHING;
		shop.rest = now + TRY_AGAIN;
		BUSY.remove(v.getUUID());
	}

	/** On the way to {@code to}; true once there. One who never gets there gives up for a while. */
	private static boolean walk(Shop shop, Villager v, BlockPos to, long now) {
		if (there(v, to)) {
			return true;
		}
		if (now - shop.since > Courses.travel(v, to)) {
			giveUp(shop, v, now);
			return false;
		}
		Courses.keep(v, to, WALK, 0);
		return false;
	}

	private static boolean there(Villager v, BlockPos to) {
		double dx = v.getX() - to.getX() - 0.5, dz = v.getZ() - to.getZ() - 0.5;
		return dx * dx + dz * dz <= AT * AT && Math.abs(v.getY() - to.getY()) < 1.6;
	}

	private static void opening(ServerLevel level, Faction f, Shop shop, Villager v, long now) {
		Terms kind = shop.terms;
		Front at = shop.front;
		int folds = at.shutters().size();
		if (shop.step <= folds + 2) {
			if (shop.step == 0) {
				// (from the street side)
				if (!walk(shop, v, at.out(), now)) {
					return;
				}
				unlock(level, f, at);
				use(level, v, at.door(), SoundEvents.IRON_TRAPDOOR_OPEN, 1.4F);
			} else if (shop.step <= folds) {
				shutter(level, v, at.shutters().get(shop.step - 1), true);
			} else if (shop.step == folds + 1) {
				lantern(level, at, true);
				use(level, v, at.lantern(), SoundEvents.LANTERN_PLACE, 1.0F);
			} else {
				board(level, at, kind, true);
				use(level, v, at.board(), SoundEvents.WOOD_HIT, 1.2F);
				shop.since = now;
			}
			shop.step++;
			return;
		}
		if (!walk(shop, v, at.in(), now)) {
			return;
		}
		if (kind.store() != null) {
			StoreStock.fill(level, f, kind.store(), v);
		}
		setOut(level, shop, v);
		use(level, v, at.counter().getFirst(), SoundEvents.ITEM_FRAME_ADD_ITEM, 1.0F);
		if (shop.late != 0L) {
			shop.late = now + LATE_FOR;
			say(level, v, "late");
		} else {
			say(level, v, "open");
		}
		shop.doing = Doing.NOTHING;
		shop.askedToLeave = false;
	}

	private static void shutting(ServerLevel level, Faction f, Shop shop, Villager v, long now) {
		Terms kind = shop.terms;
		Front at = shop.front;
		int folds = at.shutters().size();
		if (shop.step == 0) {
			takeIn(shop);
			use(level, v, at.counter().getFirst(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1.0F);
			shop.since = now;
		} else if (shop.step == 1) {
			if (!walk(shop, v, at.out(), now)) {
				return;
			}
		} else if (shop.step <= folds + 1) {
			shutter(level, v, at.shutters().get(folds + 1 - shop.step), false);
		} else if (shop.step == folds + 2) {
			lantern(level, at, false);
			use(level, v, at.lantern(), SoundEvents.CHAIN_PLACE, 1.0F);
		} else if (shop.step == folds + 3) {
			board(level, at, kind, false);
			use(level, v, at.board(), SoundEvents.WOOD_HIT, 1.0F);
		} else {
			if (lock(level, f, at)) {
				use(level, v, at.door(), SoundEvents.IRON_TRAPDOOR_CLOSE, 1.4F);
			}
			shop.doing = Doing.NOTHING;
			BUSY.remove(v.getUUID());
			return;
		}
		shop.step++;
	}

	/** While it's open: behind the counter, with what's for sale out on it. */
	private static void keep(ServerLevel level, Faction f, Shop shop, Villager v) {
		if (shop.terms.store() == null) {
			// (at their own work: only what's out on the counter is seen to)
			if (shop.late == 0L) {
				BUSY.remove(v.getUUID());
			}
			setOut(level, shop, v);
			return;
		}
		if (!fit(v)) {
			return;
		}
		BUSY.put(v.getUUID(), shop);
		StoreStock.fill(level, f, shop.terms.store(), v);
		setOut(level, shop, v);
		if (!there(v, shop.front.in())) {
			Courses.keep(v, shop.front.in(), WALK, 0);
		} else if (level.getRandom().nextInt(6) == 0) {
			v.getLookControl().setLookAt(Vec3.atCenterOf(shop.front.out().above()));
		}
	}

	/** Shut without its keeper (dead, away or asleep): whoever's passing sees to it. */
	private static void shutUp(ServerLevel level, Faction f, Shop shop) {
		takeIn(shop);
		set(level, f, shop.terms, shop.front, false);
		shop.doing = Doing.NOTHING;
	}

	/** The whole of the front opened or shut at once. */
	static void set(ServerLevel level, Faction f, Terms kind, Front at, boolean open) {
		if (open) {
			unlock(level, f, at);
		}
		for (BlockPos p : at.shutters()) {
			shutter(level, null, p, open);
		}
		lantern(level, at, open);
		board(level, at, kind, open);
		if (!open) {
			lock(level, f, at);
		}
	}

	private static boolean customers(ServerLevel level, Front at) {
		return !level.getEntitiesOfClass(ServerPlayer.class, inside(at), p -> !p.isSpectator()).isEmpty();
	}

	/** The room behind the front. */
	private static AABB inside(Front at) {
		return new AABB(at.in()).inflate(3.0, 1.0, 3.0).move(Vec3.atLowerCornerOf(at.way().getOpposite().getUnitVec3i()).scale(1.5));
	}

	private static void say(ServerLevel level, Villager v, String what) {
		Speech.say(level, v, Component.translatable("storefront.jaymoskingdoms.say." + what + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
	}

	// ---- the front ----------------------------------------------------------------------------------------------------

	/** Whether the shutters of {@code at} are folded up. */
	static boolean open(ServerLevel level, Front at) {
		for (BlockPos p : at.shutters()) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof TrapDoorBlock && !s.getValue(BlockStateProperties.OPEN)) {
				return true;
			}
		}
		return false;
	}

	private static void use(ServerLevel level, Villager v, BlockPos at, SoundEvent sound, float pitch) {
		v.getNavigation().stop();
		v.getLookControl().setLookAt(Vec3.atCenterOf(at));
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, at, sound, SoundSource.BLOCKS, 0.8F, pitch);
	}

	/** (a trapdoor that stands open closes the hatch; one that's shut lies up under the lintel) */
	private static void shutter(ServerLevel level, @Nullable Villager v, BlockPos at, boolean folded) {
		BlockState s = level.getBlockState(at);
		if (!(s.getBlock() instanceof TrapDoorBlock) || s.getValue(BlockStateProperties.OPEN) != folded || Placed.any(level, at)) {
			return;
		}
		level.setBlock(at, s.setValue(BlockStateProperties.OPEN, !folded), Block.UPDATE_ALL);
		if (v != null) {
			use(level, v, at, folded ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.9F + level.getRandom().nextFloat() * 0.1F);
		}
	}

	/** A lantern under the awning while it's open, only its chain when it's shut. */
	private static void lantern(ServerLevel level, Front at, boolean lit) {
		BlockState s = level.getBlockState(at.lantern());
		if (!s.is(lit ? Blocks.IRON_CHAIN : Blocks.LANTERN) || Placed.any(level, at.lantern())) {
			return;
		}
		level.setBlock(at.lantern(), lit ? Buildings.Sketch.hanging(Blocks.LANTERN) : Blocks.IRON_CHAIN.defaultBlockState(), Block.UPDATE_ALL);
	}

	/** Whose shop, open or shut, and its hours. */
	private static void board(ServerLevel level, Front at, Terms kind, boolean open) {
		if (!(level.getBlockEntity(at.board()) instanceof SignBlockEntity sign) || Placed.any(level, at.board())) {
			return;
		}
		List<Component> rows = List.of(Component.translatable("storefront.jaymoskingdoms.board." + kind.id()), Component.translatable("storefront.jaymoskingdoms.board." + (open ? "open" : "shut")),
			hoursText(kind), Component.empty());
		sign.setText(new SignText(rows, rows, open ? DyeColor.BLACK : DyeColor.BROWN, false), SignTextSlot.FRONT);
		sign.setWaxed(true);
		BlockState s = level.getBlockState(at.board());
		level.sendBlockUpdated(at.board(), s, s, Block.UPDATE_ALL);
	}

	/** "7 AM to 5 PM". */
	static Component hoursText(Terms kind) {
		return Component.translatable("storefront.jaymoskingdoms.hours", clock(kind.opens()), clock(kind.shuts()));
	}

	private static Component clock(int hour) {
		return Component.translatable("storefront.jaymoskingdoms.clock." + (hour < 12 ? "am" : "pm"), hour % 12 == 0 ? 12 : hour % 12);
	}

	/** Locks the door, if it's shut and nobody's within; true if it did just now. */
	private static boolean lock(ServerLevel level, Faction f, Front at) {
		BlockState door = level.getBlockState(at.door());
		if (!(door.getBlock() instanceof DoorBlock) || !door.is(Locks.LOCKABLE) || Placed.any(level, at.door()) || Locks.entry(level, at.door()) != null || customers(level, at)
			|| !level.getEntitiesOfClass(LivingEntity.class, new AABB(at.door()).expandTowards(0.0, 1.0, 0.0), LivingEntity::isAlive).isEmpty()) {
			return false;
		}
		if (door.getValue(DoorBlock.OPEN)) {
			Locks.close(level, at.door());
		}
		long key = NightLocks.houseKey(at.door());
		Locks.put(level, at.door(), new Locks.Fitted(key, Locks.kind(key), LOCK_LEVEL, f.id(), true, true));
		return true;
	}

	private static void unlock(ServerLevel level, Faction f, Front at) {
		Locks.Fitted lock = Locks.raw(level, at.door());
		if (lock != null && lock.night() && lock.faction() == f.id()) {
			Locks.remove(level, at.door());
		}
	}

	// ---- what's out on the counter --------------------------------------------------------------------------------------

	private static void setOut(ServerLevel level, Shop shop, Villager v) {
		List<ItemStack> now = StoreStock.onShow(v, shop.front.counter().size());
		if (now.size() == shop.goods.size() && shop.goods.stream().allMatch(net.minecraft.world.entity.Entity::isAlive) && ItemStack.listMatches(now, shop.out)) {
			return;
		}
		takeIn(shop);
		shop.out = now;
		for (int i = 0; i < now.size(); i++) {
			BlockPos p = shop.front.counter().get(i);
			Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
			d.setItemStack(now.get(i));
			d.setItemTransform(ItemDisplayContext.GROUND);
			d.setPos(p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5);
			d.setYRot(shop.front.way().toYRot());
			d.addTag(GOODS_TAG);
			shop.goods.add(d);
			level.addFreshEntity(d);
		}
	}

	private static void takeIn(Shop shop) {
		shop.goods.forEach(Display.ItemDisplay::discard);
		shop.goods.clear();
		shop.out = List.of();
	}

	// ---- a knock after hours ------------------------------------------------------------------------------------------

	/** {@code door} is a shop's that its keeper locks and unlocks ({@link NightLocks} leaves it alone). */
	static boolean keeps(BlockPos door) {
		return SHOPS.values().stream().anyMatch(s -> s.front.door().equals(door));
	}

	/** (the front of the building at {@code corner} is gone: it was rebuilt) */
	static void forget(BlockPos corner) {
		Shop shop = SHOPS.remove(corner);
		if (shop != null) {
			takeIn(shop);
			if (shop.keeper != null) {
				BUSY.remove(shop.keeper);
			}
		}
	}

	/** {@code pos} is a storefront's shutter. */
	static boolean shutters(BlockPos pos) {
		return SHOPS.values().stream().anyMatch(s -> s.front.shutters().contains(pos));
	}

	/** {@code v} is up to open their shop after hours for someone, or keeping it open for them. */
	public static boolean late(Villager v) {
		Shop shop = BUSY.get(v.getUUID());
		return shop != null && shop.late != 0L;
	}

	/**
	 * (from {@link Knocking}) {@code player} knocks at {@code door}. True when it's a storefront's and somebody answers for it:
	 * a keeper who likes them comes and opens up, any other calls down when it opens.
	 */
	static boolean knocked(ServerLevel level, ServerPlayer player, BlockPos door) {
		for (Map.Entry<BlockPos, Shop> e : SHOPS.entrySet()) {
			Shop shop = e.getValue();
			if (!shop.front.door().equals(door) && !shop.front.door().equals(door.below()) && !shop.front.shutters().contains(door)) {
				continue;
			}
			if (shop.keeper == null || !(level.getEntity(shop.keeper) instanceof Villager v) || !v.isAlive() || Downed.isDowned(v)
				|| !v.blockPosition().closerThan(door, LATE_FROM)) {
				return false;
			}
			Terms kind = shop.terms;
			Faction f = Quests.settlement(level, v);
			if (f == null) {
				return false;
			}
			if (open(level, shop.front)) {
				say(level, v, "come_in");
				return true;
			}
			if (shop.doing == Doing.OPENING) {
				return true;
			}
			long now = level.getGameTime();
			String early = early(level, f);
			if (early == null && (kind.hours(Royals.timeOfDay(level)) || McaCompat.heartsOf(v, player) >= Knocking.LIKE_HEARTS)) {
				if (v.isSleeping()) {
					v.stopSleeping();
				}
				shop.late = kind.hours(Royals.timeOfDay(level)) ? 0L : now + LATE_FOR;
				shop.rest = 0L;
				begin(shop, v, Doing.OPENING, now);
				call(player, Component.translatable("storefront.jaymoskingdoms.knock.coming." + level.getRandom().nextInt(LINES)));
			} else if (early != null) {
				call(player, Component.translatable("storefront.jaymoskingdoms.knock." + early));
			} else {
				call(player, Component.translatable("storefront.jaymoskingdoms.knock.away." + level.getRandom().nextInt(LINES), clock(kind.opens())));
			}
			return true;
		}
		return false;
	}

	/** Called down from a window, or through the door. */
	private static void call(ServerPlayer player, Component words) {
		player.sendOverlayMessage(Component.translatable("storefront.jaymoskingdoms.knock.voice", words));
	}

	/** (VillagerPriceMixin, before the prices are set in coin) it's a bit dearer after hours. */
	public static void latePrices(Villager v) {
		if (!late(v)) {
			return;
		}
		for (net.minecraft.world.item.trading.MerchantOffer o : v.getOffers()) {
			if (o.getXp() == StoreStock.SHELF || o.getXp() == StoreStock.USED) {
				o.addToSpecialPriceDiff(Math.max(1, Math.round(o.getBaseCostA().getCount() * LATE_DEARER)));
			}
		}
	}

	// ---- buying there -------------------------------------------------------------------------------------------------

	/** (VillagerCoinMixin) a keeper sells over their own counter while the shop's open, and nowhere else. */
	public static boolean refusesTrade(AbstractVillager merchant, ServerPlayer player) {
		StoreKind kind = merchant instanceof Villager v ? kind(v) : null;
		if (kind == null || !(merchant.level() instanceof ServerLevel level)) {
			return false;
		}
		if (merchant instanceof Villager v && (CityStalls.is(v) || CaravanHall.is(v))) {
			// (behind a stall of a trade city's hall, or the counter of the caravan hall, all day)
			return false;
		}
		Shop shop = shopOf(merchant.getUUID());
		if (shop != null && open(level, shop.front) && shop.doing != Doing.SHUTTING && merchant.blockPosition().closerThan(shop.front.in(), 5.0)) {
			return false;
		}
		Component words = shop != null && open(level, shop.front) ? Component.translatable("storefront.jaymoskingdoms.say.at_shop." + level.getRandom().nextInt(LINES))
			: Component.translatable("storefront.jaymoskingdoms.say.shut." + level.getRandom().nextInt(LINES), clock(kind.opens));
		Speech.tell(level, merchant, player, words, Speech.WHITE);
		level.getServer().execute(player::closeContainer);
		return true;
	}

	/** (VillagerPriceMixin) see {@link StoreStock#offers}. */
	public static void offers(Villager v, net.minecraft.world.entity.player.Player player) {
		StoreStock.offers(v, player);
	}

	/** (VillagerTradeMixin) see {@link StoreStock#traded}. */
	public static void traded(Villager v, ServerPlayer player, net.minecraft.world.item.trading.MerchantOffer offer) {
		StoreStock.traded(v, player, offer);
	}

	private static @Nullable Shop shopOf(UUID keeper) {
		for (Shop s : SHOPS.values()) {
			if (keeper.equals(s.keeper)) {
				return s;
			}
		}
		return null;
	}

	// ---- the building ---------------------------------------------------------------------------------------------------

	private static final int DOOR_X = 5, POST_X = 4;
	private static final int[] HATCH = {1, 2, 3};

	/** Where a storefront's parts are, as it was built. */
	static Front front(Works.Built b) {
		Rotation r = b.rotation().orElse(Rotation.NONE);
		List<BlockPos> shutters = new ArrayList<>(), counter = new ArrayList<>();
		for (int x : HATCH) {
			shutters.add(at(b, r, x, 2, 1));
			counter.add(at(b, r, x, 1, 1));
		}
		return new Front(at(b, r, DOOR_X, 1, 1), List.copyOf(shutters), List.copyOf(counter), at(b, r, POST_X, 2, 0), at(b, r, 0, 2, 0), at(b, r, 3, 1, 0), at(b, r, 2, 1, 2),
			r.rotate(Direction.NORTH));
	}

	/** The plan's {@code x}, {@code y}, {@code z} where {@code b} stands (as {@link Planner#turn} lays it). */
	private static BlockPos at(Works.Built b, Rotation r, int x, int y, int z) {
		return b.min().offset(switch (r) {
			case CLOCKWISE_90 -> new BlockPos(D - 1 - z, y, x);
			case CLOCKWISE_180 -> new BlockPos(W - 1 - x, y, D - 1 - z);
			case COUNTERCLOCKWISE_90 -> new BlockPos(z, y, W - 1 - x);
			default -> new BlockPos(x, y, z);
		});
	}

	/**
	 * A storefront (7 x 7): a strip of paving under a striped awning, a counter across the front under a hatch of three
	 * shutters, the door beside it, and one room behind with the trade's own things along the back wall. Shut, as its
	 * builders leave it. Its walls and roof are the land's: planks under a gable in the green, stone in the cold, a flat
	 * roof in the dry, plaster and a hipped tile roof among the cherry trees. (No job-site block goes in one: it would
	 * draw another trade.)
	 */
	static Blueprint design(StoreKind kind, Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(kind.id, W, D, 12);
		Palette p = k.p;
		JobHalls.Region region = JobHalls.Region.of(k);
		boolean stone = region == JobHalls.Region.COLD || region == JobHalls.Region.DRY;
		for (int x = 0; x < W; x++) {
			s.set(x, 0, 0, k.road);
			for (int z = 1; z < D; z++) {
				boolean edge = x == 0 || x == W - 1 || z == 1 || z == D - 1;
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				boolean post = (x == 0 || x == W - 1) && (z == 1 || z == D - 1) || x == POST_X && z == 1;
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, post ? p.log() : region == JobHalls.Region.BLOSSOM ? k.infill : stone ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks());
				}
			}
		}
		// the hatch: a counter of planks, the shutters down, a beam over them
		BlockState shutter = p.trapdoor().getBlock() instanceof TrapDoorBlock ? p.trapdoor() : Blocks.OAK_TRAPDOOR.defaultBlockState();
		if (shutter.is(Blocks.IRON_TRAPDOOR)) {
			shutter = Blocks.SPRUCE_TRAPDOOR.defaultBlockState();
		}
		shutter = shutter.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH).setValue(BlockStateProperties.HALF, Half.TOP).setValue(BlockStateProperties.OPEN, true);
		for (int x : HATCH) {
			s.set(x, 1, 1, p.planks());
			s.set(x, 2, 1, shutter);
			s.set(x, 3, 1, Buildings.Sketch.lying(p.log(), Direction.Axis.X));
		}
		s.door(DOOR_X, 1, 1, Direction.NORTH, k.door);
		for (int x = 0; x <= HATCH[HATCH.length - 1]; x++) {
			s.set(x, 3, 0, x % 2 == 0 ? k.wool : k.accentWool);
		}
		s.set(0, 2, 0, Blocks.IRON_CHAIN.defaultBlockState());
		s.set(POST_X, 2, 0, sign(p).setValue(WallSignBlock.FACING, Direction.NORTH));
		switch (region) {
			case DRY -> s.flat(0, W - 1, 1, D - 1, 4, p.wall(), p.slab());
			case BLOSSOM, WET -> s.hip(0, W - 1, 1, D - 1, 4, k.roofStairs, k.roofSlab);
			default -> s.gableX(0, W - 1, 1, D - 1, 4, k.roofStairs, k.roofSlab, region == JobHalls.Region.COLD ? p.wall() : p.planks());
		}
		// a window in each side wall
		s.set(0, 2, 4, k.pane);
		s.set(W - 1, 2, 4, k.pane);
		furnish(kind, k, s);
		// (the light over the back of the shop, so nothing spawns in it by night)
		s.set(3, 3, D - 2, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		return s.done();
	}

	private static BlockState sign(Palette p) {
		Block sign = Townscape.named(BuiltInRegistries.BLOCK.getKey(p.fence().getBlock()).getPath().replace("_fence", "_wall_sign"));
		return (sign instanceof WallSignBlock ? sign : Blocks.OAK_WALL_SIGN).defaultBlockState();
	}

	/** The trade's own things along the back wall (z 5) and a rug before them. */
	private static void furnish(StoreKind kind, Buildings.Kit k, Buildings.Sketch s) {
		Palette p = k.p;
		int back = D - 2;
		BlockState shelf = Buildings.Sketch.top(p.woodSlab());
		String[] low, high;
		switch (kind) {
			case BAKER -> {
				low = new String[] {"furnace", "furnace", "crafting_table", "hay_block", "slab"};
				high = new String[] {"bricks", "bricks", "", "", "pot"};
			}
			case GENERAL -> {
				low = new String[] {"hay_block", "stripped", "crafting_table", "slab", "stripped"};
				high = new String[] {"", "wool", "", "pot", "ladder"};
			}
			case TAILOR -> {
				low = new String[] {"wool", "accent", "slab", "white_wool", "wool"};
				high = new String[] {"accent", "wool", "", "wool", "accent"};
			}
			case APOTHECARY -> {
				low = new String[] {"slab", "bookshelf", "slab", "bookshelf", "slab"};
				high = new String[] {"potted_allium", "candle", "", "pot", "potted_fern"};
			}
			case ARMS -> {
				low = new String[] {"anvil", "slab", "stripped", "slab", "stripped"};
				high = new String[] {"", "rack", "", "rack", ""};
			}
			case BOOKS -> {
				low = new String[] {"bookshelf", "bookshelf", "bookshelf", "bookshelf", "bookshelf"};
				high = new String[] {"bookshelf", "bookshelf", "", "bookshelf", "bookshelf"};
			}
			case JEWELS -> {
				low = new String[] {"polished_andesite", "slab", "amethyst_block", "slab", "polished_andesite"};
				high = new String[] {"candle", "amethyst_cluster", "", "medium_amethyst_bud", "candle"};
			}
			default -> {
				low = new String[] {"bookshelf", "decorated_pot", "slab", "jukebox", "stripped"};
				high = new String[] {"candle", "", "", "pot", "wool"};
			}
		}
		for (int i = 0; i < 5; i++) {
			put(s, k, i + 1, 1, back, low[i], shelf);
			put(s, k, i + 1, 2, back, high[i], shelf);
		}
		s.set(3, 1, 4, k.carpet);
		if (k.chance(0.6)) {
			s.set(2, 1, 4, k.carpet);
			s.set(4, 1, 4, k.carpet);
		}
	}

	private static void put(Buildings.Sketch s, Buildings.Kit k, int x, int y, int z, String what, BlockState shelf) {
		BlockState rack = what.equals("rack") ? Displays.rack(Direction.NORTH) : null;
		Block named = Townscape.named(what);
		BlockState state = switch (what) {
			case "" -> null;
			case "slab" -> shelf;
			case "stripped" -> k.stripped;
			case "wool" -> k.wool;
			case "accent" -> k.accentWool;
			case "pot" -> k.flowerPot();
			case "rack" -> rack;
			default -> named == null || named == Blocks.AIR ? null : Buildings.Sketch.facing(named, Direction.NORTH);
		};
		if (state != null) {
			s.set(x, y, z, state);
		}
	}
}
