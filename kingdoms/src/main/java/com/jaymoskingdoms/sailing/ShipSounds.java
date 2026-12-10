package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Soundscape;
import com.jaymoskingdoms.Soundscape.Layer;
import com.jaymoskingdoms.disasters.Storms;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Our helm ships' own recorded sounds, in the three jobs Shippy Ships' sounds did before it left the pack (Andy,
 * 2026-12-10: "we should reuse the sounds"). Shippy's licence forbids taking its files out of its jar, so these are
 * fresh Creative Commons 0 recordings from Freesound, cut and levelled for the pack (credited in
 * {@code assets/jaymoskingdoms/sounds/ship/CREDITS.txt}):
 * <ul>
 * <li>{@link #CREAK}: her timbers working. Under way it comes often, louder the faster she goes; lying still afloat
 * (or aloft) she still creaks now and then as she rolls.</li>
 * <li>{@link #SAIL}: canvas flapping and snapping while her sails are set, harder and more often in a strong wind or
 * when she sails too close to it to fill them; {@link #SAIL_SET} as her sails are let fall or furled.</li>
 * <li>{@link #STORM}: in a thunderstorm her hull groans and the sea heaves against her.</li>
 * </ul>
 * They sit on top of the game-sound layers {@link com.jaymoskingdoms.WorldSounds#hull} already plays.
 */
public final class ShipSounds {
	public static Holder<SoundEvent> CREAK, SAIL, SAIL_SET, STORM;

	/** Ticks between creaks under way, and lying still. */
	static final int CREAK_MIN = 40, CREAK_MAX = 110, REST_MIN = 90, REST_MAX = 240;
	/** Ticks between sail flaps at most and least wind. */
	static final int FLAP_MIN = 25, FLAP_MAX = 100;
	/** Ticks between storm groans. */
	static final int STORM_MIN = 70, STORM_MAX = 170;
	/** Thunder (0..1, {@link Storms#thunder}) over her from which she groans. */
	static final float STORM_FROM = 0.3F;
	/** Under this share of the wind in her sails ({@link Winds#catches}) they flog instead of drawing. */
	static final float LUFFING = 0.25F;
	/** A ship this many blocks along her waterline creaks deepest. */
	static final float BIG_SHIP = 40.0F;

	private ShipSounds() {
	}

	static void register() {
		CREAK = sound("ship.creak");
		SAIL = sound("ship.sail");
		SAIL_SET = sound("ship.sail_set");
		STORM = sound("ship.storm");
	}

	private static Holder<SoundEvent> sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/**
	 * Each server tick of a ship that isn't going down: {@code sail} is how far her sails are set now (0..1) and
	 * {@code sailWas} how far they were a tick ago.
	 */
	static void tick(ServerLevel level, Ship ship, Hull h, double speed, double sail, double sailWas, boolean flying) {
		Vec3 deck = new Vec3(ship.getX(), ship.getY() + h.draft, ship.getZ());
		// bigger ships creak deeper
		float deep = 1.0F - 0.25F * Math.min(1.0F, h.waterline / BIG_SHIP);
		float thunder = Storms.thunder(level, ship.getX(), ship.getZ());
		boolean storm = thunder >= STORM_FROM && level.isRainingAt(ship.blockPosition().above(h.maxY + 1));
		double way = Math.abs(speed);
		boolean underWay = way > 0.05;
		// timbers
		int min = underWay || storm ? CREAK_MIN : REST_MIN, max = underWay || storm ? CREAK_MAX : REST_MAX;
		if (Soundscape.due(ship, "ship_creak", min, max)) {
			float loud = (underWay ? 0.6F + (float)Math.min(0.5, way) : 0.4F) * (storm ? 1.4F : 1.0F);
			Soundscape.play(level, deck, SoundSource.BLOCKS, Layer.of(loud * 0.85F, loud * 1.1F, 0.85F * deep, 1.1F * deep, CREAK.value()));
		}
		// her sails
		if (h.sails > 0) {
			Vec3 rig = new Vec3(ship.getX(), ship.getY() + Math.max(h.draft + 2.0, h.maxY * 0.6), ship.getZ());
			if (sailWas <= 0.0 && sail > 0.0) {
				level.playSound(null, rig.x, rig.y, rig.z, SAIL_SET.value(), SoundSource.BLOCKS, 1.0F, 0.95F + level.getRandom().nextFloat() * 0.1F);
			} else if (sailWas > 0.0 && sail <= 0.0) {
				level.playSound(null, rig.x, rig.y, rig.z, SAIL_SET.value(), SoundSource.BLOCKS, 0.8F, 0.8F + level.getRandom().nextFloat() * 0.1F);
			}
			if (sail > 0.0) {
				float wind = Winds.strength(level, ship.getX(), ship.getZ());
				boolean luffing = !flying && Winds.catches(ship.getYRot()) < LUFFING;
				float hard = Mth.clamp((wind - 0.45F) / 1.05F + (luffing ? 0.4F : 0.0F), 0.0F, 1.0F);
				int flapMax = FLAP_MAX - (int)((FLAP_MAX - FLAP_MIN) * hard);
				if (Soundscape.due(ship, "ship_sail", FLAP_MIN, Math.max(FLAP_MIN, flapMax))) {
					float loud = (0.35F + 0.75F * hard) * (float)(0.5 + 0.5 * sail);
					Soundscape.play(level, rig, SoundSource.BLOCKS, Layer.of(loud * 0.85F, loud * 1.1F, 0.9F, 1.1F, SAIL.value()));
				}
			}
		}
		// a storm on her
		if (storm && Soundscape.due(ship, "ship_storm", STORM_MIN, STORM_MAX)) {
			float loud = 0.9F + 0.7F * Math.min(1.0F, thunder);
			Soundscape.play(level, deck, SoundSource.WEATHER, Layer.of(loud * 0.9F, loud * 1.1F, 0.85F * deep, 1.0F * deep, STORM.value()));
		}
	}
}
