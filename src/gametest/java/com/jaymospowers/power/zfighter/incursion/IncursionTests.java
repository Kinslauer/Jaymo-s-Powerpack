package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/** The world an incursion brings: where its clock puts it, that two at most fall at a time and each has its own end, and what beats it. */
public final class IncursionTests {
	private static final int[] WORLDS = {SpaceFlight.HOME, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER,
		ZFighterSpace.VERDANT, ZFighterSpace.SOLMERE};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void hangsItsGapOffTheWorldItFallsOn(final GameTestHelper helper) {
		for (final int world : WORLDS) {
			for (final double gap : new double[] {Incursion.FAR, Incursion.CLOSING, 0.0}) {
				final Incursion.State state = new Incursion.State(world, 0, gap, Incursion.MOST_TURN, 0.0F, 0.0F);
				final Vec3 centre = Incursion.centre(state), target = SpaceFlight.centre(world);
				check(helper, centre != null && target != null, "world %s should have a place in deep space", world);
				final double off = centre.distanceTo(target) - SpaceFlight.size(world) - state.radius();
				check(helper, Math.abs(off - state.off()) < 0.01, "over world %s it should hang %s off, hangs %s", world, state.off(), off);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void growsAndClosesIn(final GameTestHelper helper) {
		final Incursion.State far = new Incursion.State(ZFighterSpace.GLACIA, 1, Incursion.FAR, 0.0, 0.0F, 0.0F), near = far.at(20.0);
		check(helper, far.what() == Incursion.Kind.DEAD, "kind 1 should be a dead world");
		check(helper, !far.closing() && near.closing(), "it should close in only on the second half of its way");
		check(helper, Incursion.halfWidth(near) > 10.0 * Incursion.halfWidth(far), "it should fill far more of the sky near than far: %s and %s",
			Incursion.halfWidth(near), Incursion.halfWidth(far));
		check(helper, Math.abs(Incursion.PACE * Incursion.TICKS - Incursion.FAR) < 0.01, "it should come all its way in its time");
		helper.succeed();
	}

	@GameTest
	public void hangsBackThenRushesIn(final GameTestHelper helper) {
		final Incursion.State far = new Incursion.State(SpaceFlight.HOME, 0, Incursion.FAR, 0.0, 0.0F, 0.0F);
		check(helper, far.off() == Incursion.FAR && far.at(0.0).off() == 0.0, "it should start as far off as ever and still get here");
		check(helper, far.at(Incursion.CLOSING).off() > Incursion.FAR * 0.8, "half its time gone it should have come less than a fifth, is %s off", far.at(Incursion.CLOSING).off());
		check(helper, far.at(Incursion.CLOSING).near() == 0.5F && far.at(Incursion.CLOSING).closing(), "its pull should go by the clock as it did");
		double was = Incursion.FAR;
		for (int i = 1; i <= 100; i++) {
			final double off = far.at(Incursion.FAR * (1.0 - i / 100.0)).off();
			check(helper, off < was, "it should never fall back: %s then %s", was, off);
			was = off;
		}
		check(helper, Incursion.halfWidth(far.at(Incursion.FAR * 0.01)) > 2.5 * Incursion.halfWidth(far.at(Incursion.FAR * 0.1)), "in its last minutes it should fill the sky");
		helper.succeed();
	}

	@GameTest
	public void isMetAtItsFace(final GameTestHelper helper) {
		final Vec3 centre = new Vec3(100.0, 0.0, 0.0);
		final Vec3 at = Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(80.0, 0.0, 0.0));
		check(helper, at != null && at.distanceTo(new Vec3(60.0, 0.0, 0.0)) < 1.0E-6, "it should be met at its near face, at 60, was at %s", at);
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(50.0, 0.0, 0.0)) == null, "a way that stops short shouldn't meet it");
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(0.0, 200.0, 0.0)) == null, "a way past it shouldn't meet it");
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(-80.0, 0.0, 0.0)) == null, "a way off from it shouldn't meet it");
		helper.succeed();
	}

	@GameTest
	public void hasACityToComeDownOn(final GameTestHelper helper) {
		// (the test server has only its Overworld, so the city is raised there, far off from the other tests)
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		for (final int side : new int[] {0, Landing.APART}) {
			for (final int[] chunk : new int[][] {{0, 0}, {2, 1}}) {
				final int x = Landing.APART + chunk[0], z = side + chunk[1];
				level.getChunk(x, z);
				new FallingWorldFeature().place(level, level.getChunkSource().getGenerator(), level.getRandom(), new net.minecraft.core.BlockPos(x * 16, 0, z * 16));
			}
			final net.minecraft.core.BlockPos heart = Landing.heart(Landing.APART, side);
			check(helper, !level.getBlockState(heart.atY(Landing.FLOOR)).isAir(), "there should be ground under the heart at %s", heart);
			check(helper, level.getBlockState(heart).isAir(), "nothing should stand where the heart goes, at %s", heart);
			int built = 0;
			for (final net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed((Landing.APART + 2) * 16, Landing.FLOOR + 1, (side + 1) * 16,
				(Landing.APART + 2) * 16 + 15, Landing.FLOOR + 8, (side + 1) * 16 + 15)) {
				built += level.getBlockState(pos).isAir() ? 0 : 1;
			}
			check(helper, built > 20, "something should be built two streets off, only %s blocks are", built);
		}
		helper.succeed();
	}

	@GameTest
	public void opensItsHeartOnceItsChampionsFall(final GameTestHelper helper) {
		check(helper, !Landing.Site.FIRST.open(), "a fresh heart should be sealed");
		check(helper, !new Landing.Site(1, true, 7, 3).open(), "one champion left should keep it sealed");
		check(helper, new Landing.Site(1, true, 7, 7).open(), "it should open once all three are down");
		helper.succeed();
	}

	@GameTest
	public void starGunWearsAndMends(final GameTestHelper helper) {
		final StarGun.Gun gun = new StarGun.Gun(net.minecraft.core.BlockPos.ZERO, 1, StarGun.WHOLE, java.util.Optional.empty(), false);
		check(helper, gun.fires() && !gun.shot().fires(), "it should fire what's in it and then stop");
		check(helper, !gun.hurt(500.0F).fires(), "a broken gun shouldn't fire");
		check(helper, gun.hurt(500.0F).hurt(-500.0F).hull() == StarGun.WHOLE, "it should mend to whole and no further");
		helper.succeed();
	}

	@GameTest
	public void raidersCanBeMade(final GameTestHelper helper) {
		final RaidBomber bomber = new RaidBomber(Raids.BOMBER, helper.getLevel());
		check(helper, bomber.getHealth() > 20.0F, "a bomber should have its hull, has %s", bomber.getHealth());
		for (final Incursion.Kind kind : Incursion.Kind.values()) {
			check(helper, Landing.soldier(helper.getLevel(), kind, 0.0, 64.0, 0.0) != null, "a %s world should have soldiers", kind);
		}
		helper.succeed();
	}

	@GameTest
	public void theyWinSometimesByThemselves(final GameTestHelper helper) {
		final float two = Answer.chance(2, false, 0.0F);
		check(helper, two > 0.2F && two < 0.32F, "two of them alone should win about one time in four, not %s", two);
		check(helper, Answer.chance(4, false, 0.0F) > two && Answer.chance(2, true, 0.0F) > two && Answer.chance(2, false, 0.5F) > two, "more of them, the Solmeri and help should each better it");
		check(helper, Answer.chance(4, true, 1.0F) <= Answer.MOST, "it should never be sure");
		check(helper, !Comings.worlds(helper.getLevel().getServer()).contains(ZFighterSpace.MAW), "nothing should fall on the Maw");
		helper.succeed();
	}

	@GameTest
	public void theirPullGrowsByStages(final GameTestHelper helper) {
		Upfall.Stage was = null;
		for (int i = 0; i <= 100; i++) {
			final Upfall.Stage stage = Upfall.Stage.at(i / 100.0F);
			check(helper, was == null || stage.ordinal() == was.ordinal() || stage.ordinal() == was.ordinal() + 1, "at %s%% it should go one stage at a time, from %s to %s", i, was, stage);
			was = stage;
		}
		check(helper, Upfall.Stage.at(0.0F) == Upfall.Stage.DROPS && was == Upfall.Stage.SURGES, "it should begin with drops and end with surges");
		final Upfall.Pull pull = new Upfall.Pull(0.625F, 1.0F);
		check(helper, pull.stage() == Upfall.Stage.GATHERING && Math.abs(pull.into(Upfall.Stage.GATHERING) - 0.5F) < 0.01F, "it should be half through the third day, is %s", pull.into(Upfall.Stage.GATHERING));
		check(helper, pull.into(Upfall.Stage.FOLK) == 0.0F && pull.into(Upfall.Stage.LEAVES) == 1.0F, "days gone should be whole and days to come nothing");
		helper.succeed();
	}

	@GameTest
	public void theirPullLetsGoAsItEnds(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerLevel level = helper.getLevel().getServer().overworld();
		final Incursion.State state = new Incursion.State(SpaceFlight.HOME, 0, Incursion.FAR * 0.3, 0.0, 0.0F, 0.0F);
		try {
			Upfall.over(state, false);
			final Upfall.Pull gentle = Upfall.on(level);
			check(helper, gentle != null && gentle.left() > 0.9F && gentle.has(Upfall.Stage.GATHERING), "pushed away, it should let go gently, was %s", gentle);
			for (int i = 0; i < Upfall.SETTLE; i++) {
				Upfall.tick(level.getServer());
			}
			check(helper, Upfall.on(level) == null, "it should have let go by then");
			Upfall.over(state, true);
			check(helper, Upfall.on(level) == null, "broken, it should let go at once");
		} finally {
			Upfall.forget();
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void liftsByWeightLightestFirst(final GameTestHelper helper) {
		helper.setBlock(4, 0, 4, net.minecraft.world.level.block.Blocks.STONE);
		final var chicken = helper.spawn(net.minecraft.world.entity.EntityTypes.CHICKEN, new Vec3(4.5, 1.0, 4.5), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		final var sheep = helper.spawn(net.minecraft.world.entity.EntityTypes.SHEEP, new Vec3(4.5, 1.0, 4.5), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		final var feather = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), chicken.getX(), chicken.getY(), chicken.getZ(),
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.FEATHER));
		final var anvil = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), chicken.getX(), chicken.getY(), chicken.getZ(),
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ANVIL));
		for (final net.minecraft.world.entity.Entity entity : new net.minecraft.world.entity.Entity[] {chicken, sheep, feather, anvil}) {
			entity.setOnGround(true);
		}
		final Upfall.Pull first = new Upfall.Pull(0.1F, 1.0F), second = new Upfall.Pull(0.3F, 1.0F), third = new Upfall.Pull(0.74F, 1.0F), last = new Upfall.Pull(1.0F, 1.0F);
		check(helper, !Adrift.carries(feather, first), "a feather shouldn't lift on the first day");
		check(helper, Adrift.carries(feather, second), "a feather should lift on the second day");
		check(helper, !Adrift.carries(chicken, second) && !Adrift.carries(anvil, second), "a chicken or an anvil shouldn't yet");
		check(helper, Adrift.carries(chicken, third), "a chicken should lift by the end of the third day");
		check(helper, !Adrift.carries(sheep, last), "a sheep should never lift");
		check(helper, Adrift.hangs(chicken, last) > Adrift.hangs(chicken, third), "it should hang higher as the world comes nearer");
		check(helper, Adrift.hangs(feather, last) <= Adrift.REACH, "dropped things should stay in reach");
		sheep.discard();
		anvil.discard();
		feather.discard();
		// up it goes, and down again once let go of
		final double from = chicken.getY();
		Adrift.lift(chicken);
		helper.onEachTick(() -> {
			if (chicken.isNoGravity()) {
				Adrift.steer(helper.getLevel(), chicken, last, java.util.List.of(chicken));
			}
		});
		helper.runAfterDelay(60, () -> {
			check(helper, chicken.getY() > from + 1.0, "the chicken should be well up, is %s over where it stood", chicken.getY() - from);
			Adrift.drop(chicken);
			check(helper, !chicken.isNoGravity() && !chicken.entityTags().contains(Adrift.TAG), "let go of, its weight should be back");
			helper.succeed();
		});
	}

	@GameTest
	public void youGetLighterFromTheThirdDay(final GameTestHelper helper) {
		check(helper, Footing.lighter(new Upfall.Pull(0.5F, 1.0F)) == 0.0, "the third day should begin with all your weight");
		double last = 0.0;
		for (final float near : new float[] {0.6F, 0.74F, 0.85F, 0.94F}) {
			final double off = Footing.lighter(new Upfall.Pull(near, 1.0F));
			check(helper, off > last && off < 1.0, "at %s you should be lighter than before but still weigh something, it was %s then %s", near, last, off);
			last = off;
		}
		check(helper, Math.abs(Footing.lighter(new Upfall.Pull(0.94F, 0.5F)) - last / 2.0) < 1.0E-6, "half let go of, half your weight should be back");
		check(helper, !Footing.surging(new Upfall.Pull(1.0F, 1.0F)), "it shouldn't surge with no world falling");
		helper.succeed();
	}

	@GameTest
	public void groundTearsLooseAndLiesWhereItFalls(final GameTestHelper helper) {
		final java.util.List<net.minecraft.core.BlockPos> patch = new java.util.ArrayList<>();
		for (int x = 2; x < 5; x++) {
			for (int z = 2; z < 5; z++) {
				helper.setBlock(x, 1, z, net.minecraft.world.level.block.Blocks.STONE);
				helper.setBlock(x, 2, z, net.minecraft.world.level.block.Blocks.DIRT);
				patch.add(helper.absolutePos(new net.minecraft.core.BlockPos(x, 2, z)));
			}
		}
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final Clump clump = Upheaval.take(level, patch, patch.get(4));
		check(helper, clump.pieces().size() == 9, "all nine should have come up, was %s", clump.pieces().size());
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, 3, 2, 3);
		// one more runs into it, and sticks on beside the rest
		final Clump other = Clump.of(level, java.util.List.of(new com.jaymospowers.core.BlockCluster.Piece(
			net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()), 0, 0, 0)), clump.position().add(0.0, 3.0, 0.0));
		clump.join(level, other);
		check(helper, clump.pieces().size() == 10 && other.isRemoved(), "the two should be one, of ten, not %s", clump.pieces().size());
		check(helper, clump.pieces().stream().map(p -> new net.minecraft.core.BlockPos(p.x(), p.y(), p.z())).distinct().count() == 10, "no two of its blocks should share a place");
		clump.land(level, 0.0);
		check(helper, clump.isRemoved(), "it should be gone once it has come down");
		int laid = 0;
		for (int x = 1; x < 6; x++) {
			for (int y = 2; y < 6; y++) {
				for (int z = 1; z < 6; z++) {
					laid += helper.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).is(net.minecraft.world.level.block.Blocks.DIRT) ? 1 : 0;
				}
			}
		}
		check(helper, laid == 10, "all ten should lie there again, %s do", laid);
		helper.succeed();
	}

	@GameTest
	public void globesRunTogetherAndBurst(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		helper.setBlock(3, 1, 3, net.minecraft.world.level.block.Blocks.NETHERRACK);
		helper.setBlock(3, 2, 3, net.minecraft.world.level.block.Blocks.FIRE);
		final Vec3 at = helper.absoluteVec(new Vec3(3.5, 3.0, 3.5));
		final Globe one = Globe.of(level, at, 0.3F), two = Globe.of(level, at.add(0.4, 0.0, 0.0), 0.3F);
		one.join(two);
		check(helper, two.isRemoved() && Math.abs(one.size() - Globe.joined(0.3F, 0.3F)) < 1.0E-4F, "the two should be one with all the water of both, is %s", one.size());
		check(helper, one.getBbWidth() > 0.0F && one.getBoundingBox().getXsize() > 0.7, "its box should have grown with it, is %s", one.getBoundingBox());
		one.burst(level);
		check(helper, one.isRemoved(), "burst, it should be gone");
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, 3, 2, 3);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void peopleGoUpAndGetTheirWeightBack(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, net.minecraft.world.level.block.Blocks.STONE);
			}
		}
		final var villager = helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new Vec3(4.0, 1.0, 4.0), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		Swept.take(helper.getLevel(), villager, helper.getLevel().getServer().getTickCount());
		check(helper, villager.isNoGravity(), "with nothing to hold on to, they should be off the ground");
		// (no world is falling here, so it loses them at once, as it does when one is broken)
		helper.runAfterDelay(30, () -> {
			check(helper, villager.isAlive() && !villager.isNoGravity(), "it should have let go of them by now");
			helper.succeed();
		});
	}

	@GameTest
	public void isBeatenOrLands(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		Incursion.end(server);
		try {
			check(helper, Incursion.centre(Incursion.state(server)) == null, "nothing should be falling to begin with");
			check(helper, Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.LIVING), "one should come over Rustfall");
			// blasts break it and beams push it away, each by its own count
			final float all = Blows.among(server);
			Blows.crack(server, ZFighterSpace.RUSTFALL, null, Blows.BREAK * all * 0.5F);
			check(helper, Math.abs(Incursion.state(server).cracked() - 0.5F) < 0.01F, "half the blasts should break it half way, not %s", Incursion.state(server).cracked());
			Blows.crack(server, ZFighterSpace.RUSTFALL, null, Blows.BREAK * all * 0.6F);
			check(helper, !Incursion.state(server).on(), "all the blasts should break it");
			check(helper, Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD), "another should come once the first is gone");
			Incursion.set(server, Incursion.state(server).at(500.0));
			Blows.push(server, ZFighterSpace.GLACIA, null, Blows.PUSH * all * 0.5F);
			check(helper, Incursion.state(server).pushed() > 0.49F && Incursion.state(server).gap() > 500.0, "a push should count and throw it back");
			Blows.push(server, ZFighterSpace.GLACIA, null, Blows.PUSH * all * 0.6F);
			check(helper, !Incursion.state(server).on(), "all the pushing should send it away");
			// nobody stops this one
			check(helper, Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING), "another should come");
			Endings.struck(server, Incursion.state(server));
			check(helper, LostWorlds.is(server, ZFighterSpace.CINDER) && LostWorlds.gone(server, "cinder"), "Cinder should be gone");
			check(helper, !LostWorlds.is(server, ZFighterSpace.GLACIA), "Glacia should still be there");
			check(helper, !Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING), "nothing should fall on a world that's gone");
		} finally {
			LostWorlds.restore(server);
			Incursion.end(server);
		}
		check(helper, !Incursion.state(server).on(), "it should be gone once ended");
		helper.succeed();
	}

	@GameTest
	public void onlyALateBreakComesDown(final GameTestHelper helper) {
		final Incursion.State far = new Incursion.State(SpaceFlight.HOME, 0, Incursion.CLOSING, 0.0, 0.0F, 0.0F);
		check(helper, Endings.late(far) < 0.0F, "broken half way it should be only star metal");
		check(helper, Math.abs(Endings.late(far.at(0.0)) - 1.0F) < 1.0E-4F, "broken as it touches it should be as late as it gets, not %s", Endings.late(far.at(0.0)));
		check(helper, Blows.PUSH / Blows.EASIER < 1800.0F, "a plain beam should push it away in under a minute and a half");
		helper.succeed();
	}

	@GameTest
	public void theHeatComesInTheLastSecondsOnly(final GameTestHelper helper) {
		final Incursion.State state = new Incursion.State(SpaceFlight.HOME, 0, Incursion.FAR, 0.0, 0.0F, 0.0F);
		check(helper, !Scorch.met(state) && !Scorch.met(state.at(Incursion.PACE * 260)) && Scorch.met(state.at(Incursion.PACE * 180)) && !Scorch.met(Incursion.State.QUIET), "only in its last ten seconds should it burn");
		check(helper, Scorch.burns(net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()) && !Scorch.burns(net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()), "what grows should catch, and roofs not by themselves");
		helper.succeed();
	}

	/** The moon goes toward the falling world, never past it or at a bound, and the drawing puts it where it's reckoned to be. */
	@GameTest
	public void theMoonIsDrawnOffItsWay(final GameTestHelper helper) {
		final Vec3 toward = Incursion.sky(new Incursion.State(SpaceFlight.HOME, 0, 100.0, 0.3, 0.0F, 0.0F));
		Vec3 last = null;
		double most = 0.0;
		for (int degrees = 0; degrees <= 360; degrees++) {
			final double angle = Math.toRadians(degrees);
			final Vec3 moon = MoonDrift.at(angle), seen = MoonDrift.drawn(moon, toward, 1.0);
			check(helper, MoonDrift.drawn(moon, toward, 0.0) == moon, "it should keep its place with nothing falling");
			check(helper, seen.dot(toward) >= moon.dot(toward) - 1.0E-6, "at %s it should be nearer the falling world, not farther", degrees);
			check(helper, last == null || last.dot(seen) > Math.cos(Math.toRadians(4.0)), "at %s it shouldn't bound over the sky", degrees);
			most = Math.max(most, Math.acos(Math.min(1.0, moon.dot(seen))));
			last = seen;
			final double[] own = MoonDrift.inDrawing(moon, angle);
			check(helper, Math.abs(own[0]) < 1.0E-6 && Math.abs(own[1] - 1.0) < 1.0E-6 && Math.abs(own[2]) < 1.0E-6, "in its place it should be drawn where it always is, at %s", degrees);
		}
		check(helper, most > MoonDrift.MOST * 0.9, "at its most it should be well off its way, not %s", most);
		check(helper, MoonDrift.share(Incursion.State.QUIET) == 0.0F, "and only while a world falls");
		helper.succeed();
	}

	@GameTest
	public void aMineOnlyBuysSeconds(final GameTestHelper helper) {
		check(helper, Impact.late(0.0, 0.0) == 0, "under a roof at the middle of it the blow should come at once");
		check(helper, Impact.late(60.0, 0.0) > 20 && Impact.late(60.0, 0.0) < 80, "sixty blocks down should buy a few seconds, not %s ticks", Impact.late(60.0, 0.0));
		check(helper, Impact.late(120.0, 0.0) > Impact.late(60.0, 0.0) && Impact.late(60.0, 3000.0) > Impact.late(60.0, 0.0), "deeper and farther should each buy more");
		check(helper, Impact.late(1.0E6, 1.0E6) == Impact.LATEST, "but it should always get there");
		helper.succeed();
	}

	@GameTest
	public void isRememberedAfterItEnds(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final java.util.UUID broke = java.util.UUID.randomUUID(), pushed = java.util.UUID.randomUUID();
		keeping(server, () -> {
			Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING);
			Aftermath.breaks(server, SpaceFlight.HOME, broke, 0.6F);
			Aftermath.breaks(server, SpaceFlight.HOME, pushed, 0.01F);
			Endings.broken(server, Incursion.state(server));
			final int[] word = Aftermath.word(server);
			check(helper, word.length == 14 && word[4] == Aftermath.BROKEN && word[5] == SpaceFlight.HOME && word[6] == 0 && word[7] == 0 && word[12] == 0 && word[13] == 0,
				"it should say a living world was broken over the Overworld just now, says %s", java.util.Arrays.toString(word));
			check(helper, Aftermath.hand(server, broke) && !Aftermath.hand(server, pushed), "whoever broke it had a hand in it, and somebody who barely scratched it didn't");
		});
		helper.succeed();
	}

	@GameTest
	public void theLineComesDownAsItNears(final GameTestHelper helper) {
		final double first = Crossing.over(Upfall.Stage.FOLK.from()), middle = Crossing.over((Upfall.Stage.FOLK.from() + 1.0F) / 2.0F), last = Crossing.over(1.0F);
		check(helper, first == Crossing.HIGH && last == Crossing.LOW && middle < first && middle > last, "the line should come down from %s to %s, went %s, %s, %s",
			Crossing.HIGH, Crossing.LOW, first, middle, last);
		helper.succeed();
	}

	@GameTest
	public void worldsAreMendedOneAtATime(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Integer was = server.overworld().getAttached(LostWorlds.LOST);
		final Boolean seen = server.overworld().getAttached(Orchestrator.SEEN);
		server.overworld().setAttached(LostWorlds.LOST, 1 << ZFighterSpace.GLACIA | 1 << ZFighterSpace.CINDER);
		server.overworld().setAttached(Orchestrator.SEEN, true);
		final int lost = Orchestrator.known(server);
		LostWorlds.mend(server);
		final int one = Integer.bitCount(LostWorlds.all(server));
		LostWorlds.mend(server);
		final int none = LostWorlds.all(server), past = Orchestrator.known(server);
		if (was == null) {
			server.overworld().removeAttached(LostWorlds.LOST);
		} else {
			server.overworld().setAttached(LostWorlds.LOST, was);
		}
		if (seen == null) {
			server.overworld().removeAttached(Orchestrator.SEEN);
		} else {
			server.overworld().setAttached(Orchestrator.SEEN, seen);
		}
		check(helper, lost == Orchestrator.LOST && one == 1 && none == 0 && past == Orchestrator.PAST,
			"two lost should be mended one at a time and then be past, was %s, %s, %s, %s", lost, one, none, past);
		helper.succeed();
	}

	@GameTest
	public void groundComesUpWhereItsMade(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, net.minecraft.world.level.block.Blocks.DIRT);
				helper.setBlock(x, 1, z, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
			}
		}
		check(helper, WorldPower.raise(helper.getLevel(), helper.absolutePos(new net.minecraft.core.BlockPos(4, 2, 4))), "the ground should come up");
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.DIRT, 4, 3, 4);
		int grass = 0;
		for (int y = 4; y < 8; y++) {
			grass += helper.getBlockState(new net.minecraft.core.BlockPos(4, y, 4)).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) ? 1 : 0;
		}
		check(helper, grass == 1, "its own grass should be on top, %s blocks are", grass);
		helper.succeed();
	}

	/** What the Gatekeeper took rises for whoever killed him, goes to them and nobody else, and gives them both sides of the power. */
	@GameTest(maxTicks = 160)
	public void portionGoesToWhoeverKilledHim(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer killer = helper.makeMockServerPlayerInLevel(), other = helper.makeMockServerPlayerInLevel();
		final Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
		killer.teleportTo(at.x, at.y, at.z);
		other.teleportTo(at.x + 1.0, at.y, at.z);
		final PatronPortion.Loose loose = PatronPortion.rises(killer);
		loose.playerTouch(killer);
		check(helper, !WorldPower.has(killer), "it can't be had while it's still rising");
		loose.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 1000.0F);
		check(helper, !loose.isRemoved(), "nothing should harm it");
		helper.runAfterDelay(60, () -> {
			if (!loose.isRemoved()) {
				loose.playerTouch(other);
				check(helper, !WorldPower.has(other) && !loose.isRemoved(), "it's only for whoever killed him");
				loose.playerTouch(killer);
			}
			check(helper, WorldPower.has(killer) && loose.isRemoved(), "whoever killed him should have the power, has it: %s, still lying there: %s", WorldPower.has(killer), !loose.isRemoved());
			check(helper, !WorldPower.has(other), "nobody else should have it");
			killer.discard();
			other.discard();
			helper.succeed();
		});
	}

	/** What a test may have changed of how they come, put back afterwards. */
	private static void keeping(final MinecraftServer server, final Runnable test) {
		final net.minecraft.server.level.ServerLevel home = server.overworld();
		final Pace.Count count = home.getAttached(Pace.COUNT);
		final Integer due = home.getAttached(Comings.DUE), lost = home.getAttached(LostWorlds.LOST);
		final Boolean gone = home.getAttached(Orchestrator.GONE), seen = home.getAttached(Orchestrator.SEEN);
		final Aftermath.Last last = home.getAttached(Aftermath.LAST), ours = home.getAttached(Aftermath.OURS);
		final Integer second = home.getAttached(Comings.SECOND);
		final Boolean sudden = home.getAttached(Comings.SUDDEN);
		final Footprint.State foot = home.getAttached(Footprint.STATE);
		final LastIncursion.State lastIncursion = home.getAttached(LastIncursion.STATE);
		Incursion.end(server);
		try {
			home.removeAttached(Survivor.GRUDGES);
			home.removeAttached(Pace.COUNT);
			home.removeAttached(LostWorlds.LOST);
			home.removeAttached(Orchestrator.GONE);
			home.removeAttached(Orchestrator.SEEN);
			home.removeAttached(Aftermath.OURS);
			home.removeAttached(Comings.SECOND);
			home.removeAttached(Comings.SUDDEN);
			home.removeAttached(Footprint.STATE);
			home.removeAttached(LastIncursion.STATE);
			test.run();
		} finally {
			Incursion.end(server);
			back(home, Pace.COUNT, count);
			back(home, Comings.DUE, due);
			back(home, LostWorlds.LOST, lost);
			back(home, Orchestrator.GONE, gone);
			back(home, Orchestrator.SEEN, seen);
			back(home, Aftermath.LAST, last);
			back(home, Aftermath.OURS, ours);
			back(home, Comings.SECOND, second);
			back(home, Comings.SUDDEN, sudden);
			back(home, Footprint.STATE, foot);
			back(home, LastIncursion.STATE, lastIncursion);
		}
	}

	private static <T> void back(final net.minecraft.server.level.ServerLevel level, final net.fabricmc.fabric.api.attachment.v1.AttachmentType<T> type, final T was) {
		if (was == null) {
			level.removeAttached(type);
		} else {
			level.setAttached(type, was);
		}
	}

	@GameTest
	public void theyComeSoonerForEachThatLands(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		keeping(server, () -> {
			check(helper, Pace.wait(server) == 40, "it should begin at 40 days, is %s", Pace.wait(server));
			server.overworld().setAttached(Comings.DUE, 400_000);
			Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING);
			Endings.struck(server, Incursion.state(server));
			check(helper, Pace.wait(server) == 30 && Incursion.due(server) == 300_000, "one landing should leave three quarters of the wait, and of what's left of it: %s days, %s ticks", Pace.wait(server), Incursion.due(server));
			for (int i = 0; i < 20; i++) {
				Pace.landed(server, ZFighterSpace.CINDER);
			}
			check(helper, Pace.wait(server) == Pace.SHORTEST, "it should never be shorter than %s days, is %s", Pace.SHORTEST, Pace.wait(server));
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
			final int short_ = Pace.wait(server);
			Endings.pushedAway(server, Incursion.state(server));
			check(helper, Pace.wait(server) > short_, "stopping one should win some of it back, was %s, is %s", short_, Pace.wait(server));
			for (int i = 0; i < 20; i++) {
				Pace.stopped(server);
			}
			check(helper, Pace.wait(server) == Pace.LONGEST, "and never more than there was, is %s", Pace.wait(server));
			final int due = Incursion.due(server);
			Pace.changing(server, () -> server.overworld().setAttached(Orchestrator.GONE, true));
			check(helper, Pace.wait(server) == 80 && Incursion.due(server) == due * 2, "with him dead it should be twice as long: %s days, %s then %s ticks", Pace.wait(server), due, Incursion.due(server));
		});
		helper.succeed();
	}

	@GameTest
	public void someComeWithNoWarningButNeverTheFirst(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(7L);
		keeping(server, () -> {
			for (int i = 0; i < 400; i++) {
				check(helper, !Pace.sudden(server, random), "the first should always give its warning");
			}
			Pace.came(server);
			int sudden = 0;
			for (int i = 0; i < 4000; i++) {
				sudden += Pace.sudden(server, random) ? 1 : 0;
			}
			check(helper, sudden > 400 && sudden < 600, "about one in eight should come suddenly, %s of 4000 did", sudden);
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING);
			Incursion.unwarned(server, ZFighterSpace.GLACIA);
			final double left = Incursion.state(server).gap() / Incursion.PACE;
			check(helper, !Incursion.state(server).closing() && left > 48_000 && left < 48_100, "it should have two days left and be about to close in, has %s ticks", left);
		});
		helper.succeed();
	}

	@GameTest
	public void whoeverCountsTheStarsCanTell(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerLevel home = server.overworld();
		keeping(server, () -> {
			home.setAttached(Comings.DUE, Comings.SIGNS + 1);
			check(helper, !SkyWatch.signs(server) && !home.hasAttached(Comings.SUDDEN), "there should be nothing to see so long before");
			home.setAttached(Comings.DUE, Comings.SIGNS - 1);
			check(helper, SkyWatch.signs(server), "the first should always be seen coming");
			home.setAttached(Comings.SUDDEN, true);
			check(helper, !SkyWatch.signs(server), "one that nobody sees in time shouldn't");
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING);
			final int[][] falls = SkyWatch.falls(server);
			check(helper, falls.length == 1 && SkyWatch.ours(falls[0][0]) && !SkyWatch.ours(com.jaymospowers.power.zfighter.farshore.ShoreWorld.HALFDAY.dest()) && falls[0][0] == ZFighterSpace.GLACIA && falls[0][2] == 1 && Math.abs(falls[0][3] - Incursion.TICKS) < 40,
				"it should be seen over Glacia with four days left, is %s", java.util.Arrays.deepToString(falls));
			home.setAttached(Comings.SUDDEN, false);
			check(helper, !SkyWatch.signs(server), "with one falling, nobody looks for the next");
		});
		check(helper, SkyWatch.smudges().length == 3 && SkyWatch.star(server).length == 0, "three smudges, and no star that hums");
		helper.succeed();
	}

	@GameTest
	public void starsGoOutWithTheWorlds(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		keeping(server, () -> {
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
			Endings.broken(server, Incursion.state(server));
			check(helper, Pace.out(server) == 0, "a dead world broken should take no stars");
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING);
			Endings.broken(server, Incursion.state(server));
			check(helper, Pace.out(server) == 1, "a living one should, %s are out", Pace.out(server));
			Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.DEAD);
			Endings.struck(server, Incursion.state(server));
			check(helper, Pace.out(server) == 2, "so should one of ours lost, %s are out", Pace.out(server));
			LostWorlds.mend(server);
			check(helper, Pace.out(server) == 1, "made whole, it should have its stars back, %s are out", Pace.out(server));
		});
		check(helper, Pace.dark(0) == 0.0F && Pace.dark(3) > Pace.dark(1) && Pace.dark(50) < 1.0F, "more worlds, fewer stars, and never none");
		helper.succeed();
	}

	/** Two at the same world: one pushed at it to the end, the other broke it. Its people are on the other. */
	@GameTest
	public void onlyWhoeverBrokeItAnswersForIt(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer pushes = com.jaymospowers.fight.MonsterBlowTests.real(helper), breaks = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			// (nobody in creative has any karma to lose, and the helper's own players always are)
			check(helper, !pushes.isCreative() && !breaks.isCreative(), "both should be in survival");
			final java.util.Map<java.util.UUID, Float> judged = java.util.Map.of(breaks.getUUID(), 0.9F);
			check(helper, Endings.weighs(judged, breaks.getUUID()) == 1.0F, "all of it should be on whoever broke it");
			check(helper, Endings.weighs(judged, pushes.getUUID()) == 0.0F, "none of it on whoever only pushed");
			keeping(server, () -> {
				Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING);
				final float all = Blows.among(server);
				Blows.push(server, ZFighterSpace.GLACIA, pushes, Blows.PUSH * all * 0.5F);
				Blows.crack(server, ZFighterSpace.GLACIA, breaks, Blows.BREAK * all * 0.5F);
				final java.util.Map<java.util.UUID, Float> breaking = Aftermath.breaking(server, ZFighterSpace.GLACIA);
				check(helper, breaking.containsKey(breaks.getUUID()) && !breaking.containsKey(pushes.getUUID()), "only the one who cracked it should be among its breakers: %s", breaking);
				final float before = com.jaymospowers.core.wounds.Karma.of(pushes), other = com.jaymospowers.core.wounds.Karma.of(breaks);
				Blows.crack(server, ZFighterSpace.GLACIA, breaks, Blows.BREAK * all);
				check(helper, com.jaymospowers.core.wounds.Karma.of(pushes) == before, "whoever pushed shouldn't lose karma, went %s to %s", before, com.jaymospowers.core.wounds.Karma.of(pushes));
				check(helper, com.jaymospowers.core.wounds.Karma.of(breaks) < other, "whoever broke it should, went %s to %s", other, com.jaymospowers.core.wounds.Karma.of(breaks));
			});
		} finally {
			pushes.discard();
			breaks.discard();
		}
		helper.succeed();
	}

	/** Two of ours fallen on at once: which may, and that what's done to one is nothing to the other. */
	@GameTest
	public void twoFallAndEachHasItsOwnEnd(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final java.util.UUID breaks = java.util.UUID.randomUUID();
		keeping(server, () -> {
			check(helper, Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.WROTH), "one should come over Glacia");
			check(helper, !Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING), "never two on one world");
			check(helper, !Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.WROTH), "there's only the one Wroth");
			check(helper, !Incursion.bring(server, ZFighterSpace.RUSTFALL), "nobody should bring it down while anything falls");
			check(helper, Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.LIVING), "a second should come over Rustfall");
			check(helper, !Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING), "but not a third");
			Incursion.set(server, Incursion.state(server, ZFighterSpace.GLACIA).at(500.0));
			check(helper, Incursion.state(server).target() == ZFighterSpace.GLACIA && Incursion.state(server, ZFighterSpace.RUSTFALL).gap() == Incursion.FAR, "the soonest should be the one that's asked for, and only it be nearer");
			check(helper, Aftermath.word(server)[12] == 2, "it should be said there are two");
			final float all = Blows.among(server);
			Blows.push(server, ZFighterSpace.RUSTFALL, null, Blows.PUSH * all * 0.5F);
			Aftermath.breaks(server, ZFighterSpace.GLACIA, breaks, 0.9F);
			check(helper, Incursion.state(server, ZFighterSpace.GLACIA).pushed() == 0.0F && Aftermath.breakers(server, ZFighterSpace.RUSTFALL).isEmpty(), "what's done to one shouldn't be done to the other");
			Blows.crack(server, ZFighterSpace.GLACIA, null, Blows.BREAK * all * 1.1F);
			check(helper, !Incursion.state(server, ZFighterSpace.GLACIA).on() && !LostWorlds.is(server, ZFighterSpace.GLACIA), "Glacia's should be broken");
			check(helper, Incursion.state(server, ZFighterSpace.RUSTFALL).pushed() > 0.49F, "and Rustfall's still falling, half pushed away");
			Endings.struck(server, Incursion.state(server, ZFighterSpace.RUSTFALL));
			check(helper, LostWorlds.is(server, ZFighterSpace.RUSTFALL) && !Incursion.falling(server), "Rustfall should be gone, and nothing left falling");
		});
		helper.succeed();
	}

	/** Each comes down on a stretch of its own, and it's known which one somebody stands on. */
	@GameTest
	public void eachHasItsOwnGround(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		keeping(server, () -> {
			Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.LIVING);
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
			final Vec3 one = Landing.arrival(server, Incursion.state(server, ZFighterSpace.RUSTFALL), new Vec3(1.0, 0.0, 0.0)), other = Landing.arrival(server, Incursion.state(server, ZFighterSpace.GLACIA), new Vec3(1.0, 0.0, 0.0));
			check(helper, Math.abs(one.x - other.x) == Landing.APART * 16.0, "they should be a stretch apart, are at %s and %s", one, other);
			final net.minecraft.server.level.ServerLevel level = server.getLevel(Landing.WORLD);
			if (level != null) {
				check(helper, Landing.at(level, one).target() == ZFighterSpace.RUSTFALL && Landing.at(level, other).target() == ZFighterSpace.GLACIA, "it should be known which is which");
				Incursion.end(server, ZFighterSpace.RUSTFALL);
				check(helper, !Landing.at(level, one).on() && Landing.at(level, other).on(), "the ground of the one that's over should be nobody's");
			}
		});
		for (final int world : WORLDS) {
			final int course = com.jaymospowers.power.zfighter.pod.SpacePlaces.falling(world);
			check(helper, com.jaymospowers.power.zfighter.pod.SpacePlaces.falls(course) && com.jaymospowers.power.zfighter.pod.SpacePlaces.under(course) == world, "a course to the one over %s should lead back to it", world);
		}
		helper.succeed();
	}

	/** A living world's champions, and what each deal with them does. The other worlds have nobody to talk to. */
	@GameTest
	public void theirChampionsKeepToADeal(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		keeping(server, () -> {
			Incursion.begin(server, world, Incursion.Kind.DEAD);
			check(helper, !Parley.quiet(server, world) && !Parley.agree(server, world, Parley.TOGETHER), "nobody on a dead world should talk");
			Incursion.end(server);
			Incursion.begin(server, world, Incursion.Kind.LIVING);
			check(helper, Parley.quiet(server, world) && Parley.help(server, world) == 1.0F, "a living one should hold off, and nobody be helping yet");
			final float weight = Blows.PUSH * Blows.among(server) * 0.1F;
			Blows.push(server, world, null, weight);
			final float alone = Incursion.state(server, world).pushed();
			check(helper, Parley.agree(server, world, Parley.TOGETHER), "they should agree to push together");
			Blows.push(server, world, null, weight);
			final float with = Incursion.state(server, world).pushed() - alone;
			check(helper, with > alone * 1.7F && with < alone * 1.8F, "with all three at it a push should count for three quarters more, was %s and then %s", alone, with);

			check(helper, Parley.agree(server, world, Parley.LEAVE) && Parley.help(server, world) == 1.0F, "time to leave should take the place of it");
			Parley.leaving(server, world, Parley.LEAVING / 2);
			check(helper, Falls.on(server, world).lifted() == Ferry.ALL / 2 && !Falls.on(server, world).site().open(), "half way, half of them should be off and the heart still held, %s are", Falls.on(server, world).lifted());
			Parley.leaving(server, world, Parley.LEAVING);
			check(helper, Falls.on(server, world).lifted() == Ferry.ALL && Falls.on(server, world).site().open() && Falls.on(server, world).talks().deal() == Parley.GONE, "then all of them, and the heart open: %s", Falls.on(server, world));
			check(helper, !Parley.agree(server, world, Parley.FIGHT) && Parley.quiet(server, world), "there's nobody left to fight");
			Incursion.end(server);

			Incursion.begin(server, world, Incursion.Kind.LIVING);
			check(helper, Parley.agree(server, world, Parley.FIGHT) && !Parley.quiet(server, world), "asked to fight, they should");
			check(helper, !Parley.agree(server, world, Parley.TOGETHER), "and there's no talking after that");
		});
		helper.succeed();
	}

	/** Hitting one ends whatever was agreed, and a great blast into their world does. */
	@GameTest
	public void strikingOneEndsTheDeal(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
		try {
			keeping(server, () -> {
				for (final int deal : new int[] {Parley.QUIET, Parley.TOGETHER, Parley.LEAVE}) {
					Incursion.begin(server, world, Incursion.Kind.LIVING);
					final net.minecraft.world.entity.PathfinderMob champion = Landing.champion(helper.getLevel(), Incursion.state(server, world), 0, helper.absoluteVec(new Vec3(3.0, 1.0, 3.0)));
					check(helper, champion != null, "there should be a champion");
					made.add(champion);
					if (deal != Parley.QUIET) {
						check(helper, Parley.agree(server, world, deal), "deal %s should be agreed", deal);
					}
					check(helper, Parley.holds(champion) && !Landing.foe(champion), "they should be nobody's foe");
					champion.setTarget(player);
					if (champion instanceof com.jaymospowers.power.zfighter.ZFighterRogue) {
						check(helper, champion.getTarget() == null, "they should take nobody on");
					}
					check(helper, champion.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 4.0F), "the blow should land");
					check(helper, !Parley.holds(champion) && Falls.on(server, world).talks().deal() == Parley.FIGHT, "struck, no deal %s should stand", deal);
					champion.setTarget(player);
					check(helper, champion.getTarget() == player, "and they should fight back");
					Incursion.end(server);
					check(helper, !Parley.holds(champion), "with it over they're nobody's champion");
				}
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				Parley.agree(server, world, Parley.TOGETHER);
				Blows.crack(server, world, player, 1.0F);
				check(helper, Parley.quiet(server, world), "a stray spark shouldn't end it");
				Blows.crack(server, world, player, Parley.MEANT);
				check(helper, !Parley.quiet(server, world), "a great blast should");
			});
		} finally {
			made.forEach(net.minecraft.world.entity.Entity::discard);
			player.discard();
		}
		helper.succeed();
	}

	/** They're others of people at home, whom you know before whom you don't; and the one at home is told once. */
	@GameTest
	public void theyAreOthersOfPeopleAtHome(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerLevel home = server.overworld();
		final int world = ZFighterSpace.GLACIA;
		final java.util.List<Parley.Past> was = home.getAttached(Parley.PAST);
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final java.util.UUID[] who = new java.util.UUID[4];
		final java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
		try {
			keeping(server, () -> {
				home.removeAttached(Parley.PAST);
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				for (int i = 0; i < who.length; i++) {
					who[i] = java.util.UUID.randomUUID();
					Parley.settle(server, world, who[i].toString(), "Somebody " + i, new net.minecraft.nbt.CompoundTag(), i == 3);
				}
				final java.util.List<java.util.UUID> others = Falls.on(server, world).talks().doubles().stream().map(Parley.Other::id).toList();
				check(helper, others.equals(java.util.List.of(who[3], who[1], who[2])), "whoever you know should take a stranger's place: %s", others);
				Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.LIVING);
				Parley.settle(server, ZFighterSpace.RUSTFALL, who[3].toString(), "Somebody", new net.minecraft.nbt.CompoundTag(), true);
				check(helper, Falls.on(server, ZFighterSpace.RUSTFALL).talks().doubles().isEmpty(), "nobody should be on both worlds");

				final net.minecraft.world.entity.PathfinderMob champion = Landing.champion(helper.getLevel(), Incursion.state(server, world), 0, helper.absoluteVec(new Vec3(3.0, 1.0, 3.0)));
				made.add(champion);
				check(helper, Parley.fate(server, who[3], player.getUUID()).isEmpty(), "there's nothing to tell before you've met");
				Parley.met(player, champion);
				check(helper, Parley.fate(server, who[3], player.getUUID()).equals("met") && Parley.fate(server, who[1], player.getUUID()).isEmpty(), "you've met the one, and not the other");
				Parley.agree(server, world, Parley.TOGETHER);
				Endings.pushedAway(server, Incursion.state(server, world));
				check(helper, Parley.fate(server, who[3], player.getUUID()).equals("together"), "pushed away, they helped: %s", Parley.fate(server, who[3], player.getUUID()));
				Parley.told(server, who[3], player.getUUID());
				check(helper, Parley.fate(server, who[3], player.getUUID()).isEmpty() && !home.hasAttached(Parley.PAST), "once told, that's that");

				Incursion.begin(server, world, Incursion.Kind.LIVING);
				Parley.settle(server, world, who[0].toString(), "Somebody", new net.minecraft.nbt.CompoundTag(), true);
				final net.minecraft.world.entity.PathfinderMob struck = Landing.champion(helper.getLevel(), Incursion.state(server, world), 0, helper.absoluteVec(new Vec3(5.0, 1.0, 5.0)));
				made.add(struck);
				Parley.struck(struck, player);
				Endings.broken(server, Incursion.state(server, world));
				check(helper, Parley.fate(server, who[0], player.getUUID()).equals("gone"), "struck without a word, you've met them all the same, and they went with their world: %s", Parley.fate(server, who[0], player.getUUID()));
			});
		} finally {
			made.forEach(net.minecraft.world.entity.Entity::discard);
			player.discard();
			back(home, Parley.PAST, was);
		}
		helper.succeed();
	}

	/** Never with the first three, and then with about one in six; and it comes over another world. */
	@GameTest
	public void aSecondComesNowAndThen(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(11L);
		keeping(server, () -> {
			int twos = 0;
			for (int come = 1; come <= Pace.ALONE; come++) {
				Pace.came(server);
				for (int i = 0; i < 200; i++) {
					twos += Pace.two(server, random) ? 1 : 0;
				}
			}
			check(helper, twos == 0, "the first three should always come alone");
			Pace.came(server);
			for (int i = 0; i < 6000; i++) {
				twos += Pace.two(server, random) ? 1 : 0;
			}
			check(helper, twos > 850 && twos < 1150, "about one in six should have a second with it, %s of 6000 did", twos);
			Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING);
			server.overworld().setAttached(Comings.SECOND, 100_000);
			Comings.second(server, random);
			final Integer left = server.overworld().getAttached(Comings.SECOND);
			check(helper, left != null && left < 100_000 && Incursion.all(server).size() == 1, "it should be on its way, and not here yet: %s", left);
		});
		helper.succeed();
	}

	/** The lands join by how ours ended, whatever ends elsewhere the day after. */
	@GameTest
	public void oursIsRememberedWhenAnotherEnds(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		keeping(server, () -> {
			Aftermath.write(server, new Incursion.State(SpaceFlight.HOME, Incursion.Kind.WROTH.ordinal(), 0.0, 0.0, 0.0F, 0.0F), Aftermath.LANDED, java.util.List.of());
			Aftermath.write(server, new Incursion.State(ZFighterSpace.GLACIA, Incursion.Kind.DEAD.ordinal(), 100.0, 0.0, 1.0F, 0.0F), Aftermath.PUSHED, java.util.List.of());
			final int[] word = Aftermath.word(server);
			check(helper, Aftermath.struck(server) && Aftermath.wroth(server), "ours should still have been struck, by the Wroth");
			check(helper, word[4] == Aftermath.LANDED && word[5] == SpaceFlight.HOME, "and be what's talked of, says %s", java.util.Arrays.toString(word));
		});
		helper.succeed();
	}

	/** What was falling in a save from when only one could is still falling, with all that was kept of it. */
	@GameTest
	public void anOlderSavesIsKept(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerLevel home = server.overworld();
		final Landing.Site was = home.getAttached(Landing.SITE);
		final java.util.UUID who = java.util.UUID.randomUUID();
		keeping(server, () -> {
			home.setAttached(Falls.OLD_STATE, new Incursion.State(ZFighterSpace.GLACIA, 0, 700.0, 0.1, 0.25F, 0.5F));
			home.setAttached(Falls.OLD_DEEDS, java.util.Map.of(who, 0.75F));
			home.setAttached(Falls.OLD_BREAKERS, java.util.Map.of(who, 0.5F));
			home.setAttached(Falls.OLD_LIFTED, 3);
			home.setAttached(Landing.SITE, new Landing.Site(4, true, 3, 1));
			Falls.old(server);
			final Falls.Fall fall = Falls.on(server, ZFighterSpace.GLACIA);
			check(helper, fall != null && fall.state().gap() == 700.0 && fall.state().cracked() == 0.5F && fall.site().equals(new Landing.Site(4, true, 3, 1)) && fall.lifted() == 3
				&& fall.deeds().getOrDefault(who, 0.0F) == 0.75F && fall.breaking().getOrDefault(who, 0.0F) == 0.5F, "all of it should be there, is %s", fall);
			check(helper, !home.hasAttached(Falls.OLD_STATE) && !home.hasAttached(Falls.OLD_DEEDS), "and be kept the new way from now on");
			Falls.old(server);
			check(helper, Incursion.all(server).size() == 1, "once");
		});
		back(home, Landing.SITE, was);
		helper.succeed();
	}

	/** Realms' help pushes or weakens without counting as player action; a hard ruler breaking a living world costs no player karma. */
	@GameTest
	public void aRulerBreakingItCostsNoPlayerKarma(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			keeping(server, () -> {
				Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.DEAD);
				check(helper, !Endings.rulerBreaks(server), "a dead world isn't broken through the living-world button");
				Incursion.end(server);

				Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING);
				check(helper, !Aftermath.acted(server), "nobody has acted yet");
				check(helper, Blows.rulerHelp(server, false, 120.0F), "realms' people can lend a push");
				check(helper, Incursion.state(server, SpaceFlight.HOME).pushed() > 0.0F && !Aftermath.acted(server), "realms' help shouldn't count as a player acting");
				check(helper, Blows.rulerHelp(server, true, Blows.BREAK * Blows.among(server) * 2.0F), "realms' people can weaken a living world");
				final Incursion.State weakened = Incursion.state(server, SpaceFlight.HOME);
				check(helper, weakened.on() && weakened.cracked() <= 0.851F && !Aftermath.acted(server), "cracking help should cap short of silently breaking a living world: %s", weakened);

				// even if a player poked at it, a ruler pushing the button puts zero karma and zero blame on the player
				final float before = com.jaymospowers.core.wounds.Karma.of(player);
				Blows.crack(server, SpaceFlight.HOME, player, Blows.BREAK * Blows.among(server) * 0.1F);
				check(helper, Aftermath.acted(server), "a player cracking it counts as acting");
				check(helper, Endings.rulerBreaks(server), "the ruler should break the living world");
				check(helper, !Incursion.state(server, SpaceFlight.HOME).on(), "the falling world should be gone");
				check(helper, Pace.out(server) == 1, "a broken living world should still put out its stars, %s are out", Pace.out(server));
				check(helper, com.jaymospowers.core.wounds.Karma.of(player) == before, "no player should pay karma for a ruler's act: was %s, is %s", before, com.jaymospowers.core.wounds.Karma.of(player));
				check(helper, !Aftermath.hand(server, player.getUUID()), "no player should be blamed in Aftermath for a ruler's act");
			});
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	/** Breaking a falling world while the Gatekeeper lives drops a heart shard, which points by bearing and goes quiet once he is dead. */
	@GameTest
	public void aHeartShardDropsFromBrokenWorldsAndGoesQuietWhenHesDead(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer breaker = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			check(helper, HeartShard.ITEM != null, "the heart shard item should be registered");
			final net.minecraft.core.BlockPos o = net.minecraft.core.BlockPos.ZERO;
			check(helper, "north".equals(HeartShard.bearing(o, new net.minecraft.core.BlockPos(0, 0, -50))), "bearing north");
			check(helper, "east".equals(HeartShard.bearing(o, new net.minecraft.core.BlockPos(50, 0, 0))), "bearing east");
			check(helper, "south".equals(HeartShard.bearing(o, new net.minecraft.core.BlockPos(0, 0, 50))), "bearing south");
			check(helper, "southwest".equals(HeartShard.bearing(o, new net.minecraft.core.BlockPos(-50, 0, 50))), "bearing southwest");
			keeping(server, () -> {
				Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
				Blows.crack(server, ZFighterSpace.GLACIA, breaker, Blows.BREAK * Blows.among(server) * 1.1F);
				check(helper, HeartShard.has(breaker), "breaking a falling world while he lives should leave a heart shard");
				breaker.getInventory().clearContent();
				server.overworld().setAttached(Orchestrator.GONE, true);
				check(helper, HeartShard.target(server.overworld(), o) == null, "once he is dead the shard should have no target");
				Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
				Blows.crack(server, ZFighterSpace.GLACIA, breaker, Blows.BREAK * Blows.among(server) * 1.1F);
				check(helper, !HeartShard.has(breaker), "breaking a world after he is dead should not drop another shard");
			});
		} finally {
			server.getPlayerList().remove(breaker);
		}
		helper.succeed();
	}

	/** Big powers (future wormholes, World Breaking, World Making) pull the next incursion nearer up to the per-wait cap, and the Farwatch warns once. */
	@GameTest
	public void bigPowerFootprintsBringItSoonerUpToTheCap(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			keeping(server, () -> {
				server.overworld().setAttached(Comings.DUE, 400_000);
				check(helper, !Footprint.seen(server) && Footprint.warn(player) == null, "no footprint to begin with");
				final int first = Footprint.leave(player, Footprint.Kind.WORMHOLE);
				check(helper, first == Footprint.STEP && Incursion.due(server) == 400_000 - Footprint.STEP && Footprint.seen(server) && !Footprint.atCap(server),
					"one big use should trim half a day: cut=%s due=%s", first, Incursion.due(server));
				for (int i = 0; i < 25; i++) {
					Footprint.leave(player, i % 2 == 0 ? Footprint.Kind.BREAKING : Footprint.Kind.MAKING);
				}
				check(helper, Footprint.atCap(server) && Footprint.used(server) == Footprint.CAP && Incursion.due(server) == 400_000 - Footprint.CAP,
					"however many uses, the cap holds at 5 days: used=%s due=%s", Footprint.used(server), Incursion.due(server));
				check(helper, Footprint.leave(player, Footprint.Kind.WORMHOLE) == 0, "past the cap, another use trims nothing");
				check(helper, "both".equals(Footprint.warn(player)) && Footprint.warn(player) == null, "Farwatch warns once about both kinds");
				Footprint.reset(server);
				check(helper, !Footprint.atCap(server) && Footprint.used(server) == 0 && Footprint.seen(server), "reset clears the wait cap but remembers seen");
				server.overworld().setAttached(Comings.DUE, Footprint.FLOOR + 4_000);
				final int clipped = Footprint.leave(player, Footprint.Kind.MAKING);
				check(helper, clipped == 4_000 && Incursion.due(server) == Footprint.FLOOR, "never trims below the one-day floor: clipped=%s due=%s", clipped, Incursion.due(server));
				check(helper, Footprint.leave(player, Footprint.Kind.BREAKING) == 0 && Incursion.due(server) == Footprint.FLOOR, "at the floor, trims nothing");
			});
		} finally {
			server.getPlayerList().remove(player);
		}
		helper.succeed();
	}

	/** A living world on its last day over {@code world}, with a gun that has fired once; and where it was before that. */
	private static double lastDay(final MinecraftServer server, final int world, final net.minecraft.core.BlockPos gun) {
		Incursion.begin(server, world, Incursion.Kind.LIVING);
		Incursion.set(server, Incursion.state(server, world).at(Incursion.FAR * 0.2));
		StarGun.set(server, world, new StarGun.Gun(gun, 0, StarGun.WHOLE, java.util.Optional.empty(), false));
		final double before = Incursion.state(server, world).gap();
		StarGun.pushes(server, world, null, Blows.PUSH * Blows.among(server) * 0.1F);
		return before;
	}

	/** One of theirs comes for the gun on the last day. Left alone it goes off, and the gun and the time it bought are gone; killed, beaten or talked round, it doesn't. */
	@GameTest
	public void theirChargeGoesOffOrIsStopped(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		// (high over the other tests, as it does go off)
		final Vec3 at = helper.absoluteVec(new Vec3(3.0, 40.0, 3.0));
		final net.minecraft.core.BlockPos gun = net.minecraft.core.BlockPos.containing(at);
		final java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
		final java.util.function.Supplier<net.minecraft.world.entity.PathfinderMob> comes = () -> {
			final net.minecraft.world.entity.PathfinderMob champion = Landing.champion(helper.getLevel(), Incursion.state(server, world), 0, at);
			check(helper, champion != null, "there should be a champion");
			made.add(champion);
			Charge.begin(server, world, 0, champion, gun);
			check(helper, Charge.away(world, 0) && !Charge.away(world, 1), "that one should be away from their own world, and only that one");
			Charge.step(server, world);
			return champion;
		};
		try {
			keeping(server, () -> {
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				check(helper, !Charge.due(Falls.on(server, world)), "nobody should come on the first day");
				Incursion.end(server);
				Incursion.begin(server, world, Incursion.Kind.DEAD);
				Incursion.set(server, Incursion.state(server, world).at(Incursion.FAR * 0.2));
				check(helper, !Charge.due(Falls.on(server, world)), "nor ever from a dead world");
				Incursion.end(server);

				// left alone
				final double before = lastDay(server, world, gun);
				check(helper, Incursion.state(server, world).gap() > before + 1.0, "the gun should have won some time");
				check(helper, Charge.due(Falls.on(server, world)), "one should come on a living world's last day");
				comes.get();
				Charge.step(server, world);
				check(helper, Charge.left(world) > 0 && Charge.left(world) < Charge.FUSE, "it should be burning, has %s left", Charge.left(world));
				Charge.burn(world, Charge.FUSE);
				Charge.step(server, world);
				check(helper, Charge.left(world) == -1 && StarGun.of(server, world).lost() && !StarGun.of(server, world).fires(), "it should have gone off, and the gun with it: %s", StarGun.of(server, world));
				check(helper, Math.abs(Incursion.state(server, world).gap() - before) < 0.01, "the time it won should be gone, and no more: %s, was %s", Incursion.state(server, world).gap(), before);
				check(helper, !Charge.due(Falls.on(server, world)), "only one should come in a fall");
				Incursion.end(server);
				check(helper, StarGun.of(server, world) == null, "the next one that falls should have a gun set up again");

				// killed
				lastDay(server, world, gun);
				double won = Incursion.state(server, world).gap();
				comes.get().setHealth(0.0F);
				Charge.step(server, world);
				check(helper, Charge.left(world) == -1 && !StarGun.of(server, world).lost() && Incursion.state(server, world).gap() == won, "with them dead the gun should stand, and what it won");
				check(helper, Falls.on(server, world).site().fallen() == 1 && !Charge.due(Falls.on(server, world)), "and their world should have one fewer: %s", Falls.on(server, world).site());
				Incursion.end(server);

				// beaten
				lastDay(server, world, gun);
				final net.minecraft.world.entity.PathfinderMob beaten = comes.get();
				beaten.setHealth(beaten.getMaxHealth() * 0.2F);
				Charge.step(server, world);
				Charge.burn(world, Charge.FUSE);
				for (int i = 0; i < 40; i++) {
					Charge.step(server, world);
				}
				check(helper, Charge.left(world) == -1 && beaten.isRemoved() && !StarGun.of(server, world).lost() && Falls.on(server, world).site().fallen() == 0, "beaten, they should put it out and go home alive");
				Incursion.end(server);

				// talked round
				lastDay(server, world, gun);
				comes.get();
				Parley.agree(server, world, Parley.FIGHT);
				check(helper, !Charge.argued(player, world, false), "with a fight on up there they shouldn't believe you");
				Falls.change(server, world, f -> f.lift(player.getUUID()));
				check(helper, Charge.argued(player, world, false), "having carried people off it, they should");
				Incursion.end(server);
				Charge.step(server, world);
				lastDay(server, world, gun);
				comes.get();
				check(helper, Charge.argued(player, world, true) && Falls.on(server, world).talks().deal() == Parley.TOGETHER, "with nobody breaking it, they should agree to push together");
				final Falls.Fall fall = Falls.on(server, world);
				check(helper, fall.talks().sent() && !Charge.due(fall), "and nobody else should come");
				Falls.change(server, world, f -> f.lift(player.getUUID()));
				final Falls.Fall kept = Falls.on(server, world);
				final Falls.Fall read = Falls.Fall.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, Falls.Fall.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, kept).getOrThrow()).getOrThrow();
				check(helper, read.talks().sent() && read.ferried().equals(kept.ferried()) && read.ferried().get(player.getUUID()) == 1.0F, "it should all be there after a save: %s", read);
			});
		} finally {
			Charge.step(server, world);
			StarGun.set(server, world, null);
			made.forEach(net.minecraft.world.entity.Entity::discard);
			Charge.step(server, world);
			player.discard();
		}
		helper.succeed();
	}

	/** One gets out only when a living world was broken, by somebody, with one of them still standing; and never from one that was pushed away. */
	@GameTest
	public void oneGetsOutOfALivingWorldYouBreak(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(5L);
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			keeping(server, () -> {
				final float half = Blows.BREAK * Blows.among(server) * 0.5F;
				for (final Incursion.Kind kind : new Incursion.Kind[] {Incursion.Kind.DEAD, Incursion.Kind.WROTH}) {
					Incursion.begin(server, world, kind);
					Blows.crack(server, world, player, half);
					check(helper, !Survivor.out(server, Incursion.state(server, world), random), "nobody should get out of a %s world", kind);
					Incursion.end(server);
				}
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				check(helper, !Survivor.out(server, Incursion.state(server, world), random), "nobody broke it, so nobody should be blamed");
				for (int i = 0; i < 20; i++) {
					Incursion.begin(server, world, Incursion.Kind.LIVING);
					Blows.crack(server, world, player, half);
					Endings.pushedAway(server, Incursion.state(server, world));
				}
				check(helper, Survivor.all(server).isEmpty(), "pushed away, nobody has anything to settle");

				Incursion.begin(server, world, Incursion.Kind.LIVING);
				Blows.crack(server, world, player, half);
				for (int i = 0; i < Landing.CHAMPIONS; i++) {
					Landing.fallen(server, world, i);
				}
				check(helper, !Survivor.out(server, Incursion.state(server, world), random), "with all three dead there's nobody to get out");
				Incursion.end(server);

				for (int i = 0; i < 60 && Survivor.all(server).isEmpty(); i++) {
					Incursion.begin(server, world, Incursion.Kind.LIVING);
					Falls.change(server, world, f -> f.lift(player.getUUID()).lift(player.getUUID()));
					Blows.crack(server, world, player, half * 2.0F);
				}
				check(helper, Survivor.all(server).size() == 1, "broken often enough, one should get out");
				final Survivor.Grudge grudge = Survivor.all(server).getFirst();
				final long wait = grudge.due() - server.overworld().getGameTime();
				check(helper, grudge.player().equals(player.getUUID()) && grudge.carried() == 2, "they should want whoever broke it, and know who was carried off: %s", grudge);
				check(helper, wait >= Survivor.LEAST && wait <= Survivor.LEAST + Survivor.SPREAD, "weeks later, not %s ticks", wait);
			});
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	/** They can be talked down by the people you carried off or by being just, and by nothing else; and it's settled once. */
	@GameTest
	public void aSurvivorCanBeTalkedDown(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(6L);
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
		final java.util.function.IntFunction<net.minecraft.world.entity.PathfinderMob> comes = carried -> {
			Incursion.begin(server, world, Incursion.Kind.LIVING);
			for (int i = 0; i < carried; i++) {
				Falls.change(server, world, f -> f.lift(player.getUUID()));
			}
			Blows.crack(server, world, player, Blows.BREAK * Blows.among(server) * 0.5F);
			final net.minecraft.world.entity.PathfinderMob mob = Landing.champion(helper.getLevel(), Incursion.state(server, world), 1, player.position().add(2.0, 0.0, 0.0));
			check(helper, mob != null && Survivor.out(server, Incursion.state(server, world), random), "one should get out");
			made.add(mob);
			Incursion.end(server);
			Survivor.meet(Survivor.all(server).getFirst(), mob);
			Survivor.step(player);
			check(helper, !Survivor.fighting(player), "they should speak first");
			return mob;
		};
		final Runnable leaves = () -> {
			check(helper, Survivor.all(server).isEmpty(), "it should be settled");
			for (int i = 0; i < 40; i++) {
				Survivor.step(player);
			}
			check(helper, made.getLast().isRemoved(), "and they should go");
		};
		try {
			keeping(server, () -> {
				comes.apply(2);
				check(helper, Survivor.answered(player, true) && !Survivor.fighting(player), "the people you carried off should turn them back");
				leaves.run();

				com.jaymospowers.core.wounds.Karma.add(player, -com.jaymospowers.core.wounds.Karma.of(player));
				final net.minecraft.world.entity.PathfinderMob angry = comes.apply(0);
				check(helper, com.jaymospowers.core.wounds.Karma.guilt(angry) == 0.0F, "till they draw they're as innocent as anybody");
				check(helper, !Survivor.answered(player, false) && Survivor.fighting(player), "sorry shouldn't do it by itself");
				check(helper, com.jaymospowers.core.wounds.Karma.guilt(angry) > 0.0F, "and defending yourself is no murder");
				angry.setHealth(angry.getMaxHealth() * 0.2F);
				Survivor.step(player);
				check(helper, !Survivor.fighting(player) && com.jaymospowers.core.wounds.Karma.guilt(angry) == 0.0F, "beaten, they should stop, and killing them then is on you");
				leaves.run();

				comes.apply(0);
				com.jaymospowers.core.wounds.Karma.add(player, 80.0F - com.jaymospowers.core.wounds.Karma.of(player));
				check(helper, com.jaymospowers.core.wounds.Karma.of(player) >= com.jaymospowers.core.wounds.Karma.JUST, "80 should be just, has %s", com.jaymospowers.core.wounds.Karma.of(player));
				check(helper, Survivor.answered(player, false), "being just should");
				leaves.run();
			});
		} finally {
			made.forEach(net.minecraft.world.entity.Entity::discard);
			Survivor.step(player);
			player.discard();
		}
		helper.succeed();
	}

	/** A patron's hunts bring the next one nearer out of the same cap as the big powers, not one of their own. */
	@GameTest
	public void aPatronsHuntsShareTheFootprintsCap(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		keeping(server, () -> {
			server.overworld().setAttached(Comings.DUE, 400_000);
			check(helper, Footprint.nudge(server, Footprint.CAP - Footprint.STEP) == Footprint.CAP - Footprint.STEP, "the big powers should use up most of the cap");
			final boolean seen = Footprint.seen(server);
			check(helper, Footprint.hasten(server, Footprint.STEP * 2) == Footprint.STEP && Footprint.atCap(server) && Incursion.due(server) == 400_000 - Footprint.CAP,
				"a hunt should take only what's left of the cap: used=%s due=%s", Footprint.used(server), Incursion.due(server));
			check(helper, Footprint.hasten(server, Footprint.STEP * 2) == 0 && Incursion.due(server) == 400_000 - Footprint.CAP && Footprint.seen(server) == seen,
				"another hunt should bring it no nearer: due=%s", Incursion.due(server));
		});
		helper.succeed();
	}

	/** The star-metal bomb does nothing off a falling world, is single-use, primes before detonating at the heart, and costs the same karma on a living world. */
	@GameTest
	public void aWorldBombOnlyWorksOnAFallingWorldAndCostsTheSameKarma(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final int world = ZFighterSpace.GLACIA;
		final net.minecraft.server.level.ServerPlayer bomber = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final net.minecraft.server.level.ServerPlayer cracker = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			keeping(server, () -> {
				check(helper, WorldBomb.ITEM != null, "world bomb item should be registered");
				final net.minecraft.world.item.ItemStack bomb = new net.minecraft.world.item.ItemStack(WorldBomb.ITEM);
				bomber.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, bomb);
				check(helper, WorldBomb.carrying(bomber) && !WorldBomb.carrying(cracker), "carrying should detect a bomb in hand or pack");

				Incursion.begin(server, world, Incursion.Kind.LIVING);
				// off a falling world (on the Overworld): does nothing, doesn't consume, doesn't prime
				check(helper, !WorldBomb.tryUse(bomber, bomb), "bomb must do nothing off a falling world");
				check(helper, bomb.getCount() == 1 && !WorldBomb.primed(bomber) && Incursion.state(server, world).on(),
					"bomb should stay unconsumed and the world untouched off a falling world");

				// breaking a living world with the bomb costs the exact same karma as breaking it any other way
				final float beforeBomb = com.jaymospowers.core.wounds.Karma.of(bomber);
				final Incursion.State living = Incursion.state(server, world);
				check(helper, WorldBomb.detonate(bomber, bomb, living, Landing.heart(server, living)), "detonating the bomb should break the falling world");
				check(helper, bomb.isEmpty(), "bomb should be single use");
				check(helper, !Incursion.state(server, world).on() && Pace.out(server) == 1, "world should be broken and its stars out");
				check(helper, Aftermath.hand(server, bomber.getUUID()), "breaking with the bomb should be recorded through Aftermath.breaks");
				final float bombLoss = beforeBomb - com.jaymospowers.core.wounds.Karma.of(bomber);
				check(helper, bombLoss > 0.0F, "breaking a living world with the bomb should cost karma, lost %s", bombLoss);

				Incursion.begin(server, world, Incursion.Kind.LIVING);
				final float beforeCrack = com.jaymospowers.core.wounds.Karma.of(cracker);
				Blows.crack(server, world, cracker, Blows.BREAK * Blows.among(server));
				final float crackLoss = beforeCrack - com.jaymospowers.core.wounds.Karma.of(cracker);
				check(helper, Math.abs(bombLoss - crackLoss) < 0.01F,
					"bomb should cost the same karma as breaking any other way: bomb %s vs crack %s", bombLoss, crackLoss);

				// on a falling world: away from heart does nothing; at heart first click primes, second click detonates
				final net.minecraft.server.level.ServerLevel falling = server.getLevel(Landing.WORLD);
				if (falling != null) {
					Incursion.begin(server, world, Incursion.Kind.DEAD);
					final Incursion.State dead = Incursion.state(server, world);
					final net.minecraft.core.BlockPos heart = Landing.heart(server, dead);
					final net.minecraft.world.item.ItemStack second = new net.minecraft.world.item.ItemStack(WorldBomb.ITEM);
					bomber.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, second);
					bomber.teleportTo(falling, heart.getX() + 40.5, heart.getY(), heart.getZ() + 0.5, java.util.Set.of(), 0.0F, 0.0F, true);
					check(helper, !WorldBomb.tryUse(bomber, second) && second.getCount() == 1 && !WorldBomb.primed(bomber),
						"bomb away from the heart should not prime or consume");
					bomber.teleportTo(falling, heart.getX() + 1.5, heart.getY(), heart.getZ() + 0.5, java.util.Set.of(), 0.0F, 0.0F, true);
					check(helper, WorldBomb.tryUse(bomber, second) && WorldBomb.primed(bomber) && second.getCount() == 1,
						"first use at the heart should prime without consuming");
					// (the button held down uses it again every 4 ticks, right up to when it would disarm)
					final long now = server.overworld().getGameTime();
					long held = now;
					while (held + 4L < now + WorldBomb.CONFIRM_TICKS - WorldBomb.LET_GO) {
						held += 4L;
						WorldBomb.tryUse(bomber, second, held);
						check(helper, WorldBomb.primed(bomber) && second.getCount() == 1 && Incursion.state(server, world).on(),
							"holding the button down shouldn't set it off, %s ticks after priming", held - now);
					}
					check(helper, WorldBomb.tryUse(bomber, second, held + WorldBomb.LET_GO) && !WorldBomb.primed(bomber) && second.isEmpty() && !Incursion.state(server, world).on(),
						"second use while primed should detonate, consume the bomb, and break the world");
				}
			});
		} finally {
			bomber.discard();
			cracker.discard();
		}
		helper.succeed();
	}

	/** A stripped world sits on its own ground with a raiders' camp, its own armoured crew, no parley, and no innocent karma or stars lost when broken. */
	@GameTest
	public void aStrippedWorldHasACampItsOwnCrewAndCostsNoInnocentKarma(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final net.minecraft.server.level.ServerPlayer breaker = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		try {
			// place the camp chunk (dx=0, dz=-1) on the stripped side (cityZ = -APART) and verify soul campfire + spyglass salvage chest
			final int cx = Landing.APART * 2, cz = -Landing.APART - 1;
			level.getChunk(cx, cz);
			new FallingWorldFeature().place(level, level.getChunkSource().getGenerator(), level.getRandom(), new net.minecraft.core.BlockPos(cx * 16, 0, cz * 16));
			boolean campfire = false, spyglass = false;
			for (final net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(cx * 16, Landing.FLOOR, cz * 16, cx * 16 + 15, Landing.FLOOR + 8, cz * 16 + 15)) {
				if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE)) {
					campfire = true;
				}
				if (level.getBlockEntity(p) instanceof net.minecraft.world.Container box) {
					for (int i = 0; i < box.getContainerSize(); i++) {
						if (box.getItem(i).is(net.minecraft.world.item.Items.SPYGLASS)) {
							spyglass = true;
						}
					}
				}
			}
			check(helper, campfire && spyglass, "a stripped world's camp should have its soul campfire (%s) and spyglass chest (%s)", campfire, spyglass);

			final var raider = Landing.soldier(level, Incursion.Kind.STRIPPED, 0.0, 64.0, 0.0);
			check(helper, raider != null && raider.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(net.minecraft.world.item.Items.IRON_CHESTPLATE),
				"a stripped world's soldiers should wear iron chestplates");

			keeping(server, () -> {
				check(helper, Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.STRIPPED), "a stripped world should begin over Glacia");
				final Falls.Fall fall = Falls.on(server, ZFighterSpace.GLACIA);
				check(helper, Landing.city(fall.site(), Incursion.Kind.STRIPPED)[1] == -Landing.APART, "a stripped city should sit on its own negative-Z side");
				check(helper, !Parley.quiet(server, ZFighterSpace.GLACIA), "raiders on a stripped world should not parley");
				check(helper, Landing.called(fall, 0).getString().length() > 0, "raider captains should have names");
				final float before = com.jaymospowers.core.wounds.Karma.of(breaker);
				Blows.crack(server, ZFighterSpace.GLACIA, breaker, Blows.BREAK * Blows.among(server) * 1.1F);
				check(helper, !Incursion.state(server, ZFighterSpace.GLACIA).on(), "breaking it should end the incursion");
				check(helper, com.jaymospowers.core.wounds.Karma.of(breaker) >= before, "breaking a stripped world should cost no innocent karma: %s -> %s",
					before, com.jaymospowers.core.wounds.Karma.of(breaker));
				check(helper, Pace.out(server) == 0, "breaking a stripped world should put out no stars, %s are out", Pace.out(server));
			});
		} finally {
			server.getPlayerList().remove(breaker);
		}
		helper.succeed();
	}

	/** After four lost worlds the next Overworld fall is the last incursion: tougher, alone, ends incursions on win, seals both ways back on loss. */
	@GameTest
	public void theLastIncursionComesAfterFourLostEndsThemOnWinAndSealsOnLoss(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerLevel home = server.overworld();
		keeping(server, () -> {
			// 3 lost worlds: not due yet; 4 lost worlds: due; mending one back down to 3: not due again
			LostWorlds.strike(server, ZFighterSpace.MOON);
			LostWorlds.strike(server, ZFighterSpace.RUSTFALL);
			LostWorlds.strike(server, ZFighterSpace.GLACIA);
			check(helper, !LastIncursion.due(server), "3 lost worlds should not trigger the last incursion yet");
			LostWorlds.strike(server, ZFighterSpace.CINDER);
			check(helper, LastIncursion.due(server), "4 lost worlds should make the last incursion due");
			LostWorlds.mend(server);
			check(helper, !LastIncursion.due(server), "mending a world back below 4 should step back from the threshold");
			LostWorlds.strike(server, ZFighterSpace.SOLMERE);
			check(helper, LastIncursion.due(server), "4 lost worlds again should make it due");

			// start the last incursion: active, solo (no paired second), tougher to push/break, Aftermath word reports 1
			check(helper, LastIncursion.start(server), "the last incursion should start");
			check(helper, LastIncursion.active(server) && LastIncursion.active(server, SpaceFlight.HOME), "the last incursion should be active over Home");
			check(helper, !Incursion.begin(server, ZFighterSpace.VERDANT, Incursion.Kind.DEAD), "no second incursion should start beside the last incursion");
			check(helper, LastIncursion.toughness(server, SpaceFlight.HOME) == LastIncursion.HARDER, "the last incursion should be tougher: %s", LastIncursion.toughness(server, SpaceFlight.HOME));
			check(helper, Aftermath.word(server)[13] == 1, "Aftermath word should report active last incursion");

			final float weight = Blows.PUSH * Blows.among(server) * 0.5F;
			Blows.push(server, SpaceFlight.HOME, null, weight);
			final float pushed = Incursion.state(server, SpaceFlight.HOME).pushed();
			check(helper, pushed > 0.34F && pushed < 0.37F, "half a normal push should only cover ~1/1.4 on the last incursion, got %s", pushed);

			// win: no more incursions ever come
			Endings.pushedAway(server, Incursion.state(server, SpaceFlight.HOME));
			check(helper, !LastIncursion.active(server) && LastIncursion.won(server) && LastIncursion.over(server), "winning should mark the last incursion won and over");
			check(helper, Aftermath.word(server)[13] == 2, "Aftermath word should report won last incursion");
			for (final String cause : new String[] {"challenge", "deity", "offering", "stamp", "hunt"}) {
				check(helper, "ended".equals(Comings.offering(server, cause)) && !Incursion.falling(server), "after winning, a patron's %s should bring nothing and say it's ended, not %s",
					cause, Comings.offering(server, cause));
			}

			// lose: seals the joined land permanently, closing both ways back
			home.removeAttached(LastIncursion.STATE);
			check(helper, LastIncursion.start(server), "the last incursion should start for the loss path");
			Endings.struck(server, Incursion.state(server, SpaceFlight.HOME));
			check(helper, !LastIncursion.active(server) && LastIncursion.sealed(server) && LastIncursion.over(server), "losing should seal the joined land and end future incursions");
			check(helper, Aftermath.word(server)[13] == 3, "Aftermath word should report sealed last incursion");
			check(helper, !com.jaymospowers.power.zfighter.farwatch.OskarsWay.asking(server, "nether"), "Oskar's way back should be closed when sealed");
			check(helper, Orchestrator.wrong(server) == Orchestrator.LOST, "the worlds lost before can still be mended, says %s", Orchestrator.wrong(server));
			check(helper, "ended".equals(Comings.offering(server, "challenge")) && "ended".equals(Comings.offering(server, "deity")), "a patron can still be fought and killed after losing");

			// an operator's fresh start leaves the last ending behind
			check(helper, LastIncursion.start(server) && !LastIncursion.over(server), "started again, the ending before it shouldn't hold");
			Incursion.end(server);
			check(helper, !LastIncursion.active(server) && !LastIncursion.over(server), "stopped by an operator, it's neither won nor lost");
		});
		helper.succeed();
	}

	/** The last incursion is never the second of a pair, and no ordinary one takes the Overworld while it's due. */
	@GameTest
	public void theLastIncursionWaitsTillNothingElseFalls(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.util.RandomSource random = server.overworld().getRandom();
		keeping(server, () -> {
			for (final int world : new int[] {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER}) {
				LostWorlds.strike(server, world);
			}
			check(helper, Incursion.begin(server, ZFighterSpace.VERDANT, Incursion.Kind.DEAD), "one should fall on the Verdant World");
			check(helper, Comings.comes(server, random, only(SpaceFlight.HOME), only()) == Incursion.NONE, "nothing should come over the Overworld beside it");
			check(helper, !LastIncursion.active(server) && !Incursion.state(server, SpaceFlight.HOME).on(), "the last incursion shouldn't start while another world falls");
			check(helper, Comings.comes(server, random, only(SpaceFlight.HOME, ZFighterSpace.SOLMERE), only()) == ZFighterSpace.SOLMERE, "a second may still come over another world");
			Incursion.end(server);
			check(helper, Comings.comes(server, random, only(SpaceFlight.HOME), only()) == SpaceFlight.HOME && LastIncursion.active(server), "with nothing falling, the next over the Overworld is the last");
			check(helper, Incursion.all(server).size() == 1, "and it should be alone, %s fall", Incursion.all(server).size());
		});
		helper.succeed();
	}

	private static java.util.List<Integer> only(final Integer... worlds) {
		return new java.util.ArrayList<>(java.util.List.of(worlds));
	}

	/** Two things kept on the Overworld under one name would overwrite each other in the save. */
	@GameTest
	public void theLastIncursionIsKeptUnderItsOwnName(final GameTestHelper helper) {
		check(helper, !LastIncursion.STATE.identifier().equals(Aftermath.LAST.identifier()), "both are kept as %s", Aftermath.LAST.identifier());
		helper.succeed();
	}

	@GameTest
	public void theUnmarkedStayOutOfTheLastIncursion(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final var home = server.overworld();
		final var old = home.getAttached(Unmarked.VISITS);
		try {
			keeping(server, () -> {
				home.removeAttached(Unmarked.VISITS);
				home.removeAttached(Orchestrator.GONE);
				check(helper, Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING), "one should come over the Overworld");
				check(helper, Unmarked.due(server, Falls.on(server, SpaceFlight.HOME)), "they should come to an ordinary one");
				check(helper, Incursion.state(server, SpaceFlight.HOME).near() < Unmarked.COMES, "but not the moment it shows");
				LastIncursion.begin(server);
				check(helper, !Unmarked.due(server, Falls.on(server, SpaceFlight.HOME)), "nobody should offer to end the last one");
			});
		} finally {
			back(home, Unmarked.VISITS, old);
		}
		helper.succeed();
	}

	@GameTest
	public void theUnmarkedOnlyBreakTheirOwnWorldAndGiveUpTheName(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final var home = server.overworld();
		final var old = home.getAttached(Unmarked.VISITS);
		final var player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final var sister = helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new Vec3(4.0, 1.0, 4.0), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		final var other = helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new Vec3(5.0, 1.0, 4.0), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		try {
			player.teleportTo(sister.getX(), sister.getY(), sister.getZ());
			keeping(server, () -> {
				home.removeAttached(Unmarked.VISITS);
				int world = ZFighterSpace.GLACIA;
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				var fall = Falls.on(server, world);
				check(helper, fall != null && Unmarked.due(server, fall), "first visit is due");
				int first = fall.site().stretch();
				home.setAttached(Unmarked.VISITS, java.util.List.of(first));
				Unmarked.mark(sister, first);
				check(helper, !Unmarked.due(server, fall), "no duplicate band");
				check(helper, Unmarked.surrenders(sister, 1000), "a lethal blow should take her prisoner");
				Unmarked.decide(player, sister, Unmarked.Choice.QUESTION);
				check(helper, player.entityTags().contains("jaymospowers_quiet_hand"), "she should name the Quiet Hand");
				Unmarked.mark(other, first);
				Unmarked.decide(player, other, Unmarked.Choice.REFUSE);
				Unmarked.decide(player, other, Unmarked.Choice.ACCEPT);
				check(helper, Incursion.state(server, world).on() && !Unmarked.due(server, fall), "refusing closes the offer");
				Incursion.end(server);
				Incursion.begin(server, world, Incursion.Kind.LIVING);
				int next = Landing.site(server, world).stretch();
				home.setAttached(Unmarked.VISITS, java.util.List.of(-first, next));
				Unmarked.decide(player, other, Unmarked.Choice.ACCEPT);
				check(helper, Incursion.state(server, world).on(), "old offer must not break a new world");
				Unmarked.mark(other, next);
				home.setAttached(Orchestrator.GONE, true);
				Unmarked.decide(player, other, Unmarked.Choice.ACCEPT);
				check(helper, Incursion.state(server, world).on(), "the order disbands when he dies");
				home.removeAttached(Orchestrator.GONE);
				Unmarked.decide(player, other, Unmarked.Choice.ACCEPT);
				check(helper, !Incursion.state(server, world).on() && Pace.out(server) == 1, "acceptance breaks a living world and darkens its stars");
			});
		} finally {
			back(home, Unmarked.VISITS, old);
			sister.discard();
			other.discard();
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void theLastToEndAreAllRemembered(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final java.util.List<Aftermath.Last> was = server.overworld().getAttached(Aftermath.ENDED);
		try {
			keeping(server, () -> {
				server.overworld().removeAttached(Aftermath.ENDED);
				Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING);
				Endings.broken(server, Incursion.state(server));
				Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD);
				Endings.broken(server, Incursion.state(server));
				final long[][] ended = SkyWatch.ended(server);
				check(helper, ended.length == 2 && ended[0][0] == SpaceFlight.HOME && ended[1][0] == ZFighterSpace.GLACIA && ended[1][1] == 1 && ended[1][2] == Aftermath.BROKEN,
					"both, the oldest first: %s", java.util.Arrays.deepToString(ended));
			});
		} finally {
			back(server.overworld(), Aftermath.ENDED, was);
		}
		helper.succeed();
	}

	@GameTest
	public void hangsByTheLightOfTheWorldItFallsOn(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerLevel home = helper.getLevel().getServer().overworld();
		for (final int world : new int[] {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.VERDANT}) {
			final Vec3 light = (world == ZFighterSpace.MOON ? com.jaymospowers.power.zfighter.sky.PodScope.moon(home, Vec3.ZERO)
				: com.jaymospowers.power.zfighter.sky.PodScope.direction(world, 1.0)).normalize();
			double was = 180.0;
			for (final double gap : new double[] {Incursion.FAR, Incursion.CLOSING, 0.0}) {
				final Vec3 way = com.jaymospowers.power.zfighter.sky.PodScope.falling(home, Vec3.ZERO, new Incursion.State(world, 0, gap, 0.0, 0.0F, 0.0F), 1.0);
				final double off = Math.toDegrees(Math.acos(Math.min(1.0, way.dot(light))));
				check(helper, Math.abs(way.length() - 1.0) < 1.0E-6 && off > 0.1 && off < 8.0 && off < was, "by world %s's light and nearer as it comes, not %s off after %s", world, off, was);
				was = off;
			}
		}
		for (final Incursion.Kind kind : Incursion.Kind.values()) {
			final String key = "message.jaymospowers.scope.falling." + kind.name().toLowerCase(java.util.Locale.ROOT);
			check(helper, net.minecraft.locale.Language.getInstance().has(key), "nobody has written %s", key);
		}
		helper.succeed();
	}

	/** What those at home can do about the one over them: put metal in the gun, mend it, and write to the Patrol, who come sooner for it. */
	@GameTest
	public void theTownLoadsTheGunAndWritesToThePatrol(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Boolean was = server.overworld().getAttached(SkyWatch.CALLED);
		final StarGun.Gun had = StarGun.of(server, SpaceFlight.HOME);
		final net.minecraft.core.BlockPos at = helper.absolutePos(net.minecraft.core.BlockPos.ZERO).above(60);
		try {
			keeping(server, () -> {
				server.overworld().removeAttached(SkyWatch.CALLED);
				StarGun.set(server, SpaceFlight.HOME, null);
				for (final Falls.Fall fall : Falls.all(server)) {
					check(helper, fall.state().target() != SpaceFlight.HOME, "nothing should be over home yet");
				}
				check(helper, !StarGun.fed(server, null) && !StarGun.mended(server, 5.0F) && StarGun.stands(server) == null && !SkyWatch.call(server), "with nothing falling there's nothing to do");
				Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING);
				StarGun.set(server, SpaceFlight.HOME, new StarGun.Gun(at, 0, StarGun.WHOLE - 8.0F, java.util.Optional.empty(), false));
				check(helper, StarGun.stands(server)[1] == at.getY(), "the gun's there to be found");
				check(helper, StarGun.mended(server, 5.0F) && StarGun.mended(server, 5.0F) && !StarGun.mended(server, 5.0F) && StarGun.of(server, SpaceFlight.HOME).hull() == StarGun.WHOLE, "mended till it's whole");
				int in = 0;
				while (in <= StarGun.HOLDS && StarGun.fed(server, null)) {
					in++;
				}
				check(helper, in == StarGun.HOLDS && StarGun.of(server, SpaceFlight.HOME).loaded() == StarGun.HOLDS, "it takes what it holds and no more: %s", in);
				Incursion.set(server, Incursion.state(server, SpaceFlight.HOME).at(Incursion.FAR * (1.0 - SkyWatch.SOONER) - 1.0));
				check(helper, !SkyWatch.coming(server, Incursion.state(server, SpaceFlight.HOME)), "nobody comes this soon unasked");
				check(helper, SkyWatch.call(server) && !SkyWatch.call(server), "they're written to once");
				check(helper, SkyWatch.coming(server, Incursion.state(server, SpaceFlight.HOME)), "written to, they do");
				check(helper, !SkyWatch.coming(server, Incursion.state(server, SpaceFlight.HOME).at(Incursion.FAR)), "but not before they could");
				check(helper, !SkyWatch.coming(server, new Incursion.State(ZFighterSpace.GLACIA, 0, Incursion.FAR * 0.7, 0.0, 0.0F, 0.0F)), "and only for ours");
				check(helper, SkyWatch.helped(server, at.getX(), at.getY(), at.getZ()) == com.jaymospowers.power.zfighter.farwatch.FarwatchMeetings.came(server, SpaceFlight.HOME), "no patrolman is by it");
			});
			SkyWatch.answer(server);
			check(helper, !SkyWatch.called(server), "with it over, the next has to be written of again");
		} finally {
			back(server.overworld(), SkyWatch.CALLED, was);
			StarGun.set(server, SpaceFlight.HOME, had);
		}
		for (int n = 0; n < 3; n++) {
			check(helper, net.minecraft.locale.Language.getInstance().has("patrol.jaymospowers.called." + n) && net.minecraft.locale.Language.getInstance().has("talk.jaymospowers.patrol.work.called." + n),
				"the patrolman who was written to has nothing to say (%s)", n);
		}
		helper.succeed();
	}

	/** Who's been on one is remembered, by what it was. */
	@GameTest
	public void whoWalkedOnOneIsRemembered(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			check(helper, SkyWatch.walked(player) == 0, "never been");
			SkyWatch.walks(player, Incursion.Kind.DEAD);
			SkyWatch.walks(player, Incursion.Kind.STRIPPED);
			SkyWatch.walks(player, Incursion.Kind.DEAD);
			check(helper, SkyWatch.walked(player) == (1 << 1 | 1 << 3), "both kinds, not %s", SkyWatch.walked(player));
		} finally {
			helper.getLevel().getServer().getPlayerList().remove(player);
		}
		helper.succeed();
	}
}
