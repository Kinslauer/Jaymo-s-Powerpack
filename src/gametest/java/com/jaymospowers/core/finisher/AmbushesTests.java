package com.jaymospowers.core.finisher;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.AmbushScenes;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.power.web.WebHanging;
import com.jaymospowers.power.web.WebParkour;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.Webbed;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.Vec3;

/** The takedowns a spot makes: which spot offers which, that each plays out and ends as it should, and who they're never offered on. */
public final class AmbushesTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Stone from {@code x0 y0 z0} to {@code x1 y1 z1}. */
	private static void stone(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
			helper.setBlock(pos, Blocks.STONE);
		}
	}

	private static ServerPlayer player(GameTestHelper helper, boolean web, double x, double y, double z, float yaw) {
		stone(helper, 0, 0, 0, 7, 0, 7);
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(x, y, z));
		player.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		player.setOnGround(true);
		if (web) {
			Powers.set(player, WebPower.INSTANCE);
		}
		return player;
	}

	private static Mob foe(GameTestHelper helper, EntityType<? extends Mob> type, double x, double y, double z, float yaw) {
		Mob foe = helper.spawn(type, new Vec3(x, y, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setBaby(false);
		foe.setNoAi(true);
		foe.setPersistenceRequired();
		foe.setYRot(yaw);
		foe.setYBodyRot(yaw);
		foe.setYHeadRot(yaw);
		foe.setOnGround(true);
		return foe;
	}

	private static void cling(ServerPlayer player, Direction side) {
		player.setOnGround(false);
		player.setAttached(WebParkour.MOVE, WebParkour.CLING * 8 + side.get3DDataValue() + 1);
	}

	private static void leave(GameTestHelper helper, ServerPlayer player, LivingEntity... bodies) {
		for (LivingEntity body : bodies) {
			body.discard();
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	/** Pressed, and the move it ought to be. */
	private static Stage press(GameTestHelper helper, ServerPlayer player, Mob foe, boolean spare, Kind kind) {
		check(helper, Ambushes.offers(player, foe, spare), "%s is offered", kind);
		Finishers.takedown(player, foe.getId(), !spare, false);
		Finishers.Finish now = Finishers.of(player);
		check(helper, now != null && now.type() == kind, "%s begins: %s", kind, now == null ? null : now.type());
		return Stage.of(player);
	}

	/** Killed by it, and lying where the scene put them. */
	private static void kills(GameTestHelper helper, ServerPlayer player, Mob foe, Kind kind) {
		Stage stage = press(helper, player, foe, false, kind);
		Vec3 down = stage.landing(Stage.scene(kind));
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, !foe.isAlive(), "they're dead");
			check(helper, foe.position().distanceTo(down) < 1.0, "where it put them, %s, not at %s", down, foe.position());
			leave(helper, player, foe);
		});
	}

	@GameTest
	public void everySceneKeepsItsMovesTime(GameTestHelper helper) {
		int scenes = 0;
		for (Kind kind : Kind.values()) {
			if (kind.ambush() || kind == Kind.D_POUNCE) {
				scenes++;
				Scene scene = AmbushScenes.of(kind.name());
				check(helper, scene != null && Stage.scene(kind) == scene && scene.length == kind.length && scene.kill == kind.kill(), "%s and its scene keep time", kind);
				float[] down = scene.foe.sample(scene.kill, new float[Scene.CHANNELS]);
				check(helper, scene.held || Math.abs(down[Scene.UP] - Scene.LYING) < 0.25F, "%s ends with them flat on the floor, not %s off it", kind, down[Scene.UP]);
			}
		}
		check(helper, scenes == 11, "eleven of them, not %s", scenes);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void downALineOnToThem(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 1.4, 4.0, 1.4, -45.0F);
		stone(helper, 0, 1, 0, 1, 3, 1);
		kills(helper, player, foe(helper, EntityTypes.HUSK, 4.7, 1.0, 4.7, 0.0F), Kind.A_ZIP_KICK);
	}

	@GameTest(maxTicks = 120)
	public void yankedUpAndStuckToTheWallUnderYou(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 4.0, 1.6, 0.0F);
		stone(helper, 0, 1, 0, 7, 3, 1);
		Mob foe = foe(helper, EntityTypes.VINDICATOR, 4.5, 1.0, 3.5, 0.0F);
		Stage stage = press(helper, player, foe, true, Kind.A_STICK);
		Vec3 at = stage.landing(Stage.scene(Kind.A_STICK));
		helper.runAfterDelay(80, () -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, foe.isAlive() && !Downed.isDowned(foe), "alive");
			check(helper, foe.position().distanceTo(at) < 0.1 && foe.getY() > helper.absoluteVec(new Vec3(0.0, 1.5, 0.0)).y, "stuck at %s, not %s", at, foe.position());
			check(helper, foe.hasAttached(WebHanging.FLAT) && foe.isNoGravity() && foe.getAttachedOrElse(Webbed.LAYERS, 0) > 0, "flat to it, in web");
			check(helper, !foe.isInWall(), "and not in it");
			foe.removeEffect(foe.getActiveEffects().iterator().next().getEffect());
			helper.runAfterDelay(3, () -> {
				check(helper, !foe.isNoGravity() && !foe.hasAttached(WebHanging.FLAT), "the web gone, they come down");
				leave(helper, player, foe);
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void fromTheWallItselfToo(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 4.0, 1.3, 0.0F);
		stone(helper, 0, 1, 0, 7, 6, 0);
		cling(player, Direction.NORTH);
		kills(helper, player, foe(helper, EntityTypes.HUSK, 4.5, 1.0, 2.9, 0.0F), Kind.A_STICK_WALL);
	}

	@GameTest(maxTicks = 130)
	public void offTheCeilingAndHungFromIt(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 4.2, 2.3, 0.0F);
		stone(helper, 0, 6, 0, 7, 6, 7);
		cling(player, Direction.UP);
		Mob foe = foe(helper, EntityTypes.VINDICATOR, 4.5, 1.0, 4.5, 0.0F);
		press(helper, player, foe, true, Kind.A_CEILING);
		helper.runAfterDelay(100, () -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, foe.isAlive() && foe.hasAttached(WebPower.HITCH), "alive, on a line");
			check(helper, foe.getY() > helper.absoluteVec(new Vec3(0.0, 1.3, 0.0)).y, "off the floor: %s", foe.getY());
			leave(helper, player, foe);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void offTheEdge(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 4.0, 2.1, 0.0F);
		stone(helper, 0, 1, 0, 7, 3, 3);
		kills(helper, player, foe(helper, EntityTypes.HUSK, 4.5, 4.0, 3.4, 0.0F), Kind.A_EDGE);
	}

	private static void hatch(GameTestHelper helper, int y, Block block) {
		stone(helper, 0, y, 0, 7, y, 7);
		helper.setBlock(4, y, 4, block.defaultBlockState());
	}

	@GameTest(maxTicks = 200)
	public void downThroughTheHatchAndItShutsAgain(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 1.0, 4.5, 0.0F);
		hatch(helper, 3, Blocks.OAK_TRAPDOOR);
		Mob foe = foe(helper, EntityTypes.HUSK, 4.5, 3.1875, 4.5, 0.0F);
		check(helper, Ambushes.unseenBy(player) == foe, "found, though you can't be looking at them");
		press(helper, player, foe, false, Kind.A_HATCH);
		boolean[] open = {false};
		helper.onEachTick(() -> open[0] |= helper.getBlockState(new BlockPos(4, 3, 4)).getValue(TrapDoorBlock.OPEN));
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !foe.isAlive(), "they're dead, and it's over");
			check(helper, foe.getY() < helper.absoluteVec(new Vec3(0.0, 2.0, 0.0)).y, "down where you are");
			check(helper, open[0] && !helper.getBlockState(new BlockPos(4, 3, 4)).getValue(TrapDoorBlock.OPEN), "it opened, and it's shut");
			leave(helper, player, foe);
		});
	}

	@GameTest(maxTicks = 200)
	public void throughAGrateToo(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 1.0, 4.5, 0.0F);
		hatch(helper, 3, Blocks.COPPER_BLOCK.weathering().unaffected());
		Mob foe = foe(helper, EntityTypes.HUSK, 4.5, 4.0, 4.5, 0.0F);
		check(helper, !Ambushes.offers(player, foe, false), "not through a solid block");
		Block grate = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("copper_grate"));
		helper.setBlock(4, 3, 4, grate);
		press(helper, player, foe, false, Kind.A_HATCH);
		boolean[] gone = {false};
		helper.onEachTick(() -> gone[0] |= helper.getBlockState(new BlockPos(4, 3, 4)).isAir());
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !foe.isAlive(), "they're dead, and it's over");
			check(helper, gone[0] && helper.getBlockState(new BlockPos(4, 3, 4)).is(grate), "out of the way, and back");
			leave(helper, player, foe);
		});
	}

	@GameTest(maxTicks = 100)
	public void pastYouDownTheLadder(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 3.0, 4.5, 0.0F);
		stone(helper, 4, 1, 5, 4, 4, 5);
		for (int y = 1; y < 5; y++) {
			helper.setBlock(new BlockPos(4, y, 4), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
		}
		hatch(helper, 5, Blocks.SPRUCE_TRAPDOOR);
		player.setOnGround(false);
		kills(helper, player, foe(helper, EntityTypes.HUSK, 4.5, 5.1875, 4.5, 0.0F), Kind.A_SHAFT);
	}

	@GameTest(maxTicks = 100)
	public void draggedOverYourCoverByAnyone(GameTestHelper helper) {
		ServerPlayer player = player(helper, false, 4.5, 1.0, 2.6, 0.0F);
		stone(helper, 0, 1, 3, 7, 1, 3);
		Mob foe = foe(helper, EntityTypes.HUSK, 4.5, 1.0, 4.5, 90.0F);
		check(helper, !Ambushes.offers(player, foe, false), "not stood up in plain sight");
		player.setShiftKeyDown(true);
		foe.setTarget(player);
		check(helper, !Ambushes.offers(player, foe, false), "nor on one who's after you");
		foe.setTarget(null);
		kills(helper, player, foe, Kind.A_COVER);
	}

	@GameTest(maxTicks = 100)
	public void theirOwnWeaponInYourHand(GameTestHelper helper) {
		ServerPlayer player = player(helper, false, 4.5, 1.0, 1.7, 0.0F);
		Mob foe = foe(helper, EntityTypes.HUSK, 4.5, 1.0, 3.2, 180.0F);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.setDamageValue(7);
		foe.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
		check(helper, !Ambushes.offers(player, foe, false), "not with their guard up");
		Opening.offer(foe, true);
		check(helper, Ambushes.offers(player, foe, false), "broken, it's there to be had");
		for (int i = 0; i < 60 && !Ambushes.begin(helper.getLevel(), player, foe, false); i++) {
			// (only now and then, close to)
		}
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.A_WRENCH, "and it's had");
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !foe.isAlive(), "they're dead");
			check(helper, player.getMainHandItem().is(Items.IRON_SWORD) && player.getMainHandItem().getDamageValue() == 7, "and it's yours: %s", player.getMainHandItem());
			check(helper, foe.getMainHandItem().isEmpty(), "not theirs");
			leave(helper, player, foe);
		});
	}

	@GameTest(maxTicks = 100)
	public void snatchedOnALineFromFurtherOff(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 1.0, 1.0, 0.0F);
		Mob foe = foe(helper, EntityTypes.VINDICATOR, 4.5, 1.0, 5.9, 180.0F);
		foe.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
		Opening.offer(foe, true);
		press(helper, player, foe, true, Kind.A_WRENCH_LINE);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && foe.isAlive() && Downed.isDowned(foe), "out cold, and it's over");
			check(helper, player.getMainHandItem().is(Items.IRON_AXE), "and it's yours: %s", player.getMainHandItem());
			helper.assertEntityNotPresent(EntityTypes.ITEM);
			leave(helper, player, foe);
		});
	}

	@GameTest(maxTicks = 100)
	public void droppedOnAndWebbedDown(GameTestHelper helper) {
		ServerPlayer player = player(helper, true, 4.5, 3.0, 3.0, 0.0F);
		Mob foe = foe(helper, EntityTypes.VINDICATOR, 4.5, 1.0, 3.0, 0.0F);
		Downed.knockOut(helper.getLevel(), foe, 400, true, "message.jaymospowers.drop.knocked_down");
		Finishers.drop(helper.getLevel(), player, foe, Kind.D_FIST, false);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.D_POUNCE, "a web slinger's own way down");
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && foe.isAlive() && Downed.isDowned(foe), "down and alive");
			check(helper, foe.getAttachedOrElse(Webbed.LAYERS, 0) > 0, "and webbed there");
			leave(helper, player, foe);
		});
	}

	@GameTest
	public void onlyAWebSlingersAndOnlyOnTheUnaware(GameTestHelper helper) {
		ServerPlayer player = player(helper, false, 4.5, 4.0, 1.6, 0.0F);
		stone(helper, 0, 1, 0, 7, 3, 1);
		Mob foe = foe(helper, EntityTypes.HUSK, 4.5, 1.0, 3.5, 0.0F);
		check(helper, !Ambushes.offers(player, foe, false), "nobody else hauls them up");
		Powers.set(player, WebPower.INSTANCE);
		check(helper, Ambushes.offers(player, foe, false), "a web slinger does");
		foe.setTarget(player);
		check(helper, !Ambushes.offers(player, foe, false), "not one who's seen them");
		foe.setTarget(null);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		check(helper, !Ambushes.offers(player, foe, false), "nor with a sword out");
		leave(helper, player, foe);
		helper.succeed();
	}
}
