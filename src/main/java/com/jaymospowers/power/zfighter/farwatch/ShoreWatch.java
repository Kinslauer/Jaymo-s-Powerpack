package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.pod.SpaceStops;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

/**
 * Whoever of the {@link Farwatch} keeps the post at the Far Shore ({@code farshore.FarShore}; the post itself is one of {@link SpaceStops}'):
 * the first {@link #MOST} of {@link #KEEPS} who are alive and not about anywhere else, for as long as somebody is there to see them.
 */
public final class ShoreWatch {
	// ---- tuning ----
	/** Who would sooner be out there than anywhere, in this order: Vesna, who wants to know who let go of her world, then Lowen, who hears them early. */
	private static final Farwatch.Who[] KEEPS = {Farwatch.Who.VESNA, Farwatch.Who.LOWEN, Farwatch.Who.SISSEL, Farwatch.Who.TARROW, Farwatch.Who.PELL, Farwatch.Who.TOBIN};
	private static final int MOST = 2;
	/** The post is raised with somebody this near; they're in with somebody this near, and gone with nobody this near (blocks). */
	private static final double RAISES = 260.0, IN = 40.0, OUT = 80.0;
	/** Where each stands, from the middle of the deck: by the window, and by the table. */
	private static final Vec3[] SPOTS = {new Vec3(5.5, 1.0, 0.5), new Vec3(-3.5, 1.0, -3.5)};

	private static final List<Farwatch.Who> HERE = new ArrayList<>();
	/** Whether the post has been seen to since the server started. */
	private static boolean raised;

	private ShoreWatch() {
	}

	static void forget() {
		HERE.clear();
		raised = false;
	}

	private static SpacePlaces.Place post() {
		return SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH);
	}

	/** Somewhere to stand on its deck, with the post raised. */
	public static Vec3 stand(ServerLevel space) {
		SpaceStops.ensure(space, post());
		return Vec3.atBottomCenterOf(BlockPos.containing(post().centre()).offset(0, 1, -2));
	}

	/** Whether {@code player} is out by the Far Shore. */
	static boolean there(ServerPlayer player) {
		return player.level().dimension() == SpaceFlight.DEEP_SPACE && FarShore.over(player.position());
	}

	static void tick(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (server.getTickCount() % 20 != 10 || space == null || space.players().isEmpty() && HERE.isEmpty()) {
			return;
		}
		BlockPos centre = BlockPos.containing(post().centre());
		Vec3 middle = Vec3.atCenterOf(centre);
		double near = Double.MAX_VALUE;
		for (ServerPlayer player : space.players()) {
			near = Math.min(near, player.position().distanceTo(middle));
		}
		if (near < RAISES && !raised) {
			raised = true;
			SpaceStops.ensure(space, post());
		}
		if (near > OUT) {
			empty();
			return;
		}
		if (near > IN) {
			return;
		}
		HERE.removeIf(who -> !Farwatch.ABOUT.containsKey(who));
		for (int i = 0; i < KEEPS.length && HERE.size() < MOST; i++) {
			if (Farwatch.ABOUT.containsKey(KEEPS[i])) {
				continue;
			}
			Vec3 at = Vec3.atLowerCornerOf(centre).add(SPOTS[HERE.size()]);
			PathfinderMob mob = Farwatch.come(space, KEEPS[i], at, HERE.isEmpty() ? -90.0F : 0.0F);
			if (mob != null) {
				HERE.add(KEEPS[i]);
			}
		}
		for (Farwatch.Who who : HERE) {
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			ServerPlayer player = mob == null ? null : space.getNearestPlayer(mob, 8.0) instanceof ServerPlayer p ? p : null;
			if (player != null) {
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				if (mob.addTag("jaymospowers_farwatch_hailed")) {
					Farwatch.meet(player, who);
				}
			}
		}
	}

	private static void empty() {
		for (Farwatch.Who who : HERE) {
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			if (mob != null) {
				mob.discard();
				Farwatch.ABOUT.remove(who);
			}
		}
		HERE.clear();
	}
}
