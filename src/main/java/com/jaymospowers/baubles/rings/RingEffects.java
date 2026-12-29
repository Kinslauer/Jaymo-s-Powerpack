package com.jaymospowers.baubles.rings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the rings of power do ({@link PowerRing}), all on the server and only for a wearer they work for ({@link #working}). Three do just what
 * they do in Hummel009's mod: the Unseen Band, the Emberheart Ring and the High Wind Ring.
 */
public final class RingEffects {
	// ---- tuning ----
	/** How often what a ring keeps up is looked at (ticks), and how long an effect it keeps up lasts, renewed when under half of it is left. */
	static final int EVERY = 10, KEEP = 40;
	/** The High Wind Ring's Speed II and Jump Boost II, as the mod has them. */
	static final int WIND_LEVEL = 1;
	/** The Calm Sea Ring in water and the Crowned Sun's under an open day: half a heart, this often (ticks). */
	static final int SEA_HEAL_EVERY = 100, SUN_HEAL_EVERY = 200;
	/** What a patron's ring leaves of any hurt; and the Deep Mother's while wet, the Lantern Warden's from the undead, the Ash Whisperer's from a blast. */
	static final float PATRON_HURT = 0.95F, WET_HURT = 0.8F, UNDEAD_HURT = 0.8F, BLAST_HURT = 0.5F;
	/** The Hearthkeeper's hunger, the chance the Anvil-Father's spares a point of wear, and the Green Huntsman's arrows. */
	static final float HUNGER = 2.0F / 3.0F, SPARED_WEAR = 0.5F, ARROWS = 1.15F;
	/** The dead kings: weakness, cold, the outline and poison on a foe (ticks), one blow in how many poisons. */
	static final int WEAK_TICKS = 60, COLD_TICKS = 40, COLD_LEVEL = 1, SEEN_TICKS = 100, POISON_TICKS = 100;
	static final float POISON_CHANCE = 0.25F;
	/** The Red Queen's blows below half health, besides the one every king's ring gives. */
	static final double RED_QUEEN = 2.0;
	/** How far monsters notice the Shadow King's wearer in the dark (a share), and the light that still counts as dark. */
	static final double SHADOW_NOTICED = 0.5;
	static final int DARK = 7;
	/** From the saddle, the Mad King's fifth blow, and a tame wolf's bite. */
	static final float SADDLE = 1.25F, MAD = 1.5F, HOUND = 4.0F / 3.0F;
	static final int MAD_BLOWS = 5;
	/** A fight is over for the Mad King's count after this long without a blow (ticks). */
	static final int FIGHT_TICKS = 200;
	/**
	 * A ring wakes for its wearer below this share of their health: four more hearts and fast healing for this long, then not again, whichever ring
	 * they wear, for a Minecraft day (ticks).
	 */
	static final float WAKE_BELOW = 0.25F;
	static final int WAKE_TICKS = 200, WAKE_HEARTS = 1, WAKE_HEAL = 2, WAKE_AGAIN = 24000;

	private static final Identifier RED_QUEEN_ID = JaymosPowers.id("ring_red_queen");
	private static final int[] NO_BLOWS = {0, 0};

	/** On a player: the game time a ring last woke for them (saved, kept through death, so dying doesn't bring it back sooner). */
	public static final AttachmentType<Long> WOKE = AttachmentRegistry.create(JaymosPowers.id("power_ring_woke"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** The Mad King's wearers: {blows landed since the last great one, when the last landed (their age in ticks)}. */
	private static final Map<UUID, int[]> BLOWS = new HashMap<>();

	private RingEffects() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					tick(player, server.getTickCount());
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F) {
				hurt(entity, source);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> BLOWS.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BLOWS.clear());
	}

	/** The rings that do something for {@code player} now: worn in a ring slot, bonded, and no likeness (in creative any works). Server. */
	public static Set<PowerRing> working(Player player) {
		Set<PowerRing> rings = null;
		for (int slot : Baubles.RING_SLOTS) {
			ItemStack stack = Baubles.at(player, slot);
			if (stack.getItem() instanceof PowerRingItem item && Bonds.works(player, stack) && (player.isCreative() || !Bonds.has(stack, PowerRings.SPARE))) {
				rings = rings == null ? EnumSet.noneOf(PowerRing.class) : rings;
				rings.add(item.ring);
			}
		}
		return rings == null || player.isSpectator() ? Set.of() : rings;
	}

	// ---- what a ring keeps up ------------------------------------------------------------------------------------------

	static void tick(ServerPlayer player, int now) {
		Set<PowerRing> rings = player.isAlive() ? working(player) : Set.of();
		AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack != null) {
			boolean red = rings.contains(PowerRing.RED_QUEEN) && player.getHealth() < player.getMaxHealth() * 0.5F;
			if (red && !attack.hasModifier(RED_QUEEN_ID)) {
				attack.addTransientModifier(new AttributeModifier(RED_QUEEN_ID, RED_QUEEN, AttributeModifier.Operation.ADD_VALUE));
			} else if (!red && attack.hasModifier(RED_QUEEN_ID)) {
				attack.removeModifier(RED_QUEEN_ID);
			}
		}
		for (PowerRing ring : rings) {
			switch (ring) {
				case UNSEEN -> keep(player, MobEffects.INVISIBILITY, 0);
				case EMBERHEART -> keep(player, MobEffects.FIRE_RESISTANCE, 0);
				case HIGH_WIND -> {
					keep(player, MobEffects.SPEED, WIND_LEVEL);
					keep(player, MobEffects.JUMP_BOOST, WIND_LEVEL);
				}
				case CALM_SEA -> {
					if (player.isUnderWater()) {
						keep(player, MobEffects.WATER_BREATHING, 0);
					}
					if (player.isInWater() && now % SEA_HEAL_EVERY == 0) {
						mend(player);
					}
				}
				case CROWNED_SUN -> {
					if (now % SUN_HEAL_EVERY == 0 && player.level().isBrightOutside() && player.level().canSeeSky(player.blockPosition())) {
						mend(player);
					}
				}
				default -> {
				}
			}
		}
	}

	/** Half a heart back, for anybody still on their feet. */
	private static void mend(ServerPlayer player) {
		if (!Downed.isDowned(player) && player.getHealth() < player.getMaxHealth()) {
			player.heal(1.0F);
		}
	}

	/** Keeps a hidden effect going, leaving a stronger or longer one alone. */
	private static void keep(ServerPlayer player, Holder<MobEffect> effect, int level) {
		MobEffectInstance now = player.getEffect(effect);
		if (now == null || now.getAmplifier() < level || now.getAmplifier() == level && !now.isInfiniteDuration() && now.getDuration() < KEEP / 2) {
			player.addEffect(new MobEffectInstance(effect, KEEP, level, true, false, true));
		}
	}

	// ---- blows ---------------------------------------------------------------------------------------------------------

	/** What {@code damage} to {@code body} comes to once the rings on either side have had their say (the mixin on {@code hurtServer}). */
	public static float damage(LivingEntity body, DamageSource source, float damage) {
		if (damage <= 0.0F) {
			return damage;
		}
		float out = damage;
		Entity by = source.getEntity();
		if (by instanceof ServerPlayer striker && striker != body) {
			out *= dealt(striker, source);
		} else if (by instanceof Wolf wolf && wolf.isTame() && wolf.getOwner() instanceof ServerPlayer owner && working(owner).contains(PowerRing.HOUND_KING)) {
			out *= HOUND;
		}
		// (what nothing holds off, the void and /kill, the rings don't either)
		if (body instanceof ServerPlayer player && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			out *= taken(player, source);
		}
		return out;
	}

	private static float dealt(ServerPlayer striker, DamageSource source) {
		Set<PowerRing> rings = working(striker);
		if (rings.isEmpty()) {
			return 1.0F;
		}
		float times = 1.0F;
		if (source.getDirectEntity() == striker) {
			if (rings.contains(PowerRing.HORSE_KING) && striker.getVehicle() instanceof LivingEntity) {
				times *= SADDLE;
			}
			if (rings.contains(PowerRing.MAD_KING) && blows(striker) == MAD_BLOWS - 1) {
				times *= MAD;
			}
		} else if (source.getDirectEntity() instanceof AbstractArrow && rings.contains(PowerRing.GREEN_HUNTSMAN)) {
			times *= ARROWS;
		}
		return times;
	}

	private static float taken(ServerPlayer player, DamageSource source) {
		float times = 1.0F;
		for (PowerRing ring : working(player)) {
			if (ring.kin == PowerRing.Kin.PATRON) {
				times *= PATRON_HURT;
			}
			switch (ring) {
				case DEEP_MOTHER -> times *= player.isInWaterOrRain() ? WET_HURT : 1.0F;
				case LANTERN_WARDEN -> times *= source.getEntity() != null && source.getEntity().is(EntityTypeTags.UNDEAD) ? UNDEAD_HURT : 1.0F;
				case ASH_WHISPERER -> times *= source.is(DamageTypeTags.IS_EXPLOSION) ? BLAST_HURT : 1.0F;
				default -> {
				}
			}
		}
		return times;
	}

	/** How many blows {@code striker} has landed in this fight since the last great one. */
	static int blows(ServerPlayer striker) {
		int[] kept = BLOWS.getOrDefault(striker.getUUID(), NO_BLOWS);
		return Math.abs(striker.tickCount - kept[1]) > FIGHT_TICKS ? 0 : kept[0];
	}

	/** {@code body} was hurt: what the rings on either side do about it. */
	static void hurt(LivingEntity body, DamageSource source) {
		if (source.getEntity() instanceof ServerPlayer striker && source.getDirectEntity() == striker && striker != body) {
			struck(striker, body);
		}
		if (body instanceof ServerPlayer player) {
			Set<PowerRing> rings = working(player);
			if (rings.isEmpty()) {
				return;
			}
			if (rings.contains(PowerRing.BLIND_KING) && source.getEntity() instanceof LivingEntity foe && foe != player) {
				foe.addEffect(new MobEffectInstance(MobEffects.GLOWING, SEEN_TICKS, 0, false, false), player);
			}
			wake(player, rings);
		}
	}

	/** A dead king's ring on the hand that struck {@code foe}. */
	private static void struck(ServerPlayer striker, LivingEntity foe) {
		for (PowerRing ring : working(striker)) {
			switch (ring) {
				case FIRST_KING -> foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAK_TICKS, 0), striker);
				case FROST_KING -> foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, COLD_TICKS, COLD_LEVEL), striker);
				case PLAGUE_KING -> {
					if (striker.getRandom().nextFloat() < POISON_CHANCE) {
						foe.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS, 0), striker);
					}
				}
				case MAD_KING -> BLOWS.put(striker.getUUID(), new int[] {(blows(striker) + 1) % MAD_BLOWS, striker.tickCount});
				default -> {
				}
			}
		}
	}

	/** Below a quarter of their health, a ring wakes for its wearer: once a Minecraft day, whichever they wear. */
	private static void wake(ServerPlayer player, Set<PowerRing> rings) {
		if (!player.isAlive() || Downed.isDowned(player) || player.getHealth() >= player.getMaxHealth() * WAKE_BELOW) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getServer().overworld().getGameTime();
		Long last = player.getAttached(WOKE);
		if (last != null && now >= last && now - last < WAKE_AGAIN) {
			return;
		}
		player.setAttached(WOKE, now);
		player.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, WAKE_TICKS, WAKE_HEARTS, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, WAKE_TICKS, WAKE_HEAL, false, false, true));
		PowerRing ring = rings.iterator().next();
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 2.5F, ring.color);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.5F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.power_ring.wakes", new ItemStack(PowerRings.item(ring)).getHoverName()).withColor(ring.color));
	}

	// ---- asked by the mixins -------------------------------------------------------------------------------------------

	/** The Hearthkeeper's ring: hunger comes a third slower. */
	public static float exhaustion(ServerPlayer player, float exhaustion) {
		return working(player).contains(PowerRing.HEARTHKEEPER) ? exhaustion * HUNGER : exhaustion;
	}

	/** The Anvil-Father's ring: each point of wear on what its wearer uses or wears is spared half the time. */
	public static int wear(@Nullable ServerPlayer player, int wear) {
		if (player == null || wear <= 0 || !working(player).contains(PowerRing.ANVIL_FATHER)) {
			return wear;
		}
		RandomSource random = player.getRandom();
		int left = 0;
		for (int i = 0; i < wear; i++) {
			left += random.nextFloat() < SPARED_WEAR ? 0 : 1;
		}
		return left;
	}

	/** The Shadow King's ring: in the dark, a monster notices its wearer from half as far (a share of what it would be). */
	public static double noticed(LivingEntity body, ServerLevel level, @Nullable Entity by) {
		return by instanceof Enemy && body instanceof ServerPlayer player && working(player).contains(PowerRing.SHADOW_KING)
			&& level.getMaxLocalRawBrightness(player.blockPosition()) <= DARK ? SHADOW_NOTICED : 1.0;
	}
}
