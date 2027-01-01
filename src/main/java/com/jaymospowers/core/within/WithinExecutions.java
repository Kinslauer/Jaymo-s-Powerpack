package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Style;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The rack's Executions page: for the kind of weapon whose string is open, every way that character could finish someone
 * with it ({@link ExecutionPicks}), what they've picked, and what each still needs. The server works all of it out from
 * the weapon it finds on them; the client only says which row it wants.
 */
public final class WithinExecutions {
	/**
	 * One execution on offer: the way the foe is ({@link ExecutionPicks#WHATS}, by place), the {@link Finishers.Kind}'s
	 * number, the Kingdoms perk it still needs ("" for none), whether it's what plays with nothing picked, and picked.
	 */
	public record Row(int what, int kind, String lock, boolean usual, boolean picked) {
		static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Row::what, ByteBufCodecs.VAR_INT, Row::kind,
			ByteBufCodecs.STRING_UTF8, Row::lock, ByteBufCodecs.BOOL, Row::usual, ByteBufCodecs.BOOL, Row::picked, Row::new);
	}

	/** Server to client: the page for a style, the weapon it's for, the ways set to random (a bit each), and the rows. */
	public record Page(int style, ItemStack weapon, int random, List<Row> rows) implements CustomPacketPayload {
		public static final Type<Page> TYPE = new Type<>(JaymosPowers.id("within_executions"));
		static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Page::style,
			ItemStack.OPTIONAL_STREAM_CODEC, Page::weapon, ByteBufCodecs.VAR_INT, Page::random, Row.CODEC.apply(ByteBufCodecs.list(128)), Page::rows,
			Page::new);

		@Override
		public Type<Page> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: open the page for a style ({@code what} below 0), or set a way: {@link ExecutionPicks#USUAL},
	 * {@link ExecutionPicks#ANY}, or {@link ExecutionPicks#THESE} with the kinds.
	 */
	public record Ask(int style, int what, int ask, List<Integer> kinds) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("within_executions_ask"));
		static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Ask::style, ByteBufCodecs.VAR_INT,
			Ask::what, ByteBufCodecs.VAR_INT, Ask::ask, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(32)), Ask::kinds, Ask::new);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	private WithinExecutions() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Page.TYPE, Page.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (packet, context) -> asked(context.player(), packet));
	}

	private static void asked(ServerPlayer player, Ask packet) {
		if (!FightModules.EXECUTIONS || packet.style < 0 || packet.style >= Style.values().length || !WithinEditor.near(player)) {
			return;
		}
		Style style = Style.values()[packet.style];
		if (!WithinEditor.has(player, style)) {
			return;
		}
		ItemStack weapon = weapon(player, style);
		if (packet.what >= 0) {
			set(player, weapon, packet);
		}
		ServerPlayNetworking.send(player, page(player, style, weapon));
	}

	/** Server: one way's pick, as asked. Kinds that aren't open to them are left out ({@link ExecutionPicks#set}). */
	public static void set(ServerPlayer player, ItemStack weapon, Ask packet) {
		if (packet.what >= ExecutionPicks.WHATS.size()) {
			return;
		}
		List<Finishers.Kind> kinds = new ArrayList<>();
		for (int kind : packet.kinds) {
			if (kind >= 0 && kind < Finishers.Kind.values().length) {
				kinds.add(Finishers.Kind.values()[kind]);
			}
		}
		ExecutionPicks.set(player, ExecutionPicks.WHATS.get(packet.what), weapon, packet.ask, kinds);
	}

	/** Server: the whole page for {@code weapon}. */
	public static Page page(ServerPlayer player, Style style, ItemStack weapon) {
		List<Row> rows = new ArrayList<>();
		int random = 0;
		for (int i = 0; i < ExecutionPicks.WHATS.size(); i++) {
			String what = ExecutionPicks.WHATS.get(i);
			List<Finishers.Kind> usual = ExecutionPicks.usual(player, what, weapon), picked = what.equals(ExecutionPicks.WEB)
				? ExecutionPicks.web(player) : ExecutionPicks.picked(player, what, weapon);
			random |= ExecutionPicks.random(player, what, weapon) ? 1 << i : 0;
			for (ExecutionPicks.Option option : ExecutionPicks.options(player, what, weapon)) {
				rows.add(new Row(i, option.kind().ordinal(), option.lock(), usual.contains(option.kind()),
					picked.contains(option.kind()) && (option.open() || !what.equals(ExecutionPicks.WEB))));
			}
		}
		return new Page(style.ordinal(), weapon.copy(), random, rows);
	}

	private static ItemStack weapon(ServerPlayer player, Style style) {
		return style == Style.FIST ? ItemStack.EMPTY : WithinRack.shown(player, style.name());
	}
}
