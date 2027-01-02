package com.wope.darkscythe.world;

import com.wope.darkscythe.core.Core;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Path;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.wope.armorrebalance.world.Body;
import com.wope.armorrebalance.world.client.Motion;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class Bones {
   private static Bones is;
   private Motion motion = new Motion();
   private final List<String> names = new ArrayList<>();
   private final Map<String, Vector3f> pivots = new HashMap<>();

   static synchronized Bones giant() {
      if (is == null) {
         is = new Bones("giant");
      }

      return is;
   }

   private Bones(String name) {
      try {
         for (JsonElement e : JsonParser.parseString(file("mesh", name)).getAsJsonObject().getAsJsonArray("bones")) {
            JsonObject b = e.getAsJsonObject();
            JsonArray p = b.getAsJsonArray("pivot");
            this.names.add(b.get("name").getAsString());
            this.pivots.put(b.get("name").getAsString(), new Vector3f(p.get(0).getAsFloat(), p.get(1).getAsFloat(), p.get(2).getAsFloat()));
         }

         this.motion = Motion.read(new StringReader(file("motion", name)));
      } catch (Exception var6) {
         LogUtils.getLogger().error("There are no bones of {}", name, var6);
      }
   }

   private static String file(String kind, String name) throws IOException {
      Path p = FabricLoader.getInstance().getModContainer(Core.ID).orElseThrow().findPath("assets/" + Core.ID + "/" + kind + "/" + name + ".json").orElseThrow();
      return Files.readString(p);
   }

   Map<String, Matrix4f> of(Giant g) {
      return this.motion.rig(Body.frame(g, this.motion, 1.0F, Body.clock(g, 1.0F), g.steps() > 0.0F ? "turn" : null, g.steps()), this.names, this.pivots::get);
   }

   Vector3f pivot(String bone) {
      return this.pivots.getOrDefault(bone, new Vector3f(8.0F, 0.0F, 8.0F));
   }

   static Vec3 out(Vector3f p, float yaw) {
      double a = Math.toRadians(180.0F - yaw);
      double x = (p.x - 8.0F) / 16.0F * 1.4F;
      double y = p.y / 16.0F * 1.4F;
      double z = (p.z - 8.0F) / 16.0F * 1.4F;
      return new Vec3(x * Math.cos(a) + z * Math.sin(a), y, -x * Math.sin(a) + z * Math.cos(a));
   }
}
