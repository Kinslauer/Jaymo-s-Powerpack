package com.jaymoskingdoms.client;

import com.jaymoskingdoms.RealmMap;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.tysontheember.embersatlas.api.AtlasClientApi;
import dev.tysontheember.embersatlas.client.AtlasClient;
import dev.tysontheember.embersatlas.client.Draw;
import dev.tysontheember.embersatlas.map.MapWorld;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

/**
 * The realms ({@link RealmMap}) on Ember's Atlas, as they were on Xaero's (Andy, 2026-12-23: "make the existing few
 * kingdoms show on map like xaero's did"): each realm's seat a waypoint named for the realm (and its holder, when another
 * holds it) in the holder's colour, and each realm's border drawn in that colour over the minimap and the world map.
 * Loaded only when Ember's Atlas is ({@link XaeroRealms} hands the realms over).
 * <p>
 * The seats go through Ember's Atlas's own API for other mods' waypoints ({@code AtlasClientApi}), in their own group
 * ({@link #GROUP}), cleared and put back whenever the realms or the mapped world change. The borders are drawn by two
 * mixins (client/mixin/embersatlas) where Ember's Atlas draws its slime chunks: into the minimap's terrain and over the
 * world map. Overworld only, like the realms. While the server takes the world map away (Cast Out), Ember's Atlas hides
 * both maps and the waypoints itself.
 */
public final class EmbersRealms {
	/** The waypoints' group in Ember's Atlas's marker list. */
	static final String GROUP = "Realms";
	/** A border line's width: on the minimap's terrain (its texture px), and on the world map (screen px). */
	public static final float MINIMAP_LINE = 2.0F, WORLD_MAP_LINE = 1.5F;
	/** How opaque a border is. */
	static final int ALPHA = 0xE0;

	/** The borders, in blocks: {x0, z0, x1, z1} per edge, and each edge's colour. */
	private static float[] edges = new float[0];
	private static int[] colours = new int[0];
	private static int edgesFor = -1;
	private static int shownVersion = -1;
	private static MapWorld shownIn;

	private EmbersRealms() {
	}

	/** Every few ticks, from {@link XaeroRealms}: puts the seats back when the realms or the mapped world changed. */
	static void refresh(Minecraft minecraft, List<RealmMap.Realm> realms, int version) {
		MapWorld world = AtlasClient.world();
		if (world == null || !AtlasClientApi.available()) {
			return;
		}
		if (world == shownIn && version == shownVersion) {
			return;
		}
		shownIn = world;
		shownVersion = version;
		AtlasClientApi.clearGroup(GROUP);
		for (RealmMap.Realm r : realms) {
			String name = r.holder().equals(r.name()) ? r.name() : r.name() + " (" + r.holder() + ")";
			AtlasClientApi.addWaypoint(BlockPos.of(r.seat()), name, Level.OVERWORLD, GROUP, DyeColor.byId(r.dye()).getTextureDiffuseColor() & 0xFFFFFF);
		}
	}

	/** Whether borders go on a map of {@code dimension}. */
	public static boolean shown(net.minecraft.resources.Identifier dimension) {
		return Level.OVERWORLD.identifier().equals(dimension) && !XaeroRealms.realms().isEmpty();
	}

	/**
	 * Draws the borders around ({@code camX}, {@code camZ}), {@code halfW} by {@code halfH} blocks each way, with
	 * {@code matrix} taking blocks from there to the screen (or the minimap's texture: {@code target}). Lines are
	 * {@code line} blocks wide.
	 */
	public static void draw(Matrix4f matrix, double camX, double camZ, double halfW, double halfH, float line, boolean target) {
		build();
		if (edges.length == 0) {
			return;
		}
		Draw.blend(target ? Draw.Blend.KEEP_ALPHA : Draw.Blend.DEFAULT);
		BufferBuilder buffer = Draw.begin(PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
		double minX = camX - halfW - line, maxX = camX + halfW + line, minZ = camZ - halfH - line, maxZ = camZ + halfH + line;
		float half = line / 2.0F;
		for (int i = 0, e = 0; e < edges.length; i++, e += 4) {
			float x0 = edges[e], z0 = edges[e + 1], x1 = edges[e + 2], z1 = edges[e + 3];
			if (Math.max(x0, x1) < minX || Math.min(x0, x1) > maxX || Math.max(z0, z1) < minZ || Math.min(z0, z1) > maxZ) {
				continue;
			}
			float ax = (float)(x0 - camX) - half, az = (float)(z0 - camZ) - half;
			float bx = (float)(x1 - camX) + half, bz = (float)(z1 - camZ) + half;
			int argb = colours[i];
			buffer.addVertex(matrix, ax, az, 0.0F).setColor(argb);
			buffer.addVertex(matrix, ax, bz, 0.0F).setColor(argb);
			buffer.addVertex(matrix, bx, bz, 0.0F).setColor(argb);
			buffer.addVertex(matrix, bx, az, 0.0F).setColor(argb);
		}
		Draw.end(buffer);
		Draw.blend(target ? Draw.Blend.OFF : Draw.Blend.DEFAULT);
	}

	/** Works the borders out again when the realms changed: each claimed chunk's sides that face land not the realm's. */
	private static void build() {
		if (edgesFor == XaeroRealms.version()) {
			return;
		}
		edgesFor = XaeroRealms.version();
		List<float[]> out = new ArrayList<>();
		List<Integer> argbs = new ArrayList<>();
		for (RealmMap.Realm r : XaeroRealms.realms()) {
			Set<Long> land = new HashSet<>(r.claims());
			int argb = ALPHA << 24 | DyeColor.byId(r.dye()).getTextureDiffuseColor() & 0xFFFFFF;
			for (long claim : land) {
				ChunkPos c = ChunkPos.unpack(claim);
				float x0 = c.x() << 4, z0 = c.z() << 4, x1 = x0 + 16, z1 = z0 + 16;
				if (!land.contains(ChunkPos.pack(c.x(), c.z() - 1))) {
					out.add(new float[] {x0, z0, x1, z0});
					argbs.add(argb);
				}
				if (!land.contains(ChunkPos.pack(c.x(), c.z() + 1))) {
					out.add(new float[] {x0, z1, x1, z1});
					argbs.add(argb);
				}
				if (!land.contains(ChunkPos.pack(c.x() - 1, c.z()))) {
					out.add(new float[] {x0, z0, x0, z1});
					argbs.add(argb);
				}
				if (!land.contains(ChunkPos.pack(c.x() + 1, c.z()))) {
					out.add(new float[] {x1, z0, x1, z1});
					argbs.add(argb);
				}
			}
		}
		float[] flat = new float[out.size() * 4];
		int[] cols = new int[out.size()];
		for (int i = 0; i < out.size(); i++) {
			System.arraycopy(out.get(i), 0, flat, i * 4, 4);
			cols[i] = argbs.get(i);
		}
		edges = flat;
		colours = cols;
	}
}
