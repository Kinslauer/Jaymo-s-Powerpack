package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A world-breaking bomb (Andy's pick, 2026-12-28: "A bomb you can build: built from star metal, carried down to the heart,
 * and choose whether to set it off. Single use, only works on a falling world, slow to carry. On a living world it costs
 * the same karma as breaking it any other way.").
 * <p>
 * Carrying one weighs you down ({@link MobEffects#SLOWNESS}). Off a falling world it does nothing. At a falling world's
 * {@link HeartBlock heart}, using it once primes it for {@link #CONFIRM_TICKS} so you can choose whether to pull the trigger
 * or step back; letting go for {@link #LET_GO} and using it again while primed consumes it, counts the breaking through {@link Aftermath#breaks}, and shatters
 * the world through {@link Endings#broken}.
 */
public final class WorldBomb extends Item {
	// ---- tuning ----
	/** How near the heart you must stand to prime or set it off (blocks). */
	static final double HEART_REACH = 8.0;
	/** How long a primed bomb waits for you to confirm detonation before disarming (ticks). */
	static final long CONFIRM_TICKS = 200L;
	/** How long the use button must have been let go before a primed bomb can be set off (ticks): held down, it uses again every 4. */
	static final long LET_GO = 20L;
	/** How often we check for players carrying one and prune expired primes (ticks). */
	private static final int EVERY = 20;
	/** Slowness amplifier (1 = Slowness II) and duration (ticks) while carrying it. */
	private static final int SLOW_LEVEL = 1, SLOW_TICKS = 35;
	private static final int BLAST_COLOR = 0xFFFFAA55;

	public static Item ITEM;

	/** {@code last} is when they last used it: a use soon after that is the same press, still held. */
	private record Primed(int world, long until, long last) {
	}

	/** Players who primed a bomb at a heart and haven't confirmed or stepped back yet. */
	private static final Map<UUID, Primed> PRIMED = new HashMap<>();

	private WorldBomb(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("world_bomb"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new WorldBomb(new Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()
			.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.jaymospowers.world_bomb.lore").withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(true)))))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(ITEM));
		ServerTickEvents.END_SERVER_TICK.register(WorldBomb::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PRIMED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PRIMED.clear());
	}

	/** Whether {@code player} carries a world-breaking bomb anywhere in their pack or hands. */
	static boolean carrying(ServerPlayer player) {
		if (player.getOffhandItem().is(ITEM)) {
			return true;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (player.getInventory().getItem(i).is(ITEM)) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isCreative() && !player.isSpectator() && carrying(player)) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, SLOW_LEVEL, true, false, true));
			}
		}
		Iterator<Map.Entry<UUID, Primed>> it = PRIMED.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Primed> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || now >= entry.getValue().until() || !nearHeart(player, entry.getValue().world())) {
				it.remove();
				if (player != null && now >= entry.getValue().until()) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_bomb.disarmed"));
				}
			}
		}
	}

	private static boolean nearHeart(ServerPlayer player, int world) {
		Incursion.State state = Landing.at(player.level(), player.position());
		if (!state.on() || state.target() != world) {
			return false;
		}
		BlockPos heart = Landing.heart(player.level().getServer(), state);
		return player.position().distanceTo(Vec3.atCenterOf(heart)) <= HEART_REACH;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player instanceof ServerPlayer user) {
			return tryUse(user, stack) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * {@code player} tries to use {@code stack} where they stand. Does nothing off a falling world; away from its heart,
	 * tells them to carry it down there; at the heart, first use primes it and a second, once the button has been let go for {@link #LET_GO}, sets it off.
	 */
	static boolean tryUse(ServerPlayer player, ItemStack stack) {
		return tryUse(player, stack, player.level().getServer().overworld().getGameTime());
	}

	/** As {@link #tryUse(ServerPlayer, ItemStack)}, at {@code now} (the Overworld's game time). */
	static boolean tryUse(ServerPlayer player, ItemStack stack, long now) {
		if (!stack.is(ITEM)) {
			return false;
		}
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Incursion.State state = Landing.at(level, player.position());
		if (!state.on()) {
			PRIMED.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_bomb.only_falling"));
			return false;
		}
		BlockPos heart = Landing.heart(server, state);
		if (player.position().distanceTo(Vec3.atCenterOf(heart)) > HEART_REACH) {
			PRIMED.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_bomb.bring_to_heart"));
			return false;
		}
		Primed primed = PRIMED.get(player.getUUID());
		if (primed == null || primed.world() != state.target() || now >= primed.until()) {
			PRIMED.put(player.getUUID(), new Primed(state.target(), now + CONFIRM_TICKS, now));
			level.playSound(null, heart, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 2.5F, 0.7F);
			Vec3 at = Vec3.atCenterOf(heart);
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.6, at.z, 16, 0.4, 0.4, 0.4, 0.03);
			String key = state.what() == Incursion.Kind.LIVING ? "message.jaymospowers.world_bomb.primed_living" : "message.jaymospowers.world_bomb.primed";
			player.sendOverlayMessage(Component.translatable(key));
			return true;
		}
		if (now - primed.last() < LET_GO) {
			// (still holding the press that primed it: that never sets it off)
			PRIMED.put(player.getUUID(), new Primed(primed.world(), primed.until(), now));
			return true;
		}
		PRIMED.remove(player.getUUID());
		return detonate(player, stack, state, heart);
	}

	/** Whether {@code player} has currently primed a bomb at a falling world's heart. */
	static boolean primed(ServerPlayer player) {
		return PRIMED.containsKey(player.getUUID());
	}

	/** Sets off the bomb at {@code heart}, consuming one item and breaking {@code state}'s world through {@link Aftermath#breaks}. */
	static boolean detonate(ServerPlayer player, ItemStack stack, Incursion.State state, BlockPos heart) {
		if (!state.on() || !stack.is(ITEM)) {
			return false;
		}
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		if (!player.isCreative()) {
			stack.shrink(1);
		}
		if (level.getBlockState(heart).is(Landing.HEART)) {
			level.removeBlock(heart, false);
		}
		Vec3 at = Vec3.atCenterOf(heart);
		MagicFx.blast(level, at.x, at.y, at.z, 8.0F, BLAST_COLOR);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.x, at.y, at.z, 4, 2.0, 2.0, 2.0, 0.0);
		level.playSound(null, heart, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 6.0F, 0.5F);
		Blows.remember(server, state.target(), player, Landing.HEART_DEED);
		Aftermath.breaks(server, state.target(), player.getUUID(), 1.0F);
		Endings.broken(server, state);
		return true;
	}
}
