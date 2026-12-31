package com.jaymoskingdoms.monsters.corpse;

import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.PowersCompat;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Blood raises the dead (Andy, 2026-12-08). Where {@link #CREATURES} or more different creatures each bled heavily
 * ({@link #STAINS} stains or more still lying, a death sprays far more) within {@link #PATCH} blocks of one another, out of
 * the light (block light {@link #DARK_BELOW} or under), after dark, one to three claw up out of the ground there over the next
 * two minutes, each after a random wait: grave-gnawers mostly, zombies the rest (bone-burrowers in the gnawers' place under a
 * roof of rock, {@link #riser}). They come up as a husk digs out: the ground's
 * dust, the sound of it, and the body rising from under the floor. Once a patch a night; never in a settlement's land or near a
 * seat; and if the rain, water or a scrubbing hand has taken the blood by the time one is due, nothing rises. The Graveyard's
 * ghouls never rise from it. Only the Overworld is looked at, so the Judge's Other World and heaven never have it.
 *
 * <p>It lives here, in Kingdoms, and reads the stains through {@link PowersCompat#bleedingPatches}: it is Kingdoms that
 * knows the settlements, the gnawers and the night, and Powers only answers where the blood lies.
 */
public final class BloodRise {
	/** Different creatures that must have bled heavily in one patch, the stains each must have left, and how far across a patch is (blocks). */
	static final int CREATURES = 3, STAINS = 3;
	static final double PATCH = 4.0;
	/** Block light at the patch (and the spot a body comes up) must be under this. */
	static final int DARK_BELOW = 8;
	/** How far from a player stains are looked for (blocks), and how often (ticks). */
	static final double LOOK_RANGE = 48.0;
	static final int LOOK_EVERY = 100;
	/** How many rise (up to this many), the longest wait (ticks), and how far from the patch's middle a body comes up (blocks). */
	static final int MOST_RISE = 3, MOST_WAIT = 2400, SPREAD = 3;
	/** The share of those that rise that are gnawers; the rest are zombies. */
	static final float GNAWER_SHARE = 0.65F;
	/** A seat of a settlement this near (blocks) is a settlement's ground. */
	static final double SETTLEMENT_NEAR = 64.0;
	/** Two patches this close (blocks across) are the same one. */
	static final double SAME_PATCH = 8.0;
	/** The climb out: ticks, blocks a tick, and how deep it starts below its footing. */
	static final int RISE_TICKS = 30;
	static final double DEEP = 1.9;
	/** It goes for a player this near (blocks) when it is up. */
	static final double NOTICE = 20.0;

	/** The night (the overworld clock's day) the patches below have risen in, and where (block positions of patch middles). */
	static final AttachmentType<Long> NIGHT = AttachmentRegistry.create(JaymosKingdoms.id("blood_rise_night"), builder -> builder.persistent(Codec.LONG));
	static final AttachmentType<List<Long>> RISEN = AttachmentRegistry.create(JaymosKingdoms.id("blood_rise_patches"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** A body due to rise: where its patch lies, when. */
	private record Due(ServerLevel level, BlockPos patch, long at) {
	}

	/** A body coming up: the mob, the footing it comes up to, and how long it has been coming. */
	private static final class Rising {
		final Mob mob;
		final double x, y, z;
		int ticks;

		Rising(Mob mob) {
			this.mob = mob;
			this.x = mob.getX();
			this.y = mob.getY();
			this.z = mob.getZ();
		}
	}

	private static final List<Due> DUE = new ArrayList<>();
	private static final List<Rising> RISING = new ArrayList<>();

	private BloodRise() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BloodRise::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DUE.clear();
			RISING.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		climb(level);
		if (level.getDifficulty() == Difficulty.PEACEFUL || !level.isDarkOutside()) {
			DUE.removeIf(due -> due.level == level);
			return;
		}
		if (!DUE.isEmpty()) {
			for (java.util.Iterator<Due> it = DUE.iterator(); it.hasNext();) {
				Due due = it.next();
				if (due.level == level && now >= due.at) {
					it.remove();
					rise(level, due.patch);
				}
			}
		}
		if (now % LOOK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			for (Vec3 patch : PowersCompat.bleedingPatches(level, player.position(), LOOK_RANGE, PATCH, CREATURES, STAINS)) {
				BlockPos at = BlockPos.containing(patch);
				if (!Loaded.made(level, at) || settlement(level, at) || level.getBrightness(LightLayer.BLOCK, at) >= DARK_BELOW || risenTonight(level, at)) {
					continue;
				}
				noteRisen(level, at);
				RandomSource random = level.getRandom();
				int count = 1 + random.nextInt(MOST_RISE);
				for (int i = 0; i < count; i++) {
					DUE.add(new Due(level, at, now + random.nextInt(MOST_WAIT)));
				}
			}
		}
	}

	/** In a settlement's land, or by a settlement's seat. */
	static boolean settlement(ServerLevel level, BlockPos pos) {
		return Factions.at(level.getServer(), level, pos) != null || Factions.around(level.getServer(), level, pos, SETTLEMENT_NEAR) != null;
	}

	private static long night(ServerLevel level) {
		return Math.floorDiv(level.getOverworldClockTime(), 24000L);
	}

	/** A patch within {@link #SAME_PATCH} of {@code at} has already risen tonight. */
	private static boolean risenTonight(ServerLevel level, BlockPos at) {
		if (level.getAttachedOrElse(NIGHT, -1L) != night(level)) {
			return false;
		}
		for (long packed : level.getAttachedOrElse(RISEN, List.<Long>of())) {
			if (CorpseEaters.horizontalSqr(BlockPos.of(packed), at) <= SAME_PATCH * SAME_PATCH) {
				return true;
			}
		}
		return false;
	}

	private static void noteRisen(ServerLevel level, BlockPos at) {
		List<Long> next = new ArrayList<>();
		if (level.getAttachedOrElse(NIGHT, -1L) == night(level)) {
			next.addAll(level.getAttachedOrElse(RISEN, List.<Long>of()));
		}
		next.add(at.asLong());
		level.setAttached(NIGHT, night(level));
		level.setAttached(RISEN, List.copyOf(next));
	}

	/** One body comes up at {@code patch}, if the blood is still there and it is still dark and out of any settlement. */
	private static void rise(ServerLevel level, BlockPos patch) {
		if (!Loaded.made(level, patch) || settlement(level, patch)
			|| PowersCompat.bleedingPatches(level, Vec3.atCenterOf(patch), PATCH * 2.0, PATCH, CREATURES, STAINS).isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < 8; i++) {
			BlockPos spot = CorpseEaters.groundNear(level, patch.offset(random.nextInt(SPREAD * 2 + 1) - SPREAD, 0, random.nextInt(SPREAD * 2 + 1) - SPREAD));
			if (spot == null || level.getBrightness(LightLayer.BLOCK, spot) >= DARK_BELOW || settlement(level, spot)
				|| !level.getFluidState(spot.below()).isEmpty()) {
				continue;
			}
			EntityType<? extends Mob> type = riser(level, spot, random);
			Mob mob = CorpseEaters.spawn(level, type, spot, random);
			if (mob != null) {
				// under the floor, held there, and coming up
				mob.addTag(GnawerWays.BURROWED_TAG);
				RISING.add(new Rising(mob));
				mob.setNoAi(true);
				mob.setPermanentlyInvulnerable(true);
				mob.setNoGravity(true);
				mob.noPhysics = true;
				mob.setSilent(true);
				mob.setPos(mob.getX(), mob.getY() - DEEP, mob.getZ());
				return;
			}
		}
	}

	/**
	 * What claws up at {@code spot}: out under the sky a grave-gnawer ({@link #GNAWER_SHARE} of them) or a zombie; out of the sky's
	 * reach ({@link CorpseEaters#underground}) a bone-burrower, now and then a heavy one, in the gnawers' share, never a gnawer.
	 */
	public static EntityType<? extends Mob> riser(ServerLevel level, BlockPos spot, RandomSource random) {
		if (CorpseEaters.GRAVE_GNAWER == null || random.nextFloat() >= GNAWER_SHARE) {
			return net.minecraft.world.entity.EntityTypes.ZOMBIE;
		}
		if (CorpseEaters.underground(level, spot)) {
			return random.nextInt(4) == 0 ? CorpseEaters.BONE_BURROWER_HEAVY : CorpseEaters.BONE_BURROWER;
		}
		return CorpseEaters.GRAVE_GNAWER;
	}

	/** The bodies coming up: dust and the sound of it, rising out of the ground, then free. */
	private static void climb(ServerLevel level) {
		for (java.util.Iterator<Rising> it = RISING.iterator(); it.hasNext();) {
			Rising up = it.next();
			Mob mob = up.mob;
			if (mob.isRemoved() || !mob.isAlive() || mob.level() != level) {
				it.remove();
				continue;
			}
			up.ticks++;
			mob.setPos(up.x, up.y - DEEP + DEEP * up.ticks / RISE_TICKS, up.z);
			BlockState ground = level.getBlockState(BlockPos.containing(up.x, up.y - 0.5, up.z));
			if (!ground.isAir() && up.ticks % 3 == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), up.x, up.y + 0.1, up.z, 8, 0.4, 0.1, 0.4, 0.15);
			}
			if (up.ticks % 8 == 1) {
				level.playSound(null, up.x, up.y, up.z, ground.isAir() ? SoundEvents.GRAVEL_BREAK : ground.getSoundType().getBreakSound(), SoundSource.HOSTILE, 1.0F, 0.7F);
			}
			if (up.ticks >= RISE_TICKS) {
				mob.teleportTo(up.x, up.y, up.z);
				GnawerWays.free(mob);
				var near = level.getNearestPlayer(up.x, up.y, up.z, NOTICE, true);
				if (near != null) {
					mob.setTarget(near);
				}
				it.remove();
			}
		}
	}
}
