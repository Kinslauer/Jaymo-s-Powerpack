package com.jaymoskingdoms.powder;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The powder explosives' items ({@link Explosives}). */
final class ExplosiveItems {
	/** How far off the pocket mortar can be aimed (blocks): the field mortar's furthest throw. */
	static final double MORTAR_REACH = 44.0;

	private ExplosiveItems() {
	}

	enum Kind {
		TRAP, MINE
	}

	/** The spell line every explosive with a blueprint shows. */
	static void spellLine(ItemStack stack, Consumer<Component> lines) {
		String spell = Explosives.spellOf(stack);
		if (spell != null) {
			lines.accept(Component.translatable("item.jaymoskingdoms." + Explosives.blueprintName(spell)).withStyle(ChatFormatting.AQUA));
		}
	}

	/** Sneak-use by a Tinkerer by a bench takes it apart to learn it ({@link Explosives#study}). */
	static boolean studied(Player player, ItemStack stack) {
		return player instanceof ServerPlayer sp && Explosives.study(sp, stack);
	}

	/** A trap (on the ground) or a mine (on the ground or a wall): use it on a block to lay it there. */
	static final class Charge extends Item {
		final Kind kind;

		Charge(Item.Properties properties, Kind kind) {
			super(properties);
			this.kind = kind;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			spellLine(stack, builder);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			return studied(player, player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			Player player = context.getPlayer();
			ItemStack stack = context.getItemInHand();
			if (player != null && studied(player, stack)) {
				return InteractionResult.SUCCESS;
			}
			if (!(context.getLevel() instanceof ServerLevel level)) {
				return InteractionResult.SUCCESS;
			}
			Direction face = context.getClickedFace();
			if (this.kind == Kind.TRAP && face != Direction.UP) {
				return InteractionResult.FAIL;
			}
			Vec3 at = context.getClickLocation();
			PlacedCharge charge;
			if (this.kind == Kind.TRAP) {
				charge = new PowderTrap(Explosives.TRAP_TYPE, level);
			} else {
				charge = new PowderMine(Explosives.MINE_TYPE, level);
				// on a wall it sits against it, half its width out
				at = at.add(face.getStepX() * 0.26, face == Direction.DOWN ? -0.2 : 0.0, face.getStepZ() * 0.26);
			}
			charge.lay(at, player == null ? 0.0F : player.getYRot(), player, stack);
			level.addFreshEntity(charge);
			level.playSound(null, BlockPos.containing(at), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7F, 1.3F);
			stack.consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}

	/** The powder bomb: thrown. */
	static final class Bomb extends Item {
		Bomb(Item.Properties properties) {
			super(properties);
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			spellLine(stack, builder);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (studied(player, stack)) {
				return InteractionResult.SUCCESS;
			}
			if (level instanceof ServerLevel server) {
				PowderBomb bomb = new PowderBomb(player, server, stack.copyWithCount(1));
				bomb.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.1F, 1.0F);
				server.addFreshEntity(bomb);
				server.playSound(null, player.blockPosition(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6F, 0.6F);
			}
			player.getCooldowns().addCooldown(stack, 15);
			stack.consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}

	/** The pocket mortar: use it on the ground; it shells where you look. */
	static final class Mortar extends Item {
		Mortar(Item.Properties properties) {
			super(properties);
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymoskingdoms.pocket_mortar.tip").withStyle(ChatFormatting.GRAY));
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			return studied(player, player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			Player player = context.getPlayer();
			ItemStack stack = context.getItemInHand();
			if (player == null || studied(player, stack)) {
				return InteractionResult.SUCCESS;
			}
			if (!(context.getLevel() instanceof ServerLevel level) || context.getClickedFace() != Direction.UP) {
				return context.getLevel().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.FAIL;
			}
			// its mark: where its setter is looking, out to the field mortar's reach
			Vec3 eye = player.getEyePosition();
			Vec3 far = eye.add(player.getViewVector(1.0F).scale(MORTAR_REACH));
			BlockHitResult hit = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
			Vec3 mark = hit.getType() == HitResult.Type.MISS ? far : hit.getLocation();
			PocketMortar mortar = new PocketMortar(Explosives.MORTAR_TYPE, level);
			mortar.set(context.getClickLocation(), player, mark);
			level.addFreshEntity(mortar);
			level.playSound(null, context.getClickedPos(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.5F, 1.4F);
			stack.consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}

	/** The remote detonator: use it and your mines within reach go off, newest first. */
	static final class Detonator extends Item {
		Detonator(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (studied(player, stack)) {
				return InteractionResult.SUCCESS;
			}
			if (player instanceof ServerPlayer sp) {
				int n = Explosives.detonate(sp);
				sp.level().playSound(null, sp.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.8F, n > 0 ? 1.4F : 0.8F);
				if (n == 0) {
					sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.explosives.no_mines"));
				}
			}
			player.getCooldowns().addCooldown(stack, 10);
			return InteractionResult.SUCCESS;
		}
	}

	/** An inscribed blueprint: fit it to a trap, mine or bomb in a crafting grid. */
	static final class Blueprint extends Item {
		final String element;

		Blueprint(Item.Properties properties, String element) {
			super(properties);
			this.element = element;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymoskingdoms." + Explosives.blueprintName(this.element) + ".tip").withStyle(ChatFormatting.GRAY));
		}
	}
}
