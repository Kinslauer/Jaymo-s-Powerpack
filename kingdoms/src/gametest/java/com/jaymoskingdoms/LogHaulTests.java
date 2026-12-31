package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.world.woodland.LogCarry;
import com.jaymoskingdoms.world.woodland.LogHauls;
import java.util.ArrayList;
import java.util.List;
import net.conczin.mca.registry.EntitiesMCA;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's log-carry picks n1 and n2 (2026-12-22, {@link LogHauls}): folk carry by their trade's strength, a woodcutter carries
 * his felled tree home whole and saws it up there, a long one gets a free neighbour on its other end, and a townsperson
 * asked for a hand takes the other end and lets go when you set it down.
 */
public final class LogHaulTests {
	private static final int SIZE = 8;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A stone floor across the test's ground. */
	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	/** A fallen oak of {@code logs} logs lying from {@code x, z} toward +x, at rest. */
	private static FallingTree log(final GameTestHelper helper, final int logs, final int x, final int z) {
		final List<FallingTree.Piece> pieces = new ArrayList<>();
		for (int i = 0; i < logs; i++) {
			pieces.add(new FallingTree.Piece(Block.getId(Blocks.OAK_LOG.defaultBlockState()), 0, i, 0));
		}
		final Vec3 cut = helper.absoluteVec(new Vec3(x + 0.5, 1.5, z + 0.5)).subtract(0.5, 0.0, 0.0);
		final FallingTree tree = FallingTree.adopt(helper.getLevel(), cut, pieces, 0.0F);
		check(helper, tree != null, "the log was made");
		tree.layFlat();
		return tree;
	}

	/** What has hold of {@code v}, of the things {@link LogHauls#free} asks about (so a failure names what kept a neighbour from being asked). */
	private static String keptBy(final Villager v) {
		final StringBuilder why = new StringBuilder();
		final java.util.function.BiConsumer<Boolean, String> note = (is, what) -> {
			if (is) {
				why.append(what).append(' ');
			}
		};
		note.accept(v.isSleeping(), "asleep");
		note.accept(v.hurtTime > 0, "hurt");
		note.accept(Downed.isDowned(v), "downed");
		note.accept(Captives.bound(v), "bound");
		note.accept(LogHauls.busy(v), "a haul");
		note.accept(LogCarry.holds(v), "a log");
		note.accept(Comrades.target(v) != null, "a fight");
		note.accept(McaCompat.busy(v), "MCA");
		note.accept(McaCompat.panicking(v), "panic");
		note.accept(Frights.afraid(v.getUUID()), "fright");
		note.accept(RunForHelp.running(v), "running for help");
		note.accept(Neighbours.meeting(v), "a neighbour");
		note.accept(Overheard.inScene(v), "an overheard scene");
		note.accept(SceneMood.held(v), "a scene's mood");
		note.accept(Trespass.watching(v), "watching a trespasser");
		note.accept(Approaches.talking(v), "an approach");
		note.accept(Tag.playing(v), "tag");
		note.accept(SpotLife.busy(v), "a spot indoors");
		note.accept(SeatLife.busy(v), "a seat");
		note.accept(HearthWork.busy(v) || HearthDays.busy(v), "hearth work");
		note.accept(StreetFolk.held(v), "the street");
		note.accept(Routines.busy(v), "a routine");
		note.accept(Lumberjacks.busy(v), "lumber");
		note.accept(!Routines.idle(v), "(not idle)");
		return why.isEmpty() ? "nothing known" : why.toString().trim();
	}

	/** Where the log's two ends are, how it leans, and where {@code v} stands (in the test's place). */
	private static String ends(final GameTestHelper helper, final FallingTree tree, final Villager v) {
		final LogCarry.Place place = tree.load != null && tree.load.last != null ? tree.load.last : new LogCarry.Place(tree.position(), tree.lean(), tree.heading());
		final float[] span = LogCarry.span(tree.pieces());
		return " its ends at " + helper.relativeVec(LogCarry.pointAt(place, span[0])) + " and " + helper.relativeVec(LogCarry.pointAt(place, span[1]))
			+ ", lean " + tree.lean() + ", the neighbour at " + helper.relativeVec(v.position());
	}

