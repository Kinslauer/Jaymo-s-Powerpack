package com.jaymospowers.client.limbs;

import com.jaymospowers.core.limbs.LimbLift;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-16): "tendril, octo arm and swarm users need fitting ragdoll recovery and idle animations". What the
 * limbs of a tendril, Octo arm or nanite leg user ({@link LimbLift}) are doing this frame, shared by the three powers'
 * drawing ({@code WebTendrilLayer}, {@code RigOctoClient}, {@code BackLegsLook}); each poses its own limbs from it.
 * Andy's picks (2026-12-17):
 * <ul>
 * <li>getting up (Kitchen's get-up, {@code HoistPose}, or the downed rise held): the limbs reach out, plant round the body
 * and hoist it up; with a ground option the guard has them crossed in front, the kicks push off the ground;</li>
 * <li>tumbling limp: wrapped round the body like a shield until it stops;</li>
 * <li>falling more than a few blocks: they reach down for the ground first and land you in a crouched perch;</li>
 * <li>sneaking or crouched still: the perch (limbs arched high, tips planted wide);</li>
 * <li>standing still a second: the idle (the symbiote's spread pose that lingers half a second as you move off, breathing
 * sway, a fidget every 4 to 8 seconds), reared up and coiled when a foe is near or a weapon is raised;</li>
 * <li>quiet sounds only close by, and idles kept out of your own first-person view.</li>
 * </ul>
 * Client only; everything is worked out once a frame per body and kept by the body (pruned with it, and on leaving).
 */
public final class LimbPose {
	/** The player renderer's own scale. */
	public static final float PLAYER_SCALE = 0.9375F;
	/** A body settles into its idle this long after it stops (ticks), and fidgets every so often between these (ticks). */
	static final int SETTLE = 20, FIDGET_MIN = 80, FIDGET_MAX = 160;
	/** A fidget lasts this long (ticks). */
	public static final float FIDGET_TICKS = 30.0F;
	/** The symbiote's spread pose lingers this long as you move off (ticks). */
	static final float LINGER = 10.0F;
	/** A fall this long (blocks) has the limbs reach down; they reach the ground from this far above it. */
	static final float FALL_FROM = 3.0F, CATCH_REACH = 3.5F;
	/** Landed from such a fall: crouched in the perch this long (ticks), easing up over this much more. */
	static final float LANDED = 10.0F, LANDED_EASE = 6.0F;
	/** Foes this near (blocks) rear the limbs up; creatures this near are kept from under the nanite legs. */
	static final double FOE_NEAR = 10.0, CREATURE_NEAR = 4.0;
	/** Sounds only this near the camera (blocks). */
	static final double HEAR = 8.0;

	/** This frame's limbs on a body's render state. */
	public static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymospowers:limb_pose");

	/**
	 * A body's limbs this frame: {@code kind} ({@link LimbLift}); getting up: how planted ({@code hoist} 0-1), how far
	 * through it ({@code share}), its ground option (0 plain), the body's move off the stood pose ({@code body}) and its
	 * inverse, the way it faces and its scale, the crouch's drop; {@code wrap} (limp), {@code fall} (reaching down) and the
	 * ground {@code below} (blocks), {@code perch}, {@code idle}, {@code linger} (the spread pose after moving off), the
	 * fidget (which, 0-1 through it, -1 none), {@code mood} (0 calm, 1 reared), the nearest foe (from the feet, blocks),
	 * the age (ticks), and whether it's your own first-person view.
	 */
	public record Frame(int kind, float hoist, float share, int option, Matrix4f body, Matrix4f inverse, float yaw, float scale, float drop,
		float wrap, float fall, float below, float perch, float idle, float linger, int fidget, float fidgetAt, float mood, @Nullable Vec3 foe,
		float time, boolean ownView, int seed) {
		/** Getting up on the limbs (planted or hoisting). */
		public boolean rising() {
			return this.hoist > 0.0F;
		}

		/** Whether anything at all moves the limbs off their usual pose. */
		public boolean active() {
			return this.hoist > 0.0F || this.wrap > 0.0F || this.fall > 0.0F || this.perch > 0.0F || this.idle > 0.0F || this.linger > 0.0F
				|| this.mood > 0.0F;
		}

		/**
		 * A point (blocks from the feet, the world's axes) in the body's model space as the player renderer draws it
		 * (pixels: +X the body's left, +Y down from the neck, +Z back), through the get-up's move.
		 */
		public Vector3f model(double dx, double dy, double dz) {
			Vector3f p = new Vector3f((float) dx, (float) (dy + this.drop), (float) dz).div(this.scale);
			// undo the renderer's turn (rotateY(180 - yaw)), then the get-up's move
			p.rotateY(-(180.0F - this.yaw) * Mth.DEG_TO_RAD);
			this.inverse.transformPosition(p);
			return new Vector3f(-p.x / PLAYER_SCALE * 16.0F, (1.501F - p.y / PLAYER_SCALE) * 16.0F, p.z / PLAYER_SCALE * 16.0F);
		}

		/** A point on the body (the stood frame, as {@link #world}) where the get-up's move has it, from the feet in the world's axes. */
		public Vec3 onBody(double sx, double sy, double sz) {
			Vector3f p = this.body.transformPosition(new Vector3f((float) sx, (float) sy, (float) sz));
			return this.world(p.x, p.y, p.z);
		}

		/** A point in the stood frame (blocks: +X right, +Y up, +Z back from the feet) turned to the world's axes. */
		public Vec3 world(double sx, double sy, double sz) {
			Vector3f p = new Vector3f((float) sx, (float) sy, (float) sz).rotateY((180.0F - this.yaw) * Mth.DEG_TO_RAD).mul(this.scale);
			return new Vec3(p.x, p.y, p.z);
		}
	}

	/** What's kept per body between frames. */
	private static final class Memory {
		float frameAt = Float.NaN;
		@Nullable Frame frame;
		long stillSince = NEVER, movedAt = Long.MIN_VALUE / 4, landedAt = Long.MIN_VALUE / 4, nextFidget, fidgetAt = Long.MIN_VALUE / 4;
		int fidget;
		float idleWhenMoved, wrap, mood, fell;
		boolean rising, falling;
		long scannedAt = Long.MIN_VALUE / 4;
		@Nullable Vec3 foe;
		AABB[] creatures = new AABB[0];
	}

	private static final long NEVER = Long.MIN_VALUE / 4;
	private static final Map<LivingEntity, Memory> MEMORY = new WeakHashMap<>();
	private static @Nullable Method hoistMethod;
	private static boolean hoistLooked;

	private LimbPose() {
	}

	public static void init() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MEMORY.clear());
	}

	/** At the end of a player's render state: this frame's limbs, and the crouch of a landing caught on them. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partial) {
		Frame frame = of(entity, partial);
		state.setData(KEY, frame);
		if (frame != null && frame.perch() > 0.5F && !frame.rising() && entity.onGround()) {
			if (state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState humanoid) {
				humanoid.isCrouching = true;
			}
		}
	}

	/** {@code entity}'s limbs this frame, or null if it has none of these limbs. Worked out once a frame. */
	public static @Nullable Frame of(LivingEntity entity, float partial) {
		int kind = LimbLift.kind(entity);
		if (kind == LimbLift.NONE) {
			MEMORY.remove(entity);
			return null;
		}
		Memory m = MEMORY.computeIfAbsent(entity, e -> new Memory());
		float at = entity.level().getGameTime() + partial;
		if (at == m.frameAt && m.frame != null && m.frame.kind() == kind) {
			return m.frame;
		}
		m.frameAt = at;
		m.frame = work(entity, kind, m, partial);
		return m.frame;
	}

	private static Frame work(LivingEntity entity, int kind, Memory m, float partial) {
		long now = entity.level().getGameTime();
		float time = now + partial;
		float scale = Math.max(0.01F, entity.getScale());
		float yaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
		Matrix4f body = new Matrix4f();
		float hoist = 0.0F, share = -1.0F;
		int option = 0;
		// ---- getting up: Kitchen's get-up, or Powers' downed rise held
		float[] h = hoist(entity, partial);
		if (h != null && h[1] != LimbLift.NONE) {
			share = h[0];
			option = (int) h[2];
			yaw = h[5];
			body.set(java.util.Arrays.copyOfRange(h, 8, 24));
			hoist = option == 0 ? smooth(share / 0.15F) * (1.0F - smooth((share - 0.8F) / 0.2F)) : 1.0F - smooth((share - 0.45F) / 0.3F);
		} else if (entity instanceof Player player && com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			Long rising = player.getAttached(com.jaymospowers.core.wounds.Downed.RISING);
			if (rising != null) {
				share = 0.0F;
				// lying on the belly as the crawl has it, the limbs reaching out to plant as the hold fills
				float held = Mth.clamp((time - rising) / com.jaymospowers.core.wounds.Downed.riseTicks(player), 0.0F, 1.0F);
				hoist = smooth(held * 3.0F);
				body.translate(0.0F, 0.13F, 0.0F).rotateX(-90.0F * Mth.DEG_TO_RAD).translate(0.0F, -0.75F, 0.0F);
			}
		}
		if (hoist > 0.0F && !m.rising) {
			sound(entity, kind, 0, 1.0F);
		}
		m.rising = hoist > 0.0F;
		// ---- tumbling limp: wrapped round like a shield
		boolean limp = com.jaymospowers.power.web.KitchenCompat.isLimp(entity) || !(entity instanceof Player) && com.jaymospowers.power.web.KitchenCompat.limpMob(entity);
		m.wrap = approach(m.wrap, limp && hoist <= 0.0F ? 1.0F : 0.0F, 0.25F);
		// ---- falling: reaching down for the ground, then landed in the perch
		float fall = 0.0F, below = 0.0F;
		boolean airborne = !entity.onGround() && !entity.isInWater() && !entity.isFallFlying() && !entity.isPassenger() && !limp
			&& !(entity instanceof Player p && p.getAbilities().flying);
		if (airborne && entity.fallDistance > FALL_FROM && entity.getY() < entity.yo) {
			below = ground(entity, partial);
			if (below >= 0.0F && below < CATCH_REACH * scale) {
				fall = 1.0F - smooth((below / scale - 0.5F) / (CATCH_REACH - 0.5F));
			}
			if (!m.falling) {
				m.falling = true;
			}
			m.fell = (float) entity.fallDistance;
		} else if (m.falling && (entity.onGround() || entity.isInWater() || limp)) {
			m.falling = false;
			if (entity.onGround() && !limp && m.fell > FALL_FROM) {
				m.landedAt = now;
				sound(entity, kind, 2, 1.0F);
			}
		}
		float landed = time - m.landedAt;
		float perch = landed < LANDED ? 1.0F : 1.0F - smooth((landed - LANDED) / LANDED_EASE);
		// ---- still: the idle; sneaking still: the perch
		double mx = entity.getX() - entity.xo, mz = entity.getZ() - entity.zo;
		double moved = mx * mx + mz * mz;
		boolean still = moved < 1.0E-4 && entity.onGround() && hoist <= 0.0F && !limp && !entity.isPassenger();
		if (still && m.stillSince == NEVER) {
			m.stillSince = now;
		} else if (!still && m.stillSince != NEVER) {
			// moving off: how settled it was, for the linger
			m.idleWhenMoved = smooth((now - m.stillSince - SETTLE) / 10.0F);
			m.movedAt = now;
			m.stillSince = NEVER;
		}
		float idle = still ? smooth((time - m.stillSince - SETTLE) / 10.0F) : 0.0F;
		if (still && entity.isCrouching()) {
			perch = Math.max(perch, smooth((time - m.stillSince) / 6.0F));
			idle = 0.0F;
		}
		float linger = still ? 0.0F : m.idleWhenMoved * (1.0F - smooth((time - m.movedAt) / LINGER));
		// ---- a fidget every few seconds while idle
		int seed = entity.getId() * 31;
		int fidget = -1;
		float fidgetAt = -1.0F;
		if (idle > 0.9F) {
			if (now >= m.nextFidget) {
				m.fidgetAt = now;
				m.fidget = Math.floorMod((int) (now * 7 + seed), 64);
				m.nextFidget = now + FIDGET_MIN + Math.floorMod((int) (now * 13 + seed), FIDGET_MAX - FIDGET_MIN);
				sound(entity, kind, 1, 0.6F);
			}
		} else if (m.nextFidget < now + FIDGET_MIN / 2) {
			m.nextFidget = now + FIDGET_MIN / 2;
		}
		if (time - m.fidgetAt < FIDGET_TICKS) {
			fidget = m.fidget;
			fidgetAt = (time - m.fidgetAt) / FIDGET_TICKS;
		}
		// ---- the mood: foes near, or a weapon raised
		if (now - m.scannedAt >= 10 || now < m.scannedAt) {
			m.scannedAt = now;
			scan(entity, m);
		}
		boolean raised = entity.isUsingItem() || entity instanceof Player p && p.getAttackStrengthScale(0.0F) < 0.6F;
		m.mood = approach(m.mood, (m.foe != null || raised) && hoist <= 0.0F && !limp ? 1.0F : 0.0F, 0.08F);
		Minecraft mc = Minecraft.getInstance();
		boolean ownView = entity == mc.player && mc.options.getCameraType().isFirstPerson();
		float drop = entity.isCrouching() && hoist <= 0.0F ? 0.125F * scale : 0.0F;
		Vec3 foe = m.foe == null ? null : m.foe.subtract(entity.getPosition(partial));
		return new Frame(kind, hoist, share, option, body, new Matrix4f(body).invert(), yaw, scale, drop, m.wrap, fall, below, perch, idle, linger,
			fidget, fidgetAt, m.mood, foe, time, ownView, seed);
	}

	/** The nearest foe (a monster, or a mob after this body) and the creatures close round it, every half second. */
	private static void scan(LivingEntity entity, Memory m) {
		Vec3 at = entity.position();
		double best = FOE_NEAR * FOE_NEAR;
		Vec3 foe = null;
		java.util.List<AABB> near = new java.util.ArrayList<>();
		for (Entity other : entity.level().getEntities(entity, entity.getBoundingBox().inflate(FOE_NEAR), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator())) {
			if (other.distanceToSqr(entity) < CREATURE_NEAR * CREATURE_NEAR) {
				near.add(other.getBoundingBox());
			}
			boolean hostile = other instanceof Enemy || other instanceof Mob mob && mob.getTarget() == entity;
			double d = other.distanceToSqr(at);
			if (hostile && d < best && !(other instanceof Player)) {
				best = d;
				foe = other.getBoundingBox().getCenter();
			}
		}
		m.foe = foe;
		m.creatures = near.toArray(new AABB[0]);
	}

	/**
	 * Whether a creature (not the body itself) stands at {@code point} (the world), as last looked (every half second):
	 * Andy's pick, a nanite leg never plants on one and lifts out of the way of one that walks under it.
	 */
	public static boolean creatureAt(LivingEntity entity, Vec3 point) {
		Memory m = MEMORY.get(entity);
		if (m == null) {
			return false;
		}
		for (AABB box : m.creatures) {
			if (box.inflate(0.15).contains(point.x, Mth.clamp(point.y, box.minY, box.maxY), point.z)) {
				return true;
			}
		}
		return false;
	}

	/** How far down the ground is from the feet (blocks), or -1 if not within the catch's reach. */
	private static float ground(LivingEntity entity, float partial) {
		Vec3 feet = entity.getPosition(partial);
		Vec3 end = feet.subtract(0.0, CATCH_REACH * entity.getScale() + 0.5, 0.0);
		BlockHitResult hit = entity.level().clip(new ClipContext(feet, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, entity));
		return hit.getType() == HitResult.Type.MISS ? -1.0F : (float) (feet.y - hit.getLocation().y);
	}

	/**
	 * The ground under a point (the world) within a block and a half up or down, or the point's own height if there's
	 * none: where a planted tip goes.
	 */
	public static Vec3 planted(LivingEntity entity, Vec3 point) {
		Vec3 top = point.add(0.0, 1.5, 0.0), bottom = point.subtract(0.0, 1.5, 0.0);
		BlockHitResult hit = entity.level().clip(new ClipContext(top, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
		return hit.getType() == HitResult.Type.MISS ? point : hit.getLocation();
	}

	/** Kitchen's {@code RisePose.hoist} (by reflection: Powers builds against an older Kitchen), or null. */
	private static float @Nullable [] hoist(Entity entity, float partial) {
		if (!hoistLooked) {
			hoistLooked = true;
			try {
				hoistMethod = Class.forName("com.jaymoskitchen.client.ragdoll.RisePose").getMethod("hoist", Entity.class, float.class);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				hoistMethod = null;
			}
		}
		if (hoistMethod == null) {
			return null;
		}
		try {
			Object out = hoistMethod.invoke(null, entity, partial);
			return out instanceof float[] f && f.length >= 24 ? f : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * A quiet sound of the limbs, only heard close by (Andy's pick: the game's own): {@code what} 0 planting for the get-up,
	 * 1 a fidget, 2 a landing caught. A wet squelch for tendrils, servo ticks and a hiss for Octo arms, a rustle for nanites.
	 */
	private static void sound(LivingEntity entity, int kind, int what, float volume) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.gameRenderer.mainCamera().position().distanceToSqr(entity.position()) > HEAR * HEAR) {
			return;
		}
		SoundEvent sound;
		float pitch;
		switch (kind) {
			case LimbLift.TENDRILS -> {
				sound = SoundEvents.SLIME_SQUISH_SMALL;
				pitch = 0.7F;
			}
			case LimbLift.OCTO -> {
				sound = what == 1 ? SoundEvents.DISPENSER_FAIL : SoundEvents.PISTON_EXTEND;
				pitch = what == 1 ? 2.0F : 1.7F;
				if (what != 1) {
					mc.level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS,
						0.08F * volume, 1.6F, false);
				}
			}
			default -> {
				sound = com.jaymospowers.power.nanite.NanoSounds.SHIFT;
				pitch = 1.2F;
			}
		}
		mc.level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), sound, SoundSource.PLAYERS, 0.18F * volume, pitch, false);
	}

	private static float approach(float from, float to, float step) {
		return from < to ? Math.min(to, from + step) : Math.max(to, from - step);
	}

	/** Smoothstep, clamped. */
	public static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
