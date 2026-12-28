package com.jaymospowers.power.zfighter.farshore;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Lastlight, where the people who got out of dead worlds ended up (Andy's picks: "people who got out of dead worlds", on Halfday, "one
 * long camp that has slowly become a town, always lit by the same sunset"): where it stands and what's where in it. It's drawn by
 * {@code tools/gen_shore_town.py}, and laid with the land a chunk at a time, on ground {@link ShoreLand} keeps flat for it.
 */
public final class ShoreTown {
	/** Its middle, and its ground's top block; and how far out its wall is. */
	public static final int X = 112, Z = 20, Y = 68, REACH = 46;

	/** Somewhere somebody stands: who (keeper, smith, trader, reader, thrower or folk), and where. */
	public record Spot(String who, BlockPos at) {
	}

	/** A house: whose way it's built in (orr, veth, sarn), its doorway, which way in is, its bed's foot; the door it wants, if it's empty and boarded up. */
	public record House(String kind, BlockPos door, Direction in, BlockPos bed, String wants) {
		public boolean empty() {
			return !this.wants.isEmpty();
		}
	}

	public static final List<Spot> SPOTS;
	public static final List<House> HOUSES;
	/** The mouths of the three lights they throw at a falling world. */
	public static final List<BlockPos> THROWERS;
	private static final int HALF, GROUND;

	static {
		try (InputStream in = ShoreTown.class.getResourceAsStream("/data/jaymospowers/far_shore/lastlight.json")) {
			JsonObject all = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			HALF = all.get("middle").getAsInt();
			GROUND = all.get("ground").getAsInt() - 1;
			List<Spot> spots = new ArrayList<>();
			all.getAsJsonArray("spots").forEach(e -> spots.add(new Spot(e.getAsJsonObject().get("who").getAsString(), at(e.getAsJsonObject().getAsJsonArray("at")))));
			List<House> houses = new ArrayList<>();
			all.getAsJsonArray("houses").forEach(e -> {
				JsonObject house = e.getAsJsonObject();
				houses.add(new House(house.get("kind").getAsString(), at(house.getAsJsonArray("door")), Direction.byName(house.get("facing").getAsString()), at(house.getAsJsonArray("bed")),
					house.has("empty") ? house.get("door_block").getAsString() : ""));
			});
			List<BlockPos> throwers = new ArrayList<>();
			all.getAsJsonArray("throwers").forEach(e -> throwers.add(at(e.getAsJsonArray())));
			SPOTS = List.copyOf(spots);
			HOUSES = List.copyOf(houses);
			THROWERS = List.copyOf(throwers);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private ShoreTown() {
	}

	/** (from its middle, at the height people stand) */
	private static BlockPos at(JsonArray a) {
		return new BlockPos(X + a.get(0).getAsInt(), Y + 1 + a.get(1).getAsInt(), Z + a.get(2).getAsInt());
	}

	/** Its middle, where people stand. */
	public static BlockPos middle() {
		return new BlockPos(X, Y + 1, Z);
	}

	/** Whether ({@code x}, {@code z}) is in it, or within {@code more} blocks of its wall. */
	public static boolean in(int x, int z, int more) {
		long dx = x - X, dz = z - Z, r = REACH + more;
		return dx * dx + dz * dz <= r * r;
	}

	/** Lays what of it is in {@code chunk}. */
	static void lay(WorldGenLevel level, ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		if (pos.getMaxBlockX() < X - HALF || pos.getMinBlockX() > X + HALF || pos.getMaxBlockZ() < Z - HALF || pos.getMinBlockZ() > Z + HALF) {
			return;
		}
		StructureTemplate template = level.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/lastlight")).orElse(null);
		if (template == null) {
			return;
		}
		BlockPos corner = new BlockPos(X - HALF, Y - GROUND, Z - HALF);
		StructurePlaceSettings place = new StructurePlaceSettings().setKnownShape(true)
			.setBoundingBox(new BoundingBox(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX(), level.getMaxY(), pos.getMaxBlockZ()));
		template.placeInWorld(level, corner, corner, place, level.getRandom(), Block.UPDATE_CLIENTS);
	}
}
