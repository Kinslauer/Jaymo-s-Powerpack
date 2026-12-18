package vn.taczdof.limb;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import vn.taczdof.GroundCasings;

/**
 * The jam clear on the client (Andy's gun jam picks, 2026-12-18; the rules are {@link Jams}'s). R on a jammed gun goes to
 * the server, which takes the kind's time and clears it if the gun is still in hand; every clear the server shows
 * ({@link Jams.ClearShown}) is drawn here: the shared move on the gun in first person ({@link JamPose}), the off arm
 * racking in third person, the gun's own rack sound (its charging handle, slide or bolt from its sound folder; a
 * crossbow's click without one), the magazine out and in on a feed jam, and the stuck case flipping out of a failure to
 * eject. Pulling the trigger on a jammed gun clicks dry. Aiming drops while you clear.
 */
public final class JamsClient {
   /** Presses closer together than this (ticks) are one press. */
   static final int REPEAT = 10;
   /** The gun's own sounds that can stand for the rack, the magazine coming out and going in, best first. */
   static final Pattern[] RACK_SOUND = {
      Pattern.compile("^(?!.*(inspect|push|close|_in$|rackin|on$|hit|end$|release|forward)).*(charge|chamber|slideback|boltback|bolt_back|boltopen|bolt_out|pullbolt|rack|pull).*"),
      Pattern.compile("^(?!.*(inspect|release|lock|close|_in$|end$)).*(bolt|cock|hammer|slide).*")};
   static final Pattern MAG_OUT = Pattern.compile("^(?!.*inspect).*(magout|mag_out|magpull).*");
   static final Pattern MAG_IN = Pattern.compile("^(?!.*inspect).*(magin|mag_in).*");
   private static long lastSent = Long.MIN_VALUE;
   /** Clears being shown: by entity id. */
   private static final Map<Integer, Shown> SHOWN = new HashMap<>();
   /** A gun's sound folder (namespace:folder) to its rack, magazine out and magazine in sounds (null where it has none). */
   private static final Map<String, Identifier[]> SOUNDS = new HashMap<>();

   private JamsClient() {
   }

   public static void register() {
      ClientPlayNetworking.registerGlobalReceiver(Jams.ClearShown.TYPE, (shown, context) -> {
         ClientLevel level = context.client().level;
         if (level == null) {
            return;
         }
         if (shown.ticks() <= 0 || shown.kind() == Jams.NONE) {
            SHOWN.remove(shown.entity());
         } else {
            SHOWN.put(shown.entity(), new Shown(shown.kind(), level.getGameTime(), Math.max(1, shown.ticks())));
         }
      });
      GunJamRev173.DRY = JamsClient::dry;
   }

   /** {@code player} pressed reload: answers true (TaCZ's reload called off) if the gun in hand is jammed. */
   public static boolean reloadPressed(LocalPlayer player) {
      if (Jams.kind(player.getMainHandItem()) == Jams.NONE) {
         return false;
      }
      long now = player.level().getGameTime();
      if (now - lastSent >= REPEAT || now < lastSent) {
         lastSent = now;
         ClientPlayNetworking.send(new Jams.ClearJam());
      }
      return true;
   }

   /** The trigger pulled on a jammed gun: the gun's dry click. */
   static void dry(LivingEntity shooter) {
      try {
         GunDisplayInstance display = TimelessAPI.getGunDisplay(shooter.getMainHandItem()).orElse(null);
         if (display != null) {
            SoundPlayManager.playDryFireSound(shooter, display);
         }
      } catch (RuntimeException | LinkageError e) {
         GunJamRev173.DRY = null;
      }
   }

