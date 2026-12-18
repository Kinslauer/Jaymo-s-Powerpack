package com.jaymospowers.core.wounds;

import com.jaymospowers.core.HoldProgress;
import com.jaymospowers.core.HudBar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.Consumable;
import org.jspecify.annotations.Nullable;

/**
 * Eating and drinking while downed, for everyone. Andy (2026-12-09): "I also died here because i couldnt eat the food while
 * downed. this should now be possible." His picks (the downed-rescue page): everyone who's down and awake (not passed out
 * or knocked out) can eat or drink what's in either hand; it only feeds them (Second Wind, {@link SelfRevive}, stays the
 * perk that gets you up by eating). Hold use, as Second Wind's eating: it takes {@link #SLOWER} times as long as eating it
 * standing, and the {@code HOLD_HITS}th hit breaks the bite off ({@link Downed}'s held actions), to start again. Water,
 * milk, soups and every other drink go the same way; healing items keep their struggle up ({@link HealStruggle}).
 * Starving still hurts the downed (his pick: you can eat your way out of it now).
 * <p>
 * {@link #feed}: someone else feeds a downed player (the body menu's Feed row; Kingdoms' rescuers do it their own way).
 */
public final class DownedEating {
	/** How many times as long a bite takes lying down (half speed). */
	public static final int SLOWER = 2;
	/** How long use may go unpressed before it's let go (vanilla repeats it every 4). */
	static final int GRACE = 8;

	/** A downed player eating: when use last came, how far along, which hand. */
	private static final class Bite {
		long held;
		int ticks, hits;
		final InteractionHand hand;

		Bite(InteractionHand hand, long held) {
			this.hand = hand;
			this.held = held;
		}
	}

	private static final Map<UUID, Bite> EATING = new HashMap<>();

