package com.jaymospowers.core;

import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.equine.Mule;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.animal.equine.ZombieHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy's picks, 2026-12-13) What Jaymo's Powers adds to Kitchen's interact key ({@code com.jaymoskitchen.interact.Interact},
 * read through Fabric Loader's object share, so it needs no newer Kitchen than the one Powers builds against):
 * <ul>
 * <li>On someone downed, tied up or out cold, the key opens the body menu ({@link BodyMenu#openMenu}).</li>
 * <li>(Andy, 2026-12-13) On a horse, the key hauls up whoever you hold (carried or dragged) over its back ({@link Sling}),
 * and otherwise opens its menu: haul up, take down, check saddlebags, ride.</li>
 * <li>A severed head or limb is picked up (the plain right-click of an empty hand: {@link Carry}).</li>
 * <li>(Andy, 2026-12-19: "you should be able to grab live fish right out of the water, with the interact key or right
 * click") With a bare hand, a live fish is taken by the tail ({@link Carry#grabFish}), as right-click and F + a tap take it.</li>
 * <li>With sneak, a Cooking for Blockheads oven's door opens ({@link BlockChoice#openOvenDoor}).</li>
 * <li>A fire user (Emberborn blood, a Pyre: {@link com.jaymospowers.power.ember.RunningHot#user}) lights a candle with no
 * flame on them: "fire sorcerers or anyone with fire abilities dont need a fire on them, they can conjure it".</li>
 * <li>(Andy, 2026-12-27) With sneak, a body's open wounds are drunk from while the key is held, and a severed head or limb,
 * lying there or in your hand, is eaten a bite a press ({@link FeedOnDead}).</li>
 * </ul>
 */
public final class InteractShare {
	/** Kitchen's keys for these (see {@code Interact.PROVIDERS} and {@code Interact.CONJURES_FIRE}). */
	static final String PROVIDER = "jaymospowers:interact", CONJURES_FIRE = "jaymospowers:conjures_fire";

	private InteractShare() {
	}

	/** Whether you'd call it a horse: the game counts camels, llamas, dragons, elephants and goats you ride as horses too. */
	private static boolean horsey(Entity entity) {
		return entity instanceof Horse || entity instanceof Donkey || entity instanceof Mule || entity instanceof SkeletonHorse || entity instanceof ZombieHorse;
	}

	public static void init() {
		BiFunction<Player, Entity, String> entityLabel = (player, entity) -> {
			String feeding = FeedOnDead.label(player, entity);
			if (feeding != null) {
				return feeding;
			}
			if (BodyMenu.body(entity)) {
				return "interact.jaymospowers.body_menu";
			}
			if (BodyMenu.horse(entity) && Sling.menuFor(player, entity)) {
				// (Andy, 2026-12-13) holding someone, the key hauls them up over its back; otherwise the horse's menu
				return Sling.holdsHeavable(player) ? "interact.jaymospowers.haul_up"
					: horsey(entity) ? "interact.jaymospowers.horse_menu" : "interact.jaymospowers.mount_menu";
			}
			if (com.jaymospowers.fishing.LiveFish.liftable(entity) && player.getMainHandItem().isEmpty() && !Carry.isCarrying(player)
				&& !Carry.isCarried(entity)) {
				return "interact.jaymospowers.grab_fish";
			}
			// (Andy's picks, 2026-12-18) a bare-bone limb gives a bone, as right-click does; a head torn off with its spine has the
			// spine pulled off first (Andy, 2026-12-21)
			return entity instanceof SeveredPart part ? part.hasSpine() ? "interact.jaymoskitchen.pull_spine"
				: part.boneLimb() ? "interact.jaymoskitchen.take_bone" : "interact.jaymoskitchen.pick_up" : null;
		};
		// (a severed part goes on to Kitchen's own: the right-click of an empty hand)
		BiPredicate<Player, Entity> entityAct = (player, entity) -> {
			if (!(player instanceof ServerPlayer server)) {
				return false;
			}
			if (FeedOnDead.press(server, entity)) {
				return true;
			}
			if (com.jaymospowers.fishing.LiveFish.isFish(entity)) {
				// (a fish it can't take, slipped off or out of reach: nothing else)
				Carry.grabFish(server, entity);
				return true;
			}
			if (BodyMenu.horse(entity) && !BodyMenu.body(entity) && Sling.menuFor(player, entity)) {
				if (Sling.offersHaulUp(server, entity)) {
					Sling.heave(server, entity);
					return true;
				}
				return BodyMenu.openMenu(server, entity);
			}
			return BodyMenu.body(entity) && BodyMenu.openMenu(server, entity);
		};
		BiFunction<Player, BlockPos, String> blockLabel = (player, pos) -> {
			// (a limb in your hand is eaten whatever you're looking at)
			String eating = FeedOnDead.heldLabel(player);
			if (eating != null) {
				return eating;
			}
			BlockState state = player.level().getBlockState(pos);
			// Kitchen performs the same empty-hand use as a right click after checking reach and protection.
			if (state.getBlock() instanceof com.jaymospowers.ground.LooseStonesBlock.Flint) {
				return "interact.jaymoskitchen.pick_up";
			}
			return player.isShiftKeyDown() && oven(state) ? "interact.jaymospowers.open_door" : null;
		};
		BiPredicate<Player, BlockPos> blockAct = (player, pos) -> {
			if (!(player instanceof ServerPlayer server) || !player.isShiftKeyDown()) {
				return false;
			}
			if (FeedOnDead.pressHeld(server)) {
				return true;
			}
			BlockState state = server.level().getBlockState(pos);
			if (!oven(state)) {
				return false;
			}
			Direction front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
			return BlockChoice.openOvenDoor(server, (ServerLevel) server.level(), pos, new BlockHitResult(Vec3.atCenterOf(pos), front, pos, false));
		};
		// (the key still down on a body or a limb: the next gulp, the next bite)
		BiPredicate<Player, Entity> entityHold = (player, entity) -> player instanceof ServerPlayer server && FeedOnDead.hold(server, entity);
		var share = FabricLoader.getInstance().getObjectShare();
		share.put(PROVIDER, new Object[] {entityLabel, entityAct, blockLabel, blockAct, entityHold});
		Predicate<Player> conjures = com.jaymospowers.power.ember.RunningHot::user;
		share.put(CONJURES_FIRE, conjures);
	}

	private static boolean oven(BlockState state) {
		return state.is(BlockChoice.OVENS) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
	}
}
