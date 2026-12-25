package slimeknights.tconstruct.tools.data.material;

import net.minecraft.data.PackOutput;
import slimeknights.tconstruct.library.data.material.AbstractMaterialDataProvider;
import slimeknights.tconstruct.library.data.material.AbstractMaterialTraitDataProvider;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.tools.data.ModifierIds;
import slimeknights.tconstruct.tools.stats.PlatingMaterialStats;
import slimeknights.tconstruct.tools.stats.RepairStats;
import slimeknights.tconstruct.tools.stats.SlimeStats;
import slimeknights.tconstruct.tools.stats.StatlessMaterialStats;

import static slimeknights.tconstruct.library.materials.MaterialRegistry.AMMO;
import static slimeknights.tconstruct.library.materials.MaterialRegistry.ARMOR;
import static slimeknights.tconstruct.library.materials.MaterialRegistry.MELEE_HARVEST;
import static slimeknights.tconstruct.library.materials.MaterialRegistry.RANGED;

public class MaterialTraitsDataProvider extends AbstractMaterialTraitDataProvider {
  public MaterialTraitsDataProvider(PackOutput packOutput, AbstractMaterialDataProvider materials) {
    super(packOutput, materials);
  }

  @Override
  public String getName() {
    return "Tinker's Construct Material Traits";
  }

