package slimeknights.tconstruct.world;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SkullBlock;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.common.EventBusSubscriber;
import com.jaymostinkering.neo.event.entity.living.LivingDropsEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingVisibilityEvent;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.config.Config;


@SuppressWarnings("unused")
@EventBusSubscriber(modid = TConstruct.MOD_ID)
public class WorldEvents {
  /* Heads */

  @SubscribeEvent
  static void livingVisibility(LivingVisibilityEvent event) {
    Entity lookingEntity = event.getLookingEntity();
    if (lookingEntity == null) {
      return;
    }
    ItemStack helmet = event.getEntity().getItemBySlot(EquipmentSlot.HEAD);
    Item item = helmet.getItem();
    if (item != Items.AIR && TinkerWorld.headItems.contains(item)) {
      if (lookingEntity.getType() == ((TinkerHeadType)((SkullBlock)((BlockItem)item).getBlock()).getType()).getType()) {
        event.modifyVisibility(0.5f);
      }
    }
  }

  @SubscribeEvent
  static void creeperKill(LivingDropsEvent event) {
    Entity entity = event.getSource().getEntity();
    if (entity instanceof Creeper creeper) {
      // same rule the game uses for a charged creeper's one head
      if (creeper.isPowered() && !creeper.droppedSkulls) {
        LivingEntity dying = event.getEntity();
        TinkerHeadType headType = TinkerHeadType.fromEntityType(dying.getType());
        if (headType != null && Config.COMMON.headDrops.get(headType).get()) {
          creeper.droppedSkulls = true;
          ItemEntity head = new ItemEntity(dying.level(), dying.getX(), dying.getY(), dying.getZ(), new ItemStack(TinkerWorld.heads.get(headType)));
          head.setDefaultPickUpDelay();
          event.getDrops().add(head);
        }
      }
    }
  }
}
