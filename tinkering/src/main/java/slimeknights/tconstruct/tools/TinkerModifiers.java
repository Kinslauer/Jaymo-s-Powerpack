package slimeknights.tconstruct.tools;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters;
import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.registries.DeferredItem;
import com.jaymostinkering.neo.registries.RegisterEvent;
import slimeknights.mantle.registration.holder.DeferredEntity;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.library.json.predicate.modifier.ModifierPredicate;
import slimeknights.tconstruct.library.json.predicate.modifier.SingleModifierPredicate;
import slimeknights.tconstruct.library.json.predicate.modifier.SlotTypeModifierPredicate;
import slimeknights.tconstruct.library.json.variable.block.BlockVariable;
import slimeknights.tconstruct.library.json.variable.block.ConditionalBlockVariable;
import slimeknights.tconstruct.library.json.variable.block.StatePropertyVariable;
import slimeknights.tconstruct.library.json.variable.entity.AttributeEntityVariable;
import slimeknights.tconstruct.library.json.variable.entity.ConditionalEntityVariable;
import slimeknights.tconstruct.library.json.variable.entity.EntityEffectLevelVariable;
import slimeknights.tconstruct.library.json.variable.entity.EntityLightVariable;
import slimeknights.tconstruct.library.json.variable.entity.EntityVariable;
import slimeknights.tconstruct.library.json.variable.entity.EquipmentCountEntityVariable;
import slimeknights.tconstruct.library.json.variable.entity.PlayerStatVariable;
import slimeknights.tconstruct.library.json.variable.melee.EntityMeleeVariable;
import slimeknights.tconstruct.library.json.variable.melee.MeleeVariable;
import slimeknights.tconstruct.library.json.variable.mining.BlockLightVariable;
import slimeknights.tconstruct.library.json.variable.mining.BlockMiningSpeedVariable;
import slimeknights.tconstruct.library.json.variable.mining.BlockTemperatureVariable;
import slimeknights.tconstruct.library.json.variable.mining.EffectiveMiningSpeedVariable;
import slimeknights.tconstruct.library.json.variable.mining.MiningSpeedVariable;
import slimeknights.tconstruct.library.json.variable.power.AttachmentPowerVariable;
import slimeknights.tconstruct.library.json.variable.power.EntityPowerVariable;
import slimeknights.tconstruct.library.json.variable.power.PowerVariable;
import slimeknights.tconstruct.library.json.variable.protection.EntityProtectionVariable;
import slimeknights.tconstruct.library.json.variable.protection.ProtectionVariable;
import slimeknights.tconstruct.library.json.variable.stat.ConditionalStatVariable;
import slimeknights.tconstruct.library.json.variable.stat.EntityConditionalStatVariable;
import slimeknights.tconstruct.library.json.variable.tool.CapacityVariable;
import slimeknights.tconstruct.library.json.variable.tool.ConditionalToolVariable;
import slimeknights.tconstruct.library.json.variable.tool.FluidAmountVariable;
import slimeknights.tconstruct.library.json.variable.tool.ModifierLevelVariable;
import slimeknights.tconstruct.library.json.variable.tool.StatMultiplierVariable;
import slimeknights.tconstruct.library.json.variable.tool.TankCapacityVariable;
import slimeknights.tconstruct.library.json.variable.tool.ToolStatVariable;
import slimeknights.tconstruct.library.json.variable.tool.ToolVariable;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierManager;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffectManager;
import slimeknights.tconstruct.library.modifiers.fluid.block.BlockInteractFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.BreakBlockFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.MeltBlockFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.MobEffectCloudFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.MoveBlocksFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.OffsetBlockFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.PlaceBlockFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.block.PotionCloudFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.AddBreathFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.AwardStatFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.CureEffectsFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.DamageFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.EntityInteractFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.FireFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.FreezeFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.MobEffectFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.PotionFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.PushEntityFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.RandomTeleportFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.RemoveEffectFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.entity.RestoreHungerFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.AlternativesFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.AreaMobEffectFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.ConditionalFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.DropItemFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.ExplosionFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.ScalingFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.SequenceFluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.general.SetBlockFluidEffect;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.AdjustDamageModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.BlockDamageSourceModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.CoverGroundWalkerModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.EffectImmunityModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.ItemAbilityWalkerTransformModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.MaxArmorAttributeModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.MobDisguiseModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.ProtectionModule;
import slimeknights.tconstruct.library.modifiers.modules.armor.ReplaceBlockWalkerModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.AttributeModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.BlockItemProviderModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.ConditionalStatModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.InfinityModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.ItemAbilitiesModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.ItemAbilityTransformModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.MaterialRepairModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.ReduceToolDamageModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.RepairFactorModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.ShowOffhandModule;
import slimeknights.tconstruct.library.modifiers.modules.build.EnchantmentModule;
import slimeknights.tconstruct.library.modifiers.modules.build.ModifierRequirementsModule;
import slimeknights.tconstruct.library.modifiers.modules.build.ModifierSlotModule;
import slimeknights.tconstruct.library.modifiers.modules.build.ModifierTraitModule;
import slimeknights.tconstruct.library.modifiers.modules.build.RarityModule;
import slimeknights.tconstruct.library.modifiers.modules.build.RawDataModule;
import slimeknights.tconstruct.library.modifiers.modules.build.RemoveComponentModule;
import slimeknights.tconstruct.library.modifiers.modules.build.SetStatModule;
import slimeknights.tconstruct.library.modifiers.modules.build.StatBoostModule;
import slimeknights.tconstruct.library.modifiers.modules.build.StatCopyModule;
import slimeknights.tconstruct.library.modifiers.modules.build.SwappableSlotModule;
import slimeknights.tconstruct.library.modifiers.modules.build.SwappableToolTraitsModule;
import slimeknights.tconstruct.library.modifiers.modules.build.VolatileDataModule;
import slimeknights.tconstruct.library.modifiers.modules.build.VolatileFlagModule;
import slimeknights.tconstruct.library.modifiers.modules.build.VolatileIntModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.CapacityBarModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.DamageToCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.DurabilityShieldModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.EnergyAsCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.FluidAsCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.FluidPredicateAsCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.LaunchCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.LootToCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.MeleeCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.MiningCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.capacity.TimeToCapacityModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.ConditionalMeleeDamageModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.ConditionalPowerModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.KnockbackModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.MeleeAttributeModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.MobEffectModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.ProjectileExplosionModule;
import slimeknights.tconstruct.library.modifiers.modules.combat.SlingForceModule;
import slimeknights.tconstruct.library.modifiers.modules.display.DurabilityBarColorModule;
import slimeknights.tconstruct.library.modifiers.modules.display.MaterialVariantColorModule;
import slimeknights.tconstruct.library.modifiers.modules.display.MeleeInstrumentModule;
import slimeknights.tconstruct.library.modifiers.modules.display.ModifierVariantColorModule;
import slimeknights.tconstruct.library.modifiers.modules.display.ModifierVariantNameModule;
import slimeknights.tconstruct.library.modifiers.modules.display.ShowInteractionSourceModule;
import slimeknights.tconstruct.library.modifiers.modules.display.StatTooltipModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleConsumeDurabilityModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleCureEffectsModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleCureRandomEffectModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleRemoveEffectModule;
import slimeknights.tconstruct.library.modifiers.modules.interaction.edible.EdibleRepresentativeItemModule;
import slimeknights.tconstruct.library.modifiers.modules.mining.ConditionalMiningSpeedModule;
import slimeknights.tconstruct.library.modifiers.modules.technical.ArmorLevelModule;
import slimeknights.tconstruct.library.modifiers.util.ModifierDeferredRegister;
import slimeknights.tconstruct.library.modifiers.util.ModifierLevelDisplay;
import slimeknights.tconstruct.library.module.ModuleHookMap;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.ArgumentVariantFormatter;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableDataComponent;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableMaterial;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableSlotType;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableString;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableVariant;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.VariantFormatter;
import slimeknights.tconstruct.library.tools.capability.fluid.TankModule;
import slimeknights.tconstruct.library.tools.capability.fluid.ToolTankHelper;
import slimeknights.tconstruct.library.tools.capability.inventory.InventoryMenuModule;
import slimeknights.tconstruct.library.tools.capability.inventory.InventoryModule;
import slimeknights.tconstruct.library.tools.capability.inventory.InventorySlotMenuModule;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tools.entity.CustomFireball;
import slimeknights.tconstruct.tools.item.CreativeSlotItem;
import slimeknights.tconstruct.tools.item.DragonScaleItem;
import slimeknights.tconstruct.tools.item.ModifierCrystalItem;
import slimeknights.tconstruct.tools.modifiers.EnderportingModifier;
import slimeknights.tconstruct.tools.modifiers.EnergyHandlerModifier;
import slimeknights.tconstruct.tools.modifiers.ExchangingModifier;
import slimeknights.tconstruct.tools.modifiers.OverslimeModifier;
import slimeknights.tconstruct.tools.modifiers.SinistralModifier;
import slimeknights.tconstruct.tools.modifiers.creative.CreativeSlotModifier;
import slimeknights.tconstruct.tools.modifiers.creative.StatOverrideModifier;
import slimeknights.tconstruct.tools.modifiers.fluid.BurstingModifier;
import slimeknights.tconstruct.tools.modifiers.fluid.WettingModifier;
import slimeknights.tconstruct.tools.modifiers.harvest.DwarvenModifier;
import slimeknights.tconstruct.tools.modifiers.harvest.MomentumModifier;
import slimeknights.tconstruct.tools.modifiers.melee.ConductingModifier;
import slimeknights.tconstruct.tools.modifiers.melee.InsatiableModifier;
import slimeknights.tconstruct.tools.modifiers.melee.LaceratingModifier;
import slimeknights.tconstruct.tools.modifiers.melee.dual.AmbidextrousModifier;
import slimeknights.tconstruct.tools.modifiers.melee.dual.DualWieldingModifier;
import slimeknights.tconstruct.tools.modifiers.melee.dual.OffhandAttackModifier;
import slimeknights.tconstruct.tools.modifiers.melee.dual.ParryingModifier;
import slimeknights.tconstruct.tools.modifiers.skull.PlagueModifier;
import slimeknights.tconstruct.tools.modifiers.skull.SelfDestructiveModifier;
import slimeknights.tconstruct.tools.modifiers.skull.StrongBonesModifier;
import slimeknights.tconstruct.tools.modules.AutosmeltModule;
import slimeknights.tconstruct.tools.modules.ClearEffectOnUnequipModule;
import slimeknights.tconstruct.tools.modules.CraftCountModule;
import slimeknights.tconstruct.tools.modules.DamageOnUnequipModule;
import slimeknights.tconstruct.tools.modules.FovModule;
import slimeknights.tconstruct.tools.modules.MeltingModule;
import slimeknights.tconstruct.tools.modules.OvergrowthModule;
import slimeknights.tconstruct.tools.modules.ReduceEffectOnUnequipModule;
import slimeknights.tconstruct.tools.modules.SmeltingModule;
import slimeknights.tconstruct.tools.modules.armor.DepthProtectionModule;
import slimeknights.tconstruct.tools.modules.armor.EnderclearanceModule;
import slimeknights.tconstruct.tools.modules.armor.FieryCounterModule;
import slimeknights.tconstruct.tools.modules.armor.FireWalkerModule;
import slimeknights.tconstruct.tools.modules.armor.FlameBarrierModule;
import slimeknights.tconstruct.tools.modules.armor.FreezingCounterModule;
import slimeknights.tconstruct.tools.modules.armor.GlowWalkerModule;
import slimeknights.tconstruct.tools.modules.armor.GoldenAttributeModule;
import slimeknights.tconstruct.tools.modules.armor.KineticModule;
import slimeknights.tconstruct.tools.modules.armor.KnockbackCounterModule;
import slimeknights.tconstruct.tools.modules.armor.LightspeedAttributeModule;
import slimeknights.tconstruct.tools.modules.armor.MinimapModule;
import slimeknights.tconstruct.tools.modules.armor.OvershieldModule;
import slimeknights.tconstruct.tools.modules.armor.RecurrentProtectionModule;
import slimeknights.tconstruct.tools.modules.armor.RestoreLostHealthModule;
import slimeknights.tconstruct.tools.modules.armor.ShieldStrapModule;
import slimeknights.tconstruct.tools.modules.armor.SleevesModule;
import slimeknights.tconstruct.tools.modules.armor.SoulSpeedModule;
import slimeknights.tconstruct.tools.modules.armor.TeleportDodgeModule;
import slimeknights.tconstruct.tools.modules.armor.ThornsModule;
import slimeknights.tconstruct.tools.modules.armor.ToolBeltModule;
import slimeknights.tconstruct.tools.modules.armor.UpdateHealthModule;
import slimeknights.tconstruct.tools.modules.combat.BlockingModule;
import slimeknights.tconstruct.tools.modules.combat.ChannelingModule;
import slimeknights.tconstruct.tools.modules.combat.DamageOnShootModule;
import slimeknights.tconstruct.tools.modules.combat.FieryArmorAttackModule;
import slimeknights.tconstruct.tools.modules.combat.FieryAttackModule;
import slimeknights.tconstruct.tools.modules.combat.FreezingAttackModule;
import slimeknights.tconstruct.tools.modules.combat.LifestealModule;
import slimeknights.tconstruct.tools.modules.combat.ProjectileExperienceModule;
import slimeknights.tconstruct.tools.modules.combat.SeveringModule;
import slimeknights.tconstruct.tools.modules.combat.SpillingModule;
import slimeknights.tconstruct.tools.modules.cosmetic.BannerModule;
import slimeknights.tconstruct.tools.modules.cosmetic.DyeModule;
import slimeknights.tconstruct.tools.modules.cosmetic.EmbellishmentModule;
import slimeknights.tconstruct.tools.modules.cosmetic.TrimModule;
import slimeknights.tconstruct.tools.modules.durability.DurabilityAsCapacityModule;
import slimeknights.tconstruct.tools.modules.durability.OverburnModule;
import slimeknights.tconstruct.tools.modules.durability.RepairOnBreakModule;
import slimeknights.tconstruct.tools.modules.durability.ShareDurabilityModule;
import slimeknights.tconstruct.tools.modules.durability.ToolDamageRangeModule;
import slimeknights.tconstruct.tools.modules.interaction.BrushModule;
import slimeknights.tconstruct.tools.modules.interaction.BucketModule;
import slimeknights.tconstruct.tools.modules.interaction.ExtinguishCampfireModule;
import slimeknights.tconstruct.tools.modules.interaction.FireballModule;
import slimeknights.tconstruct.tools.modules.interaction.FishingModule;
import slimeknights.tconstruct.tools.modules.interaction.HarvestModule;
import slimeknights.tconstruct.tools.modules.interaction.PlaceFireModule;
import slimeknights.tconstruct.tools.modules.interaction.PlaceGlowModule;
import slimeknights.tconstruct.tools.modules.interaction.ShearsModule;
import slimeknights.tconstruct.tools.modules.interaction.SlurpingModule;
import slimeknights.tconstruct.tools.modules.interaction.SpittingModule;
import slimeknights.tconstruct.tools.modules.interaction.SplashingModule;
import slimeknights.tconstruct.tools.modules.interaction.TankInteractionModule;
import slimeknights.tconstruct.tools.modules.interaction.ThrowingModule;
import slimeknights.tconstruct.tools.modules.interaction.ZoomModule;
import slimeknights.tconstruct.tools.modules.interaction.sling.SlingKnockbackModule;
import slimeknights.tconstruct.tools.modules.interaction.sling.SlingLeapModule;
import slimeknights.tconstruct.tools.modules.interaction.sling.SlingTeleportModule;
import slimeknights.tconstruct.tools.modules.ranged.ammo.ProjectileFuseModule;
import slimeknights.tconstruct.tools.modules.ranged.ammo.ProjectileGravityModule;
import slimeknights.tconstruct.tools.modules.ranged.ammo.SmashingModule;
import slimeknights.tconstruct.tools.modules.ranged.ammo.TippedModule;
import slimeknights.tconstruct.tools.modules.ranged.bow.BulkQuiverModule;
import slimeknights.tconstruct.tools.modules.ranged.bow.QuiverInventoryModule;
import slimeknights.tconstruct.tools.modules.ranged.bow.TrickQuiverModule;
import slimeknights.tconstruct.tools.modules.ranged.common.ArrowPierceModule;
import slimeknights.tconstruct.tools.modules.ranged.common.ProjectileAttractMobsModule;
import slimeknights.tconstruct.tools.modules.ranged.common.ProjectileBounceModule;
import slimeknights.tconstruct.tools.modules.ranged.common.ProjectilePlaceGlowModule;
import slimeknights.tconstruct.tools.modules.ranged.common.PunchModule;
import slimeknights.tconstruct.tools.modules.ranged.common.RestrictAngleModule;
import slimeknights.tconstruct.tools.modules.ranged.common.ReversePunchModule;


