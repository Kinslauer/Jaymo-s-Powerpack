package com.jaymospowers.breeding;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fishing.FishSpecies;
import com.jaymospowers.fishing.Species;
import com.jaymospowers.fishing.Tackle;
import com.jaymospowers.fishing.WildFish;
import com.jaymospowers.young.Younglings;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class BreedingTests {
	@GameTest
	public void bucketRemainder(GameTestHelper helper) {
		var player = helper.makeMockServerPlayerInLevel();
		var hand = InteractionHand.OFF_HAND;
		player.setGameMode(GameType.SURVIVAL);
		player.setItemInHand(hand, new ItemStack(Items.COD_BUCKET));
		Breeding.consume(player, hand);
		helper.assertTrue(player.getItemInHand(hand).is(Items.WATER_BUCKET), "Return water in the feeding hand");
		player.setGameMode(GameType.CREATIVE);
		player.setItemInHand(hand, new ItemStack(Items.COD_BUCKET));
		Breeding.consume(player, hand);
		helper.assertTrue(player.getItemInHand(hand).is(Items.COD_BUCKET), "Creative keeps the fish bucket");
		helper.succeed();
	}

	@GameTest
	public void loadedRules(GameTestHelper helper) {
		for (var fish : List.of(helper.spawn(EntityTypes.COD, 1, 1, 1), helper.spawn(EntityTypes.SALMON, 1, 1, 2),
			helper.spawn(EntityTypes.PUFFERFISH, 2, 1, 1), helper.spawn(EntityTypes.TROPICAL_FISH, 2, 1, 2))) {
			var rule = BreedingRules.find(fish, new ItemStack(Tackle.EARTHWORM));
			helper.assertTrue(rule != null && rule.inWater() && rule.cooldownTicks() == 6000 && rule.loveTicks() == 600,
				"Expected a water rule with default timers and tagged worm bait for " + fish.getType());
			helper.assertTrue(BreedingRules.find(fish, new ItemStack(Items.STONE)) == null, "Stone cannot feed fish");
		}
		helper.succeed();
	}

	@GameTest
	public void colourAndPattern(GameTestHelper helper) {
		var a = helper.spawn(EntityTypes.TROPICAL_FISH, 1, 1, 1);
		var b = helper.spawn(EntityTypes.TROPICAL_FISH, 1, 1, 2);
		var child = helper.spawn(EntityTypes.TROPICAL_FISH, 2, 1, 1);
		a.setComponent(DataComponents.TROPICAL_FISH_BASE_COLOR, DyeColor.BLUE);
		b.setComponent(DataComponents.TROPICAL_FISH_BASE_COLOR, DyeColor.RED);
		b.setComponent(DataComponents.TROPICAL_FISH_PATTERN_COLOR, DyeColor.BLACK);
		b.setComponent(DataComponents.TROPICAL_FISH_PATTERN, TropicalFish.Pattern.FLOPPER);
		var id = JaymosPowers.id("tropical_fish");
		TropicalInheritance.inherit(helper.getLevel(), a, b, child,
			new TraitHandler.Spec(id, "second", 0, List.of(), Map.of()));
		helper.assertTrue(child.getBaseColor() == DyeColor.RED && child.getPatternColor() == DyeColor.BLACK
			&& child.getPattern() == TropicalFish.Pattern.FLOPPER, "Second parent passes on all three traits");
		TropicalInheritance.inherit(helper.getLevel(), a, b, child,
			new TraitHandler.Spec(id, "second", 1, List.of("lime"), Map.of("red+blue", "purple")));
		helper.assertTrue(child.getBaseColor() == DyeColor.PURPLE && child.getPatternColor() == DyeColor.LIME
			&& child.getPattern() != TropicalFish.Pattern.FLOPPER, "Forced mutations use hybrid, palette and a new pattern");
		helper.succeed();
	}

	private static WildFish shark(GameTestHelper helper, Species sp, double x, double z) {
		var shark = (WildFish) FishSpecies.type(sp).create(helper.getLevel(), EntitySpawnReason.EVENT);
		var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, z));
		shark.snapTo(at.x, at.y, at.z, 0, 0);
		shark.setWeight(sp.usualKg());
		shark.setNoAi(true);
		helper.getLevel().addFreshEntity(shark);
		return shark;
	}

	/** Two of a kind fed fish buckets bear a pup of that kind; one of another kind, nearer, is no mate. */
	@GameTest
	public void sharksBearAPup(GameTestHelper helper) {
		var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		var hand = InteractionHand.MAIN_HAND;
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) for (int y = 1; y < 4; y++) {
			helper.setBlock(x, y, z, x == 0 || z == 0 || x == 7 || z == 7 ? Blocks.GLASS : Blocks.WATER);
		}
		var a = shark(helper, Species.PORBEAGLE, 3, 3);
		var other = shark(helper, Species.OCEANIC_WHITETIP, 3.5, 3.5);
		var b = shark(helper, Species.PORBEAGLE, 3, 5);
		helper.runAfterDelay(2, () -> {
			var level = helper.getLevel();
			for (var s : List.of(a, other, b)) {
				player.setItemInHand(hand, new ItemStack(Items.COD_BUCKET));
				helper.assertTrue(Breeding.feed(level, player, hand, s) == InteractionResult.SUCCESS, "Feed " + s.getType());
				helper.assertTrue(player.getItemInHand(hand).is(Items.WATER_BUCKET), "The water comes back");
			}
			helper.runAfterDelay(11, () -> {
				var pups = level.getEntitiesOfClass(WildFish.class, a.getBoundingBox().inflate(5), WildFish::isPup);
				helper.assertTrue(pups.size() == 1 && pups.getFirst().species() == Species.PORBEAGLE, "One porbeagle pup, not " + pups);
				var pup = pups.getFirst();
				helper.assertTrue(pup.weight() == WildFish.pupWeight(Species.PORBEAGLE), "It starts at a pup's weight");
				player.setItemInHand(hand, new ItemStack(Items.COD_BUCKET));
				helper.assertTrue(Breeding.feed(level, player, hand, pup) == InteractionResult.FAIL, "A pup is too young");
				helper.assertTrue(Breeding.feed(level, player, hand, a) == InteractionResult.FAIL, "A parent must rest");
				helper.succeed();
			});
		});
	}

	@GameTest
	public void pairOnce(GameTestHelper helper) {
		var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		var hand = InteractionHand.MAIN_HAND;
		player.setItemInHand(hand, new ItemStack(Items.KELP, 4));
		helper.setBlock(1, 1, 1, Blocks.WATER);
		helper.setBlock(2, 1, 1, Blocks.WATER);
		var a = helper.spawn(EntityTypes.COD, 1, 1, 1);
		var b = helper.spawn(EntityTypes.COD, 2, 1, 1);
		a.setNoAi(true);
		b.setNoAi(true);
		helper.runAfterDelay(2, () -> {
			var level = helper.getLevel();
			helper.assertTrue(Breeding.feed(level, player, hand, a) == InteractionResult.SUCCESS, "Feed first cod");
			helper.assertTrue(Breeding.feed(level, player, hand, a) == InteractionResult.FAIL, "Already fed");
			helper.assertTrue(Breeding.feed(level, player, hand, b) == InteractionResult.SUCCESS, "Feed second cod");
			helper.runAfterDelay(11, () -> {
				var cod = helper.getEntities(EntityTypes.COD);
				helper.assertTrue(cod.size() == 3 && cod.stream().filter(Younglings::young).count() == 1, "One fry");
				helper.assertTrue(Breeding.feed(level, player, hand, a) == InteractionResult.FAIL
					&& Breeding.feed(level, player, hand, b) == InteractionResult.FAIL, "Both parents must rest");
				helper.assertTrue(player.getItemInHand(hand).getCount() == 2, "Only successful feeds consume food");
				helper.succeed();
			});
		});
	}
}
