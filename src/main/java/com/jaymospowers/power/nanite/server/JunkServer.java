package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.pickup.Belongings;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Eat junk: with the switch on (it starts off), you keep up to one stack of each kind of junk, and whatever you
 * pick up past that is eaten by your nanites instead: it flies into you as if picked up, with a crunch, and is gone. Junk
 * is what you say it is (cobblestone, dirt, gravel and such to begin with; see the pickup screen). Never anything with a name,
 * anything enchanted, or what a person dropped or owns (see Belongings); only what's picked up off
 * the ground, never what you already carry. Each kind's count for the day goes to your game (the junk screen shows it).
 */
public final class JunkServer {
	private JunkServer() {
	}

	/** Junk to begin with. */
	public static final List<Item> DEFAULTS = List.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.DIRT, Items.GRAVEL, Items.ANDESITE,
		Items.DIORITE, Items.GRANITE, Items.TUFF, Items.NETHERRACK);
	/** How often a player's told what was eaten (ticks). */
	private static final int TELL_EVERY = 60;

	/** What each player's nanites have eaten (by kind) today, and which day that is, and when they were last told. */
	private static final class Eaten {
		final Map<Item, Integer> counts = new HashMap<>();
		long day = -1L;
		long told = -1000L;
	}

	private static final Map<UUID, Eaten> EATEN = new HashMap<>();

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> EATEN.remove(handler.player.getUUID()));
	}

	/**
	 * A drop touched this player and is about to be picked up: true when their nanites ate it instead (it's gone, and the
	 * game's own pickup must not happen).
	 */
	public static boolean eat(final ItemEntity item, final ServerPlayer player) {
		if (item.hasPickUpDelay() || !item.isAlive() || player.isSpectator() || !NanoAttachments.get(player).feature(NanoFeatures.JUNK)) {
			return false;
		}
		final ItemStack stack = item.getItem();
		// (never one with a name, an enchantment or anything else of its own, and never what's somebody's)
		if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty() || !PickupFilter.of(player).eats(stack.getItem()) || !Belongings.free(item, player)) {
			return false;
		}
		// (you keep one stack of it: only what's past that is eaten)
		final int carried = player.getInventory().countItem(stack.getItem());
		final int keep = Math.max(0, stack.getMaxStackSize() - carried);
		if (keep >= stack.getCount()) {
			return false; // (all of it fits under one stack: picked up as usual)
		}
		final int count = stack.getCount() - keep;
		final ServerLevel level = player.level();
		if (keep > 0) {
			// the rest of the stack you keep is picked up the usual way; just the part past it is eaten
			item.setItem(stack.copyWithCount(keep));
		} else {
			player.take(item, count); // (it flies into you, the way a pickup does)
			item.discard();
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.15F, 1.9F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack.getItem()), player.getX(), player.getY() + 0.9, player.getZ(),
			4, 0.2, 0.2, 0.2, 0.02);
		final Eaten eaten = EATEN.computeIfAbsent(player.getUUID(), id -> new Eaten());
		final long day = level.getGameTime() / 24000L;
		if (eaten.day != day) {
			eaten.counts.clear();
			eaten.day = day;
		}
		final int today = eaten.counts.merge(stack.getItem(), count, Integer::sum);
		if (level.getGameTime() - eaten.told >= TELL_EVERY) {
			eaten.told = level.getGameTime();
			player.sendOverlayMessage(Txt.t("junk.ate", "Your nanites ate %s %s (%s today)", count, stack.getHoverName(), today));
		}
		if (ServerPlayNetworking.canSend(player, NanoPayloads.JunkAte.TYPE)) {
			ServerPlayNetworking.send(player, new NanoPayloads.JunkAte(stack.getItem(), today));
		}
		return keep == 0;
	}

	/** How much of this kind this player's nanites have eaten today (for tests). */
	public static int eatenToday(final ServerPlayer player, final Item item) {
		final Eaten eaten = EATEN.get(player.getUUID());
		return eaten == null ? 0 : eaten.counts.getOrDefault(item, 0);
	}
}
