package com.jaymospowers.client.power.nanite.look;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The visor's sky view: up in the air, at least {@link #ON} blocks above whatever is under you (flying, gliding, on thrusters,
 * falling), the suit's visor shows what's below. Creatures out in the open get a mark (red for anything that would hurt you,
 * small green ones for the rest, gold for players, a ring round a nanite mob's), the nearest few monsters with their names and
 * how far; villages (by their bells) and nanite nests get labels, or a pin on the compass when they're off to the side; GND
 * (your height over the ground) joins the visor's numbers, its text gets a dark edge to read against a bright sky; gliding or
 * falling, a marker shows where you're heading and a ring on the land where that path meets it, with the seconds and blocks
 * left. It sees twice as far as you're high ({@link #LEAST} to {@link #MOST} blocks; where powers cost energy, at most
 * {@link #FAIR_MOST}), shown by a faint ring on the land, and only what's under the open sky: never into caves, houses or
 * anything with a roof, and never someone disguised. Only on your screen.
 */
public final class SkyView {
	private SkyView() {
	}

	/** How high over whatever's under you it comes on (blocks), and how low it goes off again. */
	public static final double ON = 12.0;
	public static final double OFF = 9.0;
	/** How far it sees: twice your height, between these (blocks); where powers cost energy, at most FAIR_MOST. */
	public static final int LEAST = 24;
	public static final int MOST = 96;
	public static final int FAIR_MOST = 64;
	/** At most this many creature marks (the nearest), and this many monsters named. */
	private static final int MOST_MARKS = 40;
	private static final int NAMED = 3;
	/** Marks closer together than this (gui pixels) share one, with a count. */
	private static final int CLUMP = 6;

	public static final int HOSTILE = 0;
	public static final int OTHER = 1;
	public static final int PLAYER = 2;
	public static final int VILLAGE = 0;
	public static final int NEST = 1;

	private static final int RED = 0xFF5555;
	private static final int GREEN = 0x6CF07A;
	private static final int GOLD = 0xFFC857;
	private static final int AMBER = 0xFFC040;
	private static final int DARK = 0x081420;

	/** A creature it marks: hostile, other or a player, and whether it's a nanite mob. */
	public record Creature(Entity entity, int kind, boolean nanite) {
	}

	/** A place it labels: where, its name, and what it is (VILLAGE or NEST). */
	public record Place(Vec3 at, String name, int kind) {
	}

	private static boolean on;
	private static float shown;
	private static long lastNanos;
	private static double height;
	private static int reach = LEAST;
	private static int ticks;
	private static final List<Creature> CREATURES = new ArrayList<>();
	private static final List<Place> PLACES = new ArrayList<>();

	/** Is it showing (or still fading in or out)? */
	public static boolean on() {
		return shown > 0.01F;
	}

	/** How far it's faded in (0 to 1). */
	public static float shown() {
		return shown;
	}

	/** Is it on (not counting the fade)? */
	public static boolean active() {
		return on;
	}

	/** Your height over the ground under you (blocks). */
	public static int ground() {
		return (int) Math.floor(height);
	}

	/** How far it sees right now (blocks). */
	public static int reach() {
		return reach;
	}

	/** What it marks and labels right now (for tests). */
	public static List<Creature> creatures() {
		return List.copyOf(CREATURES);
	}

	public static List<Place> places() {
		return List.copyOf(PLACES);
	}

	private static void reset() {
		on = false;
		CREATURES.clear();
		PLACES.clear();
	}

	// ------------------------------------------------------------------ every tick

	/** On or off; what's out there (creatures every few ticks, places every 2 seconds); the ring on the land. */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		final ClientLevel level = minecraft.level;
		if (player == null || level == null) {
			reset();
			return;
		}
		final boolean can = NanoSettings.skyView && SuitHud.visor(player)
			&& NanoAttachments.get(player).form() != NanoForm.SWARM;
		height = player.getY() - level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(player.getX()), Mth.floor(player.getZ()));
		if (!can || player.onGround() || player.isPassenger() || player.isInWater()) {
			on = false;
		} else if (!on && height >= ON) {
			on = true;
		} else if (on && height < OFF) {
			on = false;
		}
		reach = (int) Math.round(Math.clamp(2.0 * height, LEAST, EnergyRules.fair(player) ? FAIR_MOST : MOST));
		if (!on) {
			CREATURES.clear();
			return;
		}
		if (ticks++ % 4 == 0) {
			creatures(level, player);
		}
		if (ticks % 40 == 1) {
			places(minecraft, level, player);
		}
		ring(level, player);
	}

	/** The creatures under the open sky within reach, nearest first. */
	private static void creatures(final ClientLevel level, final LocalPlayer player) {
		CREATURES.clear();
		final Vec3 at = player.position();
		final double r = reach;
		final AABB box = new AABB(at.x - r, at.y - height - 48.0, at.z - r, at.x + r, at.y + 24.0, at.z + r);
		final List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && !e.isInvisible()
			&& !(e instanceof ArmorStand) && !e.isSpectator() && !com.jaymospowers.power.nanite.nest.Lurker.disguised(e)
			&& !(e instanceof Player other && hidden(other)));
		found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		for (LivingEntity e : found) {
			final double dx = e.getX() - at.x;
			final double dz = e.getZ() - at.z;
			if (dx * dx + dz * dz > r * r || !level.canSeeSky(BlockPos.containing(e.getX(), e.getEyeY(), e.getZ()))) {
				continue;
			}
			final int kind = e instanceof Player ? PLAYER
				: e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player ? HOSTILE : OTHER;
			CREATURES.add(new Creature(e, kind, NaniteMobs.is(e)));
			if (CREATURES.size() >= MOST_MARKS) {
				break;
			}
		}
	}

	/** Someone passing for a block or a creature: nothing the visor would tell you from the real thing. */
	static boolean hidden(final Player other) {
		final NanoForm form = NanoAttachments.get(other).form();
		return form == NanoForm.BLOCK || form == NanoForm.MOB;
	}

	/** Villages (one per group of bells) and nanite nests out in the open, in the land that's loaded. */
	private static void places(final Minecraft minecraft, final ClientLevel level, final LocalPlayer player) {
		PLACES.clear();
		final int chunks = Math.min(com.jaymospowers.client.LowEndMode.on() ? 6 : 12, minecraft.options.renderDistance().get());
		final int cx = player.chunkPosition().x();
		final int cz = player.chunkPosition().z();
		final List<BlockPos> bells = new ArrayList<>();
		for (int dx = -chunks; dx <= chunks; dx++) {
			for (int dz = -chunks; dz <= chunks; dz++) {
				final LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity entity : chunk.getBlockEntities().values()) {
					if (entity instanceof BellBlockEntity) {
						bells.add(entity.getBlockPos());
					}
				}
				nest(level, chunk);
			}
		}
		// a village is its bells (most have one): bells within 64 blocks of one already counted are the same village
		final List<BlockPos> villages = new ArrayList<>();
		for (BlockPos bell : bells) {
			if (villages.stream().noneMatch(v -> v.distSqr(bell) < 64.0 * 64.0)) {
				villages.add(bell);
				PLACES.add(new Place(Vec3.atCenterOf(bell).add(0.0, 1.5, 0.0), Txt.s("sky.village", "Village"), VILLAGE));
			}
		}
	}

	/** A nest's heart at this chunk's surface (the block palettes of the two sections there first: it costs next to nothing). */
	private static void nest(final ClientLevel level, final LevelChunk chunk) {
		final int top = chunk.getSectionIndex(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8));
		for (int at = top; at >= Math.max(0, top - 1); at--) {
			if (at >= chunk.getSectionsCount() || !chunk.getSection(at).maybeHas(state -> state.is(NestBlocks.HEART))) {
				continue;
			}
			for (BlockPos pos : BlockPos.betweenClosed(chunk.getPos().getMinBlockX(), chunk.getSectionYFromSectionIndex(at) << 4, chunk.getPos().getMinBlockZ(),
				chunk.getPos().getMaxBlockX(), (chunk.getSectionYFromSectionIndex(at) << 4) + 15, chunk.getPos().getMaxBlockZ())) {
				if (chunk.getBlockState(pos).is(NestBlocks.HEART) && level.canSeeSky(pos.above())) {
					PLACES.add(new Place(Vec3.atCenterOf(pos).add(0.0, 1.0, 0.0), Txt.s("sky.nest", "Nanite nest"), NEST));
					return;
				}
			}
		}
	}

	/** The faint ring on the land where the sky view stops seeing, following the hills. */
	private static void ring(final ClientLevel level, final LocalPlayer player) {
		if (com.jaymospowers.client.LowEndMode.on()) {
			return;
		}
		final int color = ARGB.multiplyAlpha(0xFF000000 | SuitHud.lightColor(player), 0.55F * Math.max(0.3F, shown));
		final int steps = 96;
		Vec3 last = null;
		for (int k = 0; k <= steps; k++) {
			final double a = Math.PI * 2.0 * k / steps;
			final double x = player.getX() + Math.cos(a) * reach;
			final double z = player.getZ() + Math.sin(a) * reach;
			final int bx = Mth.floor(x);
			final int bz = Mth.floor(z);
			final Vec3 here;
			if (level.getChunkSource().getChunk(bx >> 4, bz >> 4, ChunkStatus.FULL, false) == null) {
				here = null;
			} else {
				here = new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) + 0.12, z);
			}
			if (last != null && here != null && Math.abs(here.y - last.y) < 6.0) {
				Gizmos.line(last, here, color, 2.0F);
			}
			last = here;
		}
	}

	// ------------------------------------------------------------------ drawing (part of the visor: see SuitHud)

	/**
	 * Draws what it shows over the view: the marks, the labels, the compass pins and the landing ring. {@code cx} and
	 * {@code top} are the compass's middle and top, {@code heading} where you face (degrees, 0 north), {@code rgb} the
	 * visor's color, {@code visor} how far the visor's faded in.
	 */
	public static void draw(final GuiGraphicsExtractor graphics, final float partial, final int cx, final int top, final float heading,
		final int rgb, final float visor) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		final long now = System.nanoTime();
		final float dt = lastNanos == 0L ? 0.0F : Math.min(0.25F, (now - lastNanos) / 1.0E9F);
		lastNanos = now;
		shown += ((on ? 1.0F : 0.0F) - shown) * Math.min(1.0F, dt * 5.0F);
		if (shown < 0.01F || player == null) {
			return;
		}
		final float a = shown * visor;
		final Font font = minecraft.font;
		final int w = graphics.guiWidth();
		final int h = graphics.guiHeight();
		final Camera camera = minecraft.gameRenderer.mainCamera();
		graphics.text(font, Txt.s("sky.title", "SKY VIEW"), 13, 12, alpha(rgb, 0.75F * a), true);

		// the creatures: marks (close ones clumped, with a count), the nearest monsters named
		final List<int[]> marks = new ArrayList<>(); // x, y, kind, count, nanite, index
		final List<Creature> creatures = new ArrayList<>(CREATURES);
		for (int i = 0; i < creatures.size(); i++) {
			final Creature creature = creatures.get(i);
			final Entity e = creature.entity();
			if (e.isRemoved()) {
				continue;
			}
			final float[] at = OnScreen.at(camera, e.getPosition(partial).add(0.0, e.getBbHeight() + 0.45, 0.0), w, h);
			if (at == null || at[0] < 4 || at[0] > w - 4 || at[1] < 30 || at[1] > h - 30) {
				continue;
			}
			final int x = Math.round(at[0]);
			final int y = Math.round(at[1]);
			int[] clump = null;
			for (int[] mark : marks) {
				if (mark[2] == creature.kind() && Math.abs(mark[0] - x) < CLUMP && Math.abs(mark[1] - y) < CLUMP) {
					clump = mark;
					break;
				}
			}
			if (clump != null) {
				clump[3]++;
				clump[4] |= creature.nanite() ? 1 : 0;
			} else {
				marks.add(new int[] {x, y, creature.kind(), 1, creature.nanite() ? 1 : 0, i});
			}
		}
		final List<int[]> taken = new ArrayList<>();
		int named = 0;
		for (int[] mark : marks) {
			if (mark[2] == OTHER || named >= NAMED) {
				continue;
			}
			final Creature creature = creatures.get(mark[5]);
			final String label = creature.entity().getName().getString() + " " + Math.round(creature.entity().distanceTo(player)) + "m";
			final int[] box = {mark[0] + 5, mark[1] - 5, mark[0] + 7 + font.width(label), mark[1] + 5};
			if (overlaps(box, taken) || marks.stream().anyMatch(other -> other != mark && other[2] != OTHER
				&& other[0] + 3 >= box[0] && other[0] - 3 <= box[2] && other[1] + 3 >= box[1] && other[1] - 3 <= box[3])) {
				continue;
			}
			taken.add(box);
			named++;
			graphics.text(font, label, mark[0] + 6, mark[1] - 4, alpha(mark[2] == PLAYER ? GOLD : RED, 0.95F * a), true);
		}
		for (int[] mark : marks) {
			final boolean big = mark[2] != OTHER;
			final int color = mark[2] == HOSTILE ? RED : mark[2] == PLAYER ? GOLD : GREEN;
			diamond(graphics, mark[0], mark[1], big ? 3 : 2, alpha(DARK, 0.45F * a));
			diamond(graphics, mark[0], mark[1], big ? 2 : 1, alpha(color, (big ? 0.95F : 0.85F) * a));
			if (mark[4] != 0) {
				ring(graphics, mark[0], mark[1], big ? 4 : 3, alpha(rgb, 0.95F * a));
			}
			if (mark[3] > 1) {
				graphics.text(font, "x" + mark[3], mark[0] + 5, mark[1] - 3, alpha(color, 0.9F * a), true);
			}
		}

		// the places: a label over each one in view, a pin on the compass for one off to the side
		int pins = 0;
		for (Place place : PLACES) {
			final int color = place.kind() == NEST ? 0xB98CFF : GOLD;
			final String label = place.name() + " " + HorizonMarks.distance(Math.sqrt(place.at().distanceToSqr(player.position())));
			final float[] at = OnScreen.at(camera, place.at(), w, h);
			if (at != null && at[0] > 8 && at[0] < w - 8 && at[1] > 30 && at[1] < h - 30) {
				final int x = Math.round(at[0]);
				final int y = Math.round(at[1]);
				icon(graphics, x, y, place.kind(), alpha(color, 0.95F * a));
				graphics.text(font, label, x - font.width(label) / 2, y + 3, alpha(color, 0.95F * a), true);
				continue;
			}
			if (pins >= 4) {
				continue;
			}
			final Vec3 way = place.at().subtract(player.position());
			final float bearing = (float) Math.toDegrees(Math.atan2(-way.x, way.z)) + 180.0F;
			final float off = Mth.wrapDegrees(bearing - heading);
			if (Math.abs(off) <= 48.0F) {
				final int x = cx + Math.round(off * 1.4F);
				icon(graphics, x, top + 8, place.kind(), alpha(color, 0.95F * a));
				graphics.text(font, label, x - font.width(label) / 2, top + 26 + pins % 2 * 10, alpha(color, 0.9F * a), true);
				pins++;
			}
		}

		// gliding or falling: where you're heading, and where that meets the land
		final Vec3 velocity = player.getDeltaMovement().scale(20.0);
		final double speed = velocity.length();
		if (speed > 5.0 && velocity.y < -1.0 && !player.getAbilities().flying) {
			final Vec3 eye = player.getEyePosition(partial);
			final float[] heading2 = OnScreen.at(camera, eye.add(velocity.normalize().scale(64.0)), w, h);
			if (heading2 != null) {
				pathMarker(graphics, Math.round(heading2[0]), Math.round(heading2[1]), alpha(rgb, 0.95F * a));
			}
			final ClientLevel level = minecraft.level;
			Vec3 p = player.position();
			final Vec3 step = velocity.normalize().scale(0.5);
			Vec3 land = null;
			for (int k = 0; k < 600 && level != null; k++) {
				p = p.add(step);
				if (p.y <= level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(p.x), Mth.floor(p.z))) {
					land = p;
					break;
				}
			}
			if (land != null) {
				int right = Integer.MIN_VALUE;
				int mid = 0;
				float[] last = null;
				for (int k = 0; k <= 24; k++) {
					final double turn = Math.PI * 2.0 * k / 24;
					final float[] at = OnScreen.at(camera, land.add(Math.cos(turn) * 2.5, 0.08, Math.sin(turn) * 2.5), w, h);
					if (at != null && last != null) {
						line(graphics, last[0], last[1], at[0], at[1], alpha(AMBER, 0.95F * a));
					}
					if (at != null && at[0] > right) {
						right = Math.round(at[0]);
						mid = Math.round(at[1]);
					}
					last = at;
				}
				if (right != Integer.MIN_VALUE) {
					final double away = land.distanceTo(player.position());
					graphics.text(font, String.format(java.util.Locale.ROOT, "%.1fs", away / speed), right + 4, mid - 9, alpha(AMBER, 0.95F * a), true);
					graphics.text(font, Math.round(away) + "m", right + 4, mid + 1, alpha(AMBER, 0.75F * a), true);
				}
			}
		}
	}

	// ------------------------------------------------------------------ helpers

	private static boolean overlaps(final int[] box, final List<int[]> boxes) {
		for (int[] other : boxes) {
			if (box[0] <= other[2] && box[2] >= other[0] && box[1] <= other[3] && box[3] >= other[1]) {
				return true;
			}
		}
		return false;
	}

	private static void diamond(final GuiGraphicsExtractor graphics, final int x, final int y, final int r, final int color) {
		for (int k = -r; k <= r; k++) {
			final int half = r - Math.abs(k);
			graphics.fill(x - half, y + k, x + half + 1, y + k + 1, color);
		}
	}

	private static void ring(final GuiGraphicsExtractor graphics, final int x, final int y, final int r, final int color) {
		for (int k = -r; k <= r; k++) {
			final int half = r - Math.abs(k);
			graphics.fill(x - half, y + k, x - half + 1, y + k + 1, color);
			if (half > 0) {
				graphics.fill(x + half, y + k, x + half + 1, y + k + 1, color);
			}
		}
	}

	/** A line of single pixels from one point to another. */
	private static void line(final GuiGraphicsExtractor graphics, final float x0, final float y0, final float x1, final float y1, final int color) {
		final int steps = (int) Math.max(1, Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))));
		if (steps > 400) {
			return;
		}
		for (int k = 0; k <= steps; k++) {
			final int x = Math.round(x0 + (x1 - x0) * k / steps);
			final int y = Math.round(y0 + (y1 - y0) * k / steps);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** The flight path marker: a small ring with short wings and a fin. */
	private static void pathMarker(final GuiGraphicsExtractor graphics, final int x, final int y, final int color) {
		graphics.fill(x - 2, y - 3, x + 3, y - 2, color);
		graphics.fill(x - 2, y + 2, x + 3, y + 3, color);
		graphics.fill(x - 3, y - 2, x - 2, y + 2, color);
		graphics.fill(x + 3, y - 2, x + 4, y + 2, color);
		graphics.fill(x - 9, y, x - 3, y + 1, color);
		graphics.fill(x + 4, y, x + 10, y + 1, color);
		graphics.fill(x, y - 7, x + 1, y - 3, color);
	}

	/** A place's little icon, its bottom middle at x, y: a house, or a nest's flower of cubes. */
	private static void icon(final GuiGraphicsExtractor graphics, final int x, final int y, final int kind, final int color) {
		switch (kind) {
			case VILLAGE -> {
				for (int k = 0; k < 4; k++) {
					graphics.fill(x - k, y - 7 + k, x + k + 1, y - 6 + k, color);
				}
				graphics.fill(x - 3, y - 3, x + 4, y, color);
			}
			default -> {
				graphics.fill(x - 1, y - 6, x + 2, y - 3, color);
				graphics.fill(x - 3, y - 5, x - 1, y - 4, color);
				graphics.fill(x + 2, y - 5, x + 4, y - 4, color);
				graphics.fill(x, y - 3, x + 1, y + 1, color);
			}
		}
	}

	private static int alpha(final int rgb, final float a) {
		return (Math.max(4, Math.round(Math.clamp(a, 0.0F, 1.0F) * 255.0F)) << 24) | (rgb & 0xFFFFFF);
	}
}
