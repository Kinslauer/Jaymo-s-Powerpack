package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The {@link Farwatch} after somebody who's destroyed a world ({@code wroth.WrothHunted}; Andy's pick: "the Farwatch comes for
 * you by name"). One of them at a time comes down, says who they've come for, and fights them. Whoever dies of it is dead, and
 * their place is filled as any other's is.
 */
public final class FarwatchHunting {
	// ---- tuning ----
	/** How long they keep at it (ticks), past where they've lost them, and how far off they come down (blocks). */
	private static final int KEEPS_AT_IT = 6000;
	private static final double LOST = 110.0, FROM = 14.0, HIGH = 48.0;
	private static final int LINES = 4, COLOR = 0xFFB8D8FF;

	/** {@code thing}: they're after something {@code player} took ({@link FarwatchRecovers}), and nothing else. */
	private record Hunt(Farwatch.Who who, UUID player, int until, boolean thing) {
	}

	private static final List<Hunt> HUNTS = new ArrayList<>();

	private FarwatchHunting() {
	}

	static void forget() {
		HUNTS.clear();
	}

	/** {@code player} is none of theirs any more, and nobody will speak for them. */
	public static void no(ServerPlayer player) {
		player.removeAttached(FarwatchJoining.JOINED);
		player.removeAttached(FarwatchJoining.SPOKEN);
	}

	/** One of them comes for {@code player}. False if nobody can. */
	public static boolean after(ServerPlayer player) {
		ServerLevel level = player.level();
		List<Farwatch.Who> free = Farwatch.free(level.getServer()).stream().filter(Farwatch.Who::fights).toList();
		if (free.isEmpty() || !level.canSeeSky(player.blockPosition())) {
			return false;
		}
		Farwatch.Who who = free.get(player.getRandom().nextInt(free.size()));
		for (int i = 0; i < 12; i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0;
			int x = (int) Math.floor(player.getX() + Math.cos(a) * FROM), z = (int) Math.floor(player.getZ() + Math.sin(a) * FROM);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - player.getY()) > 8.0 || !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
				continue;
			}
			PathfinderMob mob = Farwatch.come(level, who, new Vec3(x + 0.5, y, z + 0.5), player.getYRot() + 180.0F);
			if (mob == null) {
				return false;
			}
			for (double up = 0.0; up < HIGH; up += 0.8) {
				level.sendParticles(ParticleTypes.END_ROD, true, false, x + 0.5, y + up, z + 0.5, 1, 0.05, 0.05, 0.05, 0.0);
			}
			level.playSound(null, x, y, z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.HOSTILE, 3.0F, 0.8F);
			say(mob, player, "comes");
			HUNTS.add(new Hunt(who, player.getUUID(), level.getServer().getTickCount() + KEEPS_AT_IT, false));
			return true;
		}
		return false;
	}

	/** {@code mob}, who came to ask for something back, fights {@code player} for it. */
	static void takes(ServerPlayer player, PathfinderMob mob, Farwatch.Who who) {
		HUNTS.add(new Hunt(who, player.getUUID(), player.level().getServer().getTickCount() + KEEPS_AT_IT, true));
	}

	private static void say(PathfinderMob mob, ServerPlayer player, String what) {
		ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.farwatch.hunts." + what + "." + mob.getRandom().nextInt(LINES), player.getDisplayName()), COLOR, 64.0);
	}

	static void tick(MinecraftServer server) {
		if (HUNTS.isEmpty() || server.getTickCount() % 5 != 0) {
			return;
		}
		for (Hunt hunt : List.copyOf(HUNTS)) {
			PathfinderMob mob = Farwatch.ABOUT.get(hunt.who());
			ServerPlayer player = server.getPlayerList().getPlayer(hunt.player());
			if (mob == null || mob.isRemoved() || !mob.isAlive()) {
				HUNTS.remove(hunt);
				if (hunt.thing() && player != null) {
					FarwatchRecovers.over(player, false, mob == null || !mob.isAlive());
				}
				continue;
			}
			boolean won = player != null && !player.isAlive();
			if (player == null || won || server.getTickCount() > hunt.until() || player.level() != mob.level() || mob.distanceTo(player) > LOST) {
				HUNTS.remove(hunt);
				if (won && !hunt.thing()) {
					say(mob, player, "won");
				}
				if (hunt.thing() && player != null) {
					FarwatchRecovers.over(player, won, false);
				}
				((ServerLevel) mob.level()).sendParticles(ParticleTypes.END_ROD, true, false, mob.getX(), mob.getY() + 2.0, mob.getZ(), 40, 0.2, 2.0, 0.2, 0.05);
				mob.discard();
				continue;
			}
			if (hunt.who().solmeri()) {
				Solmeri.champion((ServerLevel) mob.level(), mob, player);
			} else {
				ZFighterPatrol.champion((ServerLevel) mob.level(), mob, player, Farwatch.BLOW, hunt.who() == Farwatch.Who.KARROW);
			}
		}
	}
}
