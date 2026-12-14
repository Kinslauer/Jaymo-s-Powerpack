package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import com.jaymoskitchen.pw.client.stamina.EvadePose;
import com.jaymoskitchen.pw.combat.CombatMode;
import com.jaymoskitchen.pw.combat.CombatStance;
import com.jaymoskitchen.pw.combat.HeavyHold;
import com.jaymoskitchen.pw.combat.Guard;
import com.jaymoskitchen.pw.combat.Grip;
import com.jaymoskitchen.pw.combat.WeaponKind;
import com.jaymoskitchen.pw.stamina.Dodge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The client side of Fiery Combat's synced state. The pose attachment is looked up by name so Kingdoms can share this
 * chooser without a Powers dependency. {@link FieryFeedback} consumes the separate ordered event packets; a hit sound or
 * red flash never replaces a pose. Weapon stances, guards, alternating parries, stun and rolls use fieryabyss's clips
 * (see licenses/fiery-combat).
 */
public final class FieryCombatClient {
	static final boolean PAL = FabricLoader.getInstance().isModLoaded("player_animation_library");

	/** The body clip to play. Key distinguishes a new one-off event; speed 2.5 and fade 4 are Fiery's parry timing. */
	public record Clip(String id, String group, long key, float speed, int fade, boolean mirror) {
	}

	/** Mirror of FieryCombat.State for the reflective shared clip chooser. */
	public record Pose(long at, int ticks, String action) {
	}

	/** The roll's travel direction, carried to the renderer for Fiery's one dynamic root-yaw expression. */
	private record Roll(float x, float z, boolean backward) {
	}

	private static final RenderStateDataKey<Roll> ROLL = RenderStateDataKey.create(() -> "jaymoskitchen:fiery_roll");

	private record Parry(long at, String action, int variant) {
	}

	private static final Map<Integer, Parry> PARRIES = new HashMap<>();
	private static boolean looked;
	private static @Nullable AttachmentType<Object> stateType, guardingType;
	private static @Nullable Method stateAt, stateTicks, stateAction;

	private FieryCombatClient() {
	}

	public static void init() {
		FieryFeedback.init();
		BeastMomentsClient.init();
		if (PAL) {
			FieryAnimations.init();
		}
	}

