package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-03): captives need more to do than "wait around till night, doing literally nothing". With nothing in hand
 * and down on one knee ({@link KneelFirst}), a player in a camp's chains can:
 * <ul>
 * <li><b>Work at their bonds</b>: right click the stake they're tied to. A rope's knot is worried at with the fingers
 * ({@link Shackles#KNOT} a time), a chain's stake rocked in the ground ({@link Shackles#STAKE}), into the same wear a rock or
 * a blade puts on them ({@link Shackles#advance}): slow, but it needs nothing. Worked loose, the stake comes up out of the
 * ground. A captor watching may see it ({@link #SEEN_CHANCE}), and that's acting up ({@link CaptiveConduct#actUp}).</li>
 * <li><b>Scrape at the ground</b> for something to work with: right click dirt, grass, sand or gravel within reach. Now and
 * then it turns up a rock (to beat a chain) or flint (sharp enough for a rope): gravel most often ({@link #GRAVEL_FIND}),
 * sand less, earth least. A captor who sees it barks at them, and that scrape finds nothing; it isn't acting up.</li>
 * <li><b>Hide something in the ground</b> (Andy, 2026-12-03): with it in the off hand, right click dirt, sand or gravel
 * within reach ({@link #bury}). A camp's search never finds it ({@link CampNights}); a scrape there digs it back up.</li>
 * </ul>
 * Fellow captives tell you of both ({@link PrisonTalk}), and the camp being off at a round ({@link CaptorRounds}) is the time
 * for them.
 */
final class CaptiveHands {
	/** Ticks between two goes at the bonds, and between two scrapes. */
	static final int WORRY_TICKS = 12, SCRAPE_TICKS = 16;
	/** The chance a watching captor catches a bare hand at the bonds. */
	static final float SEEN_CHANCE = 0.15F;
	/** The chance a scrape turns something up: in gravel, sand, earth. */
	static final float GRAVEL_FIND = 0.12F, SAND_FIND = 0.06F, EARTH_FIND = 0.04F;
	/** Of finds in gravel, the share that are flint (the rest a rock). */
	static final float GRAVEL_FLINT = 0.6F;
	/** How far (blocks) a scrape reaches from the hand. */
	static final double REACH = 2.5;
	/** Lines a captor barks at one scraping. */
	static final int BARK_LINES = 3;

	/** What captives have buried in the ground (block position → the things), kept on the Overworld. */
	static final AttachmentType<Map<String, List<ItemStack>>> BURIED = AttachmentRegistry.create(JaymosKingdoms.id("captive_buried"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC.listOf())));

	/** Player → the game time of their last go. */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private CaptiveHands() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server) || hand != InteractionHand.MAIN_HAND
				|| !sp.getMainHandItem().isEmpty() || !StoryHard.shackled(sp) || !KneelFirst.kneeling(sp)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			if (FeignSick.curl(server, sp, pos)) {
				// ((Andy, 2026-12-03) looking straight down, both hands empty: curled up sick, FeignSick)
				return InteractionResult.SUCCESS;
			}
			Shackles.Tether tether = sp.getAttached(Shackles.TETHER);
			if (tether != null && tether.stake().equals(pos)) {
				worry(server, sp, tether);
				return InteractionResult.SUCCESS;
			}
			BlockState ground = level.getBlockState(pos);
			if (diggable(ground) && net.minecraft.world.phys.Vec3.atCenterOf(pos).distanceToSqr(sp.getEyePosition()) <= REACH * REACH + 4.0) {
				if (!sp.getOffhandItem().isEmpty()) {
					bury(server, sp, pos, ground);
				} else {
					scrape(server, sp, pos, ground);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		// (the turned earth dug out some other way: what was hidden there comes up with it)
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (level instanceof ServerLevel server && !buried(server, pos).isEmpty()) {
				for (ItemStack stack : buried(server, pos)) {
					Block.popResource(server, pos, stack.copy());
				}
				unbury(server, pos);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	/** Not too soon after the last go. */
	private static boolean ready(ServerPlayer player, int gap) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < gap && now >= last) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		return true;
	}

	/** Fingers at the knot, or the stake rocked in the ground. */
	private static void worry(ServerLevel level, ServerPlayer player, Shackles.Tether tether) {
		if (!ready(player, WORRY_TICKS)) {
			return;
		}
		RandomSource random = player.getRandom();
		BlockPos stake = tether.stake();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (tether.rope()) {
			level.playSound(null, player.getX(), player.getEyeY() - 0.3, player.getZ(), SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.5F, 0.8F + random.nextFloat() * 0.2F);
		} else {
			level.playSound(null, stake, SoundEvents.GRAVEL_HIT, SoundSource.PLAYERS, 0.6F, 0.7F + random.nextFloat() * 0.2F);
			level.playSound(null, stake, SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.5F, 0.8F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(stake.below())), stake.getX() + 0.5, stake.getY() + 0.05,
				stake.getZ() + 0.5, 3, 0.2, 0.02, 0.2, 0.05);
		}
		if (CaptiveConduct.behaving(player) && CaptiveConduct.caughtAtIt(player) && random.nextFloat() < SEEN_CHANCE) {
			CaptiveConduct.actUp(player, "worry");
		}
		if (!tether.rope()) {
			// (the stake rocked in the ground: a small noise, that may wake a sleeper near: CampNights)
			CampNights.noise(level, Vec3.atCenterOf(stake), false);
		}
		if (Shackles.advance(player, tether, tether.rope() ? Shackles.KNOT : Shackles.STAKE, tether.rope() ? "worrying" : "rocking",
			tether.rope() ? "untied" : "stake") && !tether.rope()) {
			// (the stake comes up out of the ground, the chain still hanging from it)
			BlockState there = level.getBlockState(stake);
			if (there.is(BlockTags.WALLS) || there.is(BlockTags.FENCES)) {
				level.destroyBlock(stake, false);
			}
		}
	}

	/** Earth, grass, sand or gravel: something a hand can scrape at. */
	private static boolean diggable(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL);
	}

	/** A scrape at {@code pos}: dirt flies, and now and then something turns up. */
	private static void scrape(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState ground) {
		if (!ready(player, SCRAPE_TICKS)) {
			return;
		}
		RandomSource random = player.getRandom();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		boolean gravel = ground.is(Blocks.GRAVEL), sand = ground.is(BlockTags.SAND);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 5, 0.25, 0.05, 0.25, 0.05);
		level.playSound(null, pos, gravel ? SoundEvents.GRAVEL_HIT : sand ? SoundEvents.SAND_HIT : SoundEvents.ROOTED_DIRT_HIT, SoundSource.PLAYERS, 0.6F,
			0.9F + random.nextFloat() * 0.2F);
		if (seen(level, player, random)) {
			// seen: barked at, and this scrape finds nothing (it isn't acting up)
			return;
		}
		List<ItemStack> hidden = buried(level, pos);
		if (!hidden.isEmpty()) {
			// what was buried here, dug back up
			unbury(level, pos);
			for (ItemStack stack : hidden) {
				if (!player.getInventory().add(stack.copy())) {
					player.spawnAtLocation(level, stack.copy());
				}
			}
			level.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 0.7F, 1.1F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.dug_up").withStyle(ChatFormatting.GRAY));
			return;
		}
		float chance = gravel ? GRAVEL_FIND : sand ? SAND_FIND : EARTH_FIND;
		if (random.nextFloat() >= chance) {
			return;
		}
		ItemStack found = new ItemStack(gravel && random.nextFloat() < GRAVEL_FLINT || sand ? Items.FLINT : rock());
		level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.7F, 1.3F);
		if (!player.getInventory().add(found)) {
			player.spawnAtLocation(level, found);
		}
	}

	/** A loose rock (Jaymo's Powers' ground rock), or flint without Powers. */
	private static Item rock() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "stone_rock")).orElse(Items.FLINT);
	}

	/**
	 * Whether {@code player}, at the ground, is seen (by a captor, who barks at them, or by the camp's watch beast, which
	 * barks: {@link CaptiveConduct#caughtAtIt}).
	 */
	private static boolean seen(ServerLevel level, ServerPlayer player, RandomSource random) {
		if (!CaptiveConduct.behaving(player) || !CaptiveConduct.caughtAtIt(player)) {
			return false;
		}
		Mob barker = CaptiveConduct.watcher(player);
		if (barker != null && random.nextFloat() < 0.5F) {
			Speech.say(level, barker, Dialects.trShared(barker, "speech.jaymoskingdoms.rounds.bark." + random.nextInt(BARK_LINES)), Speech.RED, 16.0);
		}
		return true;
	}

	// ---- hiding things in the ground ---------------------------------------------------------------------------------

	/**
	 * (Andy, 2026-12-03) {@code player}, kneeling with nothing in the main hand, pushes what's in their off hand into the
	 * ground at {@code pos}: the earth there is turned ({@link Blocks#COARSE_DIRT} on soil), and a camp's search never finds it
	 * ({@link CampNights#patDown}). A scrape there digs it back up. Not where a captor (or the beast) sees them.
	 */
	private static void bury(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState ground) {
		if (!ready(player, SCRAPE_TICKS)) {
			return;
		}
		RandomSource random = player.getRandom();
		player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 5, 0.25, 0.05, 0.25, 0.05);
		level.playSound(null, pos, ground.is(Blocks.GRAVEL) ? SoundEvents.GRAVEL_HIT : ground.is(BlockTags.SAND) ? SoundEvents.SAND_HIT : SoundEvents.ROOTED_DIRT_HIT,
			SoundSource.PLAYERS, 0.6F, 0.9F + random.nextFloat() * 0.2F);
		if (seen(level, player, random)) {
			return;
		}
		ItemStack stack = player.getOffhandItem().copy();
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		Map<String, List<ItemStack>> all = new HashMap<>(level.getAttachedOrElse(BURIED, Map.of()));
		List<ItemStack> here = new ArrayList<>(all.getOrDefault(Long.toString(pos.asLong()), List.of()));
		here.add(stack);
		all.put(Long.toString(pos.asLong()), List.copyOf(here));
		level.setAttached(BURIED, Map.copyOf(all));
		if (ground.is(BlockTags.DIRT) && !ground.is(Blocks.COARSE_DIRT)) {
			level.setBlock(pos, Blocks.COARSE_DIRT.defaultBlockState(), 3);
		}
		level.playSound(null, pos, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.PLAYERS, 0.7F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.nights.buried", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
	}

	/** What's buried at {@code pos} (empty if nothing). */
	static List<ItemStack> buried(ServerLevel level, BlockPos pos) {
		ServerLevel overworld = Factions.level(level.getServer());
		if (level != overworld) {
			return List.of();
		}
		return overworld.getAttachedOrElse(BURIED, Map.of()).getOrDefault(Long.toString(pos.asLong()), List.of());
	}

	/** Nothing is buried at {@code pos} any more. */
	private static void unbury(ServerLevel level, BlockPos pos) {
		Map<String, List<ItemStack>> all = new HashMap<>(level.getAttachedOrElse(BURIED, Map.of()));
		if (all.remove(Long.toString(pos.asLong())) != null) {
			level.setAttached(BURIED, Map.copyOf(all));
		}
	}
}
