package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.finisher.scene.TogetherScenes;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.DroppedArms;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.power.web.SuitFinishers;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.rig.ArmFinishers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Finishing someone together (Andy's picks, 2027-01-01): two players beside one foe who's down or guard-broken both hold the
 * same click, the kill's or the spare's. Whoever began to hold first lifts them, each the way they do (a hand, web lines, the
 * symbiote's tendrils, the Octo Core's arms); the other puts them down with what they have (a fist, a web slinger's heel, the
 * weapon in their hand); and they bump fists ({@link TogetherScenes}).
 * <p>
 * A client says when it starts and stops holding on someone who could be finished ({@link Holding}): that's all it costs. The
 * first's hold filling with the second's under way begins it; and one who starts to hold within {@link #LATE} ticks of a
 * friend's own finisher beginning, before it has landed a blow, turns that into this. The one who lifts runs it all
 * ({@link Finishers}); the other is only held in and drawn.
 */
public final class Together {
	/** A hold this old is forgotten (ticks), how far into a friend's own finisher is still in time, and how near the second must be (blocks). */
	static final int STALE = 40, LATE = 12;
	static final double NEAR = 4.5, LOST = 10.0;

	/** Client to server: the kill's ({@code lethal}) or the spare's click is held on {@code target}, or has been let go. */
	public record Holding(int target, boolean lethal, boolean on) implements CustomPacketPayload {
		public static final Type<Holding> TYPE = new Type<>(JaymosPowers.id("takedown_holding"));
		public static final StreamCodec<ByteBuf, Holding> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Holding::target, ByteBufCodecs.BOOL, Holding::lethal,
			ByteBufCodecs.BOOL, Holding::on, Holding::new);

		@Override
		public Type<Holding> type() {
			return TYPE;
		}
	}

	private record Hold(int target, boolean lethal, long since) {
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	/** The one lifting, to the one with them. */
	private static final Map<UUID, ServerPlayer> MATES = new HashMap<>();

	private Together() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Holding.TYPE, Holding.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Holding.TYPE, (payload, ctx) -> holds(ctx.player(), payload));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HOLDS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOLDS.clear();
			MATES.clear();
		});
	}

	/** {@code player} holds the click, or lets it go: into a friend's finisher, if one has only just begun. */
	static void holds(ServerPlayer player, Holding holding) {
		if (!holding.on()) {
			// (held till it filled, on one a friend is walking up to or taking the legs from: still good when they get to it)
			if (player.level().getEntity(holding.target()) instanceof LivingEntity body && Finishers.targeted(body)) {
				return;
			}
			HOLDS.remove(player.getUUID());
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		HOLDS.put(player.getUUID(), new Hold(holding.target(), holding.lethal(), level.getGameTime()));
		if (level.getEntity(holding.target()) instanceof LivingEntity body && joinable(player, body, holding.lethal()) instanceof ServerPlayer first && Finishers.early(first, body)) {
			begin(level, first, player, body, holding.lethal(), true);
		}
	}

	/** Whoever has just begun on {@code body} by themselves and {@code player} could still join, or null. Either side. */
	public static @Nullable Player joinable(Player player, LivingEntity body, boolean lethal) {
		if (!can(player, body, lethal) || Finishers.busy(player)) {
			return null;
		}
		for (Player other : player.level().players()) {
			Finishers.Finish finish = other == player ? null : Finishers.of(other);
			if (finish != null && finish.target() == body.getId() && player.level().getGameTime() - finish.start() <= LATE && lethal(other, finish) == lethal
				&& !finish.type().together() && other.onGround()) {
				return other;
			}
		}
		return null;
	}

	/** Whether what {@code other} is doing kills. */
	private static boolean lethal(Player other, Finishers.Finish finish) {
		Stage stage = Stage.of(other);
		return stage != null ? !stage.spare() : !finish.type().knockout();
	}

	/** Whether {@code player} is stood right for a half of it, and {@code body} is one it can be done to. Either side. */
	private static boolean can(Player player, LivingEntity body, boolean lethal) {
		return FightModules.EXECUTIONS && player != body && player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger() && !player.isInWater()
			&& !Downed.isDowned(player) && !Carry.isCarrying(player) && !Carry.isCarried(player) && player.distanceTo(body) <= NEAR && body.isAlive()
			&& (Finishers.helpless(body) || com.jaymospowers.fight.Opening.broken(body)) && !Carry.isCarried(body) && WebFinishers.fits(body)
			&& (lethal ? Finishers.mayKill(player, body) : body instanceof Mob && Knockout.chokeable(body));
	}

	/**
	 * {@code player}'s hold on {@code body} has filled: with a friend's under way on the same one, the two of them begin. False,
	 * and nothing has happened, if nobody's holding with them or there's no room.
	 */
	static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean lethal) {
		if (HOLDS.isEmpty() || !can(player, body, lethal)) {
			return false;
		}
		Hold mine = HOLDS.get(player.getUUID());
		for (ServerPlayer other : level.players()) {
			Hold hold = other == player ? null : HOLDS.get(other.getUUID());
			if (hold != null && hold.target() == body.getId() && hold.lethal() == lethal && level.getGameTime() - hold.since() <= STALE && !Finishers.busy(other)
				&& can(other, body, lethal)) {
				boolean first = mine == null || mine.since() <= hold.since();
				return begin(level, first ? player : other, first ? other : player, body, lethal, false);
			}
		}
		return false;
	}

	private static boolean begin(ServerLevel level, ServerPlayer first, ServerPlayer second, LivingEntity body, boolean lethal, boolean joins) {
		TogetherScenes.Lift lift = ArmFinishers.applies(first) ? TogetherScenes.Lift.ARMS : SuitFinishers.applies(first) ? TogetherScenes.Lift.SUIT
			: WebFinishers.applies(first) ? TogetherScenes.Lift.WEB : TogetherScenes.Lift.HAND;
		TogetherScenes.Strike strike = DroppedArms.weapon(second.getMainHandItem()) ? TogetherScenes.Strike.WEAPON
			: WebFinishers.applies(second) ? TogetherScenes.Strike.HEEL : TogetherScenes.Strike.FIST;
		Kind kind = Kind.valueOf("T_" + lift + "_" + strike);
		Scene scene = Stage.scene(kind);
		Stage stage = scene == null ? null : Stage.lay(first, body, scene, !lethal);
		if (stage == null) {
			return false;
		}
		// (from the side they're on, or round the other if there's only room there)
		boolean left = stage.on(second.getX(), second.getY(), second.getZ())[2] < 0.0;
		stage = stage.with(second.getId(), left);
		if (!fits(level, second, scene, stage)) {
			stage = stage.with(second.getId(), !left);
			if (!fits(level, second, scene, stage)) {
				return false;
			}
		}
		// (either's vows can keep them out of it: the second's, and the first goes on alone)
		if (lethal && !Finishers.vowsAllow(second, body)) {
			return false;
		}
		if (lethal && !joins && !Finishers.vowsAllow(first, body)) {
			return true;
		}
		if (joins) {
			Finishers.cutShort(first);
		}
		HOLDS.remove(first.getUUID());
		HOLDS.remove(second.getUUID());
		com.jaymospowers.fight.Opening.hold(body, kind.length + 20);
		MATES.put(first.getUUID(), second);
		Finishers.beginScene(level, first, body, kind, stage);
		Finishers.beside(second, Finishers.of(first));
		return true;
	}

	private static boolean fits(ServerLevel level, ServerPlayer second, Scene scene, Stage stage) {
		return stage.roomFor(level, second, scene.mate, 9.0F, scene.length, true);
	}

	/** Whoever's with {@code first} in it, or null if they're gone, down or dead. */
	static @Nullable ServerPlayer mate(ServerPlayer first) {
		ServerPlayer second = MATES.get(first.getUUID());
		return second == null || second.isRemoved() || second.hasDisconnected() || !second.isAlive() || Downed.isDowned(second) || second.level() != first.level()
			|| second.distanceTo(first) > LOST ? null : second;
	}

	/** One tick of it, {@code t}. */
	static void tick(ServerLevel level, ServerPlayer first, Kind kind, int t) {
		ServerPlayer second = mate(first);
		Stage stage = Stage.of(first);
		if (second == null || stage == null) {
			return;
		}
		second.setDeltaMovement(0.0, Math.min(0.0, second.getDeltaMovement().y), 0.0);
		second.resetFallDistance();
		if (t == TogetherScenes.HELD) {
			WebFinishers.sound(level, first.position(), kind.tendrils() ? SoundEvents.SLIME_SQUISH : kind.armsOut() ? SoundEvents.PISTON_EXTEND : SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.9F, 0.8F);
		} else if (t == TogetherScenes.STRUCK - 7) {
			WebFinishers.sound(level, second.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.7F);
		} else if (t == TogetherScenes.BUMP) {
			Vec3 at = stage.at(0.0, 1.3, stage.left() ? -0.6 : 0.6);
			WebFinishers.sound(level, at, SoundEvents.PLAYER_ATTACK_WEAK, 0.7F, 1.3F);
			WebFinishers.sound(level, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.9F, 1.1F);
			Shakes.send(first, 0.25F, at);
			Shakes.send(second, 0.25F, at);
		}
	}

	/** One of its blows, the second's: out of the air, then the floor. */
	static void blow(ServerLevel level, ServerPlayer first, LivingEntity body, Kind kind, int beat, boolean last) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(first);
		ServerPlayer second = mate(first);
		if (scene == null || stage == null || second == null) {
			return;
		}
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
		if (last) {
			Vec3 at = stage.landing(scene);
			WebFinishers.landed(level, at, 1.0F, pitch);
			Shakes.around(level, at, 10.0, 0.8F);
			return;
		}
		Vec3 at = stage.spot(stage.key(scene.foe, beat)).add(0.0, Scene.MIDDLE + 0.3, 0.0);
		WebFinishers.struck(level, second, at, 1.0F, pitch);
		Shakes.send(first, 0.6F, at);
		if (kind.name().endsWith("_WEAPON")) {
			com.jaymospowers.core.BladeBlood.splash(body, 8.0F);
		}
	}

	/** It's over, played out or called off. */
	static void ended(ServerPlayer first) {
		ServerPlayer second = MATES.remove(first.getUUID());
		if (second != null) {
			Finishers.beside(second, null);
		}
	}
}
