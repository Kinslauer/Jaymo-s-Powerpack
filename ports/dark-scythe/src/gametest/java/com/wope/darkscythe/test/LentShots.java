package com.wope.darkscythe.test;

import com.wope.darkscythe.world.Giant;
import com.wope.darkscythe.world.Risen;
import java.util.Locale;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** The moves a Reaper's keeper borrows, done with nothing in hand and no suit on, asked for the way Jaymo's Kingdoms asks. */
@SuppressWarnings({"UnstableApiUsage", "unchecked"})
public final class LentShots implements FabricClientGameTest {
   private static volatile String lent = "";

   @Override
   public void runTest(ClientGameTestContext context) {
      FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:reaper_has", (BiPredicate<LivingEntity, String>)(e, gift) -> lent.contains(gift));
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         TestServerContext server = world.getServer();
         server.runCommand("time set noon");
         server.runCommand("gamerule spawn_mobs false");
         server.runCommand("effect give @a minecraft:resistance infinite 4 true");
         lent = "rush throw shade hands";
         for (String gift : new String[]{"rush", "throw", "shade", "hands"}) {
            husk(context, server);
            uses(server, gift);
            frames(context, "g-" + gift, 4, 6);
            context.waitTicks(30);
            if (gift.equals("shade")) {
               uses(server, gift);
               context.waitTicks(10);
            }
         }

         // those who come stay, for as long as they are lent
         husk(context, server);
         lent = "risen";
         uses(server, "risen");
         frames(context, "h1-risen", 4, 20);
         stays(server, "the risen", true, Risen.class);
         lent = "giant hour";
         context.waitTicks(100);
         stays(server, "the risen", false, Risen.class);
         husk(context, server);
         uses(server, "giant");
         frames(context, "h2-giant", 4, 30);
         stays(server, "the giant", true, Giant.class);
         context.getInput().pressKey(o -> o.keyAttack);
         frames(context, "h3-giant-strikes", 2, 14);
         context.waitTicks(40);
         uses(server, "hour");
         frames(context, "h4-hour", 4, 14);
         context.waitTicks(30);
         lent = "";
         context.waitTicks(110);
         stays(server, "the giant", false, Giant.class);
      }
   }

   private static ServerPlayer keeper(net.minecraft.server.MinecraftServer s) {
      return s.getPlayerList().getPlayers().getFirst();
   }

   private static void husk(ClientGameTestContext context, TestServerContext server) {
      server.runCommand("kill @e[type=!minecraft:player]");
      server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 8");
      context.waitTicks(25);
      server.runCommand("execute at @a run summon minecraft:husk ~ ~ ~5 {NoAI:1b,Silent:1b,Health:900f,Rotation:[180f,0f],"
         + "attributes:[{id:\"minecraft:max_health\",base:900.0d}]}");
      context.waitTicks(8);
   }

   private static void uses(TestServerContext server, String gift) {
      boolean did = server.computeOnServer(s -> ((BiPredicate<ServerPlayer, String>)FabricLoader.getInstance().getObjectShare().get("darkscythe:use")).test(keeper(s), gift));
      if (!did) {
         throw new AssertionError(gift + " could not be done");
      }
   }

   private static void stays(TestServerContext server, String who, boolean there, Class<? extends LivingEntity> kind) {
      int n = server.computeOnServer(s -> ((ServerLevel)keeper(s).level()).getEntitiesOfClass(kind, keeper(s).getBoundingBox().inflate(40.0), LivingEntity::isAlive).size());
      if (n > 0 != there) {
         throw new AssertionError(who + (there ? " should still be here" : " should have left") + ": " + n);
      }
   }

   private static void frames(ClientGameTestContext context, String name, int shots, int apart) {
      for (int i = 0; i < shots; i++) {
         context.waitTicks(apart);
         context.takeScreenshot(name + "-" + String.format(Locale.ROOT, "%02d", i));
      }
   }
}
