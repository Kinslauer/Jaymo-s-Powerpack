package com.jaymospowers.net;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The core's packets. Powers add their own in their own package (and register them from their init()). */
public final class PowerPayloads {
	private PowerPayloads() {
	}

	/** Client → server: an ability key ({@link com.jaymospowers.api.PowerKey} ordinal) went down or up. */
	public record KeyInput(int key, boolean down) implements CustomPacketPayload {
		public static final Type<KeyInput> TYPE = new Type<>(JaymosPowers.id("key_input"));
		public static final StreamCodec<RegistryFriendlyByteBuf, KeyInput> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.key);
				buf.writeBoolean(p.down);
			},
			buf -> new KeyInput(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<KeyInput> type() {
			return TYPE;
		}
	}

	/** Server → client: show the affinity choice (first time in survival without a power). */
	public record OpenAffinity() implements CustomPacketPayload {
		public static final Type<OpenAffinity> TYPE = new Type<>(JaymosPowers.id("open_affinity"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenAffinity> CODEC = StreamCodec.unit(new OpenAffinity());

		@Override
		public Type<OpenAffinity> type() {
			return TYPE;
		}
	}

	/** Client → server: the affinity picked (a power id, or {@code jaymospowers:fate}). */
	public record ChooseAffinity(String affinity) implements CustomPacketPayload {
		public static final Type<ChooseAffinity> TYPE = new Type<>(JaymosPowers.id("choose_affinity"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ChooseAffinity> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeUtf(p.affinity),
			buf -> new ChooseAffinity(buf.readUtf(256)));

		@Override
		public Type<ChooseAffinity> type() {
			return TYPE;
		}
	}

	/** Client → server: the Power Mode key (Z) went down or up. */
	public record ModeKey(boolean down) implements CustomPacketPayload {
		public static final Type<ModeKey> TYPE = new Type<>(JaymosPowers.id("mode_key"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ModeKey> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down),
			buf -> new ModeKey(buf.readBoolean()));

		@Override
		public Type<ModeKey> type() {
			return TYPE;
		}
	}

	/** Client → server: the ascended ability's key went down or up. */
	public record UltimateKey(boolean down) implements CustomPacketPayload {
		public static final Type<UltimateKey> TYPE = new Type<>(JaymosPowers.id("ultimate_key"));
		public static final StreamCodec<RegistryFriendlyByteBuf, UltimateKey> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down),
			buf -> new UltimateKey(buf.readBoolean()));

		@Override
		public Type<UltimateKey> type() {
			return TYPE;
		}
	}

	/** Client → server: pick a power on the powers screen (creative only); an empty id clears it. */
	public record ChoosePower(String power) implements CustomPacketPayload {
		public static final Type<ChoosePower> TYPE = new Type<>(JaymosPowers.id("choose_power"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ChoosePower> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeUtf(p.power),
			buf -> new ChoosePower(buf.readUtf(256)));

		@Override
		public Type<ChoosePower> type() {
			return TYPE;
		}
	}

	/** Client → server: learn the ability on this key ({@link com.jaymospowers.api.PowerKey#id}) next (the leveling page). */
	public record LearnAbility(String key) implements CustomPacketPayload {
		public static final Type<LearnAbility> TYPE = new Type<>(JaymosPowers.id("learn_ability"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LearnAbility> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeUtf(p.key),
			buf -> new LearnAbility(buf.readUtf(64)));

		@Override
		public Type<LearnAbility> type() {
			return TYPE;
		}
	}

	/** Server → client: {@code /unlockall} owes a pick of any power; open the powers screen on it. */
	public record OpenPowerPick() implements CustomPacketPayload {
		public static final Type<OpenPowerPick> TYPE = new Type<>(JaymosPowers.id("open_power_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenPowerPick> CODEC = StreamCodec.unit(new OpenPowerPick());

		@Override
		public Type<OpenPowerPick> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(KeyInput.TYPE, KeyInput.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ChoosePower.TYPE, ChoosePower.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LearnAbility.TYPE, LearnAbility.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UltimateKey.TYPE, UltimateKey.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ModeKey.TYPE, ModeKey.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ChooseAffinity.TYPE, ChooseAffinity.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenAffinity.TYPE, OpenAffinity.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenPowerPick.TYPE, OpenPowerPick.CODEC);
	}
}
