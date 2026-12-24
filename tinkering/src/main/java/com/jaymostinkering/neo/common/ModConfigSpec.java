package com.jaymostinkering.neo.common;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A config file's options, as NeoForge's ModConfigSpec, kept in a small TOML file under the config folder. Options are
 * declared through {@link Builder}; {@link #load(Path)} reads the file, fills in anything missing and writes it back with
 * the comments. Values a file gets wrong fall back to the default.
 */
public final class ModConfigSpec {
  private static final Logger LOGGER = LogUtils.getLogger();

  private final List<ConfigValue<?>> values;
  private final Map<String, List<String>> sectionComments;

  private ModConfigSpec(List<ConfigValue<?>> values, Map<String, List<String>> sectionComments) {
    this.values = List.copyOf(values);
    this.sectionComments = sectionComments;
  }

  /** Reads the file (if there is one), then writes it back complete */
  public void load(Path file) {
    Map<String, String> raw = new LinkedHashMap<>();
    if (Files.exists(file)) {
      try {
        String section = "";
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          String trimmed = line.strip();
          if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            continue;
          }
          if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            section = trimmed.substring(1, trimmed.length() - 1).strip();
            continue;
          }
          int equals = trimmed.indexOf('=');
          if (equals > 0) {
            String key = trimmed.substring(0, equals).strip();
            raw.put(section.isEmpty() ? key : section + "." + key, trimmed.substring(equals + 1).strip());
          }
        }
      } catch (IOException e) {
        LOGGER.error("Couldn't read config {}", file, e);
      }
    }
    for (ConfigValue<?> value : values) {
      String text = raw.get(value.path);
      if (text != null && !value.read(text)) {
        LOGGER.warn("Config {} has a bad value for {}: {}, using the default", file.getFileName(), value.path, text);
      }
    }
    save(file);
  }

  private void save(Path file) {
    StringBuilder out = new StringBuilder();
    String section = null;
    for (ConfigValue<?> value : values) {
      int dot = value.path.lastIndexOf('.');
      String valueSection = dot < 0 ? "" : value.path.substring(0, dot);
      if (!valueSection.equals(section)) {
        section = valueSection;
        if (!section.isEmpty()) {
          out.append('\n');
          for (String comment : sectionComments.getOrDefault(section, List.of())) {
            out.append("# ").append(comment).append('\n');
          }
          out.append('[').append(section).append("]\n");
        }
      }
      for (String comment : value.comments) {
        out.append("# ").append(comment).append('\n');
      }
      out.append(value.path.substring(dot + 1)).append(" = ").append(value.write()).append("\n\n");
    }
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      LOGGER.error("Couldn't write config {}", file, e);
    }
  }

  private static String quote(String text) {
    return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
  }

  private static String unquote(String text) {
    text = text.strip();
    if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
      return text.substring(1, text.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
    }
    return text;
  }

  /** One option */
  public abstract static class ConfigValue<T> implements Supplier<T> {
    final String path;
    final List<String> comments;
    final T defaultValue;
    T value;

    ConfigValue(String path, List<String> comments, T defaultValue) {
      this.path = path;
      this.comments = comments;
      this.defaultValue = defaultValue;
      this.value = defaultValue;
    }

    @Override
    public T get() {
      return value;
    }

    public T getDefault() {
      return defaultValue;
    }

    public void set(T value) {
      this.value = value;
    }

    public List<String> getPath() {
      return Arrays.asList(path.split("\\."));
    }

    /** Reads the value from the file's text; false if it was no good */
    abstract boolean read(String text);

    abstract String write();
  }

  public static final class BooleanValue extends ConfigValue<Boolean> implements BooleanSupplier {
    BooleanValue(String path, List<String> comments, boolean defaultValue) {
      super(path, comments, defaultValue);
    }

    @Override
    public boolean getAsBoolean() {
      return get();
    }

    @Override
    boolean read(String text) {
      if (text.equals("true") || text.equals("false")) {
        value = Boolean.parseBoolean(text);
        return true;
      }
      return false;
    }

    @Override
    String write() {
      return value.toString();
    }
  }

  public static final class IntValue extends ConfigValue<Integer> implements IntSupplier {
    private final int min, max;

    IntValue(String path, List<String> comments, int defaultValue, int min, int max) {
      super(path, comments, defaultValue);
      this.min = min;
      this.max = max;
    }

    @Override
    public int getAsInt() {
      return get();
    }

    @Override
    boolean read(String text) {
      try {
        int read = Integer.parseInt(text);
        if (read < min || read > max) {
          return false;
        }
        value = read;
        return true;
      } catch (NumberFormatException e) {
        return false;
      }
    }

    @Override
    String write() {
      return value.toString();
    }
  }

  public static final class LongValue extends ConfigValue<Long> implements LongSupplier {
    private final long min, max;

    LongValue(String path, List<String> comments, long defaultValue, long min, long max) {
      super(path, comments, defaultValue);
      this.min = min;
      this.max = max;
    }

    @Override
    public long getAsLong() {
      return get();
    }

    @Override
    boolean read(String text) {
      try {
        long read = Long.parseLong(text);
        if (read < min || read > max) {
          return false;
        }
        value = read;
        return true;
      } catch (NumberFormatException e) {
        return false;
      }
    }

    @Override
    String write() {
      return value.toString();
    }
  }

  public static final class DoubleValue extends ConfigValue<Double> implements DoubleSupplier {
    private final double min, max;

    DoubleValue(String path, List<String> comments, double defaultValue, double min, double max) {
      super(path, comments, defaultValue);
      this.min = min;
      this.max = max;
    }

    @Override
    public double getAsDouble() {
      return get();
    }

    @Override
    boolean read(String text) {
      try {
        double read = Double.parseDouble(text);
        if (read < min || read > max || Double.isNaN(read)) {
          return false;
        }
        value = read;
        return true;
      } catch (NumberFormatException e) {
        return false;
      }
    }

    @Override
    String write() {
      return value.toString();
    }
  }

  public static final class EnumValue<T extends Enum<T>> extends ConfigValue<T> {
    private final Class<T> type;

    EnumValue(String path, List<String> comments, T defaultValue) {
      super(path, comments, defaultValue);
      this.type = defaultValue.getDeclaringClass();
    }

    @Override
    boolean read(String text) {
      String name = unquote(text);
      for (T constant : type.getEnumConstants()) {
        if (constant.name().equalsIgnoreCase(name)) {
          value = constant;
          return true;
        }
      }
      return false;
    }

    @Override
    String write() {
      return quote(value.name());
    }
  }

  public static final class StringValue extends ConfigValue<String> {
    private final Predicate<Object> validator;

    StringValue(String path, List<String> comments, String defaultValue, Predicate<Object> validator) {
      super(path, comments, defaultValue);
      this.validator = validator;
    }

    @Override
    boolean read(String text) {
      String read = unquote(text);
      if (!validator.test(read)) {
        return false;
      }
      value = read;
      return true;
    }

    @Override
    String write() {
      return quote(value);
    }
  }

  /** A list of strings (other element types are read as strings too) */
  public static final class ListValue<T> extends ConfigValue<List<? extends T>> {
    private final Predicate<Object> elementValidator;

    ListValue(String path, List<String> comments, List<? extends T> defaultValue, Predicate<Object> elementValidator) {
      super(path, comments, defaultValue);
      this.elementValidator = elementValidator;
    }

    @SuppressWarnings("unchecked")
    @Override
    boolean read(String text) {
      text = text.strip();
      if (!text.startsWith("[") || !text.endsWith("]")) {
        return false;
      }
      String inner = text.substring(1, text.length() - 1).strip();
      List<Object> read = new ArrayList<>();
      if (!inner.isEmpty()) {
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < inner.length(); i++) {
          char c = inner.charAt(i);
          if (c == '"' && (i == 0 || inner.charAt(i - 1) != '\\')) {
            inQuote = !inQuote;
          }
          if (c == ',' && !inQuote) {
            read.add(unquote(current.toString()));
            current.setLength(0);
          } else {
            current.append(c);
          }
        }
        if (!current.toString().isBlank()) {
          read.add(unquote(current.toString()));
        }
      }
      for (Object element : read) {
        if (!elementValidator.test(element)) {
          return false;
        }
      }
      value = (List<? extends T>) Collections.unmodifiableList(read);
      return true;
    }

    @Override
    String write() {
      List<String> parts = new ArrayList<>();
      for (Object element : value) {
        parts.add(element instanceof Number || element instanceof Boolean ? element.toString() : quote(String.valueOf(element)));
      }
      return "[" + String.join(", ", parts) + "]";
    }
  }

  /** Declares options in order; {@link #push}/{@link #pop} make sections */
  public static final class Builder {
    private final List<ConfigValue<?>> values = new ArrayList<>();
    private final Map<String, List<String>> sectionComments = new LinkedHashMap<>();
    private final Deque<String> path = new ArrayDeque<>();
    private List<String> pendingComments = new ArrayList<>();

    public Builder comment(String... comments) {
      pendingComments.addAll(Arrays.asList(comments));
      return this;
    }

    /** Translation keys are for NeoForge's config screen, which this doesn't have */
    public Builder translation(String key) {
      return this;
    }

    public Builder worldRestart() {
      return this;
    }

    public Builder gameRestart() {
      return this;
    }

    public Builder push(String name) {
      for (String part : name.split("\\.")) {
        path.addLast(part);
      }
      sectionComments.put(String.join(".", path), pendingComments);
      pendingComments = new ArrayList<>();
      return this;
    }

    public Builder push(List<String> names) {
      return push(String.join(".", names));
    }

    public Builder pop() {
      return pop(1);
    }

    public Builder pop(int count) {
      for (int i = 0; i < count; i++) {
        path.removeLast();
      }
      return this;
    }

    private String pathFor(String name) {
      return path.isEmpty() ? name : String.join(".", path) + "." + name;
    }

    private <V extends ConfigValue<?>> V add(V value) {
      values.add(value);
      pendingComments = new ArrayList<>();
      return value;
    }

    private List<String> comments() {
      return List.copyOf(pendingComments);
    }

    public BooleanValue define(String name, boolean defaultValue) {
      return add(new BooleanValue(pathFor(name), comments(), defaultValue));
    }

    public StringValue define(String name, String defaultValue) {
      return add(new StringValue(pathFor(name), comments(), defaultValue, o -> true));
    }

    public StringValue define(String name, String defaultValue, Predicate<Object> validator) {
      return add(new StringValue(pathFor(name), comments(), defaultValue, validator));
    }

    public IntValue defineInRange(String name, int defaultValue, int min, int max) {
      return add(new IntValue(pathFor(name), comments(), defaultValue, min, max));
    }

    public LongValue defineInRange(String name, long defaultValue, long min, long max) {
      return add(new LongValue(pathFor(name), comments(), defaultValue, min, max));
    }

    public DoubleValue defineInRange(String name, double defaultValue, double min, double max) {
      return add(new DoubleValue(pathFor(name), comments(), defaultValue, min, max));
    }

    public <T extends Enum<T>> EnumValue<T> defineEnum(String name, T defaultValue) {
      return add(new EnumValue<>(pathFor(name), comments(), defaultValue));
    }

    public <T> ListValue<T> defineList(String name, List<? extends T> defaultValue, Predicate<Object> elementValidator) {
      return add(new ListValue<>(pathFor(name), comments(), defaultValue, elementValidator));
    }

    public <T> ListValue<T> defineList(String name, List<? extends T> defaultValue, Supplier<T> newElement, Predicate<Object> elementValidator) {
      return defineList(name, defaultValue, elementValidator);
    }

    public <T> ListValue<T> defineListAllowEmpty(String name, List<? extends T> defaultValue, Predicate<Object> elementValidator) {
      return defineList(name, defaultValue, elementValidator);
    }

    public <T> ListValue<T> defineListAllowEmpty(String name, List<? extends T> defaultValue, Supplier<T> newElement, Predicate<Object> elementValidator) {
      return defineList(name, defaultValue, elementValidator);
    }

    /** Builds an object from this builder, then the spec, as NeoForge's configure */
    public <T> org.apache.commons.lang3.tuple.Pair<T, ModConfigSpec> configure(java.util.function.Function<Builder, T> consumer) {
      T made = consumer.apply(this);
      return org.apache.commons.lang3.tuple.Pair.of(made, build());
    }

    public ModConfigSpec build() {
      return new ModConfigSpec(values, sectionComments);
    }
  }

  /** Lower-case name of a config side, for file names */
  public static String fileName(String modId, String side) {
    return modId + "-" + side.toLowerCase(Locale.ROOT) + ".toml";
  }
}
