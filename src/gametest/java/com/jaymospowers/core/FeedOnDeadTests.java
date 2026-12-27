package com.jaymospowers.core;

import com.jaymoskitchen.climate.Thirst;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymospowers.core.blood.BleedOut;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for drinking from the dead and eating what's cut off them ({@link FeedOnDead}). */
public final class FeedOnDeadTests {
	private static final String VILLAGER = "{id:\"minecraft:villager\"}";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer player(final GameTestHelper helper, final BlockPos at) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		stand(helper, player, at);
		return player;
	}

	private static void stand(final GameTestHelper helper, final ServerPlayer player, final BlockPos at) {
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
	}

	/** Somebody's body, with no wound on it. */
	private static CorpseEntity body(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		// (one that doesn't tick by itself, so it leaves the one body)
		final UUID id = UUID.randomUUID();
		final ServerPlayer dead = FakePlayer.get(helper.getLevel(), new GameProfile(id, "dead" + id.toString().substring(0, 8)));
		dead.setGameMode(GameType.SURVIVAL);
		stand(helper, dead, new BlockPos(3, 1, 3));
		dead.setHealth(0.0F);
		dead.die(dead.damageSources().generic());
		PlayerCorpses.spawn(dead);
		final List<CorpseEntity> bodies = helper.getLevel().getEntitiesOfClass(CorpseEntity.class, dead.getBoundingBox().inflate(3.0),
			one -> one.owner().filter(dead.getUUID()::equals).isPresent());
		check(helper, bodies.size() == 1, "one body, not %s", bodies.size());
		return bodies.getFirst();
	}

	@GameTest
	public void aBodyIsDrunkFromOnlyOnceItsCutOpen(final GameTestHelper helper) {
		final CorpseEntity body = body(helper);
		final ServerPlayer drinker = player(helper, new BlockPos(4, 1, 3));
		check(helper, !FeedOnDead.drinkable(drinker, body), "a whole body has nothing to drink from");
		FeedOnDead.opened(body);
		check(helper, FeedOnDead.drinkable(drinker, body), "cut open, it has");
		final float held = body.getAttachedOrElse(BleedOut.CORPSE_LEFT, 0.0F);
		check(helper, held > FeedOnDead.GULP, "it holds its blood: %s", held);
		drinker.setAttached(Thirst.WATER, 5);
		final List<Object[]> seen = new ArrayList<>();
		final Consumer<Object[]> eyes = what -> {
			if (what[0] == drinker) {
				seen.add(what);
			}
		};
		FeedOnDead.SEEN.add(eyes);
		try {
			check(helper, FeedOnDead.drink(drinker, body), "they drink");
			check(helper, FeedOnDead.drink(drinker, body), "and are still at it");
		} finally {
			FeedOnDead.SEEN.remove(eyes);
		}
		final float left = body.getAttachedOrElse(BleedOut.CORPSE_LEFT, 0.0F);
		check(helper, Math.abs(held - left - FeedOnDead.GULP) < 0.01F, "one gulp a second, out of its own blood: %s of %s left", left, held);
		check(helper, Thirst.water(drinker) == 8, "it quenches thirst: %s", Thirst.water(drinker));
		check(helper, drinker.hasEffect(MobEffects.NAUSEA), "and turns the stomach of one who isn't used to it");
		check(helper, seen.size() == 1 && "drink".equals(seen.getFirst()[2]) && Boolean.TRUE.equals(seen.getFirst()[4]), "seen once, drinking from a person");
		drinker.discard();
		body.discard();
		helper.succeed();
	}

	@GameTest
	public void aBodyHasOnlySoMuchBlood(final GameTestHelper helper) {
		final CorpseEntity body = body(helper);
		FeedOnDead.opened(body);
		body.setAttached(BleedOut.CORPSE_LEFT, 0.2F);
		final ServerPlayer first = player(helper, new BlockPos(4, 1, 3)), second = player(helper, new BlockPos(2, 1, 3));
		first.setAttached(Wroth.OF_IT, true);
		first.setAttached(Thirst.WATER, 5);
		second.setAttached(Thirst.WATER, 5);
		check(helper, FeedOnDead.drink(first, body), "the last of it");
		check(helper, !first.hasEffect(MobEffects.NAUSEA), "the Wroth-born keep it down");
		check(helper, !FeedOnDead.drink(second, body) && !FeedOnDead.drinkable(second, body), "then there's none");
		FeedOnDead.opened(body);
		check(helper, !FeedOnDead.drinkable(second, body), "and cutting it again brings none back");
		first.discard();
		second.discard();
		body.discard();
		helper.succeed();
	}

	/** (three bites, a second apart: longer than a test is given unless it asks) */
	@GameTest(maxTicks = 100)
	public void aSeveredLimbIsEaten(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(3, 0, 3), Blocks.STONE);
		final ServerPlayer eater = player(helper, new BlockPos(3, 1, 4));
		final SeveredPart arm = SeveredPart.drop(helper.getLevel(), VILLAGER, Dismember.RIGHT_ARM, 1.95F, 0.0F,
			Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3))), Vec3.ZERO, 0x7A0000);
		eater.getFoodData().setFoodLevel(20);
		check(helper, !FeedOnDead.eat(eater, arm), "not on a full stomach");
		eater.getFoodData().setFoodLevel(6);
		check(helper, FeedOnDead.eat(eater, arm), "a bite");
		check(helper, eater.getFoodData().getFoodLevel() == 6 + FeedOnDead.FOOD_OTHERS, "it's food: %s", eater.getFoodData().getFoodLevel());
		check(helper, !arm.isRemoved(), "with some left");
		helper.runAfterDelay(FeedOnDead.EVERY + 1, () -> {
			check(helper, FeedOnDead.eat(eater, arm), "a second");
			helper.runAfterDelay(FeedOnDead.EVERY + 1, () -> {
				check(helper, FeedOnDead.eat(eater, arm) && arm.isRemoved(), "a third, and it's gone");
				eater.discard();
				helper.succeed();
			});
		});
	}
}
