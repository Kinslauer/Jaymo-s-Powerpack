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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * The survivors' small camps on the five worlds that aren't Halfday (Andy's picks: "a small camp on every world", with "the halfday camp ...
 * the furthest along"): where each stands and who stands where in it. Drawn by {@code tools/gen_shore_camps.py}, near where anyone first
 * comes down, on ground {@link ShoreLand} keeps flat and empty; the town is {@link ShoreTown}.
 */
public enum ShoreCamp {
	/** Slackwater: the Sarn, on the weed. */
	FATHOM(ShoreWorld.FATHOM, 74, 30, ShoreLand.SEA + 1),
	/** Overway: two Orrish and a Veth, on the green land, where the red one hangs right over them. */
	TWAIN(ShoreWorld.TWAIN, 92, -44, 62),
	/** Rodfield: the Veth, inside their rods. */
	CULLET(ShoreWorld.CULLET, 66, 38, 62),
	/** Ribstead: the Orrish, between two ribs. */
	LONGBONE(ShoreWorld.LONGBONE, 46, 0, 80),
	/** The Lamp Room: whoever goes into the Works for what's thrown away. It has a block of the Works to itself. */
	WORKS(ShoreWorld.WORKS, ShoreLand.CELL + ShoreLand.ROAD + (ShoreLand.CELL - ShoreLand.ROAD) / 2, ShoreLand.ROAD + (ShoreLand.CELL - ShoreLand.ROAD) / 2, ShoreLand.STREET);

	/** How far out from the middle of one its last things stand. */
	public static final int REACH = 21;
	private static final int MIDDLE, GROUND;

	static {
		JsonObject all = read();
		MIDDLE = all.get("middle").getAsInt();
		GROUND = all.get("ground").getAsInt() - 1;
	}

	public final ShoreWorld world;
	/** Its middle, and its ground's top block. */
	public final int x, z, y;
	private @Nullable List<ShoreTown.Spot> spots;

	ShoreCamp(ShoreWorld world, int x, int z, int y) {
		this.world = world;
		this.x = x;
		this.z = z;
		this.y = y;
	}

	private static JsonObject read() {
		try (InputStream in = ShoreCamp.class.getResourceAsStream("/data/jaymospowers/far_shore/camps.json")) {
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** The camp on {@code world}, or null on Halfday. */
	public static @Nullable ShoreCamp of(ShoreWorld world) {
		return world == ShoreWorld.HALFDAY ? null : values()[world.ordinal() - 1];
	}

	/** Who stands where in it (chief, trader and folk). */
	public List<ShoreTown.Spot> spots() {
		if (this.spots == null) {
			List<ShoreTown.Spot> all = new ArrayList<>();
			read().getAsJsonObject(this.world.key).getAsJsonArray("spots").forEach(e -> {
				JsonArray at = e.getAsJsonObject().getAsJsonArray("at");
				all.add(new ShoreTown.Spot(e.getAsJsonObject().get("who").getAsString(), this.middle().offset(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt())));
			});
			this.spots = List.copyOf(all);
		}
		return this.spots;
	}

	/** Its middle, where people stand. */
	public BlockPos middle() {
		return new BlockPos(this.x, this.y + 1, this.z);
	}

	/** How far ({@code x}, {@code z}) is from its middle. */
	double off(int x, int z) {
		return Math.hypot(x - this.x, z - this.z);
	}

	/** The structure it's laid from. */
	public net.minecraft.resources.Identifier template() {
		return JaymosPowers.id("far_shore/camp_" + this.world.key);
	}

	/** Lays what of it is in {@code chunk}. */
	void lay(WorldGenLevel level, ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		if (pos.getMaxBlockX() < this.x - MIDDLE || pos.getMinBlockX() > this.x + MIDDLE || pos.getMaxBlockZ() < this.z - MIDDLE || pos.getMinBlockZ() > this.z + MIDDLE) {
			return;
		}
		StructureTemplate template = level.getLevel().getServer().getStructureTemplateManager().get(this.template()).orElse(null);
		if (template == null) {
			return;
		}
		BlockPos corner = new BlockPos(this.x - MIDDLE, this.y - GROUND, this.z - MIDDLE);
		StructurePlaceSettings place = new StructurePlaceSettings().setKnownShape(true)
			.setBoundingBox(new BoundingBox(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX(), level.getMaxY(), pos.getMaxBlockZ()));
		template.placeInWorld(level, corner, corner, place, level.getRandom(), Block.UPDATE_CLIENTS);
	}
}
