package com.jaymospowers.client.rig;

import com.jaymospowers.rig.RigOctoWork;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's Work Arms on the wearer's own client ({@link RigOctoWork}): with the switch on and the arms out, left
 * click on a block no longer digs it by hand. Press marks the block, holding and dragging stretches a box from it to
 * what you look at (each block in it shows a crack, so you see what will come out), and letting go sends the order.
 * Left click at a creature, or at nothing, is your own swing as ever. Also the hold's screen.
 */
public final class RigOctoWorkClient {
	/** How hard the marked blocks are cracked, so they read as marked. */
	static final int MARK_STAGE = 2;
	/** The marks' own ids, clear of every entity's and the arms' own. */
	static final int MARK_ID = -2_000_000;

	private static @Nullable BlockPos start, end;
	private static final List<BlockPos> MARKED = new ArrayList<>();

	private RigOctoWorkClient() {
	}

	static void init() {
		MenuScreens.register(RigOctoWork.MENU, RigOctoHoldScreen::new);
		MenuScreens.register(com.jaymospowers.rig.SteamHarness.MENU, RigOctoHoldScreen::new);
		ClientPreAttackCallback.EVENT.register(RigOctoWorkClient::attack);
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoWorkClient::tick);
		RigOctoBuildClient.init();
	}

	/** Left click (pressed, or held): taken for the arms when it's on a block and they're at work. */
	private static boolean attack(Minecraft minecraft, LocalPlayer player, int clicks) {
		if (!RigOctoWork.working(player) || player.isSpectator()) {
			return false;
		}
		if (start != null) {
			// dragging a box: no hand digging meanwhile
			return true;
		}
		if (clicks <= 0 || minecraft.hitResult instanceof EntityHitResult) {
			return false;
		}
		BlockPos at = looked(player);
		if (at == null) {
			return false;
		}
		start = at;
		end = at;
		mark(minecraft);
		return true;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (start == null) {
			return;
		}
		if (player == null || !RigOctoWork.working(player) || minecraft.gui.screen() != null) {
			clear(minecraft);
			return;
		}
		if (!minecraft.options.keyAttack.isDown()) {
			// let go: the order goes
			ClientPlayNetworking.send(new RigOctoWork.Dig(start, end));
			clear(minecraft);
			return;
		}
		BlockPos at = looked(player);
		if (at != null && !at.equals(end)) {
			end = clamp(start, at);
			mark(minecraft);
		}
	}

	/** The block you look at within the arms' reach, or null. */
	private static @Nullable BlockPos looked(LocalPlayer player) {
		HitResult hit = player.pick(RigOctoWork.digReach(player), 1.0F, false);
		return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : null;
	}

	/** {@code to}, pulled in so the box from {@code from} is no bigger than the arms take on at once. */
	private static BlockPos clamp(BlockPos from, BlockPos to) {
		LocalPlayer player = Minecraft.getInstance().player;
		int max = (player == null ? RigOctoWork.MAX_SIDE : RigOctoWork.maxSide(player)) - 1;
		return new BlockPos(from.getX() + Math.max(-max, Math.min(max, to.getX() - from.getX())),
			from.getY() + Math.max(-max, Math.min(max, to.getY() - from.getY())), from.getZ() + Math.max(-max, Math.min(max, to.getZ() - from.getZ())));
	}

	/** Cracks every solid block in the box, and clears the last box's. */
	private static void mark(Minecraft minecraft) {
		unmark(minecraft);
		if (minecraft.level == null || start == null || end == null) {
			return;
		}
		int most = minecraft.player == null ? RigOctoWork.MAX_BOX : RigOctoWork.maxBox(minecraft.player);
		for (BlockPos pos : BlockPos.betweenClosed(start, end)) {
			if (MARKED.size() >= most) {
				break;
			}
			if (!minecraft.level.getBlockState(pos).isAir()) {
				minecraft.level.destroyBlockProgress(MARK_ID - MARKED.size(), pos.immutable(), MARK_STAGE);
				MARKED.add(pos.immutable());
			}
		}
	}

	private static void unmark(Minecraft minecraft) {
		if (minecraft.level != null) {
			for (int i = 0; i < MARKED.size(); i++) {
				minecraft.level.destroyBlockProgress(MARK_ID - i, MARKED.get(i), -1);
			}
		}
		MARKED.clear();
	}

	private static void clear(Minecraft minecraft) {
		unmark(minecraft);
		start = null;
		end = null;
	}
}
