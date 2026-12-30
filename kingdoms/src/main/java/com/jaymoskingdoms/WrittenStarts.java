package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Written starts (Andy, 2026-11-25: "is there a way i could curate a start like an adventure map? placing items and gear
 * specifically how i want? fostering a linear progression?"): a start someone built by hand, as an adventure map is, and
 * the life story's road {@link LifeStory.Start#WRITTEN} that wakes a newcomer in it. How to make one is in
 * {@code docs/WrittenStarts.md}.
 *
 * <p><b>What a start is.</b> One JSON file, {@code data/<ns>/written_starts/<id>.json}: the saved build it raises (a
 * structure-block save, {@code data/<ns>/structure/...nbt}, with everything its maker put in its chests, barrels, stands and
 * frames), which layer of it is the ground, how often it's drawn against the others, and the tale ({@link Tales}, its
 * {@code "start": {"by": "written"}}) that leads the player through it step by step.
 *
 * <p><b>The marks in the build.</b> Structure blocks in Data mode, named in their box: {@code spawn} (where they wake,
 * {@code spawn:north} to face north as the build was saved), {@code place:<key>} (a spot the tale's places
 * {@code "at": "written"} can name) and {@code gate:<key>} (what a tale step's {@code "opens"} opens). One gate mark: the
 * doors, trapdoors and fence gates touching it swing open and the iron bars touching it (and bars joined to those) are
 * taken away. Two or more marks of one gate: everything in the box between them opens, or is taken away if it can't. Every
 * structure block in the build is gone once it stands.
 *
 * <p><b>Where it stands.</b> Each player who takes the road gets a build of their own: out in the wild, from their own
 * setting-out point ({@link LifeStory}), on dry, natural, level ground, {@link #TOWN_KEEP} from any settlement's seat (a
 * way-hut is for those caught between towns). A party mate who takes the road after them wakes beside them in theirs.
 * The land is made behind the loading screen first, as every start's is. Once raised it stays: a new life raises another.
 *
 * <p><b>Shared starts.</b> (Andy, 2026-11-25: "Both, chosen per start") A start whose file says {@code "shared": true} is
 * raised once for the whole world, and every newcomer who draws it wakes in that same build, with the tale of their own:
 * at {@code "at": [x, z]} (on the ground there) or {@code [x, y, z]} (its ground layer at y), unturned, as its maker
 * placed it; with no {@code "at"}, wherever the first newcomer's start search set it down. What the first ones took from
 * its chests is gone for those after, and its opened gates stay open.
 */
public final class WrittenStarts {
	/** How far the ground under a build may rise and fall (blocks). */
	static final int FLAT = 2;
	/**
	 * With no site that level near the spot, the flattest dry one whose ground rises and falls at most this far is taken and
	 * levelled for the build ({@link #levelGround}), so a written start isn't lost to hilly land (Andy, 2026-12-20: "my start
	 * couldnt be found again").
	 */
	static final int LEVEL_MOST = 8;
	/** How far from the spot the start search chose a level site is looked for, and the step between the sites looked at. */
	static final int SITE_REACH = 24, SITE_STEP = 6;
	/** No build stands this near a settlement's seat. */
	static final int TOWN_KEEP = 96;
	/** How far earth is filled down under a build's bottom layer where the land fell away. */
	static final int FILL_DOWN = 8;
	/** The most blocks one gate mark takes in (bars joined to bars). */
	static final int GATE_MOST = 64;

	/** A written start as read from its file. */
	record Def(String id, Identifier structure, int ground, int weight, String tale, boolean bare, boolean shared, @Nullable BlockPos at, boolean atGround, boolean guided) {
	}

	private static Map<String, Def> all = Map.of();

	/**
	 * Where a player's written start stands: which one, its spot, its marks (key to spot), its gates (key to the blocks they
	 * open), and its frame: a spread of the build's own blocks as raised ({@code frame} spots, {@code frameBlocks} their
	 * block ids), to tell later whether it still stands ({@link #standing}). Empty for a build raised before it was kept.
	 */
	record Placed(String start, long place, Map<String, Long> marks, Map<String, List<Long>> gates, float yaw, List<Long> frame, List<String> frameBlocks) {
		static final Codec<Placed> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("start").forGetter(Placed::start),
				Codec.LONG.fieldOf("place").forGetter(Placed::place),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("marks", Map.of()).forGetter(Placed::marks),
				Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf()).optionalFieldOf("gates", Map.of()).forGetter(Placed::gates),
				Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Placed::yaw),
				Codec.LONG.listOf().optionalFieldOf("frame", List.of()).forGetter(Placed::frame),
				Codec.STRING.listOf().optionalFieldOf("frame_blocks", List.of()).forGetter(Placed::frameBlocks))
			.apply(i, Placed::new));
	}

	/** How many of a build's blocks its frame keeps, and the share of them that must still be there for it to stand. */
	static final int FRAME = 48;
	static final double FRAME_STANDING = 1.0 / 3.0;

	/**
	 * Written starts whose build was found without the marks it and its tale need (a build read as nothing has none): never
	 * drawn again until the data is loaded again, so nobody wakes in an empty hole with a tale pointing at nothing.
	 */
	private static final Set<String> BROKEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** On the overworld: the shared starts raised so far (start id to where it stands). */
	static final AttachmentType<Map<String, Placed>> SHARED = AttachmentRegistry.create(JaymosKingdoms.id("written_starts_shared"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Placed.CODEC)));

	/** On a player: the written start they woke in this life (kept through a death; a new life's replaces it). */
	static final AttachmentType<Placed> PLACED = AttachmentRegistry.create(JaymosKingdoms.id("written_start"),
		builder -> builder.persistent(Placed.CODEC).copyOnDeath());
	/**
	 * The gates of a player's written start that its tale has opened ({@link #open}). Until it has, while the tale is still
	 * going, a gate's doors and fence gates don't open by hand (Andy's pick for the guided first hour, 2026-12-30: "the gate
	 * is shut until she opens it for you, so nobody wanders out by accident").
	 */
	static final AttachmentType<List<String>> OPENED = AttachmentRegistry.create(JaymosKingdoms.id("written_start_opened"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** What {@link #raise} set up: where to stand, which way to look, and the start's place. */
	record Raised(Vec3 feet, float yaw, BlockPos place) {
	}

	private WrittenStarts() {
	}

	static void register() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(Woke.TYPE, Woke.CODEC);
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) ->
			player instanceof ServerPlayer sp && held(sp, hit.getBlockPos()) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		// (a cutscene's cue that opens the build's gate as it plays: "outcome": "written_gate.<key>")
		for (String key : List.of("yard", "gate")) {
			StoryScenes.outcome("written_gate." + key, (player, playing) -> {
				open(player, List.of(key));
				return List.of();
			});
		}
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosKingdoms.id("written_starts"),
			new SimpleJsonResourceReloadListener<>(ExtraCodecs.JSON, FileToIdConverter.json("written_starts")) {
				@Override
				protected void apply(Map<Identifier, JsonElement> loaded, ResourceManager manager, ProfilerFiller profiler) {
					Map<String, Def> read = new LinkedHashMap<>();
					loaded.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
						Def def = read(e.getKey(), e.getValue());
						if (def != null) {
							read.put(def.id(), def);
						}
					});
					all = read;
					BROKEN.clear();
				}
			});
	}

	private static @Nullable Def read(Identifier file, JsonElement json) {
		String id = file.getNamespace().equals(JaymosKingdoms.MOD_ID) ? file.getPath() : file.toString();
		if (!json.isJsonObject()) {
			JaymosKingdoms.LOGGER.warn("Written start {} is not a JSON object; left out", id);
			return null;
		}
		JsonObject o = json.getAsJsonObject();
		Identifier structure = Identifier.tryParse(GsonHelper.getAsString(o, "structure", ""));
		if (structure == null) {
			JaymosKingdoms.LOGGER.warn("Written start {} names no structure; left out", id);
			return null;
		}
		BlockPos at = null;
		boolean atGround = false;
		if (o.has("at")) {
			com.google.gson.JsonArray a = GsonHelper.getAsJsonArray(o, "at");
			if (a.size() == 2) {
				at = new BlockPos(a.get(0).getAsInt(), 0, a.get(1).getAsInt());
				atGround = true;
			} else if (a.size() == 3) {
				at = new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
			} else {
				JaymosKingdoms.LOGGER.warn("Written start {}: 'at' must be [x, z] or [x, y, z]; it's ignored", id);
			}
		}
		return new Def(id, structure, Math.max(0, GsonHelper.getAsInt(o, "ground", 0)), Math.max(1, GsonHelper.getAsInt(o, "weight", 1)),
			GsonHelper.getAsString(o, "tale", ""), GsonHelper.getAsBoolean(o, "bare", false), GsonHelper.getAsBoolean(o, "shared", false), at, atGround,
			GsonHelper.getAsBoolean(o, "guided", false));
	}

	/** Whether any written start is loaded (with none, the road is shut: {@link RoadLocks#shutKeys}). */
	static boolean any() {
		return !all.isEmpty();
	}

	/**
	 * A written start by weight, or null with none. The {@code guided} ones are only for who asked for a guided first hour
	 * ({@link LifeStory#GUIDED}), and they get one of those as long as there is one that stands.
	 */
	static @Nullable Def pick(RandomSource random, boolean guided) {
		int total = 0;
		for (Def d : all.values()) {
			total += BROKEN.contains(d.id()) || d.guided() != guided ? 0 : d.weight();
		}
		if (total <= 0 && guided) {
			return pick(random, false);
		}
		if (total <= 0) {
			return null;
		}
		int lot = random.nextInt(total);
		for (Def d : all.values()) {
			if (BROKEN.contains(d.id()) || d.guided() != guided) {
				continue;
			}
			lot -= d.weight();
			if (lot < 0) {
				return d;
			}
		}
		return null;
	}

	/** Whether {@code player}'s written start says to wake with nothing but what its build holds and its tale hands over. */
	static boolean bare(ServerPlayer player) {
		Placed placed = player.getAttached(PLACED);
		Def def = placed == null ? null : all.get(placed.start());
		return def != null && def.bare();
	}

	/**
	 * Raises a written start for {@code player} near {@code near} (a spot the start search chose; null: none found) and notes
	 * it on them; the spot to wake at, or null: no start is loaded, its build is missing, no level site is near, or the land
	 * isn't made yet (then {@code wanted} asks for it, and the start is tried again once it's made). A shared start already
	 * raised isn't raised again: they wake in it.
	 */
	static @Nullable Raised raise(ServerLevel level, ServerPlayer player, @Nullable BlockPos near, RandomSource random, LifeStory.@Nullable Wanted wanted) {
		// (the build an earlier try drew is kept, so the land asked for then is the land it needs now)
		Def def = wanted != null && wanted.writtenDef != null ? all.get(wanted.writtenDef) : null;
		if (def == null) {
			def = pick(random, player.hasAttached(LifeStory.GUIDED));
			if (def == null) {
				return null;
			}
			if (wanted != null) {
				wanted.writtenDef = def.id();
				wanted.writtenTurn = null;
			}
		}
		Map<String, Placed> shared = level.getAttachedOrElse(SHARED, Map.of());
		Placed standing = def.shared() ? shared.get(def.id()) : null;
		if (standing != null) {
			player.setAttached(PLACED, standing);
			Long spawn = standing.marks().get("spawn");
			BlockPos place = BlockPos.of(standing.place());
			Vec3 feet = spawn != null ? Vec3.atBottomCenterOf(BlockPos.of(spawn)) : Vec3.atBottomCenterOf(level.getHeightmapPos(
				net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place));
			return new Raised(feet, standing.yaw(), place);
		}
		Optional<StructureTemplate> found = level.getServer().getStructureTemplateManager().get(def.structure());
		if (found.isEmpty() || found.get().getSize().getX() == 0) {
			JaymosKingdoms.LOGGER.warn("Written start {}: no build {}", def.id(), def.structure());
			return null;
		}
		StructureTemplate template = found.get();
		Set<String> missing = missingMarks(template, def);
		if (!missing.isEmpty()) {
			// (its build stands whole with everything its tale points at, or it isn't raised at all: another start is drawn)
			JaymosKingdoms.LOGGER.error("Written start {}: its build {} lacks the marks {} (read as nothing, or saved without them); it won't be drawn",
				def.id(), def.structure(), missing);
			BROKEN.add(def.id());
			if (wanted != null) {
				wanted.writtenDef = null;
				wanted.writtenTurn = null;
			}
			return null;
		}
		// (one put where its maker said stands as they saved it; the rest are turned any way)
		Rotation rotation = def.at() != null ? Rotation.NONE : wanted != null && wanted.writtenTurn != null ? wanted.writtenTurn : Rotation.getRandom(random);
		if (wanted != null) {
			wanted.writtenTurn = rotation;
		}
		BlockPos pivot = new BlockPos(template.getSize().getX() / 2, 0, template.getSize().getZ() / 2);
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setRotationPivot(pivot).setIgnoreEntities(false);
		BlockPos origin = def.at() != null ? fixed(level, template, settings, pivot, def, wanted)
			: near == null ? null : site(level, template, settings, pivot, def.ground(), near, wanted);
		if (origin == null) {
			return null;
		}
		BoundingBox box = template.getBoundingBox(settings, origin);
		if (def.at() == null) {
			levelGround(level, box, origin.getY() + def.ground());
		}
		template.placeInWorld(level, origin, origin, settings, random, Block.UPDATE_ALL);
		fillUnder(level, box);
		// the marks: read, then taken out of the world
		Map<String, Long> marks = new HashMap<>();
		Map<String, List<BlockPos>> gateMarks = new LinkedHashMap<>();
		Vec3 feet = null;
		float yaw = random.nextFloat() * 360.0F;
		for (StructureTemplate.StructureBlockInfo info : template.filterBlocks(origin, settings, Blocks.STRUCTURE_BLOCK)) {
			level.setBlock(info.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			if (info.nbt() == null || !info.nbt().getStringOr("mode", "").equalsIgnoreCase("DATA")) {
				continue;
			}
			String mark = info.nbt().getStringOr("metadata", "").trim();
			if (mark.equals("spawn") || mark.startsWith("spawn:")) {
				feet = Vec3.atBottomCenterOf(info.pos());
				Direction facing = mark.length() > 6 ? Direction.byName(mark.substring(6)) : null;
				if (facing != null && facing.getAxis() != Direction.Axis.Y) {
					yaw = rotation.rotate(facing).toYRot();
				}
				marks.put("spawn", info.pos().asLong());
			} else if (mark.startsWith("place:") && mark.length() > 6) {
				marks.put(mark.substring(6), info.pos().asLong());
			} else if (mark.startsWith("gate:") && mark.length() > 5) {
				gateMarks.computeIfAbsent(mark.substring(5), k -> new ArrayList<>()).add(info.pos());
			}
		}
		Map<String, List<Long>> gates = new HashMap<>();
		for (Map.Entry<String, List<BlockPos>> e : gateMarks.entrySet()) {
			gates.put(e.getKey(), gate(level, e.getValue()));
		}
		BlockPos place = box.getCenter();
		if (feet == null) {
			// (a build with no spawn mark: its middle, on its ground layer)
			feet = Vec3.atBottomCenterOf(new BlockPos(place.getX(), origin.getY() + def.ground() + 1, place.getZ()));
			JaymosKingdoms.LOGGER.warn("Written start {} has no spawn mark; waking at its middle", def.id());
		}
		feet = wakeSpot(level, feet, box);
		// (where they woke, for those who wake in a shared start after them)
		marks.put("spawn", BlockPos.containing(feet).asLong());
		List<Long> frame = new ArrayList<>();
		List<String> frameBlocks = new ArrayList<>();
		frame(level, box, origin.getY() + def.ground(), frame, frameBlocks);
		Placed placed = new Placed(def.id(), place.asLong(), Map.copyOf(marks), Map.copyOf(gates), yaw, List.copyOf(frame), List.copyOf(frameBlocks));
		player.setAttached(PLACED, placed);
		player.removeAttached(OPENED);
		if (def.guided()) {
			morning(level, player);
		}
		if (def.shared()) {
			Map<String, Placed> now = new HashMap<>(shared);
			now.put(def.id(), placed);
			level.setAttached(SHARED, Map.copyOf(now));
		}
		JaymosKingdoms.LOGGER.info("Written start {} raised{} for {} at {}", def.id(), def.shared() ? " (shared)" : "", player.getName().getString(), place);
		return new Raised(feet, yaw, place);
	}

	/**
	 * The marks {@code def}'s build lacks: those its tale's places and gates name ({@link Tales#writtenNeeds}), or, with
	 * none named, "any mark at all" when it has none (a build read as all air has no structure blocks left).
	 */
	private static Set<String> missingMarks(StructureTemplate template, Def def) {
		Set<String> have = new HashSet<>();
		for (StructureTemplate.StructureBlockInfo info : template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRUCTURE_BLOCK)) {
			if (info.nbt() != null && info.nbt().getStringOr("mode", "").equalsIgnoreCase("DATA")) {
				String mark = info.nbt().getStringOr("metadata", "").trim();
				have.add(mark.equals("spawn") || mark.startsWith("spawn:") ? "spawn" : mark);
			}
		}
		Set<String> missing = new java.util.TreeSet<>(Tales.writtenNeeds(def.tale()));
		missing.removeAll(have);
		if (have.isEmpty() && missing.isEmpty()) {
			missing.add("any mark at all");
		}
		return missing;
	}

	/**
	 * The build's frame, just raised in {@code box}: up to {@link #FRAME} of its own blocks from its ground layer
	 * ({@code floor}) up, spread through it, with their block ids. Ground, sand, stone, snow, ice, water and plants are left out.
	 */
	private static void frame(ServerLevel level, BoundingBox box, int floor, List<Long> spots, List<String> blocks) {
		List<BlockPos> all = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), Math.max(box.minY(), floor), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (s.isAir() || s.canBeReplaced() || !level.getFluidState(p).isEmpty() || s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND)
				|| s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(BlockTags.LEAVES)) {
				continue;
			}
			all.add(p.immutable());
		}
		int step = Math.max(1, (all.size() + FRAME - 1) / FRAME);
		for (int i = 0; i < all.size() && spots.size() < FRAME; i += step) {
			BlockPos p = all.get(i);
			spots.add(p.asLong());
			blocks.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString());
		}
	}

	/**
	 * Whether {@code placed}'s build still stands: at least {@link #FRAME_STANDING} of its frame still the blocks it was
	 * raised with. True while that can't be told (no frame kept, or its land not loaded).
	 */
	static boolean standing(ServerLevel level, Placed placed) {
		List<Long> frame = placed.frame();
		if (frame.isEmpty() || frame.size() != placed.frameBlocks().size()) {
			return true;
		}
		int left = 0;
		for (int i = 0; i < frame.size(); i++) {
			BlockPos p = BlockPos.of(frame.get(i));
			if (!level.isLoaded(p)) {
				return true;
			}
			if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString().equals(placed.frameBlocks().get(i))) {
				left++;
			}
		}
		return left >= frame.size() * FRAME_STANDING;
	}

	/**
	 * Whether {@code player}'s written start can no longer hold its tale's place marked {@code mark}: its build never had
	 * that mark (it stood as nothing), or they're near it and it's been knocked down. False with no written start of theirs.
	 */
	static boolean gone(ServerPlayer player, String mark) {
		Placed placed = player.getAttached(PLACED);
		if (placed == null) {
			return false;
		}
		if (!placed.marks().containsKey(mark)) {
			return true;
		}
		ServerLevel overworld = player.level().getServer().overworld();
		if (player.level() != overworld) {
			return false;
		}
		BlockPos at = BlockPos.of(placed.place());
		double dx = at.getX() + 0.5 - player.getX(), dz = at.getZ() + 0.5 - player.getZ();
		return dx * dx + dz * dz <= (double)Tales.SET_OUT_RANGE * Tales.SET_OUT_RANGE && !standing(overworld, placed);
	}

	/**
	 * Where a start with an {@code "at"} stands: its middle on that column, its ground layer at the given height or on the
	 * ground's top there; null while its land isn't made (asked of {@code wanted}).
	 */
	private static @Nullable BlockPos fixed(ServerLevel level, StructureTemplate template, StructurePlaceSettings settings, BlockPos pivot, Def def,
		LifeStory.@Nullable Wanted wanted) {
		BlockPos centre = def.at();
		BlockPos at = new BlockPos(centre.getX() - pivot.getX(), 0, centre.getZ() - pivot.getZ());
		BoundingBox box = template.getBoundingBox(settings, at);
		if (!Loaded.made(level, box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1)) {
			wantBox(level, box, wanted);
			return null;
		}
		int y = centre.getY();
		if (def.atGround()) {
			y = WaysideInns.groundY(level, centre.getX(), centre.getZ());
			if (y == Integer.MIN_VALUE) {
				// (built on, or wet: the top of whatever is there)
				y = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre).getY() - 1;
			}
		}
		return new BlockPos(at.getX(), y - def.ground(), at.getZ());
	}

	/**
	 * Where {@code template} can stand, near {@code near}: its origin, the ground layer on the ground's top; or null. A site
	 * whose land isn't made is asked of {@code wanted} and passed over for now. A site level within {@link #FLAT} is taken
	 * at once; with none, the flattest dry one within {@link #LEVEL_MOST} (its ground is levelled when the build goes up).
	 * With none of those either, the log says what turned the sites down.
	 */
	private static @Nullable BlockPos site(ServerLevel level, StructureTemplate template, StructurePlaceSettings settings, BlockPos pivot, int ground,
		BlockPos near, LifeStory.@Nullable Wanted wanted) {
		if (wanted != null) {
			// every site looked at lies in this square: all its land is asked for in one go and looked at once it's made.
			// Asked for a few chunks a try, the search was always short of land. Every chunk of it is asked for, loaded or
			// not, so the wait holds the whole square loaded and ends only once all of it is at once: asked for only what
			// wasn't loaded, land made on an earlier try had unloaded again by the next, and a start waited 147 tries
			// (Deck, 2026-12-20) for 4 to 24 chunks a time
			BoundingBox middle = template.getBoundingBox(settings, new BlockPos(near.getX() - pivot.getX(), 0, near.getZ() - pivot.getZ()));
			int minX = middle.minX() - SITE_REACH - 1, minZ = middle.minZ() - SITE_REACH - 1;
			int maxX = middle.maxX() + SITE_REACH + 1, maxZ = middle.maxZ() + SITE_REACH + 1;
			if (!Loaded.made(level, minX, minZ, maxX, maxZ)) {
				wantWhole(minX, minZ, maxX, maxZ, wanted);
				return null;
			}
		}
		MinecraftServer server = level.getServer();
		List<BlockPos> seats = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.seat() != null && !f.fallen()) {
				seats.add(f.seat());
			}
		}
		BlockPos roughest = null;
		int roughestRise = Integer.MAX_VALUE;
		// (why sites were passed over, for the log when none will do)
		int unmade = 0, byTown = 0, steep = 0, tooHigh = 0;
		Map<String, Integer> badGround = new java.util.TreeMap<>();
		for (int r = 0; r <= SITE_REACH; r += SITE_STEP) {
			for (int dx = -r; dx <= r; dx += SITE_STEP) {
				for (int dz = -r; dz <= r; dz += SITE_STEP) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					BlockPos centre = near.offset(dx, 0, dz);
					BlockPos at = new BlockPos(centre.getX() - pivot.getX(), 0, centre.getZ() - pivot.getZ());
					BoundingBox box = template.getBoundingBox(settings, at);
					if (!Loaded.made(level, box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1)) {
						wantBox(level, box, wanted);
						unmade++;
						continue;
					}
					boolean nearTown = false;
					for (BlockPos seat : seats) {
						if (Math.hypot(seat.getX() - centre.getX(), seat.getZ() - centre.getZ()) < TOWN_KEEP) {
							nearTown = true;
						}
					}
					if (nearTown) {
						byTown++;
						continue;
					}
					int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, count = 0;
					long sum = 0;
					for (int x = box.minX(); x <= box.maxX() && lo != Integer.MIN_VALUE; x++) {
						for (int z = box.minZ(); z <= box.maxZ(); z++) {
							int y = WaysideInns.groundY(level, x, z);
							if (y == Integer.MIN_VALUE || !dryUnder(level, x, y, z, ground)) {
								lo = Integer.MIN_VALUE;
								BlockPos top = WaysideInns.groundTop(level, x, z);
								String what = y != Integer.MIN_VALUE || !level.getFluidState(top).isEmpty() || !level.getFluidState(top.above()).isEmpty() ? "wet or icy"
									: net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(top).getBlock()).toString();
								badGround.merge(what, 1, Integer::sum);
								break;
							}
							lo = Math.min(lo, y);
							hi = Math.max(hi, y);
							sum += y;
							count++;
						}
					}
					if (lo == Integer.MIN_VALUE || count == 0) {
						continue;
					}
					if (hi - lo > LEVEL_MOST) {
						steep++;
						continue;
					}
					int y = (int)Math.round(sum / (double)count);
					BlockPos origin = new BlockPos(at.getX(), y - ground, at.getZ());
					if (!level.isInsideBuildHeight(origin) || !level.isInsideBuildHeight(origin.above(template.getSize().getY()))) {
						tooHigh++;
						continue;
					}
					if (hi - lo <= FLAT) {
						return origin;
					}
					if (hi - lo < roughestRise) {
						roughest = origin;
						roughestRise = hi - lo;
					}
				}
			}
		}
		if (roughest == null) {
			JaymosKingdoms.LOGGER.info("Written start: no site round {}, {}: {} too steep, {} by a town, {} out of the world's height, {} not made yet, on ground that won't do {}",
				near.getX(), near.getZ(), steep, byTown, tooHigh, unmade, badGround);
		}
		return roughest;
	}

	/**
	 * Levels the ground under a build about to be raised in {@code box}, its ground layer at {@code floor}: in each column
	 * of its footprint, land standing above the floor (and the trunks, leaves and plants on it) is cleared up to the box's
	 * top, and land below it is filled up to just under it, so a site taken on rough ground has no hill poking through the
	 * build and no gap under its floor. Built and wet blocks are left as they are (a site is dry and natural to be taken).
	 */
	static void levelGround(ServerLevel level, BoundingBox box, int floor) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				int top = WaysideInns.groundY(level, x, z);
				if (top == Integer.MIN_VALUE) {
					continue;
				}
				for (int y = floor + 1; y <= box.maxY(); y++) {
					at.set(x, y, z);
					BlockState s = level.getBlockState(at);
					if (s.isAir() || !level.getFluidState(at).isEmpty()) {
						continue;
					}
					if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() || WaysideInns.natural(s)) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
				BlockState fill = level.getBlockState(at.set(x, top, z)).is(BlockTags.BASE_STONE_OVERWORLD)
					? Blocks.STONE.defaultBlockState() : Blocks.DIRT.defaultBlockState();
				for (int y = top + 1; y < floor; y++) {
					at.set(x, y, z);
					BlockState s = level.getBlockState(at);
					if (s.isAir() || s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) {
						level.setBlock(at, fill, Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}

	/**
	 * Whether the ground at {@code x, y, z} is land and not a frozen lake or sea: its top isn't ice, and nothing down to the
	 * build's bottom layer ({@code ground} under it, where a cellar is dug) is wet. Ice is level and counts as natural
	 * ground for an inn's footing, so a hut was set down on a frozen lake (2026-12-19), its cellar dug into the water.
	 */
	static boolean dryUnder(ServerLevel level, int x, int y, int z, int ground) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
		if (level.getBlockState(at).is(BlockTags.ICE)) {
			return false;
		}
		for (int i = 0; i <= ground; i++) {
			at.setY(y - i);
			if (!level.getFluidState(at).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Where to wake in a raised build: {@code feet} if a body can stand there (dry, room for head, something solid to stand
	 * on); else the nearest such spot inside {@code box}, middle layers first; else {@code feet}. So a newcomer never wakes
	 * in water or in a wall, whatever went wrong with the build (2026-12-19: one with none of its blocks woke in a lake).
	 */
	static Vec3 wakeSpot(ServerLevel level, Vec3 feet, BoundingBox box) {
		BlockPos at = BlockPos.containing(feet);
		if (standable(level, at)) {
			return feet;
		}
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			double d = p.distSqr(at);
			if (d < bestDist && standable(level, p)) {
				best = p.immutable();
				bestDist = d;
			}
		}
		if (best == null) {
			JaymosKingdoms.LOGGER.warn("Written start: nowhere dry to stand in the build at {}; waking at {}", box.getCenter(), at);
			return feet;
		}
		JaymosKingdoms.LOGGER.warn("Written start: {} isn't dry standing room; waking at {} in the build instead", at, best);
		return Vec3.atBottomCenterOf(best);
	}

	/** A body can stand at {@code feet}: it and the block over it are open and dry, and the block under it holds them up. */
	static boolean standable(ServerLevel level, BlockPos feet) {
		BlockPos head = feet.above(), under = feet.below();
		return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() && level.getFluidState(feet).isEmpty()
			&& level.getBlockState(head).getCollisionShape(level, head).isEmpty() && level.getFluidState(head).isEmpty()
			&& level.getBlockState(under).isFaceSturdy(level, under, Direction.UP);
	}

	/** Requests every unloaded chunk overlapping {@code box} (with its 1-block margin) from {@code wanted}. */
	private static void wantBox(ServerLevel level, BoundingBox box, LifeStory.@Nullable Wanted wanted) {
		wantArea(level, box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1, wanted);
	}

	/**
	 * Requests every chunk under the columns {@code minX..maxX, minZ..maxZ} from {@code wanted}, loaded already or not, all
	 * in this try: the wait for them holds them all loaded and ends once they all are, so they're there together for the
	 * next try.
	 */
	private static void wantWhole(int minX, int minZ, int maxX, int maxZ, LifeStory.@Nullable Wanted wanted) {
		if (wanted == null) {
			return;
		}
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				wanted.wantAll((cx << 4) + 8, (cz << 4) + 8);
			}
		}
	}

	/** Requests every unloaded chunk under the columns {@code minX..maxX, minZ..maxZ} from {@code wanted}, all in this try. */
	static void wantArea(ServerLevel level, int minX, int minZ, int maxX, int maxZ, LifeStory.@Nullable Wanted wanted) {
		if (wanted == null) {
			return;
		}
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				if (level.getChunkSource().getChunkNow(cx, cz) == null) {
					wanted.wantAll((cx << 4) + 8, (cz << 4) + 8);
				}
			}
		}
	}

	/** Earth (stone under stone) under the build's bottom layer, down to the ground, where the land fell away. */
	private static void fillUnder(ServerLevel level, BoundingBox box) {
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				BlockPos bottom = new BlockPos(x, box.minY(), z);
				if (level.getBlockState(bottom).isAir()) {
					continue;
				}
				BlockState fill = level.getBlockState(bottom).is(BlockTags.BASE_STONE_OVERWORLD) ? Blocks.STONE.defaultBlockState() : Blocks.DIRT.defaultBlockState();
				for (int i = 1; i <= FILL_DOWN; i++) {
					BlockPos at = bottom.below(i);
					BlockState s = level.getBlockState(at);
					if (!(s.isAir() || s.canBeReplaced() || !level.getFluidState(at).isEmpty())) {
						break;
					}
					level.setBlock(at, fill, Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** The blocks a gate's marks take in ({@link WrittenStarts}'s rules), as they stand now the build is up. */
	private static List<Long> gate(ServerLevel level, List<BlockPos> marks) {
		Set<Long> out = new HashSet<>();
		if (marks.size() >= 2) {
			int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
			for (BlockPos m : marks) {
				minX = Math.min(minX, m.getX());
				minY = Math.min(minY, m.getY());
				minZ = Math.min(minZ, m.getZ());
				maxX = Math.max(maxX, m.getX());
				maxY = Math.max(maxY, m.getY());
				maxZ = Math.max(maxZ, m.getZ());
			}
			for (BlockPos p : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
				if (!level.getBlockState(p).isAir()) {
					out.add(p.asLong());
				}
			}
		} else if (marks.size() == 1) {
			BlockPos mark = marks.get(0);
			ArrayDeque<BlockPos> bars = new ArrayDeque<>();
			for (Direction d : Direction.values()) {
				BlockPos p = mark.relative(d);
				BlockState s = level.getBlockState(p);
				if (s.hasProperty(BlockStateProperties.OPEN)) {
					out.add(p.asLong());
					// (both halves of a door)
					if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
						out.add((s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
							? p.above() : p.below()).asLong());
					}
				} else if (s.getBlock() instanceof IronBarsBlock) {
					bars.add(p.immutable());
				}
			}
			while (!bars.isEmpty() && out.size() < GATE_MOST) {
				BlockPos p = bars.poll();
				if (!out.add(p.asLong())) {
					continue;
				}
				for (Direction d : Direction.values()) {
					BlockPos q = p.relative(d);
					if (!out.contains(q.asLong()) && level.getBlockState(q).getBlock() instanceof IronBarsBlock) {
						bars.add(q.immutable());
					}
				}
			}
		}
		return List.copyOf(out);
	}

	/** (Start Together) {@code player} wakes in {@code mate}'s written start: theirs is noted as this player's too. */
	static void share(ServerPlayer player, @Nullable ServerPlayer mate) {
		Placed theirs = mate == null ? null : mate.getAttached(PLACED);
		if (theirs != null) {
			player.setAttached(PLACED, theirs);
		}
	}

	/** {@code player}'s written start's tale is begun ({@link Tales#written}), if it names one. */
	static void begin(ServerPlayer player) {
		player.removeAttached(LifeStory.GUIDED);
		Placed placed = player.getAttached(PLACED);
		Def def = placed == null ? null : all.get(placed.start());
		if (def == null || def.tale().isEmpty()) {
			return;
		}
		if (!Tales.written(player, def.tale(), BlockPos.of(placed.place()), placed.marks())) {
			JaymosKingdoms.LOGGER.warn("Written start {}: its tale {} couldn't be begun (no such tale, not by \"written\", or already going or told)",
				def.id(), def.tale());
			return;
		}
		// (Andy's beat sheet, 2026-12-02, written starts: "a note in the hand of whoever carried you in", and "waking shot
		// from the bed, the room seen first, then control")
		Tales.carried(player, def.tale());
		if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Woke.TYPE)) {
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Woke(WOKE_TICKS));
		}
	}

	/** How long the waking shot lasts (ticks). */
	static final int WOKE_TICKS = 20 * 6;

	/** You've woken in a written start: the client's waking shot ({@code WakeShot}), from the bed, round the room, then up. */
	public record Woke(int ticks) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Woke> TYPE = new Type<>(JaymosKingdoms.id("written_start_woke"));
		public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Woke> CODEC =
			net.minecraft.network.protocol.common.custom.CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.ticks), buf -> new Woke(buf.readVarInt()));

		@Override
		public Type<Woke> type() {
			return TYPE;
		}
	}

	/**
	 * Whether {@code pos} is part of a gate of {@code player}'s written start that's still shut and that its tale hasn't
	 * opened yet, while that tale is going: then it won't open by hand ({@link #OPENED}).
	 */
	static boolean held(ServerPlayer player, BlockPos pos) {
		Placed placed = player.getAttached(PLACED);
		if (placed == null || placed.gates().isEmpty() || player.isCreative() || !(player.level() instanceof ServerLevel level)
			|| level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (!state.hasProperty(BlockStateProperties.OPEN) || state.getValue(BlockStateProperties.OPEN)) {
			return false;
		}
		List<String> opened = player.getAttachedOrElse(OPENED, List.of());
		long at = pos.asLong(), other = (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
			? state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? pos.above() : pos.below()
			: pos).asLong();
		for (Map.Entry<String, List<Long>> gate : placed.gates().entrySet()) {
			if (!opened.contains(gate.getKey()) && (gate.getValue().contains(at) || gate.getValue().contains(other))) {
				Def def = all.get(placed.start());
				if (def == null || def.tale().isEmpty() || Tales.state(player).runs.stream().noneMatch(r -> r.tale.equals(def.tale()))) {
					return false;
				}
				// (the bar on the far side takes the push)
				level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6F, 0.55F);
				return true;
			}
		}
		return false;
	}

	/** The hour a guided start wakes you at (Overworld time of day: 0 is about six in the morning). */
	static final long MORNING = 0L, MORNING_TO = 2000L;

	/**
	 * (Andy's pick for the guided first hour, 2026-12-30: "You always wake early morning, so you reach town in daylight and the
	 * ring scene has low sun") The day is moved on to the next early morning, as sleeping would, only when nobody else is
	 * in the Overworld to have their day moved for them.
	 */
	private static void morning(ServerLevel level, ServerPlayer player) {
		for (ServerPlayer other : level.players()) {
			if (other != player && !other.isSpectator()) {
				return;
			}
		}
		long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
		if (time >= MORNING && time < MORNING_TO) {
			return;
		}
		java.util.Optional<net.minecraft.core.Holder.Reference<net.minecraft.world.clock.WorldClock>> clock =
			level.registryAccess().get(net.minecraft.world.clock.WorldClocks.OVERWORLD);
		if (clock.isPresent()) {
			level.getServer().clockManager().addTicks(clock.get(), (int)Math.floorMod(MORNING - time, 24000L));
		}
	}

	/** The gates {@code keys} of {@code player}'s written start open (a tale step's {@code "opens"}, once it's done). */
	static void open(ServerPlayer player, List<String> keys) {
		Placed placed = player.getAttached(PLACED);
		if (placed == null || keys.isEmpty() || !(player.level() instanceof ServerLevel level) || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return;
		}
		List<String> opened = new ArrayList<>(player.getAttachedOrElse(OPENED, List.of()));
		for (String key : keys) {
			if (!opened.contains(key)) {
				opened.add(key);
			}
		}
		player.setAttached(OPENED, List.copyOf(opened));
		for (String key : keys) {
			List<Long> blocks = placed.gates().get(key);
			if (blocks == null) {
				JaymosKingdoms.LOGGER.warn("Written start {}: no gate {}", placed.start(), key);
				continue;
			}
			boolean sounded = false;
			for (long l : blocks) {
				BlockPos p = BlockPos.of(l);
				if (!level.isLoaded(p)) {
					continue;
				}
				BlockState s = level.getBlockState(p);
				if (s.hasProperty(BlockStateProperties.OPEN)) {
					if (!s.getValue(BlockStateProperties.OPEN)) {
						level.setBlock(p, s.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_ALL);
						if (!sounded) {
							level.playSound(null, p, s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS) || s.is(BlockTags.FENCE_GATES)
								? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 1.0F);
							sounded = true;
						}
					}
				} else if (!s.isAir()) {
					level.destroyBlock(p, false);
				}
			}
		}
	}
}
