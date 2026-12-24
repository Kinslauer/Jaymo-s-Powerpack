package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A tame log snake round its owner's neck (Primal's): it climbs up when they stand against it a moment, and comes down when they
 * crouch, swim, sleep or die. While it's there it bites whomever they strike.
 */
public final class NeckSnake {
	/** What of it is drawn. {@code dye} is the colour of its marks, or -1. */
	public record Look(SnakeColour colour, int dye, boolean young, boolean shedding) {
		static final Codec<Look> CODEC = RecordCodecBuilder.create(i -> i.group(SnakeColour.CODEC.fieldOf("colour").forGetter(Look::colour),
			Codec.INT.fieldOf("dye").forGetter(Look::dye), Codec.BOOL.fieldOf("young").forGetter(Look::young),
			Codec.BOOL.fieldOf("shedding").forGetter(Look::shedding)).apply(i, Look::new));
	}

	private static final AttachmentType<Look> LOOK = AttachmentRegistry.create(JaymosKingdoms.id("neck_snake_look"),
		builder -> builder.persistent(Look.CODEC).syncWith(ByteBufCodecs.fromCodec(Look.CODEC), AttachmentSyncPredicate.all()));
	/** The snake itself, as it's saved. */
	private static final AttachmentType<CompoundTag> SNAKE = AttachmentRegistry.create(JaymosKingdoms.id("neck_snake"), builder -> builder.persistent(CompoundTag.CODEC));

	private NeckSnake() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(SNAKE) && (player.isCrouching() || player.isInWater() || player.isSleeping() || player.isInPowderSnow || player.isSpectator())) {
					down(player);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				down(player);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity.isAlive() && source.getEntity() instanceof ServerPlayer by && source.getDirectEntity() == by && entity != by) {
				CompoundTag snake = by.getAttached(SNAKE);
				if (snake != null) {
					bite(snake, entity, by);
				}
			}
		});
	}

	private static void bite(CompoundTag snake, LivingEntity whom, ServerPlayer by) {
		snake.read("venom", SnakeVenom.CODEC).ifPresent(venom -> whom.addEffect(venom.bite(), by));
	}

	/** The one round {@code player}'s neck, or null. Either side. */
	public static @Nullable Look on(Player player) {
		return player.getAttached(LOOK);
	}

	/** Whether {@code player} would have one climb up just now. */
	static boolean fits(ServerPlayer player) {
		return !player.hasAttached(SNAKE) && player.isAlive() && !player.isCrouching() && !player.isInWater() && !player.isSleeping() && !player.isSpectator()
			&& !player.isInPowderSnow && !player.isPassenger() && player.getBbHeight() > LogSnake.TALL * 2.0F;
	}

	static void up(ServerPlayer player, LogSnake snake) {
		player.setAttached(SNAKE, LogSnake.stow(snake));
		player.setAttached(LOOK, snake.look());
		snake.discard();
	}

	/** It comes down off {@code player}, at their feet. */
	static void down(ServerPlayer player) {
		CompoundTag tag = player.removeAttached(SNAKE);
		player.removeAttached(LOOK);
		if (tag == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		LogSnake snake = LogSnake.unstow(level, tag);
		if (snake != null) {
			snake.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			snake.leftNeck();
			level.addFreshEntity(snake);
		}
	}
}
