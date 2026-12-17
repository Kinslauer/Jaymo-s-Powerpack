package com.jaymospowers.rig;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;

/** A Rig piece: armour, with what it does (and, on the Core, its charge and its Mind) in the tooltip. */
public class RigItem extends Item {
	final Rig.Piece piece;

	public RigItem(Rig.Piece piece, Item.Properties properties) {
		super(properties);
		this.piece = piece;
	}

	/**
	 * The Octo Core: right click it with fuel on the cursor and the fuel goes into its hold ({@link RigOctoWork#loadFuel});
	 * with a pressure tank, the tank is fitted ({@link RigOctoWork#fitTank}).
	 */
	@Override
	public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		if (action != ClickAction.SECONDARY || !RigOcto.is(stack) || !slot.allowModification(player)) {
			return false;
		}
		if (RigOctoWork.isTank(other)) {
			return RigOctoWork.fitTank(stack, other);
		}
		return RigOctoWork.isFuel(other) && RigOctoWork.loadFuel(stack, other);
	}

	/** An Octo Core used while a Reactor Implant is in: absorbed, raising the implant's grade ({@link RigImplant#absorb}). */
	@Override
	public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, Player player, net.minecraft.world.InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (RigOcto.is(held) && RigImplant.in(player)) {
			if (player instanceof net.minecraft.server.level.ServerPlayer server) {
				return RigImplant.absorb(server, held) ? net.minecraft.world.InteractionResult.SUCCESS_SERVER : net.minecraft.world.InteractionResult.FAIL;
			}
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		return super.use(level, player, hand);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		String base = "tooltip.jaymospowers.rig." + this.piece.id();
		builder.accept(Component.translatable(base + ".passive").withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable(base + ".set").withStyle(ChatFormatting.DARK_AQUA));
		RigFrame frame = RigFrame.of(stack);
		builder.accept(Component.translatable("tooltip.jaymospowers.rig.frame", Component.translatable("rig.jaymospowers.frame." + frame.id()))
			.withStyle(ChatFormatting.DARK_AQUA));
		builder.accept(Component.translatable("tooltip.jaymospowers.rig.tier", RigTiers.of(stack), RigTiers.MAX_TIER).withStyle(ChatFormatting.DARK_AQUA));
		if (this.piece == Rig.Piece.CORE) {
			int charge = stack.getOrDefault(Rig.CHARGE, 0);
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.charge", Math.round(charge * 100.0F / Rig.maxCharge(stack)))
				.withStyle(ChatFormatting.AQUA));
			String mind = stack.get(Rig.MIND);
			builder.accept(mind == null ? Component.translatable("tooltip.jaymospowers.rig.mind_asleep").withStyle(ChatFormatting.DARK_GRAY)
				: Component.translatable("tooltip.jaymospowers.rig.mind", Component.translatable("rig.jaymospowers.personality." + mind))
					.withStyle(ChatFormatting.AQUA));
			if (mind != null) {
				// (0.11.87) the Mind's level
				int level = Rig.level(stack);
				int xp = stack.getOrDefault(Rig.XP, 0);
				builder.accept(level >= Rig.MAX_LEVEL ? Component.translatable("tooltip.jaymospowers.rig.level_max", level).withStyle(ChatFormatting.AQUA)
					: Component.translatable("tooltip.jaymospowers.rig.level", level, xp, Rig.LEVEL_XP[level]).withStyle(ChatFormatting.AQUA));
			}
		}
		if (RigOcto.is(stack)) {
			// the Octo Core: the arms on its spine, and what its grade adds (E1)
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.arms").withStyle(ChatFormatting.GRAY));
			int grade = RigOcto.grade(stack);
			builder.accept(grade >= RigOcto.SIX_ARMS_GRADE ? Component.translatable("tooltip.jaymospowers.rig.octo.six_arms").withStyle(ChatFormatting.AQUA)
				: Component.translatable("tooltip.jaymospowers.rig.octo.grade", RigOcto.SIX_ARMS_GRADE).withStyle(ChatFormatting.DARK_GRAY));
			// (Andy's nanite suit pick f4) the arms' wear: how many are worn or broken, and how they're mended
			int arms = grade >= RigOcto.SIX_ARMS_GRADE ? RigOcto.MAX_ARMS : 4, worn = 0, broken = 0;
			for (int i = 0; i < arms; i++) {
				if (RigOctoArms.broken(stack, i)) {
					broken++;
				} else if (RigOctoArms.wear(stack, i) > 0) {
					worn++;
				}
			}
			if (broken > 0 || worn > 0) {
				builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.wear", broken, worn).withStyle(broken > 0 ? ChatFormatting.RED : ChatFormatting.GOLD));
				builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.mend").withStyle(ChatFormatting.DARK_GRAY));
			}
			if (RigOctoChip.burnt(stack)) {
				// (pick c4) its control chip burnt out: a Rig Forge refit fits a new one
				builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.chip_burnt").withStyle(ChatFormatting.RED));
			}
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.menu").withStyle(ChatFormatting.DARK_AQUA));
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.octo.work").withStyle(ChatFormatting.DARK_AQUA));
			ItemStack plate = RigOctoPlate.plate(stack);
			builder.accept(plate.isEmpty() ? Component.translatable("tooltip.jaymospowers.rig.octo.strap").withStyle(ChatFormatting.DARK_GRAY)
				: Component.translatable("tooltip.jaymospowers.rig.octo.plated", plate.getHoverName()).withStyle(ChatFormatting.GRAY));
		}
		if (this.piece == Rig.Piece.ARMS) {
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.arms.slot").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
