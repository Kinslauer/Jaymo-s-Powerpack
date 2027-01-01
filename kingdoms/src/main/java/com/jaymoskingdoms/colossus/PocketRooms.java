package com.jaymoskingdoms.colossus;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.oldage.ProvingGrounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's picks (2026-12-15): the worst of a patron's haunting ({@link Shades}, its fifth stage) takes you, for a few seconds,
 * into a dim black room in a dimension of its own ({@link #POCKET}), and puts you back exactly where you stood. Nothing
 * there can hurt you. One of two rooms:
 * <ul>
 * <li><b>The copies</b>: "the room of clones should be all npcs of humanoids you killed". Every humanoid you kill
 * ({@link Temperaments#humanoid}: villagers, folk, illagers, witches, piglins, traders) is remembered on you as it looked
 * ({@link #KILLS}, the last {@link #KILLS_KEPT}). In the room they all stand round you, still and silent, and stare.</li>
 * <li><b>The shade</b>: your patron's shade ({@link PatronShade}) stands across the room with its back to you. Come within
 * {@link #TURN_NEAR} blocks (or wait long enough) and it turns and comes at you; when it reaches you, you are home.</li>
 * </ul>
 * One who has killed nobody gets the shade. A room is built when it is used and taken away after; a crash or a log-out
 * there puts you home when you are back ({@link #BACK}).
 */
public final class PocketRooms {
	public static final ResourceKey<Level> POCKET = ResourceKey.create(Registries.DIMENSION, JaymosKingdoms.id("pocket"));
	static final String TAG = "jaymoskingdoms.pocket";
	/** Rooms stand this far apart along x, on this floor; a room is this many blocks from the middle to a wall, and this high. */
	static final int SPACING = 64, FLOOR = 64, HALF = 8, HIGH = 6;
	/** The faint light in the room (0-15). */
	static final int LIGHT = 3;
	/** How many of your kills are remembered (the newest). */
	static final int KILLS_KEPT = 16;
	/** A remembered look longer than this (characters) keeps only what it was. */
	static final int LOOK_MOST = 16000;
	/** The copies stand in rings this far round you. */
	static final double NEAR_RING = 3.5, FAR_RING = 6.0;
	/** How long each room lasts (ticks), and the blind moment at its end. */
	static final int COPIES_TICKS = 20 * 10, SHADE_TICKS = 20 * 25, END_TICKS = 20;
	/** The shade turns when you come this near, or this long before the room ends; then comes this fast; and reaches you here. */
	static final double TURN_NEAR = 3.0, LUNGE_SPEED = 0.6, CAUGHT = 1.1;
	static final int TURN_LATE = 20 * 8, TURN_TICKS = 8;
	/** A heartbeat every this many ticks in the room of copies. */
	static final int HEARTBEAT = 25;

	/** What a remembered body drops: who and where it was, and what nobody sees. */
	private static final Set<String> DROP = Set.of("UUID", "Pos", "Motion", "Rotation", "Health", "DeathTime", "HurtTime", "HurtByTimestamp",
		"Fire", "Air", "FallDistance", "fall_distance", "OnGround", "PortalCooldown", "AbsorptionAmount", "Brain", "brain", "Offers", "offers",
		"Gossips", "gossips", "Inventory", "Passengers", "Leash", "leash", "active_effects", "ActiveEffects", "Tags", "NoAI", "Xp",
		"sleeping_pos");

	/** On a player: the looks of the humanoids they have killed, oldest first. Kept through death. */
	public static final AttachmentType<List<CompoundTag>> KILLS = AttachmentRegistry.create(JaymosKingdoms.id("pocket_kills"),
		b -> b.persistent(CompoundTag.CODEC.listOf()).copyOnDeath());
	/** On a player in a room: where to put them back. */
	public static final AttachmentType<ProvingGrounds.Back> BACK = AttachmentRegistry.create(JaymosKingdoms.id("pocket_back"),
		b -> b.persistent(ProvingGrounds.Back.CODEC));

	enum Kind {
		COPIES, SHADE
	}

	private static final class Scene {
		final int plot;
		final ServerLevel room;
		final BlockPos centre;
		final UUID who;
		final Kind kind;
		final long since;
		final List<Mob> copies = new ArrayList<>();
		@Nullable PatronShade shade;
		int turned = -1;
		long endAt = -1L;

		Scene(int plot, ServerLevel room, UUID who, Kind kind, long since) {
			this.plot = plot;
			this.room = room;
			this.centre = new BlockPos(plot * SPACING, FLOOR, 0);
			this.who = who;
			this.kind = kind;
			this.since = since;
		}

		Vec3 middle() {
			return Vec3.atBottomCenterOf(this.centre.above());
		}
	}

	private static final Map<Integer, Scene> SCENES = new HashMap<>();
	private static final Map<UUID, Scene> BY_PLAYER = new HashMap<>();

	private PocketRooms() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("pocket room attachments: {} {}", KILLS, BACK);
		ServerTickEvents.END_SERVER_TICK.register(PocketRooms::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(PocketRooms::killed);
		// nothing in a room can hurt you, the copies can't be hurt, and the room can't be broken
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !BY_PLAYER.containsKey(entity.getUUID())
				&& !(entity.entityTags().contains(TAG) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !BY_PLAYER.containsKey(player.getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Scene s = BY_PLAYER.get(handler.getPlayer().getUUID());
			if (s != null) {
				// the room goes; they are put back when they come back (mend)
				close(s, false);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> mend(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Scene s : List.copyOf(SCENES.values())) {
				close(s, true);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !live(entity)) {
				entity.discard();
			}
		});
	}

	/** {@code player} is in a room now. */
	public static boolean inside(Entity player) {
		return BY_PLAYER.containsKey(player.getUUID());
	}

	// ---- remembering the dead ----

	private static void killed(LivingEntity entity, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer sp) || entity instanceof Player || entity.entityTags().contains(TAG)
			|| !Temperaments.humanoid(entity)) {
			return;
		}
		CompoundTag look;
		try {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
			entity.saveWithoutId(out);
			look = out.buildResult();
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't remember the look of a killed {}: {}", entity.getType(), e.toString());
			look = new CompoundTag();
		}
		for (String key : DROP) {
			look.remove(key);
		}
		String id = EntityType.getKey(entity.getType()).toString();
		look.putString("id", id);
		if (look.toString().length() > LOOK_MOST) {
			look = new CompoundTag();
			look.putString("id", id);
		}
		List<CompoundTag> kills = new ArrayList<>(sp.getAttachedOrElse(KILLS, List.of()));
		kills.add(look);
		while (kills.size() > KILLS_KEPT) {
			kills.remove(0);
		}
		sp.setAttached(KILLS, List.copyOf(kills));
	}

	// ---- taking someone away ----

	/** (From {@link Shades}) takes {@code sp} into a room: the copies if they've killed, else (or by chance) the shade. */
	static boolean take(ServerPlayer sp) {
		List<CompoundTag> kills = sp.getAttachedOrElse(KILLS, List.of());
		return open(sp, !kills.isEmpty() && sp.getRandom().nextBoolean() ? Kind.COPIES : Kind.SHADE);
	}

	static boolean open(ServerPlayer sp, Kind kind) {
		ServerLevel room = sp.level().getServer().getLevel(POCKET);
		if (room == null || BY_PLAYER.containsKey(sp.getUUID()) || ProvingGrounds.inside(sp) || !sp.isAlive()) {
			return false;
		}
		int plot = 0;
		while (SCENES.containsKey(plot)) {
			plot++;
		}
		Scene s = new Scene(plot, room, sp.getUUID(), kind, room.getGameTime());
		build(room, s.centre);
		sp.setAttached(BACK, new ProvingGrounds.Back(sp.level().dimension(), sp.position(), sp.getYRot(), Optional.empty()));
		SCENES.put(plot, s);
		BY_PLAYER.put(sp.getUUID(), s);
		sp.stopRiding();
		sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 25, 0, false, false, true));
		Vec3 mid = s.middle();
		if (kind == Kind.COPIES) {
			teleport(sp, room, mid, -90.0F);
			copies(s, sp);
		} else {
			teleport(sp, room, mid.add(-HALF + 2.0, 0.0, 0.0), -90.0F);
			Patron p = Patrons.of(sp);
			Vec3 at = mid.add(HALF - 4.0, 0.0, 0.0);
			s.shade = PatronShade.make(room, p == null ? Patron.TRUTH : p, PatronShade.AWAY, sp.getUUID(), at, -90.0F);
		}
		return true;
	}

	/** The copies of {@code sp}'s dead, round them in two rings, facing them. */
	private static void copies(Scene s, ServerPlayer sp) {
		List<CompoundTag> kills = sp.getAttachedOrElse(KILLS, List.of());
		int n = kills.size();
		int near = Math.min(n, 7);
		Vec3 mid = s.middle();
		for (int i = 0; i < n; i++) {
			boolean inner = i < near;
			int index = inner ? i : i - near, count = inner ? near : n - near;
			// spread from beside you on one side, round the front, to beside you on the other
			double a = Math.toRadians(count <= 1 ? 0.0 : -110.0 + 220.0 * index / (count - 1));
			double r = inner ? NEAR_RING : FAR_RING;
			Vec3 at = mid.add(Math.cos(a) * r, 0.0, Math.sin(a) * r);
			float yaw = yawTo(at, mid);
			Entity e;
			try {
				e = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, s.room.registryAccess(), kills.get(i)), s.room,
					EntitySpawnReason.LOAD, c -> {
						c.snapTo(at.x, at.y, at.z, yaw, 0.0F);
						return c;
					});
			} catch (RuntimeException ex) {
				JaymosKingdoms.LOGGER.warn("A killed one's copy wouldn't load: {}", ex.toString());
				continue;
			}
			if (!(e instanceof Mob m)) {
				if (e != null) {
					e.discard();
				}
				continue;
			}
			m.setNoAi(true);
			m.setSilent(true);
			m.setPersistenceRequired();
			m.setHealth(m.getMaxHealth());
			m.addTag(TAG);
			stare(m, sp);
			// (in the list before it's added, or the clean-up on load would take it)
			s.copies.add(m);
			if (!s.room.addFreshEntity(m)) {
				s.copies.remove(m);
			}
		}
	}

	// ---- each tick ----

	private static void tick(MinecraftServer server) {
		if (SCENES.isEmpty()) {
			return;
		}
		for (Scene s : List.copyOf(SCENES.values())) {
			ServerPlayer sp = server.getPlayerList().getPlayer(s.who);
			if (sp == null || sp.level() != s.room) {
				close(s, sp != null);
				continue;
			}
			long now = s.room.getGameTime(), age = now - s.since;
			if (s.endAt >= 0L) {
				if (now >= s.endAt) {
					close(s, true);
				}
				continue;
			}
			Vec3 mid = s.middle();
			// no way out but the end
			if (sp.getY() < FLOOR - 1 || Math.abs(sp.getX() - mid.x) > HALF + 1 || Math.abs(sp.getZ() - mid.z) > HALF + 1) {
				teleport(sp, s.room, mid, sp.getYRot());
			}
			if (s.kind == Kind.COPIES) {
				for (Mob m : s.copies) {
					stare(m, sp);
				}
				if (age % HEARTBEAT == 0) {
					Shades.sound(sp, SoundEvents.WARDEN_HEARTBEAT, sp.position(), 1.0F, 0.8F);
				}
				if (age >= COPIES_TICKS) {
					end(s, sp);
				}
				continue;
			}
			PatronShade shade = s.shade;
			if (shade == null || shade.isRemoved()) {
				end(s, sp);
				continue;
			}
			if (s.turned < 0) {
				if (shade.distanceTo(sp) <= TURN_NEAR || age >= SHADE_TICKS - TURN_LATE) {
					s.turned = 0;
					shade.mode(PatronShade.LUNGE);
					shade.face(sp.position());
					Shades.sound(sp, SoundEvents.ENDERMAN_SCREAM, shade.position(), 1.0F, 0.5F);
				}
				continue;
			}
			s.turned++;
			shade.face(sp.position());
			if (s.turned > TURN_TICKS) {
				Vec3 to = Shades.flat(sp.position().subtract(shade.position()));
				shade.setPos(shade.position().add(to.scale(LUNGE_SPEED)));
			}
			if (shade.distanceTo(sp) <= CAUGHT) {
				end(s, sp);
			}
		}
	}

	/** The room's last moment: a blink of blindness, then home. */
	private static void end(Scene s, ServerPlayer sp) {
		s.endAt = s.room.getGameTime() + END_TICKS;
		sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, END_TICKS + 20, 0, false, false, true));
		Shades.sound(sp, SoundEvents.ELDER_GUARDIAN_CURSE, sp.position(), 0.6F, 0.6F);
	}

	/** The room is over: its things go, and (if {@code home}) its player is put back. */
	private static void close(Scene s, boolean home) {
		SCENES.remove(s.plot);
		BY_PLAYER.remove(s.who);
		ServerPlayer sp = s.room.getServer().getPlayerList().getPlayer(s.who);
		if (home && sp != null) {
			home(sp);
		}
		for (Mob m : s.copies) {
			m.discard();
		}
		s.copies.clear();
		if (s.shade != null) {
			s.shade.discard();
		}
		AABB box = box(s.centre);
		// what they dropped there follows them home
		ServerLevel to = sp != null && sp.level() != s.room ? sp.level() : null;
		for (ItemEntity item : s.room.getEntitiesOfClass(ItemEntity.class, box)) {
			if (to != null) {
				item.teleport(new TeleportTransition(to, sp.position(), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			} else {
				item.discard();
			}
		}
		for (Entity e : s.room.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof Player) && !(e instanceof ItemEntity))) {
			e.discard();
		}
		clear(s.room, s.centre);
	}

	private static void home(ServerPlayer sp) {
		ProvingGrounds.Back back = sp.getAttached(BACK);
		sp.removeAttached(BACK);
		if (back == null) {
			return;
		}
		ServerLevel level = sp.level().getServer().getLevel(back.dimension());
		if (level == null) {
			level = sp.level().getServer().overworld();
			teleport(sp, level, Vec3.atBottomCenterOf(level.getRespawnData().pos()), back.yaw());
			return;
		}
		teleport(sp, level, back.pos(), back.yaw());
	}

	/** Back after a crash or a log-out in a room: put home. */
	private static void mend(ServerPlayer sp) {
		if (sp.getAttached(BACK) != null && !BY_PLAYER.containsKey(sp.getUUID())) {
			home(sp);
		}
	}

	private static boolean live(Entity e) {
		for (Scene s : SCENES.values()) {
			if (s.copies.contains(e)) {
				return true;
			}
		}
		return false;
	}

	// ---- small things ----

	/** Turns {@code m} (body, head and eyes) to look at {@code sp}. */
	private static void stare(Mob m, ServerPlayer sp) {
		float yaw = yawTo(m.position(), sp.position());
		double dy = sp.getEyeY() - m.getEyeY();
		double flat = Math.sqrt(m.distanceToSqr(sp.getX(), m.getY(), sp.getZ()));
		float pitch = (float) -(Mth.atan2(dy, flat) * Mth.RAD_TO_DEG);
		m.setYRot(yaw);
		m.setYHeadRot(yaw);
		m.setYBodyRot(yaw);
		m.setXRot(pitch);
	}

	private static float yawTo(Vec3 from, Vec3 to) {
		return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	private static void teleport(ServerPlayer sp, ServerLevel level, Vec3 to, float yaw) {
		sp.teleportTo(level, to.x, to.y, to.z, Set.<Relative>of(), yaw, 0.0F, false);
		sp.resetFallDistance();
	}

	private static AABB box(BlockPos centre) {
		return new AABB(centre).inflate(HALF + 4, HIGH + 6, HALF + 4);
	}

	/** The room: black floor, walls and roof, and a faint light. */
	private static void build(ServerLevel level, BlockPos centre) {
		clear(level, centre);
		BlockState black = Blocks.CONCRETE.pick(DyeColor.BLACK).defaultBlockState();
		BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = 0; dy <= HIGH + 1; dy++) {
			for (int dx = -HALF; dx <= HALF; dx++) {
				for (int dz = -HALF; dz <= HALF; dz++) {
					boolean shell = dy == 0 || dy == HIGH + 1 || Math.abs(dx) == HALF || Math.abs(dz) == HALF;
					if (shell) {
						level.setBlock(at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz), black, 2);
					} else if (dy == HIGH && Math.floorMod(dx, 4) == 0 && Math.floorMod(dz, 4) == 0) {
						level.setBlock(at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz), light, 2);
					}
				}
			}
		}
	}

	private static void clear(ServerLevel level, BlockPos centre) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = -1; dy <= HIGH + 2; dy++) {
			for (int dx = -HALF - 1; dx <= HALF + 1; dx++) {
				for (int dz = -HALF - 1; dz <= HALF + 1; dz++) {
					at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
					if (!level.getBlockState(at).isAir()) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
