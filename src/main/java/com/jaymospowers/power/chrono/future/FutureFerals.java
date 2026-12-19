package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The future's dead: feral hordes of zombies and husks (no zombified villagers) roam the ruins by day as well as night
 * (nothing burns in the future's ashen sun; see {@code FutureSunMixin}). They come out of hives in waves and roam the
 * streets round their hive ({@link FutureHives}; Andy, 2026-12-03: "they spawn too frequently and everywhere, there should
 * be areas like hives where they come from and roam from there"): nothing comes out of thin air.
 * They shamble slower than the zombies back home while you watch them, and sprint as soon as you look away;
 * they hear you: anyone running within {@link #HEAR_RUNNING} blocks, or
 * walking within {@link #HEAR_WALKING}, draws the nearest ferals to them, and a feral that sees you attacks. They're
 * the game's own zombies, so Kitchen treats them like any other: the dead they leave are torn into by scavenging
 * zombies, and a zombie's body left lying gets back up. The horde is husks and plain zombies in our own skins; a
 * few are Kitchen's corpse zombies in random skins ({@link FutureKitchen}), and every one of those carries a modern gun
 * and uses it, badly ({@link FutureGuns}). All of them are Warrior-born, with mangled tails (the client's
 * {@code FutureDeadLooks}). With nobody living in sight they go for the androids and the Frostborn troopers.
 */
public final class FutureFerals {
	public static final String TAG = "jaymospowers.feral";
	static final Identifier SPEED = JaymosPowers.id("feral_speed");
	static final Identifier SPRINT = JaymosPowers.id("feral_sprint");
	/** How often the hordes are topped up and listen for players. */
	static final int EVERY = 40;
	/**
	 * Of each pack, this share are Kitchen's corpse zombies in random skins, always armed (none if they can't be); of
	 * the rest, this share are husks and the others plain zombies.
	 */
	static final float CORPSE_SHARE = 0.12F, HUSK_SHARE = 0.4F;
	/** Gunners look for a shot this often. */
	static final int GUN_EVERY = 2;
	/** The ferals this near a player are the ones that listen, sprint and shoot. */
	static final double COUNT_RADIUS = 64.0;
	/** A feral with nothing to do wanders off this often (one in so many checks), this far at most (blocks). */
	static final int ROAM_CHANCE = 3;
	static final int ROAM_STEP = 24;
	/**
	 * Ferals shamble slower than a zombie (x0.75) while you're looking at them, and sprint (x1.5 a zombie) the moment
	 * you turn away; they track you from this far.
	 */
	static final double SPEED_BONUS = -0.25, SPRINT_BONUS = 0.75, FOLLOW_RANGE = 48.0;
	/** You're "looking at" a feral when it's within this cone (cosine of ~55 degrees) of where you face; checked this often. */
	static final double WATCHED_COS = 0.57;
	static final int SPRINT_EVERY = 4;
	/** How far they hear you: running, walking (sneaking, they don't). */
	static final double HEAR_RUNNING = 40.0, HEAR_WALKING = 16.0;
	/** A feral this close that can see you goes for you. */
	static final double SIGHT = 24.0;

	private FutureFerals() {
	}

	static void tick(MinecraftServer server) {
		// (gunners sent out of the future, a strike team's androids and troopers, fire wherever they are; an echo fires its own)
		if (server.getTickCount() % GUN_EVERY == 0) {
			for (ServerLevel other : server.getAllLevels()) {
				if (other.dimension() != Future.FUTURE && !other.players().isEmpty()) {
					shoot(other);
				}
			}
		}
		ServerLevel level = server.getLevel(Future.FUTURE);
		if (level != null && !level.players().isEmpty()) {
			if (server.getTickCount() % GUN_EVERY == 0) {
				shoot(level);
			}
			hordes(server, level, false);
		}
		// (Z Fighter's beat sheet, Y4) the Warrior-born dead rise in the ruins under the Maw too, from hives of their own; the
		// Maw's gunners fire with the other worlds' above
		ServerLevel maw = MawHoldouts.level(server);
		if (maw != null && !maw.players().isEmpty()) {
			hordes(server, maw, true);
		}
	}

	/** The dead of {@code level} sprint, listen and come out of their hives; the future's machines, or the Maw's holdouts, are seen to. */
	private static void hordes(MinecraftServer server, ServerLevel level, boolean maw) {
		if (server.getTickCount() % SPRINT_EVERY == 0) {
			sprint(level);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			if (maw) {
				// (a creative player still sees the bases raised, but draws nothing)
				MawHoldouts.check(level, player);
			}
			if (player.isCreative()) {
				continue;
			}
			List<Zombie> near = level.getEntitiesOfClass(Zombie.class, player.getBoundingBox().inflate(COUNT_RADIUS), z -> z.entityTags().contains(TAG));
			listen(player, near);
			if (!maw) {
				FutureMachines.check(level, player);
			}
		}
		FutureHives.tick(level, maw ? MawHoldouts.HIVES : FutureHives.FUTURE_GRID);
		if (!maw) {
			FutureHives.tick(level, FutureStrand.HIVES);
		}
	}

	/** Every gunner near a player fires if it can (each keeps its own reload). */
	private static void shoot(ServerLevel level) {
		java.util.Set<Mob> seen = new java.util.HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Mob gunner : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(COUNT_RADIUS),
				m -> m.entityTags().contains(FutureGuns.TAG) && m.isAlive()
					&& (level.dimension() == Future.FUTURE || !(m instanceof com.jaymospowers.power.chrono.ChronoEcho)))) {
				if (seen.add(gunner)) {
					FutureGuns.tick(level, gunner);
				}
			}
		}
	}

	/** A feral hunting someone who isn't looking at it sprints; watched, it slows back down. */
	private static void sprint(ServerLevel level) {
		java.util.Set<Mob> seen = new java.util.HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Zombie feral : level.getEntitiesOfClass(Zombie.class, player.getBoundingBox().inflate(COUNT_RADIUS),
				z -> z.entityTags().contains(TAG) && z.isAlive())) {
				if (!seen.add(feral)) {
					continue;
				}
				AttributeInstance speed = feral.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed == null) {
					continue;
				}
				pace(speed);
				boolean run = feral.getTarget() instanceof ServerPlayer hunted && !watched(hunted, feral);
				if (run && !speed.hasModifier(SPRINT)) {
					speed.addTransientModifier(new AttributeModifier(SPRINT, SPRINT_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
				} else if (!run && speed.hasModifier(SPRINT)) {
					speed.removeModifier(SPRINT);
				}
			}
		}
	}

	/** The feral's own pace (ferals from before 0.11.38 were faster: theirs is replaced). */
	private static void pace(AttributeInstance speed) {
		AttributeModifier pace = speed.getModifier(SPEED);
		if (pace == null || pace.amount() != SPEED_BONUS) {
			speed.removeModifier(SPEED);
			speed.addPermanentModifier(new AttributeModifier(SPEED, SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	/** Is the player facing the feral (and able to see it)? */
	private static boolean watched(ServerPlayer player, Zombie feral) {
		net.minecraft.world.phys.Vec3 to = feral.getEyePosition().subtract(player.getEyePosition());
		double length = to.length();
		if (length < 1.0E-4) {
			return true;
		}
		return player.getViewVector(1.0F).dot(to.scale(1.0 / length)) > WATCHED_COS && player.hasLineOfSight(feral);
	}

	/** The ferals near a player who's making noise come; one that sees them attacks. */
	private static void listen(ServerPlayer player, List<Zombie> near) {
		double hear = player.isShiftKeyDown() ? 0.0 : player.isSprinting() ? HEAR_RUNNING : HEAR_WALKING;
		for (Zombie feral : near) {
			if (feral.getTarget() != null && feral.getTarget().isAlive()) {
				continue;
			}
			double d = feral.distanceTo(player);
			if (d < SIGHT && feral.hasLineOfSight(player)) {
				feral.setTarget(player);
			} else if (d < hear) {
				feral.getNavigation().moveTo(player, 1.1);
			} else {
				prey(feral);
				if (feral.getTarget() == null && feral.getNavigation().isDone() && feral.getRandom().nextInt(ROAM_CHANCE) == 0) {
					roam(feral);
				}
			}
		}
	}

	/** A feral with nothing to hunt shambles off down the streets, never further from its hive than it may roam. */
	private static void roam(Zombie feral) {
		BlockPos home = FutureHives.home(feral);
		RandomSource random = feral.getRandom();
		double x = feral.getX() + random.nextInt(ROAM_STEP * 2 + 1) - ROAM_STEP;
		double z = feral.getZ() + random.nextInt(ROAM_STEP * 2 + 1) - ROAM_STEP;
		if (home != null && Math.hypot(x - home.getX(), z - home.getZ()) > FutureHives.ROAM) {
			// too far out: back toward the hive
			x = home.getX() + (feral.getX() - home.getX()) * 0.5;
			z = home.getZ() + (feral.getZ() - home.getZ()) * 0.5;
		}
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		if (!Loaded.made(feral.level(), ix, iz)) {
			return;
		}
		int y = feral.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz);
		feral.getNavigation().moveTo(ix + 0.5, y, iz + 0.5, 0.9);
	}

	/** Nobody living in sight: the dead go for the nearest android or Frostborn trooper they can see (the third side of the war). */
	private static void prey(Zombie feral) {
		Mob nearest = null;
		double best = SIGHT * SIGHT;
		for (Mob mob : feral.level().getEntitiesOfClass(Mob.class, feral.getBoundingBox().inflate(SIGHT),
			m -> m.isAlive() && (FutureAndroids.is(m) || FutureTroopers.is(m) || m instanceof MawWalker))) {
			double d = feral.distanceToSqr(mob);
			if (d < best && feral.hasLineOfSight(mob)) {
				best = d;
				nearest = mob;
			}
		}
		if (nearest != null) {
			feral.setTarget(nearest);
		}
	}

	/**
	 * One feral at ({@code x}, {@code y}, {@code z}), if there's room: a husk or plain zombie, now and then one of Kitchen's
	 * armed corpse zombies; added to the world, or null.
	 */
	static @Nullable Zombie spawn(ServerLevel level, int x, int y, int z, RandomSource random) {
		BlockPos pos = new BlockPos(x, y, z);
		if (!level.getFluidState(pos.below()).isEmpty() || !level.getFluidState(pos).isEmpty()
			|| !level.noCollision(new AABB(x + 0.2, y, z + 0.2, x + 0.8, y + 1.9, z + 0.8))) {
			return null;
		}
		Zombie feral = random.nextFloat() < CORPSE_SHARE ? FutureKitchen.corpseZombie(level) : null;
		boolean corpse = feral != null;
		if (feral == null) {
			feral = (random.nextFloat() < HUSK_SHARE ? EntityTypes.HUSK : EntityTypes.ZOMBIE).create(level, EntitySpawnReason.EVENT);
		}
		if (feral == null) {
			return null;
		}
		feral.snapTo(x + 0.5, y, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
		feral.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.EVENT, null);
		makeFeral(feral);
		if (corpse && !FutureGuns.arm(feral, random)) {
			// a zombie player is never unarmed (no TaCZ, no guns): leave it out
			feral.discard();
			return null;
		}
		if (corpse) {
			FutureFlashlights.carry(feral, random);
		}
		return level.addFreshEntity(feral) ? feral : null;
	}

	/** A zombie turned feral: slow under your eye, keener, and it never stops hunting. */
	public static void makeFeral(Mob feral) {
		feral.addTag(TAG);
		AttributeInstance speed = feral.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			pace(speed);
		}
		AttributeInstance follow = feral.getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null) {
			follow.setBaseValue(Math.max(follow.getBaseValue(), FOLLOW_RANGE));
		}
	}
}
