package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.ChestNoise;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.faith.Turning;
import com.jaymoskingdoms.player.skills.Paladins;
import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Crime in a faction's land, our own take on the idea (nothing from the Thief mod): rummaging in or taking from its
 * storage without the right ({@link Storage#mayTake}), breaking its bell, its storage, chests, beds, job blocks or crops,
 * killing its livestock, villagers, golems or folk. Each crime is light, medium or heavy, and only counts if one of the
 * faction's people sees it: its folk, villagers or golems, in line of sight within {@link #WITNESS_RANGE} (less if you
 * sneak), looking your way or close enough to hear. Seen: your reputation with it drops by the crime's weight, the
 * witness cries out, a medium crime has its guards (and golems) after you for a while, a heavy one makes you an outlaw
 * there for longer. Taking unseen is noticed later, and costs you only a little. Putting things into its storage is a
 * gift: it raises your reputation (and a member's standing). Barbarian camps keep no law.
 *
 * <p>(0.5.20) Lighting a fire there (flint and steel or a fire charge) is arson, punished like a theft. Seen, it also
 * turns the townsfolk around on you: every grown villager and civilian of the faction within {@link #RIOT_RANGE} runs
 * at you and lays into you with their fists until you hit one of them back, when they scatter (the guards keep on).
 *
 * <p>(0.5.37) A kingdom that doesn't believe in magic ({@link Sorcery#believesInMagic}) prosecutes it: reading a spell
 * scroll inside its walls is a crime like arson, for its own people too (only its ruler may).
 *
 * <p>(0.5.46) Blocks a player placed themselves ({@link Placed}) are theirs: breaking them or opening them is no crime.
 *
 * <p>(0.5.50) Picking a villager's or civilian's pocket ({@link Pickpocket}) is a theft like taking from its stores.
 *
 * <p>(0.5.52) A theft nobody saw is Stealth experience ({@link Skills}); Soft Step hides a sneaking thief from farther
 * off, and a Ghost's unseen thefts are never missed.
 *
 * <p>(0.7.497) Picking a lock or breaking a locked block in a faction's land is burglary ({@link Locks}).
 */
public final class Theft {
	/** How far a witness sees a crime (sneaking: this share of it); closer than {@link #HEAR_RANGE} they notice whichever way they face. */
	static final double WITNESS_RANGE = 16.0, SNEAK_FACTOR = 0.5, HEAR_RANGE = 4.0;
	/** How wide a witness's gaze is (the cosine of half its angle). */
	static final double VIEW_COS = 0.2;
	/** Reputation a seen crime costs, by weight. */
	static final int REP_LIGHT = -10, REP_MEDIUM = -35, REP_HEAVY = -90;
	/** Taking this many items (or more) at once is a heavy theft. */
	static final int HEAVY_TAKE_ITEMS = 32;
	/** A medium crime sets its guards on you this long; a heavy one makes you an outlaw this long (ticks). */
	static final long HUNT_TICKS = 2400L, OUTLAW_TICKS = 48000L;
	/** Guards (and golems) this close to a wanted player go after them; checked this often (ticks). */
	static final double PURSUIT_RANGE = 32.0;
	static final int PURSUIT_TICKS = 20;
	/** Unseen theft is noticed this much later (ticks), and costs this much reputation. */
	static final long NOTICE_TICKS = 6000L;
	/** The chance a theft nobody saw is noticed at all (later); otherwise it goes unnoticed. */
	static final float NOTICE_CHANCE = 0.3F;
	static final int REP_UNSEEN = -3;
	/** Folk talk of goods gone missing from their stores for this many days after; lines of each kind of talk. */
	static final long MISSING_TALK_DAYS = 3L;
	static final int GOSSIP_LINES = 3;
	/** A gift to storage: a point of reputation (and standing) per this many items, at most this much a day per faction. */
	static final int GIFT_ITEMS_PER_POINT = 8, GIFT_DAILY_CAP = 25;
	/** Witnesses' cries are heard this far. */
	static final double SHOUT_RANGE = 24.0;
	/** A witness who can speak wakes the nearest sleeper of the faction this close to them (blocks) and tells them. */
	static final double WAKE_RANGE = 16.0;
	/** Lines a witness may cry, per kind of crime. */
	static final int SHOUT_VARIANTS = 2;
	/** Arson: townsfolk this close join in; they give up after this long (ticks) or if you get this far away. */
	static final double RIOT_RANGE = 24.0, RIOT_GIVE_UP = 48.0;
	static final long RIOT_TICKS = 1200L;
	/** A rioter hits you from this close, this hard, at most this often (ticks); how fast they come (villagers, folk). */
	static final double RIOT_REACH = 2.0, RIOT_FOLK_SPEED = 1.15;
	static final float RIOT_DAMAGE = 1.0F, RIOT_VILLAGER_SPEED = 0.75F;
	static final int RIOT_EVERY = 5, RIOT_PUNCH_TICKS = 30;
	/** However many there are, the crowd lands at most one blow this often (ticks), so it hurts without felling you at once. */
	static final int RIOT_CROWD_TICKS = 10;

	/** How bad a crime is. */
	public enum Weight {
		LIGHT(REP_LIGHT), MEDIUM(REP_MEDIUM), HEAVY(REP_HEAVY);

		final int rep;

		Weight(int rep) {
			this.rep = rep;
		}
	}

	/** The crimes, each with its weight (taking can be made heavy by how much) and the kind of cry it draws. */
	public enum Crime {
		RUMMAGE(Weight.LIGHT, "rummage"), TAKE(Weight.MEDIUM, "theft"), CROP(Weight.LIGHT, "vandal"), BED(Weight.MEDIUM, "vandal"),
		JOB_BLOCK(Weight.MEDIUM, "vandal"), CHEST(Weight.MEDIUM, "theft"), STOREHOUSE(Weight.HEAVY, "theft"), BELL(Weight.HEAVY, "vandal"),
		ARSON(Weight.MEDIUM, "arson"), PICKPOCKET(Weight.MEDIUM, "pickpocket"), SORCERY(Weight.MEDIUM, "sorcery"), LIVESTOCK(Weight.LIGHT, "livestock"), FOLK(Weight.MEDIUM, "murder"), VILLAGER(Weight.HEAVY, "murder"), GOLEM(Weight.HEAVY, "murder"),
		/** (0.5.47) a caravan horse's saddlebags rifled. */
		SADDLEBAG(Weight.MEDIUM, "theft"),
		/** (0.6.9) lingering in someone's house ({@link Trespass}). */
		TRESPASS(Weight.LIGHT, "trespass"),
		/** (0.7.0) a vampire player seen feeding ({@link VampirePlayers}). */
		BLOODLETTING(Weight.HEAVY, "bloodletting"),
		/** (0.7.121) striking one of its people ({@link Retaliation}). */
		ASSAULT(Weight.LIGHT, "assault"),
		/** (0.7.132) one of its dead robbed ({@link Looters#playerRobbed}). */
		ROBBING(Weight.MEDIUM, "robbing"),
		/** (0.7.211) contraband sold (or bought) in the street ({@link Underworld#traded}). */
		DEALING(Weight.MEDIUM, "dealing"),
		/** (0.7.211) contraband flaunted in front of a guard ({@link Underworld}). */
		CONTRABAND(Weight.MEDIUM, "contraband"),
		/** (0.7.231) death magic cast where a realm's people see ({@link Necromancy}). */
		NECROMANCY(Weight.HEAVY, "necromancy"),
		/** (0.7.231) blood magic cast where a realm's people see ({@link Hemomancy}). */
		BLOOD_MAGIC(Weight.HEAVY, "blood_magic"),
		/** (0.7.446) Powers' rival band worn where a realm that knows the band's aliens sees it ({@link Aliens#rivalBand}). */
		RIVAL_BAND(Weight.HEAVY, "rival_band"),
		/** (0.7.497) a lock picked or a locked block broken where a realm's law holds ({@link Locks}). */
		BURGLARY(Weight.MEDIUM, "burglary"),
		/** (0.7.650) fishing a Tideborn haven's waters ({@link TideFishing}). */
		POACHING(Weight.MEDIUM, "poaching"),
		/** A forged pass or pardon shown to a guard who saw through it ({@link ForgedPapers}). */
		FORGERY(Weight.MEDIUM, "forgery"),
		/** A captive made into a great foe by blood magic ({@link BruteRite}): the heaviest crime there is. */
		UNMAKING(Weight.HEAVY, "unmaking"),
		/** (gb-customs) a sacred cherry felled in Blossom land ({@link Customs#sacred}). */
		FELLING(Weight.LIGHT, "felling"),
		/** (gb-customs) water drawn in the sands' land without paying its toll ({@link Customs}). */
		WATER(Weight.LIGHT, "water"),
		/** (gb-tent) someone else's homestead broken into where a realm's law holds ({@link Homesteads}). */
		HOMESTEAD(Weight.LIGHT, "vandal"),
		/** Someone unwilling led off by the hand ({@link HandInHand}). */
		DRAGGING(Weight.MEDIUM, "dragging"),
		/** (Andy's pick D10) the seal broken on a crown's letter, where its people see ({@link WaylaidPost}). */
		MAIL(Weight.MEDIUM, "mail"),
		/** (Andy's water pick a1) filth thrown down a town's well ({@link Wells}). */
		WELL(Weight.MEDIUM, "well"),
		/**
		 * A town's mill horse ridden or led off ({@link MillHorses}). Andy, 2026-12-09: "they should see that as theft, they
		 * also NEVER tolerate it": an outlaw's crime, never let go however well they're liked, and found out even unseen.
		 */
		HORSE(Weight.HEAVY, "horse_theft"),
		/** A painting lifted off a realm's wall ({@link PaintingTheft}): weighed by the work, a masterwork heavy. */
		PAINTING(Weight.MEDIUM, "theft"),
		/**
		 * Something slipped into a downed or tied person's pockets where its people see (Andy's pick x4, 2026-12-16): cried out
		 * like a theft, and finding it on them clears nobody ({@link StolenGoods#seenPlanted}).
		 */
		PLANTING(Weight.MEDIUM, "planting"),
		/** A child carried off over a player's shoulder where its people hear it cry ({@link ChildSnatching}, Andy 2026-12-16). */
		KIDNAP(Weight.HEAVY, "kidnap"),
		/**
		 * Writing in blood on a realm's walls or ground where its people see (Kitchen's {@code BloodWriting}, Andy's pick
		 * 2026-12-17): its guards take it for the forbidden arts, a small crime.
		 */
		BLOOD_WRITING(Weight.LIGHT, "blood_writing"),
		/** Drinking from the dead or eating them where a realm's people see (Andy, 2026-12-27, {@link DeadEaters}). */
		DESECRATION(Weight.MEDIUM, "desecration"),
		/**
		 * A realm's wall battered by a player's engine or ram while not at war with it (Andy's walled-city pick s4,
		 * 2026-12-22): its guards come for them and their standing drops ({@link WallCrimes}).
		 */
		WALLS(Weight.MEDIUM, "wall_breaking"),
		/**
		 * A player's blasts wrecking a realm's buildings (Andy's destruction pick b1, {@link Strikes}): weighed by how much
		 * broke, so the weight given beside it counts, not this one.
		 */
		WRECKING(Weight.MEDIUM, "wrecking"),
		/** A picture sprayed on as graffiti where a realm's law holds (Andy's Immersive Paintings pick i3, {@link ImmersiveArt}). */
		GRAFFITI(Weight.LIGHT, "vandal");

		final Weight weight;
		public final String cry;

		Crime(Weight weight, String cry) {
			this.weight = weight;
			this.cry = cry;
		}
	}

	/** Faction id → the last day goods were found missing from its stores (a theft nobody saw). On the overworld. */
	static final AttachmentType<Map<String, Long>> MISSING = AttachmentRegistry.create(JaymosKingdoms.id("goods_missing"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Per player: faction id → game time their guards stop hunting them (outlaws have the longest). Saved. */
	static final AttachmentType<Map<String, Long>> WANTED = AttachmentRegistry.create(JaymosKingdoms.id("wanted"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/**
	 * A look into a faction's storage: what the container and the player's own pack held when it was opened (only what
	 * moved between the two counts, so a builder loading from the same chest isn't blamed on them), and whether the
	 * container's screen has been seen open.
	 */
	private static final class Opened {
		final int faction;
		final BlockPos pos;
		final Map<Item, Integer> before, pack;
		final long at;
		boolean shown;

		Opened(int faction, BlockPos pos, Map<Item, Integer> before, Map<Item, Integer> pack, long at) {
			this.faction = faction;
			this.pos = pos;
			this.before = before;
			this.pack = pack;
			this.at = at;
		}
	}

	/** A theft nobody saw, noticed later. */
	private record Notice(UUID player, int faction, long at) {
	}

	/** The crimes that take something, whose goods carry the realm's mark ({@link StolenGoods}). */
	static final java.util.Set<Crime> THEFTS = java.util.EnumSet.of(Crime.TAKE, Crime.CHEST, Crime.STOREHOUSE, Crime.PICKPOCKET,
		Crime.SADDLEBAG, Crime.ROBBING, Crime.HORSE, Crime.PAINTING);

	private static final Map<UUID, Opened> OPEN = new HashMap<>();
	private static final List<Notice> NOTICES = new ArrayList<>();
	/** Player + faction → gifts counted today (reputation points), and on which day. */
	private static final Map<String, int[]> GIFTS = new HashMap<>();
	/** A fire a player may have just lit (flint and steel or a fire charge), checked a tick later. */
	private record Kindled(UUID player, BlockPos pos, long at) {
	}

	/** Townsfolk set on an arsonist: who, until when, and when each may hit next. */
	private static final class Riot {
		final int faction;
		final long until;
		long nextBlow;
		final Map<UUID, Long> rioters = new HashMap<>();

		Riot(int faction, long until) {
			this.faction = faction;
			this.until = until;
		}
	}

	private static final List<Kindled> KINDLED = new ArrayList<>();
	/** Arsonist → the crowd after them. */
	private static final Map<UUID, Riot> RIOTS = new HashMap<>();

	private Theft() {
	}

	/** (0.7.205) Flint struck on one of Powers' rocks (flint in one hand, a rock in the other) lights fires too. */
	private static boolean strikesFlint(Player player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		return main.is(Items.FLINT) && powersRock(off) || powersRock(main) && off.is(Items.FLINT);
	}

	private static boolean powersRock(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals("jaymospowers") && id.getPath().endsWith("_rock");
	}

	/** Whether {@code player} is lighting a fire with what's in {@code hand}: flint and steel, a fire charge, flint struck on a rock. */
	public static boolean lightsFire(Player player, InteractionHand hand) {
		return player.getItemInHand(hand).is(Items.FLINT_AND_STEEL) || player.getItemInHand(hand).is(Items.FIRE_CHARGE) || strikesFlint(player);
	}

	/** Whether a fire {@code player} lit at {@code pos} would be arson ({@link #kindled}, before it catches): where a faction's law holds, off a hearth. */
	public static boolean arson(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (player.isCreative() || level != Factions.level(level.getServer()) || level.getBlockState(pos.below()).is(BlockTags.INFINIBURN_OVERWORLD)) {
			return false;
		}
		Faction f = lawAt(level, pos);
		return f != null && !exempt(player, f);
	}

	/** Whether opening the container at {@code pos} is going through someone else's stores ({@link #opened}): a faction's, not placed by them, nor theirs to take from. */
	public static boolean rummages(ServerPlayer player, ServerLevel level, BlockPos pos) {
		Faction f = Factions.storageOwner(level.getServer(), pos);
		return f != null && !f.fallen() && level == Factions.level(level.getServer()) && level.getBlockEntity(pos) instanceof Container
			&& !Placed.byPlayer(player, level, pos, level.getBlockState(pos)) && !player.isCreative() && !exempt(player, f);
	}

	static void register() {
		CrimeWord.register();
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server && !(sp.isSecondaryUseActive() && !sp.getItemInHand(hand).isEmpty())) {
				// (a home's chest gets its private papers the first time it's opened, before what's in it is counted)
				// (and a staged scene's chest its crumb: StagedScenes)
				StagedScenes.opened(sp, server, hit.getBlockPos());
				PrivatePapers.opened(sp, server, hit.getBlockPos());
				opened(sp, server, hit.getBlockPos());
			}
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server && server == Factions.level(server.getServer()) && lightsFire(sp, hand)) {
				KINDLED.add(new Kindled(sp.getUUID(), hit.getBlockPos().relative(hit.getDirection()).immutable(), server.getGameTime()));
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				broke(sp, server, pos, state, entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer killer && entity.level() instanceof ServerLevel level) {
				killed(killer, level, entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			// (0.7.361) a spar with a Valor villager is no assault
			if (source.getEntity() instanceof ServerPlayer player && !hitBack(player, entity) && !ValorFolk.sparring(player, entity)
				&& !com.jaymoskingdoms.forms.GuardDrills.sparring(player, entity) && !com.jaymoskingdoms.forms.Duels.dueling(player, entity) && entity.level() instanceof ServerLevel level) {
				// (0.7.121) not one of a crowd after an arsonist: they may fight back
				Retaliation.struck(player, level, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Theft::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OPEN.clear();
			NOTICES.clear();
			GIFTS.clear();
			KINDLED.clear();
			RIOTS.clear();
		});
	}

	// ---- queries for other systems ------------------------------------------------------------------------------

	/** {@code player} is hunted by {@code faction}'s guards right now (a medium crime or worse, seen). */
	public static boolean wanted(ServerPlayer player, int faction) {
		return until(player, faction) > player.level().getGameTime();
	}

	/** (For Jaymo's Powers' Patrol) When the last of {@code player}'s wanted times runs out (0: never wanted); a new crime moves it on. */
	public static long wantedUntil(ServerPlayer player) {
		long last = 0L;
		for (long until : player.getAttachedOrElse(WANTED, Map.of()).values()) {
			last = Math.max(last, until);
		}
		return last;
	}

	/** {@code player} is an outlaw in {@code faction} (a heavy crime, seen, not yet forgotten). */
	public static boolean outlaw(ServerPlayer player, int faction) {
		long until = until(player, faction);
		return until > 0L && until - player.level().getGameTime() > HUNT_TICKS;
	}

	/** (0.7.62) When {@code faction}'s guards stop hunting {@code player} (0: they aren't): a masked stranger's is the costume's ({@link Identities}). */
	private static long until(ServerPlayer player, int faction) {
		String persona = Identities.persona(player, faction);
		if (persona != null) {
			return Identities.wantedUntil(player.level().getServer(), persona, faction);
		}
		Long until = player.getAttachedOrElse(WANTED, Map.of()).get(Integer.toString(faction));
		return until == null ? 0L : until;
	}

	/** (0.7.62) {@code faction} hunts {@code player} until at least {@code until}: them, or the costume they're masked in there. */
	private static void markWanted(ServerPlayer player, int faction, long until) {
		String persona = Identities.persona(player, faction);
		if (persona != null) {
			Identities.markWanted(player.level().getServer(), persona, faction, until);
			return;
		}
		Map<String, Long> wanted = new HashMap<>(player.getAttachedOrElse(WANTED, Map.of()));
		wanted.merge(Integer.toString(faction), until, Math::max);
		player.setAttached(WANTED, Map.copyOf(wanted));
	}

	/** (0.7.211) {@code faction} calls off its hunt for {@code player} (or for the costume they're masked in there): they've been dealt with ({@link Busts}). */
	public static void clearWanted(ServerPlayer player, int faction) {
		String persona = Identities.persona(player, faction);
		if (persona != null) {
			Identities.clearWanted(player.level().getServer(), persona, faction);
		}
		Map<String, Long> wanted = new HashMap<>(player.getAttachedOrElse(WANTED, Map.of()));
		if (wanted.remove(Integer.toString(faction)) != null) {
			player.setAttached(WANTED, Map.copyOf(wanted));
		}
	}

	/** {@code who} is one of a crowd set on an arsonist (they leave the fire to others), or (0.7.121) in a brawl ({@link Retaliation}). */
	public static boolean rioting(LivingEntity who) {
		if (Retaliation.brawling(who)) {
			return true;
		}
		for (Riot riot : RIOTS.values()) {
			if (riot.rioters.containsKey(who.getUUID())) {
				return true;
			}
		}
		return false;
	}

	// ---- what counts --------------------------------------------------------------------------------------------

	/** Whose law holds at {@code pos} (null where none does, or in a camp). */
	public static @Nullable Faction lawAt(ServerLevel level, BlockPos pos) {
		Faction f = Factions.around(level.getServer(), level, pos, Villages.VILLAGE_RADIUS);
		return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
	}

	/** {@code player} answers to no one here: creative, or of rank enough in the faction to take from its stores. */
	public static boolean exempt(ServerPlayer player, Faction f) {
		// (0.7.62: not in a mask they don't see through)
		return player.isSpectator() || !Identities.hidden(player, f.id()) && Storage.mayTake(player, f);
	}

	private static void opened(ServerPlayer player, ServerLevel level, BlockPos pos) {
		Faction f = Factions.storageOwner(level.getServer(), pos);
		if (f == null && level.getBlockEntity(pos) instanceof Container && !(level.getBlockEntity(pos) instanceof Strongbox.Entity)) {
			// (someone's chest at home, by their bed: taking from it is theft too, and what's taken is marked)
			Faction law = lawAt(level, pos);
			f = law != null && StolenGoods.homeChest(level, pos) ? law : null;
		}
		if (f == null || f.fallen() || level != Factions.level(level.getServer()) || !(level.getBlockEntity(pos) instanceof Container c)
			|| Placed.byPlayer(player, level, pos, level.getBlockState(pos))) {
			// (0.5.46) a chest you placed yourself is yours to open
			return;
		}
		OPEN.put(player.getUUID(), new Opened(f.id(), pos.immutable(), counts(c), counts(player.getInventory()), level.getGameTime()));
	}

	private static Map<Item, Integer> counts(Container c) {
		Map<Item, Integer> out = new HashMap<>();
		for (int slot = 0; slot < c.getContainerSize(); slot++) {
			ItemStack stack = c.getItem(slot);
			if (!stack.isEmpty()) {
				out.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		return out;
	}

	/** The container's closed: what was taken is a theft (if they had no right), what was put in a gift. */
	private static void closed(ServerPlayer player, ServerLevel level, Opened open) {
		Faction f = Factions.get(level.getServer(), open.faction);
		if (f == null || !(level.getBlockEntity(open.pos) instanceof Container c)) {
			return;
		}
		Map<Item, Integer> after = counts(c);
		Map<Item, Integer> pack = counts(player.getInventory());
		int taken = 0, given = 0;
		for (var e : open.before.entrySet()) {
			int out = Math.max(0, e.getValue() - after.getOrDefault(e.getKey(), 0));
			int gained = Math.max(0, pack.getOrDefault(e.getKey(), 0) - open.pack.getOrDefault(e.getKey(), 0));
			taken += Math.min(out, gained);
		}
		for (var e : after.entrySet()) {
			int in = Math.max(0, e.getValue() - open.before.getOrDefault(e.getKey(), 0));
			int lost = Math.max(0, open.pack.getOrDefault(e.getKey(), 0) - pack.getOrDefault(e.getKey(), 0));
			given += Math.min(in, lost);
		}
		if (taken > given && Wars.plunder(player, level, f, taken - given)) {
			// (at war: plunder, not theft)
			return;
		}
		if (given > taken) {
			gift(player, level, f, given - taken);
		} else if (!exempt(player, f)) {
			if (taken > 0) {
				// (what was taken carries the realm's mark: its merchants and guards will know it)
				for (var e : open.before.entrySet()) {
					int out = Math.max(0, e.getValue() - after.getOrDefault(e.getKey(), 0));
					int gained = Math.max(0, pack.getOrDefault(e.getKey(), 0) - open.pack.getOrDefault(e.getKey(), 0));
					StolenGoods.markTaken(player, level, e.getKey(), Math.min(out, gained), f);
				}
				commit(player, level, f, Crime.TAKE, open.pos, taken >= HEAVY_TAKE_ITEMS ? Weight.HEAVY : null, true);
			} else {
				commit(player, level, f, Crime.RUMMAGE, open.pos, null, false);
			}
		}
	}

	/** Items given to a faction's storage: reputation (and a member's standing), a little at a time. */
	private static void gift(ServerPlayer player, ServerLevel level, Faction f, int items) {
		int points = items / GIFT_ITEMS_PER_POINT;
		if (points <= 0) {
			return;
		}
		long day = level.getGameTime() / 24000L;
		int[] today = GIFTS.computeIfAbsent(player.getUUID() + "|" + f.id(), k -> new int[] {(int)day, 0});
		if (today[0] != (int)day) {
			today[0] = (int)day;
			today[1] = 0;
		}
		points = Math.min(points, GIFT_DAILY_CAP - today[1]);
		if (points <= 0) {
			return;
		}
		today[1] += points;
		Reputation.change(player, f, points);
		Faction.Member member = f.member(player.getUUID());
		if (member != null) {
			KingdomEvents.standing(level.getServer(), player, f, member.standing() + points);
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.theft.gift", f.name()).withStyle(ChatFormatting.GREEN));
	}

	/** (0.7.497) {@code player} picked the lock at {@code pos}: burglary if its realm's people see it (heavy against a storehouse). */
	static void burgled(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		if (player.isCreative() || level != Factions.level(level.getServer()) || Placed.byPlayer(player, level, pos, state)) {
			return;
		}
		Faction owner = Factions.storageOwner(level.getServer(), pos);
		Faction f = owner != null ? owner : lawAt(level, pos);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || exempt(player, f)) {
			return;
		}
		commit(player, level, f, Crime.BURGLARY, pos, owner != null ? Weight.HEAVY : null, false);
		// (whoever of the house sees it holds it against them)
		Foes.homeRobbed(level, player, pos);
	}

	private static void broke(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity entity) {
		Crime crime = blockCrime(player, level, pos, state, entity);
		Placed.forget(level, pos);
		if (crime == null) {
			return;
		}
		Faction owner = Factions.storageOwner(level.getServer(), pos);
		Faction f = owner != null ? owner : lawAt(level, pos);
		commit(player, level, f, crime, pos, crime == Crime.BURGLARY && owner != null ? Weight.HEAVY : null, false);
	}

	/**
	 * Called by Powers (reflection): {@code player} lifted the block at {@code pos} out of the world with their nanites
	 * (Andy's nanite pick H1): whatever breaking it would have been, before it went. True if it was a crime.
	 */
	public static boolean lifted(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		Crime crime = blockCrime(player, level, pos, state, level.getBlockEntity(pos));
		if (crime == null) {
			return false;
		}
		Faction owner = Factions.storageOwner(level.getServer(), pos);
		Faction f = owner != null ? owner : lawAt(level, pos);
		commit(player, level, f, crime, pos, crime == Crime.BURGLARY && owner != null ? Weight.HEAVY : null, false);
		return true;
	}

	/**
	 * {@code player} helped run a log into the door, gate or trapdoor at {@code pos} until it broke ({@link LogCarry}): breaking
	 * in, wherever a realm's law holds (a home, its storehouse, its gate), unless they're at war with it (Andy's pick n3).
	 * Their own door, or a homestead's they may break, is no crime. True if it was one.
	 */
	public static boolean rammed(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		Crime crime = blockCrime(player, level, pos, state, level.getBlockEntity(pos));
		Faction owner = Factions.storageOwner(level.getServer(), pos);
		Faction f = owner != null ? owner : lawAt(level, pos);
		if (crime == null) {
			if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || exempt(player, f) || Placed.byPlayer(player, level, pos, state)
				|| Homesteads.mayBreak(player, level, pos, state, level.getBlockEntity(pos))) {
				return false;
			}
			crime = Crime.BURGLARY;
		}
		if (f == null) {
			return false;
		}
		commit(player, level, f, crime, pos, crime == Crime.BURGLARY && owner != null ? Weight.HEAVY : null, false);
		return true;
	}

	/** The crime breaking the block at {@code pos} is for {@code player}, or null if it's none (also asked before the break, {@link Vows}). */
	public static @Nullable Crime blockCrime(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity entity) {
		// (gb-tent) and the land's own blocks in your own homestead are yours (never anyone's goods there)
		if (Placed.byPlayer(player, level, pos, state) || Homesteads.mayBreak(player, level, pos, state, entity)) {
			// (0.5.46) breaking a block you placed yourself is no crime
			return null;
		}
		Faction owner = Factions.storageOwner(level.getServer(), pos);
		Faction f = owner != null ? owner : lawAt(level, pos);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || exempt(player, f)) {
			return null;
		}
		if (Locks.lockedAgainst(level, pos, state, entity, player)) {
			// (0.7.497) a locked door, gate, trapdoor or chest broken open is burglary
			return Crime.BURGLARY;
		}
		if (owner == null && Homesteads.ownerAt(level, pos) != null) {
			// (gb-tent) the realm's people count a homestead its holder's: breaking into another's is vandalism
			return Crime.HOMESTEAD;
		}
		Crime crime;
		if (owner != null) {
			crime = Crime.STOREHOUSE;
		} else if (state.is(Blocks.BELL)) {
			crime = Crime.BELL;
		} else if (state.is(BlockTags.BEDS)) {
			crime = Crime.BED;
		} else if (entity instanceof Container) {
			crime = Crime.CHEST;
		} else if (PoiTypes.forState(state).map(h -> h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).orElse(false)) {
			crime = Crime.JOB_BLOCK;
		} else if (state.is(BlockTags.CROPS)) {
			crime = Crime.CROP;
		} else if (Customs.sacred(level, f, state)) {
			crime = Crime.FELLING;
		} else {
			return null;
		}
		return crime;
	}

	/** A fire {@code player} lit at {@code pos} (it caught): arson, where a faction's law holds (a hearth doesn't count). */
	private static void kindled(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (!level.getBlockState(pos).is(BlockTags.FIRE) || level.getBlockState(pos.below()).is(BlockTags.INFINIBURN_OVERWORLD)
			|| player.isCreative()) {
			return;
		}
		Faction f = lawAt(level, pos);
		if (f == null || exempt(player, f)) {
			return;
		}
		commit(player, level, f, Crime.ARSON, pos, null, false);
	}

	/** (0.7.206) A firebomb {@code player} threw burst at {@code pos}: arson, where a faction's law holds, whether or not anything caught. */
	public static void firebombed(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (player.isCreative()) {
			return;
		}
		Faction f = lawAt(level, pos);
		if (f == null || exempt(player, f)) {
			return;
		}
		commit(player, level, f, Crime.ARSON, pos, null, false);
	}

	/**
	 * {@code player} worked magic at {@code pos} (read a spell scroll): a crime where a kingdom that shuns magic holds the
	 * law, whoever they are, short of its ruler.
	 */
	public static void sorcery(ServerPlayer player, ServerLevel level, BlockPos pos) {
		Faction f = lawAt(level, pos);
		if (f == null || f.type() != FactionType.KINGDOM || Sorcery.believesInMagic(f) || player.isCreative() || player.isSpectator()
			|| Crowns.rules(level.getServer(), f, player.getUUID())) {
			return;
		}
		commit(player, level, f, Crime.SORCERY, pos, null, false);
	}

	/**
	 * (0.7.231) Death or blood magic cast in a realm's land ({@link ForbiddenArts}): a crime in every kingdom, even one that
	 * holds with magic, and a heavy one, if any of its people see it. Barbarians and the wilds don't care.
	 */
	static void forbidden(ServerPlayer player, ServerLevel level, BlockPos pos, boolean blood) {
		Faction f = lawAt(level, pos);
		if (f == null || f.type() != FactionType.KINGDOM || player.isCreative() || player.isSpectator()) {
			return;
		}
		commit(player, level, f, blood ? Crime.BLOOD_MAGIC : Crime.NECROMANCY, pos, null, false);
	}

	/** How far (blocks) villagers who see someone writing in blood take fright. */
	static final double BLOOD_WRITING_SEEN = 16.0;

	/**
	 * {@code player} is writing in blood at {@code pos} (Jaymo's Kitchen tells us now and then): villagers who see it are
	 * afraid and run from it, and in a kingdom's land its guards take it for the forbidden arts, a small crime.
	 */
	static void bloodWriting(ServerPlayer player, BlockPos pos) {
		if (player.isCreative() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = Vec3.atCenterOf(pos);
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(BLOOD_WRITING_SEEN),
			x -> x.isAlive() && !x.isSleeping() && x.hasLineOfSight(player))) {
			Frights.scare(level, v, at);
		}
		Faction f = lawAt(level, pos);
		if (f != null && f.type() == FactionType.KINGDOM) {
			commit(player, level, f, Crime.BLOOD_WRITING, pos, null, false);
		}
	}

	/** Reputation lost on top of a heavy crime, seen, for making a brute of a captive; and with the settlement a villager was made from, seen or not. */
	static final int REP_UNMAKING_SEEN = -60, REP_UNMAKING_HOME = -120;

	/**
	 * A captive made into a brute ({@link BruteRite}) at {@code pos}: a heavy crime in the land's realm, with more
	 * reputation lost than any other when seen, and the settlement the villager came from ({@code home}, or null) holds it
	 * against the maker whether anyone saw or not.
	 */
	static void unmaking(ServerPlayer player, ServerLevel level, BlockPos pos, @Nullable Faction home) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		Faction f = lawAt(level, pos);
		if (f != null && f.type() == FactionType.KINGDOM) {
			boolean seen = !crimeWitnesses(level, f, player).isEmpty();
			commit(player, level, f, Crime.UNMAKING, pos, null, true);
			if (seen && !Wars.enemy(player, f)) {
				Reputation.change(player, f, REP_UNMAKING_SEEN);
			}
		}
		if (home != null && !home.fallen() && home.type() != FactionType.BARBARIAN && !Wars.enemy(player, home)) {
			Reputation.change(player, home, REP_UNMAKING_HOME);
			Approaches.suspect(player, home.id(), level.getGameTime());
		}
	}

	private static void killed(ServerPlayer killer, ServerLevel level, LivingEntity victim) {
		Faction f;
		Crime crime;
		if (victim instanceof Folk folk) {
			f = Factions.get(level.getServer(), folk.factionId());
			crime = Crime.FOLK;
		} else if (victim instanceof Villager) {
			f = lawAt(level, victim.blockPosition());
			crime = Crime.VILLAGER;
		} else if (victim instanceof IronGolem golem && !golem.isPlayerCreated()) {
			f = lawAt(level, victim.blockPosition());
			crime = Crime.GOLEM;
		} else if (victim instanceof Animal) {
			f = Factions.at(level.getServer(), level, victim.blockPosition());
			crime = Crime.LIVESTOCK;
		} else {
			return;
		}
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || killer.isCreative() || killer.isSpectator()) {
			return;
		}
		if (crime == Crime.LIVESTOCK && exempt(killer, f)) {
			return;
		}
		if (victim instanceof Folk folk && folk.leader()) {
			// (a ruler's death is its own story: see KingdomEvents)
			return;
		}
		if (SelfDefence.fairGame(victim, killer) != null) {
			// (0.7.126) a known criminal, or the crook who robbed you: no murder; nor anyone it's no assault to strike
			return;
		}
		commit(killer, level, f, crime, victim.blockPosition(), null, false);
		if (crime == Crime.VILLAGER && !crimeWitnesses(level, f, killer).isEmpty()) {
			// (0.7.109) seen: the dead one's family won't forget who did it
			Recollections.murdered(level, killer, victim);
		}
	}

	// ---- witnesses and consequences -----------------------------------------------------------------------------

	/** The faction's crime witnesses: those fond enough of the player look away. Only for crime paths. */
	public static List<LivingEntity> crimeWitnesses(ServerLevel level, Faction f, ServerPlayer player) {
		List<LivingEntity> out = witnesses(level, f, player);
		out.removeIf(e -> e instanceof Villager v && Bearings.shields(v, player));
		if (out.isEmpty() && !Blessings.unseen(player)) {
			// (nobody's eyes, but a trapped home's Sentry Eye had them in sight)
			LivingEntity told = HomeTraps.saw(level, f, player);
			if (told != null && !(told instanceof Villager v && Bearings.shields(v, player))) {
				out.add(told);
			}
		}
		return out;
	}

	/** The faction's people who see {@code player} now, nearest first (everyone, fond or not). */
	public static List<LivingEntity> witnesses(ServerLevel level, Faction f, ServerPlayer player) {
		// (0.7.509) the Ash Whisperer's Smoke and Whispers: nobody bears witness
		if (Blessings.unseen(player)) {
			return new ArrayList<>();
		}
		// (0.7.102) a hood hides you from farther off, on top of sneaking
		double range = (player.isShiftKeyDown() ? WITNESS_RANGE * Skills.sneakFactor(player, SNEAK_FACTOR) : WITNESS_RANGE) * Identities.hoodSight(player) * Turning.witnessRange(player);
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range), LivingEntity::isAlive)) {
			boolean ours = e instanceof Folk folk ? folk.factionId() == f.id() : e instanceof Villager || (e instanceof IronGolem g && !g.isPlayerCreated());
			if (!ours || e.isSleeping() || e.distanceTo(player) > range) {
				continue;
			}
			if (e instanceof Villager || e instanceof IronGolem) {
				// a village's people (or a realm's townsfolk) only bear witness where its law holds
				Faction theirs = lawAt(level, e.blockPosition());
				if (theirs == null || theirs.id() != f.id()) {
					continue;
				}
			}
			if (!e.hasLineOfSight(player)) {
				continue;
			}
			if (e.distanceTo(player) > HEAR_RANGE) {
				Vec3 look = e.getViewVector(1.0F);
				Vec3 to = player.getEyePosition().subtract(e.getEyePosition()).normalize();
				if (look.dot(to) < VIEW_COS) {
					continue;
				}
			}
			out.add(e);
		}
		out.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
		return out;
	}

	/**
	 * {@code player} did {@code crime} against {@code f} at {@code pos}. If anyone of its people saw it: reputation, a
	 * cry, guards after them (medium), outlawry (heavy). If not, and it was a theft ({@code noticeable}), it's noticed later.
	 */
	public static void commit(ServerPlayer player, ServerLevel level, Faction f, Crime crime, BlockPos pos, @Nullable Weight weight, boolean noticeable) {
		if (Wars.enemy(player, f)) {
			// (no crime against a realm at war with yours)
			return;
		}
		commit(player, level, f, crime, weight, noticeable, crimeWitnesses(level, f, player));
	}

	/** A theft nobody saw that is found out all the same (no chance about it): the town talks of it and thinks the worse of them. */
	static void noticeAlways(ServerPlayer player, ServerLevel level, Faction f) {
		NOTICES.add(new Notice(player.getUUID(), f.id(), level.getGameTime() + NOTICE_TICKS));
	}

	/**
	 * (Andy's pick x1) A theft of {@code player}'s from {@code faction} nobody saw, not yet noticed, never will be: the goods
	 * turned up on someone else. False if none was waiting to be noticed.
	 */
	static boolean forgetNotice(UUID player, int faction) {
		for (Iterator<Notice> it = NOTICES.iterator(); it.hasNext();) {
			Notice n = it.next();
			if (n.player().equals(player) && n.faction() == faction) {
				it.remove();
				return true;
			}
		}
		return false;
	}

	/** Whether goods went missing from {@code faction}'s stores or homes in the last {@code days} days (a theft noticed). */
	static boolean missingLately(MinecraftServer server, int faction, int days) {
		Long last = server.overworld().getAttachedOrElse(MISSING, Map.<String, Long>of()).get(Integer.toString(faction));
		long day = Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L);
		return last != null && day - last <= days;
	}

	/**
	 * (Andy's pick p5, {@link Banishments}) {@code player}, banished from {@code f}, is seen back in its land after their time
	 * to leave: its guards hunt them, as for a crime.
	 */
	static void banishedInside(ServerPlayer player, ServerLevel level, Faction f) {
		if (Wars.enemy(player, f)) {
			return;
		}
		long until = level.getGameTime() + HUNT_TICKS;
		if (until(player, f.id()) < until) {
			markWanted(player, f.id(), until);
		}
		pursue(level, f, player);
	}

	/** {@link #commit}, with who saw it already worked out (a pickpocket's mark knows, or doesn't, whatever way they face). */
	public static void commit(ServerPlayer player, ServerLevel level, Faction f, Crime crime, @Nullable Weight weight, boolean noticeable, List<LivingEntity> seen) {
		// (0.7.225) nor against your own realm, if you wear its crown
		if (Wars.enemy(player, f) || Crowns.rules(level.getServer(), f, player.getUUID())) {
			return;
		}
		Weight w = weight != null ? weight : crime.weight;
		// (Andy's pick B1) the place keeps it, for a soul fire lantern to show
		Echoes.crime(player, level, crime);
		// (0.7.535) a crime breaks commandments, seen or not
		Commandments.crime(player, crime, !seen.isEmpty(), w == Weight.HEAVY);
		Paladins.crime(player, crime.name());
		if (!seen.isEmpty() && THEFTS.contains(crime)) {
			// (Andy's pick x2) what they took here today was seen taken: finding it on someone else won't clear them
			StolenGoods.seenTaking(player, f);
		}
		if (!seen.isEmpty()) {
			// (0.7.102) a hood is a fragile mask: seen close, face on, in the light, it is you
			Identities.recognise(level, player, f, seen, null);
			// (0.5.39) word gets round: its people will ask about it
			Approaches.suspect(player, f.id(), level.getGameTime());
		}
		if (seen.isEmpty()) {
			if (noticeable && crime != Crime.PICKPOCKET) {
				// (0.5.52) a theft nobody saw is Stealth practice (a pickpocket's counts in Pickpocket)
				Skills.unseenTheft(player, level.getGameTime());
			}
			if (noticeable && !Skills.ghost(player) && level.getRandom().nextFloat() < NOTICE_CHANCE) {
				NOTICES.add(new Notice(player.getUUID(), f.id(), level.getGameTime() + NOTICE_TICKS));
			}
			return;
		}
		// (0.5.42) golems can't speak: one that saw it only groans, unless someone else saw it too and cries out
		LivingEntity witness = seen.stream().filter(e -> !(e instanceof IronGolem)).findFirst().orElse(seen.getFirst());
		// (0.7.109) each who saw it remembers it
		Recollections.crime(player, seen, crime.cry);
		// (Andy's pick h9) and it's on the realm's charge sheet, with who saw it, for the hearing if they're ever taken in
		Hearings.note(player, f, crime.cry, Hearings.points(w), seen, false);
		if (!(witness instanceof IronGolem)) {
			wakeAndTell(level, f, player, witness, crime.cry);
		}
		if (crime == Crime.ARSON) {
			riot(level, f, player);
		}
		// with no guard in earshot, a witness runs to tell one, and the law waits for them (CrimeWord)
		if (CrimeWord.run(level, player, f, crime.cry, w, seen, witness)) {
			return;
		}
		CrimeWord.spread(level, player, f, crime.cry, seen);
		lawKnows(player, level, f, crime.cry, w, witness);
	}

	/**
	 * {@code f}'s law hears of {@code player}'s crime ({@code cry}, of weight {@code w}): {@code crier} cries it out, the realm
	 * thinks less of them, and a medium or heavy one makes them wanted, with a bounty, and sets the guards near them on them.
	 * At once when a witness cries out within a guard's earshot; when a runner reaches a guard ({@link CrimeWord}) otherwise.
	 */
	static void lawKnows(ServerPlayer player, ServerLevel level, Faction f, String cry, Weight w, LivingEntity crier) {
		Component words = Component.translatable("message.jaymoskingdoms.theft.cry." + cry + "." + level.getRandom().nextInt(SHOUT_VARIANTS));
		Speech.say(level, crier, words, w == Weight.LIGHT ? Speech.YELLOW : Speech.RED, SHOUT_RANGE);
		level.playSound(null, crier.getX(), crier.getY(), crier.getZ(), crier instanceof IronGolem ? SoundEvents.IRON_GOLEM_HURT
			: SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.2F, w == Weight.HEAVY ? 0.8F : 1.0F);
		// no "you were seen" in chat: the player finds out from the cry, the gossip, and the guards
		Reputation.change(player, f, w.rep);
		// (Andy's noble tyrant, q9, q11) seen and cried: proven, on his books
		NobleTyrants.proven(player, f);
		if (w == Weight.LIGHT) {
			return;
		}
		// (0.7.509) the Ash Whisperer's Short Memories
		long until = level.getGameTime() + Blessings.wantedTicks(player, w == Weight.HEAVY ? OUTLAW_TICKS : HUNT_TICKS);
		markWanted(player, f.id(), until);
		// no chat line: the town gossips about them by name (or by the mask's), heard by any player who comes near two of its folk
		gossip(player, f, w == Weight.HEAVY ? "outlaw" : "wanted", Component.translatable("recall.jaymoskingdoms.crime." + cry));
		if (w == Weight.HEAVY) {
			// word of it goes down the King's Roads to the towns beyond
			CrimeWord.road(level, player, f, cry);
			PlayerStory.add(player, PlayerStory.Kind.OUTLAW, cry, f);
		}
		// (0.7.125) a price on their head (or their mask's)
		Bounties.crimeBy(player, level, f, w == Weight.HEAVY, cry);
		pursue(level, f, player);
	}

	/**
	 * Two of {@code f}'s folk gossip about {@code player}, by the name {@code f} knows them by (a mask's, if masked), over
	 * {@code what} they did: a line and a reply of {@code talk.jaymoskingdoms.crime_gossip.<kind>}.
	 */
	static void gossip(ServerPlayer player, Faction f, String kind, Component what) {
		Component name = Identities.nameTo(player, f.id());
		net.minecraft.util.RandomSource random = player.getRandom();
		Overheard.gossip(player.level().getServer(), f.id(), List.of(
			Component.translatable("talk.jaymoskingdoms.crime_gossip." + kind + "." + random.nextInt(GOSSIP_LINES), name, what, f.name()),
			Component.translatable("talk.jaymoskingdoms.crime_gossip." + kind + ".reply." + random.nextInt(GOSSIP_LINES), name, what, f.name())));
	}

	/** What {@code f}'s folk say of goods gone missing from their stores, for a few days after it's noticed; else null. */
	static @Nullable Component missingTalk(ServerLevel level, @Nullable Faction f, net.minecraft.util.RandomSource random) {
		if (f == null) {
			return null;
		}
		Long last = level.getServer().overworld().getAttachedOrElse(MISSING, Map.<String, Long>of()).get(Integer.toString(f.id()));
		long day = Math.floorDiv(level.getServer().overworld().getOverworldClockTime(), 24000L);
		if (last == null || day - last > MISSING_TALK_DAYS) {
			return null;
		}
		return Component.translatable("talk.jaymoskingdoms.crime_gossip.missing.rumour." + random.nextInt(GOSSIP_LINES));
	}

	/**
	 * (0.6.2) {@code f}'s guards are set on {@code player} for {@code ticks} without a crime (defying a tyrant's guard,
	 * slandering a paranoid king): wanted, and the guards nearby come for them.
	 */
	public static void arrest(ServerPlayer player, ServerLevel level, Faction f, long ticks) {
		if (Wars.enemy(player, f)) {
			return;
		}
		if (Captives.pardon(player, f)) {
			// (0.7.100) they owe you for one you brought home: this once, they let it go
			return;
		}
		markWanted(player, f.id(), level.getGameTime() + ticks);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.guard.arrest", f.name(), ticks / 20).withStyle(ChatFormatting.RED));
		pursue(level, f, player);
	}

	/**
	 * (0.7.581) {@code f}'s faithful cast {@code player} out ({@link CastOut}): an outlaw there however well liked, no pardon,
	 * and its guards after them now. Not a realm at war with theirs, nor their own crown's.
	 */
	public static void castOut(ServerPlayer player, ServerLevel level, Faction f) {
		if (Wars.enemy(player, f) || Crowns.rules(level.getServer(), f, player.getUUID())) {
			return;
		}
		long until = level.getGameTime() + OUTLAW_TICKS;
		if (until(player, f.id()) < until) {
			markWanted(player, f.id(), until);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.cast_out", f.name()).withStyle(ChatFormatting.DARK_RED));
		}
		pursue(level, f, player);
	}

	/**
	 * {@code witness} wakes the nearest of {@code f}'s sleepers within {@link #WAKE_RANGE} and tells them: they get up, come
	 * over, and remember the crime as hearsay. So a crime at night is known to more than the one who saw it.
	 */
	private static void wakeAndTell(ServerLevel level, Faction f, ServerPlayer player, LivingEntity witness, String cry) {
		LivingEntity sleeper = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, witness.getBoundingBox().inflate(WAKE_RANGE),
			x -> x.isAlive() && x.isSleeping() && Recollections.rememberer(x) && x.distanceTo(witness) <= WAKE_RANGE)) {
			Faction law = e instanceof Folk ? null : lawAt(level, e.blockPosition());
			boolean ours = e instanceof Folk folk ? folk.factionId() == f.id() : law != null && law.id() == f.id();
			if (ours && (sleeper == null || e.distanceToSqr(witness) < sleeper.distanceToSqr(witness))) {
				sleeper = e;
			}
		}
		if (sleeper == null) {
			return;
		}
		ChestNoise.wakeToHear(level, sleeper, player, witness.blockPosition());
		Recollections.rememberHeard(sleeper, player, Recollections.Kind.CRIME, Component.translatable("recall.jaymoskingdoms.crime." + cry),
			witness.getName().getString());
	}

	/** Its guards, archers and golems near {@code player} turn on them. */
	private static void pursue(ServerLevel level, Faction f, ServerPlayer player) {
		AABB around = player.getBoundingBox().inflate(PURSUIT_RANGE);
		for (Folk guard : level.getEntitiesOfClass(Folk.class, around, x -> x.isAlive() && x.factionId() == f.id() && x.combatant())) {
			if (guard.getTarget() == null || !guard.getTarget().isAlive()) {
				guard.setTarget(player);
			}
		}
		for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, around, g -> g.isAlive() && !g.isPlayerCreated())) {
			Faction theirs = lawAt(level, golem.blockPosition());
			if (theirs != null && theirs.id() == f.id() && golem.getTarget() == null) {
				golem.setTarget(player);
			}
		}
	}

	/** {@code f}'s grown villagers and civilians near {@code player} turn on them. */
	private static void riot(ServerLevel level, Faction f, ServerPlayer player) {
		Riot riot = new Riot(f.id(), level.getGameTime() + RIOT_TICKS);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RIOT_RANGE), LivingEntity::isAlive)) {
			if (e.isBaby() || e.isSleeping() || e.distanceTo(player) > RIOT_RANGE) {
				continue;
			}
			boolean ours;
			if (e instanceof Folk folk) {
				ours = folk.factionId() == f.id() && !folk.combatant() && !folk.leader();
			} else if (e instanceof Villager) {
				Faction theirs = lawAt(level, e.blockPosition());
				ours = theirs != null && theirs.id() == f.id();
			} else {
				ours = false;
			}
			if (ours) {
				riot.rioters.put(e.getUUID(), 0L);
				if (e instanceof net.minecraft.world.entity.Mob mob) {
					mob.setAggressive(true);
				}
			}
		}
		if (riot.rioters.isEmpty()) {
			return;
		}
		RIOTS.put(player.getUUID(), riot);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.theft.riot", f.name()).withStyle(ChatFormatting.RED));
	}

	private static void calmRioter(ServerLevel level, UUID id) {
		if (level.getEntity(id) instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			if (Comrades.target(v) == null && !Retaliation.brawling(v)) {
				v.setAggressive(false);
			}
		} else if (level.getEntity(id) instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
			if (Comrades.target(mob) == null && !Retaliation.brawling(mob)) {
				mob.setAggressive(false);
			}
		}
	}

	/** {@code player} struck {@code victim}: if it's one of the crowd after them, the crowd scatters (true). */
	private static boolean hitBack(ServerPlayer player, LivingEntity victim) {
		Riot riot = RIOTS.get(player.getUUID());
		if (riot != null && riot.rioters.containsKey(victim.getUUID())) {
			RIOTS.remove(player.getUUID());
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.theft.scatter").withStyle(ChatFormatting.GRAY));
			if (victim.level() instanceof ServerLevel level) {
				for (UUID id : riot.rioters.keySet()) {
					calmRioter(level, id);
				}
			}
			return true;
		}
		return false;
	}

	/** The crowds close on their arsonists and hit them. */
	private static void riots(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Riot>> it = RIOTS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Riot riot = e.getValue();
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (player == null || now > riot.until || !player.isAlive() || player.isCreative() || player.isSpectator() || player.level() != level) {
				for (UUID id : riot.rioters.keySet()) {
					calmRioter(level, id);
				}
				it.remove();
				continue;
			}
			for (Iterator<Map.Entry<UUID, Long>> r = riot.rioters.entrySet().iterator(); r.hasNext();) {
				var re = r.next();
				if (!(level.getEntity(re.getKey()) instanceof net.minecraft.world.entity.Mob mob) || !mob.isAlive() || mob.distanceTo(player) > RIOT_GIVE_UP) {
					r.remove();
					calmRioter(level, re.getKey());
					continue;
				}
				mob.setAggressive(true);
				mob.getLookControl().setLookAt(player);
				if (mob.distanceTo(player) <= RIOT_REACH) {
					if (now >= re.getValue() && now >= riot.nextBlow) {
						re.setValue(now + RIOT_PUNCH_TICKS);
						riot.nextBlow = now + RIOT_CROWD_TICKS;
						mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						player.hurtServer(level, level.damageSources().mobAttack(mob), RIOT_DAMAGE);
					}
				} else if (mob instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(player, true), RIOT_VILLAGER_SPEED, 1);
				} else {
					mob.getNavigation().moveTo(player, RIOT_FOLK_SPEED);
				}
			}
			if (riot.rioters.isEmpty()) {
				it.remove();
			}
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		// fires lit
		for (Iterator<Kindled> it = KINDLED.iterator(); it.hasNext();) {
			Kindled k = it.next();
			if (now > k.at()) {
				it.remove();
				ServerPlayer player = server.getPlayerList().getPlayer(k.player());
				if (player != null) {
					kindled(player, level, k.pos());
				}
			}
		}
		if (now % RIOT_EVERY == 0 && !RIOTS.isEmpty()) {
			riots(level, now);
		}
		// containers closed
		for (Iterator<Map.Entry<UUID, Opened>> it = OPEN.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			Opened open = e.getValue();
			if (player.containerMenu != player.inventoryMenu) {
				open.shown = true;
			} else if (now - open.at >= 2) {
				it.remove();
				if (open.shown) {
					closed(player, level, open);
				}
			}
		}
		// thefts noticed
		for (Iterator<Notice> it = NOTICES.iterator(); it.hasNext();) {
			Notice n = it.next();
			if (now < n.at()) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(n.player());
			Faction f = Factions.get(server, n.faction());
			if (f != null) {
				// no chat line: the town talks of it, in idle talk and when asked for rumours (missingTalk)
				Map<String, Long> missing = new HashMap<>(server.overworld().getAttachedOrElse(MISSING, Map.<String, Long>of()));
				missing.put(Integer.toString(f.id()), Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L));
				server.overworld().setAttached(MISSING, Map.copyOf(missing));
				Overheard.gossip(server, f.id(), List.of(
					Component.translatable("talk.jaymoskingdoms.crime_gossip.missing." + server.overworld().getRandom().nextInt(GOSSIP_LINES)),
					Component.translatable("talk.jaymoskingdoms.crime_gossip.missing.reply." + server.overworld().getRandom().nextInt(GOSSIP_LINES))));
			}
			if (player != null && f != null) {
				Reputation.change(player, f, REP_UNSEEN);
				Approaches.suspect(player, f.id(), now);
				// (held against them until the goods turn up on someone else: StolenGoods#clear)
				StolenGoods.noticed(player, f);
			}
		}
		// the hunt
		if (now % PURSUIT_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if (player.isCreative() || player.isSpectator()) {
				continue;
			}
			// (0.7.62) a masked player: the guards hunt the costume where it's wanted and they don't know who wears it
			String mask = Identities.key(player);
			if (mask != null) {
				for (var e : Identities.wantedBy(server, mask).entrySet()) {
					int id = Integer.parseInt(e.getKey());
					Faction f = e.getValue() > now ? Factions.get(server, id) : null;
					if (f != null && !f.fallen() && Identities.hidden(player, id)) {
						pursue(level, f, player);
					}
				}
			}
			Map<String, Long> wanted = player.getAttached(WANTED);
			if (wanted == null || wanted.isEmpty()) {
				continue;
			}
			Map<String, Long> still = new HashMap<>();
			for (var e : wanted.entrySet()) {
				if (e.getValue() > now) {
					still.put(e.getKey(), e.getValue());
					Faction f = Factions.get(server, Integer.parseInt(e.getKey()));
					if (f != null && !f.fallen() && !Identities.hidden(player, f.id())) {
						pursue(level, f, player);
					}
				}
			}
			if (still.size() != wanted.size()) {
				player.setAttached(WANTED, Map.copyOf(still));
			}
		}
	}
}