	/** One of MCA's townsfolk, grown, at {@code x, z}. */
	private static Villager townsperson(final GameTestHelper helper, final int x, final int z) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(x, 1, z));
		check(helper, !v.isBaby(), "a grown townsperson");
		final Vec3 feet = helper.absoluteVec(new Vec3(x + 0.5, 1.0, z + 0.5));
		v.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		return v;
	}

	@GameTest
	public void folkCarryByTheirTrade(final GameTestHelper helper) {
		final Mob zombie = (Mob)helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 1, 2));
		zombie.setNoAi(true);
		check(helper, LogCarry.limit(zombie) == 3, "other grown folk carry as Might 20: 3 logs (got %s)", LogCarry.limit(zombie));
		final Villager woodcutter = (Villager)helper.spawn(EntityTypes.VILLAGER, new BlockPos(4, 1, 4));
		woodcutter.setNoAi(true);
		woodcutter.setVillagerData(woodcutter.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(Professions.WOODCUTTER)));
		check(helper, LogHauls.strongTrade(woodcutter), "a woodcutter's trade is a strong one");
		check(helper, LogCarry.limit(woodcutter) == 4, "woodcutters carry as Might 40: 4 logs (got %s)", LogCarry.limit(woodcutter));
		helper.succeed();
	}

	@GameTest(maxTicks = 800)
	public void aWoodcutterCarriesHisLogHomeAndSawsItUp(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 2, 1, 6);
		final Villager v = townsperson(helper, 1, 3);
		final BlockPos home = helper.absolutePos(new BlockPos(6, 1, 1));
		final List<ItemStack> got = new ArrayList<>();
		final LogHauls.Haul haul = LogHauls.haul(helper.getLevel(), v, tree, () -> home, got::add);
		check(helper, LogHauls.brainStep(v), "their brain waits while they're at it");
		final boolean[] carried = new boolean[1];
		helper.onEachTick(() -> {
			if (LogCarry.held(v) == tree) {
				carried[0] = true;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, haul.end() != LogHauls.End.LOST && haul.end() != LogHauls.End.AWAY, "the haul went wrong (%s)", haul.end());
			check(helper, haul.end() == LogHauls.End.HOME, "sawn up at home");
			check(helper, carried[0], "it was carried, not sawn where it lay");
			check(helper, !tree.isAlive(), "the log's gone, sawn up");
			final int logs = got.stream().filter(s -> s.is(Items.OAK_LOG)).mapToInt(ItemStack::getCount).sum();
			check(helper, logs == 2, "the logs they always brought (%s)", logs);
			check(helper, v.position().distanceTo(Vec3.atBottomCenterOf(home)) < LogHauls.HOME_REACH + 1.5, "by the stores (%s)", v.position());
			check(helper, !LogHauls.brainStep(v), "and back to their own ways");
		});
	}

	/**
	 * (Set well apart: which tests stand beside it changes with the order the batches run in, and it failed whenever another
	 * batch had run first, its neighbour in a panic or the haul never finished.)
	 */
	@GameTest(maxTicks = 400, padding = 40)
	public void aLongLogGetsANeighboursHand(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 7, 0, 6);
		final Villager hauler = townsperson(helper, 1, 4);
		// The nearest free neighbour within LogHauls.HELP_RANGE is the one asked. That range reaches the townsfolk of the tests
		// beside this one, who can't come through the walls between, and one caught up in something of their own is never
		// asked. So this neighbour stands nearer the log than any of them can, is kept there until asked, and the haul
		// starts (and starts again) only while they're free.
		final Villager neighbour = townsperson(helper, 3, 4);
		final Vec3 stood = neighbour.position();
		final BlockPos home = helper.absolutePos(new BlockPos(1, 1, 1));
		final LogHauls.Haul[] haul = {null};
		final int[] asked = {0};
		helper.onEachTick(() -> {
			if (!LogHauls.helping(neighbour)) {
				// (an errand of their day, taken up while they're kept here, would never be walked, and never end)
				Routines.release(helper.getLevel(), neighbour);
				neighbour.getNavigation().stop();
				neighbour.snapTo(stood.x, stood.y, stood.z, neighbour.getYRot(), neighbour.getXRot());
			}
			final LogHauls.Haul h = haul[0];
			final boolean holds = tree.load != null && tree.load.of(hauler) != null;
			if (helper.getTick() >= 395) {
				// (never came to it: everything that could say why)
				final StringBuilder near = new StringBuilder();
				for (final net.minecraft.world.entity.Entity e : helper.getLevel().getEntities(hauler, hauler.getBoundingBox().inflate(6.0))) {
					near.append(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath()).append('@').append(e.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO)).toShortString()).append("; ");
				}
				final PeopleLedger.Person row = PeopleLedger.get(helper.getLevel().getServer()).person(hauler.getUUID());
				throw helper.assertionException("no hand by tick %s: hauls begun %s, phase %s, the log liftable %s at %s, the hauler holds it %s at %s (no AI %s, asleep %s, riding %s, hurt %s, "
					+ "path done %s, walk target %s, brain held %s, ledger row %s), hands %s, asked %s, the neighbour free %s, day time %s, players %s, the neighbour is kept by: %s, near: %s",
					helper.getTick(), asked[0], h == null ? -1 : h.phase, tree.liftable(), helper.relativeVec(tree.position()), holds, helper.relativeVec(hauler.position()),
					hauler.isNoAi(), hauler.isSleeping(), hauler.isPassenger(), hauler.hurtTime, hauler.getNavigation().isDone(),
					hauler.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET).map(w -> w.getTarget().currentBlockPosition().toShortString()).orElse("none"),
					LogHauls.brainStep(hauler), row == null ? "none" : row.ties().size() + " ties",
					tree.load == null ? 0 : tree.load.hands.size(), h == null || h.help == null ? "nobody" : h.help.mob, LogHauls.free(neighbour),
					Habits.part(helper.getLevel()), helper.getLevel().getServer().getPlayerList().getPlayers().size(), keptBy(neighbour), near + ends(helper, tree, neighbour));
			}
			if (h == null) {
				if (tree.load == null && LogHauls.free(neighbour)) {
					haul[0] = LogHauls.haul(helper.getLevel(), hauler, tree, () -> home, s -> {
					});
					asked[0]++;
				}
				return;
			}
			check(helper, h.end() == LogHauls.End.GOING, "the haul gave up (%s)", h.end());
			if (!holds) {
				// (still on their way to it)
				return;
			}
			if (h.help == null) {
				// (their neighbour was caught up in something the moment they took hold, so nobody was asked: set down, and again)
				LogHauls.cancel(h);
				haul[0] = null;
				return;
			}
			check(helper, h.help.mob == neighbour, "the neighbour beside them is the one asked, not %s", h.help.mob);
			if (tree.load.hands.size() == 2) {
				check(helper, tree.load.far == null, "carried between them, not dragged");
				LogHauls.cancel(h);
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 400)
	public void aHailedHandTakesTheOtherEnd(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 6, 0, 5);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		PlayerSaveData.get(player).setEntityDataSet(true);
		final Vec3 feet = helper.absoluteVec(new Vec3(0.6, 1.0, 4.3));
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		final Villager v = townsperson(helper, 6, 1);
		check(helper, LogHauls.handOffered(player, v), "by a log, you can ask for a hand");
		check(helper, LogCarry.take(helper.getLevel(), tree, player), "you take up one end");
		check(helper, tree.load.far != null, "alone you drag it");
		check(helper, LogHauls.startHelp(helper.getLevel(), v, player, tree) != null, "they come to help");
		final long[] setDownAt = {-1L};
		helper.onEachTick(() -> {
			if (setDownAt[0] < 0L) {
				if (tree.load == null || tree.load.of(v) == null) {
					return;
				}
				check(helper, tree.load.far == null, "carried between you");
				final float[] span = LogCarry.span(tree.pieces());
				check(helper, tree.load.of(v).t == span[1], "at its far end (%s)", tree.load.of(v).t);
				// set down: their part's done
				LogCarry.letGo(helper.getLevel(), tree, player);
				setDownAt[0] = helper.getTick();
			} else if (helper.getTick() - setDownAt[0] >= 2L) {
				check(helper, !LogHauls.helping(v) && !LogCarry.holds(v), "set down, they let go too");
				helper.succeed();
			}
		});
	}
}
