package com.jaymoskingdoms.demontrials;

import com.jaymoskingdoms.bomd.NetherGauntlet;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import com.jaymoskingdoms.soulslike.ChaosMonarch;
import com.jaymoskingdoms.soulslike.DayStalker;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.FallenIcon;
import com.jaymoskingdoms.soulslike.NightProwler;
import com.jaymoskingdoms.soulslike.OldChampion;
import com.jaymoskingdoms.soulslike.ReturningKnight;
import com.jaymoskingdoms.soulslike.Souls;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * The demon master's ladder (Andy's pick, easiest first): the Old Champion's Remains, the Returning Knight, the Corrupted
 * Champion, the Day Stalker and the Night Prowler together, the Decaying King, the Monarch of Chaos, the Nether Gauntlet,
 * and last the Fallen Icon. Each is called up as its own altar, orb, pedestal or arena does it, and keeps its own moves.
 */
final class TrialChampions {
	private TrialChampions() {
	}

	/** Rung {@code k}'s champion(s), up at {@code at} facing {@code facing}; tagged as his. Empty if none could be made. */
	static List<Entity> rise(ServerLevel level, int k, Vec3 at, Direction facing, ServerPlayer foe) {
		List<Entity> up = new ArrayList<>();
		float yaw = facing.toYRot();
		switch (k) {
			case 0 -> {
				OldChampion champion = Souls.OLD_CHAMPION.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (champion != null) {
					champion.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					champion.rise();
					up.add(champion);
				}
			}
			case 1 -> {
				ReturningKnight knight = Souls.RETURNING_KNIGHT.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (knight != null) {
					knight.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					knight.rise();
					up.add(knight);
				}
			}
			case 2 -> {
				// (it adds itself, rising as at its altar)
				LichEntity lich = LichEntity.spawn(level, BlockPos.containing(at), facing);
				if (lich != null) {
					lich.addTag(NetherTrials.TRIAL_TAG);
					List<Entity> one = new ArrayList<>();
					one.add(lich);
					return one;
				}
			}
			case 3 -> {
				// as the Chaos Orb lets them out: paired, and flying
				DayStalker stalker = Souls.DAY_STALKER.create(level, EntitySpawnReason.MOB_SUMMONED);
				NightProwler prowler = Souls.NIGHT_PROWLER.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (stalker != null && prowler != null) {
					Vec3 side = new Vec3(facing.getClockWise().getStepX(), 0.0, facing.getClockWise().getStepZ()).scale(4.0);
					stalker.snapTo(at.x + side.x, at.y + 3.0, at.z + side.z, yaw, 0.0F);
					prowler.snapTo(at.x - side.x, at.y + 3.0, at.z - side.z, yaw, 0.0F);
					stalker.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.MOB_SUMMONED, null);
					prowler.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.MOB_SUMMONED, null);
					stalker.pair(prowler);
					prowler.pair(stalker);
					stalker.setFlying(true);
					prowler.setFlying(true);
					up.add(stalker);
					up.add(prowler);
				}
			}
			case 4 -> {
				// asleep on his feet till his foe comes near, as in his hall
				DecayingKing king = Souls.DECAYING_KING.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (king != null) {
					king.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					up.add(king);
				}
			}
			case 5 -> {
				ChaosMonarch monarch = Souls.CHAOS_MONARCH.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (monarch != null) {
					monarch.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					monarch.rise();
					up.add(monarch);
				}
			}
			case 6 -> {
				// (it adds itself, awake and on its foe)
				NetherGauntlet gauntlet = NetherGauntlet.rise(level, at, foe);
				if (gauntlet != null) {
					gauntlet.addTag(NetherTrials.TRIAL_TAG);
					List<Entity> one = new ArrayList<>();
					one.add(gauntlet);
					return one;
				}
			}
			default -> {
				FallenIcon icon = Souls.FALLEN_ICON.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (icon != null) {
					icon.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					icon.rise();
					up.add(icon);
				}
			}
		}
		for (Entity e : up) {
			e.addTag(NetherTrials.TRIAL_TAG);
			if (e instanceof Mob mob) {
				mob.setPersistenceRequired();
			}
			level.addFreshEntity(e);
		}
		if (!up.isEmpty()) {
			level.playSound(null, at.x, at.y, at.z, Souls.HARD_BOSS_SPAWN, SoundSource.HOSTILE, 2.0F, 1.0F);
		}
		return up;
	}
}
