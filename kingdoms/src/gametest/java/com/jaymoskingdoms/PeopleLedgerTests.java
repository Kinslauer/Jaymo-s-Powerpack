package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import org.slf4j.LoggerFactory;

/**
 * Game tests for the people ledger ({@link PeopleLedger}): nobody has a row until a player has real dealings with them,
 * a full ledger never drops a rival or a captain, and a full ledger of {@link PeopleLedger#MOST} people is cheap to move
 * on each day and to save (Andy's pick l6: the daily pass within 2 ms, a save within half a second).
 */
public final class PeopleLedgerTests {
	/** The budgets (pick l6). */
	private static final long DAILY_NANOS = 2_000_000L, SAVE_NANOS = 500_000_000L;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aRowOnlyOnceYouDealWithThem(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		final PeopleLedger ledger = PeopleLedger.get(helper.getLevel().getServer());
		check(helper, ledger.person(v.getUUID()) == null, "a villager you've never dealt with has no row");
		Recollections.remember(v, player, Recollections.Kind.GIFT, Component.empty());
		final PeopleLedger.Person p = ledger.person(v.getUUID());
		check(helper, p != null, "a gift puts them in the ledger");
		final PeopleLedger.Tie t = p.ties().get(Recollections.life(player));
		check(helper, t != null && !t.dealings().isEmpty() && t.dealings().getLast().kind().equals("gift"), "the gift is their last dealing with you");
		check(helper, !PeopleLedger.page(player, v.getUUID()).isEmpty(), "the People page says something of them");
		Recollections.remember(v, player, Recollections.Kind.STRUCK, Component.empty());
		Recollections.remember(v, player, Recollections.Kind.STRUCK, Component.empty());
		final PeopleLedger.Tie hit = ledger.person(v.getUUID()).ties().get(Recollections.life(player));
		check(helper, hit.hurts() == 1 && hit.fights() == 1, "two blows the same day are one fight and one hurt, not %s and %s", hit.fights(), hit.hurts());
		PeopleLedger.died(helper.getLevel().getServer(), v.getUUID());
		check(helper, ledger.person(v.getUUID()).dead(), "a death is marked");
		ledger.remove(v.getUUID());
		player.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void aFullLedgerKeepsItsRivals(final GameTestHelper helper) {
		final PeopleLedger ledger = PeopleLedger.blank();
		final List<UUID> rivals = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			final UUID id = UUID.randomUUID();
			rivals.add(id);
			ledger.put(id, person(i, i % 2 == 0 ? PeopleLedger.RIVAL : PeopleLedger.CAPTAIN, 0));
		}
		final UUID memorable = UUID.randomUUID();
		ledger.put(memorable, person(-1, 0, 40));
		for (int i = 0; i < PeopleLedger.MOST + 50; i++) {
			ledger.put(UUID.randomUUID(), person(i, 0, i % 3));
		}
		check(helper, ledger.size() <= PeopleLedger.MOST, "the ledger holds at most %s, not %s", PeopleLedger.MOST, ledger.size());
		for (final UUID id : rivals) {
			check(helper, ledger.person(id) != null, "a rival or captain is never dropped");
		}
		check(helper, ledger.person(memorable) != null, "the one with the most dealings is kept");
		helper.succeed();
	}

	@GameTest
	public void aFullLedgerIsCheapEachDayAndToSave(final GameTestHelper helper) throws IOException {
		final PeopleLedger ledger = PeopleLedger.blank();
		for (int i = 0; i < PeopleLedger.MOST; i++) {
			ledger.put(UUID.randomUUID(), person(i, i % 20 == 0 ? PeopleLedger.RIVAL : 0, i % 7));
		}
		check(helper, ledger.size() == PeopleLedger.MOST, "filled to %s, not %s", PeopleLedger.MOST, ledger.size());
		long daily = Long.MAX_VALUE, save = Long.MAX_VALUE;
		final Codec<PeopleLedger> codec = PeopleLedger.codec();
		for (int round = 0; round < 3; round++) {
			long start = System.nanoTime();
			ledger.daily(null, 100L + round);
			daily = Math.min(daily, System.nanoTime() - start);
			start = System.nanoTime();
			final Tag tag = codec.encodeStart(NbtOps.INSTANCE, ledger).getOrThrow();
			final CompoundTag file = new CompoundTag();
			file.put("data", tag);
			NbtIo.writeCompressed(file, new ByteArrayOutputStream());
			save = Math.min(save, System.nanoTime() - start);
		}
		LoggerFactory.getLogger("jaymoskingdoms-test").info("People ledger, {} people: daily pass {} us, save {} ms", PeopleLedger.MOST, daily / 1000,
			save / 1_000_000);
		check(helper, daily <= DAILY_NANOS, "the daily pass over %s people took %s us (budget %s)", PeopleLedger.MOST, daily / 1000, DAILY_NANOS / 1000);
		check(helper, save <= SAVE_NANOS, "saving %s people took %s ms (budget %s)", PeopleLedger.MOST, save / 1_000_000, SAVE_NANOS / 1_000_000);
		final PeopleLedger back = codec.parse(NbtOps.INSTANCE, codec.encodeStart(NbtOps.INSTANCE, ledger).getOrThrow()).getOrThrow();
		check(helper, back.size() == ledger.size(), "a saved ledger loads back whole (%s of %s)", back.size(), ledger.size());
		helper.succeed();
	}

	/** A person with two ties and a full list of dealings each, as many as a busy world would give them. */
	private static PeopleLedger.Person person(final int n, final int flags, final int fights) {
		final Map<UUID, PeopleLedger.Tie> ties = new HashMap<>();
		for (int t = 0; t < 2; t++) {
			final List<PeopleLedger.Dealing> dealt = new ArrayList<>();
			for (int d = 0; d < PeopleLedger.DEALINGS; d++) {
				dealt.add(new PeopleLedger.Dealing(d % 2 == 0 ? "trade" : "struck", n + d));
			}
			ties.put(UUID.randomUUID(), new PeopleLedger.Tie(n % 9 - 4, 0, fights, fights, 0, 0, n, n + 5, new BlockPos(n, 64, -n), "minecraft:overworld",
				List.copyOf(dealt), 0, 0, 0, 0, "", 0L));
		}
		return new PeopleLedger.Person("Person " + n, "", new BlockPos(n, 64, n), "minecraft:overworld", flags, n, -1L, Map.copyOf(ties), "SPITEFUL",
			List.of());
	}
}
