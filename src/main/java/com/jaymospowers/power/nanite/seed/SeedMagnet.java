package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/**
 * The Nanite Magnet: use it on a block (or water) with Seed Nanites in it and it pulls them back out. They stream into
 * your hand and fall apart, and a little of what they were made of comes back: one Seed Nanite is an eighth of a
 * craft (half an iron nugget, half a redstone dust and an eighth of a copper ingot), so a pull gives back an iron nugget
 * or a redstone dust, once in a while both, and the copper core hardly ever survives (a sliver of it as a copper nugget
 * now and then, the whole ingot very rarely). Very, very rarely nothing at all. Never more than went in, the way the
 * game's own salvage works (smelting gear down to a nugget, breaking glowstone for some of its dust). The odds are a
 * loot table (loot_table/gameplay/nanite_magnet), so a data pack can change them.
 *
 * Only the one who put them in (or anyone in creative) can pull them out. Each pull wears the magnet a little; iron
 * ingots mend it at an anvil.
 */
public final class SeedMagnet {
	private SeedMagnet() {
	}

	public static final ResourceKey<LootTable> PULLED = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "gameplay/nanite_magnet"));

	/** The magnet used on a block. */
	public static InteractionResult pullBlock(final ServerPlayer player, final BlockPos pos, final Direction face, final InteractionHand hand) {
		final ServerLevel level = player.level();
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed seed = seeds.get(pos.asLong());
		if (!level.mayInteract(player, pos)) {
			return InteractionResult.FAIL;
		}
		if (seed == null || seed.water() || seed.open().isPresent()) {
			player.sendOverlayMessage(Txt.t("seed_magnet.no_nanites_in_that", "No nanites in that"));
			return InteractionResult.FAIL;
		}
		if (!mayPull(player, seed)) {
			player.sendOverlayMessage(Txt.t("seed_magnet.those_are_someone_elses_nanites", "Those are someone else's nanites"));
			return InteractionResult.FAIL;
		}
		seeds.remove(level, pos.asLong());
		pulled(player, pos, face, hand);
		NaniteBody.event("[nanotech] {} pulled the seed nanites out of {} at {}", player.getName().getString(),
			level.getBlockState(pos).getBlock().getName().getString(), pos.toShortString());
		return InteractionResult.SUCCESS;
	}

	/** The magnet used on water: the nanites come out of the whole pond (it took just the one Seed Nanite). */
	public static InteractionResult pullWater(final ServerPlayer player, final BlockPos pos, final InteractionHand hand) {
		final ServerLevel level = player.level();
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed seed = seeds.get(pos.asLong());
		if (!level.mayInteract(player, pos)) {
			return InteractionResult.FAIL;
		}
		if (seed == null || !seed.water()) {
			player.sendOverlayMessage(Txt.t("seed_magnet.no_nanites_in_this_water", "No nanites in this water"));
			return InteractionResult.FAIL;
		}
		if (!mayPull(player, seed)) {
			player.sendOverlayMessage(Txt.t("seed_magnet.those_are_someone_elses_nanites", "Those are someone else's nanites"));
			return InteractionResult.FAIL;
		}
		// the whole body of their seeded water this is part of
		final List<BlockPos> body = new ArrayList<>();
		final Set<Long> seen = new HashSet<>();
		final ArrayDeque<BlockPos> next = new ArrayDeque<>();
		next.add(pos);
		seen.add(pos.asLong());
		while (!next.isEmpty() && body.size() < SeedRules.MOST_WATER * 4) {
			final BlockPos at = next.poll();
			body.add(at);
			for (Direction dir : Direction.values()) {
				final BlockPos to = at.relative(dir);
				final SeedData.Seed there = seeds.get(to.asLong());
				if (there != null && there.water() && there.owner().equals(seed.owner()) && seen.add(to.asLong())) {
					next.add(to);
				}
			}
		}
		for (BlockPos at : body) {
			seeds.remove(level, at.asLong());
		}
		pulled(player, pos, Direction.UP, hand);
		NaniteBody.event("[nanotech] {} pulled the seed nanites out of {} blocks of water at {}", player.getName().getString(), body.size(),
			pos.toShortString());
		return InteractionResult.SUCCESS;
	}

	private static boolean mayPull(final ServerPlayer player, final SeedData.Seed seed) {
		return seed.owner().equals(player.getUUID()) || player.isCreative();
	}

	/** Out they come: into the hand, what's left of them dropping out where they were, and the magnet wears a little. */
	private static void pulled(final ServerPlayer player, final BlockPos pos, final Direction face, final InteractionHand hand) {
		final ServerLevel level = player.level();
		SeedServer.effect(level, pos, SeedPayloads.Effect.PULLED, player.getId());
		level.playSound(null, pos, NanoSounds.GATHER, SoundSource.PLAYERS, 0.55F, 1.35F + player.getRandom().nextFloat() * 0.15F);
		level.playSound(null, pos, net.minecraft.sounds.SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.5F, 1.6F);
		final LootTable table = level.getServer().reloadableRegistries().getLootTable(PULLED);
		for (ItemStack drop : table.getRandomItems(new LootParams.Builder(level).create(LootContextParamSets.EMPTY))) {
			Block.popResourceFromFace(level, pos, face, drop);
		}
		if (!player.isCreative()) {
			player.getItemInHand(hand).hurtAndBreak(1, player, hand);
		}
	}
}
