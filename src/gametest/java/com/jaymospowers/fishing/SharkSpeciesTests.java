package com.jaymospowers.fishing;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/** GameTests for Steps 6 & 7: Porbeagle, Oceanic Whitetip, Tiger Shark species, biting attributes, and bucketed growing pups. */
public final class SharkSpeciesTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void tank(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y <= 5; y++) {
					boolean wall = x == 0 || z == 0 || x == 7 || z == 7 || y == 0 || y == 5;
					helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : Blocks.WATER);
				}
			}
		}
	}

	private static WildFish spawn(GameTestHelper helper, Species sp, BlockPos at) {
		WildFish fish = (WildFish) FishSpecies.type(sp).create(helper.getLevel(), EntitySpawnReason.EVENT);
		BlockPos pos = helper.absolutePos(at);
		fish.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
		fish.setWeight(sp.usualKg());
		fish.setPersistenceRequired();
		helper.getLevel().addFreshEntity(fish);
		return fish;
	}

	/** A big shark that's struck turns and really bites. */
	@GameTest(maxTicks = 400)
	public void aStruckSharkBitesBack(final GameTestHelper helper) {
		tank(helper);
		WildFish shark = spawn(helper, Species.PORBEAGLE, new BlockPos(2, 2, 2));
		Cow foe = helper.spawn(EntityTypes.COW, new BlockPos(5, 2, 5));
		foe.setNoAi(true);
		foe.setNoGravity(true);
		helper.runAfterDelay(10, () -> {
			shark.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 1.0F);
			helper.succeedWhen(() -> check(helper, foe.getLastDamageSource() != null && foe.getLastDamageSource().getEntity() == shark,
				"the shark should have bitten whoever struck it"));
		});
	}

	/** Struck, a small fish or a pup takes no one on: it flees. */
	@GameTest
	public void smallFishAndPupsTakeNoOneOn(final GameTestHelper helper) {
		tank(helper);
		WildFish bream = spawn(helper, Species.BREAM, new BlockPos(2, 2, 2));
		WildFish pup = spawn(helper, Species.PORBEAGLE, new BlockPos(2, 2, 5));
		pup.makePup(helper.getLevel());
		Cow foe = helper.spawn(EntityTypes.COW, new BlockPos(5, 2, 5));
		foe.setNoAi(true);
		foe.setNoGravity(true);
		helper.runAfterDelay(5, () -> {
			bream.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 0.1F);
			pup.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 0.1F);
		});
		helper.runAfterDelay(20, () -> {
			check(helper, bream.getLastHurtByMob() == foe && pup.getLastHurtByMob() == foe, "both were struck");
			check(helper, bream.getTarget() == null, "a bream shouldn't take on whoever struck it");
			check(helper, pup.getTarget() == null, "nor a pup");
			helper.succeed();
		});
	}

	@GameTest
	public void newSharkSpeciesByOceanTemperature(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
		Holder<Biome> deepFrozen = biomes.getOrThrow(Biomes.DEEP_FROZEN_OCEAN);
		Holder<Biome> deepCold = biomes.getOrThrow(Biomes.DEEP_COLD_OCEAN);
		Holder<Biome> deepTemperate = biomes.getOrThrow(Biomes.DEEP_OCEAN);
		Holder<Biome> deepLukewarm = biomes.getOrThrow(Biomes.DEEP_LUKEWARM_OCEAN);

		check(helper, Species.PORBEAGLE.livesIn(deepFrozen), "porbeagle lives in deep frozen ocean");
		check(helper, Species.PORBEAGLE.livesIn(deepCold), "porbeagle lives in deep cold ocean");
		check(helper, !Species.PORBEAGLE.livesIn(deepLukewarm), "porbeagle does not live in lukewarm ocean");

		check(helper, Species.OCEANIC_WHITETIP.livesIn(deepCold), "oceanic whitetip lives in deep cold ocean");
		check(helper, Species.OCEANIC_WHITETIP.livesIn(deepTemperate), "oceanic whitetip lives in deep temperate ocean");
		check(helper, !Species.OCEANIC_WHITETIP.livesIn(deepFrozen), "oceanic whitetip does not live in frozen ocean");
		check(helper, !Species.OCEANIC_WHITETIP.livesIn(deepLukewarm), "oceanic whitetip does not live in lukewarm ocean");

		check(helper, Species.TIGER_SHARK.livesIn(deepTemperate), "tiger shark lives in deep temperate ocean");
		check(helper, Species.TIGER_SHARK.livesIn(deepLukewarm), "tiger shark lives in deep lukewarm ocean");
		check(helper, !Species.TIGER_SHARK.livesIn(deepCold), "tiger shark does not live in cold ocean");

		for (Species sp : new Species[] {Species.PORBEAGLE, Species.OCEANIC_WHITETIP, Species.TIGER_SHARK}) {
			check(helper, sp.sharkish() && sp.big() && sp.ours(), sp.id + " is our big shark");
			EntityType<?> type = FishSpecies.type(sp);
			check(helper, type != null, sp.id + " entity type registered");
			WildFish shark = (WildFish) type.create(level, EntitySpawnReason.EVENT);
			check(helper, shark != null, sp.id + " spawns");
			check(helper, shark.getAttribute(Attributes.ATTACK_DAMAGE) != null
				&& shark.getAttributeValue(Attributes.ATTACK_DAMAGE) >= 6.0, sp.id + " can bite");
		}
		helper.succeed();
	}

	@GameTest
	public void sharkPupBucketPreservesWeightAndGrows(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		EntityType<?> type = FishSpecies.type(Species.PORBEAGLE);
		check(helper, type != null, "porbeagle type registered");
		WildFish pup = (WildFish) type.create(level, EntitySpawnReason.BREEDING);
		check(helper, pup != null, "pup created");
		pup.makePup(level);
		float startKg = pup.weight();
		check(helper, pup.isPup(), "newly made pup is a pup");
		check(helper, startKg == WildFish.pupWeight(Species.PORBEAGLE), "pup starts at pup weight");

		ItemStack bucket = SharkPupBucketItem.of(pup);
		FishCatch.Info info = bucket.get(FishCatch.CATCH);
		check(helper, info != null && "porbeagle".equals(info.species()) && Math.abs(info.kg() - startKg) < 0.01F,
			"bucket keeps species and exact weight");

		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
		WildFish released = SharkPupBucketItem.release(level, bucket, pos);
		check(helper, released != null, "pup released from bucket");
		check(helper, released.species() == Species.PORBEAGLE, "released pup keeps species");
		check(helper, released.isPup(), "released pup is still a pup");
		check(helper, Math.abs(released.weight() - startKg) < 0.01F, "released pup keeps exact weight");

		released.growDays(5);
		check(helper, released.weight() > startKg, "pup grows heavier over days");

		released.growDays(30);
		check(helper, released.weight() >= WildFish.adultThreshold(Species.PORBEAGLE), "pup reaches adult weight");
		check(helper, !released.isPup(), "grown pup is no longer a pup");

		released.discard();
		helper.succeed();
	}
}
