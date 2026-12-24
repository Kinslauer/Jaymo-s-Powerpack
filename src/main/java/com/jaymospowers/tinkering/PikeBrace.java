package com.jaymospowers.tinkering;

import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.tools.item.ModifiableItem;

/**
 * Setting a pike against a charge (Mythos and Mercenaries' pike, Bronze and Sellswords p3, Andy 2026-12-09). Sneak with
 * the pike in hand and it sets after {@link #SET_TICKS}; right click stays the weapon's guard. The first foe that then comes on at
 * it from in front, within {@link #REACH}, is impaled: stopped dead, struck for the pike's damage times how fast it came
 * (a walking pace counts once, up to {@link #MAX_TIMES}), and held there {@link #HOLD_TICKS}. The pike must then be set
 * again. A ridden mount is what runs onto it, so the mount takes it. Conquest guards with a pike do the same through
 * {@link #impale} (Kingdoms' CreedTactics).
 */
public final class PikeBrace {
	/** Ticks sneaking with the pike in hand before it's set (about half a second). */
	public static final int SET_TICKS = 10;
	/** How far in front it reaches (blocks from the feet, flat) and how wide (degrees each side of where you look). */
	public static final double REACH = 3.5, ARC = 35.0;
	/** A foe slower than this toward you (blocks a tick) isn't charging. */
	public static final double CLOSING = 0.05;
	/** A walking pace (blocks a tick): a foe at this speed or slower takes the pike's damage once. */
	public static final double WALK = 0.215;
	/** The most times the pike's damage a charge can take, and the ticks the impaled one is held. */
	public static final float MAX_TIMES = 3.0F;
	public static final int HOLD_TICKS = 30;

	/** The pike: a Tinkers' tool, so its parts and stats are its data (tinkering/tool_definitions/tinker_pike.json). */
	public static ModifiableItem PIKE;

	private static final class State {
		int still;
		boolean set;
	}

	private record Hold(Vec3 at, long until) {
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final Map<LivingEntity, Hold> HELD = new HashMap<>();

	private PikeBrace() {
	}

	public static void init() {
		PIKE = Tinkering.tool("tinker_pike", ModifiableItem::new);
		ServerTickEvents.END_SERVER_TICK.register(PikeBrace::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
	}

	/** A Tinker Station pike. */
	public static boolean isPike(ItemStack stack) {
		return stack.is(PIKE);
	}

	/** Whether {@code player}'s pike is set now. */
	public static boolean set(Player player) {
		State state = STATES.get(player.getUUID());
		return state != null && state.set;
	}

	/** A guard's pike: a blade of {@code blade} on tough handles of {@code handle} (material ids), or empty if either is unknown. */
	public static ItemStack guardPike(String blade, String handle) {
		TinkerMaterial head = TinkerMaterial.byId(blade), shaft = TinkerMaterial.byId(handle);
		if (head == null || shaft == null) {
			return ItemStack.EMPTY;
		}
		return ToolStats.build(ToolType.PIKE, List.of(head, shaft, shaft));
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			brace(player);
		}
		hold(server);
	}

	private static void brace(ServerPlayer player) {
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		// (Andy's pick: sneak with the pike in hand, leaving right click to the guard)
		boolean low = !player.isSpectator() && isPike(player.getMainHandItem()) && player.isShiftKeyDown() && player.onGround()
			&& !player.isSprinting() && !player.isPassenger();
		state.still = low ? state.still + 1 : 0;
		boolean set = state.still >= SET_TICKS;
		if (set && !state.set) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pike.set").withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 0.7F);
		}
		state.set = set;
		if (!set) {
			return;
		}
		LivingEntity foe = charging(player);
		if (foe != null && impale(player, foe)) {
			// the pike has to be set again
			state.still = 0;
			state.set = false;
		}
	}

