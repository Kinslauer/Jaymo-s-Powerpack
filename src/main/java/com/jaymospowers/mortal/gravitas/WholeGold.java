package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.power.web.StarHost;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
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

/**
 * All of It, the Solmeri's ultimate (Andy's picks, 2026-12-29: "they need an ultimate ability equivalent"), on C: for
 * {@link #TICKS} the gold covers the whole body (Kingdoms' {@code GravitasPlayers.whole}), every move hits at its full strength
 * ({@link GravitasKit#strength}), charged punches are drawn twice as fast and nothing throws them back. C again puts what is left
 * into one last punch where they aim ({@link #last}), the harder the more was left. Then their arms are bare for a minute.
 * <p>
 * It is their ninth and last: once all eight moves are theirs and the gold is over the shoulder it wakes in a fight as they did
 * ({@link Waking}). A lodestone keeps the pole on a tap of C, and has this by holding it ({@link #HOLD}).
 * <p>
 * Solmere's ruler has it too, once in a fight, below half their health ({@link #npc}): they stand with their arms alight for
 * {@link #NPC_GLOWS} first, so whoever fights them sees it coming, and their arms are bare after it as anyone's.
 */
public final class WholeGold {
	/** What the key by the crosshair is told it is ({@link Waking.Moment}), and the slot that stands for C. */
	public static final String ID = "whole_gold";
	public static final int SLOT = 8;
	/** How long it lasts (ticks); a lodestone's C held this long is it, let go before that the pole. */
	public static final int TICKS = 300;
	static final int HOLD = 8;
	/** The last punch's harm (half hearts): with all of it left, and with next to nothing (an ordinary full punch's). */
	static final float LAST_MOST = 90.0F, LAST_LEAST = GravitasActs.BASE * ChargedPunch.FULL_HARM;
	/** The ruler's: how long their arms glow first, how little is left (ticks) when they throw the last punch at a foe this near, how long after a fight it can come again. */
	static final int NPC_GLOWS = 50, NPC_LAST = 60, NPC_AGAIN = 1200;
	static final double NPC_LAST_NEAR = 6.0;
	/** How long the arms are bare after it (ticks; Kingdoms counts a player's own). */
	static final int BARE = 1200;
	private static final Identifier FIRM = JaymosPowers.id("whole_gold_firm");
	/** Where the gold has to reach before it wakes: over the shoulder. */
	private static final int SHOULDER = 4;

	/** On a player: it has woken in them (kept through death). */
	public static final AttachmentType<Boolean> WOKE = AttachmentRegistry.create(JaymosPowers.id("gravitas_whole_gold"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** A lodestone's C, down since when (game time). */
	private static final Map<UUID, Long> HELD = new HashMap<>();

	/** One of the Solmeri's own: their last fighting step, when their arms began to glow, till when the gold covers them and till when they are bare (game times; 0: not yet). */
	private static final class Npc {
		long fought, glows, golden, bare;
		/** When the light next runs up their arms. */
		long pulse;
	}

	private static final Map<Mob, Npc> NPCS = new WeakHashMap<>();

	private WholeGold() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(WholeGold::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			NPCS.clear();
		});
	}

	// ---- either side --------------------------------------------------------------------------------------------------

	/** Whether {@code player} has it: it has woken, and the moves are theirs now. */
	public static boolean has(Player player) {
		return (player.getAttachedOrElse(WOKE, false) || StarHost.lent(player)) && GravitasKit.has(player);
	}

	/** Whether {@code player} has earned it, and it only waits for its moment. */
	public static boolean waking(Player player) {
		return !player.getAttachedOrElse(WOKE, false) && !StarHost.lent(player) && GravitasKit.has(player) && GravitasKit.nextAny(player) == null && GravitasKit.reach(player) >= SHOULDER;
	}

	/** Whether the gold covers {@code e}'s whole body now: a player's, or one of the Solmeri's. */
	public static boolean on(LivingEntity e) {
		return SolmereArms.golden(e);
	}

	public static Component name() {
		return Component.translatable("gravitas.jaymospowers." + ID);
	}

	// ---- the key ------------------------------------------------------------------------------------------------------

