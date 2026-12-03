package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hand in hand (Andy's pick A11, after Fable II). "Take their hand" on the hail wheel: they walk at your side, hand in your
 * hand, at a walking pace. Sprinting, swimming, striking anything, or getting too far apart lets go, and so does asking
 * again. Up to two at once, one each side. Andy: "You can walk with your family, wife dog and kid, and they can use
 * umbrellas while you hold hands": your family always take it (and your dogs come to heel while you walk with them), and
 * one carrying an umbrella goes on the side that leaves its umbrella hand free (an open one still held up over them).
 * Anyone else takes it once they like you a little ({@link #WILLING} hearts); one who won't pulls away, and taking it
 * again straight after drags them along, a crime where the law sees it ({@link Theft.Crime#DRAGGING}).
 */
public final class HandInHand {
	/** Hearts at which someone not your family takes your hand. */
	static final int WILLING = 15;
	/** How far apart before the hands part (blocks); how far to one side they walk (blocks). */
	static final double APART = 3.5, BESIDE = 0.85;
	/** Taking the hand of one who pulled away within this many ticks drags them. */
	static final long INSIST = 200L;
	/** The pace: a walk (MoveControl speed modifier), and how much quicker per block they've fallen behind. */
	static final double PACE = 0.6, CATCH_UP = 0.35, MOST_PACE = 1.05;
	/** One dragged along complains this often (ticks); a drag costs this many hearts and puts this much tension on. */
	static final int COMPLAIN = 100, DRAG_HEARTS = 5;
	static final float DRAG_TENSION = 2.0F;
	/** How far dogs come to heel from (blocks). */
	static final double HEEL_FROM = 24.0;
	static final int LINES = 3;

	/**
	 * Which arms hold a hand, for drawing ({@code client.HandHoldPose}): on a player, bit {@link #RIGHT} for the right arm and
	 * {@link #LEFT} for the left; on the one whose hand is held, the one arm that holds it. Synced, never kept.
	 */
	public static final AttachmentType<Integer> HAND = AttachmentRegistry.create(JaymosKingdoms.id("hand_in_hand"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int RIGHT = 1, LEFT = 2;

	/** One whose hand is held: by whom, on which side of them (true: their left), dragged or willing. */
	private static final class Hold {
		final UUID player;
		final boolean left;
		final boolean dragged;
		long complainAt;

		Hold(UUID player, boolean left, boolean dragged, long now) {
			this.player = player;
			this.left = left;
			this.dragged = dragged;
			this.complainAt = now + COMPLAIN;
		}
	}

	/** Held → their hold. Not kept (a restart lets go). */
	private static final Map<UUID, Hold> HELD = new HashMap<>();
	/** "player|held" → the time one pulled away, for {@link #INSIST}. */
	private static final Map<String, Long> PULLED = new HashMap<>();
	/** Player → where they stood last tick (for how far they've walked hand in hand). */
	private static final Map<UUID, Vec3> WAS = new HashMap<>();

	private HandInHand() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HandInHand::tick);
		// striking anything lets go
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer sp) {
				letGoAll(sp);
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			PULLED.clear();
			WAS.clear();
		});
	}

	/** {@code who} has their hand held by someone. */
	static boolean held(LivingEntity who) {
		return HELD.containsKey(who.getUUID());
	}

	/** {@code who}'s hand is held by {@code player}. */
	static boolean heldBy(LivingEntity who, ServerPlayer player) {
		Hold h = HELD.get(who.getUUID());
		return h != null && h.player.equals(player.getUUID());
	}

	/** Take their hand is offered: to a villager, grown or a child, held by you already (to let go), or with a hand free. */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || !McaCompat.isMca(v)) {
			return false;
		}
		Hold h = HELD.get(v.getUUID());
		if (h != null) {
			return h.player.equals(player.getUUID());
		}
		return side(player, v) != null;
	}

	/** The side of {@code player} {@code v} can walk on (true: the left), or null with no hand free. */
	private static @Nullable Boolean side(ServerPlayer player, Villager v) {
		int hands = player.getAttachedOrElse(HAND, 0);
		boolean right = (hands & RIGHT) == 0 && !umbrella(player, HumanoidArm.RIGHT);
		boolean left = (hands & LEFT) == 0 && !umbrella(player, HumanoidArm.LEFT);
		if (!right && !left) {
			return null;
		}
		// one carrying an umbrella in their off hand walks where their main hand meets yours
		boolean theirs = v.getOffhandItem().is(Parasols.UMBRELLAS);
		boolean wantLeft = theirs ? v.getMainArm() == HumanoidArm.RIGHT : !right;
		if (wantLeft ? left : right) {
			return wantLeft;
		}
		return left;
	}

	/** {@code player} holds an umbrella in the hand on {@code arm}'s side. */
	private static boolean umbrella(ServerPlayer player, HumanoidArm arm) {
		return (arm == player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem()).is(Parasols.UMBRELLAS);
	}

	/** The hail wheel's Take their hand ({@link Hails.Act#TAKE_HAND}): take it, or let go if you hold it already. */
	static void take(ServerLevel level, ServerPlayer player, Villager v) {
		Hold h = HELD.get(v.getUUID());
		if (h != null) {
			if (h.player.equals(player.getUUID())) {
				letGo(level, v, "let_go");
			}
			return;
		}
		Boolean left = side(player, v);
		if (left == null || player.isSprinting() || player.isSwimming() || v.isSleeping() || Downed.isDowned(v) || Captives.bound(v)) {
			return;
		}
		long now = level.getGameTime();
		boolean family = McaCompat.family(v, player);
		boolean willing = family || McaCompat.heartsOf(v, player) >= WILLING && !Hails.foe(v, player)
			&& !(Recollections.rememberer(v) && Recollections.refuses(v, player));
		String key = player.getUUID() + "|" + v.getUUID();
		if (!willing) {
			Long pulled = PULLED.get(key);
			if (pulled == null || now - pulled > INSIST) {
				// they pull their hand away
				PULLED.put(key, now);
				say(level, player, v, "refuse");
				Hails.nudge(v, player, 0.5F);
				return;
			}
			// taken anyway: dragged along, where the law may see it
			PULLED.remove(key);
			hold(level, player, v, left, true, now);
			say(level, player, v, "dragged");
			McaCompat.hearts(v, player, -DRAG_HEARTS);
			Hails.nudge(v, player, DRAG_TENSION);
			if (Recollections.rememberer(v)) {
				Recollections.remember(v, player, Recollections.Kind.RUDE, Component.empty());
			}
			Faction f = Theft.lawAt(level, v.blockPosition());
			if (f != null) {
				Theft.commit(player, level, f, Theft.Crime.DRAGGING, v.blockPosition(), null, true);
			}
			return;
		}
		hold(level, player, v, left, false, now);
		say(level, player, v, family ? "family" : "take");
	}

	private static void hold(ServerLevel level, ServerPlayer player, Villager v, boolean left, boolean dragged, long now) {
		HELD.put(v.getUUID(), new Hold(player.getUUID(), left, dragged, now));
		player.setAttached(HAND, player.getAttachedOrElse(HAND, 0) | (left ? LEFT : RIGHT));
		// on your left they hold your hand with their right, and the other way about
		v.setAttached(HAND, left ? RIGHT : LEFT);
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.4F, 1.4F);
	}

	/** Every hand {@code player} holds lets go. */
	static void letGoAll(ServerPlayer player) {
		if (!player.hasAttached(HAND)) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Hold>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Hold> e = it.next();
			if (e.getValue().player.equals(player.getUUID())) {
				it.remove();
				if (player.level().getEntity(e.getKey()) instanceof LivingEntity who) {
					who.removeAttached(HAND);
				}
			}
		}
		player.removeAttached(HAND);
		WAS.remove(player.getUUID());
	}

	/** {@code v} lets go of whoever holds their hand, and says {@code why} (or nothing, for null). */
	private static void letGo(ServerLevel level, Villager v, @Nullable String why) {
		Hold h = HELD.remove(v.getUUID());
		v.removeAttached(HAND);
		if (h == null) {
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(h.player);
		if (player != null) {
			int hands = player.getAttachedOrElse(HAND, 0) & ~(h.left ? LEFT : RIGHT);
			if (hands == 0) {
				player.removeAttached(HAND);
				WAS.remove(player.getUUID());
			} else {
				player.setAttached(HAND, hands);
			}
			if (why != null) {
				say(level, player, v, h.dragged ? "free" : why);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (HELD.isEmpty()) {
			return;
		}
		Map<UUID, Boolean> family = new HashMap<>();
		for (Iterator<Map.Entry<UUID, Hold>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Hold> e = it.next();
			Hold h = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(h.player);
			if (player == null) {
				it.remove();
				continue;
			}
			ServerLevel level = player.level();
			if (!(level.getEntity(e.getKey()) instanceof Villager v)) {
				// (gone from the world, or to another)
				it.remove();
				release(player, h);
				continue;
			}
			String why = parted(player, v);
			if (why != null) {
				it.remove();
				v.removeAttached(HAND);
				release(player, h);
				if (!why.isEmpty()) {
					say(level, player, v, h.dragged ? "free" : why);
				}
				continue;
			}
			walk(player, v, h);
			if (!h.dragged && McaCompat.family(v, player)) {
				family.put(player.getUUID(), Boolean.TRUE);
			}
			long now = level.getGameTime();
			if (h.dragged && now >= h.complainAt) {
				h.complainAt = now + COMPLAIN + level.getRandom().nextInt(COMPLAIN);
				say(level, player, v, "dragged");
			}
		}
		// how far each has walked, hand in hand; dogs to heel on a family walk
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.hasAttached(HAND)) {
				continue;
			}
			Vec3 at = player.position();
			Vec3 was = WAS.put(player.getUUID(), at);
			if (was != null) {
				double d = Math.sqrt(Mth.square(at.x - was.x) + Mth.square(at.z - was.z));
				if (d > 0.0 && d < 2.0) {
					for (Map.Entry<UUID, Hold> e : HELD.entrySet()) {
						if (e.getValue().player.equals(player.getUUID()) && !e.getValue().dragged
							&& player.level().getEntity(e.getKey()) instanceof Villager v) {
							FriendAsks.walked(v, player, d);
						}
					}
				}
			}
			if (family.containsKey(player.getUUID()) && player.level().getGameTime() % 10L == 0L) {
				heel(player);
			}
		}
	}

	/** Why {@code v}'s hand slips from {@code player}'s: a line's key, "" to part without a word, or null if they walk on. */
	private static @Nullable String parted(ServerPlayer player, Villager v) {
		if (!player.isAlive() || !v.isAlive() || Downed.isDowned(v) || Downed.isDowned(player)) {
			return "";
		}
		if (v.level() != player.level() || v.distanceTo(player) > APART || player.isPassenger() || v.isPassenger() || player.isSleeping()
			|| v.isSleeping() || player.isFallFlying() || Captives.bound(v)) {
			return "";
		}
		if (player.isSprinting()) {
			return "sprint";
		}
		if (player.isSwimming() || player.isInWater() || v.isInWater()) {
			return "swim";
		}
		return null;
	}

	private static void release(ServerPlayer player, Hold h) {
		int hands = player.getAttachedOrElse(HAND, 0) & ~(h.left ? LEFT : RIGHT);
		if (hands == 0) {
			player.removeAttached(HAND);
			WAS.remove(player.getUUID());
		} else {
			player.setAttached(HAND, hands);
		}
	}

	/** {@code v} walks at {@code player}'s side, facing the way they face, quicker the further behind they've fallen. */
	private static void walk(ServerPlayer player, Villager v, Hold h) {
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		// (the player's right: facing south, west)
		double side = h.left ? BESIDE : -BESIDE;
		Vec3 spot = player.position().add(Mth.cos(yaw) * side, 0.0, Mth.sin(yaw) * side);
		double off = Math.sqrt(Mth.square(spot.x - v.getX()) + Mth.square(spot.z - v.getZ()));
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
		if (off > 1.6) {
			// round something in the way: find the way to their side
			v.getNavigation().moveTo(spot.x, spot.y, spot.z, Math.min(MOST_PACE, PACE + CATCH_UP * off));
		} else {
			v.getNavigation().stop();
			if (off > 0.15) {
				v.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, Math.min(MOST_PACE, PACE + CATCH_UP * off));
			}
		}
		if (v.horizontalCollision && v.onGround() && player.getY() > v.getY() + 0.5) {
			v.getJumpControl().jump();
		}
		v.setYRot(player.yBodyRot);
		v.yBodyRot = player.yBodyRot;
		v.setYHeadRot(player.getYHeadRot());
	}

	/** {@code player}'s own dogs, standing, come along at their heel. */
	private static void heel(ServerPlayer player) {
		List<Wolf> dogs = player.level().getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(HEEL_FROM),
			w -> w.isAlive() && w.isTame() && w.isOwnedBy(player) && !w.isOrderedToSit() && !w.isPassenger() && w.getTarget() == null);
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		for (TamableAnimal dog : dogs) {
			// a step behind
			Vec3 spot = player.position().add(Mth.sin(yaw) * 1.4, 0.0, -Mth.cos(yaw) * 1.4);
			if (dog.distanceToSqr(spot) > 1.0) {
				dog.getNavigation().moveTo(spot.x, spot.y, spot.z, dog.distanceToSqr(spot) > 36.0 ? 1.3 : 1.0);
			}
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String key) {
		Speech.sayTo(level, v, player, Component.translatable("hand.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES)), Speech.WHITE);
	}
}
