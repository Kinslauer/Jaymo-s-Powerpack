package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.compat.BetterCombatClash;
import com.jaymoskitchen.pw.compat.BetterCombatWeapons;
import com.jaymoskitchen.pw.compat.KingdomsCompat;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Picking the blows of your string (Andy, 2026-12-08: "weapon forms should let you pick the attacks in your string,
 * something like the five arts belt. before unlocking, you do the default 4 hit string"). Combo Clash's 4-hit string
 * with a weapon Better Combat knows throws that weapon's own attacks ({@code compat.BetterCombatClash}): by default the
 * first three blows step through them and the fourth is the last, the heaviest. Once Kingdoms' Weapon Forms is learnt
 * ({@link KingdomsCompat#knowsForms}), each of the {@link #BLOWS} places can be set to any of the weapon's attacks, from
 * the ] wheel's String slot ({@code client.combat.StringPickScreen}). Picks are kept per kind of weapon (Better Combat's
 * category: every sword shares one string, every axe another), and a place left on "default" throws what it did before.
 * Without Weapon Forms the picks are kept but not used. Blows past the fourth's place (a Z Fighter's longer string) throw
 * the third place's pick.
 */
public final class StringPicks {
	/** The places in the string: three blows and the finisher. */
	public static final int BLOWS = 4;
	/** The finisher's place (the string's fourth blow). */
	public static final int FINISHER = BLOWS - 1;
	/** A place left as it was: the default string's blow. */
	public static final int DEFAULT = -1;

	/** Each player's picks, by weapon kind: the attack at each place ({@link #DEFAULT} for none). Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> PICKS = AttachmentRegistry.create(JaymosPowers.id("string_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/** Client to server: put the weapon in hand's attack {@code attack} ({@link #DEFAULT} for none) at {@code place} of its string. */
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

	/** Whether {@code player} may pick their string just now: Weapon Forms learnt, and a weapon in hand with Better Combat attacks. */
	public static boolean canPick(Player player) {
		return KingdomsCompat.knowsForms(player) && !BetterCombatClash.attacks(player.getMainHandItem()).isEmpty();
	}

	/** The kind of weapon picks are kept for: Better Combat's category, else the item's id. */
	public static String kind(ItemStack stack) {
		String category = BetterCombatWeapons.category(stack);
		return category != null && !category.isEmpty() ? category : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** {@code player}'s picks for {@code stack}'s kind, {@link #BLOWS} long ({@link #DEFAULT} where none). */
	public static List<Integer> picks(Player player, ItemStack stack) {
		List<Integer> saved = player.getAttachedOrElse(PICKS, Map.of()).get(kind(stack));
		List<Integer> out = new ArrayList<>(BLOWS);
		for (int i = 0; i < BLOWS; i++) {
			out.add(saved != null && i < saved.size() ? saved.get(i) : DEFAULT);
		}
		return out;
	}

	/**
	 * The attack {@code player} picked for the {@code blow}th blow of their string with {@code stack} (counting from 1),
	 * or null for the default string's: no Weapon Forms, nothing picked there, or a pick past the weapon's attacks.
	 */
	public static @Nullable Integer picked(Player player, ItemStack stack, int blow, boolean finisher, int attacks) {
		if (!KingdomsCompat.knowsForms(player)) {
			return null;
		}
		int place = finisher ? FINISHER : Math.clamp(blow - 1, 0, FINISHER - 1);
		int pick = picks(player, stack).get(place);
		return pick >= 0 && pick < attacks ? pick : null;
	}

	private static void set(ServerPlayer player, int place, int attack) {
		ItemStack held = player.getMainHandItem();
		int attacks = BetterCombatClash.attacks(held).size();
		if (!KingdomsCompat.knowsForms(player) || attacks == 0 || place < 0 || place >= BLOWS || attack < DEFAULT || attack >= attacks) {
			return;
		}
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		List<Integer> mine = picks(player, held);
		mine.set(place, attack);
		if (mine.stream().allMatch(pick -> pick == DEFAULT)) {
			all.remove(kind(held));
		} else {
			all.put(kind(held), List.copyOf(mine));
		}
		player.setAttached(PICKS, Map.copyOf(all));
	}
}
