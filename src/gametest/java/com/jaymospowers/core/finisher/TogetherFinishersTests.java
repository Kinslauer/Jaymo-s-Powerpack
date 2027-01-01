package com.jaymospowers.core.finisher;

import static com.jaymospowers.core.finisher.FinisherStand.body;
import static com.jaymospowers.core.finisher.FinisherStand.check;
import static com.jaymospowers.core.finisher.FinisherStand.floor;
import static com.jaymospowers.core.finisher.FinisherStand.leave;
import static com.jaymospowers.core.finisher.FinisherStand.player;

import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.Opening;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Two players finishing one foe together: both holding, one joining in late, one leaving, and the spare. */
public final class TogetherFinishersTests {
	/** The click held on {@code body}, for the photo shoot too. */
	public static void hold(ServerPlayer player, Mob body, boolean lethal) {
		Together.holds(player, new Together.Holding(body.getId(), lethal, true));
	}

	private static void begun(GameTestHelper helper, ServerPlayer first, ServerPlayer second, Kind kind) {
		check(helper, Finishers.of(first) != null && Finishers.of(first).type() == kind, "%s, not %s", kind, Finishers.of(first));
		check(helper, Stage.of(first) != null && Stage.of(first).mate() == second.getId() && Finishers.busy(second), "and the second's in it");
	}

	@GameTest(maxTicks = 160)
	public void bothHoldingItsTheTwoOfYou(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, true), second = player(helper, 5.2, 3.2, false);
		second.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 1.0, 3.6);
		Opening.offer(husk, true);
		hold(first, husk, true);
		helper.runAfterDelay(3, () -> {
			hold(second, husk, true);
			check(helper, Finishers.of(first) == null && Finishers.of(second) == null, "nothing till a hold has filled");
			// (whichever of them it's that fills: whoever held first lifts)
			WebFinishersTests.press(second, husk, true);
			begun(helper, first, second, Kind.T_WEB_WEAPON);
		});
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(first) == null && !Finishers.busy(second), "it's over for both");
			check(helper, !husk.isAlive() && first.isAlive() && second.isAlive(), "and they're dead");
			leave(helper, first, second, husk);
		});
	}

	@GameTest(maxTicks = 160)
	public void aFriendStepsIn(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, true), second = player(helper, 1.9, 3.2, false);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 1.0, 3.6);
		Opening.offer(husk, true);
		WebFinishersTests.press(first, husk, true);
		check(helper, Finishers.of(first) != null && !Finishers.of(first).type().together(), "alone to begin with: %s", Finishers.of(first));
		check(helper, Together.joinable(second, husk, true) == first && Together.joinable(second, husk, false) == null, "a friend could still join, for the same thing");
		hold(second, husk, true);
		begun(helper, first, second, Kind.T_WEB_FIST);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(first) == null && !Finishers.busy(second) && !husk.isAlive(), "dead and over");
			leave(helper, first, second, husk);
		});
	}

	@GameTest(maxTicks = 200)
	public void sweptDownForAFriend(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, false), second = player(helper, 5.2, 3.2, true);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 1.0, 3.6);
		Opening.offer(husk, true);
		WebFinishersTests.press(first, husk, true);
		// (bare hands take their legs first, or walk in with the knee: either way the friend's in time, held till it filled and let go)
		hold(second, husk, true);
		helper.runAfterDelay(5, () -> Together.holds(second, new Together.Holding(husk.getId(), true, false)));
		boolean[] both = {false};
		helper.onEachTick(() -> both[0] |= Finishers.of(first) != null && Finishers.of(first).type() == Kind.T_HAND_HEEL && Finishers.busy(second));
		helper.succeedWhen(() -> {
			check(helper, both[0] && Finishers.of(first) == null && !Finishers.busy(second) && !husk.isAlive(), "the two of you: %s, %s", both[0], husk.isAlive());
			leave(helper, first, second, husk);
		});
	}

	@GameTest(maxTicks = 160)
	public void sparedTogether(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, false), second = player(helper, 5.2, 3.2, false);
		Mob body = body(helper, EntityTypes.VINDICATOR, 3.5, 1.0, 3.6);
		Opening.offer(body, true);
		hold(first, body, false);
		hold(second, body, false);
		WebFinishersTests.press(first, body, false);
		begun(helper, first, second, Kind.T_HAND_FIST);
		helper.succeedWhen(() -> {
			check(helper, Finishers.of(first) == null && !Finishers.busy(second), "over");
			check(helper, body.isAlive() && Downed.passedOut(body), "alive, and out cold");
			leave(helper, first, second, body);
		});
	}

	@GameTest(maxTicks = 100)
	public void notForTwoDifferentThings(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, true), second = player(helper, 5.2, 3.2, false);
		Mob body = body(helper, EntityTypes.VINDICATOR, 3.5, 1.0, 3.6);
		Opening.offer(body, true);
		hold(second, body, false);
		hold(first, body, true);
		WebFinishersTests.press(first, body, true);
		check(helper, Finishers.of(first) != null && !Finishers.of(first).type().together() && !Finishers.busy(second), "one wants them alive: %s", Finishers.of(first));
		leave(helper, first, second, body);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void leftInTheMiddleOfIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer first = player(helper, 3.5, 2.0, false), second = player(helper, 5.2, 3.2, false);
		Mob husk = body(helper, EntityTypes.HUSK, 3.5, 1.0, 3.6);
		Opening.offer(husk, true);
		hold(first, husk, true);
		hold(second, husk, true);
		WebFinishersTests.press(first, husk, true);
		begun(helper, first, second, Kind.T_HAND_FIST);
		helper.runAfterDelay(4, () -> leave(helper, second));
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() > 8 && Finishers.of(first) == null && husk.isAlive(), "nobody to strike the blow: let go of");
			leave(helper, first, husk);
		});
	}
}
