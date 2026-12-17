package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.strings.Steer;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.stamina.Feathers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come pick m1 (2026-12-17): <b>the master strike</b>. "Raise your guard on the incoming line early in its
 * wind-up, then strike from the opposite side key: an automatic counter only a perfect parry stops." Taught per weapon kind
 * ({@link WeaponKind}) by a school master after you beat them three times with real weapons (Kingdoms' duels); masters and
 * veterans use it too; a tight window; it costs feathers.
 * <ul>
 * <li><b>Setting it up</b> ({@link #raised}): a white blow coming at you ({@link #coming}), your weapon guard raised in the
 * first {@link #EARLY_SHARE} of its wind-up (and not later than {@link #LEAST_LEFT} ticks before it lands), on the line
 * it's coming on, with a weapon of a kind you've been taught. Reds and yellows can't be met this way.</li>
 * <li><b>Striking</b> ({@link #clicked}): before the blow lands, a blow steered by the key opposite its line: a high blow
 * answered with S, a low one with W, a middle one with A or D. It costs {@link #COST} feathers. Their blow is turned (it
 * lands on nothing) and yours lands at once, {@link #DAMAGE}x and staggering them {@link #STAGGER} ticks, unless they
 * meet it with a perfect parry: a player whose guard came up inside the perfect window, or an NPC by its
 * {@link #STOPPERS} chance.</li>
 * <li><b>NPCs</b> ({@link #npcCatches}): a school master or veteran (Kingdoms' {@link #USERS}) may meet a player's string
 * blow with one: the blow is turned and their counter comes {@link #NPC_COUNTER} ticks later, told as a blow coming at
 * you. Only a perfect parry stops it: a block or a plain parry doesn't.</li>
 * </ul>
 */
public final class MasterStrike {
	/** The guard must come up in this share of the blow's wind-up, and with at least this many ticks to spare. */
	static final double EARLY_SHARE = 0.45;
	static final int LEAST_LEFT = 3;
	/** Feathers it costs, the counter's damage (x the striker's), and the stagger it leaves. */
	static final int COST = 4, STAGGER = 24;
	static final float DAMAGE = 1.5F;
	/** An NPC's counter lands this long after it turned your blow (ticks); one NPC tries one this seldom (ticks). */
	static final int NPC_COUNTER = 7, NPC_AGAIN = 100;
	/** A turned blow lands on nothing for this long past when it was due (ticks). */
	static final int TURN_SLACK = 6;

	/** The weapon kinds a player has been taught it with ({@link WeaponKind} names). Saved, kept through death. */
	public static final AttachmentType<List<String>> KNOWN = AttachmentRegistry.create(JaymosPowers.id("master_strikes"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** (Kingdoms) How likely {@code npc} is to meet a player's blow with a master strike (0: never): masters and veterans. */
	public static final List<ToDoubleFunction<LivingEntity>> USERS = new CopyOnWriteArrayList<>();
	/** (Kingdoms) Whether {@code npc} meets a player's master strike with a perfect parry, rolled once a strike. */
	public static final List<BiPredicate<LivingEntity, ServerPlayer>> STOPPERS = new CopyOnWriteArrayList<>();

	/** A blow told coming at a player: whose, when told, when it lands, its line ({@link IncomingBlows#NO_LINE}: not told). */
	private record Coming(UUID attacker, long at, long landsAt, int line, boolean white) {
	}

	/** Set up against {@code attacker}'s blow: strike with {@code key} before {@code until}. */
	private record Armed(UUID attacker, long until, int line) {
	}

	/** A blow turned: {@code attacker}'s on {@code victim} lands on nothing until {@code until}. */
	private record Turned(UUID attacker, UUID victim, long until) {
	}

	/** An NPC's counter on its way: from {@code npc} at {@code player}, landing at {@code at}. */
	private record Counter(LivingEntity npc, UUID player, long at) {
	}

	/**
	 * Client → server: a click with the weapon guard up (the string ignores clicks while it's up), and the movement key held
	 * ({@link Steer}): a master strike, if one is set up.
	 */
	public record Click(int steer) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Click> TYPE = new Type<>(JaymosPowers.id("master_strike"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Click> CODEC = net.minecraft.network.codec.StreamCodec.composite(
			net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Click::steer, Click::new);

		@Override
		public Type<Click> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Coming> COMING = new HashMap<>();
	private static final Map<UUID, Armed> ARMED = new HashMap<>();
	private static final List<Turned> TURNED = new ArrayList<>();
	private static final List<Counter> COUNTERS = new ArrayList<>();
	private static final Map<UUID, Long> NPC_TRIED = new HashMap<>();

	private MasterStrike() {
	}

	public static void init() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Click.TYPE, Click.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Click.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (player.isAlive() && !player.isSpectator() && CombatStance.on(player) && Steer.key(payload.steer())) {
				clicked(player, payload.steer());
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !turned(entity, source.getEntity()));
		ServerTickEvents.END_SERVER_TICK.register(MasterStrike::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			COMING.remove(handler.player.getUUID());
			ARMED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			COMING.clear();
			ARMED.clear();
			TURNED.clear();
			COUNTERS.clear();
			NPC_TRIED.clear();
		});
	}

	// ---- who knows it ----------------------------------------------------------------------------------------------------

	/** Whether {@code player} has been taught the master strike with {@code kind}. */
	public static boolean knows(Player player, @Nullable WeaponKind kind) {
		return kind != null && player.getAttachedOrElse(KNOWN, List.of()).contains(kind.name());
	}

	/** The weapon kind in {@code player}'s hand, by name, or "" (public for Kingdoms' duels: what a win was won with). */
	public static String heldKind(Player player) {
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		return kind == null ? "" : kind.name();
	}

	/** {@code player} is taught the master strike with {@code kind} (a {@link WeaponKind} name; public for Kingdoms). False if they knew it or it's no kind. */
	public static boolean teach(ServerPlayer player, String kind) {
		WeaponKind k;
		try {
			k = WeaponKind.valueOf(kind);
		} catch (IllegalArgumentException e) {
			return false;
		}
		List<String> known = new ArrayList<>(player.getAttachedOrElse(KNOWN, List.of()));
		if (known.contains(k.name())) {
			return false;
		}
		known.add(k.name());
		player.setAttached(KNOWN, known);
		// (a hint, on the top-right card: how it's done)
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.master_strike.taught", Component.translatable(k.key()))
			.withStyle(ChatFormatting.WHITE));
		return true;
	}

	// ---- a player's master strike ------------------------------------------------------------------------------------------

	/** ({@link IncomingBlows}) A blow from {@code attacker} lands on {@code player} in {@code ticks}. */
	static void coming(ServerPlayer player, LivingEntity attacker, int ticks, int line, boolean heavy, boolean yellow) {
		if (!knowsAny(player)) {
			return;
		}
		long now = player.level().getGameTime();
		COMING.put(player.getUUID(), new Coming(attacker.getUUID(), now, now + ticks, line, !heavy && !yellow));
	}

	/** (From {@link IncomingBlows#turned}) the blow {@code attacker} has coming at {@code player} was a feint: it comes on {@code line} now. */
	static void turned(ServerPlayer player, LivingEntity attacker, int line) {
		Coming c = COMING.get(player.getUUID());
		if (c != null && c.attacker().equals(attacker.getUUID())) {
			COMING.put(player.getUUID(), new Coming(c.attacker(), c.at(), c.landsAt(), line, c.white()));
		}
	}

	private static boolean knowsAny(Player player) {
		List<String> known = player.getAttached(KNOWN);
		return known != null && !known.isEmpty();
	}

	/** ({@link Guard}) {@code player}'s guard came up: early enough, on the line, it sets up a master strike. */
	static void raised(ServerPlayer player) {
		if (COMING.isEmpty()) {
			return;
		}
		Coming c = COMING.remove(player.getUUID());
		if (c == null || !c.white() || !knows(player, WeaponKind.of(player.getMainHandItem()))) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		long windup = Math.max(1L, c.landsAt() - c.at());
		if (now - c.at() > Math.round(windup * EARLY_SHARE) || c.landsAt() - now < LEAST_LEFT) {
			return;
		}
		if (!(level.getEntity(c.attacker()) instanceof LivingEntity attacker)) {
			return;
		}
		Integer aimed = GuardStances.aimed(attacker);
		int line = aimed != null ? aimed : c.line() != IncomingBlows.NO_LINE ? c.line() : GuardStances.MID;
		if (GuardStances.stance(player) != line) {
			return;
		}
		ARMED.put(player.getUUID(), new Armed(c.attacker(), c.landsAt(), line));
	}

	/**
	 * ({@code StringEngine}) {@code player} clicked to strike, steered by {@code steer}: with a master strike set up and the
	 * key opposite the blow's line, the strike goes instead of a string blow (true: the click is spent).
	 */
	public static boolean clicked(ServerPlayer player, int steer) {
		if (ARMED.isEmpty()) {
			return false;
		}
		Armed armed = ARMED.get(player.getUUID());
		ServerLevel level = player.level();
		if (armed == null || level.getGameTime() > armed.until()) {
			return false;
		}
		if (!opposite(armed.line(), steer)) {
			return false;
		}
		ARMED.remove(player.getUUID());
		if (!(level.getEntity(armed.attacker()) instanceof LivingEntity attacker) || !attacker.isAlive()
			|| !Feathers.canSpend(player, COST)) {
			return false;
		}
		Feathers.spend(player, COST);
		strike(level, player, attacker, armed.until());
		return true;
	}

	/** The key that answers a blow on {@code line}: S a high one, W a low one, A or D a middle one. */
	static boolean opposite(int line, int steer) {
		if (line == GuardStances.HIGH) {
			return steer == Steer.S;
		}
		if (line == GuardStances.LOW) {
			return steer == Steer.W;
		}
		return steer == Steer.A || steer == Steer.D;
	}

	/** {@code player}'s master strike on {@code attacker}: their blow turned, yours in, unless a perfect parry meets it. */
	private static void strike(ServerLevel level, ServerPlayer player, LivingEntity attacker, long due) {
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		TURNED.add(new Turned(attacker.getUUID(), player.getUUID(), due + TURN_SLACK));
		Vec3 at = attacker.getBoundingBox().getCenter();
		ClashFx.sparks(level, at, null, ClashFx.PARRY_SPARKS, ClashFx.BLOCK_SCALE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 1.5F);
		if (stops(attacker, player)) {
			// met with a perfect parry: the strike is spent, the two blades ring off each other
			level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 1.8F);
			if (attacker instanceof ServerPlayer defender) {
				Guard.cue(defender, player, true);
			}
			return;
		}
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * DAMAGE;
		if (attacker instanceof Player defender) {
			// (only a perfect parry stops it: any other guard is knocked aside)
			defender.stopUsingItem();
		}
		attacker.setInvulnerableTime(0);
		if (attacker.hurtServer(level, player.damageSources().playerAttack(player), damage)) {
			DarktideStatus.stun(attacker, STAGGER);
			CritCue.cue(level, at, player);
			level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 14, 0.3, 0.4, 0.3, 0.4);
			level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.7F);
		}
	}

	/** Whether {@code target} meets {@code striker}'s master strike with a perfect parry. */
	private static boolean stops(LivingEntity target, LivingEntity striker) {
		if (target instanceof ServerPlayer defender) {
			return perfectlyUp(defender);
		}
		if (striker instanceof ServerPlayer player) {
			for (BiPredicate<LivingEntity, ServerPlayer> stopper : STOPPERS) {
				if (stopper.test(target, player)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code player}'s weapon guard is up inside the perfect-parry window just now. */
	private static boolean perfectlyUp(ServerPlayer player) {
		return Guard.raised(player) && player.getTicksUsingItem() <= Guard.PERFECT_TICKS[PassiveBlocks.keenTiming(player)];
	}

	private static boolean turned(LivingEntity victim, net.minecraft.world.entity.@Nullable Entity by) {
		if (TURNED.isEmpty() || by == null) {
			return false;
		}
		long now = victim.level().getGameTime();
		for (Turned t : TURNED) {
			if (t.victim().equals(victim.getUUID()) && t.attacker().equals(by.getUUID()) && now <= t.until()) {
				return true;
			}
		}
		return false;
	}

	// ---- an NPC's master strike ----------------------------------------------------------------------------------------------

	/**
	 * ({@code StringEngine}) {@code player}'s string blow is about to land on {@code target}: a master or veteran may meet it
	 * with a master strike (true: the blow is turned, and their counter is on its way).
	 */
	public static boolean npcCatches(ServerPlayer player, LivingEntity target, boolean heavy) {
		if (USERS.isEmpty() || heavy || !(target instanceof Mob mob) || !mob.isAlive() || DarktideStatus.stunned(mob)) {
			return false;
		}
		double chance = 0.0;
		for (ToDoubleFunction<LivingEntity> user : USERS) {
			chance = Math.max(chance, user.applyAsDouble(mob));
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = NPC_TRIED.get(mob.getUUID());
		if (chance <= 0.0 || last != null && now - last < NPC_AGAIN) {
			return false;
		}
		NPC_TRIED.put(mob.getUUID(), now);
		if (mob.getRandom().nextDouble() >= chance) {
			return false;
		}
		mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		mob.getLookControl().setLookAt(player);
		Vec3 at = player.getEyePosition().add(mob.getEyePosition()).scale(0.5);
		ClashFx.sparks(level, at, null, ClashFx.PARRY_SPARKS, ClashFx.BLOCK_SCALE);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 0.9F, 1.5F);
		// the counter, told as a blow coming at you: only a perfect parry stops it
		IncomingBlows.aimed(mob, player, NPC_COUNTER, false);
		COUNTERS.add(new Counter(mob, player.getUUID(), now + NPC_COUNTER));
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!TURNED.isEmpty() || !COUNTERS.isEmpty() || !NPC_TRIED.isEmpty() && server.getTickCount() % 200 == 0) {
			long now = server.overworld().getGameTime();
			TURNED.removeIf(t -> now > t.until());
			if (server.getTickCount() % 200 == 0) {
				NPC_TRIED.values().removeIf(at -> now - at > NPC_AGAIN);
			}
		}
		if (!ARMED.isEmpty() && server.getTickCount() % 20 == 0) {
			long now = server.overworld().getGameTime();
			ARMED.values().removeIf(a -> now > a.until());
			COMING.values().removeIf(c -> now > c.landsAt());
		}
		if (COUNTERS.isEmpty()) {
			return;
		}
		Iterator<Counter> it = new ArrayList<>(COUNTERS).iterator();
		while (it.hasNext()) {
			Counter c = it.next();
			if (!(c.npc().level() instanceof ServerLevel level) || level.getGameTime() < c.at()) {
				continue;
			}
			COUNTERS.remove(c);
			ServerPlayer player = server.getPlayerList().getPlayer(c.player());
			LivingEntity npc = c.npc();
			if (player == null || !npc.isAlive() || player.level() != level || npc.distanceTo(player) > 5.0) {
				continue;
			}
			if (perfectlyUp(player)) {
				Guard.cue(player, npc, true);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 1.8F);
				continue;
			}
			float damage = (float) (npc.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? npc.getAttributeValue(Attributes.ATTACK_DAMAGE) : 3.0) * DAMAGE;
			// (only a perfect parry stops it: a block or a late parry is knocked aside)
			player.stopUsingItem();
			player.setInvulnerableTime(0);
			if (player.hurtServer(level, level.damageSources().mobAttack(npc), damage)) {
				DarktideStatus.stun(player, STAGGER / 2);
				CritCue.cue(level, player.getBoundingBox().getCenter());
			}
		}
	}
}
