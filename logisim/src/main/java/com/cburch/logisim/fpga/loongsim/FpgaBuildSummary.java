package com.cburch.logisim.fpga.loongsim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parser for nextpnr-xilinx {@code timing.json} utilization, Fmax, and critical path.
 */
public final class FpgaBuildSummary {
  public static final class ClockTiming {
    private final String clockName;
    private final double achievedMHz;
    private final double constraintMHz;

    public ClockTiming(String clockName, double achievedMHz, double constraintMHz) {
      this.clockName = clockName;
      this.achievedMHz = achievedMHz;
      this.constraintMHz = constraintMHz;
    }

    public String getClockName() { return clockName; }
    public double getAchievedMHz() { return achievedMHz; }
    public double getConstraintMHz() { return constraintMHz; }
    public boolean isPassed() { return achievedMHz >= constraintMHz; }
    public double getMarginMHz() { return achievedMHz - constraintMHz; }
  }

  private final int lutUsed;
  private final int lutAvailable;
  private final int ffUsed;
  private final int ffAvailable;
  private final int carryUsed;
  private final int bramUsed;
  private final int bramAvailable;
  private final int dspUsed;
  private final int ioUsed;
  private final List<ClockTiming> clocks;
  private final double totalDelayNs;
  private final double logicDelayNs;
  private final double routingDelayNs;

  private FpgaBuildSummary(int lutUsed, int lutAvailable, int ffUsed, int ffAvailable,
      int carryUsed, int bramUsed, int bramAvailable, int dspUsed, int ioUsed,
      List<ClockTiming> clocks, double totalDelayNs, double logicDelayNs, double routingDelayNs) {
    this.lutUsed = lutUsed;
    this.lutAvailable = lutAvailable;
    this.ffUsed = ffUsed;
    this.ffAvailable = ffAvailable;
    this.carryUsed = carryUsed;
    this.bramUsed = bramUsed;
    this.bramAvailable = bramAvailable;
    this.dspUsed = dspUsed;
    this.ioUsed = ioUsed;
    this.clocks = Collections.unmodifiableList(new ArrayList<>(clocks));
    this.totalDelayNs = totalDelayNs;
    this.logicDelayNs = logicDelayNs;
    this.routingDelayNs = routingDelayNs;
  }

  public static FpgaBuildSummary parse(Path timingJsonPath) throws IOException {
    String json = Files.readString(timingJsonPath, StandardCharsets.UTF_8);
    return parseJson(json);
  }

  public static FpgaBuildSummary parseJson(String json) {
    if (json == null) json = "";
    String utilBlock = extractObject(json, "\"utilization\"");
    int[] lut = parseResource(utilBlock, "SLICE_LUTX");
    int[] ff = parseResource(utilBlock, "SLICE_FFX");
    int[] carry = parseResource(utilBlock, "CARRY4");
    int[] ramb18 = parseResource(utilBlock, "RAMB18E1");
    int[] ramb36 = parseResource(utilBlock, "RAMB36E1");
    int[] dsp = parseResource(utilBlock, "DSP48E1");
    int[] pad = parseResource(utilBlock, "PAD");
    int ioUsed = pad[0];
    if (ioUsed == 0) {
      ioUsed = parseResource(utilBlock, "IOB33_INBUF_EN")[0]
          + parseResource(utilBlock, "IOB33_OUTBUF")[0];
    }
    int bramUsed = ramb18[0] + ramb36[0];
    int bramAvail = ramb36[1] > 0 ? ramb36[1] : ramb18[1];

    String fmaxBlock = extractObject(json, "\"fmax\"");
    List<ClockTiming> clocks = parseClocks(fmaxBlock);

    double totalDelay = 0.0;
    double logicDelay = 0.0;
    double routingDelay = 0.0;
    String pathBlock = extractFirstArrayObject(json, "\"critical_paths\"");
    if (!pathBlock.isEmpty()) {
      String stepsArray = extractArray(pathBlock, "\"path\"");
      Pattern stepPat = Pattern.compile(
          "\\{[^{}]*\"delay\"\\s*:\\s*([0-9.eE+-]+)[^{}]*\"type\"\\s*:\\s*\"([^\"]+)\"[^{}]*\\}"
              + "|\\{[^{}]*\"type\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"delay\"\\s*:\\s*([0-9.eE+-]+)[^{}]*\\}");
      Matcher m = stepPat.matcher(stepsArray);
      while (m.find()) {
        double delay = Double.parseDouble(m.group(1) != null ? m.group(1) : m.group(4));
        String type = m.group(2) != null ? m.group(2) : m.group(3);
        totalDelay += delay;
        if ("routing".equals(type)) {
          routingDelay += delay;
        } else {
          logicDelay += delay;
        }
      }
    }

    return new FpgaBuildSummary(lut[0], lut[1], ff[0], ff[1], carry[0],
        bramUsed, bramAvail, dsp[0], ioUsed, clocks, totalDelay, logicDelay, routingDelay);
  }

  public int getLutUsed() { return lutUsed; }
  public int getLutAvailable() { return lutAvailable; }
  public int getFfUsed() { return ffUsed; }
  public int getFfAvailable() { return ffAvailable; }
  public int getCarryUsed() { return carryUsed; }
  public int getBramUsed() { return bramUsed; }
  public int getBramAvailable() { return bramAvailable; }
  public int getDspUsed() { return dspUsed; }
  public int getIoUsed() { return ioUsed; }
  public List<ClockTiming> getClocks() { return clocks; }
  public boolean isCombinationalOnly() { return clocks.isEmpty(); }
  public double getTotalDelayNs() { return totalDelayNs; }
  public double getLogicDelayNs() { return logicDelayNs; }
  public double getRoutingDelayNs() { return routingDelayNs; }

