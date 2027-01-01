package com.jaymoskingdoms.colossus;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.player.faith.Orders;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.PowersCompat;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * One challenger. Dodge the marked ground and strike the exposed foot before the next stamp. Killing a patron brings a world down, till
 * Powers' last incursion is over: from then on they can still be killed, and nothing falls for it.
 */
public final class DivineDuel {
	private static final String KEY = "message.jaymoskingdoms.order.";
	private static final int WINDUP = PatronColossus.LIFT_TICKS + PatronColossus.FALL_TICKS;
	/** What Powers answers once the last incursion is over ({@code incursion.Comings#offering}). */
	private static final String ENDED = "ended";
	static DivineDuel active;
	final PatronColossus giant;
	private final UUID challenger;
	int life = 160, age, windup = -1;
	private int next = 50, lastHit = -20;
	private Vec3 mark = Vec3.ZERO;

	private DivineDuel(PatronColossus giant, ServerPlayer sp) {
		this.giant = giant;
		this.challenger = sp.getUUID();
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (active != null && !active.tick(server)) {
				active.giant.discard();
				active = null;
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> active = null);
	}

	public static void challenge(ServerPlayer sp, BlockPos pos, Patron p) {
		if (!p.seven || sp.isSpectator() || !sp.isAlive()) {
			return;
		}
		if (sp.getOffhandItem().getItem() != net.minecraft.world.item.Items.OBSIDIAN) {
			boolean ended = ENDED.equals(PowersCompat.patronOffering(sp.level().getServer(), "challenge"));
			sp.sendSystemMessage(Component.translatable(KEY + (ended ? "warning_ended" : "warning"), p.named()));
			return;
		}
		if (active != null || PowersCompat.worldFalling(sp.level().getServer())) {
			sp.sendOverlayMessage(Component.translatable(KEY + "busy"));
			return;
		}
		String ready = PowersCompat.patronOffering(sp.level().getServer(), "challenge");
		if (!"ready".equals(ready) && !ENDED.equals(ready)) {
			sp.sendSystemMessage(Component.translatable("message.jaymoskingdoms.patron_fall." + ready, p.named()));
			return;
		}
		Vec3 at = Vec3.atCenterOf(pos).add(0, 0.5, 0);
		PatronColossus giant = PatronColossus.make(sp.level(), p, PatronColossus.DUEL, sp.getUUID(), at, 0);
		giant.face(sp.position());
		active = new DivineDuel(giant, sp);
		sp.sendSystemMessage(Component.translatable(KEY + "duel", p.named()));
	}

	private boolean tick(MinecraftServer server) {
		ServerPlayer sp = server.getPlayerList().getPlayer(challenger);
		if (sp == null || giant.isRemoved() || !sp.isAlive() || sp.isSpectator() || sp.level() != giant.level()
			|| sp.distanceTo(giant) > 40 || ++age > 3600) {
			if (sp != null) {
				sp.sendSystemMessage(Component.translatable(KEY + "retreat"));
			}
			return false;
		}
		var level = sp.level();
		int colour = giant.patron().colour & 0xFFFFFF;
		if (age == next) {
			giant.resetStamp();
			giant.face(sp.position());
			mark = sp.position();
			windup = age + WINDUP;
			giant.stamp();
			level.playSound(null, sp.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.0F, 0.6F);
		}
		if (windup > age && (windup - age) % 6 == 0) {
			Fx.ring(level, mark.add(0, 0.1, 0), 4, colour);
			sp.sendOverlayMessage(Component.translatable(KEY + "dodge", life));
		}
		if (age == windup) {
			Colossi.thud(level, mark, colour);
			if (sp.position().distanceTo(mark) <= 4) {
				sp.hurtServer(level, level.damageSources().magic(), life > 80 ? 8 : 12);
			}
			next = age + (life > 80 ? 70 : 48);
			sp.sendOverlayMessage(Component.translatable(KEY + "strike", life));
		}
		if (windup > 0 && age == windup + 10) {
			giant.resetStamp();
		}
		if (age > windup && windup > 0 && age % 10 == 0) {
			Fx.ring(level, giant.position(), 1.3F, colour);
		}
		return true;
	}

	static boolean hit(PatronColossus c, DamageSource source, float amount) {
		DivineDuel d = active;
		if (d == null || c != d.giant || !(source.getEntity() instanceof ServerPlayer sp)
			|| !d.challenger.equals(sp.getUUID()) || !sp.isAlive() || sp.isSpectator() || sp.level() != c.level()
			|| sp.distanceTo(c) > 40 || d.windup < 0 || d.age <= d.windup || d.age - d.lastHit < 10 || !(amount > 0)) {
			return false;
		}
		d.lastHit = d.age;
		d.life -= Math.clamp((int)amount, 1, 16);
		Fx.burst(sp.level(), c.getX(), c.getY() + 1, c.getZ(), c.patron().colour & 0xFFFFFF, 1, 15, 0.4, 0.6, 0.4);
		if (d.life > 0) {
			sp.sendOverlayMessage(Component.translatable(KEY + "strike", d.life));
			return true;
		}
		active = null;
		c.discard();
		String result = PowersCompat.patronOffering(sp.level().getServer(), "deity");
		if ("called".equals(result) || ENDED.equals(result)) {
			Orders.fallen(sp, c.patron(), !ENDED.equals(result));
		} else {
			sp.sendSystemMessage(Component.translatable("message.jaymoskingdoms.patron_fall." + result, c.patron().named()));
			sp.sendSystemMessage(Component.translatable(KEY + "spared"));
		}
		return true;
	}
}