import static slimeknights.tconstruct.TConstruct.getResource;

/**
 * Contains modifiers and the items or blocks used to craft modifiers
 */
@SuppressWarnings("unused")
public final class TinkerModifiers extends TinkerModule {
  private static final ModifierDeferredRegister MODIFIERS = ModifierDeferredRegister.create(TConstruct.MOD_ID);

  public TinkerModifiers(IEventBus modEventBus) {
    ModifierManager.INSTANCE.init(modEventBus);
    FluidEffectManager.INSTANCE.init();
    MODIFIERS.register(modEventBus);
  }

  /*
   * Items
   */
  public static final DeferredItem<Item> silkyCloth = ITEMS.register("silky_cloth", ITEM_PROPS);
  public static final DeferredItem<Item> dragonScale = ITEMS.register("dragon_scale", () -> new DragonScaleItem(new Item.Properties().rarity(Rarity.RARE)));
  // durability reinforcements
  public static final DeferredItem<Item> emeraldReinforcement = ITEMS.register("emerald_reinforcement", ITEM_PROPS);
  public static final DeferredItem<Item> slimesteelReinforcement = ITEMS.register("slimesteel_reinforcement", ITEM_PROPS);
  // armor reinforcements
  public static final DeferredItem<Item> ironReinforcement = ITEMS.register("iron_reinforcement", ITEM_PROPS);
  public static final DeferredItem<Item> searedReinforcement = ITEMS.register("seared_reinforcement", ITEM_PROPS);
  public static final DeferredItem<Item> goldReinforcement = ITEMS.register("gold_reinforcement", ITEM_PROPS);
  public static final DeferredItem<Item> cobaltReinforcement = ITEMS.register("cobalt_reinforcement", ITEM_PROPS);
  public static final DeferredItem<Item> obsidianReinforcement = ITEMS.register("obsidian_reinforcement", ITEM_PROPS);
  // special
  public static final DeferredItem<Item> modifierCrystal = ITEMS.register("modifier_crystal", () -> new ModifierCrystalItem(new Item.Properties().stacksTo(16)));
  public static final DeferredItem<CreativeSlotItem> creativeSlotItem = ITEMS.register("creative_slot", () -> new CreativeSlotItem(ITEM_PROPS));

