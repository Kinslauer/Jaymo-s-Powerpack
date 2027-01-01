package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Necropolis;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Renown;
import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * What must be true before folk say one of the old passing lines (Andy's picks on the passing lines page, 2026-12-25): each is
 * about the player it's said to, or about something that is so in this world. {@link Quips} asks {@link #wording} which way of
 * putting a line fits this player; {@link Approaches} asks {@link #gossip} for a piece of stock gossip that's true just now, and
 * {@link #opening} for what a child or a guard at dusk says to someone they've heard of; {@link Stench} asks {@link #workSmell}.
 */
public final class PassingLines {
	// ---- tuning ----
	/** Folk talk of a camp, a goblin village or a crypt this near (blocks). */
	static final double TALKED_OF = 1500.0;
	/** Days a lost caravan is grumbled about, and a theft nobody saw. */
	static final int CARAVAN_DAYS = 6, THEFT_DAYS = 3;
	/** A hurt of your own doing is worth a remark this long after (ticks); the smell of work stays on you this long. */
	static final long OWN_DOING = 20L * 20, WORK_SMELL = 20L * 60 * 8;
	/** A smith is looked for this near (blocks) for the talk about their apprentice. */
	static final double SMITH_NEAR = 64.0;
	/** Lines for someone who came over with nothing true to tell, and for each kind of work smelt on you. */
	static final int NOTHING_LINES = 3, WORK_LINES = 2;

	/** On the Overworld: faction id → the day a caravan of theirs was last lost on the road. Saved. */
	static final AttachmentType<Map<String, Long>> CARAVAN_LOST = AttachmentRegistry.create(JaymosKingdoms.id("caravan_lost"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** On the Overworld: the Ender Dragon has been killed. Saved. */
	static final AttachmentType<Boolean> DRAGON_DEAD = AttachmentRegistry.create(JaymosKingdoms.id("dragon_dead"), b -> b.persistent(Codec.BOOL));

	/** What a player was last at that leaves a smell ("fish", "butcher", "forge"), and when; their counts when last looked at. */
	private record Work(String kind, long at) {
	}

	private static final Map<UUID, Work> WORK = new HashMap<>();
	private static final Map<UUID, int[]> COUNTED = new HashMap<>();
	private static final Map<UUID, Long> HURT_SELF = new HashMap<>();

	private PassingLines() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hurt, source, base, taken, blocked) -> {
			if (hurt instanceof ServerPlayer player && source.getEntity() == null
				&& (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_FIRE))) {
				HURT_SELF.put(player.getUUID(), player.level().getGameTime());
			}
		});
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && killed instanceof Animal) {
				WORK.put(player.getUUID(), new Work("butcher", level.getGameTime()));
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			WORK.remove(id);
			COUNTED.remove(id);
			HURT_SELF.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WORK.clear();
			COUNTED.clear();
			HURT_SELF.clear();
		});
	}

	// ---- the old knight's lines ----------------------------------------------------------------------------------------

	/**
	 * Which line {@code speaker} says to {@code player} in place of quip {@code id} (a key after {@code quips.jaymoskingdoms.},
	 * without its number), {@code id} itself if it holds as it is, or null if it isn't true of them.
	 */
	static @Nullable String wording(ServerPlayer player, Entity speaker, String id) {
		if (!(speaker instanceof LivingEntity who)) {
			return id;
		}
		return switch (id) {
			case "hold_stranger" -> heardOf(player, who) ? "hold_known" : id;
			case "horse_wit" -> ownDoing(player) ? id : null;
			case "stranger_day" -> seenBefore(player, who, "fly") ? "fly_again" : id;
			case "witch" -> raised(player, "wizard") ? "tower_child" : heardMage(player, who) ? "mage_known" : id;
			case "still_hero" -> hero(player, who) ? id : "nobody_saw";
			case "mirror" -> wearsKnownFace(player, who) ? id : null;
			default -> id;
		};
	}

	/** {@code who} has said quip {@code id} to {@code player}: what they'd remember of it next time. */
	static void said(ServerPlayer player, Entity who, String id) {
		if (id.equals("stranger_day") && who instanceof LivingEntity l) {
			PlayerStory.tell(l, player, "passing/fly");
		}
	}

	private static boolean seenBefore(ServerPlayer player, LivingEntity who, String what) {
		return Recollections.bearingOf(who, player).talks().containsKey("passing/" + what);
	}

	/** Word of {@code player} has reached {@code who}, name and all: something in their story, or what they're known for there. */
	static boolean heardOf(ServerPlayer player, LivingEntity who) {
		return !Identities.hiddenFrom(player, who)
			&& (knowsAny(player, who, c -> true, PlayerStory.Step.HEARD, PlayerStory.Step.THERE) || renown(player, who) != null);
	}

	private static boolean heardMage(ServerPlayer player, LivingEntity who) {
		return !Identities.hiddenFrom(player, who) && Classes.is(player, Classes.PlayerClass.MAGE) && heardOf(player, who);
	}

	private static Skills.@Nullable Pillar renown(ServerPlayer player, LivingEntity who) {
		Faction f = home(who);
		return f == null ? null : Renown.heard(player, f.id());
	}

	private static @Nullable Faction home(LivingEntity who) {
		return who instanceof Mob m && who.level() instanceof ServerLevel level ? Approaches.home(level, m) : null;
	}

	private static boolean knowsAny(ServerPlayer player, LivingEntity who, Predicate<PlayerStory.Chapter> which, PlayerStory.Step... steps) {
		if (!(who.level() instanceof ServerLevel level)) {
			return false;
		}
		for (PlayerStory.Chapter c : PlayerStory.of(player)) {
			PlayerStory.Step step = which.test(c) ? PlayerStory.knows(level, player, who, c) : null;
			if (step != null && List.of(steps).contains(step)) {
				return true;
			}
		}
		return false;
	}

	private static boolean stoodForATown(PlayerStory.Chapter c) {
		return c.type() == PlayerStory.Kind.RAID || c.type() == PlayerStory.Kind.SIEGE;
	}

	/** {@code who} knows of something brave {@code player} did: a town held, captives brought home, or what they did for this one. */
	static boolean hero(ServerPlayer player, LivingEntity who) {
		if (Identities.hiddenFrom(player, who)) {
			return false;
		}
		Faction f = home(who);
		return knowsAny(player, who, c -> stoodForATown(c) || c.type() == PlayerStory.Kind.RESCUE || c.type() == PlayerStory.Kind.RESCUER,
				PlayerStory.Step.HEARD, PlayerStory.Step.THERE)
			|| f != null && Deeds.known(player, f.id(), Deeds.today(player.level().getServer())) != null;
	}

	/** {@code who} was about when {@code player} fought for a town. */
	static boolean sawFight(ServerPlayer player, LivingEntity who) {
		return knowsAny(player, who, PassingLines::stoodForATown, PlayerStory.Step.THERE);
	}

	private static boolean raised(ServerPlayer player, String by) {
		LifeStory.Answer raised = LifeStory.answer(player, LifeStory.Question.RAISED);
		return raised != null && raised.key().equals(by);
	}

	/** The greenskins raised {@code player}: a nose is all it takes to tell, so nobody needs to have heard. */
	static boolean greenRaised(ServerPlayer player) {
		return PlayerStory.of(player).stream().anyMatch(c -> c.type() == PlayerStory.Kind.START && c.about().equals("greenskin"));
	}

	/** {@code player} has just burnt themselves or fallen, with nobody else to blame. */
	private static boolean ownDoing(ServerPlayer player) {
		Long at = HURT_SELF.get(player.getUUID());
		return at != null && player.level().getGameTime() - at <= OWN_DOING;
	}

	/** {@code player} wears the face of a life now over, and {@code who} knew it. */
	private static boolean wearsKnownFace(ServerPlayer player, LivingEntity who) {
		String face = player.getAttached(Doppelgangers.FACE);
		return face != null && !face.isEmpty() && who.getAttachedOrElse(Doppelgangers.KNEW, List.<String>of()).contains(face);
	}

	// ---- the smell of work ---------------------------------------------------------------------------------------------

	/** Looks at what {@code player} has been at since the last look: a fish landed, an anvil used. */
	static void look(ServerPlayer player, long now) {
		int fish = player.getStats().getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT));
		int forge = player.getStats().getValue(Stats.CUSTOM.get(Stats.INTERACT_WITH_ANVIL))
			+ player.getStats().getValue(Stats.CUSTOM.get(Stats.INTERACT_WITH_BLAST_FURNACE));
		int[] had = COUNTED.put(player.getUUID(), new int[] {fish, forge});
		if (had == null) {
			return;
		}
		if (fish > had[0]) {
			WORK.put(player.getUUID(), new Work("fish", now));
		} else if (forge > had[1]) {
			WORK.put(player.getUUID(), new Work("forge", now));
		}
	}

	/** What to say of a smell that comes from what {@code player} was just at, or null if it doesn't. */
	static @Nullable Component workSmell(ServerPlayer player, RandomSource random) {
		Work work = WORK.get(player.getUUID());
		return work == null || player.level().getGameTime() - work.at() > WORK_SMELL ? null
			: Component.translatable("speech.jaymoskingdoms.stench.work." + work.kind() + "." + random.nextInt(WORK_LINES));
	}

	// ---- stock gossip that's true --------------------------------------------------------------------------------------

	/** A piece of gossip and what they add if asked. */
	record Talk(Component line, Component more) {
	}

	private static Talk talk(String id, Object... args) {
		String key = "talk.jaymoskingdoms.gossip." + id;
		return new Talk(Component.translatable(key, args), Component.translatable(key + ".more", args));
	}

	/** One of the stock lines {@code who} (of {@code f}) could tell {@code player} that is so just now; if none is, that they've forgotten it. */
	static Talk gossip(ServerLevel level, Mob who, ServerPlayer player, @Nullable Faction f, @Nullable Faction ruler) {
		List<Talk> all = stock(level, who, player, f, ruler);
		all.removeIf(t -> Mentions.again(player, t.line()));
		RandomSource random = who.getRandom();
		return all.isEmpty() ? talk("nothing." + random.nextInt(NOTHING_LINES)) : all.get(random.nextInt(all.size()));
	}

	/** Every stock line that is so just now. */
	static List<Talk> stock(ServerLevel level, Mob who, ServerPlayer player, @Nullable Faction f, @Nullable Faction ruler) {
		MinecraftServer server = level.getServer();
		List<Talk> out = new ArrayList<>();
		BlockPos here = who.blockPosition();
		if (level == Factions.level(server)) {
			// (the camps, the crypts and the roads are all the Overworld's)
			BlockPos goblins = camp(server, here, Camps.CampData::goblin);
			if (goblins != null) {
				out.add(talk("goblins", way(here, goblins)));
			}
			BlockPos raiders = camp(server, here, c -> Camps.BARBARIAN.equals(c.kind()));
			if (raiders != null) {
				out.add(PlayerStory.knows(player, who, PlayerStory.Kind.ESCAPE) != null
					? talk("raiders_you") : talk("raiders", way(here, raiders)));
			}
			if (Necropolis.standsNear(server, here, TALKED_OF)) {
				out.add(talk("necromancer"));
			}
		}
		if (f != null) {
			long day = day(server);
			Faction crown = ruler == null ? f : ruler;
			if (crown.leader().isPresent() && Hearings.crooks(server).values().stream().anyMatch(c -> c.realm() == f.id() || c.realm() == crown.id())) {
				out.add(Rulers.queen(crown) ? talk("queen") : talk("king"));
			}
			if (TownTroubles.has(server, f.id(), TownTroubles.FAMINE)) {
				out.add(talk("bread"));
			}
			if (Theft.missingLately(server, f.id(), THEFT_DAYS)) {
				out.add(talk("eggs"));
			}
			Long lost = Factions.level(server).getAttachedOrElse(CARAVAN_LOST, Map.<String, Long>of()).get(Integer.toString(f.id()));
			if (lost != null && day - lost <= CARAVAN_DAYS) {
				out.add(talk("caravan"));
			}
		}
		Villager smith = smith(level, who);
		if (smith != null) {
			out.add(talk("smith", smith.getName()));
		}
		out.add(talk(Factions.level(server).getAttachedOrElse(DRAGON_DEAD, false) ? "dragon_dead" : "dragon"));
		return out;
	}

	private static @Nullable BlockPos camp(MinecraftServer server, BlockPos here, Predicate<Camps.CampData> kind) {
		BlockPos best = null;
		for (Camps.CampData c : Camps.all(server).values()) {
			if (c.clearedAt() < 0L && kind.test(c) && flat(here, c.center()) <= TALKED_OF && (best == null || flat(here, c.center()) < flat(here, best))) {
				best = c.center();
			}
		}
		return best;
	}

	private static double flat(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	private static Component way(BlockPos from, BlockPos to) {
		return Component.translatable("direction.jaymoskingdoms.path." + HeritagePaths.compass(to.getX() - from.getX(), to.getZ() - from.getZ()));
	}

	private static @Nullable Villager smith(ServerLevel level, Mob who) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, who.getBoundingBox().inflate(SMITH_NEAR), v -> v != who && v.isAlive() && !v.isBaby())) {
			for (var job : Directions.Place.SMITH.jobs) {
				if (v.getVillagerData().profession().is(job)) {
					return v;
				}
			}
		}
		return null;
	}

	private static long day(MinecraftServer server) {
		return Math.floorDiv(Factions.level(server).getGameTime(), 24000L);
	}

	/** (From {@link Caravans#lost}) A caravan of faction {@code home} was lost on the road. */
	static void caravanLost(MinecraftServer server, int home) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Long> lost = new HashMap<>(overworld.getAttachedOrElse(CARAVAN_LOST, Map.of()));
		lost.put(Integer.toString(home), day(server));
		overworld.setAttached(CARAVAN_LOST, Map.copyOf(lost));
	}

	/** (From the Ender Dragon's death) From now on they've heard that too. */
	public static void dragonFell(MinecraftServer server) {
		Factions.level(server).setAttached(DRAGON_DEAD, true);
	}

	// ---- coming over ---------------------------------------------------------------------------------------------------

	/** Another way for {@code who} to open about dusk, a sword or armour ({@code topic}, {@code variant}), for someone they've heard of; else null. */
	static @Nullable Talk opening(ServerPlayer player, Mob who, int topic, int variant, @Nullable Faction f, Component name) {
		if (Identities.hiddenFrom(player, who)) {
			return null;
		}
		if (topic == Approaches.WARN) {
			return friend(player, who, f) ? new Talk(Component.translatable("talk.jaymoskingdoms.warn.friend", name),
				Component.translatable("talk.jaymoskingdoms.warn.friend.more", name)) : null;
		}
		if (topic != Approaches.CHILD) {
			return null;
		}
		String way = variant == Approaches.CHILD_SWORD && knowsAny(player, who, PassingLines::stoodForATown, PlayerStory.Step.HEARD, PlayerStory.Step.THERE)
			? "wall" : variant == Approaches.CHILD_KNIGHT && sworn(player, f) ? "sworn" : null;
		return way == null ? null : new Talk(Component.translatable("talk.jaymoskingdoms.child." + way),
			Component.translatable("talk.jaymoskingdoms.child." + way + ".more"));
	}

	/** {@code who} counts {@code player} a friend. */
	private static boolean friend(ServerPlayer player, Mob who, @Nullable Faction f) {
		return who instanceof Villager v && McaCompat.heartsOf(v, player) >= PlayerStory.FRIEND_HEARTS
			|| f != null && Reputation.get(player, f.id()) >= Approaches.GREET_REP && Introductions.knows(player, who);
	}

	/** {@code player} is sworn to {@code f}, or started out as a squire. */
	private static boolean sworn(ServerPlayer player, @Nullable Faction f) {
		return f != null && f.member(player.getUUID()) != null
			|| PlayerStory.of(player).stream().anyMatch(c -> c.type() == PlayerStory.Kind.START && c.about().equals("honor_squire"));
	}
}
