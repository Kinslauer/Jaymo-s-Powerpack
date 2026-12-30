package com.jaymoskingdoms;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

/** The Spared's laws at home: a ruler takes up the one they lean to, realms that differ grow tense, and the Roll swells an army. */
public final class RealmLawsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat, final Tempers.Temper wanted) {
		final Faction base = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.RED, seat, List.of());
		for (long i = 1; i < 5000; i++) {
			final Faction f = base.withLeader(Optional.of(new UUID(i * 31L, i * 97L + name.hashCode())));
			if (Tempers.of(f) == wanted) {
				Factions.put(server, f);
				return f;
			}
		}
		throw new IllegalStateException("no ruler with that temper");
	}

	@GameTest
	public void rulersTakeUpALawAndDisagree(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = server.overworld();
		final List<Faction> hadFactions = over.getAttached(Factions.ALL);
		final Map<String, Integer> hadLaws = over.getAttached(RealmLaws.LAWS);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
			final Faction hard = realm(server, "Listmark", seat, Tempers.Temper.TYRANT), kind = realm(server, "Openmark", seat.offset(400, 0, 0), Tempers.Temper.NOBLE);
			check(helper, RealmLaws.tension(server, hard, kind) == 0.0F, "no laws, no quarrel over them");
			check(helper, !RealmLaws.tell(player, player, hard, RealmLaws.Law.RULES), "a tyrant shouldn't like the two rules");
			check(helper, !RealmLaws.tell(player, player, hard, RealmLaws.Law.ROLL), "and won't hear of it again so soon");
			RealmLaws.set(server, hard, RealmLaws.lean(hard, null));
			check(helper, RealmLaws.of(server, hard) == RealmLaws.Law.ROLL, "a tyrant should lean to the list");
			check(helper, RealmLaws.tell(player, player, kind, RealmLaws.Law.RULES) && RealmLaws.of(server, kind) == RealmLaws.Law.RULES, "a noble one should take up the two rules");
			check(helper, RealmLaws.tension(server, hard, kind) > 0.0F, "and they should be at odds");
			check(helper, RealmLaws.army(server, hard.id(), 100) == 100 + RealmLaws.CALLED_UP && RealmLaws.army(server, kind.id(), 100) == 100, "only the list calls anybody up");
			RealmLaws.answer(player, player, hard, false);
			check(helper, !RealmLaws.signed(player, hard), "they refused");
			RealmLaws.answer(player, player, hard, true);
			check(helper, RealmLaws.signed(player, hard) && !RealmLaws.signed(player, kind), "their name should be on one list");
			for (final RealmLaws.Law law : RealmLaws.Law.values()) {
				for (final String key : List.of("", "hears.", "choose.", "chosen.")) {
					check(helper, Language.getInstance().has("law.jaymoskingdoms." + key + law.key()), "no words for %s", key + law.key());
				}
			}
		} finally {
			player.discard();
			if (hadFactions == null) {
				over.removeAttached(Factions.ALL);
			} else {
				over.setAttached(Factions.ALL, hadFactions);
			}
			if (hadLaws == null) {
				over.removeAttached(RealmLaws.LAWS);
			} else {
				over.setAttached(RealmLaws.LAWS, hadLaws);
			}
		}
		helper.succeed();
	}
}
