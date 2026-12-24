package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.xenoform.XenoForms;
import com.jaymospowers.power.xenoform.XenoUltimate;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.xenoform.forms.Polestar;
import com.jaymospowers.power.xenoform.forms.ultimate.Lodestar;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lodestones (Andy's picks, 2026-12-24): one in twenty of those born to the Solmeri blood, and one in four of a lodestone's
 * children (Kingdoms' {@code Gravitas.LODESTONE}), are born with dark red bands through their gold and all of Polestar's kit
 * ({@link LodeMove}), players and Solmeri alike. The Solmeri give them their due, but it is nothing to hold your arms out over:
 * only the gold counts, and this is not Gravitas.
 * <ul>
 * <li><b>Players</b> put the moves in the Gravitas slots ({@link GravitasKit}); they are known from birth, as strong as the alien's.
 * They are driven through the Xeno-Band's own Polestar ({@code xenoform.forms.Polestar}) with a stand-in of the band's state
 * ({@link Own}), so the moves are the alien's to the letter; nothing of the band's charge is spent.</li>
 * <li><b>Grown</b>: with the gold over the shoulder they are Lodestar's (Great Pull, Shock Repel, Triple Lift, Bastion Field), and C
 * is the pole ({@link #ultimate}). Pin and Ride stay Polestar's.</li>
 * <li><b>Solmeri lodestones</b> fight with it as a player would ({@link #npc}): armoured foes pulled in and thrown back, iron torn out
 * of walls and thrown (only where mobs may grief), arrows turned round; grown, the pole too.</li>
 * </ul>
 * Everything is let go (blocks back into the world, the pinned freed) when the Xeno-Band goes on, at death, on leaving, when the
 * gold reaches the shoulder, and when the server stops.
 */
public final class Lodestones {
	/** Dark red, as the bands. */
	public static final int COLOR = 0xB22A24;
	// ---- the Solmeri's own ----
	/** Out of this many of their fight steps, one is a try at a move; how long each waits after (ticks). */
	static final int NPC_EVERY = 12, NPC_PULL_WAIT = 60, NPC_REPEL_WAIT = 100, NPC_THROW_WAIT = 80, NPC_POLE_WAIT = 600;
	/** Nearer than this, a foe is thrown back rather than pulled; how far they look for iron in a wall. */
	static final double NPC_CLOSE = 4.0, NPC_IRON_LOOK = 6.0;
	/** Their pole: how long it drags (ticks, shorter than a player's), then the fling. */
	static final int NPC_POLE_TICKS = 50;
	/** How long after their last fight step their field still turns arrows (ticks). */
	static final int NPC_FIELD_TICKS = 40;

	/** A player's stand-ins of the band's state: Polestar's, and Lodestar's once grown; and whether they were grown last time. */
	private static final class Own {
		final XenoformPower.Live pole = new XenoformPower.Live();
		final XenoformPower.Live star = new XenoformPower.Live();
		boolean grown;
	}

	/** One of the Solmeri's: when each move is next ready, when their field ends, the pole and whom it holds. */
	private static final class Npc {
		long pull, repel, toss, pole;
		long fieldUntil, poleUntil;
		final List<LivingEntity> caught = new ArrayList<>();
	}

	private static final Map<UUID, Own> OWN = new HashMap<>();
	private static final Map<Mob, Npc> NPCS = new WeakHashMap<>();

	private Lodestones() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Lodestones::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Own own = OWN.remove(handler.player.getUUID());
			if (own != null) {
				exit(handler.player, own);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OWN.clear();
			NPCS.clear();
		});
	}

	/** Whether {@code e} was born a lodestone. Works on both sides. */
	public static boolean is(@Nullable Entity e) {
		return e != null && SolmereArms.lodestone(e);
	}

	/** Whether {@code player} has the moves now: a lodestone with the Gravitas moves ({@link GravitasKit#has}). */
	public static boolean has(Player player) {
		return GravitasKit.has(player) && is(player);
	}

	/** Whether {@code player}'s are Lodestar's: the gold over the shoulder. Works on both sides. */
	public static boolean grown(Player player) {
		return has(player) && GravitasKit.reach(player) >= 4;
	}

	private static Polestar polestar() {
		return (Polestar)XenoForms.POLESTAR;
	}

	private static XenoUltimate lodestar() {
		return polestar().evolved();
	}

	/** The name {@code move} goes by for {@code player} now (Lodestar's, grown). */
	public static Component name(@Nullable Player player, LodeMove move) {
		boolean grown = player != null && grown(player) && !move.staysPolestar();
		return Component.translatable("gravitas.jaymospowers." + move.id() + (grown ? ".grown" : ""));
	}

	// ---- players ----------------------------------------------------------------------------------------------------

	private static Own own(ServerPlayer player) {
		Own own = OWN.computeIfAbsent(player.getUUID(), id -> new Own());
		boolean grown = grown(player);
		if (own.grown != grown) {
			// the gold reached the shoulder (or fell back): what the old kit held is let go
			exit(player, own);
			own.grown = grown;
		}
		return own;
	}

	/** The stand-in that holds {@code move}'s cooldown for {@code player}. */
	private static XenoformPower.Live live(Own own, LodeMove move) {
		return own.grown && !move.staysPolestar() ? own.star : own.pole;
	}

	/** Ticks till {@code player}'s {@code move} can be used again (0: now). */
	static long waiting(ServerPlayer player, LodeMove move) {
		XenoformPower.Live live = live(own(player), move);
		return Math.max(0L, live.cooldownUntil[move.key.ordinal()] - player.level().getGameTime());
	}

	/** {@code player} pressed ({@code down}) or let go of the key {@code move} sits on. Whether it was thrown. */
	static boolean key(ServerPlayer player, LodeMove move, boolean down) {
		Own own = own(player);
		XenoformPower.Live live = live(own, move);
		int slot = move.key.ordinal();
		long had = live.cooldownUntil[slot];
		if (move.held) {
			if (!down && !live.field) {
				return false;
			}
			if (live == own.star) {
				lodestar().onKey(player, live, PowerKey.ABILITY_4, down);
			} else {
				polestar().act(player, live, PowerKey.ABILITY_4, down, false);
			}
			return down && live.field;
		}
		if (!down) {
			return false;
		}
		if (live == own.star) {
			lodestar().onKey(player, live, move.key, true);
		} else {
			polestar().act(player, live, move.key, true, move.sneak);
		}
		return live.cooldownUntil[slot] != had;
	}

	/** C, for one with the blood: the pole, once grown. */
	public static void ultimate(ServerPlayer player, boolean down) {
		if (!down || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (!has(player)) {
			return;
		}
		if (!grown(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.lodestone.pole_waits").withStyle(ChatFormatting.GRAY));
			return;
		}
		lodestar().onBigMove(player, own(player).star);
	}

	/** Lets go of everything {@code player}'s kit holds. */
	private static void exit(ServerPlayer player, Own own) {
		polestar().onExit(player, own.pole);
		lodestar().onExit(player, own.star);
		own.pole.field = false;
		own.star.field = false;
	}

	/** (/unlockall, a death) Everything held let go, and ready again. */
	public static void reset(ServerPlayer player) {
		Own own = OWN.remove(player.getUUID());
		if (own != null) {
			exit(player, own);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!OWN.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Own>> it = OWN.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Own> entry = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player == null) {
					it.remove();
					continue;
				}
				Own own = entry.getValue();
				if (!player.isAlive() || player.isSpectator() || !has(player)) {
					// dead, or the band went on: everything is let go
					exit(player, own);
					it.remove();
					continue;
				}
				if (own.grown != grown(player)) {
					exit(player, own);
					own.grown = !own.grown;
				}
				polestar().tick(player, own.pole);
				if (own.grown) {
					lodestar().tick(player, own.star);
				}
			}
		}
		if (!NPCS.isEmpty()) {
			npcTick();
		}
	}

	// ---- the Solmeri's own ------------------------------------------------------------------------------------------

	/** Whether {@code target} is someone {@code mob}'s iron moves may touch: not a fellow Solmeri, an ally or a creative player. */
	private static boolean fair(Mob mob, LivingEntity target) {
		return target != mob && target.isAlive() && !target.isSpectator() && !(target instanceof ArmorStand)
			&& !(target instanceof Player p && p.isCreative()) && !mob.isAlliedTo(target) && (!Solmeri.is(target) || mob.getTarget() == target);
	}

	private static Npc npcOf(Mob mob) {
		return NPCS.computeIfAbsent(mob, m -> new Npc());
	}

	/**
	 * One step of a Solmeri lodestone's fight with {@code foe} (from {@code Solmeri.fight}): their field turns arrows while it lasts,
	 * and now and then a pull, a throw back, a block of iron torn out and thrown, or (grown) the pole.
	 */
	public static void npc(ServerLevel level, Mob mob, LivingEntity foe) {
		if (!is(mob) || !foe.isAlive()) {
			return;
		}
		Npc npc = npcOf(mob);
		long now = level.getGameTime();
		npc.fieldUntil = now + NPC_FIELD_TICKS;
		if (npc.poleUntil > 0L || mob.getRandom().nextInt(NPC_EVERY) != 0) {
			return;
		}
		boolean grown = SolmereArms.reach(mob) >= 4;
		double gap = mob.distanceTo(foe);
		int iron = Polestar.iron(foe);
		if (grown && now >= npc.pole && ironAround(mob, Lodestar.POLE_RADIUS) >= 2) {
			npc.poleUntil = now + NPC_POLE_TICKS;
			npc.pole = now + NPC_POLE_WAIT;
			npc.caught.clear();
			fx(level, mob.position(), Lodestar.POLE_RADIUS * 0.5, 40);
			sound(level, mob, SoundEvents.LODESTONE_COMPASS_LOCK, 1.6F, 0.4F);
			sound(level, mob, SoundEvents.BEACON_ACTIVATE, 1.0F, 1.6F);
			Shakes.around(level, mob.position(), Lodestar.POLE_SHAKE_RANGE, Lodestar.POLE_SHAKE);
			return;
		}
		if (iron > 0 && gap <= NPC_CLOSE && now >= npc.repel) {
			repel(level, mob, grown);
			npc.repel = now + NPC_REPEL_WAIT;
		} else if (iron > 0 && gap > NPC_CLOSE && now >= npc.pull && mob.hasLineOfSight(foe)
			&& gap <= (grown ? Lodestar.PULL_REACH : Polestar.PULL_REACH)) {
			pull(level, mob, foe, iron, grown);
			npc.pull = now + NPC_PULL_WAIT;
		} else if (now >= npc.toss && gap > NPC_CLOSE && level.getGameRules().get(GameRules.MOB_GRIEFING) && toss(level, mob, foe, grown)) {
			npc.toss = now + NPC_THROW_WAIT;
		}
	}

	private static int ironAround(Mob mob, double radius) {
		int n = 0;
		for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(radius), e -> fair(mob, e))) {
			if (Polestar.iron(e) > 0) {
				n++;
			}
		}
		return n;
	}

	private static void push(LivingEntity e, Vec3 by) {
		e.setDeltaMovement(e.getDeltaMovement().add(by));
		e.syncVelocity = true;
		if (e instanceof ServerPlayer player) {
			player.needsSync = true;
		}
	}

	/** Pull: an armoured foe dragged in, harder the more iron. */
	private static void pull(ServerLevel level, Mob mob, LivingEntity foe, int iron, boolean grown) {
		double strength = grown ? Math.min(Lodestar.PULL_MAX, Lodestar.PULL_BASE + Lodestar.PULL_PER_PIECE * iron) : Polestar.PULL_BASE + Polestar.PULL_PER_PIECE * iron;
		Vec3 way = mob.getEyePosition().subtract(foe.getBoundingBox().getCenter()).normalize().scale(strength);
		push(foe, new Vec3(way.x, 0.25, way.z));
		mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		beam(level, mob.getEyePosition().subtract(0.0, 0.3, 0.0), foe.getBoundingBox().getCenter());
		sound(level, mob, SoundEvents.LODESTONE_COMPASS_LOCK, 1.0F, 1.2F);
	}

	/** Repel: everything iron round them hurt by its iron and thrown back; arrows in the air turn round. */
	private static void repel(ServerLevel level, Mob mob, boolean grown) {
		double radius = grown ? Lodestar.REPEL_RADIUS : Polestar.REPEL_RADIUS;
		float perPiece = grown ? Lodestar.REPEL_PER_PIECE_DAMAGE : Polestar.REPEL_PER_PIECE_DAMAGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(radius),
			e -> fair(mob, e) && e.distanceToSqr(mob) <= radius * radius)) {
			int n = Polestar.iron(e);
			if (n == 0) {
				continue;
			}
			e.hurtServer(level, level.damageSources().mobAttack(mob), n * perPiece);
			Vec3 out = e.position().subtract(mob.position()).horizontal();
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : out.normalize();
			double shove = grown ? Lodestar.REPEL_BASE + Lodestar.REPEL_PER_PIECE * n : Polestar.REPEL_BASE + Polestar.REPEL_PER_PIECE * n;
			push(e, out.scale(shove).add(0.0, 0.4, 0.0));
		}
		for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, mob.getBoundingBox().inflate(radius), a -> a.getOwner() != mob)) {
			turn(level, mob, arrow, grown ? Lodestar.FIELD_RETURN : Polestar.FIELD_RETURN);
		}
		fx(level, mob.position(), radius * 0.5, 24);
		fx(level, mob.position(), radius * 0.9, 32);
		sound(level, mob, SoundEvents.IRON_GOLEM_REPAIR, 1.2F, 0.6F);
		Shakes.around(level, mob.position(), 8.0, 0.3F);
	}

	/** Lift and throw: a block of iron near them torn out of the world and thrown at the foe. Whether there was one. */
	private static boolean toss(ServerLevel level, Mob mob, LivingEntity foe, boolean grown) {
		BlockPos found = null;
		double best = Double.MAX_VALUE;
		BlockPos at = mob.blockPosition();
		int r = (int)NPC_IRON_LOOK;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, r, r))) {
			if (Polestar.liftable(level.getBlockState(pos))) {
				double d = pos.distSqr(at);
				if (d < best) {
					best = d;
					found = pos.immutable();
				}
			}
		}
		if (found == null) {
			return false;
		}
		BlockState state = level.getBlockState(found);
		level.removeBlock(found, false);
		beam(level, Vec3.atCenterOf(found), mob.getEyePosition().add(0.0, 0.8, 0.0));
		sound(level, mob, SoundEvents.CHAIN_BREAK, 1.0F, 0.6F);
		BlockPos over = BlockPos.containing(mob.getX(), mob.getEyeY() + 1.0, mob.getZ());
		if (!level.getBlockState(over).isAir()) {
			over = found;
		}
		FallingBlockEntity block = FallingBlockEntity.fall(level, over, state);
		float damage = grown ? Lodestar.THROW_DAMAGE : Polestar.THROW_DAMAGE;
		block.setHurtsEntities(damage, grown ? (int)Lodestar.THROW_MAX : Polestar.THROW_MAX);
		Vec3 to = foe.getBoundingBox().getCenter().subtract(Vec3.atCenterOf(over));
		double speed = grown ? Lodestar.THROW_SPEED : Polestar.THROW_SPEED;
		block.setDeltaMovement(to.normalize().scale(speed).add(0.0, 0.1 + to.horizontalDistance() * 0.01, 0.0));
		block.syncVelocity = true;
		mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		sound(level, mob, SoundEvents.ANVIL_LAND, 0.6F, 1.6F);
		return true;
	}

	/** An arrow turns round and flies back at whoever shot it, now theirs. */
	private static void turn(ServerLevel level, Mob mob, AbstractArrow arrow, double speed) {
		Vec3 v = arrow.getDeltaMovement();
		Entity shooter = arrow.getOwner();
		Vec3 back = shooter != null && shooter != mob ? shooter.getBoundingBox().getCenter().subtract(arrow.position()).normalize().scale(Math.max(0.8, v.length()) * speed)
			: v.scale(-speed);
		arrow.setOwner(mob);
		arrow.setDeltaMovement(back);
		arrow.syncVelocity = true;
		level.sendParticles(MagicFx.CRACKLE, arrow.getX(), arrow.getY(), arrow.getZ(), 4, 0.1, 0.1, 0.1, 0.05);
	}

	/** Every tick: the Solmeri lodestones' fields turn arrows, and their poles drag and fling. */
	private static void npcTick() {
		for (Iterator<Map.Entry<Mob, Npc>> it = NPCS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Npc> entry = it.next();
			Mob mob = entry.getKey();
			Npc npc = entry.getValue();
			if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			boolean grown = SolmereArms.reach(mob) >= 4;
			if (now < npc.fieldUntil) {
				double radius = grown ? Lodestar.FIELD_RADIUS : Polestar.FIELD_RADIUS;
				for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, mob.getBoundingBox().inflate(radius),
					a -> a.getOwner() != mob && a.getDeltaMovement().lengthSqr() > 0.04 && mob.position().subtract(a.position()).dot(a.getDeltaMovement()) > 0.0)) {
					turn(level, mob, arrow, grown ? Lodestar.FIELD_RETURN : Polestar.FIELD_RETURN);
					sound(level, mob, SoundEvents.CHAIN_BREAK, 0.6F, 1.6F);
				}
			}
			if (npc.poleUntil > 0L) {
				pole(level, mob, npc, now);
			} else if (now >= npc.fieldUntil && now >= npc.pull && now >= npc.repel && now >= npc.toss && now >= npc.pole) {
				it.remove();
			}
		}
	}

	/** Their pole: every armoured one about dragged in and held, then all thrown out. */
	private static void pole(ServerLevel level, Mob mob, Npc npc, long now) {
		double radius = Lodestar.POLE_RADIUS;
		if (now >= npc.poleUntil) {
			for (LivingEntity e : npc.caught) {
				if (!e.isAlive() || e.isRemoved() || e.level() != level) {
					continue;
				}
				int n = Polestar.iron(e);
				Vec3 out = e.position().subtract(mob.position()).horizontal();
				out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : out.normalize();
				push(e, out.scale(Lodestar.FLING_OUT).add(0.0, Lodestar.FLING_UP, 0.0));
				e.hurtServer(level, level.damageSources().mobAttack(mob), Lodestar.FLING_DAMAGE * Math.max(1, n));
			}
			npc.caught.clear();
			npc.poleUntil = 0L;
			fx(level, mob.position(), radius * 0.6, 48);
			sound(level, mob, SoundEvents.ANVIL_LAND, 1.2F, 0.5F);
			Shakes.around(level, mob.position(), Lodestar.POLE_SHAKE_RANGE, Lodestar.POLE_SHAKE);
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(radius),
			e -> fair(mob, e) && e.distanceToSqr(mob) <= radius * radius && Polestar.iron(e) > 0)) {
			if (!npc.caught.contains(e)) {
				if (npc.caught.size() >= Lodestar.POLE_MAX) {
					continue;
				}
				npc.caught.add(e);
			}
			Vec3 to = mob.getBoundingBox().getCenter().subtract(e.getBoundingBox().getCenter());
			double d = to.length();
			if (d > 1.6) {
				push(e, to.normalize().scale(Math.min(Lodestar.POLE_SPEED, d * 0.25)).subtract(e.getDeltaMovement().scale(0.6)));
			} else {
				e.setDeltaMovement(Vec3.ZERO);
				e.syncVelocity = true;
			}
			e.resetFallDistance();
			if (now % 3 == 0) {
				beam(level, mob.getBoundingBox().getCenter(), e.getBoundingBox().getCenter());
			}
		}
		if (now % 6 == 0) {
			fx(level, mob.position().add(0.0, 0.8, 0.0), 2.0, 12);
		}
	}

	// ---- effects ----------------------------------------------------------------------------------------------------

	private static void sound(ServerLevel level, Entity at, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
	}

	private static void sound(ServerLevel level, Entity at, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float volume, float pitch) {
		sound(level, at, sound.value(), volume, pitch);
	}

	/** A ring of sparks round {@code at}. */
	private static void fx(ServerLevel level, Vec3 at, double radius, int count) {
		for (int i = 0; i < count; i++) {
			double a = Math.PI * 2.0 * i / count;
			level.sendParticles(MagicFx.CRACKLE, at.x + Math.cos(a) * radius, at.y + 0.2, at.z + Math.sin(a) * radius, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** A line of sparks from {@code from} to {@code to}. */
	private static void beam(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		int n = Math.max(2, (int)(step.length() * 1.5));
		for (int i = 0; i <= n; i++) {
			Vec3 p = from.add(step.scale(i / (double)n));
			level.sendParticles(MagicFx.CRACKLE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
	}
}
