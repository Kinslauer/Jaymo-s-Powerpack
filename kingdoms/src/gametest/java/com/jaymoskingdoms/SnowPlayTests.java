package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.jaymoskingdoms.disasters.Avalanches;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Kitchen's snow play (Andy's split, 2026-12-24): anyone's ball stops at 2 blocks across, anyone's snow coats but never
 * freezes solid, and a big ball hurts and floors but never kills. Cryokinesis' snow freezes solid and packs a Flash Freeze
 * shell thicker, never hurting; their giant ball draws on lying snow, hurts packed, and swallows soft. Kitchen is reached by reflection, as Kingdoms does.
 */
public final class SnowPlayTests {
	private static final String SNOW = "com.jaymoskitchen.snow.";

	static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	static Class<?> kitchen(final String name) throws ReflectiveOperationException {
		return Class.forName(SNOW + name);
	}

	static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest(environment = "jaymoskingdoms-test:snow_play")
	public void anyonesBallStopsAtTwoBlocks(final GameTestHelper helper) throws ReflectiveOperationException {
		final Class<?> kind = kitchen("entity.BigSnowballEntity");
		final Object ball = kind.getConstructor(Level.class, double.class, double.class, double.class).newInstance(helper.getLevel(), 0.0, 0.0, 0.0);
		final Method set = kind.getMethod("setSize", float.class), get = kind.getMethod("getSize");
		set.invoke(ball, 5.0F);
		check(helper, (float) get.invoke(ball) == 2.0F, "anyone's ball stops at 2 blocks (got %s)", get.invoke(ball));
		kind.getMethod("raiseSizeCap", float.class).invoke(ball, 5.0F);
		set.invoke(ball, 5.0F);
		check(helper, (float) get.invoke(ball) == 5.0F, "a Cryo's grows past it (got %s)", get.invoke(ball));
		helper.succeed();
	}

