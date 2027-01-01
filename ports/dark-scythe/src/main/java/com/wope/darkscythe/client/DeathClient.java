package com.wope.darkscythe.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.ArmorModel;
import com.wope.armorrebalance.core.client.Fighters;
import com.wope.armorrebalance.core.client.Legs;
import com.wope.armorrebalance.core.client.Marks;
import com.wope.armorrebalance.core.client.Mesh;
import com.wope.armorrebalance.core.client.Strikes;
import com.wope.armorrebalance.core.skill.Kit;
import com.wope.armorrebalance.core.skill.client.Glint;
import com.wope.armorrebalance.core.skill.client.ShotRenderer;
import com.wope.armorrebalance.core.skill.client.Shows;
import com.wope.armorrebalance.core.skill.client.SkillBar;
import com.wope.armorrebalance.core.skill.client.SkillClient;
import com.wope.armorrebalance.core.skill.client.SkillKeys;
import com.wope.armorrebalance.core.skill.client.SkillTips;
import com.wope.armorrebalance.hero.client.HeroClient;
import com.wope.armorrebalance.world.client.FoeLook;
import com.wope.darkscythe.DeathShows;
import com.wope.darkscythe.SuitOfDeath;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.world.client.DeathFoes;
import com.wope.darkscythe.world.client.Rides;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ItemLike;

public final class DeathClient implements ClientModInitializer {
   @Override
   public void onInitializeClient() {
      DeathShows.start(SuitOfDeath.scythe);
      SpecialModelRenderers.ID_MAPPER.put(Core.rl("scythe"), ScytheItem.Unbaked.CODEC);
      ArmorRenderer.register(ArmorModel::render, Core.HERO.armor.values().toArray(new ItemLike[0]));
      EntityRendererRegistry.register(Kit.SHOT, ShotRenderer::new);
      DeathFoes.looks();
      ParticleProviderRegistry.getInstance().register(Kit.GLINT, Glint::of);
      SkillKeys.register();
      HudElementRegistry.addFirst(Core.rl("dusk"), (g, t) -> DeathShows.gui(g, t.getGameTimeDeltaPartialTick(false)));
      HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Core.rl("skills"), SkillBar::draw);
      ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> SkillTips.tip(stack, lines));
      ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Core.rl("shapes"), (ResourceManagerReloadListener)rm -> {
         Mesh.RELOAD.onResourceManagerReload(rm);
         FoeLook.reload();
         Legs.reload();
      });
      ClientTickEvents.START_CLIENT_TICK.register(mc -> SkillClient.keys());
      ClientTickEvents.END_CLIENT_TICK.register(mc -> {
         Strikes.tick();
         SkillClient.tick();
         Fighters.tick();
         Shows.tick();
         DeathShows.tick();
         Rides.tick();
      });
      ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> mc.execute(() -> {
         SkillClient.leaves();
         Strikes.drop();
      }));
      LevelRenderEvents.COLLECT_SUBMITS.register(c -> draw(c.poseStack(), c.submitNodeCollector()));
   }

   private static void draw(PoseStack pose, SubmitNodeCollector out) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null) {
         Camera camera = mc.gameRenderer.mainCamera();
         float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
         Shows.level(camera, pose, out, pt);
         DeathShows.level(camera, pose, out, pt);
         Marks.draw(camera, pose, out, pt);
      }
   }
}
