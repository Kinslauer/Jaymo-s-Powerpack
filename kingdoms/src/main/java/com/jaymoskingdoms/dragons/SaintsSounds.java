package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.state.KeyFrameEvent;
import com.geckolib.cache.animation.keyframeevent.SoundKeyframeData;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Saint's Dragons' own sounds for the lesser dragons on Saint's art (Leon Saint's, used with his permission; copied
 * unchanged into {@code sounds/saints/<species>/} by {@code kingdoms/tools/import_saints_art.py}, events
 * {@code jaymoskingdoms:saints.<key>} in sounds.json with Saint's volumes and ranges).
 * <ul>
 * <li>Steps, wingbeats, grumbles and some moves are keyed in Saint's animations: {@link #keyframe} plays them where the
 * dragon is, on each client, as the animation reaches them.</li>
 * <li>A move whose animation has no sound of its own plays its {@link SaintsArt.Species#moveSounds} sound as it starts
 * (the renderer, {@link #play}).</li>
 * <li>Hurt, death and Atroxiia's idle grumbles go through the entity's usual sounds, and Raevyx's beam and dive impact are
 * played from the server, so they're registered here.</li>
 * </ul>
 * Saint's Varasuchus animations still name Nulljaw's sounds (left from when it shared Nulljaw's): those are played as
 * Varasuchus's own.
 */
public final class SaintsSounds {
	private static final Map<String, Holder.Reference<SoundEvent>> REGISTERED = new HashMap<>();
	private static final Map<String, SoundEvent> CLIENT = new HashMap<>();
	/** Varasuchus's animations' sound names and the Varasuchus sound each stands for (null: none). */
	private static final Map<String, String> VARASUCHUS = new HashMap<>();

	static {
		VARASUCHUS.put("nulljaw_bite", "varasuchus_bite1");
		VARASUCHUS.put("nulljaw_horngore", "varasuchus_horngore");
		VARASUCHUS.put("nulljaw_claw", "varasuchus_claw");
		VARASUCHUS.put("nulljaw_grumble1", "varasuchus_grumble1");
		VARASUCHUS.put("nulljaw_grumble2", "varasuchus_grumble2");
		VARASUCHUS.put("nulljaw_grumble3", "varasuchus_grumble3");
		VARASUCHUS.put("nulljaw_eat", "varasuchus_eat");
		VARASUCHUS.put("nulljaw_tail_swipe", "varasuchus_tail_swipe");
		VARASUCHUS.put("nulljaw_tail_attack", "varasuchus_tail_attack");
		VARASUCHUS.put("nulljaw_walk", null);
	}

	private SaintsSounds() {
	}

	static void register() {
		for (String species : new String[] {"stegonaut", "atroxiia", "varasuchus", "ignivorus", "raevyx", "sylvestria"}) {
			register(species + "_hurt");
			register(species + "_die");
		}
		for (int i = 1; i <= 3; i++) {
			register("atroxiia_grumble" + i);
		}
		// Raevyx's beam and dive impact, played from the server
		register("raevyx_lightning_beaming");
		register("raevyx_dive_impact");
	}

	private static void register(String key) {
		REGISTERED.put(key, Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, JaymosKingdoms.id("saints." + key),
			SoundEvent.createVariableRangeEvent(JaymosKingdoms.id("saints." + key))));
	}

	/** A registered sound (hurt, death, Atroxiia's grumbles), for the entity's own sound methods. */
	public static SoundEvent registered(String key) {
		return REGISTERED.get(key).value();
	}

	/** One of Atroxiia's three grumbles, at random. */
	static SoundEvent grumble(String species, RandomSource random) {
		return registered(species + "_grumble" + (1 + random.nextInt(3)));
	}

	/** Plays Saint's sound {@code key} where {@code dragon} is, on this client only (each client plays its own). */
	public static void play(Entity dragon, @Nullable String key) {
		Level level = dragon.level();
		if (key == null || !level.isClientSide()) {
			return;
		}
		SoundEvent event = CLIENT.computeIfAbsent(key, k -> SoundEvent.createVariableRangeEvent(JaymosKingdoms.id("saints." + k)));
		level.playLocalSound(dragon.getX(), dragon.getY(), dragon.getZ(), event, dragon.getSoundSource(), 1.0F, 1.0F, false);
	}

	/** {@code controller}, playing the sounds keyed in Saint's animations. */
	static <T extends Entity & GeoAnimatable> AnimationController<T> heard(AnimationController<T> controller) {
		return controller.setSoundKeyframeHandler(SaintsSounds::keyframe);
	}

	/** The sounds keyed in Saint's animations, as they're reached. */
	public static <T extends Entity & GeoAnimatable> void keyframe(KeyFrameEvent<T, SoundKeyframeData> event) {
		T dragon = event.animatable();
		String key = event.keyframeData().getSound();
		if (dragon instanceof VarasuchusDragon && VARASUCHUS.containsKey(key)) {
			key = VARASUCHUS.get(key);
		} else if (dragon instanceof RaevyxDragon && key != null && key.startsWith("raevyx_grumble")) {
			// its animations name its grumbles raevyx_grumble1-3, its sounds raevyx_grumble_1-3
			key = "raevyx_grumble_" + key.substring("raevyx_grumble".length());
		}
		play(dragon, key);
	}
}
