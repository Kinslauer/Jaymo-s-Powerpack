package slimeknights.tconstruct.world.client;

import net.minecraft.client.renderer.entity.state.SlimeRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.world.entity.ArmoredSlimeEntity;

/** What is drawn of a slime that may wear a helmet and have a metal core */
public class ArmoredSlimeState extends SlimeRenderState {
  /** If true, the slime has a metal core */
  public boolean metal = false;
  /** Helmet worn; heads and blocks are held by the vanilla state instead */
  public ItemStack helmet = ItemStack.EMPTY;

  /** Reads the state from the slime */
  public void extract(ArmoredSlimeEntity entity) {
    this.metal = entity.isMetal();
    this.helmet = entity.getItemBySlot(EquipmentSlot.HEAD);
  }
}
