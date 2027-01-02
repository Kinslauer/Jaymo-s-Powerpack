package com.jaymospowers.power.chrono;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Sneak + R at somebody else ({@link ChronoTakeBack}): back where they were, a friend with the health they had. */
public final class ChronoTakeBackTests {
	private static final Vec3 FROM = new Vec3(1.5, 2.0, 5.5), TO = new Vec3(5.5, 2.0, 5.5);
	private static final int WALK = 30;

	private static void check(GameTestHelper helper, boolean right, String what, Object... with) {
		if (!right) {
			throw helper.assertionException(String.format(what, with));
		}
	}

	private static ServerPlayer chrono(GameTestHelper helper) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "chr" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 2.0, 1.5)));
		Powers.set(player, ChronoPower.INSTANCE);
		Mastery.unlockAll(player);
		return player;
	}

	/** {@code type} walks from one side to the other, is hurt on the way, then the Chrono sneaks and presses R at it. */
	private static void walkThenTakeBack(GameTestHelper helper, EntityType<? extends Mob> type, boolean hunting, java.util.function.BiConsumer<ServerPlayer, Mob> after) {
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		ServerPlayer player = chrono(helper);
		Mob body = helper.spawnWithNoFreeWill(type, new BlockPos(1, 2, 5));
		float whole = body.getHealth();
		helper.onEachTick(() -> {
			long t = helper.getTick();
			if (t <= WALK) {
				body.setPos(helper.absoluteVec(FROM.lerp(TO, t / (double)WALK)));
				ChronoTakeBack.watch(player, helper.getLevel());
			}
		});
		helper.runAfterDelay(WALK + 2, () -> {
			body.setHealth(whole - 4.0F);
			if (hunting) {
				body.setTarget(player);
			}
			player.setShiftKeyDown(true);
			player.lookAt(EntityAnchorArgument.Anchor.EYES, body.getBoundingBox().getCenter());
			ChronoPower.INSTANCE.onKey(player, PowerKey.ABILITY_1, true);
			check(helper, !ChronoPower.rewindReady(player), "it should spend Rewind's own cooldown");
		});
		helper.runAfterDelay(WALK + 4 + ChronoTakeBack.PULL_TICKS, () -> {
			double off = body.position().distanceTo(helper.absoluteVec(FROM));
			check(helper, off < 1.0, "it should be back where it set out, not %.1f blocks off", off);
			after.accept(player, body);
			body.discard();
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void aFriendGoesBackWithTheirHealth(GameTestHelper helper) {
		walkThenTakeBack(helper, EntityTypes.COW, false, (player, cow) ->
			check(helper, cow.getHealth() == cow.getMaxHealth(), "a cow with no quarrel should be whole again, not at %s", cow.getHealth()));
	}

	@GameTest(maxTicks = 100)
	public void aFoeIsOnlyMoved(GameTestHelper helper) {
		walkThenTakeBack(helper, EntityTypes.ZOMBIE, true, (player, zombie) ->
			check(helper, zombie.getHealth() <= zombie.getMaxHealth() - 4.0F, "a foe keeps its wounds, not %s", zombie.getHealth()));
	}

	@GameTest
	public void nothingToGoBackTo(GameTestHelper helper) {
		ServerPlayer player = chrono(helper);
		Mob cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 4));
		check(helper, !ChronoTakeBack.take(player, cow), "one just met has no past to go to");
		cow.discard();
		player.discard();
		helper.succeed();
	}
}
