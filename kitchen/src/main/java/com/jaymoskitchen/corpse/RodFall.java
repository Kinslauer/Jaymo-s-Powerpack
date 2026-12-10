package com.jaymoskitchen.corpse;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Andy's pick (2026-12-10, from Ragdoll Deaths, MIT, Frostfleee): "Blaze and breeze rods drop free. When the mob's power
 * goes, its circling rods fall and roll out around the body." A blaze's twelve rods (three rings of four) and a breeze's
 * three fall from where they circled, still carried round the way they spun, and roll out on the ground; the body is
 * drawn without them ({@link Wear#RODS_GONE_BIT}). The rods it would have dropped are among them, real loot picked up
 * off the ground (taken out of the body's loot, so nothing is doubled); the rest are spent, can't be picked up, and
 * crumble away in a puff after a few seconds.
 */
public final class RodFall {
	/** A ring of rods: its radius and height on a body of the game's size (blocks), how many, and which way it spins. */
	private record Ring(double radius, double height, int count, int spin) {
	}

	/** The blaze's rings (top, middle, bottom: wider and higher at the top), and the breeze's one ring. */
	private static final Ring[] BLAZE = {new Ring(0.56, 1.55, 4, 1), new Ring(0.44, 1.2, 4, -1), new Ring(0.31, 0.75, 4, 1)};
	private static final Ring[] BREEZE = {new Ring(0.34, 0.9, 3, 1)};
	/** How fast a rod is carried round as it drops (blocks a tick at its ring), how fast it leaves outward and up. */
	private static final double SPIN = 0.12, OUT_MIN = 0.05, OUT_SPAN = 0.08, UP = 0.12;
	/** How long a spent rod lies before it crumbles (ticks, and a random extra). */
	private static final int SPENT_LIFE = 60, SPENT_SPAN = 40;

	private record Spent(ItemEntity item, long goneAt, boolean blaze) {
	}

	private static final List<Spent> SPENT = new ArrayList<>();

	private RodFall() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(RodFall::tick);
	}

	/** Whether {@code type}'s rods fall when it dies. */
	static boolean falls(EntityType<?> type) {
		return type == net.minecraft.world.entity.EntityTypes.BLAZE || type == net.minecraft.world.entity.EntityTypes.BREEZE;
	}

	/**
	 * {@code mob} has died: its rods fall from it. The rods in {@code loot} (what it would have dropped) are taken out of it
	 * and fall among them as real items.
	 */
	static void fall(ServerLevel level, LivingEntity mob, List<ItemStack> loot) {
		boolean blaze = mob.getType() == net.minecraft.world.entity.EntityTypes.BLAZE;
		Item rod = blaze ? Items.BLAZE_ROD : Items.BREEZE_ROD;
		Ring[] rings = blaze ? BLAZE : BREEZE;
		int real = 0;
		for (Iterator<ItemStack> it = loot.iterator(); it.hasNext();) {
			ItemStack stack = it.next();
			if (stack.is(rod)) {
				real += stack.getCount();
				it.remove();
			}
		}
		RandomSource random = level.getRandom();
		double scale = mob.getBbHeight() / mob.getType().getHeight();
		int slots = 0;
		for (Ring ring : rings) {
			slots += ring.count;
		}
		// the real ones fall from slots picked at random (and any beyond the rods it had, from slots again)
		boolean[] isReal = new boolean[slots];
		for (int i = 0, left = Math.min(real, slots); left > 0; i++) {
			int slot = random.nextInt(slots);
			if (!isReal[slot]) {
				isReal[slot] = true;
				left--;
			}
		}
		double turn = random.nextDouble() * Math.PI * 2.0;
		int slot = 0;
		for (Ring ring : rings) {
			for (int i = 0; i < ring.count; i++, slot++) {
				double angle = turn + Math.PI * 2.0 * i / ring.count;
				int count = isReal[slot] ? 1 + (slot == 0 ? Math.max(0, real - slots) : 0) : 0;
				drop(level, mob, ring, angle, scale, count > 0 ? new ItemStack(rod, count) : new ItemStack(rod), count == 0, blaze);
			}
		}
		level.playSound(null, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
			blaze ? SoundEvents.BLAZE_SHOOT.value() : SoundEvents.BREEZE_DEATH, SoundSource.HOSTILE, 0.4F, blaze ? 0.6F : 1.3F);
	}

	private static void drop(ServerLevel level, LivingEntity mob, Ring ring, double angle, double scale, ItemStack stack, boolean spent,
		boolean blaze) {
		RandomSource random = level.getRandom();
		double cos = Math.cos(angle), sin = Math.sin(angle);
		double x = mob.getX() + cos * ring.radius * scale, z = mob.getZ() + sin * ring.radius * scale;
		double y = mob.getY() + ring.height * scale - 0.25;
		ItemEntity item = new ItemEntity(level, x, y, z, stack);
		// carried round the way the ring spun (a tangent to it), and thrown out from the middle
		double out = OUT_MIN + random.nextDouble() * OUT_SPAN;
		double vx = -sin * SPIN * ring.spin + cos * out, vz = cos * SPIN * ring.spin + sin * out;
		item.setDeltaMovement(vx + mob.getDeltaMovement().x, UP * (0.6 + random.nextDouble() * 0.6), vz + mob.getDeltaMovement().z);
		if (spent) {
			item.setNeverPickUp();
			SPENT.add(new Spent(item, level.getGameTime() + SPENT_LIFE + random.nextInt(SPENT_SPAN), blaze));
		} else {
			item.setDefaultPickUpDelay();
		}
		level.addFreshEntity(item);
	}

	private static void tick(ServerLevel level) {
		if (SPENT.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Spent> it = SPENT.iterator(); it.hasNext();) {
			Spent spent = it.next();
			ItemEntity item = spent.item;
			if (item.isRemoved()) {
				it.remove();
			} else if (item.level() == level && now >= spent.goneAt) {
				level.sendParticles(spent.blaze ? ParticleTypes.SMOKE : ParticleTypes.GUST, item.getX(), item.getY() + 0.1, item.getZ(),
					spent.blaze ? 4 : 1, 0.08, 0.04, 0.08, 0.01);
				item.discard();
				it.remove();
			}
		}
	}
}