   /** Each client tick: the clears' sounds and case as they reach them, aiming dropped, finished ones let go. */
   public static void tick(Minecraft client) {
      ClientLevel level = client.level;
      if (level == null) {
         SHOWN.clear();
         return;
      }
      long now = level.getGameTime();
      for (Iterator<Map.Entry<Integer, Shown>> it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
         Map.Entry<Integer, Shown> e = it.next();
         Shown shown = e.getValue();
         Entity entity = level.getEntity(e.getKey());
         float t = (now - shown.start) / (float) shown.ticks;
         if (!(entity instanceof LivingEntity who) || t > 1.0F || t < 0.0F || IGun.getIGunOrNull(who.getMainHandItem()) == null) {
            it.remove();
            continue;
         }
         if (who == client.player) {
            try {
               IClientPlayerGunOperator op = IClientPlayerGunOperator.fromLocalPlayer(client.player);
               if (op.isAim()) {
                  op.aim(false);
               }
            } catch (RuntimeException | LinkageError ignored) {
               // aiming stays as it is
            }
         }
         beats(who, shown, t);
      }
   }

   /** The moments in a clear that make a sound or throw the case, each once. */
   private static void beats(LivingEntity who, Shown shown, float t) {
      if (shown.kind == Jams.FEED) {
         beat(who, shown, t, 0, 0.22F, 1);
         beat(who, shown, t, 1, 0.42F, 0);
         beat(who, shown, t, 2, 0.56F, 0);
         beat(who, shown, t, 3, 0.78F, 2);
      } else {
         beat(who, shown, t, 0, 0.38F, 0);
         if (shown.kind == Jams.EJECT && !shown.done(4) && t >= 0.46F) {
            shown.did(4);
            try {
               GroundCasings.eject(who, who.getMainHandItem());
            } catch (RuntimeException | LinkageError ignored) {
               // no case to throw
            }
         }
      }
   }

   /** Beat {@code n} at {@code at}: sound {@code which} (0 the rack, 1 the magazine out, 2 in), once. */
   private static void beat(LivingEntity who, Shown shown, float t, int n, float at, int which) {
      if (shown.done(n) || t < at) {
         return;
      }
      shown.did(n);
      Identifier sound = sounds(who.getMainHandItem())[which];
      if (sound != null) {
         SoundPlayManager.playClientSound(who, sound, 1.0F, 1.0F, 16);
      } else if (which == 0) {
         who.level().playLocalSound(who.getX(), who.getEyeY(), who.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS,
            0.7F, 1.6F, false);
      } else {
         who.level().playLocalSound(who.getX(), who.getEyeY(), who.getZ(), which == 1 ? SoundEvents.ARMOR_EQUIP_IRON.value() : SoundEvents.IRON_TRAPDOOR_CLOSE,
            SoundSource.PLAYERS, 0.5F, 1.4F, false);
      }
   }

   /** {@code gun}'s rack, magazine out and magazine in sounds, found once in its sound folder (null where none fits). */
   static Identifier[] sounds(ItemStack gun) {
      Identifier[] none = new Identifier[3];
      try {
         GunDisplayInstance display = TimelessAPI.getGunDisplay(gun).orElse(null);
         Identifier shoot = display == null ? null : display.getSounds("shoot");
         if (shoot == null) {
            return none;
         }
         String path = shoot.getPath();
         int slash = path.lastIndexOf('/');
         String folder = slash < 0 ? "" : path.substring(0, slash);
         String key = shoot.getNamespace() + ":" + folder;
         return SOUNDS.computeIfAbsent(key, k -> find(shoot.getNamespace(), folder));
      } catch (RuntimeException | LinkageError e) {
         return none;
      }
   }

   private static Identifier[] find(String namespace, String folder) {
      Identifier[] found = new Identifier[3];
      if (folder.isEmpty()) {
         return found;
      }
      List<String> names = new ArrayList<>();
      String root = "tacz_sounds/" + folder;
      for (Identifier id : Minecraft.getInstance().getResourceManager()
         .listResources(root, id -> id.getNamespace().equals(namespace) && id.getPath().endsWith(".ogg")).keySet()) {
         String p = id.getPath();
         names.add(p.substring(p.lastIndexOf('/') + 1, p.length() - 4));
      }
      names.sort((a, b) -> a.length() != b.length() ? Integer.compare(a.length(), b.length()) : a.compareTo(b));
      for (Pattern p : RACK_SOUND) {
         found[0] = pick(namespace, folder, names, p);
         if (found[0] != null) {
            break;
         }
      }
      found[1] = pick(namespace, folder, names, MAG_OUT);
      found[2] = pick(namespace, folder, names, MAG_IN);
      return found;
   }

