package slimeknights.tconstruct.plugin;

import net.minecraft.resources.Identifier;

/** IDs of resources from other mods we wish to reference, mostly in datagen. Used when an ID is used in multiple places or may change. */
public interface ModIds {
  /** Mod ID for Ceramics, for melting and casting compatability. */
  String CERAMICS = "ceramics";
  /** Mod ID for Create, used for some casting recipes and tags */
  String CREATE = "create";
  /** Mod ID for Farmers Delight, used for some casting recipes and tags */
  String FARMERS_DELIGHT = "farmersdelight";
  /** Mod ID for Headlight, used for the headlight modifier */
  String HEADLIGHT = "headlight";
  /** Mod ID for Immersive Engineering */
  String IMMERSIVE_ENGINEERING = "immersiveengineering";
  /** Mod ID for Shield Parry, to tag their enchantment and tag our tools. */
  String PARRY = "parry";
  /** Mod ID for MmmMmmMmmMmm Test Dummies, for compatability with dummy shielding and preventing modifier exploits */
  String TEST_DUMMY = "dummmmmmy";
  /** Mod ID for The One Probe, for the probe modifier. */
  String THE_ONE_PROBE = "theoneprobe";
  /** Mod ID for Tool's Complement, for tool melting. */
  String TOOLS_COMPLEMENT = "tools_complement";
  /** Mod ID for Twilight Forest, for material and tool compatability. */
  String TWILIGHT_FOREST = "twilightforest";

  /** ID for the light data component from the headlight mod. */
  Identifier HEADLIGHT_COMPONENT = Identifier.fromNamespaceAndPath(HEADLIGHT, "level");
}
