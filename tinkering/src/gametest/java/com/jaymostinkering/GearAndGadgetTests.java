package com.jaymostinkering;

import com.jaymostinkering.neo.event.entity.living.FinalizeSpawnEvent;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.gadgets.entity.FancyArmorStandEntity;
import slimeknights.tconstruct.gadgets.entity.FancyArmorStandEntity.StandType;
import slimeknights.tconstruct.gadgets.entity.FancyItemFrameEntity;
import slimeknights.tconstruct.gadgets.entity.FrameType;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.tools.data.ModifierIds;
import slimeknights.tconstruct.tools.data.material.MaterialIds;
import slimeknights.tconstruct.world.block.FoliageType;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static com.jaymostinkering.SmelteryTests.check;

/** Shields, slime gear, item frames, armour stands and the other gadgets */
public final class GearAndGadgetTests {
  /** Joins a player who can be hurt and uses things up: the helper's own mock player is always creative */
  static ServerPlayer survivor(GameTestHelper helper, Vec3 pos) {
    MinecraftServer server = helper.getLevel().getServer();
    CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-survivor"), false);
    ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
    Connection connection = new Connection(PacketFlow.SERVERBOUND);
    new EmbeddedChannel(connection);
    server.getPlayerList().placeNewPlayer(connection, player, cookie);
    player.setGameMode(GameType.SURVIVAL);
    // nothing hurts a player whose client is still loading
    player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
    Vec3 absolute = helper.absoluteVec(pos);
    player.snapTo(absolute.x, absolute.y, absolute.z, 0, 0);
    player.setYHeadRot(0);
    return player;
  }

  /** Builds a tool, out of iron where it takes materials */
  private static ItemStack build(IModifiable item) {
    return ToolBuildHandler.createSingleMaterial(item, MaterialRegistry.getHolder(MaterialIds.iron));
  }

  private static void floor(GameTestHelper helper) {
    for (int x = 0; x < 8; x++) {
      for (int z = 0; z < 8; z++) {
        helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
      }
    }
  }

