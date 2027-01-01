package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.lang.reflect.Method;
import java.util.List;

import com.jaymoskingdoms.money.Money;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.jaymoskingdoms.SnowPlayTests.ARRIVED;
import static com.jaymoskingdoms.SnowPlayTests.check;
import static com.jaymoskingdoms.SnowPlayTests.floor;
import static com.jaymoskingdoms.SnowPlayTests.kitchen;
import static com.jaymoskingdoms.SnowPlayTests.place;
import static com.jaymoskingdoms.SnowPlayTests.snow;
import static com.jaymoskingdoms.SnowPlayTests.step;

/**
 * What townsfolk do with snow (Andy's picks, 2026-12-24): children and the good-natured throw back, guards and the sour don't;
 * children build snowmen and lie down to make angels; the Midwinter fight and snowman contest pay; folk lend a hand with a
 * big ball; a gifted Cryo villager makes snow for children.
 */
public final class SnowTownTests {
	private static Villager person(final GameTestHelper helper, final double x, final double z, final Temperaments.Temperament t, final boolean child) {
		final Villager v = (Villager) helper.spawn(EntitiesMCA.MALE_VILLAGER, BlockPos.containing(x, 1.0, z));
		if (child) {
			v.setAge(-20000);
		}
		v.setAttached(Temperaments.TEMPERAMENT, t.key());
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		v.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		// (the test floor counts as a roof, and whoever idles on a roof is set down beside it)
		StreetFolk.hold(v, 2000);
		// (a frail bloodline that comes and goes as they load leaves them short of whole, with nobody having touched them)
		helper.runAfterDelay(2, () -> v.setHealth(v.getMaxHealth()));
		return v;
	}

	/** Broad, clear day, now: the clock their environment sets is everybody's, and what another test left behind can turn it to night or storm. */
	private static void day(final ServerLevel level) {
		level.dimensionType().defaultClock().ifPresent(clock -> level.getServer().clockManager().setTotalTicks(clock, 2000L));
		level.getWeatherData().setRaining(false);
		level.getWeatherData().setThundering(false);
		level.setRainLevel(0.0F);
		level.setThunderLevel(0.0F);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
	}

	private static Villager child(final GameTestHelper helper, final double x, final double z) {
		return person(helper, x, z, Temperaments.Temperament.CHEERFUL, true);
	}

