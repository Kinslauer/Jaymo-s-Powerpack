package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

/**
 * What each of the {@link Farwatch} carries: a disc of star iron that hums before a world falls, days before anyone could see
 * it, faster as it comes. It does more the more worlds its owner has helped to stop ({@link FarwatchJoining#rank}), and does
 * nothing for anybody who isn't one of them.
 */
public final class StarIronToken extends Item {
	// ---- tuning ----
	/** It hums from this long before one appears (ticks of play), this often at first and at the last, and in the end while it falls. */
	private static final int HUMS_FROM = 3 * 24000, SLOWEST = 1200, FASTEST = 240, FALLING = 400;

	public static Item TOKEN;
	private static int hummed;

	private StarIronToken(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("star_iron_token"));
		TOKEN = Registry.register(BuiltInRegistries.ITEM, key, new StarIronToken(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()
			.component(DataComponents.LORE, lore(0))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(TOKEN));
	}

	private static ItemLore lore(int rank) {
		List<Component> lines = new ArrayList<>();
		for (int i = 0; i <= Math.max(0, rank); i++) {
			lines.add(Component.translatable("item.jaymospowers.star_iron_token." + i).withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false)));
		}
		return new ItemLore(lines);
	}

	static void give(ServerPlayer player) {
		ItemStack token = new ItemStack(TOKEN);
		token.set(DataComponents.LORE, lore(FarwatchJoining.rank(player)));
		player.getInventory().placeItemBackInInventory(token, Prediction.SERVER_ONLY);
	}

	static boolean carried(ServerPlayer player) {
		return player.getInventory().contains(stack -> stack.is(TOKEN));
	}

	/** How long between one hum and the next (ticks), or 0 for quiet: {@code due} ticks before the next world, or with one {@code falling}. */
	static int hums(int due, boolean falling) {
		if (falling) {
			return FALLING;
		}
		return due > HUMS_FROM ? 0 : (int) Mth.lerp(due / (float) HUMS_FROM, FASTEST, SLOWEST);
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 20 != 0) {
			return;
		}
		int every = hums(Incursion.due(server), Incursion.falling(server));
		boolean hum = every > 0 && (now < hummed || now - hummed >= every);
		if (hum) {
			hummed = now;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!FarwatchJoining.joined(player)) {
				continue;
			}
			int rank = FarwatchJoining.rank(player);
			boolean carries = false;
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack stack = player.getInventory().getItem(i);
				if (stack.is(TOKEN)) {
					carries = true;
					ItemLore lore = lore(rank);
					if (!lore.equals(stack.get(DataComponents.LORE))) {
						stack.set(DataComponents.LORE, lore);
					}
					if (stack.getOrDefault(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false) != every > 0) {
						stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, every > 0);
					}
				}
			}
			if (carries && hum) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6F, 0.5F);
			}
		}
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(player instanceof ServerPlayer server)) {
			return InteractionResult.SUCCESS;
		}
		if (FarwatchJoining.rank(server) < FarwatchJoining.CALL) {
			return InteractionResult.PASS;
		}
		ItemStack token = player.getItemInHand(hand);
		if (FarwatchJoining.call(server)) {
			player.getCooldowns().addCooldown(token, FarwatchJoining.CALL_EVERY);
		} else {
			int left = FarwatchJoining.callIn(server);
			player.getCooldowns().addCooldown(token, left > 0 ? left : 40);
			server.sendOverlayMessage(Component.translatable("message.jaymospowers.farwatch.nobody"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		if (!(player instanceof ServerPlayer server) || !(target instanceof PathfinderMob mob) || FarwatchJoining.rank(server) < FarwatchJoining.CHOOSE) {
			return InteractionResult.PASS;
		}
		return FarwatchJoining.choose(server, mob) ? InteractionResult.SUCCESS_SERVER : InteractionResult.PASS;
	}
}
