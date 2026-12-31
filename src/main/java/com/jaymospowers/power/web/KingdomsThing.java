package com.jaymospowers.power.web;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Something a night under the black brings that Jaymo's Kingdoms makes ({@link ShellThings}): its class there has public static
 * {@code begins(ServerLevel, Vec3, int)}, {@code tick(ServerLevel)} and {@code ends(ServerLevel)}. Without Kingdoms it never comes.
 */
class KingdomsThing implements ShellThings.Thing {
	private final String cls;

	KingdomsThing(String cls) {
		this.cls = cls;
	}

	@Override
	public boolean begins(ServerLevel home, ShellThings.Night night) {
		return Boolean.TRUE.equals(KingdomsCompat.call(this.cls, "begins", new Class<?>[] {ServerLevel.class, Vec3.class, int.class}, false, home, night.at, night.number));
	}

	@Override
	public boolean tick(ServerLevel home, ShellThings.Night night) {
		return Boolean.TRUE.equals(KingdomsCompat.call(this.cls, "tick", new Class<?>[] {ServerLevel.class}, false, home));
	}

	@Override
	public void ends(ServerLevel home, ShellThings.Night night) {
		KingdomsCompat.call(this.cls, "ends", new Class<?>[] {ServerLevel.class}, null, home);
	}

	/** A ship going down off the coast (Kingdoms' {@code ShellWreck}), with his drakes at her masts. */
	static final class Wreck extends KingdomsThing {
		private static final int LEAST = 2, MOST = 4, AGAIN = 1200;
		private static final int STAYS = 6000;

		Wreck() {
			super("ShellWreck");
		}

		@Override
		public boolean begins(ServerLevel home, ShellThings.Night night) {
			if (!super.begins(home, night)) {
				return false;
			}
			for (int i = 0; i < night.more(LEAST, 2, MOST); i++) {
				drake(home);
			}
			return true;
		}

		@Override
		public boolean tick(ServerLevel home, ShellThings.Night night) {
			if (night.ticks % AGAIN == 0) {
				drake(home);
			}
			return super.tick(home, night);
		}

		private static void drake(ServerLevel home) {
			if (KingdomsCompat.call("ShellWreck", "mast", new Class<?>[0], null) instanceof Vec3 mast) {
				ReefWorld.hunts(home, mast, STAYS);
			}
		}
	}

	/** Something he sends his drakes against, once whoever it is has said yes: a town's prisoners, or what the deep sent up. */
	static final class Fought extends KingdomsThing {
		private static final int LEAST = 2, MOST = 4, AGAIN = 1000, STAYS = 3600;
		private final String cls;
		private int since;

		Fought(String cls) {
			super(cls);
			this.cls = cls;
		}

		@Override
		public boolean begins(ServerLevel home, ShellThings.Night night) {
			this.since = 0;
			return super.begins(home, night);
		}

		@Override
		public boolean tick(ServerLevel home, ShellThings.Night night) {
			if (Boolean.TRUE.equals(KingdomsCompat.call(this.cls, "fighting", new Class<?>[0], false)) && this.since++ % AGAIN == 0) {
				int many = this.since == 1 ? night.more(LEAST, 2, MOST) : 1;
				Vec3 at = night.who != null && night.who.isAlive() && night.who.level() == home ? night.who.position() : night.at;
				for (int i = 0; i < many; i++) {
					ReefWorld.hunts(home, at, STAYS);
				}
			}
			return super.tick(home, night);
		}
	}
}