  public static final DeferredEntity<CustomFireball> fireball = ENTITIES.registerNoEgg("fireball", () -> EntityType.Builder.<CustomFireball>of(CustomFireball::new, MobCategory.MISC).sized(0.3125F, 0.3125F).clientTrackingRange(4).updateInterval(10));

  /*
   * Modifiers
   */

  // upgrades
  public static final ModifierHolder sinistral = MODIFIERS.register("sinistral", SinistralModifier::new);

  // abilities
  public static final ModifierHolder exchanging = MODIFIERS.register("exchanging", ExchangingModifier::new);
  public static final ModifierHolder bursting = MODIFIERS.register("bursting", BurstingModifier::new);
  public static final ModifierHolder wetting = MODIFIERS.register("wetting", WettingModifier::new);
  // dual wielding
  public static final ModifierHolder offhandAttack = MODIFIERS.register("offhand_attack", OffhandAttackModifier::new);
  public static final ModifierHolder dualWielding = MODIFIERS.register("dual_wielding", DualWieldingModifier::new);
  public static final ModifierHolder ambidextrous = MODIFIERS.register("ambidextrous", AmbidextrousModifier::new);
  public static final ModifierHolder parrying = MODIFIERS.register("parrying", ParryingModifier::new);

  // traits - tier 1
  public static final ModifierHolder dwarven = MODIFIERS.register("dwarven", DwarvenModifier::new);
  // traits - tier 2
  public static final ModifierHolder golden = MODIFIERS.registerDynamic("golden");
  // traits - tier 3
  public static final ModifierHolder lacerating = MODIFIERS.register("lacerating", LaceratingModifier::new);
  public static final ModifierHolder overworked = MODIFIERS.register("overworked", Modifier::new);
  // traits - tier 4
  public static final ModifierHolder momentum = MODIFIERS.register("momentum", MomentumModifier::new);
  public static final ModifierHolder insatiable = MODIFIERS.register("insatiable", InsatiableModifier::new);
  public static final ModifierHolder conducting = MODIFIERS.register("conducting", ConductingModifier::new);
  public static final ModifierHolder enderporting = MODIFIERS.register("enderporting", EnderportingModifier::new);
  // traits - slimeskull
  public static final ModifierHolder selfDestructive = MODIFIERS.register("self_destructive", SelfDestructiveModifier::new);
  public static final ModifierHolder strongBones = MODIFIERS.register("strong_bones", StrongBonesModifier::new);
  public static final ModifierHolder plague = MODIFIERS.register("plague", PlagueModifier::new);

