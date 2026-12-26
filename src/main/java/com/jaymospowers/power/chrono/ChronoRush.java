package com.jaymospowers.power.chrono;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The runner's own view of a speed move. Only the server picks the foe and resolves the blow. */
public record ChronoRush(int target, Action action, ItemStack weapon) implements CustomPacketPayload {
	public enum Action { DISARM, RIGHT, LEFT, WEAPON, UPPERCUT, DASH, BARRAGE, LUNGE, KICK }

	public static final Type<ChronoRush> TYPE = new Type<>(JaymosPowers.id("chrono_rush"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ChronoRush> CODEC = CustomPacketPayload.codec(
		(p, buf) -> {
			buf.writeVarInt(p.target).writeEnum(p.action);
			if (p.action == Action.DISARM) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.weapon);
		}, buf -> {
			int id = buf.readVarInt();
			Action action = buf.readEnum(Action.class);
			return new ChronoRush(id, action, action == Action.DISARM ? ItemStack.OPTIONAL_STREAM_CODEC.decode(buf) : ItemStack.EMPTY);
		});

	@Override
	public Type<ChronoRush> type() {
		return TYPE;
	}

	static void show(ServerPlayer player, LivingEntity foe, Action action) {
		show(player, foe, action, ItemStack.EMPTY);
	}

	static void show(ServerPlayer player, LivingEntity foe, Action action, ItemStack weapon) {
		if (!ChronoSpeed.velocity(player) && ServerPlayNetworking.canSend(player, TYPE)) {
			ServerPlayNetworking.send(player, new ChronoRush(foe.getId(), action, weapon.copy()));
		}
	}
}
