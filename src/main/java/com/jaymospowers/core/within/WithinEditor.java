package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Fists;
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
public record WithinEditor(int style, List<Integer> picks, boolean shadow, List<Integer> offers) implements CustomPacketPayload {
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
		buf.writeByte(packet.offers.size());
		packet.offers.forEach(buf::writeByte);
	}, buf -> {
		int style = buf.readUnsignedByte();
		List<Integer> picks = new ArrayList<>();
		for (int i = 0; i < Strings.PLACES * 2; i++) {
			picks.add((int) buf.readByte());
		}
		boolean shadow = buf.readBoolean();
		List<Integer> offers = new ArrayList<>();
		for (int left = buf.readUnsignedByte(); left > 0; left--) {
			offers.add((int) buf.readByte());
		}
		return new WithinEditor(style, List.copyOf(picks), shadow, List.copyOf(offers));
	});

	/** Only the server supplies the display weapon and the style's automatic blows. */
	public record Page(WithinEditor row, ItemStack weapon, List<Integer> defaults) implements CustomPacketPayload {
		public static final Type<Page> TYPE = new Type<>(JaymosPowers.id("within_string_page"));
		private static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.composite(
			WithinEditor.CODEC, Page::row, ItemStack.OPTIONAL_STREAM_CODEC, Page::weapon,
			net.minecraft.network.codec.ByteBufCodecs.VAR_INT.apply(net.minecraft.network.codec.ByteBufCodecs.list(Strings.PLACES)), Page::defaults, Page::new);

		@Override
		public Type<Page> type() {
			return TYPE;
		}
	}

	/** Client to server: open that style's string instead ({@link Style}'s place). */
	public record Ask(int style) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("within_string_ask"));
		private static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = CustomPacketPayload.codec((packet, buf) -> buf.writeByte(packet.style),
			buf -> new Ask(buf.readUnsignedByte()));

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	@Override
	public Type<WithinEditor> type() {
		return TYPE;
	}

	static void init() {
		WithinExecutions.init();
		PayloadTypeRegistry.clientboundPlay().register(Page.TYPE, Page.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TYPE, (packet, context) -> packet.apply(context.player()));
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (packet, context) -> {
			if (packet.style < Style.values().length && has(context.player(), Style.values()[packet.style])) {
				open(context.player(), Style.values()[packet.style]);
			}
		});
	}

	static boolean near(ServerPlayer player) {
		return enabled() && player.isAlive() && !player.isSpectator() && Within.inside(player)
			&& player.distanceToSqr(Vec3.atCenterOf(Within.rack(Within.realmAt(player.blockPosition())))) <= 64
			&& WithinRack.built(player.level(), Within.realmAt(player.blockPosition()));
	}

	/** Whether {@code player} has a string of {@code style} to set: bare hands always, a weapon's with one about them. */
	static boolean has(ServerPlayer player, Style style) {
		return style == Style.FIST ? FightModules.FISTS : !WithinRack.shown(player, style.name()).isEmpty();
	}

	/** Whether {@code picks} are all {@code player}'s to set for {@code style}: a weapon's are anyone's, bare hands' are what they've learnt. */
	public static boolean allowed(ServerPlayer player, Style style, List<Integer> picks) {
		return Strings.valid(style, picks)
			&& (style != Style.FIST || com.jaymospowers.fight.FistArt.offers(player).containsAll(picks.subList(0, Strings.PLACES).stream().filter(pick -> pick >= 0).toList()));
	}

	static void open(ServerPlayer player, Style style) {
		if (near(player)) {
			ItemStack weapon = style == Style.FIST ? ItemStack.EMPTY : WithinRack.shown(player, style.name());
			List<Integer> picks = new ArrayList<>(Strings.row(player, style, weapon));
			while (picks.size() < Strings.PLACES * 2) {
				picks.add(Strings.NONE);
			}
			WithinEditor row = new WithinEditor(style.ordinal(), picks, false, style == Style.FIST ? com.jaymospowers.fight.FistArt.offers(player) : List.of());
			List<Integer> defaults = new ArrayList<>();
			for (int slot = 0; slot < Strings.PLACES; slot++) {
				defaults.add(style == Style.FIST ? Fists.preview(player, slot).index() : Strings.usual(style, slot));
			}
			ServerPlayNetworking.send(player, new Page(row, weapon, defaults));
		}
	}

	private void apply(ServerPlayer player) {
		if (!near(player) || this.style < 0 || this.style >= Style.values().length) {
			return;
		}
		Style kind = Style.values()[this.style];
		ItemStack weapon = WithinRack.shown(player, kind.name());
		if (!has(player, kind) || !allowed(player, kind, this.picks)) {
			return;
		}
		Strings.save(player, kind, this.picks);
		if (this.shadow) {
			WithinPractice.spar(player, weapon);
		}
	}
}