  // slotless - cosmetic - used as defaults for rendering modules and recipes
  public static final ModifierHolder embellishment = MODIFIERS.registerDynamic("embellishment");
  public static final ModifierHolder dyed = MODIFIERS.registerDynamic("dyed");
  public static final ModifierHolder trim = MODIFIERS.registerDynamic("trim");
  public static final ModifierHolder banner = MODIFIERS.registerDynamic("banner");

  // used in client renderer
  public static final ModifierHolder itemFrame = MODIFIERS.registerDynamic("item_frame");
  public static final ModifierHolder sleeves = MODIFIERS.registerDynamic("sleeves");
  public static final ModifierHolder shieldStrap = MODIFIERS.registerDynamic("shield_strap");

  // TODO 1.21: relocate to ModifierIds, no longer directly referenced in JEI thanks to the tags
  public static final ModifierHolder severing = MODIFIERS.registerDynamic("severing");
  public static final ModifierHolder melting = MODIFIERS.registerDynamic("melting");

  // logic handlers - used as modifier traits
  /** Handles the fluid tank logic for any fluid using modifiers. */
  public static final ModifierHolder tankHandler = MODIFIERS.register("tank_handler", () -> ModuleHookMap.builder().addModule(new TankModule(ToolTankHelper.TANK_HELPER)).modifier().levelDisplay(ModifierLevelDisplay.NO_LEVELS).priority(300).build());
  /** Handles the energy bar for Forge Energy using modifiers. */
  public static final ModifierHolder energyHandler = MODIFIERS.register("energy_handler", EnergyHandlerModifier::new);
  /** Handles the logic for eating tools. */
  public static final ModifierHolder edible = MODIFIERS.registerDynamic("edible");

  // creative
  /** Handles adding extra modifier slots to a tool in creative */
  public static final ModifierHolder creativeSlot = MODIFIERS.register("creative_slot", CreativeSlotModifier::new);
  /** Handles overriding stats on a tool. */
  public static final ModifierHolder statOverride = MODIFIERS.register("stat_override", StatOverrideModifier::new);


  /* deprecated fields */

  // modifiers with deprecated API
  /** Use API from {@link slimeknights.tconstruct.library.modifiers.modules.capacity.OverslimeModule} */
  public static final ModifierHolder overslime = MODIFIERS.register("overslime", OverslimeModifier::new);

