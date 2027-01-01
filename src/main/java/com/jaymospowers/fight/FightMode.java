package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;

/**
 * <b>Combat mode</b>, the first piece of the rebuilt fight (Andy, 2026-12-25: "can we rebuild it ground up? do every
 * feature works standalone?"). It is only the switch: whether a player stands ready to fight, or a mob has someone to
 * fight, told to everyone. The player's switch is on the client ({@code client.fight.FightModeClient}: Caps Lock, the ]
 * wheel's slot, a hit, Tab to end it), which tells the server when it changes. For mobs the server keeps {@link #MODE}
 * from their goal target, their brain's attack target (MCA's villagers) or {@link Mob#isAggressive()}, which vanilla
 * doesn't all sync.
 * <p>
 * In combat mode hands and tools don't break blocks (a power's own blow still may, {@link #byPower}), the number keys are
 * the powers' skills and the lock-on is a fight's. The blows themselves are vanilla's until the new fight core lands.
 * Off with {@code combat_mode = false} in {@code config/jaymospowers/fight.properties} ({@link FightModules}).
 */
public final class FightMode {
	/** How often (ticks) a mob's fighting state is checked on the server. */
	static final int CHECK_EVERY = 5;

	/** On a player in combat mode, or a mob actively fighting. (Its id is the old combat mode's, so saved players keep theirs.) */
	public static final AttachmentType<Boolean> MODE = AttachmentRegistry.create(JaymosPowers.id("combat_mode"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Only the pose expires. Targeting and combat inputs stay live while the arms relax. */
	public static final int FIST_TICKS = 40;
	private static final AttachmentType<Long> CAST_UNTIL = AttachmentRegistry.create(JaymosPowers.id("fist_cast_until"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	public static void cast(Player player) {
		player.setAttached(CAST_UNTIL, player.level().getGameTime() + FIST_TICKS);
	}

	public static boolean recentCast(Player player) {
		Long until = player.getAttached(CAST_UNTIL);
		return until != null && player.level().getGameTime() < until;
	}

	/** Client to server: combat mode went on or off. */
	public record Mode(boolean on) implements CustomPacketPayload {
		public static final Type<Mode> TYPE = new Type<>(JaymosPowers.id("combat_mode"));
		public static final StreamCodec<ByteBuf, Mode> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Mode::on, Mode::new);

		@Override
		public Type<Mode> type() {
			return TYPE;
		}
	}

	/** Server to client: stand ready to fight (someone has begun to train you). */
	public record Ready() implements CustomPacketPayload {
		public static final Type<Ready> TYPE = new Type<>(JaymosPowers.id("combat_ready"));
		public static final StreamCodec<ByteBuf, Ready> CODEC = StreamCodec.unit(new Ready());

		@Override
		public Type<Ready> type() {
			return TYPE;
		}
	}

	/** A power is asking whether it may break a block (the server's thread only): combat mode only stops hands and tools. */
	private static boolean byPower;

	private FightMode() {
	}

	/** Asks {@code ask} (the game's "may this block be broken" check) for a power's own blow, which combat mode doesn't stop. */
	public static boolean byPower(BooleanSupplier ask) {
		boolean before = byPower;
		byPower = true;
		try {
			return ask.getAsBoolean();
		} finally {
			byPower = before;
		}
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Mode.TYPE, Mode.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Ready.TYPE, Ready.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Mode.TYPE, (payload, context) -> {
			boolean was = on(context.player());
			if (payload.on() && FightModules.COMBAT_MODE) {
				context.player().setAttached(MODE, true);
			} else {
				context.player().removeAttached(MODE);
			}
			if (was != on(context.player())) {
				// (the guided first hour's first lesson at the ring: Kingdoms' LessonSteps)
				com.jaymospowers.core.Lessons.did(context.player(), was ? "ready.off" : "ready.on");
			}
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
			!level.isClientSide() && on(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> byPower || !on(player));
	}

	/** From {@code NpcHolsterMobMixin}, as every mob's aiStep ends: keeps {@link #MODE} synced while it has a fight on. */
	public static void tick(Mob mob) {
		if (mob.level().isClientSide() || (mob.tickCount + mob.getId()) % CHECK_EVERY != 0) {
			return;
		}
		boolean active = mob.isAlive() && !mob.isSleeping() && !com.jaymospowers.core.wounds.Downed.isDowned(mob) && hasFoe(mob);
		boolean shown = Boolean.TRUE.equals(mob.getAttached(MODE));
		if (active != shown) {
			if (active) {
				mob.setAttached(MODE, true);
			} else {
				mob.removeAttached(MODE);
			}
		}
	}

	private static boolean hasFoe(Mob mob) {
		if (mob.isAggressive()) {
			return true;
		}
		LivingEntity target = mob.getTarget();
		if (target != null && target.isAlive()) {
			return true;
		}
		if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			LivingEntity brainTarget = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
			return brainTarget != null && brainTarget.isAlive();
		}
		return false;
	}

	/** Whether {@code player} stands ready to fight (both sides). */
	public static boolean on(Player player) {
		return Boolean.TRUE.equals(player.getAttached(MODE));
	}

	/**
	 * Whether {@code body} stands crouched with a weapon drawn (sneaking, one in the main hand; combat mode or not): the
	 * stance villagers and guards read as a threat. Jaymo's Kingdoms asks by name ({@code PowersCompat.threatening}); the
	 * same answer on both sides.
	 */
	public static boolean threatening(LivingEntity body) {
		return body.isShiftKeyDown() && com.jaymospowers.gear.WeaponKind.carry(body.getMainHandItem()) != null;
	}

	/** Whether {@code entity} stands in a fight right now (both sides: a player in combat mode, or a hostile or fighting mob). */
	public static boolean fighting(LivingEntity entity) {
		if (entity instanceof Player player) {
			return on(player);
		}
		return entity instanceof Mob mob && (Boolean.TRUE.equals(mob.getAttached(MODE)) || mob.isAggressive());
	}
}
