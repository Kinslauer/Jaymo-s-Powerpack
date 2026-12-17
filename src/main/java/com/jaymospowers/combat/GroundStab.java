package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.freerun.BladeMarks;
import com.jaymospowers.freerun.WeaponStab;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ground stab against knockback (Andy's picks): on your feet with a blade in the main hand (the ones that bite a wall,
 * {@link WeaponStab#bites}), hold right-click or the guard key as a push lands and you dig it into the ground: you skid
 * only {@link #KEEP} of the push and stay on your feet, and a push cut short doesn't slam you into a wall
 * ({@link WallBang}). It stands against pushes: plain knockback, a heavy's push, shoves, bashes and kicks (everything
 * that calls {@link WallBang#knocked}); a stagger still makes you reel and a ragdoll throw still throws you. Each skid
 * wears the blade {@link #WEAR} of its full durability, Unbreaking no help, and a blade run out breaks. The blade scrapes
 * a line along the ground behind it that fades, with chips, the block's dig sound, and sparks on stone ({@link BladeMarks}).
 * <p>Holding is the client's ({@code client/combat/GroundStabClient}), told to the server as it changes ({@link Brace});
 * it gets in the way of nothing (the guard and the weapon's own right-click go on as before). Others can brace too:
 * {@link #addBracer} (Reason's skilled fighters, now and then).
 */
public final class GroundStab {
	// ===== the knobs ================================================================================================
	/** The share of a push a braced body still skids. */
	public static final double KEEP = 0.2;
	/** How often a boss with a blade digs in against a push (now and then, not every time). */
	public static final float BOSS_CHANCE = 0.35F;
	/** A push weaker than this (blocks/tick, sideways) isn't worth the blade. */
	static final double MIN_PUSH = 0.08;
	/** Wear per skid: this share of the blade's full durability. */
	public static final float WEAR = 0.05F;
	/** The skid's scrape is marked for this many ticks after the push. */
	static final int SKID_TICKS = 8;
	// ================================================================================================================

	/** Client → server: right-click or the guard key held with a blade on the ground (true), or let go. */
	public record Brace(boolean held) implements CustomPacketPayload {
		public static final Type<Brace> TYPE = new Type<>(JaymosPowers.id("ground_stab"));
		public static final StreamCodec<ByteBuf, Brace> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Brace::held, Brace::new);

		@Override
		public Type<Brace> type() {
			return TYPE;
		}
	}

	/** A skid in progress: the motion left after the cut (this tick), and where the blade last scraped. */
	private static final class Skid {
		final ServerLevel level;
		long tick;
		Vec3 left;
		int ticks;
		@Nullable BlockPos last;

		Skid(ServerLevel level, long tick, Vec3 left) {
			this.level = level;
			this.tick = tick;
			this.left = left;
		}
	}

	private static final Set<UUID> HELD = new HashSet<>();
	private static final Map<LivingEntity, Skid> SKIDS = new java.util.IdentityHashMap<>();
	/** Who else braces against this push ({@code (body, pusher)} → true), past holding a key. */
	private static final List<BiPredicate<LivingEntity, @Nullable Entity>> BRACERS = new CopyOnWriteArrayList<>();

	private GroundStab() {
	}

	public static void init() {
		BladeMarks.init();
		// (Dege, 2026-12-17: players, and Reason's skilled fighters with a blade, now and then) the bosses here; the
		// guards and knights from Kingdoms
		addBracer((body, by) -> com.jaymospowers.core.wounds.Mortality.boss(body) && body.getRandom().nextFloat() < BOSS_CHANCE);
		PayloadTypeRegistry.serverboundPlay().register(Brace.TYPE, Brace.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Brace.TYPE, (payload, ctx) -> {
			if (payload.held()) {
				HELD.add(ctx.player().getUUID());
			} else {
				HELD.remove(ctx.player().getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(GroundStab::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HELD.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HELD.clear();
			SKIDS.clear();
		});
	}

	/**
	 * Something else that braces against a push: asked as a push lands on a body on its feet with a blade in hand
	 * (true: it digs in). Reason's guards, knights and bosses register theirs, with a chance.
	 */
	public static void addBracer(BiPredicate<LivingEntity, @Nullable Entity> bracer) {
		BRACERS.add(bracer);
	}

	/** Whether a body can dig in just now: on its feet, not in water, a blade in the main hand. */
	public static boolean canBrace(LivingEntity body) {
		return body.onGround() && !body.isInWater() && !body.isInLava() && !body.isPassenger() && WeaponStab.bites(body.getMainHandItem());
	}

	/**
	 * {@code body} was just pushed by {@code by} ({@link WallBang#knocked}): braced, it digs in and keeps only
	 * {@link #KEEP} of the push. True if it did (the push is cut short: no wall bang).
	 */
	public static boolean knocked(LivingEntity body, @Nullable Entity by) {
		if (!(body.level() instanceof ServerLevel level) || !body.isAlive()) {
			return false;
		}
		long now = level.getGameTime();
		Skid skid = SKIDS.get(body);
		Vec3 v = body.getDeltaMovement();
		if (skid != null && skid.tick == now) {
			// a second push this tick: cut only what it added
			Vec3 added = v.subtract(skid.left);
			skid.left = skid.left.add(added.x * KEEP, Math.min(added.y, 0.0), added.z * KEEP);
			set(body, skid.left);
			return true;
		}
		if (!canBrace(body) || v.horizontalDistance() < MIN_PUSH || !braced(body, by)) {
			return false;
		}
		Vec3 left = new Vec3(v.x * KEEP, Math.min(v.y, 0.0), v.z * KEEP);
		set(body, left);
		boolean firstThisSkid = skid == null || now - skid.tick > SKID_TICKS;
		if (skid == null) {
			skid = new Skid(level, now, left);
			SKIDS.put(body, skid);
		}
		skid.tick = now;
		skid.left = left;
		skid.ticks = 0;
		if (firstThisSkid) {
			BlockPos under = body.getBlockPosBelowThatAffectsMyMovement();
			BladeMarks.grind(level, under, body.getX(), body.getY(), body.getZ(), 1.0F);
			wear(body);
		}
		return true;
	}

	private static boolean braced(LivingEntity body, @Nullable Entity by) {
		if (body instanceof Player player) {
			return HELD.contains(player.getUUID());
		}
		for (BiPredicate<LivingEntity, @Nullable Entity> bracer : BRACERS) {
			if (bracer.test(body, by)) {
				return true;
			}
		}
		return false;
	}

	private static void set(LivingEntity body, Vec3 motion) {
		body.setDeltaMovement(motion);
		// a player's motion lives on their own client: send the cut one
		body.needsSync = true;
	}

	/** Wear the blade one skid's worth, Unbreaking no help; run out, it breaks the vanilla way. */
	private static void wear(LivingEntity body) {
		ItemStack stack = body.getMainHandItem();
		if (!stack.isDamageableItem() || body instanceof Player player && player.hasInfiniteMaterials()) {
			return;
		}
		int max = stack.getMaxDamage();
		int add = Math.max(1, Mth.ceil(max * WEAR));
		if (stack.getDamageValue() + add < max) {
			stack.setDamageValue(stack.getDamageValue() + add);
			return;
		}
		stack.setDamageValue(max - 1);
		stack.hurtAndBreak(1000, body, EquipmentSlot.MAINHAND);
	}

	/** The scrape: the ground under the blade, marked as the body skids over it. */
	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<LivingEntity, Skid>> it = SKIDS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Skid> entry = it.next();
			LivingEntity body = entry.getKey();
			Skid skid = entry.getValue();
			if (body.isRemoved() || ++skid.ticks > SKID_TICKS || body.level() != skid.level) {
				it.remove();
				continue;
			}
			if (!body.onGround()) {
				continue;
			}
			// the blade is planted ahead of the body, against the way it's pushed
			Vec3 way = skid.left.horizontal();
			Vec3 ahead = way.lengthSqr() < 1.0E-6 ? Vec3.ZERO : way.normalize().scale(-0.6);
			BlockPos pos = BlockPos.containing(body.getX() + ahead.x, body.getY() - 0.2, body.getZ() + ahead.z);
			if (pos.equals(skid.last)) {
				BladeMarks.chips(skid.level, pos, body.getX() + ahead.x, body.getY() + 0.05, body.getZ() + ahead.z, 2);
				continue;
			}
			skid.last = pos;
			BladeMarks.crack(skid.level, pos);
			BladeMarks.chips(skid.level, pos, body.getX() + ahead.x, body.getY() + 0.05, body.getZ() + ahead.z, 6);
			BladeMarks.grind(skid.level, pos, body.getX() + ahead.x, body.getY(), body.getZ() + ahead.z, 0.6F);
		}
	}
}
