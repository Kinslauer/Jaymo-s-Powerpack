package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Picking the blows of your string (Andy, 2026-12-08: "weapon forms should let you pick the attacks in your string,
 * something like the five arts belt"). Kitchen's string ({@link CombatMode}) throws its family's Fiery Combat swings in
 * turn; each place can be set to any of the swings the family can throw ({@link CombatMode.Family#moves}: its string's
 * own, its lunge, the greatsword's overhead slam, and the extra swings that fit the kind, {@link StringMoves}), from the
 * Strings screen on the ] wheel
 * ({@code client.combat.StringsScreen}). Kitchen has no Weapon Forms to learn first, so it's open from the start.
 * <p>Andy's Vanilla+ Strings picks (2026-12-11), as Reason's tab: picks are kept per weapon kind ({@link #KINDS}: every
 * axe shares one string, every mace another), each kind picking from its own family's swings
 * ({@link CombatMode#home}); fists (bare hands and fist weapons) always, and every other kind once one has been held this
 * life ({@link #HELD}). A place left on "default" throws what it did before. A kind held in the other grip swings as
 * another family, and throws that family's plain string.
 */
public final class StringPicks {
	/** The most places in a string: three blows and the finisher. */
	public static final int BLOWS = 4;
	/** A place left as it was: the default string's blow. */
	public static final int DEFAULT = -1;
	/** Bare hands' kind (and fist weapons'): the gauntlet's swings. */
	public static final String FISTS = "fist";
	/** The kinds with strings, in the screen's order: fists first, then {@link WeaponKind}'s own order. */
	public static final List<String> KINDS = kinds();
	/** How often each player's weapon in hand is looked at for {@link #HELD} (ticks). */
	static final int HELD_EVERY = 20;

	/** Each player's picks, by weapon kind: the swing at each place ({@link #DEFAULT} for none). Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> PICKS = AttachmentRegistry.create(JaymosPowers.id("string_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Each player's kinds of weapon held this life, each with the item last seen of it (the screen's icon). Saved, gone
	 * with a death; the owner's client sees it.
	 */
	public static final AttachmentType<Map<String, String>> HELD = AttachmentRegistry.create(JaymosPowers.id("string_kinds_held"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING))
			.syncWith(ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8),
				AttachmentSyncPredicate.targetOnly()));

	/** Client to server: put swing {@code attack} ({@link #DEFAULT} for none) at {@code place} of {@code kind}'s string. */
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

	private static List<String> kinds() {
		List<String> out = new ArrayList<>();
		out.add(FISTS);
		for (WeaponKind kind : WeaponKind.values()) {
			if (kind != WeaponKind.FIST) {
				out.add(kind.name().toLowerCase(Locale.ROOT));
			}
		}
		return List.copyOf(out);
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> set(ctx.player(), payload.kind(), payload.place(), payload.attack()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % HELD_EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					held(player);
				}
			}
		});
	}

	/** Whether {@code player} may pick their string just now: alive and able to fight. */
	public static boolean canPick(Player player) {
		return player.isAlive() && !player.isSpectator() && !CombatMode.cantFight(player);
	}

	/**
	 * The kind whose string {@code player} throws with what's in hand: its weapon kind ({@link #FISTS} for bare hands and
	 * fist weapons); anything else swung is kept with the sword's string, or the greatsword's in both hands.
	 */
	public static String kind(Player player) {
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		if (kind != null) {
			return kind == WeaponKind.FIST ? FISTS : kind.name().toLowerCase(Locale.ROOT);
		}
		CombatMode.Family family = CombatMode.family(player);
		return family == CombatMode.Family.GAUNTLET ? FISTS : family.clip;
	}

	/** The family {@code kind}'s string picks its swings from. */
	public static CombatMode.Family family(String kind) {
		if (kind.equals(FISTS)) {
			return CombatMode.Family.GAUNTLET;
		}
		try {
			return CombatMode.home(WeaponKind.valueOf(kind.toUpperCase(Locale.ROOT)));
		} catch (IllegalArgumentException e) {
			return CombatMode.Family.SWORD;
		}
	}

	/** Whether {@code player} may pick {@code kind}'s string: fists always, any other kind once held this life (either side). */
	public static boolean open(Player player, String kind) {
		return kind.equals(FISTS) || player.getAttachedOrElse(HELD, Map.of()).containsKey(kind) || kind.equals(kind(player));
	}

	/** An item of {@code kind} held this life (the screen's icon), or a plain stand-in. Either side. */
	public static ItemStack sample(Player player, String kind) {
		String item = player.getAttachedOrElse(HELD, Map.of()).get(kind);
		Identifier id = item == null ? null : Identifier.tryParse(item);
		var known = id == null ? java.util.Optional.<net.minecraft.world.item.Item>empty() : BuiltInRegistries.ITEM.getOptional(id);
		if (known.isPresent()) {
			return new ItemStack(known.get());
		}
		return new ItemStack(switch (family(kind)) {
			case GAUNTLET -> Items.LEATHER;
			case RAPIER -> Items.IRON_SWORD;
			case GREATSWORD -> Items.IRON_AXE;
			case SWORD -> Items.IRON_SWORD;
		});
	}

	/** Remembers the kind of weapon in {@code player}'s hand, if it's new this life ({@link #HELD}). */
	static void held(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		if (main.isEmpty()) {
			return;
		}
		String kind = kind(player);
		Map<String, String> held = player.getAttachedOrElse(HELD, Map.of());
		if (!held.containsKey(kind)) {
			Map<String, String> more = new HashMap<>(held);
			more.put(kind, BuiltInRegistries.ITEM.getKey(main.getItem()).toString());
			player.setAttached(HELD, Map.copyOf(more));
		}
	}

	/** {@code player}'s picks for {@code kind}, one per place of its family's string ({@link #DEFAULT} where none). */
	public static List<Integer> picks(Player player, String kind) {
		CombatMode.Family family = family(kind);
		List<Integer> saved = player.getAttachedOrElse(PICKS, Map.of()).get(kind);
		List<Integer> out = new ArrayList<>(family.blows());
		for (int i = 0; i < family.blows(); i++) {
			out.add(saved != null && i < saved.size() ? saved.get(i) : DEFAULT);
		}
		return out;
	}

	/**
	 * The swing {@code player} throws at place {@code place} (from 0) of {@code family}'s string: the pick for what's in
	 * hand, else the default. A kind swung as another family than its own (the other grip) throws the plain string.
	 */
	public static int swing(Player player, CombatMode.Family family, int place) {
		int own = Math.floorMod(place, family.blows());
		String kind = kind(player);
		if (family(kind) != family) {
			return own;
		}
		int pick = picks(player, kind).get(own);
		return allowed(kind, pick) ? pick : own;
	}

	/**
	 * Every swing {@code kind}'s string may be set to, in the screen's order: its family's own ({@link CombatMode.Family#moves}),
	 * then the extra swings that fit it ({@link StringMoves}: Andy's Vanilla+ picks, 2026-12-11).
	 */
	public static List<Integer> options(String kind) {
		CombatMode.Family family = family(kind);
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < family.moves(); i++) {
			out.add(i);
		}
		for (StringMoves move : StringMoves.forKind(kind)) {
			out.add(move.code());
		}
		return out;
	}

	/** Whether {@code attack} is one of {@code kind}'s swings ({@link #options}). */
	public static boolean allowed(String kind, int attack) {
		if (attack >= 0 && attack < family(kind).moves()) {
			return true;
		}
		StringMoves move = StringMoves.of(attack);
		return move != null && move.fits(kind);
	}

	private static void set(ServerPlayer player, String kind, int place, int attack) {
		if (!KINDS.contains(kind) || !canPick(player) || !open(player, kind)) {
			return;
		}
		CombatMode.Family family = family(kind);
		if (place < 0 || place >= family.blows() || attack != DEFAULT && !allowed(kind, attack)) {
			return;
		}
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
}
