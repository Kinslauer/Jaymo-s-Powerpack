package com.jaymoskingdoms.world.hunters;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jaymoskingdoms.BoardScenes;
import com.jaymoskingdoms.BoardWork;
import com.jaymoskingdoms.CharacterNames;
import com.jaymoskingdoms.Economy;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Quest;
import com.jaymoskingdoms.QuestJobs;
import com.jaymoskingdoms.Quests;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.TaleWays;
import com.jaymoskingdoms.Tales;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road, monster contracts (N1) and the monster that was a person (N4). A contract is board work
 * ({@link BoardWork}, {@link Quest#CONTRACT}): a notice of something taking what's a town's (goats, a fisherman, the new-buried).
 * Whoever takes it goes through the same few steps, held in the quest's own note ({@link State}):
 * <ol>
 * <li><b>Ask around</b>: any two grown folk of the town tell what they saw, one where, one how far ({@link HuntTalk}).
 * One may lie ({@link Liars.Kind#LEAD}) and send you the wrong way; reach the wrong place and you ask again.</li>
 * <li><b>The tracks</b>: at the place lies the victim, a body ({@link KitchenCompat#corpseOf}) and blood laid as a trail
 * ({@link HunterLink#blood}). Hunter's sense: a torch in hand, or a hunter's eyes, shows the tracks as dark wisps; the blood stays on
 * the ground for anyone. The trail leads to the lair, where the signs are.</li>
 * <li><b>Name the beast</b> to the one who posted the notice, from the pages of your bestiary ({@link Bestiary}): rightly named,
 * the fee rises; wrongly or not at all, it falls.</li>
 * <li><b>The fee</b>: the poster states it, and may underplay it ({@link Liars.Kind#FEE}); you take it, haggle ({@link Haggle}) or,
 * if you caught the lie, say so.</li>
 * <li><b>The hunt</b>: the quarry is at the lair, which has its reason to be there ({@link ContractLairs}).</li>
 * </ol>
 * N4: some lairs are a cabin and the quarry is a cursed person ({@link Lycans}, {@link Vampires}), whom the notice never says.
 * Kill them for the fee (in their beast, or as the person they are, which the town does not forget), or lift the curse: sit a
 * night through with them under a light, say the rite (candles and silver), or tell them the right truth, which a villager let
 * slip when asked. {@link TaleWays.Later} keeps the ending: a grave at the town's edge, or the person back in town.
 */
public final class Contracts {
	// ---- tuning ----
	/** Folk to ask before the place is known. */
	static final int ASK_NEEDED = 2;
	/** Steps of blood from the victim to the lair; how near a step counts as reached, and the victim as found. */
	static final int TRAIL_STEPS = 5;
	static final double STEP_REACH = 4.5, FOUND_REACH = 6.0;
	/** The victim and the lair are made when a player is this near (blocks); a wrong place is given up this near. */
	static final double SET_OUT = 70.0, FALSE_REACH = 14.0;
	/** How far the tracks show (blocks), and how many ticks between fresh stains of blood. */
	static final double SHOW_RANGE = 22.0;
	static final int STAIN_EVERY = 100;
	/** The tracks' colour and size. */
	static final int TRACK_COLOUR = 0x3A0A0A;
	static final float TRACK_SIZE = 0.9F;
	/** The fee: a share more for naming the beast, a share less for a wrong name; the share a liar takes off. */
	static final float NAMED_BONUS = 0.25F, WRONG_CUT = 0.25F, UNDERPLAY = 0.35F;
	/** A curse lifted pays this share of the fee (the town is spared the kill), and what its lifter's name grows by. */
	static final float LIFT_SHARE = 0.6F;
	static final int LIFT_HEARTS = 4, LIFT_REPUTATION = 3;
	/** A person killed in their human shape: what the town's regard falls by, and the hearts. */
	static final int MURDER_REPUTATION = 4;
	/** A night in the lair: ticks of the night spent with them under a light; and how near. */
	static final int NIGHT_TICKS = 4800;
	static final double LAIR_REACH = 16.0, LIGHT_REACH = 8.0;
	/** The rite: candles and one silver ingot (a gold one without Jaymo's Powers). */
	static final int RITE_CANDLES = 3;
	/** Wrong truths told before they will not hear any more. */
	static final int TRUTH_TRIES = 3;
	/** How many days later the ending reaches the town (least, spread). */
	static final int ENDING_DAYS = 3, ENDING_SPREAD = 4;
	/** How far from the town the lair lies is {@link BoardWork#HUNT_NEAR} to {@link BoardWork#HUNT_FAR}; the victim this share of the way back. */
	static final double VICTIM_SHARE = 0.55;

	/** Stages. */
	static final int ASK = 0, TRAIL = 1, NAME = 2, FEE = 3, HUNT = 4;

	/** A kind of lair: what lives there (the first of these that exists), the kind of beast it is, who it takes, and from what stars. */
	record Lair(String id, List<String> beasts, List<String> victims, int minStars, boolean person) {
	}

	/** The lairs a contract can have. Another patch's monsters (the troll holds) add theirs by {@link #addLair}. */
	private static final List<Lair> LAIRS = new ArrayList<>(List.of(
		new Lair("den", List.of("jaymoskingdoms:feral_wolf", "jaymoskingdoms:grizzly", "jaymoskingdoms:wild_boar", "minecraft:wolf"),
			List.of("goats", "sheep", "shepherd"), 1, false),
		new Lair("churchyard", List.of("jaymoskingdoms:grave_gnawer", "jaymoskingdoms:bone_burrower", "jaymoskingdoms:bloated_dead", "minecraft:zombie"),
			List.of("gravedigger", "buried"), 1, false),
		new Lair("mire", List.of("jaymoskingdoms:river_wretch", "jaymoskingdoms:mire_hag", "minecraft:drowned"),
			List.of("fisherman", "reedcutter"), 2, false),
		new Lair("cabin", List.of("minecraft:villager"), List.of("woodsman", "pedlar"), 3, true),
		// (a changed hunter who went too far: ChangedHunters)
		new Lair("camp", List.of("minecraft:villager"), List.of("hunter", "traveller"), 3, true)));

	/** Who counts as a person (taken as a body of a villager) rather than stock. */
	private static final List<String> PERSONS = List.of("shepherd", "gravedigger", "buried", "fisherman", "reedcutter", "woodsman", "pedlar", "hunter", "traveller");

	/** On the cursed person a contract hunts: the contract's id. Saved. */
	static final AttachmentType<String> PERSON = AttachmentRegistry.create(JaymosKingdoms.id("contract_person"), builder -> builder.persistent(Codec.STRING));

	private Contracts() {
	}

	/** A hook: another patch's lair (a troll's hold) joins the contracts the boards may post. */
	static void addLair(Lair lair) {
		LAIRS.add(lair);
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			String id = entity.getAttached(PERSON);
			if (id != null && entity.level() instanceof ServerLevel level) {
				personDied(level, entity, id, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// (hurting them breaks a night's keeping)
			String id = entity.getAttached(PERSON);
			if (id != null && taken > 0.0F && source.getEntity() instanceof ServerPlayer p) {
				Quest q = Quests.quest(p, id);
				if (q != null && q.kind() == Quest.CONTRACT) {
					State s = State.of(q);
					if (s.night() > 0) {
						QuestJobs.save(p, with(q, s.withNight(0)));
					}
				}
			}
		});
	}

	// ---- a contract's note -----------------------------------------------------------------------------------------------

	/** What a contract knows of itself, kept as {@code key=value;} in the quest's other-name. */
	record State(int stage, String lair, String victim, long vpos, long lpos, int asked, String by, boolean found, int trail, boolean lead, boolean built,
		int named, int fee, long fair, boolean person, String curse, int truth, int tries, int night, String path) {
		static State of(Quest q) {
			Map<String, String> m = new HashMap<>();
			for (String part : q.objective().otherName().split(";")) {
				int eq = part.indexOf('=');
				if (eq > 0) {
					m.put(part.substring(0, eq), part.substring(eq + 1));
				}
			}
			return new State(num(m, "stage"), m.getOrDefault("lair", "den"), m.getOrDefault("victim", "goats"), lng(m, "vpos"), lng(m, "lpos"), num(m, "asked"),
				m.getOrDefault("by", ""), num(m, "found") == 1, num(m, "trail"), num(m, "lead") == 1, num(m, "built") == 1, num(m, "named"), num(m, "fee"),
				lng(m, "fair"), num(m, "person") == 1, m.getOrDefault("curse", ""), num(m, "truth"), num(m, "tries"), num(m, "night"), m.getOrDefault("path", ""));
		}

		private static int num(Map<String, String> m, String k) {
			try {
				return Integer.parseInt(m.getOrDefault(k, "0"));
			} catch (NumberFormatException e) {
				return 0;
			}
		}

		private static long lng(Map<String, String> m, String k) {
			try {
				return Long.parseLong(m.getOrDefault(k, "0"));
			} catch (NumberFormatException e) {
				return 0L;
			}
		}

		String encode() {
			return "stage=" + stage + ";lair=" + lair + ";victim=" + victim + ";vpos=" + vpos + ";lpos=" + lpos + ";asked=" + asked + ";by=" + by
				+ ";found=" + (found ? 1 : 0) + ";trail=" + trail + ";lead=" + (lead ? 1 : 0) + ";built=" + (built ? 1 : 0) + ";named=" + named + ";fee=" + fee
				+ ";fair=" + fair + ";person=" + (person ? 1 : 0) + ";curse=" + curse + ";truth=" + truth + ";tries=" + tries + ";night=" + night + ";path=" + path;
		}

		State withStage(int v) {
			return new State(v, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, named, fee, fair, person, curse, truth, tries, night, path);
		}

		State withAsked(int v, String who, boolean lie) {
			return new State(stage, lair, victim, vpos, lpos, v, who, found, trail, lie, built, named, fee, fair, person, curse, truth, tries, night, path);
		}

		State withFound() {
			return new State(stage, lair, victim, vpos, lpos, asked, by, true, trail, lead, built, named, fee, fair, person, curse, truth, tries, night, path);
		}

		State withTrail(int v) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, v, lead, built, named, fee, fair, person, curse, truth, tries, night, path);
		}

		State withBuilt() {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, true, named, fee, fair, person, curse, truth, tries, night, path);
		}

		State withNamed(int v) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, v, fee, fair, person, curse, truth, tries, night, path);
		}

		State withFee(int v, long fairMilli) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, named, v, fairMilli, person, curse, truth, tries, night, path);
		}

		State withTries(int v) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, named, fee, fair, person, curse, truth, v, night, path);
		}

		State withNight(int v) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, named, fee, fair, person, curse, truth, tries, v, path);
		}

		State withPath(String v) {
			return new State(stage, lair, victim, vpos, lpos, asked, by, found, trail, lead, built, named, fee, fair, person, curse, truth, tries, night, v);
		}
	}

	static Quest with(Quest q, State s) {
		Quest.Objective o = q.objective();
		return q.withObjective(new Quest.Objective(o.target(), o.count(), o.progress(), o.pos(), o.other(), s.encode(), o.place(), o.spawned()));
	}

	static Quest at(Quest q, BlockPos pos) {
		Quest.Objective o = q.objective();
		return q.withObjective(new Quest.Objective(o.target(), o.count(), o.progress(), Optional.of(pos), o.other(), o.otherName(), o.place(), o.spawned()));
	}

	static Quest withSpawned(Quest q, boolean spawned, Optional<UUID> other) {
		Quest.Objective o = q.objective();
		return q.withObjective(new Quest.Objective(o.target(), o.count(), o.progress(), o.pos(), other, o.otherName(), o.place(), spawned));
	}

	// ---- making one ------------------------------------------------------------------------------------------------------

	/** What {@link BoardWork#take} needs of a new contract. */
	public record Made(String target, String note, BlockPos pos) {
	}

	/** The lair, victim and quarry of a new contract posted at {@code f} at {@code stars}: nothing is built until someone comes near. */
	public static Made make(ServerLevel level, Faction f, int stars, RandomSource random) {
		List<Lair> fits = new ArrayList<>();
		for (Lair l : LAIRS) {
			if (l.minStars() <= stars && ContractLairs.known(l.id())) {
				fits.add(l);
			}
		}
		Lair lair = fits.isEmpty() ? LAIRS.get(0) : fits.get(random.nextInt(fits.size()));
		BlockPos lpos = Tales.wild(level, f.seat(), BoardWork.HUNT_NEAR + random.nextInt(BoardWork.HUNT_FAR - BoardWork.HUNT_NEAR), random);
		BlockPos seat = f.seat();
		BlockPos vpos = new BlockPos((int)Math.round(lpos.getX() + (seat.getX() - lpos.getX()) * VICTIM_SHARE) + random.nextInt(25) - 12, lpos.getY(),
			(int)Math.round(lpos.getZ() + (seat.getZ() - lpos.getZ()) * VICTIM_SHARE) + random.nextInt(25) - 12);
		String victim = lair.victims().get(random.nextInt(lair.victims().size()));
		String curse = lair.person() ? (random.nextBoolean() ? "wolf" : "vampire") : "";
		String target = lair.person() ? "minecraft:villager" : beast(lair, random);
		State s = new State(ASK, lair.id(), victim, vpos.asLong(), lpos.asLong(), 0, "", false, 0, false, false, 0, 0, 0L, lair.person(), curse,
			random.nextInt(3), 0, 0, "");
		return new Made(target, s.encode(), seat);
	}

	/** The first of {@code lair}'s beasts that exists in this game. */
	private static String beast(Lair lair, RandomSource random) {
		List<String> there = lair.beasts().stream().filter(id -> {
			Identifier key = Identifier.tryParse(id);
			return key != null && BuiltInRegistries.ENTITY_TYPE.containsKey(key);
		}).toList();
		return there.isEmpty() ? "minecraft:zombie" : there.get(random.nextInt(there.size()));
	}

	/** Which member of the bestiary the quarry is (a vampire has no entity type of its own). */
	static String member(Quest q) {
		State s = State.of(q);
		if (s.person()) {
			return s.curse().equals("vampire") ? Bestiary.VAMPIRE : "jaymoskingdoms:werewolf";
		}
		return q.objective().target();
	}

	/** The kind the quarry is of ({@link MonsterKinds}). */
	static String kindOf(Quest q) {
		State s = State.of(q);
		if (s.person()) {
			return MonsterKinds.CURSED;
		}
		Identifier key = Identifier.tryParse(q.objective().target());
		Optional<EntityType<?>> type = key == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(key);
		List<String> kinds = type.map(MonsterKinds::of).orElse(List.of());
		return kinds.isEmpty() ? MonsterKinds.BEASTS : kinds.get(0);
	}

	// ---- words -----------------------------------------------------------------------------------------------------------

	public static Component text(Quest q) {
		return Component.translatable("work.jaymoskingdoms.contract.text", Component.translatable("contract.jaymoskingdoms.victim." + State.of(q).victim()), q.objective().place());
	}

	public static Component objective(Quest q) {
		State s = State.of(q);
		BlockPos at = q.objective().pos().orElse(BlockPos.ZERO);
		return Component.translatable("work.jaymoskingdoms.contract.objective." + s.stage(), Component.translatable("contract.jaymoskingdoms.victim." + s.victim()),
			at.getX(), at.getZ(), q.objective().place(), s.asked(), ASK_NEEDED);
	}

	// ---- where things are ------------------------------------------------------------------------------------------------

	static BlockPos surface(ServerLevel level, int x, int z) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
	}

	private static double flat(Entity e, BlockPos at) {
		double dx = at.getX() + 0.5 - e.getX(), dz = at.getZ() + 0.5 - e.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** The {@code i}th step of the trail, from the victim (0) to the lair ({@link #TRAIL_STEPS}). */
	static BlockPos step(ServerLevel level, State s, int i) {
		BlockPos v = BlockPos.of(s.vpos()), l = BlockPos.of(s.lpos());
		double t = (double)i / TRAIL_STEPS;
		int x = (int)Math.round(v.getX() + (l.getX() - v.getX()) * t), z = (int)Math.round(v.getZ() + (l.getZ() - v.getZ()) * t);
		return surface(level, x, z);
	}

	/** Which of eight ways {@code to} lies from {@code from}: 0 east, then clockwise round (south is 2). */
	static int way(BlockPos from, BlockPos to) {
		double a = Math.atan2(to.getZ() - from.getZ(), to.getX() - from.getX());
		return Math.floorMod((int)Math.round(a / (Math.PI / 4.0)), 8);
	}

	static @Nullable Faction town(ServerLevel level, Quest q) {
		return Factions.get(level.getServer(), q.giver().faction());
	}

	// ---- the watch ---------------------------------------------------------------------------------------------------------

	/** The job's watch, once for the nearest player holding it ({@link QuestJobs}). */
	public static void watch(ServerLevel level, ServerPlayer player, Quest q, int tick) {
		State s = State.of(q);
		// a Hunter with their senses up sees the lair from the trail's end on (HunterSenses)
		if (HunterSenses.sensing(player) && (s.stage() == TRAIL && s.found() || s.stage() == HUNT)) {
			HunterSenses.lair(level, player, BlockPos.of(s.lpos()));
		}
		switch (s.stage()) {
			case TRAIL -> trail(level, player, q, s, tick);
			case HUNT -> hunt(level, player, q, s, tick);
			default -> {
			}
		}
	}

	private static boolean torch(ServerPlayer p) {
		return Vampires.torch(p.getMainHandItem()) || Vampires.torch(p.getOffhandItem());
	}

	/** A wrong place is found out on arrival; the right one has its victim, then the tracks to follow to the lair. */
	private static void trail(ServerLevel level, ServerPlayer player, Quest q, State s, int tick) {
		BlockPos pos = q.objective().pos().orElse(BlockPos.of(s.vpos()));
		if (s.lead()) {
			if (flat(player, pos) <= FALSE_REACH) {
				Faction f = town(level, q);
				level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.8F);
				if (f != null) {
					QuestJobs.save(player, at(with(q, s.withStage(ASK).withAsked(0, "", false)), f.seat()));
				}
			}
			return;
		}
		BlockPos v = BlockPos.of(s.vpos());
		if (!q.objective().spawned()) {
			if (flat(player, v) <= SET_OUT && Loaded.made(level, v)) {
				layVictim(level, q, s);
				QuestJobs.save(player, withSpawned(q, true, q.objective().other()));
			}
			return;
		}
		if (!s.found()) {
			BlockPos body = surface(level, v.getX(), v.getZ());
			if (flat(player, body) <= FOUND_REACH) {
				level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 0.7F);
				QuestJobs.save(player, at(with(q, s.withFound().withTrail(1)), step(level, s, 1)));
			}
			return;
		}
		int next = Math.max(1, s.trail());
		BlockPos goal = step(level, s, next);
		BlockPos lair = BlockPos.of(s.lpos());
		if (!s.built() && next >= TRAIL_STEPS - 1 && flat(player, lair) <= SET_OUT && Loaded.made(level, lair)) {
			ContractLairs.raise(level, s.lair(), lair, town(level, q) == null ? lair : town(level, q).seat(), level.getRandom());
			s = s.withBuilt();
			q = with(q, s);
			QuestJobs.save(player, q);
		}
		if (flat(player, goal) <= STEP_REACH) {
			if (next >= TRAIL_STEPS) {
				Faction f = town(level, q);
				level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 0.7F);
				QuestJobs.save(player, at(with(q, s.withStage(NAME).withTrail(TRAIL_STEPS)), f == null ? goal : f.seat()));
			} else {
				QuestJobs.save(player, at(with(q, s.withTrail(next + 1)), step(level, s, next + 1)));
			}
			return;
		}
		if (flat(player, goal) <= SHOW_RANGE) {
			showTracks(level, player, s, next, tick);
		}
	}

	/** Dark wisps along the stretch to the next step for whoever holds a torch, has a hunter's eyes or a Hunter's senses up; fresh blood for anyone, now and then. */
	private static void showTracks(ServerLevel level, ServerPlayer player, State s, int next, int tick) {
		BlockPos a = step(level, s, next - 1), b = step(level, s, next);
		boolean sees = torch(player) || HunterLink.eyes(player) || HunterSenses.sensing(player);
		for (int k = 0; k <= 6; k++) {
			double t = k / 6.0;
			double x = a.getX() + 0.5 + (b.getX() - a.getX()) * t, z = a.getZ() + 0.5 + (b.getZ() - a.getZ()) * t;
			double y = surface(level, (int)Math.floor(x), (int)Math.floor(z)).getY();
			if (tick % STAIN_EVERY == 0 && !HunterLink.blood(level, x, y, z) && !sees) {
				Fx.burst(level, x, y + 0.2, z, TRACK_COLOUR, TRACK_SIZE * 0.6F, 1, 0.1, 0.0, 0.1);
			}
			if (sees) {
				Fx.burst(level, x, y + 0.3, z, TRACK_COLOUR, TRACK_SIZE, 2, 0.2, 0.15, 0.2);
			}
		}
	}

	/** The victim's body, with blood about it and a short way along the trail. */
	private static void layVictim(ServerLevel level, Quest q, State s) {
		BlockPos at = surface(level, BlockPos.of(s.vpos()).getX(), BlockPos.of(s.vpos()).getZ());
		LivingEntity body = null;
		if (PERSONS.contains(s.victim())) {
			body = McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, null, "", false);
		} else {
			Identifier key = Identifier.parse(s.victim().equals("sheep") ? "minecraft:sheep" : "minecraft:goat");
			Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(key);
			if (type.isPresent() && type.get().create(level, EntitySpawnReason.EVENT) instanceof LivingEntity animal) {
				animal.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(animal);
				body = animal;
			}
		}
		Entity corpse = body == null ? null : KitchenCompat.corpseOf(body);
		if (body != null) {
			if (body instanceof Villager) {
				McaCompat.vanish(body);
			} else {
				body.discard();
			}
		}
		if (corpse == null) {
			// (no body to lay down: what's left, bones in the grass)
			level.setBlockAndUpdate(at, Blocks.BONE_BLOCK.defaultBlockState());
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, new ItemStack(Items.BONE, 2)));
		}
		for (int k = 0; k < 4; k++) {
			HunterLink.blood(level, at.getX() + 0.5 + level.getRandom().nextDouble() * 3.0 - 1.5, at.getY(), at.getZ() + 0.5 + level.getRandom().nextDouble() * 3.0 - 1.5);
		}
		Fx.burst(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, TRACK_COLOUR, TRACK_SIZE, 6, 0.4, 0.2, 0.4);
	}

	// ---- the hunt ---------------------------------------------------------------------------------------------------------

	private static void hunt(ServerLevel level, ServerPlayer player, Quest q, State s, int tick) {
		BlockPos lair = BlockPos.of(s.lpos());
		if (flat(player, lair) > SET_OUT || !Loaded.made(level, lair) || !level.isPositionEntityTicking(lair)) {
			return;
		}
		Faction f = town(level, q);
		BlockPos seat = f == null ? lair : f.seat();
		if (!s.built()) {
			ContractLairs.raise(level, s.lair(), lair, seat, level.getRandom());
			s = s.withBuilt();
			q = with(q, s);
			QuestJobs.save(player, q);
		}
		LivingEntity quarry = q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof LivingEntity l && l.isAlive() ? l : null;
		if (quarry == null) {
			BlockPos in = ContractLairs.inside(level, s.lair(), lair, seat);
			Mob mob = s.person() ? person(level, q, s, in) : QuestJobs.foe(level, player, q, entityType(q.objective().target()), in, QuestJobs.stars(player, q), true,
				Component.translatable("work.jaymoskingdoms.leader", entityType(q.objective().target()).getDescription()));
			if (mob != null) {
				QuestJobs.save(player, withSpawned(q, true, Optional.of(mob.getUUID())));
			}
			return;
		}
		if (s.person() && !s.path().equals("lifted")) {
			night(level, player, q, s, quarry);
		}
	}

	static EntityType<?> entityType(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? net.minecraft.world.entity.EntityTypes.ZOMBIE : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(net.minecraft.world.entity.EntityTypes.ZOMBIE);
	}

	/** The cursed person at their lair: a villager, named, cursed, kept there. */
	private static @Nullable Mob person(ServerLevel level, Quest q, State s, BlockPos in) {
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(in), null, null, "", false);
		if (v == null) {
			return null;
		}
		v.setPersistenceRequired();
		v.setAttached(PERSON, q.id());
		if (s.curse().equals("vampire")) {
			Vampires.turn(level, v, Vampires.Kind.FEEDER);
		} else {
			Lycans.curse(level, v);
		}
		v.setHomeTo(in, 10);
		return v;
	}

	/** A night kept with them under a light: ticks of it are counted; the curse breaks at the end of it. */
	private static void night(ServerLevel level, ServerPlayer player, Quest q, State s, LivingEntity person) {
		boolean kept = Vampires.night(level.getOverworldClockTime()) && flat(player, person.blockPosition()) <= LIGHT_REACH && lit(level, player);
		if (!kept) {
			return;
		}
		int now = s.night() + QuestJobs.WATCH_TICKS;
		if (now >= NIGHT_TICKS) {
			lift(level, player, q, s, person, "night");
			return;
		}
		QuestJobs.save(player, with(q, s.withNight(now)));
	}

	/** A light held or burning where the player keeps: a torch in hand, or a lit campfire or lantern close by. */
	private static boolean lit(ServerLevel level, ServerPlayer player) {
		if (torch(player) || player.getMainHandItem().is(Items.LANTERN) || player.getOffhandItem().is(Items.LANTERN)) {
			return true;
		}
		for (BlockPos p : BlockPos.betweenClosed(player.blockPosition().offset(-4, -2, -4), player.blockPosition().offset(4, 2, 4))) {
			var state = level.getBlockState(p);
			if (state.is(Blocks.CAMPFIRE) && state.getValue(net.minecraft.world.level.block.CampfireBlock.LIT) || state.is(Blocks.LANTERN) || state.is(Blocks.TORCH)) {
				return true;
			}
		}
		return false;
	}

	// ---- the end of it ------------------------------------------------------------------------------------------------------

	/** The quarry of {@code q} (a beast, by its job mark) fell: the job is done and the fee is owed. */
	public static void slain(ServerLevel level, ServerPlayer player, Quest q, Entity entity) {
		if (q.counted()) {
			return;
		}
		State s = State.of(q);
		Quest done = QuestJobs.progress(with(q, s.withPath("killed")), 1);
		QuestJobs.save(player, done);
		QuestJobs.done(level, player, done);
	}

	/** The cursed person died: if a player did it the fee is owed; the town does not forget a person killed as one. */
	private static void personDied(ServerLevel level, LivingEntity person, String id, @Nullable Entity by) {
		ServerPlayer killer = by instanceof ServerPlayer p ? p : null;
		for (ServerPlayer holder : level.getServer().getPlayerList().getPlayers()) {
			Quest q = Quests.quest(holder, id);
			if (q == null || q.kind() != Quest.CONTRACT || q.counted()) {
				continue;
			}
			State s = State.of(q);
			if (killer == null) {
				QuestJobs.fail(level, holder, q, "gone");
				continue;
			}
			boolean beast = Lycans.changed(person) || Vampires.isVampire(person);
			Quest done = QuestJobs.progress(with(q, s.withPath(beast ? "killed" : "murdered")), 1);
			QuestJobs.save(holder, done);
			QuestJobs.done(level, holder, done);
			Faction f = town(level, q);
			if (f != null) {
				ending(level, holder, f, CharacterNames.nameOf(person).getString(), s, true);
				if (!beast) {
					Reputation.change(holder, f, -MURDER_REPUTATION);
				}
			}
		}
	}

	/** The curse on {@code person} is lifted by {@code how} (night, rite, truth): they are who they were, and the town has them back. */
	static void lift(ServerLevel level, ServerPlayer player, Quest q, State s, LivingEntity person, String how) {
		if (person instanceof PathfinderMob mob) {
			if (s.curse().equals("vampire")) {
				Vampires.cure(mob);
			} else {
				Lycans.cure(mob);
			}
		}
		person.removeAttached(PERSON);
		Fx.ring(level, person.position(), 2.5F, 0xFFE9A8);
		level.playSound(null, person.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		Quest lifted = with(q, s.withPath(how));
		lifted = lifted.withReward(scaled(lifted.reward(), LIFT_SHARE));
		lifted = QuestJobs.progress(lifted, 1);
		QuestJobs.save(player, lifted);
		QuestJobs.done(level, player, lifted);
		Faction f = town(level, q);
		if (f != null) {
			Reputation.change(player, f, LIFT_REPUTATION);
			ending(level, player, f, CharacterNames.nameOf(person).getString(), s, false);
		}
		if (person instanceof Villager v) {
			McaCompat.hearts(v, player, LIFT_HEARTS * 5);
		}
		Skills.grant(player, Skills.Pillar.SCHOLAR, 3);
	}

	/**
	 * What the contract leaves in the town ({@link TaleWays.Later}, kept in the player's tales and done when the day comes): a grave
	 * at the town's edge with their name at its head, or the person living in the town again, with what the town says of it.
	 */
	static void ending(ServerLevel level, ServerPlayer player, Faction f, String name, State s, boolean killed) {
		JsonObject what = new JsonObject();
		JsonArray talk = new JsonArray();
		talk.add(Component.translatable("contract.jaymoskingdoms.town." + (killed ? "grave" : "back") + "." + level.getRandom().nextInt(3), name).getString());
		what.add("town", talk);
		if (killed) {
			JsonArray grave = new JsonArray();
			grave.add(name);
			grave.add(Component.translatable("contract.jaymoskingdoms.grave.line").getString());
			what.add("grave", grave);
		} else {
			JsonObject settles = new JsonObject();
			settles.addProperty("name", name);
			JsonObject body = new JsonObject();
			body.addProperty("job", "none");
			settles.add("body", body);
			settles.addProperty("as", "");
			what.add("settles", settles);
		}
		what.addProperty("once", "contract:" + player.getUUID() + ":" + s.lpos());
		Tales.state(player).later.add(new TaleWays.Later(Tales.day(level) + ENDING_DAYS + level.getRandom().nextInt(ENDING_SPREAD), f.id(), what.toString()));
		// (their family comes to you about what you chose: BoardScenes)
		BoardScenes.family(level, player, f, name, killed);
	}

	/** {@code r} with its coin scaled by {@code by}. */
	static Quest.Reward scaled(Quest.Reward r, double by) {
		return Economy.pay(Math.round(r.milli() * by), r.items(), r.hearts(), r.reputation());
	}

	/** Whether {@code q}'s fee is still open to be haggled over (the poster has named it and it is not taken). */
	public static boolean haggling(Quest q) {
		return q.kind() == Quest.CONTRACT && State.of(q).stage() == FEE;
	}

	/** The cursed person {@code e} is the quarry of, if it is. */
	static @Nullable String personOf(Entity e) {
		return e.getAttached(PERSON);
	}
}
