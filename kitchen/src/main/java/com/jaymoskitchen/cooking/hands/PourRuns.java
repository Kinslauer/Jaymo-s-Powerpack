package com.jaymoskitchen.cooking.hands;

import com.jaymoskitchen.brewing.Brew;
import com.jaymoskitchen.brewing.Brewing;
import com.jaymoskitchen.cooking.Prep;
import com.jaymoskitchen.cooking.Quality;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The new stations that are poured by hand like dough (hold use, let go inside the band: see {@link DoughRun}, whose bands and
 * feel they share): the brewing keg (first pour the water, then the mash), the tea kettle (first the water, then the steep),
 * and the sushi mat (first the rice, then the vinegar, then it is rolled by right-click and left-click in turn, then cut).
 * The keg's and the kettle's drinks stay in them ({@link Table#tap}) until poured, a bottle at a time.
 */
final class PourRuns {
	/** Drinks a batch of the keg or the kettle gives: a batch when it is perfect, one fewer when it is only good. */
	static final int BATCH = com.jaymoskitchen.brewing.CaskEntity.DRINKS_PER_BATCH;

	private PourRuns() {
	}

	private static int drinks(Prep.Result result) {
		return result == Prep.Result.PERFECT ? BATCH : result == Prep.Result.GOOD ? BATCH - 1 : 0;
	}

	/** The water bottles that didn't end up holding a drink come back empty. */
	private static void empties(DoughRun run, int count) {
		if (count > 0) {
			run.table.handOver(run, new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE, count));
		}
	}

	/** The brewing keg: the fermented drinks the cask makes, but worked by hand in a sitting. */
	static final class Keg extends DoughRun {
		Keg(Table table, Pick pick, int now) {
			super(table, pick, now);
		}

		@Override
		boolean kneads() {
			return false;
		}

		@Override
		void conclude(Prep.Result result) {
			Brew brew = Brew.values()[Math.floorMod(pick.extra(), Brew.values().length)];
			endWith(result.ordinal(), () -> {
				// the drinks stay in the keg, poured from its tap a bottle at a time; the water's bottles come back to pour into
				if (drinks(result) > 0) {
					table.fillTap(new ItemStack(Brewing.drink(brew), drinks(result)));
				}
				empties(this, Recipes.KEG_WATER);
				cue(result);
			});
		}

		@Override
		void leave() {
			endWith(Prep.Result.RUINED.ordinal(), () -> empties(this, Recipes.KEG_WATER));
		}
	}

	/** The tea kettle, over a fire. */
	static final class Tea extends DoughRun {
		Tea(Table table, Pick pick, int now) {
			super(table, pick, now);
		}

		@Override
		boolean kneads() {
			return false;
		}

		@Override
		void conclude(Prep.Result result) {
			endWith(result.ordinal(), () -> {
				// the tea stays in the kettle, poured by tipping it into a bottle at a time
				if (drinks(result) > 0) {
					table.fillTap(new ItemStack(HandsBlocks.TEA, drinks(result)));
				}
				empties(this, Recipes.TEA_WATER);
				cue(result);
			});
		}

		@Override
		void leave() {
			endWith(Prep.Result.RUINED.ordinal(), () -> empties(this, Recipes.TEA_WATER));
		}
	}

	/**
	 * The sushi mat: the rolls the board's chopping also makes, done by hand; judged by the same pours and the roll, then cut.
	 * Once rolled it slides under the knife as a sandwich does ({@link SandwichRun}, the same speed and mark), and a swing of
	 * the knife is the cut: a clean one keeps the roll as good as it was made, a poor one takes it down a step, and a miss
	 * (or walking off before cutting) takes it down two.
	 */
	static final class Sushi extends DoughRun {
		/** The step the readout shows while it is cut (after the pours, 0 and 1, and the roll, 2). */
		static final int CUTTING = 3;
		private static final float CUT_START = -0.2F;
		private static final float MARK = com.jaymoskitchen.cooking.Minigames.MARK_GAP / 2;
		private static final int DONE_TICKS = 12;

		/** How it came out of the roll: PERFECT or GOOD once it is being cut, null before. */
		private Prep.Result rolled;
		private float slide = CUT_START;
		/** The cut: 2 clean, 1 poor, 0 a miss; -1 while it is still to make. */
		private int cut = -1;
		private int doneTicks;

		Sushi(Table table, Pick pick, int now) {
			super(table, pick, now);
		}

		@Override
		void conclude(Prep.Result result) {
			if (result == Prep.Result.RUINED) {
				endWith(result.ordinal(), () -> cue(result));
			} else if (rolled == null) {
				rolled = result;
				table.playBlock(com.jaymoskitchen.BlockSfx.place(net.minecraft.sounds.SoundEvents.WOOL), 0.6F, 1.2F);
				table.sync(table.level.getServer().getTickCount(), true);
			}
		}

		@Override
		void tick(int now) {
			if (rolled == null) {
				super.tick(now);
				return;
			}
			if (cut >= 0) {
				if (++doneTicks > DONE_TICKS) {
					serve();
				}
				return;
			}
			slide += com.jaymoskitchen.cooking.Minigames.CHOP_SPEED;
			if (slide > MARK + com.jaymoskitchen.cooking.Minigames.CHOP_GOOD) {
				cut(0);
			}
		}

		@Override
		boolean use(ServerPlayer player, ItemStack held, boolean sneaking, int now) {
			return rolled == null ? super.use(player, held, sneaking, now) : CookTools.Tool.KNIFE.holds(held) || held.isEmpty();
		}

		@Override
		boolean attack(ServerPlayer player, ItemStack held, int now) {
			if (rolled == null) {
				return super.attack(player, held, now);
			}
			if (!CookTools.Tool.KNIFE.holds(held)) {
				return held.isEmpty();
			}
			if (cut < 0) {
				float off = Math.abs(slide - MARK);
				cut(off <= com.jaymoskitchen.cooking.Minigames.CHOP_PERFECT ? 2 : off <= com.jaymoskitchen.cooking.Minigames.CHOP_GOOD ? 1 : 0);
			}
			return true;
		}

		private void cut(int result) {
			cut = result;
			table.playBlock(result == 0 ? com.jaymoskitchen.BlockSfx.hit(net.minecraft.sounds.SoundEvents.WOOD) : net.minecraft.sounds.SoundEvents.AXE_STRIP.value(), 0.7F,
				result == 2 ? 1.5F : result == 1 ? 1.2F : 0.8F);
			table.sync(table.level.getServer().getTickCount(), true);
		}

		/** Clean keeps it, poor takes it down a step, a miss two (perfect, good, then ruined). */
		private void serve() {
			int step = (rolled == Prep.Result.PERFECT ? 2 : 1) - (cut == 2 ? 0 : cut == 1 ? 1 : 2);
			if (step >= 2) {
				end(Quality.PERFECT);
			} else if (step == 1) {
				end(Quality.GOOD);
			} else {
				endWith(Prep.Result.RUINED.ordinal(), () -> cue(Prep.Result.RUINED));
			}
		}

		@Override
		void leave() {
			if (rolled == null) {
				super.leave();
				return;
			}
			if (cut < 0) {
				cut = 0;
			}
			serve();
		}

		/** While it is cut: the step ({@link #CUTTING}), then as the sandwich's (cuts made, the cut); floats as the sandwich's. */
		@Override
		void fill(List<Integer> ints, List<Float> floats) {
			if (rolled == null) {
				super.fill(ints, floats);
				return;
			}
			ints.add(CUTTING);
			ints.add(cut < 0 ? 0 : 1);
			if (cut >= 0) {
				ints.add(cut);
			}
			floats.add(slide);
			floats.add(cut >= 0 ? 0.0F : com.jaymoskitchen.cooking.Minigames.CHOP_SPEED);
		}
	}
}