  @Override
  protected void addMaterialTraits() {
    // tier 1
    addDefaultTraits(MaterialIds.wood, ModifierIds.cultivated);
    addTraits(MaterialIds.wood, AMMO, ModifierIds.economical);
    addDefaultTraits(MaterialIds.rock, ModifierIds.stonebound);
    addDefaultTraits(MaterialIds.flint, ModifierIds.jagged);
    addTraits(MaterialIds.flint, AMMO, ModifierIds.tipped);
    addDefaultTraits(MaterialIds.bone, ModifierIds.pierce);
    addTraits(MaterialIds.bone, ARMOR, ModifierIds.piercingGuard);
    addTraits(MaterialIds.bone, AMMO, ModifierIds.spike);
    addDefaultTraits(MaterialIds.bamboo, ModifierIds.unburdened);
    addTraits(MaterialIds.bamboo, AMMO, ModifierIds.woodwind);
    addDefaultTraits(MaterialIds.cactus, ModifierIds.spiny);
    addTraits(MaterialIds.cactus, ARMOR, ModifierIds.thorns);
    addTraits(MaterialIds.wool, ARMOR, ModifierIds.knockbackResistance);
    addTraits(MaterialIds.wool, AMMO, ModifierIds.soft);
    noTraits(MaterialIds.feather);
    addTraits(MaterialIds.paper, AMMO, ModifierIds.weak);
    addTraits(MaterialIds.leaves, AMMO, ModifierIds.cheap);
    // tier 1 - end
    addDefaultTraits(MaterialIds.chorus, ModifierIds.enderference);
    addTraits(MaterialIds.chorus, ARMOR, ModifierIds.enderclearance);
    // tier 1 - binding
    addDefaultTraits(MaterialIds.string, ModifierIds.stringy);
    addDefaultTraits(MaterialIds.leather, ModifierIds.tanned);
    addDefaultTraits(MaterialIds.vine, ModifierIds.solarPowered);
    addTraits(MaterialIds.gold, ARMOR, TinkerModifiers.golden.id(), ModifierIds.magicProtection);
    addTraits(MaterialIds.gold, PlatingMaterialStats.SHIELD.getId(), ModifierIds.magicProtection);

    // tier 2
    addDefaultTraits(MaterialIds.iron, ModifierIds.magnetic);
    addTraits(MaterialIds.iron, ARMOR, ModifierIds.projectileProtection, ModifierIds.ironArmor);
    // don't count iron maille for the iron armor achievement
    addTraits(MaterialIds.iron, StatlessMaterialStats.MAILLE.getIdentifier(), ModifierIds.projectileProtection);
    addDefaultTraits(MaterialIds.copper, TinkerModifiers.dwarven);
    addTraits(MaterialIds.copper, ARMOR, ModifierIds.depthProtection);
    addDefaultTraits(MaterialIds.searedStone, ModifierIds.searing);
    addTraits(MaterialIds.searedStone, ARMOR, ModifierIds.fireProtection);
    addDefaultTraits(MaterialIds.slimewood, ModifierIds.overgrowth, TinkerModifiers.overslime.id());
    addTraits(MaterialIds.slimewood, AMMO, new ModifierEntry(ModifierIds.bounce, 2));
    addDefaultTraits(MaterialIds.slimeskin, ModifierIds.overgrowth, TinkerModifiers.overslime.id());
    addDefaultTraits(MaterialIds.skyslimeskin, ModifierIds.airborn, ModifierIds.overslimeFriend);
    addDefaultTraits(MaterialIds.venombone, ModifierIds.antitoxin);
    addTraits(MaterialIds.venombone, AMMO, ModifierIds.venom);
    addTraits(MaterialIds.venombone, ARMOR, ModifierIds.venom);
    addDefaultTraits(MaterialIds.aluminum, ModifierIds.featherweight);
    // tier 2 - nether
    addDefaultTraits(MaterialIds.necroticBone, ModifierIds.necrotic);
    addTraits(MaterialIds.necroticBone, ARMOR, ModifierIds.restore);
    addDefaultTraits(MaterialIds.scorchedStone, ModifierIds.scorching);
    addTraits(MaterialIds.scorchedStone, ARMOR, ModifierIds.scorchProtection);
    // tier 2 - end
    addDefaultTraits(MaterialIds.whitestone, ModifierIds.stoneshield);
    // tier 2 - binding
    addDefaultTraits(MaterialIds.skyslimeVine, ModifierIds.airborne, ModifierIds.overslimeFriend);
    addDefaultTraits(MaterialIds.cheese, ModifierIds.savory);
    addTraits(MaterialIds.skyslimeVine, ARMOR, ModifierIds.skyfall, ModifierIds.overslimeFriend);
    addDefaultTraits(MaterialIds.weepingVine, ModifierIds.flamestance);
    addDefaultTraits(MaterialIds.twistingVine, ModifierIds.entangled);
    addTraits(MaterialIds.twistingVine, ARMOR, ModifierIds.entwined);
    addDefaultTraits(MaterialIds.turtle, ModifierIds.turtleShell);
    addDefaultTraits(MaterialIds.phantom, ModifierIds.nightmareProtection);
    // tier 2 - ammo
    addTraits(MaterialIds.amethyst, AMMO, ModifierIds.crystalbound);
    addTraits(MaterialIds.prismarine, AMMO, ModifierIds.finsAmmo, ModifierIds.lureRod);
    addTraits(MaterialIds.earthslime, AMMO, ModifierIds.drawback);
    addTraits(MaterialIds.skyslime, AMMO, ModifierIds.punch);
    addDefaultTraits(MaterialIds.blaze, ModifierIds.fiery);
    addTraits(MaterialIds.enderPearl, AMMO, TinkerModifiers.enderporting);
    addTraits(MaterialIds.glass, AMMO, ModifierIds.amorphous, ModifierIds.smashingAmmo, ModifierIds.spillingRod);
    addTraits(MaterialIds.slimeball, AMMO, ModifierIds.erratic);
    addTraits(MaterialIds.gunpowder, AMMO, ModifierIds.explosive);
    addTraits(MaterialIds.redstone, AMMO, ModifierIds.supercharged);

    // tier 3
    addDefaultTraits(MaterialIds.slimesteel, ModifierIds.overcast, TinkerModifiers.overslime.id());
    addTraits(MaterialIds.amethystBronze, MELEE_HARVEST, ModifierIds.crumbling);
    addTraits(MaterialIds.amethystBronze, RANGED, ModifierIds.crystalbound);
    addTraits(MaterialIds.amethystBronze, ARMOR, ModifierIds.crystalstrike);
    addDefaultTraits(MaterialIds.nahuatl, TinkerModifiers.lacerating);
    addDefaultTraits(MaterialIds.roseGold, ModifierIds.enhanced);
    addDefaultTraits(MaterialIds.pigIron, ModifierIds.tasty);
    addDefaultTraits(MaterialIds.alumite, ModifierIds.kilnhard);
    addTraits(MaterialIds.obsidian, ARMOR, ModifierIds.blastProtection);
    // tier 3 - nether
    addDefaultTraits(MaterialIds.cobalt, ModifierIds.lightweight);
    addTraits(MaterialIds.cobalt, ARMOR, ModifierIds.meleeProtection);
    addTraits(MaterialIds.ardite, MELEE_HARVEST, ModifierIds.stonefed);
    addTraits(MaterialIds.ardite, RANGED, ModifierIds.punch);
    addTraits(MaterialIds.ardite, ARMOR, ModifierIds.fireProtection);
    addDefaultTraits(MaterialIds.steel, ModifierIds.ductile);
    // tier 3 - binding
    addDefaultTraits(MaterialIds.darkthread, ModifierIds.looting);
    addDefaultTraits(MaterialIds.ichorskin, ModifierIds.godspeed, ModifierIds.overslimeFriend);
    addDefaultTraits(MaterialIds.ice, ModifierIds.frostshield);
    addTraits(MaterialIds.ice, AMMO, ModifierIds.freezing);
    // tier 3 - ammo
    addTraits(MaterialIds.quartz, AMMO, ModifierIds.keen);
    addTraits(MaterialIds.ichor, AMMO, ModifierIds.rebound, ModifierIds.bounce);
    addTraits(MaterialIds.glowstone, AMMO, ModifierIds.spectral);
    addTraits(MaterialIds.magnetite, AMMO, ModifierIds.attractive);
    addTraits(MaterialIds.magma, AMMO, ModifierIds.fuse);

    // tier 4
    addDefaultTraits(MaterialIds.cinderslime, ModifierIds.overburn, TinkerModifiers.overslime.id());
    addDefaultTraits(MaterialIds.queensSlime, ModifierIds.overlord, TinkerModifiers.overslime.id());
    addDefaultTraits(MaterialIds.hepatizon, TinkerModifiers.momentum);
    addTraits(MaterialIds.hepatizon, ARMOR, ModifierIds.recurrentProtection);
    addDefaultTraits(MaterialIds.manyullyn, ModifierIds.ambush);
    addTraits(MaterialIds.manyullyn, ARMOR, ModifierIds.warded);
    addDefaultTraits(MaterialIds.blazingBone, TinkerModifiers.conducting);
    addTraits(MaterialIds.blazingBone, AMMO, ModifierIds.conductive);
    addTraits(MaterialIds.blazingBone, ARMOR, ModifierIds.conductive);
    addDefaultTraits(MaterialIds.blazewood, ModifierIds.spectral);
    addDefaultTraits(MaterialIds.ancient, ModifierIds.vintage, ModifierIds.worldbound);
    // tier 4 - binding
    addDefaultTraits(MaterialIds.jeweledHide, ModifierIds.fortune);
    addTraits(MaterialIds.jeweledHide, ARMOR, ModifierIds.revitalizing);
    addTraits(MaterialIds.ancientHide, MELEE_HARVEST, ModifierIds.fortune);
    addDefaultTraits(MaterialIds.ancientHide, ModifierIds.fortified);
    addTraits(MaterialIds.dragonScale, ARMOR, ModifierIds.dragonborn);
    addTraits(MaterialIds.dragonScale, AMMO, ModifierIds.dragonshot);
    addTraits(MaterialIds.shulker, ARMOR, ModifierIds.shulking);
    addTraits(MaterialIds.shulker, AMMO, ModifierIds.reclaim);
    // tier 4 - ammo
    addTraits(MaterialIds.enderslime, AMMO, ModifierIds.enderclearance);

    // tier 4 (end)
    addDefaultTraits(MaterialIds.knightmetal, ModifierIds.valiant);
    addTraits(MaterialIds.knightmetal, ARMOR, ModifierIds.stalwart);
    addDefaultTraits(MaterialIds.knightslime, ModifierIds.overwield, TinkerModifiers.overslime.id());
    addTraits(MaterialIds.knightslime, ARMOR, ModifierIds.overshield, TinkerModifiers.overslime.id());
    addTraits(MaterialIds.knightly, AMMO, ModifierIds.valiant);
    addDefaultTraits(MaterialIds.enderslimeskin, ModifierIds.enderclearance, ModifierIds.overslimeFriend);
    addDefaultTraits(MaterialIds.enderslimeVine, TinkerModifiers.enderporting.id(), ModifierIds.overslimeFriend);
    addTraits(MaterialIds.enderslimeVine, ARMOR, ModifierIds.enderdodging, ModifierIds.overslimeFriend);
    addTraits(MaterialIds.endRod, AMMO, ModifierIds.hover);

    // tier 2 - mod compat
    addDefaultTraits(MaterialIds.osmium, ModifierIds.dense);
    addDefaultTraits(MaterialIds.lead, ModifierIds.heavy);
    addTraits(MaterialIds.silver, MELEE_HARVEST, ModifierIds.smite);
    addTraits(MaterialIds.silver, RANGED, ModifierIds.holy);
    addTraits(MaterialIds.silver, ARMOR, ModifierIds.consecrated);
    addDefaultTraits(MaterialIds.treatedWood, ModifierIds.preserved);
    addDefaultTraits(MaterialIds.ironwood, ModifierIds.deciduous);
    // tier 3 - mod compat
    addDefaultTraits(MaterialIds.bronze, ModifierIds.maintained);
    addDefaultTraits(MaterialIds.constantan, ModifierIds.temperate);
    addDefaultTraits(MaterialIds.invar, ModifierIds.solid);
    addDefaultTraits(MaterialIds.pewter, ModifierIds.raging);
    addTraits(MaterialIds.pewter, ARMOR, ModifierIds.vitalProtection);
    addDefaultTraits(MaterialIds.necronium, ModifierIds.decay);
    addTraits(MaterialIds.necronium, AMMO, new ModifierEntry(ModifierIds.decay, 2));
    addDefaultTraits(MaterialIds.electrum, ModifierIds.shock);
    addDefaultTraits(MaterialIds.platedSlimewood, TinkerModifiers.overworked, TinkerModifiers.overslime);
    addDefaultTraits(MaterialIds.steeleaf, ModifierIds.experienced);
    addTraits(MaterialIds.steeleaf, AMMO, ModifierIds.looting);
    // tier 4 - mod compat
    addDefaultTraits(MaterialIds.fiery, ModifierIds.autosmelt);
    addTraits(MaterialIds.fiery, ARMOR, ModifierIds.temperedProtection);
    addDefaultTraits(MaterialIds.nicrosil, TinkerModifiers.insatiable);
    addTraits(MaterialIds.nicrosil, ARMOR, ModifierIds.kinetic);

    // slimesuit slime
    addTraits(MaterialIds.earthslime, SlimeStats.ID, ModifierIds.overgrowth, TinkerModifiers.overslime.id());
    addTraits(MaterialIds.skyslime, SlimeStats.ID, ModifierIds.skyfall, TinkerModifiers.overslime.id(), ModifierIds.overslimeFriend);
    addTraits(MaterialIds.ichor, SlimeStats.ID, ModifierIds.godspeed, TinkerModifiers.overslime.id(), ModifierIds.overslimeFriend);
    addTraits(MaterialIds.enderslime, SlimeStats.ID, ModifierIds.enderdodging, TinkerModifiers.overslime.id(), ModifierIds.overslimeFriend);
    addTraits(MaterialIds.magma, SlimeStats.ID, ModifierIds.fireProtection, TinkerModifiers.overslime.id(), ModifierIds.overslimeFriend);
    addTraits(MaterialIds.blood, SlimeStats.ID, ModifierIds.reverted, TinkerModifiers.overslime.id(), ModifierIds.overslimeFriend);
    // pseudoslime
    addTraits(MaterialIds.clay, SlimeStats.ID, ModifierIds.forming);
    addTraits(MaterialIds.honey, SlimeStats.ID, ModifierIds.scrumptious);
    addTraits(MaterialIds.venom, SlimeStats.ID, ModifierIds.magicProtection);
    addTraits(MaterialIds.enderPearl, SlimeStats.ID, ModifierIds.enderclearance);

    // slimeskull
    MaterialStatsId skull = RepairStats.SKULL.getId();
    material(MaterialIds.gunpowder).addTraits(skull, TinkerModifiers.selfDestructive.id(), ModifierIds.creeperDisguise);
    // end
    material(MaterialIds.enderPearl).addTraits(skull, ModifierIds.warping, ModifierIds.endermanDisguise);
    material(MaterialIds.dragonScale).addTraits(skull, ModifierIds.dragonheart);
    // skeleton
    material(MaterialIds.bone).addTraits(skull, TinkerModifiers.strongBones.id(), ModifierIds.skeletonDisguise);
    material(MaterialIds.ice).addTraits(skull, ModifierIds.slowBones, ModifierIds.strayDisguise);
    material(MaterialIds.necroticBone).addTraits(skull, ModifierIds.witheredBones, ModifierIds.witherSkeletonDisguise);
    // spider
    material(MaterialIds.string).addTraits(skull, ModifierIds.boonOfSssss, ModifierIds.spiderDisguise);
    material(MaterialIds.darkthread).addTraits(skull, ModifierIds.balmOfSssss, ModifierIds.caveSpiderDisguise);
    // zombie
    material(MaterialIds.leather).addTraits(skull, ModifierIds.consecratedSkull, ModifierIds.zombieDisguise);
    material(MaterialIds.iron).addTraits(skull, ModifierIds.rebuff, ModifierIds.huskDisguise);
    material(MaterialIds.copper).addTraits(skull, ModifierIds.respirationSkull, ModifierIds.drownedDisguise);
    // nether
    material(MaterialIds.blaze).addTraits(skull, ModifierIds.fireborn, ModifierIds.blazeDisguise);
    material(MaterialIds.gold).addTraits(skull, ModifierIds.chrysophilite, ModifierIds.piglinDisguise);
    material(MaterialIds.roseGold).addTraits(skull, ModifierIds.goldGuard, ModifierIds.piglinBruteDisguise);
    material(MaterialIds.pigIron).addTraits(skull, ModifierIds.vitalProtectionSkull, ModifierIds.zombifiedPiglinDisguise);
    // crafted
    material(MaterialIds.knightmetal).addTraits(skull, ModifierIds.spitting);

    // slimecage
    MaterialStatsId cage = RepairStats.RIBCAGE.getId();
    addTraits(MaterialIds.blaze, cage, ModifierIds.scorching);
    addTraits(MaterialIds.blazingBone, cage, ModifierIds.conductive);
    addDefaultTraits(MaterialIds.jadeite, TinkerModifiers.insatiable);
    addTraits(MaterialIds.endRod, cage, ModifierIds.floaty);
    addTraits(MaterialIds.horn, cage, ModifierIds.ramAttack);

    // slimeshell
    MaterialStatsId shell = RepairStats.SHELL.getId();
    // shells
    addTraits(MaterialIds.turtle, shell, ModifierIds.turtlesGrace);
    addTraits(MaterialIds.nautilus, shell, ModifierIds.shellGut);
    addTraits(MaterialIds.phantom, shell, ModifierIds.dreambound);
    addTraits(MaterialIds.prismarine, shell, ModifierIds.thornsShell);
    addTraits(MaterialIds.shulker, shell, ModifierIds.shulkerBox);
    addTraits(MaterialIds.dragonScale, shell, ModifierIds.dragonfall);
    // shards
    addTraits(MaterialIds.magnetite, shell, ModifierIds.magnetic);
    addTraits(MaterialIds.kobold, shell, ModifierIds.cobalamin);
    addTraits(MaterialIds.knightly, shell, ModifierIds.loyal);

    // slimeboots
    MaterialStatsId laces = RepairStats.LACES.getId();
    addTraits(MaterialIds.string, laces, ModifierIds.stepUp);
    addTraits(MaterialIds.leather, laces, ModifierIds.rugged);
    // vine uses default
    addTraits(MaterialIds.skyslimeVine, laces, ModifierIds.leaping);
    addTraits(MaterialIds.darkthread, laces, ModifierIds.looter);
    // twisting vine uses standard armor
    addTraits(MaterialIds.weepingVine, laces, ModifierIds.soulspeed);
    addTraits(MaterialIds.jeweledHide, laces, ModifierIds.fortunate);
    // enderslime vine uses standard armor
  }
}
