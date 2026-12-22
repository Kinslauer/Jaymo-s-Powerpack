package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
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
 * Whether a player is in combat mode, or a mob has someone to fight, told to everyone: a fist fighter's
 * stance (gauntlets, bracers, a cestus, boxing's styles) is only taken up in it (Andy, 2026-11-30: "you should only enter
 * the stance within combat mode"), and humanoid NPCs take up the same fighting stances when roused ({@code ArmedPose},
 * {@code AttentionPose}). The player's switch is on the client ({@code FightingClient}), so the client says when it
 * changes. For mobs, the server syncs {@link #MODE} from their goal target,
 * their brain's attack target (MCA's villagers), or {@link Mob#isAggressive()}, which aren't all synced by vanilla.
 */
public final class CombatStance {
	/** How often (ticks) a mob's fighting state is checked on the server. */
	static final int CHECK_EVERY = 5;

	/** On a player in combat mode, or a mob actively fighting. */
	public static final AttachmentType<Boolean> MODE = AttachmentRegistry.create(JaymosPowers.id("combat_mode"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/**
	 * Andy (2026-12-15), sparring a guard out of combat mode without knowing it, his F swapping hands instead of guarding. On a
	 * player in a training partner's spar or repeated attack (Kingdoms' {@code TrainingPartners}, by reflection through
	 * {@link #spar}): the partner's entity id. While it's on them combat mode is on ({@code FightingClient}) and a lock on the
	 * partner is a fight's; it goes back to as they had it when the session ends. Synced to its player only.
	 */
	public static final AttachmentType<Integer> SPAR = AttachmentRegistry.create(JaymosPowers.id("spar_partner"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: combat mode went on or off. */
	public record Mode(boolean on) implements CustomPacketPayload {
		public static final Type<Mode> TYPE = new Type<>(JaymosPowers.id("combat_mode"));
		public static final StreamCodec<ByteBuf, Mode> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Mode::on, Mode::new);

		@Override
		public Type<Mode> type() {
			return TYPE;
		}
	}

	/** A power is asking whether it may break a block (the server's thread only): combat mode only stops hands and tools. */
	private static boolean byPower;

	private CombatStance() {
	}

	/** Asks {@code ask} (the game's "may this block be broken" check) for a power's own blow, which combat mode doesn't stop. */
	public static boolean byPower(java.util.function.BooleanSupplier ask) {
		boolean before = byPower;
		byPower = true;
		try {
			return ask.getAsBoolean();
		} finally {
			byPower = before;
		}
	}

	public static void init() {
		// Only the explicit mode counts here. Stance fallbacks must never disable ordinary mining.
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
			!level.isClientSide() && Boolean.TRUE.equals(player.getAttached(MODE)) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> byPower || !Boolean.TRUE.equals(player.getAttached(MODE)));

		PayloadTypeRegistry.serverboundPlay().register(Mode.TYPE, Mode.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Mode.TYPE, (payload, context) -> {
			if (payload.on()) {
				context.player().setAttached(MODE, true);
			} else {
				context.player().removeAttached(MODE);
			}
		});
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

	/** {@code player} is sparring with {@code partner} now, or with nobody ({@code null}) ({@link #SPAR}). Public for Kingdoms. */
	public static void spar(Player player, @org.jspecify.annotations.Nullable LivingEntity partner) {
		if (partner == null) {
			player.removeAttached(SPAR);
		} else {
			player.setAttached(SPAR, partner.getId());
		}
	}

	/** The entity id of the one {@code player} is sparring with ({@link #SPAR}), or -1. Both sides. */
	public static int sparPartner(Player player) {
		Integer id = player.getAttached(SPAR);
		return id == null ? -1 : id;
	}

	/** Whether {@code entity} stands in a fight right now (both sides: a player in combat mode, or a hostile/fighting mob). */
	public static boolean fighting(LivingEntity entity) {
		if (entity instanceof Player player) {
			return on(player);
		}
		return entity instanceof Mob mob && (Boolean.TRUE.equals(mob.getAttached(MODE)) || mob.isAggressive());
	}
}
