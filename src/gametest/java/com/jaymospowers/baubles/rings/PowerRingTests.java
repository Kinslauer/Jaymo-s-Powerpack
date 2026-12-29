package com.jaymospowers.baubles.rings;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The twenty rings of power: one of each in the world and never two, nothing till worn and bonded, and each doing what it says. Each test that
 * touches the world's count puts back what was there, in one go with no waiting, so tests running side by side never see each other's.
 */
public final class PowerRingTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean near(final double a, final double b) {
		return Math.abs(a - b) < 0.001;
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "ring" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 4.0)));
		helper.getLevel().addNewPlayer(player);
		return player;
	}

	private static void wear(final ServerPlayer player, final ItemStack first, final ItemStack second) {
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(1, first);
		worn.set(2, second);
		Baubles.setWorn(player, worn);
	}

	private static ItemStack ring(final PowerRing ring) {
		return new ItemStack(PowerRings.item(ring));
	}

	/** Somebody wearing {@code ring}, bonded. (Not the world's: that's tested apart.) */
	private static ServerPlayer wearer(final GameTestHelper helper, final PowerRing ring) {
		final ServerPlayer player = someone(helper);
		wear(player, ring(ring), ItemStack.EMPTY);
		check(helper, Bonds.rest(player) == 1, "a rest should bond the %s", ring);
		check(helper, RingEffects.working(player).equals(Set.of(ring)), "the %s should work", ring);
		return player;
	}

	private static <T extends Mob> T mob(final GameTestHelper helper, final EntityType<T> type) {
		final T mob = type.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		mob.setPos(helper.absoluteVec(new Vec3(2.0, 1.0, 2.0)));
		mob.removeFreeWill();
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** Runs {@code test} with none of the twenty out in the world, then puts the world's count back. */
	private static void withNoneOut(final GameTestHelper helper, final Runnable test) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Map<String, UUID> was = server.overworld().getAttached(PowerRings.OUT);
		server.overworld().removeAttached(PowerRings.OUT);
		try {
			test.run();
		} finally {
			if (was == null) {
				server.overworld().removeAttached(PowerRings.OUT);
			} else {
				server.overworld().setAttached(PowerRings.OUT, was);
			}
		}
	}

	private static List<ItemEntity> lying(final ServerLevel level, final Vec3 at) {
		return level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(at, 6.0, 6.0, 6.0), e -> e.getItem().getItem() instanceof PowerRingItem);
	}

	@GameTest
	public void allTwentyGoOnEitherHand(final GameTestHelper helper) {
		check(helper, PowerRing.values().length == 20, "there should be twenty, not %s", PowerRing.values().length);
		for (final PowerRing ring : PowerRing.values()) {
			final ItemStack stack = ring(ring);
			check(helper, Baubles.fits(1, stack) && Baubles.fits(2, stack) && !Baubles.fits(0, stack), "the %s should go in the ring slots alone", ring);
			check(helper, Bonds.needs(stack), "the %s should need a bond", ring);
		}
		final ServerPlayer player = someone(helper);
		final double digs = player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), hits = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		wear(player, ring(PowerRing.ANVIL_FATHER), ring(PowerRing.MAD_KING));
		check(helper, RingEffects.working(player).isEmpty() && near(player.getAttributeValue(Attributes.ATTACK_DAMAGE), hits), "worn but not bonded, they should do nothing");
		check(helper, Bonds.rest(player) == 2, "a rest should bond both");
		check(helper, RingEffects.working(player).equals(EnumSet.of(PowerRing.ANVIL_FATHER, PowerRing.MAD_KING)), "bonded, both should work");
		check(helper, near(player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), digs * 1.1), "a patron's ring should dig a tenth faster");
		check(helper, near(player.getAttributeValue(Attributes.ATTACK_DAMAGE), hits + 1.0), "a king's ring should hit half a heart harder");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void thereIsOnlyEverOne(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Vec3 at = helper.absoluteVec(new Vec3(4.0, 2.0, 4.0));
		withNoneOut(helper, () -> {
			check(helper, PowerRings.fallen(level, at, "necromancer"), "the great necromancer should always leave his");
			check(helper, !PowerRings.available(server, PowerRing.UNSEEN), "and the world should know it");
			for (int i = 0; i < 50; i++) {
				check(helper, !PowerRings.fallen(level, at, "necromancer"), "he shouldn't leave a second while the first is out");
			}
			final List<ItemEntity> lying = lying(level, at);
			check(helper, lying.size() == 1 && lying.get(0).getItem().is(PowerRings.item(PowerRing.UNSEEN)), "one Unseen Band should lie there, not %s", lying.size());
			// picked up (the stack taken, the entity gone) is not destroyed
			final ItemEntity ring = lying.get(0);
			final ItemStack taken = ring.getItem().copy();
			ring.setItem(ItemStack.EMPTY);
			ring.discard();
			check(helper, !PowerRings.available(server, PowerRing.UNSEEN), "picked up, it's still in the world");
			PowerRings.destroyed(server, ring(PowerRing.UNSEEN));
			check(helper, !PowerRings.available(server, PowerRing.UNSEEN), "a likeness destroyed isn't the ring destroyed");
			final ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, taken);
			level.addFreshEntity(dropped);
			dropped.discard();
			check(helper, PowerRings.available(server, PowerRing.UNSEEN), "destroyed, it can be found again");
		});
		helper.succeed();
	}

	@GameTest
	public void everyKeeperHasTheirOwn(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = helper.absoluteVec(new Vec3(4.0, 2.0, 4.0));
		withNoneOut(helper, () -> {
			check(helper, !PowerRings.fallen(level, at, "truth") && !PowerRings.fallen(level, at, ""), "nobody else should leave one");
			for (final String patron : List.of("hearthkeeper", "anvil_father", "deep_mother", "green_huntsman", "lantern_warden", "crowned_sun", "ash_whisperer")) {
				int falls = 0;
				for (int i = 0; i < 200; i++) {
					falls += PowerRings.fallen(level, at, patron) ? 1 : 0;
				}
				check(helper, falls == 1, "two hundred of the %s's champions should leave one ring, not %s", patron, falls);
			}
			int kings = 0;
			for (int i = 0; i < 1000; i++) {
				kings += PowerRings.fallen(level, at, "barrow") ? 1 : 0;
			}
			check(helper, kings == 9, "the barrows should give up nine rings, not %s", kings);
			final Set<PowerRing> found = EnumSet.noneOf(PowerRing.class);
			for (final ItemEntity item : lying(level, at)) {
				found.add(((PowerRingItem) item.getItem().getItem()).ring);
				item.discard();
			}
			check(helper, found.size() == 16, "sixteen different rings, not %s", found);
		});
		helper.succeed();
	}

	@GameTest
	public void aLikenessSleeps(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		withNoneOut(helper, () -> {
			final ServerPlayer holder = someone(helper), other = someone(helper);
			wear(holder, PowerRings.bring(server, PowerRing.FIRST_KING, holder.getRandom()), ItemStack.EMPTY);
			wear(other, ItemStack.EMPTY, ring(PowerRing.FIRST_KING));
			Bonds.rest(holder);
			Bonds.rest(other);
			PowerRings.settle(holder);
			PowerRings.settle(other);
			check(helper, RingEffects.working(holder).contains(PowerRing.FIRST_KING), "the one ring should work");
			check(helper, RingEffects.working(other).isEmpty(), "another shouldn't, while the one is out");
			PowerRings.remember(server, PowerRing.FIRST_KING, null);
			PowerRings.settle(other);
			check(helper, RingEffects.working(other).contains(PowerRing.FIRST_KING), "with the one gone, the other should become it");
			check(helper, !PowerRings.available(server, PowerRing.FIRST_KING), "and the world should remember it");
			holder.discard();
			other.discard();
		});
		helper.succeed();
	}

	/** What {@code damage} of 10 to {@code body} comes to. */
	private static float ten(final LivingEntity body, final DamageSource source) {
		return RingEffects.damage(body, source, 10.0F);
	}

	@GameTest
	public void whatTheWearerTakes(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob husk = mob(helper, EntityTypes.HUSK), cow = mob(helper, EntityTypes.COW);
		final ServerPlayer warden = wearer(helper, PowerRing.LANTERN_WARDEN), ash = wearer(helper, PowerRing.ASH_WHISPERER), king = wearer(helper, PowerRing.FROST_KING);
		check(helper, near(ten(warden, level.damageSources().mobAttack(husk)), 7.6), "the undead should hurt the Warden's wearer a fifth less");
		check(helper, near(ten(warden, level.damageSources().mobAttack(cow)), 9.5), "and anything else a little less");
		check(helper, near(ten(ash, level.damageSources().explosion(null, null)), 4.75), "a blast should hurt the Ash Whisperer's half as much");
		check(helper, near(ten(ash, level.damageSources().fellOutOfWorld()), 10.0), "the void as much as ever");
		check(helper, near(ten(king, level.damageSources().mobAttack(husk)), 10.0), "a king's ring should save nobody");
		for (final LivingEntity gone : List.of(husk, cow, warden, ash, king)) {
			gone.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void whatTheWearerDeals(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob husk = mob(helper, EntityTypes.HUSK), cow = mob(helper, EntityTypes.COW);
		final ServerPlayer hunter = wearer(helper, PowerRing.GREEN_HUNTSMAN), hound = wearer(helper, PowerRing.HOUND_KING), mad = wearer(helper, PowerRing.MAD_KING),
			first = wearer(helper, PowerRing.FIRST_KING), frost = wearer(helper, PowerRing.FROST_KING);
		final Arrow arrow = new Arrow(level, hunter, new ItemStack(Items.ARROW), null);
		check(helper, near(ten(husk, level.damageSources().arrow(arrow, hunter)), 11.5), "the Huntsman's arrows should hit harder");
		check(helper, near(ten(husk, level.damageSources().playerAttack(hunter)), 10.0), "but not the hand");
		final Wolf wolf = mob(helper, EntityTypes.WOLF);
		check(helper, near(ten(husk, level.damageSources().mobAttack(wolf)), 10.0), "a wild wolf should bite as ever");
		wolf.tame(hound);
		check(helper, Math.abs(ten(husk, level.damageSources().mobAttack(wolf)) - 13.333) < 0.01, "the Hound King's wolf should bite a third harder");
		for (int i = 1; i <= 10; i++) {
			check(helper, near(ten(cow, level.damageSources().playerAttack(mad)), i % 5 == 0 ? 15.0 : 10.0), "blow %s of the Mad King's is wrong", i);
			RingEffects.hurt(cow, level.damageSources().playerAttack(mad));
		}
		RingEffects.hurt(cow, level.damageSources().playerAttack(first));
		RingEffects.hurt(cow, level.damageSources().playerAttack(frost));
		check(helper, cow.hasEffect(MobEffects.WEAKNESS) && cow.hasEffect(MobEffects.SLOWNESS), "the First King should weaken and the Frost King slow");
		for (final LivingEntity gone : List.of(husk, cow, wolf, hunter, hound, mad, first, frost)) {
			gone.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void whatARingKeepsUp(final GameTestHelper helper) {
		final ServerPlayer unseen = wearer(helper, PowerRing.UNSEEN), ember = wearer(helper, PowerRing.EMBERHEART), wind = wearer(helper, PowerRing.HIGH_WIND),
			queen = wearer(helper, PowerRing.RED_QUEEN);
		for (final ServerPlayer player : List.of(unseen, ember, wind, queen)) {
			RingEffects.tick(player, 1);
		}
		check(helper, unseen.hasEffect(MobEffects.INVISIBILITY), "the Unseen Band should hide its wearer");
		check(helper, ember.hasEffect(MobEffects.FIRE_RESISTANCE), "the Emberheart should keep fire off");
		check(helper, wind.hasEffect(MobEffects.SPEED) && wind.getEffect(MobEffects.SPEED).getAmplifier() == 1 && wind.hasEffect(MobEffects.JUMP_BOOST), "the High Wind should be as quick as the mod's");
		final double whole = queen.getAttributeValue(Attributes.ATTACK_DAMAGE);
		queen.setHealth(queen.getMaxHealth() * 0.4F);
		RingEffects.tick(queen, 2);
		check(helper, near(queen.getAttributeValue(Attributes.ATTACK_DAMAGE), whole + 2.0), "the Red Queen should hit harder below half");
		wear(queen, ItemStack.EMPTY, ItemStack.EMPTY);
		RingEffects.tick(queen, 3);
		check(helper, near(queen.getAttributeValue(Attributes.ATTACK_DAMAGE), whole - 1.0), "and not with the ring off");
		for (final ServerPlayer player : List.of(unseen, ember, wind, queen)) {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void hungerAndWear(final GameTestHelper helper) {
		final ServerPlayer hearth = wearer(helper, PowerRing.HEARTHKEEPER), anvil = wearer(helper, PowerRing.ANVIL_FATHER);
		check(helper, near(RingEffects.exhaustion(hearth, 3.0F), 2.0) && near(RingEffects.exhaustion(anvil, 3.0F), 3.0), "the Hearthkeeper alone should slow hunger");
		final int worn = RingEffects.wear(anvil, 2000);
		check(helper, worn > 850 && worn < 1150, "about half of 2000 points of wear should be spared, not leave %s", worn);
		check(helper, RingEffects.wear(hearth, 7) == 7 && RingEffects.wear(null, 7) == 7, "nobody else's should be");
		hearth.discard();
		anvil.discard();
		helper.succeed();
	}

	@GameTest
	public void itWakesOnceADay(final GameTestHelper helper) {
		final Mob husk = mob(helper, EntityTypes.HUSK);
		final DamageSource blow = helper.getLevel().damageSources().mobAttack(husk);
		final ServerPlayer blind = wearer(helper, PowerRing.BLIND_KING);
		final float hearts = blind.getMaxHealth();
		blind.setHealth(hearts * 0.5F);
		RingEffects.hurt(blind, blow);
		check(helper, husk.hasEffect(MobEffects.GLOWING), "whatever hurts the Blind King's wearer should show");
		check(helper, !blind.hasEffect(MobEffects.REGENERATION), "at half health it should sleep");
		blind.setHealth(hearts * 0.2F);
		RingEffects.hurt(blind, blow);
		check(helper, blind.hasEffect(MobEffects.REGENERATION) && near(blind.getMaxHealth(), hearts + 8.0), "near death it should wake, with four more hearts");
		blind.removeAllEffects();
		blind.setHealth(hearts * 0.2F);
		RingEffects.hurt(blind, blow);
		check(helper, !blind.hasEffect(MobEffects.REGENERATION), "but only once a day");
		blind.setAttached(RingEffects.WOKE, helper.getLevel().getServer().overworld().getGameTime() - RingEffects.WAKE_AGAIN);
		RingEffects.hurt(blind, blow);
		check(helper, blind.hasEffect(MobEffects.REGENERATION), "a day on it should wake again");
		husk.discard();
		blind.discard();
		helper.succeed();
	}
}