	/** The nearest foe coming on at {@code holder} from in front, within reach (a rider's mount, not the rider). */
	private static @Nullable LivingEntity charging(LivingEntity holder) {
		Vec3 look = Vec3.directionFromRotation(0.0F, holder.getYRot());
		Vec3 at = holder.position();
		double cos = Math.cos(Math.toRadians(ARC));
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity e : holder.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(REACH, 2.0, REACH),
			e -> e != holder && e.isAlive() && !e.isSpectator() && !e.isPassenger() && !HELD.containsKey(e) && !holder.isAlliedTo(e)
				&& !holder.hasPassenger(e) && holder.getVehicle() != e)) {
			Vec3 to = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
			double distSq = to.lengthSqr();
			if (distSq > REACH * REACH || distSq < 1.0E-4 || to.normalize().dot(look) < cos || closing(e, holder) < CLOSING) {
				continue;
			}
			// a mount carrying one of ours isn't a foe
			if (e.getFirstPassenger() instanceof LivingEntity rider && (rider == holder || holder.isAlliedTo(rider))) {
				continue;
			}
			if (distSq < bestSq) {
				bestSq = distSq;
				best = e;
			}
		}
		return best;
	}

	/** How fast (blocks a tick) {@code e} came toward {@code holder} this last tick: from where it was, which also holds for a mount a player steers. */
	private static double closing(Entity e, Entity holder) {
		Vec3 step = new Vec3(e.getX() - e.xo, 0.0, e.getZ() - e.zo);
		Vec3 toHolder = holder.position().subtract(e.position()).multiply(1.0, 0.0, 1.0);
		return toHolder.lengthSqr() < 1.0E-6 ? 0.0 : step.dot(toHolder.normalize());
	}

	/**
	 * {@code holder}'s pike takes {@code foe} as it comes on: the pike's damage times its speed against a walking pace (once
	 * to {@link #MAX_TIMES}), and it's held {@link #HOLD_TICKS}. False when {@code foe} was already held, or the hit didn't land.
	 * Public for Kingdoms' Conquest guards.
	 */
	public static boolean impale(LivingEntity holder, LivingEntity foe) {
		if (!(holder.level() instanceof ServerLevel level) || HELD.containsKey(foe) || !foe.isAlive()) {
			return false;
		}
		double speed = Math.max(closing(foe, holder), new Vec3(foe.getDeltaMovement().x, 0.0, foe.getDeltaMovement().z).length());
		float times = (float) Math.max(1.0, Math.min(MAX_TIMES, speed / WALK));
		float damage = (float) holder.getAttributeValue(Attributes.ATTACK_DAMAGE) * times;
		boolean hit = foe.hurtServer(level, holder instanceof Player player ? level.damageSources().playerAttack(player)
			: level.damageSources().mobAttack(holder), damage);
		if (!hit) {
			return false;
		}
		holder.getMainHandItem().hurtAndBreak(1, holder, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
		HELD.put(foe, new Hold(foe.position(), level.getGameTime() + HOLD_TICKS));
		stop(foe);
		// a held mob stands stunned; a player, or a mount a player steers, can't walk while held
		if (foe instanceof Mob && foe.getControllingPassenger() == null) {
			DarktideStatus.stun(foe, HOLD_TICKS);
		}
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOLD_TICKS, 9, false, false), holder);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.1F, 0.8F);
		level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY() + foe.getBbHeight() * 0.5, foe.getZ(), 8, 0.25, 0.25, 0.25, 0.1);
		return true;
	}

	private static void hold(MinecraftServer server) {
		for (Iterator<Map.Entry<LivingEntity, Hold>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Hold> entry = it.next();
			LivingEntity foe = entry.getKey();
			if (!foe.isAlive() || foe.isRemoved() || foe.level().getGameTime() >= entry.getValue().until()) {
				it.remove();
				continue;
			}
			// pinned where the pike took it: a mob's own push and a charge's run-on don't carry it past
			if (!(foe instanceof Player) && foe.getControllingPassenger() == null && foe.position().distanceToSqr(entry.getValue().at()) > 0.04) {
				Vec3 at = entry.getValue().at();
				foe.teleportTo(at.x, Math.min(foe.getY(), at.y + 0.5), at.z);
			}
			stop(foe);
		}
	}

	private static void stop(LivingEntity foe) {
		Vec3 v = foe.getDeltaMovement();
		foe.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
		foe.needsSync = true;
	}
}
