package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Conversations;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Handshakes;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.LifeStory;
import com.jaymoskingdoms.Mentions;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.PlayerStory;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.TownSmelteries;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Skills.Perk;
import com.jaymoskingdoms.night.vampires.BloodPage;
import com.jaymoskingdoms.night.vampires.NightGifts;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy's skill-tree locks: abilities every player used to have from the start are learned in the tree now, so the tree is
 * worth using. A locked ability can't be used at all; trying it puts a line on the action bar naming the perk, with a dull
 * sound, the way the boss-locked anvils refuse ({@link Knowledge}). Only players are locked: villagers, guards and crooks
 * go on doing these things, and a villager near who sees you fumble one says they had to learn it too.
 * <p>
 * A class keeps its own signature thing free: a Rider the whistle and the tricks, a Monk the first boxing style, a Mage
 * reading scrolls, a Thief pickpocketing and lockpicking. Creative players are never stopped.
 * <p>
 * Jaymo's Powers asks by the lock's name ({@link #has(Player, String)}, {@link #refuse(Player, String)}), by reflection;
 * without Kingdoms nothing there is locked. Both sides can ask: the tree's ranks and the class are synced to their player.
 */
public final class TreeLocks {
	// ---- tuning ----
	/** How often the same player is told again (ticks), so a held key doesn't spam the action bar. */
	static final int TELL_EVERY = 40;
	/**
	 * How far a villager sees you fumble, and how long before anyone remarks again (ticks). (Andy 2026-12-17: "too often will
	 * villagers say 'didn't someone teach you?'") Ten minutes, not ninety seconds.
	 */
	static final double REMARK_RANGE = 8.0;
	static final int REMARK_EVERY = 20 * 60 * 10;
	/** The chance a villager who sees it says something. */
	static final float REMARK_CHANCE = 0.3F;
	/** Remark lines: for each thing fumbled ({@link Fumble}), and what someone who knows your past makes of it ({@link #past}). */
	static final int REMARK_LINES = 4, PAST_LINES = 2;
	/**
	 * Blood Awakening, learned (Andy, 2026-11-23: everyone starts with their blood's move, the node upgrades it): every wait
	 * on a blood's move is this share as long (cooldowns, a hold's charge-up, taking a foe in), and what a heritage-key move
	 * gives (its buffs, snares and slows) lasts this many times as long.
	 */
	public static final float AWAKENED_WAIT = 0.5F, AWAKENED_LONGER = 1.5F;

	/** Each locked ability: the perk (and rank) that opens it, and the classes that have it free. */
	public enum Lock {
		// moving
		SLIDE(Perk.SLIDE, 1),
		LONG_JUMP(Perk.LONG_JUMP, 1),
		CHARGE_JUMP(Perk.CHARGE_JUMP, 1),
		COYOTE_TIME(Perk.COYOTE_TIME, 1),
		UP_RUN(Perk.WALL_RUNNER, 1),
		TRICK_JUMP(Perk.FREERUNNER, 1),
		SWIM_BURST(Perk.STRONG_SWIMMER, 1),
		BREACH(Perk.STRONG_SWIMMER, 1),
		SHIELD_VAULT(Perk.SHIELD_VAULT, 1),
		PARAGLIDER(Perk.SKYFARER, 1),
		BALLOON(Perk.SKYFARER, 2),
		// fighting
		SHIELD_THROW(Perk.SHIELD_THROW, 1),
		SHIELD_MOVES(Perk.SHIELDBEARER, 1),
		SHOVE(Perk.SHOVE, 1),
		SWAT(Perk.SWAT, 1),
		TWO_BLADES(Perk.TWO_BLADES, 1),
		THROWER(Perk.THROWER, 1),
		SWEEP_KICK(Perk.SWEEP_KICK, 1),
		AIR_COMBO(Perk.AIR_COMBO, 1),
		SECOND_WIND(Perk.SECOND_WIND, 1),
		BATTLE_CRY(Perk.WAR_CRY, 1),
		BATTLE_RHYTHM(Perk.BATTLE_RHYTHM, 1),
		BOXING(Perk.BOXER, 1),
		// carrying, crime and people
		HAUL_BOUND(Perk.HAUL_BOUND, 1),
		// (Andy, 2026-12-03) picking pockets is everyone's now: Light Fingers only makes it quicker
		LOCKPICK(Perk.LOCKPICKING, 1, PlayerClass.THIEF),
		ORDERS(Perk.COMMAND, 1),
		// healing and magic
		MEDITATE(Perk.MEDITATION, 1),
		READ_SCROLL(Perk.READ_SCROLLS, 1, PlayerClass.MAGE),
		SORCERY(Perk.SORCERY, 1),
		FORBIDDEN(Perk.FORBIDDEN_ARTS, 1),
		// riding
		WHISTLE(Perk.HORSEMAN, 1, PlayerClass.RIDER),
		TRICKS(Perk.HORSEMAN, 2, PlayerClass.RIDER),
		// the night (a blood's own moves are everyone's from the start now: Blood Awakening upgrades them, see awakened)
		LIFELEECH(Perk.LIFELEECH, 1),
		NIGHT_SENSE(Perk.NIGHT_SENSE, 1),
		NIGHT_POUND(Perk.NIGHT_POUND, 1),
		BAT_WINGS(Perk.BAT_WINGS, 1),
		// the trades
		SMITH(Perk.SMITH, 1),
		BREWER(Perk.BREWER, 1),
		SAWYER(Perk.SAWYER, 1),
		ANGLER(Perk.ANGLER, 1),
		ALCHEMIST(Perk.ALCHEMIST, 1),
		SMELTER(Perk.SMELTER, 1),
		MILLWRIGHT(Perk.MILLWRIGHT, 1),
		GEMCUTTER(Perk.GEMCUTTER, 1),
		WHALER(Perk.WHALER, 1),
		RIGWRIGHT(Perk.RIGWRIGHT, 1);

		public final Perk perk;
		public final int rank;
		final Set<PlayerClass> free;

		Lock(Perk perk, int rank, PlayerClass... free) {
			this.perk = perk;
			this.rank = rank;
			this.free = free.length == 0 ? Set.of() : EnumSet.of(free[0], free);
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static final Map<String, Lock> BY_KEY = new HashMap<>();
	/** When each player was last told, and when anyone near was last remarked to. */
	private static final Map<UUID, Long> TOLD = new HashMap<>(), TOLD_CLIENT = new HashMap<>(), REMARKED = new HashMap<>();

	/** The stations each trade opens (block ids, any mod's; a mod that isn't loaded just never matches). */
	static final Map<String, Lock> STATIONS = new HashMap<>();

	static {
		for (Lock lock : Lock.values()) {
			BY_KEY.put(lock.key(), lock);
		}
		station(Lock.SMITH, "jaymospowers:forge_hearth", "jaymospowers:bellows", "jaymospowers:stone_anvil", "jaymospowers:field_anvil",
			"jaymospowers:smithing_anvil");
		station(Lock.SMELTER, "tconstruct:seared_melter", "tconstruct:smeltery_controller", "tconstruct:foundry_controller",
			"tconstruct:scorched_alloyer", "tconstruct:seared_channel", "tconstruct:seared_faucet", "tconstruct:seared_drain",
			"tconstruct:scorched_drain", "tconstruct:seared_table", "tconstruct:seared_basin", "tconstruct:scorched_channel",
			"tconstruct:scorched_faucet", "tconstruct:scorched_table", "tconstruct:scorched_basin", "tconstruct:seared_heater",
			"tconstruct:seared_duct", "tconstruct:scorched_duct", "tconstruct:seared_chute", "tconstruct:scorched_chute",
			"tconstruct:seared_fuel_tank", "tconstruct:seared_fuel_gauge", "tconstruct:seared_ingot_tank", "tconstruct:seared_ingot_gauge",
			"tconstruct:scorched_fuel_tank", "tconstruct:scorched_fuel_gauge", "tconstruct:scorched_ingot_tank", "tconstruct:scorched_ingot_gauge",
			"tconstruct:seared_casting_tank", "tconstruct:scorched_proxy_tank");
		station(Lock.ALCHEMIST, "jaymospowers:crucible", "jaymospowers:alembic", "jaymospowers:brewers_alembic", "jaymospowers:infusion_matrix");
		station(Lock.BREWER, "jaymoskitchen:cask", "jaymoskitchen:still");
		station(Lock.MILLWRIGHT, "jaymoskitchen:windmill", "jaymoskitchen:waterwheel", "jaymoskitchen:gearbox", "jaymoskitchen:grindstone",
			"jaymoskitchen:press", "jaymoskitchen:horse_press", "jaymoskitchen:chopper", "jaymoskitchen:bloody_chopper",
			"jaymoskitchen:machine_filler", "jaymoskitchen:machine_part", "jaymoskitchen:power_part");
		station(Lock.GEMCUTTER, "jaymospowers:lapidary_wheel", "jaymospowers:jewellers_bench");
		station(Lock.RIGWRIGHT, "jaymospowers:rig_forge", "jaymospowers:dead_rig", "jaymospowers:fallen_rig");
		station(Lock.WHALER, "jaymoskingdoms:tryworks");
	}

	private static void station(Lock lock, String... ids) {
		for (String id : ids) {
			STATIONS.put(id, lock);
		}
	}

	private TreeLocks() {
	}

	public static void register() {
		// a station refuses whoever hasn't learned its trade (anyone may still build one, if they've learned to make it)
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player.isSecondaryUseActive() && !player.getItemInHand(hand).isEmpty()) {
				// sneaking with something in hand places it against the station, as ever
				return InteractionResult.PASS;
			}
			Lock lock = STATIONS.get(BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).toString());
			if (lock == null || has(player, lock)) {
				return InteractionResult.PASS;
			}
			if (lock == Lock.SMELTER && TownSmelteries.hired(player, hit.getBlockPos())) {
				// (Andy's smeltery pick u2) a town smeltery hired from its smith needs no Smelter trade
				return InteractionResult.PASS;
			}
			refuse(player, lock);
			return InteractionResult.FAIL;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
	}

	/**
	 * (From {@code TreeLockCraftMixin}) whether {@code player} may take {@code result} out of a crafting grid holding
	 * {@code grid}: a trade's stations are made only by those who learned it, and a saw cuts only for a sawyer.
	 */
	public static boolean mayCraft(Player player, ItemStack result, Iterable<ItemStack> grid) {
		Lock lock = STATIONS.get(BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
		if (lock == null) {
			for (ItemStack stack : grid) {
				if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("jaymospowers:saw")) {
					lock = Lock.SAWYER;
					break;
				}
			}
		}
		return (lock == null || check(player, lock)) && com.jaymoskingdoms.powder.Explosives.mayCraft(player, result, grid);
	}

	/** The lock named {@code key} ("slide", "pickpocket"), or null. */
	public static @Nullable Lock lock(String key) {
		return BY_KEY.get(key.toLowerCase(Locale.ROOT));
	}

	/** Whether {@code player} has learned what {@code lock} opens (or needs not: creative, or their class has it free). */
	public static boolean has(Player player, Lock lock) {
		if (player.isCreative() || player.isSpectator()) {
			return true;
		}
		if (BloodPage.governs(player, lock)) {
			// a full vampire's Lifeleech, Night Sense, Groundpound and Bat Wings are the Blood page's: learned and slotted
			return BloodPage.slotted(player, lock);
		}
		if (!lock.free.isEmpty()) {
			for (PlayerClass cls : Classes.both(player)) {
				if (lock.free.contains(cls)) {
					return true;
				}
			}
		}
		return Skills.of(player).rank(lock.perk) >= lock.rank;
	}

	/**
	 * Whether {@code player} has learned Blood Awakening: their blood's moves are upgraded ({@link #AWAKENED_WAIT},
	 * {@link #AWAKENED_LONGER}), and a Verdant grows a lost limb back on the heritage key. Jaymo's Powers asks by reflection.
	 */
	public static boolean awakened(Player player) {
		return Skills.of(player).rank(Perk.BLOOD_AWAKENING) >= 1;
	}

	/** {@code ticks} as {@code player} waits them on a blood's move: {@link #AWAKENED_WAIT} of it once they're {@link #awakened}. */
	public static int wait(Player player, int ticks) {
		return awakened(player) ? Math.max(1, Math.round(ticks * AWAKENED_WAIT)) : ticks;
	}

	/** {@link #has(Player, Lock)} by name, for Jaymo's Powers (by reflection); an unknown name is never locked. */
	public static boolean has(Player player, String key) {
		Lock lock = lock(key);
		return lock == null || has(player, lock);
	}

	/**
	 * Tells {@code player} {@code lock} isn't learned: a line on the action bar naming the perk, a dull sound (at most every
	 * {@link #TELL_EVERY} ticks), and now and then a villager near remarks on it. On the client it shows the line itself.
	 */
	public static void refuse(Player player, Lock lock) {
		// each side keeps its own (a single-player world runs both in one game)
		Map<UUID, Long> told = player.level().isClientSide() ? TOLD_CLIENT : TOLD;
		long now = player.level().getGameTime();
		Long last = told.get(player.getUUID());
		if (last != null && now - last < TELL_EVERY && now >= last) {
			return;
		}
		told.put(player.getUUID(), now);
		Component perk = Component.translatable("skill.jaymoskingdoms.perk." + lock.perk.key());
		Component line = lock.rank > 1
			? Component.translatable("message.jaymoskingdoms.tree_lock.rank", perk, lock.rank)
			: Component.translatable("message.jaymoskingdoms.tree_lock.locked", perk);
		if (player instanceof ServerPlayer sp) {
			sp.sendOverlayMessage(line);
			sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.7F);
			remark(sp, lock);
		} else if (player.level().isClientSide()) {
			player.sendOverlayMessage(line);
			player.playSound(SoundEvents.VILLAGER_NO, 0.5F, 0.7F);
		}
	}

	/** {@link #refuse(Player, Lock)} by name, for Jaymo's Powers (by reflection). */
	public static void refuse(Player player, String key) {
		Lock lock = lock(key);
		if (lock != null) {
			refuse(player, lock);
		}
	}

	/** Tells {@code player} a path wants a path perk first (any pillar's). */
	static void refusePath(ServerPlayer player) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tree_lock.path"));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.7F);
	}

	/** Whether {@code player} may use {@code lock}; if not, tells them so. */
	public static boolean check(Player player, Lock lock) {
		if (has(player, lock)) {
			return true;
		}
		refuse(player, lock);
		return false;
	}

	/**
	 * (Andy: "they comment that they had to learn, so canonically everyone has to do these things") a villager or townsman
	 * near who can see you says so: they had to learn it too. (Andy's pick l4, 2026-12-18) In their own tongue, heard word by
	 * word as you learn it ({@link Speech#sayPlainly}). (Andy, 2026-12-25: "it should be something, anything DIRECTLY related
	 * to them") They say what you got wrong ({@link Fumble}), and put it down to your past if they know it ({@link #past}).
	 */
	private static void remark(ServerPlayer player, Lock lock) {
		Fumble fumble = fumble(lock);
		if (fumble == null || Conversations.busy(player) || Handshakes.awaited(player) || Menus.asking(player)) {
			// (Andy 2026-12-17) nothing anyone could see, or you're in a talk or a greeting: a remark would land in it as their
			// answer ("Didn't anyone teach you?" said to a held-out hand); (Andy 2026-12-18, pick r2) nor with a talk box
			// open on someone (a chained captive's plea took "Learn it first, friend. We all did." as its own line)
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = REMARKED.get(player.getUUID());
		if (last != null && now - last < REMARK_EVERY && now >= last || level.getRandom().nextFloat() >= REMARK_CHANCE) {
			return;
		}
		LivingEntity best = null;
		double bestD = REMARK_RANGE * REMARK_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(REMARK_RANGE),
			e -> (e instanceof Villager || e instanceof Folk) && e.isAlive() && !e.isSleeping() && !e.isBaby()
				&& !(e instanceof net.minecraft.world.entity.Mob m && (m.isAggressive() || Conversations.busy(m) || Handshakes.engaged(m)))
				// (pick r2: not a captive in chains, nor anyone down)
				&& !Captives.bound(e) && !Downed.isDowned(e)
				// (one who wants nothing to do with you doesn't stop to tell you everyone learns)
				&& !(e instanceof Villager v && Introductions.wary(player, v)))) {
			double d = e.distanceToSqr(player);
			if (d < bestD && e.hasLineOfSight(player)) {
				best = e;
				bestD = d;
			}
		}
		if (best == null) {
			return;
		}
		if (!Mentions.may(level, best, player)) {
			return;
		}
		String past = past(player, best, fumble);
		Component words = Component.translatable(past != null
			? "talk.jaymoskingdoms.tree_lock.past." + past + "." + level.getRandom().nextInt(PAST_LINES)
			: "talk.jaymoskingdoms.tree_lock.fumble." + fumble.key() + "." + level.getRandom().nextInt(REMARK_LINES));
		if (Mentions.again(player, words)) {
			return;
		}
		REMARKED.put(player.getUUID(), now);
		Speech.sayPlainly(level, best, player, words, Speech.WHITE);
		Mentions.made(level, best, player, words);
	}

	/** What a fumble looks like to someone watching ({@code talk.jaymoskingdoms.tree_lock.fumble.<fumble>.N}), and who raises a child to be good at it. */
	enum Fumble {
		LEAP(), SWIM("fisherfolk"), GLIDE(), SHIELD("soldiers"), FISTS("soldiers"), BLADE("soldiers", "hunters"), CRY("soldiers"), CARRY(),
		LOCK("outlaws"), SPELL("wizard"), FORBIDDEN(), SIT(), HORSE("nobles"), NIGHT(), FORGE("smiths"), SMELT("smiths"), BREW("farmers"), SAW(),
		FISH("fisherfolk"), ALCHEMY("healers", "wizard"), MILL("farmers"), GEMS("merchants"), WHALE("fisherfolk"), RIG();

		final Set<String> raisers;

		Fumble(String... raisers) {
			this.raisers = Set.of(raisers);
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/**
	 * What {@code lock} fumbled looks like, or null if nobody near could see it: an order to your own people, a breath that
	 * didn't come back, a sense that isn't there.
	 */
	static @Nullable Fumble fumble(Lock lock) {
		return switch (lock) {
			case SLIDE, LONG_JUMP, CHARGE_JUMP, COYOTE_TIME, UP_RUN, TRICK_JUMP -> Fumble.LEAP;
			case SWIM_BURST, BREACH -> Fumble.SWIM;
			case PARAGLIDER, BALLOON -> Fumble.GLIDE;
			case SHIELD_VAULT, SHIELD_THROW, SHIELD_MOVES -> Fumble.SHIELD;
			case SHOVE, SWEEP_KICK, AIR_COMBO, BOXING -> Fumble.FISTS;
			case SWAT, TWO_BLADES, THROWER, BATTLE_RHYTHM -> Fumble.BLADE;
			case BATTLE_CRY -> Fumble.CRY;
			case HAUL_BOUND -> Fumble.CARRY;
			case LOCKPICK -> Fumble.LOCK;
			case READ_SCROLL, SORCERY -> Fumble.SPELL;
			case FORBIDDEN -> Fumble.FORBIDDEN;
			case MEDITATE -> Fumble.SIT;
			case WHISTLE, TRICKS -> Fumble.HORSE;
			case NIGHT_POUND, BAT_WINGS -> Fumble.NIGHT;
			case SMITH -> Fumble.FORGE;
			case SMELTER -> Fumble.SMELT;
			case BREWER -> Fumble.BREW;
			case SAWYER -> Fumble.SAW;
			case ANGLER -> Fumble.FISH;
			case ALCHEMIST -> Fumble.ALCHEMY;
			case MILLWRIGHT -> Fumble.MILL;
			case GEMCUTTER -> Fumble.GEMS;
			case WHALER -> Fumble.WHALE;
			case RIGWRIGHT -> Fumble.RIG;
			case SECOND_WIND, ORDERS, LIFELEECH, NIGHT_SENSE -> null;
		};
	}

	/**
	 * What in {@code player}'s past {@code who} puts {@code fumble} down to ({@code talk.jaymoskingdoms.tree_lock.past.<past>.N}),
	 * or null: the camp or the cells they got out of, if word of it reached them by name ({@link PlayerStory#knows}, {@link PlayerStory#knowsStart});
	 * who raised them, if that's who'd have shown them this ({@link Fumble#raisers}, {@link PlayerStory#raisedBy}).
	 */
	private static @Nullable String past(ServerPlayer player, LivingEntity who, Fumble fumble) {
		String raised = PlayerStory.raisedBy(player, who);
		if (raised != null && fumble.raisers.contains(raised)) {
			return raised;
		}
		if (named(PlayerStory.knows(player, who, PlayerStory.Kind.ESCAPE))) {
			return "camp";
		}
		return named(PlayerStory.knowsStart(player, who, LifeStory.Start.SENTENCED)) ? "cells" : null;
	}

	private static boolean named(PlayerStory.@Nullable Step step) {
		return step == PlayerStory.Step.THERE || step == PlayerStory.Step.HEARD;
	}

	/** Whether {@code perk} is one {@code player} can't see in the tree at all (the Night page, before they're turned). */
	public static boolean hidden(Player player, Perk perk) {
		if (perk.pillar != Skills.Pillar.STEALTH || perk.tier < 20) {
			return false;
		}
		NightGifts.Gift g = NightGifts.gift(player);
		return g == null || !g.blood() && !g.wolf() || perk == Perk.BAT_WINGS && !g.blood();
	}

	/**
	 * Whether {@code perk} is left off the skill web for {@code player}: what {@link #hidden} hides, and the whole Night page for
	 * a vampire or a dhampir, whose page is the Blood page ({@link BloodPage}).
	 */
	public static boolean webHidden(Player player, Perk perk) {
		if (hidden(player, perk)) {
			return true;
		}
		NightGifts.Gift g = NightGifts.gift(player);
		return perk.pillar == Skills.Pillar.STEALTH && perk.tier >= 20 && g != null && g.blood();
	}

	static void forget(UUID id) {
		TOLD.remove(id);
		REMARKED.remove(id);
	}
}
