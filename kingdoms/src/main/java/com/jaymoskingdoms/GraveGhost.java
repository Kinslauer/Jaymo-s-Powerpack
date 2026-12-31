package com.jaymoskingdoms;

import com.jaymoskingdoms.beasts.Acting;
import com.jaymoskingdoms.beasts.Beasts;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ghost at a fresh grave, drawn from the ghost Blockbench model Andy gave us (a person's shape in pale see-through
 * blue, hanging a little off the ground and bobbing). For {@link #LINGER_DAYS} nights after a bearer buries someone
 * ({@link Bearers#GRAVES}), they stand over their own mound from dusk to dawn, while anyone is near enough to see
 * ({@link #SHOW_RANGE}): not yet gone to be weighed. They harm nobody and nothing harms them; they watch whoever comes
 * by, and say a few words if spoken to (right-click). Give one a flower or a candle and it thanks you and goes for good:
 * a little experience, and a little of its settlement's good opinion. Leave it be and it simply stops coming after its
 * last night. Ghosts are never saved with the world: each night's is raised anew from the grave's record.
 * <p>Only those who can see the dead see one ({@link Mana#seesGhosts}): to anyone else it is never there, nor its motes,
 * so nobody else can speak to it or hear it.
 */
public class GraveGhost extends PathfinderMob implements Acting {
	/** How many nights after the burial it stands at its grave. */
	static final long LINGER_DAYS = 3;
	/** It rises while a player is this near its grave, and goes when none is within {@link #LEAVE_RANGE}. */
	static final double SHOW_RANGE = 40.0, LEAVE_RANGE = 64.0;
	/** How often the graves are looked over, and a ghost checks whether to go (ticks). */
	static final int CHECK_EVERY = 40;
	/** What laying one to rest earns: experience, and reputation with its settlement. */
	static final int REST_XP = 12, REST_REP = 2;
	/** Lines in the language file: what it says to an empty hand, and its thanks. */
	static final int IDLE_LINES = 5, THANKS_LINES = 3;
	/** Its light, for its words and the motes it leaves: ice blue (Andy, 2026-12-17). */
	static final int COLOR = 0xB4F0FF;

	/** The graves (their headstones) whose dead have been laid to rest, on the Overworld. */
	static final AttachmentType<List<Long>> RESTED = AttachmentRegistry.create(JaymosKingdoms.id("ghosts_rested"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** The ghost standing at each grave (by its headstone) tonight. */
	private static final Map<Long, UUID> STANDING = new HashMap<>();

	/** Its grave's headstone and settlement; with none (a spawn egg's) it only waits for morning. */
	private long grave;
	private int realm = -1;
	private boolean hasGrave;

	public GraveGhost(EntityType<? extends GraveGhost> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.setPermanentlyInvulnerable(true);
		this.setSilent(true);
		this.xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GraveGhost::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STANDING.clear());
	}

	// ---- raising them --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (Beasts.GRAVE_GHOST == null || level.getGameTime() % CHECK_EVERY != 0 || !level.isDarkOutside()) {
			return;
		}
		List<Bearers.Grave> graves = level.getAttachedOrElse(Bearers.GRAVES, List.of());
		if (graves.isEmpty()) {
			return;
		}
		long day = Production.day(server);
		List<Long> rested = level.getAttachedOrElse(RESTED, List.of());
		for (Bearers.Grave g : graves) {
			if (day - g.day() > LINGER_DAYS || rested.contains(g.head())) {
				continue;
			}
			BlockPos head = g.headPos();
			UUID standing = STANDING.get(g.head());
			if (standing != null && level.getEntity(standing) instanceof GraveGhost ghost && ghost.isAlive()) {
				continue;
			}
			if (!com.jaymoskingdoms.Loaded.made(level, head) || level.getNearestPlayer(head.getX() + 0.5, head.getY(), head.getZ() + 0.5, SHOW_RANGE, GraveGhost::seer) == null) {
				continue;
			}
			raise(level, g);
		}
	}

	private static void raise(ServerLevel level, Bearers.Grave g) {
		GraveGhost ghost = Beasts.GRAVE_GHOST.create(level, EntitySpawnReason.EVENT);
		if (ghost == null) {
			return;
		}
		BlockPos head = g.headPos(), plot = Bearers.plot(head);
		// over its mound, its back to its own stone
		ghost.snapTo(plot.getX() + 0.5, plot.getY(), plot.getZ() + 0.5, 0.0F, 0.0F);
		ghost.grave = g.head();
		ghost.realm = g.realm();
		ghost.hasGrave = true;
		ghost.setCustomName(g.name());
		level.addFreshEntity(ghost);
		STANDING.put(g.head(), ghost.getUUID());
		motes(level, ghost, 12, 0.6, 0.01);
	}

	/** Someone who can see it. */
	private static boolean seer(Entity entity) {
		return entity instanceof Player player && Mana.seesGhosts(player);
	}

	/** Its motes, shown only to those who can see it. */
	private static void motes(ServerLevel level, GraveGhost ghost, int count, double spread, double speed) {
		for (ServerPlayer viewer : level.players()) {
			if (Mana.seesGhosts(viewer)) {
				level.sendParticles(viewer, Fx.mote(COLOR, 1.0F), false, false, ghost.getX(), ghost.getY() + 1.0, ghost.getZ(), count, 0.25, spread, 0.25,
					speed);
			}
		}
	}

	@Override
	public boolean broadcastToPlayer(ServerPlayer player) {
		// (to anyone who can't see the dead, it isn't sent at all)
		return Mana.seesGhosts(player) && super.broadcastToPlayer(player);
	}

	// ---- one ghost -----------------------------------------------------------------------------------------------------

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 16.0F, 1.0F));
		this.goalSelector.addGoal(2, new RandomLookAroundGoal(this));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.setDeltaMovement(Vec3.ZERO);
		if (this.tickCount % CHILL_CHECK == 0) {
			this.chill(level);
		}
		if (this.tickCount % CHECK_EVERY != 0) {
			return;
		}
		if (!level.isDarkOutside() || level.getNearestPlayer(this.getX(), this.getY(), this.getZ(), LEAVE_RANGE, GraveGhost::seer) == null || this.hasGrave && !this.graveStands(level)) {
			this.fade(level);
		}
	}

	/** The chill (Andy's pick, 2026-12-17): frost ticks, the rest between two for one being, how often it is looked for (ticks). */
	static final int CHILL_FROST = 100, CHILL_REST = 40, CHILL_CHECK = 5;
	/** When each living thing was last chilled (game time). */
	private static final Map<net.minecraft.world.entity.LivingEntity, Long> CHILLED = new java.util.WeakHashMap<>();

	/**
	 * The living who pass through it shiver (frost for {@link #CHILL_FROST} ticks, its overlay on a player's screen) and breathe
	 * out cold, as Jaymo's Powers' player ghosts do to those they drift through.
	 */
	private void chill(ServerLevel level) {
		long now = level.getGameTime();
		for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, this.getBoundingBox())) {
			if (e == this || e instanceof GraveGhost || !e.isAlive() || e.isSpectator() || e instanceof net.minecraft.world.entity.decoration.ArmorStand) {
				continue;
			}
			Long last = CHILLED.get(e);
			if (last != null && now - last < CHILL_REST) {
				continue;
			}
			CHILLED.put(e, now);
			if (e.canFreeze()) {
				e.setTicksFrozen(Math.max(e.getTicksFrozen(), CHILL_FROST));
			}
			Vec3 mouth = e.getEyePosition().add(e.getLookAngle().scale(0.35)).subtract(0.0, 0.1, 0.0);
			Vec3 out = e.getLookAngle().scale(0.04);
			for (int i = 0; i < 4; i++) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, mouth.x, mouth.y, mouth.z, 0, out.x, 0.005, out.z, 1.0);
			}
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, mouth.x, mouth.y, mouth.z, 3, 0.15, 0.1, 0.15, 0.0);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.NEUTRAL, 0.5F, 0.6F);
		}
	}

	/** Its grave is still written down. */
	private boolean graveStands(ServerLevel level) {
		for (Bearers.Grave g : Factions.level(level.getServer()).getAttachedOrElse(Bearers.GRAVES, List.of())) {
			if (g.head() == this.grave) {
				return true;
			}
		}
		return false;
	}

	/** The Reaper harvested it ({@link Reaper}): gone for good, with no thanks and nothing earned. */
	public void reaped(ServerLevel level) {
		if (this.hasGrave) {
			ServerLevel home = Factions.level(level.getServer());
			List<Long> rested = new ArrayList<>(home.getAttachedOrElse(RESTED, List.of()));
			rested.add(this.grave);
			home.setAttached(RESTED, List.copyOf(rested));
		}
		this.fade(level);
	}

	/** It thins out and is gone (until tomorrow night, unless it was laid to rest). */
	private void fade(ServerLevel level) {
		motes(level, this, 16, 0.7, 0.02);
		if (this.hasGrave) {
			STANDING.remove(this.grave, this.getUUID());
		}
		this.discard();
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer serverPlayer) || !(this.level() instanceof ServerLevel level)) {
			return this.level().isClientSide() && hand == InteractionHand.MAIN_HAND ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!offering(stack)) {
			Speech.sayTo(level, this, serverPlayer, Component.translatable("speech.jaymoskingdoms.grave_ghost.idle." + this.getRandom().nextInt(IDLE_LINES)), COLOR);
			return InteractionResult.SUCCESS;
		}
		stack.consume(1, player);
		Speech.sayTo(level, this, serverPlayer, Component.translatable("speech.jaymoskingdoms.grave_ghost.thanks." + this.getRandom().nextInt(THANKS_LINES)),
			COLOR);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.0F, 0.7F);
		ExperienceOrb.award(level, this.position(), REST_XP);
		if (this.hasGrave) {
			ServerLevel home = Factions.level(level.getServer());
			List<Long> rested = new ArrayList<>(home.getAttachedOrElse(RESTED, List.of()));
			rested.add(this.grave);
			// (only graves still written down need remembering)
			List<Long> known = new ArrayList<>();
			for (Bearers.Grave g : home.getAttachedOrElse(Bearers.GRAVES, List.of())) {
				known.add(g.head());
			}
			rested.retainAll(known);
			home.setAttached(RESTED, List.copyOf(rested));
			Faction settlement = Factions.get(level.getServer(), this.realm);
			if (settlement != null) {
				Reputation.change(serverPlayer, settlement, REST_REP);
			}
		}
		this.fade(level);
		return InteractionResult.SUCCESS;
	}

	/** What lays it to rest: a candle, or any flower. */
	private static boolean offering(ItemStack stack) {
		return stack.is(ItemTags.CANDLES)
			|| stack.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().is(BlockTags.FLOWERS);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		// (nothing touches it; only the void and commands unmake it)
		return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, amount);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean shouldShowName() {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	public @Nullable String action() {
		return null;
	}

	@Override
	public int actionAge() {
		return 0;
	}
}
