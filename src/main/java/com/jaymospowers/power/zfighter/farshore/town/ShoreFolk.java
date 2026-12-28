package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.farshore.ShoreCamp;
import com.jaymospowers.power.zfighter.farshore.ShoreTown;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farshore.life.ShoreBeast;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.incursion.Raids;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.mojang.serialization.Codec;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * The people of Lastlight ({@link ShoreTown}), out while somebody's there to see them: the Orrish, whose world was struck and who never
 * saw it coming; the Veth, who watched theirs broken to save somebody else's; and the Sarn, whose grandparents broke it, and whose own
 * fell anyway. They go about by where they belong, fight what comes over the wall, and won't speak to anyone who has struck one of them.
 * Whoever is killed is gone, and after {@link #DAYS} days somebody else has their place. Three more of them live in each of the small
 * camps ({@link ShoreCamp}). No people understands another ({@link ShoreTongue}); only {@link Who#BETWEEN}, who grew up among all three,
 * can say what one of them said to another, and will go about with whoever asks her to.
 * <p>
 * The bodies are MCA villagers of Jaymo's Kingdoms ({@code ShoreTownFolk}): without them the town stands empty.
 */
public final class ShoreFolk {
	// ---- tuning ----
	private static final int THINKS_EVERY = 5;
	/** They're out with a player this near the middle, and gone with nobody this near (blocks). */
	private static final double OUT = 90.0, GONE = 130.0;
	private static final double HEALTH = 60.0, SEES = 22.0, STRAYS = 7.0;
	private static final float BLOW = 7.0F;
	/** How long they won't speak to somebody who has struck one of them, and how long a dead one's place is empty (ticks, days). */
	private static final long GRUDGE = 24000L, DAY = 24000L;
	private static final int DAYS = 3;

	/** Whose way they live. */
	public enum People {
		ORR, VETH, SARN;

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Everyone there: what they do, whose people they're of, and the names of whoever has that place, one after another. */
	public enum Who {
		KEEPER("keeper", People.ORR, true, "Odda", "Tansy"),
		SMITH("smith", People.ORR, false, "Brannock", "Hob"),
		READER("reader", People.VETH, true, "Ilvane", "Maelis"),
		TRADER("trader", People.SARN, true, "Skerry", "Pike"),
		ONE("folk", People.ORR, false, "Pim", "Garrel"),
		TWO("folk", People.VETH, false, "Caudry", "Osric"),
		THREE("folk", People.SARN, false, "Morrow", "Keel"),
		FOUR("folk", People.ORR, true, "Wenna", "Bryde"),
		FIVE("folk", People.VETH, true, "Sereth", "Liane"),
		SIX("folk", People.SARN, true, "Tamsin", "Isk"),
		SEVEN("folk", People.ORR, false, "Dunstan", "Colm"),
		EIGHT("folk", People.VETH, false, "Toviel", "Aldric"),
		NINE("folk", People.SARN, false, "Rafe", "Bosun Ode"),
		THROWS_ORR("thrower", People.ORR, true, "Marl", "Etta"),
		THROWS_VETH("thrower", People.VETH, false, "Hesper", "Quill"),
		THROWS_SARN("thrower", People.SARN, true, "Anwick", "Lune"),
		BETWEEN("between", People.ORR, true, "Merrin", "Juniper"),
		FATHOM_CHIEF(ShoreWorld.FATHOM, "chief", People.SARN, true, "Halyard", "Brine"),
		FATHOM_TRADER(ShoreWorld.FATHOM, "camp_trader", People.SARN, false, "Tull", "Spar"),
		FATHOM_CAMPER(ShoreWorld.FATHOM, "camper", People.SARN, true, "Wade", "Cove"),
		TWAIN_CHIEF(ShoreWorld.TWAIN, "chief", People.ORR, false, "Hollis", "Burr"),
		TWAIN_TRADER(ShoreWorld.TWAIN, "camp_trader", People.ORR, true, "Peg", "Maud"),
		TWAIN_CAMPER(ShoreWorld.TWAIN, "camper", People.VETH, true, "Iselle", "Corvane"),
		CULLET_CHIEF(ShoreWorld.CULLET, "chief", People.VETH, false, "Aurelin", "Fenwick"),
		CULLET_TRADER(ShoreWorld.CULLET, "camp_trader", People.VETH, true, "Sable", "Nerys"),
		CULLET_CAMPER(ShoreWorld.CULLET, "camper", People.VETH, false, "Oriel", "Emeric"),
		LONGBONE_CHIEF(ShoreWorld.LONGBONE, "chief", People.ORR, true, "Hettie", "Ansa"),
		LONGBONE_TRADER(ShoreWorld.LONGBONE, "camp_trader", People.ORR, false, "Tam", "Dob"),
		LONGBONE_CAMPER(ShoreWorld.LONGBONE, "camper", People.ORR, true, "Clover", "Nan"),
		WORKS_CHIEF(ShoreWorld.WORKS, "chief", People.SARN, true, "Rudder Jo", "Linnet"),
		WORKS_TRADER(ShoreWorld.WORKS, "camp_trader", People.SARN, false, "Cobb", "Flint"),
		WORKS_CAMPER(ShoreWorld.WORKS, "camper", People.VETH, false, "Casimir", "Lorne");

		/** Which world they live on: Halfday's are the town's, the rest in the camps. */
		public final ShoreWorld home;
		public final String does;
		public final People people;
		final boolean female;
		private final String[] names;

		Who(String does, People people, boolean female, String... names) {
			this(ShoreWorld.HALFDAY, does, people, female, names);
		}

		Who(ShoreWorld home, String does, People people, boolean female, String... names) {
			this.home = home;
			this.does = does;
			this.people = people;
			this.female = female;
			this.names = names;
		}

		/** Whoever has the place after {@code before} others have had it. */
		String name(int before) {
			return this.names[before % this.names.length];
		}

		/** Whether they live in one of the camps, and not the town. */
		public boolean camps() {
			return this.home != ShoreWorld.HALFDAY;
		}

		/** Where they belong in the town, or their camp. */
		public BlockPos spot() {
			ShoreCamp camp = ShoreCamp.of(this.home);
			if (camp != null) {
				String stands = this.does.equals("camper") ? "folk" : this.does.equals("camp_trader") ? "trader" : this.does;
				return camp.spots().stream().filter(s -> s.who().equals(stands)).findFirst().orElseThrow().at();
			}
			int nth = 0;
			for (Who who : values()) {
				if (who == this) {
					break;
				}
				nth += who.does.equals(this.does) ? 1 : 0;
			}
			List<ShoreTown.Spot> all = ShoreTown.SPOTS.stream().filter(s -> s.who().equals(this.does)).toList();
			return all.get(nth % all.size()).at();
		}
	}

	/** On each of them; Kingdoms' {@code ShoreTownFolk} has the same. */
	private static final String TAG = "jaymospowers_shore_folk";

	/** On the Overworld: when each empty place fell empty, how many have had each place before, and each one's face ("KEEPER.0"). */
	public static final AttachmentType<Map<String, Long>> FELL = AttachmentRegistry.create(JaymosPowers.id("shore_folk_fell"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	public static final AttachmentType<Map<String, Integer>> BEFORE = AttachmentRegistry.create(JaymosPowers.id("shore_folk_before"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	public static final AttachmentType<Map<String, CompoundTag>> FACES = AttachmentRegistry.create(JaymosPowers.id("shore_folk_faces"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC)));
	/** On a player: till when nobody there will speak to them (the game's time). */
	public static final AttachmentType<Long> GRUDGES = AttachmentRegistry.create(JaymosPowers.id("shore_folk_grudge"), b -> b.persistent(Codec.LONG));

	static final Map<PathfinderMob, Who> ABOUT = new HashMap<>();
	private static final List<Entity> STALE = new ArrayList<>();

	private ShoreFolk() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ShoreFolk::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			STALE.clear();
			with = null;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG)) {
				STALE.add(entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof PathfinderMob && ABOUT.containsKey(entity) && source.getEntity() instanceof ServerPlayer player && !player.isCreative() && taken > 0.0F) {
				if (!cross(player)) {
					ShoreFolkTalk.say((PathfinderMob) entity, "struck");
				}
				player.setAttached(GRUDGES, player.level().getServer().overworld().getGameTime() + GRUDGE);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Who who = entity instanceof PathfinderMob ? ABOUT.remove(entity) : null;
			if (who != null && entity.level() instanceof ServerLevel level) {
				Map<String, Long> fell = new HashMap<>(level.getServer().overworld().getAttachedOrElse(FELL, Map.of()));
				fell.put(who.name(), level.getServer().overworld().getGameTime());
				level.getServer().overworld().setAttached(FELL, Map.copyOf(fell));
			}
		});
	}

	public static @Nullable Who who(LivingEntity npc) {
		return npc instanceof PathfinderMob ? ABOUT.get(npc) : null;
	}

	/** Whether they're not speaking to {@code player}. */
	static boolean cross(ServerPlayer player) {
		return player.getAttachedOrElse(GRUDGES, 0L) > player.level().getServer().overworld().getGameTime();
	}

	/** Whoever has {@code who}'s place and is about, or null. */
	static @Nullable PathfinderMob about(Who who) {
		return ABOUT.entrySet().stream().filter(e -> e.getValue() == who).map(Map.Entry::getKey).findFirst().orElse(null);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % THINKS_EVERY != 0) {
			return;
		}
		STALE.removeIf(e -> {
			if (!ABOUT.containsKey(e) && !e.isRemoved()) {
				e.discard();
			}
			return true;
		});
		ABOUT.entrySet().removeIf(one -> {
			Place place = place(server, one.getValue());
			if (place == null || one.getKey().level() != place.level) {
				// (their world has gone from under them: whoever got out turns up somewhere else)
				one.getKey().discard();
			}
			return one.getKey().isRemoved();
		});
		if (now % 40 == 0) {
			comesAndGoes(server);
		}
		for (Map.Entry<PathfinderMob, Who> one : List.copyOf(ABOUT.entrySet())) {
			if (one.getKey().level() instanceof ServerLevel level) {
				think(level, one.getKey(), one.getValue());
			}
		}
	}

	/** Where {@code who} belongs now: on which level, by what middle, on what spot; and whether that's the Farwatch's little post. */
	private record Place(ServerLevel level, BlockPos middle, BlockPos spot, boolean post) {
	}

	/** That, or null for somebody who has nowhere left. */
	private static @Nullable Place place(MinecraftServer server, Who who) {
		boolean town = !homeless(server);
		if (!LostWorlds.is(server, who.home.dest())) {
			ServerLevel level = server.getLevel(who.home.level());
			return level == null ? null : new Place(level, who.camps() ? ShoreCamp.of(who.home).middle() : ShoreTown.middle(), who.spot(), false);
		}
		if (who.camps()) {
			// (their world is gone: they come in to the town, while there is one)
			ServerLevel level = town ? server.getLevel(ShoreWorld.HALFDAY.level()) : null;
			List<ShoreTown.Spot> folk = ShoreTown.SPOTS.stream().filter(s -> s.who().equals("folk")).toList();
			return level == null ? null : new Place(level, ShoreTown.middle(), folk.get(who.ordinal() % folk.size()).at().offset(1, 0, 1), false);
		}
		BlockPos off = GOT_OUT.get(who);
		ServerLevel level = off == null ? null : server.getLevel(SpaceFlight.DEEP_SPACE);
		BlockPos post = level == null ? null : BlockPos.containing(SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH).centre());
		return level == null ? null : new Place(level, post, post.offset(off), true);
	}

	/** Whether Halfday has been lost, and the town with it. Those of {@link #GOT_OUT} are at the Farwatch's post by the tear from then on. */
	static boolean homeless(MinecraftServer server) {
		return LostWorlds.is(server, ShoreWorld.HALFDAY.dest());
	}

	/** Who got out again, and where each stands from the middle of the post's deck. */
	private static final Map<Who, BlockPos> GOT_OUT = Map.of(Who.KEEPER, new BlockPos(-1, 1, 2), Who.READER, new BlockPos(3, 1, 2), Who.TRADER, new BlockPos(1, 1, -3));

	/** How many have had {@code who}'s place before whoever has it now. */
	static int before(MinecraftServer server, Who who) {
		return server.overworld().getAttachedOrElse(BEFORE, Map.of()).getOrDefault(who.name(), 0);
	}

	private static void comesAndGoes(MinecraftServer server) {
		long time = server.overworld().getGameTime();
		for (Who who : Who.values()) {
			Place place = place(server, who);
			if (place == null) {
				continue;
			}
			ServerLevel level = place.level;
			double near = Double.MAX_VALUE;
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					near = Math.min(near, Math.sqrt(player.blockPosition().distSqr(place.middle)));
				}
			}
			PathfinderMob mob = about(who);
			if (mob != null) {
				if (near > GONE) {
					mob.discard();
					ABOUT.remove(mob);
				}
				continue;
			}
			// (the post is small, and raised only for somebody near)
			if (near > (place.post ? 36.0 : OUT) || !level.isLoaded(place.spot) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.containing(place.spot).pack())) {
				continue;
			}
			Map<String, Long> fell = server.overworld().getAttachedOrElse(FELL, Map.of());
			Long when = fell.get(who.name());
			if (when != null) {
				if (time - when < DAYS * DAY) {
					continue;
				}
				Map<String, Long> less = new HashMap<>(fell);
				less.remove(who.name());
				server.overworld().setAttached(FELL, Map.copyOf(less));
				Map<String, Integer> more = new HashMap<>(server.overworld().getAttachedOrElse(BEFORE, Map.of()));
				more.merge(who.name(), 1, Integer::sum);
				server.overworld().setAttached(BEFORE, Map.copyOf(more));
			}
			come(level, who, place.spot, before(server, who));
			// (one at a time: MCA's people aren't cheap to make)
			return;
		}
	}

	// ---------------------------------------------------------------- the one who goes between

	/** Who {@link Who#BETWEEN} is going about with, and till when (the server's ticks). */
	private static @Nullable UUID with;
	private static int until;
	/** How long she'll come along, how near she has to be to say what somebody said, and how far she'll follow. */
	private static final int ALONG = 12000;
	private static final double SAYS = 9.0;

	/** She goes about with {@code player} for a while, and says to them what the others say. */
	static void along(ServerPlayer player) {
		with = player.getUUID();
		until = player.level().getServer().getTickCount() + ALONG;
	}

	/** She's asked to stay behind. */
	static void stays() {
		with = null;
	}

	static boolean along(UUID player) {
		return player.equals(with);
	}

	/** Whether she's by {@code player} now, saying it all over. */
	static boolean interprets(ServerPlayer player) {
		if (!player.getUUID().equals(with)) {
			return false;
		}
		PathfinderMob mob = about(Who.BETWEEN);
		return mob != null && mob.isAlive() && mob.level() == player.level() && mob.distanceTo(player) < SAYS;
	}

	private static void come(ServerLevel level, Who who, BlockPos spot, int before) {
		String face = who.name() + "." + before;
		CompoundTag look = level.getServer().overworld().getAttachedOrElse(FACES, Map.of()).getOrDefault(face, new CompoundTag());
		// (whoever comes after may be anyone)
		boolean female = before % 2 == 0 == who.female;
		if (!(KingdomsCompat.call("ShoreTownFolk", "spawn",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, CompoundTag.class}, null, level, Vec3.atBottomCenterOf(spot),
			level.getRandom().nextFloat() * 360.0F, female, who.people.key(), who.name(before), look) instanceof PathfinderMob mob)) {
			return;
		}
		ABOUT.put(mob, who);
		if (look.isEmpty() && KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag made) {
			Map<String, CompoundTag> faces = new HashMap<>(level.getServer().overworld().getAttachedOrElse(FACES, Map.of()));
			faces.put(face, made);
			level.getServer().overworld().setAttached(FACES, Map.copyOf(faces));
		}
		var health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH);
			mob.setHealth(mob.getMaxHealth());
		}
		Item holds = switch (who.does) {
			case "smith" -> Items.IRON_AXE;
			case "reader" -> Items.WRITABLE_BOOK;
			case "trader", "keeper", "between", "camp_trader" -> Items.AIR;
			default -> who.people == People.SARN ? Items.TRIDENT : who.people == People.VETH ? Items.IRON_SWORD : Items.IRON_SHOVEL;
		};
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(holds));
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	private static void think(ServerLevel level, PathfinderMob mob, Who who) {
		LivingEntity foe = null;
		if (!who.does.equals("trader") && who != Who.BETWEEN) {
			for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.6, SEES), e -> e != mob && e.isAlive() && unwelcome(e))) {
				if ((foe == null || other.distanceToSqr(mob) < foe.distanceToSqr(mob)) && mob.hasLineOfSight(other)) {
					foe = other;
				}
			}
		}
		if (foe != null) {
			ZFighterPatrol.brawl(level, mob, foe, BLOW, 2);
			return;
		}
		mob.setTarget(null);
		if (who == Who.BETWEEN && with != null) {
			Player asked = level.getPlayerByUUID(with);
			if (asked == null || level.getServer().getTickCount() > until || !ShoreTown.in(asked.getBlockX(), asked.getBlockZ(), 14)) {
				// (she doesn't go far from the wall)
				with = null;
			} else {
				if (mob.distanceTo(asked) > 4.0F) {
					mob.getNavigation().moveTo(asked, 0.85);
				} else {
					mob.getNavigation().stop();
					mob.getLookControl().setLookAt(asked, 30.0F, 30.0F);
				}
				return;
			}
		}
		Place place = place(level.getServer(), who);
		if (place == null) {
			return;
		}
		BlockPos spot = place.spot;
		double off = mob.position().distanceTo(Vec3.atBottomCenterOf(spot));
		double strays = place.post ? 1.5 : who.camps() ? STRAYS * 0.6 : STRAYS;
		boolean throwing = who.does.equals("thrower") && ShoreThrowers.called(level);
		Player near = level.getNearestPlayer(mob, 5.0);
		if (near != null && !throwing && off < strays + 3.0) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
			return;
		}
		if (!mob.getNavigation().isDone()) {
			return;
		}
		if (off > (throwing ? 1.6 : strays)) {
			mob.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, throwing ? 0.9 : 0.6);
		} else if (!throwing && strays > 2.0 && level.getRandom().nextInt(28) == 0) {
			mob.getNavigation().moveTo(spot.getX() + level.getRandom().nextInt(7) - 3 + 0.5, spot.getY(), spot.getZ() + level.getRandom().nextInt(7) - 3 + 0.5, 0.5);
		}
	}

	/** What they put out when it comes near: beasts that hunt, and anyone a falling world sends down. */
	private static boolean unwelcome(LivingEntity e) {
		return e instanceof ShoreBeast beast && beast.kind().hostile || e.entityTags().contains(Raids.TAG) || e.entityTags().contains(Landing.TAG);
	}
}
