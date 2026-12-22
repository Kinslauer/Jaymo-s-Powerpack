package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.power.nanite.NanoSounds;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The scan pulse (V): every cube in your body pings at once, and a ring of nanites is flung out from your chest,
 * racing out across the world, slowing as it goes, and streaming back into you once it's done. As it passes, the ores and creatures within {@link #RANGE} blocks light up through walls for a few
 * seconds: creatures get a glowing outline (red if they'd hurt you, green if not, gold for players), ores
 * a box in their own color. It's only on your screen.
 *
 * Where powers cost energy (survival, see EnergyRules), a pulse costs 30 and reaches less far for ores: common
 * ores within 16 blocks, the rare ones (diamond, emerald, ancient debris) within 8. Creatures still light up
 * within 24. Amethyst fed to the nanites takes all three farther (see Upgrades).
 *
 * Lava shows too, through walls, and underground so does water, with the caves around you sketched in dotted lines; and home
 * shows on your screen (see server HomeServer) while the lights last. Sent from high up with the visor's sky view on, the ring
 * drops to the land under you and spreads over it instead, lighting what's out in the open.
 */
public final class ScanPulse {
	private ScanPulse() {
	}

	public static final float RANGE = 24.0F;
	/** How far the last pulse went: farther than {@link #RANGE} with the Scan the nanites have grown. */
	private static float reach = RANGE;
	/**
	 * How the ring travels: thrown out this fast (blocks a second), slowed by the air at this rate, so it reaches
	 * {@link #RANGE} in about 0.8 seconds and far things light up a moment after near ones.
	 */
	private static final float OUT_SPEED = 60.0F;
	private static final float OUT_DRAG = 2.0F;
	/** How many nanites make up the ring at waist height, and the one skimming the ground. */
	private static final int RING = 300;
	private static final int GROUND_RING = 110;
	/** How long things stay lit (seconds), the last part fading out. */
	private static final float HOLD = 8.0F;
	private static final float FADE = 2.0F;
	/** Wait between scans (seconds). */
	public static final float COOLDOWN = 2.5F;
	/** At most this many ore blocks light up (the nearest). */
	private static final int MOST_ORES = 500;

	/**
	 * From up high (see SkyView): the ring drops below you and spreads over the land, thrown faster and slowed less
	 * (it reaches about 100 blocks), lighting creatures out in the open as far as the sky view sees.
	 */
	private static final float SKY_SPEED = 150.0F;
	private static final float SKY_DRAG = 1.45F;
	/** This scan went out from up high: from the ground under you (null: the usual). */
	private static @org.jspecify.annotations.Nullable Vec3 skyFrom;

	private record Ore(BlockPos pos, int color, float distance, net.minecraft.world.item.ItemStack icon) {
	}

	/**
	 * A fluid's surface lit by the scan: lava (a soft orange sheet over each pool, through walls) and water
	 * underground (a faint blue one; open water under the sky isn't news).
	 */
	private record Surface(BlockPos pos, float top, boolean lava, float distance) {
	}

	/** How far fluids light up (blocks): lava, and water underground; farther where powers are free. */
	public static final float LAVA_RANGE = 12.0F;
	public static final float WATER_RANGE = 10.0F;
	/** At most this many surface blocks light up (the nearest). */
	private static final int MOST_SURFACES = 600;
	public static final int LAVA = 0xFFFF7A1A;
	public static final int WATER = 0xFF3A8CFF;

	/**
	 * The cave sketched: underground, the scan traces faint dotted lines along where each tunnel's floor meets
	 * its walls, so you see the shape of the caves around you through the rock; tunnels you've already been through are
	 * drawn fainter than new ones.
	 */
	private record Edge(float x1, float y1, float z1, float x2, float y2, float z2, float distance, boolean visited) {
	}

	/** How far the sketch reaches (blocks; farther where powers are free), and its most lines (the nearest). */
	public static final float SKETCH_RANGE = 16.0F;
	private static final int MOST_EDGES = 2000;
	private static final List<Edge> EDGES = new ArrayList<>();
	/** Where you've been this time in the world: 8-block cells (for the sketch's fainter old tunnels). */
	private static final java.util.Set<Long> VISITED = new java.util.HashSet<>();
	private static net.minecraft.resources.@org.jspecify.annotations.Nullable ResourceKey<net.minecraft.world.level.Level> visitedIn;


	private static final List<Ore> ORES = new ArrayList<>();
	private static final List<Surface> SURFACES = new ArrayList<>();
	/** Creatures lit up: entity id to its distance when scanned. */
	private static final Map<Integer, Float> CREATURES = new HashMap<>();
	private static long startNanos = -1L;
	private static Vec3 origin = Vec3.ZERO;

	private static float seconds() {
		return startNanos < 0L ? Float.MAX_VALUE : (System.nanoTime() - startNanos) / 1.0E9F;
	}

	public static boolean ready() {
		return seconds() >= COOLDOWN;
	}

	/** Sends out a pulse from where you stand (false when there isn't enough energy for one: you're told). */
	public static boolean start(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		final ClientLevel level = minecraft.level;
		if (player == null || level == null) {
			return false;
		}
		final boolean fair = com.jaymospowers.power.nanite.form.EnergyRules.fair(player);
		if (!com.jaymospowers.power.nanite.form.EnergyRules.affords(player, com.jaymospowers.power.nanite.form.EnergyRules.SCAN)) {
			minecraft.gui.hud.setOverlayMessage(com.jaymospowers.power.nanite.Txt.t("energy.not_enough", "Not enough energy (needs %s, you have %s)", (int) com.jaymospowers.power.nanite.form.EnergyRules.SCAN,
				(int) com.jaymospowers.power.nanite.form.NanoAttachments.energy(player)), false);
			level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), NanoSounds.ENERGY_LOW, SoundSource.PLAYERS, 0.6F, 1.0F, false);
			return false;
		}
		com.jaymospowers.client.power.nanite.NanoInput.send(new com.jaymospowers.power.nanite.net.NanoPayloads.Action(com.jaymospowers.power.nanite.net.NanoPayloads.Action.SCAN));
		startNanos = System.nanoTime();
		origin = player.position().add(0.0, 1.0, 0.0);
		ORES.clear();
		SURFACES.clear();
		EDGES.clear();
		CREATURES.clear();
		final BlockPos center = BlockPos.containing(origin);
		// (where powers cost energy: how far common ores, rare ones and creatures light up, by the Scan the nanites have grown)
		final int grown = com.jaymospowers.power.nanite.form.Upgrades.level(player, com.jaymospowers.power.nanite.form.Upgrades.Track.SCAN);
		final float ores = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanOres(grown) : RANGE;
		final float rareOres = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanRareOres(grown) : RANGE;
		final float creatures = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanCreatures(grown) : RANGE;
		reach = Math.max(ores, creatures);
		// underground (no sky over your head): the caves get sketched too
		final boolean underground = !level.canSeeSky(BlockPos.containing(player.getEyePosition()));
		final float sketch = fair ? SKETCH_RANGE : RANGE;
		final float lavas = fair ? LAVA_RANGE : RANGE;
		final float waters = fair ? WATER_RANGE : RANGE * 0.75F;
		final float blocks = Math.max(ores, Math.max(lavas, underground ? sketch : 0.0F));
		final int r = (int) Math.ceil(blocks);
		final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					final float distance = Mth.sqrt(dx * dx + dy * dy + dz * dz);
					if (distance > blocks) {
						continue;
					}
					at.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
					final BlockState state = level.getBlockState(at);
					final int color = oreColor(state);
					if (color != 0 && distance <= (rare(state) ? rareOres : ores)) {
						ORES.add(new Ore(at.immutable(), color, distance, new net.minecraft.world.item.ItemStack(state.getBlock().asItem())));
					}
					if (underground && distance <= sketch && state.isAir()) {
						edges(level, at, distance);
					}
					final net.minecraft.world.level.material.FluidState fluid = state.getFluidState();
					if (!fluid.isEmpty()) {
						final boolean lava = fluid.is(net.minecraft.tags.FluidTags.LAVA);
						final boolean water = !lava && fluid.is(net.minecraft.tags.FluidTags.WATER);
						if ((lava && distance <= lavas || water && distance <= waters)
							&& !level.getFluidState(at.above()).is(lava ? net.minecraft.tags.FluidTags.LAVA : net.minecraft.tags.FluidTags.WATER)
							&& (lava || !level.canSeeSky(at.above()))) {
							SURFACES.add(new Surface(at.immutable(), fluid.getHeight(level, at), lava, distance));
						}
					}
				}
			}
		}
		ORES.sort((a, b) -> Float.compare(a.distance, b.distance));
		while (ORES.size() > MOST_ORES) {
			ORES.removeLast();
		}
		final boolean low = com.jaymospowers.client.LowEndMode.on();
		nearest(SURFACES, low ? MOST_SURFACES / 3 : MOST_SURFACES, Surface::distance);
		nearest(EDGES, low ? MOST_EDGES / 3 : MOST_EDGES, Edge::distance);
		final boolean sky = SkyView.active();
		skyFrom = sky ? new Vec3(player.getX(), player.getY() - SkyView.ground() + 0.3, player.getZ()) : null;
		for (Entity entity : level.getEntities(player, new AABB(origin, origin).inflate(creatures), e -> e instanceof LivingEntity && e.isAlive())) {
			final float distance = (float) entity.position().distanceTo(origin);
			if (distance <= creatures) {
				// (from up high the ring reaches them along the land, from under you)
				CREATURES.put(entity.getId(), sky ? (float) Math.hypot(entity.getX() - player.getX(), entity.getZ() - player.getZ()) : distance);
			}
		}
		if (sky) {
			// and the creatures out in the open as far as the sky view sees (never under a roof)
			final double far = SkyView.reach();
			for (Entity entity : level.getEntities(player, new AABB(player.getX() - far, player.getY() - SkyView.ground() - 48.0, player.getZ() - far,
				player.getX() + far, player.getY() + 24.0, player.getZ() + far), e -> e instanceof LivingEntity && e.isAlive() && !(e instanceof Player other && SkyView.hidden(other)))) {
				final float along = (float) Math.hypot(entity.getX() - player.getX(), entity.getZ() - player.getZ());
				if (along <= far && level.canSeeSky(BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ()))) {
					CREATURES.merge(entity.getId(), along, Math::min);
				}
			}
			reach = Math.max(reach, (float) far);
		}
		level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(), NanoSounds.SCAN, SoundSource.PLAYERS, 0.9F, 1.0F, false);
		if (sky) {
			skyRing(player);
		} else {
			ring(player);
		}
		return true;
	}

	/** Keeps the nearest {@code most} of these. */
	private static <T> void nearest(final List<T> found, final int most, final java.util.function.ToDoubleFunction<T> distance) {
		found.sort(java.util.Comparator.comparingDouble(distance));
		if (found.size() > most) {
			found.subList(most, found.size()).clear();
		}
	}

	/** Where home is, as the world told your game when you scanned: shown on your screen while the scan's lights last. */
	public static void home(final com.jaymospowers.power.nanite.net.NanoPayloads.Home home) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		final net.minecraft.world.item.Item icon;
		final String name;
		switch (home.kind()) {
			case com.jaymospowers.power.nanite.server.HomeServer.BED -> {
				icon = net.minecraft.world.item.Items.BED.red();
				name = Txt.s("marks.home", "Home");
			}
			case com.jaymospowers.power.nanite.server.HomeServer.PORTAL -> {
				icon = net.minecraft.world.item.Items.OBSIDIAN;
				name = Txt.s("marks.portal", "Portal back");
			}
			case com.jaymospowers.power.nanite.server.HomeServer.HUB -> {
				icon = com.jaymospowers.power.nanite.gadget.Gadgets.RECALL_VIAL;
				name = Txt.s("marks.hub", "Recall hub");
			}
			case com.jaymospowers.power.nanite.server.HomeServer.WAY_OUT -> {
				icon = net.minecraft.world.item.Items.ENDER_EYE;
				name = Txt.s("marks.way_out", "Way out");
			}
			default -> {
				icon = net.minecraft.world.item.Items.COMPASS;
				name = Txt.s("marks.spawn", "Spawn");
			}
		}
		HorizonMarks.show("home", List.of(new HorizonMarks.Mark(new net.minecraft.world.item.ItemStack(icon), name, Vec3.atCenterOf(home.pos()),
			minecraft.level.dimension(), 0xFFFFE6B0)), HOLD + 1.0F);
	}

	/** Everything a scan left lit, and where you've been: forgotten (another world). */
	public static void clear() {
		ORES.clear();
		SURFACES.clear();
		EDGES.clear();
		CREATURES.clear();
		VISITED.clear();
		startNanos = -1L;
	}

	/**
	 * The lit ore box you're looking straight at (through walls, as they're drawn), or null (its icon shows by the
	 * crosshair while it's lit, so a box says what's in it).
	 */
	public static net.minecraft.world.item.@org.jspecify.annotations.Nullable ItemStack lookedAt(final LocalPlayer player) {
		if (ORES.isEmpty()) {
			return null;
		}
		final net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		final net.minecraft.world.phys.Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach + 4.0));
		Ore best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Ore ore : ORES) {
			if (lit(ore.distance) <= 0.0F) {
				continue;
			}
			final java.util.Optional<net.minecraft.world.phys.Vec3> hit = new AABB(ore.pos).clip(eye, end);
			if (hit.isPresent() && hit.get().distanceToSqr(eye) < bestDistance) {
				bestDistance = hit.get().distanceToSqr(eye);
				best = ore;
			}
		}
		return best == null || best.icon.isEmpty() ? null : best.icon;
	}

	/** The icon of the lit ore box you look straight at, just off the crosshair (drawn with the control hints' layer). */
	public static void drawLook(final net.minecraft.client.gui.GuiGraphicsExtractor graphics, final LocalPlayer player) {
		final net.minecraft.world.item.ItemStack icon = lookedAt(player);
		if (icon != null) {
			graphics.item(icon, graphics.guiWidth() / 2 + 8, graphics.guiHeight() / 2 - 8);
		}
	}


	/** When the ring reaches this far (seconds after it's sent out). */
	private static float reaches(final float distance) {
		return skyFrom != null ? reaches(distance, SKY_SPEED, SKY_DRAG) : reaches(distance, outSpeed(reach / RANGE));
	}

	/** How fast a ring is thrown out to go this share of {@link #RANGE}. */
	private static float outSpeed(final float share) {
		return OUT_SPEED * Math.max(0.2F, share);
	}

	private static float reaches(final float distance, final float speed) {
		return reaches(distance, speed, OUT_DRAG);
	}

	private static float reaches(final float distance, final float speed, final float drag) {
		final float share = distance * drag / speed;
		return share >= 0.999F ? Float.MAX_VALUE : (float) (-Math.log(1.0F - share) / drag);
	}

	/**
	 * The ring itself: nanites flung out all around from your chest in a thin band (a fainter, slower ring just
	 * behind it), slowing as they go; past the range they turn and fly back into your hand.
	 */
	private static void ring(final LocalPlayer player) {
		ring(player, origin, 0xFFDB9FFF, 0xFFC36FF0, 0xFFF2E6FF, 0xFFD38FFA, true, reach / RANGE);
	}

	/**
	 * The racing ring, for anyone's scan (the Rig's scan and the Helm's sonar too): from {@code chest} round {@code body},
	 * in its colors (the main band, the trailing one, a few bright sparks, the one skimming the ground; ARGB). With
	 * {@code waist} false only the ground ring goes out (a sonar ping through the stone). {@code reach}: how far it goes, as
	 * a share of {@link #RANGE}. Its nanites fly back into {@code body} once out.
	 */
	public static void ring(final Entity body, final Vec3 chest, final int main, final int trail, final int spark, final int ground,
		final boolean waist, final float reach) {
		final net.minecraft.util.RandomSource random = body.getRandom();
		final float out = outSpeed(reach);
		final float back = reaches(RANGE * Mth.clamp(reach, 0.2F, 1.0F), Math.max(OUT_SPEED, out));
		for (int k = 0; waist && k < RING; k++) {
			final double angle = (k + random.nextFloat() * 0.6F) * Math.PI * 2.0 / RING;
			final float c = (float) Math.cos(angle);
			final float s = (float) Math.sin(angle);
			final boolean trailing = k % 3 == 0;
			final float speed = out * (trailing ? 0.86F : 0.97F + 0.06F * random.nextFloat());
			// (a little up or down each: a band, not a line)
			final float up = (random.nextFloat() - 0.5F) * 1.2F;
			final int color = trailing ? trail : random.nextInt(6) == 0 ? spark : main;
			Dust.nanite(chest.x + c * 0.3, chest.y - 0.2 + up * 0.15, chest.z + s * 0.3, c * speed, up, s * speed, back + 2.4F, color,
				0.034F + 0.018F * random.nextFloat(), 0.0F, OUT_DRAG, Dust.NO_FLOOR, body.getId(), back + 0.2F * random.nextFloat(), true);
		}
		// and a thinner one skimming the ground from the feet, a little behind
		for (int k = 0; k < GROUND_RING; k++) {
			final double angle = (k + random.nextFloat()) * Math.PI * 2.0 / GROUND_RING;
			final float c = (float) Math.cos(angle);
			final float s = (float) Math.sin(angle);
			final float speed = out * (0.9F + 0.05F * random.nextFloat());
			Dust.nanite(body.getX() + c * 0.25, body.getY() + 0.06, body.getZ() + s * 0.25, c * speed, 0.0F, s * speed, back + 2.4F,
				ground, 0.03F + 0.012F * random.nextFloat(), 0.0F, OUT_DRAG, Dust.NO_FLOOR, body.getId(), back + 0.25F * random.nextFloat(), true);
		}
	}

	/**
	 * The ring from up high: a stream of nanites pours down from you to the land, and a ring of them spreads out
	 * over it from there, fast at first and slowing, then they fly back up to you.
	 */
	private static void skyRing(final LocalPlayer player) {
		final net.minecraft.util.RandomSource random = player.getRandom();
		final net.minecraft.world.phys.Vec3 from = skyFrom;
		if (from == null) {
			return;
		}
		final float back = reaches(reach);
		final float drop = (float) (player.getY() - from.y);
		for (int k = 0; k < 70; k++) {
			// the stream down: each a little behind the last
			final float fall = drop / (0.18F + 0.12F * random.nextFloat());
			Dust.nanite(player.getX() + (random.nextFloat() - 0.5F) * 0.4, player.getY() + 0.6, player.getZ() + (random.nextFloat() - 0.5F) * 0.4,
				(random.nextFloat() - 0.5F) * 0.6F, -fall, (random.nextFloat() - 0.5F) * 0.6F, 0.45F, random.nextInt(5) == 0 ? 0xFFF2E6FF : 0xFFDB9FFF,
				0.03F + 0.015F * random.nextFloat(), 0.0F, 0.0F, from.y, player.getId(), 0.4F, true);
		}
		for (int k = 0; k < RING + GROUND_RING; k++) {
			final double angle = (k + random.nextFloat() * 0.6F) * Math.PI * 2.0 / (RING + GROUND_RING);
			final float c = (float) Math.cos(angle);
			final float s = (float) Math.sin(angle);
			final boolean trailing = k % 3 == 0;
			final float speed = SKY_SPEED * (trailing ? 0.86F : 0.97F + 0.06F * random.nextFloat());
			final int color = trailing ? 0xFFC36FF0 : random.nextInt(6) == 0 ? 0xFFF2E6FF : 0xFFDB9FFF;
			// (bigger than the waist ring's: seen from up high, far off)
			Dust.nanite(from.x + c * 0.4, from.y + random.nextFloat() * 0.5, from.z + s * 0.4, c * speed, 0.0F, s * speed, back + 2.4F, color,
				0.14F + 0.08F * random.nextFloat(), 0.0F, SKY_DRAG, Dust.NO_FLOOR, player.getId(), back + 0.2F * random.nextFloat(), true);
		}
	}

	/** An air block on solid floor: its floor's edges against solid walls (each side that has one). */
	private static void edges(final ClientLevel level, final BlockPos at, final float distance) {
		final BlockPos below = at.below();
		if (!level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) {
			return;
		}
		final boolean visited = VISITED.contains(cell(at));
		final float x = at.getX();
		final float y = at.getY() + 0.02F;
		final float z = at.getZ();
		for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			final BlockPos wall = at.relative(side);
			if (!level.getBlockState(wall).isFaceSturdy(level, wall, side.getOpposite())) {
				continue;
			}
			// the floor's edge on that side
			switch (side) {
				case NORTH -> EDGES.add(new Edge(x, y, z, x + 1.0F, y, z, distance, visited));
				case SOUTH -> EDGES.add(new Edge(x, y, z + 1.0F, x + 1.0F, y, z + 1.0F, distance, visited));
				case WEST -> EDGES.add(new Edge(x, y, z, x, y, z + 1.0F, distance, visited));
				default -> EDGES.add(new Edge(x + 1.0F, y, z, x + 1.0F, y, z + 1.0F, distance, visited));
			}
		}
	}

	/** The 8-block cell a block is in. */
	private static long cell(final BlockPos pos) {
		return BlockPos.asLong(pos.getX() >> 3, pos.getY() >> 3, pos.getZ() >> 3);
	}

	/** Every tick: the cell you're in counts as visited (for the cave sketch). */
	private static void visit(final Minecraft minecraft) {
		if (minecraft.player == null || minecraft.level == null
			|| !com.jaymospowers.power.nanite.form.NanoAttachments.get(minecraft.player).feature(com.jaymospowers.power.nanite.form.NanoFeatures.SCAN)) {
			return;
		}
		if (visitedIn != minecraft.level.dimension()) {
			VISITED.clear();
			visitedIn = minecraft.level.dimension();
		}
		if (VISITED.size() < 50000) {
			VISITED.add(cell(minecraft.player.blockPosition()));
		}
	}

	/** The ores that are worth the most (and so are only found close by where powers cost energy). */
	private static boolean rare(final BlockState state) {
		return state.is(ConventionalBlockTags.DIAMOND_ORES) || state.is(ConventionalBlockTags.EMERALD_ORES)
			|| state.is(ConventionalBlockTags.NETHERITE_SCRAP_ORES);
	}

	/** The ore's own color, or 0 for a block that isn't an ore (the shared "c:" ore tags, so other mods' ores count too). */
	private static int oreColor(final BlockState state) {
		if (state.isAir()) {
			return 0;
		}
		if (state.is(ConventionalBlockTags.DIAMOND_ORES)) {
			return 0xFF985CF2;
		}
		if (state.is(ConventionalBlockTags.EMERALD_ORES)) {
			return 0xFF3BE36A;
		}
		if (state.is(ConventionalBlockTags.GOLD_ORES)) {
			return 0xFFFFD43C;
		}
		if (state.is(ConventionalBlockTags.IRON_ORES)) {
			return 0xFFE8C8A8;
		}
		if (state.is(ConventionalBlockTags.REDSTONE_ORES)) {
			return 0xFFFF3030;
		}
		if (state.is(ConventionalBlockTags.LAPIS_ORES)) {
			return 0xFF3060FF;
		}
		if (state.is(ConventionalBlockTags.COPPER_ORES)) {
			return 0xFFE8803C;
		}
		if (state.is(ConventionalBlockTags.COAL_ORES)) {
			return 0xFF8A8A8A;
		}
		if (state.is(ConventionalBlockTags.QUARTZ_ORES)) {
			return 0xFFF4F0E8;
		}
		if (state.is(ConventionalBlockTags.NETHERITE_SCRAP_ORES)) {
			return 0xFFB0603C;
		}
		if (state.is(ConventionalBlockTags.ORES)) {
			return 0xFFFFFFFF; // another mod's ore
		}
		return 0;
	}

	/** How lit something this far away is right now (0 to 1): on as the ring reaches it, fading at the end. */
	private static float lit(final float distance) {
		final float since = seconds() - reaches(distance);
		if (since < 0.0F || since > HOLD) {
			return 0.0F;
		}
		return Math.min(Math.min(1.0F, since / 0.15F), (HOLD - since) / FADE);
	}

	/** How strongly what the last pulse found shows, for something it finds however far (0: no pulse holds; see CocoonLook). */
	static float showing() {
		return lit(0.0F);
	}

	/** Every tick: the lit ores (drawn through walls). (The ring is its nanites, see Dust.) */
	public static void tick(final Minecraft minecraft) {
		visit(minecraft);
		final float t = seconds();
		if (t > HOLD + reaches(reach) + 0.5F) {
			if (!ORES.isEmpty() || !CREATURES.isEmpty() || !SURFACES.isEmpty() || !EDGES.isEmpty()) {
				ORES.clear();
				SURFACES.clear();
				EDGES.clear();
				CREATURES.clear();
			}
			return;
		}
		for (Edge edge : EDGES) {
			final float light = lit(edge.distance);
			if (light <= 0.0F) {
				continue;
			}
			// (dotted: half of each edge, so the lines read as a sketch)
			final float mx = (edge.x1 + edge.x2) * 0.5F;
			final float mz = (edge.z1 + edge.z2) * 0.5F;
			final int color = ARGB.multiplyAlpha(0xFFE4BFFF, light * (edge.visited ? 0.22F : 0.6F));
			Gizmos.line(new Vec3(edge.x1 + (mx - edge.x1) * 0.25, edge.y1, edge.z1 + (mz - edge.z1) * 0.25),
				new Vec3(mx + (edge.x2 - mx) * 0.25, edge.y2, mz + (edge.z2 - mz) * 0.25), color, 1.5F).setAlwaysOnTop();
		}
		for (Surface surface : SURFACES) {
			final float light = lit(surface.distance);
			if (light <= 0.0F) {
				continue;
			}
			final double x = surface.pos.getX();
			final double y = surface.pos.getY() + surface.top + 0.01;
			final double z = surface.pos.getZ();
			final int color = ARGB.multiplyAlpha(surface.lava ? LAVA : WATER, light * (surface.lava ? 0.32F : 0.16F));
			Gizmos.rect(new Vec3(x, y, z), new Vec3(x + 1.0, y, z + 1.0), net.minecraft.core.Direction.UP, GizmoStyle.fill(color)).setAlwaysOnTop();
		}
		for (Ore ore : ORES) {
			final float light = lit(ore.distance);
			if (light <= 0.0F) {
				continue;
			}
			final int stroke = ARGB.multiplyAlpha(ore.color, light);
			final int fill = ARGB.multiplyAlpha(ore.color, light * 0.22F);
			Gizmos.cuboid(new AABB(ore.pos).deflate(0.03), GizmoStyle.strokeAndFill(stroke, 2.0F, fill)).setAlwaysOnTop();
		}
	}

	/** How many ore blocks the last scan found (for tests). */
	public static int oreCount() {
		return ORES.size();
	}

	/** Extra light in your own body for a moment as the pulse goes out (0 when there's none). */
	public static float bodyFlash(final int entityId) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.player.getId() != entityId) {
			return 0.0F;
		}
		final float t = seconds();
		return t < 0.5F ? 0.9F * (1.0F - t / 0.5F) : 0.0F;
	}

	/** Is this creature lit up by the scan right now? */
	public static boolean lit(final Entity entity) {
		final Float distance = CREATURES.get(entity.getId());
		return distance != null && lit(distance) > 0.0F;
	}

	/** Its outline color: amethyst for nanite mobs, red if it would hurt you, gold for players, green for the rest. */
	public static int color(final Entity entity) {
		if (!(entity instanceof Player) && com.jaymospowers.power.nanite.mob.NaniteMobs.is(entity)) {
			return com.jaymospowers.power.nanite.mob.NaniteMobs.AMETHYST;
		}
		if (entity instanceof Enemy) {
			return 0xFF4040;
		}
		if (entity instanceof Player) {
			return 0xFFD040;
		}
		return 0x50FF70;
	}
}
