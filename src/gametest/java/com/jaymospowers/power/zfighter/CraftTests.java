package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.pod.PodClimb;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import com.jaymospowers.power.zfighter.pod.ShipHull;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Other people's craft in a world's own sky (Andy's picks): nose first the way they go, drop pods fast and feet first, who steps out of them, and what they leave. */
public final class CraftTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Ground to land on high over the tests, {@code half} blocks each way, {@code spot} of them apart. */
	private static BlockPos field(final GameTestHelper helper, final int spot) {
		return helper.absolutePos(new BlockPos(4, 120, 4)).offset(0, 0, -900 - 200 * spot);
	}

	private static void awake(final ServerLevel level, final BlockPos at, final int reach, final boolean on) {
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
			}
		}
	}

	private static boolean ready(final ServerLevel level, final BlockPos at, final int half) {
		return Loaded.made(level, at.offset(-half, 0, -half), at.offset(half, 0, half)) && level.isPositionEntityTicking(at)
			&& level.isPositionEntityTicking(at.offset(half, 0, half)) && level.isPositionEntityTicking(at.offset(-half, 0, -half));
	}

	private static void floor(final ServerLevel level, final BlockPos at, final int half, final boolean on) {
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(-half, -1, -half), at.offset(half, -1, half))) {
			level.setBlock(p, (on ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
		}
	}

	/** How near its nose is to the way it went since {@code was} (cosine). */
	private static double nose(final Entity craft, final Vec3 was) {
		return Vec3.directionFromRotation(craft.getXRot(), craft.getYRot()).dot(craft.position().subtract(was).normalize());
	}

	@GameTest(maxTicks = 600)
	public void aCutterFliesInAndOutNoseFirst(final GameTestHelper helper) {
		flies(helper, 0, PodLook.CUTTER);
	}

	@GameTest(maxTicks = 600)
	public void aHunterFliesInAndOutNoseFirst(final GameTestHelper helper) {
		flies(helper, 1, PodLook.HUNTER);
	}

	@GameTest(maxTicks = 600)
	public void aSpacePodFliesInAndOutNoseFirst(final GameTestHelper helper) {
		flies(helper, 2, PodLook.OWN);
	}

	private static void flies(final GameTestHelper helper, final int spot, final PodLook look) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = field(helper, spot);
		awake(level, at, 5, true);
		final PodEntity[] craft = {null};
		final Vec3[] was = {null};
		final double[] worst = {1.0, 1.0};
		final int[] down = {-1};
		final int[] ticks = {0};
		helper.onEachTick(() -> {
			if (craft[0] == null || craft[0].isRemoved()) {
				return;
			}
			ticks[0]++;
			final PodEntity pod = craft[0];
			final double high = pod.getY() - at.getY();
			if (was[0] != null && pod.position().distanceTo(was[0]) > 0.05 && high > ZFighterPatrol.FLARE + 2.0) {
				final int way = down[0] < 0 ? 0 : 1;
				if (way == 0 || pod.getXRot() < -ZFighterPatrol.LEAVES_NOSE + 1.0F) {
					worst[way] = Math.min(worst[way], nose(pod, was[0]));
				}
			}
			was[0] = pod.position();
		});
		helper.succeedWhen(() -> {
			if (craft[0] == null) {
				check(helper, ready(level, at, 40), "the ground isn't there yet");
				floor(level, at, 6, true);
				craft[0] = ZFighterPatrol.land(level, at, 0, look, f -> down[0] = ticks[0]).pod;
				check(helper, craft[0].look() == look && craft[0].locked(), "it looks like %s", craft[0].look());
			}
			check(helper, down[0] >= 0, "it's still up at %s", craft[0].position());
			if (!craft[0].entityTags().contains(ZFighterPatrol.FLYING_TAG) && !craft[0].isRemoved()) {
				check(helper, craft[0].position().distanceTo(Vec3.atBottomCenterOf(at)) < 0.05 && craft[0].getXRot() == 0.0F && craft[0].burn() == PodEntity.PARKED, "it stands at %s, %s down", craft[0].position(), craft[0].getXRot());
				final Vec3 beside = ZFighterPatrol.beside(level, craft[0], 0, 1);
				check(helper, beside.y == at.getY() && !craft[0].getBoundingBox().inflate(0.35).contains(beside), "who steps out stands in it, at %s", beside);
				ZFighterPatrol.liftOff(level, craft[0]);
			}
			check(helper, craft[0].isRemoved(), "it hasn't gone yet");
			JaymosPowers.LOGGER.info("Craft {}: down in {} ticks, gone by {}, nose {} of its way in, {} out", look, down[0], ticks[0], worst[0], worst[1]);
			check(helper, worst[0] > 0.98 && worst[1] > 0.98, "its nose was off its way: %s in, %s out", worst[0], worst[1]);
			floor(level, at, 6, false);
			awake(level, at, 5, false);
		});
	}

	@GameTest(maxTicks = 400)
	public void aDropPodFallsFastAndOpens(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = field(helper, 3);
		awake(level, at, 3, true);
		final PodEntity[] pods = {null, null};
		final int[] down = {-1, -1};
		final long[] began = {0L};
		helper.succeedWhen(() -> {
			if (pods[0] == null) {
				check(helper, ready(level, at, 20), "the ground isn't there yet");
				floor(level, at, 16, true);
				began[0] = level.getGameTime();
				for (int i = 0; i < 2; i++) {
					final int which = i;
					pods[i] = ZFighterPatrol.dropPod(level, at.offset(i * 10, 0, 0), i == 0 ? PodLook.DROP : PodLook.LANDER, pod -> down[which] = (int) (level.getGameTime() - began[0]));
				}
			}
			check(helper, down[0] >= 0 && down[1] >= 0, "still falling, at %s", pods[0].position());
			JaymosPowers.LOGGER.info("Drop pods from {} blocks up: down in {} and {} ticks", ZFighterPatrol.DROP_HEIGHT, down[0], down[1]);
			check(helper, down[0] < 90, "it took %s ticks to come down", down[0]);
			for (final PodEntity pod : pods) {
				final int of = pod.look() == PodLook.DROP ? 4 : 6;
				final Set<BlockPos> spots = new HashSet<>();
				for (int i = 0; i < of; i++) {
					final Vec3 spot = ZFighterPatrol.beside(level, pod, i, of);
					check(helper, !pod.getBoundingBox().inflate(0.35).contains(spot), "the %s of %s stands inside it", i, of);
					spots.add(BlockPos.containing(spot));
				}
				check(helper, spots.size() == of, "%s of them step out onto %s spots", of, spots.size());
				check(helper, pod.getBbHeight() > 3.5F, "it stands only %s high", pod.getBbHeight());
				pod.discard();
			}
			floor(level, at, 16, false);
			awake(level, at, 3, false);
		});
	}

	/** Bands one after another, three at least and until a chief has flown himself: all of each in one lander (or the chief in a hunter of his own), and, beaten, a space pod left to keep. */
	@GameTest(maxTicks = 6000)
	public void aBandComesDownTogetherAndLeavesAPod(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos seat = field(helper, 5);
		awake(level, seat, 5, true);
		final AABB all = new AABB(seat).inflate(70.0, 140.0, 70.0);
		final int[] round = {-1};
		final boolean[] out = {false}, flew = {false};
		helper.succeedWhen(() -> {
			if (round[0] < 0) {
				check(helper, ready(level, seat, 62), "the ground isn't there yet");
				floor(level, seat, 62, true);
				round[0] = 0;
			}
			if (!out[0]) {
				check(helper, ZFighterRaiders.land(level, seat), "no ground for them");
				out[0] = true;
				final List<PodEntity> pods = level.getEntitiesOfClass(PodEntity.class, all);
				check(helper, pods.stream().filter(p -> p.look() == PodLook.LANDER).count() == 1 && pods.size() <= 2, "%s craft came", pods.size());
			}
			final List<PodEntity> pods = level.getEntitiesOfClass(PodEntity.class, all);
			check(helper, pods.stream().noneMatch(p -> p.entityTags().contains(ZFighterPatrol.FLYING_TAG)), "coming down");
			final List<ZFighterRogue> raiders = level.getEntitiesOfClass(ZFighterRogue.class, all);
			if (!raiders.isEmpty()) {
				JaymosPowers.LOGGER.info("Raider band {}: {} raiders out of {}", round[0], raiders.size(), pods.stream().map(PodEntity::look).toList());
				flew[0] |= pods.stream().anyMatch(p -> p.look() == PodLook.CHIEF);
				check(helper, raiders.stream().noneMatch(m -> pods.stream().anyMatch(p -> p.getBoundingBox().intersects(m.getBoundingBox()))), "one of them stands in a craft");
				check(helper, raiders.size() >= ZFighterRaiders.BAND_MIN && raiders.size() <= ZFighterRaiders.BAND_MAX, "%s raiders", raiders.size());
				raiders.forEach(r -> r.kill(level));
				raiders.forEach(Entity::discard);
				throw helper.assertionException("beaten");
			}
			final List<PodEntity> left = new ArrayList<>(pods);
			check(helper, left.stream().allMatch(p -> p.look() == PodLook.OWN), "their craft still stand");
			check(helper, !left.isEmpty() && left.stream().noneMatch(PodEntity::locked), "no pod to keep: %s left", left.size());
			check(helper, left.stream().anyMatch(p -> p.fuel() > 0 || p.maxFuel() == 0) || left.stream().anyMatch(p -> p.filled() != 0), "nothing of it left");
			left.forEach(Entity::discard);
			level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, all).forEach(Entity::discard);
			out[0] = false;
			round[0]++;
			check(helper, round[0] >= 3 && flew[0], "round %s done", round[0]);
			floor(level, seat, 62, false);
			awake(level, seat, 5, false);
		});
	}

	@GameTest(maxTicks = 600)
	public void theSolmerisOutridersFlyRoundHer(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = field(helper, 7);
		awake(level, at, 5, true);
		final Entity[] ship = {null};
		final int[] ticks = {0};
		final double[] worst = {1.0};
		final Vec3[] was = {null};
		final PodEntity[] riders = {null, null};
		helper.onEachTick(() -> {
			if (ship[0] == null || ticks[0] >= 100) {
				return;
			}
			ticks[0]++;
			SkyRiders.escort(level, ship[0]);
			final PodEntity one = SkyRiders.rider(ship[0], 0);
			if (one != null) {
				if (was[0] != null) {
					worst[0] = Math.min(worst[0], nose(one, was[0]));
				}
				was[0] = one.position();
			}
		});
		helper.succeedWhen(() -> {
			if (ship[0] == null) {
				check(helper, ready(level, at, 45), "the sky isn't there yet");
				ship[0] = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.EVENT);
				ship[0].setPos(Vec3.atBottomCenterOf(at));
			}
			check(helper, ticks[0] >= 60, "flying");
			if (riders[0] == null) {
				riders[0] = SkyRiders.rider(ship[0], 0);
				riders[1] = SkyRiders.rider(ship[0], 1);
				check(helper, riders[0] != null && riders[1] != null, "they aren't both out");
				check(helper, riders[0].look() == PodLook.OUTRIDER && Math.abs(riders[0].distanceTo(ship[0]) - SkyRiders.ROUND) < 8.0, "%s, %s off", riders[0].look(), riders[0].distanceTo(ship[0]));
				check(helper, riders[0].distanceTo(riders[1]) > SkyRiders.ROUND * 1.8, "they fly together");
				check(helper, worst[0] > 0.97, "its nose was off its way: %s", worst[0]);
				for (int i = 0; i < 4 && !riders[0].isRemoved(); i++) {
					riders[0].hurtServer(level, level.damageSources().generic(), 20.0F);
				}
				check(helper, riders[0].isRemoved(), "it can't be shot down");
			}
			check(helper, ticks[0] >= 100, "one of them lost");
			check(helper, SkyRiders.rider(ship[0], 0) == null, "the one shot down is back");
			check(helper, riders[1].isRemoved(), "the other hasn't gone home yet");
			awake(level, at, 5, false);
		});
	}

	@GameTest(maxTicks = 400)
	public void theAutopilotClimbsAlongItsNose(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = field(helper, 9);
		awake(level, at, 5, true);
		final PodEntity[] pod = {null};
		final PodClimb.Flight[] flight = {null};
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final int[] ticks = {0};
		final double[] worst = {1.0};
		helper.onEachTick(() -> {
			if (pod[0] == null || ticks[0] >= 90) {
				return;
			}
			final Vec3 was = pod[0].position();
			PodClimb.step(player, level, pod[0], flight[0], level.getMaxY() + 400, 1.0F, null, 1.0F, 1.0);
			if (++ticks[0] > 30) {
				worst[0] = Math.min(worst[0], nose(pod[0], was));
			}
		});
		helper.succeedWhen(() -> {
			if (pod[0] == null) {
				check(helper, ready(level, at, 40), "the sky isn't there yet");
				pod[0] = PodEntity.spawn(level, Vec3.atBottomCenterOf(at), true, 6);
				pod[0].setHovering(true);
				pod[0].tilt(-72.0F, 0.0F);
				flight[0] = new PodClimb.Flight(ShipHull.POD, at.getY(), true, false).rising(72.0, 1.6);
			}
			check(helper, ticks[0] >= 90, "climbing");
			final Vec3 gone = pod[0].position().subtract(Vec3.atBottomCenterOf(at));
			JaymosPowers.LOGGER.info("The autopilot's climb: {} up and {} along in {} ticks, nose {} of its way", gone.y, gone.horizontalDistance(), ticks[0], worst[0]);
			check(helper, gone.y > 60.0 && gone.horizontalDistance() < gone.y * 0.5 && worst[0] > 0.99, "it went %s, its nose %s of its way", gone, worst[0]);
			pod[0].discard();
			player.discard();
			awake(level, at, 5, false);
		});
	}
}
