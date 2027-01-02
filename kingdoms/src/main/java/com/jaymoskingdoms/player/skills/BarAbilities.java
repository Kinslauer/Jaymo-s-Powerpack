package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Absorption;
import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.AshRot;
import com.jaymoskingdoms.BloodBlasts;
import com.jaymoskingdoms.BloodTouch;
import com.jaymoskingdoms.BruteRite;
import com.jaymoskingdoms.Cantrips;
import com.jaymoskingdoms.Counterspell;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.ElementSpells;
import com.jaymoskingdoms.Familiars;
import com.jaymoskingdoms.FireVolleys;
import com.jaymoskingdoms.ForbiddenArts;
import com.jaymoskingdoms.GreenArts;
import com.jaymoskingdoms.Hemomancy;
import com.jaymoskingdoms.HeritageWheel;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.MageSchools;
import com.jaymoskingdoms.MagicMenu;
import com.jaymoskingdoms.Necromancy;
import com.jaymoskingdoms.NewSpells;
import com.jaymoskingdoms.Restoration;
import com.jaymoskingdoms.Rituals;
import com.jaymoskingdoms.SizeArts;
import com.jaymoskingdoms.SoulArts;
import com.jaymoskingdoms.Spellcraft;
import com.jaymoskingdoms.StormArts;
import com.jaymoskingdoms.SunArts;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.ValorKings;
import com.jaymoskingdoms.ValorWings;
import com.jaymoskingdoms.WildShapes;
import com.jaymoskingdoms.WoodWalk;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.ShieldThrow;
import com.jaymoskingdoms.fight.combat.Shoves;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.night.undead.ReaperGifts;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.night.werewolves.WerewolfPlayers;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.spirits.ReaperStand;
import com.jaymoskingdoms.spirits.SpiritStance;
import com.jaymoskingdoms.spirits.Spirits;
import com.jaymoskingdoms.world.hunters.HunterBlades;
import com.jaymoskingdoms.world.hunters.HunterSenses;
import com.jaymoskingdoms.world.hunters.HunterSigns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Every ability by itself, for the skill bar (Andy, 2026-12-31: "Is J the only way to use sorcery? All player abilities from
 * classes heritage or otherwise should be able to put on the skillbar"). One key often hides several things: J is a
 * Sorcerer's sigil, their Imbue, their absorbing, their barrage and their element's own keys. Here each of them is an entry
 * of its own, named {@code key_<id>} on the bar like the whole keys ({@code forms/FormSkills}), so it starts hidden and the
 * player adds the ones they want on the Skill Bar page. The keys go on working as they did.
 * <ul>
 * <li>An entry with something to do is worked here on the server: the client says when its bar key goes down and up
 * ({@link Use}), so an art that lasts as long as it is held does so from the bar too.</li>
 * <li>An entry that names a key ({@link #mapping}) is worked on the client, which holds that key for as long as the bar key is
 * held ({@code client/forms/BarKeyDrive}).</li>
 * </ul>
 * Whose each is, is looked at every {@link #EVERY} ticks on the server alone, and the list is sent to its own player only when
 * it has changed ({@link #MINE}), so the bar's own per-tick check just reads a list.
 */
public final class BarAbilities {
	/** How often (ticks) each player's abilities are looked at again. */
	static final int EVERY = 20;
	/** The longest an ability's id is, and the longest hold that is counted (ticks). */
	static final int ID_LENGTH = 64, HELD_MOST = 20 * 60;

	/** The entries {@code player} could put on their bar now, without {@code key_}. Not saved: looked at again when they join. */
	public static final AttachmentType<List<String>> MINE = AttachmentRegistry.create(JaymosKingdoms.id("bar_abilities"),
		builder -> builder.copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/** Player → server: ability {@code id}'s bar key went down, or up. */
	public record Use(String id, boolean down) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosKingdoms.id("bar_ability"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeUtf(p.id, ID_LENGTH);
				buf.writeBoolean(p.down);
			}, buf -> new Use(buf.readUtf(ID_LENGTH), buf.readBoolean()));

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	/** What an ability does as its bar key goes down ({@code held} 0) and up again ({@code held}: the ticks it was down). */
	private interface Act {
		void go(ServerPlayer player, boolean down, int held);
	}

	/** One ability: whose it is, and what it does, or the key the client holds for it. */
	private record Ability(Predicate<ServerPlayer> theirs, @Nullable Act act, @Nullable String mapping) {
	}

	/** Many abilities of one kind, {@code prefix} and a name: all there could be, the ones a player has, and what one does. */
	private record Family(String prefix, Supplier<List<String>> all, Function<ServerPlayer, List<String>> theirs, FamilyAct act) {
	}

	private interface FamilyAct {
		void go(ServerPlayer player, String name, boolean down, int held);
	}

	private static final Map<String, Ability> ABILITIES = new LinkedHashMap<>();
	private static final List<Family> FAMILIES = new ArrayList<>();
	/** The abilities each player's bar holds down now, and since when (game time). */
	private static final Map<UUID, Map<String, Long>> PRESSED = new HashMap<>();

	private BarAbilities() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player(), payload.id(), payload.down()));
		ServerTickEvents.END_SERVER_TICK.register(BarAbilities::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PRESSED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PRESSED.clear());
		sorcerer();
		classes();
		arts();
		spirit();
		others();
		families();
	}

	// ---- reading ---------------------------------------------------------------------------------------------------------------

	/** The entries {@code player} could put on their bar, either side ({@code forms/FormSkills} adds {@code key_}). */
	public static List<String> of(Player player) {
		return player.getAttachedOrElse(MINE, List.of());
	}

	/** The key mapping the client holds for {@code id}, or null when it is worked here or isn't an ability. */
	public static @Nullable String mapping(String id) {
		Ability a = ABILITIES.get(id);
		return a == null ? null : a.mapping;
	}

	/** Whether {@code id} is an ability the server works ({@link Use}). */
	public static boolean ours(String id) {
		Ability a = ABILITIES.get(id);
		return a != null ? a.act != null : family(id) != null;
	}

	/** Every ability there could be, whoever's: each has a spell, an icon and a name (the game tests look). */
	public static List<String> all() {
		Set<String> out = new LinkedHashSet<>(ABILITIES.keySet());
		for (Family f : FAMILIES) {
			f.all.get().forEach(name -> out.add(f.prefix + name));
		}
		return List.copyOf(out);
	}

	/** The abilities that are {@code player}'s now, in order. */
	public static List<String> theirs(ServerPlayer player) {
		List<String> out = new ArrayList<>();
		ABILITIES.forEach((id, a) -> {
			if (a.theirs.test(player)) {
				out.add(id);
			}
		});
		for (Family f : FAMILIES) {
			f.theirs.apply(player).forEach(name -> out.add(f.prefix + name));
		}
		return List.copyOf(out);
	}

	private static @Nullable Family family(String id) {
		for (Family f : FAMILIES) {
			if (id.startsWith(f.prefix)) {
				return f;
			}
		}
		return null;
	}

	private static boolean has(ServerPlayer player, String id) {
		Ability a = ABILITIES.get(id);
		if (a != null) {
			return a.theirs.test(player);
		}
		Family f = family(id);
		return f != null && f.theirs.apply(player).contains(id.substring(f.prefix.length()));
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((player.tickCount + player.getId()) % EVERY == 0) {
				refresh(player);
			}
		}
	}

	/** Looks at whose each ability is, and tells the player when that has changed. */
	public static void refresh(ServerPlayer player) {
		List<String> now = theirs(player);
		if (!now.equals(of(player))) {
			player.setAttached(MINE, now);
		}
	}

	// ---- working one -------------------------------------------------------------------------------------------------------------

	/** Ability {@code id}'s bar key went down or up: the server checks it is theirs, then does it. */
	public static void use(ServerPlayer player, String id, boolean down) {
		Map<String, Long> pressed = PRESSED.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
		long now = player.level().getGameTime();
		if (down) {
			if (pressed.containsKey(id) || !ours(id) || !player.isAlive() || player.isSpectator() || !has(player, id)) {
				return;
			}
			pressed.put(id, now);
			go(player, id, true, 0);
			return;
		}
		Long from = pressed.remove(id);
		if (from != null) {
			go(player, id, false, (int) Math.clamp(now - from, 0L, HELD_MOST));
		}
	}

	private static void go(ServerPlayer player, String id, boolean down, int held) {
		Ability a = ABILITIES.get(id);
		if (a != null) {
			if (a.act != null) {
				a.act.go(player, down, held);
			}
			return;
		}
		Family f = family(id);
		if (f != null) {
			f.act.go(player, id.substring(f.prefix.length()), down, held);
		}
	}

	/** An ability done on the press. */
	private static void press(String id, Predicate<ServerPlayer> theirs, Consumer<ServerPlayer> act) {
		ABILITIES.put(id, new Ability(theirs, (player, down, held) -> {
			if (down) {
				act.accept(player);
			}
		}, null));
	}

	/** An ability that lasts as long as its key is held: {@code act} told of the press and of the letting go. */
	private static void hold(String id, Predicate<ServerPlayer> theirs, java.util.function.BiConsumer<ServerPlayer, Boolean> act) {
		ABILITIES.put(id, new Ability(theirs, (player, down, held) -> act.accept(player, down), null));
	}

	/** An ability done as its key is let go, by how long it was held. */
	private static void letGo(String id, Predicate<ServerPlayer> theirs, java.util.function.ObjIntConsumer<ServerPlayer> act) {
		ABILITIES.put(id, new Ability(theirs, (player, down, held) -> {
			if (!down && player.isAlive()) {
				act.accept(player, held);
			}
		}, null));
	}

	/** An ability with a key of its own, which the client holds. */
	private static void key(String id, String mapping, Predicate<ServerPlayer> theirs) {
		ABILITIES.put(id, new Ability(theirs, null, "key.jaymoskingdoms." + mapping));
	}

	/** A grey word above the hotbar: why nothing happened. */
	private static void say(ServerPlayer player, String key) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms." + key).withStyle(ChatFormatting.GRAY));
	}

	// ---- a Sorcerer's (the class key) --------------------------------------------------------------------------------------------

	private static Predicate<ServerPlayer> element(Predicate<String> which) {
		return player -> {
			String element = Spellcraft.element(player);
			return !element.isEmpty() && which.test(element) && (!ForbiddenArts.forbidden(element) || TreeLocks.has(player, TreeLocks.Lock.FORBIDDEN));
		};
	}

	/** The same, once Absorbing is learned: the element's workings come with it. */
	private static Predicate<ServerPlayer> working(String element) {
		return element(element::equals).and(player -> TreeLocks.has(player, TreeLocks.Lock.SORCERY));
	}

	/** A Sorcerer's ability, after what the class key asks first ({@link Spellcraft#barElement}). */
	private static Consumer<ServerPlayer> cast(boolean working, java.util.function.BiConsumer<ServerPlayer, ServerLevel> act) {
		return player -> {
			if (Spellcraft.barElement(player, working) != null && player.level() instanceof ServerLevel level) {
				act.accept(player, level);
			}
		};
	}

	private static void sorcerer() {
		Predicate<ServerPlayer> sigils = element(e -> !e.equals("restoration"));
		Predicate<ServerPlayer> absorbs = player -> Absorption.absorber(player) && TreeLocks.has(player, TreeLocks.Lock.SORCERY);
		press("sigil", sigils, player -> Spellcraft.barSigil(player, false));
		press("ward_sigil", sigils.and(player -> ClassTrees.has(player, Sigils.WARD) > 0), player -> Spellcraft.barSigil(player, true));
		press("flame_volley", element("fire"::equals).and(player -> FireVolleys.has(player, FireVolleys.VOLLEY)), cast(false, (player, level) -> {
			if (!FireVolleys.tap(player, level)) {
				say(player, "bar.wait");
			}
		}));
		press("imbue", element(e -> !e.equals("death") && !e.equals("restoration")).and(player -> ClassTrees.has(player, Sigils.IMBUE) > 0),
			cast(false, (player, level) -> Spellcraft.holdImbue(player)));
		hold("absorb", absorbs, (player, down) -> Absorption.barHold(player, false, down));
		hold("barrage", absorbs, (player, down) -> Absorption.barHold(player, true, down));
		hold("draw_blood", Hemomancy::bloodMage, (player, down) -> BloodBlasts.barHold(player, false, down));
		hold("blood_barrage", Hemomancy::bloodMage, (player, down) -> BloodBlasts.barHold(player, true, down));
		press("storm_ring", working("lightning"), cast(true, StormArts::ring));
		press("bolt_step", working("lightning"), cast(true, (player, level) -> {
			if (Knowledge.has(player, Knowledge.HIGHER_ARTS)) {
				StormArts.step(player, level);
			} else {
				Knowledge.refuse(player, Knowledge.HIGHER_ARTS);
			}
		}));
		press("raise_dead", element("death"::equals), cast(false, Necromancy::tapKey));
		press("reap", working("death"), cast(true, Necromancy::reapKey));
		press("blood_grip", working("blood"), cast(true, Hemomancy::gripKey));
		press("hemorrhage", working("blood"), cast(true, (player, level) -> Hemomancy.work(player, level, null)));
		press("brute_rite", working("blood").and(BruteRite::known), cast(true, (player, level) -> {
			if (!BruteRite.key(player, level)) {
				say(player, "bar.no_captive");
			}
		}));
		for (String what : List.of("mend", "renewal", "rekindle")) {
			press(what, element("restoration"::equals), cast(false, (player, level) -> Restoration.one(player, level, what)));
		}
		press("counterspell", player -> MagicMenu.hasMagic(player) && NewSpells.knows(player, "counterspell"), player -> {
			if (player.level() instanceof ServerLevel level && !Counterspell.key(player, level)) {
				say(player, "magic.nothing_to_counter");
			}
		});
	}

	// ---- the other classes (the class key) ------------------------------------------------------------------------------------------

	private static Predicate<ServerPlayer> of(PlayerClass cls) {
		return player -> Classes.is(player, cls);
	}

	private static Predicate<ServerPlayer> of(PlayerClass cls, String perk) {
		return player -> Classes.is(player, cls) && ClassTrees.has(player, perk) > 0;
	}

	/** The class key as {@code cls} answers it, plain or ({@code sneak}) with sneak. */
	private static Consumer<ServerPlayer> answer(PlayerClass cls, boolean sneak) {
		return player -> {
			if (!ElementSpells.lanceKey(player)) {
				Abilities.answer(player, cls, sneak);
			}
		};
	}

	private static void classes() {
		press("bless", of(PlayerClass.CLERIC, Litany.BLESS), answer(PlayerClass.CLERIC, false));
		press("sanctify", of(PlayerClass.CLERIC, Litany.SANCTIFY), answer(PlayerClass.CLERIC, true));
		press("colossus", player -> Classes.both(player).stream().anyMatch(cls -> com.jaymoskingdoms.colossus.Colossi.callable(player, cls)), player -> {
			for (PlayerClass cls : Classes.both(player)) {
				if (com.jaymoskingdoms.colossus.Colossi.call(player, cls)) {
					return;
				}
			}
		});
		press("wild_shape", of(PlayerClass.DRUID), answer(PlayerClass.DRUID, false));
		press("next_shape", of(PlayerClass.DRUID), player -> {
			if (Druids.shaped(player)) {
				ArtKeys.refuse(player, "own_shape");
			} else {
				Druids.key(player, true);
			}
		});
		press("barkskin", of(PlayerClass.DRUID).and(player -> WildShapes.has(player, WildShapes.BARK)), Druids::held);
		press("stunning_blow", of(PlayerClass.MONK), answer(PlayerClass.MONK, false));
		press("flurry", of(PlayerClass.MONK), answer(PlayerClass.MONK, true));
		press("lay_on_hands", of(PlayerClass.PALADIN), answer(PlayerClass.PALADIN, false));
		press("smite", of(PlayerClass.PALADIN), answer(PlayerClass.PALADIN, true));
		press("track", of(PlayerClass.RANGER), answer(PlayerClass.RANGER, false));
		press("claim_land", of(PlayerClass.RANGER), answer(PlayerClass.RANGER, true));
		press("hunter_track", of(PlayerClass.HUNTER), answer(PlayerClass.HUNTER, false));
		hold("hunter_senses", of(PlayerClass.HUNTER), HunterSenses::sense);
		press("swap_blades", of(PlayerClass.HUNTER), HunterBlades::swap);
		press("pact_bolt", of(PlayerClass.WARLOCK, PactArts.BOLT), player -> {
			if (Warlocks.pact(player).owing()) {
				say(player, "bar.owing");
			} else {
				PactArts.bolt(player);
			}
		});
		// (with nothing owed the plain key is the bolt: this one says how the pact stands instead)
		press("settle_debt", of(PlayerClass.WARLOCK), player -> Warlocks.key(player, !Warlocks.pact(player).owing()));
		press("renege", of(PlayerClass.WARLOCK, PactArts.RENEGE), answer(PlayerClass.WARLOCK, true));
		press("notebook", of(PlayerClass.TINKERER), answer(PlayerClass.TINKERER, false));
		press("siege_mark", of(PlayerClass.TINKERER, SiegeMark.NODE), player -> {
			if (!SiegeMark.key(player)) {
				say(player, "bar.no_shell");
			}
		});
		press("field_kit", player -> (Classes.is(player, PlayerClass.TINKERER) || Classes.is(player, PlayerClass.MARKSMAN)) && ClassTrees.has(player, Workshop.KIT) > 0,
			player -> Workshop.key(player, true));
		press("reforge", of(PlayerClass.ARTIFICER), answer(PlayerClass.ARTIFICER, false));
		press("infuse", of(PlayerClass.ARTIFICER), answer(PlayerClass.ARTIFICER, true));
		press("perfect_form", of(PlayerClass.WARLORD, Discipline.PERFECT_FORM), player -> Discipline.key(player, false));
		press("inspiring_word", of(PlayerClass.WARLORD, ClassFeatures.WL_INSPIRE), player -> {
			if (!ClassFeatures.inspire(player)) {
				say(player, "bar.no_ally");
			}
		});
		press("action_surge", of(PlayerClass.WARLORD, ClassFeatures.WL_SURGE), ClassFeatures::surge);
		press("rampage", of(PlayerClass.BRUTE, Fury.RAMPAGE), answer(PlayerClass.BRUTE, false));
		press("spur", of(PlayerClass.RIDER), answer(PlayerClass.RIDER, false));
	}

	// ---- the art keys and the rot ---------------------------------------------------------------------------------------------------

	private static Consumer<ServerPlayer> art(java.util.function.BiConsumer<ServerPlayer, ArtKeys.Gesture> key, ArtKeys.Gesture gesture) {
		return player -> {
			if (ArtKeys.able(player)) {
				key.accept(player, gesture);
			}
		};
	}

	/** One of the Druid's own-shape arts ({@link GreenArts#one}). */
	private static void green(String id, String perk) {
		press(id, of(PlayerClass.DRUID, perk), player -> {
			if (ArtKeys.able(player)) {
				GreenArts.one(player, id.substring("wild_".length()));
			}
		});
	}

	private static void ray(ServerPlayer player, boolean grow) {
		if (!ArtKeys.able(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (Druids.shaped(player) || SizeArts.size(player) != SizeArts.NATURAL) {
			ArtKeys.refuse(player, "own_shape");
			return;
		}
		SizeArts.ray(player, level, grow);
	}

	private static void arts() {
		Predicate<ServerPlayer> reaper = Reaper::has;
		press("soul_wisps", reaper, art(SoulArts::key, ArtKeys.Gesture.TAP));
		press("soul_brand", reaper, art(SoulArts::key, ArtKeys.Gesture.SNEAK));
		press("soul_chain", reaper, art(SoulArts::key, ArtKeys.Gesture.SPRINT));
		hold("soul_drift", reaper, (player, down) -> ArtKeys.barHold(player, ArtKeys.SOUL, down));
		press("soul_scythe", reaper, art(SoulArts::key, ArtKeys.Gesture.SNEAK_HOLD));

		green("wild_vine", GreenArts.GREEN);
		green("wild_drain", GreenArts.GREEN);
		green("wild_hook", GreenArts.GREEN);
		green("wild_patch", GreenArts.BLOOM);
		green("wild_cocoon", GreenArts.BLOOM);
		press("shrink_ray", of(PlayerClass.DRUID, SizeArts.RAY), player -> ray(player, false));
		press("grow_ray", of(PlayerClass.DRUID, SizeArts.RAY), player -> ray(player, true));
		Predicate<ServerPlayer> sizes = of(PlayerClass.DRUID, SizeArts.SIZES);
		press("size_up", sizes, art(SizeArts::key, ArtKeys.Gesture.TAP));
		press("size_down", sizes, art(SizeArts::key, ArtKeys.Gesture.SNEAK));
		press("size_stomp", sizes, art(SizeArts::key, ArtKeys.Gesture.SPRINT));
		press("size_grab", sizes, art(SizeArts::key, ArtKeys.Gesture.HOLD));
		press("wood_walk", of(PlayerClass.DRUID).and(player -> player.isCreative() || WildShapes.has(player, WoodWalk.KEY)), player -> {
			if (ArtKeys.able(player)) {
				WoodWalk.cast(player);
			}
		});

		Predicate<ServerPlayer> sun = SunArts::holds;
		press("sun_orb", sun, art(SunArts::key, ArtKeys.Gesture.TAP));
		press("sun_pillar", sun, art(SunArts::key, ArtKeys.Gesture.SNEAK));
		press("sun_pin", sun, art(SunArts::key, ArtKeys.Gesture.SPRINT));
		press("sun_own", sun, art(SunArts::key, ArtKeys.Gesture.HOLD));
		press("sun_axe", sun, art(SunArts::key, ArtKeys.Gesture.SNEAK_HOLD));

		for (int i = 0; i < AshRot.ARTS.size(); i++) {
			int which = i;
			press("rot_" + AshRot.ARTS.get(i), player -> AshRot.has(player, which), player -> AshRot.one(player, which));
		}
	}

	// ---- the mana spirit and the Reaper (the spirit key) ------------------------------------------------------------------------------

	private static void spirit() {
		Predicate<ServerPlayer> keeper = player -> Spirits.state(player) != null, reaper = Reaper::has;
		key("spirit", "spirit", keeper.or(reaper));
		press("spirit_call", keeper, player -> Spirits.bar(player, Spirits.out(player) ? Spirits.DISMISS : Spirits.SUMMON, 0, false));
		press("spirit_next", keeper, player -> Spirits.bar(player, Spirits.NEXT, 0, true));
		letGo("spirit_cast", keeper, (player, held) -> Spirits.bar(player, Spirits.out(player) ? Spirits.CAST : Spirits.SUMMON, held, false));
		String[] stances = {"command", "guard", "ready", "work"};
		for (int i = 0; i < stances.length; i++) {
			int stance = i;
			press("stance_" + stances[i], player -> SpiritStance.offered(player, stance), player -> Spirits.bar(player, Spirits.SET_STANCE, stance, false));
		}
		press("alarm_thread", player -> Spirits.state(player) != null && Spirits.state(player).kind() == Spirits.THESSALY,
			player -> Spirits.bar(player, Spirits.THREAD, 0, false));
		letGo("reaper_hand", reaper, (player, held) -> Spirits.bar(player, Spirits.SUMMON, held, false));
		press("reaper_harvest", reaper, player -> Spirits.bar(player, Spirits.SUMMON, 0, true));
		press("reaper_ground", ReaperStand::groundOffered, player -> Spirits.bar(player, Spirits.GROUND, 0, false));
		// what it has taken from the dead
		for (String gift : List.of(ReaperGifts.RUSH, ReaperGifts.THROW, ReaperGifts.SHADE, ReaperGifts.RISEN, ReaperGifts.GIANT, ReaperGifts.HOUR)) {
			press("reaper_" + gift, player -> ReaperGifts.offered(player, gift), player -> ReaperGifts.use(player, gift));
		}
		hold("reaper_hands", player -> ReaperGifts.offered(player, ReaperGifts.HANDS), ReaperGifts::hands);
	}

	// ---- the rest: each with a key of its own today, or only a screen ------------------------------------------------------------------

	private static void others() {
		press("werewolf_change", player -> player.getAttached(Lycans.CURSE) != null, WerewolfPlayers::shift);
		Predicate<ServerPlayer> werewolf = player -> {
			NightGifts.Gift gift = NightGifts.gift(player);
			return gift != null && (gift.kind() == NightGifts.WEREWOLF || gift.kind() == NightGifts.WOLFBLOOD);
		};
		key("werewolf_leap", "night_dash", werewolf);
		key("werewolf_howl", "night_pound", werewolf);

		press("charge", player -> CombatArts.knows(player, false), player -> combatArt(player, false));
		press("war_cry", player -> CombatArts.knows(player, true), player -> combatArt(player, true));
		press("shield_throw", player -> Skills.rank(player, Skills.Perk.SHIELD_THROW) > 0, player -> {
			if (ShieldThrow.wanted(player) && player.level() instanceof ServerLevel level) {
				CombatArts.comboClashGiveWay(player);
				ShieldThrow.use(level, player);
			} else {
				say(player, "bar.no_shield");
			}
		});
		press("shove", player -> TreeLocks.has(player, TreeLocks.Lock.SHOVE), Shoves::press);

		press("valor_coat", Valor::has, player -> Valor.use(player, 0));
		press("valor_kings", valor(ValorKings::open), player -> Valor.use(player, 1));
		press("valor_wings", valor(ValorWings::canFly), player -> Valor.use(player, 2));

		String[] signs = {"shove", "flame", "ward", "glyph", "charm"};
		for (int i = 0; i < signs.length; i++) {
			int which = i;
			// (its own key, for a tap and the strong sign on the hold)
			key("sign_" + signs[i], "sign_" + signs[i], player -> HunterSigns.knows(player, which));
		}
		press("familiar_send", Familiars::has, Familiars::send);
		hold("familiar_eyes", Familiars::has, Familiars::eyes);
		press("ember_touch", player -> BloodTouch.EMBER.equals(BloodTouch.of(player)), BloodTouch::cast);
		press("frost_touch", player -> BloodTouch.FROST.equals(BloodTouch.of(player)), BloodTouch::cast);
		key("boon", "boon", player -> Patrons.of(player) != null);
		key("medallion", "medallion", of(PlayerClass.CLERIC));
		key("magic", "magic", MagicMenu::hasMagic);
	}

	private static Predicate<ServerPlayer> valor(Predicate<Valor.Data> with) {
		return player -> {
			Valor.Data data = Valor.of(player);
			return data != null && with.test(data);
		};
	}

	/** War Cry or Charge, as the Combat Art key throws it (a string cut short for it). */
	private static void combatArt(ServerPlayer player, boolean cry) {
		CombatArts.comboClashGiveWay(player);
		CombatArts.art(player, cry);
	}

	// ---- the many of a kind ----------------------------------------------------------------------------------------------------------

	/** Something done on the press, for a {@link Family}. */
	private static FamilyAct pressed(java.util.function.BiConsumer<ServerPlayer, String> act) {
		return (player, name, down, held) -> {
			if (down) {
				act.accept(player, name);
			}
		};
	}

	private static void families() {
		// the blood's own moves, each tile of the ] wheel's Heritage ring
		FAMILIES.add(new Family("heritage_", () -> HeritageWheel.ALL, HeritageWheel::entries, pressed(HeritageWheel::use)));
		// every spell kept: a Sorcerer's by themselves, a staff caster's through the staff or focus in hand
		FAMILIES.add(new Family("spell_", BarAbilities::everySpell, Spellcraft::barSpells, pressed(Spellcraft::barSpell)));
		// (a whisper is typed, so it stays on the Magic screen)
		List<String> cantrips = Cantrips.IDS.stream().filter(id -> !id.equals("whisper")).toList();
		FAMILIES.add(new Family("cantrip_", () -> cantrips, player -> Cantrips.caster(player) ? cantrips : List.of(), pressed((player, name) -> {
			if (player.level() instanceof ServerLevel level) {
				Cantrips.cast(name, level, player, "");
			}
		})));
		FAMILIES.add(new Family("ritual_", BarAbilities::everyRitual,
			player -> Cantrips.caster(player) || FeatsMagic.ritualist(player) ? Rituals.known(player) : List.of(), pressed(Rituals::begin)));
		// a spirit's moves, each by itself: with the spirit away, the press calls it
		FAMILIES.add(new Family("move_", Spirits::everyMove, Spirits::barMoves, (player, name, down, held) -> {
			if (!down && player.isAlive()) {
				Spirits.barMove(player, name, held);
			}
		}));
	}

	private static List<String> everySpell() {
		Set<String> out = new LinkedHashSet<>(Arcana.allSpells());
		out.addAll(ElementSpells.IDS);
		out.add(ElementSpells.DEEPBORE);
		out.addAll(MageSchools.ids());
		return List.copyOf(out);
	}

	private static List<String> everyRitual() {
		List<String> out = new ArrayList<>(NewSpells.IDS.stream().filter(NewSpells.RITUALS::contains).toList());
		out.add(NewSpells.CALL_FAMILIAR);
		return out;
	}
}
