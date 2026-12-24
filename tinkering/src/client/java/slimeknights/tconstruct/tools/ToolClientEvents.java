package slimeknights.tconstruct.tools;

import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import com.jaymostinkering.neo.network.PacketDistributor;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.client.SafeClientAccess;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.mantle.data.listener.ISafeManagerReloadListener;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerAttributes;
import slimeknights.tconstruct.library.client.armor.ArmorModelManager;
import slimeknights.tconstruct.library.client.armor.TinkerArmorRenderer;
import slimeknights.tconstruct.library.client.armor.texture.TrimArmorTextureSupplier;
import slimeknights.tconstruct.library.client.materials.MaterialTooltipCache;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelMapManager;
import slimeknights.tconstruct.library.client.modifiers.model.specialized.BannerModifierModel;
import slimeknights.tconstruct.library.client.particle.AttackParticle;
import slimeknights.tconstruct.library.modifiers.ModifierManager;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.library.utils.HarvestTiers;
import slimeknights.tconstruct.tools.client.CrystalshotRenderer;
import slimeknights.tconstruct.tools.client.SlimeskullArmorRenderer;
import slimeknights.tconstruct.tools.client.ToolContainerScreen;
import slimeknights.tconstruct.tools.client.material.CombatFishingHookRenderer;
import slimeknights.tconstruct.tools.client.material.ThrownShurikenRenderer;
import slimeknights.tconstruct.tools.client.material.ThrownToolRenderer;
import slimeknights.tconstruct.tools.logic.DoubleJumpHandler;
import slimeknights.tconstruct.tools.logic.EquipmentChangeWatcher;
import slimeknights.tconstruct.tools.logic.InteractionHandler;
import slimeknights.tconstruct.shared.effect.AntigravityEffect;
import slimeknights.tconstruct.tools.network.TinkerControlPacket;

/**
 * Client start-up for the tools: reload listeners, projectile renderers, the armour keys, the tool inventory screen
 * and the attack particles. Tool and modifier colours are baked into the tool models, and the model properties
 * (broken, charging, ammo) are listed once in {@link slimeknights.tconstruct.library.client.model.TinkerItemProperties},
 * so neither is registered per tool here.
 */
public class ToolClientEvents {
  private ToolClientEvents() {}

  /** Where the armour keys are listed in the controls screen */
  private static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(TConstruct.getResource("armor"));
  /** Keybinding for interacting using a helmet */
  private static final KeyMapping HELMET_INTERACT = new KeyMapping(TConstruct.makeTranslationKey("key", "helmet_interact"), InputConstants.Type.KEYBOARD, InputConstants.getKey("key.keyboard.z").getValue(), KEY_CATEGORY);
  /** Keybinding for interacting using leggings */
  private static final KeyMapping LEGGINGS_INTERACT = new KeyMapping(TConstruct.makeTranslationKey("key", "leggings_interact"), InputConstants.Type.KEYBOARD, InputConstants.getKey("key.keyboard.i").getValue(), KEY_CATEGORY);

  /** Listener to clear modifier cache */
  private static final ISafeManagerReloadListener MODIFIER_RELOAD_LISTENER = manager -> {
    ModifierManager.INSTANCE.getAllValues().forEach(modifier -> modifier.clearCache(PackType.CLIENT_RESOURCES));
    CombatFishingHookRenderer.clearCache();
  };

  /** Runs this module's client start-up */
  public static void init(RegisterClientReloadListenersEvent manager) {
    manager.registerReloadListener(ModifierModelMapManager.INSTANCE);
    MaterialTooltipCache.init(manager);
    ArmorModelManager.init(manager);
    manager.registerReloadListener(SlimeskullArmorRenderer.RELOAD_LISTENER);
    manager.registerReloadListener(TrimArmorTextureSupplier.CACHE_INVALIDATOR);
    TinkerArmorRenderer.init();
    manager.registerReloadListener(MODIFIER_RELOAD_LISTENER);
    manager.registerReloadListener(HarvestTiers.RELOAD_LISTENER);
    manager.registerReloadListener(BannerModifierModel.BANNER_TEXTURES);

    EntityRendererRegistry.register(TinkerTools.indestructibleItem.get(), ItemEntityRenderer::new);
    EntityRendererRegistry.register(TinkerTools.crystalshotEntity.get(), CrystalshotRenderer::new);
    EntityRendererRegistry.register(TinkerTools.fishingHook.get(), CombatFishingHookRenderer::new);
    EntityRendererRegistry.register(TinkerTools.materialArrow.get(), ThrownToolRenderer::new);
    EntityRendererRegistry.register(TinkerTools.thrownShuriken.get(), ThrownShurikenRenderer::new);
    EntityRendererRegistry.register(TinkerTools.thrownTool.get(), ThrownToolRenderer::new);
    EntityRendererRegistry.register(TinkerModifiers.fireball.get(), context -> new ThrownItemRenderer<>(context, 0.75f, true));

    KeyMappingHelper.registerKeyMapping(HELMET_INTERACT);
    KeyMappingHelper.registerKeyMapping(LEGGINGS_INTERACT);

    MenuScreens.register(TinkerTools.toolContainer.get(), ToolContainerScreen::new);

    ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
    particles.register(TinkerTools.hammerAttackParticle.get(), AttackParticle.Factory::new);
    particles.register(TinkerTools.axeAttackParticle.get(), AttackParticle.Factory::new);
    particles.register(TinkerTools.bonkAttackParticle.get(), AttackParticle.Factory::new);

    ClientTickEvents.START_CLIENT_TICK.register(ToolClientEvents::handleKeyBindings);
    ClientTickEvents.END_LEVEL_TICK.register(level -> level.players().forEach(EquipmentChangeWatcher::clientPlayerTick));
  }

