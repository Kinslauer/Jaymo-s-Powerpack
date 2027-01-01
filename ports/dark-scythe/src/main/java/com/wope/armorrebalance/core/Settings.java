package com.wope.armorrebalance.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/**
 * The settings, in {@code config/darkscythe.properties}. Both sides read the same file: on a server its own counts for
 * what is allowed, and everyone's own for what they see.
 */
public final class Settings {
   private static final List<Value<?>> ALL = new ArrayList<>();
   private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("darkscythe.properties");
   public static final Value<Boolean> MOVES = of("movements", true);
   public static final Value<Boolean> TRAIL = of("trail", true);
   public static final Value<Boolean> CAMERA = of("camera", true);
   public static final Value<Boolean> NUMBERS = of("damage_numbers", false);
   /** In one's own eyes the somersault goes once round, as it does for everybody else. Off: the view only dips. */
   public static final Value<Boolean> TUMBLE = of("view_tumbles", false);
   public static final Value<Boolean> CLEAR = of("weapons_keep_clear", true);
   public static final Value<Boolean> HOP = of("hop", true);
   public static final Value<Boolean> SLIDE = of("slide", true);
   public static final Value<Boolean> STAGGER = of("stagger", true);
   /** The kick, the somersault and the slide for everyone. Off: only with the scythe, or a piece of the Suit of Death on. */
   public static final Value<Boolean> EVERYONE = of("moves_for_everyone", false);
   public static final Value<Double> POWER = of("power", 1.0);

   private Settings() {
   }

   private static <T> Value<T> of(String name, T otherwise) {
      Value<T> v = new Value<>(name, otherwise);
      ALL.add(v);
      return v;
   }

   public static <T> Value<T> own(String name, T otherwise) {
      return of(name, otherwise);
   }

   public static void load() {
      Properties p = new Properties();
      if (Files.exists(FILE)) {
         try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            p.load(r);
         } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("darkscythe").warn("Can't read {}: {}", FILE, e.toString());
         }
      }
      for (Value<?> v : ALL) {
         v.read(p.getProperty(v.name));
      }
      if (!Files.exists(FILE)) {
         save();
      }
   }

   static void save() {
      Properties p = new Properties();
      for (Value<?> v : ALL) {
         p.setProperty(v.name, String.valueOf(v.get()));
      }
      try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
         p.store(w, "Dark Scythe");
      } catch (IOException e) {
         LoggerFactory.getLogger("darkscythe").warn("Can't write {}: {}", FILE, e.toString());
      }
   }

   public static boolean allows(Value<Boolean> v) {
      return v.get();
   }

   public static boolean clear() {
      return CLEAR.get();
   }

   public static float power() {
      return POWER.get().floatValue();
   }

   public static final class Value<T> {
      private final String name;
      private final T otherwise;
      private volatile T now;

      private Value(String name, T otherwise) {
         this.name = name;
         this.otherwise = otherwise;
         this.now = otherwise;
      }

      public T get() {
         return this.now;
      }

      public void set(T to) {
         this.now = to;
         save();
      }

      @SuppressWarnings("unchecked")
      private void read(String s) {
         if (s != null) {
            try {
               this.now = (T)(this.otherwise instanceof Boolean ? (Object)Boolean.parseBoolean(s.trim())
                  : this.otherwise instanceof Integer ? (Object)Integer.parseInt(s.trim()) : (Object)Double.parseDouble(s.trim()));
            } catch (NumberFormatException e) {
               this.now = this.otherwise;
            }
         }
      }
   }
}
