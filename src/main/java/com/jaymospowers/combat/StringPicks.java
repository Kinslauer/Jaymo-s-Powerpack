package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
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
 * something like the five arts belt. before unlocking, you do the default 4 hit string"). the 4-hit string
 * with a weapon Better Combat knows throws that weapon's own attacks ({@code compat.BetterCombatClash}): by default the
 * first three blows step through them and the fourth is the finisher, the heaviest. A pick is an attack's place in the
 * weapon's list, so attacks added to a weapon go on the end of it. Each of the {@link #BLOWS} places can be set to any
 * of the weapon's attacks, from the Within's string editor ({@code core.within.WithinEditor}; the character menu's
 * Strings and Styles tab only shows them, Andy's picks for the Within, 2026-12-14), with no Weapon Forms needed (Andy,
 * 2026-12-15: "you should always be able to edit if you are in the within"). The weapon's own attacks are always
 * yours; a swing offered after them (Fiery's, the Hellish Quart cuts) goes in once you've learnt it by seeing it land
 * and stopping it ({@link Learning}; Andy's pick m3, 2026-12-16, now that every fighter throws them: {@link #open}).
 * Picks are kept per kind of
 * weapon (Better Combat's category: every sword shares one string, every axe another), and a place left on "default"
 * throws what it did before. Blows past the fourth's place (a Z
 * Fighter's longer string) throw the third place's pick.
 * <p>
 * (Andy, 2026-12-10: "there doesnt seem to be a way to acess fist strigns or styles") Every kind of weapon held this life
 * ({@link #HELD}) can be set from the menu without holding it. Bare hands have strings too: each boxing style its own
 * ({@link #fistKind}), picked from the punches that style throws ({@code Boxing.Style#pool}) once the style is learnt,
 * whatever Weapon Forms says; and a Z Fighter's bare hands ({@link #ZFIGHTER}), picked from the moves his tier has
 * brought into his strings (his longer strings' extra blows stay his own).
 */
public final class StringPicks {
	/**
	 * The places of a string (Andy's steering picks, 2026-12-17, {@code combat.strings.Steer}): the four keys W, A, D and
	 * S ({@link #KEYS}), then the finisher ({@link #FINISHER}). A list saved before these had the finisher fourth: that
	 * pick is S's now (Andy's d1: "place 4 is S").
	 */
	public static final int BLOWS = 5;
	/** The places the movement keys pick (W, A, D, S: {@code Steer}). */
	public static final int KEYS = 4;
	/** The places a string goes through in order when no key is held: W, A and D. */
	public static final int IN_ORDER = 3;
	/** The finisher's place: whatever the keys, the string's fourth blow throws it (Andy, 2026-12-17). */
	public static final int FINISHER = 4;
	/** A place left as it was: the default string's blow. */
	public static final int DEFAULT = -1;
	/** The picks key of a Z Fighter's bare-handed string (picks are his moves' ids). */
	public static final String ZFIGHTER = "#zfighter";
	/**
	 * (Andy's tail fighting picks, 2026-12-14) The picks key of a tailed fighter's bare-handed string when they neither box
	 * nor fight as a Z Fighter. Every string can hold tail moves too ({@code combat.tail.TailMove#pick}, below 0).
	 */
	public static final String TAIL = "#tail";
	/** The picks key of a boxing style's string, before the style's id (picks are {@code Boxing.Punch} places). */
	static final String FISTS = "#fists/";
	/** How often each player's main hand is looked at for a kind of weapon not held before this life (ticks). */
	static final int HELD_EVERY = 20;

	/**
	 * Each player's kinds of weapon held this life (Better Combat's), each with an item of the kind to read its attacks
	 * from: the menu's tabs. Saved, gone with a death; the owner's client sees it.
	 */
	public static final AttachmentType<Map<String, String>> HELD = AttachmentRegistry.create(JaymosPowers.id("string_kinds_held"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING))
			.syncWith(ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8),
				AttachmentSyncPredicate.targetOnly()));

	/** Each player's picks, by weapon kind: the attack at each place ({@link #DEFAULT} for none). Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> PICKS = AttachmentRegistry.create(JaymosPowers.id("string_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Client to server: put {@code attack} ({@link #DEFAULT} for none) at {@code place} of the string kept as {@code kind}:
	 * a weapon kind ({@link #kind}), a boxing style's ({@link #fistKind}) or a Z Fighter's ({@link #ZFIGHTER}).
	 */
	public record Pick(String kind, int place, int attack) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("string_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Pick::kind,
			ByteBufCodecs.VAR_INT, Pick::place, ByteBufCodecs.VAR_INT, Pick::attack, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private StringPicks() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		// (the Within) strings are set only in the Within, at its rack (core.within.WithinEditor)
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> {
			if (com.jaymospowers.core.within.Within.inside(ctx.player())) {
				set(ctx.player(), payload.kind(), payload.place(), payload.attack());
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % HELD_EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					held(player);
				}
			}
		});
	}

	/** Remembers the kind of weapon in {@code player}'s hand, if Better Combat knows it and it's new this life ({@link #HELD}). */
	static void held(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		if (main.isEmpty() || BetterCombatClash.attacks(main).isEmpty()) {
			return;
		}
		String kind = kind(main);
		Map<String, String> held = player.getAttachedOrElse(HELD, Map.of());
		if (!held.containsKey(kind)) {
			Map<String, String> more = new HashMap<>(held);
			more.put(kind, BuiltInRegistries.ITEM.getKey(main.getItem()).toString());
			player.setAttached(HELD, Map.copyOf(more));
		}
	}

	/** An item of the weapon kind {@code kind} held this life (to read its attacks), or empty. Either side. */
	public static ItemStack sample(Player player, String kind) {
		String item = player.getAttachedOrElse(HELD, Map.of()).get(kind);
		if (item == null) {
			return ItemStack.EMPTY;
		}
		net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(item);
		return id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	/** The picks key of the boxing style {@code style}'s string. */
	public static String fistKind(com.jaymospowers.boxing.Boxing.Style style) {
		return FISTS + style.id;
	}

	/** Whether {@code player} may pick their string just now: a weapon in hand with Better Combat attacks. */
	public static boolean canPick(Player player) {
		return !BetterCombatClash.attacks(player.getMainHandItem()).isEmpty();
	}

	/** The kind of weapon picks are kept for: Better Combat's category, else the item's id. */
	public static String kind(ItemStack stack) {
		String category = BetterCombatWeapons.category(stack);
		return category != null && !category.isEmpty() ? category : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** {@code player}'s picks for {@code stack}'s kind, {@link #BLOWS} long ({@link #DEFAULT} where none). */
	public static List<Integer> picks(Player player, ItemStack stack) {
		return picks(player, kind(stack));
	}

	/** {@code player}'s picks for the string kept as {@code kind}, {@link #BLOWS} long ({@link #DEFAULT} where none). */
	public static List<Integer> picks(Player player, String kind) {
		List<Integer> saved = player.getAttachedOrElse(PICKS, Map.of()).get(kind);
		List<Integer> out = new ArrayList<>(BLOWS);
		for (int i = 0; i < BLOWS; i++) {
			out.add(saved != null && i < saved.size() ? saved.get(i) : DEFAULT);
		}
		return out;
	}

	/**
	 * The attack {@code player} picked for the {@code blow}th blow of their string with {@code stack} (counting from 1),
	 * or null for the default string's: nothing picked there, a pick past the weapon's attacks, or a swing not learnt yet
	 * ({@link #open}). (Andy, 2026-12-15: no Weapon Forms needed first.)
	 */
	public static @Nullable Integer picked(Player player, ItemStack stack, int blow, boolean finisher, int attacks) {
		int place = finisher ? FINISHER : Math.clamp(blow - 1, 0, IN_ORDER - 1);
		int pick = pickAt(player, kind(stack), place);
		return pick >= 0 && pick < attacks && open(player, stack, pick) ? pick : null;
	}

	/**
	 * Whether {@code player} may put {@code stack}'s {@code attack}th attack ({@code BetterCombatClash#attacks}) in a string
	 * and throw it (Andy's pick m3, 2026-12-16: "a weapon's own attacks are always yours, any other swing goes in your
	 * string in the Within only once learnt"): one of the weapon's own, always; a swing offered after them once learnt
	 * ({@link Learning#knows}), or in creative. Either side (the learnt swings are synced to their owner).
	 */
	public static boolean open(Player player, ItemStack stack, int attack) {
		if (attack < 0 || attack < BetterCombatClash.own(stack) || player.isCreative()) {
			return true;
		}
		List<String> attacks = BetterCombatClash.attacks(stack);
		return attack < attacks.size() && Learning.knows(player, Learning.SWING + attacks.get(attack));
	}

	/**
	 * The punch {@code player} picked for the {@code blow}th blow (from 1) of {@code style}'s string, or null for the
	 * style's own: not known ({@code Boxing#known}: learnt, or in creative), nothing picked there, or a punch the style
	 * can't throw ({@code Boxing#pickable}).
	 */
	public static com.jaymospowers.boxing.Boxing.@Nullable Punch fistPicked(Player player, com.jaymospowers.boxing.Boxing.Style style, int blow, boolean finisher) {
		if (!com.jaymospowers.boxing.Boxing.known(player, style)) {
			return null;
		}
		int place = finisher ? FINISHER : Math.clamp(blow - 1, 0, IN_ORDER - 1);
		int pick = pickAt(player, fistKind(style), place);
		com.jaymospowers.boxing.Boxing.Punch[] punches = com.jaymospowers.boxing.Boxing.Punch.values();
		return pick >= 0 && pick < punches.length && com.jaymospowers.boxing.Boxing.pickable(player, style).contains(punches[pick]) ? punches[pick] : null;
	}

	/**
	 * The move a Z Fighter picked for the {@code blow}th blow (from 1) of his bare-handed string, or null for his own:
	 * nothing picked there, a move {@code pool} (those his tier has brought in) doesn't hold, or one of the blows past the
	 * third that his forms add.
	 */
	public static @Nullable Integer zPicked(Player player, int blow, boolean finisher, int[] pool) {
		if (!finisher && com.jaymospowers.combat.strings.StringEngine.steeredPlace(player) < 0 && (blow < 1 || blow > IN_ORDER)) {
			return null;
		}
		int pick = pickAt(player, ZFIGHTER, finisher ? FINISHER : blow - 1);
		for (int move : pool) {
			if (move == pick) {
				return pick;
			}
		}
		return null;
	}

	/**
	 * The string {@code player} fights just now: a weapon's kind, the boxing style they box in, a Z Fighter's bare hands,
	 * else {@link #TAIL}. Either side.
	 */
	public static String activeKind(Player player) {
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty()) {
			return kind(main);
		}
		com.jaymospowers.boxing.Boxing.Style style = com.jaymospowers.boxing.Boxing.style(player);
		if (style != null && com.jaymospowers.boxing.Boxing.boxing(player)) {
			return fistKind(style);
		}
		if (com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE)) {
			return ZFIGHTER;
		}
		return TAIL;
	}

	/**
	 * The tail move {@code player} put at the {@code blow}th blow (from 1) of the string they fight just now, or null: none
	 * there, or one they don't know or their tail can't throw just now (tail folded, cut, gone). Blows past the fourth's
	 * place throw the third place's pick, as weapons' do.
	 */
	public static com.jaymospowers.combat.tail.@Nullable TailMove tailPicked(Player player, int blow, boolean finisher) {
		int place = finisher ? FINISHER : Math.clamp(blow - 1, 0, IN_ORDER - 1);
		com.jaymospowers.combat.tail.TailMove move = com.jaymospowers.combat.tail.TailMove.ofPick(pickAt(player, activeKind(player), place));
		if (move == null || !move.blow() || !com.jaymospowers.combat.tail.TailMoves.knows(player, move)) {
			return null;
		}
		return com.jaymospowers.combat.tail.TailFighters.can(com.jaymospowers.combat.tail.TailFighters.tail(player), move) ? move : null;
	}

	/**
	 * The pick {@code player}'s blow at {@code place} of the string kept as {@code kind} throws: in the Footings stance, the
	 * next move of the footing they stand in, as Reason's string engine starts the blow ({@code combat.strings.StringEngine#footingPick});
	 * else the string's own pick there.
	 */
	/**
	 * (Abilities in strings) The raw pick of the {@code blow}th blow (from 1) of the string {@code player} fights just now:
	 * whatever is set there, even an ability's ({@code combat.strings.AbilityPlaces}). Blows past the fourth's place throw
	 * the third place's.
	 */
	public static int pickFor(Player player, int blow, boolean finisher) {
		int place = finisher ? FINISHER : Math.clamp(blow - 1, 0, IN_ORDER - 1);
		return pickAt(player, activeKind(player), place);
	}

	private static int pickAt(Player player, String kind, int place) {
		Integer footing = com.jaymospowers.combat.strings.StringEngine.footingPick(player);
		if (footing != null) {
			return footing;
		}
		// (steering, combat.strings.Steer) a light blow thrown by a movement key is that key's place
		if (place != FINISHER) {
			int steered = com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			if (steered >= 0) {
				place = steered;
			}
		}
		return picks(player, kind).get(place);
	}

	private static void set(ServerPlayer player, String kind, int place, int attack) {
		if (place < 0 || place >= BLOWS || !mayPick(player, kind, attack)) {
			return;
		}
		put(player, kind, place, attack);
	}

	/**
	 * Whether {@code player} may put {@code attack} in the string kept as {@code kind} ({@link #DEFAULT} where the string
	 * is theirs to pick): a tail move in any string a tailed fighter keeps, once they know their tail can throw it; else
	 * an attack, punch or move of that string they've learnt. Also checks the Footings stance's moves
	 * ({@code combat.strings.Footings}).
	 */
	public static boolean mayPick(ServerPlayer player, String kind, int attack) {
		if (com.jaymospowers.combat.strings.AbilityPlaces.isAbility(attack)) {
			// (abilities in strings) one of their own abilities, or a whole string's move, in any string they keep
			return keeps(player, kind) && com.jaymospowers.combat.strings.AbilityPlaces.mayPick(player, attack);
		}
		com.jaymospowers.combat.tail.TailMove tail = com.jaymospowers.combat.tail.TailMove.ofPick(attack);
		if (tail != null) {
			// a tail move: any of the strings a tailed fighter keeps, from those they know their tail can throw
			return keeps(player, kind) && com.jaymospowers.combat.tail.TailMoves.pickable(player).contains(tail);
		}
		return attack >= DEFAULT && allowed(player, kind, attack);
	}

	/** Whether {@code kind} is a string {@code player} keeps (tail moves and abilities can go in any of them). */
	public static boolean keeps(Player player, String kind) {
		return kind.equals(TAIL) || kind.equals(ZFIGHTER) || kind.startsWith(FISTS)
			|| player.getAttachedOrElse(HELD, Map.of()).containsKey(kind) || kind.equals(kind(player.getMainHandItem()));
	}

	private static void put(ServerPlayer player, String kind, int place, int attack) {
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		List<Integer> mine = picks(player, kind);
		mine.set(place, attack);
		if (mine.stream().allMatch(pick -> pick == DEFAULT)) {
			all.remove(kind);
		} else {
			all.put(kind, List.copyOf(mine));
		}
		player.setAttached(PICKS, Map.copyOf(all));
	}

	/** Whether {@code player} may put {@code attack} in the string kept as {@code kind} (a {@link #DEFAULT} always, where the string is theirs to pick). */
	private static boolean allowed(ServerPlayer player, String kind, int attack) {
		if (kind.equals(TAIL)) {
			// (only tail moves go in it, and putting a place back to default)
			return attack == DEFAULT;
		}
		if (kind.equals(ZFIGHTER)) {
			if (!com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE)) {
				return false;
			}
			if (attack == DEFAULT) {
				return true;
			}
			for (int move : com.jaymospowers.power.zfighter.ZFighterCombo.pickableMoves(player)) {
				if (move == attack) {
					return true;
				}
			}
			return false;
		}
		if (kind.startsWith(FISTS)) {
			com.jaymospowers.boxing.Boxing.Style style = com.jaymospowers.boxing.Boxing.Style.byId(kind.substring(FISTS.length()));
			com.jaymospowers.boxing.Boxing.Punch[] punches = com.jaymospowers.boxing.Boxing.Punch.values();
			// (a style they know: learnt, or any style in creative)
			return style != null && com.jaymospowers.boxing.Boxing.known(player, style)
				&& (attack == DEFAULT || attack < punches.length && com.jaymospowers.boxing.Boxing.pickable(player, style).contains(punches[attack]));
		}
		// (Andy, 2026-12-15: "you should always be able to edit if you are in the within") any of a weapon's own attacks,
		// Weapon Forms or not; (pick m3, 2026-12-16) a swing offered after them once it's learnt
		ItemStack main = player.getMainHandItem();
		ItemStack sample = !main.isEmpty() && kind(main).equals(kind) ? main : sample(player, kind);
		int attacks = sample.isEmpty() ? 0 : BetterCombatClash.attacks(sample).size();
		return attacks > 0 && attack < attacks && open(player, sample, attack);
	}
}
