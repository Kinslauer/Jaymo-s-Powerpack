package com.jaymoskitchen.cooking.hands;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.ModItems;
import com.jaymoskitchen.cooking.Dish;
import com.jaymoskitchen.cooking.Kitchen;
import com.jaymoskitchen.cooking.Quality;
import com.jaymoskitchen.wok.WokBlock;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Steaming in the bamboo steamer (Wok & Bowl): each basket steams one thing ({@link Table#baskets}), all under one lid.
 * Lift the lid with an empty hand when they're done: too soon and they're undercooked, in the middle of the window
 * Perfect, too late and they've gone soggy (Burnt). The wok's fire sets the pace, as in the wok.
 */
final class SteamRun extends Run {
	/** Ticks to steam through on an ordinary fire (progress 1). */
	static final int STEAM_TICKS = 400;
	/** Progress marks (see {@link com.jaymoskitchen.wok.WokTuning}). */
	static final float READY = com.jaymoskitchen.wok.WokTuning.STEAM_READY, GOLDEN_FROM = com.jaymoskitchen.wok.WokTuning.STEAM_GOLDEN_FROM,
		GOLDEN_TO = com.jaymoskitchen.wok.WokTuning.STEAM_GOLDEN_TO, SOGGY = com.jaymoskitchen.wok.WokTuning.STEAM_SOGGY,
		LIMIT = com.jaymoskitchen.wok.WokTuning.STEAM_LIMIT;
	/** Ticks after the lid goes on before it can come off (so the click that started it doesn't lift it). */
	static final int LID_GRACE = 20;

	private final List<Dish> dishes;
	private final float heat;
	private float progress;
	private int ticks;

	SteamRun(Table table, Pick pick, int now) {
		super(table, pick, now);
		this.dishes = table.baskets.isEmpty() ? (dish == null ? List.of() : List.of(dish)) : List.copyOf(table.baskets);
		table.baskets = List.of();
		this.heat = WokBlock.hotter(table.level, table.pos.below());
		table.playBlock(BlockSfx.place(SoundEvents.BAMBOO_WOOD), 0.8F, 1.0F);
	}

	@Override
	boolean use(ServerPlayer player, ItemStack held, boolean sneaking, int now) {
		if (!held.isEmpty()) {
			return false;
		}
		if (ticks >= LID_GRACE) {
			lift();
		}
		return true;
	}

	private void lift() {
		table.level.sendParticles(ParticleTypes.CLOUD, table.pos.getX() + 0.5, table.pos.getY() + 1.0, table.pos.getZ() + 0.5, 16, 0.2, 0.2, 0.2, 0.04);
		table.playBlock(BlockSfx.breakOf(SoundEvents.BAMBOO_WOOD), 0.8F, 1.3F);
		Quality quality = progress < READY ? Quality.UNDERCOOKED : progress > SOGGY ? Quality.BURNT
			: progress >= GOLDEN_FROM && progress <= GOLDEN_TO ? Quality.PERFECT : Quality.GOOD;
		serve(quality);
	}

	private void serve(Quality quality) {
		endWith(quality.ordinal(), () -> {
			ServerPlayer cook = table.recipient(this);
			for (Dish basket : dishes) {
				if (cook != null) {
					Kitchen.award(cook, basket, table.pos, quality);
				} else {
					ItemStack stack = new ItemStack(ModItems.dish(basket), basket.batch());
					quality.apply(stack, basket);
					Block.popResource(table.level, table.pos.above(), stack);
				}
			}
		});
	}

	@Override
	void tick(int now) {
		ticks++;
		progress += heat / STEAM_TICKS;
		if (now % 6 == 0) {
			table.level.sendParticles(ParticleTypes.CLOUD, table.pos.getX() + 0.5, table.pos.getY() + 0.9, table.pos.getZ() + 0.5, 1, 0.15, 0.02, 0.15,
				0.01);
		}
		if (now % 30 == 0) {
			table.playBlock(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 0.3F, 1.2F);
		}
		if (progress >= LIMIT) {
			serve(Quality.BURNT);
		}
	}

	/** Left to steam: it goes soggy. */
	@Override
	void leave() {
		serve(progress < READY ? Quality.UNDERCOOKED : Quality.BURNT);
	}

	/** ints: baskets; floats: progress per tick, progress. */
	@Override
	void fill(List<Integer> ints, List<Float> floats) {
		ints.add(dishes.size());
		floats.add(heat / STEAM_TICKS);
		floats.add(progress);
	}
}
