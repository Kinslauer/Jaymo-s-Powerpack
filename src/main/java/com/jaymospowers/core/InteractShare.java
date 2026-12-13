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
 * <li>A severed head or limb is picked up (the plain right-click of an empty hand: {@link Carry}).</li>
 * <li>With sneak, a Cooking for Blockheads oven's door opens ({@link BlockChoice#openOvenDoor}).</li>
 * <li>A fire user (Emberborn blood, a Pyre: {@link com.jaymospowers.power.ember.RunningHot#user}) lights a candle with no
 * flame on them: "fire sorcerers or anyone with fire abilities dont need a fire on them, they can conjure it".</li>
 * </ul>
 */
public final class InteractShare {
	/** Kitchen's keys for these (see {@code Interact.PROVIDERS} and {@code Interact.CONJURES_FIRE}). */
	static final String PROVIDER = "jaymospowers:interact", CONJURES_FIRE = "jaymospowers:conjures_fire";

	private InteractShare() {
	}

	public static void init() {
		BiFunction<Player, Entity, String> entityLabel = (player, entity) -> {
			if (BodyMenu.body(entity)) {
				return "interact.jaymospowers.body_menu";
			}
			return entity instanceof SeveredPart ? "interact.jaymoskitchen.pick_up" : null;
		};
		// (a severed part goes on to Kitchen's own: the right-click of an empty hand)
		BiPredicate<Player, Entity> entityAct = (player, entity) -> player instanceof ServerPlayer server && BodyMenu.body(entity)
			&& BodyMenu.openMenu(server, entity);
		BiFunction<Player, BlockPos, String> blockLabel = (player, pos) -> player.isShiftKeyDown() && oven(player.level().getBlockState(pos))
			? "interact.jaymospowers.open_door" : null;
		BiPredicate<Player, BlockPos> blockAct = (player, pos) -> {
			if (!(player instanceof ServerPlayer server) || !player.isShiftKeyDown()) {
				return false;
			}
			BlockState state = server.level().getBlockState(pos);
			if (!oven(state)) {
				return false;
			}
			Direction front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
			return BlockChoice.openOvenDoor(server, (ServerLevel) server.level(), pos, new BlockHitResult(Vec3.atCenterOf(pos), front, pos, false));
		};
		var share = FabricLoader.getInstance().getObjectShare();
		share.put(PROVIDER, new Object[] {entityLabel, entityAct, blockLabel, blockAct});
		Predicate<Player> conjures = com.jaymospowers.power.ember.RunningHot::user;
		share.put(CONJURES_FIRE, conjures);
	}

	private static boolean oven(BlockState state) {
		return state.is(BlockChoice.OVENS) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
	}
}
