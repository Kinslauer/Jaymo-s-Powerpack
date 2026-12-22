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

	private record Ore(BlockPos pos, int color, float distance) {
	}

	private static final List<Ore> ORES = new ArrayList<>();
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
		CREATURES.clear();
		final BlockPos center = BlockPos.containing(origin);
		// (where powers cost energy: how far common ores, rare ones and creatures light up, by the Scan the nanites have grown)
		final int grown = com.jaymospowers.power.nanite.form.Upgrades.level(player, com.jaymospowers.power.nanite.form.Upgrades.Track.SCAN);
		final float ores = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanOres(grown) : RANGE;
		final float rareOres = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanRareOres(grown) : RANGE;
		final float creatures = fair ? com.jaymospowers.power.nanite.form.Upgrades.scanCreatures(grown) : RANGE;
		reach = Math.max(ores, creatures);
		final int r = (int) Math.ceil(ores);
		final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					final float distance = Mth.sqrt(dx * dx + dy * dy + dz * dz);
					if (distance > ores) {
						continue;
					}
					at.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
					final BlockState state = level.getBlockState(at);
					final int color = oreColor(state);
					if (color != 0 && (distance <= rareOres || !rare(state))) {
						ORES.add(new Ore(at.immutable(), color, distance));
					}
				}
			}
		}
		ORES.sort((a, b) -> Float.compare(a.distance, b.distance));
		while (ORES.size() > MOST_ORES) {
			ORES.removeLast();
		}
		for (Entity entity : level.getEntities(player, new AABB(origin, origin).inflate(creatures), e -> e instanceof LivingEntity && e.isAlive())) {
			final float distance = (float) entity.position().distanceTo(origin);
			if (distance <= creatures) {
				CREATURES.put(entity.getId(), distance);
			}
		}
		level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(), NanoSounds.SCAN, SoundSource.PLAYERS, 0.9F, 1.0F, false);
		ring(player);
		return true;
	}

	/** When the ring reaches this far (seconds after it's sent out). */
	private static float reaches(final float distance) {
		return reaches(distance, outSpeed(reach / RANGE));
	}

	/** How fast a ring is thrown out to go this share of {@link #RANGE}. */
	private static float outSpeed(final float share) {
		return OUT_SPEED * Math.max(0.2F, share);
	}

	private static float reaches(final float distance, final float speed) {
		final float share = distance * OUT_DRAG / speed;
		return share >= 0.999F ? Float.MAX_VALUE : (float) (-Math.log(1.0F - share) / OUT_DRAG);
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
		final float t = seconds();
		if (t > HOLD + reaches(reach) + 0.5F) {
			if (!ORES.isEmpty() || !CREATURES.isEmpty()) {
				ORES.clear();
				CREATURES.clear();
			}
			return;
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
