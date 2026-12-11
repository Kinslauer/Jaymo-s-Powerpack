package com.jaymoskitchen.pw.freerun.moves;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.ArmourEase;
import com.jaymoskitchen.pw.core.Ledge;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.freerun.Freerun;
import io.netty.buffer.ByteBuf;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * NPCs climb as players do. Andy (2026-11-22): "NPCs should have all the same capabilities as the player, meaning they
 * should be able to climb up one and two block heights". A player gets up a one-block step with a jump and up a wall about
 * two blocks high with the ledge pull-up ({@link Ledge}), and over a fence or wall with the crouch grab. Every mob built
 * like a person ({@link BodyPlan#HUMANOID}: villagers, guards, illagers, zombies, skeletons, piglins; Andy: "all humanoid
 * mobs") now does the same:
 * <ul>
 * <li><b>Planning a way</b>: their pathfinding takes edges up to {@link #CLIMB_HEIGHT} over their feet, not vanilla's one
 * block and a bit, and goes over fences and walls (Andy: "always"), so a 2-high wall no longer keeps a zombie out: only a
 * 3-high one does ({@code WalkNodeClimbMixin}, {@code NodeEvaluatorFenceMixin}).</li>
 * <li><b>The pull-up</b>: where the next step of the way is higher than a jump reaches ({@link #JUMP_REACH}), the body
 * goes up its own side of the wall and over onto the top in {@link Ledge#CLIMB_TICKS}, the player's mantle, instead of
 * jumping at it ({@code MoveControlClimbMixin}). One step or less is still the plain jump.</li>
 * <li><b>Limbs</b>: broken or lost arms and legs don't stop it, as they don't stop a player (Andy: "players and NPCs
 * should be able to struggle up like before"). Downed, they can't; babies are too small to reach the edge.</li>
 * </ul>
 * <p>Andy (2026-12-01): "EVERYONE including mobs should have access to the block grab and climb. as long as they are
 * humanoid and otherwise able, every humanoid should get the same capability", and of guards under a foe up a tower,
 * "climbing if their armor isnt too heavy". A climber with a foe ({@link #fighting}) also gets the player's other two ways
 * up, and plans its way up them ({@link #reach}):
 * <ul>
 * <li><b>The jump and catch</b>: a wall up to {@link #CATCH_HEIGHT} (three blocks) is jumped at, its edge caught and
 * hung from for a moment ({@link Ledge#GRAB_SETTLE_TICKS}), then the pull-up, as {@link Ledge} does it for a player. Any
 * armour.</li>
 * <li><b>The wall climb</b>: higher than that, the body clings to the wall after the jump and climbs it hand over hand
 * at the speed and for the grip of a player's climb with no Climber ranks ({@link Freerun#CLIMB_SPEED},
 * {@link Freerun#GRIP_TICKS}), the grip cut by plate as a player's is ({@link ArmourEase#PLATE_CLIMB}), then catches the
 * edge and pulls up. Bare or lightly armoured, about six blocks. Too heavy ({@link #HEAVY_PLATE} of the load in plate or
 * more) and it can't: it has to find another way, or throw what it can from below (Jaymo's Kingdoms).</li>
 * </ul>
 * Calm, everyone keeps to the two-block pull-up, so villagers going about their day still use doors and stairs.
 * The climb is the server's (a mob's movement is); {@link #PULL} is synced so everyone sees the pose, the player's mantle
 * clip on the body ({@code client/NpcClimbPose}).
 */
public final class NpcClimb {
	/**
	 * The highest edge over their feet a climber plans a way up (blocks): two blocks and a little give, as the player's
	 * catch. The give takes in ground that lies a little low (a dirt path, farmland, mud, soul sand: up to an eighth of a
	 * block under a full block's top), where two blocks up is a little more than two blocks over the feet.
	 */
	public static final double CLIMB_HEIGHT = 2.15;
	/** A step up more than this (blocks) is the pull-up; this or less, the plain jump (vanilla's own jump height, 1.125, and a little). */
	public static final double JUMP_REACH = 1.15;
	/** The way's next step must be within this far across (blocks) to start the pull-up toward it. */
	public static final double REACH = 1.5;
	/** Ticks after a climb before another can start (so one blocked one doesn't stutter). */
	public static final int COOLDOWN_TICKS = 10;
	/**
	 * The highest edge over their feet a climber with a foe jumps at, catches and pulls itself up (blocks): a wall three
	 * blocks high, the player's catch (the edge within {@link Ledge#EDGE_ABOVE_EYES} of the eyes at the top of a jump), with
	 * the same give for low ground as {@link #CLIMB_HEIGHT}.
	 */
	public static final double CATCH_HEIGHT = 3.15;
	/** The jump at the wall: how long it takes (ticks) and how high it lifts the feet at the most (blocks: vanilla's jump). */
	public static final int JUMP_TICKS = 5;
	public static final double JUMP_RISE = 1.25;
	/** This share of the armour's load in plate or more ({@link ArmourEase#plateShare}) is too heavy to climb a wall. */
	public static final float HEAVY_PLATE = 0.5F;

	/**
	 * On a mob getting up a wall (synced, for the pose): the wall's side from it, the start, then the ticks of each part in
	 * turn: the jump at it, the climb up its face (0 when the jump is enough), the hang from the edge, and the pull-up over
	 * it ({@code ticks}). A plain pull-up up a two-block step has only the last.
	 */
	public record Pull(int face, long start, int jump, int wall, int hang, int ticks) {
		public static final StreamCodec<ByteBuf, Pull> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Pull::face,
			ByteBufCodecs.VAR_LONG, Pull::start,
			ByteBufCodecs.VAR_INT, Pull::jump,
			ByteBufCodecs.VAR_INT, Pull::wall,
			ByteBufCodecs.VAR_INT, Pull::hang,
			ByteBufCodecs.VAR_INT, Pull::ticks,
			Pull::new);

		public Direction direction() {
			return Direction.from2DDataValue(this.face);
		}

		/** Ticks before the pull-up starts. */
		public int before() {
			return this.jump + this.wall + this.hang;
		}
	}

	public static final AttachmentType<Pull> PULL = AttachmentRegistry.create(JaymosPowers.id("npc_climb"),
		builder -> builder.syncWith(Pull.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/**
	 * The climbs under way (server): where each one started, where the body hangs from the edge (its feet; {@code from}
	 * for a plain pull-up), where it ends, the start and the parts' ticks as {@link Pull}'s, and how fast it climbs the
	 * face (blocks a tick).
	 */
	private record Path(Vec3 from, Vec3 hang, Vec3 to, long start, int jump, int wall, int settle, int ticks, double speed) {
		int before() {
			return this.jump + this.wall + this.settle;
		}

		int total() {
			return this.before() + this.ticks;
		}
	}

	private static final Map<Mob, Path> CLIMBING = new IdentityHashMap<>();
	private static final Map<Mob, Long> COOLDOWN = new IdentityHashMap<>();

	private NpcClimb() {
	}

	public static void init() {
		ServerTickEvents.END_LEVEL_TICK.register(NpcClimb::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CLIMBING.clear();
			COOLDOWN.clear();
		});
	}

	/**
	 * Whether {@code mob} climbs as a player does (built like a person, grown, up). Broken or lost limbs don't stop it:
	 * Andy (2026-11-22) "players and NPCs should be able to struggle up like before".
	 */
	public static boolean climber(Mob mob) {
		return !mob.isBaby() && BodyPlan.of(mob) == BodyPlan.HUMANOID && !mob.isPassenger() && !Downed.isDowned(mob);
	}

	/** Whether {@code mob} has a foe just now (its target, or a brain's attack target: MCA's villagers). */
	public static boolean fighting(Mob mob) {
		LivingEntity target = mob.getTarget();
		return target != null && target.isAlive() || mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
	}

	/** How fast (blocks a tick) a climber goes up a wall's face: a player's with no Climber ranks. */
	public static double speedOf() {
		return Freerun.CLIMB_SPEED[0];
	}

	/** Whether {@code mob}'s armour is light enough to climb a wall (less than {@link #HEAVY_PLATE} of it plate). */
	public static boolean wallClimber(Mob mob) {
		return ArmourEase.plateShare(mob) < HEAVY_PLATE;
	}

	/** How high (blocks) {@code mob} climbs a wall's face once it clings to it: a player's grip with no Climber ranks, cut by plate. */
	public static double wallGain(Mob mob) {
		return Freerun.GRIP_TICKS[0] * ArmourEase.plateEase(mob, ArmourEase.PLATE_CLIMB) * Freerun.CLIMB_SPEED[0];
	}

	/**
	 * The highest edge over its feet (blocks) {@code mob} gets up just now, and so plans its way up: 0 if it doesn't climb,
	 * {@link #CLIMB_HEIGHT} calm, {@link #CATCH_HEIGHT} with a foe, and that and a wall's climb ({@link #wallGain}) in
	 * armour light enough ({@link #wallClimber}).
	 */
	public static double reach(Mob mob) {
		if (!climber(mob)) {
			return 0.0;
		}
		if (!fighting(mob)) {
			return CLIMB_HEIGHT;
		}
		return wallClimber(mob) ? CATCH_HEIGHT + wallGain(mob) : CATCH_HEIGHT;
	}

	/** Mid-climb (the server's own; the move control leaves it be). */
	public static boolean climbing(Mob mob) {
		return CLIMBING.containsKey(mob);
	}

	/**
	 * The move control is about to jump {@code mob} toward the way's next step at {@code x, y, z} (y its floor): if that's
	 * higher than a jump reaches and within its {@link #reach}, with room, the climb starts instead. True if it did.
	 */
	public static boolean tryStart(Mob mob, double x, double y, double z) {
		if (!(mob.level() instanceof ServerLevel level) || CLIMBING.containsKey(mob) || !mob.onGround()) {
			return false;
		}
		double rise = y - mob.getY();
		double dx = x - mob.getX(), dz = z - mob.getZ();
		if (rise <= JUMP_REACH || dx * dx + dz * dz > REACH * REACH) {
			return false;
		}
		double reach = reach(mob);
		if (rise > reach) {
			return false;
		}
		Long until = COOLDOWN.get(mob);
		long now = level.getGameTime();
		if (until != null && until > now) {
			return false;
		}
		AABB box = mob.getBoundingBox();
		Vec3 from = mob.position();
		Vec3 to = new Vec3(x, y + 0.01, z);
		Direction face = Direction.getApproximateNearest(dx, 0.0, dz);
		Path path;
		if (rise <= CLIMB_HEIGHT) {
			// the plain pull-up: room to rise up its own side of the wall, and to stand on the top
			if (!level.noCollision(mob, box.move(0.0, to.y - from.y, 0.0)) || !level.noCollision(mob, box.move(to.subtract(from)))) {
				return false;
			}
			path = new Path(from, from, to, now, 0, 0, 0, Ledge.CLIMB_TICKS, 0.0);
		} else {
			// the jump, the climb up the face if the jump isn't enough, the hang from the edge, then the pull-up: the body
			// square against the wall on its own side, its feet as far under the edge as a hanging player's (for its size)
			double half = mob.getBbWidth() / 2.0;
			double off = 0.5 + half + Ledge.HANG_GAP;
			double wx = face.getStepX() != 0 ? x - face.getStepX() * off : com.jaymoskitchen.KMth.clamp(from.x, x - 0.5 + half, x + 0.5 - half);
			double wz = face.getStepZ() != 0 ? z - face.getStepZ() * off : com.jaymoskitchen.KMth.clamp(from.z, z - 0.5 + half, z + 0.5 - half);
			double drop = Ledge.HANG_FEET_BELOW_EDGE * mob.getBbHeight() / 1.8;
			double hangY = Math.max(from.y, y - drop);
			Vec3 hang = new Vec3(wx, hangY, wz);
			double gain = hangY - from.y;
			double speed = speedOf();
			int wall = gain > JUMP_RISE ? Mth.ceil((gain - JUMP_RISE) / speed) : 0;
			// room for the body all the way up the wall's face, and to stand on the top
			AABB column = new AABB(wx - half, from.y + 0.01, wz - half, wx + half, hangY + mob.getBbHeight(), wz + half);
			if (!level.noCollision(mob, column) || !level.noCollision(mob, box.move(to.subtract(from)))) {
				return false;
			}
			path = new Path(from, hang, to, now, JUMP_TICKS, wall, Ledge.GRAB_SETTLE_TICKS, Ledge.CLIMB_TICKS, speed);
		}
		CLIMBING.put(mob, path);
		mob.setAttached(PULL, new Pull(face.get2DDataValue(), now, path.jump(), path.wall(), path.settle(), path.ticks()));
		mob.resetFallDistance();
		sound(level, mob, BlockPos.containing(x, y - 0.5, z), 0.8F);
		return true;
	}

	private static void tick(ServerLevel level) {
		if (CLIMBING.isEmpty()) {
			if (!COOLDOWN.isEmpty()) {
				COOLDOWN.values().removeIf(until -> until <= level.getGameTime());
			}
			return;
		}
		long now = level.getGameTime();
		Iterator<Map.Entry<Mob, Path>> it = CLIMBING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Mob, Path> entry = it.next();
			Mob mob = entry.getKey();
			if (mob.level() != level) {
				continue;
			}
			Path path = entry.getValue();
			long t = now - path.start();
			if (mob.isRemoved() || !mob.isAlive() || !climber(mob) || t >= path.total()) {
				// done, or let go (dead or downed on the way): the body drops from where it is
				it.remove();
				mob.removeAttached(PULL);
				COOLDOWN.put(mob, now + COOLDOWN_TICKS);
				if (t >= path.total() && mob.isAlive()) {
					mob.setPos(path.to());
					sound(level, mob, BlockPos.containing(path.to().x, path.to().y - 0.5, path.to().z), 0.6F);
				}
				mob.resetFallDistance();
				continue;
			}
			mob.setPos(at(path, t));
			mob.setDeltaMovement(Vec3.ZERO);
			mob.resetFallDistance();
			if (t == path.jump() + path.wall() && path.settle() > 0) {
				// the hands take the edge
				sound(level, mob, BlockPos.containing(path.to().x, path.to().y - 0.5, path.to().z), 1.0F);
			} else if (t > path.jump() && t < path.jump() + path.wall() && (t - path.jump()) % 8 == 0) {
				// a handhold on the way up the face
				sound(level, mob, BlockPos.containing(path.to().x, mob.getY() + 1.0, path.to().z), 1.1F);
			}
			Pull pull = mob.getAttached(PULL);
			if (pull != null) {
				float yRot = pull.direction().toYRot();
				mob.setYRot(yRot);
				mob.setYBodyRot(yRot);
			}
		}
	}

	/** Where the body is {@code t} ticks into {@code path}: the jump to the wall, up its face, hanging, then the pull-up. */
	private static Vec3 at(Path path, long t) {
		Vec3 from = path.from(), hang = path.hang(), to = path.to();
		if (t < path.jump()) {
			// the jump: in against the wall and up as far as a jump goes
			float f = smooth(t / (float)path.jump());
			double top = from.y + Math.min(JUMP_RISE, hang.y - from.y);
			return new Vec3(Mth.lerp(f, from.x, hang.x), Mth.lerp(f, from.y, top), Mth.lerp(f, from.z, hang.z));
		}
		if (t < path.before()) {
			// up the face hand over hand, then hanging from the edge
			double up = from.y + Math.min(JUMP_RISE, hang.y - from.y) + (t - path.jump()) * path.speed();
			return new Vec3(hang.x, Math.min(up, hang.y), hang.z);
		}
		// up its own side of the wall first (the player's mantle split), then forward onto the top
		float p = (t - path.before()) / (float)path.ticks();
		float rise = smooth(p / Ledge.CLIMB_RISE_SHARE);
		float over = smooth((p - Ledge.CLIMB_RISE_SHARE) / (1.0F - Ledge.CLIMB_RISE_SHARE));
		return new Vec3(Mth.lerp(over, hang.x, to.x), Mth.lerp(rise, hang.y, to.y), Mth.lerp(over, hang.z, to.z));
	}

	private static float smooth(float t) {
		t = com.jaymoskitchen.KMth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static void sound(ServerLevel level, Mob mob, BlockPos pos, float pitch) {
		net.minecraft.world.level.block.sounds.BlockSoundSet sound = level.getBlockState(pos).getSounds(level);
		level.playSound(null, mob.getX(), mob.getY() + 1.6, mob.getZ(), com.jaymoskitchen.BlockSfx.get(sound.hitSound()), SoundSource.HOSTILE,
			sound.volume() * 0.7F, sound.pitch() * pitch);
	}
}