  public boolean allClocksPassed() {
    for (ClockTiming clock : clocks) {
      if (!clock.isPassed()) return false;
    }
    return true;
  }

  public ClockTiming getWorstClock() {
    ClockTiming worst = null;
    for (ClockTiming clock : clocks) {
      if (worst == null || clock.getMarginMHz() < worst.getMarginMHz()) {
        worst = clock;
      }
    }
    return worst;
  }

  public String formatTimingHeadline() {
    if (isCombinationalOnly()) {
      return "纯组合逻辑电路（无时钟约束，已完成布局布线）";
    }
    ClockTiming worst = getWorstClock();
    String delayInfo = totalDelayNs > 0
        ? String.format(Locale.US, "（关键路径 %.2f ns：逻辑 %.2f ns / 布线 %.2f ns）",
            totalDelayNs, logicDelayNs, routingDelayNs)
        : "";
    if (worst.isPassed()) {
      return String.format(Locale.US, "目标 %.1f MHz → 估算最高 %.2f MHz%s",
          worst.getConstraintMHz(), worst.getAchievedMHz(), delayInfo);
    }
    return String.format(Locale.US, "目标 %.1f MHz → 估算最高 %.2f MHz（建议降低时钟或优化长组合路径）",
        worst.getConstraintMHz(), worst.getAchievedMHz());
  }

  public String formatResourceSummary() {
    return String.format(Locale.US,
        "LUT: %s  ｜  触发器 FF: %s  ｜  进位链 CARRY4: %d  ｜  BRAM: %d  ｜  IO: %d%s",
        formatUsage(lutUsed, lutAvailable),
        formatUsage(ffUsed, ffAvailable),
        carryUsed,
        bramUsed,
        ioUsed,
        dspUsed > 0 ? "  ｜  DSP48: " + dspUsed : "");
  }

  public List<String> toLogLines() {
    List<String> lines = new ArrayList<>();
    lines.add("[结果摘要] 时序: " + (isCombinationalOnly() ? "纯组合逻辑"
        : (allClocksPassed() ? "通过" : "不满足")) + " — " + formatTimingHeadline());
    lines.add("[结果摘要] 资源: " + formatResourceSummary());
    return lines;
  }

  private static String formatUsage(int used, int available) {
    if (available <= 0) return String.valueOf(used);
    double pct = (used * 100.0) / available;
    return String.format(Locale.US, "%,d / %,d (%.2f%%)", used, available, pct);
  }

  private static int[] parseResource(String utilBlock, String name) {
    if (utilBlock.isEmpty()) return new int[] {0, 0};
    Pattern p = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\\{([^{}]*)\\}");
    Matcher m = p.matcher(utilBlock);
    if (!m.find()) return new int[] {0, 0};
    String body = m.group(1);
    return new int[] {extractInt(body, "used"), extractInt(body, "available")};
  }

  private static int extractInt(String body, String key) {
    Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(\\d+)").matcher(body);
    return m.find() ? Integer.parseInt(m.group(1)) : 0;
  }

  private static List<ClockTiming> parseClocks(String fmaxBlock) {
    List<ClockTiming> result = new ArrayList<>();
    if (fmaxBlock.isEmpty()) return result;
    Pattern p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\\{([^{}]*)\\}");
    Matcher m = p.matcher(fmaxBlock);
    while (m.find()) {
      String name = m.group(1);
      String body = m.group(2);
      double achieved = extractDouble(body, "achieved");
      double constraint = extractDouble(body, "constraint");
      if (achieved > 0 || constraint > 0) {
        result.add(new ClockTiming(name, achieved, constraint));
      }
    }
    return result;
  }

  private static double extractDouble(String body, String key) {
    Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*([0-9.eE+-]+)").matcher(body);
    return m.find() ? Double.parseDouble(m.group(1)) : 0.0;
  }

  private static String extractObject(String json, String key) {
    int idx = json.indexOf(key);
    if (idx < 0) return "";
    int brace = json.indexOf('{', idx + key.length());
    if (brace < 0) return "";
    return extractBalanced(json, brace, '{', '}');
  }

  private static String extractArray(String json, String key) {
    int idx = json.indexOf(key);
    if (idx < 0) return "";
    int bracket = json.indexOf('[', idx + key.length());
    if (bracket < 0) return "";
    return extractBalanced(json, bracket, '[', ']');
  }

  private static String extractFirstArrayObject(String json, String key) {
    String arr = extractArray(json, key);
    int brace = arr.indexOf('{');
    if (brace < 0) return "";
    return extractBalanced(arr, brace, '{', '}');
  }

  private static String extractBalanced(String text, int start, char open, char close) {
    int depth = 0;
    boolean inString = false;
    boolean escaped = false;
    for (int i = start; i < text.length(); i++) {
      char c = text.charAt(i);
      if (inString) {
        if (escaped) escaped = false;
        else if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
        continue;
      }
      if (c == '"') {
        inString = true;
      } else if (c == open) {
        depth++;
      } else if (c == close) {
        depth--;
        if (depth == 0) {
          return text.substring(start, i + 1);
        }
      }
    }
    return "";
  }
}
