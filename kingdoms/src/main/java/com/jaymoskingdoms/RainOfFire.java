package com.jaymoskingdoms;

import io.netty.buffer.ByteBuf;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Rain of Fire, the fire Sorcerer's ultimate (Andy, 2026-12-09, from a clip of a blaze's fire volley): a column of fire goes up,
 * hangs as a burning cloud, then comes down as a hundred fireballs over sixteen blocks round where you aim. It is fire's fifth art
 * ({@link SevenArts}, at the summon's level, {@link #WAIT}, {@link #MANA}), on the skill bar and in a scroll like the others; a
 * Sorcerer with no power also casts it on C (the ultimate key, when Powers has no power or suit to answer it), and theirs is
 * {@link #POWERLESS} times stronger (Andy: "more powerful for sorcerers without a power as well"). Only the caster is spared.
 * The storm itself is Jaymo's Powers' ({@code FireRain}, through the object share), so without Powers the art doesn't take.
 * Real fires go where Fire's other arts may set them ({@link ArtShapes#kindle}'s rule, handed to Powers as {@link #MAY_KINDLE}).
 */
public final class RainOfFire {
	public static final String ID = "rain_of_fire";
	/** Its wait (three minutes) and mana. */
	static final int WAIT = 20 * 180;
	static final float MANA = 60.0F;
	/** How much harder a powerless Sorcerer's falls. */
	static final float POWERLESS = 1.3F;

	/** Powers' storm (a {@code Predicate<Object[]>}: caster, kind, power, film). */
	private static final String STORM = "jaymospowers:fire_rain";
	/** Where Powers' storms may set real fires: a {@code BiPredicate<Entity, BlockPos>}. */
	static final String MAY_KINDLE = "jaymoskingdoms:may_kindle";

	/** C pressed by a player with no power (and no Rig to call). */
	public record Key() implements CustomPacketPayload {
		public static final Type<Key> TYPE = new Type<>(JaymosKingdoms.id("powerless_ultimate"));
		public static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.unit(new Key());

		@Override
		public Type<Key> type() {
			return TYPE;
		}
	}

	private RainOfFire() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Key.TYPE, Key.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Key.TYPE, (payload, context) -> key(context.player()));
		FabricLoader.getInstance().getObjectShare().put(MAY_KINDLE, (BiPredicate<Entity, BlockPos>) RainOfFire::mayKindle);
	}

	/** A powerless player's C: their Rain of Fire, if they are a fire Sorcerer grown to it (its wait and mana as on the bar). */
	static void key(ServerPlayer player) {
		if (PowersCompat.power(player) != null || !ElementArts.open(player, ID)) {
			return;
		}
		ElementArts.castKey(player, player.level(), ID);
	}

	/** The art's cast (from the bar, the key, a staff or a scroll): Powers' storm where the caster looks. */
	static boolean cast(ServerLevel level, Player caster, float power) {
		float strength = PowersCompat.power(caster) == null ? power * POWERLESS : power;
		return storm(caster, "rain", strength, true);
	}

	/** Powers' storm for {@code caster} (a Sorcerer, or a great foe like the Magma Titan): false without Powers or if one is already falling. */
	@SuppressWarnings("unchecked")
	public static boolean storm(LivingEntity caster, String kind, float power, boolean film) {
		Object storm = FabricLoader.getInstance().getObjectShare().get(STORM);
		return storm instanceof Predicate<?> start && ((Predicate<Object[]>) start).test(new Object[] {caster, kind, power, film});
	}

	/** Fire may be set at {@code pos} by {@code caster}'s storm: never in a realm's settlement, and for a player, only where they may build. */
	static boolean mayKindle(Entity caster, BlockPos pos) {
		if (!(caster.level() instanceof ServerLevel level) || ArtShapes.settled(level, Vec3.atCenterOf(pos))) {
			return false;
		}
		return caster instanceof Player player ? ArtShapes.mayTouch(level, player, pos) : Loaded.made(level, pos);
	}
}
