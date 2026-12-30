package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reef King's place, taken by whoever finished him ({@link KingSeized}; Andy's pick and his note, 2026-12-29: "whoever becomes the new
 * reef king gets the black and red symbiote wings along with the living blade"). There's only ever one:
 * <ul>
 * <li><b>the Living Blade</b>, and with it in hand: raised, it calls the great drake, which takes you on its back and goes where you look,
 * with two of its kind beside it that go for whoever you've struck; raised while sneaking, everybody near who was taken goes free;</li>
 * <li><b>the wings</b> ({@link WebSymbioteWings}), symbiote or none: Jump again as you fall;</li>
 * <li>nothing of the black will touch them.</li>
 * </ul>
 * It isn't lost by dying. But put down by the other player's own hand, they lose all of it to them.
 */
public final class ReefCrown {
	// ---- tuning ----
	/** How far your word carries to the taken (blocks), and how long between two raisings of the blade (ticks). */
	private static final double WORD = 56.0;
	private static final int BETWEEN = 40;
	/** The great drake comes in from this far off and high (blocks). Its two companions stay this long (ticks). */
	private static final double FROM = 34.0, HIGH = 22.0;
	private static final int STAY = 3600, COMPANIONS = 2;
	/** What's after you of the black within this forgets it (blocks). */
	private static final double FORGETS = 40.0;
	private static final int BLACK = 0x16121C, RED = 0xD91622;

