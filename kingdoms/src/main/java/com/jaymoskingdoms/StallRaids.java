package com.jaymoskingdoms;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A town's market stalls as the snow monkeys rob them ({@link com.jaymoskingdoms.blossomland.SnowMonkey}): which wares are a
 * stall's ({@link #wares}), what a monkey gets off one ({@link #take}), and the one of the folk who sees it, cries out and
 * gives chase ({@link #cry}, {@link #chase}).
 */
public final class StallRaids {
	static final Set<String> STALLS = Set.of("stall", "market", Blossom.NOODLE_STALL);
	static final double SEEN = 16.0, SPEECH_RANGE = 16.0;
	static final float CHASE = 0.75F;
	static final int LINES = 4;

	private StallRaids() {
	}

	/** {@code state} at {@code pos} is a market stall's basket, barrel, chest, melon or pumpkin. */
	public static boolean wares(ServerLevel level, BlockPos pos, BlockState state) {
		// (the block first: almost none gets as far as the town's buildings)
		return (state.is(Blocks.BARREL) || state.is(Blocks.CHEST) || state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN) || !state.isAir() && Displays.isBasket(state))
			&& town(level, pos) != null;
	}

	/** The town whose stall stands at {@code pos}, or null. */
	private static @Nullable Faction town(ServerLevel level, BlockPos pos) {
		Faction f = Factions.at(level.getServer(), level, pos);
		if (f == null) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && STALLS.contains(b.entry()) && pos.getX() >= b.min().getX() && pos.getX() <= b.max().getX() && pos.getZ() >= b.min().getZ()
				&& pos.getZ() <= b.max().getZ() && pos.getY() >= b.min().getY() && pos.getY() <= b.max().getY()) {
				return f;
			}
		}
		return null;
	}

	/**
	 * One piece of {@code food} from the stall's wares at {@code pos}: out of the basket or barrel itself, else out of the
	 * town's stores (what's for sale comes from there), else a slice of whatever's lying about.
	 */
	public static ItemStack take(ServerLevel level, BlockPos pos, Predicate<ItemStack> food) {
		BlockEntity be = level.getBlockEntity(pos);
		Container shelf = be instanceof Container c ? c : Displays.container(be);
		if (shelf != null) {
			for (int slot = 0; slot < shelf.getContainerSize(); slot++) {
				if (food.test(shelf.getItem(slot))) {
					ItemStack taken = shelf.removeItem(slot, 1);
					shelf.setChanged();
					return taken;
				}
			}
		}
		Faction f = town(level, pos);
		ItemStack stored = f == null ? ItemStack.EMPTY : Storage.take(level, f, food, 1);
		return stored.isEmpty() ? new ItemStack(Items.MELON_SLICE) : stored;
	}

	/** The nearest of the folk who can see {@code thief} at it cries out; they're the one to give chase. Null if nobody does. */
	public static @Nullable Villager cry(ServerLevel level, LivingEntity thief) {
		Villager best = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, thief.getBoundingBox().inflate(SEEN, 6.0, SEEN), v -> v.isAlive() && !v.isBaby())) {
			if ((best == null || v.distanceToSqr(thief) < best.distanceToSqr(thief)) && Routines.idle(v) && v.hasLineOfSight(thief)) {
				best = v;
			}
		}
		if (best != null) {
			best.getLookControl().setLookAt(thief);
			Speech.say(level, best, Component.translatable("talk.jaymoskingdoms.monkey_thief." + best.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH_RANGE);
			level.playSound(null, best.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.2F);
		}
		return best;
	}

	/** {@code v} keeps after {@code thief}, unless something else has come up. */
	public static boolean chase(Villager v, LivingEntity thief) {
		if (!v.isAlive() || !Routines.idle(v)) {
			return false;
		}
		TaleScenes.walkTo(v, thief.position(), CHASE);
		return true;
	}
}
