package com.jaymoskingdoms.monsters.corpse;

import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.jaymoskingdoms.fight.pathing.GapJumps;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.graveyard.entities.GhoulEntity;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How the grave-gnawers and The Graveyard's ghouls find a way (Find a Way, {@link FindAWay}): the kinds are the entity type tags
 * {@code finds_a_way/leap}, {@code climb} and {@code burrow}, so the ghoul (The Graveyard's, folded in; named by id) is in
 * them as the gnawers are.
 * <ul>
 * <li><b>Leap</b>: a jump across a gap toward its target, as far as {@link GapJumps#reach} lets a gnawer (5 blocks).
 * <li><b>Climb</b>: a wall up to {@link #CLIMB_MOST} blocks high, but only if its top is open to stand on; a taller wall isn't
 * climbed. Done as a spider's: against a wall of that height it counts as on a ladder ({@link #climbing}, from the mixin on
 * {@code LivingEntity.onClimbable}), and the handler leans it into the wall. Nothing is drawn but it facing the wall.
 * <li><b>Burrow</b>: where it has no way over, round or through, and the ground under it is soft ({@link #BURROWABLE}: dirt,
 * sand, gravel, clay, soul soil and their kinds), it sinks into the ground, goes under in a straight line to its target at
 * most {@link #MAX_DEPTH} blocks below the surface, and comes up beside them. Under the ground it is hidden, can't be picked or
 * hurt, and gives itself away with dust and digging sounds at the surface above it. The blocks it passes through are not
 * removed: it moves through the ground. If the way under holds anything but soft ground, or goes deeper than the most, it
 * comes up where it is and gives up. Hidden it is told as a buried husk is (invisible, no mind; Powers' {@code HuskBurrow}),
 * and it is tagged {@link #BURROWED_TAG} so one saved while under comes up when it is loaded again.
 * </ul>
 */
public final class GnawerWays {
	/** The soft ground it burrows through (data/jaymoskingdoms/tags/block/burrowable.json). */
	public static final TagKey<Block> BURROWABLE = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("burrowable"));
	/** Marks a mob that is under the ground (saved with it). */
	public static final String BURROWED_TAG = "jaymoskingdoms.burrowed";

	/** The highest wall it climbs (blocks from its feet to the top of the wall). */
	static final int CLIMB_MOST = 4;
	/** How deep it goes below the surface (blocks), the farthest it burrows across (blocks), and how near its target it comes up (blocks across). */
	static final int MAX_DEPTH = 12;
	static final double MOST_ACROSS = 32.0, MOST_RISE = 8.0, COMES_UP_AT = 2.5, LEAST_ACROSS = 3.0;
	/** Blocks a tick it sinks and goes under, and the most ticks a burrow lasts. */
	static final double SINK_SPEED = 0.12, DIG_SPEED = 0.2;
	static final int MOST_TICKS = 600;
	/** Ticks before it burrows again after one that came to nothing, or after coming up. */
	static final int COOLDOWN = 200;
	/** The tell above it: dust (block particles) every this many ticks, and the digging sound every this many. */
	static final int DUST_EVERY = 3, SOUND_EVERY = 8;

	/** One burrow in progress. */
	private static final class Dig {
		/** The level of its feet while under (a whole block). */
		int y;
		/** How many blocks tall it is. */
		int rows;
		boolean sunk;
		/** Brought up at once (it was saved while under). */
		boolean surfacing;
		int ticks;
		int column = Integer.MIN_VALUE, columnZ;
	}

	private static final Map<Mob, Dig> BURROWS = new IdentityHashMap<>();
	private static final Map<Mob, Long> COOLING = new java.util.WeakHashMap<>();

	private GnawerWays() {
	}

	public static void register() {
		FindAWay.handler(FindAWay.Move.LEAP, GapJumps::leapAt);
		FindAWay.handler(FindAWay.Move.CLIMB, GnawerWays::climb);
		FindAWay.handler(FindAWay.Move.BURROW, GnawerWays::burrow);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.entityTags().contains(BURROWED_TAG)) {
				// saved under the ground: it comes up where it is, next tick
				Dig dig = new Dig();
				dig.surfacing = true;
				BURROWS.put(mob, dig);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				BURROWS.remove(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(GnawerWays::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BURROWS.clear();
			COOLING.clear();
		});
	}

	// ---- climb ---------------------------------------------------------------------------------------------------------------

	/** The way a mob faces its target, across. */
	private static Direction toward(Mob mob, LivingEntity target) {
		return Direction.getApproximateNearest(target.getX() - mob.getX(), 0.0, target.getZ() - mob.getZ());
	}

	private static boolean solid(Level level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	private static boolean open(Level level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	/**
	 * How many blocks of wall stand in front of {@code mob} toward {@code dir}, from its feet up, if that is 1 to
	 * {@link #CLIMB_MOST} and the top of it is open to stand on (two blocks of air over the top block) and the face of it is
	 * clear for its body to climb. 0 if it isn't a wall it climbs.
	 */
	static int wall(Level level, Mob mob, Direction dir) {
		BlockPos feet = mob.blockPosition(), face = feet.relative(dir);
		int height = 0;
		while (height <= CLIMB_MOST && solid(level, face.above(height))) {
			height++;
		}
		if (height < 1 || height > CLIMB_MOST || !open(level, face.above(height)) || !open(level, face.above(height + 1))) {
			return 0;
		}
		for (int i = 1; i <= height; i++) {
			if (!open(level, feet.above(i))) {
				return 0;
			}
		}
		return height;
	}

	/**
	 * Whether {@code mob} counts as on a ladder: one of the climbers, after someone, pressed against a wall it climbs
	 * ({@link #wall}). From the mixin on {@code LivingEntity.onClimbable}, which runs for everything, so the cheap tests come first.
	 */
	public static boolean climbing(Mob mob) {
		if (!mob.horizontalCollision || !mob.getType().builtInRegistryHolder().is(FindAWay.Move.CLIMB.kind)) {
			return false;
		}
		LivingEntity target = mob.getTarget();
		return target != null && target.isAlive() && !mob.isInWater() && !mob.isInLava() && !mob.isNoAi() && wall(mob.level(), mob, toward(mob, target)) > 0;
	}

	/** Leans into a wall of up to {@link #CLIMB_MOST} blocks between it and its target (the climbing itself is {@link #climbing}). */
	private static boolean climb(ServerLevel level, Mob mob, LivingEntity target, long now) {
		if (!mob.onGround() && !mob.onClimbable() || mob.isNoAi()) {
			return false;
		}
		Direction dir = toward(mob, target);
		int height = wall(level, mob, dir);
		if (height < 1) {
			return false;
		}
		BlockPos top = mob.blockPosition().relative(dir).above(height);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
		mob.getMoveControl().setWantedPosition(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 1.0);
		return true;
	}

	// ---- burrow --------------------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is under the ground: told from what both sides know (invisible, no mind), for the pick mixin. */
	public static boolean buried(Mob mob) {
		return mob.isNoAi() && mob.isInvisible() && mob.getType().builtInRegistryHolder().is(FindAWay.Move.BURROW.kind);
	}

	/** Whether the column {@code x},{@code z} is soft ground for the {@code rows} blocks from {@code y} up, and no deeper than {@link #MAX_DEPTH}. */
	private static boolean column(Level level, int x, int z, int y, int rows) {
		if (y <= level.getMinY() + 1 || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - y > MAX_DEPTH) {
			return false;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
		for (int r = 0; r < rows; r++) {
			if (!level.getBlockState(pos.setY(y + r)).is(BURROWABLE)) {
				return false;
			}
		}
		return true;
	}

	/** Whether the whole way from {@code from} to within {@link #COMES_UP_AT} of {@code to} is soft ground at {@code y}. */
	private static boolean route(Level level, Vec3 from, Vec3 to, int y, int rows) {
		double dx = to.x - from.x, dz = to.z - from.z, length = Math.hypot(dx, dz);
		int lastX = Integer.MIN_VALUE, lastZ = 0;
		for (double d = 0.0; d <= length - COMES_UP_AT; d += 0.5) {
			int x = Mth.floor(from.x + dx * d / length), z = Mth.floor(from.z + dz * d / length);
			if (x == lastX && z == lastZ) {
				continue;
			}
			lastX = x;
			lastZ = z;
			if (!column(level, x, z, y, rows)) {
				return false;
			}
		}
		return true;
	}

	/** Sinks into soft ground toward a target there is no other way to, if the way under it is soft all along and not too deep. */
	private static boolean burrow(ServerLevel level, Mob mob, LivingEntity target, long now) {
		if (BURROWS.containsKey(mob) || mob.isNoAi() || !mob.onGround() || mob.isInWater() || mob.isPassenger() || mob.isVehicle()
			|| now < COOLING.getOrDefault(mob, 0L)) {
			return false;
		}
		if (mob instanceof GhoulEntity ghoul && (ghoul.getSpawnTimer() > 0 || ghoul.getAttackAnimTimer() > 0 || ghoul.isRaging())) {
			return false;
		}
		double across = Math.hypot(target.getX() - mob.getX(), target.getZ() - mob.getZ());
		if (across < LEAST_ACROSS || across > MOST_ACROSS || Math.abs(target.getY() - mob.getY()) > MOST_RISE
			|| !level.getBlockState(mob.blockPosition().below()).is(BURROWABLE)) {
			return false;
		}
		Dig dig = new Dig();
		dig.rows = Math.max(1, Mth.ceil(mob.getBbHeight()));
		dig.y = mob.blockPosition().getY() - dig.rows;
		if (!route(level, mob.position(), target.position(), dig.y, dig.rows)) {
			COOLING.put(mob, now + COOLDOWN);
			return false;
		}
		mob.getNavigation().stop();
		if (mob instanceof GhoulEntity ghoul) {
			ghoul.beginBurrow();
		}
		mob.addTag(BURROWED_TAG);
		mob.setNoAi(true);
		mob.setPermanentlyInvulnerable(true);
		mob.setNoGravity(true);
		mob.noPhysics = true;
		mob.setDeltaMovement(Vec3.ZERO);
		BURROWS.put(mob, dig);
		level.playSound(null, mob.blockPosition(), mob.level().getBlockState(mob.blockPosition().below()).getSoundType().getBreakSound(), SoundSource.HOSTILE, 1.0F, 0.6F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (BURROWS.isEmpty()) {
			return;
		}
		for (java.util.Iterator<Map.Entry<Mob, Dig>> it = BURROWS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Dig> entry = it.next();
			Mob mob = entry.getKey();
			if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (!mob.isAlive()) {
				free(mob);
				it.remove();
				continue;
			}
			if (!dig(level, mob, entry.getValue())) {
				it.remove();
			}
		}
	}

	/** One tick of a burrow. False when it is over (the mob is up and itself again). */
	private static boolean dig(ServerLevel level, Mob mob, Dig dig) {
		LivingEntity target = mob.getTarget();
		if (dig.surfacing || target == null || !target.isAlive() || target.level() != level || ++dig.ticks > MOST_TICKS) {
			surface(level, mob, null);
			return false;
		}
		Vec3 here = mob.position();
		if (!dig.sunk) {
			double y = Math.max(dig.y, here.y - SINK_SPEED);
			mob.setPos(here.x, y, here.z);
			if (y <= dig.y + 1.0E-6) {
				dig.sunk = true;
				mob.setInvisible(true);
				mob.setSilent(true);
			}
			tell(level, mob, dig, true);
			return true;
		}
		double dx = target.getX() - here.x, dz = target.getZ() - here.z, across = Math.hypot(dx, dz);
		if (across <= COMES_UP_AT) {
			surface(level, mob, target);
			return false;
		}
		double step = Math.min(DIG_SPEED, across - COMES_UP_AT);
		double x = here.x + dx / across * step, z = here.z + dz / across * step;
		int cx = Mth.floor(x), cz = Mth.floor(z);
		if ((cx != dig.column || cz != dig.columnZ) && !column(level, cx, cz, dig.y, dig.rows)) {
			// stone, or deeper than it goes: up where it is, and it gives up
			surface(level, mob, null);
			return false;
		}
		dig.column = cx;
		dig.columnZ = cz;
		mob.setPos(x, dig.y, z);
		mob.setYRot((float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F);
		tell(level, mob, dig, false);
		return true;
	}

	/** What shows of it from above: dust off the ground over it and the sound of digging. */
	private static void tell(ServerLevel level, Mob mob, Dig dig, boolean sinking) {
		int x = Mth.floor(mob.getX()), z = Mth.floor(mob.getZ());
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		BlockState ground = level.getBlockState(new BlockPos(x, top - 1, z));
		if (ground.isAir()) {
			return;
		}
		if (dig.ticks % DUST_EVERY == 0 || sinking) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), mob.getX(), top + 0.1, mob.getZ(), sinking ? 8 : 5, 0.35, 0.05, 0.35, 0.12);
		}
		if (dig.ticks % SOUND_EVERY == 0) {
			level.playSound(null, x, top, z, ground.getSoundType().getHitSound(), SoundSource.HOSTILE, 0.9F, 0.6F);
		}
	}

	/** It is itself again: seen, loud, with its mind and its weight, no longer through the ground. */
	static void free(Mob mob) {
		mob.removeTag(BURROWED_TAG);
		mob.noPhysics = false;
		mob.setNoGravity(false);
		mob.setPermanentlyInvulnerable(false);
		mob.setInvisible(false);
		mob.setSilent(false);
		mob.setNoAi(false);
	}

	/**
	 * Up out of the ground in a burst of dust: beside {@code target} (two or three blocks off, on open footing), or, with none
	 * (it gave up), where it is.
	 */
	private static void surface(ServerLevel level, Mob mob, @Nullable LivingEntity target) {
		BlockPos up = null;
		RandomSource random = mob.getRandom();
		if (target != null) {
			for (int i = 0; i < 10 && up == null; i++) {
				double angle = random.nextDouble() * Math.PI * 2.0;
				int r = 2 + random.nextInt(2);
				up = CorpseEaters.groundNear(level, target.blockPosition().offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r)));
			}
		}
		if (up == null) {
			up = CorpseEaters.groundNear(level, BlockPos.containing(mob.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mob.getBlockX(), mob.getBlockZ()), mob.getZ()));
		}
		free(mob);
		if (mob instanceof GhoulEntity ghoul) {
			ghoul.emergeFromBurrow();
		}
		if (up != null) {
			mob.teleportTo(up.getX() + 0.5, up.getY(), up.getZ() + 0.5);
		}
		mob.setDeltaMovement(Vec3.ZERO);
		COOLING.put(mob, level.getGameTime() + COOLDOWN);
		BlockState ground = level.getBlockState(mob.blockPosition().below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), mob.getX(), mob.getY() + 0.1, mob.getZ(), 24, 0.4, 0.1, 0.4, 0.15);
		level.playSound(null, mob.blockPosition(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.2F, 0.6F);
		if (target != null) {
			mob.getLookControl().setLookAt(target, 180.0F, 30.0F);
			mob.setTarget(target);
		}
	}
}
