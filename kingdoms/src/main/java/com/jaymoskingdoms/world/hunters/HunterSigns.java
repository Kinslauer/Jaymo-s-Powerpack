package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.Casting;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.fight.combat.Saves;
import com.jaymoskingdoms.bosses.BossBars;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Hunter's signs (Hunter's Road, patch 10): five quick, cheap workings a Hunter learns on the Hunter's tree, each on a key of its own
 * ({@code HunterSignsClient}). Weaker than a mage's spells on purpose, and none of them throws anything: every sign works
 * on what is in front of the hunter or under their feet.
 * <ul>
 * <li><b>Shove</b>: a cone of force that throws the foes in front of you back. Brutes give a half as far, and a heavy
 * creature (a boss, or {@link #HEAVY_HEALTH} health or more) barely stirs.</li>
 * <li><b>Flame</b>: a short cone of fire: a little harm and the foes in it alight.</li>
 * <li><b>Ward</b>: a ward on yourself that soaks a few blows (absorption).</li>
 * <li><b>Glyph</b>: a snaring glyph laid on the ground ahead; the first foe to step on it is rooted for a few seconds
 * (a Grit save may shrug it off). At most {@link #GLYPH_MOST} lie at once, each for {@link #GLYPH_TICKS}.</li>
 * <li><b>Charm</b>: a calming charm on the beast or person you are looking at ({@link MonsterKinds#BEASTS},
 * {@link MonsterKinds#PEOPLE}): it forgets its quarrel and leaves off for {@link #CALM_TICKS}. The dead, the spirits, the
 * cursed, the corpse-eaters and the brutes have no mind to calm; a Wits save may turn it away.</li>
 * </ul>
 * Every sign costs the same two things: a wait of its own ({@link #COOLDOWN}) and a little wind (food exhaustion,
 * {@link #WIND}), and none can be made with an empty belly ({@link #MIN_FOOD}). A sign is a Ranger's work: it gives Ranger
 * experience, at most once every {@link #XP_EVERY} ticks per sign.
 * <p>
 * Signs need a master of magic (Andy, 2026-12-02: the Hunter learns "signs if they multiclass mage or warlock"): a sign is
 * learned and made only by a Hunter who holds Mage or Warlock as their other class, first or second ({@link #open}).
 * Without it the tree shows the signs locked ({@link #learnable}) and a sign key, or a try at learning one, is refused with
 * a line on the action bar that points to the class page ({@link #refuse}). The roll tricks that are signs (the glyph and
 * the ring of flame, {@link HunterRolls}) obey the same rule. How strong a sign is grows with the Hunter's adrenaline, a
 * silver blade drawn and the body's mutations ({@link HunterWays#signStrength}).
 * <p>
 * Each sign has a strong form, made by holding its key, and pick-one upgrades on the tree ({@link HunterStrongSigns}, RPG
 * classes patch 2); both are sign work too ({@link #SIGN_WORK}). The upgrades change the plain signs here as well, through
 * {@link HunterStrongSigns}' helpers, and the glyph stones set in the hunter's sword and armour strengthen one side of each
 * ({@link GlyphStones}). A sign made tells the lodges ({@link HunterLodges#signed}).
 */
public final class HunterSigns {
	public static final String SHOVE = "hunter_shove", FLAME = "hunter_flame", WARD = "hunter_ward", GLYPH = "hunter_glyph",
		CHARM = "hunter_charm";
	/** The tree perk behind each sign, in key order. */
	public static final List<String> SIGNS = List.of(SHOVE, FLAME, WARD, GLYPH, CHARM);
	/**
	 * Every tree perk that is sign work: the five signs, the two roll tricks made with signs, and the signs' strong forms and
	 * upgrades ({@link HunterStrongSigns#PERKS}). All of it wants a master of magic's class ({@link #open}).
	 */
	static final java.util.Set<String> SIGN_WORK = signWork();
	/** Why the tree won't take a rank of sign work without a master of magic's class (a translation key). */
	public static final String BLOCKED = "gui.jaymoskingdoms.classtree.blocked.signs";
	/** The action-bar line for a sign refused for want of Mage or Warlock (a hint card: H opens the class page). */
	public static final String NEED_MAGIC = "message.jaymoskingdoms.hunter.signs_need_magic";
	/** The same player is told {@link #NEED_MAGIC} again no sooner than this (ticks). */
	static final int TELL_EVERY = 60;

	/** The wait after each sign (ticks), in key order. */
	static final int[] COOLDOWN = {60, 80, 800, 160, 400};
	/** The wind each sign costs (food exhaustion, in key order); four is a full point of hunger. */
	static final float[] WIND = {0.8F, 1.2F, 1.5F, 1.0F, 0.8F};
	/** A hunter with less food than this can't make a sign (creative players always can). */
	static final int MIN_FOOD = 4;
	/** Ranger experience for a sign, at most this often (ticks) per sign. */
	static final int XP = 1;
	static final long XP_EVERY = 100L;

	/** Shove: how far, the cone (cosine of the half-angle), the push, the lift, and the share a brute or a heavy creature gives. */
	static final double SHOVE_RANGE = 5.0, SHOVE_COS = 0.7, SHOVE_PUSH = 1.0, SHOVE_LIFT = 0.25;
	static final float SHOVE_BRUTE = 0.5F, SHOVE_HEAVY = 0.15F;
	/** A creature this healthy (or a boss) is heavy. */
	static final float HEAVY_HEALTH = 60.0F;
	/** Flame: how far, the cone, the harm, and how long the foes burn (seconds). */
	static final double FLAME_RANGE = 4.0, FLAME_COS = 0.75;
	static final float FLAME_DAMAGE = 2.0F, FLAME_BURN = 3.0F;
	/** Ward: the absorption step (1 is eight points, a few blows) and how long it lasts (ticks). */
	static final int WARD_AMP = 1, WARD_TICKS = 20 * 30;
	/** Glyph: how far ahead it can be laid, how many at once, how long one lies, how near a foe sets it off, and the root (ticks, slowness step). */
	static final double GLYPH_REACH = 5.0, GLYPH_TRIGGER = 1.4;
	static final int GLYPH_MOST = 2, GLYPH_TICKS = 20 * 45, ROOT_TICKS = 70, ROOT_AMP = 6;
	/** Charm: how far the one charmed can be, and how long it is calmed (ticks). */
	static final double CHARM_REACH = 8.0;
	static final int CALM_TICKS = 20 * 20;

	/** The colours of the signs, in key order: a pale wind, an ember, a gold ward, a green glyph, a soft green charm. */
	static final int[] COLOUR = {0xDDEEFF, 0xFF8A2A, 0xE8D890, 0x7FBF5F, 0x9FD8A0};

	/** A key was pressed: which sign (0 to 4). */
	public record Sign(int which) implements CustomPacketPayload {
		public static final Type<Sign> TYPE = new Type<>(JaymosKingdoms.id("hunter_sign"));
		public static final StreamCodec<ByteBuf, Sign> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Sign::which, Sign::new);

		@Override
		public Type<Sign> type() {
			return TYPE;
		}
	}

	/** A glyph lying on the ground: how big (a share of {@link #GLYPH_TRIGGER}) and how strong its hold (a share of {@link #ROOT_TICKS}). */
	private record Laid(ServerLevel level, UUID owner, Vec3 at, long until, float size, float strength) {
	}

	private static final List<Laid> GLYPHS = new ArrayList<>();
	/** Creatures calmed, until when (game time); kept by id, cleared when they die, are hurt, or the time is up. */
	private static final Map<UUID, Calmed> CALMED = new HashMap<>();
	/** When each sign is ready again, per player (game time). */
	private static final Map<UUID, long[]> READY = new HashMap<>();

	private record Calmed(Mob mob, long until) {
	}

	private HunterSigns() {
	}

	private static java.util.Set<String> signWork() {
		java.util.Set<String> work = new java.util.HashSet<>(List.of(SHOVE, FLAME, WARD, GLYPH, CHARM, HunterRolls.GLYPH, HunterRolls.FLAME));
		work.addAll(HunterStrongSigns.PERKS);
		return java.util.Set.copyOf(work);
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Sign.TYPE, Sign.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Sign.TYPE, (payload, context) -> make(context.player(), payload.which()));
		ServerTickEvents.END_SERVER_TICK.register(HunterSigns::tick);
		// a calm holds only while it is let be: hurt a calmed creature and it fights back
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && !CALMED.isEmpty()) {
				CALMED.remove(entity.getUUID());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			READY.remove(handler.player.getUUID());
			TOLD.remove(handler.player.getUUID());
			GLYPHS.removeIf(g -> g.owner().equals(handler.player.getUUID()));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GLYPHS.clear();
			CALMED.clear();
			READY.clear();
			TOLD.clear();
		});
	}

	/** When each player was last told {@link #NEED_MAGIC} (game time). */
	private static final Map<UUID, Long> TOLD = new HashMap<>();

	/** Whether {@code player} has learned sign {@code which} and may make it (creative players have them all). */
	public static boolean knows(Player player, int which) {
		return player.isCreative() || learned(player, which) && open(player);
	}

	/** Whether {@code player} holds a rank of sign {@code which}, whether or not they may make it now (both sides). */
	public static boolean learned(Player player, int which) {
		return which >= 0 && which < SIGNS.size() && ClassTrees.has(player, SIGNS.get(which)) > 0;
	}

	/**
	 * Whether signs are open to {@code player} (both sides): the Hunter class, and Mage or Warlock held as their other class,
	 * either first or second (Andy's ruling, 2026-12-02).
	 */
	public static boolean open(Player player) {
		if (player.isCreative()) {
			return true;
		}
		java.util.List<PlayerClass> held = Classes.both(player);
		return Rangers.hunter(player) && (held.contains(PlayerClass.MAGE) || held.contains(PlayerClass.WARLOCK));
	}

	/** Whether the tree may give {@code player} a rank of perk {@code key}: anything but sign work, which wants {@link #open}. */
	public static boolean learnable(Player player, String key) {
		return !SIGN_WORK.contains(key) || open(player);
	}

	/** Tells {@code player} a sign wants a master of magic's class: a line on the action bar and a dull sound, not too often. */
	public static void refuse(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long last = TOLD.get(player.getUUID());
		if (last != null && now - last < TELL_EVERY && now >= last) {
			return;
		}
		TOLD.put(player.getUUID(), now);
		player.sendOverlayMessage(Component.translatable(NEED_MAGIC));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.7F);
	}

	/** The sign key {@code which} was pressed: the server checks it is theirs, ready and affordable, then makes it. */
	private static void make(ServerPlayer player, int which) {
		if (!able(player, which) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		boolean made = switch (which) {
			case 0 -> shove(player, level);
			case 1 -> flame(player, level);
			case 2 -> ward(player, level);
			case 3 -> glyph(player, level);
			default -> charm(player, level);
		};
		if (made) {
			spent(player, which, 1.0F, 1.0F);
		}
	}

	/**
	 * Whether {@code player} may make sign {@code which} now (its plain or its strong form): able to move, the sign theirs
	 * (refused on the action bar for want of a master of magic's class), its wait over, and a belly not empty.
	 */
	static boolean able(ServerPlayer player, int which) {
		if (which < 0 || which >= SIGNS.size() || !player.isAlive() || player.isSpectator() || Downed.isDowned(player)
			|| HeldFast.locked(player) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (!knows(player, which)) {
			if (learned(player, which)) {
				// (Andy's ruling) the rank is there, but no master of magic's class to make it with
				refuse(player);
			}
			return false;
		}
		long now = level.getGameTime();
		long[] ready = READY.computeIfAbsent(player.getUUID(), id -> new long[SIGNS.size()]);
		if (ready[which] > now) {
			if (ready[which] - now > 10) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.3F, 0.6F);
			}
			return false;
		}
		if (!player.isCreative() && player.getFoodData().getFoodLevel() < MIN_FOOD) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hunter.winded"));
			return false;
		}
		return true;
	}

	/**
	 * Sign {@code which} was made: its wait ({@code waitShare} of {@link #COOLDOWN}), its wind ({@code windShare} of
	 * {@link #WIND}), Ranger experience, and the lodges' ways ({@link HunterLodges#signed}).
	 */
	static void spent(ServerPlayer player, int which, float waitShare, float windShare) {
		waitFor(player, which, Math.round(COOLDOWN[which] * waitShare));
		if (windShare > 0.0F) {
			player.causeFoodExhaustion(WIND[which] * windShare);
		}
		ClassTrees.giveEvery(player, PlayerClass.HUNTER, XP, SIGNS.get(which), XP_EVERY);
		HunterLodges.signed(player, which);
	}

	/** Sign {@code which} can't be made again by {@code player} for {@code ticks} from now. */
	static void waitFor(ServerPlayer player, int which, long ticks) {
		long[] ready = READY.computeIfAbsent(player.getUUID(), id -> new long[SIGNS.size()]);
		ready[which] = player.level().getGameTime() + ticks;
	}

	/** Every sign of {@code player}'s but {@code made} has what is left of its wait cut to {@code keep} of it. */
	static void cutWaits(ServerPlayer player, int made, float keep) {
		long[] ready = READY.get(player.getUUID());
		if (ready == null) {
			return;
		}
		long now = player.level().getGameTime();
		for (int i = 0; i < ready.length; i++) {
			if (i != made && ready[i] > now) {
				ready[i] = now + Math.round((ready[i] - now) * keep);
			}
		}
	}

	/** The foes in the cone in front of {@code player}: within {@code range}, inside {@code cos} of the look, in sight. */
	static List<LivingEntity> cone(ServerPlayer player, ServerLevel level, double range, double cos) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : CombatArts.foes(level, player, player.getBoundingBox().inflate(range))) {
			Vec3 to = e.position().add(0.0, e.getBbHeight() / 2.0, 0.0).subtract(eye);
			if (to.length() <= range && to.normalize().dot(look) >= cos && player.hasLineOfSight(e)) {
				out.add(e);
			}
		}
		return out;
	}

	static boolean heavy(LivingEntity e) {
		return BossBars.boss(e) || e.getMaxHealth() >= HEAVY_HEALTH;
	}

	// ---- the signs --------------------------------------------------------------------------------------------------------

	/** Shove: a cone of force; the same wind as the pack's gust bellows and staff of gales, a smaller breath of it. */
	private static boolean shove(ServerPlayer player, ServerLevel level) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = look.multiply(1.0, 0.0, 1.0);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		float strength = HunterWays.signStrength(player);
		// (a shove glyph stone) a wider shove: further, and a broader cone
		float wider = HunterStrongSigns.wider(player);
		double range = SHOVE_RANGE * wider, cos = Math.max(0.3, SHOVE_COS - (wider - 1.0F) * 0.5);
		for (LivingEntity e : cone(player, level, range, cos)) {
			push(e, flat, strength);
			HunterStrongSigns.shoved(player, level, e);
		}
		Vec3 from = player.getEyePosition().add(look.scale(0.8)).subtract(0.0, 0.3, 0.0);
		Fx.wave(level, from, look, range, 2.0F * wider, COLOUR[0], 12);
		for (int i = 1; i <= 4; i++) {
			Vec3 p = player.getEyePosition().add(look.scale(i));
			level.sendParticles(ParticleTypes.GUST, p.x, p.y, p.z, 1, 0.2 * i, 0.2 * i, 0.2 * i, 0.0);
		}
		Casting.gesture(player, Casting.Gesture.PUSH, COLOUR[0]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.8F, 1.1F);
		return true;
	}

	/** A shove's push on {@code e} along {@code flat} (a level unit): brutes go half as far, the heavy barely stir. */
	static void push(LivingEntity e, Vec3 flat, float strength) {
		float share = (heavy(e) ? SHOVE_HEAVY : MonsterKinds.is(e, MonsterKinds.BRUTES) ? SHOVE_BRUTE : 1.0F) * strength;
		e.push(flat.x * SHOVE_PUSH * share, SHOVE_LIFT * share, flat.z * SHOVE_PUSH * share);
		e.syncVelocity = true;
	}

	/** Flame: a short cone of fire, in the embers' colour; it never lights the ground. */
	private static boolean flame(ServerPlayer player, ServerLevel level) {
		Vec3 look = player.getLookAngle();
		float strength = HunterWays.signStrength(player);
		List<LivingEntity> hit = cone(player, level, FLAME_RANGE, FLAME_COS);
		for (LivingEntity e : hit) {
			HunterStrongSigns.burn(player, level, e, FLAME_DAMAGE * strength, FLAME_BURN * strength);
		}
		HunterStrongSigns.leap(player, level, hit, FLAME_DAMAGE * strength);
		Vec3 from = player.getEyePosition().add(look.scale(0.7)).subtract(0.0, 0.3, 0.0);
		Fx.wave(level, from, look, FLAME_RANGE, 1.6F, COLOUR[1], 10);
		for (int i = 1; i <= 4; i++) {
			Vec3 p = player.getEyePosition().add(look.scale(i * 0.9));
			level.sendParticles(Fx.mote(COLOUR[1], 1.0F), p.x, p.y - 0.2, p.z, 3, 0.15 * i, 0.1 * i, 0.15 * i, 0.01);
		}
		Casting.gesture(player, Casting.Gesture.PUSH, COLOUR[1]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	/** Ward: the same absorption the wards of the staff and the scroll give, a smaller measure of it, on the hunter alone. */
	private static boolean ward(ServerPlayer player, ServerLevel level) {
		int ticks = Math.round(WARD_TICKS * HunterWays.signStrength(player));
		player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, WARD_AMP));
		HunterStrongSigns.warded(player, false, ticks);
		Vec3 feet = player.position();
		Fx.ring(level, feet.add(0.0, 0.1, 0.0), 2.0F, COLOUR[2]);
		Fx.sigil(level, feet.add(0.0, 0.05, 0.0), 1.5F, COLOUR[2], 40);
		Casting.gesture(player, Casting.Gesture.WARD, COLOUR[2]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.6F, 1.7F);
		return true;
	}

	/** Glyph: laid where the look meets the ground within reach (else at the feet); two at once, the older fading first. */
	private static boolean glyph(ServerPlayer player, ServerLevel level) {
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(GLYPH_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getLocation() : player.position();
		lay(player, level, at, 1.0F);
		Casting.gesture(player, Casting.Gesture.GROUND, COLOUR[3]);
		return true;
	}

	/**
	 * A snaring glyph of {@code player}'s laid at {@code at} ({@code size}: its reach, a share of {@link #GLYPH_TRIGGER}): the
	 * Glyph sign's, or a smaller one a roll leaves behind ({@link HunterRolls}). At most {@link #GLYPH_MOST} lie at once, the
	 * older fading first.
	 */
	static void lay(ServerPlayer player, ServerLevel level, Vec3 at, float size) {
		List<Laid> mine = GLYPHS.stream().filter(g -> g.owner().equals(player.getUUID())).toList();
		if (mine.size() >= GLYPH_MOST) {
			GLYPHS.remove(mine.getFirst());
		}
		// (the upgrade and a glyph stone) a glyph that holds longer
		GLYPHS.add(new Laid(level, player.getUUID(), at, level.getGameTime() + GLYPH_TICKS, size,
			HunterWays.signStrength(player) * HunterStrongSigns.glyphTime(player)));
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) GLYPH_TRIGGER * size, COLOUR[3], 40);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.6F, 1.5F);
	}

	/** Whether {@code e} can be calmed: a beast or a person with a mind to change, not a boss. */
	static boolean calmable(LivingEntity e) {
		if (!(e instanceof Mob) || e instanceof Player || heavy(e)) {
			return false;
		}
		for (String mindless : List.of(MonsterKinds.DEAD, MonsterKinds.CORPSE_EATERS, MonsterKinds.SPIRITS, MonsterKinds.CURSED, MonsterKinds.BRUTES)) {
			if (MonsterKinds.is(e, mindless)) {
				return false;
			}
		}
		return MonsterKinds.is(e, MonsterKinds.BEASTS) || MonsterKinds.is(e, MonsterKinds.PEOPLE);
	}

	/** Charm: the beast or person in the look is calmed, if its mind is turned (a Wits save). False when there was nothing to calm. */
	private static boolean charm(ServerPlayer player, ServerLevel level) {
		LivingEntity sighted = Arcana.sighted(player);
		if (!(sighted instanceof Mob mob) || !calmable(mob) || mob.distanceTo(player) > CHARM_REACH) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hunter.no_charm"));
			return false;
		}
		Casting.gesture(player, Casting.Gesture.GIVE, COLOUR[4]);
		if (Saves.resist(mob, Saves.Kind.CHARM)) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6F, 0.7F);
			return true;
		}
		long until = level.getGameTime() + Math.round(CALM_TICKS * HunterWays.signStrength(player) * HunterStrongSigns.charmTime(player));
		calm(mob, until);
		calmed(level, mob);
		// (the upgrade) the charm spreads to one more near the first
		Mob next = HunterStrongSigns.spread(player, level, mob, HunterSigns::calmable);
		if (next != null) {
			calm(next, until);
			calmed(level, next);
		}
		return true;
	}

	/** The look and sound of a calm taking {@code mob}. */
	private static void calmed(ServerLevel level, Mob mob) {
		Fx.sigil(level, mob.position().add(0.0, 0.05, 0.0), 1.0F, COLOUR[4], 30);
		level.sendParticles(Fx.mote(COLOUR[4], 1.0F), mob.getX(), mob.getY(0.8), mob.getZ(), 8, 0.3, 0.3, 0.3, 0.01);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.0F);
	}

	/** {@code mob} forgets its quarrel and leaves off until game time {@code until}. */
	static void calm(Mob mob, long until) {
		CALMED.put(mob.getUUID(), new Calmed(mob, until));
		quiet(mob);
	}

	/** Whether {@code mob} is under a calming charm now. */
	public static boolean calmed(Mob mob) {
		Calmed c = CALMED.get(mob.getUUID());
		return c != null && c.until() > mob.level().getGameTime();
	}

	private static void quiet(Mob mob) {
		mob.setTarget(null);
		if (mob instanceof NeutralMob neutral) {
			neutral.stopBeingAngry();
		}
		mob.setLastHurtByMob(null);
		mob.getNavigation().stop();
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!CALMED.isEmpty()) {
			for (Iterator<Calmed> it = CALMED.values().iterator(); it.hasNext(); ) {
				Calmed c = it.next();
				if (!c.mob().isAlive() || c.until() <= c.mob().level().getGameTime()) {
					it.remove();
				} else if (c.mob().getTarget() != null || c.mob().getTarget() == null && c.mob() instanceof NeutralMob n && n.isAngry()) {
					quiet(c.mob());
				}
			}
		}
		if (GLYPHS.isEmpty()) {
			return;
		}
		for (Iterator<Laid> it = GLYPHS.iterator(); it.hasNext(); ) {
			Laid g = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(g.owner());
			long now = g.level().getGameTime();
			if (owner == null || owner.level() != g.level() || now >= g.until()) {
				it.remove();
				continue;
			}
			double reach = GLYPH_TRIGGER * g.size();
			if (now % 40 == 0) {
				Fx.sigil(g.level(), g.at().add(0.0, 0.05, 0.0), (float) reach, COLOUR[3], 40);
			}
			if (now % 4 != 0) {
				continue;
			}
			List<LivingEntity> near = CombatArts.foes(g.level(), owner, new AABB(g.at(), g.at()).inflate(reach, 1.0, reach).move(0.0, 0.5, 0.0));
			if (near.isEmpty()) {
				continue;
			}
			it.remove();
			snare(g, near);
		}
	}

	/** A glyph sprung: every foe on it is rooted, unless a Grit save shrugs the hold off. */
	private static void snare(Laid g, List<LivingEntity> foes) {
		ServerLevel level = g.level();
		for (LivingEntity foe : foes) {
			if (!Saves.resist(foe, Saves.Kind.HOLD)) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, Math.round(ROOT_TICKS * g.strength()), ROOT_AMP));
				foe.setDeltaMovement(0.0, foe.getDeltaMovement().y, 0.0);
				foe.syncVelocity = true;
			}
		}
		Fx.blast(level, g.at().add(0.0, 0.3, 0.0), (float) GLYPH_TRIGGER * g.size(), COLOUR[3]);
		Fx.ring(level, g.at().add(0.0, 0.1, 0.0), (float) GLYPH_TRIGGER * g.size(), COLOUR[3]);
		level.playSound(null, g.at().x, g.at().y, g.at().z, SoundEvents.VINE_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
	}
}
