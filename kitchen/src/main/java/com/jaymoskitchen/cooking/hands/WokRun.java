package com.jaymoskitchen.cooking.hands;

import com.jaymoskitchen.ModItems;
import com.jaymoskitchen.cooking.Dish;
import com.jaymoskitchen.cooking.Quality;
import com.jaymoskitchen.cooking.Step;
import com.jaymoskitchen.wok.WokBlock;
import com.jaymoskitchen.wok.WokBowl;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Cooking in the wok (Wok & Bowl). The dish cooks by the fire's heat. Now and then the wok calls for a toss: it flares
 * and sizzles, and the readout says so. Toss it by flicking the view up with use held and the wooden spoon in hand;
 * a call left unanswered scorches it (and it cooks faster while it waits). Sneak and use the spoon to serve: too early
 * is undercooked, too late (or {@link #MAX_MISSES} calls missed) and it's a Burnt Wok Dish. Flint and steel flambés it
 * for a better dish, but ruins it if the wok was calling; a splash of bean sauce makes it better too. A soul campfire,
 * a stove or a burning furnace under it is hotter: it cooks faster, calls more often and burns sooner. Anything that
 * matches no dish is a Mixed Stir-Fry, its food made from what went in.
 */
final class WokRun extends Run {
	/** Ticks to cook through on an ordinary fire (doneness 1). */
	static final int COOK_TICKS = 240;
	/** Doneness marks (see {@link com.jaymoskitchen.wok.WokTuning}). */
	static final float COOKED = com.jaymoskitchen.wok.WokTuning.WOK_COOKED, GOLDEN_FROM = com.jaymoskitchen.wok.WokTuning.WOK_GOLDEN_FROM,
		GOLDEN_TO = com.jaymoskitchen.wok.WokTuning.WOK_GOLDEN_TO, BURNT = com.jaymoskitchen.wok.WokTuning.WOK_BURNT,
		ASH = com.jaymoskitchen.wok.WokTuning.WOK_ASH;
	/** Ticks before the first call, between calls (before the heat), and to answer one. */
	static final int FIRST_CALL = 40, CALL_GAP_MIN = 50, CALL_GAP_MAX = 90, CALL_TICKS = 30;
	/** How much faster it cooks while a call waits. */
	static final float SCORCH = 2.0F;
	/** Degrees the view must flick up within {@link #FLICK_TICKS} to be a toss; ticks between tosses. */
	static final float TOSS_DEGREES = 18.0F;
	static final int FLICK_TICKS = 4, TOSS_COOLDOWN = 8;
	/** Calls missed that burn it whatever else. */
	static final int MAX_MISSES = 3;
	/** A mixed stir-fry's food against what went in. */
	static final float MIXED_FOOD = 1.1F;

	private final float heat;
	private final List<Item> shown = new ArrayList<>();
	private final int mixedNutrition;
	private final float mixedSaturation;
	private float done;
	private int nextCall;
	private int callLeft;
	private int missed;
	private boolean flambe;
	private boolean sauced;
	private float flick;
	private int flickAt;
	private int lastToss = -100;
	private int tossAnim = -1;

	WokRun(Table table, Pick pick, int now) {
		super(table, pick, now);
		this.heat = WokBlock.hotter(table.level, table.pos);
		this.nextCall = now + Math.round(FIRST_CALL / heat);
		int nutrition = 0;
		float saturation = 0.0F;
		if (pick.takesAll()) {
			for (ItemStack stack : table.taken) {
				shown.add(stack.getItem());
				FoodProperties food = stack.get(DataComponents.FOOD);
				if (food != null) {
					nutrition += food.nutrition();
					saturation += food.saturation();
				}
			}
		} else if (dish != null) {
			for (Step step : dish.ingredients().keySet()) {
				if (step != Step.BOWL && step.available()) {
					shown.add(step.item());
				}
			}
		}
		this.mixedNutrition = Math.max(2, Math.min(20, Math.round(nutrition * MIXED_FOOD)));
		this.mixedSaturation = Math.min(20.0F, saturation * MIXED_FOOD);
		table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_ADD_FOOD, 0.8F, 1.0F);
	}

	private boolean calling() {
		return callLeft > 0;
	}

	private float perTick() {
		return heat / COOK_TICKS * (calling() ? SCORCH : 1.0F);
	}

	private void scheduleCall(int now) {
		nextCall = now + Math.round((CALL_GAP_MIN + random.nextInt(CALL_GAP_MAX - CALL_GAP_MIN)) / heat);
	}

	@Override
	boolean use(ServerPlayer player, ItemStack held, boolean sneaking, int now) {
		if (CookTools.Tool.SPOON.holds(held)) {
			if (sneaking) {
				serve();
			}
			// a plain click does nothing: the toss is the flick of the view
			return true;
		}
		if (held.is(Items.FLINT_AND_STEEL)) {
			held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			table.playBlock(SoundEvents.FLINTANDSTEEL_USE, 1.0F, 1.0F);
			flare(24);
			if (calling()) {
				// flames into a wok that wanted tossing: it's ruined
				burnt();
			} else if (!flambe) {
				flambe = true;
				table.playBlock(SoundEvents.FIRECHARGE_USE, 0.6F, 1.3F);
			}
			return true;
		}
		if (held.is(WokBowl.BEAN_SAUCE) && !sauced) {
			sauced = true;
			if (!player.hasInfiniteMaterials()) {
				held.shrink(1);
				com.jaymoskitchen.cooking.Kitchen.give(player, new ItemStack(Items.GLASS_BOTTLE));
			}
			table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_SIZZLE, 1.0F, 0.8F);
			return true;
		}
		return false;
	}

	@Override
	void input(ServerPlayer player, int what, float value, int now) {
		if (what != HandsOn.IN_ROLL || Float.isNaN(value) || value <= 0.0F || !CookTools.Tool.SPOON.holds(player.getMainHandItem())) {
			return;
		}
		if (now - flickAt > FLICK_TICKS) {
			flick = 0.0F;
		}
		flick += Math.min(value, 45.0F);
		flickAt = now;
		touch(player, now);
		if (flick >= TOSS_DEGREES && now - lastToss >= TOSS_COOLDOWN) {
			toss(now);
		}
	}

	private void toss(int now) {
		lastToss = now;
		flick = 0.0F;
		tossAnim = 0;
		double x = table.pos.getX() + 0.5, y = table.pos.getY() + 0.5, z = table.pos.getZ() + 0.5;
		for (Item item : shown) {
			table.level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, item), x, y, z, 3, 0.12, 0.1, 0.12, 0.18);
		}
		table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_ADD_FOOD, 0.7F, 1.2F + random.nextFloat() * 0.2F);
		if (calling()) {
			callLeft = 0;
			scheduleCall(now);
			flare(10);
			table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_SIZZLE, 1.0F, 1.1F);
		}
	}

	private void flare(int count) {
		table.level.sendParticles(ParticleTypes.FLAME, table.pos.getX() + 0.5, table.pos.getY() + 0.5, table.pos.getZ() + 0.5, count, 0.2, 0.15, 0.2, 0.03);
	}

	@Override
	void tick(int now) {
		done += perTick();
		if (tossAnim >= 0 && ++tossAnim > TOSS_COOLDOWN) {
			tossAnim = -1;
		}
		if (calling()) {
			if (--callLeft == 0) {
				missed++;
				scheduleCall(now);
				table.level.sendParticles(ParticleTypes.LARGE_SMOKE, table.pos.getX() + 0.5, table.pos.getY() + 0.6, table.pos.getZ() + 0.5, 4, 0.15,
					0.05, 0.15, 0.01);
				table.playBlock(SoundEvents.FIRE_EXTINGUISH, 0.4F, 1.4F);
			} else if (now % 3 == 0) {
				flare(2);
			}
		} else if (now >= nextCall && done < BURNT) {
			callLeft = Math.max(8, Math.round(CALL_TICKS / heat));
			flare(12);
			table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_SIZZLE, 1.2F, 0.9F);
		}
		if (now % 10 == 0) {
			table.playBlock(com.jaymoskitchen.delight.DelightHome.SKILLET_SIZZLE, 0.35F, 1.0F);
		}
		if (now % 5 == 0) {
			table.level.sendParticles(done > BURNT ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, table.pos.getX() + 0.5, table.pos.getY() + 0.5,
				table.pos.getZ() + 0.5, 1, 0.12, 0.03, 0.12, 0.01);
		}
		if (done >= ASH) {
			burnt();
		}
	}

	private void serve() {
		if (done < COOKED) {
			finish(Quality.UNDERCOOKED);
			return;
		}
		if (done > BURNT || missed >= MAX_MISSES) {
			burnt();
			return;
		}
		// Burnt (0), Good (1), Perfect (2): the golden band is a Perfect, each missed call a step down, flambé and sauce a step up
		int rank = done >= GOLDEN_FROM && done <= GOLDEN_TO ? 2 : 1;
		rank += (flambe ? 1 : 0) + (sauced ? 1 : 0) - missed;
		rank = Math.max(0, Math.min(2, rank));
		finish(rank == 2 ? Quality.PERFECT : rank == 1 ? Quality.GOOD : Quality.BURNT);
	}

	private void finish(Quality quality) {
		if (!pick.takesAll()) {
			end(quality);
			return;
		}
		endWith(quality.ordinal(), () -> {
			ItemStack stack = new ItemStack(ModItems.dish(Dish.MIXED_STIR_FRY));
			quality.apply(stack, Dish.MIXED_STIR_FRY);
			int nutrition = switch (quality) {
				case PERFECT -> mixedNutrition + 2;
				case UNDERCOOKED -> mixedNutrition - 2;
				case BURNT -> mixedNutrition / 2;
				default -> mixedNutrition;
			};
			stack.set(DataComponents.FOOD, new FoodProperties(Math.max(1, Math.min(20, nutrition)), mixedSaturation, false));
			table.handOver(this, stack);
		});
	}

	/** Left too long, or ruined: a Burnt Wok Dish. */
	private void burnt() {
		int count = pick.takesAll() || dish == null ? 1 : dish.batch();
		endWith(Quality.CHARRED.ordinal(), () -> table.handOver(this, new ItemStack(WokBowl.BURNT_WOK_DISH, count)));
	}

	/** Walking away leaves it on the fire. */
	@Override
	void leave() {
		burnt();
	}

	/** ints: calling (1 or 0), calls missed, flambéed (1 or 0), sauced (1 or 0), ticks into the toss (-1 none); floats: doneness per tick, doneness. */
	@Override
	void fill(List<Integer> ints, List<Float> floats) {
		ints.add(calling() ? 1 : 0);
		ints.add(missed);
		ints.add(flambe ? 1 : 0);
		ints.add(sauced ? 1 : 0);
		ints.add(tossAnim);
		floats.add(perTick());
		floats.add(done);
	}
}