	/** Carries the local-or-synced roll onto the avatar's render state. */
	public static void extractRoll(Avatar avatar, AvatarRenderState state) {
		Roll roll = null;
		if (PAL && avatar instanceof Player player) {
			Dodge.Rolling rolling = EvadePose.currentRoll(player);
			if (rolling != null && !Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY))) {
				double ahead = -rolling.x() * Mth.sin(state.bodyRot * Mth.DEG_TO_RAD)
					+ rolling.z() * Mth.cos(state.bodyRot * Mth.DEG_TO_RAD);
				roll = new Roll(rolling.x(), rolling.z(), ahead < Dodge.BACKWARD_COS);
			}
		}
		state.setData(ROLL, roll);
	}

	/** Fiery's roll root yaw is the travel direction relative to the body; its backward clip needs no such turn. */
	public static void rotateRoll(AvatarRenderState state, PoseStack poseStack, float bodyRot) {
		Roll roll = state.getData(ROLL);
		Minecraft minecraft = Minecraft.getInstance();
		if (roll == null || roll.backward() || minecraft.player != null && state.id == minecraft.player.getId()
			&& minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		float yaw = -bodyRot + (float) Math.toDegrees(Mth.atan2(roll.x(), -roll.z())) - 180.0F;
		poseStack.rotate(Axis.YP.rotationDegrees(yaw));
	}

	/**
	 * On a player's render state while a clip of ours plays on their model ({@link #overrides}, set by
	 * {@code ParryPose#extract}): the stance, a guard on its line, a swing, a parry, a roll. Entity Model Features is paused
	 * for them then, as for our own poses ({@code PoseTakeover#posed}, {@code EmfHold}).
	 */
	public static final RenderStateDataKey<Boolean> SHOWN = RenderStateDataKey.create(() -> "jaymoskitchen:fiery_shown");

	/** Whether the old Java guard/stance should leave this player's model to the ported clip this frame. */
	public static boolean overrides(Player player) {
		return PAL && shownClip(player) != null;
	}

	/**
	 * The clip played on {@code player}'s model: {@link #clip}, except your own in first person. There it plays only on
	 * the body First-person Model draws (Andy, Vanilla+ 2026-12-11: "the first person animations were not working ... i
	 * didnt see the animation in FPV": the swings, wind-ups and punches were left off it), and never a roll, which would
	 * tumble the body round under the camera ({@code EvadePose} tucks it instead). Without the body, none: there's nothing
	 * of yours drawn for it.
	 */
	public static @Nullable Clip shownClip(Player player) {
		Minecraft minecraft = Minecraft.getInstance();
		if (player != minecraft.player || !minecraft.options.getCameraType().isFirstPerson()) {
			return clip(player);
		}
		if (!com.jaymoskitchen.pw.client.power.web.FirstPersonCompat.bodyShown()) {
			return null;
		}
		Clip clip = clip(player);
		return clip == null || clip.group().equals("roll") ? null : clip;
	}

	/** Fiery's roll playing on this player: used to keep our previous keyed roll from being applied over it. */
	public static boolean rollPlaying(Player player) {
		Clip clip = PAL ? clip(player) : null;
		return clip != null && clip.group().equals("roll");
	}

	/** The current clip for a player or humanoid NPC, or null to leave vanilla and our other motions alone. */
	public static @Nullable Clip clip(LivingEntity entity) {
		if (!entity.isAlive() || entity.isPassenger() || entity.isSwimming() || entity.isFallFlying()) {
			return null;
		}
		if (com.jaymoskitchen.pw.core.finisher.Finishers.busy(entity)) {
			// an execution is posed by FinisherPose: a stance clip left playing under it kept the weapon where the clip held
			// it (low by the hip) while the arm drawn swung empty overhead (Andy, Vanilla+ clip 2026-12-11 23-28-18)
			return null;
		}
		if (entity instanceof Player player) {
			Dodge.Rolling rolling = EvadePose.currentRoll(player);
			if (rolling != null && !Boolean.TRUE.equals(player.getAttached(Dodge.STRETCHY))) {
				double ahead = -rolling.x() * Mth.sin(player.getYRot() * Mth.DEG_TO_RAD)
					+ rolling.z() * Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
				String name = ahead < Dodge.BACKWARD_COS ? "fiery_roll_backward" : "fiery_roll";
				float speed = (float) (20.0 / Dodge.drawn(Dodge.ROLL));
				return new Clip("jaymoskitchen:" + name, "roll", rolling.start(), speed, 0, false);
			}
		}
		String weapon = weapon(entity);
		Pose pose = pose(entity);
		if (active(entity, pose)) {
			String action = pose.action();
			if (weapon != null && (action.equals("parry") || action.equals("perfect_parry"))) {
				int variant = parry(entity, pose);
				// (2026-12-12) the eleven stances of our own parry their own way (tools/gen_weapon_stances.py, Andy's pick: "an axe
				// hooks the blow aside and a spear turns it with the haft"); Fiery's four keep theirs
				String held = stance(entity, weapon);
				String parried = StanceMotion.OURS.contains(held) ? held : weapon;
				return new Clip("jaymoskitchen:fiery_" + parried + "_parry_" + variant, "parry", pose.at(), 2.5F, 4,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("posture_broken")) {
				// (2026-12-09) a broken posture: reeled back, then down on a knee, held there till it's over (Andy: "they must be
				// visibly in that mode")
				return new Clip("jaymoskitchen:posture_broken", action, pose.at(), 1.0F, 2, false);
			}
			if (action.equals("rebound")) {
				// (2026-12-12) a blow turned by a guard: the weapon bounces off wide, a twist and a step back, then back to guard
				// (Bind; Andy's Kingdom Come: Deliverance clip)
				return new Clip("jaymoskitchen:fiery_rebound", action, pose.at(), 1.0F, 2,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("stunned") || action.equals("recoil") || action.equals("clash_draw")) {
				return new Clip("jaymoskitchen:fiery_stunned", action, pose.at(), action.equals("stunned") ? 1.0F : 1.5F, 2, false);
			}
		}
		if (entity instanceof Player player) {
			Clip swing = swing(player);
			boolean swinging = swing != null || CombatAnimCompat.attack(player) != null || player.isSwinging();
			// (2026-12-12) when a blow starts and ends, for the stance's windup and recovery (StanceMotion)
			StanceMotion.attacking(player, swinging, weapon != null && CombatStance.fighting(player) ? stance(player, weapon) : null);
			if (swing != null) {
				return swing;
			}
			if (swinging || com.jaymoskitchen.pw.client.freerun.CoreMotionClient.active(player) || com.jaymoskitchen.pw.combat.Seize.grappling(player)) {
				return null;
			}
		}
		String shield = weapon == null ? null : shield(entity, stance(entity, weapon));
		boolean raised = shield != null && entity.isUsingItem()
			&& entity.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND;
		if (weapon == null || !CombatStance.fighting(entity) || entity.isUsingItem() && !guarding(entity) && !raised) {
			return null;
		}
		boolean guard = guarding(entity) || raised;
		boolean moving = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
		boolean left = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
		String stance = stance(entity, weapon);
		if (shield != null) {
			// (2026-12-12) a shield on the off arm: the weapon's shield stance, raised to block (tools/gen_weapon_stances.py)
			StanceMotion.moved(entity);
			String held = "fiery_" + shield + "_" + (moving ? "move" : "base") + (guard ? "_guard" + (heldInFront(entity.getOffhandItem()) ? "" : line(entity)) : "_pose");
			return new Clip("jaymoskitchen:" + held, guard ? "guard" : "stance", 0L, 1.0F, 0, left);
		}
		if (!guard && StanceMotion.recovering(entity, stance) != null) {
			// (2026-12-12) out of the blow: from its follow-through back into the stance (StanceMotion)
			StanceMotion.moved(entity);
			return new Clip("jaymoskitchen:fiery_" + stance + "_recover", "recover", StanceMotion.ended(entity), 1.0F, 0, left);
		}
		String name = "fiery_" + stance + "_" + (moving ? "move" : "base") + (guard ? "_guard" + line(entity) : "_pose");
		if (!moving && !guard) {
			// standing at rest, once stepped in: the stance's breathing loop
			name = StanceMotion.settled(entity, stance, name);
		} else {
			StanceMotion.moved(entity);
		}
		return new Clip("jaymoskitchen:" + name, guard ? "guard" : "stance", 0L, 1.0F, 0, left);
	}

	/**
	 * (2026-12-12) The windup drawn over the first blow of a string, on its own layer above the swing's ({@link
	 * FieryAnimations}), or null.
	 */
	static @Nullable Clip windup(Player player) {
		String id = StanceMotion.windup(player);
		return id == null ? null : new Clip("jaymoskitchen:" + id, "windup", StanceMotion.windupAt(player), 1.0F, 0,
			player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
	}

	/** After its blow, a swing's clip stays this long (ticks of its motion) before the stance takes over again. */
	static final int SWING_AFTER = 8;

	/**
	 * The swing of Kitchen's string under way on {@code player} ({@link CombatMode#SWING}): its family's Fiery clip, paced so
	 * its arm comes through as the blow lands ({@link CombatMode.Shown#rate}); a held heavy slows it further, each tick
	 * ({@link FieryAnimations}). Null once it's over, well after its blow.
	 */
	static @Nullable Clip swing(Player player) {
		CombatMode.Shown shown = player.getAttached(CombatMode.SWING);
		if (shown == null) {
			return null;
		}
		float age = player.level().getGameTime() - shown.start() - HeavyHold.delay(player, shown.start(), 0.0F);
		if (age < 0.0F || age > shown.impact() + SWING_AFTER) {
			return null;
		}
		// (an off-hand blow of a pair is the same swing from the other side: DualWield)
		boolean left = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) != shown.off();
		if (shown.kind().slam(shown.index()) && age >= shown.impact()) {
			// the overhead slam: the raise is done and its blow has come; the crash and the haul back up follow at its own pace
			long crash = shown.start() + shown.impact() + Math.round(HeavyHold.delay(player, shown.start(), 0.0F));
			return new Clip("jaymoskitchen:fiery_" + shown.kind().clip + "_slam_attack_1", SWING, crash, 1.0F, 1, left);
		}
		return new Clip("jaymoskitchen:" + shown.kind().clip(shown.index()), SWING, shown.start(), shown.rate(), 3, left);
	}

	/** The group of a string's swing ({@link #swing}). */
	static final String SWING = "swing";

	private static boolean active(LivingEntity entity, @Nullable Pose pose) {
		if (pose == null) {
			return false;
		}
		long age = entity.level().getGameTime() - pose.at();
		return age >= 0L && age < Math.max(1, pose.ticks());
	}

	private static int parry(LivingEntity entity, Pose pose) {
		Parry old = PARRIES.get(entity.getId());
		if (old != null && old.at() == pose.at() && old.action().equals(pose.action())) {
			return old.variant();
		}
		int variant = old == null || old.variant() == 2 ? 1 : 2;
		if (PARRIES.size() > 512) {
			PARRIES.clear();
		}
		PARRIES.put(entity.getId(), new Parry(pose.at(), pose.action(), variant));
		return variant;
	}

	/**
	 * (2026-12-12) The guard held on its line (GuardStances; Andy: "The blocks should all look different in high low and
	 * middle guard"): {@code _high} or {@code _low} after the guard clip's name, nothing for the middle.
	 */
	static String line(LivingEntity entity) {
		int line = com.jaymoskitchen.pw.combat.GuardStances.stance(entity);
		return line == com.jaymoskitchen.pw.combat.GuardStances.HIGH ? "_high" : line == com.jaymoskitchen.pw.combat.GuardStances.LOW ? "_low" : "";
	}

	/**
	 * Andy (2026-12-14): "the default vanilla, and any other tower shields should just be held in front, they still clip
	 * when moved to high or low guard". Whether {@code shield} is a big one, held up in front on every line: any shield but
	 * a round one or a buckler, which still move with the stance.
	 */
	static boolean heldInFront(net.minecraft.world.item.ItemStack shield) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(shield.getItem()).getPath();
		return !path.contains("round") && !path.contains("buckler");
	}

	/** One-handed stances with a shield stance of their own (tools/gen_weapon_stances.py SHIELDS). */
	private static final java.util.Set<String> SHIELDED = java.util.Set.of("dagger", "sword", "axe", "mace", "pole_one");

	/**
	 * (2026-12-12) {@code <stance>_shield} when {@code entity} holds a shield (a blocking item that isn't a weapon) in the
	 * off hand with a one-handed weapon that has a shield stance, else null.
	 */
	static @Nullable String shield(LivingEntity entity, String stance) {
		net.minecraft.world.item.ItemStack off = entity.getOffhandItem();
		if (!SHIELDED.contains(stance) || off.isEmpty() || !off.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)
			|| off.has(net.minecraft.core.component.DataComponents.WEAPON)) {
			return null;
		}
		return stance + "_shield";
	}

	/** Fiery's four animation sets, from our weapon classification. Null means no weapon stance. */
	public static @Nullable String weapon(LivingEntity entity) {
		if (entity instanceof Player player && WeaponKind.of(player.getMainHandItem()) != null) {
			// (a player stands as their string swings: Andy's family picks, CombatMode#family)
			return CombatMode.family(player).clip;
		}
		if (entity instanceof Player player && Grip.kind(player) == com.jaymoskitchen.pw.combat.Armed.Kind.TWO_HAND) {
			return "greatsword";
		}
		WeaponKind kind = WeaponKind.of(entity.getMainHandItem());
		if (kind == null) {
			// (2026-12-09) an NPC's bare hands keep our own fists-up guard (ArmedPose#extractMob): the gauntlet clip took its
			// place and an unarmed foe walked up hands down (Andy: "the fist combat stance seems to have disappeared").
			// Fiery's NPC stance is for one fighting with a weapon (docs/FieryCombat-Plan.md)
			return entity instanceof Player && entity.getMainHandItem().isEmpty() && CombatStance.fighting(entity) ? "gauntlet" : null;
		}
		return switch (kind) {
			case DAGGER, RAPIER -> "rapier";
			case GREATSWORD, POLEARM, POLEHAMMER, SPEAR, STAFF -> "greatsword";
			case FIST, CLAW -> "gauntlet";
			default -> "sword";
		};
	}

	/**
	 * (2026-12-12) The stance clips for what {@code entity} holds and how ({@code tools/gen_weapon_stances.py}), on top of
	 * Fiery's four families ({@code weapon}, which the parries and swings still go by): each kind of weapon its own guard
	 * from the manuals, two hands on an axe or a mace the half-hafted grip, one hand on a polearm the couched grip, and a
	 * pair the sword-and-dagger guard. Fists keep the gauntlet's, a sword and a rapier their own family's.
	 */
	static String stance(LivingEntity entity, String weapon) {
		net.minecraft.world.item.ItemStack main = entity.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		if (kind == null || kind == WeaponKind.FIST) {
			return weapon;
		}
		if (com.jaymoskitchen.pw.combat.DualWield.pair(entity) && kind != WeaponKind.CLAW) {
			return "dual";
		}
		com.jaymoskitchen.pw.combat.Armed.Kind grip = entity instanceof Player player ? Grip.kind(player) : com.jaymoskitchen.pw.combat.Armed.kind(main);
		boolean both = grip == com.jaymoskitchen.pw.combat.Armed.Kind.TWO_HAND || grip == com.jaymoskitchen.pw.combat.Armed.Kind.POLE;
		return switch (kind) {
			case DAGGER -> both ? weapon : "dagger";
			case CLAW -> "claw";
			case AXE -> both ? "haft" : "axe";
			case MACE, HAMMER -> both ? "haft" : "mace";
			case SWORD, GREATSWORD -> both ? "greatsword" : "sword";
			case RAPIER -> weapon;
			case STAFF -> both ? "staff" : "pole_one";
			case POLEARM -> both ? "halberd" : "pole_one";
			case POLEHAMMER -> both ? "poleaxe" : "pole_one";
			case SPEAR -> both ? "spear" : "pole_one";
			case FIST -> weapon;
		};
	}

	/** The server's explicit all-watchers guard state, falling back to the existing ordinary held block. */
	public static boolean guarding(LivingEntity entity) {
		lookup();
		if (guardingType != null) {
			Boolean value = (Boolean) entity.getAttached(guardingType);
			if (value != null) {
				return value;
			}
		}
		return entity instanceof Player player ? Guard.raised(player)
			: entity.isUsingItem() && Guard.weaponGuard(entity.getUseItem());
	}

	public static @Nullable Pose pose(LivingEntity entity) {
		lookup();
		if (stateType == null) {
			return null;
		}
		Object value = entity.getAttached(stateType);
		if (value == null || stateAt == null || stateTicks == null || stateAction == null) {
			return null;
		}
		try {
			return new Pose((long) stateAt.invoke(value), (int) stateTicks.invoke(value), (String) stateAction.invoke(value));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}


	@SuppressWarnings("unchecked")
	private static void lookup() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> fiery = Class.forName("com.jaymoskitchen.pw.combat.FieryCombat");
			stateType = attachment(fiery.getField("STATE"));
			guardingType = attachment(fiery.getField("GUARDING"));
			Class<?> stateRecord = Class.forName("com.jaymoskitchen.pw.combat.FieryCombat$State");
			stateAt = stateRecord.getMethod("at");
			stateTicks = stateRecord.getMethod("ticks");
			stateAction = stateRecord.getMethod("action");
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			stateType = null;
			guardingType = null;
		}
	}

	@SuppressWarnings("unchecked")
	private static @Nullable AttachmentType<Object> attachment(Field field) throws IllegalAccessException {
		return field.get(null) instanceof AttachmentType<?> type ? (AttachmentType<Object>) type : null;
	}
}