   private static @Nullable Identifier pick(String namespace, String folder, List<String> names, Pattern p) {
      for (String n : names) {
         if (p.matcher(n.toLowerCase(Locale.ROOT)).matches()) {
            return Identifier.fromNamespaceAndPath(namespace, folder + "/" + n);
         }
      }
      return null;
   }

   /** How far through a clear {@code who} is (0 to 1), and its kind; null if it isn't clearing. */
   static @Nullable Shown shown(Entity who) {
      return SHOWN.get(who.getId());
   }

   static float progress(Entity who, Shown shown, float partial) {
      return Mth.clamp((who.level().getGameTime() - shown.start + partial) / shown.ticks, 0.0F, 1.0F);
   }

   /** The first-person gun model of {@code player}'s {@code gun}, posed this frame: the clear added if one is going. */
   public static void firstPerson(LocalPlayer player, ItemStack gun, BedrockGunModel model, float partial) {
      Shown shown = shown(player);
      if (shown == null || gun != player.getMainHandItem()) {
         return;
      }
      try {
         JamPose.apply(model, shown.kind, progress(player, shown, partial), style(gun));
      } catch (RuntimeException | LinkageError ignored) {
         // drawn as TaCZ has it
      }
   }

   /**
    * {@code who}'s third-person arms as TaCZ's hold set them, the clear added: the off arm comes across and up over the gun,
    * jerks back on each rack, and drops to the magazine well on a feed jam.
    */
   public static void thirdPerson(LivingEntity who, ModelPart right, ModelPart left) {
      Shown shown = shown(who);
      if (shown == null) {
         return;
      }
      float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
      JamPose.Phases ph = JamPose.Phases.at(shown.kind, progress(who, shown, partial));
      boolean leftHanded = who.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
      ModelPart off = leftHanded ? right : left;
      float across = leftHanded ? -1.0F : 1.0F;
      off.yRot += across * 0.45F * ph.reachRack() - across * 0.1F * ph.reachMag();
      off.xRot += -0.3F * ph.reachRack() + 0.35F * ph.rack() + 0.55F * ph.reachMag();
      // the gun hand turns the gun over a little towards you
      ModelPart gunArm = leftHanded ? left : right;
      gunArm.yRot -= across * 0.15F * ph.cant();
   }

   /** JamPose's style for {@code gun}: a pistol, a pump (a shotgun worked by hand) or a long gun. */
   static int style(ItemStack gun) {
      IGun iGun = IGun.getIGunOrNull(gun);
      if (iGun == null) {
         return JamPose.RIFLE;
      }
      CommonGunIndex index = TimelessAPI.getCommonGunIndex(iGun.getGunId(gun)).orElse(null);
      if (index == null) {
         return JamPose.RIFLE;
      }
      String type = index.getType();
      if ("pistol".equals(type)) {
         return JamPose.PISTOL;
      }
      return "shotgun".equals(type) && index.getGunData().getBolt() == Bolt.MANUAL_ACTION ? JamPose.PUMP : JamPose.RIFLE;
   }

   /** A clear being shown: its kind, when it started (game time), how long it takes, and which beats have played. */
   static final class Shown {
      final int kind;
      final long start;
      final int ticks;
      int beats;

      Shown(int kind, long start, int ticks) {
         this.kind = kind;
         this.start = start;
         this.ticks = ticks;
      }

      boolean done(int n) {
         return (this.beats & 1 << n) != 0;
      }

      void did(int n) {
         this.beats |= 1 << n;
      }
   }
}
