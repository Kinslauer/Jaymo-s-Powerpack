package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.dummy;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.someone;
import static com.jaymospowers.fight.GuardTests.stack;
import static com.jaymospowers.fight.GuardTests.stand;

import com.jaymospowers.boxing.Wrists;
import com.jaymospowers.boxing.BoxingGear;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Bare hands on the new core ({@link Fists}): both hands in turn, at the fighter's own pace, landing where the fist goes. */
public final class FistTests {
	private static ServerPlayer boxer(GameTestHelper helper) {
		return ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
	}

	private static Zombie bag(GameTestHelper helper, double z) {
		Zombie bag = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		bag.setBaby(false);
		bag.setNoAi(true);
		bag.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		bag.setHealth(1000.0F);
		return bag;
	}

	@GameTest
	public void punchesOnlyInCombatModeWithAnEmptyHand(GameTestHelper helper) {
		ServerPlayer player = boxer(helper);
		check(helper, Fists.style(player) == Style.FIST && Swing.ready(player), "an empty hand in combat mode is a fist");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
		check(helper, Fists.style(player) == null, "bread isn't");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack(Style.SWORD));
		check(helper, Fists.style(player) == Style.SWORD, "a sword is a sword");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.removeAttached(FightMode.MODE);
		Swing.press(player);
		check(helper, !Swing.busy(player), "out of combat mode a bare hand is the game's own");
		helper.succeed();
	}

	/** Every fist clip runs as long as its move says, and no pose asks a hand for more than an arm. */
	@GameTest
	public void theClipsMatchTheMoves(GameTestHelper helper) {
		for (int i = 0; Style.FIST.move(i) != null; i++) {
			Move move = Style.FIST.move(i);
			var clip = Style.FIST.clips.get(move.clip());
			var rest = Style.FIST.clips.get(move.recoveryClip());
			check(helper, clip != null && rest != null, "%s has its clips", move.clip());
			check(helper, Math.abs(clip.duration() - move.duration()) < 0.01F, "%s runs %s ticks, its clip %s", move.clip(), move.duration(), clip.duration());
			check(helper, rest.duration() <= move.recovery(), "%s's rest is over in time: %s in %s", move.clip(), rest.duration(), move.recovery());
		}
		helper.succeed();
	}

	/** Each punch, launch and air blow lands on a zombie an arm and a half away, with the hand it says. */
	@GameTest
	public void everyPunchLands(GameTestHelper helper) {
		floor(helper);
		StringBuilder missed = new StringBuilder();
		for (int i = 0; i < Style.FIST.moves.length + 3; i++) {
			Move move = Style.FIST.move(i);
			ServerPlayer player = boxer(helper);
			Zombie bag = bag(helper, 3.9);
			Swing.press(player);
			Swing swing = Swing.of(player);
			swing.begin(move);
			Vec3[] edge = new Vec3[2];
			swing.edge(move.peak(), edge);
			run(helper, move.duration(), player);
			if (swing.struck.isEmpty()) {
				missed.append(move.clip()).append(' ').append(edge[0].subtract(player.position())).append(" to ").append(edge[1].subtract(player.position())).append("; ");
			}
			bag.discard();
			done(helper, player);
		}
		check(helper, missed.isEmpty(), "punches that missed: %s", missed);
		helper.succeed();
	}

	/** Four clicks: off, main, off, main, each one hurting though the last was only a few ticks ago, and only the last throws. */
	@GameTest
	public void aFlurryTakesTurnsAndEveryPunchHurts(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper);
		Zombie bag = bag(helper, 3.9);
		StringBuilder hands = new StringBuilder();
		float before = bag.getHealth();
		int ticks = 0;
		for (int n = 1; n <= 4; n++) {
			Swing.press(player);
			Swing swing = Swing.of(player);
			if (n > 1) {
				run(helper, 1, player, bag);
				ticks++;
			}
			for (int t = 0; t < 10 && swing.beat != n; t++) {
				run(helper, 1, player, bag);
				ticks++;
			}
			check(helper, swing.beat == n && swing.state == Swing.State.ATTACK, "punch %s follows on: beat %s, %s", n, swing.beat, swing.state);
			hands.append(swing.move.off() ? 'o' : 'm');
			check(helper, swing.paced >= Fists.QUICKEST && swing.paced <= Fists.SLOWEST, "punch %s goes at its own pace, %s ticks", n, swing.paced);
			while (swing.struck.isEmpty() && swing.state == Swing.State.ATTACK && swing.beat == n) {
				run(helper, 1, player, bag);
				ticks++;
				check(helper, ticks < 60, "the flurry goes on");
			}
			float now = bag.getHealth();
			check(helper, now < before, "punch %s hurts: %s to %s (landed %s, %s, beat %s, paced %s, last blow by %s, immune %s)", n, before, now, !swing.struck.isEmpty(),
				swing.state, swing.beat, swing.paced, bag.getLastDamageSource(), bag.damageCooldownTime);
			before = now;
			check(helper, n == 4 || !Stagger.reeling(bag), "punch %s doesn't hold them", n);
			bag.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 3.9)));
		}
		check(helper, hands.toString().equals("omom"), "the hands take turns: %s", hands);
		check(helper, ticks <= 4 * Fists.SLOWEST, "four punches in %s ticks", ticks);
		bag.discard();
		done(helper, player);
		helper.succeed();
	}

	/** F + right click: a front kick that knocks a held guard aside, once a cooldown, and never in the middle of a punch. */
	@GameTest
	public void theKickKnocksAGuardAside(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper);
		com.jaymospowers.stamina.Feathers.fill(player);
		LivingEntity foe = dummy(helper);
		Swing.press(player);
		check(helper, !FrontKick.press(player), "not in the middle of a punch");
		Swing.cut(player);
		kickAside(helper, player, foe);
		run(helper, 6, player, foe);
		check(helper, !FrontKick.press(player), "and not again at once");
		done(helper, player, foe);
		helper.succeed();
	}

	/** {@code player} kicks {@code foe}, whose guard is held and no longer fresh: it's knocked aside and the kick hurts; how much. */
	private static float kickAside(GameTestHelper helper, ServerPlayer player, LivingEntity foe) {
		stand(helper, foe, new Vec3(4.5, 1.0, 3.9), 180.0F, stack(Style.SWORD));
		Guard.hold(foe, true, GuardStance.MIDDLE);
		run(helper, 20, player, foe);
		check(helper, Guard.up(foe) != null, "a guard held");
		check(helper, FrontKick.press(player), "the kick goes");
		Swing swing = Swing.of(player);
		check(helper, swing.style == Style.FIST && swing.move.index() == Fists.FRONT_KICK && swing.beat == 0, "a front kick, on no string: %s", swing.move.index());
		for (int t = 0; t < 8 && Guard.up(foe) != null; t++) {
			run(helper, 1, player, foe);
		}
		check(helper, Guard.up(foe) == null, "the guard is knocked aside (struck %s)", swing.struck.size());
		run(helper, 1, player, foe);
		check(helper, swing.struck.contains(foe) && foe.getHealth() < foe.getMaxHealth(), "and the kick lands behind it");
		return foe.getMaxHealth() - foe.getHealth();
	}

	/** With a sword in hand the kick is the same one: the sword adds no harm to it, takes no wear, and fights on after. */
	@GameTest
	public void theKickIsTheSameWithASwordInHand(GameTestHelper helper) {
		floor(helper);
		float[] dealt = new float[2];
		for (int i = 0; i < 2; i++) {
			ItemStack sword = i == 0 ? ItemStack.EMPTY : stack(Style.SWORD);
			ServerPlayer player = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, sword);
			com.jaymospowers.stamina.Feathers.fill(player);
			sword.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
				if (attribute.is(Attributes.ATTACK_DAMAGE)) {
					player.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(modifier); // (the game's own tick would)
				}
			});
			LivingEntity foe = dummy(helper);
			dealt[i] = kickAside(helper, player, foe);
			if (i == 1) {
				check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) > 6.0, "the sword's damage is on the player");
				check(helper, player.getMainHandItem().getDamageValue() == 0, "the sword takes no wear");
				Swing swing = Swing.of(player);
				check(helper, swing != null && swing.style == Style.FIST, "a foot coming back");
				Swing.press(player);
				check(helper, swing.style == Style.SWORD || swing.queued, "a click goes on to the sword");
				run(helper, 10, player, foe);
				check(helper, swing.style == Style.SWORD && !swing.guardKick, "and it's the sword's own stroke: %s", swing.style);
			}
			foe.discard();
			done(helper, player);
		}
		check(helper, Math.abs(dealt[0] - dealt[1]) < 0.01F, "as hard as with bare hands: %s, %s", dealt[0], dealt[1]);
		helper.succeed();
	}

	/** A blow of the string lands twice as hard as the same blow thrown outside it. */
	@GameTest
	public void theStringHitsTwiceAsHard(GameTestHelper helper) {
		floor(helper);
		float[] dealt = new float[2];
		for (int i = 0; i < 2; i++) {
			ServerPlayer player = boxer(helper);
			Zombie bag = bag(helper, 3.9);
			bag.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
			Swing.press(player);
			Swing swing = Swing.of(player);
			if (i == 1) {
				swing.begin(swing.move);
			}
			check(helper, Fists.weight(swing) == (i == 0 ? Fists.STRING_DAMAGE : 1.0F), "blow %s weighs %s", i, Fists.weight(swing));
			run(helper, i == 0 ? swing.paced : swing.move.duration(), player, bag);
			dealt[i] = 1000.0F - bag.getHealth();
			bag.discard();
			done(helper, player);
		}
		check(helper, dealt[1] > 0.0F && Math.abs(dealt[0] / dealt[1] - Fists.STRING_DAMAGE) < 0.05F, "in the string %s, outside it %s", dealt[0], dealt[1]);
		helper.succeed();
	}

	@GameTest
	public void boxingReturnGivesWayImmediately(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper);
		Swing.press(player);
		Swing swing = Swing.of(player);
		Swing.cancelRecovery(player);
		check(helper, swing.state == Swing.State.ATTACK, "a recovery cancel leaves the punch intact");
		run(helper, swing.paced, player);
		check(helper, swing.freeRecovery() && Swing.yields(player), "can dodge on the first tick back");
		Swing.press(player);
		check(helper, swing.state == Swing.State.ATTACK && swing.beat == 2, "the next punch chains immediately");
		run(helper, swing.paced + 4, player);
		check(helper, swing.freeRecovery() && swing.elapsed() == 2, "four ticks into the slower return");
		Swing.cancelRecovery(player);
		check(helper, !Swing.busy(player), "another action ends the return");
		done(helper, player);
		helper.succeed();
	}

	/** Punch pace from low to high Finesse, and whole ticks that come to it over a flurry. */
	@GameTest
	public void thePaceComesOut(GameTestHelper helper) {
		for (float cycle : new float[] {9.0F, 8.25F, 7.5F, 6.0F}) {
			int sum = 0;
			for (int i = 0; i < 20; i++) {
				sum += Fists.ticks(cycle, i);
			}
			check(helper, Math.abs(sum - 20 * cycle) <= 1.0F, "20 punches of %s come to %s", cycle, sum);
		}
		check(helper, Fists.ticks(1.5F, 0) == 2 && Fists.ticks(1.5F, 1) == 2, "never quicker than two ticks");
		ServerPlayer player = boxer(helper);
		float bare = Fists.cycle(player);
		check(helper, bare <= Fists.SLOWEST && bare >= Fists.QUICKEST, "a bare fighter's pace %s", bare);
		for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS}) {
			player.setItemSlot(slot, new ItemStack(slot == net.minecraft.world.entity.EquipmentSlot.CHEST ? Items.NETHERITE_CHESTPLATE : Items.NETHERITE_LEGGINGS));
		}
		check(helper, Fists.cycle(player) >= bare, "armour never quickens it");
		helper.succeed();
	}

	@GameTest
	public void aWallStopsAFist(GameTestHelper helper) {
		floor(helper);
		for (int x = 1; x < 8; x++) {
			for (int y = 1; y < 4; y++) {
				helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
			}
		}
		ServerPlayer player = boxer(helper);
		Swing.press(player);
		Swing swing = Swing.of(player);
		run(helper, swing.paced - 1, player);
		check(helper, swing.recoil || swing.state != Swing.State.ATTACK, "the fist is thrown back off the wall: %s %s", swing.state, swing.recoil);
		done(helper, player);
		helper.succeed();
	}

	/** Iron cesti strapped on: the hand is still empty, and they wear with the punches they land. */
	@GameTest
	public void wornFistsWear(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper);
		Wrists.set(player, Wrists.MAIN, new ItemStack(BoxingGear.IRON_CESTUS));
		check(helper, Fists.style(player) == Style.FIST, "strapped on, it's still a fist");
		ItemStack worn = Fists.weapon(player);
		check(helper, worn.is(BoxingGear.IRON_CESTUS), "the blow is the cestus's: %s", worn);
		int before = worn.getDamageValue();
		Zombie bag = bag(helper, 3.9);
		Swing.press(player);
		run(helper, Swing.of(player).paced, player, bag);
		check(helper, Fists.weapon(player).getDamageValue() == before + 1, "it wears by one: %s to %s", before, Fists.weapon(player).getDamageValue());
		bag.discard();
		done(helper, player);
		helper.succeed();
	}
}
