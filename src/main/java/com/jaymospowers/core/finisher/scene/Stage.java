package com.jaymospowers.core.finisher.scene;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.Finishers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a {@link Scene} is being played: the executioner's mark on the floor and the way it faces, and what was measured
 * round it. Both bodies are drawn from this, so neither has to stand anywhere exact for it ({@code client/finisher/ScenePose}),
 * and everyone sees the same thing. On the executioner while it plays; synced to everyone, not saved.
 *
 * @param air how high over the floor it begins (0 on the ground)
 * @param back the way from the mark back to the wall the scene uses (0: it uses none)
 * @param far the clear way on past where the foe would come down, as far as the scene goes ({@link #FAR})
 * @param wall whether there's a wall at the end of that way
 * @param lift how high over the floor a line overhead is stuck (0: no line goes up)
 * @param drop how far down past the floor the foe goes (off a ledge, down a shaft)
 * @param spare they're to be left out cold, not dead
 * @param mate the second one doing it (entity id), or -1
 * @param left the second one comes at them from the left: the whole scene is played the other way round
 */
public record Stage(double x, double y, double z, float yaw, float air, float back, float far, boolean wall, float lift, float drop, boolean spare, int mate,
	boolean left) {
	public static final StreamCodec<ByteBuf, Stage> CODEC = StreamCodec.of((buf, s) -> {
		buf.writeDouble(s.x).writeDouble(s.y).writeDouble(s.z).writeFloat(s.yaw).writeFloat(s.air).writeFloat(s.back).writeFloat(s.far)
			.writeBoolean(s.wall).writeFloat(s.lift).writeFloat(s.drop).writeBoolean(s.spare).writeInt(s.mate).writeBoolean(s.left);
	}, buf -> new Stage(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
		buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readInt(), buf.readBoolean()));

	/** One with only the two of them on it. */
	public Stage(double x, double y, double z, float yaw, float air, float back, float far, boolean wall, float lift, float drop, boolean spare) {
		this(x, y, z, yaw, air, back, far, wall, lift, drop, spare, -1, false);
	}

	/** This one with {@code mate} on it too, come from the left or the right. */
	public Stage with(int mate, boolean left) {
		return new Stage(this.x, this.y, this.z, this.yaw, this.air, this.back, this.far, this.wall, this.lift, this.drop, this.spare, mate, left);
	}

	/** Where and how {@code actor} is at {@code t} on this stage, the scene turned the other way round if that's how it's played. */
	public float[] key(Scene.Actor actor, float t) {
		float[] key = actor.sample(t, new float[Scene.CHANNELS]);
		return this.left ? Scene.mirrored(key) : key;
	}

	public static final AttachmentType<Stage> ON = AttachmentRegistry.create(JaymosPowers.id("execution_stage"),
		builder -> builder.syncWith(CODEC, AttachmentSyncPredicate.all()));

	/** How far from the foe the mark is laid: the gap every scene begins with. */
	public static final double GAP = 1.3;
	/** The furthest past where they'd come down a body is ever sent (blocks). */
	static final float FAR = 2.5F;
	/** Half a lying body, head or heels (blocks): kept clear of a wall. */
	static final float HALF = 0.95F;
	/** The walls a scene that runs up one can use: nearest and furthest from the mark, and how tall. */
	static final double WALL_NEAR = 0.7, WALL_FAR = 3.0, WALL_TALL = 2.6;
	/** How high over the floor something overhead must be for a line to it. */
	static final double LIFT_LOW = 3.3, LIFT_HIGH = 9.0;
	/** A floor this much higher or lower than the foe's own is still the stage's floor (blocks). */
	static final double STEP = 0.55;
	/** How far down the ground is looked for under two in the air. */
	static final double DROP = 10.0;
	/** How far out from where it's drawn flat to a wall a body is really kept, clear of the wall (blocks). */
	public static final double OFF_WALL = 0.17;
	/** In the air: both at least this far off the ground. */
	public static final double HIGH = 1.1;
	/** The turns tried about the foe for a mark with room (degrees from the side they came from). */
	private static final int[] TURNS = {0, 30, -30, 60, -60, 90, -90};
	private static final int[] WALL_TURNS = {0, 30, -30, 60, -60, 90, -90, 120, -120, 150, -150, 180};
	/** The body's room through a scene: a box about its middle, half as wide and half as tall (blocks). */
	private static final double ROOM = 0.27, ROOM_TALL = 0.3;

	public static void init() {
		// (a class load: the attachment)
	}

	/** The stage {@code executioner} is playing on, or null. */
	public static @Nullable Stage of(Entity executioner) {
		return executioner.getAttached(ON);
	}

	/** The scene {@code kind} plays, or null (it plays on the spot). */
	public static @Nullable Scene scene(Finishers.Kind kind) {
		if (!kind.scene()) {
			return null;
		}
		Scene scene = WebScenes.of(kind.name());
		if (scene == null) {
			scene = AmbushScenes.of(kind.name());
		}
		if (scene == null) {
			scene = SuitScenes.of(kind.name());
		}
		if (scene == null) {
			scene = WildScenes.of(kind.name());
		}
		return scene != null ? scene : TogetherScenes.of(kind.name());
	}

	/** Where the body itself is put as {@code scene} sets it down: on the floor it comes down on, or held where it's stuck up. */
	public Vec3 landing(Scene scene) {
		float[] key = key(scene.foe, scene.kill);
		Vec3 at = spot(key);
		if (scene.wild()) {
			return new Vec3(at.x, this.y, at.z);
		}
		if (scene.held) {
			// (flat to a wall, its middle is nearer it than a body stood there could be: off it by what it's drawn back)
			return this.lift <= 0.0F ? at.add(at(OFF_WALL, 0.0, 0.0).subtract(at(0.0, 0.0, 0.0))) : at;
		}
		return new Vec3(at.x, at.y - key[Scene.UP], at.z);
	}

	/** A spot of the scene in the world, from a sampled key. */
	public Vec3 spot(float[] key) {
		float[] at = Scene.place(key, this.air, this.back, this.far, this.drop);
		return at(at[0], at[1], at[2]);
	}

	/** A point {@code ahead} of the mark, {@code up} off the floor and {@code side} to the right. */
	public Vec3 at(double ahead, double up, double side) {
		double r = Math.toRadians(this.yaw), sin = Math.sin(r), cos = Math.cos(r);
		// (the game's yaw: 0 is +Z, and right of it -X)
		return new Vec3(this.x - sin * ahead - cos * side, this.y + up, this.z + cos * ahead - sin * side);
	}

	/** Where on the stage a point of the world is: {ahead, up, side}. */
	public double[] on(double px, double py, double pz) {
		double r = Math.toRadians(this.yaw), sin = Math.sin(r), cos = Math.cos(r);
		double dx = px - this.x, dz = pz - this.z;
		return new double[] {-sin * dx + cos * dz, py - this.y, -cos * dx - sin * dz};
	}

	// ---- laying it ---------------------------------------------------------------------------------------------------------

	/**
	 * The stage for {@code scene} between these two, with room for all of it: the mark laid {@link #GAP} from the foe on the
	 * side the executioner came from, or the nearest way round that has room. Null if there's none, or the scene needs
	 * something that isn't there (a wall, something overhead, both in the air).
	 */
	public static @Nullable Stage lay(LivingEntity executioner, LivingEntity foe, Scene scene, boolean spare) {
		return lay(executioner, foe, foe.position(), foe.onGround(), scene, spare);
	}

	/** The same, with the foe taken to be at {@code at} (held up off the floor by whoever's about to do it, say), on the ground or not. */
	public static @Nullable Stage lay(LivingEntity executioner, LivingEntity foe, Vec3 at, boolean grounded, Scene scene, boolean spare) {
		Level level = executioner.level();
		boolean wantsWall = uses(scene, Scene.BACK), wantsLift = scene.lines.stream().anyMatch(Scene.Line::up), wantsAir = uses(scene, Scene.AIR);
		double floor = floor(level, foe, at, wantsAir ? DROP : 1.0);
		if (Double.isNaN(floor)) {
			return null;
		}
		double high = Math.min(executioner.getY(), at.y) - floor;
		if (wantsAir != (high >= HIGH && !grounded)) {
			return null;
		}
		double dx = at.x - executioner.getX(), dz = at.z - executioner.getZ();
		float base = dx * dx + dz * dz < 1.0E-4 ? executioner.getYRot() : (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		for (int turn : wantsWall ? WALL_TURNS : TURNS) {
			float yaw = Mth.wrapDegrees(base + turn);
			Vec3 way = Vec3.directionFromRotation(0.0F, yaw);
			Vec3 mark = new Vec3(at.x - way.x * GAP, floor, at.z - way.z * GAP);
			if (!wantsAir) {
				double under = floor(level, executioner, mark.add(0.0, 0.3, 0.0), 1.2);
				if (Double.isNaN(under) || Math.abs(under - floor) > STEP) {
					continue;
				}
			}
			float back = 0.0F;
			if (wantsWall) {
				back = wall(level, executioner, mark, way.reverse());
				if (back <= 0.0F) {
					continue;
				}
			}
			float lift = 0.0F;
			if (wantsLift) {
				lift = overhead(level, executioner, mark);
				if (lift <= 0.0F) {
					continue;
				}
			}
			float[] last = scene.foe.sample(scene.kill, new float[Scene.CHANNELS]);
			float far = 0.0F;
			boolean wall = false;
			if (last[Scene.FAR] > 0.0F) {
				float down = Scene.place(last, 0.0F, 0.0F, 0.0F, 0.0F)[0];
				float clear = clear(level, executioner, mark.add(way.scale(down - 0.6)), way, FAR + HALF + 0.6F) - 0.6F;
				wall = clear < FAR + HALF - 0.01F;
				far = Mth.clamp(clear - HALF, 0.0F, FAR);
			}
			Stage stage = new Stage(mark.x, mark.y, mark.z, yaw, wantsAir ? (float) high : 0.0F, back, far, wall, lift, 0.0F, spare);
			if (stage.room(level, executioner, foe, scene)) {
				return stage;
			}
		}
		return null;
	}

	private static boolean uses(Scene scene, int channel) {
		for (int i = 0; i < scene.me.size(); i++) {
			if (scene.me.value(i, channel) != 0.0F) {
				return true;
			}
		}
		return false;
	}

	/** Whether both bodies can go all the way through {@code scene} here without going into a block, and come down on something. */
	boolean room(Level level, LivingEntity executioner, LivingEntity foe, Scene scene) {
		return room(level, executioner, foe, scene, 4.0F, 4.0F);
	}

	/** The same, each looked at only from these ticks on (what's before is a way out through something, a hatch say). */
	boolean room(Level level, LivingEntity executioner, LivingEntity foe, Scene scene, float meFrom, float foeFrom) {
		float[] key = new float[Scene.CHANNELS];
		for (float t = 4.0F; t <= scene.length; t += 2.0F) {
			if (t >= meFrom && !fits(level, executioner, scene.me.sample(t, key)) || t >= foeFrom && t <= scene.kill && !fits(level, foe, scene.foe.sample(t, key))) {
				return false;
			}
		}
		return (scene.held || stands(level, foe, scene.foe.sample(scene.kill, key))) && (scene.held || stands(level, executioner, scene.me.sample(scene.length, key)));
	}

	/** Whether {@code body} can go through {@code actor}'s keys here from one tick to another, and ({@code stands}) has a floor to end on. */
	public boolean roomFor(Level level, LivingEntity body, Scene.Actor actor, float from, float to, boolean stands) {
		for (float t = from; t <= to; t += 2.0F) {
			if (!fits(level, body, key(actor, t))) {
				return false;
			}
		}
		return !stands || stands(level, body, key(actor, to));
	}

	/** Whether there's a floor under where {@code key} has a body, about where the scene thinks there is. */
	private boolean stands(Level level, LivingEntity body, float[] key) {
		Vec3 at = spot(key);
		double y = at.y - key[Scene.UP], floor = floor(level, body, new Vec3(at.x, y + 0.4, at.z), 1.4);
		return !Double.isNaN(floor) && Math.abs(floor - y) <= STEP;
	}

	/** Whether {@code body} as {@code key} has it is clear of every block. */
	boolean clearAt(Level level, LivingEntity body, float[] key) {
		return fits(level, body, key);
	}

	private boolean fits(Level level, LivingEntity body, float[] key) {
		// (its middle, kept a hair off the floor it may be lying on)
		Vec3 spot = spot(key);
		double y = Math.max(spot.y + Scene.MIDDLE, spot.y - key[Scene.UP] + ROOM_TALL + 0.05);
		return level.noBlockCollision(body, new AABB(spot.x - ROOM, y - ROOM_TALL, spot.z - ROOM, spot.x + ROOM, y + ROOM_TALL, spot.z + ROOM));
	}

	/** The height of the floor under {@code at}, looked for this far down; NaN for none (or water). */
	public static double floor(Level level, LivingEntity body, Vec3 at, double down) {
		BlockHitResult hit = level.clip(new ClipContext(at.add(0.0, 0.3, 0.0), at.add(0.0, -down, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, body));
		return hit.getType() == HitResult.Type.MISS || !level.getFluidState(hit.getBlockPos()).isEmpty() ? Double.NaN : hit.getLocation().y;
	}

	/** How far it's clear along {@code way} from {@code from} (flat), low and at the chest, up to {@code most}. */
	static float clear(Level level, LivingEntity body, Vec3 from, Vec3 way, float most) {
		float clear = most;
		for (double up : new double[] {0.35, 1.0}) {
			Vec3 a = from.add(0.0, up, 0.0);
			HitResult hit = level.clip(new ClipContext(a, a.add(way.scale(most)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
			if (hit.getType() != HitResult.Type.MISS) {
				clear = Math.min(clear, (float) hit.getLocation().distanceTo(a));
			}
		}
		return clear;
	}

	/** A wall to run up, along {@code way} from {@code mark}: how far off it is, or 0 (none, too near, too far, too low, or not flat). */
	private static float wall(Level level, LivingEntity body, Vec3 mark, Vec3 way) {
		double first = 0.0;
		for (double up = 0.5; up <= WALL_TALL; up += 1.0) {
			Vec3 a = mark.add(0.0, up, 0.0);
			HitResult hit = level.clip(new ClipContext(a, a.add(way.scale(WALL_FAR)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
			double off = hit.getLocation().distanceTo(a);
			if (hit.getType() == HitResult.Type.MISS || off < WALL_NEAR || first > 0.0 && Math.abs(off - first) > 0.2) {
				return 0.0F;
			}
			first = off;
		}
		return (float) first;
	}

	/** How high over the floor there's a block to stick a line to, over the mark, or 0. */
	private static float overhead(Level level, LivingEntity body, Vec3 mark) {
		Vec3 a = mark.add(0.0, 2.2, 0.0);
		HitResult hit = level.clip(new ClipContext(a, mark.add(0.0, LIFT_HIGH, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
		double up = hit.getLocation().y - mark.y;
		return hit.getType() == HitResult.Type.MISS || up < LIFT_LOW ? 0.0F : (float) up;
	}
}
