package com.jaymoskingdoms.starlight.boss;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (Client) where the four tendrils that carry the Gatekeeper stand ({@link TheGatekeeper#STALK}): each stays where it was put down
 * till he's left it behind, then steps on ahead, never two next to each other at once. They stand on the ground under him, or on
 * the wall he's going up.
 */
public final class TendrilFeet {
	public static final int COUNT = 4;
	/** How long a step takes (ticks), how high it's lifted, and how far off its place a tip may stand before it steps (blocks). */
	private static final int STEP = 5;
	private static final double LIFT = 0.8, STRAY = 1.35;
	/** How far down, and how far ahead for a wall, a tip feels for something to stand on. */
	private static final double DOWN = 6.0, AHEAD = 2.6;

	private final Vec3[] from = new Vec3[COUNT], to = new Vec3[COUNT];
	private final int[] step = new int[COUNT];
	private boolean out;

	/** Where the tip is now; null while he isn't on them. */
	public Vec3 at(int i, float partialTick) {
		if (!this.out) {
			return null;
		}
		float f = Mth.clamp((this.step[i] + partialTick) / STEP, 0.0F, 1.0F);
		f = f * f * (3.0F - 2.0F * f);
		return this.from[i].lerp(this.to[i], f).add(0.0, Math.sin(f * Math.PI) * LIFT, 0.0);
	}

	/** They're drawn back into his cloak. */
	void gather() {
		this.out = false;
	}

	void tick(TheGatekeeper g) {
		for (int i = 0; i < COUNT; i++) {
			Vec3 place = place(g, i);
			if (!this.out) {
				// out of his back, the first time
				this.from[i] = g.position().add(0.0, 1.3, 0.0);
				this.to[i] = place;
				this.step[i] = 0;
				continue;
			}
			if (this.step[i] < STEP && ++this.step[i] == STEP) {
				g.level().playLocalSound(this.to[i].x, this.to[i].y, this.to[i].z, SoundEvents.SLIME_BLOCK_STEP, SoundSource.HOSTILE, 0.7F, 0.5F + g.getRandom().nextFloat() * 0.15F, false);
			}
			// (the two beside it, in the order front left, front right, back left, back right)
			boolean steady = this.step[i ^ 1] >= STEP && this.step[i ^ 2] >= STEP;
			if (this.step[i] >= STEP && steady && this.to[i].distanceTo(place) > STRAY) {
				this.from[i] = this.to[i];
				this.to[i] = place;
				this.step[i] = 0;
			}
		}
		this.out = true;
	}

	/** Where this one would stand now: a little further on the way he's going. */
	private static Vec3 place(TheGatekeeper g, int i) {
		double side = i % 2 == 0 ? 1.0 : -1.0, fore = i < 2 ? 1.0 : -1.0;
		float yaw = g.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)), left = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		Vec3 going = g.position().subtract(g.xo, g.yo, g.zo).scale(4.0);
		Vec3 body = g.position().add(0.0, 1.2, 0.0);
		// going up: on the wall before him, two high and two low
		Vec3 high = body.add(left.scale(side * 1.1)).add(0.0, fore * 1.2 + Math.max(0.0, going.y), 0.0);
		BlockHitResult wall = clip(g, high, high.add(ahead.scale(AHEAD)));
		if (going.y > 0.4 && wall.getType() != HitResult.Type.MISS) {
			return wall.getLocation();
		}
		Vec3 over = body.add(left.scale(side * 1.7)).add(ahead.scale(fore * 1.4)).add(going.x, 0.0, going.z);
		BlockHitResult reach = clip(g, body, over);
		if (reach.getType() != HitResult.Type.MISS) {
			return reach.getLocation();
		}
		BlockHitResult ground = clip(g, over, over.subtract(0.0, DOWN, 0.0));
		return ground.getType() != HitResult.Type.MISS ? ground.getLocation() : over.subtract(0.0, 3.0, 0.0);
	}

	private static BlockHitResult clip(TheGatekeeper g, Vec3 from, Vec3 to) {
		return g.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
	}
}
