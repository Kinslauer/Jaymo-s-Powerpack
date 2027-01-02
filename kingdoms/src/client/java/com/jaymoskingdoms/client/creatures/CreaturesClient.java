package com.jaymoskingdoms.client.creatures;

import com.jaymoskingdoms.creatures.Basilisk;
import com.jaymoskingdoms.creatures.CloakFlier;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Piercer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** The renderers of patch 9's creatures. (The blood bat's is with the vampire bat's, {@code NightfallClient}.) */
public final class CreaturesClient {
	private CreaturesClient() {
	}

	public static void register() {
		// a pit's lid dressed as grass is tinted as grass is (the other looks have no tinted faces)
		net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(java.util.List.of(net.minecraft.client.color.block.BlockTintSources.grassBlock()), Creatures.TRAP_COVER);
		TrollRenderer.register();
		creature(Creatures.TROLL_LIMB, "troll_limb", 0.3F, -1, -1, false);
		creature(Creatures.RUST_BEAST, "rust_beast", 0.9F, -1, -1, false);
		creature(Creatures.BASILISK, "basilisk", 1.0F, -1, -1, false);
		creature(Creatures.CLEAR_CUBE, "clear_cube", 1.1F, -1, -1, false);
		creature(Creatures.PIERCER, "piercer", 0.3F, Piercer.GROUND, -1, false);
		creature(Creatures.CLOAK_FLIER, "cloak_flier", 0.0F, -1, CloakFlier.HUNTING, false);
		EntityRenderers.register(Creatures.HARPY, HarpyRenderer::new);
		creature(Creatures.DIGGER, "digger", 0.3F, -1, -1, false);
		// drawn as the ghosts are, in a dark see-through skin, some with a wispy tail
		EntityRenderers.register(Creatures.SHADOW, ShadowRenderer::new);
		creature(Creatures.SHAPESHIFTER, "shapeshifter", 0.5F, -1, -1, false);
		creature(Creatures.BOG_LIGHT, "bog_light", 0.0F, -1, -1, true);
		// the blossom lands' animals
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.KOI, "koi", 0.15F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.SNOW_MONKEY, "snow_monkey", 0.35F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.CRANE, "crane", 0.35F, -1, com.jaymoskingdoms.blossomland.Crane.DANCING, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.SHRINE_DEER, "shrine_deer", 0.4F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.RACCOON_DOG, "raccoon_dog", 0.3F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.SEROW, "serow", 0.5F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.SONGBIRD, "songbird", 0.15F, -1, com.jaymoskingdoms.blossomland.Songbird.FLYING, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.HORNET, "hornet", 0.1F, -1, 0, false);
		creature(com.jaymoskingdoms.blossomland.BlossomAnimals.SALAMANDER, "giant_salamander", 0.5F, -1, -1, false);
		// the wild goose: it flaps in flight, its neck out ahead
		creature(com.jaymoskingdoms.geese.Geese.WILD_GOOSE, "wild_goose", 0.3F, -1, com.jaymoskingdoms.geese.WildGoose.FLYING, false);
		// and their night things
		creature(com.jaymoskingdoms.blossomland.NightThings.RIVER_CHILD, "river_child", 0.3F, -1, -1, false);
		creature(com.jaymoskingdoms.blossomland.NightThings.SNOW_WIDOW, "snow_widow", 0.4F, -1, -1, false);
		// drawn as the dead it is made of (the bone giant when it has none)
		CreatureModel.Spec unburied = CreatureModel.load("unburied");
		EntityRenderers.register(com.jaymoskingdoms.blossomland.NightThings.UNBURIED, context -> new UnburiedRenderer(context, unburied));
		EntityRenderers.register(com.jaymoskingdoms.blossomland.NightThings.PYRE_KEEPER, PyreKeeperRenderer::new);
		PyreParticles.register();
		creature(com.jaymoskingdoms.blossomland.NightThings.BLACK_SWELL, "black_swell", 0.0F, -1, -1, false);
		// the peak harpy, on Mythos & Mortals' own model
		net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
			com.jaymoskingdoms.client.mythos.creature.PeakHarpyRenderer.LAYER, com.jaymoskingdoms.client.mythos.geo.PeakHarpyGeometry::createBodyLayer);
		EntityRenderers.register(com.jaymoskingdoms.creatures.PeakHarpies.PEAK_HARPY, com.jaymoskingdoms.client.mythos.creature.PeakHarpyRenderer::new);
		// the bronze owl, on Mythos & Mortals' own model
		net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
			com.jaymoskingdoms.client.mythos.creature.BronzeOwlRenderer.LAYER, com.jaymoskingdoms.client.mythos.geo.BronzeOwlGeometry::createBodyLayer);
		EntityRenderers.register(com.jaymoskingdoms.creatures.BronzeOwls.BRONZE_OWL, com.jaymoskingdoms.client.mythos.creature.BronzeOwlRenderer::new);
		// (Cold Sweat picks) the chameleon, on Cold Sweat's own model
		com.jaymoskingdoms.client.chameleon.ChameleonClient.register();
		// the pegasus, on Mythos & Mortals' own model
		net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
			com.jaymoskingdoms.client.mythos.creature.PegasusRenderer.LAYER, com.jaymoskingdoms.client.mythos.geo.PegasusGeometry::createBodyLayer);
		EntityRenderers.register(com.jaymoskingdoms.equestrian.Pegasi.PEGASUS, com.jaymoskingdoms.client.mythos.creature.PegasusRenderer::new);
		// the hall minotaur, on Mythos & Mortals' own model
		net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
			com.jaymoskingdoms.client.mythos.creature.HallMinotaurRenderer.LAYER, com.jaymoskingdoms.client.mythos.geo.HallMinotaurGeometry::createBodyLayer);
		EntityRenderers.register(com.jaymoskingdoms.beasts.Beasts.HALL_MINOTAUR, com.jaymoskingdoms.client.mythos.creature.HallMinotaurRenderer::new);
		// the gritshell, its spat mud and the old turtle, on the Gritshell mod's own models
		com.jaymoskingdoms.client.gritshell.GritshellClient.register();
		// Primal's deer, antlers and dreamcatcher, on that mod's own models
		com.jaymoskingdoms.client.primal.PrimalClient.register();
	}

	private static <T extends Mob> void creature(EntityType<T> type, String name, float shadow, int lieAt, int flapsFrom, boolean glows) {
		CreatureModel.Spec spec = CreatureModel.load(name);
		EntityRenderers.register(type, context -> new CreatureRenderer<T>(context, name, spec, shadow, lieAt, flapsFrom, glows));
	}
}