	@GameTest(maxTicks = 60, environment = "jaymoskingdoms-test:snow_town")
	public void theGoodNaturedPlayAndTheRestDont(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager child = child(helper, 5.5, 5.5), kind = person(helper, 5.5, 2.5, Temperaments.Temperament.KINDHEARTED, false),
			sour = person(helper, 2.5, 5.5, Temperaments.Temperament.SPITEFUL, false);
		check(helper, child.isBaby(), "a child");
		check(helper, SnowFights.pelted(player, child, false), "a child takes a snowball as a game");
		check(helper, SnowFights.pelted(player, kind, false), "so does the kindhearted");
		check(helper, !SnowFights.pelted(player, sour, false), "the spiteful don't");
		// Snow mode reads the same way
		check(helper, Splatted.snow(player, child), "nor is Snow mode anything but play to a child");
		check(helper, !Splatted.snow(player, sour), "the spiteful mind Snow mode");
		check(helper, Hails.tension(sour, player) <= 0, "but only grumble");
		child.discard();
		kind.discard();
		sour.discard();
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:snow_town")
	public void childrenPeltEachOtherAndNobodysHurt(final GameTestHelper helper) {
		floor(helper);
		final Villager a = child(helper, 1.5, 3.5), b = child(helper, 6.5, 3.5);
		helper.runAfterDelay(ARRIVED, () -> {
			StreetFolk.release(a);
			StreetFolk.release(b);
			final long now = helper.getLevel().getGameTime();
			check(helper, SnowFights.start(helper.getLevel(), List.of(a, b), now), "a fight starts");
			check(helper, SnowFights.together(a, b) && SnowFights.fighting(a), "they're both in it");
		});
		helper.runAfterDelay(170, () -> {
			check(helper, a.getHealth() == a.getMaxHealth() && b.getHealth() == b.getMaxHealth(), "nobody's hurt (%s, %s)", a.getHealth(), b.getHealth());
			a.discard();
			b.discard();
			helper.succeed();
		});
		// (some of those throws land)
		final float[] most = {0.0F};
		helper.onEachTick(() -> {
			most[0] = Math.max(most[0], Math.max(SnowBridge.coat(a), SnowBridge.coat(b)));
			if (helper.getTick() == 165) {
				check(helper, most[0] > 0.0F, "somebody has snow on them");
			}
		});
	}

	@GameTest(maxTicks = 40, environment = "jaymoskingdoms-test:snow_town")
	public void clashesAreAnsweredBySkill(final GameTestHelper helper) {
		floor(helper);
		final Villager child = child(helper, 2.5, 2.5), grown = person(helper, 5.5, 5.5, Temperaments.Temperament.BRAVE, false);
		for (final Villager v : List.of(child, grown)) {
			final float[] pace = SnowFights.pace(v);
			check(helper, pace != null && pace[0] >= 6.0F && pace[1] > pace[0] && pace[2] > 0.0F && pace[2] < 0.4F, "a townsperson's pace");
		}
		check(helper, SnowFights.skill(child) <= 0.5F, "a child is slower");
		child.discard();
		grown.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 700, skyAccess = true, environment = "jaymoskingdoms-test:snow_town")
	public void childrenBuildASnowman(final GameTestHelper helper) {
		floor(helper);
		snow(helper, 2);
		final ServerLevel level = helper.getLevel();
		final Villager a = child(helper, 3.5, 1.5), b = child(helper, 1.5, 3.5);
		final BlockPos spot = helper.absolutePos(new BlockPos(3, 1, 3));
		check(helper, SnowYards.fits(level, spot), "there's room for one");
		helper.runAfterDelay(ARRIVED, () -> {
			StreetFolk.release(a);
			StreetFolk.release(b);
			check(helper, SnowYards.build(level, -101, spot, List.of(a, b), level.getGameTime()), "they set about it");
		});
		helper.succeedWhen(() -> {
			final List<SnowBridge.Standing> all = SnowBridge.standing(level, Vec3.atCenterOf(spot), 5.0);
			check(helper, all.size() == 1, "one snowman (%s)", all.size());
			final SnowBridge.Standing s = all.getFirst();
			check(helper, s.balls() == 3 && s.pieces() >= 6 && s.kinds() >= 4, "three balls, dressed (%s balls, %s pieces, %s kinds)", s.balls(), s.pieces(), s.kinds());
			check(helper, s.height() > 1.8F, "of a size (%s)", s.height());
			check(helper, a.getUUID().equals(s.builder()) || b.getUUID().equals(s.builder()), "a child's own");
			check(helper, SnowBridge.wake(s.foot(), a), "it wakes");
			level.getEntitiesOfClass(net.minecraft.world.entity.animal.golem.SnowGolem.class, a.getBoundingBox().inflate(8.0)).forEach(Entity::discard);
			a.discard();
			b.discard();
		});
	}

	@GameTest(maxTicks = 260, skyAccess = true, environment = "jaymoskingdoms-test:snow_town")
	public void aChildMakesAnAngel(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		snow(helper, 2);
		final Villager child = child(helper, 3.5, 3.5);
		final Method packed = kitchen("SnowHooks").getMethod("snowUnder", ServerLevel.class, BlockPos.class);
		// (they may take a few steps of their own first)
		final Vec3[] spot = {child.position()};
		// (what had them up early, if anything did: by the check it may have passed)
		final String[] up = {"still lying"};
		helper.onEachTick(() -> {
			if (helper.getTick() > 20 && helper.getTick() <= 60 && up[0].equals("still lying") && !SnowYards.lying(child)) {
				up[0] = "up by tick " + helper.getTick() + ", removed " + child.getRemovalReason() + ", health " + child.getHealth() + ", hurt " + child.hurtTime + " by " + child.getLastDamageSource()
					+ ", aware " + StreetFolk.aware(child, null) + ", afraid " + Frights.afraid(child.getUUID()) + " to " + Frights.runningTo(child.getUUID()) + ", panicking " + McaCompat.panicking(child)
					+ ", target " + Comrades.target(child) + ", downed " + Downed.isDowned(child) + ", bound " + Captives.bound(child) + ", riding " + child.getVehicle()
					+ ", at " + helper.relativeVec(child.position());
			}
		});
		helper.runAfterDelay(20, () -> {
			// (back in the middle: those steps can take them to the snow's edge, where there's no room to lie)
			child.snapTo(spot[0]);
			child.setOnGround(true);
			check(helper, SnowYards.lieDown(helper.getLevel(), child, helper.getLevel().getGameTime()), "they lie down (at %s, in the open %s)", helper.relativeVec(child.position()),
				helper.getLevel().canSeeSky(child.blockPosition().above()));
		});
		helper.runAfterDelay(60, () -> {
			check(helper, SnowYards.lying(child) && child.getPose() == Pose.SLEEPING, "on their back (%s; %s)", child.getPose(), up[0]);
			check(helper, child.position().with(Direction.Axis.Y, spot[0].y).distanceTo(spot[0]) < 1.5, "where they lay down (%s, not %s)", child.position(), spot[0]);
		});
		helper.runAfterDelay(200, step(helper, () -> {
			check(helper, !SnowYards.lying(child) && child.getPose() != Pose.SLEEPING, "up again (%s)", child.getPose());
			boolean pressed = false;
			for (final BlockPos pos : BlockPos.betweenClosed(1, 1, 1, 6, 1, 6)) {
				pressed |= !helper.getBlockState(pos).is(Blocks.SNOW) && !helper.getBlockState(pos).isAir();
			}
			check(helper, pressed, "an angel in the snow");
			child.discard();
			helper.succeed();
		}));
	}

	@GameTest(maxTicks = 60, environment = "jaymoskingdoms-test:snow_town")
	public void lyingDownOnSnowMakesAnAngel(final GameTestHelper helper) {
		floor(helper);
		snow(helper, 2);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1.2, 3.5));
		helper.runAfterDelay(20, () -> {
			// (a test player has no client to say where it stands)
			player.setOnGround(true);
			check(helper, SnowBridge.lieInSnow(player) == !helper.getLevel().isDarkOutside(), "by day, lying down on snow starts an angel");
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 500, environment = "jaymoskingdoms-test:snow_town")
	public void theMidwinterFightPaysTheLastStanding(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1.0, 3.5));
		final List<Villager> folk = List.of(child(helper, 1.5, 1.5), child(helper, 6.5, 1.5), person(helper, 1.5, 6.5, Temperaments.Temperament.CHEERFUL, false),
			person(helper, 6.5, 6.5, Temperaments.Temperament.DUTIFUL, false));
		final long[] had = {0L};
		final Method hit = kitchen("util.SnowFrost").getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
		helper.runAfterDelay(ARRIVED, () -> {
			place(helper, player, 3.5, 3.5);
			had[0] = Money.count(player);
			check(helper, MidwinterGames.call(level, -102, helper.absolutePos(new BlockPos(3, 1, 3)), folk, level.getGameTime()), "a fight is called");
			check(helper, MidwinterGames.standing() == -1, "not begun yet");
		});
		// (whatever other tests left in the world may be heard or seen from here, and the frightened don't play: that's not what this asks)
		for (int t = 0; t < MidwinterGames.CALL_TICKS + 5; t++) {
			helper.runAfterDelay(ARRIVED + t, () -> folk.forEach(v -> Frights.calm(v.getUUID())));
		}
		helper.runAfterDelay(ARRIVED + MidwinterGames.CALL_TICKS + 5, step(helper, () -> {
			check(helper, MidwinterGames.standing() == 4, "three of them and the player are in it (%s: %s)", MidwinterGames.standing(),
				folk.stream().map(v -> MidwinterGames.playing(v) + " aware " + StreetFolk.aware(v, null) + " afraid " + Frights.afraid(v.getUUID()) + " panicking " + McaCompat.panicking(v) + " target "
					+ Comrades.target(v) + " talking " + Conversations.busy(v) + " at " + v.position().subtract(player.position())).toList());
			check(helper, !MidwinterGames.playing(folk.get(3)), "the dutiful one called it, and watches");
			check(helper, MidwinterGames.pelted(player, folk.get(0)), "a throw in the ring is all in the game");
			// (a ball two blocks across, between players of one game)
			player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, folk.get(1).position().add(0.0, 0.8, 0.0));
			kitchen("entity.BigSnowballEntity").getMethod("spawnThrown", ServerLevel.class, Player.class, float.class, float.class, boolean.class)
				.invoke(null, level, player, 1.6F, 1.0F, false);
		}));
		helper.runAfterDelay(ARRIVED + MidwinterGames.CALL_TICKS + 30, step(helper, () -> {
			// (theirs brushed off, so that chance has no say in who wins)
			SnowBridge.brush(player);
			for (final Villager v : folk) {
				for (int i = 0; i < 12 && MidwinterGames.playing(v); i++) {
					hit.invoke(null, level, v, 2.0F, false, player);
				}
			}
		}));
		helper.runAfterDelay(ARRIVED + MidwinterGames.CALL_TICKS + 37, () -> {
			check(helper, Money.count(player) > had[0], "the last one standing is paid (%s then %s)", had[0], Money.count(player));
			for (final Villager v : folk) {
				// (a plot is small: one bowled over may end up in its wall a moment, which is no snowball's doing)
				final var by = v.getLastDamageSource();
				check(helper, v.getHealth() == v.getMaxHealth() || by != null && by.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL), "and nobody's hurt (%s of %s, by %s)", v.getHealth(), v.getMaxHealth(), v.getLastDamageSource());
			}
			folk.forEach(Entity::discard);
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80, environment = "jaymoskingdoms-test:snow_town")
	public void theBestSnowmanWins(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1.0, 3.5));
		final Villager judge = person(helper, 3.5, 6.5, Temperaments.Temperament.DUTIFUL, false), child = child(helper, 6.5, 6.5);
		helper.runAfterDelay(ARRIVED, () -> {
			place(helper, player, 3.5, 3.5);
			final Entity plain = SnowBridge.startSnowman(level, helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)), 0.8F, child);
			check(helper, plain != null && SnowBridge.stackSnowman(plain, 0.6F, child) != null, "a child's small one");
			final Entity foot = SnowBridge.startSnowman(level, helper.absoluteVec(new Vec3(6.0, 1.0, 1.5)), 1.2F, player);
			check(helper, foot != null, "the player's");
			final Entity head = SnowBridge.stackSnowman(foot, 0.8F, player);
			check(helper, head != null, "with a head");
			SnowBridge.dressSnowman(head, "minecraft:carrot", Direction.SOUTH, 0.0F, 0.0F);
			SnowBridge.dressSnowman(head, "minecraft:coal", Direction.SOUTH, 0.12F, 0.1F);
			final long had = Money.count(player);
			final Entity won = MidwinterGames.judge(level, null, helper.absolutePos(new BlockPos(3, 1, 3)), judge, level.getGameTime());
			check(helper, won == foot, "the taller, dressed one wins");
			check(helper, Money.count(player) > had, "and pays its builder");
			foot.discard();
			head.discard();
			SnowBridge.standing(level, helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)), 4.0).forEach(s -> s.foot().discard());
			judge.discard();
			child.discard();
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120, environment = "jaymoskingdoms-test:snow_town")
	public void aSnowmanMeltsAsSnowDoes(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Villager child = child(helper, 6.5, 6.5);
		final Vec3 at = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		final Entity foot = SnowBridge.startSnowman(level, at, 1.0F, child);
		check(helper, foot != null, "a foot");
		final Entity head = SnowBridge.stackSnowman(foot, 0.7F, child);
		check(helper, head != null, "and a head");
		final float tall = SnowBridge.standing(level, at, 3.0).getFirst().height();
		helper.runAfterDelay(90, () -> {
			final List<SnowBridge.Standing> all = SnowBridge.standing(level, at, 3.0);
			check(helper, all.size() == 1, "it still stands");
			check(helper, all.getFirst().height() < tall == !SnowBridge.snowLies(level, BlockPos.containing(at)), "it dwindles only where snow wouldn't lie (%s to %s)", tall, all.getFirst().height());
			check(helper, SnowBridge.wake(foot, child), "and wakes");
			final var golem = level.getEntitiesOfClass(net.minecraft.world.entity.animal.golem.SnowGolem.class, new net.minecraft.world.phys.AABB(at, at).inflate(4.0)).getFirst();
			golem.hurtServer(level, level.damageSources().onFire(), 1000.0F);
			check(helper, !golem.isAlive(), "the heat has it at once (%s left)", golem.getHealth());
			check(helper, SnowBridge.standing(level, at, 4.0).isEmpty() && level.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(at, at).inflate(4.0),
				e -> e.getClass().getSimpleName().equals("BigSnowballEntity")).isEmpty(), "it slumps, and doesn't fall apart into balls");
			child.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:snow_town")
	public void folkLendAHandWithABigBall(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1.0, 3.5));
		final Villager v = person(helper, 4.5, 4.5, Temperaments.Temperament.CHEERFUL, false), child = child(helper, 2.5, 4.5);
		final Class<?> chunk = kitchen("item.SnowballChunkItem");
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, player, 3.5, 3.5);
			StreetFolk.release(v);
			check(helper, !SnowHands.offered(player, v), "nothing to lift, nothing to ask");
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, (net.minecraft.world.item.ItemStack) chunk.getMethod("create", float.class).invoke(null, 1.4F));
			check(helper, SnowBridge.lifting(player), "a big ball in their arms");
			check(helper, SnowHands.offered(player, v) && !SnowHands.offered(player, child), "a grown one can be asked");
			Money.pay(player, Money.worth(5));
			check(helper, SnowHands.ask(helper.getLevel(), player, v), "asked");
			check(helper, SnowHands.lends(v, player), "they lend a hand, for a coin if need be");
			check(helper, Followers.lifters(player) == 1, "and it counts (%s)", Followers.lifters(player));
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
		}));
		helper.runAfterDelay(ARRIVED + SnowHands.AFTER + 15, () -> {
			check(helper, !SnowHands.lends(v, player) && !StreetFolk.held(v), "it's gone, and so are they");
			v.discard();
			child.discard();
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60, skyAccess = true, environment = "jaymoskingdoms-test:snow_town")
	public void aGiftedOneMakesSnowForChildren(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Villager child = child(helper, 3.5, 3.5), gifted = person(helper, 5.5, 5.5, Temperaments.Temperament.BRAVE, false);
		final Method make = Class.forName("com.jaymospowers.power.cryo.CryoGift").getDeclaredMethod("snowForChildren", ServerLevel.class, PathfinderMob.class);
		make.setAccessible(true);
		helper.runAfterDelay(10, step(helper, () -> {
			day(helper.getLevel());
			check(helper, (boolean) make.invoke(null, helper.getLevel(), gifted), "snow comes down round the child (dark %s, sky %s, near %s, on %s)", helper.getLevel().isDarkOutside(),
				helper.getLevel().canSeeSky(child.blockPosition()), child.distanceTo(gifted), helper.getLevel().getBlockState(child.blockPosition()));
			check(helper, SnowPlayTests.layers(helper) > 20, "a good patch (%s)", SnowPlayTests.layers(helper));
			check(helper, !(boolean) make.invoke(null, helper.getLevel(), gifted), "once is enough while it lies");
			child.discard();
			gifted.discard();
			helper.succeed();
		}));
	}
}