  @SubscribeEvent
  void registerSerializers(RegisterEvent event) {
    if (event.getRegistryKey() == Registries.RECIPE_SERIALIZER) {
      // combinations
      FluidEffect.BLOCK_EFFECTS.register(getResource("conditional"), ConditionalFluidEffect.BlockContext.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("conditional"), ConditionalFluidEffect.EntityContext.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("scaling"), ScalingFluidEffect.BLOCK_LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("scaling"), ScalingFluidEffect.ENTITY_LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("alternatives"), AlternativesFluidEffect.BLOCK_LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("alternatives"), AlternativesFluidEffect.ENTITY_LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("sequence"), SequenceFluidEffect.BLOCK_LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("sequence"), SequenceFluidEffect.ENTITY_LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("offset"), OffsetBlockFluidEffect.LOADER);
      // simple
      FluidEffect.ENTITY_EFFECTS.register(getResource("calcified"), StrongBonesModifier.FLUID_EFFECT.getLoader());
      FluidEffect.ENTITY_EFFECTS.register(getResource("extinguish"), FluidEffect.EXTINGUISH_FIRE.getLoader());
      FluidEffect.ENTITY_EFFECTS.register(getResource("teleport"), RandomTeleportFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("weather"), FluidEffect.WEATHER.getLoader());
      // potions
      FluidEffect.ENTITY_EFFECTS.register(getResource("cure_effects"), CureEffectsFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("remove_effect"), RemoveEffectFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("mob_effect"), MobEffectFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("potion"), PotionFluidEffect.LOADER);
      // misc
      FluidEffect.ENTITY_EFFECTS.register(getResource("damage"), DamageFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("restore_hunger"), RestoreHungerFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("fire"), FireFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("freeze"), FreezeFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("award_stat"), AwardStatFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("add_breath"), AddBreathFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("push_entity"), PushEntityFluidEffect.LOADER);
      FluidEffect.ENTITY_EFFECTS.register(getResource("interact"), EntityInteractFluidEffect.INSTANCE.getLoader());
      // block
      FluidEffect.BLOCK_EFFECTS.register(getResource("place_block"), PlaceBlockFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("break_block"), BreakBlockFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("remove_block"), FluidEffect.REMOVE_BLOCK.getLoader());
      FluidEffect.BLOCK_EFFECTS.register(getResource("mob_effect_cloud"), MobEffectCloudFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("potion_cloud"), PotionCloudFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("move_block"), MoveBlocksFluidEffect.LOADER);
      FluidEffect.BLOCK_EFFECTS.register(getResource("interact"), BlockInteractFluidEffect.INSTANCE.getLoader());
      FluidEffect.BLOCK_EFFECTS.register(getResource("melt_block"), MeltBlockFluidEffect.LOADER);
      // shared
      FluidEffect.registerGeneral(getResource("drop_item"), DropItemFluidEffect.LOADER);
      FluidEffect.registerGeneral(getResource("explosion"), ExplosionFluidEffect.LOADER);
      FluidEffect.registerGeneral(getResource("set_block"), SetBlockFluidEffect.LOADER);
      FluidEffect.registerGeneral(getResource("area_mob_effect"), AreaMobEffectFluidEffect.LOADER);


      // modifier names, sometimes I wonder if I have too many registries for tiny JSON pieces
      ModifierLevelDisplay.LOADER.register(getResource("default"), ModifierLevelDisplay.DEFAULT.getLoader());
      ModifierLevelDisplay.LOADER.register(getResource("single_level"), ModifierLevelDisplay.SINGLE_LEVEL.getLoader());
      ModifierLevelDisplay.LOADER.register(getResource("no_levels"), ModifierLevelDisplay.NO_LEVELS.getLoader());
      ModifierLevelDisplay.LOADER.register(getResource("pluses"), ModifierLevelDisplay.PLUSES.getLoader());
      ModifierLevelDisplay.LOADER.register(getResource("unique"), ModifierLevelDisplay.UniqueForLevels.LOADER);
      ModifierLevelDisplay.LOADER.register(getResource("cap_level"), ModifierLevelDisplay.LevelCap.LOADER);
      ModifierLevelDisplay.LOADER.register(getResource("map_level"), ModifierLevelDisplay.MapLevel.LOADER);

      // modifier modules //
      ModifierModule.LOADER.register(getResource("empty"), ModifierModule.EMPTY.getLoader());
      // armor
      ModifierModule.LOADER.register(getResource("max_armor_attribute"), MaxArmorAttributeModule.LOADER);
      ModifierModule.LOADER.register(getResource("effect_immunity"), EffectImmunityModule.LOADER);
      ModifierModule.LOADER.register(getResource("mob_disguise"), MobDisguiseModule.LOADER);
      ModifierModule.LOADER.register(getResource("block_damage"), BlockDamageSourceModule.LOADER);
      ModifierModule.LOADER.register(getResource("cover_ground"), CoverGroundWalkerModule.LOADER);
      ModifierModule.LOADER.register(getResource("protection"), ProtectionModule.LOADER);
      ModifierModule.LOADER.register(getResource("adjust_damage"), AdjustDamageModule.LOADER);
      ModifierModule.LOADER.register(getResource("replace_fluid"), ReplaceBlockWalkerModule.LOADER);
      ModifierModule.LOADER.register(getResource("item_ability_walk_transform"), ItemAbilityWalkerTransformModule.LOADER);
      // behavior
      ModifierModule.LOADER.register(getResource("attribute"), AttributeModule.LOADER);
      ModifierModule.LOADER.register(getResource("reduce_tool_damage"), ReduceToolDamageModule.LOADER);
      ModifierModule.LOADER.register(getResource("repair_factor"), RepairFactorModule.LOADER);
      ModifierModule.LOADER.register(getResource("material_repair"), MaterialRepairModule.LOADER);
      ModifierModule.LOADER.register(getResource("show_offhand"), ShowOffhandModule.LOADER);
      ModifierModule.LOADER.register(getResource("item_abilities"), ItemAbilitiesModule.LOADER);
      ModifierModule.LOADER.register(getResource("item_ability_transform"), ItemAbilityTransformModule.LOADER);
      // edible
      ModifierModule.LOADER.register(getResource("edible"), EdibleModule.LOADER);
      ModifierModule.LOADER.register(getResource("edible_consume_durability"), EdibleConsumeDurabilityModule.LOADER);
      ModifierModule.LOADER.register(getResource("edible_representative_item"), EdibleRepresentativeItemModule.LOADER);
      ModifierModule.LOADER.register(getResource("edible_cure_effects"), EdibleCureEffectsModule.LOADER);
      ModifierModule.LOADER.register(getResource("edible_cure_random_effect"), EdibleCureRandomEffectModule.LOADER);
      ModifierModule.LOADER.register(getResource("edible_remove_effect"), EdibleRemoveEffectModule.LOADER);
      // build
      ModifierModule.LOADER.register(getResource("conditional_stat"), ConditionalStatModule.LOADER);
      ModifierModule.LOADER.register(getResource("modifier_slot"), ModifierSlotModule.LOADER);
      ModifierModule.LOADER.register(getResource("rarity"), RarityModule.LOADER);
      ModifierModule.LOADER.register(getResource("requirements"), ModifierRequirementsModule.LOADER);
      ModifierModule.LOADER.register(getResource("swappable_slot"), SwappableSlotModule.LOADER);
      ModifierModule.LOADER.register(getResource("swappable_bonus_slot"), SwappableSlotModule.BonusSlot.LOADER);
      ModifierModule.LOADER.register(getResource("swappable_tool_traits"), SwappableToolTraitsModule.LOADER);
      ModifierModule.LOADER.register(getResource("stat_boost"), StatBoostModule.LOADER);
      ModifierModule.LOADER.register(getResource("stat_copy"), StatCopyModule.LOADER);
      ModifierModule.LOADER.register(getResource("set_stat"), SetStatModule.LOADER);
      ModifierModule.LOADER.register(getResource("trait"), ModifierTraitModule.LOADER);
      ModifierModule.LOADER.register(getResource("volatile_data"), VolatileDataModule.LOADER);
      ModifierModule.LOADER.register(getResource("volatile_flag"), VolatileFlagModule.LOADER);
      ModifierModule.LOADER.register(getResource("volatile_int"), VolatileIntModule.LOADER);
      ModifierModule.LOADER.register(getResource("remove_component"), RemoveComponentModule.LOADER);
      ModifierModule.LOADER.register(getResource("raw_data"), RawDataModule.LOADER);
      // combat
      ModifierModule.LOADER.register(getResource("conditional_melee_damage"), ConditionalMeleeDamageModule.LOADER);
      ModifierModule.LOADER.register(getResource("conditional_power"), ConditionalPowerModule.LOADER);
      ModifierModule.LOADER.register(getResource("knockback"), KnockbackModule.LOADER);
      ModifierModule.LOADER.register(getResource("melee_attribute"), MeleeAttributeModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_explosion"), ProjectileExplosionModule.LOADER);
      ModifierModule.LOADER.register(getResource("sling_force"), SlingForceModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_experience"), ProjectileExperienceModule.LOADER);
      // mob effect
      ModifierModule.LOADER.register(getResource("weapon_mob_effect"), MobEffectModule.Weapon.LOADER);
      ModifierModule.LOADER.register(getResource("counter_mob_effect"), MobEffectModule.ArmorCounter.LOADER);
      ModifierModule.LOADER.register(getResource("tool_usage_mob_effect"), MobEffectModule.ToolUsage.LOADER);
      ModifierModule.LOADER.register(getResource("armor_attack_mob_effect"), MobEffectModule.ArmorAttack.LOADER);
      ModifierModule.LOADER.register(getResource("edible_mob_effect"), MobEffectModule.Edible.LOADER);
      // display
      ModifierModule.LOADER.register(getResource("durability_color"), DurabilityBarColorModule.LOADER);
      ModifierModule.LOADER.register(getResource("variant_name"), ModifierVariantNameModule.LOADER);
      ModifierModule.LOADER.register(getResource("variant_color"), ModifierVariantColorModule.LOADER);
      ModifierModule.LOADER.register(getResource("material_variant_color"), MaterialVariantColorModule.LOADER);
      ModifierModule.LOADER.register(getResource("show_interaction_source"), ShowInteractionSourceModule.LOADER);
      ModifierModule.LOADER.register(getResource("melee_instrument"), MeleeInstrumentModule.LOADER);
      ModifierModule.LOADER.register(getResource("stat_tooltip"), StatTooltipModule.LOADER);
      // enchantment
      ModifierModule.LOADER.register(getResource("constant_enchantment"), EnchantmentModule.Constant.LOADER);
      ModifierModule.LOADER.register(getResource("conditional_enchantment"), EnchantmentModule.Conditional.LOADER);
      ModifierModule.LOADER.register(getResource("block_loot_enchantment"), EnchantmentModule.BlockLoot.LOADER);
      ModifierModule.LOADER.register(getResource("armor_block_loot_enchantment"), EnchantmentModule.ArmorBlockLoot.LOADER);
      ModifierModule.LOADER.register(getResource("entity_loot_enchantment"), EnchantmentModule.EntityLoot.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_enchantment"), EnchantmentModule.ProjectileLoot.LOADER);
      // mining
      ModifierModule.LOADER.register(getResource("conditional_mining_speed"), ConditionalMiningSpeedModule.LOADER);
      // capacity
      ModifierModule.LOADER.register(getResource("capacity_bar"), CapacityBarModule.LOADER);
      ModifierModule.LOADER.register(getResource("durability_as_capacity"), DurabilityAsCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("energy_as_capacity"), EnergyAsCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("fluid_as_capacity"), FluidAsCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("fluid_predicate_as_capacity"), FluidPredicateAsCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("durability_shield"), DurabilityShieldModule.LOADER);
      ModifierModule.LOADER.register(getResource("loot_to_capacity"), LootToCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("damage_to_capacity"), DamageToCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("time_to_capacity"), TimeToCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("launch_capacity"), LaunchCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("mining_capacity"), MiningCapacityModule.LOADER);
      ModifierModule.LOADER.register(getResource("melee_capacity"), MeleeCapacityModule.LOADER);
      // technical
      ModifierModule.LOADER.register(getResource("armor_level"), ArmorLevelModule.LOADER);
      ModifierModule.LOADER.register(getResource("inventory"), InventoryModule.LOADER);
      ModifierModule.LOADER.register(getResource("inventory_menu"), InventoryMenuModule.LOADER);
      ModifierModule.LOADER.register(getResource("inventory_slot_menu"), InventorySlotMenuModule.INSTANCE.getLoader());

      // special
      ModifierModule.LOADER.register(getResource("smelting"), SmeltingModule.LOADER);
      ModifierModule.LOADER.register(getResource("autosmelt"), AutosmeltModule.LOADER);
      ModifierModule.LOADER.register(getResource("melting"), MeltingModule.LOADER);
      ModifierModule.LOADER.register(getResource("glow_walker"), GlowWalkerModule.LOADER);
      ModifierModule.LOADER.register(getResource("fire_walker"), FireWalkerModule.LOADER);
      ModifierModule.LOADER.register(getResource("lightspeed_attribute"), LightspeedAttributeModule.LOADER);
      ModifierModule.LOADER.register(getResource("zoom"), ZoomModule.LOADER);
      ModifierModule.LOADER.register(getResource("fov"), FovModule.LOADER);
      ModifierModule.LOADER.register(getResource("damage_on_unequip"), DamageOnUnequipModule.LOADER);
      ModifierModule.LOADER.register(getResource("damage_on_shoot"), DamageOnShootModule.LOADER);
      ModifierModule.LOADER.register(getResource("reduce_effect_on_unequip"), ReduceEffectOnUnequipModule.LOADER);
      ModifierModule.LOADER.register(getResource("clear_effect_on_unequip"), ClearEffectOnUnequipModule.LOADER);
      ModifierModule.LOADER.register(getResource("share_durability"), ShareDurabilityModule.LOADER);
      ModifierModule.LOADER.register(getResource("craft_count"), CraftCountModule.LOADER);
      ModifierModule.LOADER.register(getResource("tipped"), TippedModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_bounce"), ProjectileBounceModule.LOADER);
      ModifierModule.LOADER.register(getResource("block_item_provider"), BlockItemProviderModule.LOADER);
      ModifierModule.LOADER.register(getResource("tool_damage_range"), ToolDamageRangeModule.LOADER);
      ModifierModule.LOADER.register(getResource("golden_attribute"), GoldenAttributeModule.LOADER);
      // interaction
      ModifierModule.LOADER.register(getResource("brush"), BrushModule.LOADER);
      ModifierModule.LOADER.register(getResource("campfire_extinguish"), ExtinguishCampfireModule.LOADER);
      ModifierModule.LOADER.register(getResource("fishing"), FishingModule.LOADER);
      ModifierModule.LOADER.register(getResource("harvest"), HarvestModule.LOADER);
      ModifierModule.LOADER.register(getResource("place_glow"), PlaceGlowModule.LOADER);
      ModifierModule.LOADER.register(getResource("place_fire"), PlaceFireModule.LOADER);
      ModifierModule.LOADER.register(getResource("bucket"), BucketModule.LOADER);
      ModifierModule.LOADER.register(getResource("tank_interaction"), TankInteractionModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_place_glow"), ProjectilePlaceGlowModule.LOADER);
      ModifierModule.LOADER.register(getResource("shears"), ShearsModule.LOADER);
      ModifierModule.LOADER.register(getResource("throwing"), ThrowingModule.LOADER);
      ModifierModule.LOADER.register(getResource("spitting"), SpittingModule.LOADER);
      ModifierModule.LOADER.register(getResource("splashing"), SplashingModule.LOADER);
      ModifierModule.LOADER.register(getResource("slurping"), SlurpingModule.LOADER);
      ModifierModule.LOADER.register(getResource("fireball"), FireballModule.LOADER);
      // sling
      ModifierModule.LOADER.register(getResource("sling_leap"), SlingLeapModule.LOADER);
      ModifierModule.LOADER.register(getResource("sling_knockback"), SlingKnockbackModule.LOADER);
      ModifierModule.LOADER.register(getResource("sling_teleport"), SlingTeleportModule.LOADER);
      // durability
      ModifierModule.LOADER.register(getResource("repair_on_break"), RepairOnBreakModule.LOADER);
      // overslime
      ModifierModule.LOADER.register(getResource("overgrowth"), OvergrowthModule.LOADER);
      ModifierModule.LOADER.register(getResource("overburn"), OverburnModule.INSTANCE.getLoader());
      ModifierModule.LOADER.register(getResource("overshield"), OvershieldModule.LOADER);
      // combat
      ModifierModule.LOADER.register(getResource("fiery_attack"), FieryAttackModule.LOADER);
      ModifierModule.LOADER.register(getResource("fiery_armor_attack"), FieryArmorAttackModule.LOADER);
      ModifierModule.LOADER.register(getResource("freezing_attack"), FreezingAttackModule.LOADER);
      ModifierModule.LOADER.register(getResource("spilling"), SpillingModule.LOADER);
      ModifierModule.LOADER.register(getResource("channeling"), ChannelingModule.LOADER);
      ModifierModule.LOADER.register(getResource("smashing"), SmashingModule.LOADER);
      ModifierModule.LOADER.register(getResource("severing"), SeveringModule.LOADER);
      ModifierModule.LOADER.register(getResource("blocking"), BlockingModule.LOADER);
      ModifierModule.LOADER.register(getResource("lifesteal"), LifestealModule.LOADER);
      // armor
      ModifierModule.LOADER.register(getResource("enderclearance"), EnderclearanceModule.LOADER);
      ModifierModule.LOADER.register(getResource("depth_protection"), DepthProtectionModule.LOADER);
      ModifierModule.LOADER.register(getResource("flame_barrier"), FlameBarrierModule.LOADER);
      ModifierModule.LOADER.register(getResource("kinetic"), KineticModule.LOADER);
      ModifierModule.LOADER.register(getResource("recurrent_protection"), RecurrentProtectionModule.LOADER);
      ModifierModule.LOADER.register(getResource("shield_strap"), ShieldStrapModule.LOADER);
      ModifierModule.LOADER.register(getResource("tool_belt"), ToolBeltModule.LOADER);
      ModifierModule.LOADER.register(getResource("minimap"), MinimapModule.LOADER);
      ModifierModule.LOADER.register(getResource("sleeves"), SleevesModule.LOADER);
      ModifierModule.LOADER.register(getResource("soulspeed"), SoulSpeedModule.LOADER);
      ModifierModule.LOADER.register(getResource("restore_lost_health"), RestoreLostHealthModule.LOADER);
      ModifierModule.LOADER.register(getResource("update_health"), UpdateHealthModule.LOADER);
      ModifierModule.LOADER.register(getResource("teleport_dodge"), TeleportDodgeModule.LOADER);
      // counterattack
      ModifierModule.LOADER.register(getResource("thorns"), ThornsModule.LOADER);
      ModifierModule.LOADER.register(getResource("fiery_counter"), FieryCounterModule.LOADER);
      ModifierModule.LOADER.register(getResource("freezing_counter"), FreezingCounterModule.LOADER);
      ModifierModule.LOADER.register(getResource("knockback_counter"), KnockbackCounterModule.LOADER);
      // ranged
      ModifierModule.LOADER.register(getResource("restrict_projectile_angle"), RestrictAngleModule.LOADER);
      ModifierModule.LOADER.register(getResource("bulk_quiver"), BulkQuiverModule.LOADER);
      ModifierModule.LOADER.register(getResource("trick_quiver"), TrickQuiverModule.LOADER);
      ModifierModule.LOADER.register(getResource("quiver_inventory"), QuiverInventoryModule.LOADER);
      ModifierModule.LOADER.register(getResource("infinity"), InfinityModule.LOADER);
      ModifierModule.LOADER.register(getResource("punch"), PunchModule.LOADER);
      ModifierModule.LOADER.register(getResource("reverse_punch"), ReversePunchModule.LOADER);
      ModifierModule.LOADER.register(getResource("arrow_pierce"), ArrowPierceModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_gravity"), ProjectileGravityModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_fuse"), ProjectileFuseModule.LOADER);
      ModifierModule.LOADER.register(getResource("projectile_attract_mobs"), ProjectileAttractMobsModule.LOADER);
      // cosmetic
      ModifierModule.LOADER.register(getResource("dye"), DyeModule.LOADER);
      ModifierModule.LOADER.register(getResource("embellishment"), EmbellishmentModule.LOADER);
      ModifierModule.LOADER.register(getResource("trim"), TrimModule.LOADER);
      ModifierModule.LOADER.register(getResource("banner"), BannerModule.LOADER);

      // modifier predicates
      ModifierPredicate.LOADER.register(getResource("single"), SingleModifierPredicate.LOADER);
      ModifierPredicate.LOADER.register(getResource("slot_type"), SlotTypeModifierPredicate.LOADER);

      // swappable variants
      SwappableVariant.LOADER.register(getResource("string"), SwappableString.LOADER);
      SwappableVariant.LOADER.register(getResource("material"), SwappableMaterial.LOADER);
      SwappableVariant.LOADER.register(getResource("slot_type"), SwappableSlotType.LOADER);
      SwappableVariant.LOADER.register(getResource("component"), SwappableDataComponent.LOADER);
      // variant formatters
      VariantFormatter.LOADER.register(getResource("string"), VariantFormatter.STRING.getLoader());
      VariantFormatter.LOADER.register(getResource("material"), VariantFormatter.MATERIAL.getLoader());
      VariantFormatter.LOADER.register(getResource("slot_type"), VariantFormatter.SLOT_TYPE.getLoader());
      VariantFormatter.LOADER.register(getResource("argument"), ArgumentVariantFormatter.LOADER);


      // variables
      // block
      BlockVariable.LOADER.register(getResource("constant"), BlockVariable.Constant.LOADER);
      BlockVariable.LOADER.register(getResource("conditional"), ConditionalBlockVariable.LOADER);
      BlockVariable.LOADER.register(getResource("blast_resistance"), BlockVariable.BLAST_RESISTANCE.getLoader());
      BlockVariable.LOADER.register(getResource("hardness"), BlockVariable.HARDNESS.getLoader());
      BlockVariable.LOADER.register(getResource("state_property"), StatePropertyVariable.LOADER);
      // entity
      EntityVariable.LOADER.register(getResource("constant"), EntityVariable.Constant.LOADER);
      EntityVariable.LOADER.register(getResource("conditional"), ConditionalEntityVariable.LOADER);
      EntityVariable.LOADER.register(getResource("health"), EntityVariable.HEALTH.getLoader());
      EntityVariable.LOADER.register(getResource("height"), EntityVariable.HEIGHT.getLoader());
      EntityVariable.LOADER.register(getResource("attribute"), AttributeEntityVariable.LOADER);
      EntityVariable.LOADER.register(getResource("effect_level"), EntityEffectLevelVariable.LOADER);
      EntityVariable.LOADER.register(getResource("light"), EntityLightVariable.LOADER);
      EntityVariable.LOADER.register(getResource("equipment_count"), EquipmentCountEntityVariable.LOADER);
      EntityVariable.LOADER.register(getResource("biome_temperature"), EntityVariable.BIOME_TEMPERATURE.getLoader());
      EntityVariable.LOADER.register(getResource("water"), EntityVariable.WATER.getLoader());
      EntityVariable.LOADER.register(getResource("armor_coverage"), EntityVariable.ARMOR_COVERAGE.getLoader());
      EntityVariable.LOADER.register(getResource("player_stat"), PlayerStatVariable.LOADER);
      // tool
      ToolVariable.LOADER.register(getResource("constant"), ToolVariable.Constant.LOADER);
      ToolVariable.register(getResource("tool_conditional"), ConditionalToolVariable.LOADER);
      ToolVariable.register(getResource("tool_durability"), ToolVariable.CURRENT_DURABILITY.getLoader());
      ToolVariable.register(getResource("tool_lost_durability"), ToolVariable.CURRENT_DAMAGE.getLoader());
      ToolVariable.register(getResource("tool_stat"), ToolStatVariable.LOADER);
      ToolVariable.register(getResource("stat_multiplier"), StatMultiplierVariable.LOADER);
      ToolVariable.register(getResource("capacity"), CapacityVariable.LOADER);
      ToolVariable.register(getResource("modifier_level"), ModifierLevelVariable.LOADER);
      ToolVariable.register(getResource("fluid_amount"), FluidAmountVariable.LOADER);
      ToolVariable.register(getResource("tank_capacity"), TankCapacityVariable.LOADER);
      // stat
      ConditionalStatVariable.LOADER.register(getResource("constant"), ConditionalStatVariable.Constant.LOADER);
      ConditionalStatVariable.register(getResource("entity"), EntityConditionalStatVariable.LOADER);
      // melee
      MeleeVariable.LOADER.register(getResource("constant"), MeleeVariable.Constant.LOADER);
      MeleeVariable.LOADER.register(getResource("entity"), EntityMeleeVariable.LOADER);
      // power
      PowerVariable.LOADER.register(getResource("constant"), PowerVariable.Constant.LOADER);
      PowerVariable.LOADER.register(getResource("entity"), EntityPowerVariable.LOADER);
      PowerVariable.LOADER.register(getResource("attachment"), AttachmentPowerVariable.LOADER);
      // mining speed
      MiningSpeedVariable.LOADER.register(getResource("constant"), MiningSpeedVariable.Constant.LOADER);
      MiningSpeedVariable.LOADER.register(getResource("block"), BlockMiningSpeedVariable.LOADER);
      MiningSpeedVariable.LOADER.register(getResource("block_light"), BlockLightVariable.LOADER);
      MiningSpeedVariable.LOADER.register(getResource("biome_temperature"), BlockTemperatureVariable.LOADER);
      MiningSpeedVariable.LOADER.register(getResource("effective"), EffectiveMiningSpeedVariable.LOADER);
      // protection
      ProtectionVariable.LOADER.register(getResource("constant"), ProtectionVariable.Constant.LOADER);
      ProtectionVariable.LOADER.register(getResource("entity"), EntityProtectionVariable.LOADER);

      // tank helper
      ToolTankHelper.LOADABLE.register(getResource("tank"), ToolTankHelper.TANK_HELPER);
      ToolTankHelper.LOADABLE.register(getResource("smashing"), SmashingModule.TANK_HELPER);
    }
  }


  /** Adds all relevant items to the creative tab, called by general */
  public static void addTabItems(ItemDisplayParameters itemDisplayParameters, CreativeModeTab.Output output) {
    output.accept(silkyCloth);
    // dragon scale is handled by world
    output.accept(emeraldReinforcement);
    output.accept(slimesteelReinforcement);
    // the pattern is listed once, with the tables: a tab refuses the same stack twice
    output.accept(ironReinforcement);
    output.accept(searedReinforcement);
    output.accept(goldReinforcement);
    output.accept(cobaltReinforcement);
    output.accept(obsidianReinforcement);
    creativeSlotItem.get().addVariants(unique(output));
    // modifier crystal is handled by tool parts tab
  }
}
