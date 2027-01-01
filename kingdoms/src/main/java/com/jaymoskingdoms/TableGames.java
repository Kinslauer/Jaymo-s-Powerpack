package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Orders;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;

/** A familiar villager's invitation. Only a completed game earns a heart, once per player per day. */
public final class TableGames implements TalkThreads.Script {
	private static final String KIND = "table_games", KEY = "talk_thread.jaymoskingdoms.games.";
	private static final AttachmentType<Long> PLAYED = AttachmentRegistry.create(JaymosKingdoms.id("villager_games_day"),
		b -> b.persistent(Codec.LONG).copyOnDeath());
	private static final Map<UUID, Match> MATCHES = new HashMap<>();
	private static int serial;

	public record Board(int turn, String squares, List<Integer> moves, int last, boolean check, String result) implements CustomPacketPayload {
		public static final Type<Board> TYPE = new Type<>(JaymosKingdoms.id("chess_board"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Board> CODEC = CustomPacketPayload.codec((b, buf) -> {
			buf.writeInt(b.turn);
			buf.writeUtf(b.squares);
			buf.writeInt(b.moves.size());
			for (int m : b.moves) buf.writeInt(m);
			buf.writeInt(b.last);
			buf.writeBoolean(b.check);
			buf.writeUtf(b.result);
		}, buf -> new Board(buf.readInt(), buf.readUtf(64),
			java.util.stream.IntStream.range(0, buf.readInt()).map(i -> buf.readInt()).boxed().toList(),
			buf.readInt(), buf.readBoolean(), buf.readUtf(32)));
		@Override public Type<Board> type() { return TYPE; }
	}

	public record Move(int turn, int move) implements CustomPacketPayload {
		public static final Type<Move> TYPE = new Type<>(JaymosKingdoms.id("chess_move"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = CustomPacketPayload.codec((m, buf) -> {
			buf.writeInt(m.turn);
			buf.writeInt(m.move);
		}, buf -> new Move(buf.readInt(), buf.readInt()));
		@Override public Type<Move> type() { return TYPE; }
	}

	static void register() {
		TalkThreads.script(KIND, new TableGames());
		PayloadTypeRegistry.clientboundPlay().register(Board.TYPE, Board.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Move.TYPE, Move.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Move.TYPE, (move, context) -> {
			ServerPlayer player = context.player();
			Match match = MATCHES.get(player.getUUID());
			if (match != null && match.turn == move.turn) {
				if (move.move < 0 || !match.near(player)) {
					if (move.move >= 0) match.send(player, "left");
					MATCHES.remove(player.getUUID());
				} else if (match.legal.contains(move.move)) {
					match.play(player, move.move);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MATCHES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MATCHES.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (MATCHES.isEmpty()) return;
			if (server.getTickCount() % 20 != 0) {
				MATCHES.forEach((id, match) -> {
					ServerPlayer player = server.getPlayerList().getPlayer(id);
					if (player != null && match.who.level() == player.level() && player.distanceTo(match.who) < 8) Conversations.still(match.who, player);
				});
				return;
			}
			MATCHES.entrySet().removeIf(e -> {
				ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
				if (sp == null) return true;
				if (e.getValue().near(sp)) return false;
				e.getValue().send(sp, "left");
				return true;
			});
		});
	}

	static boolean invite(ServerPlayer player, Villager who, Consumer<Component> first) {
		if (MATCHES.containsKey(player.getUUID()) || busy(who)) return false;
		boolean asked = player.getMainHandItem().getItem() == Items.PAPER;
		if (!asked && (who.getRandom().nextInt(8) != 0 || played(player))) return false;
		TalkThreads.Thread t = TalkThreads.start(KIND, who, player, SmallTalk.WEIGHT);
		if (t == null) return false;
		TalkThreads.put(t, player, first);
		return true;
	}

	static boolean busy(LivingEntity who) {
		return !MATCHES.isEmpty() && MATCHES.values().stream().anyMatch(m -> m.who == who);
	}

	private static boolean played(ServerPlayer sp) {
		return sp.getAttachedOrElse(PLAYED, -1L) == Deeds.today(sp.level().getServer());
	}

	private static void finish(ServerPlayer sp, LivingEntity who) {
		Patron mine = Patrons.of(sp);
		if (mine != null) Orders.witness(sp, mine);
		if (played(sp)) return;
		sp.setAttached(PLAYED, Deeds.today(sp.level().getServer()));
		McaCompat.hearts(who, sp, 1);
		Bearings.move(who, sp, 1, 0, 1);
		if (mine != null && Orders.local(sp) == mine) Patrons.deed(sp, mine, Patrons.DEED_MID, "sanctuary");
	}

	@Override public boolean coldWhenWalked(TalkThreads.Thread t) { return false; }
	@Override public void walked(TalkThreads.Thread t, ServerPlayer player) { t.end(null); }

	@Override
	public TalkThreads.Step step(TalkThreads.Thread t, ServerPlayer sp) {
		var leave = TalkThreads.Answer.of(KEY + "leave", x -> x.end(null));
		if (t.step.equals("start")) {
			Patron news = Orders.news(sp.level().getServer());
			Component line = news == null ? Component.translatable(KEY + "invite") : Component.translatable(KEY + "omen", news.named());
			return TalkThreads.Step.of(line,
				TalkThreads.Answer.of(KEY + "dice", x -> roll(x, sp, 0)),
				TalkThreads.Answer.of(KEY + "chess", x -> {
					x.end(null);
					if (!(x.who instanceof Villager villager) || busy(villager) || MATCHES.containsKey(sp.getUUID()) || !ServerPlayNetworking.canSend(sp, Board.TYPE)) {
						sp.sendSystemMessage(Component.translatable(KEY + "busy"));
						return;
					}
					Match match = new Match(villager);
					MATCHES.put(sp.getUUID(), match);
					match.send(sp, "");
				}), leave);
		}
		int score = t.get("score");
		return TalkThreads.Step.of(Component.translatable(KEY + "score", t.<Integer>get("die"), score),
			TalkThreads.Answer.of(KEY + "roll", x -> roll(x, sp, score)),
			TalkThreads.Answer.of(KEY + "hold", x -> settle(x, sp, score)), leave);
	}

	private static void roll(TalkThreads.Thread t, ServerPlayer sp, int score) {
		int die = 1 + sp.getRandom().nextInt(6);
		if (score + die >= 21) {
			settle(t, sp, score + die);
			return;
		}
		t.data.put("score", score + die);
		t.data.put("die", die);
		t.go("roll" + (score + die));
	}

	private static void settle(TalkThreads.Thread t, ServerPlayer sp, int score) {
		int other = 0;
		while (other < 17) other += 1 + sp.getRandom().nextInt(6);
		String result = score > 21 ? "loss" : other > 21 || score > other ? "win" : score == other ? "draw" : "loss";
		t.end(Component.translatable(KEY + result, score, other));
		finish(sp, t.who);
	}

	private static final class Match {
		final Villager who;
		final Map<String, Integer> history = new HashMap<>();
		VillageChess game = new VillageChess();
		List<Integer> legal = game.moves();
		int turn, last = -1;
		long expires;

		Match(Villager who) {
			this.who = who;
			history.put(game.position(), 1);
		}

		boolean near(ServerPlayer sp) {
			return who.isAlive() && sp.isAlive() && !sp.isSpectator() && who.level() == sp.level()
				&& sp.distanceTo(who) < 8 && sp.level().getGameTime() < expires && !Conversations.danger(who, sp);
		}

		void send(ServerPlayer sp, String result) {
			expires = sp.level().getGameTime() + 2400;
			turn = ++serial;
			ServerPlayNetworking.send(sp, new Board(turn, game.board(), result.isEmpty() ? legal : List.of(), last, game.checked(), result));
		}

		void play(ServerPlayer sp, int move) {
			for (int ply = 0; ply < 2; ply++) {
				last = move;
				game = game.play(move);
				legal = game.moves();
				if (legal.isEmpty() || game.draw() || history.merge(game.position(), 1, Integer::sum) >= 3) {
					send(sp, legal.isEmpty() && game.checked() ? (ply == 0 ? "win" : "loss") : "draw");
					MATCHES.remove(sp.getUUID());
					finish(sp, who);
					return;
				}
				if (ply == 0) move = game.reply(legal, java.util.concurrent.ThreadLocalRandom.current());
			}
			send(sp, "");
		}
	}
}
