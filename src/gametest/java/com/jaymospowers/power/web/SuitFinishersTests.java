package com.jaymospowers.power.web;

import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.WebFinishersTests;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.fight.Style;
import com.jaymospowers.rig.ArmFinishers;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOcto;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The symbiote's tendrils' finishers and the Octo Core's arms': the kill, the spare, the others they take, the host set free and the slams from a grab. */
public final class SuitFinishersTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer stand(GameTestHelper helper) {
		for (int i = 0; i < 64; i++) {
			helper.setBlock(i & 7, 0, i >> 3, Blocks.STONE);
		}
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 1.0, 2.0));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}

	/** Somebody with the suit on, trusted enough for all of it. */
	private static ServerPlayer host(GameTestHelper helper) {
		ServerPlayer player = stand(helper);
		WebSymbiote.set(player, new WebSymbioteState(true, 80, 0, 0, WebSymbioteState.SUIT, 0, 80, WebSymbioteStrain.BLACK.id()));
		check(helper, SuitFinishers.applies(player), "bare hands and the suit on");
		return player;
	}

	/** Somebody with the arms out, at the Core's highest. */
	private static ServerPlayer wearer(GameTestHelper helper) {
		ServerPlayer player = stand(helper);
		ItemStack core = RigOcto.stack();
		core.set(Rig.CHARGE, Rig.MAX_CHARGE);
		core.set(Rig.XP, Rig.LEVEL_XP[Rig.LEVEL_XP.length - 1]);
		player.setItemSlot(EquipmentSlot.CHEST, core);
		player.setAttached(RigOcto.STATE, RigOcto.OUT);
		check(helper, ArmFinishers.applies(player), "bare hands and the arms out");
		return player;
	}

	private static Mob body(GameTestHelper helper, EntityType<? extends Mob> type, double x, double z) {
		Mob mob = helper.spawn(type, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		mob.setBaby(false);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		mob.setYRot(180.0F);
		mob.setYBodyRot(180.0F);
		mob.setYHeadRot(180.0F);
		// (a weapon of theirs would be wrenched from them instead: AmbushesTests)
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return mob;
	}

	/** {@code mob} taken by one of {@code strain}, for tests outside this package. */
	public static void take(net.minecraft.server.level.ServerLevel level, Mob mob, WebSymbioteStrain strain) {
		WebInhabit.inhabit(level, mob, strain);
	}

	private static void only(ServerPlayer player, Kind kind) {
		WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(), ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB),
			ExecutionPicks.THESE, List.of(kind.ordinal())));
	}

	private static void leave(GameTestHelper helper, ServerPlayer player, LivingEntity... bodies) {
		for (LivingEntity body : bodies) {
			body.discard();
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	/** {@code kind} on a guard just broken, by the held click: it has to begin. */
	private static void press(GameTestHelper helper, ServerPlayer player, Mob body, Kind kind, boolean kill) {
		only(player, kind);
		Opening.offer(body, true);
		WebFinishersTests.press(player, body, kill);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == kind, "%s begins on the press, not %s", kind, Finishers.of(player));
	}

	@GameTest
	public void everySceneKeepsItsMovesTime(GameTestHelper helper) {
		List<Kind> all = new ArrayList<>(SuitFinishers.ALL);
		all.addAll(ArmFinishers.ALL);
		int scenes = 0;
		for (Kind kind : Kind.values()) {
			if (!kind.suit() && !kind.arms()) {
				continue;
			}
			scenes++;
			Scene scene = Stage.scene(kind);
			check(helper, scene != null && scene.length == kind.length && scene.kill == kind.kill(), "%s and its scene are the same length and land together", kind);
			check(helper, all.contains(kind), "%s comes to somebody", kind);
			float[] end = scene.me.sample(scene.length, new float[Scene.CHANNELS]);
			check(helper, Math.abs(end[Scene.UP]) < 0.2F && Math.abs(end[Scene.FLIP] % 360.0F) < 1.0F, "%s ends with you on your feet", kind);
			float[] down = scene.foe.sample(scene.length, new float[Scene.CHANNELS]);
			check(helper, down[Scene.AIR] == 0.0F && Math.abs(down[Scene.UP] - Scene.LYING) < 0.25F, "%s ends with them flat on the floor, not %s off it", kind, down[Scene.UP]);
		}
		check(helper, scenes == 7 && all.size() == 7, "seven of them, not %s", scenes);
		helper.succeed();
	}

	@GameTest
	public void theyComeWithTheBondAndTheCore(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		WebSymbiote.set(player, WebSymbiote.state(player).withBond(10));
		check(helper, !SuitFinishers.applies(player), "none before there are tendrils");
		WebSymbiote.set(player, WebSymbiote.state(player).withBond(35));
		check(helper, SuitFinishers.ALL.stream().filter(k -> SuitFinishers.has(player, k)).count() == 3, "three with the tendrils");
		int web = ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB);
		var page = WithinExecutions.page(player, Style.FIST, ItemStack.EMPTY);
		check(helper, page.rows().stream().filter(r -> r.what() == web).count() == 5, "the five on the page, and nobody else's");
		check(helper, page.rows().stream().filter(r -> r.what() == web && r.lock().equals(ExecutionPicks.BOND_LOCK)).count() == 2, "two of them still shut");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 140)
	public void swungThroughEverybodyNear(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 3.6), other = body(helper, EntityTypes.HUSK, 5.9, 3.0);
		float had = other.getHealth();
		press(helper, player, husk, Kind.Y_WHIRL, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, !husk.isAlive(), "they're dead");
			check(helper, other.getHealth() < had, "and the one beside them was hit by them");
			leave(helper, player, husk, other);
		});
	}

	@GameTest(maxTicks = 140)
	public void leaptUpWithAndDrivenIn(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 3.6);
		double floor = player.getY();
		press(helper, player, husk, Kind.Y_CRASH, true);
		// (the leap is only drawn: the two of them stay where they are for the server)
		Scene scene = Stage.scene(Kind.Y_CRASH);
		float top = 0.0F;
		for (int t = 0; t < scene.length; t++) {
			top = Math.max(top, scene.me.sample(t, new float[Scene.CHANNELS])[Scene.UP]);
		}
		check(helper, top > 2.0F, "from high up, not %s", top);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !husk.isAlive(), "they're dead and it's over");
			check(helper, Math.abs(player.getY() - floor) < 0.6 && player.isAlive(), "and you're none the worse");
			leave(helper, player, husk);
		});
	}

	@GameTest(maxTicks = 140)
	public void spikesHoldUpWhoeverIsNear(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 3.6), other = body(helper, EntityTypes.IRON_GOLEM, 5.6, 4.0), near = body(helper, EntityTypes.HUSK, 1.6, 4.4);
		near.setNoAi(false);
		near.setHealth(near.getMaxHealth());
		double floor = near.getY();
		double[] top = {floor};
		boolean[] had = {false};
		press(helper, player, husk, Kind.Y_SPIKES, true);
		helper.onEachTick(() -> {
			top[0] = Math.max(top[0], near.getY());
			SuitFinishers.Others others = player.getAttached(SuitFinishers.OTHERS);
			had[0] |= others != null && others.spikes() && others.ids().contains(near.getId());
		});
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !husk.isAlive(), "they're dead and it's over");
			check(helper, had[0] && top[0] - floor > 0.9, "the one near was held up too: %s", top[0] - floor);
			check(helper, !player.hasAttached(SuitFinishers.OTHERS) && !near.isNoGravity(), "and let down again");
			leave(helper, player, husk, other, near);
		});
	}

	@GameTest(maxTicks = 260)
	public void threeHeldToTheGround(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 3.6);
		Mob[] others = {body(helper, EntityTypes.HUSK, 1.6, 4.2), body(helper, EntityTypes.HUSK, 5.4, 4.2), body(helper, EntityTypes.HUSK, 3.5, 6.4)};
		int[] most = {0};
		boolean[] laid = {false};
		press(helper, player, husk, Kind.Y_PIN, true);
		helper.onEachTick(() -> {
			SuitFinishers.Others held = player.getAttached(SuitFinishers.OTHERS);
			if (held != null) {
				most[0] = Math.max(most[0], held.ids().size());
				laid[0] |= held.ids().stream().allMatch(id -> helper.getLevel().getEntity(id) instanceof LivingEntity e && Tripped.tripped(e));
			}
		});
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !husk.isAlive(), "they're dead and it's over");
			check(helper, most[0] == 2 && laid[0], "two more flat with them, not %s", most[0]);
			check(helper, !player.hasAttached(SuitFinishers.OTHERS), "and let up after a while");
			leave(helper, player, husk, others[0], others[1], others[2]);
		});
	}

	// (on its own: the other tests' hosts are near enough to go for a red one, and would kill whoever it's on)
	@GameTest(environment = "jaymospowers-test:torn_symbiote", maxTicks = 320)
	public void tornOffAndTheyLive(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob taken = body(helper, EntityTypes.VINDICATOR, 3.5, 3.6);
		WebInhabit.inhabit(helper.getLevel(), taken, WebSymbioteStrain.RED);
		check(helper, WebInhabit.isHost(taken), "it has them");
		press(helper, player, taken, Kind.Y_TEAR, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, taken.isAlive() && !WebInhabit.isHost(taken) && !Downed.isDowned(taken), "alive, themselves, and not even down");
			// (well past its daze: the red one would go for anything living)
			check(helper, helper.getTick() > 64 + WebSymbioteBlob.TORN_DAZE + 80, "a while after");
			check(helper, !helper.getLevel().getEntitiesOfClass(WebSymbioteBlob.class, player.getBoundingBox().inflate(40.0)).isEmpty(), "and what had them is loose");
			check(helper, WebSymbiote.state(player).kind() == WebSymbioteStrain.BLACK && player.getHealth() >= player.getMaxHealth(), "and hasn't gone for you");
			helper.getLevel().getEntitiesOfClass(WebSymbioteBlob.class, player.getBoundingBox().inflate(40.0)).forEach(e -> e.discard());
			leave(helper, player, taken);
		});
	}

	@GameTest(maxTicks = 140)
	public void sparedTheyAreOnlyOutCold(GameTestHelper helper) {
		ServerPlayer player = host(helper);
		Mob body = body(helper, EntityTypes.VINDICATOR, 3.5, 3.6);
		press(helper, player, body, Kind.Y_CRASH, false);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null, "it's over");
			check(helper, body.isAlive() && Downed.passedOut(body), "alive, and out cold");
			leave(helper, player, body);
		});
	}

	@GameTest(maxTicks = 140)
	public void theArmsGoRoundThroughEverybody(GameTestHelper helper) {
		ServerPlayer player = wearer(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 3.6), other = body(helper, EntityTypes.HUSK, 5.7, 1.6);
		float had = other.getHealth();
		press(helper, player, husk, Kind.O_SPIN, true);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !husk.isAlive(), "they're dead and it's over");
			check(helper, other.getHealth() < had, "and the other was caught by the arms");
			leave(helper, player, husk, other);
		});
	}

	@GameTest(maxTicks = 140)
	public void hammeredFromAGrabTillDead(GameTestHelper helper) {
		ServerPlayer player = wearer(helper);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 4.4);
		player.setAttached(RigOcto.HELD, husk.getId());
		check(helper, ArmFinishers.lethal(player, husk) && Finishers.lethalTakedown(player, husk), "it would be the end of them, and it's offered");
		WebFinishersTests.press(player, husk, true);
		check(helper, Finishers.of(player) != null && Finishers.of(player).type() == Kind.O_HAMMER, "over and over: %s", Finishers.of(player));
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(player) == null && !husk.isAlive(), "they're dead and it's over");
			check(helper, RigOcto.heldId(player) < 0, "and nobody's in the arms");
			leave(helper, player, husk);
		});
	}

	@GameTest(maxTicks = 140)
	public void tooStrongForThatTheyGoInOnce(GameTestHelper helper) {
		ServerPlayer player = wearer(helper);
		Mob big = body(helper, EntityTypes.VINDICATOR, 3.5, 4.4);
		big.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(300.0);
		big.setHealth(300.0F);
		player.setAttached(RigOcto.HELD, big.getId());
		check(helper, !ArmFinishers.lethal(player, big) && ArmFinishers.offers(player, big) && !ArmFinishers.offersSpare(player, big), "it wouldn't kill them, but it's offered");
		WebFinishersTests.press(player, big, true);
		check(helper, Finishers.of(player) == null, "no finisher");
		helper.succeedWhen(() -> {
			check(helper, big.isAlive() && big.getHealth() < 300.0F && big.getHealth() > 200.0F, "the once, and it hurts: %s", big.getHealth());
			leave(helper, player, big);
		});
	}
}
