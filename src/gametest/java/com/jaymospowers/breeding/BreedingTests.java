package com.jaymospowers.breeding;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fishing.Tackle;
import com.jaymospowers.young.Younglings;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
