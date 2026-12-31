package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.GuardArt;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Wield;
import com.jaymospowers.core.fx.MagicFx;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How an Arsenal's plain guard looks (Andy, 2026-12-31: "their offhand becomes void and absorbs the attack, or if they use
 * a shield, they generate a portal on it's face where the attack would impact instead"). With a weapon up the off hand
 * leaves it, turns to void and goes to meet the blow; with a shield up a rift opens on its face where the blow lands. Only
 * how it looks and sounds: what is met, parried and paid is the core guard's ({@link com.jaymospowers.fight.Guard}).
 */
public final class ArsenalWard implements GuardArt {
	/** A blow {@code id}'s guard met, at a place in their own terms: across to the right, up from the feet and ahead (blocks), the way they look. */
	public record Met(int id, float right, float up, float ahead, boolean shield, boolean parry) implements CustomPacketPayload {
		public static final Type<Met> TYPE = new Type<>(JaymosPowers.id("arsenal_ward_met"));
		public static final StreamCodec<ByteBuf, Met> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Met::id, ByteBufCodecs.FLOAT, Met::right,
			ByteBufCodecs.FLOAT, Met::up, ByteBufCodecs.FLOAT, Met::ahead, ByteBufCodecs.BOOL, Met::shield, ByteBufCodecs.BOOL, Met::parry, Met::new);

		@Override
		public Type<Met> type() {
			return TYPE;
		}
	}

	private ArsenalWard() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Met.TYPE, Met.CODEC);
		GuardArt.register(new ArsenalWard());
	}

	/** Whether {@code player}'s off hand turns to void as their weapon comes up to guard: an Arsenal with one weapon, no shield (both sides). */
	public static boolean hand(Player player) {
		Style style = Style.of(player.getMainHandItem());
		return style != null && style != Style.FIST && Shields.hand(player) == null && !Wield.pair(player) && Powers.has(player, ArsenalPower.INSTANCE);
	}

	@Override
	public boolean met(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Projectile shot, boolean parry, float power) {
		return false;
	}

	@Override
	public void metAt(ServerPlayer player, Vec3 at, boolean parry) {
		boolean shield = Shields.hand(player) != null;
		if (!Powers.has(player, ArsenalPower.INSTANCE) || !shield && !hand(player)) {
			return;
		}
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYHeadRot());
		Vec3 from = at.subtract(player.position());
		Met met = new Met(player.getId(), (float) (from.z * ahead.x - from.x * ahead.z), (float) from.y, (float) (from.x * ahead.x + from.z * ahead.z), shield, parry);
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			ServerPlayNetworking.send(viewer, met);
		}
		ServerPlayNetworking.send(player, met);
		ServerLevel level = player.level();
		level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, parry ? 10 : 6, 0.12, 0.12, 0.12, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.35F, parry ? 1.5F : 0.7F);
	}
}
