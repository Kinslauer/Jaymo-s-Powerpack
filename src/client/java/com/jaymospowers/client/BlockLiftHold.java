package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.bits.LanternPickup;
import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.core.BlockChoice;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.CarryOnCompat;
import com.jaymospowers.core.HudBar;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's picks, 2026-12-13: "Shift + hold right-click lifts anything liftable with a short bar") In place of the Use / Lift
 * box: sneak + right-click on a block Carry On could lift (empty hands), or on a lantern (whatever is in hand), starts a
 * hold. A bar fills for {@link Carry#LIFT_TICKS}; full, the block is lifted ({@link BlockChoice.Option#LIFT}). Let go
 * sooner and it's the sneak-click it always was ({@link BlockChoice.Option#USE}: Kitchen's cooking screen, a chest...).
 * Standing up or looking off the block lets the hold go with nothing done. The interact key does the block's other uses.
 */
public final class BlockLiftHold {
	private static final Identifier PHASE = JaymosPowers.id("block_lift_hold");
	private static final String BAR = "jaymospowers:block_lift";

	/** The hold under way: on which block, the click that began it, as sneaking or not, since which tick. */
	private record Hold(BlockPos pos, BlockHitResult hit, boolean sneaking, int start) {
	}

	private static @Nullable Hold hold;
	/** Lifted: nothing more until right-click is let go. */
	private static boolean spent;
	private static int ticks;

	private BlockLiftHold() {
	}

	static void register() {
		// before every other use hook, so the click goes nowhere else while it's held
		UseBlockCallback.EVENT.addPhaseOrdering(PHASE, Event.DEFAULT_PHASE);
		UseBlockCallback.EVENT.register(PHASE, BlockLiftHold::use);
		ClientTickEvents.END_CLIENT_TICK.register(BlockLiftHold::tick);
	}

	private static InteractionResult use(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (!level.isClientSide() || player.isSpectator() || CarryOnCompat.isCarrying(player) || Carry.isCarrying(player) || Carry.isCarried(player)) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		if (hold != null && hold.pos.equals(pos) || spent) {
			// (use repeats while it's held: the same hold)
			return InteractionResult.FAIL;
		}
		if (!takes(player, level, pos, level.getBlockState(pos))) {
			return InteractionResult.PASS;
		}
		// the main hand comes first; FAIL stops the click there (nothing is sent), so the off hand never gets it
		if (hand == InteractionHand.MAIN_HAND) {
			hold = new Hold(pos.immutable(), hit, player.isShiftKeyDown(), ticks);
		}
		return InteractionResult.FAIL;
	}

	/** Whether a sneak + hold of use lifts this block. */
	static boolean takes(Player player, Level level, BlockPos pos, BlockState state) {
		if (LanternPickup.lantern(state)) {
			return player.isSecondaryUseActive() && !com.jaymospowers.power.zfighter.ZFighterOpenings.playing(player);
		}
		return CarryOnCompat.keyPressed(player) && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
			&& CarryOnCompat.couldLift(player, level, pos, state);
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean held = minecraft.options.keyUse.isDown();
		if (!held) {
			spent = false;
		}
		Hold now = hold;
		if (now == null) {
			return;
		}
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null) {
			end();
			return;
		}
		if (!held) {
			// let go before the bar filled: the sneak-click as it always was
			end();
			send(now, BlockChoice.Option.USE);
			return;
		}
		boolean onIt = minecraft.hitResult instanceof BlockHitResult on && on.getBlockPos().equals(now.pos);
		if (!player.isShiftKeyDown() || !onIt || !takes(player, minecraft.level, now.pos, minecraft.level.getBlockState(now.pos))) {
			end();
			spent = true;
			return;
		}
		int elapsed = ticks - now.start;
		if (elapsed >= Carry.LIFT_TICKS) {
			end();
			spent = true;
			send(now, BlockChoice.Option.LIFT);
			return;
		}
		HudBars.show(BAR, HudBar.style(HudBar.HOLD, HudBar.GOLD, 0, true), elapsed / (float) Carry.LIFT_TICKS, null, null);
	}

	private static void end() {
		hold = null;
		HudBars.clear(BAR);
	}

	private static void send(Hold now, BlockChoice.Option option) {
		if (ClientPlayNetworking.canSend(BlockChoice.Choose.TYPE)) {
			ClientPlayNetworking.send(new BlockChoice.Choose(now.hit, now.sneaking, option));
		}
	}
}