  // values to check if a key was being pressed last tick, safe as a static value as we only care about a single player client side
  /** If true, we were jumping last tick */
  private static boolean wasJumping = false;
  /** If true, we were interacting with helmet last tick */
  private static boolean wasHelmetInteracting = false;
  /** If true, we were interacting with leggings last tick */
  private static boolean wasLeggingsInteracting = false;

  /** Called each client tick to handle keybinding presses */
  private static void handleKeyBindings(Minecraft minecraft) {
    Player player = minecraft.player;
    if (player != null && minecraft.level != null && !minecraft.isPaused() && !player.isSpectator()) {
      // jumping in mid air for double jump
      // ensure we pressed the key since the last tick, holding should not use all your jumps at once
      boolean isJumping = minecraft.options.keyJump.isDown();
      if (!wasJumping && isJumping) {
        if (AntigravityEffect.antigravityJump(player)) {
          PacketDistributor.sendToServer(TinkerControlPacket.ANTIGRAVITY_JUMP);
        }
        else if (DoubleJumpHandler.extraJump(player)) {
          PacketDistributor.sendToServer(TinkerControlPacket.DOUBLE_JUMP);
        }
      }
      wasJumping = isJumping;

      // helmet interaction
      boolean isHelmetInteracting = HELMET_INTERACT.isDown();
      if (!wasHelmetInteracting && isHelmetInteracting) {
        TooltipKey key = SafeClientAccess.getTooltipKey();
        if (InteractionHandler.startArmorInteract(player, EquipmentSlot.HEAD, key)) {
          PacketDistributor.sendToServer(TinkerControlPacket.getStartHelmetInteract(key));
        }
      }
      if (wasHelmetInteracting && !isHelmetInteracting) {
        if (InteractionHandler.stopArmorInteract(player, EquipmentSlot.HEAD)) {
          PacketDistributor.sendToServer(TinkerControlPacket.STOP_HELMET_INTERACT);
        }
      }

      // leggings interaction
      boolean isLeggingsInteract = LEGGINGS_INTERACT.isDown();
      if (!wasLeggingsInteracting && isLeggingsInteract) {
        TooltipKey key = SafeClientAccess.getTooltipKey();
        if (InteractionHandler.startArmorInteract(player, EquipmentSlot.LEGS, key)) {
          PacketDistributor.sendToServer(TinkerControlPacket.getStartLeggingsInteract(key));
        }
      }
      if (wasLeggingsInteracting && !isLeggingsInteract) {
        if (InteractionHandler.stopArmorInteract(player, EquipmentSlot.LEGS)) {
          PacketDistributor.sendToServer(TinkerControlPacket.STOP_LEGGINGS_INTERACT);
        }
      }

      wasHelmetInteracting = isHelmetInteracting;
      wasLeggingsInteracting = isLeggingsInteract;
    }
  }

  /**
   * Scales how far using an item slows the player's walk, from the attribute and the held tool's stat. Called from
   * the mixin on the game's own slow-down, which arrives as {@code vanilla}.
   */
  public static float useItemSpeed(Player player, float vanilla) {
    ItemStack using = player.getUseItem();
    // start with the attribute
    double speed = player.getAttributeValue(TinkerAttributes.USE_ITEM_SPEED);
    // start by calculating tool stat, not an attribute to ensure both hands get their say
    if (using.is(TinkerTags.Items.HELD)) {
      ToolStack tool = ToolStack.from(using);
      speed += tool.getStats().get(ToolStats.USE_ITEM_SPEED) - ToolStats.USE_ITEM_SPEED.getDefaultValue();
    }
    // finally, clamp it into usable range
    speed = Mth.clamp(speed, 0, 1);
    // multiply by 5 to cancel out the game's 20%; if the armor stat is 0 and the held tool is not tinkers this changes nothing
    return vanilla * (float) (speed * 5);
  }
}
