package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Seeded things as they look in the world: a tiny glint of nanite light on them now and then (more on your own, and a
 * lot on the one you're looking at, so you can see what you'd lift), nanites sinking into a block or a pond as they
 * go in, a block's cubes sliding aside as it opens for its owner (and back as it closes), and a splash of water.
 */
public final class SeedLook {
	private SeedLook() {
	}

	/** A glint: where (in the world), when it started, how long it lasts, how bright. */
	private record Glint(double x, double y, double z, double start, float life, float strength) {
	}

	/** A little cube moving from one place to another, in the color of what it came from (or nanite light). */
	private record Bit(double x0, double y0, double z0, double x1, double y1, double z1, double start, float life, int color, float half,
		boolean light, float lift) {
	}

	private static final List<Glint> GLINTS = new ArrayList<>();
	private static final List<Bit> BITS = new ArrayList<>();
	private static final RandomSource RANDOM = RandomSource.create();
	/** How far from the camera seeded things glint (blocks). */
	private static final double GLINT_RANGE = 32.0;

	/**
	 * The game's own clock (seconds): the effects move at the game's pace, stop while it's paused, and never jump when a
	 * clock wraps around.
	 */
	public static double now() {
		final Minecraft minecraft = Minecraft.getInstance();
		final net.minecraft.client.multiplayer.ClientLevel level = minecraft.level;
		if (level == null) {
			return 0.0;
		}
		return (level.getGameTime() + (double) minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20.0;
	}

	/** Once a tick: new glints on the seeded things around you. */
	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		waterSteps(minecraft);
		if (!NanoSettings.glow) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final long[] spots = SeedClient.spots();
		if (spots.length == 0) {
			synchronized (GLINTS) {
				GLINTS.clear();
			}
			return;
		}
		final BlockPos target = SeedClient.target();
		final it.unimi.dsi.fastutil.longs.LongOpenHashSet aimed = target != null ? massAround(target, SeedClient.liftAmount()) : null;
		final double t = now();
		final int step = Math.max(1, spots.length / 1500);
		final List<Glint> fresh = new ArrayList<>();
		for (int s = RANDOM.nextInt(step); s < spots.length; s += step) {
			final long pos = spots[s];
			final int x = BlockPos.getX(pos);
			final int y = BlockPos.getY(pos);
			final int z = BlockPos.getZ(pos);
			if (Math.abs(x + 0.5 - eye.x) > GLINT_RANGE || Math.abs(y + 0.5 - eye.y) > GLINT_RANGE || Math.abs(z + 0.5 - eye.z) > GLINT_RANGE) {
				continue;
			}
			final byte flags = SeedClient.flags(pos);
			if ((flags & SeedPayloads.OPEN) != 0) {
				continue;
			}
			final boolean mine = (flags & SeedPayloads.MINE) != 0;
			final boolean water = (flags & SeedPayloads.WATER) != 0;
			final boolean lookedAt = aimed != null && aimed.contains(pos);
			final float chance = (lookedAt ? 0.16F : mine ? 0.03F : 0.012F) * step;
			if (RANDOM.nextFloat() > chance) {
				continue;
			}
			// on the outside of it: the top of water, any open side of a block
			final BlockPos at = BlockPos.of(pos);
			Direction face;
			if (water) {
				if (SeedClient.flags(at.above().asLong()) != 0 || !minecraft.level.getFluidState(at.above()).isEmpty()) {
					continue;
				}
				face = Direction.UP;
			} else {
				face = Direction.values()[RANDOM.nextInt(6)];
				if (minecraft.level.getBlockState(at.relative(face)).isSolidRender()) {
					continue;
				}
			}
			final double u = RANDOM.nextDouble() * 0.9 - 0.45;
			final double v = RANDOM.nextDouble() * 0.9 - 0.45;
			double gx = x + 0.5 + face.getStepX() * 0.51;
			double gy = y + (water ? 0.9 : 0.5 + face.getStepY() * 0.51);
			double gz = z + 0.5 + face.getStepZ() * 0.51;
			switch (face.getAxis()) {
				case X -> {
					gy += u;
					gz += v;
				}
				case Y -> {
					gx += u;
					gz += v;
				}
				case Z -> {
					gx += u;
					gy += v;
				}
			}
			fresh.add(new Glint(gx, gy, gz, t, 0.45F + RANDOM.nextFloat() * 0.4F, lookedAt ? 1.0F : mine ? 0.7F : 0.4F));
		}
		synchronized (GLINTS) {
			GLINTS.removeIf(g -> t - g.start > g.life || g.start - t > 10.0);
			if (GLINTS.size() < 2000) {
				GLINTS.addAll(fresh);
			}
		}
	}

	/**
	 * What a right-click would lift: your own seeded spots joined to this one, the first {@code most} of them in the
	 * order the world takes them (nearest first, the same way round).
	 */
	/** Per walker on seeded water: how far it had walked at its last step, when that was, and which foot. */
	private static final java.util.Map<Integer, double[]> STEPS = new java.util.HashMap<>();
	/** The water's own nanites: pale blues and white. */
	private static final int[] RIPPLE = {0xFFD9EEF7, 0xFFB6DCEF, 0xFF8FC6E6, 0xFFEFF8FC, 0xFF6FB2DD};

