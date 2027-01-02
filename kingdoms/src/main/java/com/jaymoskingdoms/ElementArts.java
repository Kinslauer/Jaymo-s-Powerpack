package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassCasters;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.combat.Nets;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.TreeLocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Sorcerer's element arts for water, earth and air (RPG classes patch 7, rows E1 to E18; Andy: "mostly the water magic,
 * but the rest of our ellements need this"). Eighteen spells, each cast the three ways {@link SorceryPicks}' are:
 * <ul>
 * <li>on the Spell Engine skill bar ({@code jaymoskingdoms:sorc_<spell>}, {@code forms/FormSkills}), for a Sorcerer of its
 * element once they have grown to the art's Sorcerer level ({@link #ARTS}): the Sorcerer is born to it, not taught (the plan's
 * ruling 3), so the arts open with the class level, not from a book;</li>
 * <li>as a scroll or staff spell ({@link Arcana#cast}): a Mage learns it from its scroll and casts it from a staff, and anyone
 * may read the scroll once; only a Sorcerer of the element casts it bare;</li>
 * <li>on sneak and a tap of {@code J}, where the element has room: water's, earth's and air's sneak-tap was only the sigil again
 * (unless Ward Sigil took it), so it casts the element's quick art ({@link #KEY_ART}: Spring Burst, Stone Skin, Updraft).
 * Sneak and {@code J} held stays the element's working ({@link SorceryPicks}).</li>
 * </ul>
 * The spells themselves are {@link WaterArts}, {@link EarthArts} and {@link AirArts}. Held ones (the spray, the jet, the rain
 * cloud, the stone skin, the ring, the quake, the golem, the cyclone) are held with {@link Concentration}. An element staff or
 * wand ({@link ElementStaves}) is a focus that casts these harder, and holds one spell of its own; the Avatar perk
 * ({@link Avatar}) wakes an echo of the element from a spell that lands.
 */
public final class ElementArts {
	public static final String BUBBLE_SPRAY = "bubble_spray", WATER_ORBS = "water_orbs", SPRING_BURST = "spring_burst", PRESSURE_JET = "pressure_jet",
		RAIN_CLOUD = "rain_cloud", TIDAL_WAVE = "tidal_wave", WATER_WHIP = "water_whip", BUBBLE_WARD = "bubble_ward",
		WATER_TORRENT = "water_torrent", FOCUS_HEAL = "focus_heal", HEALING_CLOUD = "healing_cloud";
	public static final String STONE_SKIN = "stone_skin", IMPALE = "stone_spike", STONE_RING = "stone_ring", SHATTER_STONE = "shatter_stone",
		EARTHQUAKE = "earthquake", EARTH_GOLEM = "earth_golem";
	public static final String UPDRAFT = "updraft", TWISTER = "twister", CYCLONE = "cyclone", AIR_BLADES = "air_blades",
		GUIDING_WINDS = "guiding_winds";

	/**
	 * One art: its element, the Sorcerer level it opens at on the bar and the key, the key's wait (ticks; a staff's spell
	 * waits the same), its mana, and what it is for ({@link Mana}'s intent).
	 */
	record Art(String element, int level, int ticks, float mana, int intent) {
	}

	/** The eighteen, in the order they open for each element. */
	static final Map<String, Art> ARTS = new LinkedHashMap<>();

	static {
		ARTS.put(SPRING_BURST, new Art("water", 2, 20 * 12, 18.0F, Mana.HEAL));
		ARTS.put(WATER_ORBS, new Art("water", 3, 20 * 5, 12.0F, Mana.HARM));
		ARTS.put(WATER_WHIP, new Art("water", 5, 20 * 6, 12.0F, Mana.HARM));
		ARTS.put(FOCUS_HEAL, new Art("water", 6, 20 * 12, 16.0F, Mana.HEAL));
		ARTS.put(BUBBLE_SPRAY, new Art("water", 7, 20 * 14, 20.0F, Mana.HEAL));
		ARTS.put(BUBBLE_WARD, new Art("water", 9, 20 * 25, 18.0F, Mana.WARD));
		ARTS.put(PRESSURE_JET, new Art("water", 11, 20 * 16, 24.0F, Mana.HARM));
		ARTS.put(HEALING_CLOUD, new Art("water", 12, 20 * 28, 28.0F, Mana.HEAL));
		ARTS.put(RAIN_CLOUD, new Art("water", 13, 20 * 35, 32.0F, Mana.HEAL));
		ARTS.put(TIDAL_WAVE, new Art("water", 16, 20 * 30, 38.0F, Mana.HARM));
		ARTS.put(WATER_TORRENT, new Art("water", 18, 20 * 30, 42.0F, Mana.HARM));
		ARTS.put(STONE_SKIN, new Art("earth", 2, 20 * 40, 22.0F, Mana.WARD));
		ARTS.put(SHATTER_STONE, new Art("earth", 4, 20 * 8, 14.0F, Mana.HARM));
		ARTS.put(IMPALE, new Art("earth", 7, 20 * 10, 18.0F, Mana.HARM));
		ARTS.put(STONE_RING, new Art("earth", 10, 20 * 35, 28.0F, Mana.WARD));
		ARTS.put(EARTHQUAKE, new Art("earth", 14, 20 * 40, 40.0F, Mana.HARM));
		ARTS.put(EARTH_GOLEM, new Art("earth", 17, 20 * 75, 45.0F, Mana.WILL));
		ARTS.put(UPDRAFT, new Art("air", 2, 20 * 6, 10.0F, Mana.WILL));
		ARTS.put(AIR_BLADES, new Art("air", 5, 20 * 7, 14.0F, Mana.HARM));
		ARTS.put(GUIDING_WINDS, new Art("air", 7, 20 * 40, 20.0F, Mana.WILL));
		ARTS.put(TWISTER, new Art("air", 9, 20 * 20, 26.0F, Mana.HARM));
		ARTS.put(CYCLONE, new Art("air", 14, 20 * 40, 40.0F, Mana.HARM));
		// rpg-classes-8: the seven other elements' twenty-eight arts (SevenArts)
		SevenArts.into(ARTS);
	}

	/** Sneak and a tap of the class key: the element's quick art. */
	static final Map<String, String> KEY_ART = Map.of("water", SPRING_BURST, "earth", STONE_SKIN, "air", UPDRAFT);
	/** One scroll in this many from a court wizard (or a shaman) is one of these. */
	static final int SCROLL_ONE_IN = 8;
	/** The colours the three elements' effects are drawn in. */
	static final int WATER = SorceryPicks.WATER_COLOUR, EARTH = SorceryPicks.EARTH_COLOUR, AIR = SorceryPicks.AIR_COLOUR;

	/** The held arts ({@link Concentration}): each ends when its caster leaves, dies, goes to another dimension or is held fast, netted, bound or downed. */
	static final java.util.Set<String> HELD = java.util.Set.of(BUBBLE_SPRAY, PRESSURE_JET, RAIN_CLOUD, WATER_TORRENT, HEALING_CLOUD, STONE_SKIN, STONE_RING, EARTHQUAKE, EARTH_GOLEM, CYCLONE,
		GUIDING_WINDS);
	/** How often a held art's caster is looked at for whether they are still free to hold it (ticks). */
	static final int HELD_CHECK = 5;

	/** The scroll of each art. */
	static final Map<String, Item> SCROLLS = new LinkedHashMap<>();
	/** Caster → game time the art is ready again, by art (the key's and the bar's own wait; a staff has its own). */
	private static final Map<String, Map<UUID, Long>> READY = new HashMap<>();

	private ElementArts() {
	}

	static void register() {
		for (String id : ARTS.keySet()) {
			SCROLLS.put(id, Arcana.item("scroll_of_" + id, p -> new Arcana.Scroll(p, id)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Arcana.SCROLL_HARRYING_GALE;
			for (Item scroll : SCROLLS.values()) {
				output.insertAfter(after, scroll);
				after = scroll;
			}
		});
		// a Druid's calling takes the gentle ones; Clerics also receive Healing Water arts
		for (String id : List.of(SPRING_BURST, RAIN_CLOUD, FOCUS_HEAL, HEALING_CLOUD, STONE_SKIN, UPDRAFT)) {
			ClassCasters.allow(PlayerClass.DRUID, id);
		}
		for (String id : List.of(FOCUS_HEAL, HEALING_CLOUD)) {
			ClassCasters.allow(PlayerClass.CLERIC, id);
		}
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> READY.clear());
		// a held art ends with its caster's hold on it: gone, dead, elsewhere, or not free to hold it
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> letGo(handler.player));
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> letGo(entity));
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> letGo(player));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % HELD_CHECK == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					String held = Concentration.holding(player);
					if (held != null && held(held) && helpless(player)) {
						Concentration.drop(player);
					}
				}
			}
		});
		ArtFlights.register();
		WaterArts.register();
		EarthArts.register();
		AirArts.register();
		Avatar.register();
		ElementStaves.register();
		// rpg-classes-8: the seven other elements' arts, their spirits and the element robes (SevenArts)
		SevenArts.register();
	}

	static void clear() {
		READY.clear();
		ArtFlights.clear();
		WaterArts.clear();
		EarthArts.clear();
		AirArts.clear();
		// rpg-classes-8 (SevenArts)
		SevenArts.clear();
	}

	/** Whether {@code who} is held fast, netted, bound or downed: no hand or mind free to hold a working. */
	static boolean helpless(LivingEntity who) {
		return HeldFast.locked(who) || Nets.netted(who) || Captives.bound(who) || Downed.isDowned(who);
	}

	/** {@code who}'s held art ends now, if they hold one of ours (it ends as a broken hold does). */
	static void letGo(LivingEntity who) {
		String held = Concentration.holding(who);
		if (held != null && held(held)) {
			Concentration.drop(who);
		}
	}

	/** Whether {@code spell} is one of the held arts: the eighteen's ({@link #HELD}) or, rpg-classes-8, the seven elements' ({@link SevenArts#HELD}). */
	static boolean held(String spell) {
		return HELD.contains(spell) || SevenArts.HELD.contains(spell);
	}

	// ---- which, whose, and where -------------------------------------------------------------------------------------------

	/** Whether {@code spell} is one of the arts (every element staff's and wand's spell is one). */
	public static boolean ours(String spell) {
		return ARTS.containsKey(spell);
	}

	/** Whether {@code spell} is one of the eighteen (with a scroll). */
	public static boolean art(String spell) {
		return ARTS.containsKey(spell);
	}

	/** The element of {@code spell}: an art's; "" for anything else. */
	public static String element(String spell) {
		Art art = ARTS.get(spell);
		return art == null ? "" : art.element();
	}

	/** An art's mana (for {@link Mana#cost}), or -1 for anything else. */
	static float cost(String spell) {
		Art art = ARTS.get(spell);
		return art == null ? -1.0F : art.mana();
	}

	/** An art's intent (for {@link Mana#intent}), or -1 for anything else. */
	static int intent(String spell) {
		Art art = ARTS.get(spell);
		return art == null ? -1 : art.intent();
	}

	/** An art's wait after a staff cast (ticks), or {@code fallback}. */
	static int wait(String spell, int fallback) {
		Art art = ARTS.get(spell);
		return art == null ? fallback : art.ticks();
	}

	/** Whether {@code spell} is open to {@code player} bare: a Sorcerer of its element who has grown to its level (creative: any). */
	public static boolean open(Player player, String spell) {
		Art art = ARTS.get(spell);
		if (art == null || !Classes.is(player, PlayerClass.SORCERER)) {
			return false;
		}
		return player.isCreative() && art.element().equals(Classes.optionOf(player, PlayerClass.SORCERER))
			|| art.element().equals(Classes.optionOf(player, PlayerClass.SORCERER)) && ClassTrees.level(player, PlayerClass.SORCERER) >= art.level();
	}

	/** The arts on {@code player}'s skill bar: their element's, as far as they have grown. */
	public static List<String> barSpells(Player player) {
		List<String> out = new ArrayList<>();
		for (String id : ARTS.keySet()) {
			if (open(player, id)) {
				out.add(id);
			}
		}
		return out;
	}

	/**
	 * Sneak and a tap of the class key for a Sorcerer of water, earth or air with no Ward Sigil: their element's quick art,
	 * once it is open. False when there is none, and the tap throws the sigil as before.
	 */
	static boolean sneakKey(ServerPlayer player, ServerLevel level, String element) {
		// rpg-classes-8: fire's, ice's and lightning's wave (SevenArts)
		String spell = KEY_ART.getOrDefault(element, SevenArts.KEY_ART.get(element));
		if (spell == null || !open(player, spell)) {
			return false;
		}
		castKey(player, level, spell);
		return true;
	}

	/** A bar spell went: one of the arts the Sorcerer has, or the spell of the element staff in hand. True if it went. */
	public static boolean barCast(ServerPlayer player, ServerLevel level, String spell) {
		ItemStack held = player.getMainHandItem();
		ElementStaves.Kind kind = ElementStaves.kind(held);
		if (kind != null && kind.spell().equals(spell)) {
			return staffCast(player, level, spell, held);
		}
		return open(player, spell) && castKey(player, level, spell);
	}

	/** The key's (or the bar's) cast of {@code spell} for a Sorcerer: its wait, its mana, then the spell at their strength. */
	static boolean castKey(ServerPlayer player, ServerLevel level, String spell) {
		if (spell.equals(DeathsRaiment.ID) && DeathsRaiment.off(player)) {
			return true;
		}
		Map<UUID, Long> ready = READY.computeIfAbsent(spell, s -> new HashMap<>());
		long now = level.getGameTime();
		if (ready.getOrDefault(player.getUUID(), 0L) > now) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.sorcery_picks.wait", Spellcraft.spellName(spell),
				(ready.get(player.getUUID()) - now + 19) / 20));
			return false;
		}
		if (Will.hushed(player) || PowersCompat.snuffed(player) || helpless(player)) {
			return false;
		}
		String element = element(spell);
		// death's and blood's staves answer only a Sorcerer who has the Forbidden Arts, and blood is paid in blood
		if (ForbiddenArts.forbidden(element) && (!TreeLocks.check(player, TreeLocks.Lock.FORBIDDEN) || ForbiddenArts.stayed(player))) {
			return false;
		}
		boolean blood = element.equals("blood");
		if (blood ? !Hemomancy.pay(player, Hemomancy.cost(spell)) : !Mana.afford(player, Mana.cost(spell))) {
			// blood is paid before the cast, as the Hemomancer's own keys are
			return false;
		}
		// rpg-classes-8: a full robe of their own element on top (SorcererRobes)
		float power = ClassTrees.practice(player, PlayerClass.SORCERER) * ElementStaves.focusPower(player, element) * SorcererRobes.power(player, element) * Academy.power(player);
		if (!cast(spell, level, player, power)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.scroll_no_target"));
			return false;
		}
		Academy.cast(player, spell);
		if (!blood) {
			Mana.cast(player, spell);
		}
		ready.put(player.getUUID(), now + Math.round(wait(spell, 20 * 10) * ElementStaves.focusWait(player, element) * SorcererRobes.waits(player, element)));
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Casting.gesture(player, Casting.Gesture.PUSH, Absorption.colour(element));
		ElementStaves.glint(level, player);
		Spellcraft.afterCast(player, level, element);
		return true;
	}

	/**
	 * The spell an element staff or wand holds, cast through it: by a Sorcerer of its element as their own (at their strength,
	 * the staff's focus on top), by a Mage or another staff caster as a staff spell (mana, words, a Mage's strength), by no one
	 * else.
	 */
	static boolean staffCast(ServerPlayer player, ServerLevel level, String spell, ItemStack staff) {
		ElementStaves.Kind kind = ElementStaves.kind(staff);
		if (kind == null) {
			return false;
		}
		String mine = Classes.optionOf(player, PlayerClass.SORCERER);
		if (mine.equals(kind.element()) || mine.equals(WildMagic.WILD)) {
			return castKey(player, level, spell);
		}
		if (!Spellcraft.staffCaster(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.element_arts.not_yours"));
			return false;
		}
		if (spell.equals(DeathsRaiment.ID) && DeathsRaiment.off(player)) {
			return true;
		}
		Map<UUID, Long> ready = READY.computeIfAbsent(spell, s -> new HashMap<>());
		long now = level.getGameTime();
		if (ready.getOrDefault(player.getUUID(), 0L) > now || Will.hushed(player) || PowersCompat.snuffed(player)) {
			return false;
		}
		// rpg-classes-8: a forbidden staff spell may be stayed, and blood's is paid in blood (SevenArts)
		if (ForbiddenArts.forbidden(spell) && ForbiddenArts.stayed(player)) {
			return false;
		}
		boolean paidInBlood = ForbiddenArts.blood(spell);
		float cost = paidInBlood ? Hemomancy.cost(spell) : Mana.cost(spell);
		if (!paidInBlood && !Mana.afford(player, cost) || !SpellParts.allow(player, spell, null)) {
			return false;
		}
		// blood is paid before the cast, as the Hemomancer's own keys are (the pool first, then the body; a vampire pays more)
		if (paidInBlood && !Hemomancy.pay(player, cost)) {
			return false;
		}
		boolean mage = Classes.is(player, PlayerClass.MAGE);
		if (!cast(spell, level, player, ClassCasters.power(player, mage, Spellcraft.ATTUNED_POWER) * kind.power() * Academy.power(player))) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.scroll_no_target"));
			return false;
		}
		Academy.cast(player, spell);
		SpellParts.spend(player, spell);
		if (!paidInBlood) {
			Mana.take(player, cost);
		}
		ready.put(player.getUUID(), now + Math.round(wait(spell, 20 * 10) * kind.waits() * ClassCasters.cooldown(player, mage, Spellcraft.ATTUNED_COOLDOWN)));
		Casting.gesture(player, Casting.Gesture.PUSH, Absorption.colour(kind.element()));
		ElementStaves.glint(level, player);
		Spellcraft.afterCast(player, level, ForbiddenArts.forbidden(kind.element()) ? kind.element() : spell);
		return true;
	}

	/** Casts {@code spell} for {@code caster} at {@code power}: true if it took (some want a foe or a friend in sight). */
	public static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		if (WaterArts.ours(spell)) {
			return WaterArts.cast(spell, level, caster, power);
		}
		if (EarthArts.ours(spell)) {
			return EarthArts.cast(spell, level, caster, power);
		}
		if (AirArts.ours(spell)) {
			return AirArts.cast(spell, level, caster, power);
		}
		// rpg-classes-8: the seven other elements' arts (SevenArts)
		return SevenArts.ours(spell) && SevenArts.cast(spell, level, caster, power);
	}

	/** Now and then a scroll of one of these, from a slain court wizard or shaman ({@link Arcana#scrollFor}); null the rest of the time. */
	static @Nullable ItemStack scrollFor(RandomSource random) {
		if (SCROLLS.isEmpty() || random.nextInt(SCROLL_ONE_IN) != 0) {
			return null;
		}
		// rpg-classes-8: a court wizard or a shaman carries no forbidden art's scroll (death's and blood's, SevenArts)
		List<Item> all = SCROLLS.entrySet().stream().filter(e -> !ForbiddenArts.forbidden(e.getKey())).map(Map.Entry::getValue).toList();
		return new ItemStack(all.get(random.nextInt(all.size())));
	}

	// ---- friends and foes ----------------------------------------------------------------------------------------------------

	/** Whether {@code e} is a foe of {@code caster} (as {@link SorceryPicks#foe}). */
	static boolean foe(Player caster, LivingEntity e) {
		return SorceryPicks.foe(caster, e);
	}

	/**
	 * Whether {@code e} is someone {@code caster}'s healing is for: themselves, their party and the players they don't fight,
	 * their own beasts and summons, their allies, and townsfolk.
	 */
	static boolean friend(Player caster, LivingEntity e) {
		if (!e.isAlive() || e.isSpectator() || Restoration.undead(e) && e != caster) {
			return false;
		}
		if (e == caster || caster.isAlliedTo(e)) {
			return true;
		}
		if (e instanceof ServerPlayer other) {
			return !(caster instanceof ServerPlayer c) || !c.level().isPvpAllowed() || Parties.allied(c, other);
		}
		if (e instanceof OwnableEntity owned && caster.getUUID().equals(owned.getOwnerReference() == null ? null : owned.getOwnerReference().getUUID())) {
			return true;
		}
		if (e instanceof EarthGolem golem && golem.owner() != null && golem.owner().equals(caster.getUUID())) {
			return true;
		}
		return e instanceof AbstractVillager && !foe(caster, e);
	}

	/** {@code amount} of {@code caster}'s magic on {@code target}: true if it bit. */
	static boolean harm(ServerLevel level, Player caster, LivingEntity target, float amount) {
		return amount > 0.0F && target.hurtServer(level, level.damageSources().indirectMagic(caster, caster), amount);
	}

	/** {@code friend} healed {@code amount} by {@code caster}'s magic, with the Avatar's chance of an echo ({@link Avatar#landed}). */
	static void heal(ServerLevel level, Player caster, LivingEntity friend, float amount, String element) {
		if (friend.getHealth() >= friend.getMaxHealth() || amount <= 0.0F) {
			return;
		}
		friend.heal(amount);
		if (caster instanceof ServerPlayer sp) {
			Avatar.landed(sp, level, friend, element);
		}
	}

	/** What ails {@code e} washed off: harmful effects (each whole), fire, a blight and the black flame. */
	static void cleanse(LivingEntity e) {
		e.clearFire();
		List<Holder<MobEffect>> bad = new ArrayList<>();
		for (MobEffectInstance effect : e.getActiveEffects()) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				bad.add(effect.getEffect());
			}
		}
		for (Holder<MobEffect> effect : bad) {
			e.removeEffect(effect);
		}
		Necromancy.cleanse(e);
		ElementSpells.quench(e);
	}

	/**
	 * Holds {@code target} still: Spell Engine's {@code id} effect ({@code spell_engine:stun}, {@code spell_engine:immobilize}) if
	 * it is there, else a heavy slow.
	 */
	static void hold(LivingEntity target, @Nullable LivingEntity by, String id, int ticks) {
		Holder<MobEffect> still = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(net.minecraft.resources.Identifier.parse(id))
			.<Holder<MobEffect>>map(h -> h).orElse(null);
		target.addEffect(still != null ? new MobEffectInstance(still, ticks, 0) : new MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, ticks, 5), by);
	}
}
