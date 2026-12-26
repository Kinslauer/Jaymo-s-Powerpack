package com.jaymospowers.test;

import com.jaymospowers.core.Carry;
import com.jaymospowers.fishing.FishSpecies;
import com.jaymospowers.fishing.LiveFish;
import com.jaymospowers.fishing.Species;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * Andy (2026-12-09): "the catfish is visible but i was unable to hurt it or grab it ... the hitbox while it is flopping
 * needs to be hittable ... the grab input should change from right click to F+M1 tap ... there should be an option to
 * execute it there". A player's blow lands on a wild fish, swimming or flopping on the bank, even one the crosshair isn't
 * on; F + a tap grabs one by the tail into the right hand, and a tap with it in hand knocks it dead.
 */
public final class FishTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Which damage listeners turn {@code source} away from {@code target} (to name the one in a failure). */
	@SuppressWarnings("unchecked")
	private static List<String> refusers(final LivingEntity target, final DamageSource source, final float amount) {
		final List<String> out = new ArrayList<>();
		try {
			final Event<ServerLivingEntityEvents.AllowDamage> event = ServerLivingEntityEvents.ALLOW_DAMAGE;
			Class<?> c = event.getClass();
			Field handlers = null;
			while (c != null && handlers == null) {
				for (final Field f : c.getDeclaredFields()) {
					if (f.getType().isArray()) {
						handlers = f;
					}
				}
				c = c.getSuperclass();
			}
			if (handlers == null) {
				return out;
			}
			handlers.setAccessible(true);
			for (final Object h : (Object[]) handlers.get(event)) {
				if (h instanceof ServerLivingEntityEvents.AllowDamage allow && !allow.allowDamage(target, source, amount)) {
					out.add(h.getClass().getName());
				}
			}
		} catch (final ReflectiveOperationException e) {
			out.add("(couldn't read: " + e + ")");
		}
		return out;
	}

	private static LivingEntity catfish(final GameTestHelper helper, final BlockPos at) {
		final EntityType<?> type = FishSpecies.type(Species.CATFISH);
		check(helper, type != null, "the catfish is registered");
		return (LivingEntity) helper.spawn(type, at);
	}

	private static void struck(final GameTestHelper helper, final LivingEntity fish) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(fish.getX() + 1.2, fish.getY(), fish.getZ());
		final float before = fish.getHealth();
		final DamageSource source = player.damageSources().playerAttack(player);
		final List<String> refusing = refusers(fish, source, 3.0F);
		player.attack(fish);
		final float after = fish.getHealth();
		check(helper, after < before || !fish.isAlive(), "a bare-handed blow hurts the fish (%s -> %s); refused by %s", before, after, refusing);
		helper.succeed();
	}

	@GameTest
	public void swimmingFishTakesABlow(final GameTestHelper helper) {
		for (int x = 0; x < 3; x++) {
			for (int z = 0; z < 3; z++) {
				for (int y = 1; y < 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
				}
			}
		}
		struck(helper, catfish(helper, new BlockPos(1, 1, 1)));
	}

	@GameTest
	public void floppingFishTakesABlow(final GameTestHelper helper) {
		struck(helper, catfish(helper, new BlockPos(1, 1, 1)));
	}

	private static void water(final GameTestHelper helper) {
		for (int x = 0; x < 4; x++) {
			for (int z = 0; z < 4; z++) {
				for (int y = 1; y < 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
				}
			}
		}
	}

	/** {@code player} stood at {@code from} (relative), looking at {@code at}'s middle. */
	private static void lookAt(final GameTestHelper helper, final ServerPlayer player, final Vec3 from, final Vec3 at) {
		final Vec3 feet = helper.absoluteVec(from);
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
	}

	@GameTest
	public void fTapGrabsAFishByTheTailAndATapKillsIt(final GameTestHelper helper) {
		water(helper);
		final LivingEntity fish = catfish(helper, new BlockPos(1, 1, 1));
		((net.minecraft.world.entity.Mob) fish).setNoAi(true);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		lookAt(helper, player, new Vec3(3.2, 3.0, 1.5), fish.getBoundingBox().getCenter());
		check(helper, LiveFish.inReach(player) == fish, "the fish in front is the one in reach");
		check(helper, Carry.grabFish(player), "F + a tap grabs it");
		check(helper, Carry.inArms(player) == fish, "it's in hand");
		final Carry.Carrying carrying = player.getAttached(Carry.CARRYING);
		check(helper, carrying != null && carrying.hold() == Carry.PART, "hung from the right hand, as a severed part is");
		check(helper, LiveFish.whack(player), "a tap with it in hand knocks it dead");
		check(helper, !fish.isAlive() || fish.isRemoved(), "it's dead");
		check(helper, Carry.inArms(player) == null, "and out of hand");
		helper.succeed();
	}

	/**
	 * Andy (2026-12-19): "you should be able to grab live fish right out of the water, with the interact key or right
	 * click". The right-click goes through every mod's use hook, as a real one does, so one that takes it first shows here.
	 */
	@GameTest
	public void aBareHandsRightClickGrabsAFish(final GameTestHelper helper) {
		water(helper);
		final LivingEntity fish = catfish(helper, new BlockPos(1, 1, 1));
		((net.minecraft.world.entity.Mob) fish).setNoAi(true);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		lookAt(helper, player, new Vec3(3.2, 3.0, 1.5), fish.getBoundingBox().getCenter());
		final net.minecraft.world.InteractionResult result = net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker()
			.interact(player, helper.getLevel(), net.minecraft.world.InteractionHand.MAIN_HAND, fish, null);
		check(helper, Carry.inArms(player) == fish, "a right-click with a bare hand grabs the fish (the hooks said %s)", result);
		final Carry.Carrying carrying = player.getAttached(Carry.CARRYING);
		check(helper, carrying != null && carrying.hold() == Carry.PART, "hung from the right hand");
		helper.succeed();
	}

	@GameTest
	public void aRightClickWithABucketLeavesTheFishToIt(final GameTestHelper helper) {
		water(helper);
		final LivingEntity fish = catfish(helper, new BlockPos(1, 1, 1));
		((net.minecraft.world.entity.Mob) fish).setNoAi(true);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
		lookAt(helper, player, new Vec3(3.2, 3.0, 1.5), fish.getBoundingBox().getCenter());
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker()
			.interact(player, helper.getLevel(), net.minecraft.world.InteractionHand.MAIN_HAND, fish, null);
		check(helper, Carry.inArms(player) == null, "a bucket in hand isn't a grab");
		helper.succeed();
	}

	@GameTest
	public void theInteractKeyGrabsAFish(final GameTestHelper helper) {
		water(helper);
		final LivingEntity fish = catfish(helper, new BlockPos(1, 1, 1));
		((net.minecraft.world.entity.Mob) fish).setNoAi(true);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		lookAt(helper, player, new Vec3(3.2, 3.0, 1.5), fish.getBoundingBox().getCenter());
		final Object[] provider = (Object[]) net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("jaymospowers:interact");
		check(helper, provider != null, "Powers shares its interact key words");
		@SuppressWarnings("unchecked")
		final String label = ((java.util.function.BiFunction<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity, String>) provider[0])
			.apply(player, fish);
		check(helper, "interact.jaymospowers.grab_fish".equals(label), "the key's prompt on a fish is Grab, not %s", label);
		@SuppressWarnings("unchecked")
		final boolean done = ((java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity>) provider[1])
			.test(player, fish);
		check(helper, done && Carry.inArms(player) == fish, "the key grabs it");
		helper.succeed();
	}

	@GameTest
	public void aSmallFishIsDrawnAsFarAsItsBubblesShow(final GameTestHelper helper) {
		// (Andy, 2026-12-09, of the bubbles and boils: "they should be visible") a perch's box is 0.2 across: the game alone
		// would draw it only within about 13 blocks
		water(helper);
		final EntityType<?> type = FishSpecies.type(Species.PERCH);
		check(helper, type != null, "the perch is registered");
		final LivingEntity perch = (LivingEntity) helper.spawn(type, new BlockPos(1, 1, 1));
		check(helper, perch.shouldRenderAtSqrDistance(40.0 * 40.0), "a perch 40 blocks off is drawn");
		check(helper, !perch.shouldRenderAtSqrDistance(60.0 * 60.0), "but not one 60 blocks off");
		helper.succeed();
	}

	/** Andy (2026-12-26): "i dont see fish swimming to bread i'll throw in the water". A carp comes to a loaf and eats it all. */
	@GameTest(maxTicks = 1200)
	public void aCarpComesToBreadAndEatsIt(final GameTestHelper helper) {
		carpEats(helper, new Vec3(4.0, 3.5, 4.0));
	}

	/** Bread drifts in against the bank more often than not: a carp still comes to its open side, whichever bank it is. */
	@GameTest(maxTicks = 1200)
	public void aCarpComesToBreadAtTheBank(final GameTestHelper helper) {
		carpEats(helper, new Vec3(4.5, 3.5, 6.85));
	}

	private static void carpEats(final GameTestHelper helper, final Vec3 thrown) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				for (int y = 1; y < 4; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || x == 7 || z == 7 ? Blocks.GLASS : Blocks.WATER);
				}
			}
		}
		final EntityType<?> type = FishSpecies.type(Species.CARP);
		check(helper, type != null, "the carp is registered");
		final LivingEntity carp = (LivingEntity) helper.spawn(type, new BlockPos(1, 1, 1));
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 bank = helper.absoluteVec(new Vec3(7.5, 4.0, 7.5));
		player.snapTo(bank.x, bank.y, bank.z, 0.0F, 0.0F);
		final Vec3 at = helper.absoluteVec(thrown);
		final net.minecraft.world.entity.item.ItemEntity bread = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), at.x, at.y, at.z,
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD), 0.0, 0.0, 0.0);
		bread.setThrower(player);
		bread.setPickUpDelay(32767);
		helper.getLevel().addFreshEntity(bread);
		helper.succeedWhen(() -> check(helper, bread.isRemoved(), "the loaf is eaten (%s in all, in water %s, %s; at %s; carp at %s, in water %s, doing %s)",
			bread.getItem(), bread.isInWater(), com.jaymospowers.fishing.life.FishFood.why((net.minecraft.world.entity.Mob) carp, bread), helper.relativeVec(bread.position()), helper.relativeVec(carp.position()),
			carp.isInWater(), ((com.jaymospowers.mixin.MobGoalsAccessor) carp).jaymospowers$goals().getAvailableGoals().stream()
				.map(g -> g.getGoal().getClass().getSimpleName() + (g.isRunning() ? "*" : "")).toList()));
	}

	/** A fish that ends up on the bank flops back into the water beside it. */
	@GameTest(maxTicks = 300)
	public void aFishOnTheBankFlopsBackIn(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 1, z), x > 1 && x < 6 && z > 1 && z < 6 ? Blocks.WATER : Blocks.STONE);
			}
		}
		final EntityType<?> type = FishSpecies.type(Species.CARP);
		check(helper, type != null, "the carp is registered");
		final LivingEntity carp = (LivingEntity) helper.spawn(type, new BlockPos(0, 2, 3));
		helper.succeedWhen(() -> check(helper, carp.isAlive() && carp.isInWater(), "it's back in the water, not at %s", helper.relativeVec(carp.position())));
	}

	/** The tackle box (Andy's fishing picks): what's on the rod is changed from inside it, nothing is lost, and the box keeps what's put in it. */
	@GameTest
	public void theTackleBoxChangesWhatIsOnTheRod(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final var inventory = player.getInventory();
		final var box = new net.minecraft.world.item.ItemStack(com.jaymospowers.fishing.TackleBox.ITEM);
		inventory.setSelectedSlot(0);
		inventory.setItem(0, box);
		inventory.setItem(3, new net.minecraft.world.item.ItemStack(com.jaymospowers.fishing.Tackle.SPINNING_ROD));
		inventory.setItem(4, new net.minecraft.world.item.ItemStack(com.jaymospowers.fishing.Tackle.EARTHWORM, 5));
		inventory.setItem(5, new net.minecraft.world.item.ItemStack(com.jaymospowers.fishing.FishTackle.BARBED_HOOK, 2));
		inventory.setItem(6, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT));
		box.use(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
		check(helper, player.containerMenu instanceof com.jaymospowers.fishing.TackleBoxMenu, "the box opens, not %s", player.containerMenu);
		final var menu = player.containerMenu;
		// the hotbar is the menu's last nine slots
		final int hotbar = menu.slots.size() - 9;
		for (final int slot : new int[] {0, 4, 5, 6}) {
			menu.clicked(hotbar + slot, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
		}
		check(helper, inventory.getItem(0) == box, "the open box stays in the hand");
		check(helper, inventory.getItem(4).isEmpty() && inventory.getItem(5).isEmpty(), "worms and hooks go in the box: %s, %s", inventory.getItem(4), inventory.getItem(5));
		check(helper, inventory.getItem(6).is(net.minecraft.world.item.Items.DIRT), "dirt doesn't");
		final int trays = com.jaymospowers.fishing.TackleBoxMenu.TRAYS;
		menu.clicked(trays, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
		menu.clicked(trays + 1, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
		final var rod = inventory.getItem(3);
		check(helper, com.jaymospowers.fishing.FishTackle.fit(rod).hook() == com.jaymospowers.fishing.FishTackle.BARBED, "a barbed hook goes on the rod");
		check(helper, rod.has(com.jaymospowers.fishing.HookBait.BAIT), "and a worm on the hook");
		check(helper, menu.getSlot(trays).getItem().getCount() == 4 && menu.getSlot(trays + 1).getItem().getCount() == 1, "one of each was used: %s, %s",
			menu.getSlot(trays).getItem(), menu.getSlot(trays + 1).getItem());
		// and off again
		menu.clicked(com.jaymospowers.fishing.TackleBoxMenu.HOOK, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
		check(helper, com.jaymospowers.fishing.FishTackle.fit(rod).isNone() && menu.getSlot(trays + 1).getItem().getCount() == 2, "the hook comes off, back in the box");
		player.closeContainer();
		int held = 0;
		for (final var stack : box.getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
			net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyItemCopyStream().toList()) {
			held += stack.getCount();
		}
		check(helper, held == 6, "closed, the box holds four worms and two hooks, not %s things", held);
		helper.succeed();
	}
}
