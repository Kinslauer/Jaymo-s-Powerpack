package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;

import com.jaymospowers.armory.Armory;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** What Jaymo's Kingdoms asks of the fight by name: who parried, who stood down, who threatens, who holds the guard key. */
public final class KingdomsAsksTests {
	/** Who has parried whose blow; the event keeps its listeners, so there's one for every test. */
	private static final List<Object[]> HEARD = new ArrayList<>();

	static {
		Guard.PARRIED.register((player, attacker, perfect) -> HEARD.add(new Object[] {player, attacker, perfect}));
	}

	private static List<Object[]> heard(final ServerPlayer player) {
		return HEARD.stream().filter(h -> h[0] == player).toList();
	}

	@GameTest
	public void aPlayersParryIsToldOnceAndABlockIsnt(final GameTestHelper helper) {
		GuardTests.floor(helper);
		final ServerPlayer player = GuardTests.fighter(helper, new Vec3(4.5, 1.0, 4.1), 180.0F, new ItemStack(Items.IRON_SWORD));
		final Zombie foe = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 2.8), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		foe.setBaby(false);
		Guard.hold(player, true, GuardStance.MIDDLE);
		GuardTests.run(helper, 1, player);
		final var blow = helper.getLevel().damageSources().mobAttack(foe);
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, blow, 3.0F), "the guard stops the zombie's blow");
		check(helper, heard(player).size() == 1 && heard(player).get(0)[1] == foe && Boolean.TRUE.equals(heard(player).get(0)[2]),
			"met as the guard came up, it's a perfect parry of the zombie's, told once: %s", heard(player).size());
		GuardTests.run(helper, 20, player);
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, blow, 3.0F), "held, the guard still stops it");
		check(helper, heard(player).size() == 1, "and a block is no parry: %s", heard(player).size());
		GuardTests.done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void standingDownLastsTillABlow(final GameTestHelper helper) {
		GuardTests.floor(helper);
		final ServerPlayer player = GuardTests.fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, new ItemStack(Items.IRON_SWORD));
		final LivingEntity other = helper.spawn(EntityTypes.VILLAGER, new Vec3(4.5, 1.0, 4.1), EntitySpawnReason.MOB_SUMMONED);
		final ItemStack had = player.getMainHandItem().copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		StandDown.holstered(player, had);
		check(helper, !StandDown.holstered(player) && StandDown.since(player) == -1L, "bare hands in combat mode are still a fight");
		player.removeAttached(FightMode.MODE);
		StandDown.holstered(player, had);
		check(helper, StandDown.holstered(player) && StandDown.since(player) >= 0L, "a weapon put away out of combat mode is standing down");
		check(helper, StandDown.mayCalm(other, player), "one who has nothing against them may be calmed");
		StandDown.calmed(other, player);
		other.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 2.0F);
		check(helper, !StandDown.holstered(player), "a blow ends it");
		check(helper, !StandDown.mayCalm(other, player), "and one struck just after being calmed won't be calmed again");
		helper.succeed();
	}

	@GameTest
	public void aShieldSeenToStrikeIsAWeapon(final GameTestHelper helper) {
		GuardTests.floor(helper);
		final ServerPlayer player = GuardTests.fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		final LivingEntity other = helper.spawn(EntityTypes.VILLAGER, new Vec3(4.5, 1.0, 4.1), EntitySpawnReason.MOB_SUMMONED);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		check(helper, StandDown.mayCalm(other, player), "a shield alone is no threat");
		StandDown.shieldBlow(player, other);
		check(helper, !StandDown.mayCalm(other, player), "one that has struck is");
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		check(helper, StandDown.mayCalm(other, player), "put away, it's no threat again");
		helper.succeed();
	}

	@GameTest
	public void aCrouchWithAWeaponThreatens(final GameTestHelper helper) {
		final ServerPlayer player = GuardTests.someone(helper);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		check(helper, !FightMode.threatening(player), "standing, a sword is only carried");
		player.setShiftKeyDown(true);
		check(helper, FightMode.threatening(player), "crouched, it's a threat");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		check(helper, !FightMode.threatening(player), "a pickaxe is no weapon");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Armory.FANG_GAUNTLETS));
		check(helper, !FightMode.threatening(player), "nor is what's worn on the hands");
		player.setShiftKeyDown(false);
		helper.succeed();
	}

	@GameTest
	public void theGuardKeyIsHeldInCombatModeOnly(final GameTestHelper helper) {
		final ServerPlayer player = GuardTests.fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		check(helper, !GuardKey.held(player), "not before it's pressed");
		GuardKey.hold(player, true);
		check(helper, GuardKey.held(player), "held in combat mode");
		player.removeAttached(FightMode.MODE);
		check(helper, !GuardKey.held(player), "not out of it");
		player.setAttached(FightMode.MODE, true);
		GuardKey.hold(player, false);
		check(helper, !GuardKey.held(player), "nor once it's let go");
		helper.succeed();
	}
}
