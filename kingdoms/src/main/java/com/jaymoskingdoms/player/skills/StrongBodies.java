package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.pathing.NpcPace;
import com.jaymoskingdoms.fight.tactics.NpcMight;
import com.jaymoskingdoms.night.undead.SkeletonBodies;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-04): "all characters should grow with strength stat investment, taller and more muscular, so you can see
 * strength at a glance." His answers on the questions page (2026-12-08) set how:
 * <ul>
 * <li>Might drives it: a player's whole Might ({@link Stats#value}, a shadow's drain taken off), an NPC's or a monster's own
 * ({@link NpcMight}). The look follows it fast early and slower late ({@link #look}: Might 40, the Hearth cap, is about
 * two thirds of it).</li>
 * <li>Every humanoid grows: players, every MCA person and Kingdoms folk, and the humanoid monsters (the walking dead,
 * skeletons, piglins, illagers, witches). Children a little ({@link #CHILD_SHARE}).</li>
 * <li>At the full look a body is drawn {@link #HEIGHT} taller (+25%: 2.25 blocks on a 1.8 body) and broader (the client's
 * {@code StrongBodyLook}: shoulders, chest, arms and legs). The height is drawn up, not out: the body isn't made wider for
 * being taller (Andy, 2026-12-09: "the npc bulk looks too wide, they should be taller and less wide"). The box and the eyes
 * grow with it all the way (Andy's pick: "Box 2.07 too, crouch at doors"), so the strongest crouch through a 2-high door.
 * Reach, step and jump are left alone.</li>
 * <li>More Might builds the body slowly, over about an in-game day ({@link #GROW_TICKS}); losing it (a shadow's drain,
 * Redistribute, a respec) shrinks it back in a few seconds ({@link #SHRINK_TICKS}).</li>
 * <li>A power's form (the Great Ape, the web brute, a Xenoform, a size draught, a monster stage: any other size change of
 * {@link #FORM_SIZE} or more on the body) keeps its own size: the build is veiled while it lasts and shows again
 * after, at once ({@link Build#veiled}).</li>
 * </ul>
 * The build is saved on the body and sent to every client ({@link #BUILD}), so a corpse rebuilt from the dead one's saved data
 * keeps it too.
 */
public final class StrongBodies {
	// ===== the knobs ==================================================================================================
	/** How much taller the full look is drawn (Andy: +15%; 2026-12-09 "they should be taller and less wide": +25%). */
	public static final float HEIGHT = 0.25F;
	/** How the look bends toward its top: 1 - (1 - Might share) to this power (Might 40: 0.67 of the look). */
	static final double CURVE = 2.2;
	/** A child's share of the look. */
	static final float CHILD_SHARE = 0.3F;
	/** Built up: most of the way in about this long (ticks, an in-game day); lost: all of it in this long (a few seconds). */
	static final float GROW_TICKS = 24000.0F, SHRINK_TICKS = 60.0F;
	/** Another size change on the body this big or more is a form of its own, and the build stays out of its way. */
	static final double FORM_SIZE = 0.1;
	/** How often a body is looked at (ticks); a look that's moved this far is sent out again. */
	static final int STEP = 20;
	static final float SEND_STEP = 0.01F;
	// ================================================================================================================

	public static final Identifier HEIGHT_ID = JaymosKingdoms.id("might_height");
	private static final Identifier NPC_DAMAGE_ID = JaymosKingdoms.id("npc_might");

	/** A body's build: how much of the full look it shows (0 to 1), and whether a form of its own has it veiled. */
	public record Build(float look, boolean veiled) {
		public static final Build NONE = new Build(0.0F, false);
		static final Codec<Build> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.fieldOf("look").forGetter(Build::look),
			Codec.BOOL.optionalFieldOf("veiled", false).forGetter(Build::veiled)).apply(i, Build::new));
		static final StreamCodec<RegistryFriendlyByteBuf, Build> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Build::look, ByteBufCodecs.BOOL, Build::veiled, Build::new);

		/** The look as drawn: none while veiled. */
		public float shown() {
			return this.veiled ? 0.0F : this.look;
		}
	}

	/** Saved, kept through death, sent to everyone who can see the body. */
	public static final AttachmentType<Build> BUILD = AttachmentRegistry.create(JaymosKingdoms.id("strong_build"),
		builder -> builder.persistent(Build.CODEC).copyOnDeath().syncWith(Build.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** The look as it is between sends (the saved one moves in {@link #SEND_STEP}s). */
	private static final Map<LivingEntity, Float> EXACT = new WeakHashMap<>();

	private StrongBodies() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StrongBodies::tickPlayers);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			EXACT.clear();
			NpcMight.clear();
		});
		// a guard's foes felled: killed, or knocked down
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof Mob guard && killed instanceof LivingEntity foe) {
				NpcMight.felled(guard, foe);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken > 0.0F && source.getEntity() instanceof Mob guard && PowersCompat.downedState(entity) > 0) {
				NpcMight.felled(guard, entity);
			}
		});
	}

	// ---- who and how much -----------------------------------------------------------------------------------------

	/** Whose body shows its Might: players and every humanoid NPC and monster. */
	public static boolean grows(Entity entity) {
		return entity instanceof Player || entity instanceof Mob mob && humanoid(mob);
	}

	/** The humanoid NPCs and monsters. */
	static boolean humanoid(Mob mob) {
		return NpcPace.humanoid(mob) || mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof AbstractPiglin
			|| mob instanceof AbstractIllager || mob instanceof Witch;
	}

	/** {@code who}'s Might (0 to 100). */
	static int might(LivingEntity who) {
		if (who instanceof Player player) {
			return Stats.value(player, Stats.Stat.MIGHT);
		}
		return who instanceof Mob mob ? NpcMight.might(mob) : 0;
	}

	/** The look (0 to 1) for {@code might} points: fast early, slower late. */
	public static float look(int might) {
		double share = Mth.clamp(might / (double) Stats.MAX, 0.0, 1.0);
		return (float) (1.0 - Math.pow(1.0 - share, CURVE));
	}

	/** The look {@code who}'s body is heading for. */
	static float target(LivingEntity who) {
		float look = look(might(who));
		return who.isBaby() ? look * CHILD_SHARE : look;
	}

	/** {@code who}'s build as it is now (none for a body that doesn't grow). */
	public static Build build(Entity who) {
		return who.getAttachedOrElse(BUILD, Build.NONE);
	}

	/** How much taller {@code build} is drawn than the plain body (1 and up). */
	public static float drawnHeight(Build build) {
		return 1.0F + HEIGHT * build.shown();
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------

	private static void tickPlayers(MinecraftServer server) {
		if (server.getTickCount() % STEP != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			step(player);
		}
	}

	/** Every tick of a mob's AI (NpcStaminaMixin), looked at every {@link #STEP}: only near players. */
	public static void aiStep(Mob mob) {
		if ((mob.tickCount + mob.getId()) % STEP != 0 || mob.level().isClientSide() || !humanoid(mob)) {
			return;
		}
		NpcMight.hitsHarder(mob, NPC_DAMAGE_ID);
		step(mob);
	}

	/** One step of {@code who}'s build toward its Might. */
	static void step(LivingEntity who) {
		Build saved = who.getAttached(BUILD);
		float target = target(who);
		float look;
		if (saved == null) {
			// first seen: the body it has earned already (an old character, a villager just met), no growing into it
			look = target;
		} else {
			Float exact = EXACT.get(who);
			look = exact != null ? exact : saved.look();
			if (target > look) {
				// built up: most of the way in about a day, a little quicker the further it has to go
				look = Math.min(target, look + Math.max((target - look) * STEP * 4.0F / GROW_TICKS, STEP / GROW_TICKS));
			} else if (target < look) {
				look = Math.max(target, look - STEP / SHRINK_TICKS);
			}
		}
		EXACT.put(who, look);
		boolean veiled = inForm(who);
		if (saved == null || saved.veiled() != veiled || Math.abs(saved.look() - look) >= SEND_STEP || look == target && saved.look() != look) {
			who.setAttached(BUILD, new Build(look, veiled));
		}
		height(who, veiled ? 0.0F : look);
	}

	/** Whether another size change on {@code who} is a form of its own (a power's, a draught's, a monster stage). */
	static boolean inForm(LivingEntity who) {
		AttributeInstance scale = who.getAttribute(Attributes.SCALE);
		if (scale == null) {
			return false;
		}
		for (AttributeModifier modifier : scale.getModifiers()) {
			// (a skeleton's own frame, SkeletonBodies, is its body, not a form)
			if (!modifier.id().equals(HEIGHT_ID) && !modifier.id().equals(SkeletonBodies.SIZE_ID) && Math.abs(modifier.amount()) >= FORM_SIZE) {
				return true;
			}
		}
		return false;
	}

	/** The box and the eyes taller by {@code look}'s height (the client draws the body to match, {@code StrongBodyLook}). */
	static void height(LivingEntity who, float look) {
		AttributeInstance scale = who.getAttribute(Attributes.SCALE);
		if (scale == null) {
			return;
		}
		AttributeModifier mine = scale.getModifier(HEIGHT_ID);
		double now = mine == null ? 0.0 : mine.amount();
		double grow = HEIGHT * look;
		if (Math.abs(grow - now) < 0.002 && !(grow == 0.0 && mine != null)) {
			return;
		}
		if (grow <= 0.0) {
			scale.removeModifier(HEIGHT_ID);
		} else {
			scale.addOrUpdateTransientModifier(new AttributeModifier(HEIGHT_ID, grow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** {@code who}'s Might as a share (0 to 1) for a save against a shove or a grab: an NPC's own ({@link Saves}). */
	public static float npcShare(LivingEntity who) {
		return who instanceof Mob mob && humanoid(mob) ? NpcMight.might(mob) / (float) Stats.MAX : -1.0F;
	}
}
