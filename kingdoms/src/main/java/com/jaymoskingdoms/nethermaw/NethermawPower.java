package com.jaymoskingdoms.nethermaw;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.films.BossIntros;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the Nethermaw meets our own world: what can hurt it, its first-sight film, and the Emberborn who call it.
 * <ul>
 * <li><b>Great power only</b> (Andy): a Z Fighter's ki blast, anything struck from inside an ultimate's film, or one
 * blow of {@link #HUGE_BLOW} or more. It loses no health: it grumbles and, with its usual warning, goes down
 * ({@link NethermawEntity#greatBlow}). It never turns on anyone.</li>
 * <li><b>First sight</b>: the boss-intro film ({@link BossIntros}, tag {@code boss_intro}), held while it is under and
 * played as it breaches for everyone near who hasn't seen one.</li>
 * <li><b>The Emberborn's call</b>: an Emberborn who whistles (the ] wheel) at the edge of a lava sea calls the nearest
 * one over to nose up to the shore by them, bringing one up if none swims near.</li>
 * </ul>
 */
public final class NethermawPower {
	/** One blow this hard is great power, whatever dealt it. */
	static final float HUGE_BLOW = 60.0F;
	/** Z Fighter blasts. */
	static final Identifier KI = Identifier.fromNamespaceAndPath("jaymospowers", "zfighter_ki");
	/** Players near a breach (blocks) who get its film. */
	static final double BREACH_FILM = 64.0;
	/** How far (blocks) an Emberborn's whistle carries to a Nethermaw, and how long (ticks) between calls. */
	static final double CALL_REACH = 160.0;
	static final long CALL_GAP = 400L;
	/** A lava sea, not a pool: this many open lava columns within {@link #SHORE} blocks of the caller's feet. */
	static final int SEA_COLUMNS = 40, SHORE = 6;

	private static final Map<UUID, Long> LAST_CALL = new HashMap<>();

	private NethermawPower() {
	}

	/** Damage of a kind great power deals, whatever its size. */
	static boolean greatKind(DamageSource source) {
		if (source.typeHolder().is(KI)) {
			return true;
		}
		return source.getEntity() instanceof ServerPlayer player && PowersCompat.filming(player);
	}

	static boolean great(DamageSource source, float amount) {
		return amount >= HUGE_BLOW || greatKind(source);
	}

	static void struck(NethermawEntity maw, ServerLevel level, DamageSource source) {
		level.broadcastDamageEvent(maw, source);
		maw.greatBlow(level);
	}

	/** It breaks the surface: its film for those near who haven't seen one. */
	static void breached(NethermawEntity maw, ServerLevel level) {
		BossIntros.unhold(maw);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(maw) <= BREACH_FILM * BREACH_FILM) {
				BossIntros.stage(player, maw);
			}
		}
	}

	/** {@code Hearing.emote}: a whistle. From an Emberborn at a lava sea in the Nether, a call to the nearest Nethermaw. */
	public static void whistled(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !Heritage.is(player, Heritage.Kind.EMBERBORN)
			|| !Stacked.in(player, Level.NETHER)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_CALL.get(player.getUUID());
		if (last != null && now - last < CALL_GAP) {
			return;
		}
		Vec3 sea = seaBy(level, player.blockPosition());
		if (sea == null) {
			return;
		}
		LAST_CALL.put(player.getUUID(), now);
		NethermawEntity nearest = null;
		double best = CALL_REACH * CALL_REACH;
		for (NethermawEntity maw : level.getEntitiesOfClass(NethermawEntity.class, new AABB(player.blockPosition()).inflate(CALL_REACH, 64.0, CALL_REACH),
			m -> !m.isRemoved())) {
			double d = maw.distanceToSqr(player);
			if (d < best) {
				best = d;
				nearest = maw;
			}
		}
		if (nearest == null) {
			nearest = NethermawSpawner.summonFor(level, player);
		}
		if (nearest != null && nearest.callTo(level, player.position())) {
			nearest.playSound(Nethermaws.CALL, 4.0F, 0.95F);
		}
	}

	/** The middle of the open lava by {@code feet} if enough of it lies there to be a sea, else null. */
	private static Vec3 seaBy(ServerLevel level, BlockPos feet) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int count = 0;
		double sx = 0.0, sz = 0.0;
		for (int dx = -SHORE; dx <= SHORE; dx++) {
			for (int dz = -SHORE; dz <= SHORE; dz++) {
				for (int dy = -3; dy <= 1; dy++) {
					at.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
					if (level.getFluidState(at).is(FluidTags.LAVA) && level.getBlockState(at.above()).isAir()) {
						count++;
						sx += at.getX() + 0.5;
						sz += at.getZ() + 0.5;
						break;
					}
				}
			}
		}
		return count >= SEA_COLUMNS ? new Vec3(sx / count, feet.getY(), sz / count) : null;
	}

	static void reset() {
		LAST_CALL.clear();
	}
}
