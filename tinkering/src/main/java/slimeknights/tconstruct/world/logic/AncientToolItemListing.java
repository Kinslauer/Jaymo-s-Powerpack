package slimeknights.tconstruct.world.logic;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.RandomMaterial;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Offer for wandering traders to randomly sell an ancient tool. Trades are data on 26.3, and a data trade can't price
 * the tool by its materials, so the wandering trader's offers get this added in code.
 */
public final class AncientToolItemListing {
  private AncientToolItemListing() {}

  /** Offers the vanilla trader's rare trade was picked from when the config weight was set against them */
  private static final int VANILLA_RARE_TRADES = 6;

  /** Adds an ancient tool to a trader's offers, as often as the config asks */
  public static void addOffer(RandomSource random, MerchantOffers offers) {
    int weight = Config.COMMON.wandererAncientToolWeight.get();
    if (random.nextInt(weight + VANILLA_RARE_TRADES) < weight) {
      MerchantOffer offer = getOffer(random);
      if (offer != null) {
        offers.add(offer);
      }
    }
  }

  /** Makes an offer for a random ancient tool, priced by its material tier, or null if there are no trader tools */
  @Nullable
  public static MerchantOffer getOffer(RandomSource random) {
    // step 1: select ancient tool
    Optional<Holder<Item>> selected = BuiltInRegistries.ITEM.get(TinkerTags.Items.TRADER_TOOLS).flatMap(t -> t.getRandomElement(random));
    if (selected.isPresent() && selected.get().value() instanceof IModifiable toolItem) {
      // step 2: select materials
      ToolStack tool = ToolBuildHandler.buildToolRandomMaterials(toolItem, RandomMaterial.ancient(), random);
      // step 3: calculate cost based on tier
      float tier = 0;
      ToolMaterials materials = tool.getMaterials();
      if (materials.isEmpty()) {
        // if no materials, just choose a baseline tier of 2
        tier = 2;
      } else {
        for (MaterialVariant material : materials) {
          tier += material.get().getTier();
        }
        tier /= materials.size();
      }
      // formula is a cost of 6-8 emeralds per tier, meaning cost ranges from 6 (min tier 1) to 32 (max tier 4)
      int cost = Math.round(tier * 6) + random.nextInt(Math.round(2 * tier) + 1);
      return new MerchantOffer(new ItemCost(Items.EMERALD, cost), tool.getStack(), 1, 15, 1);
    }
    return null;
  }
}
