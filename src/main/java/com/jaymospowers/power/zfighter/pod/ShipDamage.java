package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Ships come apart (Andy's pick, 2026-12-26): a blow that gets past the shield bends a piece of the hull, and a bent piece hit
 * again tears off. They are the very parts the ship was built from ({@link PodPart}), so what is bent or gone in a fight is
 * still so once it's down, and is mended or built again as ever. A ship short of a side fin (a Dart's wing) pulls to that side
 * and turns worse; short of its tail it swings loosely; a missing plate lets blows in deeper; a bent bell burns weakly.
 */
final class ShipDamage {
	/** How much of its whole hull a ship loses for each piece bent or torn. */
	static final double A_PIECE = 0.15;
	/** The most pieces torn off in one crossing; how often a blow finds a piece already bent; how much better each grade of forging holds. */
	static final int TORN_MOST = 3;
	static final float BENT_AGAIN = 0.45F, FORGED_HOLDS = 0.08F;
	/** How hard a ship without a side fin pulls that way (degrees a tick at cruise), and the share of its turning it keeps short of one, both, or its tail, and with one bent. */
	static final double PULL = 0.8, PULL_BENT = 0.18, ONE_FIN = 0.8, NO_FINS = 0.62, NO_TAIL = 0.8, BENT_FIN = 0.94;
	/** How much more a blow does for each plate gone, and bent; the share of its boost a ship with a bent bell has. */
	static final double PLATE_GONE = 0.14, PLATE_BENT = 0.05, BELL_BENT = 0.8;

	private ShipDamage() {
	}

	/** A piece of {@code ship} bends, or tears off: its bit (less than 0 for one only bent), or 0 when all of it held. {@code torn} counts those gone already. */
	static int blow(ServerLevel level, PodEntity ship, RandomSource random, int torn) {
		List<Integer> sound = new ArrayList<>(), bent = new ArrayList<>();
		for (PodPart part : new PodPart[] {PodPart.FIN, PodPart.PLATE, PodPart.BELL, PodPart.MAST}) {
			for (int i = 0; i < part.count; i++) {
				if (!ship.has(part, i)) {
					continue;
				}
				if (!ship.damaged(part, i)) {
					sound.add(part.bit(i));
				} else if (part != PodPart.BELL && torn < TORN_MOST) {
					// (the bell only bends: without it nothing would fly)
					bent.add(part.bit(i));
				}
			}
		}
		boolean tears = !bent.isEmpty() && (sound.isEmpty() || random.nextFloat() < BENT_AGAIN);
		List<Integer> among = tears ? bent : sound;
		if (among.isEmpty()) {
			return 0;
		}
		int bit = among.get(random.nextInt(among.size()));
		if (random.nextFloat() < ship.forgedAt(bit) * FORGED_HOLDS) {
			return 0;
		}
		Vec3 at = ship.position().add((random.nextDouble() - 0.5) * 3.0, 1.0, (random.nextDouble() - 0.5) * 3.0);
		if (tears) {
			ship.setParts(ship.filled() & ~bit, ship.damagedMask() & ~bit);
			ship.setForged(bit, 0);
			level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.2, 0.2, 0.2, 0.0);
			MagicFx.burst(level, at.x, at.y, at.z, 0x8E95A3, 1.0F, 22, 0.8, 0.6, 0.8);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DEATH, SoundSource.PLAYERS, 1.0F, 0.7F);
			return bit;
		}
		ship.setParts(ship.filled(), ship.damagedMask() | bit);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 16, 0.5, 0.5, 0.5, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
		return -bit;
	}

	/** Has {@code ship} fly as what is left of {@code pod} would. */
	static void maim(ShipHandling ship, PodEntity pod) {
		double pull = 0.0, turn = 1.0;
		int gone = 0;
		for (int i = 0; i < 2; i++) {
			// (yaw grows to the left; slot 0 is the left fin)
			double side = i == 0 ? 1.0 : -1.0;
			if (!pod.has(PodPart.FIN, i)) {
				pull += side * PULL;
				gone++;
			} else if (pod.damaged(PodPart.FIN, i)) {
				pull += side * PULL_BENT;
				turn *= BENT_FIN;
			}
		}
		turn *= gone == 0 ? 1.0 : gone == 1 ? ONE_FIN : NO_FINS;
		ship.pull = pull;
		ship.turning = pod.has(PodPart.FIN, 2) ? turn : turn * NO_TAIL;
	}

	/** How much a blow does to {@code pod}'s hull against a whole one's. */
	static double open(PodEntity pod) {
		double more = 1.0 + PLATE_GONE * (PodPart.PLATE.count - pod.countOf(PodPart.PLATE));
		for (int i = 0; i < PodPart.PLATE.count; i++) {
			more += pod.damaged(PodPart.PLATE, i) ? PLATE_BENT : 0.0;
		}
		return more;
	}

	/** The share of its boost {@code pod}'s bell still gives. */
	static double bell(PodEntity pod) {
		return pod.damaged(PodPart.BELL, 0) ? BELL_BENT : 1.0;
	}
}
