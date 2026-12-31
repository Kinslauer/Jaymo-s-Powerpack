package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.chrono.future.FutureAndroids;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The four who came to drill into Longbone (Andy picked who and what they're called): Wendle, a tinkerer, whose drill it is; Lathe, an
 * android, who counts; Tatter, Bio-built, who feels it first; and Kerrec, a Warrior-born scholar, who has read something like this before.
 * MCA's people of Jaymo's Kingdoms ({@code DigCrew}); without them the camp stands empty and the hill still wakes. They're about while
 * somebody's near, keep the faces they were first seen with, and can't be hurt. What they say is {@link LongboneTalk}'s.
 */
public final class LongboneCrew {
	public enum Who {
		WENDLE("Wendle", false, "EARTHLING", "zfighter/tinkerer_1", 60, -196, Items.IRON_PICKAXE),
		LATHE("Lathe", true, "EARTHLING", "future/holdout_1", 57, -189, Items.CLOCK),
		TATTER("Tatter", false, "BIOBUILT", "future/holdout_4", 55, -196, Items.AIR),
		KERREC("Kerrec", true, "WARRIORBORN", "zfighter/star_reader_2", 59, -188, Items.BOOK);

		final String name;
		final boolean female;
		final String blood, clothes;
		/** Where they stand, and what they hold. */
		final BlockPos spot;
		final Item holds;
		/** Whether they'd go home, once it's all over: the other two stay whatever is said. */
		final boolean goes;

		Who(String name, boolean female, String blood, String clothes, int x, int z, Item holds) {
			this.name = name;
			this.female = female;
			this.blood = blood;
			this.clothes = clothes;
			this.spot = new BlockPos(x, LongboneDig.Y + 1, z);
			this.holds = holds;
			this.goes = name.equals("Wendle") || name.equals("Lathe");
		}

		/** Where they are now: out at the rib, or at the camp. */
		BlockPos place() {
			return OUT_THERE.getOrDefault(this, this.spot);
		}

		String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	/** On each of them; Kingdoms' {@code DigCrew} has the same. */
	private static final String TAG = "jaymospowers_longbone_crew";
	private static final double OUT = 90.0, GONE = 130.0;

	/** On the Overworld: each one's face. */
	public static final AttachmentType<Map<String, CompoundTag>> FACES = AttachmentRegistry.create(JaymosPowers.id("longbone_crew_faces"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC)));

	/** On the Overworld: whether Wendle and Lathe have gone home (absent while nobody has said). */
	public static final AttachmentType<Boolean> LEFT = AttachmentRegistry.create(JaymosPowers.id("longbone_crew_left"), b -> b.persistent(Codec.BOOL));

	private static final Map<Who, PathfinderMob> ABOUT = new EnumMap<>(Who.class);
	/** Where they are, while out ({@link LongboneRun}). */
	private static final Map<Who, BlockPos> OUT_THERE = new EnumMap<>(Who.class);
	private static final List<Entity> STALE = new ArrayList<>();
	/** Whoever has gone home, and is only here for as long as somebody goes back through it. */
	private static final java.util.Set<Who> REMEMBERED = java.util.EnumSet.noneOf(Who.class);

	private LongboneCrew() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			STALE.clear();
			REMEMBERED.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG)) {
				STALE.add(entity);
			}
		});
	}

	static @Nullable Who who(LivingEntity npc) {
		for (Map.Entry<Who, PathfinderMob> one : ABOUT.entrySet()) {
			if (one.getValue() == npc) {
				return one.getKey();
			}
		}
		return null;
	}

	static boolean left(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(LEFT));
	}

	/** They'll go home, the next time nobody's by to see; or they'll come back (or stay). */
	static void leaves(MinecraftServer server, boolean go) {
		server.overworld().setAttached(LEFT, go);
	}

	static void forget(MinecraftServer server) {
		server.overworld().removeAttached(LEFT);
	}

	static @Nullable PathfinderMob about(Who who) {
		PathfinderMob mob = ABOUT.get(who);
		return mob == null || mob.isRemoved() || !mob.isAlive() ? null : mob;
	}

	/** Every half second: they come as somebody nears ({@code near}, blocks), and go when there's nobody. */
	static void tick(ServerLevel level, double near) {
		STALE.removeIf(e -> {
			// (one saved as the world was left: they're made afresh)
			if (!ABOUT.containsValue(e) && !e.isRemoved()) {
				e.discard();
			}
			return true;
		});
		ABOUT.values().removeIf(Entity::isRemoved);
		if (near > GONE) {
			ABOUT.values().forEach(Entity::discard);
			ABOUT.clear();
			return;
		}
		if (near > OUT || LongboneDig.waking()) {
			return;
		}
		for (Who who : Who.values()) {
			if (!ABOUT.containsKey(who) && !(who.goes && left(level.getServer())) && level.isLoaded(who.place()) && level.areEntitiesLoaded(ChunkPos.containing(who.place()).pack())) {
				come(level, who);
				// (one at a time: MCA's people aren't cheap to make)
				return;
			}
		}
	}

	/** They're out there now, each at their own place. */
	static void out(ServerLevel level, Map<Who, BlockPos> places) {
		OUT_THERE.putAll(places);
		if (left(level.getServer())) {
			// (somebody's going back through it, and they were there)
			for (Who who : places.keySet()) {
				if (who.goes && about(who) == null && level.isLoaded(who.place())) {
					come(level, who);
					REMEMBERED.add(who);
				}
			}
		}
		moves();
	}

	/** Back to the camp. */
	static void home() {
		if (!OUT_THERE.isEmpty()) {
			OUT_THERE.clear();
			REMEMBERED.forEach(who -> {
				PathfinderMob mob = ABOUT.remove(who);
				if (mob != null) {
					mob.discard();
				}
			});
			REMEMBERED.clear();
			moves();
		}
	}

	private static void moves() {
		ABOUT.forEach((who, mob) -> {
			if (!mob.isRemoved()) {
				mob.getNavigation().stop();
				mob.snapTo(Vec3.atBottomCenterOf(who.place()), who.place() == who.spot ? 90.0F : 180.0F, 0.0F);
				mob.setHomeTo(who.place(), 2);
			}
		});
	}

	private static void come(ServerLevel level, Who who) {
		Map<String, CompoundTag> faces = level.getServer().overworld().getAttachedOrElse(FACES, Map.of());
		CompoundTag look = faces.getOrDefault(who.name(), new CompoundTag());
		if (!(KingdomsCompat.call("DigCrew", "spawn",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, String.class, CompoundTag.class}, null, level, Vec3.atBottomCenterOf(who.place()),
			90.0F, who.female, who.name, who.blood, who.clothes, look) instanceof PathfinderMob mob)) {
			return;
		}
		ABOUT.put(who, mob);
		if (look.isEmpty() && KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag made) {
			Map<String, CompoundTag> more = new HashMap<>(faces);
			more.put(who.name(), made);
			level.getServer().overworld().setAttached(FACES, Map.copyOf(more));
		}
		mob.setPermanentlyInvulnerable(true);
		mob.setHomeTo(who.place(), 2);
		if (who == Who.LATHE) {
			// (an android wears its Rig)
			FutureAndroids.rigUp((Mob) mob, false);
		}
		if (who.holds != Items.AIR) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(who.holds));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
	}
}
