package com.jaymospowers.armory;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The cyclebow ({@link Cyclebow}). One use does one thing, by what the gun holds:
 * <ul>
 * <li><b>Spanned</b> (string drawn, bolts in the drum): looses the first bolt loaded, as its own {@link BoltProjectile} with its
 * effect and its oil, and the drum turns the next one round. The last bolt leaves the string slack.</li>
 * <li><b>Empty, with a full cartridge in the other hand</b>: the cartridge's three bolts go in at once, in its order, and the string
 * is spanned.</li>
 * <li><b>Slack, fewer than three bolts</b>: loads one bolt from the pack (the stack in the other hand first, else the first in the
 * pack), which leaves the pack. The third spans the string. Sneaking, or having no bolts to load, spans a part-loaded gun on what it
 * holds instead.</li>
 * </ul>
 * Each move waits out its own animation (the cooldown) and is sent to every client as {@link Cyclebow#MOVED}.
 */
public class CyclebowItem extends Item {
	private enum Act {
		FIRE, CARTRIDGE, LOAD, SPAN, NO_BOLTS
	}

	public CyclebowItem(Properties properties) {
		super(properties);
	}

	/** What a use would do now. Reads only, so the client and the server agree. */
	private static Act decide(Player player, ItemStack gun, InteractionHand hand) {
		Cyclebow.Load load = Cyclebow.load(gun);
		if (load.drawn() && load.rounds() > 0) {
			return Act.FIRE;
		}
		ItemStack other = player.getItemInHand(other(hand));
		if (load.rounds() == 0 && other.is(Cyclebow.CARTRIDGE) && Cyclebow.clip(other).full()) {
			return Act.CARTRIDGE;
		}
		boolean bolts = !Cyclebow.findBolts(player, other).isEmpty();
		if (load.rounds() > 0 && (player.isShiftKeyDown() || !bolts)) {
			return Act.SPAN;
		}
		return bolts ? Act.LOAD : Act.NO_BOLTS;
	}

	private static InteractionHand other(InteractionHand hand) {
		return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack gun = player.getItemInHand(hand);
		Act act = decide(player, gun, hand);
		if (act == Act.NO_BOLTS) {
			if (player instanceof ServerPlayer server) {
				server.sendOverlayMessage(Component.translatable("message.jaymospowers.cyclebow.no_bolts").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.FAIL;
		}
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		Cyclebow.Move move = switch (act) {
			case FIRE -> fire(server, player, gun);
			case CARTRIDGE -> cartridge(player, gun, player.getItemInHand(other(hand)));
			case LOAD -> load(player, gun, hand);
			default -> span(gun);
		};
		player.getCooldowns().addCooldown(gun, move.ticks);
		player.setAttached(Cyclebow.MOVED, new Cyclebow.Moved(server.getGameTime(), hand == InteractionHand.MAIN_HAND, move.ordinal()));
		player.awardStat(Stats.ITEM_USED.get(this));
		return InteractionResult.SUCCESS;
	}

	/** Looses the first bolt loaded. */
	private static Cyclebow.Move fire(ServerLevel level, Player player, ItemStack gun) {
		Cyclebow.Load load = Cyclebow.load(gun);
		int rounds = load.rounds();
		ItemStack bolt = load.bolts().getFirst().create();
		List<ItemStackTemplate> rest = List.copyOf(load.bolts().subList(1, rounds));
		gun.set(Cyclebow.LOAD, new Cyclebow.Load(rest, !rest.isEmpty()));
		if (bolt.getItem() instanceof BoltItem item) {
			AbstractArrow arrow = Projectile.spawnProjectileFromRotation(
				(l, owner, stack) -> item.createArrow(l, stack, owner, gun), level, bolt, player, 0.0F, Cyclebow.SPEED, Cyclebow.SPREAD);
			arrow.pickup = player.hasInfiniteMaterials() ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.0F, 1.15F);
		if (!rest.isEmpty()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		return rounds >= 3 ? Cyclebow.Move.FIRE : rounds == 2 ? Cyclebow.Move.FIRE_2 : Cyclebow.Move.FIRE_1;
	}

	/** Puts the cartridge's bolts into the empty gun, and the string is spanned. */
	private static Cyclebow.Move cartridge(Player player, ItemStack gun, ItemStack cartridge) {
		gun.set(Cyclebow.LOAD, new Cyclebow.Load(List.copyOf(Cyclebow.clip(cartridge).bolts()), true));
		cartridge.set(Cyclebow.CLIP, Cyclebow.Clip.EMPTY);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
		return Cyclebow.Move.CARTRIDGE_LOAD;
	}

	/** Takes one bolt from the pack into the drum. */
	private static Cyclebow.Move load(Player player, ItemStack gun, InteractionHand hand) {
		Cyclebow.Load load = Cyclebow.load(gun);
		ItemStack source = Cyclebow.findBolts(player, player.getItemInHand(other(hand)));
		ItemStackTemplate bolt = Cyclebow.template(source);
		source.shrink(1);
		int rounds = load.rounds() + 1;
		gun.set(Cyclebow.LOAD, new Cyclebow.Load(Cyclebow.plus(load.bolts(), bolt), rounds >= Cyclebow.CHAMBERS));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 1.0F,
			0.9F + 0.1F * rounds);
		if (rounds >= Cyclebow.CHAMBERS) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
		}
		return rounds == 1 ? Cyclebow.Move.LOAD_1 : rounds == 2 ? Cyclebow.Move.LOAD_2 : Cyclebow.Move.LOAD_3;
	}

	/** Spans a part-loaded gun on its one or two bolts. */
	private static Cyclebow.Move span(ItemStack gun) {
		Cyclebow.Load load = Cyclebow.load(gun);
		gun.set(Cyclebow.LOAD, new Cyclebow.Load(load.bolts(), true));
		return load.rounds() == 1 ? Cyclebow.Move.SPAN_1 : Cyclebow.Move.SPAN_2;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		Cyclebow.Load load = Cyclebow.load(stack);
		builder.accept(Component.translatable(load.rounds() == 0 ? "tooltip.jaymospowers.cyclebow.empty"
			: load.drawn() ? "tooltip.jaymospowers.cyclebow.spanned" : "tooltip.jaymospowers.cyclebow.slack", load.rounds(), Cyclebow.CHAMBERS)
			.withStyle(ChatFormatting.GRAY));
		Cyclebow.describe(load.bolts(), builder);
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
