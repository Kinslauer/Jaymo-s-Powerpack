package com.jaymoskingdoms;

import com.google.common.collect.ImmutableSet;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Trade cities (Andy's pick O2: "we dont have the trade cities banks or markey halls"), ported from Celestial Ascent by
 * lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}). Rare walled cities on open level land, one style for
 * each of five lands ({@link TradeCityStructure}, {@code worldgen/structure/trade_city_<style>}, the source's own
 * templates, {@code tools/trade_city_port.py}): plains, desert, savanna, taiga and snowy. Free cities, under no crown, where
 * the caravans of every realm meet; each deals in the coin of its land ({@link #coinAt}: plains silver, southern dinars,
 * northern hacksilver), never anything else (Andy's standing rule: culture coins everywhere).
 * <ul>
 * <li>The <b>Star Spire</b> in the plaza, crowned by the celestial crystal; four <b>order boards</b> round it, each with
 * three deliveries a day ({@link CityOrders}).</li>
 * <li>The <b>bank</b> ({@link CityBank}): two counters and two bankers (money-changers, so their trades change coin).
 * Talk to one at the counter (or use the counter) to deposit, withdraw, and draw interest.</li>
 * <li>The <b>market hall</b>: eight stalls to rent for coin and sell from ({@link ShopStalls}), kept by the market
 * steward.</li>
 * <li>The <b>relic pavilion</b> and its relic dealer, and the <b>Titansmith's forge</b>, who works the titans' cores and
 * shards ({@link Titansmiths}).</li>
 * <li>The <b>inn</b>, its innkeeper a cook (a meal, a drink; its beds upstairs are anyone's to sleep in), four
 * townsfolk, and two guards at the barracks.</li>
 * </ul>
 * The source stood its people in the template; ours move in once the core is loaded and out of everyone's sight
 * ({@link #settle}): MCA's villagers with MCA, each kept near their post.
 */
public final class TradeCities {
	/** Every trade city's structure (the five styles). */
	public static final TagKey<Structure> TAG = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("trade_city"));
	/** Tags on the city's people: all of them, and (with the role after it) each one's post. */
	static final String STAFF_TAG = "jaymoskingdoms.trade_city", ROLE_TAG = "jaymoskingdoms.trade_city_role.";
	/** How often (ticks) the land round each player is looked over for a city not yet lived in. */
	static final int EVERY = 100;
	/** How far (blocks) each of the city's people may wander from their post. */
	static final int POST = 6, WANDER = 18;

	/** The city's posts, as the source's template stands its people (x, y, z in the core's own frame). */
	enum Role {
		BANKER(new int[][] {{53, 2, 13}, {47, 2, 13}}, POST),
		RELIC_DEALER(new int[][] {{19, 2, 15}}, POST),
		TITANSMITH(new int[][] {{20, 1, 53}}, POST),
		INNKEEPER(new int[][] {{18, 1, 43}}, POST),
		STEWARD(new int[][] {{47, 1, 48}}, POST),
		TOWNSFOLK(new int[][] {{27, 1, 20}, {42, 1, 35}, {20, 1, 27}, {35, 1, 42}}, WANDER),
		GUARD(new int[][] {{19, 1, 10}, {15, 1, 9}}, WANDER);

		final int[][] spots;
		final int radius;

		Role(int[][] spots, int radius) {
			this.spots = spots;
			this.radius = radius;
		}

		String tag() {
			return ROLE_TAG + this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** The relic dealer, the titansmith and the market steward: the city's own trades, never a player's pick. */
	public static VillagerProfession RELIC_DEALER, TITANSMITH, STEWARD;

	/** On a city's start chunk: its people have moved in. */
	static final AttachmentType<Boolean> SETTLED = AttachmentRegistry.create(JaymosKingdoms.id("trade_city_settled"),
		b -> b.persistent(Codec.BOOL));

	private TradeCities() {
	}

	/** The city's professions (from {@link Professions#register}, so MCA can be told of them in time). */
	static void professions() {
		RELIC_DEALER = profession("relic_dealer", SoundEvents.VILLAGER_WORK_CLERIC);
		TITANSMITH = profession("titansmith", SoundEvents.VILLAGER_WORK_ARMORER);
		STEWARD = profession("market_steward", SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
	}

	private static VillagerProfession profession(String name, SoundEvent sound) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, id, new VillagerProfession(
			Component.translatable("entity.minecraft.villager." + id.getNamespace() + "." + name), PoiType.NONE, PoiType.NONE, ImmutableSet.of(),
			ImmutableSet.of(), sound, Int2ObjectMap.ofEntries()));
	}

	static void register() {
		TradeCityStructure.register();
		TradeCityBlocks.register();
		CityCard.register();
		CityBank.register();
		CityOrders.register();
		Titansmiths.register();
		ServerTickEvents.END_SERVER_TICK.register(TradeCities::tick);
		// the relic dealer and the titansmith restock once a day, as you go to trade
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!world.isClientSide() && entity instanceof Villager v && staff(v)) {
				Titansmiths.restock(v);
			}
			return InteractionResult.PASS;
		});
	}

	// ---- where -----------------------------------------------------------------------------------------------------------

	/** The trade city with a piece at {@code pos}, or null. */
	static @Nullable StructureStart cityAt(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) {
			return null;
		}
		StructureStart start = level.structureManager().getStructureWithPieceAt(pos, TAG);
		return start != null && start.isValid() ? start : null;
	}

	/** {@code start}'s style ({@code plains}, {@code desert}, {@code savanna}, {@code taiga}, {@code snowy}). */
	static String style(ServerLevel level, StructureStart start) {
		Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
		String path = id == null ? "" : id.getPath();
		return path.startsWith("trade_city_") ? path.substring("trade_city_".length()) : "plains";
	}

	/** The coin of a style's land: the culture coin its people deal in. */
	static Currency coinOf(String style) {
		return switch (style) {
			case "desert", "savanna" -> Currency.DINAR;
			case "taiga", "snowy" -> Currency.HACKSILVER;
			default -> Currency.SILVER;
		};
	}

	/** The coin of the trade city at {@code pos} ({@link Currencies#at}, {@link Currencies#localize}), or null outside one. */
	public static @Nullable Currency coinAt(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl)) {
			return null;
		}
		StructureStart start = cityAt(sl, pos);
		return start == null ? null : coinOf(style(sl, start));
	}

	/** One of a trade city's people. */
	public static boolean staff(@Nullable Entity e) {
		return e != null && e.entityTags().contains(STAFF_TAG);
	}

	static boolean is(@Nullable Entity e, Role role) {
		return e != null && e.entityTags().contains(role.tag());
	}

	/** The nearest living one of {@code role} within {@code range} of {@code pos}, or null. */
	static @Nullable Villager nearest(ServerLevel level, BlockPos pos, Role role, double range) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(range), v -> v.isAlive() && is(v, role)
			&& !Downed.isDowned(v))) {
			double d = v.distanceToSqr(Vec3.atCenterOf(pos));
			if (d < bestD) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	// ---- moving in ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (StructureStart start : VillagePieces.starts(level, player, (Holder<Structure> h) -> h.is(TAG)).values()) {
				ChunkPos origin = start.getChunkPos();
				LevelChunk chunk = level.getChunkSource().getChunkNow(origin.x(), origin.z());
				if (chunk == null || chunk.getAttachedOrElse(SETTLED, false)) {
					continue;
				}
				if (settle(level, start)) {
					chunk.setAttached(SETTLED, true);
				}
			}
		}
	}

	/** The core piece of {@code start} (the walled city), or null. */
	static @Nullable PoolElementStructurePiece core(StructureStart start) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof PoolElementStructurePiece p && p.getElement().toString().contains("/core")) {
				return p;
			}
		}
		return null;
	}

	/** Where a spot of the core's own frame stands in the world. */
	static BlockPos place(PoolElementStructurePiece core, int[] spot) {
		return core.getPosition().offset(StructureTemplate.transform(new BlockPos(spot[0], spot[1], spot[2]), Mirror.NONE, core.getRotation(),
			BlockPos.ZERO));
	}

	/**
	 * The city's people move in, once its core is loaded and nobody is near or looking (true once done; false to try
	 * again later). Each at their post, kept to it, with their trade.
	 */
	static boolean settle(ServerLevel level, StructureStart start) {
		PoolElementStructurePiece core = core(start);
		if (core == null) {
			return true;
		}
		BoundingBox box = core.getBoundingBox();
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || HearthVillages.seen(level, box)) {
			return false;
		}
		for (Role role : Role.values()) {
			for (int[] spot : role.spots) {
				BlockPos at = place(core, spot);
				LivingEntity who = person(level, role, Vec3.atBottomCenterOf(at));
				if (who == null) {
					continue;
				}
				who.addTag(STAFF_TAG);
				who.addTag(role.tag());
				if (who instanceof net.minecraft.world.entity.Mob mob) {
					mob.setPersistenceRequired();
					mob.setHomeTo(at, role.radius);
				}
				if (who instanceof Villager v) {
					Titansmiths.restock(v);
				}
			}
		}
		JaymosKingdoms.LOGGER.info("A trade city ({}) is lived in at {}", style(level, start), box.getCenter());
		return true;
	}

	/** One of {@code role} at {@code at}, in the world: MCA's villager with MCA (a guard MCA's guard, or else an iron golem). */
	private static @Nullable LivingEntity person(ServerLevel level, Role role, Vec3 at) {
		if (role == Role.GUARD) {
			Villager guard = McaCompat.spawnGuard(level, at);
			if (guard != null) {
				return guard;
			}
			IronGolem golem = EntityTypes.IRON_GOLEM.create(level, EntitySpawnReason.STRUCTURE);
			if (golem == null) {
				return null;
			}
			golem.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
			golem.setPlayerCreated(false);
			return level.addFreshEntity(golem) ? golem : null;
		}
		VillagerProfession job = switch (role) {
			case BANKER -> Professions.CHANGER;
			case RELIC_DEALER -> RELIC_DEALER;
			case TITANSMITH -> TITANSMITH;
			case INNKEEPER -> Professions.COOK;
			case STEWARD -> STEWARD;
			default -> null;
		};
		Villager v = McaCompat.visitor(level, at, job, false);
		if (v != null && job != null) {
			HearthVillages.keepTrade(v, BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(job));
		}
		return v;
	}
}
