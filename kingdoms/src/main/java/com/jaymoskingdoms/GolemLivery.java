package com.jaymoskingdoms;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.jspecify.annotations.Nullable;

/** Local guard dress. Only the chosen overlay travels to clients, and it is never saved. */
public final class GolemLivery {
	public static final AttachmentType<Identifier> CLOTH = AttachmentRegistry.create(JaymosKingdoms.id("golem_livery"),
		b -> b.syncWith(Identifier.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private GolemLivery() {}

	static void register() {
		// Load the synced attachment on both sides at startup.
	}

	public static void update(IronGolem golem) {
		if (golem.getClass() != IronGolem.class || !(golem.level() instanceof ServerLevel level)
			|| golem.tickCount > 1 && (golem.tickCount + golem.getId()) % 100 != 0) {
			return;
		}
		Identifier next = choose(level, golem);
		if (!java.util.Objects.equals(next, golem.getAttached(CLOTH))) {
			if (next == null) {
				golem.removeAttached(CLOTH);
			} else {
				golem.setAttached(CLOTH, next);
			}
		}
	}

	private static @Nullable Identifier choose(ServerLevel level, IronGolem golem) {
		var server = level.getServer();
		Faction local = Factions.around(server, level, golem.blockPosition(), Havens.LAND_RANGE);
		if (local == null || local.fallen()) {
			return null;
		}
		if (Havens.is(server, local)) {
			return cloth("haven");
		}
		Faction realm = Wars.top(server, local);
		if (!realm.type().isRealm()) {
			return null;
		}
		// Reading the ledger avoids rolling a new creed just because a golem walked past.
		if (GreatWars.Creed.FAITH.key().equals(GreatWars.ledger(server).creeds().get(Integer.toString(realm.id())))) {
			return cloth("faith");
		}
		Tempers.Temper temper = Tempers.of(local.type().isRealm() ? local : realm);
		return temper == null ? null : cloth(temper.key());
	}

	private static Identifier cloth(String name) {
		return JaymosKingdoms.id("textures/entity/golem_livery/" + name + ".png");
	}
}
