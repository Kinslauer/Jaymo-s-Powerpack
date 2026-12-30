package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The women at the blank shrines. Each band answers for exactly one falling world, even after a restart. */
public final class Unmarked {
	private static final String K = "talk.jaymospowers.unmarked.", TAG = "jaymospowers_unmarked";
	private static final String HELD = TAG + "_held", KNOWS = "jaymospowers_quiet_hand";
	// The first two falls witnessed on the ground. A negative stretch means the band has left.
	static final AttachmentType<List<Integer>> VISITS = AttachmentRegistry.create(JaymosPowers.id("unmarked_visits"), b -> b.persistent(Codec.INT.listOf()));
	/** How near their world is before they come ({@link Incursion.State#near}): a few minutes of play after it first shows, not over that first sight of it. */
	static final float COMES = 0.05F;
	enum Choice { QUESTION, ACCEPT, REFUSE }

	private static final Set<PathfinderMob> HERE = new HashSet<>();

	private Unmarked() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob && mob.entityTags().contains(TAG)) {
				HERE.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> HERE.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HERE.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof PathfinderMob mob) || !HERE.contains(mob) || !(source.getEntity() instanceof ServerPlayer)) {
				return true;
			}
			return !surrenders(mob, amount);
		});
	}

	static boolean surrenders(PathfinderMob mob, float amount) {
		if (mob.entityTags().contains(HELD)) {
			return true;
		}
		if (mob.getHealth() - amount > mob.getMaxHealth() / 4) {
			return false;
		}
		mob.addTag(HELD);
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		mob.setTarget(null);
		mob.getNavigation().stop();
		mob.setNoAi(true);
		say(mob, "yield");
		return true;
	}

	/** Whether {@code fall} is one they come to: neither the Wroth nor the last incursion, which nobody else can end for you ({@link LastIncursion}). */
	static boolean due(MinecraftServer server, Falls.Fall fall) {
		List<Integer> visits = server.overworld().getAttachedOrElse(VISITS, List.of());
		int id = fall.site().stretch();
		return visits.size() < 2 && !visits.contains(id) && !visits.contains(-id)
			&& fall.state().what() != Incursion.Kind.WROTH && !LastIncursion.active(server, fall.state().target()) && !Orchestrator.gone(server);
	}

	private static Falls.@Nullable Fall owner(MinecraftServer server, LivingEntity npc) {
		if (npc.isAlive() && npc.entityTags().contains(TAG) && !Orchestrator.gone(server)) {
			for (Falls.Fall fall : Falls.all(server)) {
				int id = fall.site().stretch();
				if (npc.entityTags().contains(TAG + "_" + id) && server.overworld().getAttachedOrElse(VISITS, List.of()).contains(id)) {
					return fall;
				}
			}
		}
		return null;
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 100 == 0 && Incursion.falling(server) && KingdomsCompat.loaded()) {
			for (Falls.Fall fall : Falls.all(server)) {
				if (fall.state().near() >= COMES && due(server, fall)) {
					visit(server, fall);
				}
			}
		}
		if (HERE.isEmpty() || now % 5 != 0) {
			return;
		}
		for (PathfinderMob mob : List.copyOf(HERE)) {
			if (owner(server, mob) == null) {
				if (Orchestrator.gone(server)) {
					say(mob, "silent");
				}
				Parley.off(mob);
				HERE.remove(mob);
			} else if (!mob.entityTags().contains(HELD) && mob.getLastHurtByMob() instanceof ServerPlayer foe
					&& foe.isAlive() && foe.level() == mob.level() && mob.distanceToSqr(foe) < 24 * 24) {
				Parley.fight(foe.level(), mob, foe, 4.0F);
			}
		}
	}

	private static void visit(MinecraftServer server, Falls.Fall fall) {
		ServerLevel level = Incursion.level(server, fall.state().target());
		if (level != null && visit(server, fall, level.players())) {
			return;
		}
		ServerLevel above = Landing.level(server, fall.state());
		if (above != null && !above.players().isEmpty()) {
			visit(server, fall, Landing.there(above, fall.state()));
		}
	}

	private static boolean visit(MinecraftServer server, Falls.Fall fall, List<ServerPlayer> players) {
		for (ServerPlayer player : players) {
			ServerLevel level = player.level();
			if (player.isSpectator() || !player.isAlive() || inScene(player)) {
				continue;
			}
			BlockPos spot = Charge.spot(level, player.position(), 4, 9);
			if (spot == null) {
				continue;
			}
			CompoundTag look = new CompoundTag();
			look.putString("clothes", "jaymoskingdoms:skins/clothing/unmarked.png");
			int id = fall.site().stretch();
			for (int i = 0; i < 2; i++) {
				PathfinderMob mob = Parley.person(level, Vec3.atBottomCenterOf(spot).add(0, 2, 0), true, Component.translatable(K + "name").getString(), look);
				if (mob == null) {
					return i > 0;
				}
				mark(mob, id);
				mob.setPersistenceRequired();
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				Parley.stout(mob, 60);
				mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id("iron_rapier"))));
				mob.setDropChance(EquipmentSlot.MAINHAND, 0);
				if (i == 0) {
					List<Integer> visits = new ArrayList<>(server.overworld().getAttachedOrElse(VISITS, List.of()));
					visits.add(id);
					server.overworld().setAttached(VISITS, List.copyOf(visits));
					say(mob, "hail");
					BlockPos beside = Charge.spot(level, Vec3.atBottomCenterOf(spot), 1, 3);
					if (beside != null) {
						spot = beside;
					}
				}
			}
			return true;
		}
		return false;
	}

	/** Whether {@code player} is in one of Kingdoms' cutscenes: they don't walk into it. */
	private static boolean inScene(ServerPlayer player) {
		return KingdomsCompat.call("StoryScenes", "playing", new Class<?>[] {Player.class}, false, player) instanceof Boolean playing && playing;
	}

	static void mark(PathfinderMob mob, int id) {
		mob.addTag(TAG);
		mob.addTag(TAG + "_" + id);
		HERE.add(mob);
	}

	private static void say(PathfinderMob mob, String key) {
		ZFighterKingdoms.say(mob, Component.translatable(K + key), 0xFFE2E0DA, 24.0);
	}

	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(TAG)) {
			return false;
		}
		if (owner(player.level().getServer(), npc) == null || player.isSpectator()) {
			return true;
		}
		if (npc.entityTags().contains(HELD)) {
			ZFighterNpcs.ask(player, npc, Component.translatable(K + "yield"), List.of(
				ZFighterNpcs.Option.of(K + "question", true, () -> decide(player, npc, Choice.QUESTION))));
		} else {
			ZFighterNpcs.ask(player, npc, Component.translatable(K + (Landing.on(npc.level()) ? "offer_here" : "offer")), List.of(
				ZFighterNpcs.Option.of(K + "accept", true, () -> decide(player, npc, Choice.ACCEPT)),
				ZFighterNpcs.Option.of(K + "refuse", true, () -> decide(player, npc, Choice.REFUSE))));
		}
		return true;
	}

	static void decide(ServerPlayer player, LivingEntity npc, Choice choice) {
		MinecraftServer server = player.level().getServer();
		Falls.Fall fall = owner(server, npc);
		if (fall == null || !player.isAlive() || player.isSpectator() || npc.level() != player.level() || npc.distanceToSqr(player) > 100 || npc.entityTags().contains(HELD) != (choice == Choice.QUESTION)) {
			return;
		}
		if (choice == Choice.QUESTION) {
			player.addTag(KNOWS);
			ZFighterNpcs.ask(player, npc, Component.translatable(K + "answer"), List.of());
		} else if (choice == Choice.ACCEPT) {
			Endings.broken(server, fall.state());
		} else {
			int id = fall.site().stretch();
			List<Integer> visits = server.overworld().getAttachedOrElse(VISITS, List.of());
			server.overworld().setAttached(VISITS, visits.stream().map(n -> n == id ? -id : n).toList());
		}
	}
}
