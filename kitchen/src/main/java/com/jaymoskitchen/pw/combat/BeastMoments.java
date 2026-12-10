package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.core.wounds.Tripped;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The beasts' side of the Fiery Combat port (Andy, 2026-12-08: "Humanoids + beasts", "All npcs should have animations
 * for their end of the combat system like in the video"). Fiery Combat by fieryabyss ships clips for people only; every
 * beast here gets its moments from code, on its own body (the client's {@code BeastMomentsClient}), never a new model:
 * <ul>
 * <li><b>The wind-up</b> ({@link #TELL}): set when an attack tell starts on a beast ({@link AttackTells}), so its body
 * coils, crouches or rears through the wind-up it already had. Andy: "Keep timing, add a body tell", so nothing waits
 * longer than before.</li>
 * <li><b>A real animal's answer</b> ({@link #REACT}) after it's parried or stunned (Andy picked "short real-animal
 * reactions"): a smaller four-legged beast flattens and backs off facing you, a big one rears, a bug skitters back, a
 * flier veers off; then it comes again. Its blows are held while it does ({@link #holdsOff}).</li>
 * <li><b>Knocked down</b> ({@link #knocked}): a beast open to everyone ({@link Vulnerable}, no owner) that isn't downed,
 * tripped, carried or stunned is off its feet: the client lays it in one of its downed poses, kicking to rise (Andy:
 * "Reuse downed poses + struggle"); here it holds still and throws no blows.</li>
 * </ul>
 * Andy also chose "Flinch only" for blocks and hard hits: no new beast block. Beasts are anything not built like a person
 * ({@link BodyPlan}), from any mod. No text on screen.
 */
public final class BeastMoments {
	/** How long each reaction lasts (ticks). */
	public static final int BACK_TICKS = 24, REAR_TICKS = 18, SKITTER_TICKS = 12, VEER_TICKS = 16;
	/** At least this wide (blocks), or this tall, a four-legged beast rears rather than backing off. */
	public static final double REAR_WIDTH = 1.2, REAR_HEIGHT = 1.6;
	/** How hard it backs off (MoveControl strafe, negative is backward) and the skitter's first hop (blocks a tick). */
	public static final float BACK_STRAFE = -0.8F, SKITTER_STRAFE = -1.0F;
	public static final double SKITTER_HOP = 0.35, VEER_LIFT = 0.25, VEER_PUSH = 0.3;

	/** A wind-up on a beast: when it began, how many ticks, and whether it's a red (heavy) one. */
	public record Tell(long at, int ticks, boolean heavy) {
		public static final StreamCodec<ByteBuf, Tell> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Tell::at,
			ByteBufCodecs.VAR_INT, Tell::ticks, ByteBufCodecs.BOOL, Tell::heavy, Tell::new);

		public boolean on(long now) {
			return now >= this.at && now < this.at + this.ticks;
		}
	}

	/** A reaction: which ({@link Kind}), when it starts, how many ticks, and the entity it shies from (-1: none). */
	public record React(long at, int ticks, int kind, int from) {
		public static final StreamCodec<ByteBuf, React> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, React::at,
			ByteBufCodecs.VAR_INT, React::ticks, ByteBufCodecs.VAR_INT, React::kind, ByteBufCodecs.VAR_INT, React::from, React::new);

		public Kind what() {
			Kind[] all = Kind.values();
			return this.kind >= 0 && this.kind < all.length ? all[this.kind] : Kind.BACK;
		}

		public boolean on(long now) {
			return now >= this.at && now < this.at + this.ticks;
		}
	}

	/** How a beast answers being parried or stunned. */
	public enum Kind {
		/** Flattened, backing off facing its foe (a wolf, a fox, a cat, most beasts). */
		BACK,
		/** Rearing up, holding its ground (a bear, a hoglin, a ravager, anything big). */
		REAR,
		/** Skittering back (a spider, a bug). */
		SKITTER,
		/** Veering up and away (a bat, a bird, a phantom). */
		VEER
	}

	public static final AttachmentType<Tell> TELL = AttachmentRegistry.create(JaymosPowers.id("beast_tell"),
		builder -> builder.syncWith(Tell.CODEC, AttachmentSyncPredicate.all()));
	public static final AttachmentType<React> REACT = AttachmentRegistry.create(JaymosPowers.id("beast_react"),
		builder -> builder.syncWith(React.CODEC, AttachmentSyncPredicate.all()));

	private BeastMoments() {
	}

	/** Loads the attachments (called from {@link FieryCombat#init}). */
	public static void init() {
	}

	/** Not built like a person, and not a player: a beast, a bug, a bird, a slime, from any mod. */
	public static boolean beast(LivingEntity body) {
		return !(body instanceof Player) && BodyPlan.of(body) != BodyPlan.HUMANOID;
	}

	/** {@code body} starts a wind-up of {@code ticks} ({@code heavy}: a red one). Kept if one is already on. */
	public static void tell(LivingEntity body, int ticks, boolean heavy) {
		if (body.level().isClientSide() || !beast(body)) {
			return;
		}
		long now = body.level().getGameTime();
		Tell old = body.getAttached(TELL);
		if (old != null && old.on(now)) {
			return;
		}
		body.setAttached(TELL, new Tell(now, Math.max(1, ticks <= 0 ? AttackTells.WINDUP : ticks), heavy));
	}

	/** The wind-up is off (spoiled, called off, or it landed early). */
	public static void untell(LivingEntity body) {
		if (!body.level().isClientSide() && body.hasAttached(TELL)) {
			body.removeAttached(TELL);
		}
	}

	/**
	 * After a {@link FieryCombat#event}: a beast parried ({@code recoil}) or stunned ({@code stunned}) answers as its kind
	 * does once the recoil or stun is over, shying from {@code from} if known.
	 */
	public static void after(LivingEntity body, String action, int ticks, @Nullable LivingEntity from) {
		if (body.level().isClientSide() || !(body instanceof Mob mob) || !beast(body) || !mob.isAlive()) {
			return;
		}
		if (!"recoil".equals(action) && !"stunned".equals(action) && !"posture_broken".equals(action)) {
			return;
		}
		untell(body);
		Kind kind = kind(mob);
		int length = switch (kind) {
			case BACK -> BACK_TICKS;
			case REAR -> REAR_TICKS;
			case SKITTER -> SKITTER_TICKS;
			case VEER -> VEER_TICKS;
		};
		if (from == null) {
			from = mob.getTarget();
		}
		body.setAttached(REACT, new React(body.level().getGameTime() + Math.max(0, ticks), length, kind.ordinal(),
			from == null ? -1 : from.getId()));
	}

	/** How this beast answers: by its build and size (sympathy: what the real animal would do). */
	public static Kind kind(LivingEntity body) {
		BodyPlan plan = BodyPlan.of(body);
		if (plan == BodyPlan.ARTHROPOD) {
			return Kind.SKITTER;
		}
		if (plan == BodyPlan.FLYER) {
			return Kind.VEER;
		}
		if (plan == BodyPlan.QUADRUPED && (body.getBbWidth() >= REAR_WIDTH || body.getBbHeight() >= REAR_HEIGHT)) {
			return Kind.REAR;
		}
		return Kind.BACK;
	}

	/** The reaction on {@code body} just now, if any. */
	public static @Nullable React reacting(LivingEntity body) {
		React react = body.getAttached(REACT);
		return react != null && react.on(body.level().getGameTime()) ? react : null;
	}

	/**
	 * Knocked off its feet and open to everyone ({@link Vulnerable} with no owner), on a beast that nothing else is laying
	 * down already (downed, tripped, a Kitchen ragdoll, carried) and that isn't simply stunned on its feet. The same on both
	 * sides, from synced state.
	 */
	public static boolean knocked(LivingEntity body) {
		if (!beast(body) || !body.isAlive()) {
			return false;
		}
		Vulnerable.State open = body.getAttached(Vulnerable.STATE);
		long now = body.level().getGameTime();
		if (open == null || !open.by().isEmpty() || open.broken() || now >= open.until() - Vulnerable.AFTER_DOWN) {
			return false;
		}
		FieryCombat.State pose = body.getAttached(FieryCombat.STATE);
		if (pose != null && ("stunned".equals(pose.action()) || "posture_broken".equals(pose.action()))
			&& now < pose.at() + pose.ticks() + Vulnerable.AFTER_DOWN) {
			return false;
		}
		return !Downed.isDowned(body) && !Tripped.tripped(body) && !com.jaymoskitchen.pw.core.Carry.isCarried(body)
			&& !com.jaymoskitchen.pw.power.web.KitchenCompat.limpMob(body);
	}

	/** Whether {@code mob} holds its blows just now: knocked down, or answering a parry or stun. */
	public static boolean holdsOff(Mob mob) {
		return reacting(mob) != null || knocked(mob);
	}

	/** Every living body, server side, after it moved (from {@link FieryCombat#tick}). */
	public static void tick(LivingEntity body) {
		if (body.level().isClientSide() || !(body instanceof Mob mob)) {
			return;
		}
		long now = body.level().getGameTime();
		Tell tell = body.getAttached(TELL);
		if (tell != null && now >= tell.at() + tell.ticks()) {
			body.removeAttached(TELL);
		}
		React react = body.getAttached(REACT);
		if (react != null && now >= react.at() + react.ticks()) {
			body.removeAttached(REACT);
			react = null;
		}
		if (knocked(mob)) {
			hold(mob);
			return;
		}
		if (react == null || !react.on(now)) {
			return;
		}
		LivingEntity from = react.from() >= 0 && body.level().getEntity(react.from()) instanceof LivingEntity f ? f : null;
		switch (react.what()) {
			case REAR -> hold(mob);
			case BACK -> backOff(mob, from, BACK_STRAFE);
			case SKITTER -> {
				if (now == react.at()) {
					push(mob, from, SKITTER_HOP, 0.05);
				}
				backOff(mob, from, SKITTER_STRAFE);
			}
			case VEER -> {
				if (now == react.at()) {
					push(mob, from, VEER_PUSH, VEER_LIFT);
				}
				mob.getNavigation().stop();
			}
		}
	}

	/** Stands it still: no path, no walk target. */
	private static void hold(Mob mob) {
		mob.getNavigation().stop();
		mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		Vec3 v = mob.getDeltaMovement();
		mob.setDeltaMovement(v.x * 0.5, v.y, v.z * 0.5);
	}

	/** Steps back facing {@code from}, as a skeleton backs away: its path dropped each tick so its chase can't win. */
	private static void backOff(Mob mob, @Nullable LivingEntity from, float strafe) {
		mob.getNavigation().stop();
		mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (from != null) {
			mob.getLookControl().setLookAt(from, 30.0F, 30.0F);
		}
		mob.getMoveControl().strafe(strafe, 0.0F);
	}

	/** A shove away from {@code from} (or back from where it faces), {@code out} blocks a tick, {@code up} lift. */
	private static void push(Mob mob, @Nullable LivingEntity from, double out, double up) {
		Vec3 away = from != null ? mob.position().subtract(from.position()) : Vec3.directionFromRotation(0.0F, mob.getYRot()).scale(-1.0);
		away = new Vec3(away.x, 0.0, away.z);
		if (away.lengthSqr() < 1.0E-4) {
			return;
		}
		away = away.normalize().scale(out);
		mob.setDeltaMovement(mob.getDeltaMovement().add(away.x, up, away.z));
		mob.needsSync = true;
	}
}
