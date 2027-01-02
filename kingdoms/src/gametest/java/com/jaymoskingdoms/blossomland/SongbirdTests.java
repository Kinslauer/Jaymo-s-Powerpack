package com.jaymoskingdoms.blossomland;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;

/** The blossom lands' songbirds ({@link Songbird}). */
public final class SongbirdTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A glass box seven across with a floor, so the bird stays in the test. */
	private static void box(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 1; y < 8; y++) {
					final boolean edge = x == 0 || x == 7 || z == 0 || z == 7 || y == 7;
					helper.setBlock(new BlockPos(x, y, z), y == 1 ? Blocks.GRASS_BLOCK : edge ? Blocks.GLASS : Blocks.AIR);
				}
			}
		}
	}

	@GameTest
	public void everyKindHasItsSheetItsNameAndItsSong(final GameTestHelper helper) throws Exception {
		final String root = "/assets/jaymoskingdoms/";
		final JsonObject sounds, names;
		try (InputStreamReader s = new InputStreamReader(SongbirdTests.class.getResourceAsStream(root + "sounds.json"), StandardCharsets.UTF_8);
			InputStreamReader n = new InputStreamReader(SongbirdTests.class.getResourceAsStream(root + "lang/en_us.json"), StandardCharsets.UTF_8)) {
			sounds = JsonParser.parseReader(s).getAsJsonObject();
			names = JsonParser.parseReader(n).getAsJsonObject();
		}
		final Songbird bird = helper.spawn(BlossomAnimals.SONGBIRD, new BlockPos(1, 2, 1));
		bird.setNoAi(true);
		for (int i = 0; i < Songbird.KINDS.size(); i++) {
			bird.setKind(i);
			final String kind = Songbird.KINDS.get(i);
			check(helper, bird.coat().equals(kind), "a %s wears its own sheet", kind);
			check(helper, SongbirdTests.class.getResource(root + "textures/entity/creatures/songbird_" + kind + ".png") != null, "%s's sheet is there", kind);
			check(helper, names.has("entity.jaymoskingdoms.songbird." + kind), "%s has a name", kind);
			check(helper, sounds.has("songbird." + kind), "%s has a song", kind);
			for (final var take : sounds.getAsJsonObject("songbird." + kind).getAsJsonArray("sounds")) {
				final String file = take.getAsJsonObject().get("name").getAsString().substring("jaymoskingdoms:".length());
				check(helper, SongbirdTests.class.getResource(root + "sounds/" + file + ".ogg") != null, "%s is there", file);
			}
		}
		bird.discard();
		final var grove = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.CHERRY_GROVE).value();
		check(helper, grove.getAttributes().applyModifier(net.minecraft.world.attribute.EnvironmentAttributes.NATURAL_MOB_SPAWNS, net.minecraft.world.level.biome.MobSpawnSettings.EMPTY)
			.getMobsInCategory(net.minecraft.world.entity.MobCategory.CREATURE).unwrap().stream()
			.anyMatch(w -> w.value().type() == BlossomAnimals.SONGBIRD), "they live among the cherry");
		helper.succeed();
	}

	@GameTest(maxTicks = 600, environment = "jaymoskingdoms-test:mohknee_animals_day")
	public void itSitsUnderTheLeavesAndKeepsClearOfStrangers(final GameTestHelper helper) {
		box(helper);
		final ServerLevel level = helper.getLevel();
		for (int x = 4; x <= 6; x++) {
			for (int z = 4; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 3, z), Blocks.CHERRY_LEAVES);
				helper.setBlock(new BlockPos(x, 5, z), Blocks.CHERRY_LEAVES);
			}
		}
		final Songbird bird = helper.spawn(BlossomAnimals.SONGBIRD, new BlockPos(2, 2, 2));
		final BlockPos perch = helper.absolutePos(new BlockPos(5, 4, 5));
		check(helper, Songbird.perch(level, perch) && Songbird.hidden(level, perch), "between the leaves is a hidden perch");
		check(helper, !Songbird.perch(level, helper.absolutePos(new BlockPos(2, 2, 2))), "the grass isn't one");
		helper.succeedWhen(() -> {
			final BlockPos at = bird.blockPosition();
			check(helper, bird.sitting() && Songbird.hidden(level, at), "sitting up under the leaves, not at %s", at.subtract(helper.absolutePos(BlockPos.ZERO)));
			check(helper, bird.look() != Songbird.FLYING, "its wings folded");
			bird.discard();
		});
	}

	@GameTest(maxTicks = 900, environment = "jaymoskingdoms-test:mohknee_animals_day")
	public void scatteredSeedTamesItAndItTendsTheCrop(final GameTestHelper helper) {
		box(helper);
		final ServerLevel level = helper.getLevel();
		helper.setBlock(new BlockPos(5, 1, 5), Blocks.FARMLAND);
		helper.setBlock(new BlockPos(5, 2, 5), Blocks.BEETROOTS);
		final Songbird bird = helper.spawn(BlossomAnimals.SONGBIRD, new BlockPos(2, 2, 2));
		final BlockPos lies = helper.absolutePos(new BlockPos(3, 2, 3));
		final ItemEntity seed = new ItemEntity(level, lies.getX() + 0.5, lies.getY(), lies.getZ() + 0.5, new ItemStack(Items.WHEAT_SEEDS, 2), 0.0, 0.0, 0.0);
		seed.setNeverPickUp();
		level.addFreshEntity(seed);
		helper.startSequence().thenWaitUntil(() -> check(helper, bird.fed(), "it eats the seed"))
			.thenExecute(() -> check(helper, seed.getItem().getCount() == 1, "one seed, not %s", seed.getItem().getCount()))
			.thenWaitUntil(() -> check(helper, helper.getBlockState(new BlockPos(5, 2, 5)).getValue(net.minecraft.world.level.block.BeetrootBlock.AGE) > 0, "the crop comes on"))
			.thenExecute(() -> {
				seed.discard();
				bird.discard();
			}).thenSucceed();
	}

	@GameTest(maxTicks = 700, environment = "jaymoskingdoms-test:mohknee_animals_day")
	public void itStripsARipeBushAndASeededHandIsNoThreat(final GameTestHelper helper) {
		box(helper);
		helper.setBlock(new BlockPos(5, 2, 5), Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3));
		final Songbird bird = helper.spawn(BlossomAnimals.SONGBIRD, new BlockPos(2, 2, 2));
		final FakePlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "seed_giver"));
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT_SEEDS, 3));
		helper.startSequence().thenWaitUntil(() -> check(helper, helper.getBlockState(new BlockPos(5, 2, 5)).getValue(SweetBerryBushBlock.AGE) == 1, "the bush is stripped"))
			.thenExecute(() -> {
				check(helper, !bird.fed(), "berries of its own don't tame it");
				bird.mobInteract(player, net.minecraft.world.InteractionHand.MAIN_HAND);
				check(helper, bird.fed() && player.getMainHandItem().getCount() == 2, "a seed from the hand does");
				bird.discard();
			}).thenSucceed();
	}
}
