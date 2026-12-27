package com.jaymospowers.core.wounds;

import com.jaymospowers.armory.LeadShot;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.core.BlastGore;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The old guns' real shot ({@link LeadShot}): what stays in a body, what tears through, and TaCZ's bullets swapped for it. */
public final class LeadWoundsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer gunner(final GameTestHelper helper, final double x, final double z) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "gunner"));
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		player.setPos(helper.absoluteVec(new Vec3(x, 1.0, z)));
		return player;
	}

	/** Someone to shoot at, standing still and facing south, with health to spare. */
	private static Husk body(final GameTestHelper helper, final double x, final double z, final float health) {
		final Husk husk = helper.spawn(EntityTypes.HUSK, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setNoAi(true);
		husk.setBaby(false);
		for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
			husk.setItemSlot(slot, ItemStack.EMPTY);
		}
		husk.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		husk.setHealth(health);
		face(husk);
		return husk;
	}

	private static void face(final LivingEntity body) {
		body.setYRot(0.0F);
		body.yBodyRot = 0.0F;
		body.yBodyRotO = 0.0F;
		body.setYHeadRot(0.0F);
	}

	/** One of {@code kind} at {@code body}'s chest from {@code way} back along its line, for {@code damage}. */
	private static LeadShot shoot(final GameTestHelper helper, final LivingEntity by, final LivingEntity body, final LeadShot.Kind kind, final Vec3 way,
		final double damage) {
		final Vec3 chest = body.position().add(0.0, body.getBbHeight() * 0.6, 0.0);
		final LeadShot shot = LeadShot.of(helper.getLevel(), by, kind, chest.subtract(way.scale(2.0)), way.scale(4.0), at -> damage);
		helper.getLevel().addFreshEntity(shot);
		return shot;
	}

	private static List<WoundMarks.Mark> holes(final LivingEntity body) {
		return WoundMarks.marks(body).stream().filter(mark -> mark.kind() == WoundMarks.Kind.HOLE).toList();
	}

	private static final Vec3 NORTHWARD = new Vec3(0.0, 0.0, -1.0), EASTWARD = new Vec3(1.0, 0.0, 0.0);

	@GameTest(maxTicks = 40)
	public void aPistolBallStaysInTheChest(final GameTestHelper helper) {
		final Husk body = body(helper, 4.5, 3.5, 200.0F);
		shoot(helper, gunner(helper, 4.5, 6.5), body, LeadShot.Kind.PISTOL, NORTHWARD, 10.0);
		helper.runAfterDelay(4, () -> {
			final List<WoundMarks.Mark> holes = holes(body);
			check(helper, body.getHealth() < 200.0F, "it hurt");
			check(helper, holes.size() == 1 && holes.get(0).lead() == LeadShot.Kind.PISTOL, "one hole, with the ball in it: %s", holes);
			final WoundMarks.Mark hole = holes.get(0);
			check(helper, hole.part() == BodyPart.BODY && hole.side() == WoundMarks.FRONT, "in the front of the trunk: %s side %s", hole.part(), hole.side());
			check(helper, Math.abs(hole.across() - 0.5F) < 0.1F, "in the middle, where it struck: %s", hole.across());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aMusketBallTearsThroughIntoTheNext(final GameTestHelper helper) {
		final Husk body = body(helper, 4.5, 4.5, 200.0F), behind = body(helper, 4.5, 2.5, 200.0F);
		shoot(helper, gunner(helper, 4.5, 7.5), body, LeadShot.Kind.BALL, NORTHWARD, 20.0);
		helper.runAfterDelay(6, () -> {
			final List<WoundMarks.Mark> holes = holes(body);
			check(helper, holes.size() == 2 && holes.stream().allMatch(hole -> hole.lead() == null), "a hole in and a hole out, no ball left: %s", holes);
			check(helper, holes.get(1).exit() && holes.get(1).side() == WoundMarks.BACK, "out of the back");
			check(helper, behind.getHealth() < 200.0F, "the one behind is hit too");
			check(helper, 200.0F - behind.getHealth() < 200.0F - body.getHealth(), "less hard");
			check(helper, holes(behind).stream().anyMatch(hole -> hole.lead() == LeadShot.Kind.BALL), "and it stays in them");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void plateStopsAMusketBall(final GameTestHelper helper) {
		final Husk body = body(helper, 4.5, 3.5, 200.0F);
		body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
		shoot(helper, gunner(helper, 4.5, 6.5), body, LeadShot.Kind.BALL, NORTHWARD, 20.0);
		helper.runAfterDelay(4, () -> {
			check(helper, holes(body).stream().anyMatch(hole -> hole.lead() == LeadShot.Kind.BALL), "the ball is still in there: %s", holes(body));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aShotFromTheWestIsInTheRightSide(final GameTestHelper helper) {
		// (facing south, west is on the right hand)
		final Husk body = body(helper, 4.5, 4.5, 200.0F);
		shoot(helper, gunner(helper, 1.5, 4.5), body, LeadShot.Kind.PELLET, EASTWARD, 4.0);
		helper.runAfterDelay(4, () -> {
			final List<WoundMarks.Mark> holes = holes(body);
			check(helper, holes.size() == 1 && holes.get(0).side() == WoundMarks.RIGHT, "on the right: %s", holes.isEmpty() ? -1 : holes.get(0).side());
			check(helper, holes.get(0).part() == BodyPart.RIGHT_ARM, "in the right arm: %s", holes.get(0).part());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void eachPelletIsSeen(final GameTestHelper helper) {
		final Husk body = body(helper, 4.5, 3.5, 200.0F);
		final ServerPlayer gunner = gunner(helper, 4.5, 6.5);
		for (int i = 0; i < 5; i++) {
			shoot(helper, gunner, body, LeadShot.Kind.PELLET, NORTHWARD, 4.0);
		}
		helper.runAfterDelay(4, () -> {
			check(helper, holes(body).stream().filter(hole -> hole.lead() == LeadShot.Kind.PELLET).count() == 5, "five pellets in: %s", holes(body).size());
			check(helper, body.getHealth() <= 200.0F - 5 * 3.0F, "and every one of them hurt: %s", body.getHealth());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void theShotThatKillsIsInTheBody(final GameTestHelper helper) {
		final Husk body = body(helper, 4.5, 3.5, 3.0F);
		shoot(helper, gunner(helper, 4.5, 6.5), body, LeadShot.Kind.PISTOL, NORTHWARD, 10.0);
		helper.runAfterDelay(4, () -> {
			check(helper, !body.isAlive() || Downed.isDowned(body), "it's dead or down");
			check(helper, holes(body).stream().anyMatch(hole -> hole.lead() == LeadShot.Kind.PISTOL), "with the ball in it");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aMissSticksInTheWall(final GameTestHelper helper) {
		helper.setBlock(4, 2, 1, Blocks.STONE);
		final LeadShot shot = LeadShot.of(helper.getLevel(), gunner(helper, 4.5, 6.5), LeadShot.Kind.BALL, helper.absoluteVec(new Vec3(4.5, 2.5, 5.5)),
			NORTHWARD.scale(5.0), at -> 20.0);
		helper.getLevel().addFreshEntity(shot);
		helper.runAfterDelay(5, () -> {
			check(helper, shot.isAlive() && shot.stuck(), "stuck in the stone");
			helper.setBlock(4, 2, 1, Blocks.AIR);
			helper.runAfterDelay(LeadShotLooks.EVERY, () -> {
				check(helper, !shot.isAlive(), "gone with its block");
				helper.succeed();
			});
		});
	}

	/** (how long a stuck ball may take to notice its block has gone) */
	private static final class LeadShotLooks {
		static final int EVERY = 12;
	}

	@GameTest
	public void aBlunderbussPelletTearsAsItsShotDoes(final GameTestHelper helper) {
		final ServerPlayer gunner = gunner(helper, 4.5, 6.5);
		final LeadShot pellet = LeadShot.of(helper.getLevel(), gunner, LeadShot.Kind.PELLET, gunner.position(), NORTHWARD, at -> 4.0);
		final LeadShot ball = LeadShot.of(helper.getLevel(), gunner, LeadShot.Kind.BALL, gunner.position(), NORTHWARD, at -> 20.0);
		check(helper, BlastGore.blunderShot(helper.getLevel().damageSources().mobProjectile(pellet, gunner)), "a pellet is a blunderbuss's shot");
		check(helper, !BlastGore.blunderShot(helper.getLevel().damageSources().mobProjectile(ball, gunner)), "a musket's ball isn't");
		helper.succeed();
	}

	/** Fires our gun {@code name} as TaCZ does, and counts what comes out: {our lead, TaCZ's own bullets}. */
	private static int[] fired(final GameTestHelper helper, final String name) {
		final ServerPlayer gunner = gunner(helper, 4.5, 6.5);
		gunner.setYRot(180.0F);
		// (TaCZ takes the muzzle from between where it stood last tick and where it stands)
		gunner.setOldPosAndRot();
		final ItemStack gun = TaczGuns.flintlock(name, 1);
		gunner.setItemInHand(InteractionHand.MAIN_HAND, gun);
		try {
			final Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
			final Object it = operator.getMethod("fromLivingEntity", LivingEntity.class).invoke(null, gunner);
			final Object holder = operator.getMethod("getDataHolder").invoke(it);
			final Supplier<Float> pitch = () -> 0.0F, yaw = () -> 180.0F;
			operator.getMethod("initialData").invoke(it);
			// (what drawing the gun works out for it: nothing fires without)
			Class.forName("com.tacz.guns.resource.modifier.AttachmentPropertyManager").getMethod("postChangeEvent", LivingEntity.class, ItemStack.class)
				.invoke(null, gunner, gun);
			holder.getClass().getField("currentGunItem").set(holder, (Supplier<ItemStack>) () -> gun);
			gun.getItem().getClass().getMethod("shoot", holder.getClass(), ItemStack.class, Supplier.class, Supplier.class, LivingEntity.class)
				.invoke(gun.getItem(), holder, gun, pitch, yaw, gunner);
		} catch (ReflectiveOperationException e) {
			throw helper.assertionException("TaCZ didn't fire: %s", String.valueOf(e.getCause() == null ? e : e.getCause()));
		}
		int lead = 0, theirs = 0;
		for (final Entity entity : helper.getLevel().getEntitiesOfClass(Entity.class, gunner.getBoundingBox().inflate(3.0))) {
			if (entity instanceof LeadShot shot && shot.getOwner() == gunner) {
				lead++;
			} else if (entity.getClass().getName().equals("com.tacz.guns.entity.EntityKineticBullet")) {
				theirs++;
			}
		}
		return new int[] {lead, theirs};
	}

	@GameTest
	public void taczsOldGunsFireLead(final GameTestHelper helper) {
		if (TaczGuns.LOADED) {
			for (final String gun : new String[] {"musket", "musket_bayonet_iron", "flintlock_pistol", "blunderbuss"}) {
				final int[] out = fired(helper, gun);
				final int most = gun.equals("blunderbuss") ? 10 : 1;
				check(helper, out[0] == most && out[1] == 0, "%s: %s of ours and %s of TaCZ's, not %s and 0", gun, out[0], out[1], most);
			}
		}
		helper.succeed();
	}
}