	/** C, for one with the blood: this, a lodestone's pole, or both (a tap and a hold). */
	public static void key(ServerPlayer player, boolean down) {
		// (the Reef's star is in them: Sneak and held, it's the star's own; tapped, whatever it was)
		if (StarHost.sunKey(player, down, () -> {
			ordinary(player, true);
			ordinary(player, false);
		})) {
			return;
		}
		ordinary(player, down);
	}

	private static void ordinary(ServerPlayer player, boolean down) {
		if (down && Waking.ultimate(player)) {
			return;
		}
		if (!has(player)) {
			Lodestones.ultimate(player, down);
		} else if (!Lodestones.has(player)) {
			if (down) {
				press(player);
			}
		} else if (down) {
			HELD.put(player.getUUID(), player.level().getGameTime());
		} else if (HELD.remove(player.getUUID()) != null) {
			Lodestones.ultimate(player, true);
		}
	}

	/** Called by Kingdoms (reflection): All of It picked on the heritage wheel. False if it hasn't woken in {@code player}: the ordinary one goes. */
	public static boolean wheel(ServerPlayer player) {
		if (!has(player)) {
			return false;
		}
		press(player);
		return true;
	}

	private static void press(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		if (on(player)) {
			last(player);
			return;
		}
		if (SolmereArms.failing(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.failing").withStyle(ChatFormatting.DARK_GREEN));
			return;
		}
		int wait = SolmereArms.wholeWait(player);
		if (wait > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortal.wait", name(), (wait + 19) / 20).withStyle(ChatFormatting.GRAY));
			return;
		}
		begin(player);
	}

	private static boolean begin(ServerPlayer player) {
		if (!SolmereArms.whole(player, TICKS)) {
			return false;
		}
		player.sendOverlayMessage(name().copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		shown(player.level(), player);
		return true;
	}

	/** The gold runs out over {@code who}: seen, heard and felt. */
	static void shown(ServerLevel level, LivingEntity who) {
		Vec3 at = who.position().add(0.0, who.getBbHeight() * 0.5, 0.0);
		AirFx.shockwave(level, who.position(), 5.0F);
		AirFx.blast(level, at, 2.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 1.3F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.7F, 1.2F);
		Shakes.around(level, at, 24.0, 0.9F);
	}

	/** What is left of it in one punch where {@code player} aims; it is spent as that lands. */
	private static void last(ServerPlayer player) {
		float left = Mth.clamp(SolmereArms.wholeLeft(player) / (float)TICKS, 0.0F, 1.0F);
		if (ChargedPunch.last(player.level(), player, harm(left))) {
			player.sendOverlayMessage(name().copy().withStyle(ChatFormatting.GOLD));
		}
	}

	/** How hard the last punch is with {@code left} (0 to 1) of the time still to go. */
	static float harm(float left) {
		return Mth.lerp(left, LAST_LEAST, LAST_MOST);
	}

	/** {@code user}'s last punch has gone: their arms are bare. */
	static void spent(LivingEntity user) {
		if (user instanceof ServerPlayer player) {
			SolmereArms.wholeSpent(player);
		} else if (user instanceof Mob mob && NPCS.get(mob) instanceof Npc npc && npc.golden > 0L) {
			npc.golden = mob.level().getGameTime();
		}
	}

	// ---- the ruler of Solmere -----------------------------------------------------------------------------------------

	/** On a fighting step of one of the Solmeri against {@code foe}: true while the ruler stands with their arms alight, or draws the last punch, and nothing else of theirs goes. */
	public static boolean npc(ServerLevel level, Mob mob, LivingEntity foe, int standing) {
		if (standing != Solmeri.RULER) {
			return false;
		}
		long now = level.getGameTime();
		Npc npc = NPCS.computeIfAbsent(mob, m -> new Npc());
		if (npc.glows > 0L && npc.golden == 0L && npc.bare == 0L && now - npc.fought > NPC_GLOWS || npc.bare > 0L && now >= npc.bare && now - npc.fought > NPC_AGAIN) {
			// (another fight, or this one broke off before it began)
			npc.glows = npc.golden = npc.bare = 0L;
		}
		npc.fought = now;
		if (npc.glows == 0L) {
			if (mob.getHealth() >= mob.getMaxHealth() * 0.5F || !mob.isAlive() || SolmereArms.failing(mob) || ChargedPunch.busy(mob)) {
				return false;
			}
			npc.glows = now;
			Vec3 at = mob.position();
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 2.0F, 0.6F);
		}
		if (npc.golden == 0L && npc.bare == 0L) {
			glow(level, mob, foe, npc, now);
			if (now - npc.glows >= NPC_GLOWS) {
				npc.golden = now + TICKS;
				SolmereArms.golden(mob, TICKS);
				firm(mob, true);
				shown(level, mob);
			}
			return true;
		}
		if (npc.golden > now && npc.golden - now <= NPC_LAST && mob.distanceTo(foe) <= NPC_LAST_NEAR && mob.hasLineOfSight(foe) && !ChargedPunch.busy(mob)) {
			mob.lookAt(foe, 180.0F, 180.0F);
			return ChargedPunch.last(level, mob, harm((npc.golden - now) / (float)TICKS));
		}
		return false;
	}

	/** They stand still, facing {@code foe}, the light running up their arms. */
	private static void glow(ServerLevel level, Mob mob, LivingEntity foe, Npc npc, long now) {
		long since = now - npc.glows;
		mob.getNavigation().stop();
		mob.setDeltaMovement(mob.getDeltaMovement().multiply(0.5, 1.0, 0.5));
		mob.getLookControl().setLookAt(foe, 60.0F, 60.0F);
		if (now >= npc.pulse) {
			npc.pulse = now + 10L;
			SolmereArms.glint(mob);
			Vec3 at = mob.position().add(0.0, mob.getBbHeight() * 0.55, 0.0);
			AirFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 1.0F + 1.6F * since / NPC_GLOWS);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_INHALE, SoundSource.HOSTILE, 1.0F, 0.5F + 0.6F * since / NPC_GLOWS);
			Shakes.around(level, at, 16.0, 0.2F + 0.3F * since / NPC_GLOWS);
		}
	}

	private static void firm(Mob mob, boolean on) {
		AttributeInstance firm = mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (firm != null) {
			firm.removeModifier(FIRM);
			if (on) {
				firm.addTransientModifier(new AttributeModifier(FIRM, 1.0, AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}

	/** The ruler's gold runs out, and comes back to their arms in its own time. */
	private static void npcs() {
		for (Map.Entry<Mob, Npc> entry : NPCS.entrySet()) {
			Mob mob = entry.getKey();
			Npc npc = entry.getValue();
			if (mob.isRemoved()) {
				continue;
			}
			long now = mob.level().getGameTime();
			if (npc.golden > 0L && now >= npc.golden) {
				npc.golden = 0L;
				npc.bare = now + BARE;
				firm(mob, false);
				SolmereArms.golden(mob, 0);
				mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.4F, 0.7F);
			} else if (npc.bare > 0L && now == npc.bare) {
				SolmereArms.golden(mob, -1);
			}
		}
	}

	/** (For the tests) whether {@code mob}'s gold covers them now, as this keeps it. */
	static boolean npcOn(Mob mob) {
		return NPCS.get(mob) instanceof Npc npc && npc.golden > 0L;
	}

	// ---- waking -------------------------------------------------------------------------------------------------------

	/** Whether this moment of {@code player}'s fight with {@code foes} asks for it: hurt badly, or with three of them on you. */
	static boolean asks(ServerPlayer player, List<LivingEntity> foes) {
		return player.getHealth() < player.getMaxHealth() * 0.5F || foes.stream().filter(foe -> foe.distanceTo(player) < 6.0F).count() >= 3;
	}

	/** Its key pressed in its moment: theirs from now on, and it begins. */
	static void woke(ServerPlayer player) {
		player.setAttached(WOKE, true);
		begin(player);
	}

	private static void tick(MinecraftServer server) {
		if (!NPCS.isEmpty()) {
			npcs();
		}
		if (HELD.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Long>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> held = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(held.getKey());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() - held.getValue() >= HOLD) {
				it.remove();
				press(player);
			}
		}
	}
}
