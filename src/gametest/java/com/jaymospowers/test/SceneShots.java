package com.jaymospowers.test;

import com.jaymospowers.client.finisher.ExecutionCamera;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.finisher.AmbushShots;
import com.jaymospowers.core.finisher.WebFinishersTests;
import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.fight.Style;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebParkour;
import com.jaymospowers.power.web.SuitFinishersTests;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteState;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOcto;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Test-only photo shoot of the two-body finishers, side on: each named in SCENE_SHOTS (commas between, "all", or "ambush" for the
 * ones a spot makes) done to a
 * husk with its guard broken (or whatever SCENE_FOE names), those in SCENE_SPARE to a vindicator and spared, a picture every
 * SCENE_STEP ticks, then the Executions page's Web tab. SCENE_VIEW "film" leaves the execution camera to it. Runs only with SCENE_SHOTS set. Screenshots land in build/clientgametest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class SceneShots implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		final String wanted = System.getenv("SCENE_SHOTS");
		if (wanted == null) {
			return;
		}
		final int step = Integer.parseInt(System.getenv().getOrDefault("SCENE_STEP", "3"));
		final String foe = System.getenv().getOrDefault("SCENE_FOE", "minecraft:husk");
		final boolean film = "film".equals(System.getenv("SCENE_VIEW"));
		final List<String> spared = List.of(System.getenv().getOrDefault("SCENE_SPARE", "").split(","));
		context.getInput().resizeWindow(480, 360);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				Powers.set(player, WebPower.INSTANCE);
				Mastery.unlockAll(player);
				player.setAttached(Mastery.RANK_POINTS, 1_000_000);
			});
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(60);
				if (ExecutionCamera.enabled() != film) {
					ExecutionCamera.toggle();
				}
			});
			for (Finishers.Kind kind : List.of("ambush", "suit", "wild").contains(wanted) ? List.<Finishers.Kind>of() : WebFinishers.all()) {
				final boolean spare = spared.contains(kind.name());
				if (!spare && !"all".equals(wanted) && !List.of(wanted.split(",")).contains(kind.name())) {
					continue;
				}
				server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().level().getEntitiesOfClass(Entity.class,
					s.getPlayerList().getPlayers().getFirst().getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard));
				// (open ground, but for what the move wants: a wall behind, a beam over it)
				server.runCommand("execute as @a run tp @s 0.5 ~ 0.5 0 0");
				context.waitTicks(3);
				final boolean wall = kind == Finishers.Kind.W_WALL_FLIP, beam = kind == Finishers.Kind.W_SWING_KICK, air = kind == Finishers.Kind.W_AIR_CATCH;
				server.runCommand("execute at @a run fill -3 ~ -2 3 ~6 -2 " + (wall ? "minecraft:bricks" : "minecraft:air"));
				server.runCommand("execute at @a run fill -3 ~5 -1 3 ~5 1 " + (beam ? "minecraft:oak_planks" : "minecraft:air"));
				if (air) {
					server.runCommand("execute at @a run tp @a ~ ~2.2 ~");
				}
				server.runCommand("execute at @a run summon " + (spare ? "minecraft:vindicator" : foe) + " ~ ~ ~1.6 {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b,Rotation:[180f,0f]}");
				context.waitTicks(air ? 1 : 12);
				SwingShots.clear(context);
				server.runOnServer(s -> {
					ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(),
						ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB), ExecutionPicks.THESE, List.of(kind.ordinal())));
					LivingEntity body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(6.0)).getFirst();
					if (spare) {
						Opening.offer(body, true);
					}
					boolean began = WebFinishers.begin(player.level(), player, body, spare);
					System.out.println("[scene-shots] " + kind + " began " + began + " on " + Stage.of(player));
				});
				context.runOnClient(client -> {
					client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
					FixedCamera.active = false;
					if (!film) {
						FixedCamera.set(-4.6, client.player.getY() - (air ? 2.0 : 0.0) + 1.9, 1.9, -90.0F, 9.0F);
					}
				});
				for (int tick = 0; tick < 58; tick += step) {
					SwingShots.clear(context);
					context.takeScreenshot(kind.name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", tick));
					context.waitTicks(step);
				}
				server.runOnServer(s -> {
					ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					System.out.println("[scene-shots] " + kind + " over: " + (Finishers.of(player) == null) + ", you at " + player.position());
				});
			}
			ambushes(context, server, wanted, spared, foe, film, step);
			bodies(context, server, wanted, spared, foe, film, step);
			wilds(context, server, wanted, film, step);
			taken(context, server, wanted, film, step);
			if (List.of(wanted.split(",")).contains("TOPPLED")) {
				toppled(context, server, foe);
			}
			FixedCamera.active = false;
			if (!"none".equals(System.getenv("SCENE_PAGE"))) {
				page(context, server, step);
			}
			System.out.println("[scene-shots] done");
		}
	}

	/** Where the two of them and the camera stand for one of the spots' takedowns, from the floor's middle, and what's built there. */
	private record Spot(Vec3 me, Vec3 foe, float foeYaw, @Nullable Direction clung, double camera, double up, double along) {
	}

	private static Spot build(final ServerLevel level, final BlockPos o, final Finishers.Kind kind) {
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-6, 0, -5), o.offset(6, 9, 12))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		switch (kind) {
			case A_ZIP_KICK, A_STICK -> {
				fill(level, o, -2, 0, -3, 2, 4, 0, Blocks.STONE_BRICKS);
				return kind == Finishers.Kind.A_STICK ? new Spot(new Vec3(0, 5, 0), new Vec3(0, 0, 2.3), 0.0F, null, 7.0, 3.5, 2.0)
					: new Spot(new Vec3(0, 5, 0), new Vec3(0, 0, 6.5), 0.0F, null, 8.5, 3.0, 4.0);
			}
			case A_STICK_WALL -> {
				fill(level, o, -2, 0, -1, 2, 8, -1, Blocks.STONE_BRICKS);
				return new Spot(new Vec3(0, 4.2, -0.2), new Vec3(0, 0, 1.6), 0.0F, Direction.NORTH, 7.0, 3.5, 1.5);
			}
			case A_CEILING -> {
				fill(level, o, -1, 5, -2, 2, 5, 7, Blocks.OAK_PLANKS);
				return new Spot(new Vec3(0, 3.2, 0.5), new Vec3(0, 0, 3.5), 0.0F, Direction.UP, 7.0, 2.3, 2.5);
			}
			case A_EDGE -> {
				fill(level, o, -2, 0, -3, 2, 3, 2, Blocks.STONE_BRICKS);
				return new Spot(new Vec3(0, 4, 0.7), new Vec3(0, 4, 2.0), 0.0F, null, 7.0, 3.0, 2.8);
			}
			case A_HATCH -> {
				fill(level, o, -2, 2, -2, 2, 2, 2, Blocks.OAK_PLANKS);
				level.setBlock(o.offset(0, 2, 0), Blocks.OAK_TRAPDOOR.defaultBlockState(), 2);
				return new Spot(new Vec3(0, 0, 0), new Vec3(0, 2.1875, 0), 0.0F, null, 5.5, 1.9, 0.5);
			}
			case A_SHAFT -> {
				fill(level, o, -2, 4, -2, 2, 4, 2, Blocks.OAK_PLANKS);
				fill(level, o, 0, 0, 1, 0, 3, 1, Blocks.STONE_BRICKS);
				fill(level, o, 0, 0, 0, 0, 3, 0, Blocks.LADDER);
				level.setBlock(o.offset(0, 4, 0), Blocks.OAK_TRAPDOOR.defaultBlockState(), 2);
				return new Spot(new Vec3(0, 2, 0), new Vec3(0, 4.1875, 0), 0.0F, null, 6.0, 2.6, 0.5);
			}
			case A_COVER -> {
				fill(level, o, -2, 0, 1, 2, 0, 1, Blocks.COBBLESTONE);
				return new Spot(new Vec3(0, 0, -0.1), new Vec3(0, 0, 2.0), 90.0F, null, 5.0, 1.9, 0.8);
			}
			case A_WRENCH_LINE -> {
				return new Spot(new Vec3(0, 0, 0), new Vec3(0, 0, 6.0), 180.0F, null, 6.5, 2.0, 2.8);
			}
			case D_POUNCE -> {
				return new Spot(new Vec3(0, 1.9, 0.9), new Vec3(0, 0, 1.3), 180.0F, null, 5.0, 1.9, 1.3);
			}
			default -> {
				return new Spot(new Vec3(0, 0, 0), new Vec3(0, 0, 1.6), 180.0F, null, 5.0, 1.9, 1.3);
			}
		}
	}

	private static void fill(final ServerLevel level, final BlockPos o, int x0, int y0, int z0, int x1, int y1, int z1, final Block block) {
		for (BlockPos p : BlockPos.betweenClosed(o.offset(x0, y0, z0), o.offset(x1, y1, z1))) {
			level.setBlock(p, block.defaultBlockState(), 2);
		}
	}

	/** The takedowns a spot makes, each on a set of its own, the same way. */
	private static void ambushes(final ClientGameTestContext context, final TestServerContext server, final String wanted, final List<String> spared, final String foe,
		final boolean film, final int step) {
		for (Finishers.Kind kind : Finishers.Kind.values()) {
			final boolean spare = spared.contains(kind.name());
			if (!kind.ambush() && kind != Finishers.Kind.D_POUNCE || !spare && !"ambush".equals(wanted) && !List.of(wanted.split(",")).contains(kind.name())) {
				continue;
			}
			final Spot[] spot = {null};
			final BlockPos[] o = {null};
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				ServerLevel level = player.level();
				level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard);
				o[0] = new BlockPos(0, level.getMinY() + 4, 0);
				player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				spot[0] = build(level, o[0], kind);
			});
			final Vec3 base = new Vec3(0.5, o[0].getY(), 0.5), me = base.add(spot[0].me()), them = base.add(spot[0].foe());
			server.runCommand("tp @a " + me.x + " " + me.y + " " + me.z + " 0 20");
			server.runCommand("summon " + (spare ? "minecraft:vindicator" : foe) + " " + them.x + " " + them.y + " " + them.z
				+ " {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b,Rotation:[" + spot[0].foeYaw() + "f,0f]}");
			context.waitTicks(12);
			if (spot[0].clung() != null || kind == Finishers.Kind.D_POUNCE || kind == Finishers.Kind.A_SHAFT) {
				server.runCommand("tp @a " + me.x + " " + me.y + " " + me.z + " 0 20");
				context.waitTicks(1);
			}
			SwingShots.clear(context);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				Mob body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(12.0)).getFirst();
				if (spot[0].clung() != null) {
					player.setOnGround(false);
					player.setAttached(WebParkour.MOVE, WebParkour.CLING * 8 + spot[0].clung().get3DDataValue() + 1);
				}
				player.setShiftKeyDown(true);
				if (kind == Finishers.Kind.D_POUNCE) {
					Downed.knockOut(player.level(), body, 400, true, "message.jaymospowers.drop.knocked_down");
					Finishers.drop(player.level(), player, body, Finishers.Kind.D_FIST, !spare);
				} else {
					if (!kind.unseen()) {
						body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(spare ? Items.IRON_AXE : Items.IRON_SWORD));
						Opening.offer(body, true);
					}
					for (int i = 0; i < 60 && Finishers.of(player) == null; i++) {
						AmbushShots.press(player, body, spare);
					}
				}
				player.setShiftKeyDown(false);
				player.removeAttached(WebParkour.MOVE);
				System.out.println("[scene-shots] " + kind + " began " + Finishers.of(player) + " on " + Stage.of(player));
			});
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				FixedCamera.active = false;
				if (!film) {
					FixedCamera.set(0.5 - spot[0].camera(), o[0].getY() + spot[0].up(), 0.5 + spot[0].along(), -90.0F, 5.0F);
				}
			});
			for (int tick = 0; tick < (kind == Finishers.Kind.A_CEILING ? 74 : 62); tick += step) {
				SwingShots.clear(context);
				context.takeScreenshot(kind.name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", tick));
				context.waitTicks(step);
			}
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				System.out.println("[scene-shots] " + kind + " over: " + (Finishers.of(player) == null) + ", you at " + player.position() + " holding " + player.getMainHandItem());
			});
		}
	}

	/** The tendrils' and the arms', two more standing by, the same way ("suit" for all of them; SCENE_ARMOR for the living armour on). */
	private static void bodies(final ClientGameTestContext context, final TestServerContext server, final String wanted, final List<String> spared, final String foe,
		final boolean film, final int step) {
		for (Finishers.Kind kind : Finishers.Kind.values()) {
			final boolean spare = spared.contains(kind.name()), tear = kind == Finishers.Kind.Y_TEAR;
			if (!kind.suit() && !kind.arms() || !spare && !"suit".equals(wanted) && !List.of(wanted.split(",")).contains(kind.name())) {
				continue;
			}
			final BlockPos[] o = {null};
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				ServerLevel level = player.level();
				level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard);
				o[0] = new BlockPos(0, level.getMinY() + 4, 0);
				build(level, o[0], kind);
				player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				if (kind.suit()) {
					player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
					player.removeAttached(RigOcto.STATE);
					player.setAttached(WebSymbiote.STATE, new WebSymbioteState(true, 80, 0, 0, WebSymbioteState.SUIT
						| (System.getenv("SCENE_ARMOR") != null ? WebSymbioteState.ARMOR | WebSymbioteState.TENDRILS : 0), -1, 80, WebSymbioteStrain.BLACK.id()));
				} else {
					player.removeAttached(WebSymbiote.STATE);
					ItemStack core = RigOcto.stack();
					core.set(Rig.CHARGE, Rig.MAX_CHARGE);
					core.set(Rig.XP, Rig.LEVEL_XP[Rig.LEVEL_XP.length - 1]);
					player.setItemSlot(EquipmentSlot.CHEST, core);
					player.setAttached(RigOcto.STATE, RigOcto.OUT);
				}
			});
			server.runCommand("tp @a 0.5 " + o[0].getY() + " 0.5 0 10");
			final String of = " {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b,Rotation:[180f,0f]}";
			server.runCommand("summon " + (spare || tear ? "minecraft:vindicator" : foe) + " 0.5 " + o[0].getY() + " 2.1" + of);
			context.waitTicks(20);
			if (!tear && kind != Finishers.Kind.Y_CRASH && kind != Finishers.Kind.O_HAMMER) {
				server.runCommand("summon " + foe + " 2.3 " + o[0].getY() + " 2.9" + of);
				server.runCommand("summon " + foe + " -1.3 " + o[0].getY() + " 3.1" + of);
			}
			context.waitTicks(3);
			SwingShots.clear(context);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(),
					ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB), ExecutionPicks.THESE, List.of(kind.ordinal())));
				Mob body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(12.0)).stream()
					.min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElseThrow();
				if (tear) {
					SuitFinishersTests.take(player.level(), body, WebSymbioteStrain.RED);
				}
				Opening.offer(body, true);
				WebFinishersTests.press(player, body, !spare);
				System.out.println("[scene-shots] " + kind + " began " + Finishers.of(player) + " on " + Stage.of(player));
			});
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				FixedCamera.active = false;
				if (!film) {
					FixedCamera.set(-4.8, o[0].getY() + 1.9, 1.9, -90.0F, 7.0F);
				}
			});
			for (int tick = 0; tick < kind.length + 6; tick += step) {
				SwingShots.clear(context);
				context.takeScreenshot(kind.name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", tick));
				context.waitTicks(step);
			}
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				System.out.println("[scene-shots] " + kind + " over: " + (Finishers.of(player) == null) + ", you at " + player.position());
			});
		}
	}

	/** One of the beasts' or the two-man ones: the move, what it's done to and where (ahead, up), whether spared, and how far off the camera is. */
	private record Wild(Finishers.Kind kind, String foe, double ahead, double up, boolean spare, double camera, double over) {
	}

	/** Fliers, wolves, the big ones and the finishers with a friend, the same way ("wild" for all of them). */
	private static void wilds(final ClientGameTestContext context, final TestServerContext server, final String wanted, final boolean film, final int step) {
		for (Wild one : List.of(
			new Wild(Finishers.Kind.F_YANK, "minecraft:phantom", 5.0, 3.5, false, 7.0, 2.6),
			new Wild(Finishers.Kind.F_YANK, "minecraft:bat", 4.0, 3.0, true, 6.0, 2.4),
			new Wild(Finishers.Kind.F_RIDE, "minecraft:wolf", 1.8, 0.0, true, 4.8, 1.7),
			new Wild(Finishers.Kind.F_MOUNT, "minecraft:ravager", 2.9, 0.0, false, 7.5, 2.4),
			new Wild(Finishers.Kind.F_CLIMB_REEL, "minecraft:warden", 1.9, 0.0, false, 7.5, 2.4),
			new Wild(Finishers.Kind.T_HAND_FIST, "minecraft:husk", 1.6, 0.0, false, 5.0, 1.9),
			new Wild(Finishers.Kind.T_WEB_HEEL, "minecraft:vindicator", 1.6, 0.0, true, 5.0, 1.9),
			new Wild(Finishers.Kind.T_SUIT_WEAPON, "minecraft:husk", 1.6, 0.0, false, 5.0, 1.9),
			new Wild(Finishers.Kind.T_ARMS_FIST, "minecraft:husk", 1.6, 0.0, false, 5.0, 1.9))) {
			final Finishers.Kind kind = one.kind();
			if (!"wild".equals(wanted) && !List.of(wanted.split(",")).contains(kind.name())) {
				continue;
			}
			final BlockPos[] o = {null};
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				ServerLevel level = player.level();
				level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard);
				o[0] = new BlockPos(0, level.getMinY() + 4, 0);
				build(level, o[0], kind);
				player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
				player.removeAttached(RigOcto.STATE);
				player.removeAttached(WebSymbiote.STATE);
				Powers.set(player, kind.name().startsWith("T_HAND") ? null : WebPower.INSTANCE);
				if (kind.name().startsWith("T_SUIT")) {
					player.setAttached(WebSymbiote.STATE, new WebSymbioteState(true, 80, 0, 0, WebSymbioteState.SUIT, -1, 80, WebSymbioteStrain.BLACK.id()));
				} else if (kind.armsOut()) {
					ItemStack core = RigOcto.stack();
					core.set(Rig.CHARGE, Rig.MAX_CHARGE);
					core.set(Rig.XP, Rig.LEVEL_XP[Rig.LEVEL_XP.length - 1]);
					player.setItemSlot(EquipmentSlot.CHEST, core);
					player.setAttached(RigOcto.STATE, RigOcto.OUT);
				}
			});
			server.runCommand("tp @a 0.5 " + o[0].getY() + " 0.5 0 10");
			server.runCommand("summon " + one.foe() + " 0.5 " + (o[0].getY() + one.up()) + " " + (0.5 + one.ahead()) + " {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b,Rotation:[180f,0f]}");
			final ServerPlayer[] friend = {null};
			if (kind.together()) {
				server.runOnServer(s -> {
					friend[0] = com.jaymospowers.fight.MonsterBlowTests.real(s, s.getPlayerList().getPlayers().getFirst().level());
					friend[0].snapTo(2.1, o[0].getY(), 1.9, 100.0F, 0.0F);
					friend[0].setOnGround(true);
					if (kind.name().endsWith("HEEL")) {
						Powers.set(friend[0], WebPower.INSTANCE);
					} else if (kind.name().endsWith("WEAPON")) {
						friend[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
					}
				});
			}
			context.waitTicks(kind.together() || kind.armsOut() ? 20 : 8);
			SwingShots.clear(context);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				Mob body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(14.0)).stream()
					.min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElseThrow();
				body.setTarget(player);
				if (body.getMaxHealth() < 50.0F) {
					body.setHealth(body.getMaxHealth() * 0.4F);
				}
				if (one.up() == 0.0 && kind != Finishers.Kind.F_RIDE) {
					Opening.offer(body, true);
				}
				if (friend[0] != null) {
					com.jaymospowers.core.finisher.TogetherFinishersTests.hold(player, body, !one.spare());
					com.jaymospowers.core.finisher.TogetherFinishersTests.hold(friend[0], body, !one.spare());
				}
				WebFinishersTests.press(player, body, !one.spare());
				System.out.println("[scene-shots] " + kind + " began " + Finishers.of(player) + " on " + Stage.of(player));
			});
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				FixedCamera.active = false;
				if (!film) {
					FixedCamera.set(0.5 - one.camera(), o[0].getY() + one.over(), 0.5 + Math.max(1.4, one.ahead() * 0.6), -90.0F, 7.0F);
				}
			});
			for (int tick = 0; tick < kind.length + 6; tick += step) {
				SwingShots.clear(context);
				context.takeScreenshot(kind.name().toLowerCase(Locale.ROOT) + "_" + one.foe().substring(10) + "-" + String.format(Locale.ROOT, "%02d", tick));
				context.waitTicks(step);
			}
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				System.out.println("[scene-shots] " + kind + " over: " + (Finishers.of(player) == null) + ", you at " + player.position());
				if (friend[0] != null) {
					s.getPlayerList().remove(friend[0]);
				}
			});
		}
	}

	/** Done to you: somebody a symbiote has taken ("TAKEN"), then somebody the Web has chosen ("CHOSEN"), you with a heart left. */
	private static void taken(final ClientGameTestContext context, final TestServerContext server, final String wanted, final boolean film, final int step) {
		for (String who : List.of("TAKEN", "CHOSEN")) {
			if (!"wild".equals(wanted) && !List.of(wanted.split(",")).contains(who)) {
				continue;
			}
			final BlockPos[] o = {null};
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				ServerLevel level = player.level();
				level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard);
				o[0] = new BlockPos(0, level.getMinY() + 4, 0);
				build(level, o[0], Finishers.Kind.Y_WHIRL);
				player.removeAttached(WebSymbiote.STATE);
				player.removeAttached(RigOcto.STATE);
				player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
				Powers.set(player, null);
			});
			server.runCommand("effect clear @a");
			server.runCommand("tp @a 0.5 " + o[0].getY() + " 2.1 180 10");
			server.runCommand("summon minecraft:vindicator 0.5 " + o[0].getY() + " 0.5 {Silent:1b,PersistenceRequired:1b,equipment:{}}");
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				FixedCamera.active = false;
				if (!film) {
					FixedCamera.set(-4.8, o[0].getY() + 1.9, 1.9, -90.0F, 7.0F);
				}
			});
			context.waitTicks(4);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				Mob body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8.0)).getFirst();
				if (who.equals("TAKEN")) {
					SuitFinishersTests.take(player.level(), body, WebSymbioteStrain.BLACK);
				} else {
					body.setAttached(com.jaymospowers.core.gifted.Gifted.GIFT, new com.jaymospowers.core.gifted.Gifted.Gift(WebPower.INSTANCE.id(), false, 0, 0, 0, 0));
				}
				body.setTarget(player);
				player.setHealth(2.0F);
			});
			for (int tick = 0; tick < 80; tick += step) {
				SwingShots.clear(context);
				context.takeScreenshot(who.toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", tick));
				final int at = tick;
				server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().level().getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(o[0]).inflate(9.0)).forEach(m -> {
					if (at == step * 8 || at == 0) {
						System.out.println("[scene-shots] " + who + " at " + at + ": " + Finishers.of(m));
					}
				}));
				context.waitTicks(step);
			}
			// (you're dead: the other on another run)
			return;
		}
	}

	/** What a pull brings down on someone: a bell on its chain, then a stack of barrels on a shelf. */
	private static void toppled(final ClientGameTestContext context, final TestServerContext server, final String foe) {
		for (String what : List.of("bell", "barrels")) {
			final BlockPos[] o = {null};
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				ServerLevel level = player.level();
				level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard);
				o[0] = new BlockPos(0, level.getMinY() + 4, 0);
				build(level, o[0], Finishers.Kind.A_WRENCH_LINE);
				if (what.equals("bell")) {
					fill(level, o[0], -1, 8, 4, 1, 8, 6, Blocks.OAK_PLANKS);
					fill(level, o[0], 0, 6, 5, 0, 7, 5, Blocks.IRON_CHAIN);
					level.setBlock(o[0].offset(0, 5, 5), Blocks.BELL.defaultBlockState().setValue(net.minecraft.world.level.block.BellBlock.ATTACHMENT,
						net.minecraft.world.level.block.state.properties.BellAttachType.CEILING), 2);
				} else {
					fill(level, o[0], -1, 3, 6, 1, 3, 7, Blocks.STONE_BRICKS);
					fill(level, o[0], -1, 4, 6, 1, 5, 6, Blocks.BARREL);
				}
			});
			server.runCommand("tp @a 0.5 " + o[0].getY() + " 0.5 0 -20");
			server.runCommand("summon " + foe + " 0.5 " + o[0].getY() + " 5.5 {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b}");
			context.runOnClient(client -> FixedCamera.set(-7.0, o[0].getY() + 3.0, 4.0, -90.0F, 5.0F));
			context.waitTicks(12);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				boolean came = com.jaymospowers.core.topple.Topple.yank(player, o[0].offset(0, what.equals("bell") ? 5 : 4, what.equals("bell") ? 5 : 6));
				System.out.println("[scene-shots] " + what + " came down " + came);
			});
			for (int tick = 0; tick < 32; tick += 2) {
				SwingShots.clear(context);
				context.takeScreenshot(what + "-" + String.format(Locale.ROOT, "%02d", tick));
				context.waitTicks(2);
			}
		}
	}

	/** The Executions page's Web tab, through the first move it shows. */
	private static void page(final ClientGameTestContext context, final TestServerContext server, final int step) {
		server.runOnServer(s -> {
			ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
			WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(),
				ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB), ExecutionPicks.USUAL, List.of()));
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, WithinExecutions.page(player, Style.FIST, ItemStack.EMPTY));
		});
		context.runOnClient(client -> {
			try {
				final var tab = Class.forName("com.jaymospowers.client.fight.ExecutionsScreen").getDeclaredField("tab");
				tab.setAccessible(true);
				tab.setInt(null, ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.waitTicks(3);
		context.getInput().resizeWindow(854, 480);
		for (int tick = 0; tick < 40; tick += step) {
			context.waitTicks(step);
			context.takeScreenshot("page-" + String.format(Locale.ROOT, "%02d", tick));
		}
	}
}
