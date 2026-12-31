package com.jaymoskingdoms.night.werewolves;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.world.woodland.ChoppedLog;
import com.jaymoskingdoms.world.woodland.Trees;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Claw marks on trees (Andy: "you should also be able to see gashes in the trees like bears would scratch, drawn
 * vertically or horizontally with our tree gouging"). A bear or big cat ({@link #CLAWERS}) idling beside a tree now and
 * then rakes its claws down the trunk, or across it, marking it the way real bears and cats mark theirs: the grooves are
 * cut into the log's wood ({@link ChoppedLog#claw}, {@link WoodVolume#gash}) and stay, bark outside, pale wood in the
 * groove. Only a living tree's trunk (not a build's logs), only by a beast at ease (not hunting or fighting), and only
 * near players, a few beasts looked at every few seconds, so it costs next to nothing.
 */
public final class ClawMarks {
	/** The beasts that mark trees with their claws. */
	public static final TagKey<EntityType<?>> CLAWERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("tree_clawers"));

	/** How often (ticks) the beasts near players are looked at, how near (blocks) they must be, and the chance each claws a tree then. */
	static final int CHECK = 100;
	static final double NEAR = 64.0;
	static final float CHANCE = 0.12F;
	/** How far (blocks, side to side) a trunk can be from the beast for it to reach. */
	static final int REACH = 2;
	/** The share of rakes that run up the trunk (the rest go across it). */
	static final float VERTICAL = 0.7F;

	private static int clock;

	private ClawMarks() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ClawMarks::tick);
	}

	private static void tick(MinecraftServer server) {
		if (++clock % CHECK != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			Set<Integer> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR),
					m -> m.getType().builtInRegistryHolder().is(CLAWERS))) {
					if (seen.add(mob.getId()) && atEase(mob) && level.getRandom().nextFloat() < CHANCE) {
						claw(level, mob);
					}
				}
			}
		}
	}

	/** A beast free to mark a tree: grown, on its feet on the ground, not hunting, fighting or ridden. */
	private static boolean atEase(Mob mob) {
		return mob.isAlive() && !mob.isBaby() && mob.onGround() && !mob.isInWater() && mob.getTarget() == null
			&& !mob.isPassenger() && !mob.isVehicle() && !mob.isNoAi() && mob.getLastHurtByMob() == null;
	}

	/** {@code mob} rakes the nearest living tree trunk within reach of it, if there is one. */
	static void claw(ServerLevel level, Mob mob) {
		BlockPos trunk = trunk(level, mob);
		if (trunk == null) {
			return;
		}
		Vec3 centre = Vec3.atCenterOf(trunk);
		double dx = mob.getX() - centre.x, dz = mob.getZ() - centre.z;
		Direction face = Math.abs(dx) > Math.abs(dz) ? (dx > 0.0 ? Direction.EAST : Direction.WEST) : (dz > 0.0 ? Direction.SOUTH : Direction.NORTH);
		BlockState real = ChoppedLog.real(level, trunk, level.getBlockState(trunk));
		boolean vertical = level.getRandom().nextFloat() < VERTICAL;
		if (!ChoppedLog.claw(level, trunk, face, vertical, level.getRandom().nextLong())) {
			return;
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(centre.x, centre.y, centre.z);
		Vec3 side = centre.add(face.getStepX() * 0.55, 0.0, face.getStepZ() * 0.55);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), side.x, side.y, side.z, 6, 0.15, 0.3, 0.15, 0.02);
		level.playSound(null, side.x, side.y, side.z, SoundEvents.AXE_SCRAPE.value(), SoundSource.NEUTRAL, 0.7F,
			0.7F + level.getRandom().nextFloat() * 0.2F);
	}

	/**
	 * The upright trunk log of a living tree nearest {@code mob}'s shoulders within {@link #REACH} of it (at its shoulder
	 * height first, then the block above its feet, then its feet), with open ground on the beast's side; null if none.
	 */
	private static @Nullable BlockPos trunk(ServerLevel level, Mob mob) {
		BlockPos feet = mob.blockPosition();
		int shoulder = Math.max(1, (int)Math.floor(mob.getBbHeight() * 0.8));
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (int up : new int[] {shoulder, 1, 0}) {
			for (int x = -REACH; x <= REACH; x++) {
				for (int z = -REACH; z <= REACH; z++) {
					BlockPos p = feet.offset(x, up, z);
					BlockState state = level.getBlockState(p);
					if (!upright(state)) {
						continue;
					}
					double d = mob.position().distanceToSqr(Vec3.atBottomCenterOf(p));
					if (d < bestDist && open(level, p, mob)) {
						best = p;
						bestDist = d;
					}
				}
			}
			if (best != null) {
				break;
			}
		}
		return best != null && living(level, best) ? best : null;
	}

	/** Whether the trunk at {@code p} is a living tree's: up it to its crown, living leaves there (a build's logs have none). */
	private static boolean living(ServerLevel level, BlockPos p) {
		BlockPos top = p;
		for (int i = 0; i < 24 && level.getBlockState(top.above()).is(BlockTags.LOGS); i++) {
			top = top.above();
		}
		return Trees.natural(level, top);
	}

	/** A standing log (a whole one, or one cut into but not through). */
	private static boolean upright(BlockState state) {
		return state.is(BlockTags.LOGS) && !ChoppedLog.through(state)
			&& (!state.hasProperty(BlockStateProperties.AXIS) || state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y);
	}

	/** Whether the side of the log at {@code p} that faces {@code mob} is open (its claws can reach the bark). */
	private static boolean open(ServerLevel level, BlockPos p, Mob mob) {
		double dx = mob.getX() - (p.getX() + 0.5), dz = mob.getZ() - (p.getZ() + 0.5);
		Direction face = Math.abs(dx) > Math.abs(dz) ? (dx > 0.0 ? Direction.EAST : Direction.WEST) : (dz > 0.0 ? Direction.SOUTH : Direction.NORTH);
		return level.getBlockState(p.relative(face)).getCollisionShape(level, p.relative(face)).isEmpty();
	}
}
