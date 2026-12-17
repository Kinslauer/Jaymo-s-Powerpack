package com.jaymoskingdoms.gritshell;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The gritshell's Shell, worn on the back (the mod's, kept as it was): it turns a blow or shot from behind
 * ({@link #REAR_ARC}) once in a while, at the cost of some of its wear. Double-tap sneak standing still (client:
 * ShellHidingClient) and you pull in under it: nothing that strikes or shoots you gets through (shots glance off), but
 * you can't move, fight, dig or build, only eat, drink and play an instrument, and you heal three times slower
 * ({@code FoodDataShellMixin}). Taking it off or leaving the ground brings you out.
 */
public final class ShellHiding {
	/** How wide behind the worn shell turns a blow (degrees each side of straight back), and how often. */
	static final double REAR_ARC = 60.0;
	static final int REAR_COOLDOWN = 30;
	public static final int HEAL_SLOWER = 3;
	public static final EntityDimensions HIDING = EntityDimensions.scalable(1.85F, 1.2F).withEyeHeight(0.5F);
	static final Identifier ADVANCEMENT = Gritshells.id("gritshell/wear_shell");

	/** Whether a player is hiding in their shell (the game time they went in). Synced to all. */
	public static final AttachmentType<Long> HIDING_SINCE = AttachmentRegistry.create(Gritshells.id("hiding_in_shell"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** Client to server: in or out of the shell. */
	public record Toggle(boolean in) implements CustomPacketPayload {
		public static final Type<Toggle> TYPE = new Type<>(Gritshells.id("shell_toggle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Toggle::in, Toggle::new);

		@Override
		public Type<Toggle> type() {
			return TYPE;
		}
	}

	private ShellHiding() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Toggle.TYPE, (payload, context) -> toggle(context.player(), payload.in()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(ShellHiding::allowDamage);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!hiding(player)) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			boolean allowed = stack.has(DataComponents.CONSUMABLE) || stack.has(DataComponents.INSTRUMENT);
			return allowed ? InteractionResult.PASS : InteractionResult.FAIL;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> hiding(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> hiding(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> hiding(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) -> hiding(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !hiding(player));
		ServerTickEvents.END_SERVER_TICK.register(ShellHiding::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> handler.player.removeAttached(HIDING_SINCE));
	}

	public static boolean wearing(Player player) {
		return player.getItemBySlot(EquipmentSlot.CHEST).is(Gritshells.SHELL);
	}

	/** Whether {@code player} is hiding in their shell (both sides). */
	public static boolean hiding(Player player) {
		return player.hasAttached(HIDING_SINCE);
	}

	static void toggle(ServerPlayer player, boolean in) {
		if (in == hiding(player)) {
			return;
		}
		if (in) {
			if (!wearing(player) || !player.onGround() || player.isPassenger() || player.isSleeping()) {
				return;
			}
			player.setAttached(HIDING_SINCE, player.level().getGameTime());
			player.stopUsingItem();
		} else {
			out(player);
		}
		player.refreshDimensions();
	}

	private static void out(ServerPlayer player) {
		player.removeAttached(HIDING_SINCE);
		player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_TURTLE.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
		player.refreshDimensions();
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (wearing(player) && player.tickCount % 20 == 0) {
				award(player);
			}
			Long since = player.getAttached(HIDING_SINCE);
			if (since == null) {
				continue;
			}
			if (!wearing(player) || !player.onGround() && !player.isInWater() && player.fallDistance > 1.0) {
				out(player);
				continue;
			}
			if (player.level().getGameTime() - since == 20) {
				player.level().playSound(null, player.blockPosition(), SoundEvents.BARREL_CLOSE, SoundSource.PLAYERS, 1.0F, 0.4F);
			}
			// pulled in: no walking off
			player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
		}
	}

	/** The renamed advancement: the first time the shell's on their back. */
	private static void award(ServerPlayer player) {
		AdvancementHolder holder = player.level().getServer().getAdvancements().get(ADVANCEMENT);
		if (holder != null && !player.getAdvancements().getOrStartProgress(holder).isDone()) {
			player.getAdvancements().award(holder, "wear");
		}
	}

	private static boolean blow(DamageSource source) {
		return source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.ARROW)
			|| source.is(DamageTypes.TRIDENT) || source.is(DamageTypes.MOB_PROJECTILE) || source.is(Gritshells.MUD_DAMAGE);
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || !wearing(player) || !blow(source) || !(source.getEntity() instanceof LivingEntity attacker)) {
			return true;
		}
		ServerLevel level = player.level();
		ItemStack shell = player.getItemBySlot(EquipmentSlot.CHEST);
		if (!hiding(player)) {
			if (player.getCooldowns().isOnCooldown(shell)) {
				return true;
			}
			float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
			Vec3 facing = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
			Vec3 to = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() < 1.0E-4 || facing.dot(to.normalize()) >= -Math.cos(Math.toRadians(REAR_ARC))) {
				return true;
			}
			level.playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.8F + player.getRandom().nextFloat() * 0.3F);
			shell.hurtAndBreak(Mth.clamp(Mth.ceil(amount / 2.0F), 1, 20), player, EquipmentSlot.CHEST);
			player.getCooldowns().addCooldown(shell, REAR_COOLDOWN);
			return false;
		}
		if (source.getDirectEntity() instanceof Projectile shot) {
			Vec3 center = player.getBoundingBox().getCenter();
			Vec3 away = shot.position().subtract(center).normalize();
			Vec3 bounce = new Vec3(away.x * 0.35, Math.abs(away.y) * 0.2 + 0.25, away.z * 0.35);
			if (shot instanceof AbstractArrow arrow) {
				arrow.setPos(center.add(away.scale(1.3)));
			}
			shot.setDeltaMovement(bounce);
			shot.needsSync = true;
		}
		ShellCrack before = ShellCrack.of(shell);
		level.playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.4F + player.getRandom().nextFloat() * 0.3F);
		shell.hurtAndBreak((int) (amount / 3.0F), player, EquipmentSlot.CHEST);
		if (ShellCrack.of(shell).ordinal() > before.ordinal()) {
			com.jaymoskingdoms.PowersCompat.shake(player, 0.3F);
			level.playSound(null, player.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.PLAYERS, 1.0F, 0.5F + player.getRandom().nextFloat() * 0.35F);
		}
		return false;
	}
}
