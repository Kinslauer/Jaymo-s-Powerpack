package com.jaymoskitchen.cooking.hands;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.cooking.Quality;
import com.jaymoskitchen.cooking.Step;
import com.jaymoskitchen.wok.WokBowl;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Hand work on a board (Wok & Bowl). Noodles (extra 0): hold use with an empty hand and pull, moving the view down and
 * up; every {@link #STRETCH_DEGREES} of pulling is a stretch and fold, and {@link #STRETCHES} make noodles (one more
 * bundle if it's done quickly). Rice cakes (extra 1): pound the steamed sticky rice with left clicks of an empty hand
 * in a steady beat; a blow too soon after the last splashes (a mistake).
 */
final class PullRun extends Run {
	static final float STRETCH_DEGREES = 30.0F, MAX_DEGREES_PER_TICK = 40.0F;
	static final int STRETCHES = 8;
	/** Noodle bundles made, and one more within PULL_PAR ticks. */
	static final int NOODLES = 3, PULL_PAR = 10 * 20, PULL_LIMIT = 60 * 20;
	/** Pounds a rice cake needs, the least ticks between good blows, and the par for a Perfect. */
	static final int POUNDS = 10, BEAT = 6, POUND_PAR = 12 * 20, POUND_LIMIT = 60 * 20;

	private final boolean pound;
	private final Map<UUID, Integer> held = new HashMap<>();
	private float pulled;
	private int stretches;
	private int pounds;
	private int mistakes;
	private int lastPound = -100;
	private int ticks;

	PullRun(Table table, Pick pick, int now) {
		super(table, pick, now);
		this.pound = pick.extra() == 1;
	}

	/** What pulled noodles take: a piece of dough. */
	static Map<Step, Integer> ingredients() {
		Map<Step, Integer> need = new EnumMap<>(Step.class);
		need.put(Step.DOUGH, 1);
		return need;
	}

	private boolean holds(UUID id, int now) {
		Integer at = held.get(id);
		return at != null && now - at <= HandsOn.HOLD_STALE;
	}

	@Override
	boolean use(ServerPlayer player, ItemStack stack, boolean sneaking, int now) {
		return !pound && stack.isEmpty();
	}

	@Override
	boolean attack(ServerPlayer player, ItemStack stack, int now) {
		if (!pound || !stack.isEmpty()) {
			return false;
		}
		if (now - lastPound < BEAT) {
			mistakes++;
			table.playBlock(SoundEvents.SLIME_SQUISH_SMALL, 0.8F, 0.8F);
		} else {
			pounds++;
			table.playBlock(BlockSfx.hit(SoundEvents.WOOD), 0.9F, 0.7F + random.nextFloat() * 0.2F);
		}
		lastPound = now;
		puff();
		if (pounds >= POUNDS) {
			end(Quality.judge(mistakes, ticks, POUND_PAR, false));
		}
		return true;
	}

	@Override
	void input(ServerPlayer player, int what, float value, int now) {
		if (pound) {
			return;
		}
		if (what == HandsOn.IN_HOLD) {
			if (value > 0.5F) {
				held.put(player.getUUID(), now);
			} else {
				held.remove(player.getUUID());
			}
		} else if (what == HandsOn.IN_ROLL && holds(player.getUUID(), now) && !Float.isNaN(value)) {
			pulled += Math.min(Math.abs(value), MAX_DEGREES_PER_TICK);
			touch(player, now);
			if (pulled >= STRETCH_DEGREES) {
				pulled -= STRETCH_DEGREES;
				stretches++;
				puff();
				table.playBlock(BlockSfx.hit(SoundEvents.WOOL), 0.7F, 1.0F + stretches * 0.05F);
				if (stretches >= STRETCHES) {
					int bundles = NOODLES + (ticks <= PULL_PAR ? 1 : 0);
					endWith(ticks <= PULL_PAR ? Quality.PERFECT.ordinal() : Quality.GOOD.ordinal(),
						() -> table.handOver(this, new ItemStack(WokBowl.NOODLES, bundles)));
				}
			}
		}
	}

	private void puff() {
		table.level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, pound ? WokBowl.STICKY_RICE : com.jaymoskitchen.ModItems.DOUGH),
			table.pos.getX() + 0.5, table.pos.getY() + 1.05, table.pos.getZ() + 0.5, 4, 0.1, 0.02, 0.1, 0.05);
	}

	@Override
	void tick(int now) {
		ticks++;
		if (ticks >= (pound ? POUND_LIMIT : PULL_LIMIT)) {
			leave();
		}
	}

	/** Left half done: rice cakes as they are; dough that was only half pulled comes back as dough. */
	@Override
	void leave() {
		if (pound) {
			// less than half pounded is a lumpy mess (Burnt)
			end(Quality.judge(mistakes, ticks, POUND_PAR, pounds < POUNDS / 2));
		} else {
			endWith(Quality.UNDERCOOKED.ordinal(), () -> table.handOver(this, new ItemStack(com.jaymoskitchen.ModItems.DOUGH)));
		}
	}

	/** ints: pounding (1 or 0), stretches (or pounds), needed, mistakes, ticks. */
	@Override
	void fill(List<Integer> ints, List<Float> floats) {
		ints.add(pound ? 1 : 0);
		ints.add(pound ? pounds : stretches);
		ints.add(pound ? POUNDS : STRETCHES);
		ints.add(mistakes);
		ints.add(ticks);
		floats.add(pulled / STRETCH_DEGREES);
	}
}
