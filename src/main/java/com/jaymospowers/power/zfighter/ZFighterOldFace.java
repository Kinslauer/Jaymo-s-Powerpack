package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Meditate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * "Fresh off the bench" (Andy's Z Fighter beat sheet, D6): the start opens on the ceiling of the Tinkerer's shop, his face
 * leaning in over you, "Ah. It works." ({@link #opening}). You don't remember before. His note ends on a lead (Andy's
 * answer: a short tale): a name, and a farm by the town nearest where you woke (or, with no town known yet, the first one
 * you come to). Come near that farm and the one he named is there; come up to them and they know your old face: your old
 * name, what you did there, how you went. Then they ask if you'll be that name again (a hail bubble, answered by right
 * click or the wheel): take it back (your character name from now on, through Jaymo's Kingdoms and MCA), or keep the one
 * you have. Hail them after and they answer as an old friend would.
 */
public final class ZFighterOldFace {
	/** On the one who knew you. */
	static final String TAG = "jaymospowers_old_face";
	/** How near a town you come before their field is found, the field before they're there, and them before they know you. */
	static final double TOWN_NEAR = 96.0, FIELD_NEAR = 48.0, KNOWS_YOU = 6.0;
	/** The first town you come this near to is the one, when none was known at the start. */
	static final double ROAD_TOWN = 160.0;
	/** How often the town's field is looked for (ticks). */
	static final int FIELD_EVERY = 200;
	/** The gap between their lines (ticks), and how far they carry. */
	static final int LINE_GAP = 60;
	static final double HEARD = 20.0;
	/** The lines there are of each kind: what you did there, how you went. */
	static final int LIVES = 5, LEFT = 4;
	/** The opening: the ceiling (ticks), his face over you (ticks), and when he speaks. */
	static final int CEILING = 40, LEANS = 110, SPEAKS = 30;
	/** Names for when MCA's lists aren't there. */
	private static final String[] NAMES = {"Ash", "Bren", "Cael", "Dara", "Emry", "Fen", "Hollis", "Jory", "Kit", "Lark", "Marlo", "Nell", "Oren",
		"Pell", "Quin", "Rook", "Sable", "Tam", "Wren", "Yael"};

	/** Memory notes: the old name, who knew you (name, woman), the town (name, seat), the field, them, how it stands, the lines. */
	static final String OLD = "oldFaceName", FRIEND = "oldFaceFriend", FEMALE = "oldFaceFemale", TOWN = "oldFaceTown", SEAT = "oldFaceSeat",
		FIELD = "oldFaceField", WHO = "oldFaceWho", STATE = "oldFace", LIFE = "oldFaceLife";

	/** Players in the middle of being known. */
	private static final Set<UUID> TELLING = new HashSet<>();

	private ZFighterOldFace() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterOldFace::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TELLING.clear());
	}

	// ---------------------------------------------------------------- the start

	/**
	 * (From {@link ZFighterAndroidStart}) The lead at the end of his note: an old name and a friend's chosen now, the town
	 * nearest {@code player} if one is known. The note's last page.
	 */
	static Component lead(ServerPlayer player) {
		RandomSource random = player.getRandom();
		String current = player.getDisplayName().getString();
		String old = oldName(player);
		if (old == null || old.equalsIgnoreCase(current)) {
			old = oldName(player);
		}
		while (old == null || old.equalsIgnoreCase(current)) {
			old = NAMES[random.nextInt(NAMES.length)];
		}
		boolean female = random.nextBoolean();
		String friend = KingdomsCompat.call("OldFace", "someName", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, female) instanceof String s
			? s : NAMES[random.nextInt(NAMES.length)];
		if (friend.equalsIgnoreCase(old)) {
			friend = NAMES[(java.util.Arrays.asList(NAMES).indexOf(friend) + 1 + random.nextInt(NAMES.length - 1)) % NAMES.length];
		}
		ZFighterMemory.note(player, OLD, old);
		ZFighterMemory.note(player, FRIEND, friend);
		ZFighterMemory.note(player, FEMALE, female ? "1" : "");
		ZFighterMemory.note(player, LIFE, random.nextInt(LIVES) + "," + random.nextInt(LEFT));
		ZFighterMemory.note(player, STATE, "lead");
		ZFighterKingdoms.Settlement town = nearest(player.level().getServer(), player.blockPosition(), Double.MAX_VALUE);
		if (town == null) {
			return Component.translatable("book.jaymospowers.android_note.page4_road", friend);
		}
		ZFighterMemory.note(player, TOWN, town.name());
		ZFighterMemory.note(player, SEAT, Long.toString(town.seat().asLong()));
		return Component.translatable("book.jaymospowers.android_note.page4", friend, town.name());
	}

	/**
	 * (From {@link ZFighterAndroidStart}) The opening: you look up at the ceiling of his shop a moment, then his face comes in
	 * over you, and he says it works.
	 */
	static void opening(ServerPlayer player) {
		ServerLevel level = player.level();
		ZFighterSagaBeats.later(20, () -> {
			if (player.isRemoved()) {
				return;
			}
			Meditate.sitHere(player);
			ZFighterScenes.look(player, player.getEyePosition().add(player.getLookAngle().multiply(0.2, 0.0, 0.2)).add(0.0, 4.0, 0.0), CEILING);
		});
		ZFighterSagaBeats.later(20 + CEILING, () -> {
			if (player.isRemoved()) {
				return;
			}
			LivingEntity t = null;
			double best = 14.0 * 14.0;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(14.0), e -> e.entityTags().contains(ZFighterAndroid.TAG))) {
				double d = e.distanceToSqr(player);
				if (d < best) {
					best = d;
					t = e;
				}
			}
			if (t == null) {
				return;
			}
			LivingEntity tinkerer = t;
			Vec3 post = tinkerer.position();
			float postYaw = tinkerer.getYRot();
			tinkerer.addTag(ZFighterPotentialRite.LED_TAG);
			Vec3 side = post.subtract(player.position()).multiply(1.0, 0.0, 1.0);
			side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
			Vec3 over = player.position().add(side.scale(0.9));
			lean(tinkerer, over, player.position());
			ZFighterScenes.low(player, player.getEyePosition().add(0.0, -0.1, 0.0), tinkerer, LEANS);
			for (int i = 1; i < LEANS; i += 5) {
				ZFighterSagaBeats.later(i, () -> lean(tinkerer, over, player.position()));
			}
			ZFighterSagaBeats.later(SPEAKS, () -> {
				if (tinkerer.isAlive() && !player.isRemoved()) {
					level.playSound(null, tinkerer.getX(), tinkerer.getEyeY(), tinkerer.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.1F);
					ZFighterTales.tell(player, tinkerer, Component.translatable("rebuild.jaymospowers.fresh.works"));
				}
			});
			ZFighterSagaBeats.later(LEANS + 10, () -> {
				tinkerer.removeTag(ZFighterPotentialRite.LED_TAG);
				if (tinkerer.isAlive()) {
					tinkerer.setPos(post.x, post.y, post.z);
					tinkerer.setYRot(postYaw);
					tinkerer.setYBodyRot(postYaw);
					tinkerer.setYHeadRot(postYaw);
					tinkerer.setXRot(0.0F);
				}
			});
		});
	}

	/** He leans over you, at {@code over}, looking down at {@code at}. */
	private static void lean(LivingEntity t, Vec3 over, Vec3 at) {
		if (!t.isAlive()) {
			return;
		}
		t.setPos(over.x, at.y, over.z);
		face(t, at, 50.0F);
	}

	// ---------------------------------------------------------------- the farm

	/** Once a second: the town and its field found as you come near, the one who knew you put there, and known. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() != level || !"lead".equals(ZFighterMemory.note(player, STATE)) || TELLING.contains(player.getUUID())) {
				continue;
			}
			BlockPos seat = pos(ZFighterMemory.note(player, SEAT));
			if (seat == null) {
				// (no town known at the start: the first one on the road)
				ZFighterKingdoms.Settlement town = nearest(server, player.blockPosition(), ROAD_TOWN);
				if (town != null) {
					ZFighterMemory.note(player, TOWN, town.name());
					ZFighterMemory.note(player, SEAT, Long.toString(town.seat().asLong()));
				}
				continue;
			}
			BlockPos field = pos(ZFighterMemory.note(player, FIELD));
			if (field == null) {
				// (looked for every few seconds once you're near the town; a town with no farm to find: its middle, then)
				if (server.getTickCount() % FIELD_EVERY == 0 && player.blockPosition().distSqr(seat) < TOWN_NEAR * TOWN_NEAR) {
					BlockPos found = ZFighterFullMoon.fieldNear(level, seat);
					if (found == null && player.blockPosition().distSqr(seat) < FIELD_NEAR * FIELD_NEAR) {
						found = seat;
					}
					if (found != null) {
						ZFighterMemory.note(player, FIELD, Long.toString(found.asLong()));
					}
				}
				continue;
			}
			Entity who = friend(level, player);
			if (who == null) {
				if (player.blockPosition().distSqr(field) < FIELD_NEAR * FIELD_NEAR && Loaded.made(level, field)) {
					put(level, player, field);
				}
				continue;
			}
			if (who instanceof LivingEntity friend && friend.isAlive() && friend.distanceTo(player) < KNOWS_YOU && friend.hasLineOfSight(player)) {
				known(player, friend);
			}
		}
	}

	/** The one who knew you, if they're in the world now. */
	private static @Nullable Entity friend(ServerLevel level, ServerPlayer player) {
		String id = ZFighterMemory.note(player, WHO);
		if (id.isEmpty()) {
			return null;
		}
		try {
			return level.getEntity(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** They're put at the field: a villager of the farm, with the name in the note. */
	private static void put(ServerLevel level, ServerPlayer player, BlockPos field) {
		RandomSource random = level.getRandom();
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, field.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
		if (!level.getFluidState(at).isEmpty()) {
			at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, field);
		}
		String name = ZFighterMemory.note(player, FRIEND);
		boolean female = !ZFighterMemory.note(player, FEMALE).isEmpty();
		float yaw = random.nextFloat() * 360.0F;
		Entity made = KingdomsCompat.call("OldFace", "friend", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, String.class, boolean.class,
			BlockPos.class, String.class}, null, level, Vec3.atBottomCenterOf(at), yaw, name, female, field, TAG) instanceof Entity e ? e : null;
		if (made == null) {
			Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (villager == null) {
				return;
			}
			villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			villager.setCustomName(Component.literal(name));
			villager.setPersistenceRequired();
			villager.addTag(TAG);
			if (!level.addFreshEntity(villager)) {
				return;
			}
			made = villager;
		}
		// (a word to them on the wheel comes here first: ZFighterWords)
		made.addTag(ZFighterWords.TAG);
		ZFighterMemory.note(player, WHO, made.getUUID().toString());
	}

	/** They look up, and know you: your old name, what you did, how you went; and the ask. */
	private static void known(ServerPlayer player, LivingEntity friend) {
		TELLING.add(player.getUUID());
		ZFighterMemory.note(player, STATE, "met");
		String old = ZFighterMemory.note(player, OLD);
		String[] life = ZFighterMemory.note(player, LIFE).split(",");
		int did = life.length > 0 ? parse(life[0]) % LIVES : 0, went = life.length > 1 ? parse(life[1]) % LEFT : 0;
		face(friend, player.position(), 0.0F);
		if (friend instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
		}
		ZFighterScenes.glance(player, friend);
		List<Component> lines = List.of(Component.translatable("oldface.jaymospowers.see", old),
			Component.translatable("oldface.jaymospowers.life." + did, old),
			Component.translatable("oldface.jaymospowers.left." + went),
			Component.translatable("oldface.jaymospowers.face"));
		for (int i = 0; i < lines.size(); i++) {
			Component line = lines.get(i);
			ZFighterSagaBeats.later(i * LINE_GAP + 1, () -> {
				if (friend.isAlive() && !player.isRemoved()) {
					face(friend, player.position(), 0.0F);
					ZFighterTales.tell(player, friend, line);
				}
			});
		}
		ZFighterSagaBeats.later(lines.size() * LINE_GAP, () -> {
			TELLING.remove(player.getUUID());
			if (friend.isAlive() && !player.isRemoved()) {
				ask(player, friend);
			}
		});
	}

	/** Will you be that name again? */
	private static void ask(ServerPlayer player, LivingEntity friend) {
		String old = ZFighterMemory.note(player, OLD);
		if (!ZFighterNpcs.canAsk()) {
			// (no way to answer: you keep the name you have, and they take it)
			answered(player, friend, false);
			return;
		}
		ZFighterNpcs.ask(player, friend, Component.translatable("oldface.jaymospowers.ask", old), List.of(
			ZFighterNpcs.Option.of("oldface.jaymospowers.take", true, () -> answered(player, friend, true), old),
			ZFighterNpcs.Option.of("oldface.jaymospowers.keep", true, () -> answered(player, friend, false))));
	}

	private static void answered(ServerPlayer player, LivingEntity friend, boolean take) {
		if (!"met".equals(ZFighterMemory.note(player, STATE))) {
			return;
		}
		String old = ZFighterMemory.note(player, OLD);
		if (take) {
			KingdomsCompat.call("OldFace", "takeName", new Class<?>[] {ServerPlayer.class, String.class}, false, player, old);
			ZFighterMemory.note(player, STATE, "took");
			ZFighterTales.tell(player, friend, Component.translatable("oldface.jaymospowers.took", old));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.8F);
		} else {
			ZFighterMemory.note(player, STATE, "kept");
			ZFighterTales.tell(player, friend, Component.translatable("oldface.jaymospowers.kept", player.getDisplayName()));
		}
	}

	/**
	 * (From {@link ZFighterWords#hailed}) A word to the one who knew you: asked and not answered yet, they ask again; after,
	 * they answer as an old friend. True if it was them.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity foe, String act) {
		if (!foe.entityTags().contains(TAG) || !foe.getUUID().toString().equals(ZFighterMemory.note(player, WHO))) {
			return false;
		}
		String state = ZFighterMemory.note(player, STATE);
		if (TELLING.contains(player.getUUID()) || "lead".equals(state)) {
			return true;
		}
		if ("met".equals(state)) {
			ask(player, foe);
			return true;
		}
		boolean mean = switch (act) {
			case "antagonize", "mock", "rude_gesture", "laugh" -> true;
			default -> false;
		};
		ZFighterTales.tell(player, foe, Component.translatable("oldface.jaymospowers.after." + (mean ? "hurt" : state) + "." + player.getRandom().nextInt(2),
			"took".equals(state) ? ZFighterMemory.note(player, OLD) : player.getDisplayName().getString()));
		return true;
	}

	// ---------------------------------------------------------------- bits

	/** A name MCA would give {@code player} (Jaymo's Kingdoms), or null. */
	private static @Nullable String oldName(ServerPlayer player) {
		return KingdomsCompat.call("OldFace", "oldName", new Class<?>[] {ServerPlayer.class}, null, player) instanceof String s ? s : null;
	}

	private static ZFighterKingdoms.@Nullable Settlement nearest(MinecraftServer server, BlockPos from, double within) {
		ZFighterKingdoms.Settlement best = null;
		double bestD = within * within;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(server)) {
			double d = s.seat().distSqr(from);
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	private static void face(LivingEntity t, Vec3 at, float pitch) {
		Vec3 to = at.subtract(t.position());
		if (to.horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		t.setYRot(yaw);
		t.setYBodyRot(yaw);
		t.setYHeadRot(yaw);
		t.setXRot(pitch);
	}

	private static @Nullable BlockPos pos(String note) {
		try {
			return note.isEmpty() ? null : BlockPos.of(Long.parseLong(note));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static int parse(String s) {
		try {
			return Math.max(0, Integer.parseInt(s.strip()));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
