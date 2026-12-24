package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "add great apes that rarely walk the verdant world. they dont turn back into MCA until defeated, then will thank
 * you, but will run away after". Now and then ({@link #CHANCE} each {@link #ROLL_EVERY} ticks for each player there) a
 * Warrior-born villager is found out in the Verdant World swollen into the wild Great Ape ({@link VillagerApe}'s, its
 * stomps, berserk quarry and running from blows). No moon or daylight shrinks it: it stays the ape until it's beaten,
 * brought down by blows to the legs or worn down to {@link #GIVE_IN} of its health (a killing blow only beats it). Then it
 * shrinks back, thanks the one nearest, and runs off into the wild, and is gone once no one sees it.
 *
 * <p>With Kingdoms and MCA it's an MCA villager of no settlement (Kingdoms' {@code ZFighterFolk#wildApe}); without them, a
 * plain villager marked Warrior-born.
 */
final class VerdantApes {
	/** The Verdant World. */
	static final ResourceKey<Level> VERDANT = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("verdant_world"));
	/** Marks one still wild (no moon ends it), and one beaten and running off. */
	static final String WILD = "jaymospowers_verdant_ape", BEATEN = "jaymospowers_verdant_ape_beaten";
	/** How often each player there is rolled for (ticks), the chance, and how many may roam a world at once. */
	static final int ROLL_EVERY = 600;
	static final float CHANCE = 0.02F;
	static final int MOST = 2;
	/** How far off it's found (blocks), and how far from another of them. */
	static final double NEAR = 40.0, FAR = 72.0, APART = 160.0;
	/** Worn down to this share of its health, it gives in. */
	static final float GIVE_IN = 0.25F;
	/** It runs this long after its thanks (ticks), and is gone once no player is this near (blocks), or after the longest. */
	static final long RUN_TICKS = 240L, RUN_MOST = 2400L;
	static final double GONE = 64.0;

	private static final class Run {
		final Mob mob;
		long until = -1L;
		Vec3 from = Vec3.ZERO;

		Run(Mob mob) {
			this.mob = mob;
		}
	}

	private static final Set<Mob> LOOSE = Collections.newSetFromMap(new WeakHashMap<>());
	private static final List<Run> RUNNING = new ArrayList<>();
	private static final List<Mob> WAKING = new ArrayList<>();

	private static @Nullable Method spawn;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms") && FabricLoader.getInstance().isModLoaded("mca")) {
			try {
				spawn = Class.forName("com.jaymoskingdoms.ZFighterFolk").getMethod("wildApe", ServerLevel.class, Vec3.class, float.class,
					boolean.class, String.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				spawn = null;
			}
		}
	}

	private VerdantApes() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(VerdantApes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOOSE.clear();
			RUNNING.clear();
			WAKING.clear();
		});
		// (after VillagerApe's own load, which wakes it as itself): saved while wild, it's the ape again
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.entityTags().contains(WILD)) {
				WAKING.add(mob);
			} else if (entity instanceof Mob mob && mob.entityTags().contains(BEATEN)) {
				RUNNING.add(new Run(mob));
			}
		});
		// a killing blow only beats it
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof Mob mob && wild(mob)) {
				mob.setHealth(1.0F);
				VillagerApe.beat(mob);
				return false;
			}
			return true;
		});
	}

	/** One of the Verdant World's apes, still wild: no moon or daylight ends it. */
	static boolean wild(LivingEntity mob) {
		return mob.entityTags().contains(WILD) && VillagerApe.raging(mob);
	}

	/** It's beaten: no longer wild; it'll thank and run once it's itself again. */
	static void beaten(Mob mob, ServerLevel level) {
		mob.removeTag(WILD);
		mob.addTag(BEATEN);
		LOOSE.remove(mob);
		RUNNING.add(new Run(mob));
	}

	private static void tick(MinecraftServer server) {
		if (!WAKING.isEmpty()) {
			for (Mob mob : new ArrayList<>(WAKING)) {
				if (mob.isAlive() && mob.level() instanceof ServerLevel level && !VillagerApe.tracked(mob)) {
					VillagerApe.turn(mob, level, level.getGameTime(), "message.jaymospowers.verdant_ape_seen");
					LOOSE.add(mob);
				}
			}
			WAKING.clear();
		}
		if (!RUNNING.isEmpty()) {
			RUNNING.removeIf(VerdantApes::run);
		}
		if (server.getTickCount() % ROLL_EVERY != 0) {
			return;
		}
		ServerLevel level = server.getLevel(VERDANT);
		if (level == null) {
			return;
		}
		LOOSE.removeIf(mob -> !mob.isAlive() || mob.isRemoved() || !wild(mob));
		for (ServerPlayer player : level.players()) {
			if (LOOSE.size() >= MOST) {
				return;
			}
			if (!player.isSpectator() && !player.isCreative() && player.getRandom().nextFloat() < CHANCE) {
				find(level, player);
			}
		}
	}

	/** One is found out in the wild, somewhere off from {@code player}. */
	private static void find(ServerLevel level, Player player) {
		for (Mob other : LOOSE) {
			if (other.level() == level && other.distanceToSqr(player) < APART * APART) {
				return;
			}
		}
		double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
		double far = NEAR + player.getRandom().nextDouble() * (FAR - NEAR);
		int x = (int)Math.floor(player.getX() + Math.cos(angle) * far), z = (int)Math.floor(player.getZ() + Math.sin(angle) * far);
		if (!level.hasChunkAt(new BlockPos(x, 0, z))) {
			return;
		}
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		if (!level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty() || !level.getBlockState(at.below()).isSolid()
			|| !level.canSeeSky(at)) {
			return;
		}
		Vec3 spot = Vec3.atBottomCenterOf(at);
		float yaw = player.getRandom().nextFloat() * 360.0F;
		boolean female = player.getRandom().nextBoolean();
		Mob mob = null;
		if (spawn != null) {
			try {
				mob = spawn.invoke(null, level, spot, yaw, female, WILD) instanceof Mob m ? m : null;
			} catch (ReflectiveOperationException | RuntimeException e) {
				mob = null;
			}
		} else {
			mob = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (mob != null) {
				mob.snapTo(spot.x, spot.y, spot.z, yaw, 0.0F);
				mob.addTag(WILD);
				mob.addTag(VillagerApe.WARRIOR);
				mob.addTag(VillagerApe.TAIL_WRAPPED);
				mob.setPersistenceRequired();
				if (!level.addFreshEntity(mob)) {
					mob = null;
				}
			}
		}
		if (mob == null) {
			return;
		}
		mob.addTag(WILD);
		VillagerApe.turn(mob, level, level.getGameTime(), "message.jaymospowers.verdant_ape_seen");
		LOOSE.add(mob);
	}

	/** One beaten: once it's itself again it thanks the one nearest and runs; true once it's gone (or done running). */
	private static boolean run(Run run) {
		Mob mob = run.mob;
		if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
			return true;
		}
		if (VillagerApe.tracked(mob)) {
			// still shrinking back
			return false;
		}
		long now = level.getGameTime();
		if (run.until < 0L) {
			Player near = level.getNearestPlayer(mob, VillagerApe.TELL_RANGE);
			run.from = near != null ? near.position() : mob.position();
			run.until = now + RUN_MOST;
			if (near != null) {
				mob.getLookControl().setLookAt(near);
				Component thanks = Component.translatable("message.jaymospowers.verdant_ape_thanks", mob.getDisplayName()).withStyle(ChatFormatting.GREEN);
				com.jaymospowers.core.InWorld.seen(level, mob.position(), VillagerApe.TELL_RANGE, thanks);
			}
			return false;
		}
		boolean seen = level.getNearestPlayer(mob, GONE) != null;
		if (now >= run.until || !seen && now >= run.until - RUN_MOST + RUN_TICKS) {
			// off into the wild
			mob.removeTag(BEATEN);
			if (!seen) {
				mob.discard();
			}
			return true;
		}
		if (now % 20 == 0) {
			Vec3 away = mob.position().subtract(run.from).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			Vec3 to = mob.position().add(away.scale(16.0));
			BlockPos goal = BlockPos.containing(to.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int)Math.floor(to.x), (int)Math.floor(to.z)), to.z);
			mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(goal, 0.9F, 1));
			mob.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.3);
		}
		return false;
	}
}
