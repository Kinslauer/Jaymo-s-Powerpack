package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who lives on the joined land (Andy's pick: "each piece has a lord, and they raid each other"). Every piece that came from another
 * world has a hold by its heart, with a lord and their people, found the first time somebody comes near ({@link PangaeaCamps} puts
 * it up).
 * <ul>
 * <li><b>Raids.</b> Now and then the lord of a piece near by sends a band at the hold a player's near, over the border from their
 * own side. Kill its lord and the hold is theirs, till somebody takes it back. Anybody who stands with those raided is thanked.</li>
 * <li><b>Strangers.</b> They let you be, and talk, till you strike one of them.</li>
 * <li><b>The Wroth next door</b> (Andy: "noticeably, off.. and thats before they inevitably start attacking or worse"): they do as the
 * others do, nearly. They stop all at once to look at you. In the end, they come for you ({@link #TURNS_LEAST}); and their raids
 * always bring somebody home.</li>
 * </ul>
 * <p>
 * The Spared came in two halves with a lord each, and they've been at war for years: whichever of them has anybody to send, it's at the
 * other's hold before anyone else's ({@link #across}).
 * <p>
 * The bodies are MCA villagers of Jaymo's Kingdoms ({@code JoinedFolk}): without them the holds stand empty.
 */
public final class PangaeaHolds {
	// ---- tuning ----
	private static final int THINKS_EVERY = 5;
	/** A hold is founded, and its people are out, with a player this near its middle; gone with nobody this near (blocks). */
	private static final double FOUNDS = 110.0, OUT = 80.0, GONE = 124.0;
	/** How many live in one, its lord apart, and how many of them are out at once. */
	private static final int LEAST = 7, MOST = 12, BODIES = 7;
	/** One more is born or taken in this often (ticks). */
	private static final long GROWS = 24000L;
	private static final double HEALTH = 26.0, LORD_HEALTH = 90.0, SEES = 20.0, CHASES = 60.0;
	private static final float BLOW = 4.0F, LORD_BLOW = 8.0F;
	/** How long a hold holds a blow against whoever struck it (ticks). */
	private static final long GRUDGE = 12000L;
	/** A raid comes where a player is about this often (ticks), of so many, first seen this far off, for this long at the most. */
	private static final int RAID_EVERY = 9000, BAND_LEAST = 4, BAND_MOST = 7, RAID_LASTS = 3000;
	private static final double RAID_FROM = 58.0;
	/** How far off a lord sends a band from (pieces). */
	private static final double RAID_REACH = PangaeaPlan.CELL * 2.6;
	/** Before a player's id in a hold's standing: everything they've ever done for it, paid for or not. */
	static final String EVER = "ever|";
	/** The Wroth stop to look at you this often (ticks) and for this long, and turn after so long near them (ticks). */
	private static final int STARES_EVERY = 620, STARES = 70, TURNS_LEAST = 1800, TURNS_MORE = 3000;

	/** One thing that stands in a hold: what, and its middle. */
	record Stands(String what, BlockPos at) {
		static final Codec<Stands> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("what").forGetter(Stands::what),
			BlockPos.CODEC.fieldOf("at").forGetter(Stands::at)).apply(i, Stands::new));
	}

	/**
	 * A hold: whose world it is and which piece it's on, its middle; its lord (no name: not yet seen, {@code dead}: they're without one) and
	 * how they look; how many people it has besides; whose it has been taken by (a world's name, or empty); what stands there; when it last
	 * grew; and how each player who has done anything for it stands there.
	 */
	record Hold(World world, int cellX, int cellZ, BlockPos at, String lord, boolean female, CompoundTag look, boolean dead, int men, String under, List<Stands> built,
		long grew, Map<String, Integer> standing) {
		private static final Codec<World> WORLD = Codec.STRING.xmap(World::valueOf, World::name);
		static final Codec<Hold> CODEC = RecordCodecBuilder.create(i -> i.group(
			WORLD.fieldOf("world").forGetter(Hold::world),
			Codec.INT.fieldOf("cell_x").forGetter(Hold::cellX),
			Codec.INT.fieldOf("cell_z").forGetter(Hold::cellZ),
			BlockPos.CODEC.fieldOf("at").forGetter(Hold::at),
			Codec.STRING.optionalFieldOf("lord", "").forGetter(Hold::lord),
			Codec.BOOL.optionalFieldOf("female", false).forGetter(Hold::female),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Hold::look),
			Codec.BOOL.optionalFieldOf("dead", false).forGetter(Hold::dead),
			Codec.INT.optionalFieldOf("men", 0).forGetter(Hold::men),
			Codec.STRING.optionalFieldOf("under", "").forGetter(Hold::under),
			Stands.CODEC.listOf().optionalFieldOf("built", List.of()).forGetter(Hold::built),
			Codec.LONG.optionalFieldOf("grew", 0L).forGetter(Hold::grew),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("standing", Map.of()).forGetter(Hold::standing)).apply(i, Hold::new));

		String key() {
			return this.cellX + "," + this.cellZ;
		}

		Hold lord(String name, CompoundTag look) {
			return new Hold(this.world, this.cellX, this.cellZ, this.at, name, this.female, look, false, this.men, this.under, this.built, this.grew, this.standing);
		}

		/** Without its lord; another stands up for it when it next grows. */
		Hold bereft(boolean nextFemale) {
			return new Hold(this.world, this.cellX, this.cellZ, this.at, "", nextFemale, new CompoundTag(), true, this.men, this.under, this.built, this.grew, this.standing);
		}

		Hold men(int men) {
			return new Hold(this.world, this.cellX, this.cellZ, this.at, this.lord, this.female, this.look, this.dead, Mth.clamp(men, 0, MOST), this.under, this.built, this.grew,
				this.standing);
		}

		Hold grown(long now) {
			return new Hold(this.world, this.cellX, this.cellZ, this.at, this.lord, this.female, this.look, false, Math.min(MOST, this.men + 1), this.under, this.built, now, this.standing);
		}

		Hold under(String whose) {
			return new Hold(this.world, this.cellX, this.cellZ, this.at, this.lord, this.female, this.look, this.dead, this.men, whose, this.built, this.grew, this.standing);
		}

		Hold with(Stands one) {
			List<Stands> all = new ArrayList<>(this.built);
			all.add(one);
			return new Hold(this.world, this.cellX, this.cellZ, this.at, this.lord, this.female, this.look, this.dead, this.men, this.under, List.copyOf(all), this.grew, this.standing);
		}

		Hold stands(UUID player, int more) {
			Map<String, Integer> all = new HashMap<>(this.standing);
			all.merge(player.toString(), more, Integer::sum);
			if (more > 0) {
				all.merge(EVER + player, more, Integer::sum);
			}
			return new Hold(this.world, this.cellX, this.cellZ, this.at, this.lord, this.female, this.look, this.dead, this.men, this.under, this.built, this.grew, Map.copyOf(all));
		}
	}

	/** On whichever level has the joined land: every hold found so far. */
	static final AttachmentType<List<Hold>> HOLDS = AttachmentRegistry.create(JaymosPowers.id("pangaea_holds"), b -> b.persistent(Hold.CODEC.listOf()));

	/** On everyone of a hold's, about just now; anything that has it and isn't in {@link #ABOUT} was left by a server stopping. */
	static final String TAG = "jaymospowers_joined_folk";

	/** One of them who's about: which hold is theirs, whether they're its lord, and the raid they're on (null at home). */
	private record One(ServerLevel level, String hold, World world, boolean lord, @Nullable Raid raid) {
	}

	private static final class Raid {
		final ServerLevel level;
		final String from, target;
		final World world;
		final Vec3 start;
		final int till;
		boolean leaving, took;

		Raid(ServerLevel level, Hold from, Hold target, Vec3 start, int till) {
			this.level = level;
			this.from = from.key();
			this.world = from.world();
			this.target = target.key();
			this.start = start;
			this.till = till;
		}
	}

	private static final Map<PathfinderMob, One> ABOUT = new HashMap<>();
	private static final List<Raid> RAIDS = new ArrayList<>();
	private static final List<Entity> STALE = new ArrayList<>();
	/** "a player|a hold": till when it holds a blow against them; and how long they've been by the Wroth, and when those turn. */
	private static final Map<String, Long> AGAINST = new HashMap<>();
	private static final Map<String, int[]> SUSPENSE = new HashMap<>();
	private static long nextRaid;

	private PangaeaHolds() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(PangaeaHolds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a new one's in ABOUT before its first tick)
			if (entity.entityTags().contains(TAG)) {
				STALE.add(entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			One one = entity instanceof PathfinderMob ? ABOUT.get(entity) : null;
			if (one != null && one.raid == null && source.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
				AGAINST.put(player.getStringUUID() + "|" + one.hold, one.level.getGameTime() + GRUDGE);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			One one = entity instanceof PathfinderMob ? ABOUT.remove(entity) : null;
			if (one != null) {
				died(one, source.getEntity());
			}
		});
	}

	static void clear() {
		ABOUT.clear();
		RAIDS.clear();
		STALE.clear();
		AGAINST.clear();
		SUSPENSE.clear();
		nextRaid = 0L;
		PangaeaCamps.clear();
		DeadMansBargain.clear();
	}

	static List<Hold> all(ServerLevel level) {
		return level.getAttachedOrElse(HOLDS, List.of());
	}

	static @Nullable Hold of(ServerLevel level, String key) {
		return all(level).stream().filter(h -> h.key().equals(key)).findFirst().orElse(null);
	}

	static void put(ServerLevel level, Hold hold) {
		List<Hold> all = new ArrayList<>(all(level));
		all.removeIf(h -> h.key().equals(hold.key()));
		all.add(hold);
		level.setAttached(HOLDS, List.copyOf(all));
	}

	/** The hold {@code npc} is one of, or null; and whether they're its lord. */
	static @Nullable Hold of(LivingEntity npc) {
		One one = npc instanceof PathfinderMob ? ABOUT.get(npc) : null;
		return one == null || one.raid != null ? null : of(one.level, one.hold);
	}

	static boolean lord(LivingEntity npc) {
		One one = npc instanceof PathfinderMob ? ABOUT.get(npc) : null;
		return one != null && one.lord;
	}

	/** Those of the hold {@code key} who are about and at home, its lord first (if they're out). */
	static List<PathfinderMob> home(ServerLevel level, String key) {
		return ABOUT.entrySet().stream().filter(e -> e.getValue().level == level && e.getValue().raid == null && e.getValue().hold.equals(key) && e.getKey().isAlive())
			.sorted(java.util.Comparator.comparing(e -> !e.getValue().lord)).map(Map.Entry::getKey).toList();
	}

	/** Somebody of {@code world}'s to walk with a player ({@link DeadMansBargain}): of no hold here, and gone with the server. */
	static @Nullable PathfinderMob walker(ServerLevel level, World world, String name, CompoundTag look, BlockPos by) {
		return body(level, world, false, false, name, look, beside(level, by, 4));
	}

	/** {@code name}, who looks like {@code look}, has the hold {@code key} from now on, and whoever had it has gone. */
	static void crowned(ServerLevel level, String key, String name, CompoundTag look) {
		Hold hold = of(level, key);
		if (hold == null) {
			return;
		}
		home(level, key).stream().filter(PangaeaHolds::lord).forEach(mob -> {
			ABOUT.remove(mob);
			mob.discard();
		});
		put(level, new Hold(hold.world(), hold.cellX(), hold.cellZ(), hold.at(), name, false, look, false, hold.men(), hold.under(), hold.built(), hold.grew(), hold.standing()));
	}

	/** Whether the Wroth of {@code hold} have turned on {@code player}. */
	private static boolean turned(ServerPlayer player, String hold) {
		int[] s = SUSPENSE.get(player.getStringUUID() + "|" + hold);
		return s != null && s[0] >= s[1];
	}

	// ---------------------------------------------------------------- every five ticks

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % THINKS_EVERY != 0) {
			return;
		}
		STALE.removeIf(e -> {
			if (!ABOUT.containsKey(e) && !DeadMansBargain.guide(e) && !e.isRemoved()) {
				e.discard();
			}
			return true;
		});
		if (Pangaea.joined()) {
			tick(server.overworld());
		}
		ServerLevel trial = server.getLevel(Pangaea.TRIAL);
		if (trial != null && (!trial.players().isEmpty() || !ABOUT.isEmpty())) {
			tick(trial);
		}
	}

	private static void tick(ServerLevel level) {
		if (PangaeaSwitch.busy()) {
			return;
		}
		PangaeaLand land = Pangaea.land(level);
		if (land == null) {
			return;
		}
		long time = level.getGameTime();
		int now = level.getServer().getTickCount();
		if (now % 40 == 0) {
			AGAINST.values().removeIf(till -> till < time);
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					founds(level, land.plan(), player);
				}
			}
			for (Hold hold : all(level)) {
				mind(level, hold, time);
			}
			raids(level, time);
		}
		PangaeaCamps.tick(level);
		DeadMansBargain.tick(level, land.plan(), now);
		for (Raid raid : List.copyOf(RAIDS)) {
			if (raid.level == level) {
				raid(raid, now);
			}
		}
		for (Map.Entry<PathfinderMob, One> one : List.copyOf(ABOUT.entrySet())) {
			if (one.getKey().isRemoved()) {
				ABOUT.remove(one.getKey());
			} else if (one.getValue().level == level && !DeadMansBargain.acting(level, one.getKey())) {
				think(level, one.getKey(), one.getValue(), now, time);
			}
		}
	}

	/** The piece {@code player} is on has its hold found, if they're near its heart and it's all there to be stood on. */
	private static void founds(ServerLevel level, PangaeaPlan plan, ServerPlayer player) {
		PangaeaPlan.Spot spot = plan.at(player.getBlockX(), player.getBlockZ());
		if (!spot.land() || !spot.world().peopled() || PangaeaKept.own(spot) || of(level, spot.cellX() + "," + spot.cellZ()) != null) {
			return;
		}
		double[] heart = plan.heart(spot.cellX(), spot.cellZ());
		if (player.position().distanceTo(new Vec3(heart[0], player.getY(), heart[1])) > FOUNDS) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < 12; i++) {
			// (round about it, where the ground's level enough for a fire, and on this piece)
			double a = random.nextDouble() * Math.PI * 2.0, r = random.nextDouble() * 70.0;
			BlockPos near = BlockPos.containing(heart[0] + Math.cos(a) * r, 0.0, heart[1] + Math.sin(a) * r);
			PangaeaPlan.Spot there = plan.at(near.getX(), near.getZ());
			if (there.cellX() != spot.cellX() || there.cellZ() != spot.cellZ() || there.seam() < PangaeaCamps.REACH + 14 || there.shore() < PangaeaCamps.REACH) {
				continue;
			}
			BlockPos at = PangaeaCamps.find(level, near, "hall", 0, List.of());
			if (at != null) {
				put(level, new Hold(spot.world(), spot.cellX(), spot.cellZ(), at, "", random.nextBoolean(), new CompoundTag(), false, LEAST + random.nextInt(MOST - LEAST),
					"", List.of(), level.getGameTime(), Map.of()));
				return;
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

	/** Every couple of seconds: it grows, builds, and its people come out or go in. */
	private static void mind(ServerLevel level, Hold hold, long time) {
		if (time - hold.grew() > GROWS) {
			hold = hold.grown(time);
			put(level, hold);
		}
		double near = nearest(level, hold.at());
		String key = hold.key();
		List<PathfinderMob> home = ABOUT.entrySet().stream().filter(e -> e.getValue().level == level && e.getValue().raid == null && e.getValue().hold.equals(key)).map(Map.Entry::getKey).toList();
		if (near > GONE) {
			home.forEach(mob -> {
				ABOUT.remove(mob);
				mob.discard();
			});
			return;
		}
		if (near > OUT || !level.isLoaded(hold.at())) {
			return;
		}
		if (!PangaeaCamps.busy(hold.at()) && hold.built().size() < PangaeaCamps.ALL.size()) {
			String what = PangaeaCamps.ALL.get(hold.built().size());
			int turn = level.getRandom().nextInt(4);
			BlockPos at = PangaeaCamps.find(level, hold.at(), what, turn, hold.built());
			if (at != null) {
				PangaeaCamps.raise(level, hold.at(), hold.world(), what, at, turn);
			}
			// (no room for it: they go without)
			hold = hold.with(new Stands(at == null ? "none" : what, at == null ? hold.at().below(400) : at));
			put(level, hold);
		}
		boolean lord = home.stream().anyMatch(mob -> ABOUT.get(mob).lord);
		if (!lord && !hold.dead()) {
			PathfinderMob mob = body(level, hold.world(), hold.female(), true, hold.lord(), hold.look(), beside(level, hold.at(), 6));
			if (mob == null) {
				return;
			}
			ABOUT.put(mob, new One(level, key, hold.world(), true, null));
			if (hold.lord().isEmpty()) {
				CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag tag ? tag : new CompoundTag();
				put(level, hold.lord(mob.getName().getString(), look));
			}
		}
		int out = home.size() - (lord ? 1 : 0);
		for (; out < Math.min(BODIES, hold.men()); out++) {
			PathfinderMob mob = body(level, hold.world(), level.getRandom().nextBoolean(), false, "", new CompoundTag(), beside(level, hold.at(), 14));
			if (mob == null) {
				return;
			}
			ABOUT.put(mob, new One(level, key, hold.world(), false, null));
		}
	}

	private static Vec3 beside(ServerLevel level, BlockPos at, int far) {
		for (int i = 0; i < 12; i++) {
			int x = at.getX() + level.getRandom().nextInt(far * 2 + 1) - far, z = at.getZ() + level.getRandom().nextInt(far * 2 + 1) - far;
			int y = PangaeaCamps.ground(level, x, z);
			if (y != Integer.MIN_VALUE && Math.abs(y - at.getY()) < 8) {
				return new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		return Vec3.atBottomCenterOf(at.above());
	}

	/** One of {@code world}'s people, armed; null without Kingdoms' villagers. */
	private static @Nullable PathfinderMob body(ServerLevel level, World world, boolean female, boolean lord, String name, CompoundTag look, Vec3 at) {
		if (!(KingdomsCompat.call("JoinedFolk", "spawn",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class, String.class, String.class, CompoundTag.class}, null, level, at,
			level.getRandom().nextFloat() * 360.0F, female, lord, world.name(), name, look) instanceof PathfinderMob mob)) {
			return null;
		}
		var health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(lord ? LORD_HEALTH : HEALTH);
			mob.setHealth(mob.getMaxHealth());
		}
		Item arm = lord ? switch (world) {
			case NETHER, CINDER, WROTH -> Items.NETHERITE_AXE;
			case SOLMERE, AETHER -> Items.GOLDEN_SWORD;
			default -> Items.NETHERITE_SWORD;
		} : level.getRandom().nextInt(3) == 0 ? Items.IRON_AXE : Items.IRON_SWORD;
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(arm));
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.08F);
		return mob;
	}

	// ---------------------------------------------------------------- what they do

	private static void think(ServerLevel level, PathfinderMob mob, One one, int now, long time) {
		if (one.raid != null) {
			return;
		}
		Hold hold = of(level, one.hold);
		if (hold == null) {
			ABOUT.remove(mob);
			mob.discard();
			return;
		}
		if (one.world == World.WROTH && one.lord) {
			watches(level, hold);
		}
		LivingEntity foe = foe(level, mob, one, time);
		if (foe != null) {
			ZFighterPatrol.brawl(level, mob, foe, one.lord ? LORD_BLOW : BLOW, one.lord ? 4 : 2);
			return;
		}
		mob.setTarget(null);
		if (one.world == World.WROTH) {
			Player near = level.getNearestPlayer(mob, 24.0);
			if (near != null && !near.isSpectator() && now % STARES_EVERY < STARES) {
				// (all of them at once, and nobody says a word)
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(near, 90.0F, 90.0F);
				return;
			}
		}
		if (mob.getNavigation().isDone() && level.getRandom().nextInt(30) == 0) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = level.getRandom().nextDouble() * (one.lord ? 8.0 : PangaeaCamps.REACH - 4.0);
			int x = Mth.floor(hold.at().getX() + Math.cos(a) * r), z = Mth.floor(hold.at().getZ() + Math.sin(a) * r);
			int y = PangaeaCamps.ground(level, x, z);
			if (y != Integer.MIN_VALUE) {
				mob.getNavigation().moveTo(x + 0.5, y, z + 0.5, 0.55);
			}
		}
	}

	/** Each player by the Wroth's hold: nearer to being gone for, the longer they stay. */
	private static void watches(ServerLevel level, Hold hold) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.isCreative() || !player.isAlive() || !player.blockPosition().closerThan(hold.at(), PangaeaCamps.REACH + 16.0)) {
				continue;
			}
			String who = player.getStringUUID() + "|" + hold.key();
			int[] s = SUSPENSE.computeIfAbsent(who, k -> new int[] {0, TURNS_LEAST + level.getRandom().nextInt(TURNS_MORE)});
			if (s[0] < s[1]) {
				s[0] += THINKS_EVERY;
				if (s[0] >= s[1]) {
					ABOUT.keySet().stream().filter(mob -> ABOUT.get(mob).hold.equals(hold.key()) && ABOUT.get(mob).lord).findFirst().ifPresent(mob -> PangaeaTalk.say(mob, "wroth.turn"));
					level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_NEARBY_CLOSEST, SoundSource.HOSTILE, 1.2F, 0.6F);
				}
			}
		}
	}

	/** Whom {@code mob}, at home, is after: a raider, a monster, or a player its hold holds something against. */
	private static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob mob, One one, long time) {
		Hold hold = of(level, one.hold);
		if (hold == null || !mob.blockPosition().closerThan(hold.at(), CHASES)) {
			return null;
		}
		LivingEntity best = null;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.5, SEES), e -> e != mob && e.isAlive())) {
			if ((best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) && against(one, other, time) && mob.hasLineOfSight(other)) {
				best = other;
			}
		}
		return best;
	}

	private static boolean against(One one, LivingEntity other, long time) {
		if (other instanceof ServerPlayer player) {
			return !player.isCreative() && !player.isSpectator()
				&& (AGAINST.getOrDefault(player.getStringUUID() + "|" + one.hold, 0L) > time || one.world == World.WROTH && turned(player, one.hold));
		}
		One them = other instanceof PathfinderMob ? ABOUT.get(other) : null;
		if (them != null) {
			return them.raid != null && them.raid.target.equals(one.hold);
		}
		return other instanceof net.minecraft.world.entity.monster.Monster monster && monster.getTarget() != null && ABOUT.containsKey(monster.getTarget());
	}

	private static void died(One one, @Nullable Entity by) {
		Hold hold = of(one.level, one.hold);
		if (hold == null) {
			return;
		}
		if (one.raid != null) {
			// (whoever stood with those raided is remembered for it)
			Hold target = of(one.level, one.raid.target);
			if (target != null && by instanceof ServerPlayer player) {
				put(one.level, target.stands(player.getUUID(), 1));
			}
			return;
		}
		if (!one.lord) {
			put(one.level, hold.men(hold.men() - 1));
			return;
		}
		Hold now = hold.bereft(one.level.getRandom().nextBoolean());
		One killer = by instanceof PathfinderMob ? ABOUT.get(by) : null;
		if (killer != null && killer.raid != null) {
			now = now.under(killer.world.name());
			PangaeaTalk.say((PathfinderMob) by, "raid.won");
			killer.raid.leaving = true;
		}
		put(one.level, now);
	}

	// ---------------------------------------------------------------- raids

	private static void raids(ServerLevel level, long time) {
		if (nextRaid == 0L || nextRaid - time > RAID_EVERY * 2L) {
			nextRaid = time + RAID_EVERY / 2 + level.getRandom().nextInt(RAID_EVERY);
			return;
		}
		if (time < nextRaid) {
			return;
		}
		nextRaid = time + RAID_EVERY / 2 + level.getRandom().nextInt(RAID_EVERY);
		all(level).stream().filter(h -> nearest(level, h.at()) < OUT).findFirst().ifPresent(target -> raid(level, target));
	}

	/** A band comes for {@code target} from the nearest piece of another world's that would send one. False if none can. */
	static boolean raid(ServerLevel level, Hold target) {
		PangaeaLand land = Pangaea.land(level);
		if (land == null || RAIDS.stream().anyMatch(r -> r.target.equals(target.key())) || target.built().isEmpty()) {
			return false;
		}
		// (a lord nobody has met yet sends one as well as any: the piece is there)
		PangaeaPlan plan = land.plan();
		Hold from = null;
		double least = RAID_REACH;
		for (Map.Entry<Long, World> piece : plan.pieces().entrySet()) {
			int cellX = (int) (piece.getKey() >> 32), cellZ = (int) (long) piece.getKey();
			World world = piece.getValue();
			if (!world.peopled() || world == target.world() || DeadMansBargain.peace(level, cellX + "," + cellZ, target.key())) {
				continue;
			}
			double[] heart = plan.heart(cellX, cellZ);
			double far = Math.hypot(heart[0] - target.at().getX(), heart[1] - target.at().getZ()) * (0.6 + level.getRandom().nextDouble() * 0.8);
			Hold known = of(level, cellX + "," + cellZ);
			if (far < least && (known == null || !known.dead() && known.men() >= BAND_LEAST)) {
				least = far;
				from = known != null ? known : new Hold(world, cellX, cellZ, BlockPos.containing(heart[0], target.at().getY(), heart[1]), "", false, new CompoundTag(), false, MOST, "",
					List.of(), 0L, Map.of());
			}
		}
		Hold across = across(level, plan, target);
		from = across == null ? from : across;
		if (from == null) {
			return false;
		}
		double a = Mth.atan2(from.at().getZ() - target.at().getZ(), from.at().getX() - target.at().getX());
		for (int i = 0; i < 12; i++) {
			double turn = a + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 0.4;
			int x = Mth.floor(target.at().getX() + Math.cos(turn) * RAID_FROM), z = Mth.floor(target.at().getZ() + Math.sin(turn) * RAID_FROM);
			int y = PangaeaCamps.ground(level, x, z);
			if (y != Integer.MIN_VALUE && Math.abs(y - target.at().getY()) < 24) {
				return sent(level, from, target, new Vec3(x + 0.5, y, z + 0.5));
			}
		}
		return false;
	}

	/** The other half of the Spared, for one half of it: whoever's over the line comes first, till one of them has the other's hold, they've made peace or there's nobody left to send. Null otherwise. */
	static @Nullable Hold across(ServerLevel level, PangaeaPlan plan, Hold target) {
		World other = target.world().other();
		int[] cell = other == null || target.under().equals(other.name()) ? null : plan.of(other);
		if (cell == null || DeadMansBargain.peace(level, cell[0] + "," + cell[1], target.key())) {
			return null;
		}
		Hold known = of(level, cell[0] + "," + cell[1]);
		if (known != null) {
			return known.dead() || known.men() < BAND_LEAST || known.under().equals(target.world().name()) ? null : known;
		}
		double[] heart = plan.heart(cell[0], cell[1]);
		return new Hold(other, cell[0], cell[1], BlockPos.containing(heart[0], target.at().getY(), heart[1]), "", false, new CompoundTag(), false, MOST, "", List.of(), 0L, Map.of());
	}

	private static boolean sent(ServerLevel level, Hold from, Hold target, Vec3 start) {
		Raid raid = new Raid(level, from, target, start, level.getServer().getTickCount() + RAID_LASTS);
		int many = Math.min(from.men(), BAND_LEAST + level.getRandom().nextInt(BAND_MOST - BAND_LEAST + 1));
		PathfinderMob first = null;
		for (int i = 0; i < many; i++) {
			PathfinderMob mob = body(level, from.world(), level.getRandom().nextBoolean(), false, "", new CompoundTag(), beside(level, BlockPos.containing(start), 4));
			if (mob == null) {
				return false;
			}
			ABOUT.put(mob, new One(level, from.key(), from.world(), false, raid));
			first = first == null ? mob : first;
		}
		RAIDS.add(raid);
		level.playSound(null, BlockPos.containing(start), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 8.0F, from.world() == World.WROTH ? 0.55F : 0.9F);
		if (first != null) {
			PangaeaTalk.say(first, from.world() == World.WROTH ? "wroth.raid" : "raid.come");
		}
		return true;
	}

	private static List<PathfinderMob> band(Raid raid) {
		return ABOUT.entrySet().stream().filter(e -> e.getValue().raid == raid).map(Map.Entry::getKey).toList();
	}

	private static void raid(Raid raid, int now) {
		List<PathfinderMob> band = band(raid);
		Hold target = of(raid.level, raid.target);
		if (band.isEmpty() || target == null) {
			over(raid, band, target);
			return;
		}
		raid.leaving |= now > raid.till || band.size() == 1;
		boolean gone = false;
		for (int i = 0; i < band.size(); i++) {
			PathfinderMob mob = band.get(i);
			LivingEntity foe = raid.leaving ? null : prey(raid, mob);
			if (foe != null) {
				ZFighterPatrol.brawl(raid.level, mob, foe, BLOW, 2);
				continue;
			}
			mob.setTarget(null);
			Vec3 to = raid.leaving ? raid.start : Vec3.atBottomCenterOf(target.at());
			gone |= raid.leaving && mob.position().distanceTo(to) < 6.0;
			if (mob.getNavigation().isDone()) {
				mob.getNavigation().moveTo(to.x + i % 3 - 1, to.y, to.z + i / 3 - 1, 0.8);
			}
		}
		if (gone || now > raid.till + 900) {
			over(raid, band, target);
		}
	}

	/** Whom one of a band goes for: anyone of the hold it's come for, and any player who's in the way or fighting them. */
	private static @Nullable LivingEntity prey(Raid raid, PathfinderMob mob) {
		LivingEntity best = null;
		for (LivingEntity other : raid.level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.5, SEES), e -> e != mob && e.isAlive())) {
			One them = other instanceof PathfinderMob ? ABOUT.get(other) : null;
			boolean wanted = them != null ? them.raid == null && them.hold.equals(raid.target)
				: other instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator() && (player.distanceTo(mob) < 10.0 || mob.getLastHurtByMob() == player);
			if (wanted && (best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) && mob.hasLineOfSight(other)) {
				best = other;
			}
		}
		return best;
	}

	/** It's done with: those left go home over the border, the Wroth with one more than they came with, and whoever helped is thanked. */
	private static void over(Raid raid, List<PathfinderMob> band, @Nullable Hold target) {
		RAIDS.remove(raid);
		if (target != null && raid.world == World.WROTH && !band.isEmpty() && target.men() > 0) {
			target = target.men(target.men() - 1);
			put(raid.level, target);
			PathfinderMob one = ABOUT.entrySet().stream().filter(e -> e.getValue().raid == null && !e.getValue().lord && e.getValue().hold.equals(raid.target)).map(Map.Entry::getKey)
				.findFirst().orElse(null);
			if (one != null) {
				ABOUT.remove(one);
				one.discard();
			}
		}
		band.forEach(mob -> {
			ABOUT.remove(mob);
			mob.discard();
		});
		if (target != null) {
			Hold hold = target;
			ABOUT.entrySet().stream().filter(e -> e.getValue().raid == null && e.getValue().lord && e.getValue().hold.equals(hold.key())).findFirst()
				.ifPresent(e -> PangaeaTalk.say(e.getKey(), raid.world == World.WROTH && !band.isEmpty() ? "raid.taken" : "raid.over"));
		}
	}

	/** (An operator's) a raid on the hold nearest {@code player}, now. */
	static boolean raid(ServerPlayer player) {
		ServerLevel level = player.level();
		return all(level).stream().filter(h -> player.blockPosition().closerThan(h.at(), GONE)).findFirst().map(h -> raid(level, h)).orElse(false);
	}

	static Component name(World world) {
		return Component.translatable("pangaea.jaymospowers.world." + world.name().toLowerCase(java.util.Locale.ROOT));
	}
}
