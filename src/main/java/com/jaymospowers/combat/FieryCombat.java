package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Fiery Combat by fieryabyss: shared pose and feedback signals, ported with the author's permission.
 * See ports/fiery-combat and licenses/fiery-combat. No signal is a combat readout. */
public final class FieryCombat {
	public record State(long at, int ticks, String action) {
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, State::at,
			ByteBufCodecs.VAR_INT, State::ticks, ByteBufCodecs.STRING_UTF8, State::action, State::new);
	}

	/** One transient sound/flash event. Sent whole in every packet, never stored as latest-value state. */
	public record Feedback(long at, int sequence, String action, float strength) {
		public static final StreamCodec<ByteBuf, Feedback> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Feedback::at,
			ByteBufCodecs.VAR_INT, Feedback::sequence, ByteBufCodecs.STRING_UTF8, Feedback::action,
			ByteBufCodecs.FLOAT, Feedback::strength, Feedback::new);
	}

	/** Server to everyone watching {@code entity}; separate packets preserve simultaneous events in order. */
	public record FeedbackEvent(int entity, Feedback feedback) implements CustomPacketPayload {
		public static final Type<FeedbackEvent> TYPE = new Type<>(JaymosPowers.id("fiery_feedback"));
		public static final StreamCodec<ByteBuf, FeedbackEvent> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, FeedbackEvent::entity,
			Feedback.CODEC, FeedbackEvent::feedback, FeedbackEvent::new);

		@Override
		public Type<FeedbackEvent> type() {
			return TYPE;
		}
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("fiery_state"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Boolean> GUARDING = AttachmentRegistry.create(JaymosPowers.id("fiery_guarding"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	private static final Map<LivingEntity, Integer> SEQUENCES = new WeakHashMap<>();
	/** (2026-12-09) Kingdoms' Might perk whose perfect parry breaks a foe's posture outright ({@link Poise#breakByParry}). */
	public static final String BREAKING_PARRY = "breaking_parry";

	private FieryCombat() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(FeedbackEvent.TYPE, FeedbackEvent.CODEC);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> SEQUENCES.clear());
		Clash.init();
		BeastMoments.init();
		Poise.init();
		HeavyBlows.init();
		Bind.init();
		Guard.PARRIED.register(FieryCombat::parried);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (base <= 0.0F) {
				return;
			}
			if (blocked) {
				feedback(victim, "guard", base);
			} else if (taken > 0.0F) {
				feedback(victim, "hurt", taken);
			}
			if (source.getEntity() instanceof LivingEntity by && by != victim && source.getDirectEntity() == by) {
				if (blocked && !HiltLock.met(by, victim)) {
					// (2026-12-12) turned by the guard: the blow bounces off and the attacker is left in the bind (Bind);
					// or, sword on sword with one pressing in, the blades lock (HiltLock)
					Bind.met(by, victim);
				}
				if ((taken > 0.0F || blocked) && !Poise.handledNow(victim, by)) {
					Poise.hit(victim, by, false);
				}
				if (taken > 0.0F) {
					WeaponKind kind = WeaponKind.of(by.getMainHandItem());
					boolean blunt = kind == null || kind == WeaponKind.FIST || kind == WeaponKind.MACE || kind == WeaponKind.HAMMER
						|| kind == WeaponKind.POLEHAMMER || kind == WeaponKind.STAFF;
					// (Andy's pick b-part, 2026-12-17) a blow that got partly past a guard is heard after the block, softer
					feedback(by, (blunt ? "blunt_" : "slash_") + (blocked ? "muffled" : taken >= 10.0F ? "hard" : taken >= 5.0F ? "medium" : "soft"),
						taken);
				}
			}
		});
	}

	/** Every living body, server side: swing speed, knockdown vulnerability, poise regeneration and the player's guard. */
	public static void tick(LivingEntity body) {
		Grounded.tick(body);
		Vulnerable.tick(body);
		Poise.tick(body);
		BeastMoments.tick(body);
		if (body instanceof Player player) {
			guarding(body, Guard.raised(player) || player instanceof ServerPlayer server && com.jaymospowers.combat.Fighting.blocking(server));
		} else if (body instanceof Mob mob && Boolean.TRUE.equals(body.getAttached(GUARDING)) && body.getItemBlockingWith() == null) {
			Object shield = com.jaymospowers.compat.KingdomsCompat.call("MobShields", "guarding", new Class<?>[] {Mob.class}, false, mob);
			Object reflex = com.jaymospowers.compat.KingdomsCompat.call("MobBlocks", "caughtNow", new Class<?>[] {Mob.class}, false, mob);
			if (shield != Boolean.TRUE && reflex != Boolean.TRUE) {
				guarding(mob, false);
			}
		}
	}

	/** STATE holds the body pose; every transient sound/ring/impact cue also gets its own ordered packet, even when identical. */
	public static void event(LivingEntity body, String action, int ticks) {
		if (!body.level().isClientSide()) {
			body.setAttached(STATE, new State(body.level().getGameTime(), ticks, action));
			feedback(body, action, 1.0F);
			// a beast parried or stunned answers as its kind would once it's over (BeastMoments)
			BeastMoments.after(body, action, ticks, null);
		}
	}

	public static void feedback(LivingEntity body, String action, float strength) {
		if (body.level().isClientSide()) {
			return;
		}
		int sequence = SEQUENCES.merge(body, 1, Integer::sum);
		FeedbackEvent event = new FeedbackEvent(body.getId(),
			new Feedback(body.level().getGameTime(), sequence, action, strength));
		for (ServerPlayer viewer : PlayerLookup.tracking(body)) {
			if (viewer != body) {
				ServerPlayNetworking.send(viewer, event);
			}
		}
		if (body instanceof ServerPlayer self) {
			ServerPlayNetworking.send(self, event);
		}
	}

	public static boolean guarding(LivingEntity body) {
		return Boolean.TRUE.equals(body.getAttached(GUARDING)) || body.getItemBlockingWith() != null;
	}

	/** Kingdoms sets this for MobShields and MobBlocks; ordinary item blocking is also recognised directly. */
	public static void guarding(LivingEntity body, boolean up) {
		if (up != Boolean.TRUE.equals(body.getAttached(GUARDING))) {
			body.setAttached(GUARDING, up);
		}
	}

	/** A player's or Kingdoms NPC's parry: our existing stun/riposte stay, with Fiery's opening and poise damage added. */
	public static void parried(LivingEntity defender, @Nullable LivingEntity attacker, boolean perfect) {
		event(defender, perfect ? "perfect_parry" : "parry", 11);
		if (attacker != null && attacker.isAlive()) {
			Vulnerable.mark(attacker, 60, defender);
			if (perfect && defender instanceof Player player && com.jaymospowers.core.finisher.Finishers.questionPerk(player, BREAKING_PARRY)) {
				// (2026-12-09) Breaking Parry: a perfect parry breaks their posture outright (Andy: "a skill should give you the
				// perfect parry break, everyone else just fills bar")
				Poise.breakByParry(attacker, defender);
				return;
			}
			if (!Poise.hit(attacker, defender, true)) {
				event(attacker, "recoil", 14);
				BeastMoments.after(attacker, "recoil", 14, defender);
			}
		}
	}

	public static void stun(LivingEntity body, int ticks) {
		stun(body, ticks, "stunned");
	}

	/**
	 * A stun shown as {@code action}: "stunned", or (2026-12-09) "posture_broken", the reel back and the sink to a knee of a
	 * broken posture ({@link Poise}), which opens the body by {@link Vulnerable#breakOpen} instead of as a knockdown.
	 */
	public static void stun(LivingEntity body, int ticks, String action) {
		Grounded.end(body);
		if (!action.equals("posture_broken")) {
			Vulnerable.down(body, ticks);
		}
		event(body, action, ticks);
		if (body instanceof ServerPlayer player) {
			com.jaymospowers.combat.Fighting.stun(player, ticks);
		} else {
			if (body instanceof Mob mob) {
				Tempo.spoil(mob);
			}
			com.jaymospowers.power.darktide.DarktideStatus.stun(body, ticks);
		}
	}
}
