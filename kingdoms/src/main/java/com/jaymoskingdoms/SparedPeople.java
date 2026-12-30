package com.jaymoskingdoms;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the Spared ({@code spared.SparedFolk}, which moves and fights for them, and {@code spared.SparedTalk}, which says what they
 * say) as MCA villagers. Everyone keeps the name and face they were first seen with, and wears that land's clothes (tools/gen_spared_clothes.py).
 */
public final class SparedPeople {
	/** On each of them. */
	public static final String TAG = "jaymoskingdoms_spared_folk";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "spared_folk";

	/** What somebody at home might be to whoever knows them. */
	public enum Trade {
		RULER, SMITH
	}

	private SparedPeople() {
	}

	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/**
	 * One of them at {@code at} facing {@code yaw}, a woman if {@code female}, in {@code clothes} of that land's (empty: their own), with the name and
	 * look they had before, or new ones for an empty {@code name}. Null without MCA.
	 */
	public static @Nullable PathfinderMob spawn(ServerLevel level, Vec3 at, float yaw, boolean female, String clothes, String name, CompoundTag look) {
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, TAG) : null;
		if (mob == null) {
			return null;
		}
		if (!name.isEmpty()) {
			McaBridge.rename(mob, name);
		}
		McaBridge.wear(mob, look);
		if (!clothes.isEmpty() && mob instanceof Villager v) {
			McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/spared/" + clothes + ".png");
		}
		return mob;
	}

	/** The other {@code player}, with their own look and name. Null without MCA. */
	public static @Nullable PathfinderMob other(ServerPlayer player, ServerLevel level, Vec3 at) {
		return McaCompat.LOADED ? McaBridge.twin(player, level, at, TAG) : null;
	}

	/** The face {@code villager} has been wearing comes off: bark under it, and no name anybody would know. */
	public static void slip(Villager villager) {
		if (McaCompat.LOADED) {
			McaCompat.pale(villager);
			McaCompat.look(villager, java.util.Map.of(), "jaymoskingdoms:skins/clothing/spared/face.png");
			McaBridge.rename(villager, Component.translatable("entity.jaymoskingdoms.spared_face").getString());
		}
	}

	/** Whether they're in the middle of a scene, and mustn't be moved about. */
	public static boolean held(Entity e) {
		return SceneMood.held(e);
	}

	/** How {@code e} looks, to be worn again. */
	public static CompoundTag look(Entity e) {
		return ZFighterFolk.look(e);
	}

	/** Somebody of {@code trade} near {@code player} at home, one they've been introduced to if there is one; or null. */
	public static @Nullable LivingEntity known(ServerPlayer player, Trade trade, double range) {
		if (!McaCompat.LOADED) {
			return null;
		}
		LivingEntity best = null;
		for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(range), v -> v.isAlive() && !v.isBaby() && McaCompat.isMca(v) && !ZFighterFolk.is(v))) {
			boolean right = trade == Trade.RULER ? Rulers.is(v) : !Rulers.is(v) && (v.getVillagerData().profession().is(VillagerProfession.ARMORER)
				|| v.getVillagerData().profession().is(VillagerProfession.TOOLSMITH) || v.getVillagerData().profession().is(VillagerProfession.WEAPONSMITH));
			if (right && (best == null || Introductions.knows(player, v) && !Introductions.knows(player, best))) {
				best = v;
			}
		}
		return best;
	}

	/** {@code speaker} says {@code words}, with these answers; the one picked goes to {@code pick} (-1: they walked off). */
	public static void ask(ServerPlayer player, LivingEntity speaker, Component words, List<Component> options, IntConsumer pick) {
		ZFighterFolk.ask(player, speaker, words, options, options.stream().map(o -> true).toList(), pick);
	}
}