	@GameTest(environment = "jaymoskingdoms-test:snow_play")
	public void anyonesSnowCoatsButNeverFreezes(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		final Class<?> frost = kitchen("util.SnowFrost");
		final Method hit = frost.getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
		for (int i = 0; i < 40; i++) {
			hit.invoke(null, helper.getLevel(), husk, 2.0F, false, null);
		}
		final float points = (float) frost.getMethod("points", LivingEntity.class).invoke(null, husk);
		check(helper, points > 0.0F && points < 6.0F, "the snow builds up but stops short of ice (got %s)", points);
		check(helper, !(boolean) frost.getMethod("isFrozen", LivingEntity.class).invoke(null, husk), "never frozen solid");
		helper.succeed();
	}

	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:snow_play")
	public void aBigBallHurtsButNeverKills(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 6));
		husk.setHealth(6.0F);
		final Player thrower = helper.makeMockPlayer(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 2.0));
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, husk, 4.5, 6.5);
			thrower.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			thrower.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, husk.position().add(0.0, 1.0, 0.0));
			kitchen("entity.BigSnowballEntity").getMethod("spawnThrown", ServerLevel.class, Player.class, float.class, float.class, boolean.class)
				.invoke(null, helper.getLevel(), thrower, 2.0F, 1.0F, true);
		}));
		helper.succeedWhen(() -> {
			check(helper, husk.isAlive(), "a snowball killed it");
			check(helper, husk.getHealth() < 6.0F, "the ball hurts (still %s, baby %s)", husk.getHealth(), husk.isBaby());
			check(helper, husk.getHealth() >= 1.0F, "and leaves half a heart (got %s)", husk.getHealth());
		});
	}

	/** Someone with Cryokinesis, whose snow freezes people solid. */
	static ServerPlayer cryo(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		@SuppressWarnings("unchecked")
		final AttachmentType<Identifier> power = (AttachmentType<Identifier>) Class.forName("com.jaymospowers.core.Powers").getField("POWER").get(null);
		player.setAttached(power, Identifier.fromNamespaceAndPath("jaymospowers", "cryo"));
		return player;
	}

	// (by itself: a Cryo of another of these tests sometimes caught it in their cold)
	@GameTest(maxTicks = 320, environment = "jaymoskingdoms-test:cryo_ice")
	public void cryosSnowFreezesSolidAndNeverHurts(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		final float whole = husk.getHealth();
		final Player thrower = cryo(helper);
		final Class<?> frost = kitchen("util.SnowFrost"), hooks = kitchen("SnowHooks");
		final Method hit = hooks.getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
		final Method solid = hooks.getMethod("frozen", LivingEntity.class);
		for (int i = 0; i < 40 && !(boolean) solid.invoke(null, husk); i++) {
			hit.invoke(null, helper.getLevel(), husk, 0.4F, false, thrower);
		}
		check(helper, (boolean) solid.invoke(null, husk), "Cryo's snow freezes solid (points %s)",
			frost.getMethod("points", LivingEntity.class).invoke(null, husk));
		// it breaks out by itself (ten cracks, one every 15 ticks), unharmed, and stays out. (Looked at within the seven
		// seconds a body with no mind to walk off can stand in the powder snow the ice leaves before that hurts.)
		helper.runAfterDelay(100, () -> check(helper, husk.getHealth() == whole, "the ice hurt it: %s of %s, by %s of %s (most health %s: %s)", husk.getHealth(), whole, husk.getLastDamageSource(),
			husk.getLastDamageSource() == null ? null : husk.getLastDamageSource().getEntity(), husk.getMaxHealth(),
			husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).getModifiers()));
		helper.runAfterDelay(230, () -> {
			try {
				check(helper, !(boolean) solid.invoke(null, husk), "it got out");
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException(e.toString());
			}
			check(helper, husk.getHealth() == whole, "the cold hurt it: %s of %s, by %s (baby %s)", husk.getHealth(), whole, husk.getLastDamageSource(), husk.isBaby());
			thrower.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 160, environment = "jaymoskingdoms-test:snow_play")
	public void snowPacksACryosShell(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		final ServerPlayer caster = cryo(helper);
		final Class<?> freeze = Class.forName("com.jaymospowers.power.cryo.CryoFlashFreeze");
		final Method encase = freeze.getDeclaredMethod("encase", ServerPlayer.class, LivingEntity.class, int.class);
		encase.setAccessible(true);
		encase.invoke(null, caster, husk, 40);
		// Frostbite shows on it as ice
		@SuppressWarnings("unchecked")
		final AttachmentType<Integer> ice = (AttachmentType<Integer>) kitchen("SnowHooks").getField("ICE").get(null);
		check(helper, husk.getAttachedOrElse(ice, 0) == 2, "two stacks show as ice (got %s)", husk.getAttachedOrElse(ice, 0));
		final Method burst = kitchen("util.SnowFrost").getMethod("impactAt", ServerLevel.class, Vec3.class, int.class, LivingEntity.class);
		final Method jailed = freeze.getMethod("jailed", LivingEntity.class);
		for (int i = 0; i < 20; i++) {
			burst.invoke(null, helper.getLevel(), husk.position().add(0.0, 1.0, 1.2), 1, null);
		}
		helper.runAfterDelay(65, () -> check(helper, jail(helper, jailed, husk), "packed, the shell outlasts its two seconds"));
		helper.runAfterDelay(110, () -> {
			check(helper, !jail(helper, jailed, husk), "but holds no more than twice as long");
			caster.discard();
			helper.succeed();
		});
	}

	/** How long (ticks) a new body is given to settle, before {@link #place} puts it where the test wants it. */
	static final int ARRIVED = 5;

	static void place(final GameTestHelper helper, final Entity body, final double x, final double z) {
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		body.snapTo(at.x, at.y, at.z, body.getYRot(), body.getXRot());
		body.setDeltaMovement(Vec3.ZERO);
	}

	private static Method giant(final String name, final Class<?>... of) throws ReflectiveOperationException {
		final Method m = Class.forName("com.jaymospowers.power.cryo.CryoGiant").getDeclaredMethod(name, of);
		m.setAccessible(true);
		return m;
	}

	/** Lets a check that reaches the other mods by reflection run in a delayed step. */
	interface Step {
		void run() throws ReflectiveOperationException;
	}

	static Runnable step(final GameTestHelper helper, final Step step) {
		return () -> {
			try {
				step.run();
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException(e + " " + e.getCause());
			}
		};
	}

	@GameTest(maxTicks = 160, environment = "jaymoskingdoms-test:snow_play")
	public void cryosGiantBallDrawsOnSnowAndHurts(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		for (int x = 0; x < 4; x++) {
			for (int z = 0; z < 4; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
			}
		}
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		final float whole = husk.getHealth();
		final ServerPlayer thrower = cryo(helper);
		final Method held = kitchen("SnowHooks").getMethod("held", Player.class);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, thrower, 1.5, 1.5);
			place(helper, husk, 6.5, 6.5);
			giant("press", ServerPlayer.class).invoke(null, thrower);
			check(helper, (float) held.invoke(null, thrower) > 0.0F, "a ball rises over their head");
		}));
		helper.runAfterDelay(ARRIVED + 50, step(helper, () -> {
			final float most = (float) giant("most", Player.class).invoke(null, thrower);
			final float size = (float) held.invoke(null, thrower);
			check(helper, size > 0.9F && size <= most + 0.01F, "it grew to %s of %s", size, most);
			int layers = 0;
			for (int x = 0; x < 4; x++) {
				for (int z = 0; z < 4; z++) {
					final var state = helper.getBlockState(new BlockPos(x, 1, z));
					layers += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
				}
			}
			check(helper, layers < 48, "the snow went into it (%s layers left of 48)", layers);
			place(helper, thrower, 1.5, 1.5);
			thrower.lookAt(EntityAnchorArgument.Anchor.EYES, husk.position().add(0.0, 0.5, 0.0));
			giant("release", ServerPlayer.class).invoke(null, thrower);
			check(helper, (float) held.invoke(null, thrower) == 0.0F, "let go, it's thrown");
		}));
		helper.runAfterDelay(ARRIVED + 110, step(helper, () -> {
			@SuppressWarnings("unchecked")
			final AttachmentType<Integer> ice = (AttachmentType<Integer>) kitchen("SnowHooks").getField("ICE").get(null);
			check(helper, husk.getHealth() < whole, "an ice ball hurts (%s of %s)", husk.getHealth(), whole);
			check(helper, husk.getAttachedOrElse(ice, 0) > 0, "and lays Frostbite");
			thrower.discard();
			helper.succeed();
		}));
	}

	@GameTest(maxTicks = 160, environment = "jaymoskingdoms-test:snow_play")
	public void aSoftGiantSwallowsAndNeverHurts(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		final float whole = husk.getHealth();
		final ServerPlayer thrower = cryo(helper);
		final Class<?> hooks = kitchen("SnowHooks");
		final Method inside = hooks.getMethod("inside", LivingEntity.class);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, thrower, 1.5, 1.5);
			place(helper, husk, 6.5, 6.5);
			hooks.getMethod("raise", ServerPlayer.class, float.class, boolean.class).invoke(null, thrower, 3.0F, false);
			thrower.lookAt(EntityAnchorArgument.Anchor.EYES, husk.position().add(0.0, 0.5, 0.0));
			hooks.getMethod("hurl", ServerPlayer.class, boolean.class, float.class, double.class).invoke(null, thrower, false, 0.0F, 1.0);
		}));
		final boolean[] in = new boolean[1];
		helper.onEachTick(step(helper, () -> in[0] |= (boolean) inside.invoke(null, husk)));
		helper.runAfterDelay(ARRIVED + 80, () -> {
			check(helper, in[0], "it took them in");
			check(helper, husk.getHealth() == whole, "and never hurt (%s of %s)", husk.getHealth(), whole);
			thrower.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60, environment = "jaymoskingdoms-test:snow_play")
	public void aSkaterDrivesABallAhead(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer skater = cryo(helper);
		final Class<?> ball = kitchen("entity.BigSnowballEntity"), hooks = kitchen("SnowHooks");
		final Vec3 from = helper.absoluteVec(new Vec3(3.0, 1.0, 1.5));
		final Entity it = (Entity) ball.getConstructor(Level.class, double.class, double.class, double.class)
			.newInstance(helper.getLevel(), from.x, from.y, from.z);
		ball.getMethod("setSize", float.class).invoke(it, 1.0F);
		ball.getMethod("setState", int.class).invoke(it, 0);
		helper.getLevel().addFreshEntity(it);
		final Method skate = hooks.getMethod("skate", ServerPlayer.class, Vec3.class);
		final Vec3 way = new Vec3(0.25, 0.0, 0.0);
		for (int i = 1; i <= 12; i++) {
			final double x = 1.0 + way.x * i;
			helper.runAfterDelay(ARRIVED + i, step(helper, () -> {
				place(helper, skater, x, 1.5);
				skate.invoke(null, skater, way);
			}));
		}
		helper.runAfterDelay(ARRIVED + 16, () -> {
			check(helper, it.getX() - from.x > 1.5, "it rolled ahead of them (%s blocks)", it.getX() - from.x);
			it.discard();
			skater.discard();
			helper.succeed();
		});
	}

	/**
	 * The hillside is taken down again: it stands over the plots of the tests after, and an eagle there flies up into it. The slide
	 * is stopped too: left to run on, it kills that eagle and lies on the open ground of the next test.
	 */
	private static void level(final GameTestHelper helper) {
		Avalanches.clear();
		for (final BlockPos pos : BlockPos.betweenClosed(-8, 0, -9, 34, 30, 9)) {
			if (!helper.getBlockState(pos).isAir()) {
				helper.setBlock(pos, Blocks.AIR);
			}
		}
		// (and what it still had tumbling through the air)
		final AABB hill = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(48.0);
		helper.getLevel().getEntitiesOfClass(FallingBlockEntity.class, hill).forEach(Entity::discard);
	}

	/** (By itself: a slide runs on well past its own plot.) */
	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:avalanche")
	public void aGiantBringsASnowySlopeDown(final GameTestHelper helper) {
		// a hillside under snow, falling a block for each block out, and a flat top behind it
		for (int x = -8; x <= 20; x++) {
			final int top = 26 - Math.max(0, x);
			for (int z = -9; z <= 9; z++) {
				helper.setBlock(new BlockPos(x, top - 1, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, top, z), Blocks.SNOW_BLOCK);
			}
		}
		final ServerLevel level = helper.getLevel();
		check(helper, !Avalanches.loose(level, helper.absoluteVec(new Vec3(0.5, 12.0, 0.5))), "nothing slides from under the hill");
		final BlockPos high = new BlockPos(3, 23, 0);
		check(helper, Avalanches.loose(level, helper.absoluteVec(new Vec3(3.5, 24.0, 0.5))), "the slope lets go");
		helper.succeedWhen(() -> {
			check(helper, !helper.getBlockState(high).is(Blocks.SNOW_BLOCK), "the snow up there went down");
			level(helper);
		});
	}

	private static boolean jail(final GameTestHelper helper, final Method jailed, final LivingEntity who) {
		try {
			return (boolean) jailed.invoke(null, who);
		} catch (final ReflectiveOperationException e) {
			throw helper.assertionException(e.toString());
		}
	}

	/** Snow {@code layers} deep all over the floor. */
	static void snow(final GameTestHelper helper, final int layers) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers));
			}
		}
	}

	static int layers(final GameTestHelper helper) {
		int layers = 0;
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				final var state = helper.getBlockState(new BlockPos(x, 1, z));
				layers += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
			}
		}
		return layers;
	}

	/** The living snowmen {@code by} woke. */
	private static List<PathfinderMob> snowmen(final GameTestHelper helper, final ServerPlayer by) throws ReflectiveOperationException {
		final Method theirs = kitchen("SnowHooks").getMethod("theirs", ServerPlayer.class, Entity.class);
		final List<PathfinderMob> out = new ArrayList<>();
		for (final PathfinderMob mob : helper.getLevel().getEntitiesOfClass(PathfinderMob.class, by.getBoundingBox().inflate(24.0), Entity::isAlive)) {
			if ((boolean) theirs.invoke(null, by, mob)) {
				out.add(mob);
			}
		}
		return out;
	}

	/** No cooldown left on any of {@code player}'s Cryokinesis. */
	private static void ready(final ServerPlayer player) throws ReflectiveOperationException {
		final Class<?> power = Class.forName("com.jaymospowers.power.cryo.CryoPower");
		power.getMethod("refresh", ServerPlayer.class).invoke(power.getField("INSTANCE").get(null), player);
	}

	/** Sneak + Z. */
	private static void press(final ServerPlayer player) throws ReflectiveOperationException {
		final Class<?> snowmen = Class.forName("com.jaymospowers.power.cryo.CryoSnowmen");
		final Method press = snowmen.getDeclaredMethod("press", ServerPlayer.class);
		press.setAccessible(true);
		press.invoke(null, player);
	}

	/** Cryokinesis raises a snowman out of lying snow: it fights for whoever raised it, and a fresh awakening keeps one. */
	// (by itself: the cold of another of these tests' Cryos reached its maker)
	@GameTest(maxTicks = 260, environment = "jaymoskingdoms-test:cryo_snowman")
	public void aSnowmanRisesAndFights(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		snow(helper, 4);
		final ServerPlayer maker = cryo(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		final float whole = husk.getHealth();
		final PathfinderMob[] first = {null};
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, maker, 1.5, 1.5);
			place(helper, husk, 6.5, 6.5);
			maker.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(3.5, 1.5, 4.5)));
			final int before = layers(helper);
			press(maker);
			final List<PathfinderMob> woken = snowmen(helper, maker);
			check(helper, woken.size() == 1, "one snowman stands up (got %s)", woken.size());
			check(helper, layers(helper) <= before - 10, "out of the snow (%s layers, now %s)", before, layers(helper));
			first[0] = woken.getFirst();
			maker.setLastHurtMob(husk);
		}));
		helper.runAfterDelay(ARRIVED + 120, step(helper, () -> {
			check(helper, first[0].isAlive(), "it's still there");
			check(helper, husk.getHealth() < whole, "its ice shards hurt who its maker fights (target %s, %s of %s)", first[0].getTarget(), husk.getHealth(), whole);
			check(helper, maker.getHealth() == maker.getMaxHealth(), "and never its maker (%s, %s of %s, hurt by %s)", maker.getScoreboardName(), maker.getHealth(), maker.getMaxHealth(),
				maker.getLastDamageSource() == null ? "nothing lately" : maker.getLastDamageSource().getMsgId() + " of " + maker.getLastDamageSource().getEntity());
			ready(maker);
			// (looking up at the roof, it stands up in front of them, not on the floor above)
			maker.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(3.5, 8.0, 3.5)));
			press(maker);
			final List<PathfinderMob> woken = snowmen(helper, maker);
			check(helper, woken.size() == 1 && woken.getFirst() != first[0], "a second takes the place of the first (%s awake)", woken.size());
			check(helper, Math.abs(woken.getFirst().getY() - maker.getY()) < 1.5, "on their own floor (%s off)", woken.getFirst().getY() - maker.getY());
			woken.getFirst().discard();
			maker.discard();
			helper.succeed();
		}));
	}

	/** A snowman someone built wakes with no pumpkin; ridden, it grows by a ball, and Sneak alone gets its rider down. */
	@GameTest(maxTicks = 160, environment = "jaymoskingdoms-test:snow_play")
	public void aBuiltSnowmanWakesAndGrows(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer maker = cryo(helper);
		final Class<?> kind = kitchen("entity.BigSnowballEntity");
		final PathfinderMob[] it = {null};
		final float[] tall = {0.0F};
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, maker, 1.5, 1.5);
			final Vec3 at = helper.absoluteVec(new Vec3(5.0, 1.0, 1.5));
			final Entity low = (Entity) kind.getConstructor(Level.class, double.class, double.class, double.class).newInstance(helper.getLevel(), at.x, at.y, at.z);
			kind.getMethod("setSize", float.class).invoke(low, 1.9F);
			final Entity high = (Entity) kind.getConstructor(Level.class, double.class, double.class, double.class).newInstance(helper.getLevel(), at.x, at.y + 1.9, at.z);
			kind.getMethod("setSize", float.class).invoke(high, 1.3F);
			kind.getMethod("stackOn", kind).invoke(high, low);
			kind.getMethod("makeStackBase").invoke(low);
			helper.getLevel().addFreshEntity(low);
			helper.getLevel().addFreshEntity(high);
			maker.lookAt(EntityAnchorArgument.Anchor.EYES, at.add(0.0, 1.0, 0.0));
			press(maker);
			final List<PathfinderMob> woken = snowmen(helper, maker);
			check(helper, woken.size() == 1, "it wakes (%s awake)", woken.size());
			it[0] = woken.getFirst();
			tall[0] = it[0].getBbHeight();
			check(helper, low.isRemoved() && high.isRemoved(), "its balls are it now");
			check(helper, tall[0] > 3.1F, "as tall as it was built (%s)", tall[0]);
			check(helper, maker.startRiding(it[0]), "a Cryo rides it");
			maker.setShiftKeyDown(true);
			final Class<?> snowmen = Class.forName("com.jaymospowers.power.cryo.CryoSnowmen");
			final Method grow = snowmen.getDeclaredMethod("grow", ServerPlayer.class);
			grow.setAccessible(true);
			check(helper, (boolean) grow.invoke(null, maker), "the key is the snowman's");
			check(helper, it[0].getBbHeight() > tall[0] + 1.0F, "it grows by a ball (%s to %s)", tall[0], it[0].getBbHeight());
		}));
		helper.runAfterDelay(ARRIVED + 20, step(helper, () -> {
			check(helper, maker.getVehicle() == it[0], "Sneak with the key keeps them up");
			maker.setShiftKeyDown(false);
		}));
		helper.runAfterDelay(ARRIVED + 24, step(helper, () -> maker.setShiftKeyDown(true)));
		helper.runAfterDelay(ARRIVED + 42, step(helper, () -> {
			check(helper, maker.getVehicle() == null, "Sneak alone gets them down");
			it[0].discard();
			maker.discard();
			helper.succeed();
		}));
	}

	/** The Blizzard raises snowmen of its own, and they go with it. */
	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:snow_play")
	public void theBlizzardRaisesSnowmen(final GameTestHelper helper) throws ReflectiveOperationException {
		for (int x = -6; x < 14; x++) {
			for (int z = -6; z < 14; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerPlayer maker = cryo(helper);
		final Class<?> blizzard = Class.forName("com.jaymospowers.power.cryo.CryoBlizzard");
		final Method start = blizzard.getDeclaredMethod("start", ServerPlayer.class), end = blizzard.getDeclaredMethod("end", ServerPlayer.class, boolean.class);
		start.setAccessible(true);
		end.setAccessible(true);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, maker, 3.5, 3.5);
			start.invoke(null, maker);
		}));
		helper.runAfterDelay(ARRIVED + 40, step(helper, () -> {
			final int up = snowmen(helper, maker).size();
			check(helper, up >= 1 && up <= 2, "a fresh Blizzard raises up to two (got %s)", up);
			end.invoke(null, maker, false);
			check(helper, snowmen(helper, maker).isEmpty(), "they go with it");
			maker.discard();
			helper.succeed();
		}));
	}

	private static Method cryoMove(final String name, final String method, final Class<?>... of) throws ReflectiveOperationException {
		final Method m = Class.forName("com.jaymospowers.power.cryo." + name).getDeclaredMethod(method, of);
		m.setAccessible(true);
		return m;
	}

	/** Turned to look {@code at} something, body and all. */
	private static void face(final ServerPlayer who, final Entity at) {
		who.lookAt(EntityAnchorArgument.Anchor.EYES, at.getEyePosition());
		who.setYHeadRot(who.getYRot());
	}

	/** A Blizzard's snow drifts: thin and patchy in the open, deep behind a wall, and it piles up. (By itself: it reaches the plots beside its own.) */
	@GameTest(maxTicks = 500, skyAccess = true, environment = "jaymoskingdoms-test:cryo_blizzard")
	public void theBlizzardDriftsBehindWalls(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		for (int z = 0; z < 8; z++) {
			helper.setBlock(new BlockPos(5, 1, z), Blocks.STONE);
			helper.setBlock(new BlockPos(5, 2, z), Blocks.STONE);
		}
		final ServerPlayer caller = cryo(helper);
		final Method depth = cryoMove("CryoBlizzard", "depth", ServerLevel.class, Vec3.class, BlockPos.class);
		final Method start = cryoMove("CryoBlizzard", "start", ServerPlayer.class), end = cryoMove("CryoBlizzard", "end", ServerPlayer.class, boolean.class);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			OpenSky.over(helper);
			place(helper, caller, 1.5, 3.5);
			final Vec3 from = caller.position();
			final int lee = (int) depth.invoke(null, helper.getLevel(), from, helper.absolutePos(new BlockPos(6, 1, 3)));
			final int open = (int) depth.invoke(null, helper.getLevel(), from, helper.absolutePos(new BlockPos(4, 1, 3)));
			check(helper, lee == 7, "deep behind the wall (got %s)", lee);
			check(helper, open >= 1 && open <= 3, "thin before it (got %s)", open);
			start.invoke(null, caller);
		}));
		// (where each flake falls is chance, so it gets the time it needs)
		helper.succeedWhen(step(helper, () -> {
			int most = 0;
			for (int z = 0; z < 8; z++) {
				final var state = helper.getBlockState(new BlockPos(6, 1, z));
				most = Math.max(most, state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0);
			}
			check(helper, most >= 2, "it piled up behind the wall (deepest %s)", most);
			end.invoke(null, caller, false);
			caller.discard();
		}));
	}

	/** Sprint + X: the snow uphill comes down past whoever called it, and takes others with it. (By itself, as the giant's.) */
	@GameTest(maxTicks = 300, environment = "jaymoskingdoms-test:cryo_avalanche")
	public void cryoBringsTheSlopeAboveDown(final GameTestHelper helper) throws ReflectiveOperationException {
		for (int x = -8; x <= 34; x++) {
			final int top = 26 - Math.clamp(x, 0, 24);
			for (int z = -9; z <= 9; z++) {
				helper.setBlock(new BlockPos(x, top - 1, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, top, z), Blocks.SNOW_BLOCK);
			}
		}
		final ServerPlayer caller = cryo(helper);
		final Husk foe = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(20, 7, 3));
		final Method slope = cryoMove("CryoWall", "slope", ServerPlayer.class);
		final Vec3 at = helper.absoluteVec(new Vec3(16.5, 11.0, 0.5));
		final boolean[] called = {false};
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			caller.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			caller.setOnGround(true);
			check(helper, (boolean) slope.invoke(null, caller), "the snow above lets go");
			called[0] = true;
		}));
		final BlockPos high = new BlockPos(4, 22, 0);
		helper.succeedWhen(() -> {
			check(helper, called[0], "not called yet");
			check(helper, !helper.getBlockState(high).is(Blocks.SNOW_BLOCK), "the snow uphill went down");
			check(helper, foe.getHealth() < foe.getMaxHealth(), "it caught the one below");
			check(helper, caller.getHealth() == caller.getMaxHealth(), "it hurt whoever called it (%s)", caller.getHealth());
			check(helper, helper.getLevel().getBlockState(BlockPos.containing(at)).isAir(), "it buried whoever called it");
			caller.discard();
			level(helper);
		});
	}

	/** Ice Slide packs thin snow into a track: quicker once it has set, and others go over on it. */
	@GameTest(maxTicks = 160, environment = "jaymoskingdoms-test:snow_play")
	public void aSlidePacksATrack(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		snow(helper, 1);
		final ServerPlayer skater = cryo(helper);
		final Method skate = cryoMove("CryoTracks", "skate", ServerPlayer.class, Vec3.class), glide = cryoMove("CryoTracks", "glide", Player.class);
		final Method slip = cryoMove("CryoTracks", "slip", ServerLevel.class, LivingEntity.class, Vec3.class, long.class);
		final Method packed = kitchen("SnowHooks").getMethod("packed", net.minecraft.world.level.block.state.BlockState.class);
		final Vec3 way = new Vec3(0.3, 0.0, 0.0);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			for (double x = 1.5; x < 6.0; x += 0.5) {
				place(helper, skater, x, 3.5);
				skater.setOnGround(true);
				skate.invoke(null, skater, way);
			}
			check(helper, (boolean) packed.invoke(null, helper.getBlockState(new BlockPos(3, 1, 3))), "the snow is packed");
			check(helper, (boolean) packed.invoke(null, helper.getBlockState(new BlockPos(3, 1, 4))), "and beside it");
			check(helper, helper.getBlockState(new BlockPos(3, 1, 6)).is(Blocks.SNOW), "but no wider");
			check(helper, (double) glide.invoke(null, skater) == 1.0, "a fresh track is no quicker");
		}));
		helper.runAfterDelay(ARRIVED + 50, step(helper, () -> {
			place(helper, skater, 3.5, 3.5);
			skater.setOnGround(true);
			skate.invoke(null, skater, way);
			check(helper, (double) glide.invoke(null, skater) > 1.0, "a set one is");
			// (made only now, so nothing has had it off its feet before)
			final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
			slip.invoke(null, helper.getLevel(), husk, way, helper.getLevel().getGameTime());
			final Object down = Class.forName("com.jaymospowers.core.wounds.Tripped").getMethod("tripped", Entity.class).invoke(null, husk);
			check(helper, (boolean) down, "whoever slips goes down (baby %s, alive %s, of %s)", husk.isBaby(), husk.isAlive(), husk.getHealth());
			skater.discard();
			helper.succeed();
		}));
	}

	/** An Ice Throw locks in the air with a giant ball coming at it, and with a fireball. */
	@GameTest(maxTicks = 120, environment = "jaymoskingdoms-test:snow_play")
	public void anIceThrowLocksInTheAir(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer one = cryo(helper);
		final Husk other = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 1));
		final Method ice = cryoMove("CryoSpikes", "iceThrow", ServerPlayer.class, boolean.class);
		final Method clashing = kitchen("SnowHooks").getMethod("clashing", LivingEntity.class);
		final net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball[] shot = {null};
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, one, 1.0, 1.5);
			face(one, other);
			ready(one);
			final Vec3 back = one.getEyePosition().subtract(other.getEyePosition()).normalize();
			shot[0] = new net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball(helper.getLevel(), other, back, 0);
			final Vec3 mid = one.getEyePosition().lerp(other.getEyePosition(), 0.6);
			shot[0].setPos(mid.x, mid.y - 0.5, mid.z);
			shot[0].setDeltaMovement(back.scale(0.3));
			helper.getLevel().addFreshEntity(shot[0]);
			ice.invoke(null, one, false);
		}));
		helper.runAfterDelay(ARRIVED + 6, step(helper, () -> {
			check(helper, (boolean) clashing.invoke(null, one), "the lump and the fireball lock");
			check(helper, shot[0].isAlive(), "the fireball is held");
			one.discard();
		}));
		helper.runAfterDelay(ARRIVED + 12, step(helper, () -> {
			check(helper, !(boolean) clashing.invoke(null, other), "it ends when one of them is gone");
			shot[0].discard();
			helper.succeed();
		}));
	}

	/** Two Frost Breaths meeting lock into a beam battle. */
	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:snow_play")
	public void frostBreathsLock(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer one = cryo(helper), two = cryo(helper);
		final Method start = cryoMove("CryoBreath", "start", ServerPlayer.class);
		final Method clashing = Class.forName("com.jaymospowers.core.BeamClash").getMethod("clashing", LivingEntity.class);
		helper.runAfterDelay(ARRIVED, step(helper, () -> {
			place(helper, one, 1.0, 4.5);
			place(helper, two, 7.0, 4.5);
			face(one, two);
			face(two, one);
			ready(one);
			ready(two);
			start.invoke(null, one);
			start.invoke(null, two);
		}));
		helper.runAfterDelay(ARRIVED + 5, step(helper, () -> {
			check(helper, (boolean) clashing.invoke(null, one) && (boolean) clashing.invoke(null, two), "the breaths lock");
			one.discard();
			two.discard();
			helper.succeed();
		}));
	}
}
