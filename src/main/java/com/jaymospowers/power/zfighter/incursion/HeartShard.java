package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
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
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A shard from a broken world's heart (Andy's pick, 2026-12-28: "Follow a shard back to him: a shard from a broken
 * world's heart hums and pulls toward the gate he's sitting at").
 * <p>
 * Dropped when a falling world is broken while the {@link Orchestrator Gatekeeper} still lives. On the Overworld, using it
 * sends a hum and a pull of motes toward his gate on the joined land ({@link Orchestrator#gate}) or the nearest of his
 * ruined portals (Jaymo's Kingdoms' {@code GatekeeperGate#nearest}, using {@code Scout} with zero chunk generation). Once
 * the Gatekeeper is dead ({@link Orchestrator#gone}), the shard goes cold and quiet.
 */
public final class HeartShard extends Item {
	// ---- tuning ----
	/** Within this many blocks of his gate it burns warm; within {@link #NEAR} it hums sharply. */
	static final double HERE = 48.0, NEAR = 250.0;
	/** Cooldown between uses (ticks). */
	private static final int COOLDOWN = 40;
	/** Compass bearings, starting south (yaw 0) or north: 8 cardinal/intercardinal directions by atan2(dx, -dz). */
	private static final String[] BEARINGS = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};

	public static Item ITEM;

	private HeartShard(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("heart_shard"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new HeartShard(new Properties().setId(key).stacksTo(1).rarity(Rarity.RARE).fireResistant()
			.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.jaymospowers.heart_shard.lore").withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(true)))))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ITEM));
	}

	/** Gives one shard to each online player in {@code players} who doesn't already carry one, if the Gatekeeper still lives. */
	static void drop(MinecraftServer server, Iterable<UUID> players) {
		if (ITEM == null || Orchestrator.gone(server)) {
			return;
		}
		for (UUID id : players) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null && !has(player)) {
				player.getInventory().placeItemBackInInventory(new ItemStack(ITEM), Prediction.SERVER_ONLY);
			}
		}
	}

	static boolean has(ServerPlayer player) {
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

	/**
	 * The Gatekeeper's gate that the shard pulls toward from {@code from} in {@code level}, or null if he is dead, not on
	 * the Overworld, or no gate lies within reach.
	 */
	static @Nullable BlockPos target(ServerLevel level, BlockPos from) {
		MinecraftServer server = level.getServer();
		if (Orchestrator.gone(server) || level.dimension() != Level.OVERWORLD) {
			return null;
		}
		int[] pangaea = Orchestrator.gate(server);
		if (pangaea != null) {
			return new BlockPos(pangaea[0], from.getY(), pangaea[1]);
		}
		return KingdomsCompat.call("starlight.boss.GatekeeperGate", "nearest", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, level, from) instanceof BlockPos pos
			? pos : null;
	}

	/** Bearing name (e.g. {@code north}, {@code southwest}) from {@code from} toward {@code to}. */
	static String bearing(BlockPos from, BlockPos to) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		double angle = Math.atan2(dx, -dz);
		int index = Math.floorMod(Math.round((float)(angle / (Math.PI / 4.0))), BEARINGS.length);
		return BEARINGS[index];
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(player instanceof ServerPlayer user)) {
			return InteractionResult.SUCCESS;
		}
		ServerLevel serverLevel = user.level();
		MinecraftServer server = serverLevel.getServer();
		if (Orchestrator.gone(server)) {
			serverLevel.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.5F, 0.5F);
			user.sendOverlayMessage(Component.translatable("message.jaymospowers.heart_shard.quiet"));
			user.getCooldowns().addCooldown(stack, COOLDOWN);
			return InteractionResult.SUCCESS;
		}
		if (serverLevel.dimension() != Level.OVERWORLD) {
			user.sendOverlayMessage(Component.translatable("message.jaymospowers.heart_shard.overworld"));
			user.getCooldowns().addCooldown(stack, COOLDOWN);
			return InteractionResult.SUCCESS;
		}
		BlockPos gate = target(serverLevel, user.blockPosition());
		user.getCooldowns().addCooldown(stack, COOLDOWN);
		if (gate == null) {
			serverLevel.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 0.5F);
			user.sendOverlayMessage(Component.translatable("message.jaymospowers.heart_shard.far"));
			return InteractionResult.SUCCESS;
		}
		double dx = gate.getX() + 0.5 - user.getX(), dz = gate.getZ() + 0.5 - user.getZ();
		double dist = Math.hypot(dx, dz);
		float closeness = (float)Mth.clamp(1.0 - dist / 1200.0, 0.0, 1.0);
		serverLevel.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 0.7F + closeness * 0.6F);
		serverLevel.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.6F, 0.8F + closeness * 0.5F);

		Vec3 start = user.getEyePosition().add(user.getLookAngle().scale(0.6));
		Vec3 dir = dist > 1.0E-3 ? new Vec3(dx / dist, 0.08, dz / dist).normalize() : new Vec3(0.0, 1.0, 0.0);
		for (int i = 1; i <= 10; i++) {
			Vec3 p = start.add(dir.scale(i * 0.45));
			serverLevel.sendParticles(i % 3 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.04, 0.04, 0.04, 0.01);
		}
		if (dist <= HERE) {
			user.sendOverlayMessage(Component.translatable("message.jaymospowers.heart_shard.here"));
		} else {
			Component way = Component.translatable("message.jaymospowers.heart_shard.dir." + bearing(user.blockPosition(), gate));
			user.sendOverlayMessage(Component.translatable(dist <= NEAR ? "message.jaymospowers.heart_shard.near" : "message.jaymospowers.heart_shard.pulls", way));
		}
		return InteractionResult.SUCCESS;
	}
}
