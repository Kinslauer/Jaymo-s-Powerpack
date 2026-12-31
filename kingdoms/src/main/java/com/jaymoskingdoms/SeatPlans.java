package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A seat's own plan (Andy's destruction picks m2 and l2, 2026-12-23). A castle seat comes from the structure mods
 * ({@link GrandSeats}, {@link CrownCastles}, {@link LostCastles}), so the town has no blueprint to put it back up from, as its
 * builders have for what they built ({@link Rebuilds}).
 * <ul>
 * <li><b>The plan.</b> The first time each seat is loaded, every block of the building its throne stands in is written down
 * (not air, nothing holding things, nothing without an item), one file a realm in the world's {@link #FOLDER}.</li>
 * <li><b>Mending (m2).</b> When a player's strike breaks into the seat ({@link Strikes}), what of the plan lies gone where its
 * blasts went goes into the realm's mending books ({@link CityMending#seat}): its builders lay it back as before, a course at a
 * time from the bottom, as after a siege; what nobody came to in a few days is put right as its land loads.</li>
 * <li><b>The court (l2).</b> With the seat broken, court moves to the best room left in it ({@link Reseats#reseat}). If none
 * there will hold it, it goes to another of the realm's buildings, else to one of its fiefs' seats ({@link #AWAY}), and comes
 * home once the masons are done and a room there holds it again.</li>
 * </ul>
 */
public final class SeatPlans {
	static final String FOLDER = "jaymoskingdoms_seats";
	/** The realms whose plan is written (by id), kept on the Overworld. */
	static final AttachmentType<List<Integer>> DONE = AttachmentRegistry.create(JaymosKingdoms.id("seat_plans_done"),
		builder -> builder.persistent(Codec.INT.listOf()));
	/** A realm whose court is away from its broken seat (by id) → the court it had there, to go back to. Saved. */
	static final AttachmentType<Map<String, Castle.Keep>> AWAY = AttachmentRegistry.create(JaymosKingdoms.id("seat_courts_away"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Castle.Keep.CODEC)));
	/** How often a seat's plan is looked for (one realm a time), and how often a court away looks to go home (ticks). */
	static final int EVERY = 100, HOME_EVERY = 1200;
	/** A seat bigger than this (blocks inside its box) isn't written down. */
	static final long MOST_VOLUME = 1_500_000L;
	/** A blast's reach on the seat's plan: its radius and this much more, flat, from top to bottom (a meteor cuts down through towers). */
	static final double MARGIN = 4.0;

	/** A seat's plan: its box, its blocks (index in the box << 16 | palette), and the palette. */
	record Plan(BoundingBox box, long[] blocks, List<BlockState> palette) {
	}

	private static final Map<Integer, Plan> PLANS = new HashMap<>();
	/** A realm's seat struck by blasts not yet reckoned: (x, z, reach) each. */
	private static final Map<Integer, List<double[]>> STRUCK = new HashMap<>();

	private SeatPlans() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SeatPlans::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLANS.clear();
			STRUCK.clear();
		});
	}

	/** The building {@code f}'s throne stands in, or null. */
	static @Nullable BoundingBox seat(MinecraftServer server, Faction f) {
		Castle.Keep keep = Factions.keep(server, f.id());
		return keep == null || f.fallen() ? null : Reseats.building(server, f.id(), keep);
	}

	/** Whether a blast at {@code center}, {@code radius} across, reaches into {@code f}'s seat. */
	public static boolean inSeat(ServerLevel level, Faction f, Vec3 center, double radius) {
		BoundingBox box = seat(level.getServer(), f);
		if (box == null) {
			return false;
		}
		double reach = radius + MARGIN;
		return center.x >= box.minX() - reach && center.x <= box.maxX() + 1 + reach && center.z >= box.minZ() - reach
			&& center.z <= box.maxZ() + 1 + reach && center.y >= box.minY() - reach && center.y <= box.maxY() + 1 + reach;
	}

	/** (Strikes) A blast at {@code center} broke into {@code f}'s seat: reckoned when the strike is over ({@link #settle}). */
	public static void struck(ServerLevel level, Faction f, Vec3 center, double radius) {
		if (inSeat(level, f, center, radius)) {
			STRUCK.computeIfAbsent(f.id(), k -> new ArrayList<>()).add(new double[] {center.x, center.z, radius + MARGIN});
		}
	}

	/** How many of {@code f}'s seat's blocks its builders still have to lay back. */
	public static int left(int f) {
		return CityMending.left(f);
	}

	/** (Strikes) The strike on {@code f}'s seat is over: what it broke goes into the mending books, and the court moves if it must. */
	public static void settle(ServerLevel level, Faction f) {
		List<double[]> struck = STRUCK.remove(f.id());
		Plan plan = plan(level.getServer(), f.id());
		if (struck != null && plan != null) {
			Map<Long, BlockState> broken = broken(level, plan, struck);
			if (!broken.isEmpty()) {
				CityMending.seat(level, f, broken);
				JaymosKingdoms.LOGGER.info("[strike] {}'s seat lost {} blocks of its plan: its builders will lay them back", f.name(), broken.size());
			}
		}
		court(level, f);
	}

	/** What of {@code plan} lies gone (air, or anything a block can go into) where {@code struck}'s blasts reached. */
	static Map<Long, BlockState> broken(ServerLevel level, Plan plan, List<double[]> struck) {
		Map<Long, BlockState> out = new HashMap<>();
		BoundingBox box = plan.box();
		int ys = box.getYSpan(), zs = box.getZSpan();
		for (long entry : plan.blocks()) {
			long index = entry >>> 16;
			int pal = (int)(entry & 0xFFFF);
			if (pal >= plan.palette().size()) {
				continue;
			}
			int z = (int)(index % zs);
			long rest = index / zs;
			int y = (int)(rest % ys);
			int x = (int)(rest / ys);
			BlockPos pos = new BlockPos(box.minX() + x, box.minY() + y, box.minZ() + z);
			boolean reached = false;
			for (double[] s : struck) {
				double dx = pos.getX() + 0.5 - s[0], dz = pos.getZ() + 0.5 - s[1];
				if (dx * dx + dz * dz <= s[2] * s[2]) {
					reached = true;
					break;
				}
			}
			if (!reached || !Loaded.made(level, pos)) {
				continue;
			}
			BlockState was = plan.palette().get(pal);
			BlockState now = level.getBlockState(pos);
			if (now.getBlock() != was.getBlock() && (now.isAir() || now.canBeReplaced())) {
				out.put(pos.asLong(), was);
			}
		}
		return out;
	}

	// ---- the court ---------------------------------------------------------------------------------------------------

	/** {@code f}'s court, after its seat was struck: to the best room left there, else away until it's mended. */
	static void court(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		Castle.Keep keep = Factions.keep(server, f.id());
		BoundingBox box = keep == null ? null : Reseats.building(server, f.id(), keep);
		if (keep == null || box == null || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			return;
		}
		if (Seats.court(level, new Seats.Building(box, "seat"), keep.gate()) != null) {
			// (a room there still holds court: to the best of them, if it isn't in it now)
			Reseats.reseat(level, f, keep, box);
			return;
		}
		// another of the realm's own buildings, the biggest first
		Holds.Hold hold = Holds.get(server, f.id());
		if (hold != null) {
			List<BoundingBox> others = new ArrayList<>(hold.guarded());
			others.remove(box);
			others.sort(Comparator.comparingLong((BoundingBox b) -> (long)b.getXSpan() * b.getYSpan() * b.getZSpan()).reversed());
			for (BoundingBox b : others) {
				if (!Loaded.made(level, b.minX(), b.minZ(), b.maxX(), b.maxZ())) {
					continue;
				}
				Seats.Room room = Seats.court(level, new Seats.Building(b, "hall"), keep.gate());
				if (room != null) {
					Castle.Keep moved = Seats.keep(level, f, room, f.seat(), false, false);
					away(level, f, keep, new Castle.Keep(moved.throne(), keep.cellar(), moved.gate(), moved.hall(), moved.posts()), f.name());
					return;
				}
			}
		}
		// else one of its fiefs' seats: the king sits on his lord's throne till his own is mended
		for (Faction fief : Factions.all(server)) {
			Castle.Keep theirs = fief.overlord() == f.id() && !fief.fallen() ? Factions.keep(server, fief.id()) : null;
			if (theirs != null) {
				away(level, f, keep, new Castle.Keep(theirs.throne(), keep.cellar(), theirs.gate(), theirs.hall(), theirs.posts()), fief.name());
				return;
			}
		}
		JaymosKingdoms.LOGGER.info("[strike] {}'s seat holds no court, and it has nowhere else to go", f.name());
	}

	/** {@code f}'s court goes to {@code moved}, in {@code where}, until its seat is mended; {@code home} is its court there. */
	private static void away(ServerLevel level, Faction f, Castle.Keep home, Castle.Keep moved, String where) {
		MinecraftServer server = level.getServer();
		Map<String, Castle.Keep> away = new HashMap<>(level.getAttachedOrElse(AWAY, Map.of()));
		// (already away: the home it goes back to stays the first one)
		away.putIfAbsent(Integer.toString(f.id()), home);
		level.setAttached(AWAY, Map.copyOf(away));
		Factions.putKeep(server, f.id(), moved);
		NightRest.forget(f.id());
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.strike.court_moved", f.name(), where).withStyle(ChatFormatting.GOLD));
		JaymosKingdoms.LOGGER.info("[strike] {} holds court in {} while its seat is mended: throne {} -> {}", f.name(), where, home.throne(), moved.throne());
	}

	/** Courts away go home once their seat is mended and a room there holds them again. */
	private static void home(ServerLevel level) {
		Map<String, Castle.Keep> away = level.getAttachedOrElse(AWAY, Map.of());
		if (away.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		Map<String, Castle.Keep> left = new HashMap<>(away);
		for (Map.Entry<String, Castle.Keep> e : away.entrySet()) {
			Faction f;
			try {
				f = Factions.get(server, Integer.parseInt(e.getKey()));
			} catch (NumberFormatException ex) {
				left.remove(e.getKey());
				continue;
			}
			if (f == null || f.fallen()) {
				left.remove(e.getKey());
				continue;
			}
			if (CityMending.mending(f.id())) {
				continue;
			}
			Castle.Keep home = e.getValue();
			BoundingBox box = Reseats.building(server, f.id(), home);
			if (box == null || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())
				|| Seats.court(level, new Seats.Building(box, "seat"), home.gate()) == null) {
				continue;
			}
			left.remove(e.getKey());
			Factions.putKeep(server, f.id(), home);
			Reseats.reseat(level, f, home, box);
			NightRest.forget(f.id());
			KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.strike.court_home", f.name()).withStyle(ChatFormatting.GOLD));
			JaymosKingdoms.LOGGER.info("[strike] {}'s seat is mended: court is held there again", f.name());
		}
		level.setAttached(AWAY, Map.copyOf(left));
	}

	// ---- the plans ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % HOME_EVERY == 0) {
			home(level);
		}
		if (now % EVERY != 0) {
			return;
		}
		List<Integer> done = level.getAttachedOrElse(DONE, List.of());
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || done.contains(f.id())) {
				continue;
			}
			BoundingBox box = seat(server, f);
			if (box == null) {
				continue;
			}
			long volume = (long)box.getXSpan() * box.getYSpan() * box.getZSpan();
			if (volume <= MOST_VOLUME) {
				if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
					// (not loaded: written down when it is)
					continue;
				}
				write(level, f, box);
			}
			List<Integer> more = new ArrayList<>(done);
			more.add(f.id());
			level.setAttached(DONE, List.copyOf(more));
			// (one realm a time)
			return;
		}
	}

	/** Every block of {@code f}'s seat, {@code box}, written down. */
	static @Nullable Plan read(ServerLevel level, BoundingBox box) {
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> index = new HashMap<>();
		List<Long> blocks = new ArrayList<>();
		int ys = box.getYSpan(), zs = box.getZSpan();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int y = box.minY(); y <= box.maxY(); y++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					BlockState state = level.getBlockState(pos.set(x, y, z));
					if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getBlock().asItem() == Items.AIR) {
						continue;
					}
					Integer pal = index.get(state);
					if (pal == null) {
						if (palette.size() >= 0xFFFF) {
							continue;
						}
						pal = palette.size();
						palette.add(state);
						index.put(state, pal);
					}
					long at = ((long)(x - box.minX()) * ys + (y - box.minY())) * zs + (z - box.minZ());
					blocks.add(at << 16 | pal);
				}
			}
		}
		if (blocks.isEmpty()) {
			return null;
		}
		long[] packed = new long[blocks.size()];
		for (int i = 0; i < packed.length; i++) {
			packed[i] = blocks.get(i);
		}
		return new Plan(box, packed, List.copyOf(palette));
	}

	private static void write(ServerLevel level, Faction f, BoundingBox box) {
		Plan plan = read(level, box);
		if (plan == null) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		tag.putIntArray("box", new int[] {box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()});
		ListTag palette = new ListTag();
		for (BlockState state : plan.palette()) {
			palette.add(NbtUtils.writeBlockState(state));
		}
		tag.put("palette", palette);
		tag.putLongArray("blocks", plan.blocks());
		try {
			Path file = file(level.getServer(), f.id());
			Files.createDirectories(file.getParent());
			NbtIo.writeCompressed(tag, file);
			PLANS.put(f.id(), plan);
			JaymosKingdoms.LOGGER.info("{}'s seat written down: {} blocks in {}", f.name(), plan.blocks().length, box);
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("{}'s seat couldn't be written down: {}", f.name(), e.toString());
		}
	}

	/** Realm {@code id}'s seat's plan, or null if none was written. */
	static @Nullable Plan plan(MinecraftServer server, int id) {
		Plan kept = PLANS.get(id);
		if (kept != null) {
			return kept;
		}
		Path file = file(server, id);
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			int[] b = tag.getIntArray("box").orElse(new int[0]);
			if (b.length != 6) {
				return null;
			}
			ListTag list = tag.getListOrEmpty("palette");
			List<BlockState> palette = new ArrayList<>();
			for (int i = 0; i < list.size(); i++) {
				palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, list.getCompoundOrEmpty(i)));
			}
			Plan plan = new Plan(new BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5]), tag.getLongArray("blocks").orElse(new long[0]), List.copyOf(palette));
			PLANS.put(id, plan);
			return plan;
		} catch (IOException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Realm {}'s seat plan couldn't be read: {}", id, e.toString());
			return null;
		}
	}

	private static Path file(MinecraftServer server, int id) {
		return server.getWorldPath(LevelResource.ROOT).normalize().resolve(FOLDER).resolve(id + ".nbt");
	}
}
