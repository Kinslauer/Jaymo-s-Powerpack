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
 * Their bodies are MCA villagers of Jaymo's Kingdoms ({@code WrothFolk}): without MCA the holds stand empty.
 */
public final class WrothHolds {
	// ---- tuning ----
	/** How many a hold keeps, with its ruler; one more comes a day while it's short. */
	static final int FULL = 8;
	private static final long DAY = 24000L;
	/** They're out with somebody this near its middle, gone with nobody this near, and stand this far round it (blocks). */
	private static final double OUT = 88.0, GONE = 128.0;
	private static final double NEAR = 5.0, FAR = 26.0;
	/** How far they see, how far from home they'll chase, and how near one has to be to be one of the hold's own fights (blocks). */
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

	/** How a hold lives: its side, and the blood most of them are of. */
	record Life(boolean human, String kin) {
		static final Life NONE = new Life(true, "");
		static final Codec<Life> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("human", true).forGetter(Life::human),
			Codec.STRING.optionalFieldOf("kin", "").forGetter(Life::kin)).apply(i, Life::new));

		static Life of(WrothSides.Side side, RandomSource random) {
			return new Life(side == WrothSides.Side.HUMAN, WrothSides.kin(side, random));
		}

		WrothSides.Side side() {
			return this.human ? WrothSides.Side.HUMAN : WrothSides.Side.OTHER;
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

		static Hold founded(BlockPos at, RandomSource random, long now, WrothSides.Side side) {
			Life life = Life.of(side, random);
			List<Member> crew = new ArrayList<>();
			for (int i = 0; i < FULL; i++) {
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

	/** Those about just now, by their id, and whom each is settling something with. */
	private static final Map<String, PathfinderMob> ABOUT = new HashMap<>();
	private static final Map<String, UUID> SETTLING = new HashMap<>();
	/** Those away with their ruler, taking another world ({@link WrothWorlds}). */
	private static final Set<String> AWAY_WITH = new HashSet<>();
	/** Players a crew has turned on ("the player|the hold"), and till when. */
	private static final Map<String, Long> AGAINST = new HashMap<>();
	private static final String ID = "jaymospowers_wroth_id_";

	private WrothHolds() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && level.dimension() == Wroth.LEVEL) {
				died(level, entity, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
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

	/** Puts {@code hold} in the place of the one at the same spot, or adds it. */
	static void put(ServerLevel level, Hold hold) {
		List<Hold> all = new ArrayList<>(all(level));
		all.removeIf(h -> h.at().equals(hold.at()));
		all.add(hold);
		level.setAttached(HOLDS, List.copyOf(all));
	}

	/** Whether {@code e} is one of those about just now. */
	static boolean about(Entity e) {
		return ABOUT.containsValue(e);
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
				BlockPos middle = start.getValue().getBoundingBox().getCenter();
				if (Wroth.stands(level.getServer(), middle.getX(), middle.getZ())) {
					found(level, middle);
				}
			}
		}
	}

	/** The hold at {@code at}, founded if there's none. */
	static Hold found(ServerLevel level, BlockPos at) {
		Hold near = near(level, at, 48.0);
		if (near == null) {
			near = Hold.founded(at.immutable(), level.getRandom(), level.getGameTime(), WrothSides.roll(level.getRandom()));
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
		Hold turned = Hold.founded(hold.at(), level.getRandom(), level.getGameTime(), side);
		put(level, turned);
		return turned;
	}

	// ---------------------------------------------------------------- their tick

	static void tick(MinecraftServer server) {
		ServerLevel level = Wroth.level(server);
		int now = server.getTickCount();
		if (level == null || now % THINKS_EVERY != 0 || level.players().isEmpty() && ABOUT.isEmpty()) {
			return;
		}
		ABOUT.values().removeIf(Entity::isRemoved);
		long time = level.getGameTime();
		if (now % 40 == 0) {
			AGAINST.values().removeIf(till -> till < time);
			for (Hold hold : all(level)) {
				mind(level, hold, time);
			}
		}
		for (Map.Entry<String, PathfinderMob> one : List.copyOf(ABOUT.entrySet())) {
			Hold hold = of(level, one.getKey());
			if (hold == null) {
				one.getValue().discard();
			} else {
				think(level, hold, one.getKey(), one.getValue());
			}
		}
	}

	private static double nearest(ServerLevel level, BlockPos at) {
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
		if (hold.crew().size() >= FULL) {
			hold = hold.came(time);
		} else if (time - hold.came() > DAY) {
			List<Member> crew = new ArrayList<>(hold.crew());
			crew.add(Member.newcomer(random, hold.life()));
			hold = hold.with(crew).came(time);
		}
		double near = nearest(level, hold.at());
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
		if (near < OUT) {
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
			put(level, hold);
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
			double a = random.nextDouble() * Math.PI * 2.0, r = i == 0 ? NEAR : Mth.lerp(random.nextDouble(), NEAR, FAR);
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
			float up = up(rung, hold.crew().size());
			ZFighterPatrol.brawl(level, mob, foe, rung == 0 ? RULER_BLOW : Mth.lerp(up, LEAST_BLOW, MOST_BLOW), Math.round(up * 4.0F));
			return;
		}
		mob.setTarget(null);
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
		if (mob.getNavigation().isDone() && level.getRandom().nextInt(24) == 0) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = level.getRandom().nextDouble() * FAR;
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
		if (mob.position().distanceTo(Vec3.atCenterOf(hold.at())) > CHASES) {
			return null;
		}
		LivingEntity best = mob.getTarget() != null && mob.getTarget().isAlive() && goes(level, hold, mob.getTarget()) && mob.getTarget().distanceTo(mob) < SEES * 1.5 ? mob.getTarget() : null;
		if (best != null) {
			return best;
		}
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.5, SEES), e -> e != mob && e.isAlive())) {
			if ((best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) && goes(level, hold, other) && mob.hasLineOfSight(other)) {
				best = other;
			}
		}
		return best;
	}

	/** Whether {@code hold}'s crew goes for {@code other}: anyone of another side, any stranger, and one of its own side it's turned on. */
	private static boolean goes(ServerLevel level, Hold hold, LivingEntity other) {
		if (other instanceof Player player) {
			if (player.isCreative() || player.isSpectator()) {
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
