package com.jaymospowers.compat;

import com.jaymospowers.combat.Fighting;
import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Better Combat's weapon swings in the 4-hit string (Andy, 2026-11-29). With a weapon Better Combat knows in
 * hand (and none of our own weapon sets taking it first: the katana forms, Sword Technique), each blow of the string is
 * one of that weapon's own Better Combat attacks, drawn by Better Combat in first and third person: the first three step
 * through its attacks (all but the finisher, when it has more than one), and the fourth is the finisher, its heaviest: its
 * last attack, or for one of our combos with attacks added after it, the one before those ({@code Bc#finisher}). Each swing
 * peaks as the string's blow lands, and the one it's aimed at is warned as for any swing ({@code IncomingBlows}). The
 * attack's damage share applies to the string's damage. A work tool swings this way only while locked on, as it does
 * Better Combat's own way ({@code RegionSwings#tool}).
 * <p>
 * Better Combat's clients play its swing packet for everyone but the swinger themselves (who plays their own swing as
 * they click), so the swinger is sent {@link Swing} and plays it ({@code client.compat.BetterCombatClashClient}).
 * Better Combat is "Better Combat" by ZsoltMolnarrr; nothing of it is copied, only its API called. Only ever loaded with it.
 */
public final class BetterCombatClash {
	/**
	 * Server to the swinger: play this Better Combat attack animation on yourself ({@code length} ticks, peaking at
	 * {@code upswing}), in both hands, or with the off hand of a pair ({@code offHand}).
	 */
	public record Swing(String animation, boolean twoHanded, float length, float upswing, boolean offHand, float range) implements CustomPacketPayload {
		public static final Type<Swing> TYPE = new Type<>(JaymosPowers.id("combo_clash_bc_swing"));
		public static final StreamCodec<ByteBuf, Swing> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Swing::animation,
			ByteBufCodecs.BOOL, Swing::twoHanded, ByteBufCodecs.FLOAT, Swing::length, ByteBufCodecs.FLOAT, Swing::upswing,
			ByteBufCodecs.BOOL, Swing::offHand, ByteBufCodecs.FLOAT, Swing::range, Swing::new);

		@Override
		public Type<Swing> type() {
			return TYPE;
		}
	}

	/**
	 * Server to the swinger: their heavy blow or finisher with one of our own sets (combat.Longswords) landed, so their view
	 * gives a small roll and nudge with it (Andy's pick, 2026-12-17: "a small roll and nudge on heavy and finishing blows
	 * only"). {@code side}: which way the blade went across, -1 to the left, 1 to the right, 0 straight down.
	 */
	public record Roll(float side) implements CustomPacketPayload {
		public static final Type<Roll> TYPE = new Type<>(JaymosPowers.id("combo_clash_bc_roll"));
		public static final StreamCodec<ByteBuf, Roll> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Roll::side, Roll::new);

		@Override
		public Type<Roll> type() {
			return TYPE;
		}
	}

	/**
	 * (2026-12-17) A smear of {@code shape} ({@code Bc#smear}) along a swing that isn't Better Combat's (the katana's forms):
	 * on {@code entity}, its blow landing {@code ticks} from now, {@code range} blocks out.
	 */
	public record Smear(int entity, String shape, int ticks, float range) implements CustomPacketPayload {
		public static final Type<Smear> TYPE = new Type<>(JaymosPowers.id("combo_clash_bc_smear"));
		public static final StreamCodec<ByteBuf, Smear> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Smear::entity,
			ByteBufCodecs.STRING_UTF8, Smear::shape, ByteBufCodecs.VAR_INT, Smear::ticks, ByteBufCodecs.FLOAT, Smear::range, Smear::new);

		@Override
		public Type<Smear> type() {
			return TYPE;
		}
	}

	/** Draws a smear of {@code shape} along {@code player}'s swing for them and everyone watching (with Better Combat). */
	public static void smear(ServerPlayer player, String shape, int ticks, double range) {
		if (!BetterCombatWeapons.LOADED) {
			return;
		}
		Smear payload = new Smear(player.getId(), shape, Math.max(1, ticks), (float) range);
		for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, Smear.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, payload);
			}
		}
		if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Smear.TYPE)) {
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
		}
	}

	/** Rolls {@code player}'s view as a heavy blow of their own lands, {@code side} as {@link Roll#side}. */
	public static void roll(ServerPlayer player, float side) {
		if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Roll.TYPE)) {
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Roll(side));
		}
	}

	/** The particles for a {@link Smear} (client). */
	public static net.bettercombat.network.Packets.@Nullable SwingParticles smearOf(String shape) {
		net.bettercombat.network.Packets.SwingParticles out = Bc.smear(shape);
		return out == net.bettercombat.network.Packets.SwingParticles.EMPTY ? null : out;
	}

	/** Each player's blow under way that rolls the view when it lands: its swing's side ({@link Roll#side}); gone once rolled. */
	private static final Map<UUID, Float> ROLLS = new HashMap<>();
	/** The swing each player's blow under way is drawn with, for {@link #ROLLS}. */
	private static final Map<UUID, String> DRAWN = new HashMap<>();

	/** The damage share of each player's blow under way (its Better Combat attack's). */
	private static final Map<UUID, Double> SHARE = new HashMap<>();
	/** The swing's length is kept between this many times its wind-up to its peak (ticks): Better Combat's own paces vary. */
	static final float MIN_LENGTH_SHARE = 1.4F, MAX_LENGTH_SHARE = 3.0F;

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			ItemStack held = player.getMainHandItem();
			if (held.isEmpty() || com.jaymospowers.combat.RegionSwings.tool(held) && !com.jaymospowers.combat.RegionSwings.lockedOn(player)) {
				return Fighting.NOT_OURS;
			}
			Double share = Bc.swing(player, held, blow);
			if (share == null) {
				SHARE.remove(player.getUUID());
				return Fighting.NOT_OURS;
			}
			// (Hellish Quart picks) the manner fought in lands harder or lighter (combat.Manners)
			SHARE.put(player.getUUID(), share * com.jaymospowers.combat.Manners.damage(player));
			ROLLS.remove(player.getUUID());
			if (blow.fourth()) {
				rolls(player);
			}
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			Double share = SHARE.get(player.getUUID());
			return share == null || share <= 0.0 ? damage : (float)(damage * share);
		}

		@Override
		public void held(ServerPlayer player, int left) {
			// (a blow held into a heavy one)
			rolls(player);
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Float side = ROLLS.remove(player.getUUID());
			if (side != null && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Roll.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Roll(side));
			}
		}
	};

	/** The swing {@code player}'s blow under way (or last) was drawn with, or null. Server. */
	public static @Nullable String drawn(ServerPlayer player) {
		return DRAWN.get(player.getUUID());
	}

	/** A new blow of {@code player}'s starts ({@code Fighting#ownSwing}): the last one's swing is forgotten till this one's is drawn. */
	public static void forget(ServerPlayer player) {
		DRAWN.remove(player.getUUID());
	}

	/** The blow under way rolls the view as it lands, if it is drawn with one of our own sets (combat.Longswords). */
	private static void rolls(ServerPlayer player) {
		String drawn = DRAWN.get(player.getUUID());
		if (drawn == null || !com.jaymospowers.combat.Longswords.ours(drawn) && !com.jaymospowers.combat.DualWield.ours(drawn)) {
			return;
		}
		ROLLS.put(player.getUUID(), drawn.contains("horizontal_left") ? 1.0F : drawn.contains("horizontal_right") ? -1.0F : 0.0F);
	}

	private BetterCombatClash() {
	}

	/**
	 * One of Fiery Combat's swings, the ones Vanilla+ strings with: its clip ({@code player_animations}), its own ticks to
	 * the blow, and its length (ticks). Andy (2026-12-11): they're offered on the Strings and Styles tab as extra picks,
	 * after a weapon's own Better Combat attacks; a string left on default never throws them.
	 */
	record Fiery(String clip, int peak, float length) {
		/** Its animation's id: ours unless it names its own (the hammer set's learnt moves, in Kingdoms). */
		String id() {
			return clip.indexOf(':') >= 0 ? clip : JaymosPowers.MOD_ID + ":" + clip;
		}
	}

	private static final java.util.List<Fiery> FIERY_SWORD = java.util.List.of(new Fiery("fiery_sword_attack_1", 9, 25.83F),
		new Fiery("fiery_sword_attack_2", 7, 25.83F), new Fiery("fiery_sword_attack_3", 7, 25.83F));
	private static final java.util.List<Fiery> FIERY_GREATSWORD = java.util.List.of(new Fiery("fiery_greatsword_attack_1", 13, 32.5F),
		new Fiery("fiery_greatsword_attack_2", 12, 32.5F), new Fiery("fiery_greatsword_attack_3", 15, 37.5F));
	private static final java.util.List<Fiery> FIERY_RAPIER = java.util.List.of(new Fiery("fiery_rapier_attack_1", 7, 25.0F),
		new Fiery("fiery_rapier_attack_2", 5, 19.17F), new Fiery("fiery_rapier_attack_3", 6, 25.0F), new Fiery("fiery_rapier_attack_4", 4, 20.0F));
	// (Andy, 2026-12-18: "remove whatever disjointed animations there are") Fiery's gauntlet swings spun the torso round
	// off the hips: fist weapons and claws offer no extra picks now, only their own attacks

	/**
	 * (Hellish Quart picks, 2026-12-12) the wrist cut and the hanging blow, our own clips, offered after Fiery's to swords
	 * and rapiers (combat.QuartCuts): last, so no saved pick's number moves.
	 */
	private static final java.util.List<Fiery> QUART = java.util.List.of(new Fiery(com.jaymospowers.combat.QuartCuts.WRIST, 4, 12.0F),
		new Fiery(com.jaymospowers.combat.QuartCuts.HANGING, 10, 22.0F));
	private static final java.util.List<Fiery> FIERY_SWORD_QUART = java.util.stream.Stream.concat(FIERY_SWORD.stream(), QUART.stream()).toList();
	private static final java.util.List<Fiery> FIERY_RAPIER_QUART = java.util.stream.Stream.concat(FIERY_RAPIER.stream(), QUART.stream()).toList();

	/**
	 * (Andy's Spirit of Fight picks, 2026-12-18) a hammer's extra picks: the hammer set's moves to learn (combat.HammerSet),
	 * then Fiery's greatsword swings as before.
	 */
	private static final java.util.List<Fiery> HAMMER_EXTRAS = java.util.stream.Stream.concat(
		com.jaymospowers.combat.HammerSet.LEARNT.stream().map(swing -> new Fiery(swing.clip(), Math.round(swing.hit()), swing.length())),
		FIERY_GREATSWORD.stream()).toList();

	/** (Andy's bow picks h1, 2026-12-18) a bow's extra picks: the bow set's moves to learn (combat.BowSet). */
	private static final java.util.List<Fiery> BOW_EXTRAS = com.jaymospowers.combat.BowSet.LEARNT.stream()
		.map(swing -> new Fiery(swing.clip(), Math.round(swing.hit()), swing.length())).toList();

	/** The Fiery swings offered for {@code stack}'s kind of weapon, by the family Vanilla+ gives it ({@code CombatMode#family}). */
	static java.util.List<Fiery> fiery(ItemStack stack) {
		if (com.jaymospowers.combat.BowSet.bowItem(stack)) {
			return BOW_EXTRAS;
		}
		com.jaymospowers.combat.WeaponKind kind = com.jaymospowers.combat.WeaponKind.of(stack);
		if (kind == null) {
			return java.util.List.of();
		}
		if (com.jaymospowers.combat.HammerSet.hammer(stack)) {
			return HAMMER_EXTRAS;
		}
		return switch (kind) {
			case SWORD -> FIERY_SWORD_QUART;
			case GREATSWORD, AXE, MACE, HAMMER, STAFF, POLEARM, POLEHAMMER -> FIERY_GREATSWORD;
			case RAPIER -> FIERY_RAPIER_QUART;
			case SPEAR, DAGGER -> FIERY_RAPIER;
			case FIST, CLAW -> java.util.List.of();
		};
	}

	/** The Within's move group for a weapon's Fiery swings ({@link #fiery}), in the same order. */
	static String fieryGroup(java.util.List<Fiery> extras) {
		return extras == FIERY_SWORD_QUART ? "fiery_sword_quart" : extras == FIERY_RAPIER_QUART ? "fiery_rapier_quart"
			: extras == FIERY_GREATSWORD ? "fiery_greatsword" : extras == FIERY_RAPIER ? "fiery_rapier"
			: extras == HAMMER_EXTRAS ? "hammer_set_extras"
			: extras == BOW_EXTRAS ? "bow_set_extras"
			: "";
	}

	/**
	 * The smear for a swing of our own set ({@code combat.Longswords}) drawn with {@code held}: its attack's trail and the
	 * weapon's trail colours, or null for none. {@code animation} as its attack lists it (the two-handed name). Either side:
	 * the swinger draws their own, as Better Combat does for those watching.
	 */
	public static net.bettercombat.network.Packets.@Nullable SwingParticles trail(ItemStack held, String animation) {
		if (!BetterCombatWeapons.LOADED) {
			return null;
		}
		net.bettercombat.network.Packets.SwingParticles out = Bc.trail(held, animation);
		return out == net.bettercombat.network.Packets.SwingParticles.EMPTY ? null : out;
	}

	/** Only with Better Combat loaded ({@code Fighting}). */
	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Swing.TYPE, Swing.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Roll.TYPE, Roll.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Smear.TYPE, Smear.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SHARE.remove(handler.player.getUUID());
			ROLLS.remove(handler.player.getUUID());
			DRAWN.remove(handler.player.getUUID());
		});
	}

	/**
	 * The animation of each of {@code stack}'s Better Combat attacks, in its own order (empty without Better Combat, or for
	 * a weapon it doesn't know). Either side.
	 */
	public static java.util.List<String> attacks(ItemStack stack) {
		// (Andy's bow picks h1) a bow's string is the bow set's (combat.BowSet), its own blows then the moves to learn
		if (com.jaymospowers.combat.BowSet.bowItem(stack)) {
			return com.jaymospowers.combat.BowSet.PICKS;
		}
		return BetterCombatWeapons.LOADED && !stack.isEmpty() ? Bc.attacks(stack) : java.util.List.of();
	}

	/**
	 * How many of {@link #attacks} are the weapon's own Better Combat attacks, the ones its default string throws (the rest
	 * are Fiery's swings and the Hellish Quart cuts, offered after them as picks, and learnt first: {@code combat.Learning}).
	 * Either side.
	 */
	public static int own(ItemStack stack) {
		int all = attacks(stack).size();
		return all == 0 ? 0 : Math.max(0, all - fiery(stack).size());
	}

	/**
	 * The swings offered after {@code stack}'s own attacks ({@link #attacks} past {@link #own}), each its animation's id and
	 * its blow's share of the clip: for Kingdoms' fighters, who throw them too and so teach them (Andy, 2026-12-16: "they
	 * should also use any of the various moves so you can learn them for your moveset"). Empty without Better Combat, or
	 * for a weapon it doesn't know. Either side.
	 */
	public static java.util.List<java.util.Map.Entry<String, Float>> extraSwings(ItemStack stack) {
		if (attacks(stack).isEmpty()) {
			return java.util.List.of();
		}
		java.util.List<java.util.Map.Entry<String, Float>> out = new java.util.ArrayList<>();
		for (Fiery extra : fiery(stack)) {
			out.add(java.util.Map.entry(extra.id(), extra.length() <= 0.0F ? 0.4F : extra.peak() / extra.length()));
		}
		return out;
	}

	/**
	 * What {@code place} (a movement key's: W 0, A 1, D 2, S 3, {@code combat.strings.Steer}) of {@code stack}'s string
	 * throws left on default: one of its own attacks by its place in {@link #attacks}, or a stock swing ({@code index} -1)
	 * drawn from its first. Null without Better Combat, or for a weapon it doesn't know. Either side.
	 */
	public static com.jaymospowers.combat.strings.Steer.@Nullable Shaped steered(ItemStack stack, int place) {
		return BetterCombatWeapons.LOADED && !stack.isEmpty() ? Bc.steered(stack, place) : null;
	}

	/**
	 * Plays Better Combat's {@code animation} (two-handed) on {@code player} as a blow landing in {@code impact} ticks, for
	 * everyone watching and for the swinger themselves (whose client may leave it out where its own first-person draw
	 * stands in: {@code client.compat.BetterCombatClashClient}). For our own sets whose weapon Better Combat doesn't know,
	 * such as the bayonet musket's string ({@code armory.BayonetClash}). Does nothing without Better Combat.
	 */
	public static void play(ServerPlayer player, String animation, int impact, double range) {
		if (BetterCombatWeapons.LOADED) {
			Bc.play(player, animation, Math.max(1, impact), range);
		}
	}

	/**
	 * (2026-12-17, Andy's claw picks: the vampire's claw arts use the rakes) Plays one of the claws' rakes ({@code combat.Claws},
	 * by its name after {@code fiery_claw_}) on {@code player}'s bare hand, the off hand's if {@code offHand}, its blow landing
	 * in {@code impact} ticks, with the claws' three streaks. For Kingdoms' ClawArts (by reflection). False without Better Combat.
	 */
	public static boolean claw(ServerPlayer player, String rake, boolean offHand, int impact, double range) {
		if (!BetterCombatWeapons.LOADED) {
			return false;
		}
		Bc.claw(player, com.jaymospowers.combat.Claws.CLIPS + rake, offHand, Math.max(1, impact), range);
		return true;
	}

	/**
	 * Plays our launcher clip {@code animation} on {@code player} ({@code combat.Launchers}), in both hands, its blow landing in
	 * {@code impact} ticks at {@code peak} of the clip, reaching {@code range} blocks (below 0: the held weapon's reach).
	 * False without Better Combat, which draws it.
	 */
	public static boolean launcher(ServerPlayer player, String animation, int impact, float peak, double range) {
		if (!BetterCombatWeapons.LOADED) {
			return false;
		}
		float upswing = net.minecraft.util.Mth.clamp(peak, 0.1F, 0.9F);
		int at = Math.max(1, impact);
		Bc.send(player, animation, true, false, at / upswing, upswing, at, range < 0.0 ? BetterCombatWeapons.reach(player, player.getMainHandItem()) : range);
		return true;
	}

	/**
	 * (Andy's Spirit of Fight picks a6 and a7) Throws {@code swing}, one of a set's blows outside its string (the sprint
	 * blow, the blow in the air), as the blow being started: at its own timing quickened by Might, the clip played whole,
	 * its blow landing then. False without Better Combat.
	 */
	public static boolean setBlow(ServerPlayer player, com.jaymospowers.combat.HammerSet.Swing swing, int impact) {
		if (!BetterCombatWeapons.LOADED) {
			return false;
		}
		Bc.hammer(player, player.getMainHandItem(), swing, Math.max(1, impact), false);
		return true;
	}

	/**
	 * (the Within) Plays {@code animation} on {@code player} as a swing at nothing, its peak {@code impact} ticks in: in the
	 * main hand, or {@code mirrored} (Better Combat's off-hand play, the clip turned left for right). Nobody is warned of a
	 * blow and nothing is struck: the realm's shadowboxing ({@code core.within.WithinEditor}). False without Better Combat.
	 */
	public static boolean shadow(ServerPlayer player, String animation, boolean mirrored, int impact) {
		if (!BetterCombatWeapons.LOADED || animation.isEmpty()) {
			return false;
		}
		Bc.shadow(player, animation, mirrored, Math.max(1, impact));
		return true;
	}

	/**
	 * (the Within) The move data of {@code stack}'s {@code index}th attack ({@link #attacks}): the weapon's own attacks by
	 * their group's fingerprint ({@code MoveData#betterCombat}), Fiery's swings after them by their own group. Null where
	 * Andy's settings don't know it. Server (the move data is the server's).
	 */
	public static com.jaymospowers.combat.moves.MoveData.@Nullable Move move(ItemStack stack, int index) {
		java.util.List<String> all = attacks(stack);
		int own = own(stack);
		if (index < 0 || index >= all.size()) {
			return null;
		}
		// (Andy's bow picks h1) the bow set's own blows, then its moves to learn
		if (com.jaymospowers.combat.BowSet.bowItem(stack)) {
			return index < own ? com.jaymospowers.combat.moves.MoveData.move("bow_set", index)
				: com.jaymospowers.combat.moves.MoveData.move("bow_set_extras", index - own);
		}
		// (Andy's Spirit of Fight picks) a set's blows first by its own group, the axe's own swings after them by theirs
		java.util.List<com.jaymospowers.combat.HammerSet.Swing> set = com.jaymospowers.combat.HammerSet.string(stack);
		if (set != null && index < Math.min(set.size(), own)) {
			return com.jaymospowers.combat.moves.MoveData.move(com.jaymospowers.combat.HammerSet.group(set), index);
		}
		if (set != null && index < own) {
			String group = com.jaymospowers.combat.moves.MoveData.betterCombat(all.subList(set.size(), own));
			return group == null ? null : com.jaymospowers.combat.moves.MoveData.move(group, index - set.size());
		}
		if (index < own) {
			String group = com.jaymospowers.combat.moves.MoveData.betterCombat(all.subList(0, own));
			return group == null ? null : com.jaymospowers.combat.moves.MoveData.move(group, index);
		}
		String group = fieryGroup(fiery(stack));
		return group.isEmpty() ? null : com.jaymospowers.combat.moves.MoveData.move(group, index - own);
	}

	/** Better Combat's own classes, only ever loaded when it is. */
	private static final class Bc {
		static java.util.List<String> attacks(ItemStack stack) {
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(stack);
			} catch (RuntimeException e) {
				return java.util.List.of();
			}
			net.bettercombat.api.WeaponAttributes.Attack[] attacks = attributes == null ? null : attributes.attacks();
			if (attacks == null) {
				return java.util.List.of();
			}
			java.util.List<com.jaymospowers.combat.HammerSet.Swing> set = com.jaymospowers.combat.HammerSet.string(stack);
			if (set != null) {
				// (Andy's Spirit of Fight picks) a hammer's own string is the hammer set's, an axe's the axe set's (its own swings after)
				attacks = setAttacks(set, attacks);
			}
			java.util.List<String> out = new java.util.ArrayList<>(attacks.length);
			for (net.bettercombat.api.WeaponAttributes.Attack attack : attacks) {
				out.add(attack.animation() == null ? "" : attack.animation());
			}
			if (!out.isEmpty()) {
				// (then Fiery's, as extra picks)
				for (Fiery extra : fiery(stack)) {
					out.add(extra.id());
				}
			}
			return out;
		}

		/** Throws {@code held}'s attack for {@code blow}, drawn for everyone; its damage share, or null if Better Combat doesn't know the weapon. */
		static Double swing(ServerPlayer player, ItemStack held, ClashMoveSet.Blow blow) {
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(held);
			} catch (RuntimeException e) {
				return null;
			}
			net.bettercombat.api.WeaponAttributes.Attack[] attacks = attributes == null ? null : attributes.attacks();
			if (attacks == null || attacks.length == 0) {
				return null;
			}
			// (Andy's Spirit of Fight picks) a hammer in both hands swings the hammer set (combat.HammerSet); in one hand, on
			// the grip switch, its own attacks as before, and the picks (made for the set's list) wait for both hands again
			java.util.List<com.jaymospowers.combat.HammerSet.Swing> set = com.jaymospowers.combat.HammerSet.string(held);
			boolean hammerSet = set != null && com.jaymospowers.combat.HammerSet.swings(player);
			if (hammerSet) {
				attacks = setAttacks(set, attacks);
				// (Andy's a7) off the ground, out of a jump, the set's own blow in the air: the hammer's smash, the axe's chop (its
				// fall's weight still lands with it, combat.FallingAttacks)
				com.jaymospowers.combat.HammerSet.Swing air = !blow.fourth() && !player.onGround() && !player.isInWater() && !player.isPassenger()
					&& !player.getAbilities().flying ? com.jaymospowers.combat.HammerSet.jump(player) : null;
				if (air != null) {
					return hammer(player, held, air, blow.impact(), false);
				}
			}
			// (the Within) the blow under way, for those learning moves by seeing and stopping them (com.jaymospowers.combat.Learning):
			// one of the weapon's own unless it's one of the picked swings below
			com.jaymospowers.combat.Learning.swung(player, null, blow.fourth(), blow.impact(), 0);
			// (2026-12-12) a blow thrown out of a bind, after a guard turned the last one: the manuals' answer for the weapon
			// (com.jaymospowers.combat.Bind), drawn whole-body, landing a little harder
			String technique = com.jaymospowers.combat.Bind.take(player);
			if (technique != null) {
				int impact = Math.max(1, blow.impact());
				float upswing = net.minecraft.util.Mth.clamp(TECHNIQUE_PEAK, 0.1F, 0.9F);
				send(player, JaymosPowers.MOD_ID + ":" + technique, true, false, impact / upswing, upswing, impact,
					BetterCombatWeapons.reach(player, held));
				com.jaymospowers.combat.moves.MoveData.thrownId(player, "bind_techniques", technique);
				float share = com.jaymospowers.combat.Bind.BONUS;
				return (double) (technique.equals("fiery_offhand_cut") ? share * com.jaymospowers.combat.DualWield.offShare(player) : share);
			}
			// (Hellish Quart picks) the foe inside arm's length: a knee, an elbow, a pommel strike in turn (com.jaymospowers.combat.CloseBlows)
			com.jaymospowers.combat.CloseBlows.Move close = com.jaymospowers.combat.CloseBlows.take(player, Fighting.blowNumber(player),
				blow.fourth(), blow.outOfDash());
			if (close != null) {
				int impact = Math.max(1, blow.impact());
				float upswing = com.jaymospowers.combat.CloseBlows.PEAK;
				send(player, JaymosPowers.MOD_ID + ":" + close.clip, false, false, impact / upswing, upswing, impact, com.jaymospowers.combat.CloseBlows.REACH);
				com.jaymospowers.combat.moves.MoveData.thrown(player, "close_blows", close.ordinal());
				return (double) close.share;
			}
			// (2026-12-12) a pair swings hand about: every other light blow is the off hand's, with its own attacks if Better
			// Combat knows it (com.jaymospowers.combat.DualWield)
			boolean pair = com.jaymospowers.combat.DualWield.pair(player);
			boolean off = pair && !blow.fourth() && Math.floorMod(OFF_TURN.merge(player.getUUID(), 1, Integer::sum), 2) == 0;
			// (steered: A, the left side, is the off hand's; W, D and S the main hand's)
			int steered = blow.fourth() ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			if (pair && steered >= 0) {
				off = steered == com.jaymospowers.combat.strings.Steer.A;
			}
			if (!pair) {
				OFF_TURN.remove(player.getUUID());
			}
			// (2026-12-17) a pair's own string, hand about to the X cross and the double sweep (combat.DualWield#clip), unless
			// the blow is steered or the Within has a pick for this place
			if (pair && steered < 0 && com.jaymospowers.combat.StringPicks.picked(player, held, Fighting.blowNumber(player), blow.fourth(),
				attacks.length + fiery(held).size()) == null) {
				int number = Math.max(1, Fighting.blowNumber(player));
				// (2026-12-17, Andy's claw picks) a claw in each hand rakes hand about and ends in the double rake (combat.Claws)
				boolean claws = com.jaymospowers.combat.Claws.pair(player);
				String clip = claws ? com.jaymospowers.combat.Claws.pairClip(number, blow.fourth())
					: com.jaymospowers.combat.DualWield.clip(number, blow.fourth());
				boolean both = claws ? clip.equals(com.jaymospowers.combat.Claws.DOUBLE) : com.jaymospowers.combat.DualWield.both(clip);
				boolean offHand = !both && com.jaymospowers.combat.DualWield.offTurn(number);
				ItemStack swinging = offHand ? player.getOffhandItem() : held;
				double reach = both ? Math.max(BetterCombatWeapons.reach(player, held), BetterCombatWeapons.reach(player, player.getOffhandItem()))
					: BetterCombatWeapons.reach(player, swinging);
				net.bettercombat.api.WeaponAttributes.Attack base = blow.fourth() ? attacks[finisher(attacks)] : attacks[0];
				int impact = Math.max(1, blow.impact());
				float upswing = 0.5F;
				send(player, clip, both, offHand, impact / upswing, upswing, impact, reach);
				com.jaymospowers.combat.moves.MoveData.thrownBetterCombat(player, names(attacks), blow.fourth() ? finisher(attacks) : 0);
				return base.damageMultiplier() * (both ? com.jaymospowers.combat.DualWield.bothShare(player)
					: offHand ? com.jaymospowers.combat.DualWield.offShare(player) : 1.0F);
			}
			if (off) {
				ItemStack second = player.getOffhandItem();
				net.bettercombat.api.WeaponAttributes offAttributes;
				try {
					offAttributes = net.bettercombat.logic.WeaponRegistry.getAttributes(second);
				} catch (RuntimeException e) {
					offAttributes = null;
				}
				net.bettercombat.api.WeaponAttributes.Attack[] offAttacks = offAttributes == null ? null : offAttributes.attacks();
				net.bettercombat.api.WeaponAttributes.Attack[] from = offAttacks == null || offAttacks.length == 0 ? attacks : offAttacks;
				int offAt = Math.floorMod(OFF_TURN.get(player.getUUID()) / 2, Math.max(1, from.length - 1));
				net.bettercombat.api.WeaponAttributes.Attack attack = from[offAt];
				String animation = attack.animation();
				if (animation != null && !animation.isEmpty()) {
					int impact = Math.max(1, blow.impact());
					float upswing = (float)net.minecraft.util.Mth.clamp(attack.upswing(), 1.0 / MAX_LENGTH_SHARE, 1.0 / MIN_LENGTH_SHARE);
					send(player, animation, false, true, impact / upswing, upswing, impact, BetterCombatWeapons.reach(player, second));
					com.jaymospowers.combat.moves.MoveData.thrownBetterCombat(player, names(from), offAt);
					return attack.damageMultiplier() * com.jaymospowers.combat.DualWield.offShare(player);
				}
			}
			int light = hammerSet ? Math.max(1, set.size() - 1) : Math.max(1, attacks.length - 1);
			int finisher = finisher(attacks);
			net.bettercombat.api.WeaponAttributes.Attack attack;
			// (Weapon Forms: the attack picked for this place of the string, com.jaymospowers.combat.StringPicks)
			java.util.List<Fiery> extras = fiery(held);
			Integer picked = set != null && !hammerSet ? null : com.jaymospowers.combat.StringPicks.picked(player, held, Fighting.blowNumber(player),
				blow.fourth(), attacks.length + extras.size());
			if (picked != null && picked >= attacks.length) {
				Fiery extra = extras.get(picked - attacks.length);
				com.jaymospowers.combat.HammerSet.Swing learnt = hammerSet ? com.jaymospowers.combat.HammerSet.of(extra.id()) : null;
				if (learnt != null) {
					// (a hammer set's move learnt and picked, at its own timing)
					double share = hammer(player, held, learnt, blow.impact(), blow.fourth());
					com.jaymospowers.combat.moves.MoveData.thrown(player, fieryGroup(extras), picked - attacks.length);
					return share;
				}
				// one of Fiery's swings, at its own pace: its blow comes through as the string's lands
				int impact = Math.max(1, blow.impact());
				com.jaymospowers.combat.Learning.swung(player, extra.id(), blow.fourth(), impact, extra.peak());
				float upswing = net.minecraft.util.Mth.clamp(extra.peak() / extra.length(), 0.1F, 0.9F);
				send(player, extra.id(), attributes.isTwoHanded(), false, impact / upswing, upswing, impact,
					BetterCombatWeapons.reach(player, held));
				com.jaymospowers.combat.moves.MoveData.thrown(player, fieryGroup(extras), picked - attacks.length);
				// (Hellish Quart picks) the wrist cut and the hanging blow (combat.QuartCuts)
				com.jaymospowers.combat.QuartCuts.thrown(player, extra.clip());
				return (double) com.jaymospowers.combat.QuartCuts.share(extra.clip());
			}
			int index;
			int keyed = steered;
			net.bettercombat.api.WeaponAttributes.Attack stock = null;
			if (picked != null) {
				index = picked;
			} else if (blow.fourth()) {
				index = finisher;
			} else if (keyed >= 0) {
				// (steered by a movement key and left on default: the light blow of that key's shape, combat.strings.Steer)
				com.jaymospowers.combat.strings.Steer.Shaped shaped = steered(attacks, BetterCombatWeapons.category(held), keyed);
				if (shaped.index() >= 0) {
					index = shaped.index();
				} else {
					index = 0;
					stock = com.jaymospowers.combat.RegionSwings.madeFrom(attacks[0], shaped.animation());
				}
			} else {
				int step = STEP.merge(player.getUUID(), 1, Integer::sum) - 1;
				// (Hellish Quart picks) the drunken sway's own swings come in no order (combat.Manners)
				int at = com.jaymospowers.combat.Manners.drunk(player) ? player.getRandom().nextInt(light) : Math.floorMod(step, light);
				// (the light blows are every attack but the finisher, wherever it stands)
				index = attacks.length == 1 || at < finisher ? at : at + 1;
			}
			attack = stock != null ? stock : attacks[index];
			String animation = attack.animation();
			if (animation == null || animation.isEmpty()) {
				return null;
			}
			com.jaymospowers.combat.HammerSet.Swing swing = hammerSet && stock == null ? com.jaymospowers.combat.HammerSet.of(animation) : null;
			if (swing != null) {
				double share = hammer(player, held, swing, blow.impact(), blow.fourth());
				com.jaymospowers.combat.moves.MoveData.thrown(player, com.jaymospowers.combat.HammerSet.group(set), index);
				return share;
			}
			int impact = Math.max(1, blow.impact());
			float upswing = (float)net.minecraft.util.Mth.clamp(attack.upswing(), 1.0 / MAX_LENGTH_SHARE, 1.0 / MIN_LENGTH_SHARE);
			float length = impact / upswing;
			send(player, animation, attributes.isTwoHanded(), false, length, upswing, impact, BetterCombatWeapons.reach(player, held));
			// (the Within: the weapon's attack by its place among them, if Andy's settings know this weapon's attacks; a stock
			// swing it hasn't got is none of them)
			if (stock != null) {
				// (Andy, 2026-12-20: each move aims at its own part) a stock swing: a vertical cut at the head, the rest at the body
				com.jaymospowers.combat.moves.MoveData.thrownStock(player,
					com.jaymospowers.combat.RegionSwings.motion(animation) == com.jaymospowers.combat.RegionSwings.Motion.VERTICAL ? "head" : "body");
			} else if (stock == null && hammerSet) {
				// (one of the axe's own swings, after its set's: by its place among its own)
				com.jaymospowers.combat.moves.MoveData.thrownBetterCombat(player,
					names(java.util.Arrays.copyOfRange(attacks, set.size(), attacks.length)), index - set.size());
			} else if (stock == null) {
				com.jaymospowers.combat.moves.MoveData.thrownBetterCombat(player, names(attacks), index);
			}
			return attack.damageMultiplier();
		}

		/**
		 * What {@code place} (a movement key's, {@code combat.strings.Steer}) of a weapon's string throws left on default:
		 * one of {@code attacks} (by its place among them, the finisher left out), or a stock swing drawn from the first.
		 */
		/** Each set's string (combat.HammerSet) as Better Combat attacks, made once. */
		private static final Map<java.util.List<com.jaymospowers.combat.HammerSet.Swing>, net.bettercombat.api.WeaponAttributes.Attack[]> SET_ATTACKS =
			new java.util.IdentityHashMap<>();

		/**
		 * A set's {@code string} as the weapon's own attacks: the hammer's alone (its stock slam is its finisher's like), the
		 * axe's followed by the weapon's {@code own} attacks, free picks after the set's (Andy's choice, 2026-12-18).
		 */
		static net.bettercombat.api.WeaponAttributes.Attack[] setAttacks(java.util.List<com.jaymospowers.combat.HammerSet.Swing> string,
			net.bettercombat.api.WeaponAttributes.Attack[] own) {
			net.bettercombat.api.WeaponAttributes.Attack[] made = SET_ATTACKS.computeIfAbsent(string, list -> {
				net.bettercombat.api.WeaponAttributes.Attack[] out = new net.bettercombat.api.WeaponAttributes.Attack[list.size()];
				for (int i = 0; i < out.length; i++) {
					com.jaymospowers.combat.HammerSet.Swing swing = list.get(i);
					out[i] = new net.bettercombat.api.WeaponAttributes.Attack(null, net.bettercombat.api.WeaponAttributes.HitBoxShape.FORWARD_BOX,
						swing.share(), 1.0F, 1.0F, 0.0, swing.upswing(), swing.clip(), null, null, java.util.List.of());
				}
				return out;
			});
			if (string == com.jaymospowers.combat.HammerSet.STRING || own == null || own.length == 0) {
				return made;
			}
			net.bettercombat.api.WeaponAttributes.Attack[] out = java.util.Arrays.copyOf(made, made.length + own.length);
			System.arraycopy(own, 0, out, made.length, own.length);
			return out;
		}

		/**
		 * Throws the hammer set's {@code swing} (combat.HammerSet): at their own timing quickened by Might (Andy's q3), the
		 * clip played whole so it lands as the blow does, and for the whirlwind each turn landing again. Its damage share.
		 */
		static double hammer(ServerPlayer player, ItemStack held, com.jaymospowers.combat.HammerSet.Swing swing, int blowImpact, boolean fourth) {
			int ourImpact = Math.max(1, blowImpact);
			long start = Fighting.blowStart(player);
			int ourRecovery = start == Long.MIN_VALUE ? ourImpact : (int) Math.max(1L, Fighting.blowReady(player) - start - ourImpact);
			float pace = com.jaymospowers.combat.HammerSet.paced(player, swing, ourImpact, ourRecovery);
			int impact = Math.max(1, Math.round(swing.hit() * pace));
			int recovery = Math.max(1, Math.round(swing.recover() * pace));
			com.jaymospowers.combat.strings.StringEngine.retime(player, swing, impact, recovery, pace);
			com.jaymospowers.combat.Learning.swung(player, com.jaymospowers.combat.HammerSet.LEARNT.contains(swing) ? swing.clip() : null,
				fourth, impact, Math.round(swing.hit()));
			float upswing = swing.upswing();
			send(player, swing.clip(), com.jaymospowers.combat.HammerSet.hammer(held), false, impact / upswing, upswing, impact,
				BetterCombatWeapons.reach(player, held));
			return swing.share();
		}

		static com.jaymospowers.combat.strings.Steer.Shaped steered(net.bettercombat.api.WeaponAttributes.Attack[] attacks, @Nullable String category,
			int place) {
			int finisher = finisher(attacks);
			java.util.List<String> light = new java.util.ArrayList<>(attacks.length);
			int[] at = new int[attacks.length];
			for (int i = 0; i < attacks.length; i++) {
				if (i != finisher || attacks.length == 1) {
					at[light.size()] = i;
					light.add(attacks[i].animation() == null ? "" : attacks[i].animation());
				}
			}
			com.jaymospowers.combat.strings.Steer.Shaped shaped = com.jaymospowers.combat.strings.Steer.weapon(light, category, place);
			if (shaped == null) {
				return new com.jaymospowers.combat.strings.Steer.Shaped(at[0], light.get(0));
			}
			return shaped.index() < 0 ? shaped : new com.jaymospowers.combat.strings.Steer.Shaped(at[shaped.index()], shaped.animation());
		}

		static com.jaymospowers.combat.strings.Steer.@Nullable Shaped steered(ItemStack stack, int place) {
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(stack);
			} catch (RuntimeException e) {
				return null;
			}
			net.bettercombat.api.WeaponAttributes.Attack[] attacks = attributes == null ? null : attributes.attacks();
			java.util.List<com.jaymospowers.combat.HammerSet.Swing> set = com.jaymospowers.combat.HammerSet.string(stack);
			if (attacks != null && attacks.length > 0 && set != null) {
				attacks = setAttacks(set, attacks);
			}
			return attacks == null || attacks.length == 0 ? null : steered(attacks, attributes.category(), place);
		}

		/** The animation of each of {@code attacks}, in order (a Within move group's fingerprint, {@code MoveData#betterCombat}). */
		private static java.util.List<String> names(net.bettercombat.api.WeaponAttributes.Attack[] attacks) {
			java.util.List<String> out = new java.util.ArrayList<>(attacks.length);
			for (net.bettercombat.api.WeaponAttributes.Attack attack : attacks) {
				out.add(attack.animation() == null ? "" : attack.animation());
			}
			return out;
		}

		/**
		 * Draws {@code animation} as {@code player}'s swing for everyone watching and for the swinger, its blow {@code impact}
		 * ticks in: in both hands, the main hand, or the off hand of a pair.
		 */
		private static void send(ServerPlayer player, String animation, boolean twoHanded, boolean offHand, float length, float upswing, int impact,
			double range) {
			// (2026-12-17) a stock swing is drawn as our own of its shape (combat.StockSwings)
			animation = com.jaymospowers.combat.StockSwings.remap(player, offHand ? player.getOffhandItem() : player.getMainHandItem(), animation, upswing);
			// (the one it's aimed at sees the path of the swing drawn: Andy's pick c6)
			com.jaymospowers.combat.IncomingBlows.swing(player, impact, range, animation, offHand && !twoHanded);
			// (2026-12-17) the longsword's smear on its fast cuts, as its attack lists it (combat.Longswords); then its own
			// one-handed swing when it is held in one hand
			net.bettercombat.network.Packets.SwingParticles particles = trail(offHand ? player.getOffhandItem() : player.getMainHandItem(), animation);
			DRAWN.put(player.getUUID(), animation);
			String drawn = com.jaymospowers.combat.Longswords.gripped(player, animation);
			if (!drawn.equals(animation)) {
				animation = drawn;
				twoHanded = false;
			}
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				twoHanded ? net.bettercombat.logic.AnimatedHand.TWO_HANDED
					: offHand ? net.bettercombat.logic.AnimatedHand.OFF_HAND : net.bettercombat.logic.AnimatedHand.MAIN_HAND, animation,
				length, upswing, (float)range, impact, particles);
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, twoHanded, length, upswing, offHand, (float)range));
			}
		}

		/**
		 * The smear Better Combat draws along {@code animation} for everyone watching: the trail its attack on {@code held}
		 * lists, in the weapon's trail colours. Only our own set's swings (combat.Longswords): Better Combat's stock swings
		 * stay as they were, with none.
		 */
		static net.bettercombat.network.Packets.SwingParticles trail(ItemStack held, String animation) {
			// (2026-12-17) a pair's own swings: a thin steel smear on every cut, one for each blade on the X cross and the
			// double sweep (laid out for the right hand; Better Combat mirrors an off-hand blow's)
			if (com.jaymospowers.combat.DualWield.ours(animation)) {
				return smear(switch (animation) {
					case com.jaymospowers.combat.DualWield.CUT -> "cut";
					case com.jaymospowers.combat.DualWield.LEVEL -> "level";
					case com.jaymospowers.combat.DualWield.CROSS -> "cross";
					default -> "sweep";
				});
			}
			if (!com.jaymospowers.combat.Longswords.ours(animation) || held.isEmpty()) {
				return net.bettercombat.network.Packets.SwingParticles.EMPTY;
			}
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(held);
			} catch (RuntimeException e) {
				return net.bettercombat.network.Packets.SwingParticles.EMPTY;
			}
			if (attributes == null || attributes.attacks() == null) {
				return smear(com.jaymospowers.combat.StockSwings.shape(animation));
			}
			for (net.bettercombat.api.WeaponAttributes.Attack attack : attributes.attacks()) {
				if (animation.equals(attack.animation()) && attack.trailParticles() != null && !attack.trailParticles().isEmpty()) {
					// (a trail_appearance written without "conditional" leaves that map null, and resolve() walks it)
					net.bettercombat.api.fx.ConditionalTrailAppearance trail = attributes.trailAppearance();
					net.bettercombat.api.fx.TrailAppearance look = trail == null ? net.bettercombat.api.fx.TrailAppearance.DEFAULT
						: trail.conditional() == null ? trail.default_appearance() : trail.resolve(held);
					return new net.bettercombat.network.Packets.SwingParticles(attack.trailParticles(),
						look == null ? net.bettercombat.api.fx.TrailAppearance.DEFAULT : look);
				}
			}
			// (2026-12-17) one of ours drawn in place of a stock swing (combat.StockSwings): its shape's smear
			return smear(com.jaymospowers.combat.StockSwings.shape(animation));
		}

		/**
		 * A thin steel smear of {@code shape} for a swing no attack lists: cut (the diagonal from over the right shoulder),
		 * level (across from the right), rising (up from the left hip), cross (two diagonals, the X), sweep (two level).
		 */
		static net.bettercombat.network.Packets.SwingParticles smear(String shape) {
			java.util.List<net.bettercombat.api.fx.ParticlePlacement> smear = switch (shape) {
				case "cut" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash90", 0.0F, -0.1F, 0.0F, 0.0F, 45.0F, -60.0F));
				case "level" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash180", 0.0F, -0.1F, 0.0F, 0.0F, 0.0F, -5.0F));
				case "level_left" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash180", 0.0F, -0.1F, 0.0F, 0.0F, 0.0F, 175.0F));
				case "rising" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash90", 0.0F, -0.1F, 0.0F, 0.0F, 45.0F, 100.0F));
				case "cross" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash90", -0.15F, -0.1F, 0.0F, 0.0F, 45.0F, -60.0F),
					new net.bettercombat.api.fx.ParticlePlacement("slash90", 0.15F, -0.1F, 0.0F, 0.0F, 45.0F, 60.0F));
				case "sweep" -> java.util.List.of(
					new net.bettercombat.api.fx.ParticlePlacement("slash180", 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -5.0F),
					new net.bettercombat.api.fx.ParticlePlacement("slash180", 0.0F, -0.25F, 0.0F, 0.0F, 0.0F, -5.0F));
				// (2026-12-17, Andy's claw picks) three thin parallel streaks for a claw's rakes (combat.Claws); six for the double rake
				case "rake" -> streaks("slash90", 0.0F, 45.0F, -60.0F);
				case "rake_level" -> streaks("slash180", 0.0F, 0.0F, -5.0F);
				case "rake_level_left" -> streaks("slash180", 0.0F, 0.0F, 175.0F);
				case "rake_rising" -> streaks("slash90", 0.0F, 45.0F, 100.0F);
				case "rake_double" -> {
					java.util.List<net.bettercombat.api.fx.ParticlePlacement> both = new java.util.ArrayList<>(streaks("slash90", -0.15F, 45.0F, -60.0F));
					both.addAll(streaks("slash90", 0.15F, 45.0F, 60.0F));
					yield both;
				}
				default -> java.util.List.of();
			};
			return smear.isEmpty() ? net.bettercombat.network.Packets.SwingParticles.EMPTY
				: new net.bettercombat.network.Packets.SwingParticles(smear, STEEL);
		}

		/** A claw's three parallel streaks of {@code type}, {@code x} to the side, as {@code combo_claw.json} lists them. */
		static java.util.List<net.bettercombat.api.fx.ParticlePlacement> streaks(String type, float x, float pitch, float roll) {
			return java.util.List.of(
				new net.bettercombat.api.fx.ParticlePlacement(type, x - 0.07F, -0.135F, 0.0F, 0.0F, pitch, roll),
				new net.bettercombat.api.fx.ParticlePlacement(type, x, -0.1F, 0.0F, 0.0F, pitch, roll),
				new net.bettercombat.api.fx.ParticlePlacement(type, x + 0.07F, -0.065F, 0.0F, 0.0F, pitch, roll));
		}

		/** A thin steel-grey smear, no glow (Andy's pick), for swings no attack lists. */
		static final net.bettercombat.api.fx.TrailAppearance STEEL = new net.bettercombat.api.fx.TrailAppearance(
			new net.bettercombat.api.fx.TrailAppearance.Part(3368932020L, false), new net.bettercombat.api.fx.TrailAppearance.Part(2324732544L, false));

		static void shadow(ServerPlayer player, String animation, boolean mirrored, int impact) {
			float upswing = 1.0F / 2.0F;
			float length = impact / upswing;
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				mirrored ? net.bettercombat.logic.AnimatedHand.OFF_HAND : net.bettercombat.logic.AnimatedHand.MAIN_HAND, animation, length, upswing,
				0.0F, impact, net.bettercombat.network.Packets.SwingParticles.EMPTY);
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, false, length, upswing, mirrored, 0.0F));
			}
		}

		static void claw(ServerPlayer player, String animation, boolean offHand, int impact, double range) {
			float upswing = 1.0F / 2.0F;
			float length = impact / upswing;
			boolean both = animation.equals(com.jaymospowers.combat.Claws.DOUBLE) || animation.equals(com.jaymospowers.combat.Claws.LUNGE);
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				both ? net.bettercombat.logic.AnimatedHand.TWO_HANDED : offHand ? net.bettercombat.logic.AnimatedHand.OFF_HAND
					: net.bettercombat.logic.AnimatedHand.MAIN_HAND, animation, length, upswing, (float)range, impact,
				smear(com.jaymospowers.combat.Claws.shape(animation)));
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, both, length, upswing, offHand && !both, (float)range));
			}
		}

		static void play(ServerPlayer player, String animation, int impact, double range) {
			float upswing = 1.0F / 2.0F;
			float length = impact / upswing;
			com.jaymospowers.combat.IncomingBlows.swing(player, impact, range, animation, false);
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				net.bettercombat.logic.AnimatedHand.TWO_HANDED, animation, length, upswing, (float)range, impact,
				net.bettercombat.network.Packets.SwingParticles.EMPTY);
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, true, length, upswing, false, (float)range));
			}
		}

		/** Where each player's light blows stand in their weapon's attacks. */
		private static final Map<UUID, Integer> STEP = new HashMap<>();
		/** Each player's blows with a pair in hand: every other one is the off hand's. */
		private static final Map<UUID, Integer> OFF_TURN = new HashMap<>();
		/** Where a technique from the bind peaks in its clip ({@code tools/gen_weapon_stances.py}: about 0.4 s of 1 s). */
		static final float TECHNIQUE_PEAK = 0.4F;

		/**
		 * Our combos ({@code tools/combat_animations.py}) whose attacks added for string picks come after the finisher: a saved
		 * pick is an attack's place in the list ({@code combat.StringPicks}), so new attacks go on the end and every old place
		 * keeps its attack. Each entry is the finisher's animation, then the animations of the attacks after it, in order:
		 * the axe, broadsword, claymore, cleaver and hatchet, dagger, mace, saber, sword, war axe and war scythe.
		 */
		private static final java.util.List<java.util.List<String>> PICKS_AFTER_FINISHER = java.util.List.of(
			java.util.List.of("jaymospowers:axe_flip_chop", "bettercombat:one_handed_uppercut_right"),
			java.util.List.of("bettercombat:one_handed_slam", "jaymospowers:pommel_strike"),
			java.util.List.of("jaymospowers:fiery_greatblade_two_handed_slam_heavy", "jaymospowers:fiery_greatblade_two_handed_rising_cut"),
			java.util.List.of("bettercombat:one_handed_slam", "jaymospowers:backhand_cut"),
			java.util.List.of("bettercombat:dual_handed_stab", "bettercombat:one_handed_slash_switch_blade_right"),
			java.util.List.of("bettercombat:one_handed_slam", "bettercombat:one_handed_slash_horizontal_left"),
			java.util.List.of("bettercombat:one_handed_stab", "bettercombat:one_handed_uppercut_right", "jaymospowers:pommel_strike"),
			java.util.List.of("jaymospowers:sword_whirl", "jaymospowers:pommel_strike"),
			java.util.List.of("bettercombat:two_handed_spin", "jaymospowers:rising_cut"),
			java.util.List.of("jaymospowers:polearm_whirl", "jaymospowers:overhead_chop"));

		/**
		 * Where the default string's finisher stands in {@code attacks}: the last attack, unless they end with one of
		 * {@link #PICKS_AFTER_FINISHER}, where it's that entry's first.
		 */
		static int finisher(net.bettercombat.api.WeaponAttributes.Attack[] attacks) {
			// (a set's string, combat.HammerSet: its own finisher, whatever follows it)
			for (int i = 0; i < attacks.length; i++) {
				if (attacks[i] != null && com.jaymospowers.combat.HammerSet.finisher(attacks[i].animation())) {
					return i;
				}
			}
			for (java.util.List<String> tail : PICKS_AFTER_FINISHER) {
				int at = attacks.length - tail.size();
				if (at < 0) {
					continue;
				}
				boolean match = true;
				for (int i = 0; i < tail.size() && match; i++) {
					match = attacks[at + i] != null && tail.get(i).equals(attacks[at + i].animation());
				}
				if (match) {
					return at;
				}
			}
			return attacks.length - 1;
		}
	}
}
