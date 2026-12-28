package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A strike team comes down in its own pod, two to four soldiers step out of it with their drones, and it goes up again (Andy's pick). */
public final class StrikePodTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 900)
	public void aStrikeTeamStepsOutOfItsPod(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 120, 4)).offset(0, 0, 900);
		final int half = 52;
		for (int x = -5; x <= 5; x++) {
			for (int z = -5; z <= 5; z++) {
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final AABB all = new AABB(at).inflate(80.0, 160.0, 80.0);
		final PodEntity[] pod = {null};
		final boolean[] out = {false};
		helper.succeedWhen(() -> {
			if (pod[0] == null) {
				check(helper, Loaded.made(level, at.offset(-half, 0, -half), at.offset(half, 0, half)) && level.isPositionEntityTicking(at.offset(half, 0, half))
					&& level.isPositionEntityTicking(at.offset(-half, 0, -half)), "the ground isn't there yet");
				for (final BlockPos p : BlockPos.betweenClosed(at.offset(-half, -1, -half), at.offset(half, -1, half))) {
					level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
				}
				final Vec3 stand = Vec3.atBottomCenterOf(at);
				player.snapTo(stand.x, stand.y, stand.z, 0.0F, 0.0F);
				check(helper, StrikeTeams.land(level, player), "no ground for a pod");
				pod[0] = level.getEntitiesOfClass(PodEntity.class, all).getFirst();
				check(helper, pod[0].look() == PodLook.DROP, "it looks like %s", pod[0].look());
			}
			final List<Mob> team = level.getEntitiesOfClass(Mob.class, all, StrikeTeams::member);
			if (!out[0]) {
				final long men = team.stream().filter(m -> !(m instanceof SentryDrone)).count();
				check(helper, !team.isEmpty(), "still falling");
				JaymosPowers.LOGGER.info("Strike team: {} men, {} drones", men, team.size() - men);
				check(helper, men >= StrikeTeams.MEN_LEAST && men <= StrikeTeams.MEN && team.size() - men == StrikeTeams.DRONES, "%s men of %s", men, team.size());
				check(helper, team.stream().noneMatch(m -> m.getBoundingBox().intersects(pod[0].getBoundingBox())), "one of them stands in the pod");
				out[0] = true;
			}
			check(helper, pod[0].isRemoved(), "the pod hasn't gone yet");
			team.forEach(Entity::discard);
			player.discard();
			for (final BlockPos p : BlockPos.betweenClosed(at.offset(-half, -1, -half), at.offset(half, -1, half))) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
			for (int x = -5; x <= 5; x++) {
				for (int z = -5; z <= 5; z++) {
					level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, false);
				}
			}
		});
	}
}
