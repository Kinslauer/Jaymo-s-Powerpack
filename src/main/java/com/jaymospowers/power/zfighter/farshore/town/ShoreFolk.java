package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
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
 * Whoever is killed is gone, and after {@link #DAYS} days somebody else has their place.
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
		THROWS_SARN("thrower", People.SARN, true, "Anwick", "Lune");

		public final String does;
		public final People people;
		final boolean female;
		private final String[] names;

		Who(String does, People people, boolean female, String... names) {
			this.does = does;
			this.people = people;
			this.female = female;
			this.names = names;
		}

		/** Whoever has the place after {@code before} others have had it. */
		String name(int before) {
			return this.names[before % this.names.length];
		}

		/** Where they belong in the town. */
		BlockPos spot() {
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

	private static final Map<PathfinderMob, Who> ABOUT = new HashMap<>();
	private static final List<Entity> STALE = new ArrayList<>();

	private ShoreFolk() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ShoreFolk::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			STALE.clear();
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
		ServerLevel level = server.getLevel(homeless(server) ? SpaceFlight.DEEP_SPACE : ShoreWorld.HALFDAY.level());
		if (level == null || level.players().isEmpty() && ABOUT.isEmpty()) {
			return;
		}
		ABOUT.keySet().removeIf(mob -> {
			if (mob.level() != level) {
				// (their world has gone from under them: they turn up at the Farwatch's post)
				mob.discard();
			}
			return mob.isRemoved();
		});
		if (now % 40 == 0) {
			comesAndGoes(level);
		}
		for (Map.Entry<PathfinderMob, Who> one : List.copyOf(ABOUT.entrySet())) {
			think(level, one.getKey(), one.getValue());
		}
	}

	/** Whether Halfday has been lost, and the town with it. Those of {@link #GOT_OUT} are at the Farwatch's post by the tear from then on. */
	static boolean homeless(MinecraftServer server) {
		return LostWorlds.is(server, ShoreWorld.HALFDAY.dest());
	}

	/** Who got out again, and where each stands from the middle of the post's deck. */
	private static final Map<Who, BlockPos> GOT_OUT = Map.of(Who.KEEPER, new BlockPos(-1, 1, 2), Who.READER, new BlockPos(3, 1, 2), Who.TRADER, new BlockPos(1, 1, -3));

	private static BlockPos middle(ServerLevel level) {
		return homeless(level.getServer()) ? BlockPos.containing(SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH).centre()) : ShoreTown.middle();
	}

	/** Where {@code who} belongs now; null for one who didn't get out. */
	private static @Nullable BlockPos spot(ServerLevel level, Who who) {
		if (!homeless(level.getServer())) {
			return who.spot();
		}
		BlockPos off = GOT_OUT.get(who);
		return off == null ? null : middle(level).offset(off);
	}

	private static void comesAndGoes(ServerLevel level) {
		BlockPos middle = middle(level);
		double near = Double.MAX_VALUE;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator()) {
				near = Math.min(near, Math.sqrt(player.blockPosition().distSqr(middle)));
			}
		}
		if (near > GONE) {
			ABOUT.keySet().forEach(Entity::discard);
			ABOUT.clear();
			return;
		}
		// (the post is small, and raised only for somebody near)
		if (near > (homeless(level.getServer()) ? 36.0 : OUT) || !level.isLoaded(middle)) {
			return;
		}
		long time = level.getServer().overworld().getGameTime();
		Map<String, Long> fell = level.getServer().overworld().getAttachedOrElse(FELL, Map.of());
		Map<String, Integer> before = level.getServer().overworld().getAttachedOrElse(BEFORE, Map.of());
		for (Who who : Who.values()) {
			BlockPos spot = spot(level, who);
			if (spot == null || ABOUT.containsValue(who)) {
				continue;
			}
			Long when = fell.get(who.name());
			if (when != null) {
				if (time - when < DAYS * DAY) {
					continue;
				}
				Map<String, Long> less = new HashMap<>(fell);
				less.remove(who.name());
				fell = Map.copyOf(less);
				level.getServer().overworld().setAttached(FELL, fell);
				Map<String, Integer> more = new HashMap<>(before);
				more.merge(who.name(), 1, Integer::sum);
				before = Map.copyOf(more);
				level.getServer().overworld().setAttached(BEFORE, before);
			}
			if (!level.isLoaded(spot) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.containing(spot).pack())) {
				continue;
			}
			come(level, who, spot, before.getOrDefault(who.name(), 0));
			// (one at a time: MCA's people aren't cheap to make)
			return;
		}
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
			case "trader", "keeper" -> Items.AIR;
			default -> who.people == People.SARN ? Items.TRIDENT : who.people == People.VETH ? Items.IRON_SWORD : Items.IRON_SHOVEL;
		};
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(holds));
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	private static void think(ServerLevel level, PathfinderMob mob, Who who) {
		LivingEntity foe = null;
		if (!who.does.equals("trader")) {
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
		BlockPos spot = spot(level, who);
		if (spot == null) {
			return;
		}
		double off = mob.position().distanceTo(Vec3.atBottomCenterOf(spot));
		double strays = homeless(level.getServer()) ? 1.5 : STRAYS;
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
