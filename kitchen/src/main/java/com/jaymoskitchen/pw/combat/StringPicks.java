package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Picking the blows of your string (Andy, 2026-12-08: "weapon forms should let you pick the attacks in your string,
 * something like the five arts belt"). Kitchen's string ({@link CombatMode}) throws its family's Fiery Combat swings in
 * turn; each of the {@link #BLOWS} places can be set to any of that family's swings from the ] wheel's String slot
 * ({@code client.combat.StringPickScreen}). Kitchen has no Weapon Forms to learn first, so it's open from the start.
 * Picks are kept per family (every sword shares one string, every axe, mace and greatsword another), and a place left on
 * "default" throws what it did before. A family with three swings has three places; the last is the finisher.
 */
public final class StringPicks {
	/** The most places in a string: three blows and the finisher. */
	public static final int BLOWS = 4;
	/** A place left as it was: the default string's blow. */
	public static final int DEFAULT = -1;

	/** Each player's picks, by family: the swing at each place ({@link #DEFAULT} for none). Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> PICKS = AttachmentRegistry.create(JaymosPowers.id("string_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/** Client to server: put swing {@code attack} ({@link #DEFAULT} for none) at {@code place} of the string of what's in hand. */
	public record Pick(int place, int attack) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("string_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::place,
			ByteBufCodecs.VAR_INT, Pick::attack, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private StringPicks() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> set(ctx.player(), payload.place(), payload.attack()));
	}

	/** Whether {@code player} may pick their string just now: alive and able to fight. */
	public static boolean canPick(Player player) {
		return player.isAlive() && !player.isSpectator() && !CombatMode.cantFight(player);
	}

	/** {@code player}'s picks for {@code family}, one per place ({@link #DEFAULT} where none). */
	public static List<Integer> picks(Player player, CombatMode.Family family) {
		List<Integer> saved = player.getAttachedOrElse(PICKS, Map.of()).get(family.clip);
		List<Integer> out = new ArrayList<>(family.blows());
		for (int i = 0; i < family.blows(); i++) {
			out.add(saved != null && i < saved.size() ? saved.get(i) : DEFAULT);
		}
		return out;
	}

	/** The swing {@code player} throws at place {@code place} (from 0) of {@code family}'s string: their pick, else the default. */
	public static int swing(Player player, CombatMode.Family family, int place) {
		int pick = picks(player, family).get(Math.floorMod(place, family.blows()));
		return pick >= 0 && pick < family.blows() ? pick : Math.floorMod(place, family.blows());
	}

	private static void set(ServerPlayer player, int place, int attack) {
		CombatMode.Family family = CombatMode.family(player);
		if (!canPick(player) || place < 0 || place >= family.blows() || attack < DEFAULT || attack >= family.blows()) {
			return;
		}
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		List<Integer> mine = picks(player, family);
		mine.set(place, attack);
		if (mine.stream().allMatch(pick -> pick == DEFAULT)) {
			all.remove(family.clip);
		} else {
			all.put(family.clip, List.copyOf(mine));
		}
		player.setAttached(PICKS, Map.copyOf(all));
	}
}
