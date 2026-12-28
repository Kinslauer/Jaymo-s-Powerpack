package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.HeldMash;
import com.jaymospowers.core.Lessons;
import com.jaymospowers.core.within.WithinShadow;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Blade binds (Andy, 2026-12-28: "yes, build ripostes, coaching, lessons and blade binds"; first his Kingdom Come pick m3,
 * 2026-12-17: "mash attack to win (brawn and Valor tip it), the winner shoves the loser off-balance for a free blow; NPCs
 * win by skill"). Two live blades that meet about evenly lock where they crossed, if a player holds one, both are real
 * weapons, both stand on the ground, and it's one against one ({@link #alone}).
 * <ul>
 * <li>A player pushes with every click of attack, or steadily with it held down (his accessibility pick i1, a middling
 * pace); anyone else by their skill (Kingdoms' {@link #SKILL}). Might and Valor ({@link #TIPS}) tip a push.</li>
 * <li>Nothing is written on the screen: whoever is losing gives ground, and the steel grinds higher as it nears its end.</li>
 * <li>{@link #WIN} ahead, or ahead when {@link #MOST} ticks are up, wins: the other is shoved off balance, unable to guard
 * or strike for {@link #FREE} ticks, and the winner's next stroke lands as an answered parry's. Neither ahead: both are
 * thrown back, as from any even clash. Anyone else's blow on either breaks it, even.</li>
 * </ul>
 * Off with {@code blade_binds} in {@code fight.properties}.
 *
 * <p>Costs one list check a tick; while a bind is on, a sound twice a second and a few sparks five times a second.
 */
public final class BladeBind {
	static final int MOST = 60, FREE = 25;
	static final float WIN = 6.0F, DRAW = 1.0F, PUSH = 1.0F;
	/** What anyone but a player pushes a tick: unskilled, and how much more the most skilled does. */
	static final float NPC_BASE = 0.12F, NPC_SKILLED = 0.28F;
	/** Might adds up to this share to a push (at 100). */
	static final float MIGHT_TIP = 0.5F;
	/** Blows within this share of each other lock: wider than an even clash, which fighters of different arms seldom make. */
	static final float NEAR_EVEN = 0.25F;
	/** The loser's shove; how fast the losing side gives ground at most; how far apart they've parted; how near a third fighter spoils it (blocks). */
	static final double SHOVE = 0.45, GROUND = 0.05, PARTED = 4.0, ALONE = 6.0;
	private static final Identifier HELD = JaymosPowers.id("blade_bind");

	/** How skilled anyone but a player is in a bind, 0 to 1 (Kingdoms, by reflection). */
	public static final List<ToDoubleFunction<LivingEntity>> SKILL = new CopyOnWriteArrayList<>();
	/** A share added to a body's push (Kingdoms' Valor, by reflection). */
	public static final List<ToDoubleFunction<LivingEntity>> TIPS = new CopyOnWriteArrayList<>();

	private static final class Bind {
		final Swing a, b;
		final Vec3 at;
		final int start;
		/** Above 0 is {@code a}'s way. When each last pushed by hand (their ticks). */
		float lead;
		int pushedA, pushedB;

		Bind(Swing a, Swing b, Vec3 at) {
			this.a = a;
			this.b = b;
			this.at = at;
			this.start = a.owner.tickCount;
			this.pushedA = a.owner.tickCount;
			this.pushedB = b.owner.tickCount;
		}
	}

	private static final List<Bind> BINDS = new ArrayList<>();
	static @Nullable Boolean test;

	private BladeBind() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!BINDS.isEmpty() && amount > 0.0F && source.getEntity() != null) {
				Bind bind = of(entity);
				if (bind != null) {
					end(bind, null);
				}
			}
			return true;
		});
	}

	static void clear() {
		BINDS.clear();
	}

	/** Whether {@code body}'s blade is locked in a bind. */
	public static boolean bound(LivingEntity body) {
		return of(body) != null;
	}

	private static @Nullable Bind of(LivingEntity body) {
		for (Bind bind : BINDS) {
			if (bind.a.owner == body || bind.b.owner == body) {
				return bind;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- how one begins

	/** Two blades of {@code pa} and {@code pb} force met at {@code at}: true if they lock, and nothing else comes of the clash. */
	static boolean begin(Swing a, Swing b, float pa, float pb, Vec3 at) {
		if (!(test != null ? test : FightModules.BLADE_BINDS) || !(a.owner instanceof ServerPlayer) && !(b.owner instanceof ServerPlayer)
			|| Math.abs(pa - pb) > NEAR_EVEN * Math.max(pa, pb) || !real(a) || !real(b) || !alone(a.owner, b.owner)) {
			return false;
		}
		Bind bind = new Bind(a, b, at);
		BINDS.add(bind);
		for (Swing swing : new Swing[] {a, b}) {
			swing.lock();
			grip(swing.owner, true);
			Lessons.did(swing.owner, "bind");
		}
		grind(bind);
		return true;
	}

	/** Whether {@code swing} is a weapon's plain stroke by someone standing, who isn't being told what to throw. */
	private static boolean real(Swing swing) {
		LivingEntity body = swing.owner;
		return swing.style != Style.FIST && !swing.bound && body.onGround() && !body.isPassenger() && !(body instanceof WithinShadow)
			&& HeldBlow.of(swing) == null && !Drill.scripted(body);
	}

	/** Whether nobody else near fights either of them. */
	private static boolean alone(LivingEntity a, LivingEntity b) {
		return a.level().getEntitiesOfClass(LivingEntity.class, a.getBoundingBox().minmax(b.getBoundingBox()).inflate(ALONE), e -> {
			if (e == a || e == b || !e.isAlive()) {
				return false;
			}
			if (e instanceof Mob mob) {
				LivingEntity foe = ArmedHumanoids.foe(mob);
				return foe == a || foe == b;
			}
			return e instanceof Player && Swing.busy(e);
		}).isEmpty();
	}

	// ---------------------------------------------------------------- the push

	/** A click of {@code player}'s: true if their blade is locked, and it was a push. */
	static boolean push(ServerPlayer player) {
		Bind bind = BINDS.isEmpty() ? null : of(player);
		if (bind == null) {
			return false;
		}
		boolean first = bind.a.owner == player;
		bind.lead += (first ? 1.0F : -1.0F) * PUSH * tip(player);
		if (first) {
			bind.pushedA = player.tickCount;
		} else {
			bind.pushedB = player.tickCount;
		}
		return true;
	}

	/** What {@code swing}'s side adds this tick without a click. */
	private static float steady(Swing swing, int pushed) {
		LivingEntity body = swing.owner;
		if (body instanceof ServerPlayer player) {
			int held = player.tickCount - pushed;
			return swing.down && held > 0 && held % HeldMash.EVERY == 0 ? PUSH * tip(player) : 0.0F;
		}
		return (NPC_BASE + NPC_SKILLED * skill(body)) * tip(body);
	}

	private static float tip(LivingEntity body) {
		double tip = 1.0 + Math.clamp(Stagger.might(body), 0, 100) / 100.0 * MIGHT_TIP;
		for (ToDoubleFunction<LivingEntity> more : TIPS) {
			tip += more.applyAsDouble(body);
		}
		return (float) tip;
	}

	private static float skill(LivingEntity body) {
		double skill = 0.0;
		for (ToDoubleFunction<LivingEntity> of : SKILL) {
			skill = Math.max(skill, of.applyAsDouble(body));
		}
		return (float) Math.min(1.0, skill);
	}

	static void tickAll() {
		if (BINDS.isEmpty()) {
			return;
		}
		for (Bind bind : List.copyOf(BINDS)) {
			LivingEntity a = bind.a.owner, b = bind.b.owner;
			if (!bind.a.bound || !bind.b.bound || !a.isAlive() || !b.isAlive() || a.isRemoved() || b.isRemoved() || a.level() != b.level()
				|| a.distanceTo(b) > PARTED) {
				end(bind, null);
				continue;
			}
			bind.lead += steady(bind.a, bind.pushedA) - steady(bind.b, bind.pushedB);
			int age = a.tickCount - bind.start;
			if (Math.abs(bind.lead) >= WIN || age >= MOST) {
				end(bind, Math.abs(bind.lead) < DRAW ? null : bind.lead > 0.0F ? bind.a : bind.b);
				continue;
			}
			give(bind, age);
			if (age % 10 == 0) {
				grind(bind);
			}
			if (age % 4 == 0 && FightModules.HIT_FEEL) {
				Contact.grind((ServerLevel) a.level(), a.position().add(b.position()).scale(0.5).add(0.0, bind.at.y - Math.min(a.getY(), b.getY()), 0.0));
			}
		}
	}

	/** Whoever is losing gives ground, and the other follows. */
	private static void give(Bind bind, int age) {
		LivingEntity a = bind.a.owner, b = bind.b.owner;
		float share = Mth.clamp(bind.lead / WIN, -1.0F, 1.0F);
		Vec3 way = b.position().subtract(a.position()).multiply(1.0, 0.0, 1.0);
		way = way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize().scale(GROUND * share);
		for (LivingEntity body : new LivingEntity[] {a, b}) {
			if (body instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			if (body instanceof Mob || age % 4 == 0) {
				body.setDeltaMovement(way.x, Math.min(0.0, body.getDeltaMovement().y), way.z);
				body.syncVelocity = true;
			}
		}
	}

	private static void grind(Bind bind) {
		bind.a.owner.level().playSound(null, bind.at.x, bind.at.y, bind.at.z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.6F,
			1.1F + 0.6F * Math.min(1.0F, Math.abs(bind.lead) / WIN));
	}

	// ---------------------------------------------------------------- how it ends

	private static void end(Bind bind, @Nullable Swing winner) {
		if (!BINDS.remove(bind)) {
			return;
		}
		Swing[] both = {bind.a, bind.b};
		boolean[] still = {bind.a.bound, bind.b.bound};
		for (Swing swing : both) {
			swing.bound = false;
			grip(swing.owner, false);
		}
		if (winner == null) {
			for (int i = 0; i < 2; i++) {
				// (one whose stroke has ended some other way keeps what became of it)
				if (still[i] && both[i].owner.isAlive()) {
					BladeSweep.thrownBack(both[i], both[1 - i].owner);
				}
			}
			return;
		}
		LivingEntity won = winner.owner, lost = (winner == bind.a ? bind.b : bind.a).owner;
		bind.a.stop();
		bind.b.stop();
		if (FightModules.HIT_FEEL) {
			Contact.edges(won, lost, bind.at, true);
		}
		Guard.aside(lost, FREE);
		Stagger.off(lost, FREE);
		Vec3 away = lost.position().subtract(won.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-6) {
			away = away.normalize().scale(SHOVE * (1.0 - lost.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
			lost.push(away.x, 0.06, away.z);
			lost.syncVelocity = true;
			lost.needsSync = true;
		}
		Guard.won(won);
		Lessons.did(won, "bind.win");
	}

	/** {@code body} can't walk or jump off while its blade is locked. */
	private static void grip(LivingEntity body, boolean held) {
		body.setSprinting(false);
		for (var kind : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
			AttributeInstance own = body.getAttribute(kind);
			if (own == null) {
				continue;
			}
			if (held) {
				own.addOrUpdateTransientModifier(new AttributeModifier(HELD, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				own.removeModifier(HELD);
			}
		}
	}
}