	/**
	 * Anyone standing on seeded water: under each step the water's nanites gather to hold the foot up, and a ripple of
	 * them runs out across the surface (now and then too while standing still).
	 */
	private static void waterSteps(final Minecraft minecraft) {
		final net.minecraft.client.multiplayer.ClientLevel level = minecraft.level;
		final double t = now();
		for (net.minecraft.world.entity.player.Player player : level.players()) {
			if (!player.onGround() || player.isSpectator() || player.isPassenger()) {
				continue;
			}
			final BlockPos below = BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ());
			final net.minecraft.world.level.material.FluidState fluid = level.getFluidState(below);
			if (fluid.isEmpty() || (SeedClient.flags(below.asLong()) & SeedPayloads.WATER) == 0) {
				continue;
			}
			final double surface = below.getY() + fluid.getHeight(level, below);
			final double[] last = STEPS.computeIfAbsent(player.getId(), id -> new double[] {player.moveDist, -10.0, 0.0});
			final float walked = (float) (player.moveDist - last[0]);
			if (walked < 0.0F || walked > 0.6F || t - last[1] > 0.8F) {
				last[0] = player.moveDist;
				last[1] = t;
				last[2] = 1.0F - last[2];
				// the foot that's down: a little to its side of the middle, a little ahead when walking
				final float yaw = player.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
				final double side = last[2] > 0.5F ? 0.12 : -0.12;
				final double ahead = walked > 0.3F ? 0.15 : 0.0;
				final double fx = player.getX() + net.minecraft.util.Mth.cos(yaw) * side - net.minecraft.util.Mth.sin(yaw) * ahead;
				final double fz = player.getZ() + net.minecraft.util.Mth.sin(yaw) * side + net.minecraft.util.Mth.cos(yaw) * ahead;
				ripple(fx, surface, fz, walked > 0.3F ? 1.0F : 0.5F);
			}
		}
		if (STEPS.size() > 64) {
			STEPS.clear();
		}
	}

	/** Under a foot on seeded water: a little disc of its nanites holding it up, and a ring of them running out. */
	private static void ripple(final double x, final double surface, final double z, final float strength) {
		final int ring = Math.round(14 + 12 * strength);
		for (int k = 0; k < ring; k++) {
			final double angle = (k + RANDOM.nextFloat() * 0.6) / ring * Math.PI * 2.0;
			final float speed = (0.55F + 0.35F * RANDOM.nextFloat()) * (0.6F + 0.4F * strength);
			com.jaymospowers.client.power.nanite.look.Dust.nanite(x + Math.cos(angle) * 0.1, surface + 0.02, z + Math.sin(angle) * 0.1,
				(float) Math.cos(angle) * speed, 0.0F, (float) Math.sin(angle) * speed, 0.55F + 0.3F * RANDOM.nextFloat(),
				RIPPLE[RANDOM.nextInt(RIPPLE.length)], 0.5F / 16.0F * (0.35F + 0.3F * RANDOM.nextFloat()), 0.0F, 1.8F, surface, -1, 0.0F);
		}
		for (int k = 0; k < 10; k++) {
			com.jaymospowers.client.power.nanite.look.Dust.nanite(x + (RANDOM.nextFloat() - 0.5) * 0.22, surface + 0.02, z + (RANDOM.nextFloat() - 0.5) * 0.22,
				0.0F, 0.0F, 0.0F, 0.35F + 0.2F * RANDOM.nextFloat(), RIPPLE[RANDOM.nextInt(RIPPLE.length)],
				0.5F / 16.0F * (0.45F + 0.3F * RANDOM.nextFloat()), 0.0F, 0.0F, surface, -1, 0.0F);
		}
	}

	private static it.unimi.dsi.fastutil.longs.LongOpenHashSet massAround(final BlockPos from, final int most) {
		final it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
		final it.unimi.dsi.fastutil.longs.LongOpenHashSet taken = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
		final java.util.ArrayDeque<BlockPos> next = new java.util.ArrayDeque<>();
		final boolean water = (SeedClient.flags(from.asLong()) & SeedPayloads.WATER) != 0;
		next.add(from);
		seen.add(from.asLong());
		while (!next.isEmpty() && taken.size() < most) {
			final BlockPos at = next.poll();
			taken.add(at.asLong());
			for (Direction dir : Direction.values()) {
				final BlockPos to = at.relative(dir);
				if (seen.add(to.asLong()) && SeedClient.isMine(to, water)) {
					next.add(to);
				}
			}
		}
		return taken;
	}

	/** Something the world says happened at a seeded spot. */
	public static void effect(final int kind, final BlockPos pos, final int stateId) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		final BlockState state = Block.stateById(stateId);
		final double t = now();
		final List<Bit> bits = new ArrayList<>();
		final double cx = pos.getX() + 0.5;
		final double cy = pos.getY() + 0.5;
		final double cz = pos.getZ() + 0.5;
		switch (kind) {
			case SeedPayloads.Effect.SEEDED -> {
				// nanites streaming in from all round and sinking in
				for (int i = 0; i < 26; i++) {
					final Vec3 from = Vec3.atCenterOf(pos).add(new Vec3(RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.2, RANDOM.nextDouble() - 0.5)
						.normalize().scale(0.9 + RANDOM.nextDouble() * 0.5));
					bits.add(new Bit(from.x, from.y, from.z, cx + (RANDOM.nextDouble() - 0.5) * 0.6, cy + (RANDOM.nextDouble() - 0.5) * 0.6,
						cz + (RANDOM.nextDouble() - 0.5) * 0.6, t + RANDOM.nextFloat() * 0.15F, 0.35F + RANDOM.nextFloat() * 0.2F, 0, 0.035F, true, 0.0F));
				}
			}
			case SeedPayloads.Effect.OPENED -> WallParting.opened(pos, state);
			case SeedPayloads.Effect.CLOSED -> WallParting.closed(pos);
			case SeedPayloads.Effect.CURTAIN_OPEN -> HatchCurtain.part(pos, state, true);
			case SeedPayloads.Effect.CURTAIN_SHUT -> HatchCurtain.part(pos, state, false);
			case SeedPayloads.Effect.ECHO_POUR -> com.jaymospowers.client.power.nanite.look.EchoPour.start(stateId);
			case SeedPayloads.Effect.SPLASH -> {
				final int water = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(minecraft.level, pos) | 0xC8000000;
				for (int i = 0; i < 40; i++) {
					final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
					final double out = 1.0 + RANDOM.nextDouble() * 2.2;
					bits.add(new Bit(cx, cy, cz, cx + Math.cos(angle) * out, cy - 0.4, cz + Math.sin(angle) * out, t, 0.5F + RANDOM.nextFloat() * 0.3F,
						water, 0.06F + RANDOM.nextFloat() * 0.04F, false, 0.8F + RANDOM.nextFloat() * 1.2F));
				}
			}
			case SeedPayloads.Effect.POURED -> {
				// water dropping into the spot
				final int water = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(minecraft.level, pos) | 0xC8000000;
				for (int i = 0; i < 8; i++) {
					final double ox = pos.getX() + 0.15 + RANDOM.nextDouble() * 0.7;
					final double oz = pos.getZ() + 0.15 + RANDOM.nextDouble() * 0.7;
					bits.add(new Bit(ox, pos.getY() + 1.2 + RANDOM.nextDouble() * 0.5, oz, ox, pos.getY() + 0.35, oz, t + RANDOM.nextFloat() * 0.12F,
						0.22F + RANDOM.nextFloat() * 0.12F, water, 0.05F + RANDOM.nextFloat() * 0.03F, false, 0.0F));
				}
			}
			case SeedPayloads.Effect.PULLED -> {
				// a Nanite Magnet pulling them out: they stream out of the block (or the water) into the magnet in that hand
				final Vec3 hand = magnetHand(minecraft, stateId);
				if (hand != null) {
					final boolean water = minecraft.level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
					final int[] dark = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF1A1E23};
					for (int i = 0; i < 48; i++) {
						// from all over the block's faces (the water's top), a little apart in time, arcing a little; a third of them lit
						final double fx = pos.getX() + RANDOM.nextDouble();
						final double fy = water ? pos.getY() + 0.85 + RANDOM.nextDouble() * 0.1 : pos.getY() + RANDOM.nextDouble();
						final double fz = pos.getZ() + RANDOM.nextDouble();
						final boolean lit = i % 3 == 0;
						bits.add(new Bit(fx, fy, fz, hand.x + (RANDOM.nextDouble() - 0.5) * 0.08, hand.y + (RANDOM.nextDouble() - 0.5) * 0.08,
							hand.z + (RANDOM.nextDouble() - 0.5) * 0.08, t + RANDOM.nextFloat() * 0.3F, 0.32F + RANDOM.nextFloat() * 0.25F,
							lit ? 0 : dark[RANDOM.nextInt(dark.length)], lit ? 0.035F : 0.045F + RANDOM.nextFloat() * 0.015F, lit,
							0.12F + RANDOM.nextFloat() * 0.25F));
					}
				}
			}
			case SeedPayloads.Effect.FOAMED -> {
				// a can of Nanite Foam bursting: a puff of pale foam and nanites flung out to where the foam sets
				final int[] foam = {0xFFE4ECEF, 0xFFCFDAE0, 0xFFB7C6CE, 0xFF9FB1BB};
				for (int i = 0; i < 44; i++) {
					final Vec3 out = new Vec3(RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5).normalize()
						.scale(1.0 + RANDOM.nextDouble() * 0.9);
					final boolean lit = i % 4 == 0;
					bits.add(new Bit(cx, cy, cz, cx + out.x, cy + out.y, cz + out.z, t + RANDOM.nextFloat() * 0.06F, 0.22F + RANDOM.nextFloat() * 0.15F,
						lit ? 0 : foam[RANDOM.nextInt(foam.length)], lit ? 0.03F : 0.05F + RANDOM.nextFloat() * 0.04F, lit, 0.1F + RANDOM.nextFloat() * 0.2F));
				}
			}
			case SeedPayloads.Effect.HEALED -> {
				// Medical Nanites at work: motes, red and nanite-bright, gathering from all round into the chest
				if (minecraft.level.getEntity(stateId) instanceof net.minecraft.world.entity.LivingEntity body) {
					final int[] red = {0xFFE0465A, 0xFFB52F42, 0xFFF07A86};
					final Vec3 chest = body.position().add(0.0, body.getBbHeight() * 0.62, 0.0);
					final boolean mine = body == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
					for (int i = 0; i < 34; i++) {
						final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
						final double out = (mine ? 0.7 : 0.75) + RANDOM.nextDouble() * 0.45;
						final double up = body.getBbHeight() * (0.1 + RANDOM.nextDouble() * 0.85);
						final Vec3 from = body.position().add(Math.cos(angle) * out, up, Math.sin(angle) * out);
						final boolean lit = i % 3 == 0;
						bits.add(new Bit(from.x, from.y, from.z, chest.x + (RANDOM.nextDouble() - 0.5) * 0.2, chest.y + (RANDOM.nextDouble() - 0.5) * 0.3,
							chest.z + (RANDOM.nextDouble() - 0.5) * 0.2, t + RANDOM.nextFloat() * 0.35F, 0.4F + RANDOM.nextFloat() * 0.25F,
							lit ? 0 : red[RANDOM.nextInt(red.length)], lit ? 0.03F : 0.035F + RANDOM.nextFloat() * 0.015F, lit, 0.1F + RANDOM.nextFloat() * 0.2F));
					}
				}
			}
			case SeedPayloads.Effect.DIG_LOADED -> {
				// Seed Nanites poured from the hand into the digger
				if (minecraft.level.getEntity(stateId) instanceof net.minecraft.world.entity.player.Player player) {
					final Vec3 from = hand(minecraft, player, true);
					for (int i = 0; i < 22; i++) {
						final boolean lit = i % 3 == 0;
						bits.add(new Bit(from.x + (RANDOM.nextDouble() - 0.5) * 0.1, from.y + (RANDOM.nextDouble() - 0.5) * 0.1,
							from.z + (RANDOM.nextDouble() - 0.5) * 0.1, cx + (RANDOM.nextDouble() - 0.5) * 0.7, cy + (RANDOM.nextDouble() - 0.5) * 0.7,
							cz + (RANDOM.nextDouble() - 0.5) * 0.7, t + RANDOM.nextFloat() * 0.25F, 0.3F + RANDOM.nextFloat() * 0.2F,
							lit ? 0 : DARK_NANITES[RANDOM.nextInt(DARK_NANITES.length)], lit ? 0.03F : 0.035F + RANDOM.nextFloat() * 0.015F, lit,
							0.15F + RANDOM.nextFloat() * 0.2F));
					}
				}
			}
			case SeedPayloads.Effect.DIG_STARTED -> {
				// a burst of nanites out of the digger's face, into what's ahead
				final Direction facing = Direction.from3DDataValue(stateId);
				final Vec3 face = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(facing.getUnitVec3i()).scale(0.5));
				for (int i = 0; i < 40; i++) {
					final Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i()).scale(0.6 + RANDOM.nextDouble() * 1.6)
						.add((RANDOM.nextDouble() - 0.5) * 2.6, (RANDOM.nextDouble() - 0.5) * 2.6, (RANDOM.nextDouble() - 0.5) * 2.6);
					final boolean lit = i % 2 == 0;
					bits.add(new Bit(face.x, face.y, face.z, face.x + out.x, face.y + out.y, face.z + out.z, t + RANDOM.nextFloat() * 0.2F,
						0.3F + RANDOM.nextFloat() * 0.25F, lit ? 0 : DARK_NANITES[RANDOM.nextInt(DARK_NANITES.length)],
						lit ? 0.032F : 0.04F + RANDOM.nextFloat() * 0.02F, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.DIG_INFECTED -> {
				// nanites racing over the block as it turns into them
				for (int i = 0; i < 18; i++) {
					final Vec3 a = onSurface(pos);
					final Vec3 b = onSurface(pos);
					final boolean lit = i % 2 == 0;
					bits.add(new Bit(a.x, a.y, a.z, b.x, b.y, b.z, t + RANDOM.nextFloat() * 0.3F, 0.25F + RANDOM.nextFloat() * 0.25F,
						lit ? 0 : DARK_NANITES[RANDOM.nextInt(DARK_NANITES.length)], lit ? 0.03F : 0.04F, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.DIG_DISSOLVED -> {
				// the nanites (and a little of what the block was) drift up and away into the air
				final int own = 0xFF000000 | state.getMapColor(minecraft.level, pos).col;
				for (int i = 0; i < 24; i++) {
					final double fx = pos.getX() + RANDOM.nextDouble();
					final double fy = pos.getY() + RANDOM.nextDouble();
					final double fz = pos.getZ() + RANDOM.nextDouble();
					final int roll = RANDOM.nextInt(20);
					final boolean lit = roll < 5;
					final int color = lit ? 0 : roll < 9 && !state.isAir() ? own : DARK_NANITES[RANDOM.nextInt(DARK_NANITES.length)];
					bits.add(new Bit(fx, fy, fz, fx + (RANDOM.nextDouble() - 0.5) * 0.7, fy + 0.5 + RANDOM.nextDouble() * 0.9,
						fz + (RANDOM.nextDouble() - 0.5) * 0.7, t + RANDOM.nextFloat() * 0.2F, 0.5F + RANDOM.nextFloat() * 0.45F, color,
						lit ? 0.028F : 0.035F + RANDOM.nextFloat() * 0.02F, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.TRACKED -> {
				// a tracker's nanites spreading over whatever it hit, and sinking in
				if (minecraft.level.getEntity(stateId) instanceof net.minecraft.world.entity.Entity body) {
					final net.minecraft.world.phys.AABB box = body.getBoundingBox();
					final Vec3 middle = box.getCenter();
					for (int i = 0; i < 26; i++) {
						final Vec3 to = new Vec3(box.minX + RANDOM.nextDouble() * box.getXsize(), box.minY + RANDOM.nextDouble() * box.getYsize(),
							box.minZ + RANDOM.nextDouble() * box.getZsize());
						bits.add(new Bit(middle.x, middle.y, middle.z, to.x, to.y, to.z, t + RANDOM.nextFloat() * 0.15F, 0.35F + RANDOM.nextFloat() * 0.3F,
							0, 0.026F + RANDOM.nextFloat() * 0.01F, true, 0.0F));
					}
				}
			}
			case SeedPayloads.Effect.PAINTED -> {
				// the new color running over the block, a few nanites lit among it
				final int color = 0xFF000000 | (stateId & 0xFFFFFF);
				for (int i = 0; i < 14; i++) {
					final Vec3 a = onSurface(pos);
					final Vec3 b = onSurface(pos);
					final boolean lit = i % 4 == 0;
					bits.add(new Bit(a.x, a.y, a.z, b.x, b.y, b.z, t + RANDOM.nextFloat() * 0.15F, 0.22F + RANDOM.nextFloat() * 0.2F,
						lit ? 0 : color, lit ? 0.025F : 0.032F + RANDOM.nextFloat() * 0.012F, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.HUB_SET -> {
				// some of the player's nanites streaming out of them into the block (they aren't really lost)
				if (minecraft.level.getEntity(stateId) instanceof net.minecraft.world.entity.player.Player player) {
					final net.minecraft.world.phys.AABB box = player.getBoundingBox();
					for (int i = 0; i < 36; i++) {
						final double fx = box.minX + RANDOM.nextDouble() * box.getXsize();
						final double fy = box.minY + RANDOM.nextDouble() * box.getYsize();
						final double fz = box.minZ + RANDOM.nextDouble() * box.getZsize();
						final boolean lit = i % 3 == 0;
						bits.add(new Bit(fx, fy, fz, cx + (RANDOM.nextDouble() - 0.5) * 0.6, cy + (RANDOM.nextDouble() - 0.5) * 0.6,
							cz + (RANDOM.nextDouble() - 0.5) * 0.6, t + RANDOM.nextFloat() * 0.5F, 0.45F + RANDOM.nextFloat() * 0.3F,
							lit ? 0 : RECALL[RANDOM.nextInt(RECALL.length)], lit ? 0.03F : 0.035F + RANDOM.nextFloat() * 0.015F, lit,
							0.2F + RANDOM.nextFloat() * 0.4F));
					}
				}
			}
			case SeedPayloads.Effect.RECALL_OUT, SeedPayloads.Effect.RECALL_IN -> {
				// coming apart into nanites that drift up and away, or gathering out of the air and coming together
				final boolean out = kind == SeedPayloads.Effect.RECALL_OUT;
				final double tall = Math.max(0.5, stateId / 100.0);
				for (int i = 0; i < 60; i++) {
					final double bx = pos.getX() + 0.5 + (RANDOM.nextDouble() - 0.5) * 0.6;
					final double by = pos.getY() + RANDOM.nextDouble() * tall;
					final double bz = pos.getZ() + 0.5 + (RANDOM.nextDouble() - 0.5) * 0.6;
					final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
					final double far = 0.8 + RANDOM.nextDouble() * 1.2;
					final double ax = bx + Math.cos(angle) * far;
					final double ay = by + (out ? 0.4 + RANDOM.nextDouble() * 1.0 : (RANDOM.nextDouble() - 0.3) * 1.2);
					final double az = bz + Math.sin(angle) * far;
					final boolean lit = i % 3 == 0;
					final int color = lit ? 0 : RECALL[RANDOM.nextInt(RECALL.length)];
					final float delay = RANDOM.nextFloat() * 0.25F;
					final float life = 0.45F + RANDOM.nextFloat() * 0.35F;
					final float half = lit ? 0.03F : 0.035F + RANDOM.nextFloat() * 0.02F;
					bits.add(out ? new Bit(bx, by, bz, ax, ay, az, t + delay, life, color, half, lit, 0.0F)
						: new Bit(ax, ay, az, bx, by, bz, t + delay, life, color, half, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.NANITEBALL_HIT -> {
				// a Naniteball bursting: a splat of grey nanites (a few lit) flung out from where it hit (slower in water)
				final Vec3 at = within(pos, stateId);
				final boolean wet = (stateId >> 12 & 1) == 1;
				for (int i = 0; i < 26; i++) {
					final Vec3 out = new Vec3(RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5).normalize()
						.scale((0.3 + RANDOM.nextDouble() * 0.55) * (wet ? 0.7 : 1.0));
					final boolean lit = i % 4 == 0;
					bits.add(new Bit(at.x, at.y, at.z, at.x + out.x, at.y + out.y, at.z + out.z, t + RANDOM.nextFloat() * 0.05F,
						(wet ? 0.45F : 0.28F) + RANDOM.nextFloat() * 0.2F, lit ? 0 : GOO[RANDOM.nextInt(GOO.length)],
						lit ? 0.026F : 0.03F + RANDOM.nextFloat() * 0.016F, lit, wet ? 0.0F : 0.12F + RANDOM.nextFloat() * 0.2F));
				}
			}
			case SeedPayloads.Effect.NANITEBALL_COATED -> com.jaymospowers.client.power.nanite.gadget.NaniteCoatLook.coated(stateId);
			case SeedPayloads.Effect.NANITEBALL_EATING -> {
				// nanites crawling over the block, more of them the further they've got
				final int count = 5 + Math.min(100, Math.max(0, stateId)) / 9;
				for (int i = 0; i < count; i++) {
					final Vec3 a = onSurface(pos);
					final Vec3 b = a.add((RANDOM.nextDouble() - 0.5) * 0.5, (RANDOM.nextDouble() - 0.5) * 0.5, (RANDOM.nextDouble() - 0.5) * 0.5);
					final boolean lit = i % 5 == 0;
					bits.add(new Bit(a.x, a.y, a.z, b.x, b.y, b.z, t + RANDOM.nextFloat() * 0.25F, 0.35F + RANDOM.nextFloat() * 0.25F,
						lit ? 0 : GOO[RANDOM.nextInt(GOO.length)], lit ? 0.024F : 0.03F + RANDOM.nextFloat() * 0.012F, lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.NANITEBALL_SPREAD -> {
				// the water carrying the nanites out from where it hit, as far as they reach
				final Vec3 at = within(pos, stateId & 0xFFF);
				final double far = (stateId >> 12) / 10.0;
				for (int i = 0; i < 70; i++) {
					final Vec3 out = new Vec3(RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.5).normalize()
						.scale(far * (0.35 + RANDOM.nextDouble() * 0.65));
					final boolean lit = i % 3 == 0;
					bits.add(new Bit(at.x, at.y, at.z, at.x + out.x, at.y + out.y, at.z + out.z, t + RANDOM.nextFloat() * 0.12F,
						0.6F + RANDOM.nextFloat() * 0.35F, lit ? 0 : GOO[RANDOM.nextInt(GOO.length)], lit ? 0.028F : 0.03F + RANDOM.nextFloat() * 0.015F,
						lit, 0.0F));
				}
			}
			case SeedPayloads.Effect.NANITEBALL_BURN -> com.jaymospowers.client.power.nanite.gadget.NaniteCoatLook.burning(stateId);
			case SeedPayloads.Effect.NANITE_DIG -> {
				// a nanite zombie digging in or out: its nanites swirling round it where it meets the ground, a few rising
				if (minecraft.level.getEntity(stateId) instanceof net.minecraft.world.entity.Entity body) {
					final double gx = body.getX();
					final double gz = body.getZ();
					final double gy = pos.getY() + 0.05;
					final double round = body.getBbWidth() * 0.8 + 0.25;
					for (int i = 0; i < 18; i++) {
						final double from = RANDOM.nextDouble() * Math.PI * 2.0;
						final double to = from + 0.8 + RANDOM.nextDouble();
						final boolean lit = i % 4 == 0;
						bits.add(new Bit(gx + Math.cos(from) * round, gy + RANDOM.nextDouble() * 0.25, gz + Math.sin(from) * round,
							gx + Math.cos(to) * round * 0.55, gy + 0.1 + RANDOM.nextDouble() * (lit ? 0.9 : 0.4), gz + Math.sin(to) * round * 0.55,
							t + RANDOM.nextFloat() * 0.2F, 0.4F + RANDOM.nextFloat() * 0.25F, lit ? 0 : GOO[RANDOM.nextInt(GOO.length)],
							lit ? 0.026F : 0.032F + RANDOM.nextFloat() * 0.014F, lit, 0.1F));
					}
				}
			}
			case SeedPayloads.Effect.NANITEBALL_FIZZ -> {
				// burnt up in lava: the coat goes to embers at once, and a puff of embers drifts up and goes out
				com.jaymospowers.client.power.nanite.gadget.NaniteCoatLook.burnt(stateId);
				final net.minecraft.world.entity.Entity body = stateId >= 0 ? minecraft.level.getEntity(stateId) : null;
				final net.minecraft.world.phys.AABB box = body != null ? body.getBoundingBox() : new net.minecraft.world.phys.AABB(pos).deflate(0.3);
				for (int i = 0; i < 22; i++) {
					final double fx = box.minX + RANDOM.nextDouble() * box.getXsize();
					final double fy = box.minY + RANDOM.nextDouble() * box.getYsize();
					final double fz = box.minZ + RANDOM.nextDouble() * box.getZsize();
					bits.add(new Bit(fx, fy, fz, fx + (RANDOM.nextDouble() - 0.5) * 0.4, fy + 0.5 + RANDOM.nextDouble() * 0.6,
						fz + (RANDOM.nextDouble() - 0.5) * 0.4, t + RANDOM.nextFloat() * 0.1F, 0.35F + RANDOM.nextFloat() * 0.25F,
						EMBERS[RANDOM.nextInt(EMBERS.length)], 0.024F + RANDOM.nextFloat() * 0.012F, false, 0.0F));
				}
			}
			default -> {
			}
		}
		synchronized (BITS) {
			if (BITS.size() < 3000) {
				BITS.addAll(bits);
			}
		}
	}

	/** A Naniteball's grey nanites (the not-lit ones). */
	public static final int[] GOO = {0xFF2A2F35, 0xFF3A4048, 0xFF4E565F, 0xFF646D77, 0xFF8C96A0};
	/** Nanites burning: ember colors. */
	private static final int[] EMBERS = {0xFFFF8A2A, 0xFFFFB347, 0xFFE0521C, 0xFF4E565F};

	/** A spot inside the block: its sixteenths across, up and along in the low 12 bits (see NaniteEating.within). */
	private static Vec3 within(final BlockPos pos, final int packed) {
		return new Vec3(pos.getX() + ((packed >> 8 & 15) + 0.5) / 16.0, pos.getY() + ((packed >> 4 & 15) + 0.5) / 16.0,
			pos.getZ() + ((packed & 15) + 0.5) / 16.0);
	}

	/** The recall vials' nanites: violet and silver. */
	private static final int[] RECALL = {0xFFB25CE2, 0xFF7436A8, 0xFFD6A0FA, 0xFFA9B2BA, 0xFF363D46};

	/** A few glints of nanite light on a block (a recall hub, say). */
	public static void glints(final BlockPos pos, final int count, final float strength) {
		final double t = now();
		synchronized (GLINTS) {
			if (GLINTS.size() > 600) {
				return;
			}
			for (int i = 0; i < count; i++) {
				final Vec3 at = onSurface(pos);
				GLINTS.add(new Glint(at.x, at.y, at.z, t + RANDOM.nextFloat() * 0.3F, 0.5F + RANDOM.nextFloat() * 0.5F, strength));
			}
		}
	}

	/** Silver and dark nanites (the not-lit ones). */
	private static final int[] DARK_NANITES = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF8C96A0, 0xFFA9B2BA};

	/** A point on one of a block's six faces, anywhere on it. */
	private static Vec3 onSurface(final BlockPos pos) {
		final int side = RANDOM.nextInt(6);
		final double a = RANDOM.nextDouble();
		final double b = RANDOM.nextDouble();
		final double out = (side & 1) == 0 ? -0.01 : 1.01;
		return switch (side >> 1) {
			case 0 -> new Vec3(pos.getX() + out, pos.getY() + a, pos.getZ() + b);
			case 1 -> new Vec3(pos.getX() + a, pos.getY() + out, pos.getZ() + b);
			default -> new Vec3(pos.getX() + a, pos.getY() + b, pos.getZ() + out);
		};
	}

	/**
	 * Nanite bits streaming from one place to another (a share of them lit, the rest in these colors), each starting a
	 * little apart in time.
	 */
	public static void stream(final Vec3 from, final Vec3 to, final int count, final int[] colors, final float litShare, final double spread,
		final float delay, final float life, final float half) {
		final double t = now();
		final List<Bit> bits = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			final boolean lit = RANDOM.nextFloat() < litShare;
			bits.add(new Bit(from.x + (RANDOM.nextDouble() - 0.5) * spread, from.y + (RANDOM.nextDouble() - 0.5) * spread,
				from.z + (RANDOM.nextDouble() - 0.5) * spread, to.x + (RANDOM.nextDouble() - 0.5) * spread * 0.5,
				to.y + (RANDOM.nextDouble() - 0.5) * spread * 0.5, to.z + (RANDOM.nextDouble() - 0.5) * spread * 0.5, t + RANDOM.nextFloat() * delay,
				life * (0.8F + RANDOM.nextFloat() * 0.4F), lit ? 0 : colors[RANDOM.nextInt(colors.length)], lit ? half * 0.8F : half * (0.8F + RANDOM.nextFloat() * 0.4F),
				lit, 0.0F));
		}
		synchronized (BITS) {
			if (BITS.size() < 3000) {
				BITS.addAll(bits);
			}
		}
	}

	/** Where the hand holding the magnet is (the player with this entity id), or null if they aren't here. */
	private static net.minecraft.world.phys.@org.jspecify.annotations.Nullable Vec3 magnetHand(final Minecraft minecraft, final int playerId) {
		if (!(minecraft.level.getEntity(playerId) instanceof net.minecraft.world.entity.player.Player player)) {
			return null;
		}
		return hand(minecraft, player, player.getMainHandItem().is(com.jaymospowers.power.nanite.item.NanoItems.NANITE_MAGNET));
	}

	/**
	 * Where this player's main hand (or other hand) is, about: in your own first-person view, at that bottom corner of
	 * the screen; otherwise at the body's side, held a little forward.
	 */
	public static Vec3 hand(final Minecraft minecraft, final net.minecraft.world.entity.player.Player player, final boolean mainHand) {
		final boolean right = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) == mainHand;
		if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			// the magnet at the bottom corner of your screen
			final net.minecraft.client.Camera camera = minecraft.gameRenderer.mainCamera();
			final org.joml.Vector3fc ahead = camera.forwardVector();
			final org.joml.Vector3fc up = camera.upVector();
			final org.joml.Vector3fc left = camera.leftVector();
			final double side = right ? -0.38 : 0.38;
			return camera.position().add(ahead.x() * 0.6 - up.x() * 0.3 + left.x() * side, ahead.y() * 0.6 - up.y() * 0.3 + left.y() * side,
				ahead.z() * 0.6 - up.z() * 0.3 + left.z() * side);
		}
		final double yaw = Math.toRadians(player.yBodyRot);
		final double side = right ? 0.36 : -0.36;
		final double scale = player.getScale();
		// (the body's right side is (-cos, -sin) of its turn; the hand held a little forward)
		return player.position().add((-Math.cos(yaw) * side - Math.sin(yaw) * 0.25) * scale, 0.75 * scale,
			(-Math.sin(yaw) * side + Math.cos(yaw) * 0.25) * scale);
	}

	/** A drop of nanite water landing: a couple of tiny droplets bounce up out of it. */
	static void splash(final double x, final double y, final double z, final int color) {
		final double t = now();
		final List<Bit> bits = new ArrayList<>(2);
		for (int i = 0; i < 2; i++) {
			if (RANDOM.nextFloat() < 0.6F) {
				continue;
			}
			final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
			final double out = 0.08 + RANDOM.nextDouble() * 0.18;
			bits.add(new Bit(x, y, z, x + Math.cos(angle) * out, y, z + Math.sin(angle) * out, t, 0.25F + RANDOM.nextFloat() * 0.15F,
				color, 0.022F, false, 0.12F + RANDOM.nextFloat() * 0.15F));
		}
		if (!bits.isEmpty()) {
			synchronized (BITS) {
				if (BITS.size() < 3000) {
					BITS.addAll(bits);
				}
			}
		}
	}

	/** Draws the glints and moving bits (in the world, with everything else). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		WallParting.draw(context);
		HatchCurtain.draw(context);
		final List<Glint> glints;
		synchronized (GLINTS) {
			glints = GLINTS.isEmpty() ? List.of() : new ArrayList<>(GLINTS);
		}
		final List<Bit> bits;
		final double t = now();
		synchronized (BITS) {
			BITS.removeIf(b -> t - b.start > b.life || b.start - t > 10.0);
			bits = BITS.isEmpty() ? List.of() : new ArrayList<>(BITS);
		}
		if (glints.isEmpty() && bits.isEmpty()) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f at = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Glint glint : glints) {
				final float k = (float) ((t - glint.start) / glint.life);
				if (k < 0.0F || k > 1.0F) {
					continue;
				}
				final float bright = Mth.sin(k * Mth.PI) * glint.strength;
				final float half = 0.022F + 0.02F * bright;
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition((float) (glint.x - eye.x), (float) (glint.y - eye.y), (float) (glint.z - eye.z), at);
				Glow.box(buffer, at.x, at.y, at.z, axes, Glow.color(0.8F * bright, 0.45F));
			}
			for (Bit bit : bits) {
				if (!bit.light) {
					continue;
				}
				final float k = Mth.clamp((float) ((t - bit.start) / bit.life), 0.0F, 1.0F);
				if (t < bit.start) {
					continue;
				}
				final float e = k * k * (3.0F - 2.0F * k);
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? bit.half : 0.0F, j == 1 ? bit.half : 0.0F, j == 2 ? bit.half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition((float) (Mth.lerp(e, bit.x0, bit.x1) - eye.x), (float) (Mth.lerp(e, bit.y0, bit.y1) - eye.y),
					(float) (Mth.lerp(e, bit.z0, bit.z1) - eye.z), at);
				Glow.box(buffer, at.x, at.y, at.z, axes, Glow.color(0.9F * (1.0F - k * k), 0.6F));
			}
		});
		boolean anySolid = false;
		for (Bit bit : bits) {
			anySolid |= !bit.light;
		}
		if (!anySolid) {
			return;
		}
		final int light = 15728880;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = new CubeBatch(pose);
			for (Bit bit : bits) {
				if (bit.light || t < bit.start) {
					continue;
				}
				final float k = Mth.clamp((float) ((t - bit.start) / bit.life), 0.0F, 1.0F);
				final float e = k * k * (3.0F - 2.0F * k);
				// (a splash arcs up and falls; the rest slide straight)
				final double up = bit.lift * Math.sin(k * Math.PI);
				final float half = bit.half * (1.0F - 0.5F * k);
				final int alpha = Math.round(((bit.color >>> 24) & 0xFF) * (1.0F - 0.6F * k));
				batch.cube(buffer, (float) (Mth.lerp(e, bit.x0, bit.x1) - eye.x), (float) (Mth.lerp(e, bit.y0, bit.y1) + up - eye.y),
					(float) (Mth.lerp(e, bit.z0, bit.z1) - eye.z), half, (bit.color & 0xFFFFFF) | (alpha << 24), light, OverlayTexture.NO_OVERLAY, false);
			}
		});
	}

	/** Gone with the world. */
	public static void clear() {
		WallParting.clear();
		HatchCurtain.clear();
		com.jaymospowers.client.power.nanite.look.EchoPour.clear();
		synchronized (GLINTS) {
			GLINTS.clear();
		}
		synchronized (BITS) {
			BITS.clear();
		}
	}
}
