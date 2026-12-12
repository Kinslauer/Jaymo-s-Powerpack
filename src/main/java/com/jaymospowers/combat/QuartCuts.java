package com.jaymospowers.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Two Hellish Quart cuts picked into a sword's or a rapier's string (Andy's picks, 2026-12-12), our own clips
 * ({@code tools/combat_animations.py}):
 * <ul>
 * <li><b>The wrist cut</b> ({@link #WRIST}): a sabre's short flick of the point onto the foe's sword hand. Quick and
 * light ({@link #WRIST_SHARE}), so four of them make a string of quick cuts. One that lands on a fighter holding
 * something can knock it out of their hand for a moment ({@link #KNOCK_CHANCE}, {@link #KNOCK_TICKS}); only fighters
 * the world runs, never a player, the same as the hand hold.</li>
 * <li><b>The hanging blow</b> ({@link #HANGING}): a step aside to the left with the hand raised and the point hanging,
 * then the edge brought down, landing a little harder ({@link #HANGING_SHARE}).</li>
 * </ul>
 */
public final class QuartCuts {
	/** The clips' names, as picked ({@code player_animations}). */
	public static final String WRIST = "wrist_cut", HANGING = "hanging_cut";
	/** How hard each lands against a plain blow. */
	public static final float WRIST_SHARE = 0.7F, HANGING_SHARE = 1.15F;
	/** The hanging blow's step aside (blocks a tick, as a push). */
	static final double HANGING_STEP = 0.42;
	/** How soon a wrist cut must land to count as one (ticks). */
	static final int LAND_WITHIN = 15;
	/** Whether a wrist cut can knock a weapon loose here, and how likely it is to. */
	static final boolean KNOCKS = true;
	static final float KNOCK_CHANCE = 0.3F;
	/** How long a knocked weapon stays out of hand before it is taken up again (ticks). */
	static final int KNOCK_TICKS = 60;

	/** When each player's wrist cut under way must land by. */
	private static final Map<UUID, Long> WRIST_UNTIL = new HashMap<>();
	/** The weapons knocked loose, by whose they are, and when they are taken up again. */
	private static final Map<Mob, Loose> LOOSE = new WeakHashMap<>();

	private record Loose(ItemStack stack, long until) {
	}

	private QuartCuts() {
	}

	public static void init() {
		if (KNOCKS) {
			ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
				if (!blocked && taken > 0.0F && source.getDirectEntity() instanceof ServerPlayer player && entity instanceof Mob mob) {
					Long until = WRIST_UNTIL.remove(player.getUUID());
					if (until != null && player.level().getGameTime() <= until) {
						knock(mob);
					}
				}
			});
			// a fighter killed while its weapon is out of hand still drops it as it would have
			ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
				if (entity instanceof Mob mob) {
					takeUp(mob);
				}
				return true;
			});
			ServerTickEvents.END_SERVER_TICK.register(server -> {
				if (LOOSE.isEmpty()) {
					return;
				}
				for (Mob mob : new java.util.ArrayList<>(LOOSE.keySet())) {
					Loose loose = LOOSE.get(mob);
					if (loose != null && (mob.isRemoved() || mob.level().getGameTime() >= loose.until())) {
						takeUp(mob);
					}
				}
			});
		}
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WRIST_UNTIL.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Mob mob : new java.util.ArrayList<>(LOOSE.keySet())) {
				takeUp(mob);
			}
			WRIST_UNTIL.clear();
		});
	}

	/** {@code player} throws the clip {@code clip} as a string blow: a wrist cut is watched for its landing, a hanging blow steps aside. */
	public static void thrown(ServerPlayer player, String clip) {
		if (clip.endsWith(WRIST)) {
			WRIST_UNTIL.put(player.getUUID(), player.level().getGameTime() + LAND_WITHIN);
			return;
		}
		WRIST_UNTIL.remove(player.getUUID());
		if (clip.endsWith(HANGING)) {
			Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
			StepBlows.step(player, facing, 0.0, 1.0, HANGING_STEP);
		}
	}

	/** How hard the clip {@code clip} lands against a plain blow. */
	public static float share(String clip) {
		return clip.endsWith(WRIST) ? WRIST_SHARE : clip.endsWith(HANGING) ? HANGING_SHARE : 1.0F;
	}

	private static void knock(Mob mob) {
		ItemStack held = mob.getMainHandItem();
		if (held.isEmpty() || LOOSE.containsKey(mob) || mob.getRandom().nextFloat() >= KNOCK_CHANCE) {
			return;
		}
		LOOSE.put(mob, new Loose(held.copy(), mob.level().getGameTime() + KNOCK_TICKS));
		mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), mob.getSoundSource(), 0.9F, 0.7F);
	}

	/** Puts {@code mob}'s knocked weapon back in its hand (or at its feet if the hand has something new). */
	private static void takeUp(Mob mob) {
		Loose loose = LOOSE.remove(mob);
		if (loose == null) {
			return;
		}
		if (mob.getMainHandItem().isEmpty()) {
			mob.setItemInHand(InteractionHand.MAIN_HAND, loose.stack());
		} else if (mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
			mob.spawnAtLocation(level, loose.stack());
		}
	}

	/** Whether {@code who}'s weapon is knocked out of their hand just now. */
	public static boolean loose(LivingEntity who) {
		return who instanceof Mob mob && LOOSE.containsKey(mob);
	}
}
