package com.jaymoskingdoms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.player.gear.Gadgets;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * Rooms marked by hand (Andy's pick r1, 2026-12-22): the Room Marker, a creative-only tool. In any building in a test world,
 * use it on a room's floor and pick what the room is from its wheel (client {@code RoomMarkerScreen}). The mark is kept for
 * that building's template (its frame: {@link #frames}), so every copy of the building anywhere reads that room the same
 * ({@link Rooms#read}), as {@code room:<kind>} markers like the {@code spot:<role>} ones in templates ({@link Spots}).
 * <p>
 * Marks are saved to {@code config/jaymoskingdoms/room_marks.json} in the instance that made them; the pack ships its own in
 * {@code data/<ns>/room_marks/*.json} (the same layout: a template's key, then each marked cell, relative to the
 * template, and its marker). A building found from a structure piece is keyed by its template (a jigsaw or template piece),
 * a pattern book castle by its book, a building a town put up by its blueprint and variant; any other piece by its
 * structure, name and size, unturned.
 */
public final class RoomMarks {
	/** Where this instance keeps the marks made in it. */
	static final String FILE = "room_marks.json";
	/** How far from a player a mark may be made. */
	static final double REACH = 8.0;
	/** The most cells of a marked room shown with sparks. */
	static final int SHOW_MOST = 160;

	public static Item ITEM;

	/** The pack's own marks (data) and this instance's (config): template key -> cell (relative) -> kind. */
	private static Map<String, Map<BlockPos, Rooms.Kind>> shipped = Map.of();
	private static @Nullable Map<String, Map<BlockPos, Rooms.Kind>> local;

	private RoomMarks() {
	}

	// ---- frames ----------------------------------------------------------------------------------------------------------

	/**
	 * How a building lies in the world: its template's key, its box, and how a cell of the template comes to a block of the
	 * world ({@link #world}) and back ({@link #rel}).
	 */
	record Frame(String key, BoundingBox box, BlockPos origin, Rotation rotation, Mirror mirror, BlockPos pivot, boolean vanilla, int w, int d) {
		BlockPos world(BlockPos rel) {
			if (this.vanilla) {
				return this.origin.offset(StructureTemplate.transform(rel, this.mirror, this.rotation, this.pivot));
			}
			return this.origin.offset(CtovHalls.turn(rel, this.w, this.d, this.rotation));
		}

		BlockPos rel(BlockPos world) {
			BlockPos p = world.subtract(this.origin);
			Rotation back = switch (this.rotation) {
				case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
				case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
				default -> this.rotation;
			};
			if (this.vanilla) {
				BlockPos unturned = StructureTemplate.transform(p, Mirror.NONE, back, this.pivot);
				return StructureTemplate.transform(unturned, this.mirror, Rotation.NONE, BlockPos.ZERO);
			}
			boolean across = this.rotation == Rotation.CLOCKWISE_90 || this.rotation == Rotation.COUNTERCLOCKWISE_90;
			return CtovHalls.turn(p, across ? this.d : this.w, across ? this.w : this.d, back);
		}

		long volume() {
			return (long)this.box.getXSpan() * this.box.getYSpan() * this.box.getZSpan();
		}
	}

	/** {@code piece}'s frame (in {@code structure}): by its template, its book, or its name and size. */
	static Frame frame(String structure, StructurePiece piece) {
		BoundingBox box = piece instanceof SeatCompounds.BookCastle book ? book.whole() : piece.getBoundingBox();
		if (piece instanceof PoolElementStructurePiece pool && pool.getElement() instanceof SinglePoolElement single) {
			return new Frame("template:" + single.getTemplateLocation(), box, pool.getPosition(), pool.getRotation(), Mirror.NONE, BlockPos.ZERO, true, 0, 0);
		}
		if (piece instanceof TemplateStructurePiece template) {
			String name = ((com.jaymoskingdoms.mixin.TemplateStructurePieceAccessor)template).jaymoskingdoms$templateName();
			return new Frame("template:" + name, box, template.templatePosition(), template.placeSettings().getRotation(),
				template.placeSettings().getMirror(), template.placeSettings().getRotationPivot(), true, 0, 0);
		}
		if (piece instanceof SeatCompounds.BookCastle book) {
			boolean across = book.rotation() == Rotation.CLOCKWISE_90 || book.rotation() == Rotation.COUNTERCLOCKWISE_90;
			int w = across ? box.getZSpan() : box.getXSpan(), d = across ? box.getXSpan() : box.getZSpan();
			return new Frame("book:" + book.book(), box, book.origin(), book.rotation(), Mirror.NONE, BlockPos.ZERO, false, w, d);
		}
		return new Frame("piece:" + structure + "/" + Seats.name(piece) + "/" + box.getXSpan() + "x" + box.getYSpan() + "x" + box.getZSpan(), box,
			new BlockPos(box.minX(), box.minY(), box.minZ()), Rotation.NONE, Mirror.NONE, BlockPos.ZERO, false, box.getXSpan(), box.getZSpan());
	}

	/** {@code built}'s frame: its blueprint and variant, turned as it was put up. */
	static @Nullable Frame frame(Works.Built built) {
		if (built.rotation().isEmpty()) {
			return null;
		}
		Rotation r = built.rotation().get();
		BoundingBox box = BoundingBox.fromCorners(built.min(), built.max());
		boolean across = r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90;
		int w = across ? box.getZSpan() : box.getXSpan(), d = across ? box.getXSpan() : box.getZSpan();
		return new Frame("built:" + built.entry() + "#" + built.variant(), box, built.min(), r, Mirror.NONE, BlockPos.ZERO, false, w, d);
	}

	/** The frames of every building that touches {@code area} (structure pieces in loaded land, and what towns have built), smallest first. */
	static List<Frame> frames(ServerLevel level, BoundingBox area) {
		List<Frame> out = new ArrayList<>();
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Set<StructureStart> starts = new HashSet<>();
		for (int cx = area.minX() >> 4; cx <= area.maxX() >> 4; cx++) {
			for (int cz = area.minZ() >> 4; cz <= area.maxZ() >> 4; cz++) {
				ChunkAccess chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
					for (long ref : e.getValue()) {
						ChunkPos from = ChunkPos.unpack(ref);
						// (only a start chunk that's made and loaded: reading one still being made waits on the server thread)
						ChunkAccess origin = level.getChunkSource().getChunkNow(from.x(), from.z());
						StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
						if (start == null || !start.isValid() || !starts.add(start)) {
							continue;
						}
						Identifier id = registry.getKey(e.getKey());
						for (StructurePiece piece : start.getPieces()) {
							Frame f = frame(id == null ? "" : id.toString(), piece);
							if (f.box().intersects(area)) {
								out.add(f);
							}
						}
					}
				}
			}
		}
		for (Works.Site site : Works.all(level.getServer()).values()) {
			for (Works.Built built : site.built()) {
				Frame f = frame(built);
				if (f != null && f.box().intersects(area)) {
					out.add(f);
				}
			}
		}
		out.sort(Comparator.comparingLong(Frame::volume));
		return out;
	}

	// ---- marks -----------------------------------------------------------------------------------------------------------

	/** The marked cells in {@code box} (in the world), and what each marks its room as. */
	static Map<BlockPos, Rooms.Kind> marks(ServerLevel level, BoundingBox box) {
		Map<String, Map<BlockPos, Rooms.Kind>> all = all();
		if (all.isEmpty()) {
			return Map.of();
		}
		Map<BlockPos, Rooms.Kind> out = new HashMap<>();
		for (Frame f : frames(level, box)) {
			Map<BlockPos, Rooms.Kind> marks = all.get(f.key());
			if (marks == null) {
				continue;
			}
			marks.forEach((rel, kind) -> {
				BlockPos at = f.world(rel);
				if (box.isInside(at)) {
					out.putIfAbsent(at, kind);
				}
			});
		}
		return out;
	}

	/** The pack's marks with this instance's over them. */
	private static Map<String, Map<BlockPos, Rooms.Kind>> all() {
		Map<String, Map<BlockPos, Rooms.Kind>> mine = local();
		if (mine.isEmpty()) {
			return shipped;
		}
		Map<String, Map<BlockPos, Rooms.Kind>> all = new HashMap<>(shipped);
		mine.forEach((key, cells) -> {
			Map<BlockPos, Rooms.Kind> merged = new HashMap<>(all.getOrDefault(key, Map.of()));
			merged.putAll(cells);
			all.put(key, merged);
		});
		return all;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(JaymosKingdoms.MOD_ID).resolve(FILE);
	}

	/** This instance's marks (read once from {@link #file}). */
	private static Map<String, Map<BlockPos, Rooms.Kind>> local() {
		if (local == null) {
			Map<String, Map<BlockPos, Rooms.Kind>> read = new HashMap<>();
			Path file = file();
			try {
				if (Files.exists(file)) {
					parse(JsonParser.parseString(Files.readString(file)), read, file.toString());
				}
			} catch (IOException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't read the room marks in {}", file, e);
			}
			local = read;
		}
		return local;
	}

	/** Reads a marks file: {@code {"<key>": {"x,y,z": "room:<kind>", ...}, ...}}. */
	private static void parse(JsonElement json, Map<String, Map<BlockPos, Rooms.Kind>> into, String from) {
		if (!json.isJsonObject()) {
			return;
		}
		for (Map.Entry<String, JsonElement> e : json.getAsJsonObject().entrySet()) {
			if (!e.getValue().isJsonObject()) {
				continue;
			}
			Map<BlockPos, Rooms.Kind> cells = into.computeIfAbsent(e.getKey(), k -> new HashMap<>());
			for (Map.Entry<String, JsonElement> c : e.getValue().getAsJsonObject().entrySet()) {
				String[] xyz = c.getKey().split(",");
				String marker = c.getValue().isJsonPrimitive() ? c.getValue().getAsString() : "";
				Rooms.Kind kind = marker.startsWith("room:") ? Rooms.Kind.of(marker.substring(5)) : null;
				if (xyz.length != 3 || kind == null) {
					JaymosKingdoms.LOGGER.warn("Room marks in {}: {} -> {} isn't a cell and a room:<kind>; left out", from, c.getKey(), marker);
					continue;
				}
				try {
					cells.put(new BlockPos(Integer.parseInt(xyz[0].trim()), Integer.parseInt(xyz[1].trim()), Integer.parseInt(xyz[2].trim())), kind);
				} catch (NumberFormatException bad) {
					JaymosKingdoms.LOGGER.warn("Room marks in {}: {} isn't a cell; left out", from, c.getKey());
				}
			}
		}
	}

	/** Writes this instance's marks to {@link #file}, sorted so the file reads the same each time. */
	/** A built {@code entry} drawn as {@code from} is drawn as {@code to} now, room for room the same: its marks go with it. */
	static void carry(String entry, long from, long to) {
		Map<BlockPos, Rooms.Kind> marks = all().get("built:" + entry + "#" + from);
		if (marks != null && !marks.isEmpty() && local().putIfAbsent("built:" + entry + "#" + to, new LinkedHashMap<>(marks)) == null) {
			save();
		}
	}

	private static void save() {
		Map<String, Map<BlockPos, Rooms.Kind>> mine = local();
		JsonObject out = new JsonObject();
		new TreeMap<>(mine).forEach((key, cells) -> {
			if (cells.isEmpty()) {
				return;
			}
			JsonObject o = new JsonObject();
			cells.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(c ->
				o.addProperty(c.getKey().getX() + "," + c.getKey().getY() + "," + c.getKey().getZ(), "room:" + c.getValue().id()));
			out.add(key, o);
		});
		Path file = file();
		try {
			Files.createDirectories(file.getParent());
			Gson gson = new GsonBuilder().setPrettyPrinting().create();
			Files.writeString(file, gson.toJson(out));
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the room marks to {}", file, e);
		}
	}

	// ---- the Room Marker -------------------------------------------------------------------------------------------------

	/** Server -> player: open the wheel for the room standing at {@code cell}; what it is now ({@code kind}) and whether a player marked it. */
	public record Open(BlockPos cell, String kind, boolean marked) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("room_marker_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.cell);
			buf.writeUtf(p.kind);
			buf.writeBoolean(p.marked);
		}, buf -> new Open(buf.readBlockPos(), buf.readUtf(), buf.readBoolean()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Player -> server: mark the room at {@code cell} as {@code kind} ("" takes its mark off). */
	public record Mark(BlockPos cell, String kind) implements CustomPacketPayload {
		public static final Type<Mark> TYPE = new Type<>(JaymosKingdoms.id("room_marker_mark"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Mark> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.cell);
			buf.writeUtf(p.kind);
		}, buf -> new Mark(buf.readBlockPos(), buf.readUtf()));

		@Override
		public Type<Mark> type() {
			return TYPE;
		}
	}

	static void register() {
		ITEM = Gadgets.item("room_marker", Rarity.EPIC, MarkerItem::new);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.OP_BLOCKS).register(output -> output.accept(ITEM));
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Mark.TYPE, Mark.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Mark.TYPE, (payload, context) -> mark(context.player(), payload));
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosKingdoms.id("room_marks"),
			new SimpleJsonResourceReloadListener<>(ExtraCodecs.JSON, FileToIdConverter.json("room_marks")) {
				@Override
				protected void apply(Map<Identifier, JsonElement> loaded, ResourceManager manager, ProfilerFiller profiler) {
					Map<String, Map<BlockPos, Rooms.Kind>> read = new HashMap<>();
					loaded.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> parse(e.getValue(), read, e.getKey().toString()));
					shipped = read;
					// (and this instance's own are read again, in case the file was changed by hand)
					local = null;
				}
			});
	}

	/** The Room Marker: use it on a room's floor (creative only) to say what the room is. */
	static final class MarkerItem extends Item {
		MarkerItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			if (context.getPlayer() == null || !context.getPlayer().isCreative()) {
				return InteractionResult.PASS;
			}
			if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer player)) {
				return InteractionResult.SUCCESS;
			}
			BlockPos cell = context.getClickedFace() == Direction.UP ? context.getClickedPos().above() : context.getClickedPos();
			if (!Rooms.cell(level, cell)) {
				cell = context.getClickedPos().above();
			}
			if (!Rooms.cell(level, cell)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.room_marker.no_floor"));
				return InteractionResult.FAIL;
			}
			Rooms.Kind now = null;
			boolean marked = false;
			Frame frame = frameAt(level, cell);
			if (frame != null) {
				Set<BlockPos> room = new HashSet<>(roomAt(level, cell, frame.box()));
				Map<BlockPos, Rooms.Kind> marks = marks(level, frame.box());
				for (Map.Entry<BlockPos, Rooms.Kind> e : marks.entrySet()) {
					if (room.contains(e.getKey())) {
						now = e.getValue();
						marked = true;
						break;
					}
				}
				if (now == null) {
					for (Rooms.Room r : Rooms.read(level, frame.box(), null)) {
						if (r.has(cell)) {
							now = r.kind();
							break;
						}
					}
				}
			}
			ServerPlayNetworking.send(player, new Open(cell, now == null ? "" : now.id(), marked));
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.room_marker").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
	}

	/** The smallest building whose box holds {@code cell}; null if it's in none. */
	static @Nullable Frame frameAt(ServerLevel level, BlockPos cell) {
		for (Frame f : frames(level, new BoundingBox(cell))) {
			if (f.box().isInside(cell)) {
				return f;
			}
		}
		return null;
	}

	/** The cells of the room standing at {@code cell}, in {@code box}. */
	static List<BlockPos> roomAt(ServerLevel level, BlockPos cell, BoundingBox box) {
		List<BlockPos> out = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(cell);
		seen.add(cell);
		while (!queue.isEmpty() && out.size() < Rooms.MOST) {
			BlockPos c = queue.poll();
			out.add(c);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = c.relative(d);
				if (box.isInside(n) && seen.add(n) && Rooms.cell(level, n)) {
					queue.add(n);
				}
			}
		}
		return out;
	}

	/** A player picked what the room at the cell is: kept for its building's template, shown, and the realm seated in it seated again. */
	private static void mark(ServerPlayer player, Mark mark) {
		if (!player.isCreative() || !(player.level() instanceof ServerLevel level) || !player.getMainHandItem().is(ITEM) && !player.getOffhandItem().is(ITEM)
			|| mark.cell().distToCenterSqr(player.position()) > REACH * REACH || !Loaded.made(level, mark.cell()) || !Rooms.cell(level, mark.cell())) {
			return;
		}
		Rooms.Kind kind = mark.kind().isEmpty() ? null : Rooms.Kind.of(mark.kind());
		if (!mark.kind().isEmpty() && kind == null) {
			return;
		}
		Frame frame = frameAt(level, mark.cell());
		if (frame == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.room_marker.no_building"));
			return;
		}
		List<BlockPos> room = roomAt(level, mark.cell(), frame.box());
		Map<BlockPos, Rooms.Kind> cells = local().computeIfAbsent(frame.key(), k -> new LinkedHashMap<>());
		// (a room has one mark: any other in it goes)
		for (BlockPos c : room) {
			cells.remove(frame.rel(c));
		}
		if (kind != null) {
			cells.put(frame.rel(mark.cell()), kind);
		}
		save();
		int shown = 0;
		for (BlockPos c : room) {
			if (shown++ >= SHOW_MOST) {
				break;
			}
			level.sendParticles(player, kind != null ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.SMOKE, true, false, c.getX() + 0.5, c.getY() + 0.1,
				c.getZ() + 0.5, 1, 0.2, 0.0, 0.2, 0.0);
		}
		player.sendOverlayMessage(kind != null
			? Component.translatable("message.jaymoskingdoms.room_marker.marked", Component.translatable("room.jaymoskingdoms." + kind.id()), room.size())
			: Component.translatable("message.jaymoskingdoms.room_marker.cleared"));
		JaymosKingdoms.LOGGER.info("Room Marker: {} marked the room at {} ({} cells) in {} as {}", player.getName().getString(), mark.cell(), room.size(),
			frame.key(), kind == null ? "nothing" : kind.id());
		// a realm seated in this building takes its court to the right room now
		Reseats.building(level, frame.box());
	}
}
