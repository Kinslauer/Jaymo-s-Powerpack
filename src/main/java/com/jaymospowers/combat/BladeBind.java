package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come pick m3 (2026-12-17): <b>the blade bind</b>. "Two blows released together face to face bind instead
 * of trading." His answer: "mash attack to win (brawn and Valor tip it), the winner shoves the loser off-balance for a free
 * blow; NPCs win by skill".
 * <ul>
 * <li>When two blows meet face to face ({@link Clash}) and both hold a real weapon (not fists or claws), with a player
 * among them, the blades bind ({@link #begin}): both are held there, steel grinding, for up to {@link #MOST} ticks.</li>
 * <li>Each side pushes: a player by mashing attack ({@link #mash}, every click {@link #PUSH}), an NPC steadily by its skill
 * (Kingdoms' {@link #SKILL}: {@link #NPC_BASE} plus up to {@link #NPC_SKILLED} a tick). Each push is tipped by brawn
 * (Might, {@link HeavyBlows#might}) and by Valor (Kingdoms' {@link #TIPS}).</li>
 * <li>Whoever gets {@link #WIN} ahead, or is ahead when time runs out, wins: they shove the loser off-balance, who
 * staggers back with every line open and no guard or parry for {@link #FREE} ticks, a free blow. Nobody ahead by
 * {@link #DRAW} at the end: both shove apart, as a drawn clash. A blow from anyone else, or the two parted, ends it
 * drawn.</li>
 * <li>Two NPCs don't stand there mashing: their bind is won at once by the more skilled ({@link #npcs}).</li>
 * </ul>
 */
public final class BladeBind {
	/** How long a bind can last (ticks), how far ahead wins it, and how close counts as drawn when time runs out. */
	static final int MOST = 60;
	static final float WIN = 6.0F, DRAW = 1.0F;
	/** A player's click's push, and an NPC's push a tick: unskilled, and how much more the most skilled adds. */
	static final float PUSH = 1.0F, NPC_BASE = 0.2F, NPC_SKILLED = 0.3F;
	/** Might adds up to this share to each push (at 100). */
	static final float MIGHT_TIP = 0.5F;
	/** The loser's opening (ticks), and the shoves. */
	static final int FREE = 25;
	static final double SHOVE = 0.9, DRAW_SHOVE = 0.6;
	/** Bound ones further apart than this (blocks) have parted. */
	static final double PARTED = 4.0;
	/** Two NPCs' bind: the random swing on top of their skill. */
	static final float NPC_LUCK = 0.3F;

	/** (Kingdoms) How skilled {@code npc} is in a bind, 0 to 1 (by its fight skill). */
	public static final List<ToDoubleFunction<LivingEntity>> SKILL = new CopyOnWriteArrayList<>();
	/** (Kingdoms) A share added to {@code body}'s push in a bind (Valor). */
	public static final List<ToDoubleFunction<LivingEntity>> TIPS = new CopyOnWriteArrayList<>();

	/** Server → client: you're bound ({@code on}), and how it's going, -1 (losing) to 1 (winning). */
	public record Bound(boolean on, float lead) implements CustomPacketPayload {
		public static final Type<Bound> TYPE = new Type<>(JaymosPowers.id("blade_bind"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Bound> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Bound::on,
			ByteBufCodecs.FLOAT, Bound::lead, Bound::new);

		@Override
		public Type<Bound> type() {
			return TYPE;
		}
	}

	/** Client → server: a click while bound. */
	public record Mash() implements CustomPacketPayload {
		public static final Type<Mash> TYPE = new Type<>(JaymosPowers.id("blade_bind_mash"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Mash> CODEC = StreamCodec.unit(new Mash());

		@Override
		public Type<Mash> type() {
			return TYPE;
		}
	}

	/** One bind: {@code a} and {@code b}; {@code lead} above 0 is {@code a}'s way. */
	private static final class Bind {
		final LivingEntity a, b;
		final long start;
		float lead;

		Bind(LivingEntity a, LivingEntity b, long start) {
			this.a = a;
			this.b = b;
			this.start = start;
		}

		boolean has(LivingEntity body) {
			return body == a || body == b;
		}

		@Nullable LivingEntity other(LivingEntity body) {
			return body == a ? b : body == b ? a : null;
		}
	}

	private static final List<Bind> BINDS = new ArrayList<>();

	private BladeBind() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Bound.TYPE, Bound.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Mash.TYPE, Mash.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Mash.TYPE, (payload, ctx) -> mash(ctx.player()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(BladeBind::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(BladeBind::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BINDS.clear());
	}

	/** Whether {@code body} is bound just now. */
	public static boolean bound(LivingEntity body) {
		return find(body) != null;
	}

	private static @Nullable Bind find(LivingEntity body) {
		for (Bind bind : BINDS) {
			if (bind.has(body)) {
				return bind;
			}
		}
		return null;
	}

	/** Whether {@code body} holds a real weapon, one that can bind (not fists or claws). */
	static boolean binds(LivingEntity body) {
		WeaponKind kind = WeaponKind.of(body.getMainHandItem());
		return kind != null && kind != WeaponKind.FIST && kind != WeaponKind.CLAW;
	}

	/**
	 * ({@link Clash}) {@code attacker}'s and {@code victim}'s blows met face to face: true if their blades bind (the clash is
	 * this, and nothing else of it).
	 */
	static boolean begin(ServerLevel level, LivingEntity attacker, LivingEntity victim) {
		if (!binds(attacker) || !binds(victim) || bound(attacker) || bound(victim)) {
			return false;
		}
		if (!(attacker instanceof ServerPlayer) && !(victim instanceof ServerPlayer)) {
			npcs(level, attacker, victim);
			return true;
		}
		Bind bind = new Bind(attacker, victim, level.getGameTime());
		BINDS.add(bind);
		for (LivingEntity body : new LivingEntity[] {attacker, victim}) {
			hold(body);
			if (body instanceof ServerPlayer player) {
				send(player, true, 0.0F);
			}
		}
		level.playSound(null, mid(bind).x, mid(bind).y, mid(bind).z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}

	/** Two NPCs bound: the more skilled wins at once (with a little luck). */
	private static void npcs(ServerLevel level, LivingEntity a, LivingEntity b) {
		float edge = (skill(a) - skill(b)) + (level.getRandom().nextFloat() - 0.5F) * NPC_LUCK * 2.0F;
		if (Math.abs(edge) < 0.05F) {
			drawn(level, a, b);
		} else {
			won(level, edge > 0 ? a : b, edge > 0 ? b : a);
		}
	}

	/** A click from bound {@code player}: a push their way. */
	public static boolean mash(ServerPlayer player) {
		Bind bind = find(player);
		if (bind == null) {
			return false;
		}
		float push = PUSH * tip(player);
		bind.lead += player == bind.a ? push : -push;
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (BINDS.isEmpty()) {
			return;
		}
		for (Bind bind : new ArrayList<>(BINDS)) {
			if (!(bind.a.level() instanceof ServerLevel level) || bind.b.level() != level) {
				end(bind, null, null);
				continue;
			}
			long now = level.getGameTime();
			if (!bind.a.isAlive() || !bind.b.isAlive() || bind.a.distanceTo(bind.b) > PARTED) {
				end(bind, level, null);
				continue;
			}
			// the NPCs push steadily, by their skill
			if (!(bind.a instanceof ServerPlayer)) {
				bind.lead += npcPush(bind.a);
			}
			if (!(bind.b instanceof ServerPlayer)) {
				bind.lead -= npcPush(bind.b);
			}
			boolean over = now - bind.start >= MOST;
			if (Math.abs(bind.lead) >= WIN || over) {
				end(bind, level, Math.abs(bind.lead) < DRAW ? null : bind.lead > 0 ? bind.a : bind.b);
				continue;
			}
			hold(bind.a);
			hold(bind.b);
			if ((now - bind.start) % 4 == 0) {
				float share = Math.max(-1.0F, Math.min(1.0F, bind.lead / WIN));
				if (bind.a instanceof ServerPlayer player) {
					send(player, true, share);
				}
				if (bind.b instanceof ServerPlayer player) {
					send(player, true, -share);
				}
				Vec3 at = mid(bind);
				ClashFx.sparks(level, at, null, ClashFx.CLASH_SPARKS / 3, ClashFx.BLOCK_SCALE);
			}
			if ((now - bind.start) % 10 == 0) {
				Vec3 at = mid(bind);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.5F, 1.2F + level.getRandom().nextFloat() * 0.3F);
			}
		}
	}

	/** {@code bind} is over: {@code winner} shoves the other off-balance (null: drawn, both shove apart). */
	private static void end(Bind bind, @Nullable ServerLevel level, @Nullable LivingEntity winner) {
		BINDS.remove(bind);
		for (LivingEntity body : new LivingEntity[] {bind.a, bind.b}) {
			if (body instanceof ServerPlayer player) {
				send(player, false, 0.0F);
			}
		}
		if (level == null) {
			return;
		}
		LivingEntity loser = bind.other(winner == null ? bind.a : winner);
		if (winner == null || loser == null) {
			drawn(level, bind.a, bind.b);
		} else {
			won(level, winner, loser);
		}
	}

	private static void won(ServerLevel level, LivingEntity winner, LivingEntity loser) {
		Vec3 at = winner.getEyePosition().add(loser.getEyePosition()).scale(0.5);
		ClashFx.sparks(level, at, loser.position().subtract(winner.position()), ClashFx.CLASH_SPARKS, ClashFx.CLASH_SCALE);
		BladeSounds.clash(level, at, 1.0F, 0.8F);
		FieryCombat.event(winner, "clash_win", 3);
		FieryCombat.event(loser, "recoil", 14);
		Stagger.stagger(level, loser, winner, winner.position(), 1.0F, 0);
		push(loser, winner, SHOVE);
		// off-balance: every line open, and no guard or parry till the free blow has had its chance
		OpenLines.openAll(loser, FREE);
		if (loser instanceof ServerPlayer player) {
			player.stopUsingItem();
			Tempo.lockGuard(player, FREE, false);
		} else {
			if (loser.isUsingItem()) {
				loser.stopUsingItem();
			}
			DarktideStatus.stun(loser, FREE);
		}
	}

	private static void drawn(ServerLevel level, LivingEntity a, LivingEntity b) {
		FieryCombat.event(a, "clash_draw", 6);
		FieryCombat.event(b, "clash_draw", 6);
		push(a, b, DRAW_SHOVE);
		push(b, a, DRAW_SHOVE);
		BladeSounds.clash(level, a.getEyePosition().add(b.getEyePosition()).scale(0.5), 0.7F, 1.1F);
	}

	/** Bound ones don't hurt each other, and a blow from anyone else breaks the bind, drawn. */
	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (BINDS.isEmpty()) {
			return true;
		}
		Bind bind = find(victim);
		if (bind == null) {
			return true;
		}
		if (source.getEntity() == bind.other(victim)) {
			return false;
		}
		if (amount > 0.0F && victim.level() instanceof ServerLevel level) {
			end(bind, level, null);
		}
		return true;
	}

	/** Held in the bind: still, and an NPC not swinging or blocking. */
	private static void hold(LivingEntity body) {
		Vec3 v = body.getDeltaMovement();
		body.setDeltaMovement(0.0, Math.min(0.0, v.y), 0.0);
		if (body instanceof Mob mob) {
			mob.getNavigation().stop();
			DarktideStatus.stun(mob, 3);
		}
	}

	/** A push's tip: brawn (Might) and Valor. */
	private static float tip(LivingEntity body) {
		float tip = 1.0F + HeavyBlows.might(body) / 100.0F * MIGHT_TIP;
		for (ToDoubleFunction<LivingEntity> extra : TIPS) {
			tip += (float) extra.applyAsDouble(body);
		}
		return tip;
	}

	private static float skill(LivingEntity body) {
		float skill = 0.0F;
		for (ToDoubleFunction<LivingEntity> of : SKILL) {
			skill = Math.max(skill, (float) of.applyAsDouble(body));
		}
		return skill;
	}

	private static float npcPush(LivingEntity npc) {
		return (NPC_BASE + NPC_SKILLED * skill(npc)) * tip(npc);
	}

	private static Vec3 mid(Bind bind) {
		return bind.a.getEyePosition().add(bind.b.getEyePosition()).scale(0.5).add(0.0, -0.3, 0.0);
	}

	private static void send(ServerPlayer player, boolean on, float lead) {
		if (ServerPlayNetworking.canSend(player, Bound.TYPE)) {
			ServerPlayNetworking.send(player, new Bound(on, lead));
		}
	}

	private static void push(LivingEntity who, LivingEntity from, double force) {
		Vec3 away = who.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, who.getYRot() + 180.0F) : away.normalize();
		double resist = 1.0 - who.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		who.push(away.x * force * resist, 0.1 * resist, away.z * force * resist);
		who.syncVelocity = true;
		who.needsSync = true;
		WallBang.knocked(who, from);
	}
}
