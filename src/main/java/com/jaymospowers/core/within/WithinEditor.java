package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Strings;
import com.jaymospowers.fight.Style;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One fixed-size row travels out to the rack screen and back. Never accept a weapon or a target from the client. */
public record WithinEditor(int style, List<Integer> picks, boolean shadow) implements CustomPacketPayload {
	static boolean enabled() {
		return FightModules.WITHIN_EDITOR && FightModules.STRINGS;
	}

	public static final Type<WithinEditor> TYPE = new Type<>(JaymosPowers.id("within_string"));
	private static final StreamCodec<RegistryFriendlyByteBuf, WithinEditor> CODEC = CustomPacketPayload.codec((packet, buf) -> {
		buf.writeByte(packet.style);
		for (int i = 0; i < Strings.PLACES * 2; i++) {
			buf.writeByte(packet.picks.get(i));
		}
		buf.writeBoolean(packet.shadow);
	}, buf -> {
		int style = buf.readUnsignedByte();
		List<Integer> picks = new ArrayList<>();
		for (int i = 0; i < Strings.PLACES * 2; i++) {
			picks.add((int) buf.readByte());
		}
		return new WithinEditor(style, List.copyOf(picks), buf.readBoolean());
	});

	@Override
	public Type<WithinEditor> type() {
		return TYPE;
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TYPE, (packet, context) -> packet.apply(context.player()));
	}

	private static boolean near(ServerPlayer player) {
		return enabled() && player.isAlive() && !player.isSpectator() && Within.inside(player)
			&& player.distanceToSqr(Vec3.atCenterOf(Within.rack(Within.realmAt(player.blockPosition())))) <= 64
			&& WithinRack.built(player.level(), Within.realmAt(player.blockPosition()));
	}

	static void open(ServerPlayer player, Style style) {
		if (near(player)) {
			List<Integer> picks = new ArrayList<>(Strings.row(player, style, WithinRack.shown(player, style.name())));
			while (picks.size() < Strings.PLACES * 2) {
				picks.add(Strings.NONE);
			}
			ServerPlayNetworking.send(player, new WithinEditor(style.ordinal(), picks, false));
		}
	}

	private void apply(ServerPlayer player) {
		if (!near(player) || this.style < 0 || this.style >= Style.values().length) {
			return;
		}
		Style kind = Style.values()[this.style];
		ItemStack weapon = WithinRack.shown(player, kind.name());
		if (weapon.isEmpty() || !Strings.valid(kind, this.picks)) {
			return;
		}
		Strings.save(player, kind, this.picks);
		if (this.shadow) {
			WithinPractice.spar(player, weapon);
		}
	}
}
