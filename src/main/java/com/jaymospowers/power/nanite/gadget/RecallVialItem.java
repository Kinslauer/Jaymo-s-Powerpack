package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Recall Vial, and the Recall Vial and Hub it starts as. The first time, right-click a block to leave the hub there
 * (some of your nanites go into it, the way Seed Nanites go into a block): the item becomes a Recall Vial. Then
 * right-click anywhere and it takes you to the hub at once; right-click again within ten seconds to go back where you
 * were (after which it needs a little while). Crouch and right-click a block to move the hub there.
 */
public class RecallVialItem extends Item {
	/** Whether this is the vial (true) or the vial and hub, not placed yet (false). */
	private final boolean placed;

	public RecallVialItem(final Properties properties, final boolean placed) {
		super(properties);
		this.placed = placed;
	}

	/** Putting the hub into a block: first time (the vial and hub), or crouching with the vial (moving it). */
	@Override
	public InteractionResult useOn(final UseOnContext context) {
		final Player player = context.getPlayer();
		if (player == null || this.placed && !player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		return placeHub(player, context.getLevel(), context.getHand(), context.getClickedPos());
	}

	/**
	 * The hub goes into this block (any block: a bed, a crafting table, a flower...). Called before the block's own use
	 * (see Recall.init), so a bed or a crafting table takes the hub rather than opening or sleeping.
	 */
	public static InteractionResult placeHub(final Player player, final Level level, final InteractionHand hand, final BlockPos pos) {
		final BlockState block = level.getBlockState(pos);
		if (block.isAir() || block.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (!level.mayInteract(player, pos)) {
			return InteractionResult.FAIL;
		}
		final ItemStack held = player.getItemInHand(hand);
		final boolean first = held.is(Gadgets.RECALL_VIAL_AND_HUB);
		final ItemStack vial = first ? held.transmuteCopy(Gadgets.RECALL_VIAL, 1) : held;
		vial.set(Recall.HUB, GlobalPos.of(level.dimension(), pos.immutable()));
		vial.remove(Recall.RETURN);
		if (first) {
			held.shrink(1);
			if (held.isEmpty()) {
				player.setItemInHand(hand, vial);
			} else {
				player.getInventory().placeItemBackInInventory(vial, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		// some of your nanites stream out of you into the block
		SeedServer.effect(server, pos, SeedPayloads.Effect.HUB_SET, serverPlayer.getId());
		server.playSound(null, pos, NanoSounds.ABSORB, SoundSource.PLAYERS, 0.7F, 1.2F);
		player.sendOverlayMessage(Txt.t("recall_vial_item.hub_is_in", "Your recall hub is in the %s now", block.getBlock().getName()));
		return InteractionResult.SUCCESS;
	}

	/** Right-click anywhere: to the hub, or (within ten seconds of getting there) back where you were. */
	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		if (!this.placed) {
			if (!level.isClientSide()) {
				player.sendOverlayMessage(Txt.t("recall_vial_item.right_click_a_block_to", "Right-click a block to put the hub into it: that's where the vial will take you"));
			}
			return InteractionResult.FAIL;
		}
		if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		final ItemStack vial = player.getItemInHand(hand);
		final long now = server.getGameTime();
		final Recall.Return back = vial.get(Recall.RETURN);
		if (back != null && back.until() > now) {
			// back where you were, then a while before it works again
			final ServerLevel there = server.getServer().getLevel(back.dimension());
			if (there != null) {
				vial.remove(Recall.RETURN);
				Recall.move(serverPlayer, there, new Vec3(back.x(), back.y(), back.z()), back.yaw(), back.pitch());
				player.getCooldowns().addCooldown(vial, Recall.AFTER_UNDO);
				player.sendOverlayMessage(Txt.t("recall_vial_item.back_where_you_were", "Back where you were"));
			}
			return InteractionResult.SUCCESS;
		}
		final GlobalPos hub = vial.get(Recall.HUB);
		final ServerLevel hubLevel = hub == null ? null : server.getServer().getLevel(hub.dimension());
		if (hub == null || hubLevel == null || hubLevel.getBlockState(hub.pos()).isAir()) {
			player.sendOverlayMessage(Txt.t("recall_vial_item.your_hubs_block_is_gone", "Your hub's block is gone: crouch and right-click a block to put the hub there"));
			return InteractionResult.FAIL;
		}
		if (hub.dimension() == level.dimension() && player.blockPosition().closerThan(hub.pos(), 4.0)) {
			player.sendOverlayMessage(Txt.t("recall_vial_item.youre_at_your_hub", "You're at your hub"));
			return InteractionResult.FAIL;
		}
		final Vec3 spot = Recall.standNear(hubLevel, serverPlayer, hub.pos());
		if (spot == null) {
			player.sendOverlayMessage(Txt.t("recall_vial_item.theres_no_room_to_stand", "There's no room to stand at your hub"));
			return InteractionResult.FAIL;
		}
		vial.set(Recall.RETURN, new Recall.Return(level.dimension(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
			now + Recall.UNDO));
		Recall.move(serverPlayer, hubLevel, spot, player.getYRot(), player.getXRot());
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		if (!this.placed) {
			builder.accept(Txt.t("recall_vial_item.right_click_a_block_to_2", "Right-click a block to leave the hub in it").withStyle(ChatFormatting.GRAY));
			builder.accept(Txt.t("recall_vial_item.a_bed_a_crafting_table", "(a bed, a crafting table, a flower...):").withStyle(ChatFormatting.GRAY));
			builder.accept(Txt.t("recall_vial_item.the_vial_will_take_you", "the vial will take you there, at once.").withStyle(ChatFormatting.GRAY));
			return;
		}
		final GlobalPos hub = stack.get(Recall.HUB);
		builder.accept(Txt.t("recall_vial_item.right_click_to_your_hub", "Right-click: to your hub, at once. Again").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("recall_vial_item.within_10_seconds_back_where", "within 10 seconds: back where you were.").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("recall_vial_item.crouch_and_right_click_a", "Crouch and right-click a block: move the hub.").withStyle(ChatFormatting.DARK_GRAY));
		if (hub != null) {
			builder.accept(Txt.t("recall_vial_item.hub_at", "Hub: %s, %s, %s (%s)", hub.pos().getX(), hub.pos().getY(), hub.pos().getZ(),
				hub.dimension().identifier().getPath().replace('_', ' ')).withStyle(ChatFormatting.DARK_AQUA));
		}
	}
}
