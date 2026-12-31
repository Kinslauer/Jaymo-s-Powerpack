package com.jaymospowers.power.web;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * He takes animals too (Andy's pick, 2026-12-30): horses, wolves and your own pets, whichever his drakes strike, and on some nights
 * several at once. Like anybody else he takes ({@link Taken}) none of them die of it: beaten down, they get up themselves again, and a
 * pet is still yours.
 */
final class ShellBeasts implements ShellThings.Thing {
	// ---- tuning ----
	/** How near where his drakes came down (blocks); how many at the least and the most, and how often (nights) one more. */
	private static final double NEAR = 56.0;
	private static final int LEAST = 3, MOST = 7, EVERY = 2;
	/** With too few about, wild wolves come in from this far off. */
	private static final double FROM = 24.0, TO = 38.0;
	/** Nothing bigger than this across is one of these (blocks). */
	private static final float WIDE = 2.2F;
	private static final int BLACK = 0x16121C;

	/** The wolves brought in tonight. */
	private final List<Mob> brought = new ArrayList<>();
	private final List<Mob> all = new ArrayList<>();

	/** A horse, a wolf, or somebody's own pet, that he could take. */
	static boolean takeable(Mob mob) {
		return mob.isAlive() && !mob.isBaby() && !(mob instanceof PaleHound) && (mob instanceof AbstractHorse || mob instanceof Wolf || mob instanceof TamableAnimal pet && pet.isTame()) && mob.getBbWidth() <= WIDE
			&& !WebInhabit.isHost(mob) && !Taken.is(mob) && !Downed.isDowned(mob) && !KingdomsCompat.boss(mob) && !mob.isInvulnerable();
	}

	/** It's his: nobody rides it, nothing holds it, and it doesn't sit. */
	static void loosed(Mob mob) {
		mob.ejectPassengers();
		mob.stopRiding();
		if (mob.isLeashed()) {
			mob.dropLeash();
		}
		if (mob instanceof TamableAnimal pet) {
			pet.setOrderedToSit(false);
			pet.setInSittingPose(false);
		}
	}

	@Override
	public boolean begins(ServerLevel home, ShellThings.Night night) {
		this.brought.clear();
		this.all.clear();
		int many = night.more(LEAST, EVERY, MOST);
		List<Mob> near = new ArrayList<>(home.getEntitiesOfClass(Mob.class, AABB.ofSize(night.at, NEAR * 2.0, 60.0, NEAR * 2.0), ShellBeasts::takeable));
		Collections.shuffle(near, new Random(home.getRandom().nextLong()));
		for (Mob mob : near) {
			if (this.all.size() >= many) {
				break;
			}
			this.all.add(mob);
		}
		for (int i = 0; i < 12 && this.all.size() < LEAST; i++) {
			double turn = home.getRandom().nextDouble() * Math.PI * 2.0, away = FROM + home.getRandom().nextDouble() * (TO - FROM);
			BlockPos at = ShellNights.ground(home, night.at.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
			Mob wolf = at == null || !home.getFluidState(at).isEmpty() ? null : EntityTypes.WOLF.create(home, EntitySpawnReason.EVENT);
			if (wolf != null) {
				wolf.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, home.getRandom().nextFloat() * 360.0F, 0.0F);
				if (home.addFreshEntity(wolf)) {
					this.brought.add(wolf);
					this.all.add(wolf);
				}
			}
		}
		for (Mob mob : this.all) {
			Vec3 at = mob.position();
			MagicFx.pool(home, at.add(0.0, 0.05, 0.0), 2.4F, BLACK, 50);
			Taken.take(home, mob, Taken.HOME);
			home.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_AGITATED, SoundSource.HOSTILE, 1.4F, 1.3F);
		}
		return !this.all.isEmpty();
	}

	@Override
	public boolean tick(ServerLevel home, ShellThings.Night night) {
		return night.ticks % 40 != 0 || this.all.stream().anyMatch(mob -> mob.isAlive() && Taken.is(mob));
	}

	/** Whichever of his own wolves nobody freed go with him. The rest are his till they're beaten. */
	@Override
	public void ends(ServerLevel home, ShellThings.Night night) {
		for (Mob mob : this.brought) {
			if (mob.isAlive() && !mob.isRemoved() && Taken.is(mob)) {
				MagicFx.pool(home, mob.position().add(0.0, 0.05, 0.0), 2.0F, BLACK, 40);
				mob.discard();
			}
		}
		this.brought.clear();
		this.all.clear();
	}
}