  /** Hits the player, forgetting the last hit first */
  private static float hit(GameTestHelper helper, ServerPlayer player, LivingEntity attacker, float amount) {
    player.setHealth(player.getMaxHealth());
    player.damageCooldownTime = 0;
    player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(attacker), amount);
    return player.getMaxHealth() - player.getHealth();
  }

  @GameTest
  public void shieldsBlockWhatIsInFront(GameTestHelper helper) {
    floor(helper);
    ItemStack stack = ToolBuildHandler.buildItemFromMaterials(TinkerTools.plateShield.get(), ToolMaterials.of(MaterialIds.wood, MaterialIds.iron));
    ToolStack tool = ToolStack.from(stack);
    check(helper, stack.has(DataComponents.BLOCKS_ATTACKS), "a shield has the component the game blocks with");
    check(helper, tool.getStats().get(ToolStats.BLOCK_AMOUNT) >= 100, "a plate shield blocks 100 damage, not " + tool.getStats().get(ToolStats.BLOCK_AMOUNT));

    ServerPlayer player = survivor(helper, new Vec3(4.5, 1, 4.5));
    Zombie ahead = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(4, 1, 6));
    Zombie behind = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(4, 1, 2));
    player.setItemInHand(InteractionHand.OFF_HAND, stack);
    check(helper, hit(helper, player, ahead, 6) > 5, "a lowered shield stops nothing");

    check(helper, player.getItemInHand(InteractionHand.OFF_HAND).use(helper.getLevel(), player, InteractionHand.OFF_HAND).consumesAction(), "the shield is raised");
    for (int i = 0; i < 10; i++) {
      player.doTick();
    }
    check(helper, player.isBlocking(), "the player is blocking");
    int damage = tool.getDamage();
    float taken = hit(helper, player, ahead, 6);
    check(helper, taken == 0, "a blow from the front is blocked, but " + taken + " got through");
    ItemStack held = player.getItemInHand(InteractionHand.OFF_HAND);
    int worn = ToolStack.from(held).getDamage() - damage;
    check(helper, worn == 7, "blocking 6 damage wears the shield by 7, not " + worn);
    check(helper, hit(helper, player, behind, 6) > 5, "a blow from behind is not blocked");
    player.setHealth(player.getMaxHealth());
    player.damageCooldownTime = 0;
    player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().indirectMagic(ahead, ahead), 6);
    check(helper, player.getHealth() < player.getMaxHealth(), "magic goes past a shield");

    // broken shields are not raised
    player.stopUsingItem();
    ToolStack.from(held).setDamage(Integer.MAX_VALUE);
    check(helper, ToolDamageUtil.isBroken(held), "the shield broke");
    held.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
    for (int i = 0; i < 10; i++) {
      player.doTick();
    }
    check(helper, !player.isBlocking(), "a broken shield blocks nothing");
    // and a pickaxe never blocks
    check(helper, !build(TinkerTools.pickaxe.get()).has(DataComponents.BLOCKS_ATTACKS), "a pickaxe has no blocking component");
    player.discard();
    helper.succeed();
  }

  @GameTest
  public void slimeWingsGlide(GameTestHelper helper) {
    ItemStack stack = ToolBuildHandler.buildItemRandomMaterials(TinkerTools.slimesuit.get(net.minecraft.world.item.equipment.ArmorType.CHESTPLATE), helper.getLevel().getRandom());
    check(helper, !LivingEntity.canGlideUsing(stack, EquipmentSlot.CHEST), "a slime chestplate without wings does not glide");
    ToolStack.from(stack).addModifier(ModifierIds.wings, 1);
    check(helper, LivingEntity.canGlideUsing(stack, EquipmentSlot.CHEST), "wings let it glide");
    check(helper, !LivingEntity.canGlideUsing(stack, EquipmentSlot.HEAD), "but only on the chest");
    ToolStack.from(stack).setDamage(Integer.MAX_VALUE);
    check(helper, !LivingEntity.canGlideUsing(stack, EquipmentSlot.CHEST), "broken wings do not glide");
    helper.succeed();
  }

  /** A mob readied inside a piece of land being made remembers the level, not that piece: it may wait long to join */
  @GameTest
  public void readiedMobsKeepNoLand(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    ServerLevelAccessor region = (ServerLevelAccessor) Proxy.newProxyInstance(ServerLevelAccessor.class.getClassLoader(), new Class<?>[] {ServerLevelAccessor.class},
      (proxy, method, args) -> method.invoke(level, args));
    Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.STRUCTURE);
    zombie.setPos(helper.absoluteVec(new Vec3(4.5, 1, 4.5)));
    zombie.finalizeSpawn(region, level.getCurrentDifficultyAt(zombie.blockPosition()), EntitySpawnReason.STRUCTURE, null);
    FinalizeSpawnEvent event = ((FinalizeSpawnEvent.Pending) zombie).jaymostinkering$takePendingFinalize();
    check(helper, event != null, "a readied mob remembers it for when it joins");
    check(helper, event.getLevel() == level, "it holds the level, not the land it was made with: " + event.getLevel().getClass());
    helper.succeed();
  }

  /** Flinging throws whoever holds the staff away from the block they aim at */
  @GameTest(maxTicks = 60)
  public void slimeStaffFlings(GameTestHelper helper) {
    floor(helper);
    ItemStack stack = ToolBuildHandler.buildItemRandomMaterials(TinkerTools.earthStaff.get(), helper.getLevel().getRandom());
    ToolStack.from(stack).addModifier(new ModifierId(net.minecraft.resources.Identifier.fromNamespaceAndPath("tconstruct", "flinging")), 1);
    ServerPlayer player = survivor(helper, new Vec3(4.5, 1, 4.5));
    player.setXRot(80);
    player.setOnGround(true);
    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
    check(helper, stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(), "the staff is drawn");
    check(helper, player.isUsingItem(), "the player draws the staff");
    for (int i = 0; i < 40; i++) {
      player.setOnGround(true);
      player.setDeltaMovement(Vec3.ZERO);
      player.doTick();
    }
    player.setOnGround(true);
    player.setDeltaMovement(Vec3.ZERO);
    player.releaseUsingItem();
    check(helper, player.getDeltaMovement().y > 0.3, "letting go flings the player up, not " + player.getDeltaMovement());
    check(helper, ToolStack.from(player.getMainHandItem()).getDamage() > 0, "flinging wears the staff");
    player.discard();
    helper.succeed();
  }

  /** Hangs a frame on a wall at the position */
  private static FancyItemFrameEntity frame(GameTestHelper helper, BlockPos pos, FrameType type) {
    helper.setBlock(pos.north(), Blocks.STONE);
    FancyItemFrameEntity frame = new FancyItemFrameEntity(helper.getLevel(), helper.absolutePos(pos), Direction.SOUTH, type);
    check(helper, frame.survives(), type + " frame hangs on the wall");
    helper.getLevel().addFreshEntity(frame);
    return frame;
  }

  private static void tick(FancyItemFrameEntity frame, int ticks) {
    for (int i = 0; i < ticks; i++) {
      frame.tick();
    }
  }

  @GameTest
  public void framesTurnAndDropThemselves(GameTestHelper helper) {
    FancyItemFrameEntity gold = frame(helper, new BlockPos(1, 2, 1), FrameType.GOLD);
    gold.setItem(new ItemStack(Items.APPLE));
    tick(gold, 40);
    check(helper, gold.getRotation() == 2, "a gold frame turns once a second, but stands at " + gold.getRotation());
    FancyItemFrameEntity reversed = frame(helper, new BlockPos(3, 2, 1), FrameType.REVERSED_GOLD);
    reversed.setItem(new ItemStack(Items.APPLE));
    tick(reversed, 20);
    check(helper, reversed.getRotation() == 7, "a reversed gold frame turns the other way, but stands at " + reversed.getRotation());

    ServerPlayer player = survivor(helper, new Vec3(5.5, 1, 3.5));
    FancyItemFrameEntity diamond = frame(helper, new BlockPos(5, 2, 1), FrameType.DIAMOND);
    diamond.setItem(new ItemStack(Items.APPLE));
    for (int i = 0; i < 20; i++) {
      diamond.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
    }
    check(helper, diamond.getRotation() == 16, "a diamond frame winds up to 16, not " + diamond.getRotation());
    check(helper, diamond.getAnalogOutput() == 16 || diamond.getAnalogOutput() == 15, "a comparator reads it as " + diamond.getAnalogOutput());
    tick(diamond, 600);
    check(helper, diamond.getRotation() >= 14 && diamond.getRotation() < 16, "a diamond frame winds down, but stands at " + diamond.getRotation());

    // every frame drops its own item
    int x = 1;
    for (FrameType type : FrameType.values()) {
      FancyItemFrameEntity frame = frame(helper, new BlockPos(x++, 5, 5), type);
      check(helper, frame.fireImmune() == (type == FrameType.NETHERITE), "only netherite frames stand fire: " + type);
      frame.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1);
      check(helper, frame.isRemoved(), type + " frame breaks");
      check(helper, !helper.getLevel().getEntitiesOfClass(ItemEntity.class, frame.getBoundingBox().inflate(3), item -> item.getItem().is(TinkerGadgets.itemFrame.get(type))).isEmpty(), type + " frame drops itself");
    }
    player.discard();
    helper.succeed();
  }

  /** A filled clear frame passes a click on to the block it hangs on */
  @GameTest
  public void clearFrameOpensWhatIsBehind(GameTestHelper helper) {
    FancyItemFrameEntity frame = frame(helper, new BlockPos(2, 2, 2), FrameType.CLEAR);
    BlockPos behind = new BlockPos(2, 2, 1);
    helper.setBlock(behind, Blocks.CHEST);
    frame.setItem(new ItemStack(Items.APPLE));
    ServerPlayer player = survivor(helper, new Vec3(2.5, 1, 4.5));
    frame.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
    check(helper, player.containerMenu != player.inventoryMenu, "the chest behind opens");
    check(helper, frame.getRotation() == 0, "and the item does not turn");
    player.closeContainer();
    player.setShiftKeyDown(true);
    frame.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
    check(helper, player.containerMenu == player.inventoryMenu && frame.getRotation() == 1, "sneaking turns the item instead");
    player.discard();
    helper.succeed();
  }

  @GameTest
  public void armorStandsKeepTheirKind(GameTestHelper helper) {
    floor(helper);
    ServerPlayer player = survivor(helper, new Vec3(4.5, 1, 7.5));
    int x = 1;
    for (StandType type : StandType.values()) {
      BlockPos below = new BlockPos(x, 0, 2);
      x += 2;
      ItemStack stack = new ItemStack(TinkerGadgets.armorStand.get(type));
      player.setItemInHand(InteractionHand.MAIN_HAND, stack);
      BlockPos pos = helper.absolutePos(below);
      stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false)));
      var stands = helper.getLevel().getEntitiesOfClass(FancyArmorStandEntity.class, new net.minecraft.world.phys.AABB(pos.above()));
      check(helper, stands.size() == 1, type + " stand is placed: " + stands.size());
      FancyArmorStandEntity stand = stands.getFirst();
      check(helper, stand.getStandType() == type, type + " stand is a " + stand.getStandType());
      check(helper, stand.isSmall() == (type == StandType.BAMBOO), "only bamboo stands are small: " + type);
      check(helper, stand.showArms() == (type == StandType.BONE || type == StandType.NECROTIC_BONE), "only bone stands have arms: " + type);
      check(helper, !stand.isClearHidden(), "an empty stand shows: " + type);
      stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
      check(helper, stand.isClearHidden() == (type == StandType.CLEAR), "only a dressed clear stand hides: " + type);

      // two hits take it down, as with the game's own
      for (int i = 0; i < 2; i++) {
        stand.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1);
      }
      check(helper, stand.isRemoved(), type + " stand breaks");
      var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(pos.above()).inflate(1));
      check(helper, drops.stream().anyMatch(item -> item.getItem().is(TinkerGadgets.armorStand.get(type))), type + " stand drops itself");
      check(helper, drops.stream().anyMatch(item -> item.getItem().is(Items.IRON_HELMET)), type + " stand drops what it wore");
      drops.forEach(ItemEntity::discard);
    }
    player.discard();
    helper.succeed();
  }

  @GameTest(maxTicks = 60)
  public void punjiSticksHurt(GameTestHelper helper) {
    floor(helper);
    helper.setBlock(new BlockPos(4, 1, 4), TinkerGadgets.punji.get());
    Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(4, 1, 4));
    helper.succeedWhen(() -> check(helper, zombie.getHealth() < zombie.getMaxHealth(), "punji sticks hurt who stands in them"));
  }

  @GameTest
  public void cakesFeedAndBless(GameTestHelper helper) {
    floor(helper);
    ServerPlayer player = survivor(helper, new Vec3(4.5, 1, 7.5));
    int x = 1;
    for (FoliageType type : FoliageType.values()) {
      BlockPos pos = new BlockPos(x++, 1, 3);
      if (type == FoliageType.ICHOR) {
        helper.setBlock(pos.above(), Blocks.STONE);
      }
      helper.setBlock(pos, TinkerGadgets.cake.get(type));
      player.removeAllEffects();
      player.getFoodData().setFoodLevel(6);
      BlockPos absolute = helper.absolutePos(pos);
      var result = helper.getLevel().getBlockState(absolute).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
      check(helper, result.consumesAction(), type + " cake is eaten");
      check(helper, player.getFoodData().getFoodLevel() > 6, type + " cake feeds");
      check(helper, !player.getActiveEffects().isEmpty(), type + " cake gives its effect");
      check(helper, helper.getBlockState(pos).getValue(CakeBlock.BITES) == 1, type + " cake loses a slice");
    }
    player.discard();
    helper.succeed();
  }
}