	private DownedEating() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DownedEating::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> EATING.clear());
	}

	/** The bite's job in {@link HoldProgress}: this time down, this item (let go, the bar stays for the next hold of it). */
	private static String job(Player player, ItemStack stack) {
		return "downed_eat:" + Downed.since(player) + ":" + stack.getItem();
	}

	/** Something to eat or drink (not a healing item: those are {@link HealStruggle}'s). */
	public static boolean edible(ItemStack stack) {
		if (stack.isEmpty() || HealStruggle.healing(stack)) {
			return false;
		}
		Consumable c = stack.get(DataComponents.CONSUMABLE);
		return c != null && (c.animation() == ItemUseAnimation.EAT || c.animation() == ItemUseAnimation.DRINK);
	}

	/** {@code who} could eat or drink {@code stack} now (food when they're full, as standing, no). */
	public static boolean canHave(LivingEntity who, ItemStack stack) {
		if (!edible(stack)) {
			return false;
		}
		Consumable c = stack.get(DataComponents.CONSUMABLE);
		return c != null && c.canConsume(who, stack);
	}

	/** Down and awake: the hands may feed them. Both sides. */
	public static boolean able(Player player) {
		return Downed.isDowned(player) && !Downed.passedOut(player) && !player.hasAttached(Downed.KNOCKED);
	}

	/** Whether {@code player} holds something they could eat or drink lying there (either hand). Both sides: the downed keys let use through for it. */
	public static boolean canEat(Player player) {
		return able(player) && (canHave(player, player.getMainHandItem()) || canHave(player, player.getOffhandItem()));
	}

	/** A downed player's use (from {@link Downed}'s slack hands): food or drink in that hand is a bite. Else null. */
	static @Nullable InteractionResult use(Player player, InteractionHand hand) {
		if (!able(player) || !canHave(player, player.getItemInHand(hand))) {
			return null;
		}
		if (player instanceof ServerPlayer server) {
			long now = server.level().getGameTime();
			Bite b = EATING.get(server.getUUID());
			if (b == null || b.hand != hand) {
				b = new Bite(hand, now);
				b.ticks = HoldProgress.get(server.getUUID(), job(server, server.getItemInHand(hand)));
				EATING.put(server.getUUID(), b);
			} else {
				b.held = now;
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** {@code player} took a hit: the {@code most}th breaks off their bite. */
	static void struck(ServerPlayer player, int most) {
		Bite b = EATING.get(player.getUUID());
		if (b != null && ++b.hits >= most) {
			EATING.remove(player.getUUID());
			HoldProgress.forget(player.getUUID(), job(player, player.getItemInHand(b.hand)));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.eat_broken").withStyle(ChatFormatting.RED));
		}
	}

	/** How long {@code stack} takes {@code player} lying down (ticks). */
	static int need(ServerPlayer player, ItemStack stack) {
		return Math.max(20, stack.getUseDuration(player) * SLOWER);
	}

	private static void tick(MinecraftServer server) {
		if (EATING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Bite>> it = EATING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Bite> entry = it.next();
			Bite b = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			ItemStack stack = player.getItemInHand(b.hand);
			long now = level.getGameTime();
			if (!able(player) || !canHave(player, stack) || now - b.held > GRACE || SelfRevive.canEat(player) && SelfRevive.food(stack)) {
				it.remove();
				if (able(player) && !(SelfRevive.canEat(player) && SelfRevive.food(stack))) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.eat_stopped").withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			Consumable c = stack.get(DataComponents.CONSUMABLE);
			boolean drink = c != null && c.animation() == ItemUseAnimation.DRINK;
			b.ticks++;
			HoldProgress.set(player.getUUID(), job(player, stack), b.ticks);
			if (b.ticks % 4 == 0) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), drink ? SoundEvents.GENERIC_DRINK.value() : SoundEvents.GENERIC_EAT.value(),
					SoundSource.PLAYERS, 0.5F, 0.9F + level.getRandom().nextFloat() * 0.2F);
				if (!drink) {
					if (!stack.isEmpty()) {
						level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack.getItem()), player.getX(), player.getEyeY() - 0.1, player.getZ(), 3,
							0.1, 0.05, 0.1, 0.05);
					}
				}
			}
			int need = need(player, stack);
			if (b.ticks < need) {
				if (b.ticks % 2 == 0) {
					HudBar.hold(player, "downed_eat", b.ticks / (float) need, HudBar.GREEN,
						Component.translatable(drink ? "bar.jaymospowers.downed_drinking" : "bar.jaymospowers.downed_eating"), true);
				}
				continue;
			}
			it.remove();
			HoldProgress.forget(player.getUUID(), job(player, stack));
			// as eaten standing: the food, the drink's effects, the bowl or bottle back
			player.setItemInHand(b.hand, stack.finishUsingItem(level, player));
			if (!drink) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.4F, 1.0F);
			}
		}
	}

	/**
	 * {@code by} feeds downed {@code player} one of {@code stack} (taken from it): as if they'd eaten it themselves. What's
	 * left of it (a bowl, a bottle) goes to {@code by}'s pack if it's a player's, else to {@code player}'s. False, and nothing
	 * taken, if they couldn't have it (full, or not food or drink).
	 */
	public static boolean feed(ServerPlayer player, LivingEntity by, ItemStack stack) {
		if (!(player.level() instanceof ServerLevel level) || !canHave(player, stack)) {
			return false;
		}
		ItemStack one = stack.split(1);
		Consumable c = one.get(DataComponents.CONSUMABLE);
		boolean drink = c != null && c.animation() == ItemUseAnimation.DRINK;
		ItemStack left = one.finishUsingItem(level, player);
		if (!left.isEmpty()) {
			Player to = by instanceof Player p ? p : player;
			if (!to.getInventory().add(left) && !left.isEmpty()) {
				to.drop(left, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), drink ? SoundEvents.GENERIC_DRINK.value() : SoundEvents.GENERIC_EAT.value(),
			SoundSource.PLAYERS, 0.7F, 1.0F);
		by.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/** The first thing {@code feeder} could feed {@code player}: what's in their main hand, else the first in their hotbar, then pack. */
	public static ItemStack fare(Player feeder, Player player) {
		if (canHave(player, feeder.getMainHandItem())) {
			return feeder.getMainHandItem();
		}
		if (canHave(player, feeder.getOffhandItem())) {
			return feeder.getOffhandItem();
		}
		for (int i = 0; i < feeder.getInventory().getContainerSize(); i++) {
			ItemStack s = feeder.getInventory().getItem(i);
			if (canHave(player, s)) {
				return s;
			}
		}
		return ItemStack.EMPTY;
	}
}