	/** On a player: they have his place. And their wings are out (with no symbiote to spread them). */
	public static final AttachmentType<Boolean> CROWN = AttachmentRegistry.create(JaymosPowers.id("reef_crown"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	private static final AttachmentType<Boolean> SPREAD = AttachmentRegistry.create(JaymosPowers.id("reef_crown_wings"),
		b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** On a drake that has come with somebody: who. */
	static final AttachmentType<UUID> WITH = AttachmentRegistry.create(JaymosPowers.id("reef_drake_with"), b -> b.persistent(net.minecraft.core.UUIDUtil.CODEC));

	/** Player to server: spread the wings, or fold them. */
	public record Wings(boolean out) implements CustomPacketPayload {
		public static final Type<Wings> TYPE = new Type<>(JaymosPowers.id("reef_crown_wings"));
		public static final StreamCodec<ByteBuf, Wings> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Wings::out, Wings::new);

		@Override
		public Type<Wings> type() {
			return TYPE;
		}
	}

	/** Each one's great drake. */
	private static final Map<UUID, GreatDrake> MOUNTS = new HashMap<>();

	private ReefCrown() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Wings.TYPE, Wings.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Wings.TYPE, (payload, context) -> wings(context.player(), payload.out()));
		Downed.WENT_DOWN_LISTENERS.add((player, source) -> {
			if (source.getEntity() instanceof ServerPlayer by) {
				passes(player, by);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof ServerPlayer by) {
				passes(player, by);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof Player player) || !has(player) || source.getEntity() == null || !ours(source.getEntity()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (has(player) && player.isAlive()) {
					for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FORGETS), mob -> mob.getTarget() == player && ours(mob))) {
						mob.setTarget(null);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MOUNTS.clear());
	}

	public static boolean has(Player player) {
		return player.getAttachedOrElse(CROWN, false);
	}

	/** Whether {@code entity} is of the black, and so theirs. */
	static boolean ours(Entity entity) {
		return ReefWorld.lives(entity) || entity instanceof Mob mob && WebInhabit.isHost(mob) && WebSymbioteStrains.of(mob) == WebSymbioteStrain.BLACK;
	}

	/** {@code player} has his place now. */
	public static void give(ServerPlayer player) {
		// (only ever one)
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			if (other != player && has(other)) {
				lose(other);
			}
		}
		player.setAttached(CROWN, true);
		if (!player.getInventory().contains(stack -> stack.is(ReefWorld.LIVING_BLADE))) {
			hand(player, new ItemStack(ReefWorld.LIVING_BLADE));
		}
		ServerLevel level = player.level();
		Vec3 at = player.position();
		MagicFx.ring(level, at.add(0.0, 1.0, 0.0), 7.0F, RED);
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 5.0F, BLACK);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 2.0F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_crown.yours").withStyle(ChatFormatting.DARK_RED));
	}

	private static void hand(ServerPlayer player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	static void lose(ServerPlayer player) {
		player.removeAttached(CROWN);
		if (player.hasAttached(SPREAD)) {
			WebSymbioteWings.fold(player, true);
		}
		GreatDrake mount = MOUNTS.remove(player.getUUID());
		if (mount != null) {
			mount.answers(null);
		}
	}

	/** Beaten by {@code by}'s own hand: his place, the wings and the blade go with it. */
	static void passes(ServerPlayer player, ServerPlayer by) {
		if (by == player || !has(player) || !by.isAlive()) {
			return;
		}
		ItemStack blade = ItemStack.EMPTY;
		for (int i = 0; i < player.getInventory().getContainerSize() && blade.isEmpty(); i++) {
			if (player.getInventory().getItem(i).is(ReefWorld.LIVING_BLADE)) {
				blade = player.getInventory().removeItemNoUpdate(i);
			}
		}
		lose(player);
		if (!blade.isEmpty()) {
			hand(by, blade);
		}
		give(by);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_crown.lost").withStyle(ChatFormatting.DARK_GRAY));
	}

	// ---- the wings ---------------------------------------------------------------------------------------------------

	/** Their wings are out, with no symbiote's leave needed. */
	static boolean spread(Player player) {
		return has(player) && player.getAttachedOrElse(SPREAD, false);
	}

	static void folded(ServerPlayer player) {
		player.removeAttached(SPREAD);
	}

	private static void wings(ServerPlayer player, boolean out) {
		if (!has(player) || !player.isAlive() || player.isSpectator() || player.isPassenger() || Downed.isDowned(player)) {
			return;
		}
		if (!out) {
			WebSymbioteWings.fold(player, true);
		} else if (!WebSymbioteWings.out(player)) {
			player.setAttached(SPREAD, true);
			WebSymbioteWings.opened(player);
		}
	}

	// ---- the blade, raised ------------------------------------------------------------------------------------------

	/** The Living Blade raised by whoever has his place. */
	static void raise(ServerPlayer player, ItemStack blade) {
		player.getCooldowns().addCooldown(blade, BETWEEN);
		if (player.isShiftKeyDown()) {
			word(player);
		} else if (!(player.getVehicle() instanceof GreatDrake)) {
			call(player);
		}
	}

	/** Everybody near who was taken goes free. */
	static int word(ServerPlayer player) {
		ServerLevel level = player.level();
		List<Mob> taken = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(WORD), Taken::is);
		MagicFx.ring(level, player.position().add(0.0, 0.3, 0.0), 14.0F, 0xFFF0C8);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.6F, 1.4F);
		for (Mob mob : new ArrayList<>(taken)) {
			Taken.free(level, mob, player);
		}
		return taken.size();
	}

	/** The great drake comes for them, and two of its kind with it. */
	static @Nullable GreatDrake call(ServerPlayer player) {
		ServerLevel level = player.level();
		if (level.dimension() == SpaceFlight.DEEP_SPACE || level.dimensionType().hasCeiling() || !level.canSeeSky(player.blockPosition().above())) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_crown.no_room").withStyle(ChatFormatting.GRAY));
			return null;
		}
		GreatDrake mount = MOUNTS.get(player.getUUID());
		Vec3 behind = player.getLookAngle().multiply(-1.0, 0.0, -1.0);
		behind = behind.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : behind.normalize();
		Vec3 from = player.position().add(behind.scale(FROM)).add(0.0, HIGH, 0.0);
		if (mount == null || !mount.isAlive() || mount.isRemoved() || mount.level() != level) {
			mount = ReefWorld.spawnGreat(level, from);
			if (mount == null) {
				return null;
			}
			MOUNTS.put(player.getUUID(), mount);
			MagicFx.blast(level, from, 9.0F, BLACK);
			for (int i = 0; i < COMPANIONS; i++) {
				ReefDrake drake = ReefWorld.DRAKE.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
				if (drake != null) {
					drake.snapTo(from.x + (i * 2 - 1) * 9.0, from.y + 2.0, from.z, player.getYRot(), 0.0F);
					drake.setAttached(ShellNights.GOES, level.getGameTime() + STAY);
					drake.setAttached(WITH, player.getUUID());
					level.addFreshEntity(drake);
				}
			}
		}
		mount.answers(player.getUUID());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 3.0F, 0.7F);
		return mount;
	}
}
