package com.jaymostinkering.neo.common.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Stands in for NeoForge's TablePrinter: lays rows out as a plain text table for command output and logs */
public class TablePrinter<T> {
  private record Header<T>(String name, Function<T, String> value, boolean right) {}

  private final List<Header<T>> headers = new ArrayList<>();
  private final List<T> rows = new ArrayList<>();

  public TablePrinter<T> header(String name, Function<T, String> value) {
    return header(name, value, false);
  }

  public TablePrinter<T> header(String name, Function<T, String> value, boolean right) {
    headers.add(new Header<>(name, value, right));
    return this;
  }

  public void clearRows() {
    rows.clear();
  }

  public TablePrinter<T> add(T row) {
    rows.add(row);
    return this;
  }

  public void build(StringBuilder out) {
    int[] widths = new int[headers.size()];
    for (int i = 0; i < widths.length; i++) {
      widths[i] = headers.get(i).name.length();
      for (T row : rows) {
        widths[i] = Math.max(widths[i], headers.get(i).value.apply(row).length());
      }
    }
    line(out, widths);
    for (int i = 0; i < widths.length; i++) {
      cell(out, headers.get(i).name, widths[i], false);
    }
    out.append("|\n");
    line(out, widths);
    for (T row : rows) {
      for (int i = 0; i < widths.length; i++) {
        Header<T> header = headers.get(i);
        cell(out, header.value.apply(row), widths[i], header.right);
      }
      out.append("|\n");
    }
    line(out, widths);
  }

  private static void cell(StringBuilder out, String text, int width, boolean right) {
    out.append("| ");
    String pad = " ".repeat(width - text.length());
    out.append(right ? pad + text : text + pad).append(' ');
  }

  private static void line(StringBuilder out, int[] widths) {
    for (int width : widths) {
      out.append('|').append("-".repeat(width + 2));
    }
    out.append("|\n");
  }

  @Override
  public String toString() {
    StringBuilder out = new StringBuilder();
    build(out);
    return out.toString();
  }
}
