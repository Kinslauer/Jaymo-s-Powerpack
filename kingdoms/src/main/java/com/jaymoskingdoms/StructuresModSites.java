package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.SkeletonLord;
import com.jaymoskingdoms.player.faith.Shrine;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.beasts.RedstoneGolem;
import com.jaymoskingdoms.nether.Nether;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * What Kingdoms changes inside GaraKrral's Structures buildings as they are placed, without touching the mod's own files
 * (its licence allows the jar in a modpack only unchanged): each of its pieces gets {@link Changes} added to its place
 * settings ({@code mixin.dungeon.StructuresModPieceMixin}), and its saved creatures pass {@link #keeps}
 * ({@code mixin.dungeon.StructuresModEntityMixin}). Placement itself is {@link PlacementReasons}'.
 * <ul>
 * <li><b>Tree swings</b>: the wild wolves saved beside them are left out; a swing stands by a home, and wild wolves there
 * would be at the family's sheep. The acacia swing's starter bonus chest is a plain house chest instead.</li>
 * <li><b>Silverfish keep</b>: its zombie spawners raise draugr and its skeleton spawners silver skeletons, the Stormborn
 * Tomb's dead (Andy, 2026-12-01: "another stormborn tomb with draugr and a skeleton lord"); a sleeping
 * {@link SkeletonLord} stands in the middle of its top floor.</li>
 * <li><b>Illager fort</b>: its pillager and vindicator spawners are gone; in their place stands a garrison
 * ({@link #GARRISON} each) that stays, so the fort is held, not a mob farm. Its people are captives, chained as they
 * load and taken from the nearest settlement ({@link #prisoner}).</li>
 * <li><b>Castle under siege</b>: the fight saved in it (illagers and ravagers outside, iron golems inside) waits, held
 * still, until a player first comes near; then it is fought, and whoever is left holds the castle. The illager army
 * brings two redstone golems of its own ({@link #SIEGE_GOLEMS}).</li>
 * <li><b>Stone turret</b>: one of its two barrels is the watch's powder store ({@link #POWDER_STORE}: gunpowder, shot,
 * paper and string for cartridges; Andy: "also a gunpowder store").</li>
 * <li><b>Ruined council chamber</b>: its old librarian is the hall's keeper ({@link #KEEPER}), who reads a player the
 * last council's minutes a sitting a day in talk ({@link #councilTale}); the lectern holds the minutes' last page, the
 * lore book {@code the_last_sitting}.</li>
 * <li><b>Chick statues</b>: harvest shrines, a {@link Shrine} given to the Hearthkeeper at the foot of each (Andy: "a
 * harvest shrine to one of the seven patrons if kept rare and by farms").</li>
 * <li><b>Blackstone pit</b>: the Nether gold feud's fighting pit; the first time a player comes near, a Hornkin band and
 * a piglin band are at each other over its gold ({@link #pit}).</li>
 * </ul>
 */
public final class StructuresModSites {
	public static final String MOD = "structures";
	/** Illagers standing where each of the fort's spawners was. */
	static final int GARRISON = 2;
	/** Where the keep's Skeleton Lord sleeps, in its template's own frame: the middle of its top floor. */
	static final BlockPos LORD_AT = new BlockPos(12, 14, 18);
	/** The keep's spawners, re-made: what each raised before, and what it raises now. */
	static final Map<String, String> KEEP_SPAWNERS = Map.of(
		"minecraft:zombie", "jaymoskingdoms:draugr",
		"minecraft:skeleton", "jaymoskingdoms:silver_skeleton");

	/** Where the turret's powder store stands, in its template's frame (one of its two barrels), and what it holds. */
	static final BlockPos TOWER_STORE = new BlockPos(2, 9, 3);
	static final String POWDER_STORE = "jaymoskingdoms:chests/structures_mod/powder_store";
	/** Where each chick statue's Hearthkeeper shrine stands, in its template's frame: on the ground at the statue's foot. */
	static final Map<String, BlockPos> SHRINE_AT = Map.of(
		"chick_statue", new BlockPos(2, 1, 0),
		"chick_statue2", new BlockPos(4, 1, 0));
	/**
	 * Where the siege army's redstone golems stand among the illagers, in the castle's template frame (Andy, 2026-12-01:
	 * "the evil magic has access to stronger golems anyway, like the redstone golem"); the iron golems are the castle's own.
	 */
	static final List<BlockPos> SIEGE_GOLEMS = List.of(new BlockPos(9, 1, 16), new BlockPos(11, 1, 13));
	/** The lore book on the council chamber's lectern. */
	static final String MINUTES = "the_last_sitting";

	/** The template being placed on this thread, while one of the mod's pieces is ({@link #placing}). */
	private static final ThreadLocal<@Nullable Identifier> PLACING = new ThreadLocal<>();

	private StructuresModSites() {
	}

	/** Called as a pool piece starts placing {@code template} (null to clear when it ends). */
	public static void placing(@Nullable Identifier template) {
		if (template == null) {
			PLACING.remove();
		} else {
			PLACING.set(template);
		}
	}

	/** The changes for {@code template}'s placing, or null if it isn't one of the Structures mod's. */
	public static @Nullable StructureProcessor changes(Identifier template) {
		return template.getNamespace().equals(MOD) ? new Changes(template.getPath()) : null;
	}

	/**
	 * Whether a creature saved in the template being placed comes into the world, readying it as it does: the castle under
	 * siege's fighters wait, held still and kept, until a player comes ({@link #visit}).
	 */
	public static boolean keeps(Entity entity) {
		Identifier template = PLACING.get();
		if (template == null || !template.getNamespace().equals(MOD)) {
			return true;
		}
		String name = template.getPath();
		if (name.startsWith("swing") && entity.getType() == EntityTypes.WOLF) {
			return false;
		}
		if (name.equals("castle_war") && entity instanceof Mob mob && !(entity instanceof Villager)) {
			mob.setNoAi(true);
			mob.setPersistenceRequired();
		}
		return true;
	}

	// ---- when a player comes -------------------------------------------------------------------------------------------

	/** How often (ticks) players are looked round for a siege castle they haven't been near yet. */
	static final int EVERY = 100;
	/** How near (chunks, either way) a player is when the siege starts. */
	static final int VISIT_CHUNKS = 5;
	/** How far round the castle's bounds its fighters are looked for (blocks). */
	static final int SPREAD = 16;
	/** The siege castles players have come near (their start chunks), so each starts once. Saved. */
	static final AttachmentType<List<Long>> VISITED = AttachmentRegistry.create(JaymosKingdoms.id("structures_mod_visited"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	static final ResourceKey<Structure> SIEGE = ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(MOD, "castle_war"));
	static final ResourceKey<Structure> FORT = ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(MOD, "pillager_castle"));
	static final ResourceKey<Structure> COUNCIL = ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(MOD, "ruined_council"));
	static final ResourceKey<Structure> PIT = ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(MOD, "nether_arena"));
	/** The pit's two bands: Hornkin warriors and piglins, and one brute on each side. */
	static final int PIT_BAND = 3;
	/** How far the council's keeper keeps from where they stood in the hall (blocks). */
	static final int KEEPER_HOME = 10;
	/** The council minutes' sittings the keeper reads (lang {@code dialogue.chat.jaymoskingdoms.council_tale.<n>}), their waiting and done lines. */
	public static final int COUNCIL_TALES = 5, COUNCIL_WAITS = 3, COUNCIL_DONES = 2;
	/** On the council chamber's keeper: true. Saved. */
	static final AttachmentType<Boolean> KEEPER = AttachmentRegistry.create(JaymosKingdoms.id("council_keeper"),
		builder -> builder.persistent(Codec.BOOL));
	/** On the keeper: each player's sittings heard and the day of the last ("n:day", by UUID). Saved. */
	static final AttachmentType<Map<String, String>> READ = AttachmentRegistry.create(JaymosKingdoms.id("council_keeper_read"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.level() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
					look(level, player, SIEGE);
				} else if (player.level() instanceof ServerLevel level && level.dimension() == Level.NETHER) {
					look(level, player, PIT);
				}
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && !v.isBaby() && !v.hasAttached(Captives.CAPTIVE)) {
				prisoner(level, v);
				keeper(level, v);
			}
		});
	}

	/**
	 * A grown villager come into the world inside the illager fort is its prisoner: held in chains as a captive from the
	 * nearest settlement ({@link Captives}), to be freed and taken home. Done as they load, so the fort's garrison never
	 * gets at them first (MCA swaps the saved villager for its own as it loads; that one is held in turn). The fort is read
	 * from loaded chunks only (the game's own lookup could load or make the fort's start chunk on the server thread, past
	 * the Deck's 60 s watchdog); a villager missed while that chunk isn't loaded is looked at again the next time it loads.
	 */
	static void prisoner(ServerLevel level, Villager v) {
		if (!Loaded.structureWithPieceAt(level, v.blockPosition(), h -> h.is(FORT)).isValid()) {
			return;
		}
		Faction home = Captives.nearestSettlement(level.getServer(), v.blockPosition());
		if (home == null) {
			home = Captives.farSettlement(level.getServer(), v.blockPosition());
		}
		if (home != null) {
			Captives.hold(level, v, home);
		}
	}

	/**
	 * A grown villager come into the world inside the ruined council chamber (its old librarian, or MCA's in their place)
	 * is the hall's keeper: kept, and keeping near the hall. Read from loaded chunks only, as {@link #prisoner} is.
	 */
	static void keeper(ServerLevel level, Villager v) {
		if (v.hasAttached(KEEPER) || !Loaded.structureWithPieceAt(level, v.blockPosition(), h -> h.is(COUNCIL)).isValid()) {
			return;
		}
		v.setAttached(KEEPER, true);
		v.setPersistenceRequired();
		v.setHomeTo(v.blockPosition(), KEEPER_HOME);
	}

	/** {@code e} keeps the ruined council chamber. */
	public static boolean isKeeper(@Nullable Entity e) {
		return e != null && e.hasAttached(KEEPER);
	}

	/**
	 * What the council chamber's keeper tells {@code player} as they open their talk: the next sitting of the last
	 * council's minutes, one a day, never all at once; till the next day a word to come back, and when all is read, that it is.
	 */
	public static Component councilTale(Villager keeper, ServerPlayer player) {
		String who = player.getUUID().toString();
		Map<String, String> read = new HashMap<>(keeper.getAttachedOrElse(READ, Map.of()));
		String[] entry = read.getOrDefault(who, "0:-1").split(":", -1);
		int heard = parse(entry[0]);
		long last = entry.length > 1 ? parse(entry[1]) : -1;
		long day = keeper.level().getGameTime() / 24000L;
		if (heard >= COUNCIL_TALES) {
			return Component.translatable("dialogue.chat.jaymoskingdoms.council_done." + keeper.getRandom().nextInt(COUNCIL_DONES));
		}
		if (heard > 0 && last == day) {
			return Component.translatable("dialogue.chat.jaymoskingdoms.council_wait." + keeper.getRandom().nextInt(COUNCIL_WAITS));
		}
		read.put(who, (heard + 1) + ":" + day);
		keeper.setAttached(READ, read);
		return Component.translatable("dialogue.chat.jaymoskingdoms.council_tale." + heard);
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** Any {@code kind} (the siege castle, the Nether pit) whose start lies in a loaded chunk near {@code player}, not yet visited. */
	private static void look(ServerLevel level, ServerPlayer player, ResourceKey<Structure> kind) {
		Structure siege = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(kind);
		if (siege == null) {
			return;
		}
		ChunkPos at = player.chunkPosition();
		for (int dx = -VISIT_CHUNKS; dx <= VISIT_CHUNKS; dx++) {
			for (int dz = -VISIT_CHUNKS; dz <= VISIT_CHUNKS; dz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(at.x() + dx, at.z() + dz);
				if (chunk == null) {
					continue;
				}
				StructureStart start = chunk.getStartForStructure(siege);
				if (start != null && start.isValid() && firstVisit(level, chunk.getPos())) {
					if (kind == PIT) {
						pit(level, start.getBoundingBox());
					} else {
						visit(level, start.getBoundingBox());
					}
				}
			}
		}
	}

	private static boolean firstVisit(ServerLevel level, ChunkPos start) {
		List<Long> seen = level.getAttachedOrElse(VISITED, List.of());
		long key = start.pack();
		if (seen.contains(key)) {
			return false;
		}
		List<Long> next = new ArrayList<>(seen);
		next.add(key);
		level.setAttached(VISITED, List.copyOf(next));
		return true;
	}

	/**
	 * A player has come near the castle under siege: its waiting fighters start, so the siege is fought before their eyes,
	 * and whoever is left standing holds the castle (Andy's ruling, 2026-11-24: a siege really happens, and the winner
	 * takes the site).
	 */
	static void visit(ServerLevel level, BoundingBox box) {
		AABB around = AABB.of(box).inflate(SPREAD);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, around, m -> m.isNoAi() && !(m instanceof Villager))) {
			mob.setNoAi(false);
		}
		// the army's redstone golems go for the castle's iron golems (they'd only look for players otherwise)
		for (RedstoneGolem golem : level.getEntitiesOfClass(RedstoneGolem.class, around, LivingEntity::isAlive)) {
			level.getEntitiesOfClass(IronGolem.class, around, LivingEntity::isAlive).stream()
				.min(java.util.Comparator.comparingDouble(golem::distanceToSqr))
				.ifPresent(golem::setTarget);
		}
	}

	/**
	 * A player has come near the blackstone pit for the first time: a Hornkin band comes in at one side and a piglin band at
	 * the other, each after the pit's gold, and they fight (the old feud: {@code nether.Hornkin} goes for piglins on sight).
	 */
	static void pit(ServerLevel level, BoundingBox box) {
		int midZ = (box.minZ() + box.maxZ()) / 2;
		band(level, box, box.minX() + 2, midZ, List.of(Nether.HORNKIN, Nether.HORNKIN_BRUTE));
		band(level, box, box.maxX() - 2, midZ, List.of(EntityTypes.PIGLIN, EntityTypes.PIGLIN_BRUTE));
	}

	/** {@link #PIT_BAND} of {@code kinds}' first and one of its second, standing on the pit's floor about {@code x}, {@code z}. */
	private static void band(ServerLevel level, BoundingBox box, int x, int z, List<? extends EntityType<? extends Mob>> kinds) {
		for (int i = 0; i <= PIT_BAND; i++) {
			EntityType<? extends Mob> type = i < PIT_BAND ? kinds.get(0) : kinds.get(1);
			BlockPos at = floor(level, box, x, z + (i - PIT_BAND / 2) * 2);
			Mob mob = at == null ? null : type.create(level, EntitySpawnReason.EVENT);
			if (mob == null) {
				continue;
			}
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			mob.setPersistenceRequired();
			level.addFreshEntityWithPassengers(mob);
		}
	}

	/** The highest spot in the pit's bounds at {@code x}, {@code z} with ground under it and room for two, or null. */
	private static @Nullable BlockPos floor(ServerLevel level, BoundingBox box, int x, int z) {
		for (int y = box.maxY(); y > box.minY(); y--) {
			BlockPos at = new BlockPos(x, y, z);
			if (level.getBlockState(at.below()).isSolid() && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) {
				return at;
			}
		}
		return null;
	}

	/** The block changes for one of the mod's templates, by its name ({@code dungeon}, {@code pillager_castle}...). */
	static final class Changes implements StructureProcessor {
		private static final MapCodec<Changes> CODEC = MapCodec.unit(() -> new Changes(""));
		private final String template;

		Changes(String template) {
			this.template = template;
		}

		@Override
		public MapCodec<? extends StructureProcessor> codec() {
			return CODEC;
		}

		@Override
		public List<StructureTemplate.StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pivot,
			List<StructureTemplate.StructureBlockInfo> originals, List<StructureTemplate.StructureBlockInfo> processed, StructurePlaceSettings settings) {
			List<StructureTemplate.StructureBlockInfo> out = new ArrayList<>(processed.size());
			for (StructureTemplate.StructureBlockInfo info : processed) {
				out.add(change(level, info, settings, offset));
			}
			BlockPos shrine = SHRINE_AT.get(this.template);
			if (shrine != null) {
				shrine(out, StructureTemplate.calculateRelativePosition(settings, shrine).offset(offset));
			}
			if (this.template.equals("castle_war") && level instanceof WorldGenLevel gen) {
				for (BlockPos golem : SIEGE_GOLEMS) {
					BlockPos at = StructureTemplate.calculateRelativePosition(settings, golem).offset(offset);
					if (settings.getBoundingBox() != null && settings.getBoundingBox().isInside(at)) {
						siegeGolem(gen, at);
					}
				}
			}
			if (this.template.equals("dungeon")) {
				BlockPos at = StructureTemplate.calculateRelativePosition(settings, LORD_AT).offset(offset);
				if (settings.getBoundingBox() != null && settings.getBoundingBox().isInside(at) && level instanceof WorldGenLevel gen) {
					sleepingLord(gen, at);
				}
			}
			return out;
		}

		/** The Hearthkeeper's shrine at {@code at}, in place of the air the statue's template leaves there. */
		private static void shrine(List<StructureTemplate.StructureBlockInfo> out, BlockPos at) {
			BlockState given = Healing.SHRINE.defaultBlockState().setValue(Shrine.DEDICATION, Shrine.Dedication.HEARTHKEEPER);
			for (int i = 0; i < out.size(); i++) {
				if (out.get(i).pos().equals(at)) {
					out.set(i, new StructureTemplate.StructureBlockInfo(at, given, null));
					return;
				}
			}
			out.add(new StructureTemplate.StructureBlockInfo(at, given, null));
		}

		private StructureTemplate.StructureBlockInfo change(ServerLevelAccessor level, StructureTemplate.StructureBlockInfo info, StructurePlaceSettings settings, BlockPos offset) {
			if (this.template.equals("ruined_council") && info.state().is(Blocks.LECTERN)) {
				return minutes(level, info);
			}
			CompoundTag nbt = info.nbt();
			if (nbt == null) {
				return info;
			}
			if (this.template.equals("mini_tower") && info.pos().equals(StructureTemplate.calculateRelativePosition(settings, TOWER_STORE).offset(offset))) {
				CompoundTag copy = nbt.copy();
				copy.putString("LootTable", POWDER_STORE);
				return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), copy);
			}
			if (nbt.getStringOr("LootTable", "").equals("minecraft:chests/spawn_bonus_chest")) {
				CompoundTag copy = nbt.copy();
				copy.putString("LootTable", "minecraft:chests/village/village_plains_house");
				return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), copy);
			}
			if (!info.state().is(Blocks.SPAWNER)) {
				return info;
			}
			String raised = nbt.getCompoundOrEmpty("SpawnData").getCompoundOrEmpty("entity").getStringOr("id", "");
			if (this.template.equals("dungeon") && KEEP_SPAWNERS.containsKey(raised)) {
				CompoundTag copy = nbt.copy();
				CompoundTag entity = new CompoundTag();
				entity.putString("id", KEEP_SPAWNERS.get(raised));
				CompoundTag data = new CompoundTag();
				data.put("entity", entity);
				copy.put("SpawnData", data);
				copy.remove("SpawnPotentials");
				return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), copy);
			}
			if (this.template.equals("pillager_castle")) {
				if (settings.getBoundingBox() != null && settings.getBoundingBox().isInside(info.pos())) {
					garrison(level, info.pos(), raised);
				}
				return new StructureTemplate.StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null);
			}
			return info;
		}
	}

	/** The council chamber's lectern, with the last council's minutes open on it (the lore book {@link #MINUTES}). */
	static StructureTemplate.StructureBlockInfo minutes(ServerLevelAccessor level, StructureTemplate.StructureBlockInfo info) {
		ItemStack book = LoreBooks.book(MINUTES);
		if (book.isEmpty()) {
			return info;
		}
		CompoundTag nbt = info.nbt() == null ? new CompoundTag() : info.nbt().copy();
		ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), book)
			.ifSuccess(tag -> nbt.put("Book", tag));
		if (!nbt.contains("Book")) {
			return info;
		}
		nbt.putInt("Page", 0);
		nbt.putString("id", "minecraft:lectern");
		return new StructureTemplate.StructureBlockInfo(info.pos(), info.state().setValue(LecternBlock.HAS_BOOK, true), nbt);
	}

	/** {@link #GARRISON} of what a fort spawner raised, standing at {@code at}, kept (they hold the fort). */
	static void garrison(ServerLevelAccessor level, BlockPos at, String raised) {
		Identifier id = Identifier.tryParse(raised);
		EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		if (type == null) {
			return;
		}
		for (int i = 0; i < GARRISON; i++) {
			Entity e = type.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (!(e instanceof Mob mob)) {
				return;
			}
			mob.snapTo(at.getX() + 0.5 + (i - 0.5) * 0.6, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.STRUCTURE, null);
			mob.setPersistenceRequired();
			level.addFreshEntityWithPassengers(mob);
		}
	}

	/** One of the siege army's redstone golems at {@code at}, held still and kept till a player comes, if it fits there. */
	static void siegeGolem(WorldGenLevel level, BlockPos at) {
		RedstoneGolem golem = Beasts.REDSTONE_GOLEM.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (golem == null) {
			return;
		}
		golem.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90.0F, 0.0F);
		if (level.noCollision(golem)) {
			golem.setNoAi(true);
			golem.setPersistenceRequired();
			level.addFreshEntityWithPassengers(golem);
		}
	}

	/** The keep's Skeleton Lord, asleep at {@code at} (as {@link GolemLairs} lays one), if he fits there. */
	static void sleepingLord(WorldGenLevel level, BlockPos at) {
		SkeletonLord lord = SkeletonLord.TYPE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (lord == null) {
			return;
		}
		float yaw = level.getRandom().nextFloat() * 360.0F;
		lord.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		lord.yHeadRot = yaw;
		lord.yBodyRot = yaw;
		if (level.noCollision(lord)) {
			lord.sleep();
			level.addFreshEntityWithPassengers(lord);
		}
	}
}
