package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Impacts;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The weight of a blow, from Andy's AAA polish tips (2026-12-02: hit feedback after Sekiro and Monster Hunter), the
 * parts the server says:
 * <ul>
 * <li><b>Two layers under every melee blow that lands</b>, anyone's on anything: a low thump that is the blow's weight
 * ({@link #LOW}, louder and deeper the harder it hit and the bigger the one who hit) and a short bright tick that is the
 * contact ({@link #CRISP}, higher for a quick weapon). Synthesised, {@code tools/gen_impact_layers.py}. What the blow hit
 * (flesh, bone, metal, plate) is still said by the material sounds ({@link HitSounds}, {@link MetalHits}, the armour's).</li>
 * <li><b>A slight camera push on a finishing blow</b>: a player whose own blow kills, or whose execution's last blow
 * lands ({@code Finishers}), has the view pushed in a touch and eased back ({@link Push}). No FOV change, only the view
 * moved; off with the screen shake ({@code /shake off}).</li>
 * </ul>
 * On the client ({@code HitWeightClient}): a light blow's two-frame hit-stop (the heavy one is {@code HitStop}'s), the white
 * flash on the body struck, the music dipping just before your heavy lands and muffled for a moment when you're hit, the
 * hurt edge on the side the blow came from, and the grey at low health.
 */
public final class HitWeight {
	// ===== the knobs ================================================================================================
	/** The low layer: volume at least, per point of damage, at most; pitch at no damage, lost per point, at least. */
	static final float LOW_VOLUME = 0.25F, LOW_PER_DAMAGE = 0.045F, LOW_VOLUME_MAX = 0.85F;
	static final float LOW_PITCH = 1.1F, LOW_PITCH_PER_DAMAGE = 0.02F, LOW_PITCH_MIN = 0.7F;
	/** The crisp layer: volume at least, per point of damage, at most; pitch at no attack speed, per swing a second, its range. */
	static final float CRISP_VOLUME = 0.2F, CRISP_PER_DAMAGE = 0.01F, CRISP_VOLUME_MAX = 0.38F;
	static final float CRISP_PITCH = 0.88F, CRISP_PITCH_PER_SPEED = 0.08F, CRISP_PITCH_MIN = 0.85F, CRISP_PITCH_MAX = 1.3F;
	/** How far either layer's pitch wanders, either way. */
	static final float SPREAD = 0.06F;
	/** A blow must take at least this much to be weighed. */
	static final float MIN_DAMAGE = 0.5F;
	/** The finishing push: how far the view goes in (blocks) and how long it takes to come back (ticks); bigger for a big body. */
	static final float PUSH = 0.16F, PUSH_MAX = 0.3F;
	static final int PUSH_TICKS = 12;
	// ================================================================================================================

	public static final SoundEvent LOW = SoundEvent.createVariableRangeEvent(JaymosPowers.id("impact.low"));
	public static final SoundEvent CRISP = SoundEvent.createVariableRangeEvent(JaymosPowers.id("impact.crisp"));

	/** Server → the one who finished someone: push the view in by {@code depth} blocks, easing back over {@code ticks}. */
	public record Push(float depth, int ticks) implements CustomPacketPayload {
		public static final Type<Push> TYPE = new Type<>(JaymosPowers.id("finish_push"));
		public static final StreamCodec<ByteBuf, Push> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Push::depth,
			ByteBufCodecs.VAR_INT, Push::ticks, Push::new);

		@Override
		public Type<Push> type() {
			return TYPE;
		}
	}

	private HitWeight() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Push.TYPE, Push.CODEC);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(HitWeight::afterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(HitWeight::afterDeath);
	}

	/** A melee blow: the one who struck is the one whose body landed it (not an arrow, a blast or a spell's bolt). */
	private static LivingEntity striker(LivingEntity victim, DamageSource source) {
		return source.getDirectEntity() instanceof LivingEntity attacker && source.getEntity() == attacker && attacker != victim ? attacker : null;
	}

	private static void afterDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		LivingEntity attacker = striker(victim, source);
		if (blocked || attacker == null || taken < MIN_DAMAGE || !(victim.level() instanceof ServerLevel level) || !Fights.shown(victim, attacker)) {
			return;
		}
		Vec3 at = victim.getBoundingBox().getCenter();
		SoundSource channel = attacker instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE;
		float heft = Mth.sqrt(KMth.clamp(Impacts.heft(attacker), 0.5F, 4.0F));
		float low = KMth.clamp(LOW_VOLUME + taken * LOW_PER_DAMAGE, LOW_VOLUME, LOW_VOLUME_MAX);
		float lowPitch = Math.max(LOW_PITCH_MIN, (LOW_PITCH - taken * LOW_PITCH_PER_DAMAGE) / heft);
		double speed = attacker.getAttributes().hasAttribute(Attributes.ATTACK_SPEED) ? attacker.getAttributeValue(Attributes.ATTACK_SPEED) : 2.0;
		float crisp = KMth.clamp(CRISP_VOLUME + taken * CRISP_PER_DAMAGE, CRISP_VOLUME, CRISP_VOLUME_MAX);
		float crispPitch = KMth.clamp(CRISP_PITCH + (float) speed * CRISP_PITCH_PER_SPEED, CRISP_PITCH_MIN, CRISP_PITCH_MAX);
		level.playSound(null, at.x, at.y, at.z, LOW, channel, low, wander(level, lowPitch));
		level.playSound(null, at.x, at.y, at.z, CRISP, channel, crisp, wander(level, crispPitch));
	}

	private static float wander(ServerLevel level, float pitch) {
		return KMth.clamp(pitch + (level.getRandom().nextFloat() - 0.5F) * 2.0F * SPREAD, 0.5F, 2.0F);
	}

	private static void afterDeath(LivingEntity body, DamageSource source) {
		if (striker(body, source) instanceof ServerPlayer player && Fights.ours(player)) {
			push(player, body);
		}
	}

	/** {@code player}'s blow finished {@code body}: the push on their view. Public for the finishers. */
	public static void push(ServerPlayer player, LivingEntity body) {
		float depth = Math.min(PUSH_MAX, PUSH * Mth.sqrt(KMth.clamp(Impacts.heft(body), 1.0F, 4.0F)));
		ServerPlayNetworking.send(player, new Push(depth, PUSH_TICKS));
	}
}
