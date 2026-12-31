package com.jaymoskingdoms;

import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Quest markers (Andy, 2026-12-31: "never anything you havent already found"): a place is marked once the player's been near it
 * in this life, a person once they've been seen, and by where they were last seen ({@link QuestMarks}).
 */
public final class QuestMarksTests {
	private static final int SIZE = 8, SETTLE = 5;
	private static final String REALM = "minecraft:overworld";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Someone standing near the +z edge of a stone floor, looking to -z. */
	private static ServerPlayer player(final GameTestHelper helper) {
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		PlayerSaveData.get(player).setEntityDataSet(true);
		final Vec3 feet = helper.absoluteVec(new Vec3(3.5, 1.0, 6.5));
		player.snapTo(feet.x, feet.y, feet.z, 180.0F, 0.0F);
		return player;
	}

	/** (One of MCA's: it takes a plain villager away as it comes into the world, and puts its own there.) */
	private static Villager villager(final GameTestHelper helper, final double x) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.FEMALE_VILLAGER, new BlockPos(3, 1, 1));
		v.setNoAi(true);
		final Vec3 feet = helper.absoluteVec(new Vec3(x, 1.0, 1.5));
		v.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		return v;
	}

	private static Quest quest(final int kind, final String target, final Optional<BlockPos> pos, final Optional<UUID> other, final int progress, final UUID giver) {
		return new Quest(UUID.randomUUID().toString(), kind, "test", new Quest.Giver(giver, "Wat", -1, false, ""),
			new Quest.Objective(target, 1, progress, pos, other, "Joan", "the mill", false),
			new Quest.Reward(0, List.of(), Optional.empty(), Optional.empty(), 0, 0, 0), 0L);
	}

	private static void wall(final GameTestHelper helper, final net.minecraft.world.level.block.Block block) {
		for (int y = 1; y < 4; y++) {
			for (int x = 0; x < SIZE; x++) {
				helper.setBlock(new BlockPos(x, y, 4), block);
			}
		}
	}

	@GameTest
	public void aPlaceIsFoundOnlyOnceYouveBeenNear(final GameTestHelper helper) {
		final QuestMarks.Known known = new QuestMarks.Known(UUID.randomUUID(), Map.of(), Map.of());
		known.walk(REALM, 10, -40);
		final BlockPos stood = new BlockPos((10 << 4) + 8, 64, (-40 << 4) + 8);
		check(helper, known.found(REALM, stood), "where you stood");
		check(helper, known.found(REALM, stood.offset(60, 0, 0)) && known.found(REALM, stood.offset(0, -90, -60)), "60 blocks off, however deep");
		check(helper, !known.found(REALM, stood.offset(70, 0, 0)) && !known.found(REALM, stood.offset(50, 0, 50)), "70 blocks off");
		check(helper, !known.found("minecraft:the_nether", stood), "not in another realm");
		helper.succeed();
	}

	@GameTest
	public void whatsFoundIsKept(final GameTestHelper helper) {
		final QuestMarks.Known known = new QuestMarks.Known(UUID.randomUUID(), Map.of(), Map.of());
		known.walk(REALM, -1, -1);
		known.walk(REALM, 31, 31);
		known.walk(REALM, 5000, -7000);
		final UUID who = UUID.randomUUID();
		known.see(who, new QuestMarks.Sight(REALM, new BlockPos(1, 2, 3), 40L));
		final var saved = QuestMarks.Known.CODEC.encodeStart(JsonOps.INSTANCE, known).getOrThrow();
		final QuestMarks.Known back = QuestMarks.Known.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
		check(helper, back.life.equals(known.life), "the life");
		for (final int[] c : new int[][] {{-1, -1}, {31, 31}, {5000, -7000}}) {
			check(helper, back.found(REALM, new BlockPos((c[0] << 4) + 8, 0, (c[1] << 4) + 8)), "chunk %s %s", c[0], c[1]);
		}
		check(helper, !back.found(REALM, new BlockPos(3000, 0, 3000)), "nowhere else");
		check(helper, new QuestMarks.Sight(REALM, new BlockPos(1, 2, 3), 40L).equals(back.seen(who)), "who was seen");
		back.see(UUID.randomUUID(), new QuestMarks.Sight(REALM, BlockPos.ZERO, 41L));
		helper.succeed();
	}

	@GameTest
	public void aPlaceIsMarkedOnceFoundAndNotBefore(final GameTestHelper helper) {
		final ServerPlayer player = player(helper);
		final Quest near = quest(Quest.CHIEF, "camp:-9", Optional.of(player.blockPosition().offset(20, 0, 0)), Optional.empty(), 0, UUID.randomUUID());
		final Quest far = quest(Quest.CHIEF, "camp:-9", Optional.of(player.blockPosition().offset(3000, 0, 0)), Optional.empty(), 0, UUID.randomUUID());
		check(helper, QuestMarks.mark(player, near) == null, "nothing before you've looked about you");
		QuestMarks.look(player);
		final QuestMarks.Mark mark = QuestMarks.mark(player, near);
		check(helper, mark != null && mark.pos().equals(near.objective().pos().get()), "the camp, once found");
		check(helper, mark.name().getString().equals("The mill"), "by its name (%s)", mark.name().getString());
		check(helper, QuestMarks.mark(player, far) == null, "never the one you haven't been near");
		check(helper, QuestMarks.mark(player, quest(Quest.GATHER, "minecraft:wheat", Optional.of(player.blockPosition()), Optional.empty(), 0, UUID.randomUUID())) == null,
			"nothing for wheat");
		// a new life knows nothing of it
		player.setAttached(QuestMarks.KNOWN, new QuestMarks.Known(UUID.randomUUID(), Map.of(), Map.of()));
		check(helper, QuestMarks.mark(player, near) == null, "another life's finds don't count");
		helper.succeed();
	}

	@GameTest
	public void aPersonIsMarkedWhereYouLastSawThem(final GameTestHelper helper) {
		final ServerPlayer player = player(helper);
		// (the wall first: the game looks about for them every second too)
		wall(helper, Blocks.STONE);
		final Villager joan = villager(helper, 1.5);
		final Quest letter = quest(Quest.DELIVER, "", Optional.of(joan.blockPosition()), Optional.of(joan.getUUID()), 0, UUID.randomUUID());
		// (a new test's chunks tell of nobody in them for a tick or two)
		helper.runAfterDelay(SETTLE, () -> {
			QuestMarks.look(player);
			check(helper, QuestMarks.mark(player, letter) == null, "not through a wall");
			wall(helper, Blocks.AIR);
			player.snapTo(player.getX(), player.getY(), player.getZ(), 0.0F, 0.0F);
			QuestMarks.look(player);
			check(helper, QuestMarks.mark(player, letter) == null, "not behind your back");
			player.snapTo(player.getX(), player.getY(), player.getZ(), 180.0F, 0.0F);
			QuestMarks.look(player);
			final QuestMarks.Mark seen = QuestMarks.mark(player, letter);
			check(helper, seen != null && seen.pos().equals(joan.blockPosition()) && seen.name().getString().equals("Joan"), "where she was seen, by name");
			// she walks off behind a wall: the mark stays where she was last seen
			wall(helper, Blocks.STONE);
			final Vec3 off = helper.absoluteVec(new Vec3(6.5, 1.0, 1.5));
			joan.snapTo(off.x, off.y, off.z, 0.0F, 0.0F);
			player.setAttached(Quests.LOG, List.of(letter));
			QuestMarks.look(player);
			check(helper, seen.equals(QuestMarks.mark(player, letter)), "it doesn't follow her unseen");
			wall(helper, Blocks.AIR);
			QuestMarks.look(player);
			check(helper, QuestMarks.mark(player, letter).pos().equals(joan.blockPosition()), "it moves once she's seen again");
			player.removeAttached(Quests.LOG);
			helper.succeed();
		});
	}

	@GameTest
	public void aDoneQuestMarksItsGiver(final GameTestHelper helper) {
		final ServerPlayer player = player(helper);
		final Villager giver = villager(helper, 3.5);
		final Quest done = quest(Quest.CHIEF, "camp:-9", Optional.of(player.blockPosition()), Optional.empty(), 1, giver.getUUID());
		// (a new test's chunks tell of nobody in them for a tick or two)
		helper.runAfterDelay(SETTLE, () -> {
			QuestMarks.look(player);
			final QuestMarks.Mark mark = QuestMarks.mark(player, done);
			check(helper, mark != null && mark.pos().equals(giver.blockPosition()) && mark.name().getString().equals("Wat"), "back to whoever gave it");
			helper.succeed();
		});
	}

	@GameTest
	public void onlyTheGuidedHourMarksWhatIsntFound(final GameTestHelper helper) {
		final Quest guided = new Quest("tale:x", Quest.TALE, "tale:the_first_hour", new Quest.Giver(UUID.randomUUID(), "Maren", -1, false, ""),
			new Quest.Objective("go", 1, 0, Optional.empty(), Optional.empty(), "", "", false),
			new Quest.Reward(0, List.of(), Optional.empty(), Optional.empty(), 0, 0, 0), 0L);
		check(helper, Tales.guided(guided), "the guided first hour");
		int n = 0;
		for (final Tale tale : Tale.all()) {
			n += Tale.flag(tale.json, "guided") ? 1 : 0;
		}
		check(helper, n == 1, "and no other tale (%s)", n);
		helper.succeed();
	}

	@GameTest
	public void theMarksComeThroughWhole(final GameTestHelper helper) {
		final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		final QuestMarks.Marks marks = new QuestMarks.Marks(List.of(new QuestMarks.Mark("a", Component.literal("The mill"), new BlockPos(-5, 70, 9), REALM)));
		QuestMarks.Marks.CODEC.encode(buf, marks);
		check(helper, QuestMarks.Marks.CODEC.decode(buf).equals(marks) && buf.readableBytes() == 0, "the marks");
		helper.succeed();
	}
}
