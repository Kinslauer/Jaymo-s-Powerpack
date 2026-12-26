package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Wroth}'s holds (Andy's picks): every village there is one, with a ruler at its head and a crew under them, each
 * standing on the one below. Nothing's sold there and nobody's asked in. Each is of one side ({@link WrothSides}): they go for the
 * other two and for strangers on sight, and leave their own side's holds and the beasts be.
 * <ul>
 * <li><b>The ladder.</b> A hold is the list of who's in it, its ruler first ({@link Hold}). Whoever kills the one above them has
 * their place. Now and then two of them settle it by themselves.</li>
 * <li><b>Taking one.</b> Beat its ruler and it's yours: its crew stops at your word and keeps what it takes for you.</li>
 * <li><b>Keeping it.</b> Every few days the next one down tries you for it. Lose, or run, and it's theirs. Stay away too long and
 * it's gone when you come back.</li>
 * <li><b>Being one of the crew</b> (the Vile soul's start): they leave you be as long as you go up a rung at a time. Kill one out of
 * your turn and they all turn on you.</li>
 * </ul>
 * How a hold lives and grows is {@link WrothLife}'s, and what it puts up {@link WrothBuilds}'. One that's too full, and those who've lost
 * a fight over its ladder, go off and pitch a camp of their own ({@link #splits}), which grows the same way.
 * Their bodies are MCA villagers of Jaymo's Kingdoms ({@code WrothFolk}): without MCA the holds stand empty.
 */
public final class WrothHolds {
	// ---- tuning ----
	/** How many a village's hold and a camp begin with, their rulers too. */
	static final int FULL = 8, BAND = 5;
	/** With nobody there it's lived through at most so many days at once when somebody comes back. */
	private static final int CATCHES_UP = 20;
	/** So many who've lost a fight over the ladder go off together. The most camps there are, how far from home one's pitched, and how far it keeps from everybody else (blocks). */
	private static final int OUTCASTS = 3, CAMPS = 14;
	private static final double CAMP_LEAST = 170.0, CAMP_MOST = 420.0, APART = 130.0;
	/** So many camps stand already when somebody first comes, this far round them. */
	private static final int FIRST_CAMPS = 5;
	/** How far out a camp reaches. */
	private static final int CAMP_REACH = 20;
	/** One of them who's down to this share of their health in a fight over the ladder gives it up, and is gone this soon (ticks). */
	private static final float YIELDS = 0.3F;
	private static final int GOES = 600;
	private static final long DAY = 24000L;
	/** They're out with somebody this near its middle, gone with nobody this near, and stand this far round it (blocks). */
	private static final double OUT = 88.0, GONE = 128.0;
	private static final double NEAR = 5.0;
	/** How far they see, how far from home they'll chase at least, and how near one has to be to be one of the hold's own fights (blocks). */
	private static final double SEES = 22.0, CHASES = 72.0, QUITS = 56.0;
	private static final int THINKS_EVERY = 5;
	/** Their blows and health, bottom rung to ruler. */
	private static final float LEAST_BLOW = 3.0F, MOST_BLOW = 7.0F, RULER_BLOW = 9.0F;
	private static final double LEAST_HEALTH = 22.0, MOST_HEALTH = 44.0, RULER_HEALTH = 110.0;
	/** One ruler in so many has a power. */
	private static final int GIFTED = 3;
	private static final String[] GIFTS = {"smoke", "darktide", "cryo", "gravity", "resonance"};
	/** Somebody tries its owner for it this often (days), with this long to answer (ticks). */
	private static final int TRIED_EVERY = 4, TRIAL = 2400;
	/** With its owner away this many days it may be lost, this likely each day after. */
	private static final int AWAY = 8;
	private static final float LOST = 0.25F;
	/** Two of them settle something this often while they're watched (once in so many thoughts). */
	private static final int SETTLES = 1400;
	/** A crew stays turned on one of its own for this long (ticks). */
	private static final int TURNED = 24000;
	/** The most days' takings kept for an owner. */
	private static final int KEPT = 10;

	/** One of a hold: which (their id), their name (empty until they're first seen), and their look; or a player. */
	record Member(String id, String name, boolean female, CompoundTag look, boolean player, String blood) {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Member::id),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Member::name),
			Codec.BOOL.optionalFieldOf("female", false).forGetter(Member::female),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Member::look),
			Codec.BOOL.optionalFieldOf("player", false).forGetter(Member::player),
			Codec.STRING.optionalFieldOf("blood", "").forGetter(Member::blood)).apply(i, Member::new));

		static Member newcomer(RandomSource random, Life life) {
			return new Member(UUID.randomUUID().toString(), "", random.nextBoolean(), new CompoundTag(), false, WrothSides.one(life.side(), life.kin(), random));
		}

		static Member of(ServerPlayer player) {
			return new Member(player.getStringUUID(), player.getGameProfile().name(), false, new CompoundTag(), true, "");
		}

		Member seen(String name, CompoundTag look) {
			return new Member(this.id, name, this.female, look, this.player, this.blood);
		}
	}

	/**
	 * How a hold lives ({@link WrothLife}): its side, the blood most of them are of, whether it began as a camp, how far it's grown,
	 * what it has put by, its ways of living, the day it was last worked out for (the game's time), how many are in it besides its
	 * crew, its beasts and its captives, how far out it reaches, how many have left it to found their own, and what it's put up.
	 */
	record Life(boolean human, String kin, boolean camp, int step, float drink, float food, List<String> ways, long lived, int more, int herd, int captives,
		int reach, int outcasts, List<WrothBuilds.Built> built) {
		static final Life NONE = new Life(true, "", false, 1, 20.0F, 20.0F, List.of(), 0L, 0, 0, 0, 40, 0, List.of());
		static final Codec<Life> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("human", true).forGetter(Life::human),
			Codec.STRING.optionalFieldOf("kin", "").forGetter(Life::kin),
			Codec.BOOL.optionalFieldOf("camp", false).forGetter(Life::camp),
			Codec.INT.optionalFieldOf("step", 1).forGetter(Life::step),
			Codec.FLOAT.optionalFieldOf("drink", 20.0F).forGetter(Life::drink),
			Codec.FLOAT.optionalFieldOf("food", 20.0F).forGetter(Life::food),
			Codec.STRING.listOf().optionalFieldOf("ways", List.of()).forGetter(Life::ways),
			Codec.LONG.optionalFieldOf("lived", 0L).forGetter(Life::lived),
			Codec.INT.optionalFieldOf("more", 0).forGetter(Life::more),
			Codec.INT.optionalFieldOf("herd", 0).forGetter(Life::herd),
			Codec.INT.optionalFieldOf("captives", 0).forGetter(Life::captives),
			Codec.INT.optionalFieldOf("reach", 40).forGetter(Life::reach),
			Codec.INT.optionalFieldOf("outcasts", 0).forGetter(Life::outcasts),
			WrothBuilds.Built.CODEC.listOf().optionalFieldOf("built", List.of()).forGetter(Life::built)).apply(i, Life::new));

		static Life of(WrothSides.Side side, boolean camp, int reach, RandomSource random, long now) {
			return new Life(side == WrothSides.Side.HUMAN, WrothSides.kin(side, random), camp, camp ? 0 : 1, camp ? 12.0F : 24.0F, camp ? 12.0F : 24.0F,
				WrothLife.ways(camp, random), now, 0, camp ? 1 : 2, random.nextInt(camp ? 2 : 3), reach, 0, List.of());
		}

		WrothSides.Side side() {
			return this.human ? WrothSides.Side.HUMAN : WrothSides.Side.OTHER;
		}

		boolean has(WrothLife.Way way) {
			return this.ways.contains(way.key());
		}

		/** After another day. */
		Life day(int step, float drink, float food, int herd) {
			return new Life(this.human, this.kin, this.camp, step, drink, food, this.ways, this.lived, this.more, herd, this.captives, this.reach, this.outcasts, this.built);
		}

		Life lived(long now) {
			return new Life(this.human, this.kin, this.camp, this.step, this.drink, this.food, this.ways, now, this.more, this.herd, this.captives, this.reach, this.outcasts, this.built);
		}

		Life more(int more) {
			return new Life(this.human, this.kin, this.camp, this.step, this.drink, this.food, this.ways, this.lived, more, this.herd, this.captives, this.reach, this.outcasts, this.built);
		}

		Life drink(float drink) {
			return this.day(this.step, drink, this.food, this.herd);
		}

		Life captives(int captives) {
			return new Life(this.human, this.kin, this.camp, this.step, this.drink, this.food, this.ways, this.lived, this.more, this.herd, captives, this.reach, this.outcasts, this.built);
		}

		Life outcasts(int outcasts) {
			return new Life(this.human, this.kin, this.camp, this.step, this.drink, this.food, this.ways, this.lived, this.more, this.herd, this.captives, this.reach, outcasts, this.built);
		}

		Life built(List<WrothBuilds.Built> built) {
			return new Life(this.human, this.kin, this.camp, this.step, this.drink, this.food, this.ways, this.lived, this.more, this.herd, this.captives, this.reach, this.outcasts, List.copyOf(built));
		}
	}

	/**
	 * A hold: its middle, everyone in it from the ruler down, and when (the game's time) somebody last came, last tried its owner
	 * for it, last saw its owner there and last took what it had for them; and how it lives.
	 */
	record Hold(BlockPos at, List<Member> crew, long came, long tried, long minded, long paid, Life life) {
		static final Codec<Hold> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("at").forGetter(Hold::at),
			Member.CODEC.listOf().fieldOf("crew").forGetter(Hold::crew),
			Codec.LONG.optionalFieldOf("came", 0L).forGetter(Hold::came),
			Codec.LONG.optionalFieldOf("tried", 0L).forGetter(Hold::tried),
			Codec.LONG.optionalFieldOf("minded", 0L).forGetter(Hold::minded),
			Codec.LONG.optionalFieldOf("paid", 0L).forGetter(Hold::paid),
			Life.CODEC.optionalFieldOf("life", Life.NONE).forGetter(Hold::life)).apply(i, Hold::new));

		static Hold founded(BlockPos at, RandomSource random, long now, WrothSides.Side side, boolean camp, int reach) {
			Life life = Life.of(side, camp, reach, random, now);
			List<Member> crew = new ArrayList<>();
			for (int i = 0; i < (camp ? BAND : FULL); i++) {
				crew.add(Member.newcomer(random, life));
			}
			return new Hold(at, List.copyOf(crew), now, now, now, now, life);
		}

		Hold with(List<Member> crew) {
			return new Hold(this.at, List.copyOf(crew), this.came, this.tried, this.minded, this.paid, this.life);
		}

		Hold came(long now) {
			return new Hold(this.at, this.crew, now, this.tried, this.minded, this.paid, this.life);
		}

		Hold tried(long now) {
			return new Hold(this.at, this.crew, this.came, now, this.minded, this.paid, this.life);
		}

		Hold minded(long now) {
			return new Hold(this.at, this.crew, this.came, this.tried, now, this.paid, this.life);
		}

		Hold paid(long now) {
			return new Hold(this.at, this.crew, this.came, this.tried, this.minded, now, this.life);
		}

		Hold living(Life life) {
			return new Hold(this.at, this.crew, this.came, this.tried, this.minded, this.paid, life);
		}

		Hold moved(BlockPos at) {
			return new Hold(at, this.crew, this.came, this.tried, this.minded, this.paid, this.life);
		}

		/** How many live there, players aside. */
		int people() {
			return (int) this.crew.stream().filter(m -> !m.player()).count() + this.life.more();
		}

		/** With {@code people} in it: its crew made up from the rest of them, or gone from its last rung up. */
		Hold peopled(int people, RandomSource random) {
			List<Member> crew = new ArrayList<>(this.crew);
			int out = Math.min(people, WrothLife.BODIES), has = (int) crew.stream().filter(m -> !m.player()).count();
			for (; has < out; has++) {
				crew.add(Member.newcomer(random, this.life));
			}
			for (int i = crew.size() - 1; i >= 0 && has > out; i--) {
				if (!crew.get(i).player()) {
					crew.remove(i);
					has--;
				}
			}
			return this.with(crew).living(this.life.more(Math.max(0, people - has)));
		}

		/** Which rung {@code id} is on, the ruler's 0; -1 for nobody of this hold's. */
		int rung(String id) {
			for (int i = 0; i < this.crew.size(); i++) {
				if (this.crew.get(i).id().equals(id)) {
					return i;
				}
			}
			return -1;
		}

		@Nullable Member ruler() {
			return this.crew.isEmpty() ? null : this.crew.getFirst();
		}

		/** Whose it is, if it's a player's. */
		boolean owned(ServerPlayer player) {
			return this.ruler() != null && this.ruler().player() && this.ruler().id().equals(player.getStringUUID());
		}

		/** Without {@code id}. */
		Hold without(String id) {
			return this.with(this.crew.stream().filter(m -> !m.id().equals(id)).toList());
		}

		/** {@code who} has beaten {@code beaten}, who's dead (or, a player, starts again at the bottom), and has their place. */
		Hold beaten(String beaten, Member who) {
			int place = this.rung(beaten);
			if (place < 0) {
				return this;
			}
			Member down = this.crew.get(place);
			List<Member> crew = new ArrayList<>(this.crew);
			crew.removeIf(m -> m.id().equals(beaten) || m.id().equals(who.id()));
			crew.add(Math.min(place, crew.size()), who);
			if (down.player()) {
				crew.add(down);
			}
			return this.with(crew);
		}
	}

	/** On the Wroth: every hold found so far. */
	public static final AttachmentType<List<Hold>> HOLDS = AttachmentRegistry.create(JaymosPowers.id("wroth_holds"), b -> b.persistent(Hold.CODEC.listOf()));

	/** On the Wroth, once its first camps are pitched. */
	public static final AttachmentType<Boolean> PITCHED = AttachmentRegistry.create(JaymosPowers.id("wroth_pitched"), b -> b.persistent(Codec.BOOL));

	/** Those who've lost their place and are walking off, and till when. */
	private static final Map<PathfinderMob, Integer> GOING = new HashMap<>();
	/** Those about just now, by their id, and whom each is settling something with. */
	private static final Map<String, PathfinderMob> ABOUT = new HashMap<>();
	private static final Map<String, UUID> SETTLING = new HashMap<>();
	/** Those away with their ruler, taking another world ({@link WrothWorlds}). */
	private static final Set<String> AWAY_WITH = new HashSet<>();
	/** Players a crew has turned on ("the player|the hold"), and till when. */
	private static final Map<String, Long> AGAINST = new HashMap<>();
	static final String ID = "jaymospowers_wroth_id_";

	private WrothHolds() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && level.dimension() == Wroth.LEVEL) {
				died(level, entity, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof PathfinderMob mob && source.getEntity() != null && entity.getHealth() < entity.getMaxHealth() * YIELDS && id(entity) instanceof String loser
				&& id(source.getEntity()) instanceof String winner && source.getEntity().getUUID().equals(SETTLING.get(loser)) && level(entity) instanceof ServerLevel level) {
				yields(level, mob, loser, winner);
			}
			// one of the crew struck by one of its own, or of its own side, who has no business with them: they all see it
			if (source.getEntity() instanceof ServerPlayer player && id(entity) instanceof String id && level(player) instanceof ServerLevel level) {
				Hold hold = of(level, id);
				if (hold != null && !hold.owned(player) && (hold.rung(player.getStringUUID()) > 0 || WrothSides.of(player) == hold.life().side()) && !settling(id, player)) {
					AGAINST.put(player.getStringUUID() + "|" + hold.at().asLong(), level.getGameTime() + TURNED);
				}
			}
		});
	}

	static void clear() {
		ABOUT.clear();
		SETTLING.clear();
		AGAINST.clear();
		AWAY_WITH.clear();
		GOING.clear();
		WrothBuilds.clear();
		WrothWays.clear();
		WrothRaids.clear();
		WrothBlood.clear();
	}

	/** Those of {@code hold} who are about and at home, its ruler apart, the best of them first. */
	static List<PathfinderMob> out(Hold hold) {
		return hold.crew().stream().skip(1).filter(m -> !m.player()).map(m -> ABOUT.get(m.id())).filter(m -> m != null && !WrothChores.trip(m)).toList();
	}

	/** How many of them are about just now, all holds together. */
	static int abouts() {
		return ABOUT.size();
	}

	/**
	 * A band of {@code side} has killed {@code hold}'s ruler and it's theirs: whoever was there makes off, and {@code members},
	 * whose bodies {@code band} are, have it.
	 */
	static void overrun(ServerLevel level, Hold hold, WrothSides.Side side, String kin, List<Member> members, List<PathfinderMob> band) {
		for (Member member : hold.crew()) {
			PathfinderMob mob = ABOUT.remove(member.id());
			SETTLING.remove(member.id());
			if (mob != null && mob.isAlive()) {
				WrothChores.drop(mob);
				leaves(level, mob);
			}
		}
		Life was = hold.life(), life = Life.of(side, was.camp(), was.reach(), level.getRandom(), was.lived());
		life = new Life(life.human(), kin.isEmpty() ? life.kin() : kin, was.camp(), was.step(), was.drink(), was.food(), was.ways(), was.lived(), 0, was.herd(), 0, was.reach(), 0, was.built());
		put(level, hold.with(List.copyOf(members)).living(life).minded(level.getGameTime()).tried(level.getGameTime()));
		for (int i = 0; i < band.size(); i++) {
			ABOUT.put(members.get(i).id(), band.get(i));
		}
		taken(level, Vec3.atBottomCenterOf(hold.at()));
	}

	/** {@code mob}, one of nobody's now, makes off, and is gone when it's out of sight. */
	static void leaves(ServerLevel level, PathfinderMob mob) {
		GOING.put(mob, level.getServer().getTickCount() + GOES);
	}

	/** {@code hold}'s crew turns on {@code player} for a while. */
	static void against(ServerLevel level, Hold hold, ServerPlayer player) {
		AGAINST.put(player.getStringUUID() + "|" + hold.at().asLong(), level.getGameTime() + TURNED);
	}

	/** Up to {@code many} of {@code hold} who are out just now go with their ruler, the best of them first: they're gone from here till they're {@link #back}. */
	static List<Member> muster(ServerLevel level, Hold hold, int many) {
		List<Member> going = new ArrayList<>();
		for (Member member : hold.crew()) {
			if (!member.player() && going.size() < many && ABOUT.containsKey(member.id())) {
				ABOUT.remove(member.id()).discard();
				SETTLING.remove(member.id());
				AWAY_WITH.add(member.id());
				going.add(member);
			}
		}
		return going;
	}

	static void back(String id) {
		AWAY_WITH.remove(id);
	}

	/** {@code id} died away from home. */
	static void lost(MinecraftServer server, String id) {
		AWAY_WITH.remove(id);
		ServerLevel level = Wroth.level(server);
		Hold hold = level == null ? null : of(level, id);
		if (hold != null) {
			put(level, hold.without(id));
		}
	}

	private static @Nullable ServerLevel level(Entity entity) {
		return entity.level() instanceof ServerLevel level && level.dimension() == Wroth.LEVEL ? level : null;
	}

	static List<Hold> all(ServerLevel level) {
		return level.getAttachedOrElse(HOLDS, List.of());
	}

	static @Nullable Hold at(ServerLevel level, BlockPos at) {
		return all(level).stream().filter(h -> h.at().equals(at)).findFirst().orElse(null);
	}

	/** Puts {@code hold} in the place of the one at the same spot, or adds it. */
	static void put(ServerLevel level, Hold hold) {
		List<Hold> all = new ArrayList<>(all(level));
		all.removeIf(h -> h.at().equals(hold.at()));
		all.add(hold);
		level.setAttached(HOLDS, List.copyOf(all));
	}

	/** Whether {@code e} is one of those about just now. */
	static boolean about(Entity e) {
		return ABOUT.containsValue(e) || WrothRaids.out(e) || e instanceof PathfinderMob mob && GOING.containsKey(mob);
	}

	/** The id of one of a hold's own, or null for anybody else. */
	static @Nullable String id(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(ID)) {
				return tag.substring(ID.length());
			}
		}
		return null;
	}

	/** The hold {@code id} (one of a crew, or a player) belongs to, or null. */
	static @Nullable Hold of(ServerLevel level, String id) {
		for (Hold hold : all(level)) {
			if (hold.rung(id) >= 0) {
				return hold;
			}
		}
		return null;
	}

	/** The hold nearest {@code at}, within {@code reach}, or null. */
	static @Nullable Hold near(ServerLevel level, BlockPos at, double reach) {
		Hold best = null;
		for (Hold hold : all(level)) {
			double far = Math.hypot(hold.at().getX() - at.getX(), hold.at().getZ() - at.getZ());
			if (far < reach && (best == null || far < Math.hypot(best.at().getX() - at.getX(), best.at().getZ() - at.getZ()))) {
				best = hold;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- finding them

	/** A village's first chunk has come in: it's a hold. */
	static void found(ServerLevel level, LevelChunk chunk) {
		if (chunk.getAllStarts().isEmpty()) {
			return;
		}
		for (Map.Entry<Structure, StructureStart> start : chunk.getAllStarts().entrySet()) {
			if (start.getValue().isValid() && level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(start.getKey()).is(StructureTags.VILLAGE)) {
				net.minecraft.world.level.levelgen.structure.BoundingBox box = start.getValue().getBoundingBox();
				BlockPos middle = box.getCenter();
				if (Wroth.stands(level.getServer(), middle.getX(), middle.getZ()) && near(level, middle, 48.0) == null) {
					put(level, Hold.founded(middle.immutable(), level.getRandom(), level.getGameTime(), WrothSides.roll(level.getRandom()), false,
						Mth.clamp(Math.max(box.getXSpan(), box.getZSpan()) / 2 + 4, 24, 64)));
				}
			}
		}
	}

	/** The hold at {@code at}, founded if there's none. */
	static Hold found(ServerLevel level, BlockPos at) {
		Hold near = near(level, at, 48.0);
		if (near == null) {
			near = Hold.founded(at.immutable(), level.getRandom(), level.getGameTime(), WrothSides.roll(level.getRandom()), false, 40);
			put(level, near);
		}
		return near;
	}

	/** {@code hold} given over to {@code side}, with a crew of its own: whoever was there is gone. */
	static Hold turned(ServerLevel level, Hold hold, WrothSides.Side side) {
		for (Member member : hold.crew()) {
			PathfinderMob mob = ABOUT.remove(member.id());
			if (mob != null) {
				mob.discard();
			}
		}
		Hold turned = Hold.founded(hold.at(), level.getRandom(), level.getGameTime(), side, hold.life().camp(), hold.life().reach());
		Life life = turned.life();
		turned = turned.living(life.day(hold.life().step(), life.drink(), life.food(), life.herd()).built(hold.life().built()));
		put(level, turned);
		return turned;
	}

	// ---------------------------------------------------------------- their tick

	static void tick(MinecraftServer server) {
		ServerLevel level = Wroth.level(server);
		int now = server.getTickCount();
		if (level != null && now % 1200 == 0) {
			System.out.println("[probe] holds tick " + now + " players " + level.players() + " all " + server.getPlayerList().getPlayers());
		}
		if (level == null || now % THINKS_EVERY != 0 || level.players().isEmpty() && ABOUT.isEmpty()) {
			return;
		}
		ABOUT.values().removeIf(Entity::isRemoved);
		going(level, now);
		WrothBlood.tick(level, now);
		WrothRaids.tick(level, now, level.getGameTime());
		long time = level.getGameTime();
		if (now % 40 == 0) {
			AGAINST.values().removeIf(till -> till < time);
			if (!level.players().isEmpty()) {
				pitched(level, time);
			}
			for (BlockPos at : all(level).stream().map(Hold::at).toList()) {
				// (one before it may have sent people there)
				Hold hold = at(level, at);
				if (hold != null) {
					mind(level, hold, time);
				}
			}
		}
		for (Hold hold : all(level)) {
			if (nearest(level, hold.at()) < WrothBuilds.NEAR) {
				WrothBuilds.tick(level, hold);
			}
		}
		for (Map.Entry<String, PathfinderMob> one : List.copyOf(ABOUT.entrySet())) {
			Hold hold = of(level, one.getKey());
			if (hold == null) {
				// (they've had to leave)
				ABOUT.remove(one.getKey());
				GOING.put(one.getValue(), now + GOES);
			} else {
				think(level, hold, one.getKey(), one.getValue());
			}
		}
	}

	static double nearest(ServerLevel level, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator()) {
				best = Math.min(best, Math.hypot(player.getX() - at.getX(), player.getZ() - at.getZ()));
			}
		}
		return best;
	}

	/** Looks {@code hold} over: who's come, who's out, who's after its owner's place. */
	private static void mind(ServerLevel level, Hold hold, long time) {
		Hold was = hold;
		RandomSource random = level.getRandom();
		hold = lives(level, hold, time);
		double near = nearest(level, hold.at());
		if (near < WrothBuilds.NEAR) {
			hold = settled(level, hold);
			if (hold.at().getY() != 0) {
				hold = WrothWays.mind(level, WrothBlood.mind(level, WrothBuilds.mind(level, hold, time)), time);
			}
		}
		if (level.getServer().getTickCount() % 400 == 0) {
			BlockPos n = hold.at().offset(9, 0, 9);
			System.out.println("[probe] mind " + hold.at() + " near " + near + " ground " + WrothBuilds.ground(level, n.getX(), n.getZ()) + " top "
				+ (level.hasChunk(n.getX() >> 4, n.getZ() >> 4) ? level.getBlockState(new BlockPos(n.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, n.getX(), n.getZ()) - 1, n.getZ())) + " burnt "
				+ level.getChunk(n.getX() >> 4, n.getZ() >> 4).getAttached(WrothLand.BURNT) : "no chunk") + " about " + ABOUT.size() + " built " + hold.life().built().size() + " players " + level.players().size() + " time " + time);
		}
		Member ruler = hold.ruler();
		if (ruler != null && ruler.player()) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(UUID.fromString(ruler.id()));
			boolean here = owner != null && owner.level() == level && Math.hypot(owner.getX() - hold.at().getX(), owner.getZ() - hold.at().getZ()) < OUT;
			if (here) {
				hold = tried(level, hold.minded(time), owner, time);
			} else if (time - hold.minded() > (AWAY + 1) * DAY) {
				// (a day's grace each time it isn't)
				hold = hold.minded(time - AWAY * DAY);
				Member next = hold.crew().stream().filter(m -> !m.player()).findFirst().orElse(null);
				if (next != null && random.nextFloat() < LOST) {
					hold = hold.without(ruler.id()).beaten(next.id(), next);
				}
			}
		}
		if (near < OUT && hold.at().getY() != 0) {
			hold = out(level, hold, random);
		} else if (near > GONE) {
			for (Member member : hold.crew()) {
				PathfinderMob mob = ABOUT.remove(member.id());
				if (mob != null) {
					mob.discard();
				}
			}
		}
		if (!hold.equals(was)) {
			if (!hold.at().equals(was.at())) {
				drop(level, was);
			}
			put(level, hold);
		}
	}

	private static void drop(ServerLevel level, Hold hold) {
		level.setAttached(HOLDS, all(level).stream().filter(h -> !h.at().equals(hold.at())).toList());
	}

	/** The days gone by since {@code hold} was last looked at, lived through. */
	private static Hold lives(ServerLevel level, Hold hold, long time) {
		RandomSource random = level.getRandom();
		if (hold.life().ways().isEmpty()) {
			// (one from before they had any)
			Life life = Life.of(hold.life().side(), hold.life().camp(), hold.life().reach(), random, time);
			hold = hold.living(hold.life().kin().isEmpty() ? life : new Life(life.human(), hold.life().kin(), life.camp(), life.step(), life.drink(), life.food(), life.ways(), time, 0, life.herd(), 0, life.reach(), 0, List.of()));
		}
		if (hold.life().lived() > time || time - hold.life().lived() > (CATCHES_UP + 1) * DAY) {
			hold = hold.living(hold.life().lived(hold.life().lived() > time ? time : time - CATCHES_UP * DAY));
		}
		while (time - hold.life().lived() >= DAY) {
			hold = day(level, hold.living(hold.life().lived(hold.life().lived() + DAY)));
		}
		if (hold.life().outcasts() >= OUTCASTS && splits(level, hold, hold.life().outcasts())) {
			hold = hold.living(hold.life().outcasts(0));
		}
		return hold;
	}

	/** One day more for {@code hold}. */
	static Hold day(ServerLevel level, Hold hold) {
		RandomSource random = level.getRandom();
		int people = hold.people();
		if (people == 0) {
			// (only somebody who's theirs already draws anybody back)
			return hold.crew().isEmpty() ? hold : hold.peopled(1, random);
		}
		WrothLife.Day day = WrothLife.day(hold.life(), people, random);
		Hold after = hold.living(day.life());
		if (day.people() != people) {
			after = after.peopled(day.leaving() > 0 && !splits(level, hold, day.leaving()) ? people : day.people(), random);
		}
		return after;
	}

	// ---------------------------------------------------------------- camps

	/** So many of {@code from} go off: into a hold that stands empty, or to pitch a camp. False if there's nowhere left. */
	private static boolean splits(ServerLevel level, Hold from, int many) {
		RandomSource random = level.getRandom();
		for (Hold empty : all(level)) {
			if (empty.people() == 0 && empty.crew().isEmpty() && !empty.at().equals(from.at()) && Math.hypot(empty.at().getX() - from.at().getX(), empty.at().getZ() - from.at().getZ()) < CAMP_MOST * 2.0) {
				Life was = empty.life(), life = Life.of(from.life().side(), was.camp(), was.reach(), random, level.getGameTime());
				put(level, empty.living(life.day(was.step(), life.drink(), life.food(), life.herd()).built(was.built())).peopled(many, random));
				return true;
			}
		}
		return camp(level, from.at(), from.life(), many) != null;
	}

	/** A camp of {@code many} of {@code like}'s blood somewhere round {@code about}; null if there's no room for one. */
	static @Nullable Hold camp(ServerLevel level, BlockPos about, Life like, int many) {
		List<Hold> all = all(level);
		RandomSource random = level.getRandom();
		if (all.stream().filter(h -> h.life().camp()).count() >= CAMPS) {
			return null;
		}
		for (int i = 0; i < 24; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), CAMP_LEAST, CAMP_MOST);
			int x = Mth.floor(about.getX() + Math.cos(a) * r), z = Mth.floor(about.getZ() + Math.sin(a) * r);
			if (Wroth.stands(level.getServer(), x, z) && all.stream().noneMatch(h -> Math.hypot(h.at().getX() - x, h.at().getZ() - z) < APART + h.life().reach()) && nearest(level, new BlockPos(x, 0, z)) > OUT) {
				// (how high its ground is, is seen when somebody comes near)
				Hold camp = Hold.founded(new BlockPos(x, 0, z), random, level.getGameTime(), like.side(), true, CAMP_REACH);
				Life life = camp.life();
				camp = camp.living(new Life(life.human(), like.kin().isEmpty() ? life.kin() : like.kin(), true, 0, life.drink(), life.food(), life.ways(), life.lived(), 0, life.herd(), 0, CAMP_REACH, 0, List.of()));
				camp = camp.with(List.of()).peopled(many, random);
				put(level, camp);
				return camp;
			}
		}
		return null;
	}

	/** The camps that are there before anybody comes, of both sides. */
	private static void pitched(ServerLevel level, long time) {
		if (level.getAttachedOrElse(PITCHED, false)) {
			return;
		}
		level.setAttached(PITCHED, true);
		RandomSource random = level.getRandom();
		for (int i = 0; i < FIRST_CAMPS; i++) {
			WrothSides.Side side = i % 2 == 0 ? WrothSides.Side.HUMAN : WrothSides.Side.OTHER;
			Hold camp = camp(level, level.players().getFirst().blockPosition(), new Life(side == WrothSides.Side.HUMAN, "", true, 0, 0.0F, 0.0F, List.of(), time, 0, 0, 0, CAMP_REACH, 0, List.of()), BAND);
			if (camp != null) {
				// (they've been there a while)
				for (int day = random.nextInt(12); day > 0; day--) {
					camp = day(level, camp);
				}
				put(level, camp);
			}
		}
	}

	/** A camp whose ground is there to be seen now: on the levellest bit of it. */
	private static Hold settled(ServerLevel level, Hold hold) {
		if (hold.at().getY() != 0) {
			return hold;
		}
		for (int i = 0; i < 30; i++) {
			double a = i * 2.4, r = i * 1.3;
			BlockPos near = hold.at().offset(Mth.floor(Math.cos(a) * r), 0, Mth.floor(Math.sin(a) * r));
			BlockPos spot = WrothBuilds.spot(level, near, new int[] {5, 5}, 0);
			if (spot != null) {
				return hold.moved(spot);
			}
		}
		int y = WrothBuilds.ground(level, hold.at().getX(), hold.at().getZ());
		return y == Integer.MIN_VALUE || y == 0 ? hold : hold.moved(hold.at().atY(y));
	}

	/** {@code loser} has had enough of the fight over the ladder: {@code winner} has their place, and they walk off with nothing. */
	private static void yields(ServerLevel level, PathfinderMob mob, String loser, String winner) {
		Hold hold = of(level, loser);
		if (hold == null || hold.rung(winner) < 0) {
			return;
		}
		SETTLING.remove(loser);
		SETTLING.remove(winner);
		ABOUT.remove(loser);
		GOING.put(mob, level.getServer().getTickCount() + GOES);
		mob.setTarget(null);
		int rung = hold.rung(loser), by = hold.rung(winner);
		hold = by > rung ? hold.beaten(loser, hold.crew().get(by)) : hold.without(loser);
		put(level, hold.living(hold.life().outcasts(hold.life().outcasts() + 1)));
		WrothTalk.say(mob, "leaves");
	}

	/** Those who've lost their place walk off, and are gone once nobody's near to see. */
	private static void going(ServerLevel level, int now) {
		for (Map.Entry<PathfinderMob, Integer> one : List.copyOf(GOING.entrySet())) {
			PathfinderMob mob = one.getKey();
			if (mob.isRemoved() || now > one.getValue() && nearest(level, mob.blockPosition()) > 24.0 || now > one.getValue() + GOES) {
				mob.discard();
				GOING.remove(mob);
			} else if (mob.getNavigation().isDone()) {
				double a = Math.floorMod(mob.getId() * 37, 360) * Mth.DEG_TO_RAD;
				int x = Mth.floor(mob.getX() + Math.cos(a) * 14.0), z = Mth.floor(mob.getZ() + Math.sin(a) * 14.0);
				mob.getNavigation().moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0.7);
			}
		}
	}

	/** Everyone of {@code hold}'s who isn't out yet comes out, somewhere round its middle. */
	private static Hold out(ServerLevel level, Hold hold, RandomSource random) {
		List<Member> crew = new ArrayList<>(hold.crew());
		for (int i = 0; i < crew.size(); i++) {
			Member member = crew.get(i);
			if (member.player() || ABOUT.containsKey(member.id()) || AWAY_WITH.contains(member.id())) {
				continue;
			}
			if (ABOUT.size() + WrothRaids.about() >= WrothLife.BODIES) {
				break;
			}
			double a = random.nextDouble() * Math.PI * 2.0, r = i == 0 ? NEAR : Mth.lerp(random.nextDouble(), NEAR, roams(hold));
			int x = Mth.floor(hold.at().getX() + Math.cos(a) * r), z = Mth.floor(hold.at().getZ() + Math.sin(a) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
				continue;
			}
			PathfinderMob mob = body(level, member, hold.life().side(), i, crew.size(), new Vec3(x + 0.5, y, z + 0.5), random.nextFloat() * 360.0F);
			if (mob == null) {
				System.out.println("[probe] no body " + member);
				return hold;
			}
			if (member.name().isEmpty()) {
				CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag tag ? tag : new CompoundTag();
				crew.set(i, member.seen(mob.getName().getString(), look));
			}
			ABOUT.put(member.id(), mob);
		}
		return crew.equals(hold.crew()) ? hold : hold.with(crew);
	}

	/** How far from its middle they go about (blocks). */
	private static double roams(Hold hold) {
		return Math.max(12.0, hold.life().reach() - 6.0);
	}

	static @Nullable PathfinderMob body(ServerLevel level, Member member, WrothSides.Side side, int rung, int of, Vec3 at, float yaw) {
		boolean ruler = rung == 0;
		Object body = KingdomsCompat.call("WrothFolk", "spawn",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class, String.class, String.class, CompoundTag.class}, null,
			level, at, yaw, member.female(), ruler, member.blood(), member.name(), member.look());
		if (!(body instanceof PathfinderMob mob)) {
			return null;
		}
		mob.addTag(ID + member.id());
		mob.addTag(side.tag());
		float up = up(rung, of);
		var health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(ruler ? RULER_HEALTH : Mth.lerp(up, LEAST_HEALTH, MOST_HEALTH));
			mob.setHealth(mob.getMaxHealth());
		}
		Item weapon = ruler ? Items.NETHERITE_AXE : up > 0.6F ? Items.IRON_AXE : up > 0.3F ? Items.IRON_SWORD : Items.STONE_AXE;
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		mob.setDropChance(EquipmentSlot.MAINHAND, ruler ? 0.5F : 0.1F);
		int roll = Math.floorMod(member.id().hashCode(), GIFTED * GIFTS.length);
		if (ruler && roll < GIFTS.length) {
			Gifted.give(mob, GIFTS[roll], Gifted.BOLD, true, true);
		}
		return mob;
	}

	/** How far up its hold's ladder a rung is, 0 at the bottom, 1 at the top. */
	static float up(int rung, int of) {
		return of <= 1 ? 1.0F : 1.0F - rung / (float) (of - 1);
	}

	// ---------------------------------------------------------------- what they do

	private static void think(ServerLevel level, Hold hold, String id, PathfinderMob mob) {
		int rung = hold.rung(id);
		LivingEntity foe = foe(level, hold, id, mob);
		if (foe != null) {
			WrothChores.drop(mob);
			if (mob.getPose() == net.minecraft.world.entity.Pose.SLEEPING) {
				mob.setPose(net.minecraft.world.entity.Pose.STANDING);
			}
			float up = up(rung, hold.crew().size());
			ZFighterPatrol.brawl(level, mob, foe, rung == 0 ? RULER_BLOW : Mth.lerp(up, LEAST_BLOW, MOST_BLOW), Math.round(up * 4.0F));
			return;
		}
		mob.setTarget(null);
		if (!WrothChores.trip(mob) && WrothWays.rests(level, hold, mob)) {
			return;
		}
		// two of them settle it between themselves
		if (rung > 0 && !hold.crew().get(rung - 1).player() && level.getRandom().nextInt(SETTLES) == 0) {
			PathfinderMob above = ABOUT.get(hold.crew().get(rung - 1).id());
			if (above != null && above.distanceTo(mob) < SEES) {
				SETTLING.put(id, above.getUUID());
				SETTLING.put(hold.crew().get(rung - 1).id(), mob.getUUID());
				WrothTalk.say(mob, "mine");
				return;
			}
		}
		if (rung > 0 && WrothChores.tick(level, hold, mob)) {
			return;
		}
		if (mob.getNavigation().isDone() && level.getRandom().nextInt(24) == 0) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = level.getRandom().nextDouble() * roams(hold);
			int x = Mth.floor(hold.at().getX() + Math.cos(a) * r), z = Mth.floor(hold.at().getZ() + Math.sin(a) * r);
			mob.getNavigation().moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0.6);
		}
	}

	/** Whom {@code mob} is after: whoever they're settling it with, else the nearest who isn't one of theirs. */
	private static @Nullable LivingEntity foe(ServerLevel level, Hold hold, String id, PathfinderMob mob) {
		UUID with = SETTLING.get(id);
		if (with != null) {
			if (level.getEntity(with) instanceof LivingEntity other && other.isAlive() && other.distanceTo(mob) < QUITS) {
				return other;
			}
			SETTLING.remove(id);
		}
		if (!WrothChores.trip(mob) && mob.position().distanceTo(Vec3.atCenterOf(hold.at())) > CHASES) {
			return null;
		}
		LivingEntity best = mob.getTarget() != null && mob.getTarget().isAlive() && goes(level, hold, mob.getTarget()) && mob.getTarget().distanceTo(mob) < SEES * 1.5 ? mob.getTarget() : null;
		if (best != null) {
			return best;
		}
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.5, SEES), e -> e != mob && e.isAlive())) {
			if ((best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) && goes(level, hold, other) && other.distanceTo(mob) < WrothWays.sees(level, hold, other, SEES * 1.8)
				&& mob.hasLineOfSight(other)) {
				best = other;
			}
		}
		if (best != null && WrothWays.sleeps(level, hold)) {
			WrothWays.wakes(level, hold);
		}
		return best;
	}

	/** Whether {@code hold}'s crew goes for {@code other}: anyone of another side, any stranger, and one of its own side it's turned on. */
	private static boolean goes(ServerLevel level, Hold hold, LivingEntity other) {
		if (other instanceof Player player) {
			if (player.isCreative() || player.isSpectator() || WrothBlood.captive(player)) {
				return false;
			}
			int rung = hold.rung(player.getStringUUID());
			return rung != 0 && (rung < 0 && WrothSides.foes(hold.life().side(), player)
				|| AGAINST.getOrDefault(player.getStringUUID() + "|" + hold.at().asLong(), 0L) > level.getGameTime());
		}
		if (other.entityTags().contains(WrothWorlds.TAG)) {
			// (a champion come to serve a player there)
			return false;
		}
		return WrothSides.foes(hold.life().side(), other);
	}

	// ---------------------------------------------------------------- the ladder

	/** Whether one of a crew and {@code player} are settling something. */
	static boolean settling(String id, ServerPlayer player) {
		return player.getUUID().equals(SETTLING.get(id));
	}

	/** {@code player} goes for the place of {@code mob}, the one right above them. */
	static void settle(ServerPlayer player, PathfinderMob mob) {
		String id = id(mob);
		if (id != null) {
			SETTLING.put(id, player.getUUID());
			player.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PILLAGER_CELEBRATE, SoundSource.HOSTILE, 1.5F, 0.7F);
		}
	}

	/** Now and then the next one down wants its owner's place. */
	private static Hold tried(ServerLevel level, Hold hold, ServerPlayer owner, long time) {
		Member next = hold.crew().stream().filter(m -> !m.player()).findFirst().orElse(null);
		PathfinderMob mob = next == null ? null : ABOUT.get(next.id());
		if (mob == null) {
			return hold;
		}
		if (settling(next.id(), owner)) {
			boolean ran = owner.position().distanceTo(Vec3.atCenterOf(hold.at())) > QUITS;
			if (ran || time - hold.tried() > TRIAL) {
				// (they ran, or hid: that's an answer)
				SETTLING.remove(next.id());
				WrothTalk.say(mob, "won");
				return ran ? hold.beaten(owner.getStringUUID(), next) : hold;
			}
			return hold;
		}
		if (time - hold.tried() > TRIED_EVERY * DAY && mob.distanceTo(owner) < SEES && owner.isAlive() && !owner.isCreative()) {
			WrothTalk.say(mob, "tries");
			settle(owner, mob);
			return hold.tried(time);
		}
		return hold;
	}

	private static void died(ServerLevel level, LivingEntity dead, @Nullable Entity by) {
		if (dead instanceof ServerPlayer player) {
			// (a player keeps a place in it: at the bottom, if one of theirs took it from them)
			String killer = by == null ? null : id(by);
			Hold theirs = killer == null ? null : of(level, killer);
			if (theirs != null && theirs.rung(player.getStringUUID()) >= 0 && theirs.rung(player.getStringUUID()) < theirs.rung(killer)) {
				SETTLING.remove(killer);
				put(level, theirs.beaten(player.getStringUUID(), theirs.crew().get(theirs.rung(killer))));
			}
			Hold own = of(level, player.getStringUUID());
			if (own != null && own.owned(player)) {
				WrothRaids.ruled(level, own, by);
			}
			return;
		}
		String id = id(dead);
		Hold hold = id == null ? null : of(level, id);
		if (hold == null) {
			return;
		}
		ABOUT.remove(id);
		SETTLING.remove(id);
		int rung = hold.rung(id);
		if (by instanceof ServerPlayer player) {
			int mine = hold.rung(player.getStringUUID());
			if (rung == 0 || mine > 0 && rung == mine - 1) {
				// the ruler's place is anyone's who can take it; any other, its next in turn's
				put(level, hold.beaten(id, Member.of(player)).minded(level.getGameTime()).tried(level.getGameTime()).paid(rung == 0 ? level.getGameTime() : hold.paid()));
				if (rung == 0) {
					taken(level, dead.position());
					AGAINST.remove(player.getStringUUID() + "|" + hold.at().asLong());
				}
				return;
			}
		}
		if (rung == 0 && WrothRaids.ruled(level, hold, by)) {
			return;
		}
		String killer = by == null ? null : id(by);
		int killers = killer == null ? -1 : hold.rung(killer);
		put(level, killers > rung ? hold.beaten(id, hold.crew().get(killers)) : hold.without(id));
	}

	/** A hold has changed hands. */
	private static void taken(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, true, false, at.x, at.y + 1.0, at.z, 60, 0.6, 1.0, 0.6, 0.08);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 8.0F, 0.7F);
	}

	/** What {@code hold} has put by for its owner since they last asked: a few things for each day, and nothing past {@link #KEPT} days. */
	static List<ItemStack> takings(ServerLevel level, Hold hold) {
		int days = (int) Math.min(KEPT, (level.getGameTime() - hold.paid()) / DAY);
		List<ItemStack> out = new ArrayList<>();
		RandomSource random = level.getRandom();
		for (int i = 0; i < days; i++) {
			out.add(new ItemStack(Items.EMERALD, 2 + random.nextInt(4)));
			out.add(switch (random.nextInt(6)) {
				case 0 -> new ItemStack(Items.IRON_INGOT, 3 + random.nextInt(4));
				case 1 -> new ItemStack(Items.GOLD_INGOT, 2 + random.nextInt(3));
				case 2 -> new ItemStack(Items.GUNPOWDER, 3 + random.nextInt(5));
				case 3 -> new ItemStack(Items.COOKED_BEEF, 4 + random.nextInt(5));
				case 4 -> new ItemStack(Items.ARROW, 12 + random.nextInt(12));
				default -> new ItemStack(Items.DIAMOND);
			});
		}
		return out;
	}
}
