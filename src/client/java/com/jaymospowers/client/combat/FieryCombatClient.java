package com.jaymospowers.client.combat;

import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.combat.BowSet;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.Grip;
import com.jaymospowers.combat.WeaponKind;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The client side of Fiery Combat's synced state. The pose attachment is looked up by name so Kingdoms can share this
 * chooser without a Powers dependency. {@link FieryFeedback} consumes the separate ordered event packets; a hit sound or
 * red flash never replaces a pose. Weapon stances, guards, alternating parries and stun use fieryabyss's clips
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
		GripKeyClient.init();
		WeaponShowClient.init();
		BeastMomentsClient.init();
		if (PAL) {
			FieryAnimations.init();
		}
	}

	/**
	 * On a player's render state while a clip of ours plays on their model ({@link #overrides}, set by
	 * {@code ParryPose#extract}): the stance, a guard on its line, a parry. Entity Model Features is paused for them
	 * then ({@code PoseTakeover#posed}), with the per-player pause nothing lifts, as for our own poses: EMF's own pauses (its
	 * one for Player Animation Library among them) Touch'n Motion can lift (see EmfCompat#hold). In Kitchen's copy a raised
	 * guard in F5 showed only the game's plain held-item block, the same on every line (Dege's clip 2026-12-12 22-30-20).
	 */
	public static final RenderStateDataKey<Boolean> SHOWN = RenderStateDataKey.create(() -> "jaymospowers:fiery_shown");

	/** Whether the old Java guard/stance should leave this player's model to the ported clip this frame. */
	public static boolean overrides(Player player) {
		return overrideClip(player) != null;
	}

	static @Nullable Clip overrideClip(Player player) {
		Minecraft minecraft = Minecraft.getInstance();
		return PAL && (player != minecraft.player || !minecraft.options.getCameraType().isFirstPerson()
			|| FirstPersonCombatStance.bodyMelee(minecraft.player)) ? clip(player) : null;
	}

	/** The current clip for a player or humanoid NPC, or null to leave vanilla and our other motions alone. */
	public static @Nullable Clip clip(LivingEntity entity) {
		if (!entity.isAlive() || entity.isPassenger() || entity.isSwimming() || entity.isFallFlying()) {
			return null;
		}
		if (com.jaymospowers.core.finisher.Finishers.busy(entity)) {
			// an execution is posed by FinisherPose: a stance clip left playing under it kept the weapon where the clip held
			// it (low by the hip) while the arm drawn swung empty overhead (Andy's Vanilla+ clip 2026-12-11; same code here)
			return null;
		}
		String weapon = weapon(entity);
		Pose pose = pose(entity);
		// (Andy, 2026-12-18: "the torso disconnects often") a player's fists in a fight are posed whole by the boxer's own
		// poses (client.boxing.BoxingPoses): no gauntlet stance, guard or parry clip on the body under them (a broken
		// posture, a rebound or a stun still plays, and the boxer's poses let go of the body for it)
		boolean boxer = "gauntlet".equals(weapon) && entity instanceof Player fists && com.jaymospowers.boxing.Boxing.fists(fists);
		if (active(entity, pose)) {
			String action = pose.action();
			if (weapon != null && !boxer && (action.equals("parry") || action.equals("perfect_parry"))) {
				int variant = parry(entity, pose);
				// (2026-12-12) the eleven stances of our own parry their own way (tools/gen_weapon_stances.py, Andy's pick: "an axe
				// hooks the blow aside and a spear turns it with the haft"); Fiery's four keep theirs
				String held = stance(entity, weapon);
				// (Andy, 2026-12-18) Fiery's gauntlet parries spun the torso off the hips and came out: fists parry as the claw does
				String parried = StanceMotion.OURS.contains(held) ? held : "gauntlet".equals(weapon) ? "claw" : weapon;
				return new Clip("jaymospowers:fiery_" + parried + "_parry_" + variant, "parry", pose.at(), 2.5F, 4,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("posture_broken")) {
				// (2026-12-09) a broken posture: reeled back, then down on a knee, held there till it's over (Andy: "they must be
				// visibly in that mode")
				return new Clip("jaymospowers:posture_broken", action, pose.at(), 1.0F, 2, false);
			}
			if (action.equals("rebound")) {
				// (2026-12-12) a blow turned by a guard: the weapon bounces off wide, a twist and a step back, then back to guard
				// (Bind; Andy's Kingdom Come: Deliverance clip)
				return new Clip("jaymospowers:fiery_rebound", action, pose.at(), 1.0F, 2,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("blade_lock") || action.equals("lock_push") || action.equals("hiki_men") || action.equals("hiki_do")) {
				// (2026-12-12) blade to blade (HiltLock): hilt to hilt, a push against it, and the winner's cut backing off
				return new Clip("jaymospowers:" + action, action, pose.at(), 1.0F, 2,
					entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
			}
			if (action.equals("stunned") || action.equals("recoil") || action.equals("clash_draw")) {
				return new Clip("jaymospowers:fiery_stunned", action, pose.at(), action.equals("stunned") ? 1.0F : 1.5F, 2, false);
			}
		}
		if (boxer) {
			return null;
		}
		if (entity instanceof Player player) {
			boolean swinging = CombatAnimCompat.attack(player) != null || player.isSwinging();
			// (2026-12-12) when a blow starts and ends, for the stance's windup and recovery (StanceMotion)
			String inStance = weapon != null && CombatStance.fighting(player) ? stance(player, weapon) : null;
			// (2026-12-15) a blow thrown from a long or hanging guard held lowered starts from the pose (Andy's pick)
			StanceMotion.attacking(player, swinging, inStance, inStance != null && com.jaymospowers.combat.GuardForms.held(player) ? heldForm(player, inStance) : null);
			if (swinging || com.jaymospowers.client.freerun.CoreMotionClient.active(player) || com.jaymospowers.combat.Seize.grappling(player)) {
				return null;
			}
			if (player instanceof net.minecraft.client.player.AbstractClientPlayer avatar) {
				String motion = com.jaymospowers.client.combat.FightingClient.motion(avatar);
				if (motion != null && !motion.equals("run") && !motion.equals("jump") && !motion.equals("fall")) {
					return null;
				}
			}
		}
		// (2026-12-17) the draw on taking a weapon in hand and the inspect, in a fight or out of it (WeaponShowClient)
		Clip shown = WeaponShowClient.clip(entity, weapon == null ? null : stance(entity, weapon));
		if (shown != null) {
			return shown;
		}
		// (Andy's bow picks m1, 2026-12-18) a bow in combat mode is carried as theirs, low or in the aimed stance (BowStance);
		// drawing it keeps the vanilla draw
		if (weapon == null && BowSet.carries(entity) && CombatStance.fighting(entity) && !entity.isUsingItem()) {
			boolean running = ArmedPose.running(entity);
			String held = BowStance.clip(entity, entity.getDeltaMovement().horizontalDistanceSqr() > 0.0004, running);
			StanceMotion.moved(entity);
			return new Clip(held, "stance", 0L, 1.0F, 0, entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
		}
		String shield = weapon == null ? null : shield(entity, stance(entity, weapon));
		boolean raised = shield != null && entity.isUsingItem()
			&& entity.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND;
		if (weapon == null || !CombatStance.fighting(entity) || entity.isUsingItem() && !guarding(entity) && !raised) {
			return null;
		}
		// (2026-12-15) a long or hanging guard held after the guard came down keeps its pose (GuardForms.HELD)
		boolean guard = guarding(entity) || raised || com.jaymospowers.combat.GuardForms.held(entity);
		// (Andy's Spirit of Fight picks a9/a10, 2026-12-18) a hammer in both hands is carried and guarded as theirs (HammerStance)
		boolean hammer = shield == null && com.jaymospowers.combat.HammerSet.swings(entity) && com.jaymospowers.combat.HammerSet.hammer(entity.getMainHandItem());
		if (!guard && hammer && ArmedPose.running(entity) && !(entity instanceof Player p && com.jaymospowers.core.Stance.low(p) && p.isCrouching())) {
			StanceMotion.moved(entity);
			return new Clip(HammerStance.RUN, "stance", 0L, 1.0F, 0, entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
		}
		if (!guard && (ArmedPose.running(entity) || entity instanceof Player p && com.jaymospowers.core.Stance.low(p) && p.isCrouching())) {
			StanceMotion.moved(entity);
			return null;
		}
		boolean moving = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
		boolean left = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
		String stance = stance(entity, weapon);
		if (shield != null) {
			// (2026-12-12) a shield on the off arm: the weapon's shield stance, raised to block (tools/gen_weapon_stances.py)
			StanceMotion.moved(entity);
			String held = "fiery_" + shield + "_" + (moving ? "move" : "base") + (guard ? "_guard" + (heldInFront(entity.getOffhandItem()) ? "" : line(entity, shield)) : "_pose");
			return new Clip("jaymospowers:" + held, guard ? "guard" : "stance", 0L, 1.0F, 0, left);
		}
		if (hammer) {
			// (their clips: no windup or recovery of ours between, a blow's own clip ends back in their carry)
			String held = HammerStance.clip(entity, guard, moving, guard ? line(entity, stance) : "");
			if (!moving && !guard) {
				StanceMotion.settled(entity, stance, held);
			} else {
				StanceMotion.moved(entity);
			}
			return new Clip(held, guard ? "guard" : "stance", 0L, 1.0F, 0, left);
		}
		if (!guard && StanceMotion.recovering(entity, stance) != null) {
			// (2026-12-12) out of the blow: from its follow-through back into the stance (StanceMotion)
			StanceMotion.moved(entity);
			return new Clip("jaymospowers:fiery_" + stance + "_recover", "recover", StanceMotion.ended(entity), 1.0F, 0, left);
		}
		String name = "fiery_" + stance + "_" + (moving ? "move" : "base") + (guard ? "_guard" + line(entity, stance) : "_pose");
		if (!moving && !guard) {
			// standing at rest, once stepped in: the stance's breathing loop
			name = StanceMotion.settled(entity, stance, name);
		} else {
			StanceMotion.moved(entity);
		}
		return new Clip("jaymospowers:" + name, guard ? "guard" : "stance", 0L, 1.0F, 0, left);
	}

	/**
	 * (2026-12-12) The windup drawn over the first blow of a string, on its own layer above the blow's ({@link
	 * FieryAnimations}), or null.
	 */
	static @Nullable Clip windup(Player player) {
		String id = StanceMotion.windup(player);
		// (the hammer and axe sets' clips wind up in themselves)
		return id == null || com.jaymospowers.combat.HammerSet.swings(player) ? null : new Clip("jaymospowers:" + id, "windup", StanceMotion.windupAt(player), 1.0F, 0,
			player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
	}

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
		int line = com.jaymospowers.combat.GuardStances.stance(entity);
		return line == com.jaymospowers.combat.GuardStances.HIGH ? "_high" : line == com.jaymospowers.combat.GuardStances.LOW ? "_low" : "";
	}

	/**
	 * (2026-12-15) {@link #line}, or the guard's form when {@code stance} has a clip for it: {@code _long} (the point out at
	 * the foe's face) or {@code _hanging} (the hand high, the point down at the face). Before, both stood in the middle and
	 * high guards' clips, the blade across or down (Andy: "THE HANGING AND LONG GUARD ARE NOT ANIMATED CORRECTLY the point
	 * should be extended toward the opponent"). A stance with no such clip keeps the form's line.
	 */
	static String line(LivingEntity entity, String stance) {
		int form = com.jaymospowers.combat.GuardStances.form(entity);
		if (form == com.jaymospowers.combat.GuardStances.LONG && LONG_CLIPS.contains(stance)) {
			return "_long";
		}
		if (form == com.jaymospowers.combat.GuardStances.HANGING && HANGING_CLIPS.contains(stance)) {
			return "_hanging";
		}
		return line(entity);
	}

	/** The held form's standing guard clip for {@code stance} ({@code fiery_<stance>_base_guard_long} or {@code _hanging}), or null without one. */
	static @Nullable String heldForm(LivingEntity entity, String stance) {
		String form = line(entity, stance);
		return form.equals("_long") || form.equals("_hanging") ? "fiery_" + stance + "_base_guard" + form : null;
	}

	/** The stances with {@code _guard_long} and {@code _guard_hanging} clips (tools/gen_weapon_stances.py GUARD_FORMS). */
	private static final java.util.Set<String> LONG_CLIPS = java.util.Set.of("sword", "rapier", "greatsword", "dagger", "axe",
		"mace", "haft", "staff", "halberd", "poleaxe", "spear", "pole_one", "dual", "iai", "iai_drawn", "kendo_chudan", "kendo_jodan",
		"kendo_gedan", "kendo_hasso", "kendo_waki", "dagger_shield", "sword_shield", "axe_shield", "mace_shield",
		"pole_one_shield", "longsword", "longsword_one", "greatblade");
	private static final java.util.Set<String> HANGING_CLIPS = java.util.Set.of("sword", "rapier", "greatsword", "dual", "iai", "iai_drawn",
		"kendo_chudan", "kendo_jodan", "kendo_gedan", "kendo_hasso", "kendo_waki", "sword_shield", "longsword", "longsword_one", "greatblade");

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
		// (2026-12-12) a master NPC switches grip too (Kingdoms' NpcGrip sets Grip.SWAPPED on it)
		if ((entity instanceof Player || Grip.swapped(entity)) && Grip.kind(entity) == com.jaymospowers.combat.Armed.Kind.TWO_HAND) {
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
		if (com.jaymospowers.combat.DualWield.pair(entity) && kind != WeaponKind.CLAW) {
			return "dual";
		}
		// (a player's grip, or a master NPC's: unswapped it is the weapon's own)
		com.jaymospowers.combat.Armed.Kind grip = Grip.kind(entity);
		boolean both = grip == com.jaymospowers.combat.Armed.Kind.TWO_HAND || grip == com.jaymospowers.combat.Armed.Kind.POLE;
		if (com.jaymospowers.combat.KatanaForms.isKatana(main)) {
			// a katana's own two stances: Iai in one hand, Kendo (its guard) in both
			// (2026-12-17) Iai's blade, once out, stays out until the grip switch sends it home: its own stance meanwhile
			return both ? "kendo_" + com.jaymospowers.combat.KatanaForms.kamae(entity)
				: entity instanceof net.minecraft.world.entity.player.Player player && !com.jaymospowers.combat.KatanaForms.sheathed(player)
					? "iai_drawn" : "iai";
		}
		if (com.jaymospowers.combat.Longswords.is(main)) {
			// (2026-12-17) the longsword's own stance, both hands by default, one on the Grip switch (combat.Longswords)
			return both ? "longsword" : "longsword_one";
		}
		return switch (kind) {
			case DAGGER -> both ? weapon : "dagger";
			case CLAW -> "claw";
			case AXE -> both ? "haft" : "axe";
			case MACE, HAMMER -> both ? "haft" : "mace";
			// (2026-12-17) a real greatsword in both hands its own stance: low across the body, on the shoulder walking
			case SWORD, GREATSWORD -> both ? kind == WeaponKind.GREATSWORD ? "greatblade" : "greatsword" : "sword";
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
			Class<?> fiery = Class.forName("com.jaymospowers.combat.FieryCombat");
			stateType = attachment(fiery.getField("STATE"));
			guardingType = attachment(fiery.getField("GUARDING"));
			Class<?> stateRecord = Class.forName("com.jaymospowers.combat.FieryCombat$State");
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
