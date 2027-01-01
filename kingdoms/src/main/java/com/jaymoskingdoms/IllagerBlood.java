package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.reaped.Reaped;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11, nonhuman starts b5 and b6) The illager blood ({@link Heritage.Kind#ILLAGER}): born among the illagers
 * (the life story's "raised by another people" road makes you one, and they pass to your children).
 * <ul>
 * <li><b>Body:</b> an illager-born player is drawn as an illager, at an illager's height ({@link #SCALE_UP}: 1.95 against a
 * player's 1.8; the drawing is the client's {@code IllagerPlayerBody}). Their MCA Size and Width are held at the middle
 * ({@link BodySizes}), so the body is the illager's and no slider's.</li>
 * <li><b>Gifts:</b> the illager tongue is native to them ({@link IllagerTongue#points}), and axes and crossbows strike
 * {@link #STEEL} harder ({@link #dealt}).</li>
 * <li><b>Tongue:</b> raised on the illager tongue, they grew up with only half the land's ({@link Languages#homeStart}), so
 * townsfolk can't talk with them, beyond trade and gestures, until they learn the rest; a village's librarians and clerics
 * speak the illager tongue with them ({@link Languages#learned}).</li>
 * <li><b>Flaws:</b> iron golems go for them on sight ({@link #golemGoal}), and so do a realm's guards unless the realm
 * vouches for them ({@link #hunted}: standing of {@link #VOUCHED_STANDING} or more with it, which MCA's hearts from its
 * people count towards, or sworn to it), and a full mask hides it ({@link Prejudice#masked}). Townsfolk mind them as hard as
 * a half-orc ({@link #PREJUDICE}).</li>
 * <li><b>Folk:</b> the living illagers (camps, patrols, raids, a Ravager and an evoker's vexes) leave them be unless struck
 * ({@link #spares}); the reaped, the dead illagers, still fight them. They talk with them as one of their own ({@link #kin}):
 * at peace and trusting from the first word, with no parley.</li>
 * <li><b>Voice:</b> their hurt and death cries are an illager's ({@link #hurtSound}, {@code PlayerIllagerVoiceMixin}).</li>
 * <li><b>Fold arms:</b> a gesture on the ] wheel (Jaymo's Powers shares its slot, {@code fold_arms_*} in the object share):
 * the arms crossed the way an idle illager stands, with an illager's mutter now and then, until they move or act.</li>
 * </ul>
 */
public final class IllagerBlood {
	/** An illager-born player's height over a player's: a vanilla illager is 1.95 tall, a player 1.8 (an attribute share). */
	public static final double SCALE_UP = 1.95 / 1.8 - 1.0;
	/** How much harder their axes and crossbows strike (a share). */
	static final float STEEL = 0.15F;
	/** How far from human townsfolk hold them to be: a half-orc's degree ({@link GreenskinLife#DEGREE}). */
	static final int PREJUDICE = GreenskinLife.DEGREE;
	/** The standing with a realm (Reputation, "friendly" and over) at which it vouches for them to its guards. */
	static final int VOUCHED_STANDING = 100;
	/** A struck illager (and those near it) holds the blow against them this long (ticks), and how far its kin hear of it. */
	static final long GRUDGE_TICKS = 20L * 120L;
	static final double GRUDGE_RANGE = 24.0;
	/** Golems look for them this far (blocks), every this many ticks, as the target goal's interval. */
	static final int GOLEM_INTERVAL = 10;
	/** Folded arms end when they move this far (blocks) from where they folded them; how often it's looked at (ticks). */
	static final double FOLD_MOVE = 0.35;
	static final int FOLD_LOOK = 2;
	/** The idle mutter while folded: the least and most ticks between, and how loud and how low. */
	static final int MUTTER_MIN = 120, MUTTER_SPREAD = 160;
	static final float MUTTER_VOLUME = 0.8F, MUTTER_PITCH = 1.0F;

	/** Whether the player has their arms folded, seen by everyone. Not saved. */
	public static final AttachmentType<Boolean> FOLDED = AttachmentRegistry.create(JaymosKingdoms.id("illager_folded"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client to server: fold (or unfold) the arms, from Jaymo's Powers' ] wheel. */
	public record FoldArms() implements CustomPacketPayload {
		public static final Type<FoldArms> TYPE = new Type<>(JaymosKingdoms.id("illager_fold_arms"));
		public static final StreamCodec<ByteBuf, FoldArms> CODEC = StreamCodec.unit(new FoldArms());

		@Override
		public Type<FoldArms> type() {
			return TYPE;
		}
	}

	/** A living illager → when it stops holding a blow of theirs against an illager-born player (game time). */
	private static final Map<UUID, Long> GRUDGES = new HashMap<>();
	/** A player with folded arms → where they folded them, and when the next mutter is due (game time). */
	private static final Map<UUID, Vec3> FOLDED_AT = new HashMap<>();
	private static final Map<UUID, Long> MUTTER_AT = new HashMap<>();

	private IllagerBlood() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(FoldArms.TYPE, FoldArms.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(FoldArms.TYPE, (payload, context) -> fold(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(IllagerBlood::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> struck(entity, source));
		ServerLivingEntityEvents.AFTER_DEATH.register(IllagerBlood::struck);
		// every iron golem looks for them on sight
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof IronGolem golem && !golem.isPlayerCreated()) {
				golemGoal(golem);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GRUDGES.clear();
			FOLDED_AT.clear();
			MUTTER_AT.clear();
		});
	}

	// ---- who they are -------------------------------------------------------------------------------------------------

	/** {@code player} is illager-born. */
	public static boolean has(Player player) {
		return Heritage.is(player, Heritage.Kind.ILLAGER);
	}

	/** Whether the illager drawn for {@code id} is a pillager (crossbow-built) rather than a vindicator: by their id, so it's the same on every client and server. */
	public static boolean pillager(UUID id) {
		return (id.getLeastSignificantBits() & 1L) == 0L;
	}

	/** (Heritage#attributes) Their height, put on illager-born players and taken off anyone else. */
	static void attributes(ServerPlayer player, Heritage.@Nullable Kind kind) {
		Skills.modifier(player, Attributes.SCALE, "heritage_illager_scale", kind == Heritage.Kind.ILLAGER ? SCALE_UP : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	// ---- gifts ---------------------------------------------------------------------------------------------------------

	/** (Heritage#dealt) A blow by {@code striker} with an axe in hand, or a bolt from a crossbow, lands {@link #STEEL} harder if they're of the blood. */
	static float dealt(LivingEntity striker, DamageSource source, float amount) {
		if (VillagerHeritage.of(striker) != Heritage.Kind.ILLAGER) {
			return amount;
		}
		ItemStack weapon = source.getWeaponItem();
		return weapon != null && (weapon.is(ItemTags.AXES) || weapon.is(Items.CROSSBOW)) ? amount * (1.0F + STEEL) : amount;
	}

	// ---- flaws ---------------------------------------------------------------------------------------------------------

	/** {@code p} is plainly an illager to those who look: illager-born, and not behind a full mask. */
	static boolean sighted(ServerPlayer p) {
		return has(p) && !p.isCreative() && !p.isSpectator() && !Prejudice.masked(p);
	}

	/** An iron golem (not a player's) goes for them on sight, as for any monster. */
	private static void golemGoal(IronGolem golem) {
		((MobAccessor) golem).jaymoskingdoms$targets().addGoal(2, new NearestAttackableTargetGoal<>(golem, Player.class, GOLEM_INTERVAL, true, false,
			(target, level) -> target instanceof ServerPlayer p && sighted(p)));
	}

	/**
	 * Whether a guard of realm {@code faction} goes for {@code player} on sight (Folk's own target goal, MCA's guards in the
	 * realm's service, a Folk's sweep): illager-born, unmasked, and the realm doesn't vouch for them ({@link #vouched}).
	 */
	public static boolean hunted(ServerPlayer player, int faction) {
		return faction >= 0 && sighted(player) && !vouched(player, faction);
	}

	/**
	 * The realm speaks for them: it thinks well of them ({@link #VOUCHED_STANDING}, its people's hearts included, as
	 * {@link Reputation#get} counts them), or they are sworn to it.
	 */
	static boolean vouched(ServerPlayer player, int faction) {
		if (Reputation.get(player, faction) >= VOUCHED_STANDING) {
			return true;
		}
		MinecraftServer server = player.level().getServer();
		Faction realm = server == null ? null : Factions.get(server, faction);
		return realm != null && realm.member(player.getUUID()) != null;
	}

	// ---- the living illagers leave them be -------------------------------------------------------------------------------

	/** {@code e} is a living illager's: an illager (not a reaped one), a Ravager, or the vex of such an illager. */
	static boolean livingIllager(LivingEntity e) {
		if (e instanceof Reaped) {
			return false;
		}
		if (e instanceof Vex vex) {
			return vex.getOwner() instanceof AbstractIllager owner && !(owner instanceof Reaped);
		}
		return e instanceof AbstractIllager || e instanceof Ravager;
	}

	/**
	 * (ThrallTargetMixin) A living illager doesn't go for an illager-born player unless they struck it, or one of its kin
	 * beside it, lately. The reaped still do.
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!(target instanceof Player player) || !livingIllager(attacker) || !has(player)) {
			return false;
		}
		if (attacker instanceof Mob mob && mob.getLastHurtByMob() == target) {
			return false;
		}
		Long until = GRUDGES.get(attacker.getUUID());
		return until == null || until <= attacker.level().getGameTime();
	}

	/**
	 * (Dege, 2026-12-12: "they should also instantly treat me as one of theirs") {@code illager}, a living illager who
	 * speaks, takes {@code player} for one of its own: they're illager-born and it holds no blow of theirs against them
	 * ({@link #spares}). Its talk card opens at peace and trusting ({@link IllagerTalk#regard}), and a hail it would
	 * have parleyed is answered as kin's ({@link Hails}).
	 */
	public static boolean kin(LivingEntity illager, Player player) {
		return IllagerTongue.speaker(illager) && spares(illager, player);
	}

	/** An illager-born player struck {@code victim}: it, and the illagers by it, hold it against them for a while. */
	private static void struck(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || !has(player) || !livingIllager(victim) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		long until = level.getGameTime() + GRUDGE_TICKS;
		GRUDGES.put(victim.getUUID(), until);
		AABB near = victim.getBoundingBox().inflate(GRUDGE_RANGE);
		for (LivingEntity kin : level.getEntitiesOfClass(LivingEntity.class, near, IllagerBlood::livingIllager)) {
			GRUDGES.put(kin.getUUID(), until);
		}
	}

	// ---- their voice ---------------------------------------------------------------------------------------------------

	/** (PlayerIllagerVoiceMixin) The cry {@code player} makes when hurt, if they're illager-born: a pillager's or a vindicator's. */
	public static @Nullable SoundEvent hurtSound(Player player) {
		return !has(player) ? null : pillager(player.getUUID()) ? SoundEvents.PILLAGER_HURT : SoundEvents.VINDICATOR_HURT;
	}

	/** (PlayerIllagerVoiceMixin) The cry {@code player} makes dying, if they're illager-born. */
	public static @Nullable SoundEvent deathSound(Player player) {
		return !has(player) ? null : pillager(player.getUUID()) ? SoundEvents.PILLAGER_DEATH : SoundEvents.VINDICATOR_DEATH;
	}

	private static SoundEvent ambient(Player player) {
		return pillager(player.getUUID()) ? SoundEvents.PILLAGER_AMBIENT : SoundEvents.VINDICATOR_AMBIENT;
	}

	// ---- folded arms ---------------------------------------------------------------------------------------------------

	/** A tap of the Fold arms gesture: arms folded now, or down again. */
	private static void fold(ServerPlayer player) {
		if (!has(player) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (player.getAttachedOrElse(FOLDED, false)) {
			unfold(player);
			return;
		}
		if (Downed.isDowned(player) || player.isSleeping() || player.isPassenger() || player.isInWater() || player.isUsingItem() || !player.onGround()) {
			return;
		}
		player.setAttached(FOLDED, true);
		FOLDED_AT.put(player.getUUID(), player.position());
		mutter(player);
	}

	private static void unfold(ServerPlayer player) {
		player.removeAttached(FOLDED);
		FOLDED_AT.remove(player.getUUID());
		MUTTER_AT.remove(player.getUUID());
	}

	/** An illager's mutter from them, and when the next one's due. */
	private static void mutter(ServerPlayer player) {
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), ambient(player), SoundSource.PLAYERS, MUTTER_VOLUME,
			MUTTER_PITCH + (player.getRandom().nextFloat() - 0.5F) * 0.2F);
		MUTTER_AT.put(player.getUUID(), level.getGameTime() + MUTTER_MIN + player.getRandom().nextInt(MUTTER_SPREAD));
	}

	private static void tick(MinecraftServer server) {
		if (FOLDED_AT.isEmpty() || server.getTickCount() % FOLD_LOOK != 0) {
			return;
		}
		for (UUID id : java.util.List.copyOf(FOLDED_AT.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				FOLDED_AT.remove(id);
				MUTTER_AT.remove(id);
				continue;
			}
			if (!has(player) || !player.isAlive() || acted(player, FOLDED_AT.get(id))) {
				unfold(player);
				continue;
			}
			Long next = MUTTER_AT.get(id);
			if (next != null && player.level().getGameTime() >= next) {
				mutter(player);
			}
		}
	}

	/** They've moved, struck, used something, been hurt, crouched, or gone to sleep or into the water: the arms come down. */
	private static boolean acted(ServerPlayer player, @Nullable Vec3 from) {
		return from == null || player.position().distanceToSqr(from) > FOLD_MOVE * FOLD_MOVE || player.isSwinging() || player.isUsingItem()
			|| player.hurtTime > 0 || player.isShiftKeyDown() || player.isSprinting() || player.isSleeping() || player.isPassenger() || player.isInWater()
			|| !player.onGround() || Downed.isDowned(player);
	}
}
