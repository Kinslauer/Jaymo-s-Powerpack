/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/entity/data/edible/*.java), GNU General Public License v3: see
 * kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: the edibles live in one file; the biome search runs on the background executor and reports back on the server
 * thread (in place of a new thread and Cold Sweat's task scheduler); hot and cold lands go by a biome's own temperature
 * (1.5 hot, 0.2 cold) instead of Cold Sweat's world temperature, and humid lands are the jungles, swamps and
 * mushroom fields (vanilla's wettest) since a biome's downfall isn't public here; no registry event for other mods' edibles.
 */
package com.jaymoskingdoms.chameleon;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.jspecify.annotations.Nullable;

/** What a chameleon will eat from your hand, and what eating it does. */
public final class ChameleonEdibles {
	public enum Result {
		SUCCESS, FAIL, PASS
	}

	/** One kind of thing a chameleon eats. */
	public abstract static class Edible {
		abstract int cooldown(RandomSource random);

		abstract Result onEaten(ItemStack item, Chameleon entity, @Nullable Entity thrower);

		abstract boolean shouldEat(ItemStack item, Chameleon entity, @Nullable Entity thrower);

		abstract TagKey<Item> items();

		String name() {
			return this.items().location().toString();
		}
	}

	/** Spider eyes and fish: it comes to trust you (3 in 10), then heals or wants a mate. */
	static final class Taming extends Edible {
		@Override
		int cooldown(RandomSource random) {
			return 0;
		}

		@Override
		Result onEaten(ItemStack item, Chameleon entity, @Nullable Entity thrower) {
			Player player = thrower != null ? entity.level().getPlayerByUUID(thrower.getUUID()) : null;
			if (player == null || entity.level().isClientSide()) {
				return Result.FAIL;
			}
			if (!entity.isPlayerTrusted(player)) {
				if (player.isCreative() || entity.getRandom().nextDouble() < 0.3) {
					entity.setPersistenceRequired();
					entity.addTrustedPlayer(thrower.getUUID());
					entity.particles(ParticleTypes.HEART, 6);
					return Result.SUCCESS;
				}
				entity.particles(ParticleTypes.SMOKE, 6);
				return Result.FAIL;
			}
			if (entity.getHealth() < entity.getMaxHealth()) {
				entity.heal(6);
				entity.particles(ParticleTypes.HEART, 1);
			} else if (entity.canFallInLove()) {
				entity.setInLove(player);
				entity.particles(ParticleTypes.HEART, 6);
				return Result.SUCCESS;
			}
			return Result.FAIL;
		}

		@Override
		boolean shouldEat(ItemStack item, Chameleon entity, @Nullable Entity thrower) {
			return !entity.isPlayerTrusted(thrower) || entity.canFallInLove() || entity.getHealth() < entity.getMaxHealth();
		}

		@Override
		TagKey<Item> items() {
			return Chameleons.TAMING;
		}
	}

	/** Fed by someone it trusts, it hunts for the nearest land of a kind and points its tail there. */
	static final class BiomeSearching extends Edible {
		private final TagKey<Item> items;
		private final Predicate<Holder<Biome>> wanted;

		BiomeSearching(TagKey<Item> items, Predicate<Holder<Biome>> wanted) {
			this.items = items;
			this.wanted = wanted;
		}

		@Override
		int cooldown(RandomSource random) {
			return random.nextInt(400) + 1200;
		}

		@Override
		Result onEaten(ItemStack item, Chameleon entity, @Nullable Entity thrower) {
			if (!(entity.level() instanceof ServerLevel level)) {
				return Result.SUCCESS;
			}
			entity.setSearching(true);
			MinecraftServer server = level.getServer();
			BlockPos from = entity.blockPosition();
			int delay = entity.getRandom().nextInt(20) + 40;
			CompletableFuture.supplyAsync(() -> level.findClosestBiome3d(this.wanted, from, 2000, 32, 64), Util.backgroundExecutor())
				.whenComplete((found, error) -> server.execute(() -> Chameleons.later(server, delay, () -> this.found(entity, found))));
			return Result.SUCCESS;
		}

		private void found(Chameleon entity, @Nullable Pair<BlockPos, Holder<Biome>> found) {
			if (entity.isRemoved()) {
				return;
			}
			if (found != null) {
				entity.setTrackingPos(found.getFirst());
				entity.playSound(Chameleons.FIND, 1.2F, entity.getVoicePitch());
				entity.particles(ParticleTypes.HAPPY_VILLAGER, 6);
			} else {
				entity.particles(ParticleTypes.SMOKE, 6);
			}
			entity.setSearching(false);
		}

		@Override
		boolean shouldEat(ItemStack item, Chameleon entity, @Nullable Entity thrower) {
			return thrower != null && entity.isPlayerTrusted(thrower.getUUID());
		}

		@Override
		TagKey<Item> items() {
			return this.items;
		}
	}

	static final List<Edible> EDIBLES = List.of(
		new Taming(),
		new BiomeSearching(Chameleons.FIND_HOT, biome -> biome.value().getBaseTemperature() >= 1.5F),
		new BiomeSearching(Chameleons.FIND_COLD, biome -> biome.value().getBaseTemperature() <= 0.2F),
		new BiomeSearching(Chameleons.FIND_HUMID, biome -> biome.is(BiomeTags.IS_JUNGLE) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)
			|| biome.is(Biomes.MUSHROOM_FIELDS)));

	private ChameleonEdibles() {
	}

	static @Nullable Edible of(ItemStack stack) {
		for (Edible edible : EDIBLES) {
			if (stack.is(edible.items())) {
				return edible;
			}
		}
		return null;
	}
}
