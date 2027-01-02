package com.wope.darkscythe.test;

import com.wope.armorrebalance.core.client.Fighters;
import com.wope.armorrebalance.core.skill.client.SkillKeys;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/**
 * Starts the game with the port in it and takes pictures of what it does: blows, kicks, the somersault and the slide in
 * one's own eyes and from the front, the four powers, the risen and the giant. A hook that no longer fits the game stops
 * it. Pictures land in build/run/clientGameTest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public final class ScytheShots implements FabricClientGameTest {
   private static final int HOP = 0;
   private static final int SLIDE = 1;
   private static final int BLOW = 100;
   private static final int RUSH = 120;

   @Override
   public void runTest(ClientGameTestContext context) {
      context.getInput().resizeWindow(854, 480);
      context.runOnClient(mc -> mc.options.renderDistance().set(4));
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         TestServerContext server = world.getServer();
         server.runCommand("time set noon");
         server.runCommand("weather clear");
         server.runCommand("gamemode survival @a");
         server.runCommand("gamerule spawn_mobs false");
         server.runCommand("effect give @a minecraft:resistance infinite 4 true");
         context.runOnClient(mc -> mc.options.fov().set(80));

         // the scythe, pressed for as somebody who plays would
         server.runCommand("item replace entity @a weapon.mainhand with darkscythe:dark_scythe");
         eyes(context, server, 2.4);
         context.takeScreenshot("a0-scythe-rest");
         for (int blow = 0; blow < 3; blow++) {
            context.getInput().pressKey(o -> o.keyAttack);
            frames(context, "a" + (blow + 1) + "-scythe", 5, 1);
            context.waitTicks(4);
         }

         trick(context, server, "b1-scythe-flip", HOP, 6, 2);
         trick(context, server, "b2-scythe-slide", SLIDE, 3, 4);

         // empty hands in the suit: the blows of Armor Rebalance
         server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
         for (String[] piece : new String[][]{{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}}) {
            server.runCommand("item replace entity @a armor." + piece[0] + " with darkscythe:death_" + piece[1]);
         }

         trick(context, server, "c1-jab", BLOW, 6, 1);
         trick(context, server, "c1b-cross", BLOW + 1, 5, 1);
         trick(context, server, "c1c-hook", BLOW + 2, 5, 1);
         trick(context, server, "c2-kick", BLOW + 3, 7, 1);
         server.runCommand("item replace entity @a armor.legs with minecraft:air");
         server.runCommand("item replace entity @a armor.feet with minecraft:air");
         trick(context, server, "c3-kick-bare-legs", BLOW + 3, 5, 1);
         trick(context, server, "c4-flying-kick", RUSH, 6, 1);
         trick(context, server, "c5-flip", HOP, 7, 2);
         trick(context, server, "c6-slide", SLIDE, 4, 4);

         // from the front, the whole suit on
         server.runCommand("item replace entity @a armor.legs with darkscythe:death_leggings");
         server.runCommand("item replace entity @a armor.feet with darkscythe:death_boots");
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
         front(context, server, "d1-front-kick", BLOW + 3, 4, 1);
         front(context, server, "d2-front-flip", HOP, 4, 3);
         server.runCommand("item replace entity @a weapon.mainhand with darkscythe:dark_scythe");
         front(context, server, "d3-front-scythe", BLOW, 4, 1);
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

         // the powers (creative: the great one is ready, and the waits are short)
         server.runCommand("gamemode creative @a");
         for (int power = 0; power < 4; power++) {
            int slot = power;
            eyes(context, server, 5.0);
            context.getInput().holdKeyFor(o -> SkillKeys.key(slot), power == 2 ? 12 : 1);
            frames(context, "e" + (power + 1) + "-power", power == 3 ? 6 : 5, power == 3 ? 12 : 6);
            if (power == 3 && !context.computeOnClient(mc -> mc.player.isPassenger())) {
               throw new AssertionError("the giant carries nobody");
            }
            if (power == 3) {
               // he strikes at a click, and then the last hour
               context.getInput().pressKey(o -> o.keyAttack);
               frames(context, "e5-giant", 4, 10);
               context.waitTicks(20);
               context.getInput().holdKeyFor(o -> SkillKeys.key(slot), 1);
               frames(context, "e6-hour", 6, 11);
            }
            context.waitTicks(20);
         }

         server.runCommand("kill @e[type=!minecraft:player]");
         context.waitTicks(20);
         // (nobody can summon them: they come with the hands, and have climbed out by now)
         context.getInput().holdKeyFor(o -> SkillKeys.key(2), 12);
         context.waitTicks(70);
         context.takeScreenshot("f1-risen");
      }
   }

   private static void eyes(ClientGameTestContext context, TestServerContext server, double away) {
      server.runCommand("kill @e[type=!minecraft:player]");
      server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 8");
      context.waitTicks(25);
      server.runCommand("execute at @a run summon minecraft:husk ~ ~ ~" + away
         + " {NoAI:1b,Silent:1b,Health:900f,Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:900.0d}]}");
      context.waitTicks(12);
   }

   /** With whoever is struck out of the way, behind one's back. */
   private static void front(ClientGameTestContext context, TestServerContext server, String name, int kind, int shots, int apart) {
      does(context, server, -6.0, name, kind, shots, apart);
   }

   private static void trick(ClientGameTestContext context, TestServerContext server, String name, int kind, int shots, int apart) {
      does(context, server, 2.6, name, kind, shots, apart);
   }

   private static void does(ClientGameTestContext context, TestServerContext server, double away, String name, int kind, int shots, int apart) {
      eyes(context, server, away);
      context.runOnClient(mc -> Fighters.seen(mc.player.getId(), kind, 0.0, 1.0));
      frames(context, name, shots, apart);
      context.waitTicks(20);
   }

   private static void frames(ClientGameTestContext context, String name, int shots, int apart) {
      for (int i = 0; i < shots; i++) {
         context.waitTicks(apart);
         context.takeScreenshot(name + "-" + String.format(Locale.ROOT, "%02d", i));
      }
   }
}
